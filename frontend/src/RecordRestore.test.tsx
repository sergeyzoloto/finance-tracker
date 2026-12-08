import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { FamilyLedger, FamilyMember, FamilyRecord, Me } from './api'
import { AcceptanceScope } from './Acceptance'
import { resetAcceptance } from './acceptance'
import { RecordDetail } from './FamilyExpenses'
import HistoryPanel from './HistoryPanel'
import type { HistoryVersion } from './history'
import { IMPORTED_NOTE, VERSION_CONFIRM_FAMILY, VERSION_TEXTS, type DeletedRecord } from './recordRestore'
import Snapshots from './Snapshots'
import { SAFETY_TEXT, STALE_TEXT } from './snapshots'
import { testLedger } from './testLedger'
import { TEST_ME, WithMe } from './testMe'

// One record's version restore (SNAP-UI-2): in the History panel, and the History page's deleted records.

type Answer = { status: number; body?: unknown }
type Handler = Answer | ((body: unknown) => Answer)
let calls: { url: string; method: string; body: unknown }[] = []

const DELETED = (p = 0) => `GET /api/history/archived?page=${p}&size=20`
const empty = (): Answer => ({ status: 200, body: { content: [], page: 0, size: 20, total: 0, totalPages: 0 } })

function stubApi(given: Record<string, Handler>) {
  const answers: Record<string, Handler> = {
    'GET /api/snapshots?page=0&size=20': empty(), [DELETED()]: empty(), 'GET /api/accounts': { status: 200, body: [] },
    ...given,
  }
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
  resetAcceptance()
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

const sent = (method: string, url: string) => calls.filter((c) => c.method === method && c.url === url)
const user = { kind: 'USER', memberId: null, name: null }
const version = (seq: number, op = 'UPDATE'): HistoryVersion =>
  ({ seq, revision: seq, op, at: '2026-09-30T10:00:00Z', cause: 'EDIT', actor: user, changes: [] })
const versions = (...content: HistoryVersion[]): Answer =>
  ({ status: 200, body: { content, page: 0, size: 20, total: content.length, totalPages: 1 } })
const problem = (status: number, extra: object = {}): Answer => ({ status, body: { status, detail: 'Refused', ...extra } })

const HISTORY = (kind: string, id: number) => `GET /api/history/${kind}/${id}?page=0&size=20`
const PREVIEW = (kind: string, id: number, seq: number) => `POST /api/history/${kind}/${id}/versions/${seq}/restore-preview`
const RESTORE = (kind: string, id: number, seq: number) => `POST /api/history/${kind}/${id}/versions/${seq}/restore`
const PENDING = 'GET /api/family-ledgers/7/pending'

const personalPreview = (extra: object = {}): Answer => ({
  status: 200, body: { kind: 'VERSION', atRevision: 9, restorable: true, counts: { RESTORED: 1 }, blockers: [], ...extra },
})
const familyPreview = (extra: object = {}): Answer => ({
  status: 200, body: {
    kind: 'VERSION', atRevision: 9, restorable: true, counts: {}, blockers: [], atRevisions: { 1: 9, 7: 12 },
    families: [{ ledgerId: 7, name: 'Home', counts: { RESTORED: 1 }, paymentLater: 0, blockers: [] }], ...extra,
  },
})
const result = (extra: object = {}): Answer =>
  ({ status: 200, body: { runId: 1, revision: 10, beforeSnapshotId: 5, counts: { RESTORED: 1 }, ...extra } })

function panel(kind: 'ENTRY' | 'FAMILY_RECORD' | 'ACCOUNT', id: number, extra: { ledgerId?: number; onRestored?: () => void } = {}) {
  return render(
    <WithMe>
      <MemoryRouter>
        <HistoryPanel kind={kind} id={id} subject="Thing" ledger={testLedger} ledgerId={extra.ledgerId}
          onRestored={extra.onRestored} onClose={() => {}} />
      </MemoryRouter>
    </WithMe>,
  )
}

const itemsWithRestore = () => screen.getAllByRole('listitem').filter((li) => li.classList.contains('history-version'))
  .map((li) => within(li).queryByRole('button', { name: 'Restore this version' }) !== null)

async function openVersion(index: number) {
  await screen.findAllByText('Changed')
  const li = screen.getAllByRole('listitem').filter((l) => l.classList.contains('history-version'))[index]
  fireEvent.click(within(li).getByRole('button', { name: 'Restore this version' }))
  return screen.findByRole('region', { name: 'Restore this version?' })
}

describe('restoring a version in the History panel', () => {
  it('offers the restore on every version but the newest and removals, for an entry', async () => {
    stubApi({ [HISTORY('ENTRY', 5)]: versions(version(3), version(2), version(1, 'CREATE')) })
    panel('ENTRY', 5)
    await screen.findAllByText('Changed')
    expect(itemsWithRestore()).toEqual([false, true, true])
  })

  it('offers the newest version before a deletion, and none on an account', async () => {
    stubApi({ [HISTORY('ENTRY', 5)]: versions(version(3, 'DELETE'), version(2), version(1, 'CREATE')), [HISTORY('ACCOUNT', 1)]: versions(version(2), version(1, 'CREATE')) })
    panel('ENTRY', 5)
    await screen.findByText('Deleted')
    expect(itemsWithRestore()).toEqual([false, true, true])
    cleanup()
    panel('ACCOUNT', 1)
    await screen.findAllByText('Changed')
    expect(screen.queryByRole('button', { name: 'Restore this version' })).toBeNull()
  })

  it('previews, confirms with the safety note only, restores, reloads and tells the page', async () => {
    const onRestored = vi.fn()
    stubApi({
      [HISTORY('ENTRY', 5)]: versions(version(2), version(1, 'CREATE')),
      [PREVIEW('ENTRY', 5, 1)]: personalPreview(), [RESTORE('ENTRY', 5, 1)]: result(),
    })
    panel('ENTRY', 5, { onRestored })
    const flow = await openVersion(1)
    expect(await within(flow).findByText('Put back as they were: 1')).toBeTruthy()
    fireEvent.click(within(flow).getByRole('button', { name: 'Continue' }))
    expect(within(flow).getByText(SAFETY_TEXT)).toBeTruthy()
    expect(within(flow).queryByText(VERSION_CONFIRM_FAMILY)).toBeNull()
    fireEvent.click(within(flow).getByRole('button', { name: 'Restore' }))
    expect(await screen.findByText('Restored this version: 1 record changed.')).toBeTruthy()
    expect(sent('POST', '/api/history/ENTRY/5/versions/1/restore')[0].body).toEqual({ atRevision: 9 })
    await waitFor(() => expect(sent('GET', '/api/history/ENTRY/5?page=0&size=20')).toHaveLength(2))
    expect(onRestored).toHaveBeenCalledTimes(1)
    expect(screen.queryByText(/Payments without a specified account/)).toBeNull()
    expect(screen.queryByRole('region', { name: 'Restore this version?' })).toBeNull()
  })

  it('shows blockers in words and offers no Continue when the version is not restorable', async () => {
    stubApi({
      [HISTORY('ENTRY', 5)]: versions(version(2), version(1, 'CREATE')),
      [PREVIEW('ENTRY', 5, 1)]: personalPreview({ restorable: false, blockers: [{ recordType: 'ACCOUNT', recordId: 1, reason: 'X', message: 'the account is gone' }] }),
    })
    panel('ENTRY', 5)
    const flow = await openVersion(1)
    expect(await within(flow).findByText(VERSION_TEXTS.blocked)).toBeTruthy()
    expect(within(flow).getByText('The account is gone.')).toBeTruthy()
    expect(within(flow).queryByRole('button', { name: 'Continue' })).toBeNull()
  })

  it('says the other members will Accept while acceptance is on, and the restorer’s own paid-later count after it', async () => {
    stubApi({
      [HISTORY('FAMILY_RECORD', 3)]: versions(version(2), version(1, 'CREATE')),
      [PENDING]: { status: 200, body: { count: 0, recordIds: [] } },
      [PREVIEW('FAMILY_RECORD', 3, 1)]: familyPreview(),
      [RESTORE('FAMILY_RECORD', 3, 1)]: result({ counts: {}, families: [{ ledgerId: 7, counts: { RESTORED: 1 }, ownPaymentLater: 2 }] }),
    })
    panel('FAMILY_RECORD', 3, { ledgerId: 7 })
    const flow = await openVersion(1)
    expect(await within(flow).findByText('In the family budget “Home”:')).toBeTruthy()
    await waitFor(() => expect(sent('GET', '/api/family-ledgers/7/pending')).toHaveLength(1))
    fireEvent.click(within(flow).getByRole('button', { name: 'Continue' }))
    expect(await within(flow).findByText(VERSION_CONFIRM_FAMILY)).toBeTruthy()
    fireEvent.click(within(flow).getByRole('button', { name: 'Restore' }))
    expect(await screen.findByText('Restored this version: 1 record changed.')).toBeTruthy()
    expect(sent('POST', '/api/history/FAMILY_RECORD/3/versions/1/restore')[0].body).toEqual({ atRevision: 9, atRevisions: { 1: 9, 7: 12 } })
    expect(screen.getByText(/2 of your payments moved to ‘Payments without a specified account’ — place them\./)).toBeTruthy()
  })

  it('says nothing of Accept with acceptance off', async () => {
    stubApi({
      [HISTORY('FAMILY_RECORD', 3)]: versions(version(2), version(1, 'CREATE')),
      [PREVIEW('FAMILY_RECORD', 3, 1)]: familyPreview(),
    })
    panel('FAMILY_RECORD', 3, { ledgerId: 7 })
    const flow = await openVersion(1)
    await waitFor(() => expect(sent('GET', '/api/family-ledgers/7/pending')).toHaveLength(1))
    fireEvent.click(await within(flow).findByRole('button', { name: 'Continue' }))
    expect(within(flow).getByText(SAFETY_TEXT)).toBeTruthy()
    expect(within(flow).queryByText(VERSION_CONFIRM_FAMILY)).toBeNull()
  })

  it('offers Accept for a FAMILY_PENDING_CHANGES refusal, then previews again', async () => {
    stubApi({
      [HISTORY('FAMILY_RECORD', 3)]: versions(version(2), version(1, 'CREATE')),
      [PENDING]: { status: 200, body: { count: 1, recordIds: [3] } },
      [PREVIEW('FAMILY_RECORD', 3, 1)]: familyPreview(),
      [RESTORE('FAMILY_RECORD', 3, 1)]: problem(409, { code: 'FAMILY_PENDING_CHANGES', detail: 'Changes are waiting for you' }),
      'POST /api/family-ledgers/7/accept': { status: 200, body: { accepted: 1, revision: 13 } },
    })
    panel('FAMILY_RECORD', 3, { ledgerId: 7 })
    const flow = await openVersion(1)
    fireEvent.click(await within(flow).findByRole('button', { name: 'Continue' }))
    fireEvent.click(within(flow).getByRole('button', { name: 'Restore' }))
    fireEvent.click(await within(flow).findByRole('button', { name: /^Accept/ }))
    await waitFor(() => expect(sent('POST', '/api/family-ledgers/7/accept')).toHaveLength(1))
    await waitFor(() => expect(sent('POST', '/api/history/FAMILY_RECORD/3/versions/1/restore-preview')).toHaveLength(2))
    expect(await within(flow).findByRole('button', { name: 'Continue' })).toBeTruthy()
  })

  it('previews again on RESTORE_STALE, says nothing was restored and asks to confirm again', async () => {
    let previews = 0
    let writes = 0
    stubApi({
      [HISTORY('ENTRY', 5)]: versions(version(2), version(1, 'CREATE')),
      [PREVIEW('ENTRY', 5, 1)]: () => personalPreview({ atRevision: 9 + previews++ }),
      [RESTORE('ENTRY', 5, 1)]: () => (writes++ === 0 ? problem(409, { code: 'RESTORE_STALE' }) : result()),
    })
    panel('ENTRY', 5)
    const flow = await openVersion(1)
    fireEvent.click(await within(flow).findByRole('button', { name: 'Continue' }))
    fireEvent.click(within(flow).getByRole('button', { name: 'Restore' }))
    expect(await within(flow).findByText(STALE_TEXT)).toBeTruthy()
    expect(previews).toBe(2)
    fireEvent.click(await within(flow).findByRole('button', { name: 'Restore' }))
    expect(await screen.findByText('Restored this version: 1 record changed.')).toBeTruthy()
    expect(sent('POST', '/api/history/ENTRY/5/versions/1/restore').map((c) => c.body)).toEqual([{ atRevision: 9 }, { atRevision: 10 }])
  })

  it('lists the violations of a 422', async () => {
    stubApi({
      [HISTORY('ENTRY', 5)]: versions(version(2), version(1, 'CREATE')),
      [PREVIEW('ENTRY', 5, 1)]: personalPreview(),
      [RESTORE('ENTRY', 5, 1)]: problem(422, { violations: ['the category is archived'] }),
    })
    panel('ENTRY', 5)
    const flow = await openVersion(1)
    fireEvent.click(await within(flow).findByRole('button', { name: 'Continue' }))
    fireEvent.click(within(flow).getByRole('button', { name: 'Restore' }))
    expect(await within(flow).findByText('The category is archived.')).toBeTruthy()
    expect(within(flow).getByText(VERSION_TEXTS.blocked)).toBeTruthy()
  })

  it('says plainly when the version is unknown (404) or acceptance is off', async () => {
    stubApi({
      [HISTORY('ENTRY', 5)]: versions(version(2), version(1, 'CREATE')),
      [HISTORY('FAMILY_RECORD', 3)]: versions(version(2), version(1, 'CREATE')),
      [PREVIEW('FAMILY_RECORD', 3, 1)]: problem(409, { code: 'FAMILY_ACCEPTANCE_OFF' }),
    })
    panel('ENTRY', 5)
    let flow = await openVersion(1)
    expect(await within(flow).findByText(VERSION_TEXTS.notFound)).toBeTruthy()
    cleanup()
    panel('FAMILY_RECORD', 3, { ledgerId: 7 })
    flow = await openVersion(1)
    expect(await within(flow).findByText(VERSION_TEXTS.acceptanceOff)).toBeTruthy()
  })
})

// --- The History page's deleted records ---

const home: FamilyLedger = {
  id: 7, name: 'Home', baseCurrency: 'EUR', splitRule: 'EQUAL', role: 'OWNER', memberId: 70,
  createdAt: '2026-09-01T10:00:00Z', startDate: '2026-09-01',
}
const gone = (id: number, extra: Partial<DeletedRecord> = {}): DeletedRecord => ({
  type: 'ENTRY', id, seq: 3, revision: 4, at: '2026-09-30T10:00:00Z', label: `entry ${id}`, op: 'DELETE', byRestore: false, restoreSeq: 2, ...extra,
})
const deleted = (content: DeletedRecord[], page = 0, totalPages = 1, total = content.length): Answer =>
  ({ status: 200, body: { content, page, size: 20, total, totalPages } })

function Where() {
  return <p data-testid="where">{useLocation().search}</p>
}

function historyPage(families: FamilyLedger[] | null = null, path = '/history', me: Me = TEST_ME) {
  return render(
    <WithMe me={me}>
      <MemoryRouter initialEntries={[path]}>
        <Routes><Route path="/history" element={<><Snapshots families={families} /><Where /></>} /></Routes>
      </MemoryRouter>
    </WithMe>,
  )
}

const deletedSection = () => screen.getByRole('region', { name: 'Deleted records' })

describe('the deleted records on the History page', () => {
  it('says plainly when there are none', async () => {
    stubApi({})
    historyPage()
    expect(await within(deletedSection()).findByText('No deleted records.')).toBeTruthy()
  })

  it('lists them with how they left and when, and the import note for an imported one', async () => {
    stubApi({ [DELETED()]: deleted([gone(1, { imported: true }), gone(2, { op: 'ARCHIVE', byRestore: true }), gone(3, { byRestore: true })]) })
    historyPage()
    const first = (await within(deletedSection()).findByText('entry 1')).closest('li')!
    expect(within(first).getByText('Deleted')).toBeTruthy()
    expect(within(first).getByText('Sep 30, 2026, 10:00 AM')).toBeTruthy()
    expect(within(first).getByText(IMPORTED_NOTE)).toBeTruthy()
    const second = within(deletedSection()).getByText('entry 2').closest('li')!
    expect(within(second).getByText('Removed by a restore')).toBeTruthy()
    expect(within(second).queryByText(IMPORTED_NOTE)).toBeNull()
    // A DELETE a restore wrote reads as the restore's too.
    const third = within(deletedSection()).getByText('entry 3').closest('li')!
    expect(within(third).getByText('Removed by a restore')).toBeTruthy()
  })

  it('pages through the URL', async () => {
    stubApi({
      [DELETED()]: deleted([gone(1)], 0, 2, 21),
      [DELETED(1)]: deleted([gone(21)], 1, 2, 21),
    })
    historyPage()
    await within(deletedSection()).findByText('entry 1')
    fireEvent.click(within(deletedSection()).getByRole('button', { name: 'Older →' }))
    expect(await within(deletedSection()).findByText('entry 21')).toBeTruthy()
    expect(screen.getByTestId('where').textContent).toBe('?deleted-page=1')
  })

  it('groups the book’s and each family budget’s, and shows no family one with family budgets off', async () => {
    const content = [gone(1), gone(2, { type: 'FAMILY_RECORD', ledgerId: 7, label: 'expense of 2026-09-10, 30.00 EUR' })]
    stubApi({ [DELETED()]: deleted(content), 'GET /api/family-ledgers/7/snapshots?page=0&size=20': empty() })
    historyPage([home])
    await within(deletedSection()).findByText('entry 1')
    expect(within(deletedSection()).getByRole('list', { name: 'Deleted records of My book' })).toBeTruthy()
    expect(within(deletedSection()).getByRole('list', { name: 'Deleted records of Home' })).toBeTruthy()
    cleanup()
    stubApi({ [DELETED()]: deleted(content) })
    historyPage(null, '/history', { ...TEST_ME, features: { familyLedgers: false } })
    await within(deletedSection()).findByText('entry 1')
    expect(within(deletedSection()).queryByText('expense of 2026-09-10, 30.00 EUR')).toBeNull()
  })

  it('restores one to its last version and loads the lists again', async () => {
    let removed = true
    stubApi({
      [DELETED()]: () => deleted(removed ? [gone(1)] : []),
      [PREVIEW('ENTRY', 1, 2)]: personalPreview({ counts: { RETURNED: 1 } }),
      [RESTORE('ENTRY', 1, 2)]: () => { removed = false; return result({ counts: { RETURNED: 1 } }) },
    })
    historyPage()
    const row = (await within(deletedSection()).findByText('entry 1')).closest('li')!
    fireEvent.click(within(row).getByRole('button', { name: 'Restore…' }))
    const flow = await screen.findByRole('region', { name: 'Restore entry 1?' })
    expect(await within(flow).findByText('Brought back: 1')).toBeTruthy()
    fireEvent.click(within(flow).getByRole('button', { name: 'Continue' }))
    fireEvent.click(within(flow).getByRole('button', { name: 'Restore' }))
    expect(await within(deletedSection()).findByText('Restored entry 1: 1 record changed.')).toBeTruthy()
    expect(await within(deletedSection()).findByText('No deleted records.')).toBeTruthy()
    expect(sent('GET', '/api/snapshots?page=0&size=20')).toHaveLength(2)
  })
})

describe('the version restore in its context', () => {
  it('shows a version’s time in the user’s own zone', async () => {
    stubApi({ [HISTORY('ENTRY', 5)]: versions(version(2), version(1, 'CREATE')) })
    render(
      <WithMe me={{ ...TEST_ME, timeZone: 'Asia/Tokyo' }}>
        <MemoryRouter><HistoryPanel kind="ENTRY" id={5} ledger={testLedger} onClose={() => {}} /></MemoryRouter>
      </WithMe>,
    )
    expect(await screen.findAllByText('Sep 30, 2026, 7:00 PM')).toHaveLength(2)
  })

  it('holds Continue for a family record until it knows whether acceptance is on', async () => {
    let answer: (a: Response) => void = () => {}
    stubApi({ [HISTORY('FAMILY_RECORD', 3)]: versions(version(2), version(1, 'CREATE')), [PREVIEW('FAMILY_RECORD', 3, 1)]: familyPreview() })
    const plain = globalThis.fetch
    vi.stubGlobal('fetch', vi.fn((url: string, init?: RequestInit) =>
      url === '/api/family-ledgers/7/pending' ? new Promise<Response>((resolve) => { answer = resolve }) : plain(url, init)))
    panel('FAMILY_RECORD', 3, { ledgerId: 7 })
    const flow = await openVersion(1)
    const go = await within(flow).findByRole('button', { name: 'Continue' }) as HTMLButtonElement
    expect(go.disabled).toBe(true)
    answer(new Response(JSON.stringify({ count: 0, recordIds: [] }), { status: 200, headers: { 'Content-Type': 'application/json' } }))
    await waitFor(() => expect(go.disabled).toBe(false))
    fireEvent.click(go)
    expect(await within(flow).findByText(VERSION_CONFIRM_FAMILY)).toBeTruthy()
  })

  it('clears the family budget’s banner after an Accept from the History panel of a record', async () => {
    const home: FamilyLedger = {
      id: 7, name: 'Home', baseCurrency: 'EUR', splitRule: 'EQUAL', role: 'OWNER', memberId: 70,
      createdAt: '2026-09-01T10:00:00Z', startDate: '2026-09-01',
    }
    const anna: FamilyMember = { id: 70, displayName: 'Anna', role: 'OWNER', status: 'ACTIVE', joinDate: '2026-09-01', hasAccount: true, share: null }
    const ref = { memberId: 70, displayName: 'Anna' }
    const record: FamilyRecord = {
      id: 3, type: 'EXPENSE', date: '2026-09-12', category: { id: 30, code: 'GROCERIES', name: 'Groceries', archived: false },
      amount: '72.40', currency: 'EUR', payer: ref, splitMethod: 'EQUAL', comment: null, author: ref,
      createdAt: '2026-09-12T10:00:00Z', updatedBy: ref, updatedAt: '2026-09-12T10:00:00Z', version: 1, frozen: false,
      canEdit: true, canDelete: true, canEditPayment: true,
      shares: [{ member: ref, amount: '72.40', basisPoints: null, updatedBy: ref, updatedAt: '2026-09-12T10:00:00Z' }],
    }
    let waiting = 1
    stubApi({
      'GET /api/family-ledgers/7/records/3': { status: 200, body: record },
      'GET /api/family-ledgers/7/journal?recordId=3&size=200': { status: 200, body: { content: [], page: 0, size: 200, totalElements: 0, totalPages: 0 } },
      [PENDING]: () => ({ status: 200, body: { count: waiting, recordIds: waiting ? [9] : [] } }),
      'POST /api/family-ledgers/7/accept': () => { waiting = 0; return { status: 200, body: { accepted: 1, revision: 13 } } },
      [HISTORY('FAMILY_RECORD', 3)]: versions(version(2), version(1, 'CREATE')),
      [PREVIEW('FAMILY_RECORD', 3, 1)]: familyPreview(),
      [RESTORE('FAMILY_RECORD', 3, 1)]: problem(409, { code: 'FAMILY_PENDING_CHANGES', detail: 'Changes are waiting for you' }),
    })
    const family = { ledger: home, members: [anna], path: '/family-ledgers/7', page: '/family/7', owner: true, reload: () => {} }
    render(
      <WithMe>
        <MemoryRouter initialEntries={['/family/7/expenses/3']}>
          <Routes>
            <Route path="/family/7/expenses/:recordId" element={<AcceptanceScope family={family}><RecordDetail family={family} /></AcceptanceScope>} />
          </Routes>
        </MemoryRouter>
      </WithMe>,
    )
    await waitFor(() => expect(document.querySelector('.pending-banner')).not.toBeNull())
    fireEvent.click(await screen.findByRole('button', { name: 'History' }))
    const flow = await openVersion(1)
    fireEvent.click(await within(flow).findByRole('button', { name: 'Continue' }))
    fireEvent.click(within(flow).getByRole('button', { name: 'Restore' }))
    fireEvent.click(await within(flow).findByRole('button', { name: /^Accept/ }))
    await waitFor(() => expect(sent('POST', '/api/family-ledgers/7/accept')).toHaveLength(1))
    await waitFor(() => expect(document.querySelector('.pending-banner')).toBeNull())
  })

  it('restores a deleted family record from the History page with its budget, the family note and the paid-later line', async () => {
    const home: FamilyLedger = {
      id: 7, name: 'Home', baseCurrency: 'EUR', splitRule: 'EQUAL', role: 'OWNER', memberId: 70,
      createdAt: '2026-09-01T10:00:00Z', startDate: '2026-09-01',
    }
    stubApi({
      [DELETED()]: deleted([gone(3, { type: 'FAMILY_RECORD', ledgerId: 7, label: 'expense of 2026-09-10, 30.00 EUR', restoreSeq: 1 })]),
      'GET /api/family-ledgers/7/snapshots?page=0&size=20': empty(),
      [PENDING]: { status: 200, body: { count: 0, recordIds: [] } },
      [PREVIEW('FAMILY_RECORD', 3, 1)]: familyPreview(),
      [RESTORE('FAMILY_RECORD', 3, 1)]: result({ counts: {}, families: [{ ledgerId: 7, counts: { RETURNED: 1 }, ownPaymentLater: 1 }] }),
    })
    historyPage([home])
    const row = (await within(deletedSection()).findByText('expense of 2026-09-10, 30.00 EUR')).closest('li')!
    fireEvent.click(within(row).getByRole('button', { name: 'Restore…' }))
    const flow = await screen.findByRole('region', { name: 'Restore expense of 2026-09-10, 30.00 EUR?' })
    await waitFor(() => expect(sent('GET', '/api/family-ledgers/7/pending')).toHaveLength(1))
    const go = await within(flow).findByRole('button', { name: 'Continue' }) as HTMLButtonElement
    await waitFor(() => expect(go.disabled).toBe(false))
    fireEvent.click(go)
    expect(within(flow).getByText(VERSION_CONFIRM_FAMILY)).toBeTruthy()
    fireEvent.click(within(flow).getByRole('button', { name: 'Restore' }))
    expect(await within(deletedSection()).findByText('Restored expense of 2026-09-10, 30.00 EUR: 1 record changed.')).toBeTruthy()
    expect(within(deletedSection()).getByText(/1 of your payments moved to ‘Payments without a specified account’ — place it\./)).toBeTruthy()
    expect(sent('POST', '/api/history/FAMILY_RECORD/3/versions/1/restore')[0].body).toEqual({ atRevision: 9, atRevisions: { 1: 9, 7: 12 } })
  })

  it('loads the deleted records once after a restore from a later page', async () => {
    stubApi({
      [DELETED()]: deleted([gone(1)], 0, 2, 21),
      [DELETED(1)]: deleted([gone(21)], 1, 2, 21),
      [PREVIEW('ENTRY', 21, 2)]: personalPreview({ counts: { RETURNED: 1 } }),
      [RESTORE('ENTRY', 21, 2)]: result({ counts: { RETURNED: 1 } }),
    })
    historyPage(null, '/history?deleted-page=1')
    const row = (await within(deletedSection()).findByText('entry 21')).closest('li')!
    fireEvent.click(within(row).getByRole('button', { name: 'Restore…' }))
    const flow = await screen.findByRole('region', { name: 'Restore entry 21?' })
    fireEvent.click(await within(flow).findByRole('button', { name: 'Continue' }))
    fireEvent.click(within(flow).getByRole('button', { name: 'Restore' }))
    expect(await within(deletedSection()).findByText('entry 1')).toBeTruthy()
    await new Promise((r) => setTimeout(r, 50))
    expect(sent('GET', '/api/history/archived?page=0&size=20')).toHaveLength(1)
    expect(screen.getByTestId('where').textContent).toBe('')
  })
})
