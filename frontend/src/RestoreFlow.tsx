import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router'
import { api, ApiError, errorMessage, UNEXPECTED_ANSWER, useApi, type Account } from './api'
import { PendingOffer } from './Acceptance'
import { acceptLedger, askPending } from './acceptance'
import { Errors, Loading } from './components'
import {
  ACCEPTANCE_OFF, allBlockers, blockerText, countLines, MEMBER_NOT_ACTIVE, PAID_LATER_CODE, PAID_LATER_NAME,
  paidLaterText, paymentLater, PENDING_CODE, restoreBody, SAFETY_TEXT, STALE, STALE_TEXT, type Preview,
  type RestoreResult,
} from './snapshots'
import {
  versionPaymentLater, versionPreviewPath, versionRestoredText, versionRestorePath, VERSION_TEXTS, type FlowTexts,
  type RestorableKind,
} from './recordRestore'

// The restore flow, shared by a snapshot's restore (History page) and one record's version restore (the History panel
// and the History page's deleted records): a preview, a confirmation, the write, every refusal in words.

/** What a restore ended with, shown by the caller once the flow has closed. */
export interface Outcome { text: string; later: { count: number; own: boolean } }

const isPreview = (a: unknown): a is Preview => {
  const p = a as Preview | null
  return !!p && typeof p.restorable === 'boolean' && Array.isArray(p.blockers) && typeof p.counts === 'object' && p.counts !== null
}

/** A blocker's or refusal's sentence, with the flow's own sentences for the codes it words itself. */
const sayBlocker = (texts: FlowTexts, reason: string, message: string, budget?: string) =>
  reason === ACCEPTANCE_OFF ? texts.acceptanceOff
    : reason === MEMBER_NOT_ACTIVE ? texts.memberNotActive
      : blockerText(reason, message, budget)

/** A refusal in words, with Accept for pending changes, which previews again after it. */
function Refusal({ ledgerId, failure, accept, texts }: {
  ledgerId: number | null
  failure: Error
  accept: () => Promise<number>
  texts: FlowTexts
}) {
  if (failure instanceof ApiError && failure.status === 404) return <Errors messages={[texts.notFound]} />
  if (failure instanceof ApiError && failure.code === PENDING_CODE && ledgerId !== null) {
    return (
      <>
        <PendingOffer failure={failure} accept={accept} />
        <p><Link to={`/family/${ledgerId}`}>Open the family budget to see what is waiting</Link></p>
      </>
    )
  }
  if (failure instanceof ApiError && failure.code === ACCEPTANCE_OFF) return <Errors messages={[texts.acceptanceOff]} />
  if (failure instanceof ApiError && failure.code === MEMBER_NOT_ACTIVE) return <Errors messages={[texts.memberNotActive]} />
  if (failure instanceof ApiError && failure.status === 422) {
    return (
      <div className="error-box" role="alert">
        <p>{texts.blocked}</p>
        <ul>{(failure.violations.length ? failure.violations : [failure.message]).map((v, i) => <li key={i}>{blockerText('', v)}</li>)}</ul>
      </div>
    )
  }
  return <Errors messages={[failure.message]} />
}

/** "n … payments will move…" (or "moved…" after the restore, `done`) with a link to that account's entries. */
export function PaidLater({ count, own, done = false }: { count: number; own: boolean; done?: boolean }) {
  const accounts = useApi<Account[]>('/accounts')
  const account = accounts.data?.find((a) => a.code === PAID_LATER_CODE)
  const to = account ? `/entries?accountId=${account.id}&period=all` : '/accounts'
  return (
    <p className="notice paid-later">
      {paidLaterText(count, own, done)} <Link to={to}>See ‘{PAID_LATER_NAME}’</Link>
    </p>
  )
}

/** What a restore's outcome shows: its line and, above 0, the payments it moved to "paid later". */
export function OutcomeLines({ outcome }: { outcome: Outcome }) {
  return (
    <div className="restore-outcome">
      <p className="success" role="status">{outcome.text}</p>
      {outcome.later.count > 0 && <PaidLater count={outcome.later.count} own={outcome.later.own} done />}
    </div>
  )
}

type Step = 'preview' | 'confirm'

/**
 * One restore: its preview, asked once when it opens (and again only on a refusal, an Accept or a stale write), a
 * confirmation, the write. Keyed on its paths, so a re-render of the page sends no new preview.
 *
 * @param ledgerId the family budget whose pending changes may refuse it (null for the book or a personal record)
 * @param book whether a pending-changes refusal of the write comes from a book restore (it previews again)
 * @param outcome what the success says, from the confirmed preview and the answer
 * @param accept accepts a budget's pending changes (by default the plain request)
 */
export function RestoreFlow({ label, previewUrl, restoreUrl, ledgerId, book = false, ready = true, texts, outcome,
  accept = acceptLedger, onClose, onRestored }: {
  label: string
  previewUrl: string
  restoreUrl: string
  ledgerId: number | null
  book?: boolean
  /** False while the flow still learns what its confirmation says: Continue waits for it. */
  ready?: boolean
  texts: FlowTexts
  outcome: (preview: Preview, result: RestoreResult) => Outcome
  accept?: (ledgerId: number) => Promise<number>
  onClose: () => void
  onRestored: (outcome: Outcome) => void
}) {
  const [step, setStep] = useState<Step>('preview')
  const [preview, setPreview] = useState<Preview>()
  const [failure, setFailure] = useState<Error>()
  const [busy, setBusy] = useState(false)
  const [stale, setStale] = useState(false)

  const ask = useCallback(async (): Promise<Preview | undefined> => {
    setBusy(true)
    setFailure(undefined)
    try {
      const answer = await api<unknown>(previewUrl, 'POST')
      if (!isPreview(answer)) throw new Error(UNEXPECTED_ANSWER)
      setPreview(answer)
      return answer
    } catch (e) {
      setPreview(undefined)
      setFailure(e instanceof Error ? e : new Error(errorMessage(e)))
      return undefined
    } finally {
      setBusy(false)
    }
  }, [previewUrl])

  useEffect(() => { void ask() }, [ask])

  const restore = async () => {
    if (!preview) return
    setBusy(true)
    setFailure(undefined)
    try {
      const answer = await api<RestoreResult>(restoreUrl, 'POST', restoreBody(preview))
      onRestored(outcome(preview, answer))
    } catch (e) {
      if (e instanceof ApiError && e.status === 409 && e.code === PENDING_CODE && book) {
        // A book restore refused for changes waiting in a family budget: the new preview names it, with its Accept.
        setStale(false)
        await ask()
        setStep('preview')
        return
      }
      if (e instanceof ApiError && e.status === 409 && e.code === STALE) {
        // The data moved since the preview: preview again and ask to confirm again.
        setStale(true)
        const fresh = await ask()
        setStep(fresh?.restorable ? 'confirm' : 'preview')
        return
      }
      setFailure(e instanceof Error ? e : new Error(errorMessage(e)))
    } finally {
      setBusy(false)
    }
  }

  // After an Accept, in the preview or on a refused write: preview again, from the start.
  const acceptThen = async (id: number) => {
    const accepted = await accept(id)
    setStale(false)
    setStep('preview')
    void ask()
    return accepted
  }

  const later = preview ? paymentLater(preview) : { count: 0, own: true }
  const blockers = preview ? allBlockers(preview) : []
  const lines = preview ? countLines(preview.counts) : []
  const budgets = preview && 'families' in preview ? preview.families ?? [] : []
  const skipped = preview && 'skippedBudgets' in preview ? preview.skippedBudgets ?? [] : []
  // Each budget with changes waiting for the user: the flow's own budget's, or each of the book preview's.
  const pendingIn = blockers.filter((b) => b.blocker.reason === PENDING_CODE)
    .map((b) => b.budget ?? (ledgerId !== null ? { ledgerId, name: '' } : undefined))
    .filter((b): b is { ledgerId: number; name: string } => b !== undefined)
  const anyCounts = lines.length > 0 || budgets.some((b) => countLines(b.counts).length > 0)
  return (
    <div className="restore-flow" role="region" aria-label={label}>
      {stale && <p className="notice" role="status">{STALE_TEXT}</p>}
      {busy && !preview && <Loading what="the preview" />}
      {failure && <Refusal ledgerId={ledgerId} failure={failure} accept={() => acceptThen(ledgerId!)} texts={texts} />}
      {preview && step === 'preview' && (
        <>
          <h4>What the restore does</h4>
          {!anyCounts && <p>{texts.nothing}</p>}
          {lines.length > 0 && <ul className="restore-counts">{lines.map((l) => <li key={l}>{l}</li>)}</ul>}
          {budgets.map((b) => {
            const own = countLines(b.counts)
            return own.length > 0 && (
              <div key={b.ledgerId}>
                <p>In the family budget “{b.name}”:</p>
                <ul className="restore-counts">{own.map((l) => <li key={l}>{l}</li>)}</ul>
              </div>
            )
          })}
          {skipped.map((s) => <p key={s.ledgerId} className="muted">“{s.name}”: {sayBlocker(texts, s.reason, s.message)}</p>)}
          {later.count > 0 && <PaidLater count={later.count} own={later.own} />}
          {blockers.length > 0 && (
            <div className="error-box" role="alert">
              <p>{texts.blocked}</p>
              <ul>{blockers.map((b, i) => <li key={i}>{sayBlocker(texts, b.blocker.reason, b.blocker.message, b.budget?.name)}</li>)}</ul>
            </div>
          )}
          {pendingIn.map((b) => (
            <PendingBlocker key={b.ledgerId} ledgerId={b.ledgerId} name={b.name} accept={() => acceptThen(b.ledgerId)} />
          ))}
          <div className="actions">
            {preview.restorable && (
              <button type="button" className="primary" disabled={busy || !ready} onClick={() => setStep('confirm')}>Continue</button>
            )}
            <button type="button" onClick={onClose}>Cancel</button>
          </div>
        </>
      )}
      {preview && step === 'confirm' && (
        <>
          <h4>{texts.confirmTitle}</h4>
          <p>{SAFETY_TEXT}</p>
          {texts.confirmFamily && <p>{texts.confirmFamily}</p>}
          {later.count > 0 && <PaidLater count={later.count} own={later.own} />}
          <div className="actions">
            <button type="button" className="primary" disabled={busy} onClick={() => void restore()}>Restore</button>
            <button type="button" disabled={busy} onClick={onClose}>Cancel</button>
          </div>
        </>
      )}
      {!preview && failure && <button type="button" onClick={onClose}>Close</button>}
    </div>
  )
}

/** A pending-changes blocker: Accept here, or open the budget where the banner is; then the preview is made again. */
function PendingBlocker({ ledgerId, name, accept }: { ledgerId: number; name: string; accept: () => Promise<number> }) {
  const [busy, setBusy] = useState(false)
  const [problem, setProblem] = useState<string>()
  const run = async () => {
    setBusy(true)
    setProblem(undefined)
    try {
      await accept()
    } catch (e) {
      setProblem(errorMessage(e))
    } finally {
      setBusy(false)
    }
  }
  const where = name === '' ? '' : ` in “${name}”`
  return (
    <div className="pending-blocker">
      <p>
        <button type="button" disabled={busy} onClick={() => void run()}>{`Accept the changes${where}`}</button>
        {' '}<Link to={`/family/${ledgerId}`}>{name === '' ? 'Open the family budget' : `Open “${name}”`}</Link>
      </p>
      <Errors messages={[problem]} />
    </div>
  )
}

/**
 * The restore of one record to one of its versions. A family record's confirmation says the other members will
 * receive the change to Accept only while acceptance is on (asked once, through the pending summary).
 *
 * @param what the record as the outcome names it ("this version", or a deleted record's label)
 * @param ledgerId the family record's budget; null for a personal record
 */
export function VersionRestore({ kind, id, seq, what, title, ledgerId, accept, onClose, onRestored }: {
  kind: RestorableKind
  id: number
  seq: number
  what: string
  title: string
  ledgerId: number | null
  accept?: (ledgerId: number) => Promise<number>
  onClose: () => void
  onRestored: (outcome: Outcome) => void
}) {
  const family = kind === 'FAMILY_RECORD' && ledgerId !== null
  // Unknown (undefined) until the pending summary answers; a personal record has nothing to learn.
  const [accepting, setAccepting] = useState<boolean | undefined>(family ? undefined : false)
  useEffect(() => {
    if (!family || ledgerId === null) return
    let current = true
    void askPending(ledgerId).then((pending) => { if (current) setAccepting(pending !== null) })
    return () => { current = false }
  }, [family, ledgerId])
  const texts = { ...VERSION_TEXTS, confirmTitle: title, ...(accepting ? {} : { confirmFamily: undefined }) }
  return (
    <RestoreFlow label={title} previewUrl={versionPreviewPath(kind, id, seq)} restoreUrl={versionRestorePath(kind, id, seq)}
      ledgerId={kind === 'FAMILY_RECORD' ? ledgerId : null} ready={accepting !== undefined} texts={texts}
      accept={accept}
      outcome={(_, result) => ({ text: versionRestoredText(what, result), later: versionPaymentLater(result) })}
      onClose={onClose} onRestored={onRestored} />
  )
}
