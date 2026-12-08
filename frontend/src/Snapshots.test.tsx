import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { FamilyLedger, Me } from './api'
import { setDateFormat } from './dates'
import Snapshots from './Snapshots'
import {
  ACCEPTANCE_OFF_TEXT, FAMILY_CONFIRM_TEXT, formatInZone, MEMBER_NOT_ACTIVE_TEXT, NOT_FOUND_TEXT, PENDING_TEXT,
  SAFETY_TEXT, STALE_TEXT, type Snapshot,
} from './snapshots'
import { TEST_ME, WithMe } from './testMe'

// The History page (SNAP-UI-1): lists, paging, labels, taking a snapshot, and the restore flow's every state.

type Answer = { status: number; body?: unknown }
type Handler = Answer | ((body: unknown) => Answer)
let calls: { url: string; method: string; body: unknown }[] = []

const DELETED = (p = 0) => `GET /api/history/archived?page=${p}&size=20`
const noDeleted: Answer = { status: 200, body: { content: [], page: 0, size: 20, total: 0, totalPages: 0 } }

/** Answers by method and path; the deleted records' first page is empty unless the test answers it. */
function stubApi(given: Record<string, Handler>) {
  const answers = { [DELETED()]: noDeleted, ...given }
  calls = []
  vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
    const method = init?.method ?? 'GET'
    const body = typeof init?.body === 'string' ? JSON.parse(init.body) : undefined
    calls.push({ url, method, body })
    const found = answers[`${method} ${url}`]
    const answer = typeof found === 'function' ? found(body) : found ?? { status: 404, body: { status: 404, detail: 'Not found' } }
    return new Response(answer.body === undefined ? null : JSON.stringify(answer.body), {
      status: answer.status, headers: { 'Content-Type': answer.status >= 400 ? 'application/problem+json' : 'application/json' },
    })
  }))
}

afterEach(() => {
  cleanup()
  setDateFormat(null)
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

const home: FamilyLedger = {
  id: 7, name: 'Home', baseCurrency: 'EUR', splitRule: 'EQUAL', role: 'OWNER', memberId: 70,
  createdAt: '2026-09-01T10:00:00Z', startDate: '2026-09-01',
}
const snap = (id: number, extra: Partial<Snapshot> = {}): Snapshot => ({
  id, name: `Snap ${id}`, kind: 'MANUAL', revision: id, createdAt: '2026-09-30T10:00:00Z', createdBy: null, ...extra,
})
const list = (content: Snapshot[], page = 0, totalPages = 1, total = content.length): Answer =>
  ({ status: 200, body: { content, page, size: 20, total, totalPages } })
const BOOK = (p = 0) => `GET /api/snapshots?page=${p}&size=20`
const FAM = (p = 0) => `GET /api/family-ledgers/7/snapshots?page=${p}&size=20`

const bookPreview = (extra: object = {}) => ({
  status: 200, body: {
    kind: 'SNAPSHOT', atRevision: 9, targetRevision: 3, restorable: true, counts: { RESTORED: 2, DELETED: 1, UNCHANGED: 0 },
    items: {}, blockers: [], atRevisions: { 1: 9 }, ...extra,
  },
})
const familyPreview = (extra: object = {}) => ({
  status: 200, body: {
    kind: 'SNAPSHOT', ledgerId: 7, name: 'Home', revision: 12, targetRevision: 4, restorable: true,
    counts: { RESTORED: 1 }, items: {}, recalculated: 0, blockers: [], ...extra,
  },
})
const problem = (status: number, extra: object = {}): Answer => ({ status, body: { status, detail: 'Refused', ...extra } })

function Where() {
  const l = useLocation()
  return <p data-testid="where">{l.search}</p>
}

function renderPage(families: FamilyLedger[] | null = null, path = '/history', me: Me = TEST_ME, onRestored = () => {}) {
  return render(
    <WithMe me={me}>
      <MemoryRouter initialEntries={[path]}>
        <Routes><Route path="/history" element={<><Snapshots families={families} onRestored={onRestored} /><Where /></>} /></Routes>
      </MemoryRouter>
    </WithMe>,
  )
}

const section = (name: string) => screen.getByRole('region', { name })
const rowOf = (name: string) => screen.getByText(name).closest('li')!

describe('the History page lists', () => {
  it('shows the book’s snapshots with readable kinds and dates, and no family section with family budgets off', async () => {
    stubApi({ [BOOK()]: list([snap(3, { kind: 'BEFORE_RESTORE' }), snap(2, { kind: 'BEFORE_IMPORT' }), snap(1)]) })
    renderPage(null)
    expect(await screen.findByText('Snap 3')).toBeTruthy()
    expect(screen.getByRole('heading', { name: 'History' })).toBeTruthy()
    expect(within(rowOf('Snap 3')).getByText('Before a restore')).toBeTruthy()
    expect(within(rowOf('Snap 2')).getByText('Before an import')).toBeTruthy()
    expect(within(rowOf('Snap 1')).getByText('Taken by hand')).toBeTruthy()
    expect(screen.getAllByText('Sep 30, 2026, 10:00 AM')).toHaveLength(3)
    expect(screen.queryByText(/taken by/)).toBeNull()
    expect(calls.every((c) => !c.url.includes('family-ledgers'))).toBe(true)
  })

  it('shows one section per family budget, with who took each snapshot', async () => {
    stubApi({
      [BOOK()]: list([]),
      [FAM()]: list([snap(5, { createdBy: { kind: 'MEMBER', memberId: 71, name: 'Boris' } }), snap(4, { createdBy: { kind: 'MEMBER', memberId: 72, name: null } })]),
    })
    renderPage([home])
    expect(await within(section('Home')).findByText('Snap 5')).toBeTruthy()
    expect(within(section('My book')).getByText('No snapshots yet.')).toBeTruthy()
    expect(within(rowOf('Snap 5')).getByText(/taken by Boris/)).toBeTruthy()
    expect(within(rowOf('Snap 4')).getByText(/taken by Former member/)).toBeTruthy()
  })

  it('pages each section through the URL', async () => {
    stubApi({ [BOOK()]: list([snap(30)], 0, 2, 21), [BOOK(1)]: list([snap(1)], 1, 2, 21) })
    renderPage(null)
    await screen.findByText('Snap 30')
    expect(screen.getByText('1–1 of 21')).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Older →' }))
    expect(await screen.findByText('Snap 1')).toBeTruthy()
    expect(screen.getByTestId('where').textContent).toBe('?page=1')
    fireEvent.click(screen.getByRole('button', { name: '← Newer' }))
    expect(await screen.findByText('Snap 30')).toBeTruthy()
    expect(screen.getByTestId('where').textContent).toBe('')
  })

  it('opens a family section’s page from the URL', async () => {
    stubApi({ [BOOK()]: list([]), [FAM(2)]: list([snap(9)], 2, 3, 41) })
    renderPage([home], '/history?page-7=2')
    expect(await within(section('Home')).findByText('Snap 9')).toBeTruthy()
  })

  it('shows dates in the user’s zone and date format', async () => {
    setDateFormat('DD.MM.YYYY')
    stubApi({ [BOOK()]: list([snap(1, { createdAt: '2026-09-30T22:30:00Z' })]) })
    renderPage(null, '/history', { ...TEST_ME, timeZone: 'Europe/Amsterdam', dateFormat: 'DD.MM.YYYY' })
    expect(await screen.findByText('01.10.2026, 12:30 AM')).toBeTruthy()
    expect(formatInZone('2026-09-30T22:30:00Z', 'Pacific/Kiritimati')).toBe('01.10.2026, 12:30 PM')
  })
})

describe('taking a snapshot', () => {
  it('sends the typed name, says so and lists it', async () => {
    let made = false
    stubApi({
      [BOOK()]: () => list(made ? [snap(2, { name: 'Before cleanup' })] : []),
      'POST /api/snapshots': () => { made = true; return { status: 201, body: snap(2, { name: 'Before cleanup' }) } },
    })
    renderPage(null)
    await screen.findByText('No snapshots yet.')
    fireEvent.change(screen.getByLabelText(/Name \(optional\)/), { target: { value: '  Before cleanup ' } })
    fireEvent.click(screen.getByRole('button', { name: 'Take snapshot' }))
    expect(await screen.findByText('Snapshot “Before cleanup” taken.')).toBeTruthy()
    expect(await screen.findByText('Before cleanup')).toBeTruthy()
    expect(calls.find((c) => c.method === 'POST')!.body).toEqual({ name: 'Before cleanup' })
  })

  it('sends no body without a name, for a family budget too', async () => {
    stubApi({
      [BOOK()]: list([]), [FAM()]: list([]),
      'POST /api/family-ledgers/7/snapshots': { status: 201, body: snap(3, { name: 'Snapshot 2026-09-30 10:00' }) },
    })
    renderPage([home])
    await within(section('Home')).findByText('No snapshots yet.')
    fireEvent.click(within(section('Home')).getByRole('button', { name: 'Take snapshot' }))
    expect(await screen.findByText('Snapshot “Snapshot 2026-09-30 10:00” taken.')).toBeTruthy()
    const post = calls.find((c) => c.method === 'POST')!
    expect(post.url).toBe('/api/family-ledgers/7/snapshots')
    expect(post.body).toBeUndefined()
  })

  it('shows a refusal', async () => {
    stubApi({ [BOOK()]: list([]), 'POST /api/snapshots': problem(409, { detail: 'You have 1,000 snapshots' }) })
    renderPage(null)
    await screen.findByText('No snapshots yet.')
    fireEvent.click(screen.getByRole('button', { name: 'Take snapshot' }))
    expect((await screen.findByRole('alert')).textContent).toContain('You have 1,000 snapshots')
  })
})

async function openRestore(answers: Record<string, Handler>, families: FamilyLedger[] | null = null, onRestored = () => {}) {
  stubApi(answers)
  renderPage(families, '/history', TEST_ME, onRestored)
  const row = await screen.findByText('Snap 1')
  fireEvent.click(within(row.closest('li')!).getByRole('button', { name: 'Restore…' }))
  return screen.findByRole('region', { name: 'Restore “Snap 1”' })
}

describe('the restore preview', () => {
  it('says what the restore does, and no paid-later line without one', async () => {
    const flow = await openRestore({ [BOOK()]: list([snap(1)]), 'POST /api/snapshots/1/restore-preview': bookPreview() })
    expect(await within(flow).findByText('Put back as they were: 2')).toBeTruthy()
    expect(within(flow).getByText('Removed: 1')).toBeTruthy()
    expect(within(flow).queryByText(/Already as in the snapshot/)).toBeNull()
    expect(within(flow).queryByText(/Payments without a specified account/)).toBeNull()
  })

  it('shows the user’s own payments going to “paid later”, with a link to them', async () => {
    const flow = await openRestore({
      [BOOK()]: list([]), [FAM()]: list([snap(1)]),
      'POST /api/family-ledgers/7/snapshots/1/restore-preview': familyPreview({ ownPaymentLater: 2 }),
      'GET /api/accounts': { status: 200, body: [{ id: 44, code: 'UNSPECIFIED_PAYMENTS', name: 'Payments without a specified account', type: 'ASSET', defaultCurrency: null, requiresCounterparty: false, system: true, archived: false }] },
    }, [home])
    expect(await within(flow).findByText(/2 of your payments will move to ‘Payments without a specified account’ — place them after the restore/)).toBeTruthy()
    await waitFor(() => expect(within(flow).getByRole('link', { name: /See/ }).getAttribute('href')).toBe('/entries?accountId=44&period=all'))
  })

  it('counts a book restore’s own paid-later payments over its family budgets', async () => {
    const flow = await openRestore({
      [BOOK()]: list([snap(1)]),
      'POST /api/snapshots/1/restore-preview': bookPreview({ families: [{ ledgerId: 7, name: 'Home', counts: { RESTORED: 1 }, items: {}, paymentLater: 1, recalculated: 0, keptOtherMember: [], blockers: [] }], skippedBudgets: [] }),
    })
    expect(await within(flow).findByText(/^1 payment in your family budgets will move to ‘Payments without a specified account’ — place it after the restore\./)).toBeTruthy()
    expect(within(flow).queryByText(/of your payments/)).toBeNull()
    expect(within(flow).getByText('In the family budget “Home”:')).toBeTruthy()
  })

  it('says a book restore’s paid-later payments “will move” until it is written and “moved” after it', async () => {
    const flow = await openRestore({
      [BOOK()]: list([snap(1)]),
      'POST /api/snapshots/1/restore-preview': bookPreview({ families: [{ ledgerId: 7, name: 'Home', counts: { RESTORED: 1 }, items: {}, paymentLater: 2, recalculated: 0, keptOtherMember: [], blockers: [] }], skippedBudgets: [] }),
      'POST /api/snapshots/1/restore': { status: 200, body: { runId: 1, revision: 12, beforeSnapshotId: 2, counts: { RESTORED: 1 }, families: [{ ledgerId: 7, counts: { RESTORED: 1 } }] } },
      'GET /api/accounts': { status: 200, body: [] },
    })
    fireEvent.click(await within(flow).findByRole('button', { name: 'Continue' }))
    expect(within(flow).getByText(/^2 payments in your family budgets will move to ‘Payments without a specified account’ — place them after the restore\./)).toBeTruthy()
    fireEvent.click(within(flow).getByRole('button', { name: 'Restore' }))
    expect(await screen.findByText(/^2 payments in your family budgets moved to ‘Payments without a specified account’ — place them\./)).toBeTruthy()
    expect(screen.queryByText(/will move/)).toBeNull()
  })

  it('shows blockers in plain words and offers no Continue', async () => {
    const flow = await openRestore({
      [BOOK()]: list([snap(1)]),
      'POST /api/snapshots/1/restore-preview': bookPreview({ restorable: false, blockers: [{ recordType: 'ENTRY', recordId: 3, reason: 'MISSING_REFERENCE', message: 'entry 3 uses account 5, which is missing or archived; restore that record first' }] }),
    })
    expect(await within(flow).findByText('Entry 3 uses account 5, which is missing or archived; restore that record first.')).toBeTruthy()
    expect(within(flow).queryByRole('button', { name: 'Continue' })).toBeNull()
  })

  it('offers Accept and the budget for pending changes, and previews again after Accept', async () => {
    let accepted = false
    const flow = await openRestore({
      [BOOK()]: list([]), [FAM()]: list([snap(1)]),
      'POST /api/family-ledgers/7/snapshots/1/restore-preview': () => accepted ? familyPreview()
        : familyPreview({ restorable: false, blockers: [{ recordType: null, recordId: null, reason: 'FAMILY_PENDING_CHANGES', message: 'Accept the 1 pending change in \'Home\' first' }] }),
      'POST /api/family-ledgers/7/accept': () => { accepted = true; return { status: 200, body: { accepted: 1, revision: 13 } } },
    }, [home])
    expect(await within(flow).findByText(PENDING_TEXT)).toBeTruthy()
    expect(within(flow).getByRole('link', { name: 'Open the family budget' }).getAttribute('href')).toBe('/family/7')
    fireEvent.click(within(flow).getByRole('button', { name: 'Accept the changes' }))
    expect(await within(flow).findByRole('button', { name: 'Continue' })).toBeTruthy()
  })

  it('says family restores are not available yet with acceptance off', async () => {
    const flow = await openRestore({
      [BOOK()]: list([]), [FAM()]: list([snap(1)]),
      'POST /api/family-ledgers/7/snapshots/1/restore-preview': familyPreview({ restorable: false, blockers: [{ recordType: null, recordId: null, reason: 'FAMILY_ACCEPTANCE_OFF', message: 'x' }] }),
    }, [home])
    expect(await within(flow).findByText(ACCEPTANCE_OFF_TEXT)).toBeTruthy()
  })

  it('says plainly when a member is no longer active', async () => {
    const flow = await openRestore({
      [BOOK()]: list([]), [FAM()]: list([snap(1)]),
      'POST /api/family-ledgers/7/snapshots/1/restore-preview': familyPreview({ restorable: false, blockers: [{ recordType: null, recordId: null, reason: 'FAMILY_MEMBER_NOT_ACTIVE', message: '2 records of the snapshot name Boris' }] }),
    }, [home])
    expect(await within(flow).findByText(MEMBER_NOT_ACTIVE_TEXT)).toBeTruthy()
  })

  it('says plainly when the snapshot is unknown (404)', async () => {
    const flow = await openRestore({ [BOOK()]: list([snap(1)]) })
    expect(await within(flow).findByText(NOT_FOUND_TEXT)).toBeTruthy()
  })
})

describe('confirming and restoring', () => {
  it('confirms a book restore with the safety note only, then restores with the preview’s revisions', async () => {
    let restored = false
    const onRestored = vi.fn()
    const flow = await openRestore({
      [BOOK()]: () => list(restored ? [snap(2, { kind: 'BEFORE_RESTORE', name: 'Before restoring' }), snap(1)] : [snap(1)]),
      'POST /api/snapshots/1/restore-preview': bookPreview(),
      'POST /api/snapshots/1/restore': () => { restored = true; return { status: 200, body: { runId: 1, revision: 10, beforeSnapshotId: 2, counts: { RESTORED: 2, DELETED: 1, UNCHANGED: 4 } } } },
    }, null, onRestored)
    fireEvent.click(await within(flow).findByRole('button', { name: 'Continue' }))
    expect(within(flow).getByText(SAFETY_TEXT)).toBeTruthy()
    expect(within(flow).queryByText(FAMILY_CONFIRM_TEXT)).toBeNull()
    fireEvent.click(within(flow).getByRole('button', { name: 'Restore' }))
    expect(await screen.findByText('Restored “Snap 1”: 3 records changed.')).toBeTruthy()
    expect(calls.find((c) => c.url === '/api/snapshots/1/restore')!.body).toEqual({ atRevision: 9, atRevisions: { 1: 9 } })
    expect(await screen.findByText('Before restoring')).toBeTruthy()
    expect(onRestored).toHaveBeenCalledTimes(1)
    expect(calls.filter((c) => c.url === '/api/snapshots?page=0&size=20')).toHaveLength(2)
  })

  it('confirms a family restore saying the others will Accept, sends the budget’s revision and shows paid later after it', async () => {
    const flow = await openRestore({
      [BOOK()]: list([]), [FAM()]: list([snap(1)]),
      'POST /api/family-ledgers/7/snapshots/1/restore-preview': familyPreview({ ownPaymentLater: 1 }),
      'POST /api/family-ledgers/7/snapshots/1/restore': { status: 200, body: { runId: 1, revision: 13, beforeSnapshotId: 2, counts: { RESTORED: 1 }, ownPaymentLater: 1 } },
      'GET /api/accounts': { status: 200, body: [] },
    }, [home])
    fireEvent.click(await within(flow).findByRole('button', { name: 'Continue' }))
    expect(within(flow).getByText(SAFETY_TEXT)).toBeTruthy()
    expect(within(flow).getByText(FAMILY_CONFIRM_TEXT)).toBeTruthy()
    fireEvent.click(within(flow).getByRole('button', { name: 'Restore' }))
    expect(await screen.findByText('Restored “Snap 1”: 1 record changed.')).toBeTruthy()
    expect(screen.getByText(/^1 of your payments moved to ‘Payments without a specified account’ — place it\./)).toBeTruthy()
    expect(screen.queryByText(/will move/)).toBeNull()
    expect(screen.getByRole('link', { name: /See/ }).getAttribute('href')).toBe('/accounts')
    expect(screen.queryByRole('region', { name: 'Restore “Snap 1”' })).toBeNull()
    expect(calls.find((c) => c.url.endsWith('/restore'))!.body).toEqual({ atRevision: 12 })
  })

  it('shows the family restore’s own paid-later count after it, also for a payment paid in another currency', async () => {
    const flow = await openRestore({
      [BOOK()]: list([]), [FAM()]: list([snap(1)]),
      'POST /api/family-ledgers/7/snapshots/1/restore-preview': familyPreview({ ownPaymentLater: 2 }),
      'POST /api/family-ledgers/7/snapshots/1/restore': { status: 200, body: { runId: 1, revision: 13, beforeSnapshotId: 2, counts: { RESTORED: 2 }, ownPaymentLater: 2, ownPaymentLaterText: 'ignored' } },
      'GET /api/accounts': { status: 200, body: [] },
    }, [home])
    expect(await within(flow).findByText(/2 of your payments will move/)).toBeTruthy()
    fireEvent.click(within(flow).getByRole('button', { name: 'Continue' }))
    fireEvent.click(within(flow).getByRole('button', { name: 'Restore' }))
    expect(await screen.findByText('Restored “Snap 1”: 2 records changed.')).toBeTruthy()
    expect(screen.getByText(/^2 of your payments moved to ‘Payments without a specified account’ — place them\./)).toBeTruthy()
  })

  it('shows no paid-later line after a family restore whose answer has no count', async () => {
    const flow = await openRestore({
      [BOOK()]: list([]), [FAM()]: list([snap(1)]),
      'POST /api/family-ledgers/7/snapshots/1/restore-preview': familyPreview(),
      'POST /api/family-ledgers/7/snapshots/1/restore': { status: 200, body: { runId: 1, revision: 13, beforeSnapshotId: 2, counts: { RESTORED: 1 } } },
    }, [home])
    fireEvent.click(await within(flow).findByRole('button', { name: 'Continue' }))
    fireEvent.click(within(flow).getByRole('button', { name: 'Restore' }))
    expect(await screen.findByText('Restored “Snap 1”: 1 record changed.')).toBeTruthy()
    expect(screen.queryByText(/of your payments (will move|moved)/)).toBeNull()
  })

  it('previews again on RESTORE_STALE, says why and asks to confirm again', async () => {
    let previews = 0
    let restores = 0
    const flow = await openRestore({
      [BOOK()]: list([snap(1)]),
      'POST /api/snapshots/1/restore-preview': () => { previews++; return bookPreview({ atRevision: 9 + previews, atRevisions: { 1: 9 + previews } }) },
      'POST /api/snapshots/1/restore': () => ++restores === 1 ? problem(409, { code: 'RESTORE_STALE' })
        : { status: 200, body: { runId: 1, revision: 12, beforeSnapshotId: 2, counts: { RESTORED: 1 } } },
    })
    fireEvent.click(await within(flow).findByRole('button', { name: 'Continue' }))
    fireEvent.click(within(flow).getByRole('button', { name: 'Restore' }))
    expect(await within(flow).findByText(STALE_TEXT)).toBeTruthy()
    expect(previews).toBe(2)
    expect(within(flow).getByText(SAFETY_TEXT)).toBeTruthy()
    fireEvent.click(within(flow).getByRole('button', { name: 'Restore' }))
    expect(await screen.findByText('Restored “Snap 1”: 1 record changed.')).toBeTruthy()
    expect(calls.filter((c) => c.url === '/api/snapshots/1/restore').map((c) => c.body))
      .toEqual([{ atRevision: 10, atRevisions: { 1: 10 } }, { atRevision: 11, atRevisions: { 1: 11 } }])
  })

  it('shows the blockers of a 422', async () => {
    const flow = await openRestore({
      [BOOK()]: list([snap(1)]),
      'POST /api/snapshots/1/restore-preview': bookPreview(),
      'POST /api/snapshots/1/restore': problem(422, { violations: ['entry 3 can no longer be posted'] }),
    })
    fireEvent.click(await within(flow).findByRole('button', { name: 'Continue' }))
    fireEvent.click(within(flow).getByRole('button', { name: 'Restore' }))
    expect(await within(flow).findByText('Entry 3 can no longer be posted.')).toBeTruthy()
  })

  it.each([
    ['FAMILY_ACCEPTANCE_OFF', 409, ACCEPTANCE_OFF_TEXT],
    ['FAMILY_MEMBER_NOT_ACTIVE', 409, MEMBER_NOT_ACTIVE_TEXT],
    [undefined, 404, NOT_FOUND_TEXT],
  ])('says the refusal %s in plain words', async (code, status, text) => {
    const flow = await openRestore({
      [BOOK()]: list([]), [FAM()]: list([snap(1)]),
      'POST /api/family-ledgers/7/snapshots/1/restore-preview': familyPreview(),
      'POST /api/family-ledgers/7/snapshots/1/restore': problem(status, code ? { code } : {}),
    }, [home])
    fireEvent.click(await within(flow).findByRole('button', { name: 'Continue' }))
    fireEvent.click(within(flow).getByRole('button', { name: 'Restore' }))
    expect(await within(flow).findByText(text)).toBeTruthy()
  })

  it('offers Accept for a FAMILY_PENDING_CHANGES refusal, with the budget’s link', async () => {
    const flow = await openRestore({
      [BOOK()]: list([]), [FAM()]: list([snap(1)]),
      'POST /api/family-ledgers/7/snapshots/1/restore-preview': familyPreview(),
      'POST /api/family-ledgers/7/snapshots/1/restore': problem(409, { code: 'FAMILY_PENDING_CHANGES', pendingChanges: 2, detail: 'Accept the 2 pending changes first' }),
      'POST /api/family-ledgers/7/accept': { status: 200, body: { accepted: 2, revision: 14 } },
    }, [home])
    fireEvent.click(await within(flow).findByRole('button', { name: 'Continue' }))
    fireEvent.click(within(flow).getByRole('button', { name: 'Restore' }))
    await within(flow).findByRole('button', { name: 'Accept 2 changes' })
    expect(within(flow).getByRole('link', { name: /Open the family budget/ }).getAttribute('href')).toBe('/family/7')
    fireEvent.click(within(flow).getByRole('button', { name: 'Accept 2 changes' }))
    // Accepted, the preview is made again and the flow starts from it.
    expect(await within(flow).findByRole('button', { name: 'Continue' })).toBeTruthy()
    expect(calls.filter((c) => c.url.endsWith('/restore-preview'))).toHaveLength(2)
  })

  it('keeps the success and its paid-later line, sending no new preview when the page renders again', async () => {
    let previews = 0
    const flow = await openRestore({
      [BOOK()]: list([]), [FAM()]: list([snap(1)]),
      'POST /api/family-ledgers/7/snapshots/1/restore-preview': () => ++previews === 1 ? familyPreview({ ownPaymentLater: 1 }) : familyPreview(),
      'POST /api/family-ledgers/7/snapshots/1/restore': { status: 200, body: { runId: 1, revision: 13, beforeSnapshotId: 2, counts: { RESTORED: 1 }, ownPaymentLater: 1 } },
      'GET /api/accounts': { status: 200, body: [] },
    }, [home], () => {})
    fireEvent.click(await within(flow).findByRole('button', { name: 'Continue' }))
    fireEvent.click(within(flow).getByRole('button', { name: 'Restore' }))
    expect(await screen.findByText('Restored “Snap 1”: 1 record changed.')).toBeTruthy()
    await waitFor(() => expect(calls.filter((c) => c.url === '/api/family-ledgers/7/snapshots?page=0&size=20')).toHaveLength(2))
    expect(screen.getByText(/1 of your payments moved/)).toBeTruthy()
    expect(previews).toBe(1)
  })
})

describe('a book preview with changes waiting in a family budget', () => {
  it('names the budget and offers its Accept and link, then previews again', async () => {
    let accepted = false
    const budget = (blockers: object[]) => ({ ledgerId: 7, name: 'Home', counts: {}, items: {}, paymentLater: 0, recalculated: 0, keptOtherMember: [], blockers })
    const flow = await openRestore({
      [BOOK()]: list([snap(1)]),
      'POST /api/snapshots/1/restore-preview': () => accepted ? bookPreview({ families: [budget([])] })
        : bookPreview({ restorable: false, families: [budget([{ recordType: null, recordId: null, reason: 'FAMILY_PENDING_CHANGES', message: 'Accept the 1 pending change in \'Home\' first' }])] }),
      'POST /api/family-ledgers/7/accept': () => { accepted = true; return { status: 200, body: { accepted: 1, revision: 13 } } },
    })
    expect(await within(flow).findByText('Other members’ changes are waiting for you in the family budget “Home”. Accept them first, then preview again.')).toBeTruthy()
    expect(within(flow).getByRole('link', { name: 'Open “Home”' }).getAttribute('href')).toBe('/family/7')
    fireEvent.click(within(flow).getByRole('button', { name: 'Accept the changes in “Home”' }))
    expect(await within(flow).findByRole('button', { name: 'Continue' })).toBeTruthy()
    expect(calls.some((c) => c.url === '/api/family-ledgers/7/accept')).toBe(true)
  })

  it('previews again when a book restore is refused for changes waiting in a family budget', async () => {
    let previews = 0
    const budget = (blockers: object[]) => ({ ledgerId: 7, name: 'Home', counts: {}, items: {}, paymentLater: 0, recalculated: 0, keptOtherMember: [], blockers })
    const flow = await openRestore({
      [BOOK()]: list([snap(1)]),
      'POST /api/snapshots/1/restore-preview': () => ++previews === 1 ? bookPreview({ families: [budget([])] })
        : bookPreview({ restorable: false, families: [budget([{ recordType: null, recordId: null, reason: 'FAMILY_PENDING_CHANGES', message: 'x' }])] }),
      'POST /api/snapshots/1/restore': problem(409, { code: 'FAMILY_PENDING_CHANGES', pendingChanges: 1, detail: 'Accept first' }),
    })
    fireEvent.click(await within(flow).findByRole('button', { name: 'Continue' }))
    fireEvent.click(within(flow).getByRole('button', { name: 'Restore' }))
    expect(await within(flow).findByRole('button', { name: 'Accept the changes in “Home”' })).toBeTruthy()
    expect(within(flow).queryByText('Accept first')).toBeNull()
    expect(previews).toBe(2)
  })
})
