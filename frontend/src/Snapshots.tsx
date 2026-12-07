import { useCallback, useEffect, useMemo, useRef, useState, type FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router'
import { api, ApiError, errorMessage, UNEXPECTED_ANSWER, useApi, type Account, type FamilyLedger } from './api'
import { PendingOffer } from './Acceptance'
import { acceptLedger } from './acceptance'
import { Errors, Field, Loading } from './components'
import { useMe } from './me'
import {
  ACCEPTANCE_OFF, ACCEPTANCE_OFF_TEXT, allBlockers, BLOCKED_TEXT, blockerText, changedCount, countLines, createPath,
  FAMILY_CONFIRM_TEXT, formatInZone, kindLabel, listPath, MEMBER_NOT_ACTIVE, MEMBER_NOT_ACTIVE_TEXT, NOT_FOUND_TEXT,
  paymentLater, restoredPaymentLater, PAID_LATER_CODE, PAID_LATER_NAME, paidLaterText, pageKey, pageParam, PENDING_CODE,
  previewPath, restoreBody, restoredText, restorePath, SAFETY_TEXT, STALE, STALE_TEXT, takerName, type Preview,
  type RestoreResult, type Snapshot, type SnapshotPage, type SnapshotScope,
} from './snapshots'

const isSnapshotPage = (a: unknown): a is SnapshotPage => {
  const p = a as SnapshotPage | null
  return !!p && Array.isArray(p.content) && typeof p.page === 'number' && typeof p.totalPages === 'number'
}

const isPreview = (a: unknown): a is Preview => {
  const p = a as Preview | null
  return !!p && typeof p.restorable === 'boolean' && Array.isArray(p.blockers) && typeof p.counts === 'object' && p.counts !== null
}

/**
 * The History page (`/history`, SNAP-UI-1): the user's book snapshots and, for each family budget they are a member of,
 * that budget's; take one, and restore one through a preview and a confirmation. Each section's page is in the URL.
 *
 * @param families the user's family budgets; null with family budgets switched off, undefined while they load
 * @param onRestored after a restore: what the app keeps loaded (the budgets, the user, the unread count) loads again
 */
export default function Snapshots({ families, onRestored = () => {} }: {
  families: FamilyLedger[] | undefined | null
  onRestored?: () => void
}) {
  // Raised by every restore: a book restore can change family budgets too, so every section loads again.
  const [generation, setGeneration] = useState(0)
  const restored = useCallback(() => {
    setGeneration((g) => g + 1)
    onRestored()
  }, [onRestored])
  const sorted = [...(families ?? [])].sort((a, b) => a.name.localeCompare(b.name))
  return (
    <section className="snapshots-page">
      <h2>History</h2>
      <p className="muted small">
        A snapshot keeps how your records are at that moment. Restoring one puts them back; a snapshot of how they are
        just before is taken first.
      </p>
      <SnapshotSection scope={{ kind: 'book' }} title="My book" generation={generation} onRestored={restored} />
      {sorted.map((f) => (
        <SnapshotSection key={f.id} scope={{ kind: 'family', ledgerId: f.id }} title={f.name}
          generation={generation} onRestored={restored} />
      ))}
    </section>
  )
}
/** What a restore ended with, shown above the section's list once the flow has closed. */
interface Outcome { text: string; later: { count: number; own: boolean } }

function SnapshotSection({ scope, title, generation, onRestored }: {
  scope: SnapshotScope
  title: string
  generation: number
  onRestored: () => void
}) {
  const { me } = useMe()
  const [params, setParams] = useSearchParams()
  const key = pageKey(scope)
  const page = pageParam(params.get(key))
  const { data, error, loading, reload } = useApi<SnapshotPage>(listPath(scope, page), isSnapshotPage)
  const go = useCallback((to: number) => setParams((current) => {
    const next = new URLSearchParams(current)
    if (to === 0) next.delete(key)
    else next.set(key, String(to))
    return next
  }), [key, setParams])
  const seen = useRef(generation)
  useEffect(() => {
    if (seen.current === generation) return
    seen.current = generation
    // On a later page the move to the first loads it; here it would load twice.
    if (page === 0) reload()
  }, [generation, reload, page])

  const [name, setName] = useState('')
  const [taking, setTaking] = useState(false)
  const [takeError, setTakeError] = useState<string>()
  const [taken, setTaken] = useState<string>()
  const [restoring, setRestoring] = useState<Snapshot>()
  const [outcome, setOutcome] = useState<Outcome>()

  const take = async (event: FormEvent) => {
    event.preventDefault()
    setTaking(true)
    setTakeError(undefined)
    setTaken(undefined)
    try {
      const trimmed = name.trim()
      const made = await api<Snapshot>(createPath(scope), 'POST', trimmed === '' ? undefined : { name: trimmed })
      setName('')
      setTaken(`Snapshot “${made.name}” taken.`)
      if (page === 0) reload()
      else go(0)
    } catch (e) {
      setTakeError(errorMessage(e))
    } finally {
      setTaking(false)
    }
  }

  // The outcome stays with the section; the flow closes. One reload: the generation's (page 0) or the move to it.
  const done = (result: Outcome) => {
    setOutcome(result)
    setRestoring(undefined)
    if (page !== 0) go(0)
    onRestored()
  }

  const family = scope.kind === 'family'
  const headingId = `snapshots-${family ? scope.ledgerId : 'book'}`
  return (
    <section className="snapshot-section" aria-labelledby={headingId}>
      <h3 id={headingId}>{title}</h3>
      <form className="snapshot-take" onSubmit={(e) => void take(e)}>
        <Field label="Name (optional)" hint="Without a name it is named by the date and time.">
          <input value={name} maxLength={80} onChange={(e) => setName(e.target.value)} />
        </Field>
        <button type="submit" disabled={taking}>Take snapshot</button>
      </form>
      {taken && <p className="success" role="status">{taken}</p>}
      {outcome && (
        <div className="restore-outcome">
          <p className="success" role="status">{outcome.text}</p>
          {outcome.later.count > 0 && <PaidLater count={outcome.later.count} own={outcome.later.own} done />}
        </div>
      )}
      <Errors messages={[takeError]} />
      {error !== undefined && (
        <>
          <Errors messages={[error]} />
          <button type="button" onClick={reload}>Try again</button>
        </>
      )}
      {error === undefined && !data && <Loading />}
      {error === undefined && data && data.content.length === 0 && (
        <p className="empty">{page > 0 ? 'No snapshots on this page.' : 'No snapshots yet.'}</p>
      )}
      {error === undefined && data && data.content.length > 0 && (
        <>
          <ol className="snapshot-list" aria-busy={loading}>
            {data.content.map((s) => (
              <li key={s.id} className="snapshot-row">
                <div className="snapshot-facts">
                  <strong>{s.name}</strong>
                  <span className="badge">{kindLabel(s.kind)}</span>
                  <span className="muted small">
                    {formatInZone(s.createdAt, me.timeZone)}
                    {family && <> · taken by {takerName(s.createdBy)}</>}
                  </span>
                </div>
                <button type="button" disabled={restoring?.id === s.id}
                  onClick={() => { setOutcome(undefined); setRestoring(s) }}>Restore…</button>
                {restoring?.id === s.id && (
                  <RestoreFlow kind={scope.kind} ledgerId={family ? scope.ledgerId : null} snapshot={s}
                    onClose={() => setRestoring(undefined)} onRestored={done} />
                )}
              </li>
            ))}
          </ol>
          {data.totalPages > 1 && (
            <nav className="pager" aria-label={`Pages of ${title}`}>
              <button type="button" disabled={page === 0} onClick={() => go(page - 1)}>← Newer</button>
              <span>{page * data.size + 1}–{page * data.size + data.content.length} of {data.total}</span>
              <button type="button" disabled={page + 1 >= data.totalPages} onClick={() => go(page + 1)}>Older →</button>
            </nav>
          )}
        </>
      )}
      {error === undefined && data && data.content.length === 0 && page > 0 && (
        <button type="button" onClick={() => go(0)}>Back to the first page</button>
      )}
    </section>
  )
}

type Step = 'preview' | 'confirm'

/** A refusal in words, with Accept for pending changes, which previews again after it. */
function Refusal({ ledgerId, failure, accept }: { ledgerId: number | null; failure: Error; accept: () => Promise<number> }) {
  if (failure instanceof ApiError && failure.status === 404) return <Errors messages={[NOT_FOUND_TEXT]} />
  if (failure instanceof ApiError && failure.code === PENDING_CODE && ledgerId !== null) {
    return (
      <>
        <PendingOffer failure={failure} accept={accept} />
        <p><Link to={`/family/${ledgerId}`}>Open the family budget to see what is waiting</Link></p>
      </>
    )
  }
  if (failure instanceof ApiError && failure.code === ACCEPTANCE_OFF) return <Errors messages={[ACCEPTANCE_OFF_TEXT]} />
  if (failure instanceof ApiError && failure.code === MEMBER_NOT_ACTIVE) return <Errors messages={[MEMBER_NOT_ACTIVE_TEXT]} />
  if (failure instanceof ApiError && failure.status === 422) {
    return (
      <div className="error-box" role="alert">
        <p>{BLOCKED_TEXT}</p>
        <ul>{(failure.violations.length ? failure.violations : [failure.message]).map((v, i) => <li key={i}>{blockerText('', v)}</li>)}</ul>
      </div>
    )
  }
  return <Errors messages={[failure.message]} />
}

/** "n … payments will move…" (or "moved…" after the restore, `done`) with a link to that account's entries. */
function PaidLater({ count, own, done = false }: { count: number; own: boolean; done?: boolean }) {
  const accounts = useApi<Account[]>('/accounts')
  const account = accounts.data?.find((a) => a.code === PAID_LATER_CODE)
  const to = account ? `/entries?accountId=${account.id}&period=all` : '/accounts'
  return (
    <p className="notice paid-later">
      {paidLaterText(count, own, done)} <Link to={to}>See ‘{PAID_LATER_NAME}’</Link>
    </p>
  )
}

/**
 * The restore of one snapshot: its preview, asked once when it opens (and again only on a refusal, an Accept or a
 * stale write), a confirmation, the write. Keyed on primitives, so a re-render of the page sends no new preview.
 */
function RestoreFlow({ kind, ledgerId, snapshot, onClose, onRestored }: {
  kind: SnapshotScope['kind']
  ledgerId: number | null
  snapshot: Snapshot
  onClose: () => void
  onRestored: (outcome: Outcome) => void
}) {
  const scope = useMemo<SnapshotScope>(() => (kind === 'family' && ledgerId !== null
    ? { kind: 'family', ledgerId } : { kind: 'book' }), [kind, ledgerId])
  const [step, setStep] = useState<Step>('preview')
  const [preview, setPreview] = useState<Preview>()
  const [failure, setFailure] = useState<Error>()
  const [busy, setBusy] = useState(false)
  const [stale, setStale] = useState(false)

  const ask = useCallback(async (): Promise<Preview | undefined> => {
    setBusy(true)
    setFailure(undefined)
    try {
      const answer = await api<unknown>(previewPath(scope, snapshot.id), 'POST')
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
  }, [scope, snapshot.id])

  useEffect(() => { void ask() }, [ask])

  const restore = async () => {
    if (!preview) return
    setBusy(true)
    setFailure(undefined)
    try {
      const answer = await api<RestoreResult>(restorePath(scope, snapshot.id), 'POST', restoreBody(preview))
      // The count frozen with the outcome: a family restore's from its answer, a book restore's from the preview.
      onRestored({ text: restoredText(snapshot.name, changedCount(answer)), later: restoredPaymentLater(preview, answer) })
    } catch (e) {
      if (e instanceof ApiError && e.status === 409 && e.code === PENDING_CODE && ledgerId === null) {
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
    const accepted = await acceptLedger(id)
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
  // Each budget with changes waiting for the user: the family snapshot's own, or each of the book preview's.
  const pendingIn = blockers.filter((b) => b.blocker.reason === PENDING_CODE)
    .map((b) => b.budget ?? (ledgerId !== null ? { ledgerId, name: '' } : undefined))
    .filter((b): b is { ledgerId: number; name: string } => b !== undefined)
  return (
    <div className="restore-flow" role="region" aria-label={`Restore “${snapshot.name}”`}>
      {stale && <p className="notice" role="status">{STALE_TEXT}</p>}
      {busy && !preview && <Loading what="the preview" />}
      {failure && <Refusal ledgerId={ledgerId} failure={failure} accept={() => acceptThen(ledgerId!)} />}
      {preview && step === 'preview' && (
        <>
          <h4>What the restore does</h4>
          {lines.length === 0 && budgets.length === 0 && <p>Everything is already as in this snapshot.</p>}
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
          {skipped.map((s) => <p key={s.ledgerId} className="muted">“{s.name}”: {blockerText(s.reason, s.message)}</p>)}
          {later.count > 0 && <PaidLater count={later.count} own={later.own} />}
          {blockers.length > 0 && (
            <div className="error-box" role="alert">
              <p>{BLOCKED_TEXT}</p>
              <ul>{blockers.map((b, i) => <li key={i}>{blockerText(b.blocker.reason, b.blocker.message, b.budget?.name)}</li>)}</ul>
            </div>
          )}
          {pendingIn.map((b) => (
            <PendingBlocker key={b.ledgerId} ledgerId={b.ledgerId} name={b.name} accept={() => acceptThen(b.ledgerId)} />
          ))}
          <div className="actions">
            {preview.restorable && (
              <button type="button" className="primary" disabled={busy} onClick={() => setStep('confirm')}>Continue</button>
            )}
            <button type="button" onClick={onClose}>Cancel</button>
          </div>
        </>
      )}
      {preview && step === 'confirm' && (
        <>
          <h4>Restore “{snapshot.name}”?</h4>
          <p>{SAFETY_TEXT}</p>
          {kind === 'family' && <p>{FAMILY_CONFIRM_TEXT}</p>}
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
