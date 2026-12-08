import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import { useSearchParams } from 'react-router'
import { api, errorMessage, familyLedgersOn, useApi, type FamilyLedger } from './api'
import { Errors, Field, Loading } from './components'
import { useMe } from './me'
import {
  DELETED_PAGE_KEY, deletedPath, IMPORTED_NOTE, isDeletedPage, removedLabel, type DeletedPage, type DeletedRecord,
} from './recordRestore'
import { OutcomeLines, RestoreFlow, VersionRestore, type Outcome } from './RestoreFlow'
import {
  ACCEPTANCE_OFF_TEXT, BLOCKED_TEXT, changedCount, createPath, FAMILY_CONFIRM_TEXT, formatInZone, kindLabel, listPath,
  MEMBER_NOT_ACTIVE_TEXT, NOT_FOUND_TEXT, pageKey, pageParam, previewPath, restoredPaymentLater, restoredText,
  restorePath, takerName, type Snapshot, type SnapshotPage, type SnapshotScope,
} from './snapshots'

const isSnapshotPage = (a: unknown): a is SnapshotPage => {
  const p = a as SnapshotPage | null
  return !!p && Array.isArray(p.content) && typeof p.page === 'number' && typeof p.totalPages === 'number'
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
      <DeletedRecords families={sorted} generation={generation} onRestored={restored} />
    </section>
  )
}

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
      {outcome && <OutcomeLines outcome={outcome} />}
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
                  <RestoreFlow label={`Restore “${s.name}”`} previewUrl={previewPath(scope, s.id)}
                    restoreUrl={restorePath(scope, s.id)} ledgerId={family ? scope.ledgerId : null} book={!family}
                    texts={{
                      notFound: NOT_FOUND_TEXT, acceptanceOff: ACCEPTANCE_OFF_TEXT, memberNotActive: MEMBER_NOT_ACTIVE_TEXT,
                      blocked: BLOCKED_TEXT, nothing: 'Everything is already as in this snapshot.',
                      confirmTitle: `Restore “${s.name}”?`, ...(family ? { confirmFamily: FAMILY_CONFIRM_TEXT } : {}),
                    }}
                    outcome={(preview, result) => ({
                      // The count frozen with the outcome: a family restore's from its answer, a book restore's from the preview.
                      text: restoredText(s.name, changedCount(result)), later: restoredPaymentLater(preview, result),
                    })}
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

/** One group of the deleted records: the book's, or one family budget's. */
interface Group { key: string; title: string; ledgerId: number | null; items: DeletedRecord[] }

/**
 * The records deleted by their user or removed by a restore, newest first, a page of them at a time (the page in the
 * URL), grouped on the page into the book's and each family budget's; each restored to its last version before.
 */
function DeletedRecords({ families, generation, onRestored }: {
  families: FamilyLedger[]
  generation: number
  onRestored: () => void
}) {
  const { me } = useMe()
  const familyOn = familyLedgersOn(me)
  const [params, setParams] = useSearchParams()
  const page = pageParam(params.get(DELETED_PAGE_KEY))
  const { data, error, loading, reload } = useApi<DeletedPage>(deletedPath(page), isDeletedPage)
  const go = useCallback((to: number) => setParams((current) => {
    const next = new URLSearchParams(current)
    if (to === 0) next.delete(DELETED_PAGE_KEY)
    else next.set(DELETED_PAGE_KEY, String(to))
    return next
  }), [setParams])
  const seen = useRef(generation)
  // Set when this section's own restore moves to the first page: that move loads it, the generation must not again.
  const moving = useRef(false)
  useEffect(() => {
    if (seen.current === generation) return
    seen.current = generation
    if (moving.current) {
      moving.current = false
      return
    }
    reload()
  }, [generation, reload])
  const [restoring, setRestoring] = useState<string>()
  const [outcome, setOutcome] = useState<Outcome>()

  const items = (data?.content ?? []).filter((r) => familyOn || r.ledgerId === undefined || r.ledgerId === null)
  const groups: Group[] = []
  const book = items.filter((r) => r.ledgerId === undefined || r.ledgerId === null)
  if (book.length > 0) groups.push({ key: 'book', title: 'My book', ledgerId: null, items: book })
  const ids = [...new Set(items.filter((r) => typeof r.ledgerId === 'number').map((r) => r.ledgerId as number))]
  const named = (id: number) => families.find((f) => f.id === id)?.name ?? 'Family budget'
  ids.sort((a, b) => named(a).localeCompare(named(b)))
  for (const id of ids) {
    groups.push({ key: `family-${id}`, title: named(id), ledgerId: id, items: items.filter((r) => r.ledgerId === id) })
  }

  const done = (result: Outcome) => {
    setOutcome(result)
    setRestoring(undefined)
    if (page !== 0) {
      moving.current = true
      go(0)
    }
    onRestored()
  }

  return (
    <section className="snapshot-section" aria-labelledby="deleted-records">
      <h3 id="deleted-records">Deleted records</h3>
      <p className="muted small">Records you deleted, or that a restore removed. Restoring one brings back its last version.</p>
      {outcome && <OutcomeLines outcome={outcome} />}
      {error !== undefined && (
        <>
          <Errors messages={[error]} />
          <button type="button" onClick={reload}>Try again</button>
        </>
      )}
      {error === undefined && !data && <Loading />}
      {error === undefined && data && items.length === 0 && (
        <p className="empty">{page > 0 ? 'No deleted records on this page.' : 'No deleted records.'}</p>
      )}
      {error === undefined && data && groups.map((g) => (
        <div key={g.key} className="deleted-group">
          <h4>{g.title}</h4>
          <ol className="snapshot-list" aria-busy={loading} aria-label={`Deleted records of ${g.title}`}>
            {g.items.map((r) => {
              const key = `${r.type}:${r.id}`
              return (
                <li key={key} className="snapshot-row">
                  <div className="snapshot-facts">
                    <strong>{r.label}</strong>
                    <span className="badge">{removedLabel(r)}</span>
                    <span className="muted small">{formatInZone(r.at, me.timeZone)}</span>
                  </div>
                  {r.imported && <p className="notice small">{IMPORTED_NOTE}</p>}
                  <button type="button" disabled={restoring === key}
                    onClick={() => { setOutcome(undefined); setRestoring(key) }}>Restore…</button>
                  {restoring === key && (
                    <VersionRestore kind={r.type} id={r.id} seq={r.restoreSeq} what={r.label} title={`Restore ${r.label}?`}
                      ledgerId={g.ledgerId} onClose={() => setRestoring(undefined)} onRestored={done} />
                  )}
                </li>
              )
            })}
          </ol>
        </div>
      ))}
      {error === undefined && data && data.totalPages > 1 && (
        <nav className="pager" aria-label="Pages of deleted records">
          <button type="button" disabled={page === 0} onClick={() => go(page - 1)}>← Newer</button>
          <span>{page * data.size + 1}–{page * data.size + data.content.length} of {data.total}</span>
          <button type="button" disabled={page + 1 >= data.totalPages} onClick={() => go(page + 1)}>Older →</button>
        </nav>
      )}
      {error === undefined && data && data.content.length === 0 && page > 0 && (
        <button type="button" onClick={() => go(0)}>Back to the first page</button>
      )}
    </section>
  )
}
