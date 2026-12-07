import { chosenDay } from './dates'
import { formatInstant } from './api'

// The History page without React (SNAP-UI-1): the snapshot answers' shapes, their paths, the labels and the sentences
// of the restore flow. Nothing here reads a clock; an instant is shown in the user's zone and date format.

/** Whose snapshots: the user's own book, or one family budget's. */
export type SnapshotScope = { kind: 'book' } | { kind: 'family'; ledgerId: number }

export interface SnapshotActor { kind: string; memberId: number | null; name: string | null }

export interface Snapshot {
  id: number
  name: string
  kind: string
  revision: number
  createdAt: string
  createdBy: SnapshotActor | null
}

export interface SnapshotPage { content: Snapshot[]; page: number; size: number; total: number; totalPages: number }

export interface Blocker { recordType: string | null; recordId: number | null; reason: string; message: string }

/** One family budget of a book snapshot's preview. */
export interface BudgetPreview {
  ledgerId: number
  name: string
  counts: Record<string, number>
  paymentLater: number
  blockers: Blocker[]
}

export interface SkippedBudget { ledgerId: number; name: string; reason: string; message: string }

/** A book snapshot's preview (`RestorePlanner.Preview`). */
export interface BookPreview {
  kind: string
  atRevision: number
  restorable: boolean
  counts: Record<string, number>
  blockers: Blocker[]
  atRevisions?: Record<string, number>
  families?: BudgetPreview[]
  skippedBudgets?: SkippedBudget[]
}

/** A family snapshot's preview (`FamilySnapshotPreview`); `revision` is what the restore sends back. */
export interface FamilyPreview {
  kind: string
  ledgerId: number
  name: string
  revision: number
  restorable: boolean
  counts: Record<string, number>
  ownPaymentLater?: number
  blockers: Blocker[]
}

export type Preview = BookPreview | FamilyPreview

export interface RestoreResult {
  runId: number
  revision: number
  beforeSnapshotId?: number
  counts: Record<string, number>
  families?: { ledgerId: number; counts: Record<string, number>; ownPaymentLater?: number }[]
  /** A family snapshot's restore: how many of the user's own payments it moved to "paid later" (only above 0). */
  ownPaymentLater?: number
}

/** Snapshots per page. */
export const SNAPSHOT_PAGE_SIZE = 20

const base = (scope: SnapshotScope) =>
  scope.kind === 'book' ? '/snapshots' : `/family-ledgers/${scope.ledgerId}/snapshots`

export const listPath = (scope: SnapshotScope, page: number) => `${base(scope)}?page=${page}&size=${SNAPSHOT_PAGE_SIZE}`
export const createPath = base
export const previewPath = (scope: SnapshotScope, id: number) => `${base(scope)}/${id}/restore-preview`
export const restorePath = (scope: SnapshotScope, id: number) => `${base(scope)}/${id}/restore`

/** The URL parameter of a section's page: `page` for the book, `page-<id>` for a family budget. */
export const pageKey = (scope: SnapshotScope) => (scope.kind === 'book' ? 'page' : `page-${scope.ledgerId}`)

/** A page number from the URL: a whole number from 0, anything else 0. */
export const pageParam = (value: string | null) => {
  const n = Number(value)
  return value !== null && Number.isInteger(n) && n >= 0 ? n : 0
}

export const KIND_LABELS: Record<string, string> = {
  MANUAL: 'Taken by hand',
  BEFORE_RESTORE: 'Before a restore',
  BEFORE_IMPORT: 'Before an import',
}

export const kindLabel = (kind: string) => KIND_LABELS[kind] ?? 'Snapshot'

/** Who took a family snapshot; a member with no name left is a former one. */
export const takerName = (actor: SnapshotActor | null) => actor?.name || 'Former member'

/** What the restore body carries: each ledger's revision for the book, the budget's revision for a family budget. */
export function restoreBody(preview: Preview): { atRevision: number; atRevisions?: Record<string, number> } {
  if ('revision' in preview) return { atRevision: preview.revision }
  return { atRevision: preview.atRevision, ...(preview.atRevisions ? { atRevisions: preview.atRevisions } : {}) }
}

/**
 * An instant in the user's time zone, its day in the user's date format: "30.09.2026, 22:00"-like. A zone the browser
 * doesn't know shows the instant as the browser's own.
 */
export function formatInZone(instant: string, zone: string | null | undefined): string {
  const at = new Date(instant)
  if (!zone) return formatInstant(instant)
  try {
    const iso = new Intl.DateTimeFormat('en-CA', { timeZone: zone, year: 'numeric', month: '2-digit', day: '2-digit' }).format(at)
    const day = chosenDay(iso)
    return day === undefined
      ? at.toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short', timeZone: zone })
      : `${day}, ${at.toLocaleTimeString(undefined, { timeStyle: 'short', timeZone: zone })}`
  } catch {
    return formatInstant(instant)
  }
}

/** What a restore does to records, in words, by outcome. */
export const OUTCOME_LABELS: [string, string][] = [
  ['RESTORED', 'Put back as they were'],
  ['RETURNED', 'Brought back'],
  ['DELETED', 'Removed'],
  ['ARCHIVED', 'Archived'],
  ['KEPT', 'Kept as they are, still in use'],
  ['KEPT_OTHER_MEMBER', 'Kept as another member changed them'],
  ['UNCHANGED', 'Already as in the snapshot'],
]

/** The outcomes that write a record. */
export const WRITTEN = ['RESTORED', 'RETURNED', 'DELETED', 'ARCHIVED']

/** "Removed: 1" per outcome with a count above 0. */
export const countLines = (counts: Record<string, number>): string[] =>
  OUTCOME_LABELS.filter(([outcome]) => (counts[outcome] ?? 0) > 0).map(([outcome, label]) => `${label}: ${counts[outcome]}`)

/** How many records a restore changed, the book's and every family budget's. */
export function changedCount(result: RestoreResult): number {
  const of = (counts: Record<string, number>) => WRITTEN.reduce((n, outcome) => n + (counts[outcome] ?? 0), 0)
  return of(result.counts) + (result.families ?? []).reduce((n, f) => n + of(f.counts), 0)
}

export const restoredText = (name: string, n: number) =>
  `Restored “${name}”: ${n} ${n === 1 ? 'record' : 'records'} changed.`

/** A blocker with the family budget it is about; none for the book's own or a family snapshot's. */
export interface PlacedBlocker { blocker: Blocker; budget?: { ledgerId: number; name: string } }

/** Every blocker of a preview: the book's, then each family budget's with that budget. */
export const allBlockers = (preview: Preview): PlacedBlocker[] => [
  ...preview.blockers.map((blocker) => ({ blocker })),
  ...('families' in preview && preview.families
    ? preview.families.flatMap((f) => f.blockers.map((blocker) => ({ blocker, budget: { ledgerId: f.ledgerId, name: f.name } })))
    : []),
]

/**
 * The payments the restore moves to "Payments without a specified account": a family snapshot's own count; for a book
 * snapshot its budgets' `paymentLater`, which may count other members' payments too, so it is said without "your".
 */
export const paymentLater = (preview: Preview): { count: number; own: boolean } =>
  'revision' in preview ? { count: preview.ownPaymentLater ?? 0, own: true }
    : { count: (preview.families ?? []).reduce((n, f) => n + (f.paymentLater ?? 0), 0), own: false }

/**
 * The outcome's "paid later" line after the restore: a family snapshot's from the restore's own answer (the count it
 * wrote, the same plan as the confirmed preview's); a book snapshot's as its confirmed preview said it.
 */
export const restoredPaymentLater = (preview: Preview, result: RestoreResult): { count: number; own: boolean } =>
  'revision' in preview ? { count: result.ownPaymentLater ?? 0, own: true } : paymentLater(preview)

export const PAID_LATER_NAME = 'Payments without a specified account'
/** The personal account that holds them (`CrossLedgerWriter.PLACEHOLDER_CODE`). */
export const PAID_LATER_CODE = 'UNSPECIFIED_PAYMENTS'

/**
 * "n … payments will move to …" before the restore (preview, confirmation); "… moved to …" in the outcome after it
 * (`done`, D-1518).
 */
export const paidLaterText = (n: number, own = true, done = false) => {
  const them = n === 1 ? 'it' : 'them'
  const moves = done ? 'moved' : 'will move'
  const place = done ? `place ${them}.` : `place ${them} after the restore.`
  return own
    ? `${n} of your payments ${moves} to ‘${PAID_LATER_NAME}’ — ${place}`
    : `${n} ${n === 1 ? 'payment' : 'payments'} in your family budgets ${moves} to ‘${PAID_LATER_NAME}’ — ${place}`
}

export const PENDING_CODE = 'FAMILY_PENDING_CHANGES'
export const ACCEPTANCE_OFF = 'FAMILY_ACCEPTANCE_OFF'
export const MEMBER_NOT_ACTIVE = 'FAMILY_MEMBER_NOT_ACTIVE'
export const STALE = 'RESTORE_STALE'

export const ACCEPTANCE_OFF_TEXT = 'Restoring a family budget’s snapshot is not available yet. You can still take snapshots and preview a restore.'
export const MEMBER_NOT_ACTIVE_TEXT =
  'Some records in this snapshot belong to a member who is no longer in the family budget, so it can’t be restored.'
export const PENDING_TEXT = 'Other members’ changes are waiting for you in this family budget. Accept them first, then preview again.'
export const NOT_FOUND_TEXT =
  'This snapshot can’t be found. It may belong to a family budget you are no longer a member of. Reload the page.'
export const STALE_TEXT =
  'Your data changed after the preview, so nothing was restored. The preview below is new: check it and confirm again.'
export const BLOCKED_TEXT = 'This snapshot can’t be restored now:'

/** The pending-changes blocker, naming the budget where the book's preview has several. */
export const pendingText = (budget?: string) => budget === undefined ? PENDING_TEXT
  : `Other members’ changes are waiting for you in the family budget “${budget}”. Accept them first, then preview again.`

/** A refusal's or a blocker's sentence by its code; another code says the server's own message. */
export function blockerText(reason: string, message: string, budget?: string): string {
  if (reason === ACCEPTANCE_OFF) return ACCEPTANCE_OFF_TEXT
  if (reason === MEMBER_NOT_ACTIVE) return MEMBER_NOT_ACTIVE_TEXT
  if (reason === PENDING_CODE) return pendingText(budget)
  const text = message.trim()
  return text === '' ? 'A record can’t be restored.' : text.charAt(0).toUpperCase() + text.slice(1) + (/[.!?]$/.test(text) ? '' : '.')
}

export const SAFETY_TEXT =
  'Nothing is lost: a snapshot of how things are now (“Before a restore”) is taken automatically first, so you can go back.'
export const FAMILY_CONFIRM_TEXT = 'The other members will receive the changes to Accept.'
