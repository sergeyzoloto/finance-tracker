import { changedCount, type RestoreResult } from './snapshots'

// One record's version restore without React (SNAP-UI-2): its paths, its sentences, the deleted records' answer.

/** The record kinds a version restore is offered for. */
export type RestorableKind = 'ENTRY' | 'ACCOUNT' | 'CATEGORY' | 'COUNTERPARTY' | 'FAMILY_RECORD'

/** The flow's own sentences: a snapshot's or a version's. */
export interface FlowTexts {
  notFound: string
  acceptanceOff: string
  memberNotActive: string
  blocked: string
  nothing: string
  confirmTitle: string
  /** Said in the confirmation of a family restore; none for a personal one. */
  confirmFamily?: string
}

const versionPath = (kind: RestorableKind, id: number, seq: number) => `/history/${kind}/${id}/versions/${seq}`
export const versionPreviewPath = (kind: RestorableKind, id: number, seq: number) => `${versionPath(kind, id, seq)}/restore-preview`
export const versionRestorePath = (kind: RestorableKind, id: number, seq: number) => `${versionPath(kind, id, seq)}/restore`

export const VERSION_CONFIRM_FAMILY = 'The other members will receive the change to Accept.'

export const VERSION_TEXTS: FlowTexts = {
  notFound: 'This version can’t be found. The record may belong to a family budget you are no longer a member of. Reload the page.',
  acceptanceOff: 'This family budget’s records can’t be restored to an earlier version here.',
  memberNotActive: 'This version names a member who is no longer in the family budget, so it can’t be restored.',
  blocked: 'This version can’t be restored now:',
  nothing: 'The record is already as in this version.',
  confirmTitle: 'Restore this version?',
  confirmFamily: VERSION_CONFIRM_FAMILY,
}

/** "Restored this version: 1 record changed." */
export const versionRestoredText = (what: string, result: RestoreResult) => {
  const n = changedCount(result)
  return `Restored ${what}: ${n} ${n === 1 ? 'record' : 'records'} changed.`
}

/** The restorer's own payments the restore moved to "paid later": each family budget's `ownPaymentLater` of the answer. */
export const versionPaymentLater = (result: RestoreResult): { count: number; own: boolean } =>
  ({ count: (result.families ?? []).reduce((n, f) => n + (f.ownPaymentLater ?? 0), 0), own: true })

/** Whether a version's restore is offered: not the newest version (what the record is now), not a removal. */
export const restorable = (op: string, newest: boolean) => !newest && op !== 'DELETE' && op !== 'ARCHIVE'

/** A record its user deleted or a restore removed (`GET /api/history/archived`). */
export interface DeletedRecord {
  type: RestorableKind
  id: number
  seq: number
  revision: number
  at: string
  label: string
  ledgerId?: number
  op: string
  /** Whether a restore removed it (an ARCHIVE, or a DELETE a restore wrote). */
  byRestore: boolean
  restoreSeq: number
  imported?: boolean
}

export interface DeletedPage { content: DeletedRecord[]; page: number; size: number; total: number; totalPages: number }

export const DELETED_PAGE_SIZE = 20
/** The URL parameter of the deleted records' page. */
export const DELETED_PAGE_KEY = 'deleted-page'
export const deletedPath = (page: number) => `/history/archived?page=${page}&size=${DELETED_PAGE_SIZE}`

export const isDeletedPage = (a: unknown): a is DeletedPage => {
  const p = a as DeletedPage | null
  return !!p && Array.isArray(p.content) && typeof p.page === 'number' && typeof p.totalPages === 'number'
    && p.content.every((r) => typeof r.id === 'number' && typeof r.restoreSeq === 'number' && typeof r.label === 'string')
}

export const IMPORTED_NOTE = 'This row came from your Excel import: the next import may bring it back or overwrite it.'

/** How a record left: deleted by its user, or removed by a restore. */
export const removedLabel = (record: Pick<DeletedRecord, 'op' | 'byRestore'>) =>
  (record.byRestore || record.op === 'ARCHIVE' ? 'Removed by a restore' : 'Deleted')
