# End-to-end suite

Playwright, Chromium only, Node 24 (QA-1; decisions D-51 and D-52 in
[docs/family-budget/requirements.md](../docs/family-budget/requirements.md)). It runs in two places:

- **Locally**, `npm run e2e:local`, against the dev stack of `./dev.sh`: Vite at http://localhost:5173, the dev
  Keycloak at http://localhost:8080, the dev users `testuser` (A) and `testuser2` (B). It refuses to run unless every
  host it names is this machine. The agent runs it for every task.
- **In production**, `npm run e2e:prod`, against https://finance.zettelkast.com with the accounts `e2e-a` (A) and `e2e-b`
  (B), made only for it. Only the owner runs it, from the laptop. It replaces the browser checks and the smoke test of
  the deploy checklists. Since DOM-2 (D-1545) Keycloak is https://auth.zettelkast.com; the browser may reach only
  those two hosts and the old ones that redirect to them (app.finance-nl.com, finance-nl.com, www.finance-nl.com,
  auth.finance-nl.com; `PROD.hosts` in `lib/targets.ts`). The accounts keep their `@finance-nl.com` addresses (D-1548).

`e2e/` is outside both images' build contexts (`backend/` and `frontend/`), so a change here rebuilds neither api nor
web.

## What it checks

| Spec | Accounts | What |
| --- | --- | --- |
| pages | none | `/` (the landing page), `/privacy` and `/privacy.html` (the policy with its section "Family budgets"), `/favicon.svg` and `/favicon.ico` (status and content type), `/theme.js` (UX-10: its type and `no-cache`), at 1280 and 375 px, with full-page screenshots |
| smoke | A | sign in; `/api/me`'s `familyLedgers` as `E2E_FAMILY` says; an expense created, changed and deleted; the demo, with "Demo household" and Sam when the family budget is on, its balance and report, then leaving it (which deletes it); the integrity check. With the demo loaded, its export (D4a, `export-steps.ts`): the files of the whole period and of this month as the import reads them (D-240), named for the period (D-241), the month's rows the whole period's, and D-242 against the balances report; since D4b each file imported back as a dry run, which rolls everything back: 0 created, updated, in conflict or missing, every row the app's and as the ledger holds it (D-259), the check against the file passing (D-256) |
| family F7 | A and B | F7's check with two accounts: a family budget in EUR, an invite, expenses in EUR and in dollars (a dollar record since F8, D-45), an income, the balances and the report per currency, a settlement in each currency (D-46), the settlement lock (D-28), both settled, both leaving (D-36). With family acceptance on (HIST-3, D-1519), each account accepts the other's changes (`catchUp`, the budget banner's Accept) before its next change and before the integrity check; off, the step does nothing |
| family F8 | A and B | F8's check: records in EUR, USD and RUB; a rouble record paid from a euro account with the euros named (D-89), which B never sees (D-88); balances and settle-up per currency; D-47's total in EUR, first "No RUB rate" with its link, then A's "1 EUR = 95,50 RUB" on the rates page and the total "≈" labelled manual, with each rate's date and source, while B still sees "No RUB rate" (each member's own rates, D-49); the report per currency; all settled; both leaving; Delete all my data removing A's manual rate. After the records, each one's export, checked as in smoke and imported back as a dry run by its own account (D4b): A's file holds A's two family records (euros, and the roubles paid in euros), B's the dollars B paid, and neither the other's (D-239). With family acceptance on (HIST-3, D-1519), each account accepts the other's changes (`catchUp`, the budget banner's Accept) before its next change, the export and the integrity check; off, the step does nothing |
| export | A | D4a's page (Settings' Export, `/settings/export` since UX-7, D-438; D-243): the summary line, Download of the whole period and of this month, saved as the import reads them (the byte order mark, CRLF, the header), named for the period, the month's rows the whole period's. Locally on the demo, which it loads first and deletes at the end; in production read only, with no Delete all my data, on A's ledger as the specs before it leave it (empty: "No rows in this period.", `Transactions.csv`) |
| family F8d | A and B | F8d's check (D-79 to D-81): A marks a new personal expense as a family expense and types a payee for the first time (created with it), which is on A's own payment entry and A's page of the record, and nowhere in B's page, list or journal; A's refund of €10.00 (the "Refund" toggle, "Add a refund") shows with its minus on the record's page, in the list and in the journal, B's share of it is -€5.00; A pays €30.00 from "Debts to creditors", which asks for its counterparty ("The bank", required) and shows B neither the account nor the counterparty; the balances in words (B owes A €33.00), the report's Groceries total of the month (€66.00, the expenses less the refund), the integrity check; both leaving; Delete all my data. With family acceptance on (HIST-3, D-1519), each account accepts the other's changes (`catchUp`, the budget banner's Accept) before its next change and before the integrity check; off, the step does nothing |
| import | A | D3b's import (D-137 to D-150) on the synthetic transactions files of `backend/src/test/resources/import/` (invented names and amounts, the real export's format with D-235's 32 columns): A creates "Import check" from 1 January 2024 with Sam, a member without an account; the import page takes A's one file (D4b), its rows, highest ID and last row date shown before the check (D-221, D-257), the budget, Sam's place and the partner's transactions file, which the page filters in the browser (7 of 9 rows leave, D-140; the upload holds none of his comments, shops or accounts); a dry run "up to" 2024-02-29 (D-165, D3b-accept) has no error, 28 rows to create, one row of each file after the date and a passing check; its commit; the date cleared, a new check (Commit waits for it), 2 rows to create, and their commit; the same files again create and update nothing (D-139); Sam's records are in the budget and the integrity check passes; Delete all my data takes the budget with it (D-36), so nothing stays behind, in production too |
| member import | A, B | D3c (D-174 to D-191) on the synthetic export of `backend/src/test/resources/import/d3c/` (invented, both with D-235's 32 columns, D-177): A creates "Member import check" from 1 January 2024 with Sam, a place without an account, and imports A's one file with Sam's family rows (D-151); A invites someone to take Sam's place from 1 February 2024 (D-174, D-183), and B's invite page names the date and the 15 records the claim attaches; B accepts (D-182); B's own import (no place to choose, no partner's file, D-175) of B's one file without the two rows it refuses (D-178, D-179): the dry run attaches B's payment side to the 4 records of Sam's rows and B's side to the settlements by each of D-178's tiers and to the conversion, and reconciles; its commit; the same files again change nothing; A's own import, with no partner's file, changes nothing either; both integrity checks pass; Delete all my data for A keeps the budget, whose records B's ledger posts (D-186), and B's takes it (D-36), so nothing stays behind, in production too |
| new-family | A | D-163 (D3b-accept): after Delete all my data, a browser without a session opens `/family/new`, signs in at Keycloak and, back at the app, picks "New family budget…" in the switcher at once; a budget with a member without an account, typed and added, and a second one typed in "Name of a member" without pressing Add member (D-170, D3b-accept-fix), is created with both members, on the page and in the api, and no creation problem is listed; the browser signs out. Locally only: production's accounts sign in once per run (D-52, guard 3), so it is `skipped` there with that reason. Run 20 times in D3b-accept, it never lost the member |
| time zone | A | D-100, D-101 (F8c): twice, under the fixed titles `time zone: Los Angeles` and `time zone: a zone whose date isn't UTC's` (F8e: the zone is picked when the test runs, so a run that crosses 10:00 UTC still finds its tests), with the browser (Playwright's `timezoneId`) in America/Los_Angeles and in a zone whose date differs from UTC's at that moment whatever the hour (UTC+14 from 10:00 UTC, UTC-12 before): after Delete all my data the first load saves the browser's zone; `/api/me`'s `timeZone` and `today` are that zone and the date in it, which the test works out with `Intl` (read on both sides of the call, so that midnight can't fall between); Settings says so, with no hint; with the family budget on, a budget created with no start date typed starts that day and an expense dated on the form's date, that day, is accepted (where the browser's date is before UTC's, an omitted start date used to be "tomorrow", 409); ends with Delete all my data, which takes the zone. It runs last, since it leaves another zone for A than UTC while it runs |
| dashboard | A (and B with `E2E_FAMILY=on`) | UX-1 (D-295 to D-307; since UX-11 the Period list opening at "Month of the latest entry", D-521, "This month" kept by name, and the demo opening at it): after a personal expense, the dashboard in the base currency by default (no `currency` in the URL, the base currency's button pressed, every report asked in BASE), no "Shared budget" card; "Previous month" changing the URL and From and To; with the family budget on, A's family expense of 30.00 under "Family: my records" for A (and "Whole family budget →") and under "Family: others’ records" for B, under "Personal" for neither; DD.MM.YYYY chosen in Settings changing the entry list's date and the new entry's date field, a date typed in it and a wrong one's message, then "As the browser shows it" again; no sideways scroll at 375 px; since UX-7 the period from the Period list (D-432), the Balances card on To (D-430, D-431), and step 11: the main menu to Entries, the user's menu to Settings and each of its parts, an old `/export` link, "Demo household"'s header with "← My finances" (with `E2E_FAMILY=on`), the header one row at 375 px with each panel inside the screen (D-433 to D-438); since UX-13 step 12 (D-569, D-571): on the demo's previous month, in the base currency and in each currency, at 1280 and 375 px, the headline strip's five figures in their order and layout, Income and Expenses equal to the table's totals, daily spending's slots one per day, its days in `/api/reports/daily-cash-flow`'s answer adding up to Expenses and its biggest day, and "Personal" in "Show" changing the strip and the daily request; since D-584 "This month" running, a slot per day of the month, those after today dashed, the days asked adding up to Expenses; since UX-14 step 13 (D-593 to D-596, D-604): on the demo's previous month, at 1280 px Balances beside "Income and expenses" from the same top and daily spending beside the chart, at 1024 px daily spending under it, at 375 px the five cards in one column in their order; in both modes every income and expense line's Share against the period's `/api/reports/cash-flow` answer; in the base currency the Rates card's rows against net worth's `rates`, none in each currency. With family acceptance on (HIST-3, D-1519), B accepts A's record (`catchUp`) before reading B's own pages; off, the step does nothing |
| new-entry | A | UX-8 (D-453 to D-464): two expenses through New entry, "Save and add another" keeping every field with Amount focused and selected, an unchanged save asking "Save the same entry again?" (dismissed: nothing sent); on New entry a payee typed in part finding both, an amount narrowing the list to one, and Copy filling the form with no new request; with `E2E_FAMILY=on` a family expense saved from New entry, listed with the shared icon and copied (Family expense on, its family category, comment and note); at 375 px New entry with the list and the Entries page with a long payee's name not scrolling sideways, and the header's user button a person icon with the name first in its panel |
| payees | A and B, `E2E_FAMILY=on` only | UX-9 (D-477 to D-482; since UX-11 also D-523: B's share on Entries names A's payee while A shows payees, "—" otherwise, and the text search finds it only then; since UX-12 also D-547 and D-549: B's "Payee or person" lists A's payee with the budget's name only while shown, and choosing it lists B's share, which the summary row counts; on a record B pays, a payee typed for the first time and then A's payee from the suggestions each become B's counterparty): A's family expense with a payee typed on New entry; B sees no payee on Activity or the record; A switches "Show the other members where I paid" on in the budget's settings and accepts the confirmation, and B sees "Paid by A · <payee>" and "Shown by A."; a dismissed confirmation leaves it on; switched off, B sees nothing; A's Entries row shows the record's category with "Family payment · <budget>" under it, and the family category's entries list the payment and the share; at 375 px the Settings section and the Entries row don't scroll sideways. With family acceptance on (HIST-3, D-1519), B accepts A's record (`catchUp`) before reading B's own pages; off, the step does nothing |
| themes | A | UX-10 (D-495 to D-499): on the demo, each theme (Blue, Light, Dark) chosen through Settings → Appearance at 1280 px gives `html[data-theme]` and the body's background equal to its `--bg`, kept after a reload and on another page; the header has no theme control at 1280 or 375 px; a fresh context with no choice follows a dark device (Blue) and a light one (Light); in each theme at 375 px nothing scrolls sideways on Dashboard, Entries, New entry, Accounts, Categories, Appearance and, with `E2E_FAMILY=on`, the demo budget's Overview |; since UX-15 (D-614, D-617, D-634) after each choice the cookie `ft_theme` (its value, its domain: `localhost` locally, `.zettelkast.com` in production, `SameSite=Lax`, `Secure` on https) and Keycloak's sign-in page opened with `prompt=login`, nothing submitted, showing that theme as `html[data-theme]` and "Finance Tracker" as its header
| entries | A | UX-11 (D-522, D-524), UX-18a (D-1539): on the demo, Entries' Period list is "All time", the dashboard's own list in its order and "Custom"; for the previous month, an account, a category and a text, the summary row equals what the visible rows give (the count and the first and last date, the distinct payees, categories and accounts with those without, per currency In, Out, Net and Transfers from the Amount cells); on Categories a category renamed, archived and restored through its text buttons (History, Rename, Archive, Restore), each by its accessible name, and with `E2E_FAMILY=on` a family category's link opening its budget's categories; since UX-12 also a payee filter by name in capitals (D-548), and each category's name centred on its buttons on both category pages (D-552) |
| accounts | A | UX-11 (D-525, D-526): on the demo, the three types' columns at the same left edges and widths at 1280 and 800 px, without and with a comparison; "Balances on" a day of last month, then "Compare" (the month before by default): every figure against `/api/reports/balances?asOf=` for its day, Change and % by D-526, the URL and a reload keeping both days; at 375 px no sideways scroll, and since UX-12 each account's and total's figures in two columns under its name (D-552) |
| account | A | UX-15 (D-619, D-634): the user menu holds Settings, Account and Log out; Account links to `/api/me`'s `accountUrl` in the same tab and opens Keycloak's account console (its heading, the theme on `<html>`, the masthead's "Finance Tracker"), whose "Back to Finance Tracker" returns to `/` |
| acceptance | A, B, local only, with acceptance on (skipped on 404) | HIST-3 part 5 (D-1027, D-1184, D-1185): A creates "Acceptance check", invites B, who joins; the spec detects acceptance as the app does (a budget's `/pending` answers 200) and deletes what it made and skips on 404, and it is skipped in production (D-1149); A adds an expense; B's Overview says "1 change by others is waiting for you" with Accept, B's Activity marks the record "Waiting for you" with a title, B's notifications list the change with an Accept button, and B's books hold no entry of A's record; B adds an expense and is refused (409, the author rule) with the server's message and "Accept 1 change"; one click says "Accepted 1 change. Nothing was saved yet. Press the same button again.", the banner goes, the form keeps its amount, comment and category, and B's books now hold A's record; B presses the same button again and the expense is saved; A, now behind, is refused the same way, accepts and saves nothing, and A's books hold B's record; B leaves, then A, which deletes the budget; Delete all my data for both |
| snapshots | A (and B with `E2E_FAMILY=on`), local only | SNAP-UI-1 and HIST-5e: a book snapshot taken on `/history`, the memo changed, restored through the preview and the confirmation, the old memo back and "Before a restore" listed; with acceptance on (detected as `acceptance` does, skipped on 404), a budget's dollar record paid from A's euro account, its snapshot, the amount and comment changed, the restore: the History page says "1 of your payments moved to ‘Payments without a specified account’ — place it." with its link (D-1515, D-1517), B accepts through the banner, B's record has the old values and B's Activity says "Restored “…”: 1 record changed" without A's count (D-1518); at 1280 and 375 px |
| apex | none | DOM-2 (D-1545 to D-1547; formerly WEB-1's landing page, D-980 to D-982), production only and skipped unless `E2E_APEX_LIVE=1` (set once the old hosts redirect): app.finance-nl.com, finance-nl.com and www.finance-nl.com each answer `/`, `/entries?page=2&x=a%20b`, `/api/me`, `/oauth2/authorization/keycloak`, `/privacy` and `/logout` with a 307 or 308 to the same path and query at https://finance.zettelkast.com; auth.finance-nl.com answers three realm paths (discovery, the account console with its query, the auth endpoint with a query) with a 307 or 308 to the same path and query at https://auth.zettelkast.com. 307 until the January import, 308 after it (D-1546); either passes. No account is used |

Every spec starts and ends with "Delete all my data" for each account it uses (but the export page's in production,
which only reads), and fails on any response of 400 or
more from the app that it doesn't name with its reason, and on any console or page error there. "Integrity" means
`GET /api/reports/integrity` answers `[]` for that account.

The run, in order: pages; then one sign-in per account, with tracing off, whose `/api/me` must name that account
before any other request reaches the API; smoke; family F7; family F8; the export page; family F8d; import; member import; the time zone; then the cleanup, which deletes both accounts' data
through the API (so nothing provisions them again) and signs them out, even after a failure. It ends with a summary
to paste into the chat.

## One-time setup (the owner)

### 1. Two Keycloak accounts for production

In Keycloak's admin console, https://auth.zettelkast.com/admin/ (only from your IP, with OTP), realm **myapps**,
**Users → Add user**, once for each:

| | e2e-a | e2e-b |
| --- | --- | --- |
| Email | `e2e-a@finance-nl.com` | `e2e-b@finance-nl.com` |
| Email verified | On | On |
| First name | `E2E` | `E2E` |
| Last name | `Account A` | `Account B` |
| Required user actions | none | none |
| Groups | none | none |

- There is no username field: the realm has "Email as username" on, so the email is the username, and the suite
  signs in with it.
- The email matters: since F8 (D-54) `/api/me` reports the account's email, and the suite stops unless it is exactly
  `e2e-a@finance-nl.com` or `e2e-b@finance-nl.com` (D-52, guard 2; compared without regard to case). Until F8 it
  compared the full name. Give both a first and last name all the same (`E2E Account A`, `E2E Account B`): the
  realm's user profile requires them, without them Keycloak would ask for them at the first sign-in, and the summary
  quotes the name.
- **Credentials → Set password**: a long random password of its own for each (for example the output of
  `openssl rand -base64 30`), **Temporary off**. No OTP: add no other credential and no required action.
- **Role mapping**: assign nothing. The app needs the client role `finance-tracker` → `user`, which every user of the
  realm gets from the default role `default-roles-myapps` (`docs/auth.md`, "Roles and access"); with "Hide inherited
  roles" off it shows as inherited. Without it the app answers 403 and the sign-in step stops.
- Leave the realm's settings as they are, brute-force detection included (10 failures lock the account for a while):
  the suite never retries a failed sign-in.

### 2. The credentials file

Outside the repository, readable only by you:

```bash
# On the laptop
install -d -m 700 ~/.config/finance-tracker
install -m 600 /dev/null ~/.config/finance-tracker/e2e-prod.env
```

Then open `~/.config/finance-tracker/e2e-prod.env` in an editor and write exactly these four lines, with the two
passwords of step 1:

```
E2E_A_USERNAME=e2e-a@finance-nl.com
E2E_A_PASSWORD=<e2e-a's password>
E2E_B_USERNAME=e2e-b@finance-nl.com
E2E_B_PASSWORD=<e2e-b's password>
```

`KEY=value`, no spaces around `=`; a value may be in quotes; blank lines and `#` comments are fine. The runner refuses,
naming the rule and never a value, unless the file is a regular file of yours with mode 600 in a folder of mode 700,
holding exactly these keys, with exactly these two emails.

### 3. Node 24 and Chromium

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm install && nvm use   # Node 24, from .nvmrc
npm ci
npx playwright install chromium   # the browser of the pinned Playwright, into ~/.cache/ms-playwright
```

## Running it locally

```bash
# On the laptop
cd ~/dev/finance-tracker && ./dev.sh   # wait until http://localhost:5173 answers
cd e2e && nvm use && npm run e2e:local
```

Family acceptance (HIST-3) is off in the dev stack unless it is started with it: `FAMILY_ACCEPTANCE_ENABLED=true ./dev.sh`
recreates the api container with `docker-compose.yml`'s `FAMILY_ACCEPTANCE_ENABLED` on (the shell's value, or `.env`'s);
`./dev.sh` again, without it, puts it back off. The suite passes with either (D-1519): no spec reads a variable for it;
the family specs find it out from the app, as the pages do, by asking a budget's pending summary (`GET
/api/family-ledgers/<id>/pending`: 200 on, 404 off), and with it on each account accepts the other's changes before
its next change and before reading its own books (`catchUp` in `family-steps.ts`, through the budget banner's Accept,
in a page of its own so the spec's page keeps its state); with it off that step does nothing. `18-acceptance.spec.ts`
and the family test of `19-snapshots.spec.ts` need it on and skip themselves while the pending summary answers 404.
Run the suite once with each setting when a change touches family budgets. With acceptance off the app asks a budget's
pending summary once per session, and the 404 it gets is not a failure: `Watch` lets that one answer pass.

`E2E_FAMILY` defaults to `on`, as the dev stack has it. The run deletes all data of `testuser` and `testuser2` in the
local database. Its artifacts (a trace and a screenshot of a failure, and the screenshots the specs take) are in
`e2e/test-results/`, which git ignores and each local run empties first. `E2E_TRACE=on npm run e2e:local` keeps every
spec's trace, not only a failure's (the sign-in records none either way).

Locally the dev realm needs UX-15's settings (auth_server's README, "Dev realm: the theme and email"): `account`
follows "Back to Finance Tracker", which needs the client's name and base URL, and the account console needs
`testuser`'s `default-roles-myapps`.

Keycloak's pages for a review: `npm run screens:keycloak -- <folder>` (local only) takes every sign-in page in each
theme at 1280 and 375 px, the account console's Personal info, Signing in and Linked accounts, and the verify, reset and
link emails from Mailpit (http://127.0.0.1:8025), in throwaway realms of the dev Keycloak that it deletes afterwards
(`KEEP_REALMS=1` keeps them for a look). It exits 1 if a page is wider than its window.

A Keycloak upgrade's first sign-ins through an identity provider (OPS-4, D-932, D-935): `npm run brokering:keycloak -- <folder>` (local only) runs a matrix in two throwaway realms of the dev Keycloak (a stand-in OIDC provider and a copy of myapps's settings): a new address, an existing verified user and an existing unverified one, the provider's `email_verified` true and false, Trust Email on and off, then the realm's browser logout; it writes `brokering.json` (the user's emailVerified, required actions, linked identity and the emails sent per case) and deletes both realms. `KEYCLOAK_URL` and `SMTP_HOST` point it at another Keycloak on localhost, to compare versions.

The invite limit (D-29: 10 a minute and 50 an hour per user, in the api's memory) counts B's invite requests, about 3
per family spec. The dev stack raises the hourly count to 1,000 (`APP_FAMILY_INVITES_PER_HOUR` in
`docker-compose.dev.yml` only, D-1520; production keeps 50, which `InviteLimitConfigurationTests` checks), so
consecutive local runs no longer stop at the invite; the joins stay 31 s apart for the per-minute limit. Should a run
still stop with "B's invite requests hit D-29's limit", restarting the local backend forgets the counts:

```bash
# On the laptop
cd ~/dev/finance-tracker && docker compose -f docker-compose.yml -f docker-compose.local.yml -f docker-compose.dev.yml restart backend
```

`npm run typecheck` and `npm run test:guards` (the guards' tests, with temporary files, a fake app and Keycloak and, for
the confirmation, a pseudo-terminal of util-linux's `script`) need no stack, but four of the guards drive a real browser
(`lib/guards-run.test.ts` and the confirmation's run in `lib/terminal.test.ts`): the Chromium headless shell of the pinned
Playwright, which `npx playwright install chromium` above installs. Since F8f CI runs the guards as the step
"End-to-end guards" of its Frontend job (and "CI on Ubuntu 26.04" likewise, D-129), a step and not a job, so that each
push keeps its five check runs (D-95): `npm ci`, then (since F8f-fix, D-132; CI #71 and #72 on `1eac505` failed without
it) `npx playwright install --with-deps --only-shell chromium`, then `npm run test:guards`. What CI needs is proven in a
clean container, never on the laptop, whose browsers are cached (D-133).

Writing a spec (D-119): look for a number, an amount or a date in rendered text with `wholeNumber('32.10')` from
`fixtures.ts`, never `toContainText('32.10')` or `hasText: '€40.00'`: a substring search finds 132.10, 1,032.10 and
32.105 too. `lib/spec-hygiene.test.ts` (part of `npm run test:guards`) fails on a number-like string given to
`toContainText`, `toContain`, `toMatch` or `hasText`. A test title never holds a value that changes with the clock or the
run: Playwright finds a test in each of its processes by title, and a title that differs between the runner and the
worker loses the test ("Test not found in the worker process"); pick the value inside the test (`06-time-zone`). Type
and read a date only through `dates.ts` (UX-1, D-304): `fillDate` and `expectDate` use the field's own pattern, its
placeholder, which is the account's date format; `shownDay` words a shown date for a format. Load the demo only with
`loadDemoData(page)` from `fixtures.ts` (D-586, UX-13-doc): it clicks the button, requires a 2xx from `POST
/api/demo-data`, and waits for the empty ledger's text to go and the region "Headline figures" to show "Net worth". The
empty ledger has the heading "Dashboard" too, so waiting for that heading waits for nothing (production's run 1 of UX-13
read Accounts before the demo was there). `lib/spec-hygiene.test.ts` fails on any other line of a spec or helper that
names the demo's button, with its file and line.

## Running it in production

From a clean checkout of the commit the checklist names (the deployed one), on the laptop. The first run, in OPS-2b's
deploy (D-56; ["OPS-2b's deploy checklist with the suite"](../docs/runbook-archive/checklists-OPS-2b-to-D3b.md#ops-2bs-deploy-checklist-with-the-suite)), is the exception: it runs from
`feature/qa-1`'s last commit, which QA-1b's report names, not from the deployed one, which predates the suite and its
fix of the confirmation (QA-1b).

```bash
# On the laptop
cd ~/dev/finance-tracker && git status --short && git log -1 --format='%H %s'
cd e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

`E2E_FAMILY` is `on` or `off`, as the family budget is switched in production now; the run stops if `/api/me` says
otherwise. Family acceptance needs no setting (D-1523): the specs find it out from the app (a budget's pending
summary, 200 or 404) and pass either way, so `deploy/deploy.sh acceptance on|off` changes nothing in the command; the
acceptance and snapshots specs never run in production. Before anything else it prints the target, both accounts, `E2E_FAMILY` and the suite's commit (and whether
the tree is clean), then asks you to type `E2E PROD`; anything else stops it with nothing done. Only a line typed after the question
counts: lines already waiting at the terminal, such as a pasted block's leftovers, are discarded first, and it says
how many (QA-1b). It takes about two
minutes.

The summary at the end, between `===== E2E summary =====` and `=======================`, is what you paste into the
chat:

- the start and end in UTC, the target, the commit and `E2E_FAMILY`;
- each spec, `passed` or `failed` (or `not run` after a failed sign-in, `skipped` for the family spec with
  `E2E_FAMILY=off`), with its duration;
- each account's sign-in and cleanup: `deleted …, signed out`, or why not, and then what to do by hand;
- `ABORTED: …` if the run stopped early (a sign-in that failed, or `/api/me` naming someone else);
- the artifacts' folder;
- the password search over the artifacts: `0 hits`, the files with a hit, or (D-135) `FAILED` with the files it
  couldn't search, a trace that `unzip` couldn't read because it is missing or failed, since such a file is never taken
  as empty;
- `Result: PASSED` or `FAILED`: PASSED only when every spec passed, every cleanup worked and the search found nothing
  and read everything. The exit status is 0 only for PASSED.

The artifacts are in `~/.cache/finance-tracker-e2e/prod-<UTC time>/` (mode 700): for a failed test its trace
(`npx playwright show-trace <folder>/…/trace.zip`), a screenshot and `error-context.md`; and the screenshots of the
pages spec. A trace holds the test accounts' session cookies, which the cleanup's sign-out has made void; no
password is in any of them (the run searches them and says so). Delete a run's folder when it has served:

```bash
# On the laptop
rm -rf ~/.cache/finance-tracker-e2e/prod-<UTC time>
```

## What a run leaves in production

A new user's first request for data (any `/api` endpoint but `/api/me`) provisions them (`CurrentUserResolver`,
`UserDataService.provision`, `StarterLedger.seedIfNew`): one `users` row, one `user_settings` row (base currency EUR),
one personal ledger with its one member, the starter ledger's 10 accounts and 15 categories
(`backend/src/main/resources/seed/starter-ledger.json`), no counterparty and no entry. "Delete all my data" removes all
of it, and the next request provisions it again.

The sign-in step sends only `/api/me`, which provisions nothing. The specs provision both accounts, fill and empty
them; the cleanup deletes them last through the API, after which nothing provisions them again. So after a run,
finished or not, production holds no row of `e2e-a` or `e2e-b`: `deploy/deploy.sh verify` prints the same numbers as
before the run (users, settings, ledgers and members unchanged, every `family_*` as before), unless the summary says a
cleanup failed. Keycloak keeps the two accounts, and its events log their sign-ins.

## Layout

- `playwright.config.ts`: the projects per target: `<target>-pages`, `<target>-setup` (sign-in) with its teardown
  `<target>-cleanup`, `<target>-specs` (smoke, family F7). It refuses to load without a runner.
- `scripts/local.ts`, `scripts/prod.ts`: the runners; `scripts/common.ts`: the run, the summary, the password search.
- `lib/`: the allowlist (`accounts.ts`), targets, the credentials file's checks, the identity check, the confirmation
  at the terminal (`confirm.ts`), the session folder, the summary and its reporter; the guards' tests (`*.test.ts`)
  and their fake app. `terminal.test.ts` (QA-1b) answers the confirmation in a real pseudo-terminal (`pty.ts`, through
  util-linux's `script`): an interactive bash, a pasted block as in the README's production lines, then
  `npm run test:prod-entry` (`prod-entry.ts`: `scripts/prod.ts`'s `main` with its real prompt, a credentials file of
  fake values and the fake app; `npm run e2e:prod` itself can't be pointed elsewhere), and checks the fake app's
  request log.
- `fixtures.ts`: the signed-in contexts, the watch on responses and errors, "Delete all my data", the demo's load
  (`loadDemoData`, D-586), the integrity check.
- `dates.ts`: dates typed and read in the account's format (UX-1, D-304).
- `export-steps.ts`: D4a's export of an account: its file and summary through the API, the format and the balances
  checked (D-240 to D-242), and since D4b the file imported back as a dry run, which rolls everything back (D-256,
  D-259); smoke and family F8 call it.
- `specs/`: the specs in their order, the sign-in, the cleanup.
