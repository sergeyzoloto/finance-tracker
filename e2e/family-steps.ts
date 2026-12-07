import type { Page } from '@playwright/test'
import { expectDate, fillDate } from './dates.ts'
import { expect, ledgerIdOf, mainMenu, shot, today, type Session } from './fixtures.ts'

// The steps of the family specs (F7's and F8's) that read the same in both: a budget created in EUR, an invite, the
// other account joining, leaving, and the facts of a record's page.

/** A family budget in EUR, from today, with equal shares and the starter Groceries and Other income brought in. */
export async function createTheBudget({ page }: Session, name: string, prefix: string): Promise<string> {
  await page.goto('/family/new')
  await page.getByLabel('Name', { exact: true }).fill(name)
  await expect(page.getByLabel('Base currency')).toHaveValue('EUR')
  await expectDate(page.getByLabel('Start date'), today())
  await page.getByRole('checkbox', { name: 'Groceries', exact: true }).check()
  await page.getByRole('checkbox', { name: 'Other income', exact: true }).check()
  await expect(page.getByRole('radio', { name: 'Equal shares' })).toBeChecked()
  await shot(page, `${prefix}-01-new-budget`)
  await page.getByRole('button', { name: 'Create family budget' }).click()
  await expect(page.getByRole('heading', { level: 2, name })).toBeVisible()
  await expect(page.getByText('Family budget · EUR · Owner')).toBeVisible()
  return ledgerIdOf(page)
}

/** An owner's link for someone new, from the members page. */
export async function inviteSomeoneNew({ page }: Session, prefix: string): Promise<string> {
  await page.getByRole('navigation', { name: 'Family budget' }).getByRole('link', { name: 'Members' }).click()
  await page.getByRole('button', { name: 'Invite someone new' }).click()
  const link = page.getByRole('textbox', { name: 'Invite link' })
  await expect(link).toHaveValue(/\/invite#[A-Za-z0-9_-]{43}$/)
  await shot(page, `${prefix}-02-members-invite`)
  return link.inputValue()
}

/** When the last join of this run happened (workers 1: one process runs every spec). */
let lastJoin = 0

/**
 * The invited account opens the link and accepts under its own name. Joins are at least 31 s apart: D-29 allows B 10
 * invite requests a minute, a join sends about 3 (4 in the dev build, whose StrictMode looks the invite up twice), and
 * a local run joins six times, F7, F8 and F8d at both widths.
 */
export async function joinThroughTheLink({ page }: Session, link: string, budget: string, ledgerId: string, name: string,
  prefix: string) {
  const wait = lastJoin + 31_000 - Date.now()
  if (wait > 0) await page.waitForTimeout(wait)
  lastJoin = Date.now()
  await page.goto(link)
  await expect(page).toHaveURL(/\/invite$/)
  const join = page.getByRole('heading', { name: `Join the family budget “${budget}”` })
  const tooMany = page.getByRole('heading', { name: 'Try again later' })
  await expect(join.or(tooMany)).toBeVisible()
  // D-29's limit counts B's invite requests, 10 a minute and 50 an hour, in the api's memory. A run sends about 3 per
  // family spec (the dev build's StrictMode may look the invite up twice): say so rather than fail at the next step.
  if (await tooMany.isVisible()) {
    throw new Error(`B's invite requests hit D-29's limit (429: 10 a minute, 50 an hour per user, counted in the api's `
      + "memory). The dev stack allows 1,000 an hour (docker-compose.dev.yml); started otherwise, restart the dev stack's "
      + 'backend or wait. In production one run sends about 9.')
  }
  await expect(join).toBeVisible()
  await expect(page.getByLabel('Your name in this budget')).toHaveValue(name)
  await shot(page, `${prefix}-03-invite`)
  await page.getByRole('button', { name: 'Accept' }).click()
  await expect(page).toHaveURL(new RegExp(`/family/${ledgerId}$`))
  await expect(page.getByText('Family budget · EUR · Member')).toBeVisible()
}

/** An owner's link to take a place from a date (D-18, D-183), from the members page. */
export async function inviteToTakeThePlace({ page }: Session, place: string, from: string, prefix: string): Promise<string> {
  await page.getByRole('navigation', { name: 'Family budget' }).getByRole('link', { name: 'Members' }).click()
  await page.getByRole('row', { name: new RegExp(`^${place}`) }).getByRole('button', { name: 'Invite to take this place' }).click()
  await fillDate(page.getByLabel(`Invite someone to take ${place}’s place, from`), from)
  await page.getByRole('button', { name: 'Create the link' }).click()
  const link = page.getByRole('textbox', { name: 'Invite link' })
  await expect(link).toHaveValue(/\/invite#[A-Za-z0-9_-]{43}$/)
  await shot(page, `${prefix}-members-invite-place`)
  return link.inputValue()
}

/**
 * The invited account takes the place: the page names the join date and how many records it attaches (D-183), and the
 * claim posts them all at once (D-182). Spaced from the other joins as {@link joinThroughTheLink} is.
 */
export async function claimThroughTheLink({ page }: Session, link: string, budget: string, ledgerId: string, joinDate: string,
  records: number, name: string, prefix: string) {
  const wait = lastJoin + 31_000 - Date.now()
  if (wait > 0) await page.waitForTimeout(wait)
  lastJoin = Date.now()
  await page.goto(link)
  await expect(page).toHaveURL(/\/invite$/)
  await expect(page.getByRole('heading', { name: `Join the family budget “${budget}”` })).toBeVisible()
  await expect(page.getByTestId('records-attached')).toHaveText(
    `${records} records from ${joinDate} on will be attached to your account, one by one.`)
  await page.getByLabel('Your name in this budget').fill(name)
  await shot(page, `${prefix}-invite-place`)
  await page.getByRole('button', { name: 'Accept' }).click()
  await expect(page).toHaveURL(new RegExp(`/family/${ledgerId}$`), { timeout: 60_000 })
  await expect(page.getByText('Family budget · EUR · Member')).toBeVisible()
}

/** Leaves the budget through its members page; the last one with an account is told it will be deleted (D-36). */
export async function leave({ page }: Session, budgetPath: string, budget: string, button: string, deletion: string | null,
  prefix: string) {
  await page.goto(`${budgetPath}/members`)
  await page.getByRole('button', { name: 'Leave', exact: true }).click()
  const confirmation = page.getByRole('region', { name: 'Leave the family budget' })
  await expect(confirmation.getByRole('heading', { name: `Leave “${budget}”?` })).toBeVisible()
  if (deletion) await expect(confirmation).toContainText(deletion)
  else await expect(confirmation).not.toContainText('will be deleted')
  await shot(page, `${prefix}-14-${button.replace(/[^a-z0-9]+/gi, '-')}`)
  await confirmation.getByRole('button', { name: button }).click()
  await expect(page).toHaveURL(/\/$/)
  // The main navigation lists it no more (D-498).
  const menu = await mainMenu(page)
  await expect(menu.getByRole('link', { name: 'New family budget', exact: true })).toBeVisible()
  await expect(menu.getByRole('link', { name: budget, exact: true })).toHaveCount(0)
  await page.keyboard.press('Escape')
}

/** A member's share on a record's page: the row whose header starts with their name (it also says who changed it). */
export const share = (page: Page, name: string) => page.locator('table.shares tbody tr')
  .filter({ has: page.locator('th', { hasText: new RegExp(`^${name}`) }) }).locator('td').first()

/** A fact of a record's page: the value after its term ("Amount", "Received into"). */
export const fact = (page: Page, term: string) => page.locator(`dl.facts dt:text-is("${term}") + dd`)

/** An amount as the app formats it in en-US: "€45.00", "$20.00", "RUB 1,500.00" (with Intl's no-break space). */
export const money = (amount: string, currency: string) =>
  new Intl.NumberFormat('en-US', { style: 'currency', currency }).format(Number(amount))

/**
 * Family acceptance (HIST-3) as the app finds it out: a budget's pending summary answers 200 with acceptance on and 404
 * (an unknown path) with it off. Never from an environment variable (D-1519).
 */
export async function acceptanceOn({ context }: Session, ledgerId: string): Promise<boolean> {
  const answer = await context.request.get(`/api/family-ledgers/${ledgerId}/pending`)
  expect([200, 404], 'the pending summary answers 200 (acceptance on) or 404 (off)').toContain(answer.status())
  return answer.status() === 200
}

/**
 * With acceptance on (`on`, from {@link acceptanceOn} once per spec, right after the budget is created), the member
 * accepts the others' changes waiting for him with the budget banner's Accept, as 18-acceptance does, so that the author
 * rule doesn't refuse his next change and his own books hold the others' records (D-1519). It opens the budget in a
 * page of its own, so the page the spec holds keeps its state. With acceptance off it does nothing; on, the pending
 * summary must answer 200. Answers how many changes were waiting.
 */
export async function catchUp(session: Session, ledgerId: string, on: boolean): Promise<number> {
  if (!on) return 0
  const answer = await session.context.request.get(`/api/family-ledgers/${ledgerId}/pending`)
  expect(answer.status(), 'the pending summary with acceptance on').toBe(200)
  const { count } = await answer.json() as { count: number }
  if (count === 0) return 0
  const page = await session.context.newPage()
  try {
    await page.goto(`/family/${ledgerId}`)
    const banner = page.locator('.pending-banner')
    await expect(banner).toBeVisible()
    await banner.getByRole('button', { name: 'Accept' }).click()
    await expect(banner).toHaveCount(0)
  } finally {
    await page.close()
  }
  return count
}
