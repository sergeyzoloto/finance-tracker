import type { Page } from '@playwright/test'
import { deleteAllMyData, expect, expectReloadAfterLeaving, shot, test } from '../fixtures.ts'
import { createTheBudget, inviteSomeoneNew, joinThroughTheLink, leave } from '../family-steps.ts'

// The History page (SNAP-UI-1): snapshots and their restore through the interface.
// Book: A records an expense, takes a named snapshot on /history, changes the expense's memo, restores the snapshot
// through the preview and the confirmation, and the old memo is back; the list shows the "Before a restore" snapshot.
// Family (only with E2E_FAMILY=on and the server's acceptance on, as 18-acceptance): A creates a budget, B joins, A adds
// an expense, takes the budget's snapshot, changes the comment and restores the snapshot; B's budget shows the pending
// banner, B accepts, and B's record has the old comment again. Both leave; Delete all my data for both.

const BOOK_POINT = 'E2E book point'
const FAMILY_POINT = 'E2E family point'
const BUDGET = 'Snapshot check'
const RESTORED = /^Restored “.+”: \d+ records? changed\.$/

test.beforeEach(({ target }) => {
  test.skip(target.name === 'prod', 'The snapshot spec restores data; production runs it never.')
})

/** Takes a snapshot named `name` in the History page's section `section`. */
async function takeSnapshot(page: Page, section: string, name: string) {
  await page.goto('/history')
  await expect(page.getByRole('heading', { level: 2, name: 'History' })).toBeVisible()
  const part = page.getByRole('region', { name: section, exact: true })
  await part.getByLabel('Name (optional)').fill(name)
  await part.getByRole('button', { name: 'Take snapshot' }).click()
  await expect(part.getByRole('status')).toHaveText(`Snapshot “${name}” taken.`)
  await expect(part.getByRole('listitem').filter({ hasText: name })).toHaveCount(1)
}

/** Restores the snapshot `name` of the section `section` through the preview and the confirmation. */
async function restoreSnapshot(page: Page, section: string, name: string, family: boolean, prefix: string) {
  await page.goto('/history')
  const part = page.getByRole('region', { name: section, exact: true })
  await part.getByRole('listitem').filter({ hasText: name }).getByRole('button', { name: 'Restore…' }).click()
  const flow = page.getByRole('region', { name: `Restore “${name}”` })
  await expect(flow.getByRole('heading', { name: 'What the restore does' })).toBeVisible()
  await shot(page, `${prefix}-01-preview`)
  await flow.getByRole('button', { name: 'Continue' }).click()
  await expect(flow.getByText(/^Nothing is lost/)).toBeVisible()
  await expect(flow.getByText('The other members will receive the changes to Accept.')).toHaveCount(family ? 1 : 0)
  await shot(page, `${prefix}-02-confirm`)
  await flow.getByRole('button', { name: 'Restore', exact: true }).click()
  // The flow closes; the outcome shows with the section.
  await expect(flow).toHaveCount(0)
  await expect(part.locator('.restore-outcome').getByRole('status')).toHaveText(RESTORED)
  await expect(part.getByRole('listitem').filter({ hasText: 'Before a restore' }).first()).toBeVisible()
  await shot(page, `${prefix}-03-restored`)
}

test('restoring a book snapshot from the History page', async ({ as }) => {
  const a = await as('A')
  const { page } = a
  await deleteAllMyData(a)

  await page.goto('/entries/new')
  await page.getByLabel('Paid from').selectOption({ label: 'Current account' })
  await page.getByLabel('Amount', { exact: true }).fill('12.34')
  await page.getByLabel('Category').selectOption({ label: 'Groceries' })
  await page.getByLabel('Memo').fill('E2E snapshot before')
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page).toHaveURL(/\/entries$/)

  await takeSnapshot(page, 'My book', BOOK_POINT)

  await page.goto('/entries')
  await page.getByRole('row').filter({ hasText: 'E2E snapshot before' }).getByRole('link').click()
  await expect(page.getByRole('heading', { name: 'Edit entry' })).toBeVisible()
  await page.getByLabel('Memo').fill('E2E snapshot after')
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page).toHaveURL(/\/entries$/)
  await expect(page.getByRole('row').filter({ hasText: 'E2E snapshot after' })).toHaveCount(1)

  await restoreSnapshot(page, 'My book', BOOK_POINT, false, 'snapshots-book')

  await page.goto('/entries')
  await expect(page.getByRole('row').filter({ hasText: 'E2E snapshot before' })).toHaveCount(1)
  await expect(page.getByRole('row').filter({ hasText: 'E2E snapshot after' })).toHaveCount(0)
  await deleteAllMyData(a)
})

test('restoring a family budget’s snapshot, which the partner accepts', async ({ as, family, watch }) => {
  test.skip(family === 'off', 'The family budget is switched off (E2E_FAMILY=off).')
  const a = await as('A')
  const b = await as('B')
  await deleteAllMyData(a)
  await deleteAllMyData(b)

  const ledgerId = await createTheBudget(a, BUDGET, 'snapshots')
  const pending = await a.context.request.get(`/api/family-ledgers/${ledgerId}/pending`)
  if (pending.status() !== 200) {
    await deleteAllMyData(a)
    test.skip(true, `Family acceptance is off (the pending summary answers ${pending.status()}): start the stack with FAMILY_ACCEPTANCE_ENABLED=true.`)
  }
  const link = await inviteSomeoneNew(a, 'snapshots')
  await joinThroughTheLink(b, link, BUDGET, ledgerId, b.account!.name, 'snapshots')
  const budget = `/family/${ledgerId}`

  await a.page.goto(`${budget}/expenses/new`)
  await expect(a.page.getByRole('heading', { name: 'Add an expense' })).toBeVisible()
  await a.page.getByLabel('Category').selectOption({ label: 'Groceries' })
  await a.page.getByLabel('Amount (EUR)').fill('20.00')
  await a.page.getByLabel('Paid from').selectOption({ label: 'Current account' })
  await a.page.getByLabel('Comment (optional)').fill('Before the snapshot')
  await a.page.getByRole('button', { name: 'Add the expense' }).click()
  await expect(a.page.getByRole('heading', { name: /^Groceries, / })).toBeVisible()
  const record = new URL(a.page.url()).pathname

  // B catches up first, so that the banner later is the restore's.
  await b.page.goto(budget)
  const banner = b.page.locator('.pending-banner')
  await expect(banner).toBeVisible()
  await banner.getByRole('button', { name: 'Accept' }).click()
  await expect(banner).toHaveCount(0)

  await takeSnapshot(a.page, BUDGET, FAMILY_POINT)

  await a.page.goto(record)
  await a.page.getByLabel('Comment (optional)').fill('After the snapshot')
  await a.page.getByRole('button', { name: 'Save the changes' }).click()
  await expect(a.page.getByRole('status')).toHaveText('Saved.')
  // B accepts A's edit too, so that only the restore waits afterwards.
  await b.page.goto(budget)
  await expect(banner).toBeVisible()
  await banner.getByRole('button', { name: 'Accept' }).click()
  await expect(banner).toHaveCount(0)

  await restoreSnapshot(a.page, BUDGET, FAMILY_POINT, true, 'snapshots-family')
  await a.page.goto(record)
  await expect(a.page.getByLabel('Comment (optional)')).toHaveValue('Before the snapshot')

  await b.page.goto(budget)
  await expect(banner).toBeVisible()
  await shot(b.page, 'snapshots-family-04-partner-banner')
  await banner.getByRole('button', { name: 'Accept' }).click()
  await expect(banner).toHaveCount(0)
  await b.page.goto(record)
  await expect(b.page.getByText('Before the snapshot').first()).toBeVisible()

  expectReloadAfterLeaving(watch, ledgerId)
  await leave(b, budget, BUDGET, 'Leave the family budget', null, 'snapshots')
  await leave(a, budget, BUDGET, 'Leave and delete the family budget', `the family budget “${BUDGET}” and its records will be deleted`, 'snapshots')
  await deleteAllMyData(a)
  await deleteAllMyData(b)
})
