import { mkdirSync, writeFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import type { Page } from '@playwright/test'
import { deleteAllMyData, expect, expectReloadAfterLeaving, shot, test, type Session, type Watch } from '../fixtures.ts'
import { acceptanceOn, catchUp, createTheBudget, inviteSomeoneNew, joinThroughTheLink, leave } from '../family-steps.ts'

// The History page (SNAP-UI-1): snapshots and their restore through the interface.
// Book: A records an expense, takes a named snapshot on /history, changes the expense's memo, restores the snapshot
// through the preview and the confirmation, and the old memo is back; the list shows the "Before a restore" snapshot.
// Family (only with E2E_FAMILY=on and the server's acceptance on, as 18-acceptance): A creates a budget, B joins, A adds
// an expense in dollars paid from A's euro account, takes the budget's snapshot, changes the amount and the comment and
// restores the snapshot. The restore moves the amount, so A's own payment in euros goes to "Payments without a
// specified account" (HIST-5e, D-1499): the History page says "1 of your payments moved … — place it." (D-1515,
// D-1517). B's budget shows the pending banner, B accepts, B's record has the old amount and comment again, and B's
// Activity names the restore without A's count (D-1518). Both leave; Delete all my data for both.

const BOOK_POINT = 'E2E book point'
const FAMILY_POINT = 'E2E family point'
const BUDGET = 'Snapshot check'
const RESTORED = /^Restored “.+”: \d+ records? changed\.$/
const OWN_PAID_LATER = '1 of your payments moved to ‘Payments without a specified account’ — place it.'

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
async function restoreSnapshot(page: Page, section: string, name: string, family: boolean, prefix: string, paidLater?: string) {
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
  // The restorer's own payments the restore moved to "paid later", or none (D-1515, D-1517).
  const later = part.locator('.restore-outcome .paid-later')
  if (paidLater) {
    await expect(later).toHaveText(`${paidLater} See ‘Payments without a specified account’`)
    await expect(later.getByRole('link', { name: 'See ‘Payments without a specified account’' }))
      .toHaveAttribute('href', /^\/entries\?accountId=\d+&period=all$/)
  } else {
    await expect(later).toHaveCount(0)
  }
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

/** UX-18c: an 80-character name (the input's maxLength) with a long part without a space. */
const LONG_NAME = `E2E-${'Longsnapshotname'.repeat(5)}`.slice(0, 80)
/** A category's name as long as the form allows (100), mostly one part without a space: its row in "Deleted records" is
 * labelled "category <name>" (`RecordLabel`); an entry's label is its date and amount, never its memo. */
const LONG_CATEGORY = `E2E ${'Longcategorynamewithoutspaces'.repeat(4)}`.slice(0, 100)
const LAYOUT_BUDGET = 'Snapshot layout check'
const THEMES = ['blue', 'light', 'dark'] as const
const UX18C = join(dirname(fileURLToPath(import.meta.url)), '..', 'test-results', 'ux18c')

/** What one state of the History page measures, for measures.json. */
interface Measure { state: string; viewport: number; theme: string; scrollWidth: number; clientWidth: number;
  forms: { form: number; input: number; button: number }[] }

/**
 * The History page's layout in its present state (UX-18b, UX-18c): no sideways scroll, no element past the viewport's
 * right edge (except inside a container that scrolls or clips sideways, the header's row 2 at 375 px), the footer inside
 * the viewport, each snapshot form's input, button and hint in place, and every row's content inside the row.
 */
async function expectHistoryLayout(page: Page, state: string, viewport: number, theme: string, forms: number): Promise<Measure> {
  const found = await page.evaluate(() => {
    const root = document.documentElement
    const width = window.innerWidth
    const name = (el: Element) => `${el.tagName.toLowerCase()}.${[...el.classList].join('.')}`
    const past = [...document.body.querySelectorAll('*')]
      .filter((el) => el.getBoundingClientRect().right > width + 0.5)
      .filter((el) => {
        for (let up = el.parentElement; up && up !== document.body; up = up.parentElement) {
          if (getComputedStyle(up).overflowX !== 'visible') return false
        }
        return true
      })
      .map(name)
    const rows = [...document.querySelectorAll('.snapshot-row')].flatMap((row) => {
      const edge = row.getBoundingClientRect().right
      return [...row.querySelectorAll('*')].filter((el) => el.getBoundingClientRect().right > edge + 1)
        .map((el) => `${name(el)} in a row of ${(row.textContent ?? '').slice(0, 30)}`)
    })
    const forms = [...document.querySelectorAll('form.snapshot-take')].map((form) => {
      const box = (el: Element | null) => {
        if (!el) throw new Error('The snapshot form misses its input, button or hint.')
        const r = el.getBoundingClientRect()
        return { left: r.left, right: r.right, top: r.top, bottom: r.bottom, width: r.width, height: r.height }
      }
      const button = form.querySelector(':scope > button')
      const style = button ? getComputedStyle(button) : null
      return {
        form: box(form), input: box(form.querySelector('input')), button: box(button), hint: box(form.querySelector('.hint')),
        gap: parseFloat(getComputedStyle(form).columnGap) || 0,
        lineHeight: style ? parseFloat(style.lineHeight) || parseFloat(style.fontSize) * 1.2 : 0,
        buttonPadding: style ? parseFloat(style.paddingTop) + parseFloat(style.paddingBottom) + parseFloat(style.borderTopWidth) + parseFloat(style.borderBottomWidth) : 0,
      }
    })
    const footer = document.querySelector('.app-footer')
    footer?.scrollIntoView({ block: 'end' })
    const f = footer?.getBoundingClientRect()
    return { scroll: root.scrollWidth, client: root.clientWidth, width, height: window.innerHeight, past, rows, forms,
      footer: f ? { left: f.left, right: f.right, top: f.top, bottom: f.bottom } : null }
  })
  const at = `${state}, ${viewport} px, ${theme}`
  expect(found.scroll, `scrollWidth (${at})`).toBeLessThanOrEqual(found.client)
  expect(found.past, `past the right edge (${at})`).toEqual([])
  expect(found.rows, `past their row's right edge (${at})`).toEqual([])
  expect(found.footer, `the footer (${at})`).not.toBeNull()
  const footer = found.footer!
  expect(footer.left, `the footer's left (${at})`).toBeGreaterThanOrEqual(-0.5)
  expect(footer.right, `the footer's right (${at})`).toBeLessThanOrEqual(found.width + 0.5)
  expect(footer.top, `the footer's top (${at})`).toBeGreaterThanOrEqual(-0.5)
  expect(footer.bottom, `the footer's bottom (${at})`).toBeLessThanOrEqual(found.height + 0.5)
  expect(found.forms.length, `snapshot forms (${at})`).toBe(forms)
  for (const { form, input, button, hint, gap, lineHeight, buttonPadding } of found.forms) {
    if (viewport >= 640) {
      // One row: the button right after the input, centred on it; the hint under both.
      expect(Math.abs(button.left - input.right - gap), `input to button (${at})`).toBeLessThanOrEqual(1)
      expect(Math.abs((button.top + button.height / 2) - (input.top + input.height / 2)), `button centre (${at})`).toBeLessThanOrEqual(3)
    } else {
      // Stacked: the button under the input at the form's left, narrower than the input, its text on one line.
      expect(button.top, `button under the input (${at})`).toBeGreaterThanOrEqual(input.bottom - 0.5)
      expect(Math.abs(button.left - form.left), `button at the form's left (${at})`).toBeLessThanOrEqual(1)
      expect(button.width, `button narrower than the input (${at})`).toBeLessThan(input.width)
      expect(button.height - buttonPadding, `button text on one line (${at})`).toBeLessThan(2 * lineHeight)
    }
    expect(hint.top, `hint under the input (${at})`).toBeGreaterThanOrEqual(input.bottom - 0.5)
    expect(hint.top, `hint under the button (${at})`).toBeGreaterThanOrEqual(button.bottom - 0.5)
  }
  return { state, viewport, theme, scrollWidth: found.scroll, clientWidth: found.client,
    forms: found.forms.map((f) => ({ form: f.form.width, input: f.input.width, button: f.button.width })) }
}

/**
 * A, the budget's only member, leaves and deletes it. The family page may or may not ask for the gone budget again
 * after leaving (a race), so the 404s are declared and then made certain: opening the budget's page asks for the
 * budget and its members, both 404.
 */
async function leaveAndDelete(a: Session, ledgerId: string, watch: Watch) {
  expectReloadAfterLeaving(watch, ledgerId)
  await leave(a, `/family/${ledgerId}`, LAYOUT_BUDGET, 'Leave and delete the family budget',
    `the family budget “${LAYOUT_BUDGET}” and its records will be deleted`, 'snapshots-layout')
  const gone = [`/api/family-ledgers/${ledgerId}`, `/api/family-ledgers/${ledgerId}/members`]
    .map((path) => a.page.waitForResponse((r) => new URL(r.url()).pathname === path && r.status() === 404))
  await a.page.goto(`/family/${ledgerId}`)
  await Promise.all(gone)
}

test('the History page’s layout with snapshots, restore steps and deleted records, at 1280, 768 and 375 px in each theme (UX-18b, UX-18c)',
  async ({ as, family, watch }, testInfo) => {
    test.skip(testInfo.project.name.endsWith('-narrow'), 'The test sets each viewport itself.')
    test.setTimeout(300_000)
    const a = await as('A')
    const { page } = a
    await deleteAllMyData(a)

    // My book: an entry, a snapshot with a long name and an unnamed one, a long-named category that restoring the unnamed
    // snapshot removes, then the entry deleted: "Deleted records" lists both, the book three snapshots.
    await page.goto('/entries/new')
    await page.getByLabel('Paid from').selectOption({ label: 'Current account' })
    await page.getByLabel('Amount', { exact: true }).fill('12.34')
    // Not Groceries: creating the family budget merges that category, which would block the book's restore.
    await page.getByLabel('Category').selectOption({ label: 'Eating out' })
    await page.getByLabel('Memo').fill('E2E layout entry')
    await page.getByRole('button', { name: 'Save', exact: true }).click()
    await expect(page).toHaveURL(/\/entries$/)
    await takeSnapshot(page, 'My book', LONG_NAME)
    const book = page.getByRole('region', { name: 'My book', exact: true })
    await book.getByRole('button', { name: 'Take snapshot' }).click()
    await expect(book.getByRole('status')).toHaveText(/^Snapshot “.+” taken\.$/)
    const unnamed = (await book.getByRole('status').textContent() ?? '').replace(/^Snapshot “(.+)” taken\.$/, '$1')
    await expect(book.locator('.snapshot-row')).toHaveCount(2)
    // A category with a long name, then the unnamed snapshot restored, which removes it: "Deleted records" lists what a
    // restore removed (and what the user deleted), not what the user archived (D-1531).
    await page.goto('/categories')
    await page.getByLabel('New category').fill(LONG_CATEGORY)
    await page.getByRole('button', { name: 'Add', exact: true }).click()
    await expect(page.getByRole('button', { name: `Archive ${LONG_CATEGORY}`, exact: true })).toBeVisible()
    await page.goto('/history')
    // By the name's own element: the long-named snapshot's row shows the same date and time.
    await book.locator('.snapshot-row').filter({ has: page.locator('strong').getByText(unnamed, { exact: true }) })
      .getByRole('button', { name: 'Restore…' }).click()
    const flow = page.getByRole('region', { name: `Restore “${unnamed}”` })
    await expect(flow.getByRole('heading', { name: 'What the restore does' })).toBeVisible()
    await flow.getByRole('button', { name: 'Continue' }).click()
    await expect(flow.getByText(/^Nothing is lost/)).toBeVisible()
    await flow.getByRole('button', { name: 'Restore', exact: true }).click()
    await expect(flow).toHaveCount(0)
    await expect(book.locator('.restore-outcome').getByRole('status')).toHaveText(RESTORED)
    await expect(book.locator('.snapshot-row')).toHaveCount(3)
    // Then the entry deleted by the user.
    await page.goto('/entries')
    await page.getByRole('row').filter({ hasText: 'E2E layout entry' }).getByRole('link').click()
    page.once('dialog', (dialog) => void dialog.accept())
    await page.getByRole('button', { name: 'Delete' }).click()
    await expect(page).toHaveURL(/\/entries$/)

    // A family budget with one snapshot, only with acceptance on (as the family test); otherwise none.
    let ledgerId: string | null = null
    if (family !== 'off') {
      ledgerId = await createTheBudget(a, LAYOUT_BUDGET, 'snapshots-layout')
      if (await acceptanceOn(a, ledgerId)) {
        await takeSnapshot(page, LAYOUT_BUDGET, FAMILY_POINT)
      } else {
        await leaveAndDelete(a, ledgerId, watch)
        ledgerId = null
      }
    }

    mkdirSync(UX18C, { recursive: true })
    const measures: Measure[] = []
    const forms = ledgerId ? 2 : 1
    /** Checks the state and writes measures.json at once, so that what was measured survives a later failure. */
    const measure = async (state: string, width: number, theme: string) => {
      measures.push(await expectHistoryLayout(page, state, width, theme, forms))
      writeFileSync(join(UX18C, 'measures.json'), `${JSON.stringify(measures, null, 2)}\n`)
    }
    for (const theme of THEMES) {
      await page.evaluate((t) => window.localStorage.setItem('finance-tracker.theme', t), theme)
      for (const width of [1280, 768, 375]) {
        await page.setViewportSize({ width, height: 900 })
        await page.goto('/history')
        await expect(page.locator('html')).toHaveAttribute('data-theme', theme)
        await expect(page.getByRole('heading', { level: 2, name: 'History' })).toBeVisible()
        const bookPart = page.getByRole('region', { name: 'My book', exact: true })
        await expect(bookPart.locator('.snapshot-row')).toHaveCount(3)
        const deleted = page.getByRole('region', { name: 'Deleted records' })
        await expect(deleted.locator('.snapshot-row')).toHaveCount(2)
        const longRow = deleted.locator('.snapshot-row').filter({ hasText: `category ${LONG_CATEGORY}` })
        await expect(longRow).toHaveCount(1)
        if (ledgerId) await expect(page.getByRole('region', { name: LAYOUT_BUDGET, exact: true }).locator('.snapshot-row')).toHaveCount(1)
        await measure('list', width, theme)
        await page.screenshot({ path: join(UX18C, `${width}-${theme}-list.png`), fullPage: true })

        // The long-named snapshot's preview and confirmation, not completed.
        await bookPart.getByRole('listitem').filter({ hasText: LONG_NAME }).getByRole('button', { name: 'Restore…' }).click()
        const flow = page.getByRole('region', { name: `Restore “${LONG_NAME}”` })
        await expect(flow.getByRole('heading', { name: 'What the restore does' })).toBeVisible()
        await measure('preview', width, theme)
        await page.screenshot({ path: join(UX18C, `${width}-${theme}-preview.png`), fullPage: true })
        await flow.getByRole('button', { name: 'Continue' }).click()
        await expect(flow.getByText(/^Nothing is lost/)).toBeVisible()
        await measure('confirm', width, theme)
        await page.screenshot({ path: join(UX18C, `${width}-${theme}-confirm.png`), fullPage: true })

        // The long-named category's restore step, not completed.
        await page.goto('/history')
        await longRow.getByRole('button', { name: 'Restore…' }).click()
        await expect(deleted.getByRole('region', { name: `Restore category ${LONG_CATEGORY}?` })).toBeVisible()
        await measure('deleted-restore', width, theme)
        await page.screenshot({ path: join(UX18C, `${width}-${theme}-deleted-restore.png`), fullPage: true })
      }
    }
    await page.evaluate(() => window.localStorage.removeItem('finance-tracker.theme'))

    if (ledgerId) {
      await leaveAndDelete(a, ledgerId, watch)
    }
    await deleteAllMyData(a)
  })

test('restoring a family budget’s snapshot, which the partner accepts', async ({ as, family, watch }) => {
  test.skip(family === 'off', 'The family budget is switched off (E2E_FAMILY=off).')
  const a = await as('A')
  const b = await as('B')
  await deleteAllMyData(a)
  await deleteAllMyData(b)

  const ledgerId = await createTheBudget(a, BUDGET, 'snapshots')
  if (!await acceptanceOn(a, ledgerId)) {
    await deleteAllMyData(a)
    test.skip(true, 'Family acceptance is off (the pending summary answers 404): start the stack with FAMILY_ACCEPTANCE_ENABLED=true.')
  }
  const link = await inviteSomeoneNew(a, 'snapshots')
  await joinThroughTheLink(b, link, BUDGET, ledgerId, b.account!.name, 'snapshots')
  const budget = `/family/${ledgerId}`

  await a.page.goto(`${budget}/expenses/new`)
  await expect(a.page.getByRole('heading', { name: 'Add an expense' })).toBeVisible()
  await a.page.getByLabel('Category').selectOption({ label: 'Groceries' })
  // A record in dollars, paid from A's account in euros (D-89): A's side is in another currency than the record.
  await a.page.getByLabel(/^Currency/).fill('USD')
  await a.page.getByLabel('Amount (USD)').fill('20.00')
  await a.page.getByLabel('Paid from').selectOption({ label: 'Current account' })
  await expect(a.page.getByLabel(/^Paid in/)).toHaveValue('EUR')
  await a.page.getByLabel(/^Amount paid in EUR/).fill('18.00')
  await a.page.getByLabel('Comment (optional)').fill('Before the snapshot')
  await a.page.getByRole('button', { name: 'Add the expense' }).click()
  await expect(a.page.getByRole('heading', { name: /^Groceries, / })).toBeVisible()
  const record = new URL(a.page.url()).pathname

  // B catches up first, so that the banner later is the restore's.
  expect(await catchUp(b, ledgerId, true), 'A’s expense waits for B').toBe(1)

  await takeSnapshot(a.page, BUDGET, FAMILY_POINT)

  await a.page.goto(record)
  // The amount moves, so the restore will move it back, and A's side in euros can't follow it (D-1499).
  await a.page.getByLabel('Amount (USD)').fill('25.00')
  await a.page.getByLabel(/^Amount paid in EUR/).fill('22.00')
  await a.page.getByLabel('Comment (optional)').fill('After the snapshot')
  await a.page.getByRole('button', { name: 'Save the changes' }).click()
  await expect(a.page.getByRole('status')).toHaveText('Saved.')
  // B accepts A's edit too, so that only the restore waits afterwards.
  expect(await catchUp(b, ledgerId, true), 'A’s edit waits for B').toBe(1)

  await restoreSnapshot(a.page, BUDGET, FAMILY_POINT, true, 'snapshots-family', OWN_PAID_LATER)
  await a.page.goto(record)
  await expect(a.page.getByLabel('Comment (optional)')).toHaveValue('Before the snapshot')
  await expect(a.page.getByLabel('Amount (USD)')).toHaveValue('20.00')

  // The restore's banner is what this checks: B accepts on it.
  await b.page.goto(budget)
  const banner = b.page.locator('.pending-banner')
  await expect(banner).toBeVisible()
  await shot(b.page, 'snapshots-family-04-partner-banner')
  await banner.getByRole('button', { name: 'Accept' }).click()
  await expect(banner).toHaveCount(0)
  await b.page.goto(record)
  await expect(b.page.getByText('Before the snapshot').first()).toBeVisible()
  // B's Activity names the restore, which every member sees, without A's paid-later count (D-1518).
  await b.page.goto('/activity')
  const restored = b.page.locator('li.activity-row').filter({ hasText: `Restored “${FAMILY_POINT}”` })
  await expect(restored).toHaveCount(1)
  await expect(restored.locator('span').first()).toHaveText(new RegExp(`Restored “${FAMILY_POINT}”: 1 record changed\\.?$`))
  await expect(restored).not.toContainText('Payments without a specified account')
  await expect(restored).not.toContainText('your payments')
  await shot(b.page, 'snapshots-family-05-partner-activity')

  expectReloadAfterLeaving(watch, ledgerId)
  await leave(b, budget, BUDGET, 'Leave the family budget', null, 'snapshots')
  await leave(a, budget, BUDGET, 'Leave and delete the family budget', `the family budget “${BUDGET}” and its records will be deleted`, 'snapshots')
  await deleteAllMyData(a)
  await deleteAllMyData(b)
})
