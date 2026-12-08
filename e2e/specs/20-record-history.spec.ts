import type { Page } from '@playwright/test'
import { deleteAllMyData, expect, expectReloadAfterLeaving, shot, test } from '../fixtures.ts'
import { acceptanceOn, catchUp, createTheBudget, inviteSomeoneNew, joinThroughTheLink, leave } from '../family-steps.ts'

// One record's history in the interface (SNAP-UI-2).
// (a) A records an expense, changes its memo twice, opens its History and restores the first version: the memo is back.
// (b) A deletes an expense; the History page's "Deleted records" lists it; Restore brings it back to Entries.
// (c) Family (only with E2E_FAMILY=on): A creates a budget (its merged categories are not "Deleted records"), B joins, A adds an expense and changes its comment, then
// restores the first version from the record's History. With acceptance on the confirmation says the other members
// will receive the change to Accept, B accepts on the banner and sees the old comment; with it off the restore applies
// to B directly.

const RESTORED = /^Restored .+: \d+ records? changed\.$/
const BUDGET = 'Record history check'

test.beforeEach(({ target }) => {
  test.skip(target.name === 'prod', 'The record history spec restores data; production runs it never.')
})

async function newExpense(page: Page, memo: string) {
  await page.goto('/entries/new')
  await page.getByLabel('Paid from').selectOption({ label: 'Current account' })
  await page.getByLabel('Amount', { exact: true }).fill('12.34')
  await page.getByLabel('Category').selectOption({ label: 'Groceries' })
  await page.getByLabel('Memo').fill(memo)
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page).toHaveURL(/\/entries$/)
}

async function changeMemo(page: Page, from: string, to: string) {
  await page.goto('/entries')
  await page.getByRole('row').filter({ hasText: from }).getByRole('link').click()
  await expect(page.getByRole('heading', { name: 'Edit entry' })).toBeVisible()
  await page.getByLabel('Memo').fill(to)
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page).toHaveURL(/\/entries$/)
}

/** In the open History panel, restores the version at `index` (newest first) through the preview and confirmation. */
async function restoreVersion(page: Page, index: number, family: boolean | null, prefix: string) {
  const panel = page.getByRole('dialog', { name: 'History' })
  const version = panel.locator('li.history-version').nth(index)
  await version.getByRole('button', { name: 'Restore this version' }).click()
  const flow = page.getByRole('region', { name: 'Restore this version?' })
  await expect(flow.getByRole('heading', { name: 'What the restore does' })).toBeVisible()
  await shot(page, `${prefix}-01-preview`)
  await flow.getByRole('button', { name: 'Continue' }).click()
  await expect(flow.getByText(/^Nothing is lost/)).toBeVisible()
  if (family !== null) {
    await expect(flow.getByText('The other members will receive the change to Accept.')).toHaveCount(family ? 1 : 0)
  }
  await shot(page, `${prefix}-02-confirm`)
  await flow.getByRole('button', { name: 'Restore', exact: true }).click()
  await expect(flow).toHaveCount(0)
  await expect(panel.locator('.restore-outcome').getByRole('status')).toHaveText(RESTORED)
  await shot(page, `${prefix}-03-restored`)
}

test('restoring an earlier version of an entry from its History', async ({ as }) => {
  const a = await as('A')
  const { page } = a
  await deleteAllMyData(a)

  await newExpense(page, 'E2E version one')
  await changeMemo(page, 'E2E version one', 'E2E version two')
  await changeMemo(page, 'E2E version two', 'E2E version three')

  await page.getByRole('row').filter({ hasText: 'E2E version three' }).getByRole('link').click()
  await expect(page.getByRole('heading', { name: 'Edit entry' })).toBeVisible()
  await page.getByRole('button', { name: 'History', exact: true }).click()
  const versions = page.getByRole('dialog', { name: 'History' }).locator('li.history-version')
  await expect(versions).toHaveCount(3)
  // The newest version is what the entry is now: nothing to restore there.
  await expect(versions.nth(0).getByRole('button', { name: 'Restore this version' })).toHaveCount(0)
  await restoreVersion(page, 2, null, 'record-history-entry')
  await expect(versions).toHaveCount(4)
  await page.getByRole('dialog', { name: 'History' }).getByRole('button', { name: 'Close' }).click()
  await expect(page.getByLabel('Memo')).toHaveValue('E2E version one')

  await page.goto('/entries')
  await expect(page.getByRole('row').filter({ hasText: 'E2E version one' })).toHaveCount(1)
  await expect(page.getByRole('row').filter({ hasText: 'E2E version three' })).toHaveCount(0)
  await deleteAllMyData(a)
})

test('restoring a deleted entry from the History page', async ({ as }) => {
  const a = await as('A')
  const { page } = a
  await deleteAllMyData(a)

  await newExpense(page, 'E2E deleted then back')
  await page.getByRole('row').filter({ hasText: 'E2E deleted then back' }).getByRole('link').click()
  page.once('dialog', (dialog) => void dialog.accept())
  await page.getByRole('button', { name: 'Delete' }).click()
  await expect(page).toHaveURL(/\/entries$/)
  await expect(page.getByRole('row').filter({ hasText: 'E2E deleted then back' })).toHaveCount(0)

  await page.goto('/history')
  const deleted = page.getByRole('region', { name: 'Deleted records' })
  const row = deleted.getByRole('listitem').filter({ hasText: 'Deleted' }).first()
  await expect(row).toBeVisible()
  await shot(page, 'record-history-deleted-01-list')
  await row.getByRole('button', { name: 'Restore…' }).click()
  const flow = deleted.getByRole('region', { name: /^Restore entry of / })
  await expect(flow.getByText('Brought back: 1', { exact: true })).toBeVisible()
  await flow.getByRole('button', { name: 'Continue' }).click()
  await expect(flow.getByText(/^Nothing is lost/)).toBeVisible()
  await flow.getByRole('button', { name: 'Restore', exact: true }).click()
  await expect(deleted.locator('.restore-outcome').getByRole('status')).toHaveText(RESTORED)
  await expect(deleted.getByText('No deleted records.')).toBeVisible()
  await shot(page, 'record-history-deleted-02-restored')

  await page.goto('/entries')
  await expect(page.getByRole('row').filter({ hasText: 'E2E deleted then back' })).toHaveCount(1)
  await deleteAllMyData(a)
})

test('restoring an earlier version of a family record', async ({ as, family, watch }) => {
  test.skip(family === 'off', 'The family budget is switched off (E2E_FAMILY=off).')
  const a = await as('A')
  const b = await as('B')
  await deleteAllMyData(a)
  await deleteAllMyData(b)

  const ledgerId = await createTheBudget(a, BUDGET, 'record-history')
  const on = await acceptanceOn(a, ledgerId)
  // Creating the budget merges starter categories into it: the system's deletes are not the user's deleted records.
  await a.page.goto('/history')
  await expect(a.page.getByRole('region', { name: 'Deleted records' }).getByText('No deleted records.')).toBeVisible()
  const budget = `/family/${ledgerId}`
  await a.page.goto(budget)
  const link = await inviteSomeoneNew(a, 'record-history')
  await joinThroughTheLink(b, link, BUDGET, ledgerId, b.account!.name, 'record-history')

  await a.page.goto(`${budget}/expenses/new`)
  await expect(a.page.getByRole('heading', { name: 'Add an expense' })).toBeVisible()
  await a.page.getByLabel('Category').selectOption({ label: 'Groceries' })
  await a.page.getByLabel('Amount (EUR)').fill('30.00')
  await a.page.getByLabel('Paid from').selectOption({ label: 'Current account' })
  await a.page.getByLabel('Comment (optional)').fill('First comment')
  await a.page.getByRole('button', { name: 'Add the expense' }).click()
  await expect(a.page.getByRole('heading', { name: /^Groceries, / })).toBeVisible()
  const record = new URL(a.page.url()).pathname
  await catchUp(b, ledgerId, on)

  await a.page.getByLabel('Comment (optional)').fill('Second comment')
  await a.page.getByRole('button', { name: 'Save the changes' }).click()
  await expect(a.page.getByRole('status')).toHaveText('Saved.')
  await catchUp(b, ledgerId, on)

  await a.page.getByRole('button', { name: 'History', exact: true }).click()
  await expect(a.page.getByRole('dialog', { name: 'History' }).locator('li.history-version')).toHaveCount(2)
  await restoreVersion(a.page, 1, on, 'record-history-family')
  await a.page.getByRole('dialog', { name: 'History' }).getByRole('button', { name: 'Close' }).click()
  await expect(a.page.getByLabel('Comment (optional)')).toHaveValue('First comment')

  if (on) {
    await b.page.goto(budget)
    const banner = b.page.locator('.pending-banner')
    await expect(banner).toBeVisible()
    await banner.getByRole('button', { name: 'Accept' }).click()
    await expect(banner).toHaveCount(0)
  }
  await b.page.goto(record)
  await expect(b.page.getByText('First comment').first()).toBeVisible()
  await shot(b.page, 'record-history-family-04-partner')

  expectReloadAfterLeaving(watch, ledgerId)
  await leave(b, budget, BUDGET, 'Leave the family budget', null, 'record-history')
  await leave(a, budget, BUDGET, 'Leave and delete the family budget', `the family budget “${BUDGET}” and its records will be deleted`, 'record-history')
  await deleteAllMyData(a)
  await deleteAllMyData(b)
})
