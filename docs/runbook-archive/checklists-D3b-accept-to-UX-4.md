# Runbook archive: deploy checklists, D3b-accept to UX-4 (2026-10-13 to 2026-11-08)

Moved verbatim from [deploy/RUNBOOK.md](../../deploy/RUNBOOK.md) (D-1447, D-1448); only link targets differ. Deployed stages' records: never run them again.

## UX-4's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after UX-4, the commit UX-4's report names in full. M holds this
checklist, so the checklist can't name M's hash itself: every block below that takes it says `<M>`; type M's full hash
(40 characters) there before pasting the block (D-226). Pasted as it is, bash reads `<M>` as a redirection and runs
nothing of the line. **Stage:** `UX-4` (`deploy/checks/UX-4.sql` and `UX-4.expected`, 9 lines, structure and invariants
only: Flyway V16, the import's four sync columns and their all-or-none rules, `account.archived_at`, no unbalanced
entry; no count, so nothing in it changes with an import; tried on production's dump of 2026-11-07T02:36Z, at V16).
UX-4 is the Accounts page: an archived account's amounts that don't round to 0 shown, such an account listed with "Show
archived" off, the page at 375 px (D-382); and no decision number in any text a screen shows, the backend's import and
family messages included (D-384). **Migration:** none (Flyway stays at V16, D-385). **It writes no data**, and changes
no stored entry; in the importer only the wording of messages changes (D-385). **The switch:** on
(`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z) before, during and after. **The suite:** from a clean
checkout of M, with `E2E_FAMILY=on`; it replaces the browser checks and the smoke test (D-51, D-56); its `dashboard`
spec now also has step 8: on the demo, an account archived empty and given €0.01 listed with "Show archived" off with
its €0.01 and the Assets total matching its rows, and at 375 px the Accounts page with "Show archived" on, a "By person"
account's details and a refusal's row, no wider than the screen, every button inside it (D-382, D-390). **The rollback
target:** `7bacaf0` (UX-3's code, on the same V16), with no condition of its own: UX-4 has no migration and writes no
data. **The time (D-125):** no step between 03:30 and 04:30 UTC; the last block (a rollback for a site that is down) is
the exception. This checklist is for this deploy only.

**When.** At any time the PM chooses. November's step 12 is rehearsed on the code production runs then (D-220). UX-4
changes only the wording of the import's messages (D-384, D-385): both participants' dry runs of `export-2026-11-05`
on production's dump gave the same outcome, totals, check and messages on `7bacaf0` and on UX-4 once "(D-n)" is
stripped (D-391), so a rehearsal on `7bacaf0` holds for M but for those numbers.

Rules for every block (CLAUDE.md, "Deploy checklists"): paste one block at a time, and the next only once the shell
prompt (`root@auth-1:…#` on the server, yours on the laptop) has returned. A server block starts with
`cd /opt/finance-tracker &&`, or is wrapped in `cd /opt/finance-tracker && {` … `}`, so that pasted on the laptop it
does nothing; a laptop block starts with `cd ~/dev/finance-tracker &&` (or `cd ~/dev/finance-tracker/e2e &&`), or is
wrapped in `cd ~/dev/finance-tracker && {` … `}`, so that pasted on the server it does nothing (D-330, D-334). A
command that asks a question (`deploy.sh run`, `finish`, `rollback.sh`, and on the laptop `npm run e2e:prod`) is alone
in its block; type its answer on the keyboard, after the question, never paste it. Every laptop git command that can
page runs as `git --no-pager`, and a dirty tree stops a chain (`test -z "$(git status --porcelain)"`), D-127. Each step
closes with its output pasted, never a confirmation in words (D-222). Don't start "CI on Ubuntu 26.04" before step 9.

What runs and why:

- `run` is the clone's script, `7bacaf0`'s (bash reads it, with `common.sh`, before the merge): its step 1.1 refuses a
  scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-126, D-128, D-131); its gate
  (1.5) counts only the check runs of `ci.yml`'s runs (D-280). Step 1.3 requires M to be `origin/main` after `git
  fetch` and a fast-forward of `HEAD` (`7bacaf0`), lists the commits from `7bacaf0` to M (`04a96fc`, UX-3's deploy
  recorded, then UX-4's, the last of them M), `Migrations added: none`, and under `deploy/` three files: `RUNBOOK.md`,
  `checks/UX-4.expected` and `checks/UX-4.sql`. `finance.caddy`, the postgres service and `pg-backup/finance.conf` don't
  change.
- Both images change (`backend/`, `frontend/`): both are rebuilt and recreated, and signed-in sessions end. The api
  finds nothing to migrate (`Schema "app" is up to date. No migration necessary.`).
- 1.7 and 4.3 count the numbers with `numbers.sql` (24 numbers, unchanged), the same before and after.
- 3.2 keeps the running images (`7bacaf0`'s, as UX-3's `finish` left them) as
  `:7bacaf07e775fd8f6d635c7b6575b6fe3afacace` and `:previous`; `/root/finance-tracker.previous` then names `7bacaf0`.
- 4.4 compares `UX-4.sql`'s output with `UX-4.expected`. A difference in any line is a fault: stop and send the diff.
- **The rollback target after this deploy is `7bacaf0`**, with no condition of its own: the same schema, and no row
  UX-4 writes.

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with UX-4's subject (on `feature/family-budget`); `origin/main`
`7bacaf07e775fd8f6d635c7b6575b6fe3afacace` (UX-3); `origin/feature/family-budget` M if UX-4 is pushed, else
`7bacaf07e775fd8f6d635c7b6575b6fe3afacace` too; the commits of `origin/main..feature/family-budget`, `04a96fc`
and UX-4's, the last of them M; `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`, another hash, or any line
of `git status`: stop and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted UX-4
and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see `Updating 7bacaf0..<M's 7 characters>` and `Fast-forward` for the merge (or `Already up to date.` if
`main` is at M already), the push of both branches (or `Everything up-to-date`), and M in full with its parent and
UX-4's subject. A dirty tree stops the chain before the merge, with no message: run `git status` and tell the PM. `Not
possible to fast-forward`, or another hash: stop.

CI on M, read only, from GitHub's public API, once the jobs have had time to finish (about fifteen minutes). First the
runs with their jobs; type M:

```bash
# On the laptop
cd ~/dev/finance-tracker && {
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
}
```

You should see `CI`, `push`, once on `main` and once on `feature/family-budget` (D-95), attempt 1, each `completed
success`, each with its five jobs `Backend`, `Frontend`, `Web image`, `Deploy scripts` and `Dependency updates`,
`completed success`; and none or some `Monitor #n schedule main`, each with its job `Monitor` (D-276; `run`'s gate
doesn't count them, D-280). No "CI on Ubuntu 26.04" run. Then the check runs:

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && curl -fsS -H 'Accept: application/vnd.github+json' "https://api.github.com/repos/sergeyzoloto/finance-tracker/commits/$M/check-runs?per_page=100" | python3 -c 'import json, sys; d = json.load(sys.stdin); print(d["total_count"]); [print(r["name"], r["status"], r["conclusion"]) for r in d["check_runs"]]'
```

You should see 10 plus the number of `Monitor` runs, the five names twice each, each `completed success`. The two
Backend runs ran the test classes in random order with their run numbers as seeds (D-99); a failure of either is a
real fault: stop. A failure only of a Frontend job may be re-run once (D-94). A failed `Monitor` run is production's,
not M's: send it to the PM, who decides whether to go on. Anything else: stop.

**2. On the server: the pre-flight, read only.** Send its whole output to the PM before going on.

```bash
# On the server (read only)
cd /opt/finance-tracker && {
date -u '+Now: %Y-%m-%dT%H:%M:%SZ, %s seconds since the epoch'
echo "Scheduled shutdown: $(cat /run/systemd/shutdown/scheduled 2>&1)"
echo "Reboot required: $(cat /var/run/reboot-required 2>&1)"
docker version -f 'Docker server {{.Server.Version}}, {{.Server.Os}}/{{.Server.Arch}}'; docker compose version
docker info -f 'Image store: {{json .DriverStatus}}'
git log -1 --format='Clone: %H %s'; git status --short; echo "previous file: $(cat /root/finance-tracker.previous)"
cat /var/lib/finance-deploy/last-good
cat /var/lib/finance-deploy/contents
tail -n 6 /var/lib/finance-deploy/history
ls -1 /var/lib/finance-deploy/runs | tail -n 5
docker inspect -f '{{.Name}} image {{.Image}} content {{with .ImageManifestDescriptor}}{{.Digest}}{{end}} started {{.State.StartedAt}}' finance-tracker-api finance-tracker-web
docker image ls -a --no-trunc --format '{{.ID}} {{.Repository}}:{{.Tag}}' | grep finance-tracker-
for i in finance-tracker-api:previous finance-tracker-api:latest finance-tracker-web:previous finance-tracker-web:latest; do echo "$i content: $(docker image inspect --platform linux/amd64 -f '{{.Id}}' "$i" 2>&1)"; done
docker logs --since "$(docker inspect -f '{{.State.StartedAt}}' finance-tracker-api)" finance-tracker-api 2>&1 | grep -E 'Successfully applied|Schema "app" is up to date|Family ledgers \(D-25\)|Started FinanceTrackerApplication'
grep -c '^FAMILY_LEDGERS_ENABLED=true$' deploy/app/.env; stat -c '%a %U %n' deploy/app/.env deploy/app/.env.2*
}
```

You should see:

- `Now:` outside 03:30 to 04:30 UTC (D-125). `Scheduled shutdown: cat: /run/systemd/shutdown/scheduled: No such file
  or directory`; a scheduled reboot isn't a stop by hand (`run` decides by D-131 in its step 1.1): start step 4 only if
  it is at least 2 hours after the moment you start it. Send the line either way. `Reboot required:` either `No such
  file or directory` or `*** System restart required ***`, neither a stop by itself.
- Docker server 29.8.2, linux/amd64 (or a later patch the PM knows of); Compose; `Image store:
  [["driver-type","io.containerd.snapshotter.v1"]]`.
- `Clone: 7bacaf07e775fd8f6d635c7b6575b6fe3afacace feat: equity by period on the dashboard, an account archived only
  at zero, D-366 to D-380 (UX-3)`; `git status --short` printing
  **nothing**; `previous file: 3b2206a990fcda1574a04d39b71e29cd99618a29`.
- `last-good`, `contents` and the history's last lines as UX-3's `finish` left them (the runbook's "Deployed revisions"
  and "Production now"): `commit=7bacaf0…`, its two images (api `sha256:43612dbd…`, web `sha256:4c4a815b…`) and
  contents (`sha256:ce2e0e0d…`, `sha256:ad94fbea…`), `source=deploy`, `finish=passed 2026-11-08T10:38:18Z`; the
  history ending with UX-3's `good 7bacaf0…` and its refused rollback acceptance; the newest run folders UX-3's run
  (`2026-11-08T093754Z-7bacaf0`) and that acceptance (`2026-11-08T103850Z-rollback-3b2206a`).
- The containers on the images of `last-good` (and their contents), started at UX-3's run (2026-11-08T10:00Z) or at a
  later reboot (not a stop, but say so); `:previous` and `:3b2206a…` as UX-3's 3.2 left them; `:latest` the running
  images.
- The api's start: `Schema "app" is up to date. No migration necessary.` the D-25 line "on" and `Started FinanceTrackerApplication`; `1`; `600 root` for
  `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-3
```

You should see `verify UX-3 at 7bacaf0 …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V16, the D-25 line "on", `UX-3.expected`'s 5
lines, and the 24 numbers. Keep them: step 4 prints them again and step 7 compares with them. Before November's step 12
they are October's figures' **after** numbers, as D4c's, UX-2's and UX-3's deploys left them; a participant writing in the app
since (the owner's first commit on D4c's code adds his sides to `imported_family_sides`, D-342) explains a difference in
his own lines only.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> UX-4
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot at least 2 hours away; less, and it refuses
  here).
- 1.2: `HEAD: 7bacaf0 feat: equity by period on the dashboard, …`, the running images, `Last good
  deploy: 7bacaf0 … (deploy)`, status `good`, both images "the recorded image", the read-only role's line.
- 1.3: the fetch; the commits from `7bacaf0` to M, `04a96fc` then UX-4's, the last of them M; `Migrations added:
  none`; under `deploy/`: `RUNBOOK.md`, `checks/UX-4.expected`, `checks/UX-4.sql`.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (Backend, Dependency updates, Deploy scripts, Frontend, Web image)`, CI's own only (D-280). 1.6: the UX-4
  files. 1.7: step 3's 24 numbers.
- 1.8: a fresh dump, `PASS`, the before-dump preserved with its SHA-256. Note the dump's name.
- 2: `Deploy <M's 7 characters> (<its subject>), stage UX-4, over 7bacaf0.`; type the 7 characters.
- 3.1: `Fast-forward`. 3.2: `7bacaf0`'s images kept as `:7bacaf07e775fd8f6d635c7b6575b6fe3afacace` and `:previous`,
  the oldest kept revision's tags removed. 3.3: api built (Maven: a few minutes), web built. 3.4: both recreated. 3.5:
  `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5 as expected`.
- 4.1: `Schema "app" is up to date. No migration necessary.`, `Latest row: 16 user date format true; the highest
  migration in <M>: V16`, `Started: …`. 4.2: the D-25 line "on". 4.3: `The same numbers`. 4.4: `UX-4.expected`'s 9
  lines. 4.5: `finance.conf: not installed (unchanged)`. 4.6: an after-dump, `PASS`.
- 5: the summary, `Numbers: the same before and after (…)`, then `Left for you: … deploy/deploy.sh finish`: here, the
  suite of step 5.

A FAILED line: stop, send it to the PM; it prints the rollback command, which isn't run (the last block).

**5. On the laptop: the end-to-end suite against production** (D-51, D-56), not between 03:30 and 04:30 UTC, from a
clean checkout of M:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout main && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s'
```

You should see M in full. Nothing after the checkout means a dirty tree: stop. Another commit: stop.

Then the suite, alone in its block. Read its banner (https://app.finance-nl.com, `e2e-a (e2e-a@finance-nl.com)`, `e2e-b
(e2e-b@finance-nl.com)`, `E2E_FAMILY: on`, M and "clean tree"), then type `E2E PROD` after the question.

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

Paste its summary, from `===== E2E summary =====` to `=======================`. You should see `Commit:` M `(clean
tree)`, `E2E_FAMILY: on`, `pages passed` (2 tests), `sign-in passed`, `smoke passed`, `family F7 passed`, `family F8
passed`, `export passed`, `family F8d passed`, `import passed`, `member import passed`,
`new-family skipped` (D-163, local only), `time-zone passed` (2 tests), `dashboard passed` (UX-3's checks, and UX-4's
step 7 and UX-4's step 8: an archived account's €0.01 listed and shown, the Assets total matching its rows, and the
Accounts page at 375 px), `cleanup passed`, both
accounts signed in, their data deleted and signed out, `Password search over the artifacts: 0 hits`, `Result: PASSED`.
D-58 and D-59 apply as in D4b's checklist.

Left to check by hand, before `finish`: nothing. D-382's 375 px and archived amounts are step 8 of `dashboard`; D-384's
texts are the tests on both sides (`ScreenTextTests`, `screenTexts.test.ts`). If the owner wants to see his own
Accounts page (3 of his 14 archived accounts listed with "Show archived" off, D-391), it is read only, and not a step of
this deploy.

**6. On the server: finish**, only after step 5, alone in its block; `yes` to both only if step 5's summary says
`Result: PASSED` with 0 password hits; otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify UX-4, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-4
```

You should see `verify UX-4 at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V16, the D-25 line "on", `UX-4.expected`'s 9 lines, and step 3's 24 numbers, the same.
A participant writing meanwhile explains a difference in his own lines only; judge it before going on. From UX-4's
deploy on, step 12's 12.1 and 12.10 use `verify UX-4`.

**8. Acceptance: `rollback.sh 7bacaf0` goes to its question**, changing nothing. The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:7bacaf07e775fd8f6d635c7b6575b6fe3afacace finance-tracker-web:7bacaf07e775fd8f6d635c7b6575b6fe3afacace; cat /var/lib/finance-deploy/last-good; }
```

You should see `7bacaf07e775fd8f6d635c7b6575b6fe3afacace`; the api's and the web's previous images twice each (step
2's running images, as UX-3's `finish` left them: api `sha256:43612dbd…`, web `sha256:4c4a815b…`); and `last-good`
with `commit=` M and `finish=passed …`.

`rollback.sh 7bacaf0`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 7bacaf0
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: 7bacaf0 feat: equity by period on the dashboard, …, the commit HEAD's deploy replaced
(…-<M's 7 characters>); its status, its newest line in the history: good`; step 3 the images accepted; step 4
`Flyway's latest row: 16 user date format true; the target's highest migration: V16` and no condition line (the
conditions are for targets below V7, V11, V13 and V14); then the question, and after `no`: `REFUSED at "5.
Confirmation": not confirmed` and "Nothing changed." Then the block above again: the same lines.

**9. CI on Ubuntu 26.04 (D-44, D-124)**, last, only now, on M deployed and finished. On GitHub, Actions → "CI on Ubuntu
26.04" → "Run workflow" on `main`, **exactly once**, and wait for it to the end. If `main` has moved past M by then, run
it under D-60: a temporary branch at exactly M, deleted afterwards. Then, read only, type M:

```bash
# On the laptop
cd ~/dev/finance-tracker && {
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("workflows/ci-ubuntu-26.yml/runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], "id", r["id"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
}
```

You should see `1 runs`: `CI on Ubuntu 26.04`, its number and id, `workflow_dispatch main attempt 1 completed success`,
and Backend, Frontend, Web image and Deploy scripts each `completed success`. Two runs mean a second dispatch, which
cancels the first (D-124): send both to the PM.

**10. Last, only for a failed deploy where the site is down: the rollback**, alone in its block, at any hour; type
`ROLLBACK 7bacaf0` at its question. It goes to `7bacaf0`, UX-3's code and its deploy scripts, on the same V16; no
condition of its own. A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 7bacaf0
```

## UX-3's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after UX-3, the commit UX-3's report names in full. M holds this
checklist, so the checklist can't name M's hash itself: every block below that takes it says `<M>`; type M's full hash
(40 characters) there before pasting the block (D-226). Pasted as it is, bash reads `<M>` as a redirection and runs
nothing of the line. **Stage:** `UX-3` (`deploy/checks/UX-3.sql` and `UX-3.expected`, 5 lines, structure and invariants
only: Flyway V16, OPENING_BALANCE and FX_EXCHANGE only as system equity accounts, `account.archived_at`, no archived
UNALLOCATED, no unbalanced entry; no count, so nothing in it changes with an import; tried on production's dump of
2026-11-07T02:36Z, at V16). UX-3 is equity by period in the dashboard's Balances card, "Accumulated reserve" and
"Result for the period" (D-367 to D-369), an archived account below a minor unit not listed (D-364) and an account
archived only at zero (D-366). **Migration:** none (Flyway stays at V16, D-370). **It writes no data**, and changes no
stored entry (D-370). **The switch:** on (`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z) before,
during and after. **The suite:** from a clean checkout of M, with `E2E_FAMILY=on`; it replaces the browser checks and
the smoke test (D-51, D-56); its `dashboard` spec now also checks, on the demo, "Result for the period" against the Net
of "Income and expenses", the equity lines against Equity's total, and archiving "Current account" refused and an empty
account archived and restored (D-378). **The rollback target:** `3b2206a` (UX-2's code, on the same V16), with no
condition of its own: UX-3 has no migration and writes no data, and an account archived under UX-3's rule is one
UX-2's code also lets be archived. **The time (D-125):** no step between 03:30 and
04:30 UTC; the last block (a rollback for a site that is down) is the exception. This checklist is for this deploy only.

**When.** At any time the PM chooses. November's step 12 is rehearsed on the code production runs then (D-220); UX-3
changes no import or export code (D-370), so a rehearsal on `3b2206a` holds for M too.

Rules for every block (CLAUDE.md, "Deploy checklists"): paste one block at a time, and the next only once the shell
prompt (`root@auth-1:…#` on the server, yours on the laptop) has returned. A server block starts with
`cd /opt/finance-tracker &&`, or is wrapped in `cd /opt/finance-tracker && {` … `}`, so that pasted on the laptop it
does nothing; a laptop block starts with `cd ~/dev/finance-tracker &&` (or `cd ~/dev/finance-tracker/e2e &&`), or is
wrapped in `cd ~/dev/finance-tracker && {` … `}`, so that pasted on the server it does nothing (D-330, D-334). A
command that asks a question (`deploy.sh run`, `finish`, `rollback.sh`, and on the laptop `npm run e2e:prod`) is alone
in its block; type its answer on the keyboard, after the question, never paste it. Every laptop git command that can
page runs as `git --no-pager`, and a dirty tree stops a chain (`test -z "$(git status --porcelain)"`), D-127. Each step
closes with its output pasted, never a confirmation in words (D-222). Don't start "CI on Ubuntu 26.04" before step 9.

What runs and why:

- `run` is the clone's script, `3b2206a`'s (bash reads it, with `common.sh`, before the merge): its step 1.1 refuses a
  scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-126, D-128, D-131); its gate
  (1.5) counts only the check runs of `ci.yml`'s runs (D-280). Step 1.3 requires M to be `origin/main` after `git
  fetch` and a fast-forward of `HEAD` (`3b2206a`), lists the commits from `3b2206a` to M (`c1b4edb`, UX-2's deploy
  recorded, then UX-3's, the last of them M), `Migrations added: none`, and under `deploy/` three files: `RUNBOOK.md`,
  `checks/UX-3.expected` and `checks/UX-3.sql`. `finance.caddy`, the postgres service and `pg-backup/finance.conf` don't
  change.
- Both images change (`backend/`, `frontend/`): both are rebuilt and recreated, and signed-in sessions end. The api
  finds nothing to migrate (`Schema "app" is up to date. No migration necessary.`).
- 1.7 and 4.3 count the numbers with `numbers.sql` (24 numbers, unchanged), the same before and after.
- 3.2 keeps the running images (`3b2206a`'s, as UX-2's `finish` left them) as
  `:3b2206a990fcda1574a04d39b71e29cd99618a29` and `:previous`; `/root/finance-tracker.previous` then names `3b2206a`.
- 4.4 compares `UX-3.sql`'s output with `UX-3.expected`. A difference in any line is a fault: stop and send the diff.
- **The rollback target after this deploy is `3b2206a`**, with no condition of its own: the same schema, and no row
  UX-3 writes.

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with UX-3's subject (on `feature/family-budget`); `origin/main`
`3b2206a990fcda1574a04d39b71e29cd99618a29` (UX-2); `origin/feature/family-budget` M if UX-3 is pushed, else
`3b2206a990fcda1574a04d39b71e29cd99618a29` too; the commits of `origin/main..feature/family-budget`, `c1b4edb`
and UX-3's, the last of them M; `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`, another hash, or any line
of `git status`: stop and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted UX-3
and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see `Updating 3b2206a..<M's 7 characters>` and `Fast-forward` for the merge (or `Already up to date.` if
`main` is at M already), the push of both branches (or `Everything up-to-date`), and M in full with its parent and
UX-3's subject. A dirty tree stops the chain before the merge, with no message: run `git status` and tell the PM. `Not
possible to fast-forward`, or another hash: stop.

CI on M, read only, from GitHub's public API, once the jobs have had time to finish (about fifteen minutes). First the
runs with their jobs; type M:

```bash
# On the laptop
cd ~/dev/finance-tracker && {
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
}
```

You should see `CI`, `push`, once on `main` and once on `feature/family-budget` (D-95), attempt 1, each `completed
success`, each with its five jobs `Backend`, `Frontend`, `Web image`, `Deploy scripts` and `Dependency updates`,
`completed success`; and none or some `Monitor #n schedule main`, each with its job `Monitor` (D-276; `run`'s gate
doesn't count them, D-280). No "CI on Ubuntu 26.04" run. Then the check runs:

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && curl -fsS -H 'Accept: application/vnd.github+json' "https://api.github.com/repos/sergeyzoloto/finance-tracker/commits/$M/check-runs?per_page=100" | python3 -c 'import json, sys; d = json.load(sys.stdin); print(d["total_count"]); [print(r["name"], r["status"], r["conclusion"]) for r in d["check_runs"]]'
```

You should see 10 plus the number of `Monitor` runs, the five names twice each, each `completed success`. The two
Backend runs ran the test classes in random order with their run numbers as seeds (D-99); a failure of either is a
real fault: stop. A failure only of a Frontend job may be re-run once (D-94). A failed `Monitor` run is production's,
not M's: send it to the PM, who decides whether to go on. Anything else: stop.

**2. On the server: the pre-flight, read only.** Send its whole output to the PM before going on.

```bash
# On the server (read only)
cd /opt/finance-tracker && {
date -u '+Now: %Y-%m-%dT%H:%M:%SZ, %s seconds since the epoch'
echo "Scheduled shutdown: $(cat /run/systemd/shutdown/scheduled 2>&1)"
echo "Reboot required: $(cat /var/run/reboot-required 2>&1)"
docker version -f 'Docker server {{.Server.Version}}, {{.Server.Os}}/{{.Server.Arch}}'; docker compose version
docker info -f 'Image store: {{json .DriverStatus}}'
git log -1 --format='Clone: %H %s'; git status --short; echo "previous file: $(cat /root/finance-tracker.previous)"
cat /var/lib/finance-deploy/last-good
cat /var/lib/finance-deploy/contents
tail -n 6 /var/lib/finance-deploy/history
ls -1 /var/lib/finance-deploy/runs | tail -n 5
docker inspect -f '{{.Name}} image {{.Image}} content {{with .ImageManifestDescriptor}}{{.Digest}}{{end}} started {{.State.StartedAt}}' finance-tracker-api finance-tracker-web
docker image ls -a --no-trunc --format '{{.ID}} {{.Repository}}:{{.Tag}}' | grep finance-tracker-
for i in finance-tracker-api:previous finance-tracker-api:latest finance-tracker-web:previous finance-tracker-web:latest; do echo "$i content: $(docker image inspect --platform linux/amd64 -f '{{.Id}}' "$i" 2>&1)"; done
docker logs --since "$(docker inspect -f '{{.State.StartedAt}}' finance-tracker-api)" finance-tracker-api 2>&1 | grep -E 'Successfully applied|Schema "app" is up to date|Family ledgers \(D-25\)|Started FinanceTrackerApplication'
grep -c '^FAMILY_LEDGERS_ENABLED=true$' deploy/app/.env; stat -c '%a %U %n' deploy/app/.env deploy/app/.env.2*
}
```

You should see:

- `Now:` outside 03:30 to 04:30 UTC (D-125). `Scheduled shutdown: cat: /run/systemd/shutdown/scheduled: No such file
  or directory`; a scheduled reboot isn't a stop by hand (`run` decides by D-131 in its step 1.1): start step 4 only if
  it is at least 2 hours after the moment you start it. Send the line either way. `Reboot required:` either `No such
  file or directory` or `*** System restart required ***`, neither a stop by itself.
- Docker server 29.8.2, linux/amd64 (or a later patch the PM knows of); Compose; `Image store:
  [["driver-type","io.containerd.snapshotter.v1"]]`.
- `Clone: 3b2206a990fcda1574a04d39b71e29cd99618a29 feat: the dashboard's totals as net worth's, open loans below a
  minor unit, the entry list and category lists at 375 px, D-348 to D-363 (UX-2)`; `git status --short` printing
  **nothing**; `previous file: df402d093fd406686f5cf7e30bfe964f9512dde3`.
- `last-good`, `contents` and the history's last lines as UX-2's `finish` left them (the runbook's "Deployed revisions"
  and "Production now"): `commit=3b2206a…`, its two images (api `sha256:99f6576b…`, web `sha256:c15d8686…`) and
  contents (`sha256:73c7bb02…`, `sha256:dbdf0c1a…`), `source=deploy`, `finish=passed 2026-11-07T19:24:12Z`; the
  history ending with UX-2's `good 3b2206a…` and its refused rollback acceptance; the newest run folders UX-2's run
  (`2026-11-07T185318Z-3b2206a`) and that acceptance (`2026-11-07T192441Z-rollback-df402d0`).
- The containers on the images of `last-good` (and their contents), started at UX-2's run (2026-11-07T19:16Z) or at a
  later reboot (not a stop, but say so); `:previous` and `:df402d0…` as UX-2's 3.2 left them; `:latest` the running
  images.
- The api's start: `Schema "app" is up to date. No migration necessary.` the D-25 line "on" and `Started FinanceTrackerApplication`; `1`; `600 root` for
  `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-2
```

You should see `verify UX-2 at 3b2206a …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V16, the D-25 line "on", `UX-2.expected`'s 5
lines, and the 24 numbers. Keep them: step 4 prints them again and step 7 compares with them. Before November's step 12
they are October's figures' **after** numbers, as D4c's and UX-2's deploys left them; a participant writing in the app
since (the owner's first commit on D4c's code adds his sides to `imported_family_sides`, D-342) explains a difference in
his own lines only.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> UX-3
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot at least 2 hours away; less, and it refuses
  here).
- 1.2: `HEAD: 3b2206a feat: the dashboard's totals as net worth's, …`, the running images, `Last good
  deploy: 3b2206a … (deploy)`, status `good`, both images "the recorded image", the read-only role's line.
- 1.3: the fetch; the commits from `3b2206a` to M, `c1b4edb` then UX-3's, the last of them M; `Migrations added:
  none`; under `deploy/`: `RUNBOOK.md`, `checks/UX-3.expected`, `checks/UX-3.sql`.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (Backend, Dependency updates, Deploy scripts, Frontend, Web image)`, CI's own only (D-280). 1.6: the UX-3
  files. 1.7: step 3's 24 numbers.
- 1.8: a fresh dump, `PASS`, the before-dump preserved with its SHA-256. Note the dump's name.
- 2: `Deploy <M's 7 characters> (<its subject>), stage UX-3, over 3b2206a.`; type the 7 characters.
- 3.1: `Fast-forward`. 3.2: `3b2206a`'s images kept as `:3b2206a990fcda1574a04d39b71e29cd99618a29` and `:previous`,
  the oldest kept revision's tags removed. 3.3: api built (Maven: a few minutes), web built. 3.4: both recreated. 3.5:
  `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5 as expected`.
- 4.1: `Schema "app" is up to date. No migration necessary.`, `Latest row: 16 user date format true; the highest
  migration in <M>: V16`, `Started: …`. 4.2: the D-25 line "on". 4.3: `The same numbers`. 4.4: `UX-3.expected`'s 5
  lines. 4.5: `finance.conf: not installed (unchanged)`. 4.6: an after-dump, `PASS`.
- 5: the summary, `Numbers: the same before and after (…)`, then `Left for you: … deploy/deploy.sh finish`: here, the
  suite of step 5.

A FAILED line: stop, send it to the PM; it prints the rollback command, which isn't run (the last block).

**5. On the laptop: the end-to-end suite against production** (D-51, D-56), not between 03:30 and 04:30 UTC, from a
clean checkout of M:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout main && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s'
```

You should see M in full. Nothing after the checkout means a dirty tree: stop. Another commit: stop.

Then the suite, alone in its block. Read its banner (https://app.finance-nl.com, `e2e-a (e2e-a@finance-nl.com)`, `e2e-b
(e2e-b@finance-nl.com)`, `E2E_FAMILY: on`, M and "clean tree"), then type `E2E PROD` after the question.

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

Paste its summary, from `===== E2E summary =====` to `=======================`. You should see `Commit:` M `(clean
tree)`, `E2E_FAMILY: on`, `pages passed` (2 tests), `sign-in passed`, `smoke passed`, `family F7 passed`, `family F8
passed`, `export passed`, `family F8d passed`, `import passed`, `member import passed`,
`new-family skipped` (D-163, local only), `time-zone passed` (2 tests), `dashboard passed` (UX-2's checks, and UX-3's
step 7: the result as the Net, the equity lines adding up, the refusal to archive with money and an empty account
archived and restored), `cleanup passed`, both
accounts signed in, their data deleted and signed out, `Password search over the artifacts: 0 hits`, `Result: PASSED`.
D-58 and D-59 apply as in D4b's checklist.

Left to check by hand, before `finish`: nothing. D-364 (an archived account below a minor unit) needs an archived
account with such an amount, which the test accounts' demo doesn't have, and "Balances on" before From or before To in
both modes is covered by the frontend tests (`UX3.test.tsx`). If the owner wants to see the Balances card on his own
data, his dashboard on "This month" and "Previous year" is the place, read only, and not a step of this deploy; archiving
one of his own accounts is not part of it either.

**6. On the server: finish**, only after step 5, alone in its block; `yes` to both only if step 5's summary says
`Result: PASSED` with 0 password hits; otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify UX-3, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-3
```

You should see `verify UX-3 at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V16, the D-25 line "on", `UX-3.expected`'s 5 lines, and step 3's 24 numbers, the same.
A participant writing meanwhile explains a difference in his own lines only; judge it before going on. From UX-3's
deploy on, step 12's 12.1 and 12.10 use `verify UX-3`.

**8. Acceptance: `rollback.sh 3b2206a` goes to its question**, changing nothing. The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:3b2206a990fcda1574a04d39b71e29cd99618a29 finance-tracker-web:3b2206a990fcda1574a04d39b71e29cd99618a29; cat /var/lib/finance-deploy/last-good; }
```

You should see `3b2206a990fcda1574a04d39b71e29cd99618a29`; the api's and the web's previous images twice each (step
2's running images, as UX-2's `finish` left them: api `sha256:99f6576b…`, web `sha256:c15d8686…`); and `last-good`
with `commit=` M and `finish=passed …`.

`rollback.sh 3b2206a`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 3b2206a
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: 3b2206a feat: the dashboard's totals as net worth's, …, the commit HEAD's deploy replaced
(…-<M's 7 characters>); its status, its newest line in the history: good`; step 3 the images accepted; step 4
`Flyway's latest row: 16 user date format true; the target's highest migration: V16` and no condition line (the
conditions are for targets below V7, V11, V13 and V14); then the question, and after `no`: `REFUSED at "5.
Confirmation": not confirmed` and "Nothing changed." Then the block above again: the same lines.

**9. CI on Ubuntu 26.04 (D-44, D-124)**, last, only now, on M deployed and finished. On GitHub, Actions → "CI on Ubuntu
26.04" → "Run workflow" on `main`, **exactly once**, and wait for it to the end. If `main` has moved past M by then, run
it under D-60: a temporary branch at exactly M, deleted afterwards. Then, read only, type M:

```bash
# On the laptop
cd ~/dev/finance-tracker && {
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("workflows/ci-ubuntu-26.yml/runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], "id", r["id"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
}
```

You should see `1 runs`: `CI on Ubuntu 26.04`, its number and id, `workflow_dispatch main attempt 1 completed success`,
and Backend, Frontend, Web image and Deploy scripts each `completed success`. Two runs mean a second dispatch, which
cancels the first (D-124): send both to the PM.

**10. Last, only for a failed deploy where the site is down: the rollback**, alone in its block, at any hour; type
`ROLLBACK 3b2206a` at its question. It goes to `3b2206a`, UX-2's code and its deploy scripts, on the same V16; no
condition of its own. A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 3b2206a
```

## UX-2's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after UX-2, the commit UX-2's report names in full. M holds this
checklist, so the checklist can't name M's hash itself: every block below that takes it says `<M>`; type M's full hash
(40 characters) there before pasting the block (D-226). Pasted as it is, bash reads `<M>` as a redirection and runs
nothing of the line. **Stage:** `UX-2` (`deploy/checks/UX-2.sql` and `UX-2.expected`, 5 lines, structure and invariants
only: Flyway V16, `account.archived_at`, no archived UNALLOCATED, V16's date format check, no unbalanced entry; no count,
so nothing in it changes with an import; tried on a throwaway database at V16). UX-2 is the dashboard's totals in the
base currency as net worth's, each rounded once (D-348), archived accounts that hold money listed in the balances
(D-355), open loans without amounts below a minor unit (D-349), "Owed to you" (D-350), the entry list and the category
lists at 375 px (D-351, D-352) and no decision number on a screen (D-353). **Migration:** none (Flyway stays at V16,
D-354). **It writes no data.** **The switch:** on (`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z) before,
during and after. **The suite:** from a clean checkout of M, with `E2E_FAMILY=on`; it replaces the browser checks and
the smoke test (D-51, D-56); its `dashboard` spec now also checks the Balances' Assets total against "You have" (D-348)
and, with the demo loaded, the entry list, the categories and the family budget's categories at 375 px (D-351, D-352,
D-356). **The rollback target:** `df402d0` (D4c's code, on the same V16), with no condition of its own: its code ignores
the balances' new `archived` field, which only the frontend reads. **The time (D-125):** no step between 03:30 and
04:30 UTC; the last block (a rollback for a site that is down) is the exception. This checklist is for this deploy only.

**When.** At any time the PM chooses. November's step 12 is rehearsed on the code production runs then (D-220); UX-2
changes no import or export code (D-354), so a rehearsal on `df402d0` holds for M too.

Rules for every block (CLAUDE.md, "Deploy checklists"): paste one block at a time, and the next only once the shell
prompt (`root@auth-1:…#` on the server, yours on the laptop) has returned. A server block starts with
`cd /opt/finance-tracker &&`, or is wrapped in `cd /opt/finance-tracker && {` … `}`, so that pasted on the laptop it
does nothing; a laptop block starts with `cd ~/dev/finance-tracker &&` (or `cd ~/dev/finance-tracker/e2e &&`), or is
wrapped in `cd ~/dev/finance-tracker && {` … `}`, so that pasted on the server it does nothing (D-330, D-334). A
command that asks a question (`deploy.sh run`, `finish`, `rollback.sh`, and on the laptop `npm run e2e:prod`) is alone
in its block; type its answer on the keyboard, after the question, never paste it. Every laptop git command that can
page runs as `git --no-pager`, and a dirty tree stops a chain (`test -z "$(git status --porcelain)"`), D-127. Each step
closes with its output pasted, never a confirmation in words (D-222). Don't start "CI on Ubuntu 26.04" before step 9.

What runs and why:

- `run` is the clone's script, `df402d0`'s (bash reads it, with `common.sh`, before the merge): its step 1.1 refuses a
  scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-126, D-128, D-131); its gate
  (1.5) counts only the check runs of `ci.yml`'s runs (D-280). Step 1.3 requires M to be `origin/main` after `git
  fetch` and a fast-forward of `HEAD` (`df402d0`), lists the commits from `df402d0` to M (`68ea6c0`, D4c's deploy
  recorded, then UX-2's, the last of them M), `Migrations added: none`, and under `deploy/` three files: `RUNBOOK.md`,
  `checks/UX-2.expected` and `checks/UX-2.sql`. `finance.caddy`, the postgres service and `pg-backup/finance.conf` don't
  change.
- Both images change (`backend/`, `frontend/`): both are rebuilt and recreated, and signed-in sessions end. The api
  finds nothing to migrate (`Schema "app" is up to date. No migration necessary.`).
- 1.7 and 4.3 count the numbers with `numbers.sql` (24 numbers, unchanged), the same before and after.
- 3.2 keeps the running images (`df402d0`'s, as D4c's `finish` left them) as
  `:df402d093fd406686f5cf7e30bfe964f9512dde3` and `:previous`; `/root/finance-tracker.previous` then names `df402d0`.
- 4.4 compares `UX-2.sql`'s output with `UX-2.expected`. A difference in any line is a fault: stop and send the diff.
- **The rollback target after this deploy is `df402d0`**, with no condition of its own: the same schema, and no row
  UX-2 writes.

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with UX-2's subject (on `feature/family-budget`); `origin/main`
`df402d093fd406686f5cf7e30bfe964f9512dde3` (D4c); `origin/feature/family-budget` M if UX-2 is pushed, else
`df402d093fd406686f5cf7e30bfe964f9512dde3` too; the commits of `origin/main..feature/family-budget`, `68ea6c0`
and UX-2's, the last of them M; `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`, another hash, or any line
of `git status`: stop and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted UX-2
and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see `Updating df402d0..<M's 7 characters>` and `Fast-forward` for the merge (or `Already up to date.` if
`main` is at M already), the push of both branches (or `Everything up-to-date`), and M in full with its parent and
UX-2's subject. A dirty tree stops the chain before the merge, with no message: run `git status` and tell the PM. `Not
possible to fast-forward`, or another hash: stop.

CI on M, read only, from GitHub's public API, once the jobs have had time to finish (about fifteen minutes). First the
runs with their jobs; type M:

```bash
# On the laptop
cd ~/dev/finance-tracker && {
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
}
```

You should see `CI`, `push`, once on `main` and once on `feature/family-budget` (D-95), attempt 1, each `completed
success`, each with its five jobs `Backend`, `Frontend`, `Web image`, `Deploy scripts` and `Dependency updates`,
`completed success`; and none or some `Monitor #n schedule main`, each with its job `Monitor` (D-276; `run`'s gate
doesn't count them, D-280). No "CI on Ubuntu 26.04" run. Then the check runs:

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && curl -fsS -H 'Accept: application/vnd.github+json' "https://api.github.com/repos/sergeyzoloto/finance-tracker/commits/$M/check-runs?per_page=100" | python3 -c 'import json, sys; d = json.load(sys.stdin); print(d["total_count"]); [print(r["name"], r["status"], r["conclusion"]) for r in d["check_runs"]]'
```

You should see 10 plus the number of `Monitor` runs, the five names twice each, each `completed success`. The two
Backend runs ran the test classes in random order with their run numbers as seeds (D-99); a failure of either is a
real fault: stop. A failure only of a Frontend job may be re-run once (D-94). A failed `Monitor` run is production's,
not M's: send it to the PM, who decides whether to go on. Anything else: stop.

**2. On the server: the pre-flight, read only.** Send its whole output to the PM before going on.

```bash
# On the server (read only)
cd /opt/finance-tracker && {
date -u '+Now: %Y-%m-%dT%H:%M:%SZ, %s seconds since the epoch'
echo "Scheduled shutdown: $(cat /run/systemd/shutdown/scheduled 2>&1)"
echo "Reboot required: $(cat /var/run/reboot-required 2>&1)"
docker version -f 'Docker server {{.Server.Version}}, {{.Server.Os}}/{{.Server.Arch}}'; docker compose version
docker info -f 'Image store: {{json .DriverStatus}}'
git log -1 --format='Clone: %H %s'; git status --short; echo "previous file: $(cat /root/finance-tracker.previous)"
cat /var/lib/finance-deploy/last-good
cat /var/lib/finance-deploy/contents
tail -n 6 /var/lib/finance-deploy/history
ls -1 /var/lib/finance-deploy/runs | tail -n 5
docker inspect -f '{{.Name}} image {{.Image}} content {{with .ImageManifestDescriptor}}{{.Digest}}{{end}} started {{.State.StartedAt}}' finance-tracker-api finance-tracker-web
docker image ls -a --no-trunc --format '{{.ID}} {{.Repository}}:{{.Tag}}' | grep finance-tracker-
for i in finance-tracker-api:previous finance-tracker-api:latest finance-tracker-web:previous finance-tracker-web:latest; do echo "$i content: $(docker image inspect --platform linux/amd64 -f '{{.Id}}' "$i" 2>&1)"; done
docker logs --since "$(docker inspect -f '{{.State.StartedAt}}' finance-tracker-api)" finance-tracker-api 2>&1 | grep -E 'Successfully applied|Schema "app" is up to date|Family ledgers \(D-25\)|Started FinanceTrackerApplication'
grep -c '^FAMILY_LEDGERS_ENABLED=true$' deploy/app/.env; stat -c '%a %U %n' deploy/app/.env deploy/app/.env.2*
}
```

You should see:

- `Now:` outside 03:30 to 04:30 UTC (D-125). `Scheduled shutdown: cat: /run/systemd/shutdown/scheduled: No such file
  or directory`; a scheduled reboot isn't a stop by hand (`run` decides by D-131 in its step 1.1): start step 4 only if
  it is at least 2 hours after the moment you start it. Send the line either way. `Reboot required:` either `No such
  file or directory` or `*** System restart required ***`, neither a stop by itself.
- Docker server 29.8.2, linux/amd64 (or a later patch the PM knows of); Compose; `Image store:
  [["driver-type","io.containerd.snapshotter.v1"]]`.
- `Clone: df402d093fd406686f5cf7e30bfe964f9512dde3 feat: no commit while the check against the file fails, the owner's
  paying side compared, D-335 to D-346 (D4c)`; `git status --short` printing **nothing**; `previous file:
  9e7aa870930bad66ef2fb91d80d5b9c4ec831c7c`.
- `last-good`, `contents` and the history's last lines as D4c's `finish` left them (the runbook's "Deployed revisions"
  and "Production now"): `commit=df402d0…`, its two images (api `sha256:f69fafaa…`, web `sha256:07deb987…`) and
  contents, `source=deploy`, `finish=passed 2026-11-07T17:12:03Z`; the history ending with D4c's `good df402d0…` and
  its refused rollback acceptance; the newest run folders D4c's run and that acceptance.
- The containers on the images of `last-good` (and their contents), started at D4c's run (2026-11-07T17:05Z) or at a
  later reboot (not a stop, but say so); `:previous` and `:9e7aa87…` as D4c's 3.2 left them; `:latest` the running
  images.
- The api's start: `Schema "app" is up to date. No migration necessary.` the D-25 line "on" and `Started FinanceTrackerApplication`; `1`; `600 root` for
  `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify D4c
```

You should see `verify D4c at df402d0 …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V16, the D-25 line "on", `D4c.expected`'s 8
lines, and the 24 numbers. Keep them: step 4 prints them again and step 7 compares with them. Before November's step 12
they are October's figures' **after** numbers, as D4c's deploy left them; a participant writing in the app since
(the owner's first commit on D4c's code adds his sides to `imported_family_sides`, D-342) explains a difference in his
own lines only.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> UX-2
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot at least 2 hours away; less, and it refuses
  here).
- 1.2: `HEAD: df402d0 feat: no commit while the check against the file fails, …`, the running images, `Last good
  deploy: df402d0 … (deploy)`, status `good`, both images "the recorded image", the read-only role's line.
- 1.3: the fetch; the commits from `df402d0` to M, `68ea6c0` then UX-2's, the last of them M; `Migrations added:
  none`; under `deploy/`: `RUNBOOK.md`, `checks/UX-2.expected`, `checks/UX-2.sql`.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (Backend, Dependency updates, Deploy scripts, Frontend, Web image)`, CI's own only (D-280). 1.6: the UX-2
  files. 1.7: step 3's 24 numbers.
- 1.8: a fresh dump, `PASS`, the before-dump preserved with its SHA-256. Note the dump's name.
- 2: `Deploy <M's 7 characters> (<its subject>), stage UX-2, over df402d0.`; type the 7 characters.
- 3.1: `Fast-forward`. 3.2: `df402d0`'s images kept as `:df402d093fd406686f5cf7e30bfe964f9512dde3` and `:previous`,
  the oldest kept revision's tags removed. 3.3: api built (Maven: a few minutes), web built. 3.4: both recreated. 3.5:
  `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5 as expected`.
- 4.1: `Schema "app" is up to date. No migration necessary.`, `Latest row: 16 user date format true; the highest
  migration in <M>: V16`, `Started: …`. 4.2: the D-25 line "on". 4.3: `The same numbers`. 4.4: `UX-2.expected`'s 5
  lines. 4.5: `finance.conf: not installed (unchanged)`. 4.6: an after-dump, `PASS`.
- 5: the summary, `Numbers: the same before and after (…)`, then `Left for you: … deploy/deploy.sh finish`: here, the
  suite of step 5.

A FAILED line: stop, send it to the PM; it prints the rollback command, which isn't run (the last block).

**5. On the laptop: the end-to-end suite against production** (D-51, D-56), not between 03:30 and 04:30 UTC, from a
clean checkout of M:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout main && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s'
```

You should see M in full. Nothing after the checkout means a dirty tree: stop. Another commit: stop.

Then the suite, alone in its block. Read its banner (https://app.finance-nl.com, `e2e-a (e2e-a@finance-nl.com)`, `e2e-b
(e2e-b@finance-nl.com)`, `E2E_FAMILY: on`, M and "clean tree"), then type `E2E PROD` after the question.

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

Paste its summary, from `===== E2E summary =====` to `=======================`. You should see `Commit:` M `(clean
tree)`, `E2E_FAMILY: on`, `pages passed` (2 tests), `sign-in passed`, `smoke passed`, `family F7 passed`, `family F8
passed`, `export passed`, `family F8d passed`, `import passed`, `member import passed`,
`new-family skipped` (D-163, local only), `time-zone passed` (2 tests), `dashboard passed` (UX-2: the Assets total as
"You have", and the demo's entry list and category lists at 375 px with no sideways scroll), `cleanup passed`, both
accounts signed in, their data deleted and signed out, `Password search over the artifacts: 0 hits`, `Result: PASSED`.
D-58 and D-59 apply as in D4b's checklist.

Left to check by hand, before `finish`: nothing. D-349 (lines below a minor unit) and D-350 ("Owed to you") need
amounts that the test accounts' demo doesn't have; the frontend tests cover them (`UX2.test.tsx`). If the owner wants
to see them on his own data, his dashboard on "Previous year" in the base currency is the place, read only, and not a
step of this deploy.

**6. On the server: finish**, only after step 5, alone in its block; `yes` to both only if step 5's summary says
`Result: PASSED` with 0 password hits; otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify UX-2, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-2
```

You should see `verify UX-2 at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V16, the D-25 line "on", `UX-2.expected`'s 5 lines, and step 3's 24 numbers, the same.
A participant writing meanwhile explains a difference in his own lines only; judge it before going on. From UX-2's
deploy on, step 12's 12.1 and 12.10 use `verify UX-2`.

**8. Acceptance: `rollback.sh df402d0` goes to its question**, changing nothing. The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:df402d093fd406686f5cf7e30bfe964f9512dde3 finance-tracker-web:df402d093fd406686f5cf7e30bfe964f9512dde3; cat /var/lib/finance-deploy/last-good; }
```

You should see `df402d093fd406686f5cf7e30bfe964f9512dde3`; the api's and the web's previous images twice each (step
2's running images, as D4c's `finish` left them); and `last-good` with `commit=` M and `finish=passed …`.

`rollback.sh df402d0`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh df402d0
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: df402d0 feat: no commit while the check against the file fails, …, the commit HEAD's deploy replaced
(…-<M's 7 characters>); its status, its newest line in the history: good`; step 3 the images accepted; step 4
`Flyway's latest row: 16 user date format true; the target's highest migration: V16` and no condition line (the
conditions are for targets below V7, V11, V13 and V14); then the question, and after `no`: `REFUSED at "5.
Confirmation": not confirmed` and "Nothing changed." Then the block above again: the same lines.

**9. CI on Ubuntu 26.04 (D-44, D-124)**, last, only now, on M deployed and finished. On GitHub, Actions → "CI on Ubuntu
26.04" → "Run workflow" on `main`, **exactly once**, and wait for it to the end. If `main` has moved past M by then, run
it under D-60: a temporary branch at exactly M, deleted afterwards. Then, read only, type M:

```bash
# On the laptop
cd ~/dev/finance-tracker && {
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("workflows/ci-ubuntu-26.yml/runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], "id", r["id"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
}
```

You should see `1 runs`: `CI on Ubuntu 26.04`, its number and id, `workflow_dispatch main attempt 1 completed success`,
and Backend, Frontend, Web image and Deploy scripts each `completed success`. Two runs mean a second dispatch, which
cancels the first (D-124): send both to the PM.

**10. Last, only for a failed deploy where the site is down: the rollback**, alone in its block, at any hour; type
`ROLLBACK df402d0` at its question. It goes to `df402d0`, D4c's code and its deploy scripts, on the same V16; no condition of its own. A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh df402d0
```

## D4c's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after D4c, the commit D4c's report names in full. M holds this
checklist, so the checklist can't name M's hash itself: every block below that takes it says `<M>`; type M's full hash
(40 characters) there before pasting the block (D-226). Pasted as it is, bash reads `<M>` as a redirection and runs
nothing of the line. **Stage:** `D4c` (`deploy/checks/D4c.sql` and `D4c.expected`, 8 lines, structure and invariants
only: Flyway V16, `imported_family_side`'s columns, key and trigger, no side of another form, outside a personal ledger
or of a budget its member never joined, no unbalanced entry; no count, so nothing in it changes with an import; tried on
the rehearsal's throwaway database at V16, before and after its commits). D4c is no commit while the check against the
file fails (D-336), the owner's own side of his family records compared and stored as a member's (D-337, D-342), a
family record changed in the app explained as APP_EDITED (D-338), and UptimeRobot in the runbook (D-335). **Migration:**
none (Flyway stays at V16). **It writes no data**: the owner's sides are stored by his first commit on D4c's code, in
November's step 12, not by the deploy. **The switch:** on (`FAMILY_LEDGERS_ENABLED=true` since
2026-10-03T09:25:40Z) before, during and after. **The suite:** from a clean checkout of M, with `E2E_FAMILY=on`; it
replaces the browser checks and the smoke test (D-51, D-56); its `import` spec now also checks D-336 (a Sum changed by
hand: the check fails, Commit stays off; then the right file commits). **The rollback target:** `9e7aa87` (UX-1's code
with R-OCT's records, on the same V16), with no condition of its own. **The time (D-125):** no step between 03:30 and
04:30 UTC; the last block (a rollback for a site that is down) is the exception. This checklist is for this deploy
only.

**When.** Before November's step 12 (early December), which is rehearsed on M's code first (D-220): the figures of
[D4c's rehearsal](step-12-figures-2026-09-to-2026-11-13.md#d4cs-rehearsal-from-productions-dump-october-again) are October's files on D4c's code, not
November's. D4c changes the import (`ImportService`, the import page) and not the export or the files' formats.

Rules for every block (CLAUDE.md, "Deploy checklists"): paste one block at a time, and the next only once the shell
prompt (`root@auth-1:…#` on the server, yours on the laptop) has returned. A server block starts with
`cd /opt/finance-tracker &&`, or is wrapped in `cd /opt/finance-tracker && {` … `}`, so that pasted on the laptop it
does nothing; a laptop block starts with `cd ~/dev/finance-tracker &&` (or `cd ~/dev/finance-tracker/e2e &&`), or is
wrapped in `cd ~/dev/finance-tracker && {` … `}`, so that pasted on the server it does nothing (D-330, D-334). A
command that asks a question (`deploy.sh run`, `finish`, `rollback.sh`, and on the laptop `npm run e2e:prod`) is alone
in its block; type its answer on the keyboard, after the question, never paste it. Every laptop git command that can
page runs as `git --no-pager`, and a dirty tree stops a chain (`test -z "$(git status --porcelain)"`), D-127. Each step
closes with its output pasted, never a confirmation in words (D-222). Don't start "CI on Ubuntu 26.04" before step 9.

What runs and why:

- `run` is the clone's script, `9e7aa87`'s (bash reads it, with `common.sh`, before the merge): its step 1.1 refuses a
  scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-126, D-128, D-131); its gate
  (1.5) counts only the check runs of `ci.yml`'s runs (D-280). Step 1.3 requires M to be `origin/main` after `git
  fetch` and a fast-forward of `HEAD` (`9e7aa87`), lists the commits from `9e7aa87` to M (`dcd4c5b`, UX-1-doc, then
  D4c's, the last of them M), `Migrations added: none`, and under `deploy/` three files: `RUNBOOK.md`,
  `checks/D4c.expected` and `checks/D4c.sql`. `finance.caddy`, the postgres service and `pg-backup/finance.conf` don't
  change.
- Both images change (`backend/`, `frontend/`): both are rebuilt and recreated, and signed-in sessions end. The api
  finds nothing to migrate (`Schema "app" is up to date. No migration necessary.`).
- 1.7 and 4.3 count the numbers with `numbers.sql` (24 numbers, unchanged), the same before and after.
- 3.2 keeps the running images (`9e7aa87`'s, as UX-1's `finish` left them) as
  `:9e7aa870930bad66ef2fb91d80d5b9c4ec831c7c` and `:previous`; `/root/finance-tracker.previous` then names `9e7aa87`.
- 4.4 compares `D4c.sql`'s output with `D4c.expected`. A difference in any line is a fault: stop and send the diff.
- **The rollback target after this deploy is `9e7aa87`**, with no condition of its own: the same schema, and its code
  reads the owner's new rows of `imported_family_side` as it reads a member's: its export only checks a row's form with
  them (D-342), and its import of the owner never reads the table.

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with D4c's subject (on `feature/family-budget`); `origin/main`
`9e7aa870930bad66ef2fb91d80d5b9c4ec831c7c` (R-OCT); `origin/feature/family-budget` M if D4c is pushed, else
`dcd4c5b42f9aa4f92db43f46d7d3f9831a2ecb5d` (UX-1-doc); the commits of `origin/main..feature/family-budget`, `dcd4c5b`
and D4c's, the last of them M; `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`, another hash, or any line
of `git status`: stop and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted D4c
and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see `Updating 9e7aa87..<M's 7 characters>` and `Fast-forward` for the merge (or `Already up to date.` if
`main` is at M already), the push of both branches (or `Everything up-to-date`), and M in full with its parent and
D4c's subject. A dirty tree stops the chain before the merge, with no message: run `git status` and tell the PM. `Not
possible to fast-forward`, or another hash: stop.

CI on M, read only, from GitHub's public API, once the jobs have had time to finish (about fifteen minutes). First the
runs with their jobs; type M:

```bash
# On the laptop
cd ~/dev/finance-tracker && {
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
}
```

You should see `CI`, `push`, once on `main` and once on `feature/family-budget` (D-95), attempt 1, each `completed
success`, each with its five jobs `Backend`, `Frontend`, `Web image`, `Deploy scripts` and `Dependency updates`,
`completed success`; and none or some `Monitor #n schedule main`, each with its job `Monitor` (D-276; `run`'s gate
doesn't count them, D-280). No "CI on Ubuntu 26.04" run. Then the check runs:

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && curl -fsS -H 'Accept: application/vnd.github+json' "https://api.github.com/repos/sergeyzoloto/finance-tracker/commits/$M/check-runs?per_page=100" | python3 -c 'import json, sys; d = json.load(sys.stdin); print(d["total_count"]); [print(r["name"], r["status"], r["conclusion"]) for r in d["check_runs"]]'
```

You should see 10 plus the number of `Monitor` runs, the five names twice each, each `completed success`. The two
Backend runs ran the test classes in random order with their run numbers as seeds (D-99); a failure of either is a
real fault: stop. A failure only of a Frontend job may be re-run once (D-94). A failed `Monitor` run is production's,
not M's: send it to the PM, who decides whether to go on. Anything else: stop.

**2. On the server: the pre-flight, read only.** Send its whole output to the PM before going on.

```bash
# On the server (read only)
cd /opt/finance-tracker && {
date -u '+Now: %Y-%m-%dT%H:%M:%SZ, %s seconds since the epoch'
echo "Scheduled shutdown: $(cat /run/systemd/shutdown/scheduled 2>&1)"
echo "Reboot required: $(cat /var/run/reboot-required 2>&1)"
docker version -f 'Docker server {{.Server.Version}}, {{.Server.Os}}/{{.Server.Arch}}'; docker compose version
docker info -f 'Image store: {{json .DriverStatus}}'
git log -1 --format='Clone: %H %s'; git status --short; echo "previous file: $(cat /root/finance-tracker.previous)"
cat /var/lib/finance-deploy/last-good
cat /var/lib/finance-deploy/contents
tail -n 6 /var/lib/finance-deploy/history
ls -1 /var/lib/finance-deploy/runs | tail -n 5
docker inspect -f '{{.Name}} image {{.Image}} content {{with .ImageManifestDescriptor}}{{.Digest}}{{end}} started {{.State.StartedAt}}' finance-tracker-api finance-tracker-web
docker image ls -a --no-trunc --format '{{.ID}} {{.Repository}}:{{.Tag}}' | grep finance-tracker-
for i in finance-tracker-api:previous finance-tracker-api:latest finance-tracker-web:previous finance-tracker-web:latest; do echo "$i content: $(docker image inspect --platform linux/amd64 -f '{{.Id}}' "$i" 2>&1)"; done
docker logs --since "$(docker inspect -f '{{.State.StartedAt}}' finance-tracker-api)" finance-tracker-api 2>&1 | grep -E 'Successfully applied|Schema "app" is up to date|Family ledgers \(D-25\)|Started FinanceTrackerApplication'
grep -c '^FAMILY_LEDGERS_ENABLED=true$' deploy/app/.env; stat -c '%a %U %n' deploy/app/.env deploy/app/.env.2*
}
```

You should see:

- `Now:` outside 03:30 to 04:30 UTC (D-125). `Scheduled shutdown: cat: /run/systemd/shutdown/scheduled: No such file
  or directory`; a scheduled reboot isn't a stop by hand (`run` decides by D-131 in its step 1.1): start step 4 only if
  it is at least 2 hours after the moment you start it. Send the line either way. `Reboot required:` either `No such
  file or directory` or `*** System restart required ***`, neither a stop by itself.
- Docker server 29.8.2, linux/amd64 (or a later patch the PM knows of); Compose; `Image store:
  [["driver-type","io.containerd.snapshotter.v1"]]`.
- `Clone: 9e7aa870930bad66ef2fb91d80d5b9c4ec831c7c docs: October's step 12 rehearsed, its figures and D-318 to D-326
  (R-OCT)`; `git status --short` printing **nothing**; `previous file: b899e3a74b8febd5519a783f3b95cbab67947f05`.
- `last-good`, `contents` and the history's last lines as UX-1's `finish` left them (the runbook's "Deployed revisions"
  and "Production now"): `commit=9e7aa87…`, its two images and contents, `source=deploy`, `finish=passed
  2026-11-05T18:51:34Z`; the history ending with UX-1's `good 9e7aa87…` and its refused rollback acceptance; the newest
  run folders UX-1's run and that acceptance.
- The containers on the images of `last-good` (and their contents), started at UX-1's run or at a later reboot (not a
  stop, but say so); `:previous` and `:b899e3a…` as UX-1's 3.2 left them; `:latest` the running images.
- The api's start: `Schema "app" is up to date. No migration necessary.` (or, at UX-1's own start, its
  `Successfully applied 1 migration`), the D-25 line "on" and `Started FinanceTrackerApplication`; `1`; `600 root` for
  `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-1
```

You should see `verify UX-1 at 9e7aa87 …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V16, the D-25 line "on", `UX-1.expected`'s 5
lines, and the 24 numbers. Keep them: step 4 prints them again and step 7 compares with them. Before November's step 12
they are October's figures' **after** numbers, which production's dump of 2026-11-07 held too (the
[rehearsal](step-12-figures-2026-09-to-2026-11-13.md#d4cs-rehearsal-from-productions-dump-october-again)'s **before**); a participant writing in the app since
explains a difference in his own lines only.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> D4c
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot at least 2 hours away; less, and it refuses
  here).
- 1.2: `HEAD: 9e7aa87 docs: October's step 12 rehearsed, …`, the running images, `Last good deploy: 9e7aa87 …
  (deploy)`, status `good`, both images "the recorded image", the read-only role's line.
- 1.3: the fetch; the commits from `9e7aa87` to M, `dcd4c5b` then D4c's, the last of them M; `Migrations added: none`;
  under `deploy/`: `RUNBOOK.md`, `checks/D4c.expected`, `checks/D4c.sql`.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (Backend, Dependency updates, Deploy scripts, Frontend, Web image)`, CI's own only (D-280). 1.6: the D4c
  files. 1.7: step 3's 24 numbers.
- 1.8: a fresh dump, `PASS`, the before-dump preserved with its SHA-256. Note the dump's name.
- 2: `Deploy <M's 7 characters> (<its subject>), stage D4c, over 9e7aa87.`; type the 7 characters.
- 3.1: `Fast-forward`. 3.2: `9e7aa87`'s images kept as `:9e7aa870930bad66ef2fb91d80d5b9c4ec831c7c` and `:previous`,
  the oldest kept revision's tags removed. 3.3: api built (Maven: a few minutes), web built. 3.4: both recreated. 3.5:
  `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5 as expected`.
- 4.1: `Schema "app" is up to date. No migration necessary.`, `Latest row: 16 user date format true; the highest
  migration in <M>: V16`, `Started: …`. 4.2: the D-25 line "on". 4.3: `The same numbers`. 4.4: `D4c.expected`'s 8
  lines. 4.5: `finance.conf: not installed (unchanged)`. 4.6: an after-dump, `PASS`.
- 5: the summary, `Numbers: the same before and after (…)`, then `Left for you: … deploy/deploy.sh finish`: here, the
  suite of step 5.

A FAILED line: stop, send it to the PM; it prints the rollback command, which isn't run (the last block).

**5. On the laptop: the end-to-end suite against production** (D-51, D-56), not between 03:30 and 04:30 UTC, from a
clean checkout of M:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout main && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s'
```

You should see M in full. Nothing after the checkout means a dirty tree: stop. Another commit: stop.

Then the suite, alone in its block. Read its banner (https://app.finance-nl.com, `e2e-a (e2e-a@finance-nl.com)`, `e2e-b
(e2e-b@finance-nl.com)`, `E2E_FAMILY: on`, M and "clean tree"), then type `E2E PROD` after the question.

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

Paste its summary, from `===== E2E summary =====` to `=======================`. You should see `Commit:` M `(clean
tree)`, `E2E_FAMILY: on`, `pages passed` (2 tests), `sign-in passed`, `smoke passed`, `family F7 passed`, `family F8
passed`, `export passed`, `family F8d passed`, `import passed` (D4c: `e2e-a`'s file with row 21's Sum changed by hand
fails the check with Commit off and its line, then the right file commits, D-336), `member import passed`,
`new-family skipped` (D-163, local only), `time-zone passed` (2 tests), `dashboard passed`, `cleanup passed`, both
accounts signed in, their data deleted and signed out, `Password search over the artifacts: 0 hits`, `Result: PASSED`.
D-58 and D-59 apply as in D4b's checklist.

Left to check by hand, before `finish`: nothing. The suite covers what D4c changes on the page (D-336) with `e2e-a`'s
synthetic files; D-337 and D-338 change what the participants' imports report, which only their own files show, in
November's step 12 (12.3 to 12.7), rehearsed on M's code first. UptimeRobot (D-335) is set up by the owner in his own
account ([UptimeRobot](../../deploy/RUNBOOK.md#uptimerobot-d-335)), at any time and not as a step of this deploy.

**6. On the server: finish**, only after step 5, alone in its block; `yes` to both only if step 5's summary says
`Result: PASSED` with 0 password hits; otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify D4c, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify D4c
```

You should see `verify D4c at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V16, the D-25 line "on", `D4c.expected`'s 8 lines, and step 3's 24 numbers, the same.
A participant writing meanwhile explains a difference in his own lines only; judge it before going on. From D4c's
deploy on, step 12's 12.1 and 12.10 use `verify D4c`.

**8. Acceptance: `rollback.sh 9e7aa87` goes to its question**, changing nothing. The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:9e7aa870930bad66ef2fb91d80d5b9c4ec831c7c finance-tracker-web:9e7aa870930bad66ef2fb91d80d5b9c4ec831c7c; cat /var/lib/finance-deploy/last-good; }
```

You should see `9e7aa870930bad66ef2fb91d80d5b9c4ec831c7c`; the api's and the web's previous images twice each (step
2's running images, as UX-1's `finish` left them); and `last-good` with `commit=` M and `finish=passed …`.

`rollback.sh 9e7aa87`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 9e7aa87
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: 9e7aa87 docs: October's step 12 rehearsed, …, the commit HEAD's deploy replaced
(…-<M's 7 characters>); its status, its newest line in the history: good`; step 3 the images accepted; step 4
`Flyway's latest row: 16 user date format true; the target's highest migration: V16` and no condition line (the
conditions are for targets below V7, V11, V13 and V14); then the question, and after `no`: `REFUSED at "5.
Confirmation": not confirmed` and "Nothing changed." Then the block above again: the same lines.

**9. CI on Ubuntu 26.04 (D-44, D-124)**, last, only now, on M deployed and finished. On GitHub, Actions → "CI on Ubuntu
26.04" → "Run workflow" on `main`, **exactly once**, and wait for it to the end. If `main` has moved past M by then, run
it under D-60: a temporary branch at exactly M, deleted afterwards. Then, read only, type M:

```bash
# On the laptop
cd ~/dev/finance-tracker && {
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("workflows/ci-ubuntu-26.yml/runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], "id", r["id"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
}
```

You should see `1 runs`: `CI on Ubuntu 26.04`, its number and id, `workflow_dispatch main attempt 1 completed success`,
and Backend, Frontend, Web image and Deploy scripts each `completed success`. Two runs mean a second dispatch, which
cancels the first (D-124): send both to the PM.

**10. Last, only for a failed deploy where the site is down: the rollback**, alone in its block, at any hour; type
`ROLLBACK 9e7aa87` at its question. It goes to `9e7aa87`, UX-1's code with R-OCT's records and its deploy scripts, on
the same V16; no condition of its own. A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 9e7aa87
```

## UX-1's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after UX-1, the commit UX-1's report names in full. M holds
this checklist, so the checklist can't name M's hash itself: every block below that takes it says `<M>`; type M's full
hash (40 characters) there before pasting the block (D-226). Pasted as it is, bash reads `<M>` as a redirection from a
file `M` that doesn't exist, and runs nothing. **Stage:** `UX-1` (`deploy/checks/UX-1.sql` and `UX-1.expected`, 5
lines, structure only: Flyway V16, V16's column and its check, V12's column beside it, no unbalanced entry; nothing in
it changes when someone picks a date format; tried on a throwaway database migrated to V16). UX-1 is the dashboard's
rework and the date format in Settings (D-295 to D-317): period buttons, the base currency by default, open loans in
it and with the family budgets, no "Shared budget" card, the headline row, the scopes of income and expenses, "My
finances", the date format everywhere a day date is shown or typed. **Migration:** V16, additive: one nullable column
`user_settings.date_format` with a check; it writes no row. **It writes no data.** **The switch:** on
(`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z) before, during and after. **The suite:** from a clean
checkout of M, with `E2E_FAMILY=on`; it replaces the browser checks and the smoke test (D-51, D-56); its new spec
`dashboard` runs last. **The rollback target:** `b899e3a` (OPS-3's code on V15, which ignores V16's column), with no
condition of its own. **The time (D-125):** no step between 03:30 and 04:30 UTC; the last block (a rollback for a site
that is down) is the exception. This checklist is for this deploy only.

**When (D-307).** After November's import (step 12, [12. Monthly import, two
participants](../../deploy/RUNBOOK.md#12-monthly-import-two-participants)), unless the owner says otherwise, so that the import runs on the
code it was rehearsed on. The checklist works either way: UX-1 changes no
file of the import or the export (D-274), `UX-1.expected` holds no count, and the numbers below are whatever `verify
D4b` prints on the day (D-321: `D4b.expected` holds no count, while `OPS-3.expected` holds the 24 counts of 2026-10-27).
If the owner deploys before step 12, step 12 runs on M: say so in its record. From UX-1's deploy on, step 12's 12.1 and
12.10 use `verify UX-1`, since `D3c.expected` names Flyway V15 (D-326).

**The pre-flight's values.** OPS-3's deploy record isn't in the repository yet (a separate docs task): where this
checklist says "as OPS-3's `finish` left them", the PM fills in the values (the images, `last-good`, `history`) from
that record before the deploy. Anything else there: stop.

Rules for every block (CLAUDE.md, "Deploy checklists"): paste one block at a time, and the next only once the shell
prompt (`root@auth-1:…#` on the server, yours on the laptop) has returned. A server block starts with
`cd /opt/finance-tracker &&`, or is wrapped in `cd /opt/finance-tracker && {` … `}`, so that pasted on the laptop it
does nothing. A command that asks a question (`deploy.sh run`, `finish`, `rollback.sh`, and on the laptop
`npm run e2e:prod`) is alone in its block; type its answer on the keyboard, after the question, never paste it. Every
laptop git command that can page runs as `git --no-pager`, and a dirty tree stops a chain (`test -z "$(git status
--porcelain)"`), D-127. Each step closes with its output pasted, never a confirmation in words (D-222). Don't start
"CI on Ubuntu 26.04" before step 9.

What runs and why:

- `run` is the clone's script, `b899e3a`'s (bash reads it, with `common.sh`, before the merge): its step 1.1 refuses a
  scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-126, D-128, D-131); its gate
  (1.5) counts only the check runs of `ci.yml`'s runs (D-280), so the monitor's scheduled runs on M are no matter. Step
  1.3 requires M to be `origin/main` after `git fetch` and a fast-forward of `HEAD` (`b899e3a`), lists the commits from
  `b899e3a` to M (UX-1's, the last of them M), `Migrations added: V16__user_date_format.sql`, and under `deploy/`
  three files: `RUNBOOK.md`, `checks/UX-1.expected` and `checks/UX-1.sql`. `finance.caddy`, the postgres service and
  `pg-backup/finance.conf` don't change.
- Both images change (`backend/`, `frontend/`): both are rebuilt and recreated, and signed-in sessions end. The api
  applies V16 at its start (`Successfully applied 1 migration to schema "app", now at version v16`).
- 1.7 and 4.3 count the numbers with `numbers.sql` (24 numbers; V16 adds no table, so `numbers.sql` is unchanged), the
  same before and after.
- 3.2 keeps the running images (`b899e3a`'s, as OPS-3's `finish` left them) as
  `:b899e3a74b8febd5519a783f3b95cbab67947f05` and `:previous`; `/root/finance-tracker.previous` then names `b899e3a`.
- 4.4 compares `UX-1.sql`'s output with `UX-1.expected`. A difference in any line is a fault: stop and send the diff.
- **The rollback target after this deploy is `b899e3a`**, with no condition of its own: its code ignores the new column,
  as `bfb8cc6`'s ignored V12's.

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
M=<M>; cd ~/dev/finance-tracker && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with UX-1's subject (on `feature/family-budget`); `origin/main`
`b899e3a74b8febd5519a783f3b95cbab67947f05` (OPS-3) unless a docs commit (OPS-3's record) came first, then that one;
`origin/feature/family-budget` M if UX-1's commits are pushed, else `origin/main`'s; the commits of
`origin/main..feature/family-budget`, the last of them M; `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`,
another hash, or any line of `git status`: stop and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted UX-1
and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see `Updating <origin/main's 7 characters>..<M's 7 characters>` and `Fast-forward` for the merge (or
`Already up to date.` if `main` is at M already), the push of both branches (or `Everything up-to-date`), and M in full
with its parent and UX-1's subject. A dirty tree stops the chain before the merge, with no message: run `git status`
and tell the PM. `Not possible to fast-forward`, or another hash: stop.

CI on M, read only, from GitHub's public API, once the jobs have had time to finish (about fifteen minutes). First the
runs with their jobs; type M:

```bash
# On the laptop
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
```

You should see `CI`, `push`, once on `main` and once on `feature/family-budget` (D-95), attempt 1, each `completed
success`, each with its five jobs `Backend`, `Frontend`, `Web image`, `Deploy scripts` and `Dependency updates`,
`completed success`; and none or some `Monitor #n schedule main`, each with its job `Monitor` (D-276; `run`'s gate
doesn't count them, D-280). No "CI on Ubuntu 26.04" run. Then the check runs:

```bash
# On the laptop
M=<M>; curl -fsS -H 'Accept: application/vnd.github+json' "https://api.github.com/repos/sergeyzoloto/finance-tracker/commits/$M/check-runs?per_page=100" | python3 -c 'import json, sys; d = json.load(sys.stdin); print(d["total_count"]); [print(r["name"], r["status"], r["conclusion"]) for r in d["check_runs"]]'
```

You should see 10 plus the number of `Monitor` runs, the five names twice each, each `completed success`. The two
Backend runs ran the test classes in random order with their run numbers as seeds (D-99); a failure of either is a
real fault: stop. A failure only of a Frontend job may be re-run once (D-94). A failed `Monitor` run is production's,
not M's: send it to the PM, who decides whether to go on. Anything else: stop.

**2. On the server: the pre-flight, read only.** Send its whole output to the PM before going on.

```bash
# On the server (read only)
cd /opt/finance-tracker && {
date -u '+Now: %Y-%m-%dT%H:%M:%SZ, %s seconds since the epoch'
echo "Scheduled shutdown: $(cat /run/systemd/shutdown/scheduled 2>&1)"
echo "Reboot required: $(cat /var/run/reboot-required 2>&1)"
docker version -f 'Docker server {{.Server.Version}}, {{.Server.Os}}/{{.Server.Arch}}'; docker compose version
docker info -f 'Image store: {{json .DriverStatus}}'
git log -1 --format='Clone: %H %s'; git status --short; echo "previous file: $(cat /root/finance-tracker.previous)"
cat /var/lib/finance-deploy/last-good
cat /var/lib/finance-deploy/contents
tail -n 6 /var/lib/finance-deploy/history
ls -1 /var/lib/finance-deploy/runs | tail -n 5
docker inspect -f '{{.Name}} image {{.Image}} content {{with .ImageManifestDescriptor}}{{.Digest}}{{end}} started {{.State.StartedAt}}' finance-tracker-api finance-tracker-web
docker image ls -a --no-trunc --format '{{.ID}} {{.Repository}}:{{.Tag}}' | grep finance-tracker-
for i in finance-tracker-api:previous finance-tracker-api:latest finance-tracker-web:previous finance-tracker-web:latest; do echo "$i content: $(docker image inspect --platform linux/amd64 -f '{{.Id}}' "$i" 2>&1)"; done
docker logs --since "$(docker inspect -f '{{.State.StartedAt}}' finance-tracker-api)" finance-tracker-api 2>&1 | grep -E 'Successfully applied|Schema "app" is up to date|Family ledgers \(D-25\)|Started FinanceTrackerApplication'
grep -c '^FAMILY_LEDGERS_ENABLED=true$' deploy/app/.env; stat -c '%a %U %n' deploy/app/.env deploy/app/.env.2*
}
```

You should see:

- `Now:` outside 03:30 to 04:30 UTC (D-125). `Scheduled shutdown: cat: /run/systemd/shutdown/scheduled: No such file
  or directory`; a scheduled reboot isn't a stop by hand (`run` decides by D-131 in its step 1.1): start step 4 only if
  it is at least 2 hours after the moment you start it. Send the line either way. `Reboot required:` either `No such
  file or directory` or `*** System restart required ***`, neither a stop by itself.
- Docker server 29.8.2, linux/amd64 (or a later patch the PM knows of); Compose; `Image store:
  [["driver-type","io.containerd.snapshotter.v1"]]`.
- `Clone: b899e3a74b8febd5519a783f3b95cbab67947f05 ops: Hetzner's backups, the external monitor, logs kept 14 days,
  D-274 to D-291 (OPS-3)`; `git status --short` printing **nothing**; `previous file:
  9af167d00c04bdac874777d400ffc8d87e3dbf0e`.
- `last-good`, `contents` and the history's last lines as OPS-3's `finish` left them: `commit=b899e3a…`, its two images
  and contents, `source=deploy`, `finish=passed 2026-10-27T…Z`; the history ending with OPS-3's `good b899e3a…`; the
  newest run folders OPS-3's run and its refused rollback acceptance.
- The containers on the images of `last-good` (and their contents), started at OPS-3's run or at a later reboot (not a
  stop, but say so); `:previous` and `:9af167d…` as OPS-3's 3.2 left them; `:latest` the running images.
- The api's start: `Schema "app" is up to date. No migration necessary.`, the D-25 line "on" and `Started
  FinanceTrackerApplication`; `1`; `600 root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify D4b
```

You should see `verify D4b at b899e3a …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V15, the D-25 line "on", `D4b.expected`'s 6
lines, and the 24 numbers. Keep them: step 4 prints them again and step 7 compares with them. They are whatever
production holds on the day: after November's step 12, its figures' **after** numbers (D-321).

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> UX-1
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot at least 2 hours away; less, and it refuses
  here).
- 1.2: `HEAD: b899e3a ops: Hetzner's backups, …`, the running images, `Last good deploy: b899e3a … (deploy)`, status
  `good`, both images "the recorded image", the read-only role's line.
- 1.3: the fetch; the commits from `b899e3a` to M, the last of them M; `Migrations added: V16__user_date_format.sql`;
  under `deploy/`: `RUNBOOK.md`, `checks/UX-1.expected`, `checks/UX-1.sql`.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (Backend, Dependency updates, Deploy scripts, Frontend, Web image)`, CI's own only (D-280). 1.6: the UX-1
  files. 1.7: step 3's 24 numbers.
- 1.8: a fresh dump, `PASS`, the before-dump preserved with its SHA-256. **Note the dump's name**: it is the way below
  V16 if one were ever needed (none is: `b899e3a` runs on V16).
- 2: `Deploy <M's 7 characters> (<its subject>), stage UX-1, over b899e3a.`; type the 7 characters.
- 3.1: `Fast-forward`. 3.2: `b899e3a`'s images kept as `:b899e3a74b8febd5519a783f3b95cbab67947f05` and `:previous`, the
  oldest kept revision's tags removed. 3.3: api built (Maven: a few minutes), web built. 3.4: both recreated. 3.5:
  `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5 as expected` (the landing page has the new screenshot).
- 4.1: `Successfully applied 1 migration to schema "app", now at version v16`, `Latest row: 16 user date format true;
  the highest migration in <M>: V16`, `Started: …`. 4.2: the D-25 line "on". 4.3: `The same numbers`. 4.4:
  `UX-1.expected`'s 5 lines. 4.5: `finance.conf: not installed (unchanged)`. 4.6: an after-dump, `PASS`.
- 5: the summary, `Numbers: the same before and after (…)`, then `Left for you: … deploy/deploy.sh finish`: here, the
  suite of step 5.

A FAILED line: stop, send it to the PM; it prints the rollback command, which isn't run (the last block).

**5. On the laptop: the end-to-end suite against production** (D-51, D-56), not between 03:30 and 04:30 UTC, from a
clean checkout of M:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout main && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s'
```

You should see M in full. Nothing after the checkout means a dirty tree: stop. Another commit: stop.

Then the suite, alone in its block. Read its banner (https://app.finance-nl.com, `e2e-a (e2e-a@finance-nl.com)`, `e2e-b
(e2e-b@finance-nl.com)`, `E2E_FAMILY: on`, M and "clean tree"), then type `E2E PROD` after the question.

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

Paste its summary, from `===== E2E summary =====` to `=======================`. You should see `Commit:` M `(clean
tree)`, `E2E_FAMILY: on`, `pages passed` (2 tests), `sign-in passed`, `smoke passed`, `family F7 passed`, `family F8
passed`, `export passed`, `family F8d passed`, `import passed`, `member import passed` (the specs that type a date now
type it in the account's format, D-304), `new-family skipped` (D-163, local only), `time-zone passed` (2 tests),
`dashboard passed` (UX-1: the base currency by default, a preset, the scopes for `e2e-a` and `e2e-b`, the date format set
and set back, 375 px), `cleanup passed`, both accounts signed in, their data deleted and signed out, `Password search
over the artifacts: 0 hits`, `Result: PASSED`. D-58 and D-59 apply as in D4b's checklist.

Left to check by hand, before `finish`, each with its reason:

- **The phone's own date picker** (D-304): a test browser can't press a phone's native picker. On the owner's phone, at
  <https://app.finance-nl.com/entries/new>, tap the calendar button beside "Date": the phone's date picker opens; pick
  another day: the field shows it in the account's format. Leave without saving. Say "the picker opened and filled the
  field", or what happened.
- **The owner's own dashboard, in words only** (the suite never signs in as a participant): at
  <https://app.finance-nl.com/>, it opens in euros, with one chart and one table, "Family budgets" in open loans with the
  family budget's debt, and "Show" with the four scopes. No amounts in the chat.

**6. On the server: finish**, only after step 5 and the checks by hand, alone in its block; `yes` to both only if step
5's summary says `Result: PASSED` with 0 password hits and both checks by hand were as expected; otherwise `no` to
both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify UX-1, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-1
```

You should see `verify UX-1 at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V16, the D-25 line "on", `UX-1.expected`'s 5 lines, and step 3's 24 numbers, the same.
A participant writing meanwhile explains a difference in his own lines only; judge it before going on.

**8. Acceptance: `rollback.sh b899e3a` goes to its question**, changing nothing. The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:b899e3a74b8febd5519a783f3b95cbab67947f05 finance-tracker-web:b899e3a74b8febd5519a783f3b95cbab67947f05; cat /var/lib/finance-deploy/last-good; }
```

You should see `b899e3a74b8febd5519a783f3b95cbab67947f05`; the api's and the web's previous images twice each (step 2's
running images, as OPS-3's `finish` left them); and `last-good` with `commit=` M and `finish=passed …`.

`rollback.sh b899e3a`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh b899e3a
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: b899e3a ops: Hetzner's backups, …, the commit HEAD's deploy replaced (…-<M's 7
characters>); its status, its newest line in the history: good`; step 3 the images accepted; step 4 `Flyway's latest
row: 16 user date format true; the target's highest migration: V15` and no condition line (the conditions are for
targets below V7, V11, V13 and V14); then the question, and after `no`: `REFUSED at "5. Confirmation": not confirmed`
and "Nothing changed." Then the block above again: the same lines.

**9. CI on Ubuntu 26.04 (D-44, D-124)**, last, only now, on M deployed and finished. On GitHub, Actions → "CI on Ubuntu
26.04" → "Run workflow" on `main`, **exactly once**, and wait for it to the end. If `main` has moved past M by then, run
it under D-60: a temporary branch at exactly M, deleted afterwards. Then, read only, type M:

```bash
# On the laptop
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("workflows/ci-ubuntu-26.yml/runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], "id", r["id"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
```

You should see `1 runs`: `CI on Ubuntu 26.04`, its number and id, `workflow_dispatch main attempt 1 completed success`,
and Backend, Frontend, Web image and Deploy scripts each `completed success`. Two runs mean a second dispatch, which
cancels the first (D-124): send both to the PM.

**10. Last, only for a failed deploy where the site is down: the rollback**, alone in its block, at any hour; type
`ROLLBACK b899e3a` at its question. It goes to `b899e3a`, OPS-3's code and deploy scripts, on V16, which that code
ignores; no condition of its own. A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh b899e3a
```

## OPS-3's deploy checklist

**One session, both repositories.** **Commit to deploy (M):** `feature/family-budget`'s head after OPS-3, the last
commit OPS-3's report names in full; every block that takes it says `<M>`: type M's full hash (40 characters) there
before pasting the block (D-226). Pasted as it is, bash reads `<M>` as a redirection from a file `M` that doesn't exist
and runs nothing. **The auth server's commit:** `2f0d02cc25a9a3bbd6b6fbaf7a234d17dd577439` ("OPS-3: containers log to
the journal, sync.sh --copy-only, pg-backup prints its dump's restore test"), on its `main`, pushed. **Stage:** `OPS-3`
(`deploy/checks/OPS-3.sql` and `OPS-3.expected`, 26 lines: Flyway V15, the 24 numbers as `verify D4b` printed them,
no unbalanced entry; tried on `finance-2026-10-26T0236Z.dump`, the state D4b's deploy kept). **Migration:** none. **It
writes no data.** **The switch:** on (`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z) before, during and
after. **The rollback target:** `9af167d` (D4b's code on V15), with no condition of its own. **The time (D-125):** no
step between 03:30 and 04:30 UTC; the last block (a rollback for a site that is down) is the exception. This checklist
is for this deploy only.

OPS-3 (D-273 to D-291): Hetzner's backups of the server (D-275), the external monitor (D-276, D-280), the logs of the
host and of every container kept 14 days (D-277), the privacy policy's periods, D-278's look at registrations, and
`pg-backup`'s restore line (D-279). What changes, in this order:

| Step | What | Outage |
| --- | --- | --- |
| 3 | Hetzner's Backups switched on, in the console | none |
| 4 | the host's log settings (journald, logrotate, the run folders' dump copies) | none |
| 5 | the auth server's files copied (`sync.sh --copy-only`, no container touched) and its backup scripts installed | none |
| 6 | `main` pushed to M: CI on `main`, and the monitor's schedule starts | none |
| 7 | `deploy.sh run`: api and web rebuilt and recreated, with the `journald` driver | `/api` and the sign-in about 20 to 40 s (the api's start; every session ends, as at every deploy); pages 1 to 2 s |
| 8 | fresh dumps and restore tests of both databases | none |
| 9a | the finance `postgres` recreated | `/api` about 5 to 15 s (the api's pool reconnects; no session ends) |
| 9b | Keycloak stopped, the auth `postgres` and Keycloak recreated | sign-in, sign-up and token refreshes about 30 to 90 s (Keycloak's start; its restarts of 2026-09-28 took 14 s and 24 s); the app's pages and signed-in requests go on until a token needs refreshing |
| 9c | Caddy recreated | both sites about 2 to 5 s (the certificates stay in `auth_caddy_data`) |

Each recreation is its own block, after the fresh dumps, never an implicit `docker compose up -d` (D-277, D-286).
`deploy.sh`'s preflight refuses a change of the postgres service, `x-logging` included since this commit (D-281); this
deploy's `run` is `9af167d`'s, which compares the postgres block's own text only and lets the logging driver through,
and recreates only api and web.

Rules for every block (CLAUDE.md, "Deploy checklists"): paste one block at a time, and the next only once the shell
prompt (`root@auth-1:…#` on the server, yours on the laptop) has returned. A server block starts with
`cd /opt/finance-tracker &&`, or is wrapped in `cd /opt/finance-tracker && {` … `}`, so that pasted on the laptop it
does nothing. A command that asks a question (`deploy.sh run`, `finish`, `rollback.sh`, `sync.sh --copy-only`, and on
the laptop `npm run e2e:prod`) is alone in its block; type its answer on the keyboard, after the question, never paste
it. Every laptop git command that can page runs as `git --no-pager`, and a dirty tree stops a chain (`test -z "$(git
status --porcelain)"`), D-127. Read-only blocks say so. Each step closes with its output pasted, never a confirmation in
words (D-222). Anything not as expected is a **STOP**: send it to the PM, change nothing more.

**The gate (D-280, D-283).** Since this commit `deploy.sh`'s CI gate counts only the check runs of `ci.yml`'s runs, so
the monitor's runs never touch it. This deploy's `run` is still `9af167d`'s (bash reads the clone's script before the
merge), which counts every check run of M: the monitor's scheduled runs on M too. So OPS-3 pushed only
`feature/family-budget`; `main` reaches M in step 6, which starts the schedule (GitHub runs schedules from the default
branch only), and step 7 follows within a few hours: the monitor's runs on M then number a few (at four an hour, more
than 90 would take over 22 hours and push the check runs past `9af167d`'s one page of 100), and each must have
succeeded. A failed monitor run fails `9af167d`'s gate: re-run that run's job once on GitHub ("Re-run failed jobs"; the
gate reads the newest attempt); if it fails again, production has a fault: STOP.

**0. On the laptop, read only: where things stand.** Type M.

```bash
# On the laptop
M=<M>; cd ~/dev/finance-tracker && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain && cd ~/dev/auth_server && git fetch origin && git --no-pager log -1 --format='auth HEAD %H %s' && git --no-pager log -1 --format='auth origin/main %H' origin/main && git status --porcelain
```

You should see `HEAD` M with OPS-3's last subject (on `feature/family-budget`); `origin/main`
`9af167d00c04bdac874777d400ffc8d87e3dbf0e` (**not** M: step 6 pushes it, D-283); `origin/feature/family-budget` M;
two lines from `git log --oneline origin/main..feature/family-budget`, M's and `8f1efd4 docs: D4b's deploy recorded,
D-273 (OPS-3)`; `FF-OK`; nothing from `git status --porcelain`; then `auth HEAD 2f0d02cc25a9a3bbd6b6fbaf7a234d17dd577439
OPS-3: containers log to the journal, sync.sh --copy-only, pg-backup prints its dump's restore test`, `auth origin/main`
the same hash, and nothing from its `git status --porcelain`.

**1. On the server, read only: the inventory**, two blocks, before any change. Send both outputs to the PM.

```bash
# On the server (read only)
cd /opt/finance-tracker && {
date -u '+Now: %Y-%m-%dT%H:%M:%SZ'
echo "Scheduled shutdown: $(cat /run/systemd/shutdown/scheduled 2>&1)"
grep -E '^(PRETTY_NAME|VERSION_ID)=' /etc/os-release; df -h / | tail -n 1; free -h | head -n 2
docker version -f 'Docker server {{.Server.Version}}'; docker info -f 'Default log driver: {{.LoggingDriver}}'; ls /etc/docker/daemon.json 2>&1
docker ps -a --format '{{.Names}} {{.State}}' | sort
for c in auth-postgres-1 auth-keycloak-1 auth-caddy-1 finance-tracker-postgres finance-tracker-api finance-tracker-web; do docker inspect -f '{{.Name}} {{.HostConfig.LogConfig.Type}} {{json .HostConfig.LogConfig.Config}} started {{.State.StartedAt}}' "$c"; done
for c in auth-postgres-1 auth-keycloak-1 auth-caddy-1 finance-tracker-postgres finance-tracker-api finance-tracker-web; do python3 -c 'import datetime, glob, json, sys
name, path = sys.argv[1], sys.argv[2]
old = sorted((f for f in glob.glob(path + ".*") if f.rsplit(".", 1)[1].isdigit()), key=lambda f: -int(f.rsplit(".", 1)[1]))
size = lines = 0; first = None
for f in old + [path]:
    for raw in open(f, "rb"):
        lines += 1; size += len(raw)
        if first is None: first = json.loads(raw)["time"][:19]
days = max((datetime.datetime.now(datetime.timezone.utc) - datetime.datetime.fromisoformat(first + "+00:00")).total_seconds() / 86400, 1 / 24) if first else 1
print("%s: %d files, %d lines, %.1f MB since %s, %.0f lines and %.2f MB a day" % (name, len(old) + 1, lines, size / 1e6, first, lines / days, size / 1e6 / days))' "$c" "$(docker inspect -f '{{.LogPath}}' "$c")"; done
systemd-analyze cat-config systemd/journald.conf | grep -E '^[A-Za-z]'; ls /etc/systemd/journald.conf.d 2>&1; ls -d /var/log/journal
journalctl --disk-usage; echo "Oldest journal line: $(journalctl -q --no-pager -o short-iso | head -n 1 | cut -c1-25)"
dpkg-query -W rsyslog fail2ban logrotate; systemctl is-active rsyslog fail2ban logrotate.timer
sha256sum /etc/logrotate.d/rsyslog /etc/logrotate.d/fail2ban /etc/logrotate.d/btmp /etc/logrotate.d/wtmp
ls -l --time-style=+%F /var/log | grep -E ' (syslog|auth\.log|kern\.log|mail\.log|user\.log|cron\.log|fail2ban\.log|btmp|wtmp)' | awk '{ print $6, $7 }'
fail2ban-client get dbpurgeage; fail2ban-client get sshd journalmatch
ls -1 /root
}
```

You should see:

- `Now:` outside 03:30 to 04:30 UTC, and `Scheduled shutdown: cat: /run/systemd/shutdown/scheduled: No such file or
  directory` (a scheduled reboot: go on only if it is more than 3 hours away, the length of this session; else STOP).
- `PRETTY_NAME="Ubuntu 26.04.1 LTS"`, `VERSION_ID="26.04"`; the root file system with at least 5 GB available;
  `Mem:` about `3.7Gi`, `Swap:` about `2.0Gi`.
- `Docker server 29.8.2` (or a later patch the PM knows of); `Default log driver: json-file`; `ls: cannot access
  '/etc/docker/daemon.json': No such file or directory`. A `daemon.json`: STOP (it may set another driver or
  options).
- Exactly six containers, each `running`: `auth-caddy-1`, `auth-keycloak-1`, `auth-postgres-1`, `finance-tracker-api`,
  `finance-tracker-postgres`, `finance-tracker-web`. Any other (an exited one keeps its `json-file` log): STOP.
- Each of the six `json-file {"max-file":"5","max-size":"10m"}`; api and web started at D4b's run
  (2026-10-26T19:2…Z), the others earlier (the last reboot, or 2026-10-02's Docker update).
- The six measurements, today's volume (D-282). Add up the `lines a day`: **under 30 000**, so that 15 days in the
  journal, at 1 KB an entry or less, stay under 450 MB, under half of `SystemMaxUse=1G`. More: STOP (the cap would be
  reached; the PM decides it). A container with `5 files` has filled its 50 MB, so its older lines are gone: its rate
  still holds.
- `ForwardToSyslog=yes` and nothing else from `systemd-analyze` (rsyslog's drop-in; the journal's other settings are
  the defaults); `ls: cannot access '/etc/systemd/journald.conf.d': No such file or directory`; `/var/log/journal`
  (persistent); the journal's size, and its oldest line (about 2026-09-27, the host's setup: nothing removed it so
  far).
- `fail2ban 1.1.0-9`, `logrotate 3.22.0-1build1`, `rsyslog 8.2512.0-1ubuntu4…` (a later Ubuntu revision is fine);
  `active` three times.
- Exactly these four hashes, Ubuntu 26.04's packaged files (checked in a throwaway `ubuntu:26.04` container on
  2026-10-26): `1e493ae5151c429d214d2f43e69da4431e6293abf755a7b3d367f7180f3f005e  /etc/logrotate.d/rsyslog`,
  `c5e34a5dbd4955f5910c289dd2aa92338133581f142befd69766abbb838362d3  /etc/logrotate.d/fail2ban`,
  `7f64bae051c1727236f9dabe11526f1d1aad26aa53c1d0b8425efee746f5fbe8  /etc/logrotate.d/btmp`,
  `81eec3d3e01e4263ffc6aab6aeee74f3b260f1df4c692525312608f7a60db048  /etc/logrotate.d/wtmp`. Another hash: STOP (a
  local change, or a newer package, which step 4 would overwrite).
- The log files with their dates: `syslog`, `auth.log`, `kern.log`, `fail2ban.log` and their weekly `.1`, `.2.gz` …
  `.4.gz`; `btmp`, `wtmp` and their `.1`.
- fail2ban's purge age, 86400 seconds (a day; the package's default), and `_SYSTEMD_UNIT=ssh.service + _COMM=sshd`
  (the sshd jail reads the journal, not `auth.log`). Anything else: STOP.
- `/root`'s names; among them `keycloak-2026-09-27.sql` and `auth-config-2026-09-27` (D-287, listed), no
  `ops3-before`. Send the list to the PM; a name you don't know isn't a stop by itself.

```bash
# On the server (read only)
cd /opt/finance-tracker && {
git log -1 --format='Clone: %H %s'; git status --short; echo "previous file: $(cat /root/finance-tracker.previous)"
cat /var/lib/finance-deploy/last-good; tail -n 3 /var/lib/finance-deploy/history
echo "Run folders: $(ls /var/lib/finance-deploy/runs | wc -l); dump copies: $(find /var/lib/finance-deploy/runs -mindepth 2 -maxdepth 2 -type f -name 'finance-*.dump' | wc -l), older than 14 days: $(find /var/lib/finance-deploy/runs -mindepth 2 -maxdepth 2 -type f -name 'finance-*.dump' -mtime +13 | wc -l)"; du -sh /var/lib/finance-deploy/runs
ls /etc/systemd/system/finance-deploy-dumps.* 2>&1
echo "auth deployed: $(cat /opt/auth/.deployed-revision)"; ls -1 /root/auth-sync-backups | tail -n 1
sha256sum /usr/local/sbin/pg-backup /usr/local/sbin/pg-restore-test /etc/systemd/system/pg-backup@.service /etc/systemd/system/pg-backup@.timer /etc/pg-backup/auth.conf
systemctl list-timers --no-pager 'pg-backup@*'
cat /var/backups/pg/auth/last-success /var/backups/pg/finance/last-success
(cd /opt/auth && docker compose exec -T -e PGOPTIONS='-c default_transaction_read_only=on' postgres psql -X -q -t -A -v ON_ERROR_STOP=1 -U keycloak -d keycloak -c "SELECT 'events ' || r.events_enabled || ' kept ' || coalesce(r.events_expiration, 0) || ' s; admin events ' || r.admin_events_enabled || ' kept ' || coalesce((SELECT value FROM realm_attribute a WHERE a.realm_id = r.id AND a.name = 'adminEventsExpiration'), 'unset') || ' s' FROM realm r WHERE r.name = 'myapps'" </dev/null)
}
```

You should see:

- `Clone: 9af167d00c04bdac874777d400ffc8d87e3dbf0e docs: D-252 to D-272, D4b's rehearsal, step 12 and deploy
  checklist (D4b)`, nothing from `git status --short`, `previous file: 1fa50439945cca356fcb9dd4abdcab1f2af82ac0`.
- `last-good`: `commit=9af167d00c04bdac874777d400ffc8d87e3dbf0e`, `api_image=sha256:19b7921e…`,
  `web_image=sha256:20e50515…`, the contents `sha256:d50572e9…` and `sha256:a15f3838…`, `source=deploy`,
  `finish=passed 2026-10-26T19:36:44Z`; the history's last lines D4b's `good 9af167d…`.
- The run folders and their dump copies (D-43): every one older than 14 days is what step 4's first run of
  `finance-deploy-dumps.service` deletes (each is also among the laptop's 60 days of dumps); `ls: cannot access
  '/etc/systemd/system/finance-deploy-dumps.*': No such file or directory`.
- `auth deployed: caf47e2 2026…` (D4's sync of 2026-09-28; the auth repository's `deploy/` hasn't changed since) and
  the newest folder of `/root/auth-sync-backups`.
- Exactly these hashes, `caf47e2`'s files: `e579578536e7ca013bd401b177964378ecf16c458eae01648aa4e21e05f98559`
  `pg-backup`, `fe83885fe0962067081699f6cc8810ba3ccc6228bcbf21020209260c3b26a6d3` `pg-restore-test`,
  `5256ef72151dbc21857ff467d65cf8a8ba8297b3f8acb070e6164e7f07b17f4b` `pg-backup@.service`,
  `678054b5be62ba40a96299cdbf9bd1d299b997d69c4e6399b037f6bd11d5c426` `pg-backup@.timer`,
  `c7553cdb8cc9f5b74eef9c87c8119f06ddeb815b098397acc35024cc2534bd12` `auth.conf`. Another: STOP.
- Both timers with a next run tonight at 02:30 UTC and more; both `last_success` from last night (or a deploy's).
- `events true kept 2592000 s; admin events true kept 7776000 s` (30 and 90 days, D-287). Anything else: STOP.

**2. On the server, read only: verify D4b**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify D4b
```

You should see `verify D4b at 9af167d …: OK`, its `Scheduled shutdown:` line, both images "the recorded image", the
pages 5 of 5, Flyway V15, the D-25 line "on", `D4b.expected`'s 6 lines, and the 24 numbers of `OPS-3.expected`
(`accounts=74` … `users=4`, the same as after D4b's deploy). A participant writing in the app since explains a
difference in his own lines only: say so before going on; `OPS-3.expected` would then differ in step 7's 4.4 and in
step 12, by the same lines, judged the same way.

**3. Hetzner's Backups (D-275), in the Hetzner Console, by hand.** Sign in to <https://console.hetzner.com>, open the
project that holds `auth-1`, then: **Backups** in the upper menu → **Enable Backups** → choose the server `auth-1` →
read the price it shows → **Enable & Buy now**. (Or: the server `auth-1` → its **Backups** tab → enable.) Nothing on
the server changes, and the server keeps running. Paste back, as text: the price shown at "Enable & Buy now" (about
20% of the server's), and what the server's Backups tab says afterwards (Backups enabled, no backup yet). The first
backup appears within a day, at a time Hetzner chooses: the day after, paste its line (date, time, size) from the
same tab; the report of OPS-3's deploy records it ([Hetzner's backups of the server](../../deploy/RUNBOOK.md#hetzners-backups-of-the-server)).

**4. On the server: the host's log settings (D-277, D-282, D-284, D-285).** Four blocks, in this order.

4a. The packages' files, kept first:

```bash
# On the server
cd /opt/finance-tracker && { install -d -m 700 /root/ops3-before && cp -a /etc/logrotate.d/rsyslog /etc/logrotate.d/fail2ban /etc/logrotate.d/btmp /etc/logrotate.d/wtmp /root/ops3-before/ && sha256sum /root/ops3-before/*; }
```

You should see step 1's four hashes, now under `/root/ops3-before/` (`btmp`, `fail2ban`, `rsyslog`, `wtmp`).

4b. The journal: 14 days, files of a day, 1 GB at most.

```bash
# On the server
cd /opt/finance-tracker && {
install -d -m 755 /etc/systemd/journald.conf.d
printf '%s\n' '# OPS-3 (D-277, D-282): the journal keeps 14 days, in files of one day each, so nothing older than 15 days stays;' '# the size is a safety limit only (finance-tracker deploy/RUNBOOK.md, "Logs").' '[Journal]' 'Storage=persistent' 'MaxRetentionSec=14day' 'MaxFileSec=1day' 'SystemMaxUse=1G' >/etc/systemd/journald.conf.d/60-retention.conf
chmod 644 /etc/systemd/journald.conf.d/60-retention.conf
sha256sum /etc/systemd/journald.conf.d/60-retention.conf
systemctl restart systemd-journald && systemctl is-active systemd-journald
systemd-analyze cat-config systemd/journald.conf | grep -E '^[A-Za-z]'
journalctl --rotate && journalctl --vacuum-time=15d 2>&1 | tail -n 1
journalctl --disk-usage
}
```

You should see `831b3768c60530637831eecd75790972a0c9087ffc2d233553aa49a3093c79d5
/etc/systemd/journald.conf.d/60-retention.conf`, `active`, then `Storage=persistent`, `MaxRetentionSec=14day`,
`MaxFileSec=1day`, `SystemMaxUse=1G` and `ForwardToSyslog=yes`, the vacuum's last line (`Vacuuming done, freed …`),
and the journal's size. The vacuum removes the archived files holding nothing newer than 15 days; lines older than
that in newer files go as those files age out, within 15 days ([Logs](../../deploy/RUNBOOK.md#logs)).

4c. rsyslog's files, fail2ban's log, `btmp` and `wtmp`: daily, 13 old files, at most 14 days.

```bash
# On the server
cd /opt/finance-tracker && {
printf '%s\n' '# OPS-3 (D-284): rotated daily, 13 old files, none older than 14 days (finance-tracker deploy/RUNBOOK.md, "Logs").' '/var/log/syslog' '/var/log/mail.log' '/var/log/kern.log' '/var/log/auth.log' '/var/log/user.log' '/var/log/cron.log' '{' '	daily' '	rotate 13' '	maxage 14' '	missingok' '	compress' '	delaycompress' '	sharedscripts' '	postrotate' '		/usr/lib/rsyslog/rsyslog-rotate' '	endscript' '}' >/etc/logrotate.d/rsyslog
printf '%s\n' '# OPS-3 (D-284): rotated daily, 13 old files, none older than 14 days (finance-tracker deploy/RUNBOOK.md, "Logs").' '/var/log/fail2ban.log {' '    daily' '    rotate 13' '    maxage 14' '    compress' '    delaycompress' '    missingok' '    postrotate' '	fail2ban-client flushlogs 1>/dev/null' '    endscript' '    create 640 root adm' '}' >/etc/logrotate.d/fail2ban
printf '%s\n' '# OPS-3 (D-284): rotated daily, 13 old files, none older than 14 days (finance-tracker deploy/RUNBOOK.md, "Logs").' '/var/log/btmp {' '    missingok' '    daily' '    create 0660 root utmp' '    rotate 13' '    maxage 14' '}' >/etc/logrotate.d/btmp
printf '%s\n' '# OPS-3 (D-284): rotated daily, 13 old files, none older than 14 days (finance-tracker deploy/RUNBOOK.md, "Logs").' '/var/log/wtmp {' '    missingok' '    daily' '    create 0664 root utmp' '    rotate 13' '    maxage 14' '}' >/etc/logrotate.d/wtmp
sha256sum /etc/logrotate.d/rsyslog /etc/logrotate.d/fail2ban /etc/logrotate.d/btmp /etc/logrotate.d/wtmp
logrotate --debug /etc/logrotate.conf 2>&1 | grep -E 'error|rotating pattern: /var/log/(syslog|fail2ban\.log|btmp|wtmp)' | cut -c1-140
}
```

The tabs inside the quotes are part of the file; a paste keeps them (logrotate reads spaces as well). You should see
`5d078de47dd51b0054f003dd98462d90b9ca276fa267366afc197e61d8afcf79` `rsyslog`,
`8c216d92d2de9ddfd16acfddc660bc25992c90a5564044c15632c53b1d1ca667` `fail2ban`,
`a602ff89b03fa8732cfa803fbf04efbb532eba9b80248dcf4f160f7cdf191a81` `btmp` and
`7b1ac75c896ab3b1385ba4f9e6d59161a846d0407679a75a2c5a911850d2ad92` `wtmp` (another hash for `rsyslog` or `fail2ban`
only means the paste turned a tab into spaces: harmless, say so), then four `rotating pattern:` lines, each with
`after 1 days`, `(13 rotations)` and `old logs are removed after 14 days`, and no `error` line. A dry run only
(`--debug`): the files rotate at logrotate's next daily run.

4d. The run folders' dump copies, deleted 14 days after their run: the timer, and its first run now.

```bash
# On the server
cd /opt/finance-tracker && {
printf '%s\n' '# OPS-3 (D-285): the copies of the before-dumps in the deploy run folders, deleted 14 days after their run.' '[Unit]' "Description=Delete the deploy run folders' before-dump copies older than 14 days (finance-tracker)" 'Documentation=file:///opt/finance-tracker/deploy/RUNBOOK.md' '' '[Service]' 'Type=oneshot' 'ExecStart=/usr/bin/find /var/lib/finance-deploy/runs -mindepth 2 -maxdepth 2 -type f -name finance-*.dump -mtime +13 -print -delete' >/etc/systemd/system/finance-deploy-dumps.service
printf '%s\n' '# OPS-3 (D-285): every day at 05:15 UTC, after the reboot window (D-125), and at the next boot if missed.' '[Unit]' "Description=Daily deletion of the deploy run folders' old before-dump copies (finance-tracker)" '' '[Timer]' 'OnCalendar=*-*-* 05:15:00 UTC' 'Persistent=true' '' '[Install]' 'WantedBy=timers.target' >/etc/systemd/system/finance-deploy-dumps.timer
sha256sum /etc/systemd/system/finance-deploy-dumps.service /etc/systemd/system/finance-deploy-dumps.timer
systemd-analyze verify /etc/systemd/system/finance-deploy-dumps.service /etc/systemd/system/finance-deploy-dumps.timer && systemctl daemon-reload
systemctl enable --now finance-deploy-dumps.timer && systemctl start finance-deploy-dumps.service
journalctl -u finance-deploy-dumps.service --since -5min -o cat --no-pager | grep -c '/finance-.*\.dump$'
echo "dump copies left: $(find /var/lib/finance-deploy/runs -mindepth 2 -maxdepth 2 -type f -name 'finance-*.dump' | wc -l)"
systemctl list-timers --no-pager finance-deploy-dumps.timer
}
```

You should see `1e4ec6fbb0c3ca9ff5e538e3ea5faea7ef4245a362f22a64d491ca0d47ee3338` (`.service`) and
`1dd72abdcd2c964bd7904200965f0a8b20ed1ce8d3d9c3c10e89c7af6c29a7bc` (`.timer`), no output from `systemd-analyze
verify`, the number of copies deleted, which is step 1's "older than 14 days", the copies left (step 1's total less
that), and the timer's next run at 05:15 UTC.

**5. The auth server: its files and its backup scripts**, at `2f0d02c`, starting no container. First on the laptop,
read only:

```bash
# On the laptop
cd ~/dev/auth_server && git checkout main && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s' && deploy/sync.sh --dry-run
```

You should see `2f0d02cc25a9a3bbd6b6fbaf7a234d17dd577439 OPS-3: …`, then `== Dry run: root@2.28.108.199:/opt/auth
(revision 2f0d02c)` and exactly two files that would change, `docker-compose.yml` (the diff: `x-logging`'s `json-file`
10m × 5 replaced by `journald` with the tag `{{.Name}}`, and its comment) and `sync.sh` (`--copy-only`); `== Checking
docker-compose.yml against the server's .env` and `OK`; the Caddyfile validated with the site files. Any other file,
or a failed check: STOP.

Then the copy, alone in its block; answer `y` at its question:

```bash
# On the laptop
cd ~/dev/auth_server && deploy/sync.sh --copy-only
```

You should see the same checks, the question `Copy to root@2.28.108.199:/opt/auth, without starting or restarting
anything? [y/N]`, the two files copied (the replaced ones kept in `/root/auth-sync-backups/<UTC time>/`),
`Installed /usr/local/sbin/caddy-site`, `== Copied only (--copy-only): no container was started, recreated or
restarted.`, the three services `running`, healthy, with their old creation times, and `Copied revision 2f0d02c.`

Then the backup scripts, which serve both databases:

```bash
# On the laptop
cd ~/dev/auth_server && deploy/backup/install.sh server
```

You should see the four files and `/etc/pg-backup/auth.conf` installed, and both timers. Then, on the server, read
only:

```bash
# On the server (read only)
cd /opt/finance-tracker && { echo "auth deployed: $(cat /opt/auth/.deployed-revision)"; ls -1 /root/auth-sync-backups | tail -n 1; sha256sum /usr/local/sbin/pg-backup /usr/local/sbin/pg-restore-test; grep -n 'driver:' /opt/auth/docker-compose.yml; for c in auth-postgres-1 auth-keycloak-1 auth-caddy-1; do docker inspect -f '{{.Name}} {{.HostConfig.LogConfig.Type}} started {{.State.StartedAt}}' "$c"; done; }
```

You should see `auth deployed: 2f0d02c …`, the new backup folder, `fa671510fb5cb31920c55ff4f6143f0a46d36436ff038f9fd7e4c6f3af1f6492`
`pg-backup` and the unchanged `fe83885f…` `pg-restore-test`, `driver: journald` in `/opt/auth/docker-compose.yml`, and
the three containers still `json-file`, started as in step 1: nothing recreated yet.

**6. On the laptop: `main` to M, the push, and CI on M** (D-283). From here, start step 7 within a few hours.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main && git --no-pager log -1 --format='%H %P %s'
```

You should see `Already up to date.` for the merge (OPS-3 fast-forwarded the laptop's `main` to M, D-283; if `main`
were still at `9af167d`, `Updating 9af167d..` and M's 7 characters), the push `9af167d..<M's 7 characters>  main ->
main`, and M in full with its parent and OPS-3's last subject. A dirty tree stops the chain before the merge, with no
message: run `git status` and tell the PM. Don't start "CI on Ubuntu 26.04" (step 15) or the monitor by hand now.

CI on M, read only, once the jobs have had time (about fifteen minutes). First the runs with their jobs; type M:

```bash
# On the laptop
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
```

You should see `CI`, `push`, once on `feature/family-budget` (OPS-3's push) and once on `main` (this step's), attempt
1, each `completed success` with its five jobs `Backend`, `Frontend`, `Web image`, `Deploy scripts` (now with its step
"Monitor's tests") and `Dependency updates`, `completed success`; and none, one or a few `Monitor #n schedule main`,
each `completed success` with its job `Monitor`. No "CI on Ubuntu 26.04" run. Then the check runs, which `9af167d`'s
gate counts (1.5):

```bash
# On the laptop
M=<M>; curl -fsS -H 'Accept: application/vnd.github+json' "https://api.github.com/repos/sergeyzoloto/finance-tracker/commits/$M/check-runs?per_page=100" | python3 -c 'import json, sys; d = json.load(sys.stdin); print(d["total_count"]); [print(r["name"], r["status"], r["conclusion"]) for r in d["check_runs"]]'
```

You should see 10 plus the number of `Monitor` runs (far below 100), the five names twice each and `Monitor` that many
times, each `completed success`. A failure of either Backend run is a real fault: stop. A failure only of a Frontend
job may be re-run once (D-94). A failed `Monitor` run: "The gate" above. Anything else: stop; the gate would refuse
anyway.

**7. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> OPS-3
```

It prints (the clone's script, `9af167d`'s):

- 1.1: `Scheduled shutdown: none (…)`. 1.2: `HEAD: 9af167d docs: D-252 to D-272, …`, `Last good deploy: 9af167d … (deploy)`,
  status `good`, both images "the recorded image", the read-only role's line.
- 1.3: the commits from `9af167d` to M: `8f1efd4` (D4b's deploy recorded, D-273) and M; `Migrations added: none`;
  under `deploy/`: `RUNBOOK.md`, `app/docker-compose.yml`, `checks/OPS-3.expected`, `checks/OPS-3.sql`, `deploy.sh`,
  `tests/mutate.sh`, `tests/run.sh`, `tests/stubs/curl`.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`: `9af167d`'s guard compares the postgres block's own
  text, which `logging: *logging` keeps (`x-logging` changed; the new guard would refuse it, D-281). 1.5: `CI: <10 +
  the Monitor runs> check runs, every one completed with success (Backend, Dependency updates, Deploy scripts,
  Frontend, Monitor, Web image)` (without `Monitor` if none ran yet). 1.6: the OPS-3 files. 1.7: step 2's 24 numbers.
- 1.8: a fresh dump, `PASS`, preserved with its SHA-256 (note its name).
- 2: `Deploy <M's 7 characters> (<its subject>), stage OPS-3, over 9af167d.`; type the 7 characters.
- 3.1: `Fast-forward`. 3.2: `9af167d`'s images kept as `:9af167d00c04bdac874777d400ffc8d87e3dbf0e` and `:previous`,
  and `2cfeec0`'s tags removed (the tags of three revisions stay: `9af167d`, `1fa5043`, `b3013d2`). 3.3: api built (its context, `backend/`, is unchanged, so mostly cached), web built
  (`privacy.html` changed). 3.4: api and web recreated, now with the `journald` driver. 3.5: `api: healthy, web:
  healthy`. 3.6: `Pages: 5 of 5 as expected`.
- 4.1: `Schema "app" is up to date. No migration necessary.`, `Latest row: 15 member import true; the highest migration
  in <M>: V15`, `Started: …` (read from the journal through `docker compose logs`). 4.2: the D-25 line "on". 4.3: `The
  same numbers`. 4.4: `OPS-3.expected`'s 26 lines. 4.5: `finance.conf: not installed (unchanged)`. 4.6: an after-dump,
  `PASS`.
- 5: the summary, `Numbers: the same before and after (…)`, then `Left for you: … deploy/deploy.sh finish`.

A FAILED line: stop, send it to the PM; the rollback command it prints isn't run (the last block).

**8. On the server: fresh dumps and restore tests of both databases**, before the recreations (D-277).

```bash
# On the server
cd /opt/finance-tracker && { systemctl start pg-backup@auth.service && journalctl -u pg-backup@auth.service -n 3 -o cat --no-pager && pg-restore-test auth </dev/null && systemctl start pg-backup@finance.service && journalctl -u pg-backup@finance.service -n 3 -o cat --no-pager && pg-restore-test finance </dev/null; }
```

You should see, for each, `Wrote /var/backups/pg/<name>/<name>-<UTC minute>.dump: …`, `Restore test of this dump:
pg-restore-test <name> /var/backups/pg/<name>/<name>-<UTC minute>.dump` (D-279, the new line) and `OK: … dumps`, then
its restore test's table and `PASS`. A `MISMATCH` (someone wrote between the dump and the test): run the block again.

**9. On the server: the planned recreations** (D-277, D-286), each alone, in this order, the next only once the one
before shows healthy. Not between 03:30 and 04:30 UTC.

9a. The finance `postgres` (`/api` answers errors for about 5 to 15 s; no session ends):

```bash
# On the server
cd /opt/finance-tracker/deploy/app && docker compose up -d --force-recreate --no-deps postgres && sleep 20 && docker compose ps --format 'table {{.Name}}\t{{.Status}}'
```

You should see `finance-tracker-postgres` recreated and started, then all three `Up … (healthy)`. If the api isn't
healthy after a minute: `docker compose logs --tail 30 api`, and STOP.

9b. Keycloak and its `postgres` (sign-in and token refreshes stop for about 30 to 90 s):

```bash
# On the server
cd /opt/auth && docker compose stop keycloak && docker compose up -d --force-recreate --no-deps postgres && sleep 10 && docker compose up -d --force-recreate --no-deps keycloak && for i in $(seq 1 18); do s=$(docker inspect -f '{{.State.Health.Status}}' auth-keycloak-1); echo "keycloak: $s"; [ "$s" = healthy ] && break; sleep 10; done
```

You should see Keycloak stopped, `postgres` recreated and started, Keycloak recreated, then `keycloak: starting` a few
times and `keycloak: healthy`. Not `healthy` after three minutes: `docker compose logs --tail 50 keycloak`, and STOP.

9c. Caddy (both sites without HTTPS for about 2 to 5 s):

```bash
# On the server
cd /opt/auth && docker compose up -d --force-recreate --no-deps caddy && sleep 5 && docker compose ps --format 'table {{.Name}}\t{{.Status}}'
```

You should see `auth-caddy-1` recreated, then the three `Up`, `postgres` and `keycloak` `(healthy)`.

9d. Read only: every container on the journal, and the site:

```bash
# On the server (read only)
cd /opt/finance-tracker && {
for c in auth-postgres-1 auth-keycloak-1 auth-caddy-1 finance-tracker-postgres finance-tracker-api finance-tracker-web; do docker inspect -f '{{.Name}} {{.HostConfig.LogConfig.Type}} {{json .HostConfig.LogConfig.Config}} {{.State.Status}} {{if .State.Health}}{{.State.Health.Status}}{{end}} started {{.State.StartedAt}}' "$c"; done
for c in auth-postgres-1 auth-keycloak-1 auth-caddy-1 finance-tracker-postgres finance-tracker-api finance-tracker-web; do echo "$c: $(journalctl -t "$c" --since -30min -q --no-pager | wc -l) journal lines in 30 minutes, $(docker logs --since 30m "$c" 2>&1 | wc -l) by docker logs"; done
for u in https://app.finance-nl.com/ https://app.finance-nl.com/api/me https://auth.finance-nl.com/realms/myapps/.well-known/openid-configuration; do curl -s -o /dev/null -w "%{http_code} $u\n" "$u"; done
curl -s https://app.finance-nl.com/privacy | grep -c 'are deleted after'
docker ps -a --format '{{.Names}} {{.State}}' | sort
}
```

You should see the six `journald {"tag":"{{.Name}}"} running`, the four with a health check `healthy`, each started in
this session; for each a positive number of journal lines and of `docker logs` lines (the same reads, so about equal);
`200 …/`, `401 …/api/me`, `200 …/openid-configuration`; `1` (the policy's new retention line); and the same six
containers, no other. Send the output to the PM.

**10. On the laptop: the auth server's smoke test, then the end-to-end suite** (D-51, D-56), not between 03:30 and
04:30 UTC.

```bash
# On the laptop
cd ~/dev/auth_server && deploy/smoke-test.sh 2>&1 | tail -n 1
```

You should see `== Summary: 11 ok, 0 fail ==`. Its `LOGIN_ERROR` lands in Keycloak's journal, read only:

```bash
# On the server (read only)
cd /opt/auth && docker compose logs --since 10m keycloak | grep -cE 'type="?LOGIN_ERROR'
```

You should see `1` or more: the auth runbook's log command reads the journal.

Then the suite, from a clean checkout of M:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout main && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s'
```

You should see M in full. Then alone in its block; read its banner (https://app.finance-nl.com, `e2e-a`, `e2e-b`,
`E2E_FAMILY: on`, M, "clean tree"), then type `E2E PROD` after the question:

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

Paste its summary. You should see D4b's: `Commit:` M `(clean tree)`, `E2E_FAMILY: on`, `pages passed` (2 tests; the
policy page is new, its title the same), `sign-in`, `smoke`, `family F7`, `family F8`, `export`, `family F8d`, `import`,
`member import` passed, `new-family skipped` (D-163, local only), `time-zone passed` (2 tests), `cleanup passed`, both
accounts signed in, their data deleted and signed out, `Password search over the artifacts: 0 hits`, `Result: PASSED`.
D-58 and D-59 apply as in D4b's checklist. Nothing is left to check by hand here: the policy's text is step 9d's line,
the logs are step 9d's and 10's.

**11. On the server: finish**, only after step 10, alone in its block; `yes` to both only if step 10's summary says
`Result: PASSED` with 0 password hits, otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 10 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:`
line, the pages 5 of 5, the two answers, the family lines as before the deploy, the images and "Done".

**12. On the server: verify OPS-3, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify OPS-3
```

You should see `verify OPS-3 at <M's 7 characters> …: OK`, both images "the recorded image", the pages 5 of 5, Flyway
V15, the D-25 line "on", `OPS-3.expected`'s 26 lines, and step 2's 24 numbers, the same. It is the new script's verify:
its log reads are the journal's.

**13. Acceptance: `rollback.sh 9af167d` goes to its question**, changing nothing; type `no`.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 9af167d
```

You should see step 1 `Scheduled shutdown: none (…)`; step 2 `Target: 9af167d docs: D-252 to D-272, D4b's rehearsal,
step 12 and deploy checklist (D4b), the commit HEAD's deploy replaced (…-<M's 7 characters>); its status, its newest
line in the history: good`; step 3 the images accepted; step 4 `Flyway's latest row: 15 member import true; the
target's highest migration: V15` and no condition line; then the question, and after `no`: `REFUSED at "5.
Confirmation": not confirmed` and "Nothing changed." What a real rollback would do to the logs: api and web back on
`json-file` (9af167d's compose file), `postgres` and the auth stack's containers on `journald` until recreated
([Logs](../../deploy/RUNBOOK.md#logs), D-291).

**14. On the server, read only: D-278, registrations in realm `myapps`.**

```bash
# On the server (read only)
cd /opt/auth && docker compose exec -T -e PGOPTIONS='-c default_transaction_read_only=on' postgres psql -X -q -t -A -v ON_ERROR_STOP=1 -U keycloak -d keycloak -c "WITH r AS (SELECT id FROM realm WHERE name = 'myapps'), t AS (SELECT (extract(epoch FROM now() - interval '30 days') * 1000)::bigint AS since, (extract(epoch FROM now() - interval '1 day') * 1000)::bigint AS day) SELECT 'users ' || count(*) || ', created in the last 30 days ' || count(*) FILTER (WHERE u.created_timestamp >= t.since) || ', email not verified ' || count(*) FILTER (WHERE NOT u.email_verified) || ' (created more than a day ago: ' || count(*) FILTER (WHERE NOT u.email_verified AND u.created_timestamp < t.day) || ')' FROM user_entity u, r, t WHERE u.realm_id = r.id AND u.service_account_client_link IS NULL" -c "WITH r AS (SELECT id FROM realm WHERE name = 'myapps'), t AS (SELECT (extract(epoch FROM now() - interval '30 days') * 1000)::bigint AS since), e AS (SELECT ip_address, type FROM event_entity, r, t WHERE realm_id = r.id AND event_time >= t.since AND type IN ('REGISTER', 'REGISTER_ERROR')) SELECT 'REGISTER events in the last 30 days ' || count(*) FILTER (WHERE type = 'REGISTER') || ', from ' || count(DISTINCT ip_address) FILTER (WHERE type = 'REGISTER') || ' addresses, at most ' || coalesce((SELECT max(n) FROM (SELECT count(*) AS n FROM e WHERE type = 'REGISTER' GROUP BY ip_address) m), 0) || ' from one; REGISTER_ERROR events ' || count(*) FILTER (WHERE type = 'REGISTER_ERROR') FROM e" </dev/null
```

It prints counts only, no address or email: the realm's users (service accounts left out), those created in the last
30 days, those whose email isn't verified, and the `REGISTER` and `REGISTER_ERROR` events of the last 30 days, with
how many addresses they came from (tried on the dev Keycloak's database). Compare with the accounts the owner knows
(the owner, the partner, `e2e-a`, `e2e-b` and the older test accounts of D-184). **STOP** (D-278: the captcha becomes
a stage of its own) if any looks like bots: an account the owner doesn't know created in the last 30 days, an email
not verified for more than a day, more `REGISTER` events than new accounts the owner knows of, two or more from one
address, or `REGISTER_ERROR` events beyond a handful. Otherwise send the two lines to the PM.

**15. CI on Ubuntu 26.04 (D-44, D-124)**, on M deployed and finished: GitHub → Actions → "CI on Ubuntu 26.04" → "Run
workflow" on `main`, exactly once, and wait for it to the end. Then, read only, type M:

```bash
# On the laptop
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("workflows/ci-ubuntu-26.yml/runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], "id", r["id"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
```

You should see `1 runs`, `workflow_dispatch main attempt 1 completed success`, and Backend, Frontend, Web image and
Deploy scripts each `completed success`.

**16. Last: the monitor's failure on purpose, and the email** (D-276). First check, on GitHub, that the account that
pushed `main` (the owner's) has Settings → Notifications → "System" → "Actions" with **Email** on
([Monitoring](../../deploy/RUNBOOK.md#monitoring)). Then GitHub → Actions → "Monitor" → "Run workflow" on `main`, tick "Fail on purpose …",
"Run workflow", once. Then, read only, type M:

```bash
# On the laptop
M=<M>; curl -fsS -H 'Accept: application/vnd.github+json' "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/workflows/monitor.yml/runs?head_sha=$M&per_page=100" | python3 -c 'import json, sys; d = json.load(sys.stdin); print(d["total_count"], "runs"); [print(r["name"], "#%d" % r["run_number"], r["event"], r["status"], r["conclusion"], r["created_at"]) for r in d["workflow_runs"]]'
```

You should see the scheduled runs, `schedule completed success`, about four an hour since step 6, and the newest
`workflow_dispatch completed failure`; its log ends with five `ok` lines, `FAIL  on purpose (--fail): the monitor's
email test` and `1 check(s) failed.` **The only check by hand: the email arrived**, from GitHub, about the failed run
of "Monitor" (its subject names the workflow and the run). Say "the email arrived", with its time, or that it didn't:
then the settings above are wrong, and a real failure would go unseen. This failed run is on M; since OPS-3's commit no
gate counts it (D-280).

**The ways back**, each only when its part failed; the PM decides.

- Hetzner's Backups: the console → the server → Backups → disable. Whether the backups taken so far are then kept
  isn't documented.
- The host's log settings: the block at the end of [Logs](../../deploy/RUNBOOK.md#logs).
- The auth server's files: the auth server's `PRODUCTION.md`, "Deploy a change", with the backup folder step 5 printed
  (`/root/auth-sync-backups/<UTC time>/`, `docker-compose.yml` and `sync.sh`); its containers then go back to
  `json-file` only when recreated, by steps like 9b and 9c.
- The backup scripts: on the laptop, `git -C ~/dev/auth_server worktree add <scratch folder> caf47e2`, then that
  folder's `deploy/backup/install.sh server`, then `git -C ~/dev/auth_server worktree remove <scratch folder>`.
- The monitor: GitHub → Actions → "Monitor" → "Disable workflow" (no deploy needed; the gate never counts it).
- This repository: the next block, only for a failed deploy.

**17. Last, only for a failed deploy where the site is down: the rollback**, alone in its block, at any hour; type
`ROLLBACK 9af167d` at its question. It goes to `9af167d`, D4b's code and deploy scripts on V15, with no condition of its
own; api and web come back on `json-file`. A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 9af167d
```

## D4b's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after D4b, the last commit D4b's report names in full. M holds
this checklist, so the checklist can't name M's hash itself: the report does, and every block below that takes it says
`<M>`; type M's full hash (40 characters) there before pasting the block (D-226). Pasted as it is, bash reads `<M>` as a
redirection from a file `M` that doesn't exist, and runs nothing. **Stage:** `D4b` (`deploy/checks/D4b.sql` and
`D4b.expected`, 6 lines: Flyway V15, the references the import recognises rows by, no reference to a row the app made
(D-259), no ledger with two accounts of one name (D-262), the cutoffs that stay unread (D-267), no unbalanced entry).
D4b is the import from one transactions file (D-228 to D-234 as D-252 to D-272 amend them): `POST /api/import` takes the
user's one file (and, for a place without an account, the partner's filtered rows); the accounts and categories come
from its rows; the check is against the file alone, per row and per month-end, the family debt with the equity; the
app's rows are compared and never written; the page `/import` has one file input and shows the file's highest ID and
last row date; D4b's first commit (`b3d04b6`) records D4a's deploy. **Migration:** none. **It writes no data**: nothing
runs after the deploy; the next import is October's step 12, a task of its own. **The switch:** on
(`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z) before, during and after this deploy. **The suite:** run from
a clean checkout of M itself, with `E2E_FAMILY=on`; it replaces the browser checks and the smoke test (D-51, D-56). Its
specs are D4a's; `import` and `member import` now upload one file each; `smoke` and `family F8` now also import each
account's export of the whole period and of this month back as a **dry run**, which rolls everything back: 0 created, 0
updated, 0 conflicts, 0 missing, the check passing (D-256, D-259). **The rollback target:** `1fa5043` (D4a's code on
V15), with no condition of its own: D4b has no migration and writes no row; `1fa5043`'s import takes the five files
again. **The time (D-125):** no step of this checklist between 03:30 and 04:30 UTC, when the host may reboot by itself;
the last block (a rollback for a site that is down) is the exception. This checklist is for this deploy only.

Rules for every block (CLAUDE.md, "Deploy checklists"): paste one block at a time, and the next only once the shell
prompt (`root@auth-1:…#` on the server, yours on the laptop) has returned. A server block starts with
`cd /opt/finance-tracker &&`, or is wrapped in `cd /opt/finance-tracker && {` … `}`, so that pasted on the laptop it
does nothing. A command that asks a question (`deploy.sh run`, `finish`, `rollback.sh`, and on the laptop
`npm run e2e:prod`) is alone in its block; type its answer on the keyboard, after the question, never paste it. Every
laptop git command that can page runs as `git --no-pager`, and a dirty tree stops a chain (`test -z "$(git status
--porcelain)"`), D-127. Each step closes with its output pasted, never a confirmation in words (D-222).

What runs and why:

- `run` is the clone's script, `1fa5043`'s (bash reads it, with `common.sh`, before the merge), which applies D-126 and
  D-131 by itself: its step 1.1 prints `Scheduled shutdown: none (…)`, or a reboot with how far away it is and goes on,
  and refuses a scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-128), before CI,
  any backup and any image. Step 2 still prints the file (D-127). Step 1.3 requires M to be `origin/main` after `git
  fetch` and a fast-forward of `HEAD` (`1fa5043`), lists the commits from `1fa5043` to M (`b3d04b6`, D4a's deploy
  recorded, then D4b's, the last of them M), `Migrations added: none`, and under `deploy/` three files: `RUNBOOK.md`,
  `checks/D4b.expected` and `checks/D4b.sql`. `finance.caddy`, the postgres service and `pg-backup/finance.conf` don't
  change.
- Both images' build contexts change (`backend/`, `frontend/`): both are rebuilt with new content and recreated, and
  signed-in browser sessions end. The api finds the schema up to date (`Schema "app" is up to date. No migration
  necessary.`) and starts.
- 1.7 and 4.3 count the numbers with `numbers.sql` (24 numbers, unchanged since D3c: D4b adds no table), the same before
  and after.
- 3.2 keeps the running images (`1fa5043`'s api `sha256:474733ae…`, web `sha256:d9104ed7…`) as
  `:1fa50439945cca356fcb9dd4abdcab1f2af82ac0` and `:previous`, `/root/finance-tracker.previous` then names `1fa5043`,
  and it removes the tags of the oldest revision it keeps, as "Deploying with deploy.sh" says.
- 4.4 compares `D4b.sql`'s output with `D4b.expected`, which D4b tried on D-251's dump restored (the counts of `verify
  D3e`; D4a wrote no data). A difference in any line is a fault: stop and send the diff to the PM.
- **The rollback target after this deploy is `1fa5043`** (D4a's code and deploy scripts on V15), with no condition of
  its own.
- `finish` has no time limit after `run`'s summary; run nothing else of `deploy.sh` or `rollback.sh` between `run` and
  `finish` but what this checklist names.

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
M=<M>; cd ~/dev/finance-tracker && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with D4b's last subject (on `feature/family-budget`); `origin/main` and
`origin/feature/family-budget` both M (D4b's task fast-forwarded `main` to M and pushed both; before that push both
were `1fa50439945cca356fcb9dd4abdcab1f2af82ac0`, D4a); no line from
`git log --oneline origin/main..feature/family-budget`; `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`,
another hash, or any line of `git status`: stop and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted D4b
and named M. As at D4a's deploy (D-253), the merge and the push find nothing to do when step 0 showed both at M; CI on M
is read below either way.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see `Already up to date.` for the merge (`main` is M already), `Everything up-to-date` for the push, and M
in full with its parent and D4b's last subject: exactly the commit D4b's report names. If `main` were still at
`1fa5043`, the merge would fast-forward it (`Updating 1fa5043..` and M's 7 characters) and the push send both branches;
either way the last line is M. A dirty tree stops the chain before the merge, with no message: run `git status` and tell the PM. If the merge
says `Not possible to fast-forward`, or the hash is another, stop. CI ran with D4b's push, on M; don't start "CI on
Ubuntu 26.04" now (step 9 says when, D-44).

CI on M, read only, from GitHub's public API, once the jobs have had time to finish (about fifteen minutes). First the
runs with their jobs; type M:

```bash
# On the laptop
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
```

You should see `2 runs`: `CI`, `push`, once on `main` and once on `feature/family-budget` (D-95), attempt 1, each
`completed success`, each with its five jobs `Backend`, `Frontend`, `Web image`, `Deploy scripts` and `Dependency
updates`, `completed success`. No "CI on Ubuntu 26.04" run (step 9 is later). Then the check runs, which `run`'s gate
(1.5) counts:

```bash
# On the laptop
M=<M>; curl -fsS -H 'Accept: application/vnd.github+json' "https://api.github.com/repos/sergeyzoloto/finance-tracker/commits/$M/check-runs?per_page=100" | python3 -c 'import json, sys; d = json.load(sys.stdin); print(d["total_count"]); [print(r["name"], r["status"], r["conclusion"]) for r in d["check_runs"]]'
```

You should see `10`, then the five names twice each, each `completed success`. The two Backend runs ran the test
classes in random order with their run numbers as seeds (D-99); a failure of either is a real fault: stop. A failure
only of the Frontend job may be re-run once (D-94); if the re-run passes the deploy goes on, if it fails again stop.
Anything else: stop; `run`'s gate would refuse anyway.

**2. On the server: the pre-flight, read only.** Send its whole output to the PM before going on.

```bash
# On the server (read only)
cd /opt/finance-tracker && {
date -u '+Now: %Y-%m-%dT%H:%M:%SZ, %s seconds since the epoch'
echo "Scheduled shutdown: $(cat /run/systemd/shutdown/scheduled 2>&1)"
echo "Reboot required: $(cat /var/run/reboot-required 2>&1)"
docker version -f 'Docker server {{.Server.Version}}, {{.Server.Os}}/{{.Server.Arch}}'; docker compose version
docker info -f 'Image store: {{json .DriverStatus}}'
git log -1 --format='Clone: %H %s'; git status --short; echo "previous file: $(cat /root/finance-tracker.previous)"
cat /var/lib/finance-deploy/last-good
cat /var/lib/finance-deploy/contents
tail -n 6 /var/lib/finance-deploy/history
ls -1 /var/lib/finance-deploy/runs | tail -n 5
docker inspect -f '{{.Name}} image {{.Image}} content {{with .ImageManifestDescriptor}}{{.Digest}}{{end}} started {{.State.StartedAt}}' finance-tracker-api finance-tracker-web
docker image ls -a --no-trunc --format '{{.ID}} {{.Repository}}:{{.Tag}}' | grep finance-tracker-
for i in finance-tracker-api:previous finance-tracker-api:latest finance-tracker-api:b3013d2efdb2f6af2f54f1bcffe5a8fe16edaa03 finance-tracker-web:previous finance-tracker-web:latest finance-tracker-web:b3013d2efdb2f6af2f54f1bcffe5a8fe16edaa03; do echo "$i content: $(docker image inspect --platform linux/amd64 -f '{{.Id}}' "$i" 2>&1)"; done
docker logs --since "$(docker inspect -f '{{.State.StartedAt}}' finance-tracker-api)" finance-tracker-api 2>&1 | grep -E 'Successfully applied|Schema "app" is up to date|Family ledgers \(D-25\)|Started FinanceTrackerApplication'
grep -c '^FAMILY_LEDGERS_ENABLED=true$' deploy/app/.env; stat -c '%a %U %n' deploy/app/.env deploy/app/.env.2*
}
```

You should see, as "Production now" left it after D4a's deploy (2026-10-25):

- `Now:` outside 03:30 to 04:30 UTC (D-125), with the seconds since the epoch.
- `Scheduled shutdown: cat: /run/systemd/shutdown/scheduled: No such file or directory`: nothing is scheduled. A
  scheduled reboot isn't a stop by hand: `run` (`1fa5043`'s) decides by D-131 itself in its step 1.1. Start step 4 only
  if the reboot is at least 2 hours after the moment you start it; otherwise `run` refuses, which changes nothing. Send
  the line to the PM either way.
- `Reboot required:` either `No such file or directory` or `*** System restart required ***`; the second is not a stop
  by itself (the line above says whether a reboot is scheduled).
- Docker server 29.8.2, linux/amd64 (or a later patch the PM knows of); Compose; `Image store:
  [["driver-type","io.containerd.snapshotter.v1"]]`.
- `Clone: 1fa50439945cca356fcb9dd4abdcab1f2af82ac0 docs: D-227 to D-252, D4a's rehearsal and deploy checklist
  (D4a)`; `git status --short` printing **nothing**, so only `previous file: b3013d2efdb2f6af2f54f1bcffe5a8fe16edaa03`
  follows.
- `last-good`: `commit=1fa50439945cca356fcb9dd4abdcab1f2af82ac0`, `api_image=sha256:474733ae…`,
  `web_image=sha256:d9104ed7…`, `web_content=sha256:c1ec1b41…`, the api's content `sha256:fd3ae97f…`,
  `source=deploy`, `finish=passed 2026-10-25T17:26:34Z`. `contents` holds the contents of the revisions it keeps,
  `1fa5043`'s among them.
- The history ending with D4a's `good 1fa5043…` lines (its refused rollback acceptance writes none). The newest run
  folders D4a's run (`2026-10-25T172144Z-1fa5043`) and, last, its rollback acceptance (`…-rollback-b3013d2`, refused at
  17:28:52Z).
- The containers on api `sha256:474733ae…` (content `sha256:fd3ae97f…`) and web `sha256:d9104ed7…` (content
  `sha256:c1ec1b41…`). If the host rebooted since, both show that reboot's time: not a stop by itself, but say so.
- `:previous` and `:b3013d2…` as D4a's 3.2 left them (`b3013d2`'s api `sha256:9af3e1b7…`, web `sha256:de65d734…`);
  `:latest` the running images; the listing's other `finance-tracker-` tags those of the revisions D4a's 3.2 kept. No
  tag of `1fa5043…` yet: this deploy's 3.2 creates it.
- The log lines of the api's start by D4a's run: `Schema "app" is up to date. No migration necessary.`, the D-25 line
  "on" and `Started FinanceTrackerApplication`; `1`; `600 root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify D4a
```

You should see `verify D4a at 1fa5043 …: OK`, its `Scheduled shutdown:` line, both images "the recorded image", `Image
store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V15, the D-25 line "on", `D4a.expected`'s 6 lines,
and the 24 numbers as `verify D4a` printed them after D4a's deploy (2026-10-25T17:27:43Z), D3e's but counterparties 1411
("Deployed revisions"): `accounts=74`, `categories=95`, `counterparties=1411`, `entries=42124`, `family_accounts=2`,
`family_import_cutoffs=2`, `family_invites=1`, `family_journal=12370`, `family_ledgers=1`, `family_links=35607`,
`family_members=2`, `family_members_active=2`, `family_members_former=0`, `family_members_left=0`,
`family_records=12358`, `family_shares=23460`, `import_batches=8`, `imported_entries_deleted=0`,
`imported_family_sides=8501`, `outside_their_ledger=0`, `personal_ledgers=4`, `personal_members=4`, `settings=4`,
`users=4`. Keep them: step 4 prints them again, and step 7 compares with them. A participant writing in the app since
(October's step 12 included) explains a difference in his own lines only: say so before going on.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> D4b
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot with its distance, at least 2 hours away; less,
  and it refuses here, D-131).
- 1.2: `HEAD: 1fa5043 docs: D-227 to D-252, D4a's rehearsal and deploy checklist (D4a)`, the running images, `Last good
  deploy: 1fa5043 … (deploy)`, its status `good`, both images "the recorded image", the
  read-only role's line.
- 1.3: the fetch; the commits from `1fa5043` to M listed above, the last of them M; `Migrations added: none`; under
  `deploy/` the three files listed above.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (…)`. 1.6: the D4b files. 1.7: the 24 numbers of step 3.
- 1.8: a fresh dump, its restore test `PASS`, and the before-dump preserved in the run folder (D-43), with its SHA-256.
  **Note the dump's name**.
- 2: `Deploy <M's 7 characters> (<its subject>), stage D4b, over 1fa5043.` and the commits line; type the 7 characters.
- 3.1: `git merge --ff-only <M>`: `Fast-forward` and the files. 3.2: the running images kept as
  `:1fa50439945cca356fcb9dd4abdcab1f2af82ac0` and `:previous`, and the oldest kept revision's tags removed. 3.3: api
  built (Maven: a few minutes), web built. 3.4: both recreated. 3.5: `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5
  as expected`.
- 4.1: Flyway's `Schema "app" is up to date. No migration necessary.`, `Latest row: 15 member import true; the highest
  migration in <M>: V15` and `Started: …` of this deploy's time. 4.2: the D-25 line "on". 4.3: `The same numbers`. 4.4:
  the 6 lines of `D4b.expected`. 4.5: `finance.conf: not installed (unchanged)`. 4.6: an after-dump and `PASS`
  (migration 15).
- 5: the summary, with `Numbers: the same before and after (…)` (keep it for step 7), then `Left for you: …
  deploy/deploy.sh finish`: here, the suite of step 5.

A FAILED line: stop, read it, and send it to the PM; it prints the rollback command, which isn't run. The way back is
the last block, and only for a failed deploy.

**5. On the laptop: the end-to-end suite against production** (D-51, D-56), not between 03:30 and 04:30 UTC, from a
clean checkout of M:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout main && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s'
```

You should see M in full. If nothing prints after the checkout, the tree is dirty: stop. If the commit is another, stop.

Then the suite, alone in its block. Read its banner (the target https://app.finance-nl.com, `e2e-a
(e2e-a@finance-nl.com)`, `e2e-b (e2e-b@finance-nl.com)`, `E2E_FAMILY: on`, M and "clean tree"), then type `E2E PROD`
after the question and press Enter.

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

Paste its summary into the chat, from `===== E2E summary =====` to `=======================`. You should see `Commit:`
M `(clean tree)`, `E2E_FAMILY: on`, `pages passed` (2 tests), `sign-in passed`, `smoke passed` (the demo's export
checked against the balances, D-242, and now imported back as a dry run: nothing created, updated, in conflict or
missing, every row the app's and as the ledger holds it, the check passing, D-256, D-259), `family F7 passed`, `family
F8 passed` (A's and B's exports likewise, each imported back by its own account), `export passed`, `family F8d
passed`, `import passed` (one file and the partner's filtered rows, D-260), `member import passed` (one file each), `new-family skipped` (D-163's spec,
local only, with its reason), `time-zone passed` (2 tests), `cleanup passed`, both accounts `sign-in checked (/api/me:
…)` with their data deleted and signed out, `Password search over the artifacts: 0 hits` and `Result: PASSED` (a
skipped spec doesn't fail it).

- A second run is allowed once, after fixing the cause, only if the first stopped before sending anything (D-58). After
  a failed sign-in or `ABORTED` there is no retry: do the checks of [OPS-2b's
  appendix](checklists-OPS-2b-to-D3b.md#appendix-ops-2bs-browser-checks-and-smoke-test-by-hand) by hand, and answer `finish` from them.
- If a spec or the cleanup failed (`Result: FAILED`): don't run `finish` until the PM has read the summary (D-59).
- Left to check by hand, each with its reason: **the owner's own export** (the suite never signs in as a participant;
  D-269 changes the computed columns of a family row without an item, of which the owner's file has one): at
  <https://app.finance-nl.com/export>, "Whole period", the summary line, as after D4a's deploy: "6,989 rows, Nov 1,
  2017 to Sep 29, 2026. Left out, as no single row stands for them: opening balances (1)", unless he wrote since, and
  no notice that the file's check doesn't add up. Reading only, after `finish` if he isn't at hand. **The import with
  the participants' real files** is October's step 12, a task of its own, rehearsed first (D-212): nothing of it here.
  **D-163's first sign-in**: as D3b-accept's checklist says.

**6. On the server: finish**, only after step 5, alone in its block; type `yes` or `no` to each question: `yes` to both
only if step 5's summary says `Result: PASSED` with 0 password hits (or, after a run that stopped before the specs, only
if the appendix's checks passed in full); otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify D4b, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify D4b
```

You should see `verify D4b at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V15, the D-25 line "on", `D4b.expected`'s 6 lines, and the 24 numbers of step 3, the
same. A real user writing meanwhile explains a difference in their own lines only; judge it before going on.

**8. Acceptance: `rollback.sh 1fa5043` goes to its question**, changing nothing. Each block alone, in this order.

The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:1fa50439945cca356fcb9dd4abdcab1f2af82ac0 finance-tracker-web:1fa50439945cca356fcb9dd4abdcab1f2af82ac0; cat /var/lib/finance-deploy/last-good; }
```

You should see `1fa50439945cca356fcb9dd4abdcab1f2af82ac0`; the api's and the web's previous images twice each
(`sha256:474733ae…` and `sha256:d9104ed7…`, or other IDs of the same content); and `last-good` with `commit=` M and
`finish=passed …`.

`rollback.sh 1fa5043`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 1fa5043
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: 1fa5043 docs: D-227 to D-252, D4a's rehearsal and deploy checklist (D4a), the commit HEAD's deploy
replaced (…-<M's 7 characters>); its status, its newest line in the history:
good`; step 3 the images accepted; step 4 `Flyway's latest row: 15 member import true; the target's highest migration:
V15` and no condition line (the conditions are for targets below V7, V11, V13 and V14); then the question, and after
`no`: `REFUSED at "5. Confirmation": not confirmed` and "Nothing changed." Then the block "The rollback state, before"
again: the same lines.

**9. CI on Ubuntu 26.04 (D-44, D-124)**, last, only now, on M deployed and finished. On GitHub, Actions → "CI on Ubuntu
26.04" → "Run workflow" on `main`, **exactly once**, and wait for it to the end (about fifteen minutes). If `main` has
moved past M by then, run it under D-60: a temporary branch at exactly M, deleted afterwards. Then, read only, type M:

```bash
# On the laptop
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("workflows/ci-ubuntu-26.yml/runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], "id", r["id"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
```

You should see `1 runs`: `CI on Ubuntu 26.04`, its number and id, `workflow_dispatch main attempt 1 completed success`,
and Backend, Frontend, Web image and Deploy scripts each `completed success`. Two runs mean a second dispatch, which
cancels the first (D-124): send both to the PM. Send the output to the PM.

**10. Last, only for a failed deploy where the site is down: the rollback**, alone in its block, at any hour; type
`ROLLBACK 1fa5043` at its question. It goes to `1fa5043`, D4a's code and deploy scripts on V15, with no condition of
its own. A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 1fa5043
```


## D4a's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after D4a, the last commit D4a's report names in full. M holds
this checklist, so the checklist can't name M's hash itself: the report does, and every block below that takes it says
`<M>`; type M's full hash (40 characters) there before pasting the block (D-226). Pasted as it is, bash reads `<M>` as a
redirection from a file `M` that doesn't exist, and runs nothing. **Stage:** `D4a` (`deploy/checks/D4a.sql` and
`D4a.expected`, 6 lines: Flyway V15, the references the export names its IDs from, every posted family entry linked,
no unbalanced entry). D4a is the export of a user's ledger as one transactions file in the import's format (D-235 to
D-243): `GET /api/export/summary` and `GET /api/export/transactions`, the page `/export` linked next to Import, read
only; with D3e-doc's documentation commit (`434d09b`) before it (D-211). **Migration:** none. **It writes no data**:
the export only reads, and nothing runs after the deploy. **The switch:** on (`FAMILY_LEDGERS_ENABLED=true` since
2026-10-03T09:25:40Z) before, during and after this deploy. **The suite:** run from a clean checkout of M itself, with
`E2E_FAMILY=on`; it replaces the browser checks and the smoke test (D-51, D-56). Its specs are D3e's and `export` (the
page and its Download, read only in production); `smoke` and `family F8` also read each account's export of the whole
period and of this month through the API and check it against the balances (D-242), reading only (D-250). **The
rollback target:** `b3013d2` (D3e's code on V15), with no condition of its own: D4a has no migration and writes no row;
`b3013d2`'s code has no export (its paths answer 404, the page goes to the dashboard). **The time (D-125):** no step of
this checklist between 03:30 and 04:30 UTC, when the host may reboot by itself; the last block (a rollback for a site
that is down) is the exception. This checklist is for this deploy only.

Rules for every block (CLAUDE.md, "Deploy checklists"): paste one block at a time, and the next only once the shell
prompt (`root@auth-1:…#` on the server, yours on the laptop) has returned. A server block starts with
`cd /opt/finance-tracker &&`, or is wrapped in `cd /opt/finance-tracker && {` … `}`, so that pasted on the laptop it
does nothing. A command that asks a question (`deploy.sh run`, `finish`, `rollback.sh`, and on the laptop
`npm run e2e:prod`) is alone in its block; type its answer on the keyboard, after the question, never paste it. Every
laptop git command that can page runs as `git --no-pager`, and a dirty tree stops a chain (`test -z "$(git status
--porcelain)"`), D-127. Each step closes with its output pasted, never a confirmation in words (D-222).

What runs and why:

- `run` is the clone's script, `b3013d2`'s (bash reads it, with `common.sh`, before the merge), which applies D-126 and
  D-131 by itself: its step 1.1 prints `Scheduled shutdown: none (…)`, or a reboot with how far away it is and goes on,
  and refuses a scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-128), before CI,
  any backup and any image. Step 2 still prints the file (D-127). Step 1.3 requires M to be `origin/main` after `git
  fetch` and a fast-forward of `HEAD` (`b3013d2`), lists the commits from `b3013d2` to M (D3e-doc's `434d09b`, then
  D4a's, the last of them M), `Migrations added: none`, and under `deploy/` three files: `RUNBOOK.md`,
  `checks/D4a.expected` and `checks/D4a.sql`. `finance.caddy`, the postgres service and `pg-backup/finance.conf` don't
  change.
- Both images' build contexts change (`backend/`, `frontend/`): both are rebuilt with new content and recreated, and
  signed-in browser sessions end. The api finds the schema up to date (`Schema "app" is up to date. No migration
  necessary.`) and starts.
- 1.7 and 4.3 count the numbers with `numbers.sql` (24 numbers, unchanged since D3c: D4a adds no table), the same before
  and after.
- 3.2 keeps the running images (`b3013d2`'s api `sha256:9af3e1b7…`, web `sha256:de65d734…`) as
  `:b3013d2efdb2f6af2f54f1bcffe5a8fe16edaa03` and `:previous`, `/root/finance-tracker.previous` then names `b3013d2`,
  and it removes the tags of the oldest revision it keeps, as "Deploying with deploy.sh" says.
- 4.4 compares `D4a.sql`'s output with `D4a.expected`, which D4a tried on D-251's dump restored (the counts of `verify
  D3e`). A difference in any line is a fault: stop and send the diff to the PM.
- **The rollback target after this deploy is `b3013d2`** (D3e's code and deploy scripts on V15), with no condition of
  its own.
- `finish` has no time limit after `run`'s summary; run nothing else of `deploy.sh` or `rollback.sh` between `run` and
  `finish` but what this checklist names.

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
M=<M>; cd ~/dev/finance-tracker && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with D4a's last subject (on `feature/family-budget`); `origin/main` and
`origin/feature/family-budget` both M (D4a's task fast-forwarded `main` to M and pushed both, D-211; before that push
`origin/main` was `b3013d2efdb2f6af2f54f1bcffe5a8fe16edaa03`, D3e, and the branch `434d09b`, D3e-doc); no line from
`git log --oneline origin/main..feature/family-budget`; `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`,
another hash, or any line of `git status`: stop and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted D4a
and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see `Already up to date.` for the merge (`main` is M already), `Everything up-to-date` for the push, and M
in full with its parent and D4a's last subject: exactly the commit D4a's report names. If `main` were still at
`b3013d2`, the merge would fast-forward it (`Updating b3013d2..` and M's 7 characters) and the push send both branches;
either way the last line is M. A dirty tree stops the chain before the merge, with no message: run `git status` and tell the PM. If the merge
says `Not possible to fast-forward`, or the hash is another, stop. CI ran with D4a's push, on M; don't start "CI on
Ubuntu 26.04" now (step 9 says when, D-44).

CI on M, read only, from GitHub's public API, once the jobs have had time to finish (about fifteen minutes). First the
runs with their jobs; type M:

```bash
# On the laptop
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
```

You should see `2 runs`: `CI`, `push`, once on `main` and once on `feature/family-budget` (D-95), attempt 1, each
`completed success`, each with its five jobs `Backend`, `Frontend`, `Web image`, `Deploy scripts` and `Dependency
updates`, `completed success`. No "CI on Ubuntu 26.04" run (step 9 is later). Then the check runs, which `run`'s gate
(1.5) counts:

```bash
# On the laptop
M=<M>; curl -fsS -H 'Accept: application/vnd.github+json' "https://api.github.com/repos/sergeyzoloto/finance-tracker/commits/$M/check-runs?per_page=100" | python3 -c 'import json, sys; d = json.load(sys.stdin); print(d["total_count"]); [print(r["name"], r["status"], r["conclusion"]) for r in d["check_runs"]]'
```

You should see `10`, then the five names twice each, each `completed success`. The two Backend runs ran the test
classes in random order with their run numbers as seeds (D-99); a failure of either is a real fault: stop. A failure
only of the Frontend job may be re-run once (D-94); if the re-run passes the deploy goes on, if it fails again stop.
Anything else: stop; `run`'s gate would refuse anyway.

**2. On the server: the pre-flight, read only.** Send its whole output to the PM before going on.

```bash
# On the server (read only)
cd /opt/finance-tracker && {
date -u '+Now: %Y-%m-%dT%H:%M:%SZ, %s seconds since the epoch'
echo "Scheduled shutdown: $(cat /run/systemd/shutdown/scheduled 2>&1)"
echo "Reboot required: $(cat /var/run/reboot-required 2>&1)"
docker version -f 'Docker server {{.Server.Version}}, {{.Server.Os}}/{{.Server.Arch}}'; docker compose version
docker info -f 'Image store: {{json .DriverStatus}}'
git log -1 --format='Clone: %H %s'; git status --short; echo "previous file: $(cat /root/finance-tracker.previous)"
cat /var/lib/finance-deploy/last-good
cat /var/lib/finance-deploy/contents
tail -n 6 /var/lib/finance-deploy/history
ls -1 /var/lib/finance-deploy/runs | tail -n 5
docker inspect -f '{{.Name}} image {{.Image}} content {{with .ImageManifestDescriptor}}{{.Digest}}{{end}} started {{.State.StartedAt}}' finance-tracker-api finance-tracker-web
docker image ls -a --no-trunc --format '{{.ID}} {{.Repository}}:{{.Tag}}' | grep finance-tracker-
for i in finance-tracker-api:previous finance-tracker-api:latest finance-tracker-api:2cfeec002342b7e57faaacf4fcf8169602fcaeaa finance-tracker-web:previous finance-tracker-web:latest finance-tracker-web:2cfeec002342b7e57faaacf4fcf8169602fcaeaa; do echo "$i content: $(docker image inspect --platform linux/amd64 -f '{{.Id}}' "$i" 2>&1)"; done
docker logs --since "$(docker inspect -f '{{.State.StartedAt}}' finance-tracker-api)" finance-tracker-api 2>&1 | grep -E 'Successfully applied|Schema "app" is up to date|Family ledgers \(D-25\)|Started FinanceTrackerApplication'
grep -c '^FAMILY_LEDGERS_ENABLED=true$' deploy/app/.env; stat -c '%a %U %n' deploy/app/.env deploy/app/.env.2*
}
```

You should see, as "Production now" left it after D3e's deploy (2026-10-25):

- `Now:` outside 03:30 to 04:30 UTC (D-125), with the seconds since the epoch.
- `Scheduled shutdown: cat: /run/systemd/shutdown/scheduled: No such file or directory`: nothing is scheduled. A
  scheduled reboot isn't a stop by hand: `run` (`b3013d2`'s) decides by D-131 itself in its step 1.1. Start step 4 only
  if the reboot is at least 2 hours after the moment you start it; otherwise `run` refuses, which changes nothing. Send
  the line to the PM either way.
- `Reboot required:` either `No such file or directory` or `*** System restart required ***`; the second is not a stop
  by itself (the line above says whether a reboot is scheduled).
- Docker server 29.8.2, linux/amd64 (or a later patch the PM knows of); Compose; `Image store:
  [["driver-type","io.containerd.snapshotter.v1"]]`.
- `Clone: b3013d2efdb2f6af2f54f1bcffe5a8fe16edaa03 docs: step 12's first run, D-211 and D-213 to D-224, D3e's
  rehearsal and deploy checklist (D3e)`; `git status --short` printing **nothing**, so only `previous file:
  2cfeec002342b7e57faaacf4fcf8169602fcaeaa` follows.
- `last-good`: `commit=b3013d2efdb2f6af2f54f1bcffe5a8fe16edaa03`, `api_image=sha256:9af3e1b7…`,
  `web_image=sha256:de65d734…`, `web_content=sha256:d42140a6…`, the api's content `sha256:6cca6c4b…`,
  `source=deploy`, `finish=passed 2026-10-25T05:10:38Z`. `contents` holds the contents of the revisions it keeps,
  `b3013d2`'s among them.
- The history ending with D3e's `good b3013d2…` lines (its refused rollback acceptance writes none). The newest run
  folders D3e's run (`2026-10-25T045225Z-b3013d2`) and, last, its rollback acceptance
  (`2026-10-25T051205Z-rollback-2cfeec0`, refused).
- The containers on api `sha256:9af3e1b7…` (content `sha256:6cca6c4b…`) and web `sha256:de65d734…` (content
  `sha256:d42140a6…`). If the host rebooted since, both show that reboot's time: not a stop by itself, but say so.
- `:previous` and `:2cfeec0…` as D3e's 3.2 left them (`2cfeec0`'s api `sha256:4ff9fc91…`, web `sha256:50f1f557…`);
  `:latest` the running images; the listing's other `finance-tracker-` tags those of the revisions D3e's 3.2 kept. No
  tag of `b3013d2…` yet: this deploy's 3.2 creates it.
- The log lines of the api's start by D3e's run: `Schema "app" is up to date. No migration necessary.`, the D-25 line
  "on" and `Started FinanceTrackerApplication`; `1`; `600 root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify D3e
```

You should see `verify D3e at b3013d2 …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V15, the D-25 line "on", `D3e.expected`'s 6
lines, and the 24 numbers as `verify D3e` printed them after D3e's deploy (2026-10-25T05:11:03Z): `accounts=74`,
`categories=95`, `counterparties=1410`, `entries=42124`, `family_accounts=2`, `family_import_cutoffs=2`,
`family_invites=1`, `family_journal=12370`, `family_ledgers=1`, `family_links=35607`, `family_members=2`,
`family_members_active=2`, `family_members_former=0`, `family_members_left=0`, `family_records=12358`,
`family_shares=23460`, `import_batches=8`, `imported_entries_deleted=0`, `imported_family_sides=8501`,
`outside_their_ledger=0`, `personal_ledgers=4`, `personal_members=4`, `settings=4`, `users=4`. Keep them: step 4 prints
them again, and step 7 compares with them. A participant writing in the app since (October's step 12 included)
explains a difference in his own lines only: say so before going on.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> D4a
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot with its distance, at least 2 hours away; less,
  and it refuses here, D-131).
- 1.2: `HEAD: b3013d2 docs: step 12's first run, D-211 and D-213 to D-224, D3e's rehearsal and deploy checklist (D3e)`,
  the running images, `Last good deploy: b3013d2 … (deploy)`, its status `good`, both images "the recorded image", the
  read-only role's line.
- 1.3: the fetch; the commits from `b3013d2` to M listed above, the last of them M; `Migrations added: none`; under
  `deploy/` the three files listed above.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (…)`. 1.6: the D4a files. 1.7: the 24 numbers of step 3.
- 1.8: a fresh dump, its restore test `PASS`, and the before-dump preserved in the run folder (D-43), with its SHA-256.
  **Note the dump's name**.
- 2: `Deploy <M's 7 characters> (<its subject>), stage D4a, over b3013d2.` and the commits line; type the 7 characters.
- 3.1: `git merge --ff-only <M>`: `Fast-forward` and the files. 3.2: the running images kept as
  `:b3013d2efdb2f6af2f54f1bcffe5a8fe16edaa03` and `:previous`, and the oldest kept revision's tags removed. 3.3: api
  built (Maven: a few minutes), web built. 3.4: both recreated. 3.5: `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5
  as expected`.
- 4.1: Flyway's `Schema "app" is up to date. No migration necessary.`, `Latest row: 15 member import true; the highest
  migration in <M>: V15` and `Started: …` of this deploy's time. 4.2: the D-25 line "on". 4.3: `The same numbers`. 4.4:
  the 6 lines of `D4a.expected`. 4.5: `finance.conf: not installed (unchanged)`. 4.6: an after-dump and `PASS`
  (migration 15).
- 5: the summary, with `Numbers: the same before and after (…)` (keep it for step 7), then `Left for you: …
  deploy/deploy.sh finish`: here, the suite of step 5.

A FAILED line: stop, read it, and send it to the PM; it prints the rollback command, which isn't run. The way back is
the last block, and only for a failed deploy.

**5. On the laptop: the end-to-end suite against production** (D-51, D-56), not between 03:30 and 04:30 UTC, from a
clean checkout of M:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout main && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s'
```

You should see M in full. If nothing prints after the checkout, the tree is dirty: stop. If the commit is another, stop.

Then the suite, alone in its block. Read its banner (the target https://app.finance-nl.com, `e2e-a
(e2e-a@finance-nl.com)`, `e2e-b (e2e-b@finance-nl.com)`, `E2E_FAMILY: on`, M and "clean tree"), then type `E2E PROD`
after the question and press Enter.

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

Paste its summary into the chat, from `===== E2E summary =====` to `=======================`. You should see `Commit:`
M `(clean tree)`, `E2E_FAMILY: on`, `pages passed` (2 tests), `sign-in passed`, `smoke passed` (now also the demo's
export of the whole period and of this month, checked against the balances, D-242), `family F7 passed`, `family F8
passed` (now also A's and B's exports: each one's own records, none of the other's, D-239), `export passed` (D4a's
page and its Download, read only, on A's ledger as the specs before it leave it: empty, "No rows in this period.",
`Transactions.csv`), `family F8d passed`, `import passed`, `member import passed`, `new-family skipped` (D-163's spec,
local only, with its reason), `time-zone passed` (2 tests), `cleanup passed`, both accounts `sign-in checked (/api/me:
…)` with their data deleted and signed out, `Password search over the artifacts: 0 hits` and `Result: PASSED` (a
skipped spec doesn't fail it).

- A second run is allowed once, after fixing the cause, only if the first stopped before sending anything (D-58). After
  a failed sign-in or `ABORTED` there is no retry: do the checks of [OPS-2b's
  appendix](checklists-OPS-2b-to-D3b.md#appendix-ops-2bs-browser-checks-and-smoke-test-by-hand) by hand, and answer `finish` from them.
- If a spec or the cleanup failed (`Result: FAILED`): don't run `finish` until the PM has read the summary (D-59).
- Left to check by hand, each with its reason: **each member's own export** (the suite never signs in as the owner or
  the partner): at <https://app.finance-nl.com/export>, "Whole period", the summary line; on D-251's dump the owner's
  was 6,989 rows from 2017-11-01 to 2026-09-29 (in the browser's date format), "opening balances (1)" left out, and the
  partner's 12,386 rows from 2019-12-01 to 2026-09-30, "opening balance of a place you took in a family budget (1),
  opening balances (1), settlements matched to several rows of yours (4)" left out, unless either imported or wrote
  since; no notice that the file's check doesn't add up. Reading only, after `finish` if the members aren't at hand. **D-163's first sign-in**: as D3b-accept's
  checklist says.

**6. On the server: finish**, only after step 5, alone in its block; type `yes` or `no` to each question: `yes` to both
only if step 5's summary says `Result: PASSED` with 0 password hits (or, after a run that stopped before the specs, only
if the appendix's checks passed in full); otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify D4a, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify D4a
```

You should see `verify D4a at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V15, the D-25 line "on", `D4a.expected`'s 6 lines, and the 24 numbers of step 3, the
same. A real user writing meanwhile explains a difference in their own lines only; judge it before going on.

**8. Acceptance: `rollback.sh b3013d2` goes to its question**, changing nothing. Each block alone, in this order.

The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:b3013d2efdb2f6af2f54f1bcffe5a8fe16edaa03 finance-tracker-web:b3013d2efdb2f6af2f54f1bcffe5a8fe16edaa03; cat /var/lib/finance-deploy/last-good; }
```

You should see `b3013d2efdb2f6af2f54f1bcffe5a8fe16edaa03`; the api's and the web's previous images twice each
(`sha256:9af3e1b7…` and `sha256:de65d734…`, or other IDs of the same content); and `last-good` with `commit=` M and
`finish=passed …`.

`rollback.sh b3013d2`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh b3013d2
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: b3013d2 docs: step 12's first run, D-211 and D-213 to D-224, D3e's rehearsal and deploy
checklist (D3e), the commit HEAD's deploy replaced (…-<M's 7 characters>); its status, its newest line in the history:
good`; step 3 the images accepted; step 4 `Flyway's latest row: 15 member import true; the target's highest migration:
V15` and no condition line (the conditions are for targets below V7, V11, V13 and V14); then the question, and after
`no`: `REFUSED at "5. Confirmation": not confirmed` and "Nothing changed." Then the block "The rollback state, before"
again: the same lines.

**9. CI on Ubuntu 26.04 (D-44, D-124)**, last, only now, on M deployed and finished. On GitHub, Actions → "CI on Ubuntu
26.04" → "Run workflow" on `main`, **exactly once**, and wait for it to the end (about fifteen minutes). If `main` has
moved past M by then, run it under D-60: a temporary branch at exactly M, deleted afterwards. Then, read only, type M:

```bash
# On the laptop
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("workflows/ci-ubuntu-26.yml/runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], "id", r["id"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
```

You should see `1 runs`: `CI on Ubuntu 26.04`, its number and id, `workflow_dispatch main attempt 1 completed success`,
and Backend, Frontend, Web image and Deploy scripts each `completed success`. Two runs mean a second dispatch, which
cancels the first (D-124): send both to the PM. Send the output to the PM.

**10. Last, only for a failed deploy where the site is down: the rollback**, alone in its block, at any hour; type
`ROLLBACK b3013d2` at its question. It goes to `b3013d2`, D3e's code and deploy scripts on V15, with no condition of
its own. A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh b3013d2
```

## D3e's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after D3e, the last commit D3e's report names in full. M holds
this checklist, so the checklist can't name M's hash itself: the report does, and every block below that takes it says
`<M>`; type M's full hash (40 characters) there before pasting the block. Pasted as it is, bash reads `<M>` as a
redirection from a file `M` that doesn't exist, and runs nothing. **Stage:** `D3e` (`deploy/checks/D3e.sql` and
`D3e.expected`, 6 lines: Flyway V15 and the import's invariants). D3e is the import's comparison with what the ledger
holds (D-219: unchanged, the hash stored again, changed in the app with the file unchanged, re-planned, can't be
re-planned after the claim), D-223's explanation of rows changed in the app, the family budget's codes in the owner's
import (its personal twins merged, D-11), the import page's file count before a check (D-221) and its Commit button,
and `scripts/rehearsal-db.sh` (D-214, D-220, laptop only); with D3c-doc's and D3d-doc's documentation commits before it
(D-211). **Migration:** none. **It writes no data** (D-224): the three twins merge and any hash is stored again at
October's import (step 12), rehearsed from production's dump. **The switch:** on (`FAMILY_LEDGERS_ENABLED=true` since
2026-10-03T09:25:40Z) before, during and after this deploy. **The suite:** run from a clean checkout of M itself, with
`E2E_FAMILY=on`; it replaces the browser checks and the smoke test (D-51, D-56); its specs are D3c's, `import` now also
reading the file count before the check, the report's header and Commit off after a commit. **The rollback target:**
`2cfeec0` (D3c's code on V15), with no condition of its own: D3e has no migration, and `2cfeec0`'s code reads every row
D3e's import writes (re-planned rows and records as edited ones, hashes stored again, a merged category gone); its own
next import would make the twins again and show the owner's 2.50 RUB unexplained, as before D3e, without harm to any
row. **The time (D-125):** no step of this checklist between 03:30 and 04:30 UTC, when the host may reboot by itself; the
last block (a rollback for a site that is down) is the exception. This checklist is for this deploy only.

Rules for every block (CLAUDE.md, "Deploy checklists"): paste one block at a time, and the next only once the shell
prompt (`root@auth-1:…#` on the server, yours on the laptop) has returned. A server block starts with
`cd /opt/finance-tracker &&`, or is wrapped in `cd /opt/finance-tracker && {` … `}`, so that pasted on the laptop it
does nothing. A command that asks a question (`deploy.sh run`, `finish`, `rollback.sh`, and on the laptop
`npm run e2e:prod`) is alone in its block; type its answer on the keyboard, after the question, never paste it. Every
laptop git command that can page runs as `git --no-pager`, and a dirty tree stops a chain (`test -z "$(git status
--porcelain)"`), D-127. Each step closes with its output pasted, never a confirmation in words (D-222).

What runs and why:

- `run` is the clone's script, `2cfeec0`'s (bash reads it, with `common.sh`, before the merge), which applies D-126 and
  D-131 by itself: its step 1.1 prints `Scheduled shutdown: none (…)`, or a reboot with how far away it is and goes on,
  and refuses a scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-128), before CI,
  any backup and any image. Step 2 still prints the file (D-127). Step 1.3 requires M to be `origin/main` after `git
  fetch` and a fast-forward of `HEAD` (`2cfeec0`), lists the commits from `2cfeec0` to M (D3c-doc's `346d325`, D3d-doc's
  `bc49f65`, then D3e's, the last of them M), `Migrations added: none`, and under `deploy/` four files: `RUNBOOK.md`,
  `checks/D184.sql` (D3c-doc's, read by no script), `checks/D3e.expected` and `checks/D3e.sql`. `finance.caddy`, the
  postgres service and `pg-backup/finance.conf` don't change.
- Both images' build contexts change (`backend/`, `frontend/`): both are rebuilt with new content and recreated, and
  signed-in browser sessions end. The api finds the schema up to date (`Schema "app" is up to date. No migration
  necessary.`) and starts.
- 1.7 and 4.3 count the numbers with `numbers.sql` (24 numbers, unchanged since D3c), the same before and after.
- 3.2 keeps the running images (`2cfeec0`'s api `sha256:4ff9fc91…`, web `sha256:50f1f557…`) as
  `:2cfeec002342b7e57faaacf4fcf8169602fcaeaa` and `:previous`, `/root/finance-tracker.previous` then names `2cfeec0`,
  and it removes the tags of the oldest revision it keeps, as "Deploying with deploy.sh" says.
- 4.4 compares `D3e.sql`'s output with `D3e.expected`, which D3e tried on B3 restored. A difference in any line is a
  fault: stop and send the diff to the PM.
- **The rollback target after this deploy is `2cfeec0`** (D3c's code and deploy scripts on V15), with no condition of
  its own.
- `finish` has no time limit after `run`'s summary; run nothing else of `deploy.sh` or `rollback.sh` between `run` and
  `finish` but what this checklist names.

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
M=<M>; cd ~/dev/finance-tracker && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with D3e's last subject (on `feature/family-budget`); `origin/main`
`2cfeec002342b7e57faaacf4fcf8169602fcaeaa` (D3c, deployed); `origin/feature/family-budget`
`bc49f65…` (D3d-doc) or M if D3e is pushed already; `346d325`, `bc49f65` and D3e's commits, `2cfeec0..M`, the last of
them M; `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`, another hash, or any line of `git status`: stop
and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted D3e
and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see a fast-forward of `main` from `2cfeec0` (`Updating 2cfeec0..` and M's 7 characters), the push of both
branches (`2cfeec0..` M's 7 characters on `main`, `bc49f65..` on `feature/family-budget`), and M in full with its parent
and D3e's last subject: exactly the commit D3e's report names. A dirty tree stops the chain before the merge, with no
message: run `git status` and tell the PM. If the merge says `Not possible to fast-forward`, or the hash is another,
stop. CI starts with the push, on M; don't start "CI on Ubuntu 26.04" now (step 9 says when, D-44).

CI on M, read only, from GitHub's public API, once the jobs have had time to finish (about fifteen minutes). First the
runs with their jobs; type M:

```bash
# On the laptop
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
```

You should see `2 runs`: `CI`, `push`, once on `main` and once on `feature/family-budget` (D-95), attempt 1, each
`completed success`, each with its five jobs `Backend`, `Frontend`, `Web image`, `Deploy scripts` and `Dependency
updates`, `completed success`. No "CI on Ubuntu 26.04" run (step 9 is later). Then the check runs, which `run`'s gate
(1.5) counts:

```bash
# On the laptop
M=<M>; curl -fsS -H 'Accept: application/vnd.github+json' "https://api.github.com/repos/sergeyzoloto/finance-tracker/commits/$M/check-runs?per_page=100" | python3 -c 'import json, sys; d = json.load(sys.stdin); print(d["total_count"]); [print(r["name"], r["status"], r["conclusion"]) for r in d["check_runs"]]'
```

You should see `10`, then the five names twice each, each `completed success`. The two Backend runs ran the test
classes in random order with their run numbers as seeds (D-99); a failure of either is a real fault: stop. A failure
only of the Frontend job may be re-run once (D-94); if the re-run passes the deploy goes on, if it fails again stop.
Anything else: stop; `run`'s gate would refuse anyway.

**2. On the server: the pre-flight, read only.** Send its whole output to the PM before going on.

```bash
# On the server (read only)
cd /opt/finance-tracker && {
date -u '+Now: %Y-%m-%dT%H:%M:%SZ, %s seconds since the epoch'
echo "Scheduled shutdown: $(cat /run/systemd/shutdown/scheduled 2>&1)"
echo "Reboot required: $(cat /var/run/reboot-required 2>&1)"
docker version -f 'Docker server {{.Server.Version}}, {{.Server.Os}}/{{.Server.Arch}}'; docker compose version
docker info -f 'Image store: {{json .DriverStatus}}'
git log -1 --format='Clone: %H %s'; git status --short; echo "previous file: $(cat /root/finance-tracker.previous)"
cat /var/lib/finance-deploy/last-good
cat /var/lib/finance-deploy/contents
tail -n 6 /var/lib/finance-deploy/history
ls -1 /var/lib/finance-deploy/runs | tail -n 5
docker inspect -f '{{.Name}} image {{.Image}} content {{with .ImageManifestDescriptor}}{{.Digest}}{{end}} started {{.State.StartedAt}}' finance-tracker-api finance-tracker-web
docker image ls -a --no-trunc --format '{{.ID}} {{.Repository}}:{{.Tag}}' | grep finance-tracker-
for i in finance-tracker-api:previous finance-tracker-api:latest finance-tracker-api:1d3b81138e95ea468d3ca8546dd04225719cb188 finance-tracker-web:previous finance-tracker-web:latest finance-tracker-web:1d3b81138e95ea468d3ca8546dd04225719cb188; do echo "$i content: $(docker image inspect --platform linux/amd64 -f '{{.Id}}' "$i" 2>&1)"; done
docker logs --since "$(docker inspect -f '{{.State.StartedAt}}' finance-tracker-api)" finance-tracker-api 2>&1 | grep -E 'Successfully applied|Schema "app" is up to date|Family ledgers \(D-25\)|Started FinanceTrackerApplication'
grep -c '^FAMILY_LEDGERS_ENABLED=true$' deploy/app/.env; stat -c '%a %U %n' deploy/app/.env deploy/app/.env.2*
}
```

You should see, as "Production now" left it after D3c's deploy, D3c-run and step 12 (2026-10-24):

- `Now:` outside 03:30 to 04:30 UTC (D-125), with the seconds since the epoch.
- `Scheduled shutdown: cat: /run/systemd/shutdown/scheduled: No such file or directory`: nothing is scheduled. A
  scheduled reboot isn't a stop by hand: `run` (`2cfeec0`'s) decides by D-131 itself in its step 1.1. Start step 4 only
  if the reboot is at least 2 hours after the moment you start it; otherwise `run` refuses, which changes nothing. Send
  the line to the PM either way.
- `Reboot required:` either `No such file or directory` or `*** System restart required ***`; the second is not a stop
  by itself (the line above says whether a reboot is scheduled).
- Docker server 29.8.2, linux/amd64 (or a later patch the PM knows of); Compose; `Image store:
  [["driver-type","io.containerd.snapshotter.v1"]]`.
- `Clone: 2cfeec002342b7e57faaacf4fcf8169602fcaeaa docs: D3c-accept2's run, step 11 and D3c's checklist ready for the
  deploy (D3c-accept2)`; `git status --short` printing **nothing**, so only `previous file:
  1d3b81138e95ea468d3ca8546dd04225719cb188` follows.
- `last-good`: `commit=2cfeec002342b7e57faaacf4fcf8169602fcaeaa`, `api_image=sha256:4ff9fc91…`,
  `web_image=sha256:50f1f557…`, `web_content=sha256:5ffac006…`, the api's content `sha256:f9152689…`, `source=deploy`,
  `finish=passed 2026-10-24T11:06:05Z`. `contents` holds the contents of the revisions it keeps, `2cfeec0`'s among them.
- The history ending with D3c's `good 2cfeec0…` lines (its refused rollback acceptance writes none). The newest run
  folders D3c's run (`2026-10-24T110036Z-2cfeec0`) and, last, its rollback acceptance
  (`2026-10-24T110625Z-rollback-1d3b811`, refused).
- The containers on api `sha256:4ff9fc91…` (content `sha256:f9152689…`) and web `sha256:50f1f557…` (content
  `sha256:5ffac006…`). If the host rebooted since, both show that reboot's time: not a stop by itself, but say so.
- `:previous` and `:1d3b811…` as D3c's 3.2 left them (`1d3b811`'s api `sha256:54044fea…`, web `sha256:3bf6839b…`);
  `:latest` the running images; the listing's other `finance-tracker-` tags those of the revisions D3c's 3.2 kept. No
  tag of `2cfeec0…` yet: this deploy's 3.2 creates it.
- The log lines of the api's start by D3c's run: `Successfully applied 1 migration to schema "app", now at version
  v15`, the D-25 line "on" and `Started FinanceTrackerApplication`; `1`; `600 root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify D3c
```

You should see `verify D3c at 2cfeec0 …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V15, the D-25 line "on", `D3c.expected`'s 12
lines, and the 24 numbers as step 12 left them: as step 12's figures' **after** list but `import_batches=8` (D-222):
`accounts=74`, `categories=95`, `counterparties=1410`, `entries=42124`, `family_accounts=2`, `family_import_cutoffs=2`,
`family_invites=1`, `family_journal=12370`, `family_ledgers=1`, `family_links=35607`, `family_members=2`,
`family_members_active=2`, `family_members_former=0`, `family_members_left=0`, `family_records=12358`,
`family_shares=23460`, `import_batches=8`, `imported_entries_deleted=0`, `imported_family_sides=8501`,
`outside_their_ledger=0`, `personal_ledgers=4`, `personal_members=4`, `settings=4`, `users=4`. Keep them: step 4 prints
them again, and step 7 compares with them. A participant writing in the app since explains a difference in his own
lines only: say so before going on.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> D3e
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot with its distance, at least 2 hours away; less,
  and it refuses here, D-131).
- 1.2: `HEAD: 2cfeec0 docs: D3c-accept2's run, step 11 and D3c's checklist ready for the deploy (D3c-accept2)`, the
  running images, `Last good deploy: 2cfeec0 … (deploy)`, its status `good`, both images "the recorded image", the
  read-only role's line.
- 1.3: the fetch; the commits from `2cfeec0` to M listed above, the last of them M; `Migrations added: none`; under
  `deploy/` the four files listed above.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (…)`. 1.6: the D3e files. 1.7: the 24 numbers of step 3.
- 1.8: a fresh dump, its restore test `PASS`, and the before-dump preserved in the run folder (D-43), with its SHA-256.
  **Note the dump's name**.
- 2: `Deploy <M's 7 characters> (<its subject>), stage D3e, over 2cfeec0.` and the commits line; type the 7 characters.
- 3.1: `git merge --ff-only <M>`: `Fast-forward` and the files. 3.2: the running images kept as
  `:2cfeec002342b7e57faaacf4fcf8169602fcaeaa` and `:previous`, and the oldest kept revision's tags removed. 3.3: api
  built (Maven: a few minutes), web built. 3.4: both recreated. 3.5: `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5
  as expected`.
- 4.1: Flyway's `Schema "app" is up to date. No migration necessary.`, `Latest row: 15 member import true; the highest
  migration in <M>: V15` and `Started: …` of this deploy's time. 4.2: the D-25 line "on". 4.3: `The same numbers`. 4.4:
  the 6 lines of `D3e.expected`. 4.5: `finance.conf: not installed (unchanged)`. 4.6: an after-dump and `PASS`
  (migration 15).
- 5: the summary, with `Numbers: the same before and after (…)` (keep it for step 7), then `Left for you: …
  deploy/deploy.sh finish`: here, the suite of step 5.

A FAILED line: stop, read it, and send it to the PM; it prints the rollback command, which isn't run. The way back is
the last block, and only for a failed deploy.

**5. On the laptop: the end-to-end suite against production** (D-51, D-56), not between 03:30 and 04:30 UTC, from a
clean checkout of M:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout main && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s'
```

You should see M in full. If nothing prints after the checkout, the tree is dirty: stop. If the commit is another, stop.

Then the suite, alone in its block. Read its banner (the target https://app.finance-nl.com, `e2e-a
(e2e-a@finance-nl.com)`, `e2e-b (e2e-b@finance-nl.com)`, `E2E_FAMILY: on`, M and "clean tree"), then type `E2E PROD`
after the question and press Enter.

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

Paste its summary into the chat, from `===== E2E summary =====` to `=======================`. You should see `Commit:`
M `(clean tree)`, `E2E_FAMILY: on`, `pages passed` (2 tests), `sign-in passed`, `smoke passed`, `family F7 passed`,
`family F8 passed`, `family F8d passed`, `import passed` (A's synthetic import, now with its file's 25 rows counted
before the check, the report's header, and Commit off after the files are committed), `member import passed`,
`new-family skipped` (D-163's spec, local only, with its reason), `time-zone passed` (2 tests), `cleanup passed`, both
accounts `sign-in checked (/api/me: …)` with their data deleted and signed out, `Password search over the artifacts: 0
hits` and `Result: PASSED` (a skipped spec doesn't fail it).

- A second run is allowed once, after fixing the cause, only if the first stopped before sending anything (D-58). After
  a failed sign-in or `ABORTED` there is no retry: do the checks of [OPS-2b's
  appendix](checklists-OPS-2b-to-D3b.md#appendix-ops-2bs-browser-checks-and-smoke-test-by-hand) by hand, and answer `finish` from them.
- If a spec or the cleanup failed (`Result: FAILED`): don't run `finish` until the PM has read the summary (D-59).
- Left to check by hand, each with its reason: **the participants' own imports with D3e's code** (the sync groups,
  APP_EDITED, the twins' merge), which are October's step 12 (D-224), rehearsed from production's dump; D3e rehearsed
  them from B3 ([D3e's rehearsal from B3](step-12-figures-2026-09-to-2026-11-13.md#d3es-rehearsal-from-b3-september-again)). **D-163's first sign-in**: as
  D3b-accept's checklist says.

**6. On the server: finish**, only after step 5, alone in its block; type `yes` or `no` to each question: `yes` to both
only if step 5's summary says `Result: PASSED` with 0 password hits (or, after a run that stopped before the specs, only
if the appendix's checks passed in full); otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify D3e, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify D3e
```

You should see `verify D3e at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V15, the D-25 line "on", `D3e.expected`'s 6 lines, and the 24 numbers of step 3, the
same. A real user writing meanwhile explains a difference in their own lines only; judge it before going on.

**8. Acceptance: `rollback.sh 2cfeec0` goes to its question**, changing nothing. Each block alone, in this order.

The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:2cfeec002342b7e57faaacf4fcf8169602fcaeaa finance-tracker-web:2cfeec002342b7e57faaacf4fcf8169602fcaeaa; cat /var/lib/finance-deploy/last-good; }
```

You should see `2cfeec002342b7e57faaacf4fcf8169602fcaeaa`; the api's and the web's previous images twice each
(`sha256:4ff9fc91…` and `sha256:50f1f557…`, or other IDs of the same content); and `last-good` with `commit=` M and
`finish=passed …`.

`rollback.sh 2cfeec0`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 2cfeec0
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: 2cfeec0 docs: D3c-accept2's run, step 11 and D3c's checklist ready for the deploy
(D3c-accept2), the commit HEAD's deploy replaced (…-<M's 7 characters>); its status, its newest line in the history:
good`; step 3 the images accepted; step 4 `Flyway's latest row: 15 member import true; the target's highest migration:
V15` and no condition line (the conditions are for targets below V7, V11, V13 and V14); then the question, and after
`no`: `REFUSED at "5. Confirmation": not confirmed` and "Nothing changed." Then the block "The rollback state, before"
again: the same lines.

**9. CI on Ubuntu 26.04 (D-44, D-124)**, last, only now, on M deployed and finished. On GitHub, Actions → "CI on Ubuntu
26.04" → "Run workflow" on `main`, **exactly once**, and wait for it to the end (about fifteen minutes). If `main` has
moved past M by then, run it under D-60: a temporary branch at exactly M, deleted afterwards. Then, read only, type M:

```bash
# On the laptop
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("workflows/ci-ubuntu-26.yml/runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], "id", r["id"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
```

You should see `1 runs`: `CI on Ubuntu 26.04`, its number and id, `workflow_dispatch main attempt 1 completed success`,
and Backend, Frontend, Web image and Deploy scripts each `completed success`. Two runs mean a second dispatch, which
cancels the first (D-124): send both to the PM. Send the output to the PM.

**10. Last, only for a failed deploy where the site is down: the rollback**, alone in its block, at any hour; type
`ROLLBACK 2cfeec0` at its question. It goes to `2cfeec0`, D3c's code and deploy scripts on V15, with no condition of its
own. A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 2cfeec0
```

## D3c's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after D3c-accept2, the last commit D3c-accept2's report names
in full. M holds
this checklist, so the checklist can't name M's hash itself: the report does, and every block below that takes it says
`<M>`; type M's full hash (40 characters) there before pasting the block. Pasted as it is, bash reads `<M>` as a
redirection from a file `M` that doesn't exist, and runs nothing. **Stage:** `D3c` (`deploy/checks/D3c.sql` and
`D3c.expected`, 12 lines: V15's tables, their keys and trigger, and D3b's invariants). D3c is the partner's claim from a
past join date and each member's own import (D-174 to D-191): the claim's lookup counts the records it attaches (D-183)
and makes the records of the place's file the claimer's (D-176); once the place has an account the owner's import takes
no partner's file (D-175); a member who took a place imports his own files (D-177 to D-181, D-188); with D3b-doc's two
documentation commits and the stages after D3c on the same branch: D3c-fix (a same-account row that moves nothing is
skipped, D-192; the owner's D-73 row refused after a claim, D-196), D3c-fix2 (several of his rows against one
settlement, D-198; Excel's balance as read, D-199; D-184's query, `deploy/checks/D184.sql`), D3c-accept (D-200, D-201,
step 11.2a) and D3c-accept2 (a tied date's settlements matched as a whole, D-202; step 11's numbers). **Migration:** `V15__member_import.sql`, additive (D-22): the tables `family_import_cutoff` and
`imported_family_side`, both empty after the deploy. **It claims and imports nothing**: the production claim and the
partner's import are D3c-run, step 11, a task of its own after this deploy is accepted. **The switch:** on
(`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z) before, during and after this deploy. **The suite:** run from a
clean checkout of M itself, with `E2E_FAMILY=on`; it replaces the browser checks and the smoke test (D-51, D-56); its specs
are D3b-accept's and the new `member import` (A and B: a place with imported rows, an invite from a past date, B's claim
and B's own import; it ends with Delete all my data for A, which keeps the budget, and then for B, which takes it, so it
leaves nothing behind). **The rollback target:** `1d3b811` (D3b-accept-fix's code on V14), with no condition of its own:
V15 is additive, and `1d3b811`'s code ignores both tables; it refuses the owner's import while the partner's place has an
account, and reads everything else D3c writes (a record's author, a member's payment and settlement sides, a settlement
side on FX_EXCHANGE alone) as its own code writes it, so it misreads no row V15 allows; V14's condition (D-148) applies
only to a target below V14. **The time (D-125):** no step of this checklist between 03:30 and 04:30 UTC, when the host may
reboot by itself; the last block (a rollback for a site that is down) is the exception. This checklist is for this
deploy only.

Rules for every block (CLAUDE.md, "Deploy checklists"): paste one block at a time, and the next only once the shell
prompt (`root@auth-1:…#` on the server, yours on the laptop) has returned. A server block starts with
`cd /opt/finance-tracker &&`, or is wrapped in `cd /opt/finance-tracker && {` … `}`, so that pasted on the laptop it
does nothing. A command that asks a question (`deploy.sh run`, `finish`, `rollback.sh`, and on the laptop
`npm run e2e:prod`) is alone in its block; type its answer on the keyboard, after the question, never paste it. Every
laptop git command that can page runs as `git --no-pager`, and a dirty tree stops a chain (`test -z "$(git status
--porcelain)"`), D-127.

What runs and why:

- `run` is the clone's script, `1d3b811`'s (bash reads it, with `common.sh`, before the merge), which applies D-126 and
  D-131 by itself: its step 1.1 prints `Scheduled shutdown: none (…)`, or a reboot with how far away it is and goes on,
  and refuses a scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-128), before CI,
  any backup and any image. Step 2 still prints the file (D-127). Step 1.3 requires M to be `origin/main` after `git
  fetch` and a fast-forward of `HEAD` (`1d3b811`), lists the commits from `1d3b811` to M (D3b-doc's two, then D3c's,
  D3c-fix's, D3c-fix2's, D3c-accept's and D3c-accept2's, the last of them M), `Migrations added: V15__member_import.sql`,
  and under `deploy/` five files: `RUNBOOK.md`, `checks/D184.sql`, `checks/D3c.expected`, `checks/D3c.sql` and
  `checks/numbers.sql`. `checks/D184.sql` is read by nobody's script: step 11.3 types its query. `finance.caddy`, the postgres service and
  `pg-backup/finance.conf` don't change.
- Both images' build contexts change (`backend/`, `frontend/`): both are rebuilt with new content and recreated, and
  signed-in browser sessions end. The api applies V15 at its start (`Successfully applied 1 migration to schema "app",
  now at version v15`) and starts.
- 1.7 and 4.3 count the numbers with `numbers.sql` as `1d3b811` has it (22 numbers), the same before and after. M's
  `numbers.sql` adds `family_import_cutoffs` and `imported_family_sides` (24 numbers), which take effect from the next
  deploy and from `verify` after this one (steps 7 and 8: both 0).
- 3.2 keeps the running images (`1d3b811`'s api `sha256:54044fea…`, web `sha256:3bf6839b…`) as
  `:1d3b81138e95ea468d3ca8546dd04225719cb188` and `:previous`, `/root/finance-tracker.previous` then names `1d3b811`,
  and it removes the tags of the oldest revision it keeps, as "Deploying with deploy.sh" says.
- 4.4 compares `D3c.sql`'s output with `D3c.expected`, which D3c tried on a throwaway database at V15. A difference in any
  line is a fault: stop and send the diff to the PM.
- **The rollback target after this deploy is `1d3b811`** (D3b-accept-fix's code and deploy scripts on V14), with no
  condition of its own. Going back to it after D3c-run leaves the partner's claim and his sides as they are; only 11.2's
  dump takes them back (step 11).
- `finish` has no time limit after `run`'s summary; run nothing else of `deploy.sh` or `rollback.sh` between `run` and
  `finish` but what this checklist names.

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
M=<M>; cd ~/dev/finance-tracker && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with D3c-accept2's last subject (on `feature/family-budget`); `origin/main` and
`origin/feature/family-budget` both `1d3b81138e95ea468d3ca8546dd04225719cb188` (D3b-accept-fix, deployed); D3b-doc's two
commits, then D3c's, D3c-fix's, D3c-fix2's, D3c-accept's and D3c-accept2's, `1d3b811..M`, the last of them M; `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`, another
hash, or any line of `git status`: stop and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted D3c
and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see a fast-forward of `main` from `1d3b811` (`Updating 1d3b811..` and M's 7 characters), the push of both
branches (`1d3b811..` M's 7 characters on each), and M in full with its parent and D3c-accept2's last subject: exactly the
commit D3c-accept2's report names. A dirty tree stops the chain before the merge, with no message: run `git status` and tell the PM. If
the merge says `Not possible to fast-forward`, or the hash is another, stop. CI starts with the push, on M; don't start
"CI on Ubuntu 26.04" now (step 9 says when, D-44).

CI on M, read only, from GitHub's public API, once the jobs have had time to finish (about fifteen minutes). First the
runs with their jobs; type M:

```bash
# On the laptop
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
```

You should see `2 runs`: `CI`, `push`, once on `main` and once on `feature/family-budget` (D-95), attempt 1, each
`completed success`, each with its five jobs `Backend`, `Frontend`, `Web image`, `Deploy scripts` and `Dependency
updates`, `completed success`. No "CI on Ubuntu 26.04" run (step 9 is later). Then the check runs, which `run`'s gate
(1.5) counts:

```bash
# On the laptop
M=<M>; curl -fsS -H 'Accept: application/vnd.github+json' "https://api.github.com/repos/sergeyzoloto/finance-tracker/commits/$M/check-runs?per_page=100" | python3 -c 'import json, sys; d = json.load(sys.stdin); print(d["total_count"]); [print(r["name"], r["status"], r["conclusion"]) for r in d["check_runs"]]'
```

You should see `10`, then the five names twice each, each `completed success`. The two Backend runs ran the test
classes in random order with their run numbers as seeds (D-99); a failure of either is a real fault: stop. A failure
only of the Frontend job may be re-run once (D-94); if the re-run passes the deploy goes on, if it fails again stop.
Anything else: stop; `run`'s gate would refuse anyway.

**2. On the server: the pre-flight, read only.** Send its whole output to the PM before going on.

```bash
# On the server (read only)
cd /opt/finance-tracker && {
date -u '+Now: %Y-%m-%dT%H:%M:%SZ, %s seconds since the epoch'
echo "Scheduled shutdown: $(cat /run/systemd/shutdown/scheduled 2>&1)"
echo "Reboot required: $(cat /var/run/reboot-required 2>&1)"
docker version -f 'Docker server {{.Server.Version}}, {{.Server.Os}}/{{.Server.Arch}}'; docker compose version
docker info -f 'Image store: {{json .DriverStatus}}'
git log -1 --format='Clone: %H %s'; git status --short; echo "previous file: $(cat /root/finance-tracker.previous)"
cat /var/lib/finance-deploy/last-good
cat /var/lib/finance-deploy/contents
tail -n 6 /var/lib/finance-deploy/history
ls -1 /var/lib/finance-deploy/runs | tail -n 5
docker inspect -f '{{.Name}} image {{.Image}} content {{with .ImageManifestDescriptor}}{{.Digest}}{{end}} started {{.State.StartedAt}}' finance-tracker-api finance-tracker-web
docker image ls -a --no-trunc --format '{{.ID}} {{.Repository}}:{{.Tag}}' | grep finance-tracker-
for i in finance-tracker-api:previous finance-tracker-api:latest finance-tracker-api:694fa3fbc9e265b38e3d74d2b89a46fd0487916f finance-tracker-web:previous finance-tracker-web:latest finance-tracker-web:694fa3fbc9e265b38e3d74d2b89a46fd0487916f; do echo "$i content: $(docker image inspect --platform linux/amd64 -f '{{.Id}}' "$i" 2>&1)"; done
docker logs --since "$(docker inspect -f '{{.State.StartedAt}}' finance-tracker-api)" finance-tracker-api 2>&1 | grep -E 'Successfully applied|Schema "app" is up to date|Family ledgers \(D-25\)|Started FinanceTrackerApplication'
grep -c '^FAMILY_LEDGERS_ENABLED=true$' deploy/app/.env; stat -c '%a %U %n' deploy/app/.env deploy/app/.env.2*
}
```

You should see, as "Production now" left it after D3b-accept's deploy and D3b-run (2026-10-13):

- `Now:` outside 03:30 to 04:30 UTC (D-125), with the seconds since the epoch.
- `Scheduled shutdown: cat: /run/systemd/shutdown/scheduled: No such file or directory`: nothing is scheduled. A
  scheduled reboot isn't a stop by hand: `run` (`1d3b811`'s) decides by D-131 itself in its step 1.1. Start step 4 only
  if the reboot is at least 2 hours after the moment you start it; otherwise `run` refuses, which changes nothing. Send
  the line to the PM either way.
- `Reboot required:` either `No such file or directory` or `*** System restart required ***`; the second is not a stop
  by itself (the line above says whether a reboot is scheduled).
- Docker server 29.8.2, linux/amd64 (or a later patch the PM knows of); Compose; `Image store:
  [["driver-type","io.containerd.snapshotter.v1"]]`.
- `Clone: 1d3b81138e95ea468d3ca8546dd04225719cb188 docs: D3b-accept-fix's change log entry (D3b-accept-fix)`;
  `git status --short` printing **nothing**, so only `previous file: 694fa3fbc9e265b38e3d74d2b89a46fd0487916f` follows.
- `last-good`: `commit=1d3b81138e95ea468d3ca8546dd04225719cb188`, `api_image=sha256:54044fea…`,
  `web_image=sha256:3bf6839b…`, `web_content=sha256:37226932…`, the api's content `sha256:edfdcd1b…`, `source=deploy`,
  `finish=passed 2026-10-13T20:33:36Z`. `contents` holds the contents of the revisions it keeps, `1d3b811`'s among them.
- The history ending with D3b-accept's `good 1d3b811…` lines (its refused rollback acceptance writes none). The newest
  run folders D3b-accept's run and, last, its rollback acceptance (`…-rollback-694fa3f`, refused).
- The containers on api `sha256:54044fea…` (content `sha256:edfdcd1b…`) and web `sha256:3bf6839b…` (content
  `sha256:37226932…`). If the host rebooted since, both show that reboot's time: not a stop by itself, but say so.
- `:previous` and `:694fa3f…` as D3b-accept's 3.2 left them (`694fa3f`'s api `sha256:fefdcb0b…`, web
  `sha256:1d8f482f…`); `:latest` the running images; the listing's other `finance-tracker-` tags those of the revisions
  D3b-accept's 3.2 kept. No tag of `1d3b811…` yet: this deploy's 3.2 creates it.
- The log lines of the api's start by D3b-accept's run: `Schema "app" is up to date` (D3b-accept had no migration), the
  D-25 line "on" and `Started FinanceTrackerApplication`; `1`; `600 root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify D3b
```

You should see `verify D3b at 1d3b811 …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V14, the D-25 line "on", `D3b.expected`'s 29
lines, and the 22 numbers, with the import's rows since D3b-run (`entries`, `family_records` and the rest as the owner's
writes left them, never zeros). Keep the numbers: step 4 prints them again, and step 7 compares with them. Real users may
have made rows since: that is not a difference.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> D3c
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot with its distance, at least 2 hours away; less,
  and it refuses here, D-131).
- 1.2: `HEAD: 1d3b811 docs: D3b-accept-fix's change log entry (D3b-accept-fix)`, the running images, `Last good deploy:
  1d3b811 … (deploy)`, its status `good`, both images "the recorded image", the read-only role's line.
- 1.3: the fetch; the commits from `1d3b811` to M listed above, the last of them M; `Migrations added:
  V15__member_import.sql`; under `deploy/` the five files listed above.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (…)`. 1.6: the D3c files. 1.7: the 22 numbers of step 3.
- 1.8: a fresh dump, its restore test `PASS`, and the before-dump preserved in the run folder (D-43), with its SHA-256.
  **Note the dump's name**: it is the way back below V15.
- 2: `Deploy <M's 7 characters> (<its subject>), stage D3c, over 1d3b811.` and the commits line; type the 7 characters.
- 3.1: `git merge --ff-only <M>`: `Fast-forward` and the files. 3.2: the running images kept as
  `:1d3b81138e95ea468d3ca8546dd04225719cb188` and `:previous`, and the oldest kept revision's tags removed. 3.3: api
  built (Maven: a few minutes), web built. 3.4: both recreated. 3.5: `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5
  as expected`.
- 4.1: Flyway's `Successfully applied 1 migration to schema "app", now at version v15`, `Latest row: 15 member import
  true; the highest migration in <M>: V15` and `Started: …` of this deploy's time. 4.2: the D-25 line "on". 4.3: `The
  same numbers`. 4.4: the 12 lines of `D3c.expected`. 4.5: `finance.conf: not installed (unchanged)`. 4.6: an after-dump
  and `PASS` (migration 15).
- 5: the summary, with `Numbers: the same before and after (…)` (keep it for step 7), then `Left for you: …
  deploy/deploy.sh finish`: here, the suite of step 5.

A FAILED line: stop, read it, and send it to the PM; it prints the rollback command, which isn't run. The way back is
the last block, and only for a failed deploy.

**5. On the laptop: the end-to-end suite against production** (D-51, D-56), not between 03:30 and 04:30 UTC, from a
clean checkout of M:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout main && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s'
```

You should see M in full. If nothing prints after the checkout, the tree is dirty: stop. If the commit is another, stop.

Then the suite, alone in its block. Read its banner (the target https://app.finance-nl.com, `e2e-a
(e2e-a@finance-nl.com)`, `e2e-b (e2e-b@finance-nl.com)`, `E2E_FAMILY: on`, M and "clean tree"), then type `E2E PROD`
after the question and press Enter.

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

Paste its summary into the chat, from `===== E2E summary =====` to `=======================`. You should see `Commit:`
M `(clean tree)`, `E2E_FAMILY: on`, `pages passed` (2 tests), `sign-in passed`, `smoke passed`, `family F7 passed`,
`family F8 passed`, `family F8d passed`, `import passed`, `member import passed` (A's synthetic import with Sam's rows,
B's claim of Sam's place from 1 February 2024 and B's own import; A's Delete all my data keeps the budget, B's takes it),
`new-family skipped` (D-163's spec, local only, with its reason), `time-zone passed` (2 tests), `cleanup passed`, both
accounts `sign-in checked (/api/me: …)` with their data deleted and signed out, `Password search over the artifacts: 0
hits` and `Result: PASSED` (a skipped spec doesn't fail it).

- A second run is allowed once, after fixing the cause, only if the first stopped before sending anything (D-58). After
  a failed sign-in or `ABORTED` there is no retry: do the checks of [OPS-2b's
  appendix](checklists-OPS-2b-to-D3b.md#appendix-ops-2bs-browser-checks-and-smoke-test-by-hand) by hand, and answer `finish` from them.
- If a spec or the cleanup failed (`Result: FAILED`): don't run `finish` until the PM has read the summary (D-59).
- Left to check by hand, each with its reason: **the partner's real claim and import**, which are D3c-run's (step 11),
  never this deploy's: production gets no real claim from D3c; the local run on the real exports (D-189, D-191) is
  step 11.1, passed by D3c-accept2. **D-163's first sign-in**: as D3b-accept's checklist says.

**6. On the server: finish**, only after step 5, alone in its block; type `yes` or `no` to each question: `yes` to both
only if step 5's summary says `Result: PASSED` with 0 password hits (or, after a run that stopped before the specs, only
if the appendix's checks passed in full); otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify D3c, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify D3c
```

You should see `verify D3c at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V15, the D-25 line "on", `D3c.expected`'s 12 lines, and 24 numbers: the 22 of step 3,
the same, and `family_import_cutoffs=0` and `imported_family_sides=0` (M's `numbers.sql`). A real user writing meanwhile
explains a difference in their own lines only; judge it before going on.

**8. Acceptance: `rollback.sh 1d3b811` goes to its question**, changing nothing. Each block alone, in this order.

The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:1d3b81138e95ea468d3ca8546dd04225719cb188 finance-tracker-web:1d3b81138e95ea468d3ca8546dd04225719cb188; cat /var/lib/finance-deploy/last-good; }
```

You should see `1d3b81138e95ea468d3ca8546dd04225719cb188`; the api's and the web's previous images twice each
(`sha256:54044fea…` and `sha256:3bf6839b…`, or other IDs of the same content); and `last-good` with `commit=` M and
`finish=passed …`.

`rollback.sh 1d3b811`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 1d3b811
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: 1d3b811 docs: D3b-accept-fix's change log entry (D3b-accept-fix), the commit HEAD's deploy
replaced (…-<M's 7 characters>); its status, its newest line in the history: good`; step 3 the images accepted; step 4
`Flyway's latest row: 15 member import true; the target's highest migration: V14` and no condition line (the target is
at V14: the conditions are for targets below V7, V11, V13 and V14); then the question, and after `no`: `REFUSED at "5.
Confirmation": not confirmed` and "Nothing changed." Then the block "The rollback state, before" again: the same lines.

**9. CI on Ubuntu 26.04 (D-44, D-124)**, last, only now, on M deployed and finished. On GitHub, Actions → "CI on Ubuntu
26.04" → "Run workflow" on `main`, **exactly once**, and wait for it to the end (about fifteen minutes). If `main` has
moved past M by then, run it under D-60: a temporary branch at exactly M, deleted afterwards. Then, read only, type M:

```bash
# On the laptop
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("workflows/ci-ubuntu-26.yml/runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], "id", r["id"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
```

You should see `1 runs`: `CI on Ubuntu 26.04`, its number and id, `workflow_dispatch main attempt 1 completed success`,
and Backend, Frontend, Web image and Deploy scripts each `completed success`. Two runs mean a second dispatch, which
cancels the first (D-124): send both to the PM. Send the output to the PM.

**10. Last, only for a failed deploy where the site is down: the rollback**, alone in its block, at any hour; type
`ROLLBACK 1d3b811` at its question. It goes to `1d3b811`, D3b-accept-fix's code and deploy scripts on V14, which run on
V15 as they are, with no condition of its own. A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 1d3b811
```

## D3b-accept's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after D3b-accept-fix, the last commit D3b-accept-fix's report
names in full. M holds this checklist, so the checklist can't name M's hash itself: the report does, and every block below that
takes it says `<M>`; type M's full hash (40 characters) there before pasting the block. Pasted as it is, bash reads `<M>`
as a redirection from a file `M` that doesn't exist, and runs nothing. **Stage:** `D3b`, the checks of
`deploy/checks/D3b.sql` and `D3b.expected` (29 lines), unchanged: D3b-accept adds **no migration** and no table, so it
has no check files of its own and `run` and `verify` name D3b's. D3b-accept is "Import up to" (D-165: the import page's
date and `--up-to`, rows after it neither imported nor missing, the reconciliation up to it), the daily files' precision
guard (D-168), D-163's end-to-end spec and `.github/actionlint.yaml` (D-164), and with D3b-accept-fix the owner's
hand-rounded halves explained in the reconciliation (D-169, `OWNER_HALF`) and a typed member's name added by "Create
family budget" (D-170). **It imports nothing**: the production import
is D3b-run, step 10, a task of its own after this deploy is accepted. **The switch:** on (`FAMILY_LEDGERS_ENABLED=true`
since 2026-10-03T09:25:40Z) before, during and after this deploy. **The suite:** run from a clean checkout of M itself,
with `E2E_FAMILY=on`; it replaces the browser checks and the smoke test (D-51, D-56); its specs are D3b's, `import` now in
two steps (up to 2024-02-29, then the rest, D-165), and the new `new-family` (D-163), which runs locally only and is
`skipped` in production with its reason (a second sign-in needs the password, which only the local accounts have in the
code, D-52); locally it also types a second member without pressing Add member (D-170). **The rollback target:** `694fa3f` (D3b's code on the same V14 schema), with no condition of its own: no
migration, so `rollback.sh` needs no new condition, and V14's (D-148) applies only to a target below V14. **The time
(D-125):** no step of this checklist between 03:30 and 04:30 UTC, when the host may reboot by itself; the last block (a
rollback for a site that is down) is the exception. This checklist is for this deploy only.

Rules for every block (CLAUDE.md, "Deploy checklists"): paste one block at a time, and the next only once the shell
prompt (`root@auth-1:…#` on the server, yours on the laptop) has returned. A server block starts with
`cd /opt/finance-tracker &&`, or is wrapped in `cd /opt/finance-tracker && {` … `}`, so that pasted on the laptop it
does nothing. A command that asks a question (`deploy.sh run`, `finish`, `rollback.sh`, and on the laptop
`npm run e2e:prod`) is alone in its block; type its answer on the keyboard, after the question, never paste it. Every
laptop git command that can page runs as `git --no-pager`, and a dirty tree stops a chain (`test -z "$(git status
--porcelain)"`), D-127.

What runs and why:

- `run` is the clone's script, `694fa3f`'s (bash reads it, with `common.sh`, before the merge), which applies D-126 and
  D-131 by itself: its step 1.1 prints `Scheduled shutdown: none (…)`, or a reboot with how far away it is and goes on,
  and refuses a scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-128), before CI,
  any backup and any image. Step 2 still prints the file (D-127). Step 1.3 requires M to be `origin/main` after `git
  fetch` and a fast-forward of `HEAD` (`694fa3f`), lists the commits from `694fa3f` to M (D3b-accept's and
  D3b-accept-fix's, the last of them M), `Migrations added: none`, and under `deploy/` one file: `RUNBOOK.md`. `finance.caddy`, the postgres service
  and `pg-backup/finance.conf` don't change.
- Both images' build contexts change (`backend/`, `frontend/`): both are rebuilt with new content and recreated, and
  signed-in browser sessions end. The api starts on V14, `Schema "app" is up to date`, and starts.
- 1.7 and 4.3 count the numbers with `numbers.sql` as `694fa3f` has it (22 numbers, `imported_entries_deleted` the last
  added), the same before and after; M doesn't change `numbers.sql`.
- 3.2 keeps the running images (`694fa3f`'s api `sha256:fefdcb0b…`, web `sha256:1d8f482f…`) as
  `:694fa3fbc9e265b38e3d74d2b89a46fd0487916f` and `:previous`, `/root/finance-tracker.previous` then names `694fa3f`,
  and it removes the tags of the oldest revision it keeps, as "Deploying with deploy.sh" says.
- 4.4 compares `D3b.sql`'s output with `D3b.expected`, as D3b's deploy and `verify D3b` did: nothing of the schema
  changed. A difference in any line is a fault: stop and send the diff to the PM.
- **The rollback target after this deploy is `694fa3f`** (D3b's code and deploy scripts on the same V14 schema), with no
  condition of its own. Until D3b-run no settlement side on an account that requires a counterparty or on FX_EXCHANGE
  exists; after it, `rollback.sh` refuses to go below V14 (step 10's note), which a rollback to `694fa3f` isn't.
- `finish` has no time limit after `run`'s summary; run nothing else of `deploy.sh` or `rollback.sh` between `run` and
  `finish` but what this checklist names.

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
M=<M>; cd ~/dev/finance-tracker && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with D3b-accept-fix's last subject (on `feature/family-budget`); `origin/main` and
`origin/feature/family-budget` both `694fa3fbc9e265b38e3d74d2b89a46fd0487916f` (D3b, deployed); D3b-accept's and
D3b-accept-fix's commits, `694fa3f..M`, the last of them M; `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`, another hash, or any
line of `git status`: stop and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted
D3b-accept-fix and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see a fast-forward of `main` from `694fa3f` (`Updating 694fa3f..` and M's 7 characters), the push of both
branches (`694fa3f..` M's 7 characters on each), and M in full with its parent and D3b-accept-fix's last subject:
exactly the commit D3b-accept-fix's report names. A dirty tree stops the chain before the merge, with no message: run `git status` and tell the
PM. If the merge says `Not possible to fast-forward`, or the hash is another, stop. CI starts with the push, on M; don't
start "CI on Ubuntu 26.04" now (step 9 says when, D-44).

CI on M, read only, from GitHub's public API, once the jobs have had time to finish (about fifteen minutes). First the
runs with their jobs; type M:

```bash
# On the laptop
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
```

You should see `2 runs`: `CI`, `push`, once on `main` and once on `feature/family-budget` (D-95), attempt 1, each
`completed success`, each with its five jobs `Backend`, `Frontend`, `Web image`, `Deploy scripts` and `Dependency
updates`, `completed success`. No "CI on Ubuntu 26.04" run (step 9 is later). Then the check runs, which `run`'s gate (1.5) counts:

```bash
# On the laptop
M=<M>; curl -fsS -H 'Accept: application/vnd.github+json' "https://api.github.com/repos/sergeyzoloto/finance-tracker/commits/$M/check-runs?per_page=100" | python3 -c 'import json, sys; d = json.load(sys.stdin); print(d["total_count"]); [print(r["name"], r["status"], r["conclusion"]) for r in d["check_runs"]]'
```

You should see `10`, then the five names twice each, each `completed success`. The two Backend runs ran the test
classes in random order with their run numbers as seeds (D-99); a failure of either is a real fault: stop. A failure
only of the Frontend job may be re-run once (D-94); if the re-run passes the deploy goes on, if it fails again stop.
Anything else: stop; `run`'s gate would refuse anyway.

**2. On the server: the pre-flight, read only.** Send its whole output to the PM before going on.

```bash
# On the server (read only)
cd /opt/finance-tracker && {
date -u '+Now: %Y-%m-%dT%H:%M:%SZ, %s seconds since the epoch'
echo "Scheduled shutdown: $(cat /run/systemd/shutdown/scheduled 2>&1)"
echo "Reboot required: $(cat /var/run/reboot-required 2>&1)"
docker version -f 'Docker server {{.Server.Version}}, {{.Server.Os}}/{{.Server.Arch}}'; docker compose version
docker info -f 'Image store: {{json .DriverStatus}}'
git log -1 --format='Clone: %H %s'; git status --short; echo "previous file: $(cat /root/finance-tracker.previous)"
cat /var/lib/finance-deploy/last-good
cat /var/lib/finance-deploy/contents
tail -n 6 /var/lib/finance-deploy/history
ls -1 /var/lib/finance-deploy/runs | tail -n 5
docker inspect -f '{{.Name}} image {{.Image}} content {{with .ImageManifestDescriptor}}{{.Digest}}{{end}} started {{.State.StartedAt}}' finance-tracker-api finance-tracker-web
docker image ls -a --no-trunc --format '{{.ID}} {{.Repository}}:{{.Tag}}' | grep finance-tracker-
for i in finance-tracker-api:previous finance-tracker-api:latest finance-tracker-api:fe35e26ad194243af798ce5c313b5d45f53ac6bb finance-tracker-web:previous finance-tracker-web:latest finance-tracker-web:fe35e26ad194243af798ce5c313b5d45f53ac6bb; do echo "$i content: $(docker image inspect --platform linux/amd64 -f '{{.Id}}' "$i" 2>&1)"; done
docker logs --since "$(docker inspect -f '{{.State.StartedAt}}' finance-tracker-api)" finance-tracker-api 2>&1 | grep -E 'Successfully applied|Schema "app" is up to date|Family ledgers \(D-25\)|Started FinanceTrackerApplication'
grep -c '^FAMILY_LEDGERS_ENABLED=true$' deploy/app/.env; stat -c '%a %U %n' deploy/app/.env deploy/app/.env.2*
}
```

You should see, as "Production now" left it after D3b (2026-10-12):

- `Now:` outside 03:30 to 04:30 UTC (D-125), with the seconds since the epoch.
- `Scheduled shutdown: cat: /run/systemd/shutdown/scheduled: No such file or directory`: nothing is scheduled. A
  scheduled reboot isn't a stop by hand: `run` (`694fa3f`'s) decides by D-131 itself in its step 1.1. Start step 4 only
  if the reboot is at least 2 hours after the moment you start it; otherwise `run` refuses, which changes nothing. Send
  the line to the PM either way.
- `Reboot required:` either `No such file or directory` or `*** System restart required ***`; the second is not a stop
  by itself (the line above says whether a reboot is scheduled).
- Docker server 29.8.2, linux/amd64 (or a later patch the PM knows of); Compose; `Image store:
  [["driver-type","io.containerd.snapshotter.v1"]]`.
- `Clone: 694fa3fbc9e265b38e3d74d2b89a46fd0487916f docs: D3b's change log entry (D3b)`, or a later commit of `main` if
  only documentation was pulled since; `git status --short` printing **nothing**, so only `previous file:
  fe35e26ad194243af798ce5c313b5d45f53ac6bb` follows.
- `last-good`: `commit=694fa3fbc9e265b38e3d74d2b89a46fd0487916f`, `api_image=sha256:fefdcb0b…`,
  `web_image=sha256:1d8f482f…`, `web_content=sha256:a8d87b75…`, the api's content `sha256:fce027a1…`, `source=deploy`,
  `finish=passed 2026-10-12T19:30:05Z`. `contents` holds the contents of the revisions it keeps, `694fa3f`'s among them.
- The history ending with D3b's `good 694fa3f…` lines (a refused rollback writes none). The newest run folders D3b's run
  `2026-10-12T192425Z-694fa3f` and, last, its rollback acceptance (`…-rollback-fe35e26`, refused).
- The containers on api `sha256:fefdcb0b…` (content `sha256:fce027a1…`) and web `sha256:1d8f482f…` (content
  `sha256:a8d87b75…`). If the host rebooted since, both show that reboot's time: not a stop by itself, but say so.
- `:previous` and `:fe35e26…` as D3b's 3.2 left them (`fe35e26`'s api `sha256:08213ef9…`, web `sha256:0c666829ecd4…`);
  `:latest` the running images; the listing's other `finance-tracker-` tags those of the revisions D3b's 3.2 kept. No tag
  of `694fa3f…` yet: this deploy's 3.2 creates it.
- The log lines of the api's start by D3b's run: `Successfully applied 1 migration to schema "app", now at version
  v14`, the D-25 line "on" and `Started FinanceTrackerApplication`; `1`; `600 root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify D3b
```

You should see `verify D3b at 694fa3f …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V14, the D-25 line "on", `D3b.expected`'s 29
lines, and the 22 numbers (`imported_entries_deleted=0` among them). Keep the numbers: step 4 prints them again, and step 7 compares with them. Real users may have
made rows since: that is not a difference.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> D3b
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot with its distance, at least 2 hours away; less,
  and it refuses here, D-131).
- 1.2: `HEAD: 694fa3f docs: D3b's change log entry (D3b)`, the running images, `Last good deploy: 694fa3f … (deploy)`,
  its status `good`, both images "the recorded image", the read-only role's line.
- 1.3: the fetch; D3b-accept's and D3b-accept-fix's commits from `694fa3f` to M, the last of them M; `Migrations added: none`; under
  `deploy/` the one file listed above.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (…)`. 1.6: the D3b files. 1.7: the 22 numbers of step 3.
- 1.8: a fresh dump, its restore test `PASS`, and the before-dump preserved in the run folder (D-43), with its SHA-256.
- 2: `Deploy <M's 7 characters> (<its subject>), stage D3b, over 694fa3f.` and the commits line; type the 7 characters.
- 3.1: `git merge --ff-only <M>`: `Fast-forward` and the files. 3.2: the running images kept as
  `:694fa3fbc9e265b38e3d74d2b89a46fd0487916f` and `:previous`, and the oldest kept revision's tags removed. 3.3: api
  built (Maven: a few minutes), web built. 3.4: both recreated. 3.5: `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5
  as expected`.
- 4.1: Flyway's `Schema "app" is up to date. No migration necessary.`, `Latest row: 14 import sync of personal entries
  true; the highest migration in <M>: V14` and `Started: …` of this deploy's time. 4.2: the D-25 line "on". 4.3: `The
  same numbers`. 4.4: the 29 lines of `D3b.expected`. 4.5: `finance.conf: not installed (unchanged)`. 4.6: an
  after-dump and `PASS` (migration 14).
- 5: the summary, with `Numbers: the same before and after (…)` (keep it for step 7), then `Left for you: …
  deploy/deploy.sh finish`: here, the suite of step 5.

A FAILED line: stop, read it, and send it to the PM; it prints the rollback command, which isn't run. The way back is
the last block, and only for a failed deploy.

**5. On the laptop: the end-to-end suite against production** (D-51, D-56), not between 03:30 and 04:30 UTC, from a
clean checkout of M:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout main && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s'
```

You should see M in full. If nothing prints after the checkout, the tree is dirty: stop. If the commit is another, stop.

Then the suite, alone in its block. Read its banner (the target https://app.finance-nl.com, `e2e-a
(e2e-a@finance-nl.com)`, `e2e-b (e2e-b@finance-nl.com)`, `E2E_FAMILY: on`, M and "clean tree"), then type `E2E PROD`
after the question and press Enter.

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

Paste its summary into the chat, from `===== E2E summary =====` to `=======================`. You should see `Commit:`
M `(clean tree)`, `E2E_FAMILY: on`, `pages passed` (2 tests), `sign-in passed`, `smoke passed`, `family F7 passed`,
`family F8 passed`, `family F8d passed`, `import passed` (A's synthetic import into a budget of its own, now up to
2024-02-29 first and then the rest, D-165; its own Delete all my data removes it), `new-family skipped` (D-163's spec,
local only, with its reason), `time-zone passed` (2 tests), `cleanup passed`, both accounts `sign-in checked (/api/me:
…)` with their data deleted and signed out, `Password search over the artifacts: 0 hits` and `Result: PASSED` (a
skipped spec doesn't fail it).

- A second run is allowed once, after fixing the cause, only if the first stopped before sending anything (D-58). After
  a failed sign-in or `ABORTED` there is no retry: do the checks of [OPS-2b's
  appendix](checklists-OPS-2b-to-D3b.md#appendix-ops-2bs-browser-checks-and-smoke-test-by-hand) by hand, and answer `finish` from them.
- If a spec or the cleanup failed (`Result: FAILED`): don't run `finish` until the PM has read the summary (D-59).
- Left to check by hand, each with its reason: **the real export's import**, which is D3b-run's (step 10), never this
  deploy's: production gets no real row from D3b-accept (D-137); the local run on the real export (D-144, up to
  2026-08-31, passed with D-169) is in D3b-accept-fix's report. **D-163's first sign-in**: the spec needs a second sign-in, which production's
  accounts don't do (D-52); D3b-run's step 10.3 adds the partner's place on the Members page and checks it is there.

**6. On the server: finish**, only after step 5, alone in its block; type `yes` or `no` to each question: `yes` to both
only if step 5's summary says `Result: PASSED` with 0 password hits (or, after a run that stopped before the specs, only
if the appendix's checks passed in full); otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify D3b, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify D3b
```

You should see `verify D3b at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V14, the D-25 line "on", `D3b.expected`'s 29 lines, and the 22 numbers of step 3, the
same. A real user writing meanwhile explains a difference
in their own lines only; judge it before going on.

**8. Acceptance: `rollback.sh 694fa3f` goes to its question**, changing nothing. Each block alone, in this order.

The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:694fa3fbc9e265b38e3d74d2b89a46fd0487916f finance-tracker-web:694fa3fbc9e265b38e3d74d2b89a46fd0487916f; cat /var/lib/finance-deploy/last-good; }
```

You should see `694fa3fbc9e265b38e3d74d2b89a46fd0487916f`; the api's and the web's previous images twice each
(`sha256:fefdcb0b…` and `sha256:1d8f482f…`, or other IDs of the same content); and `last-good` with `commit=` M and
`finish=passed …`.

`rollback.sh 694fa3f`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 694fa3f
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: 694fa3f docs: D3b's change log entry (D3b), the commit HEAD's deploy replaced (…-<M's 7
characters>); its status, its newest line in the history: good`; step 3 the images accepted; step 4 `Flyway's latest
row: 14 import sync of personal entries true; the target's highest migration: V14` and no condition line (the target is
at V14: V14's count is only for a target below it); then the question, and after `no`: `REFUSED at "5. Confirmation":
not confirmed` and "Nothing changed." Then the block "The rollback state, before" again: the same lines.

**9. CI on Ubuntu 26.04 (D-44, D-124)**, last, only now, on M deployed and finished. On GitHub, Actions → "CI on Ubuntu
26.04" → "Run workflow" on `main`, **exactly once**, and wait for it to the end (about fifteen minutes). If `main` has
moved past M by then, run it under D-60: a temporary branch at exactly M, deleted afterwards. Then, read
only, type M:

```bash
# On the laptop
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("workflows/ci-ubuntu-26.yml/runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], "id", r["id"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
```

You should see `1 runs`: `CI on Ubuntu 26.04`, its number and id, `workflow_dispatch main attempt 1 completed success`,
and Backend, Frontend, Web image and Deploy scripts each `completed success`. Two runs mean a second dispatch, which
cancels the first (D-124): send both to the PM. Send the output to the PM.

**10. Last, only for a failed deploy where the site is down: the rollback**, alone in its block, at any hour; type
`ROLLBACK 694fa3f` at its question. It goes to `694fa3f`, D3b's code and deploy scripts on the same V14 schema, with no
condition of its own. A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 694fa3f
```
