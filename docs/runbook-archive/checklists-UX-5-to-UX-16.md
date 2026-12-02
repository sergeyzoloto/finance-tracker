# Runbook archive: deploy checklists, UX-5 to UX-16 (2026-11-09 to 2026-11-13)

Moved verbatim from [deploy/RUNBOOK.md](../../deploy/RUNBOOK.md) (D-1447, D-1448); only link targets differ. Deployed stages' records: never run them again.

## UX-16's deploy checklist with the suite

**Commit to deploy (M):** UX-16's second commit (subject ending "(UX-16)"), on top of `9478ece` (UX-16's first,
`9478ece2ba7ec45dc44e0511af0272c2274e2139`, whose CI failed at `npm ci` and which was never deployed, D-670), itself on
top of UX-15-doc's `3785ff875810d5cf2912b8ef389fcd1349e6fafe`; the commit the PM names in full once it is accepted. M
holds this checklist, so the checklist can't name M's hash itself: every block below that takes it says `<M>`; type
M's full hash (40 characters) there before pasting the block (D-226). Pasted as it is, bash reads `<M>` as a
redirection and runs nothing of the line. **Stage:** `UX-16` (`deploy/checks/UX-16.sql` and `UX-16.expected`, UX-15's
12 lines unchanged, D-666: Flyway V17, the column `ledger_member.shows_payees`, its check and its trigger, no PAYMENT
link outside its member's personal ledger or of a settlement, no record with another ledger's category, no categorized
posting outside equity, no entry's payee and no posting's counterparty of another ledger than the entry's, no
categorized posting on another personal ledger's category, no unbalanced entry; no count that an import, a user or a
member's switch changes; tried on production's dump `finance-2026-11-13T1426Z.dump`, UX-15's after-dump, at V17).
UX-16 is the dashboard's chart "Income and expenses" in horizontal bars, drawn in HTML and CSS with Recharts gone
(D-647 to D-651), a section of more than 24 months by calendar year (D-652), the landing page's dashboard screenshot
(D-653), the dashboard's two columns from 80rem and a stale comment removed (D-654). **Frontend only, no migration**
(D-655): no backend, API, stored row, report's figure, import or export changed. **The switch:** on
(`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z) before, during and after. **The suite:** from a clean
checkout of M, with `E2E_FAMILY=on`; it replaces the browser checks and the smoke test (D-51, D-56); `smoke` checks the
chart drawn with nothing of Recharts, and `dashboard`'s steps 9, 13 and 14 the chart's rows, markers, years and
layout and the columns from 80rem (D-662). **The rollback target:** `56c51bb` (UX-15's code) on V17, with no condition
of its own: the same schema, and UX-16 writes no row. **The time (D-125):** no step between 03:30 and 04:30 UTC; the
last block (a rollback for a site that is down) is the exception. This checklist is for this deploy only.

**When.** At any time the PM chooses, once UX-15's deploy is done and finished (D-641: this checklist assumes
production runs `56c51bb` on V17 with `finish=passed`, 2026-11-13T14:47:38Z) and UX-15-doc is on `origin/main`.
November's step 12 is rehearsed on the code production runs then (D-220); UX-16 changes nothing of the import or the
export, so a rehearsal on `56c51bb` holds for M.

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

- `run` is the clone's script, `56c51bb`'s (bash reads it, with `common.sh`, before the merge): its step 1.1 refuses a
  scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-126, D-128, D-131); its gate
  (1.5) counts only the check runs of `ci.yml`'s runs (D-280) on M itself, so `9478ece`'s failed `CI` runs
  (#43494476829 and #43494476839, `Frontend` and `Web image` at `npm ci`) count for nothing: they stay as they are,
  never re-run (D-670). Step 1.3 requires M to be `origin/main` after `git
  fetch` and a fast-forward of `HEAD` (`56c51bb`), lists the commits from `56c51bb` to M (three: `3785ff8`, UX-15-doc,
  `9478ece`, UX-16's first, and M), `Migrations added: none`, and under `deploy/` three files: `RUNBOOK.md`, `checks/UX-16.expected` and
  `checks/UX-16.sql`. `finance.caddy`, the postgres service and `pg-backup/finance.conf` don't change.
- Only `frontend/` changes (and `e2e/` and the docs, in no image). The web image is new and its container recreated.
  `backend/` doesn't change: the api image is most likely built from cache with the same content, and then its
  container isn't recreated ("Running") and signed-in sessions stay, as at UX-14's deploy; if its base image
  (`eclipse-temurin:21-jre`) moved meanwhile, the api image is new and recreated, as at UX-10's: not a stop, but say
  so.
- The Flyway lines (D-519): each is what that container's own start printed. The pre-flight reads UX-15's api, which
  started on V17 already there (14:26:17Z, 2026-11-13, or a later reboot's start): `Schema "app" is up to date. No
  migration necessary.` After the deploy the same line, from that same start if the api wasn't recreated, else from
  the new one; never `Successfully applied`.
- 1.7 and 4.3 count the numbers with `numbers.sql` (24 numbers, unchanged), the same before and after.
- 3.2 keeps the running images (`56c51bb`'s, as UX-15's `finish` left them) as
  `:56c51bb8b0da1705b9c0624645cc0692025d2252` and `:previous`; `/root/finance-tracker.previous` then names `56c51bb`.
- 4.4 compares `UX-16.sql`'s output with `UX-16.expected`. A difference in any line is a fault: stop and send the diff.
- **The rollback target after this deploy is `56c51bb`**, with no condition of its own: the same schema, and no row
  UX-16 writes. `56c51bb`'s web draws the chart with Recharts again, in vertical bars, and the dashboard's two columns
  from 64rem.

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with UX-16's subject (on `feature/family-budget`); `origin/main`
`9478ece2ba7ec45dc44e0511af0272c2274e2139` (UX-16's first commit); `origin/feature/family-budget` M if M is pushed,
else `9478ece2ba7ec45dc44e0511af0272c2274e2139` too; one commit in `origin/main..feature/family-budget`, M (any other: the
PM restates this checklist's commits); `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`, another hash, or
any line of `git status`: stop and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted UX-16
and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see `Updating 9478ece..<M's 7 characters>` and `Fast-forward` for the merge (or `Already up to date.` if
`main` is at M already), the push of both branches (or `Everything up-to-date`), and M in full with its parent
(`9478ece2ba7ec45dc44e0511af0272c2274e2139`) and its subject. A dirty tree stops the chain before the merge, with no
message: run `git status` and tell the PM. `Not possible to fast-forward`, or another hash: stop.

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
`completed success` (a review branch at M adds a third `CI` run, D-640); and none or some `Monitor #n schedule main`,
each with its job `Monitor` (D-276; `run`'s gate doesn't count them, D-280). No "CI on Ubuntu 26.04" run. Then the
check runs:

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && curl -fsS -H 'Accept: application/vnd.github+json' "https://api.github.com/repos/sergeyzoloto/finance-tracker/commits/$M/check-runs?per_page=100" | python3 -c 'import json, sys; d = json.load(sys.stdin); print(d["total_count"]); [print(r["name"], r["status"], r["conclusion"]) for r in d["check_runs"]]'
```

You should see 10 (15 with a review branch's run) plus the number of `Monitor` runs, the five names twice (or three
times) each, each `completed success`. The Backend runs ran the test classes in random order with their run numbers as
seeds (D-99); a failure of any is a real fault: stop. A failure only of a Frontend job may be re-run once (D-94). A
failed `Monitor` run is production's, not M's: send it to the PM, who decides whether to go on. Anything else: stop.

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
- `Clone: 56c51bb8b0da1705b9c0624645cc0692025d2252 feat: Keycloak's pages in design C, the theme cookie and the user
  menu's Account, D-613 to D-636 (UX-15)`; `git status --short` printing **nothing**; `previous file:
  3ed851514d0c38b980c8809dab824609b918e86c`.
- `last-good`, `contents` and the history's last lines as UX-15's `finish` left them: `commit=56c51bb…`, its two images
  and contents (api `sha256:b3c23c23…`, content `sha256:8f0c568a…`; web `sha256:8729ec22…`, content
  `sha256:92615533…`), `source=deploy`, `finish=passed 2026-11-13T14:47:38Z …`; the history ending with UX-15's `good
  56c51bb…` (its rollback acceptance, refused, wrote no line, D-638); the newest run folder
  `2026-11-13T144856Z-rollback-3ed8515`. Compare these lines with UX-15's row in "Deployed revisions".
- The api's and the web's containers on UX-15's images (`last-good`'s), started at UX-15's run, 2026-11-13T14:26Z (or
  at a later reboot: not a stop, but say so); `:previous` and `:3ed851514d0c38b980c8809dab824609b918e86c` UX-14's
  images (api `1b86db28…`, web `21339825…`), as UX-15's run kept them; `:latest` the running images.
- D-519: this block prints the running images in full (`last-good`, `contents`, the containers' image IDs and
  contents, `docker image ls --no-trunc` and the tags' contents); send them as printed, so that "Deployed revisions"
  records them in full.
- The api's start, the line UX-15's container printed itself (D-519): `Schema "app" is up to date. No migration
  necessary.` (V17 was there before it started), the D-25 line "on" and `Started FinanceTrackerApplication`; `1`; `600
  root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-15
```

You should see `verify UX-15 at 56c51bb …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V17, the D-25 line "on", `UX-15.expected`'s
12 lines, and the 24 numbers (after UX-15: `entries=42743`, `family_records=12549`, `users=4`, unless a participant
wrote since). Keep them: step 4 prints them again and step 7 compares with them.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> UX-16
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot at least 2 hours away; less, and it refuses
  here).
- 1.2: `HEAD: 56c51bb feat: Keycloak's pages in design C, …`, the running images, `Last good deploy: 56c51bb …
  (deploy)`, status `good`, both images "the recorded image", the read-only role's line.
- 1.3: the fetch; the commits from `56c51bb` to M, three: `3785ff8`, `9478ece` and M; `Migrations added: none`; under `deploy/`:
  `RUNBOOK.md`, `checks/UX-16.expected`, `checks/UX-16.sql`.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (Backend, Dependency updates, Deploy scripts, Frontend, Web image)` (15 with a review branch's run), CI's own
  only (D-280). 1.6: the UX-16 files. 1.7: step 3's 24 numbers.
- 1.8: a fresh dump, `PASS`, the before-dump preserved with its SHA-256. Note the dump's name.
- 2: `Deploy <M's 7 characters> (<its subject>), stage UX-16, over 56c51bb.`; type the 7 characters.
- 3.1: `Fast-forward`. 3.2: `56c51bb`'s images kept as `:56c51bb8b0da1705b9c0624645cc0692025d2252` and `:previous`,
  the oldest kept revision's tags removed. 3.3: api built (from cache, most likely with the same
  content), web built (its `npm ci` installs no `recharts` any more). 3.4: the web recreated; the api `Running` (not
  recreated) when its content is the same, else recreated. 3.5: `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5 as
  expected`.
- 4.1: `Schema "app" is up to date. No migration necessary.` (the api's own start: UX-15's at 14:26:17Z if not
  recreated, D-519), `Latest row: 17 member shows payees true; the highest migration in <M>: V17`. No `Successfully
  applied` line: that would be a fault, stop. 4.2: the D-25 line "on". 4.3: `The same numbers`. 4.4: `UX-16.expected`'s
  12 lines. 4.5: `finance.conf: not installed (unchanged)`. 4.6: an after-dump, `PASS`.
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
tree)`, `E2E_FAMILY: on`, `pages passed` (2 tests), `sign-in passed`, `smoke passed` (since UX-16 the chart's rows and
bars drawn, nothing of Recharts, D-648), `family F7 passed`, `family F8 passed`, `export passed`, `family F8d passed`,
`import passed`, `member import passed`, `new-family skipped` (D-163, local only), `time-zone passed` (2 tests),
`dashboard passed` (since UX-16 its step 9 reads the chart's rows by range top to bottom, Year earlier, Previous
period, Period, and on "Last 3 months" the legend naming each comparison and a marker exactly where the comparison's
own cash flow answer has a figure above 0; its step 13 one column at 1024 px with daily spending beside the chart,
D-654; its step 14 a custom range of 30 months by year with no "Compare with", and at 375, 1024 and 1280 px on four
presets no sideways scroll, every label and value inside the chart, nothing overlapping, D-662), `new-entry passed`,
`payees passed`, `themes passed`, `entries passed`, `accounts passed`, `account passed` (UX-15), `cleanup passed`,
both accounts signed in, their data deleted and signed out, `Password search over the artifacts: 0 hits`, `Result:
PASSED`.

If any spec fails, or the cleanup does: don't run the suite again and don't run `finish`; send the whole summary to the
PM, who decides (D-58, D-59).

Left to check by hand, before `finish`: nothing. The look of the new chart is in section 3 of UX-16's report (its
screenshots, from the demo on the local stack, `data/private/ui/UX-16/`). A browser that had the app open keeps the old
page until it loads `/` again (`index.html` is `no-cache`); nothing about it is a stop.

**6. On the server: finish**, only after step 5, alone in its block; `yes` to both only if step 5's summary says
`Result: PASSED` with 0 password hits; otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify UX-16, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-16
```

You should see `verify UX-16 at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V17, the D-25 line "on", `UX-16.expected`'s 12 lines, and step 3's 24 numbers, the
same. A participant writing meanwhile explains a difference in his own lines only; judge it before going on. From
UX-16's deploy on, step 12's 12.1 and 12.10 use `verify UX-16`.

**8. Acceptance: `rollback.sh 56c51bb` goes to its question**, changing nothing. The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:56c51bb8b0da1705b9c0624645cc0692025d2252 finance-tracker-web:56c51bb8b0da1705b9c0624645cc0692025d2252; cat /var/lib/finance-deploy/last-good; }
```

You should see `56c51bb8b0da1705b9c0624645cc0692025d2252`; the api's and the web's previous images twice each (step
2's running images, as UX-15's `finish` left them); and `last-good` with `commit=` M and `finish=passed …`.

`rollback.sh 56c51bb`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 56c51bb
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: 56c51bb feat: Keycloak's pages in design C, …, the commit HEAD's deploy replaced
(…-<M's 7 characters>); its status, its newest line in the history: good`; step 3 the images accepted; step 4
`Flyway's latest row: 17 member shows payees true; the target's highest migration: V17` and no condition line (the
conditions are for targets below V7, V11, V13 and V14); then the question, and after `no`:
`REFUSED at "5. Confirmation": not confirmed` and "Nothing changed." Then the block above again: the same lines.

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
`ROLLBACK 56c51bb` at its question. It goes to `56c51bb`, UX-15's code and its deploy scripts, on the same V17; no
condition of its own (UX-16 writes no row). A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 56c51bb
```

## UX-15's deploy checklist with the suite

**Commits to deploy.** auth_server: `<A>`, its `main`'s head after UX-15's commit (subject with "UX-15"), on top of
`2f0d02cc25a9a3bbd6b6fbaf7a234d17dd577439` (OPS-3). finance: `<M>`, `feature/family-budget`'s head after UX-15's
commit (subject ending "(UX-15)"), on top of `ed5f2c5f8d4af4ed54f5ffaf4886a7b62eb398fc` (UX-14-doc). The PM names both
in full once UX-15 is accepted. M holds this checklist, so it can't name M's hash itself: type the full hashes (40
characters) where a block says `<A>` or `<M>` before pasting it (D-226); pasted as it is, bash reads `<M>` as a
redirection and runs nothing of the line. **Stage:** `UX-15` (`deploy/checks/UX-15.sql` and `UX-15.expected`, UX-14's
12 lines unchanged, structure and invariants only, tried on production's dump `finance-2026-11-12T1929Z.dump` at V17).
UX-15 is Keycloak's sign-in pages, account console and emails in design C (D-613 to D-621): the theme
`finance-tracker` in auth_server, mounted read-only into `keycloak`, the realm's settings by kcadm; in the app the
cookie `ft_theme` (D-617), the user menu's Account with `/api/me`'s `accountUrl` (D-619) and the privacy policy's new
cookie (D-633). **No migration**; the api changes (one additive field of `/api/me`) and the web changes: no stored entry,
record, amount, report's figure, import or export changed. **The switch:** on (`FAMILY_LEDGERS_ENABLED=true` since
2026-10-03T09:25:40Z) before, during and after. **The order (D-622):** auth first, then finance: the app's new Account
link and its cookie need the theme and the realm's settings. **The suite:** from a clean checkout of M with
`E2E_FAMILY=on`; it replaces the browser checks and the smoke test (D-51, D-56); `themes` checks the cookie and
Keycloak's sign-in page in each theme, and `account` the account console and its way back (D-634). **The rollback
targets:** finance `3ed8515` (UX-14's code) on V17, with no condition of its own; auth: the realm's old values by kcadm
(D-621, D-628) and the files of the sync backup. **The time (D-125):** no step between 03:30 and 04:30 UTC; the last
blocks (a rollback for a site that is down) are the exception. **Sign-in:** step A4 recreates `keycloak` for the
theme's mount: sign-in is unavailable for about a minute, and signed-in users of the app stay signed in. This checklist is
for this deploy only.

**When.** At any time the PM chooses, once UX-14's deploy is done and finished (D-607: production runs `3ed8515` on
V17 with `finish=passed`, 2026-11-12T22:29:38Z) and auth runs `2f0d02c`. UX-15 changes nothing of the import or the
export, so a rehearsal of step 12 on `3ed8515` holds for M.

Rules for every block (CLAUDE.md, "Deploy checklists"; auth_server's CLAUDE.md, "Production safety"): paste one block
at a time, and the next only once the shell prompt (`root@auth-1:…#` on the server, yours on the laptop) has
returned. A server block starts with `cd /opt/finance-tracker &&`, or is wrapped in `cd /opt/finance-tracker && {` …
`}`; a laptop block starts with `cd ~/dev/finance-tracker &&`, `cd ~/dev/finance-tracker/e2e &&` or `cd
~/dev/auth_server &&`, or is wrapped in `cd ~/dev/finance-tracker && {` … `}` (D-330, D-334). Every server command is
written out; nothing is piped into a remote shell. A command that asks a question (`sync.sh`, `deploy.sh run`,
`finish`, `rollback.sh`, and on the laptop `npm run e2e:prod`) is alone in its block; type its answer, never paste it.
Every laptop git command that can page runs as `git --no-pager`, and a dirty tree stops a chain (D-127). Each step
closes with its output pasted (D-222). Don't start "CI on Ubuntu 26.04" before step 9.

What runs and why:

- auth: `sync.sh` copies `deploy/` (`docker-compose.yml` with the theme's mount, `sync.sh`, and `themes/finance-tracker/`,
  new), sets the theme's files 644 and folders 755, and runs `docker compose up -d`, which recreates `keycloak` alone
  (its volumes changed); since it is recreated, `sync.sh` doesn't restart it again (D-630). `postgres` and `caddy` stay.
  kcadm then sets `displayName`, the three themes and SMTP's `fromDisplayName` (D-621); until then the realm still
  shows Keycloak's own themes, so the order of A4 and A9 changes nothing a user sees but the minute without sign-in.
- finance `run` is the clone's script, `3ed8515`'s. Step 1.3 lists the commits from `3ed8515` to M, two: `ed5f2c5`
  (UX-14-doc) and M; `Migrations added: none`; under `deploy/`: `RUNBOOK.md`, `checks/UX-15.expected`,
  `checks/UX-15.sql`. `finance.caddy`, the postgres service and `pg-backup/finance.conf` don't change.
- `backend/` and `frontend/` change: both images are new and both containers recreated. A recreated api ends signed-in
  sessions; it finds nothing to migrate. The Flyway lines (D-519): the pre-flight reads the api UX-13's deploy started
  (UX-14 didn't recreate it): `Schema "app" is up to date. No migration necessary.`; the new api the same line, and no
  `Successfully applied`.
- 1.7 and 4.3: `numbers.sql`'s 24 numbers, the same before and after. 3.2 keeps `3ed8515`'s images as
  `:3ed8515…` (in full) and `:previous`; `/root/finance-tracker.previous` then names `3ed8515`. 4.4 compares
  `UX-15.sql`'s output with `UX-15.expected`: a difference in any line is a fault.
- **The rollback target after this deploy is `3ed8515`**, with no condition of its own. Its api has no `accountUrl`
  (the menu leaves Account out) and its web writes no cookie (Keycloak's pages then follow the device, or a cookie
  written before, which lasts its year).

**A0. On the laptop, read only: where things stand.** Type A and M.

```bash
# On the laptop
cd ~/dev/finance-tracker && A=<A> && M=<M> && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain && cd ~/dev/auth_server && git fetch origin && git --no-pager log -1 --format='auth HEAD %H %s' && git --no-pager log -1 --format='auth origin/main %H' origin/main && git --no-pager log --oneline origin/main..main && { git merge-base --is-ancestor origin/main "$A" && echo AUTH-FF-OK || echo AUTH-NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with UX-15's subject (on `feature/family-budget`); `origin/main`
`ed5f2c5f8d4af4ed54f5ffaf4886a7b62eb398fc` (if UX-14-doc is pushed; else `3ed8515…`, and then `origin/main..` lists
`ed5f2c5` too); `origin/feature/family-budget` the same or M; `origin/main..feature/family-budget` M (and `ed5f2c5`);
`FF-OK`; nothing from `git status --porcelain`; `auth HEAD` A with UX-15's subject, `auth origin/main`
`2f0d02cc25a9a3bbd6b6fbaf7a234d17dd577439`, `origin/main..main` A alone, `AUTH-FF-OK`, and nothing from auth's
`git status --porcelain`. Anything else: stop and tell the PM.

**A1. On the laptop: auth's push.** Only once the PM has accepted UX-15 and named A.

```bash
# On the laptop
cd ~/dev/auth_server && git checkout main && test -z "$(git status --porcelain)" && git push origin main && git --no-pager log -1 --format='%H %P %s'
```

You should see the push (`2f0d02c..<A's 7 characters>  main -> main`) and A in full with its parent `2f0d02c…` and its
subject. Nothing after the checkout means a dirty tree: stop.

**A2. On the server: auth's pre-flight, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && {
date -u '+Now: %Y-%m-%dT%H:%M:%SZ'
echo "Scheduled shutdown: $(cat /run/systemd/shutdown/scheduled 2>&1)"
echo "auth deployed: $(cat /opt/auth/.deployed-revision)"; ls -1 /root/auth-sync-backups | tail -n 2
ls -la /opt/auth; ls /opt/auth/themes 2>&1
for c in auth-postgres-1 auth-keycloak-1 auth-caddy-1; do docker inspect -f '{{.Name}} {{.Config.Image}} {{.State.Status}} {{if .State.Health}}{{.State.Health.Status}}{{end}} started {{.State.StartedAt}}' "$c"; done
docker inspect -f '{{range .Mounts}}{{.Source}} -> {{.Destination}} rw={{.RW}}{{"\n"}}{{end}}' auth-keycloak-1
}
```

You should see `Now:` outside 03:30 to 04:30 UTC and no scheduled shutdown within 2 hours (a nearer one: wait);
`auth deployed: 2f0d02c <UTC time>` (OPS-3's copy, D-277); `/opt/auth` without `themes` (`ls: cannot access
'/opt/auth/themes'`); the three containers running, `keycloak` and `postgres` healthy, `keycloak` on
`quay.io/keycloak/keycloak:26.7.4@sha256:82a77884…`; Keycloak's mounts `/opt/auth/vault -> /opt/keycloak/vault
rw=false` only. Send the output to the PM.

**A3. On the laptop: `sync.sh --dry-run`, read only.**

```bash
# On the laptop
cd ~/dev/auth_server && git --no-pager log -1 --format='%H %s' && deploy/sync.sh --dry-run
```

You should see A; `== Dry run: root@2.28.108.199:/opt/auth (revision <A's 7 characters>)` (no `-dirty`); the files
it would send: `docker-compose.yml`, `sync.sh` and every file under `themes/finance-tracker/` (`login/`,
`account/`, `email/`: their `theme.properties`, `resources/css/`, `resources/js/theme.js`, `resources/fonts/`
with `OFL.txt`, `email/html/template.ftl`, `email/messages/messages_en.properties`), and nothing else; the diff of
`docker-compose.yml` (only the theme's mount and its comment) and of `sync.sh`; `== Checking docker-compose.yml
against the server's .env` `OK`; the Caddyfile validated; and last `== Theme: a file under themes/ would change.
sync.sh would restart keycloak to load it (unless docker compose up -d recreates it anyway)…`. Any other file, or a
failed check: stop.

**A4. On the laptop: `sync.sh`**, alone in its block, not between 03:30 and 04:30 UTC; type `y` at its question.
Sign-in is unavailable for about a minute.

```bash
# On the laptop
cd ~/dev/auth_server && deploy/sync.sh
```

You should see the dry run again, `⚠️  A file under themes/ changed: keycloak restarts to load it, and sign-in is
unavailable for about a minute.`, the question, `== Copying (replaced files go to /root/auth-sync-backups/<UTC
time>/)` (**note that time**: the auth rollback needs it), `themes/: files 644, directories 755`, `Installed
/usr/local/sbin/caddy-site`, `docker compose up -d` recreating `auth-keycloak-1` only, `== keycloak was recreated by
docker compose up -d: it reads the new theme`, `caddy runs the current Caddyfile`, then the three services `running
healthy` (caddy `running`) and `✅ All 3 services are up. Deployed revision <A's 7 characters>.` Not healthy after 300
s: stop, and send the output to the PM.

**A5. On the server: the theme in place, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && {
echo "auth deployed: $(cat /opt/auth/.deployed-revision)"
docker inspect -f '{{range .Mounts}}{{.Source}} -> {{.Destination}} rw={{.RW}}{{"\n"}}{{end}}' auth-keycloak-1
stat -c '%a %U:%G %n' /opt/auth/themes /opt/auth/themes/finance-tracker /opt/auth/themes/finance-tracker/login/theme.properties
echo "files not 644: $(find /opt/auth/themes -type f ! -perm 644 | wc -l), directories not 755: $(find /opt/auth/themes -type d ! -perm 755 | wc -l), files: $(find /opt/auth/themes -type f | wc -l)"
docker exec auth-keycloak-1 ls /opt/keycloak/themes/finance-tracker
docker inspect -f '{{.State.StartedAt}} {{.State.Health.Status}}' auth-keycloak-1
}
```

You should see `auth deployed: <A's 7 characters> <A4's time>`; the mounts `/opt/auth/vault -> /opt/keycloak/vault
rw=false` and `/opt/auth/themes/finance-tracker -> /opt/keycloak/themes/finance-tracker rw=false`; `755 root:root`
twice and `644 root:root`; `files not 644: 0, directories not 755: 0, files: 31`; `account email login`; a start time
at A4 and `healthy`.

**A6. On the laptop: the smoke test.**

```bash
# On the laptop
cd ~/dev/auth_server && deploy/smoke-test.sh 2>&1 | tail -n 1
```

You should see `== Summary: 11 ok, 0 fail ==`. Anything else: stop.

**A7. Maintenance access on**, by hand (auth_server's PRODUCTION.md, "Maintenance access", steps 1 and 2): the admin
console from an address in `ADMIN_ALLOWED_IPS`, realm `myapps` → Clients → `automation-cli` → Enabled on.

**A8. On the server: kcadm, the current values, read only.** It prints no secret: the SMTP password is the vault's
reference, and `--fields` names no client secret (D-636).

```bash
# On the server (read only)
cd /opt/finance-tracker && {
kc() { docker compose -f /opt/auth/docker-compose.yml exec -T keycloak /opt/keycloak/bin/kcadm.sh "$@" --config /tmp/kcadm.config </dev/null; }
kc config credentials --server http://localhost:8080 --realm myapps --client automation-cli --secret "$(cat /root/automation-cli.secret)"
kc get realms/myapps --fields 'displayName,displayNameHtml,loginTheme,accountTheme,emailTheme,smtpServer(*)'
kc get clients -r myapps -q clientId=finance-tracker --fields 'clientId,name,rootUrl,baseUrl,attributes(login_theme)'
}
```

You should see the sign-in line; the realm with no `displayName`, `displayNameHtml`, `loginTheme`, `accountTheme` or
`emailTheme` (Keycloak's defaults; a value here: send it to the PM, the rollback then sets it back instead) and
`smtpServer` with `host` `smtp-relay.brevo.com`, `port` `587`, `starttls` `true`, `ssl` `false`, `auth` `true`, the
Brevo login as `user`, `password` `${vault.smtppassword}`, `from` `noreply@finance-nl.com` and `fromDisplayName`
`finance-nl.com`; the client `finance-tracker` with `name` `Finance Tracker`, `baseUrl` `https://app.finance-nl.com/`
and no `login_theme` (D-623: the console's "Back to Finance Tracker" uses both). Keep this output: it is the rollback's
record. A password that isn't the vault's reference, or anything else: stop.

**A9. On the server: kcadm, D-621's values.** kcadm reads the realm and writes it back with these keys changed, so the
SMTP map is written whole, as read, with `fromDisplayName` changed (D-636).

```bash
# On the server
cd /opt/finance-tracker && {
kc() { docker compose -f /opt/auth/docker-compose.yml exec -T keycloak /opt/keycloak/bin/kcadm.sh "$@" --config /tmp/kcadm.config </dev/null; }
kc update realms/myapps -s 'displayName=Finance Tracker' -s loginTheme=finance-tracker -s accountTheme=finance-tracker -s emailTheme=finance-tracker -s 'smtpServer.fromDisplayName=Finance Tracker'
}
```

You should see nothing (kcadm prints nothing on success). An error: stop; nothing was changed.

**A10. On the server: read back, read only**, then compare with A8.

```bash
# On the server (read only)
cd /opt/finance-tracker && {
kc() { docker compose -f /opt/auth/docker-compose.yml exec -T keycloak /opt/keycloak/bin/kcadm.sh "$@" --config /tmp/kcadm.config </dev/null; }
kc get realms/myapps --fields 'displayName,displayNameHtml,loginTheme,accountTheme,emailTheme,smtpServer(*)'
kc get clients -r myapps -q clientId=finance-tracker --fields 'clientId,name,rootUrl,baseUrl,attributes(login_theme)'
}
```

You should see `displayName` `Finance Tracker`, no `displayNameHtml`, the three themes `finance-tracker`, and the SMTP
map key for key as in A8 but `fromDisplayName` `Finance Tracker` (the password still `${vault.smtppassword}`); the
client as in A8. Any other difference: run the auth rollback's kcadm block (last section) and stop.

**A11. Maintenance access off** (PRODUCTION.md, "Maintenance access", steps 4 to 6): the session file deleted, then
`automation-cli` disabled in the admin console, then the check:

```bash
# On the server
cd /opt/finance-tracker && docker compose -f /opt/auth/docker-compose.yml exec -T keycloak rm -f /tmp/kcadm.config </dev/null
```

```bash
# On the server (read only)
cd /opt/finance-tracker && curl -s -o /dev/null -w '%{http_code}\n' -X POST https://auth.finance-nl.com/realms/myapps/protocol/openid-connect/token -d grant_type=client_credentials -d client_id=automation-cli --data-urlencode client_secret@/root/automation-cli.secret
```

You should see nothing from the first block and `401` from the second (`200`: it is still enabled; disable it).

Then, on the laptop, read only, the sign-in page's header, theme files and title:

```bash
# On the laptop
cd ~/dev/auth_server && curl -fsS 'https://auth.finance-nl.com/realms/myapps/protocol/openid-connect/auth?client_id=account-console&response_type=code&redirect_uri=https%3A%2F%2Fauth.finance-nl.com%2Frealms%2Fmyapps%2Faccount%2F&code_challenge=E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM&code_challenge_method=S256' | grep -o -E '<title>[^<]*|finance-tracker/(css|js)/[a-z]+\.(css|js)|kc-header-wrapper"[^>]*>[^<]*' | tr -s ' '
```

You should see `<title>Sign in to Finance Tracker`, `finance-tracker/css/tokens.css`, `finance-tracker/css/login.css`,
`finance-tracker/js/theme.js` and the header's line ending `Finance Tracker`.

**0. On the laptop, read only: the finance side.** As in A0, its first half; type M.

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see what A0 showed for finance. Anything else: stop and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.**

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see `Fast-forward` (or `Already up to date.`), the push of both branches, and M in full with its parent
`ed5f2c5f8d4af4ed54f5ffaf4886a7b62eb398fc` and its subject. `Not possible to fast-forward`, or another hash: stop.

CI on M, read only, once the jobs have had time to finish (about fifteen minutes); type M:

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

You should see `CI`, `push`, once on `main` and once on `feature/family-budget`, attempt 1, each `completed success`
with its five jobs `Backend`, `Frontend`, `Web image`, `Deploy scripts` and `Dependency updates` `completed success`;
none or some `Monitor #n schedule main`; no "CI on Ubuntu 26.04" run. Then the check runs:

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && curl -fsS -H 'Accept: application/vnd.github+json' "https://api.github.com/repos/sergeyzoloto/finance-tracker/commits/$M/check-runs?per_page=100" | python3 -c 'import json, sys; d = json.load(sys.stdin); print(d["total_count"]); [print(r["name"], r["status"], r["conclusion"]) for r in d["check_runs"]]'
```

You should see 10 plus the number of `Monitor` runs, the five names twice each, each `completed success`. A failure of
a Backend run is a real fault: stop. A failure only of a Frontend job may be re-run once (D-94). A failed `Monitor`
run is production's: send it to the PM. Anything else: stop.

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

- `Now:` outside 03:30 to 04:30 UTC (D-125); the scheduled shutdown line (`run` decides by D-131 in its step 1.1:
  start step 4 only if a scheduled reboot is at least 2 hours after it); `Reboot required:` either line, neither a stop.
- Docker server 29.8.2, linux/amd64 (or a later patch the PM knows of); Compose; `Image store:
  [["driver-type","io.containerd.snapshotter.v1"]]`.
- `Clone: 3ed8515… feat: the dashboard's two columns, the categories' shares and a Rates card, D-592 to D-606
  (UX-14)`; `git status --short` printing **nothing**; `previous file: a406090eed8ada8ff5a63fbb5f559b3947e6f25c`.
- `last-good`, `contents` and the history as UX-14's `finish` left them (D-607): `commit=3ed8515…`, its two images
  and contents, `finish=passed 2026-11-12T22:29:38Z …`; the history ending with UX-14's `good 3ed8515…` and its
  rollback acceptance (`2026-11-12T223002Z-rollback-a406090`, refused).
- The api's container on `sha256:1b86db281d15416eba633ee28a5d1f9d57f1fbb9c27fe089786d7925e8078da8` (content
  `sha256:030b7d4d…`, started at UTC 19:29:22 on 2026-11-12, UX-13's deploy, or at a later reboot: not a stop, but say
  so, D-611), the web's on `sha256:213398250b6c39dabb071ea3dbc808134ab18c7ccc43373f39436fbc17047178`; `:previous` and
  `:a406090eed8ada8ff5a63fbb5f559b3947e6f25c` UX-13's images; `:latest` the running images. D-519: send them as
  printed, in full.
- The api's start: `Schema "app" is up to date. No migration necessary.`, the D-25 line "on" and `Started
  FinanceTrackerApplication`; `1`; `600 root` for `.env` and its copies.

If anything differs, stop and send it to the PM.

**3. On the server: verify, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-14
```

You should see `verify UX-14 at 3ed8515 …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V17, the D-25 line "on", `UX-14.expected`'s
12 lines and the 24 numbers. Keep them: step 4 prints them again and step 7 compares with them.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> UX-15
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot at least 2 hours away; less, and it refuses).
- 1.2: `HEAD: 3ed8515 feat: the dashboard's two columns, …`, the running images, `Last good deploy: 3ed8515 …
  (deploy)`, status `good`, both images "the recorded image", the read-only role's line.
- 1.3: the fetch; the commits from `3ed8515` to M, two: `ed5f2c5` and M; `Migrations added: none`; under `deploy/`:
  `RUNBOOK.md`, `checks/UX-15.expected`, `checks/UX-15.sql`.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (Backend, Dependency updates, Deploy scripts, Frontend, Web image)`. 1.6: the UX-15 files. 1.7: step 3's 24
  numbers.
- 1.8: a fresh dump, `PASS`, the before-dump preserved with its SHA-256. Note the dump's name.
- 2: `Deploy <M's 7 characters> (<its subject>), stage UX-15, over 3ed8515.`; type the 7 characters.
- 3.1: `Fast-forward`. 3.2: `3ed8515`'s images kept as `:3ed8515…` (in full) and `:previous`, the oldest kept
  revision's tags removed. 3.3: api built (Maven: a few minutes), web built. 3.4: both recreated. 3.5: `api: healthy,
  web: healthy`. 3.6: `Pages: 5 of 5 as expected` (`/privacy` the new one, dated 13 November 2026).
- 4.1: the new api's own start (D-519): `Schema "app" is up to date. No migration necessary.`, `Latest row: 17 member
  shows payees true; the highest migration in <M>: V17`, `Started: …` (this run's time). A `Successfully applied`
  line: a fault, stop. 4.2: the D-25 line "on". 4.3: `The same numbers`. 4.4: `UX-15.expected`'s 12 lines. 4.5:
  `finance.conf: not installed (unchanged)`. 4.6: an after-dump, `PASS`.
- 5: the summary, `Numbers: the same before and after (…)`, then `Left for you: … deploy/deploy.sh finish`: here, the
  suite of step 5.

A FAILED line: stop, send it to the PM; it prints the rollback command, which isn't run (the last blocks).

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
passed`, `export passed`, `family F8d passed`, `import passed`, `member import passed`, `new-family skipped` (D-163,
local only), `time-zone passed` (2 tests), `dashboard passed`, `new-entry passed`, `payees passed`, `themes passed`
(since UX-15 after each choice the cookie `ft_theme` with the domain `.finance-nl.com`, `Secure`, and Keycloak's
sign-in page in that theme with "Finance Tracker" as its header, nothing submitted, D-634), `entries passed`,
`accounts passed`, `account passed` (UX-15: Account in the user menu opens the account console at auth.finance-nl.com
in the theme, and "Back to Finance Tracker" returns to `/`), `cleanup passed`, both accounts signed in, their data
deleted and signed out, `Password search over the artifacts: 0 hits`, `Result: PASSED`.

If any spec fails, or the cleanup does: don't run the suite again and don't run `finish`; send the whole summary to the
PM, who decides (D-58, D-59).

Left to check by hand, before `finish`: nothing that blocks it. The emails can't be automated against production (the
suite reads no mailbox, and sending one needs an account's email): once, at a moment of the owner's choosing after
`finish`, "Forgot Password?" for the owner's own account shows the reset email's subject "Reset your Finance Tracker
password", the sender's name "Finance Tracker" and the layout of D-620 (UX-15's report has the local screenshots,
`data/private/ui/UX-15/`); a difference is sent to the PM and isn't a rollback by itself. A browser that had the app
open keeps the old page until it loads `/` again; nothing about it is a stop.

**6. On the server: finish**, only after step 5, alone in its block; `yes` to both only if step 5's summary says
`Result: PASSED` with 0 password hits; otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify UX-15, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-15
```

You should see `verify UX-15 at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V17, the D-25 line "on", `UX-15.expected`'s 12 lines, and step 3's 24 numbers, the
same. From UX-15's deploy on, step 12's 12.1 and 12.10 use `verify UX-15`.

**8. Acceptance: `rollback.sh 3ed8515` goes to its question**, changing nothing. The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:3ed851514d0c38b980c8809dab824609b918e86c finance-tracker-web:3ed851514d0c38b980c8809dab824609b918e86c; cat /var/lib/finance-deploy/last-good; }
```

You should see `3ed851514d0c38b980c8809dab824609b918e86c`; the api's and the web's previous images twice each (step 2's
running images); and `last-good` with `commit=` M and `finish=passed …`. If the block's tags name no image, compare
`3ed8515`'s full hash with step 4's 3.2 line and tell the PM; nothing is wrong with the deploy.

`rollback.sh 3ed8515`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 3ed8515
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one only a `WARNING`) and the image store and
platform; step 2 `Target: 3ed8515 feat: the dashboard's two columns, …, the commit HEAD's deploy replaced
(…-<M's 7 characters>); its status, its newest line in the history: good`; step 3 the images accepted; step 4
`Flyway's latest row: 17 member shows payees true; the target's highest migration: V17` and no condition line; then
the question, and after `no`: `REFUSED at "5. Confirmation": not confirmed` and "Nothing changed." Then the block above
again: the same lines.

**9. CI on Ubuntu 26.04 (D-44, D-124)**, last, only now, on M deployed and finished. On GitHub, Actions → "CI on Ubuntu
26.04" → "Run workflow" on `main`, **exactly once**, and wait for it to the end (if `main` has moved past M, under
D-60). Then, read only, type M:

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

**10. Last, only for a failed deploy where the site is down: the finance rollback**, alone in its block, at any hour;
type `ROLLBACK 3ed8515` at its question. It goes to `3ed8515`, UX-14's code and its deploy scripts, on the same V17;
no condition of its own (UX-15 writes no row). Keycloak's pages keep their theme; the app's old code just links no
Account and writes no cookie.

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 3ed8515
```

**11. Last, only if the auth side fails (sign-in broken by the theme or the realm's settings): the auth rollback**, at
any hour. First the realm's old values (D-621, D-628), with maintenance access on (A7), then A11 again:

```bash
# On the server: only for a failed auth side; the realm's values of A8
cd /opt/finance-tracker && {
kc() { docker compose -f /opt/auth/docker-compose.yml exec -T keycloak /opt/keycloak/bin/kcadm.sh "$@" --config /tmp/kcadm.config </dev/null; }
kc config credentials --server http://localhost:8080 --realm myapps --client automation-cli --secret "$(cat /root/automation-cli.secret)"
kc update realms/myapps -s displayName=myapps -s loginTheme=keycloak.v2 -s accountTheme=keycloak.v3 -s emailTheme=keycloak -s smtpServer.fromDisplayName=finance-nl.com
kc get realms/myapps --fields 'displayName,displayNameHtml,loginTheme,accountTheme,emailTheme,smtpServer(*)'
}
```

You should see the realm with `displayName` `myapps` (kcadm can't unset it; the sign-in pages read as before, D-628),
the themes `keycloak.v2`, `keycloak.v3`, `keycloak`, and the SMTP map as in A8. Then, only if the files themselves
must go back (`keycloak` failing to start with the theme's mount), the sync backup of A4: type the UTC time A4 printed
in place of `<TS>`. It puts the old `docker-compose.yml` and `sync.sh` back and recreates `keycloak` without the
mount (sign-in down for about a minute); the theme's folder stays in `/opt/auth/themes`, unused.

```bash
# On the server: only for a failed auth side, after the realm's values above
cd /opt/finance-tracker && cp /root/auth-sync-backups/<TS>/docker-compose.yml /root/auth-sync-backups/<TS>/sync.sh /opt/auth/ && cd /opt/auth && docker compose up -d && docker compose ps
```

You should see `auth-keycloak-1` recreated and, after about a minute, the three services running and healthy; then
A6's smoke test on the laptop.

## UX-13's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after UX-13's second commit (D-584, subject ending
"(UX-13)"), on top of its first, `15ca195106681eace2e835758a76cfefa048dac7`; the commit the PM names in full once
UX-13 is accepted. M holds this checklist, so the checklist can't name M's hash
itself: every block below that takes it says `<M>`; type M's full hash (40 characters) there before pasting the block
(D-226). Pasted as it is, bash reads `<M>` as a redirection and runs nothing of the line. **Stage:** `UX-13`
(`deploy/checks/UX-13.sql` and `UX-13.expected`, 12 lines, structure and invariants only: UX-12's 11 and one more the
daily report reads (no categorized posting on another personal ledger's category): Flyway V17, the column
`ledger_member.shows_payees`, its check and its trigger, no PAYMENT link outside its member's personal ledger or of a
settlement, no record with another ledger's category, no categorized posting outside equity, no entry's payee and no
posting's counterparty of another ledger than the entry's, no unbalanced entry; no count that an import, a user or a
member's switch changes; tried on production's dump `finance-2026-11-12T1636Z.dump`, UX-12's after-dump, at V17).
UX-13 is the dashboard's headline strip of five figures (D-569: You have, You owe, Net worth, Income, Expenses) and
its daily spending beside the chart (D-571, D-584: a period of at most 31 days shows its own days, those after today
dashed), with the read-only report `GET /api/reports/daily-cash-flow` (D-570);
D-568's three small fixes (a doc comment, `UX-12.sql`'s header comment, Entries' "Payee or person" with a `payee=` in
another case); the landing page's dashboard screenshot (D-572); and UX-12's deploy recorded (D-567). **No
migration**; the api changes (one read-only report) and the web changes: no stored entry, record, amount, report's
figure, import or export changed. **The switch:** on (`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z)
before, during and after. **The suite:** from a clean checkout of M, with `E2E_FAMILY=on`; it replaces the browser
checks and the smoke test (D-51, D-56); `dashboard`'s step 12 checks the strip's five figures in their order and
layout at 1280 and 375 px, Income and Expenses against the table's totals, daily spending's slots, its days against
`/api/reports/daily-cash-flow`'s answer adding up to Expenses for a month, and "Show" changing both, and "This month" running, a slot per day of the month with those after today dashed
(D-584). **The rollback
target:** `79125a8` (UX-12's code) on V17, with no condition of its own: the same schema, and UX-13 writes no row.
**The time (D-125):** no step between 03:30 and 04:30 UTC; the last block (a rollback for a site that is down) is the
exception. This checklist is for this deploy only.

**When.** At any time the PM chooses, once UX-12's deploy is done and finished (D-567: this checklist assumes production
runs `79125a8` on V17 with `finish=passed`, 2026-11-12T16:41:50Z). November's step 12 is rehearsed on the code
production runs then (D-220). UX-13 changes nothing of the import or the export, so a rehearsal on `79125a8` holds for
M.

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

- `run` is the clone's script, `79125a8`'s (bash reads it, with `common.sh`, before the merge): its step 1.1 refuses a
  scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-126, D-128, D-131); its gate
  (1.5) counts only the check runs of `ci.yml`'s runs (D-280). Step 1.3 requires M to be `origin/main` after `git
  fetch` and a fast-forward of `HEAD` (`79125a8`), lists the commits from `79125a8` to M (two: `15ca195`, UX-13's first, and M),
  `Migrations added: none`, and under `deploy/` four files: `RUNBOOK.md`, `checks/UX-12.sql` (D-568: its header
  comment only), `checks/UX-13.expected` and `checks/UX-13.sql`. `finance.caddy`, the postgres service and
  `pg-backup/finance.conf` don't change.
- `backend/` and `frontend/` change (and `e2e/` and the docs, in no image). Both images are new: the api's container
  and the web's are recreated. A recreated api ends signed-in sessions; it finds nothing to migrate.
- The Flyway lines (D-519): each is what that container's own start printed. The pre-flight reads UX-12's api, which
  started on V17 already there: `Schema "app" is up to date. No migration necessary.` The new api after the deploy
  starts on V17 too: the same line, and no `Successfully applied`.
- 1.7 and 4.3 count the numbers with `numbers.sql` (24 numbers, unchanged), the same before and after.
- 3.2 keeps the running images (`79125a8`'s, as UX-12's `finish` left them) as
  `:79125a83167b10b6751032206b430468f5ee3185` and `:previous`; `/root/finance-tracker.previous` then names `79125a8`.
- 4.4 compares `UX-13.sql`'s output with `UX-13.expected`. A difference in any line is a fault: stop and send the diff.
- **The rollback target after this deploy is `79125a8`**, with no condition of its own: the same schema, and no row
  UX-13 writes. `79125a8`'s api has no `/api/reports/daily-cash-flow`, and its web shows the headline row of three
  and the period's totals in the card again, without daily spending.

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with UX-13's subject (on `feature/family-budget`); `origin/main`
`79125a83167b10b6751032206b430468f5ee3185` (UX-12); `origin/feature/family-budget` M if UX-13 is pushed, else
`79125a83167b10b6751032206b430468f5ee3185` too; the commits of `origin/main..feature/family-budget`, two: M and `15ca195` (UX-13's first) below it (any
other: the PM restates this checklist's commits); `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`, another hash, or any line of `git status`: stop
and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted UX-13
and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see `Updating 79125a8..<M's 7 characters>` and `Fast-forward` for the merge (or `Already up to date.` if
`main` is at M already), the push of both branches (or `Everything up-to-date`), and M in full with its parent
(`15ca195106681eace2e835758a76cfefa048dac7`) and its subject. A dirty tree stops the chain before the merge, with no message: run `git status` and tell the PM. `Not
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
- `Clone: 79125a83167b10b6751032206b430468f5ee3185 docs: UX-8's to UX-11's deploys recorded, D-565 and D-566
  (UX-12)`; `git status --short` printing **nothing**; `previous file:
  136e5c29feb2dd581e78d96d646b2942e8748148`.
- `last-good`, `contents` and the history's last lines as UX-12's `finish` left them: `commit=79125a8…`, its two images
  and contents, `source=deploy`, `finish=passed 2026-11-12T16:41:50Z …`; the history ending with UX-12's `good
  79125a8…` and its rollback acceptance (`2026-11-12T164226Z-rollback-136e5c2`, refused); the newest run folders
  UX-12's. UX-12's deploy record is in the runbook by M (D-567): compare these lines with its row.
- The api's and the web's containers on UX-12's images (`last-good`'s), started at UX-12's run (or at a later reboot:
  not a stop, but say so); `:previous` and `:136e5c29feb2dd581e78d96d646b2942e8748148` UX-11's images, as UX-12's run
  kept them; `:latest` the running images.
- D-519: this block prints the running images in full (`last-good`, `contents`, the containers' image IDs and
  contents, `docker image ls --no-trunc` and the tags' contents); send them as printed, so that "Deployed revisions"
  records them in full.
- The api's start, the line UX-12's container printed itself (D-519): `Schema "app" is up to date. No migration
  necessary.` (V17 was there before it started), the D-25 line "on" and `Started FinanceTrackerApplication`; `1`; `600
  root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-12
```

You should see `verify UX-12 at 79125a8 …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V17, the D-25 line "on", `UX-12.expected`'s 11
lines, and the 24 numbers. Keep them: step 4 prints them again and step 7 compares with them. Before November's step 12
they are October's figures' **after** numbers, as D4c's and the UX deploys left them; a participant writing in the app
since (the owner's first commit on D4c's code adds his sides to `imported_family_sides`, D-342) explains a difference in
his own lines only.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> UX-13
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot at least 2 hours away; less, and it refuses
  here).
- 1.2: `HEAD: 79125a8 docs: UX-8's to UX-11's deploys recorded, …`, the running images, `Last good deploy: 79125a8 … (deploy)`,
  status `good`, both images "the recorded image", the read-only role's line.
- 1.3: the fetch; the commits from `79125a8` to M, two: `15ca195` and M; `Migrations added: none`; under `deploy/`:
  `RUNBOOK.md`, `checks/UX-12.sql`, `checks/UX-13.expected`, `checks/UX-13.sql`.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (Backend, Dependency updates, Deploy scripts, Frontend, Web image)`, CI's own only (D-280). 1.6: the UX-13
  files. 1.7: step 3's 24 numbers.
- 1.8: a fresh dump, `PASS`, the before-dump preserved with its SHA-256. Note the dump's name.
- 2: `Deploy <M's 7 characters> (<its subject>), stage UX-13, over 79125a8.`; type the 7 characters.
- 3.1: `Fast-forward`. 3.2: `79125a8`'s images kept as `:79125a83167b10b6751032206b430468f5ee3185` and `:previous`,
  the oldest kept revision's tags removed. 3.3: api built (Maven: a few minutes), web built. 3.4: both recreated.
  3.5: `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5 as expected`.
- 4.1: the new api's own start (D-519): `Schema "app" is up to date. No migration necessary.`, `Latest row: 17 member
  shows payees true; the highest migration in <M>: V17`, `Started: …` (this run's time). No `Successfully applied`
  line: that would be a fault, stop. 4.2: the D-25 line "on". 4.3: `The same numbers`. 4.4: `UX-13.expected`'s 12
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
`new-family skipped` (D-163, local only), `time-zone passed` (2 tests), `dashboard passed` (since UX-11 its step 2
opens at "Month of the latest entry" and keeps "This month" by name, and its step 6 opens the demo at it, D-521; since
UX-13 its step 12 on the demo's previous month, in the base currency and in each currency, at 1280 and 375 px: the
strip's five figures in their order and layout, Income and Expenses equal to the table's totals, daily spending a slot
per day, its days in `/api/reports/daily-cash-flow`'s answer adding up to Expenses and its biggest day as that answer
gives it, and "Personal" in "Show" changing the strip and the daily request, D-569, D-571; and "This month" running, a slot per
day of the month, those after today dashed, the days asked adding up to Expenses, D-584),
`new-entry passed` (UX-8), `payees passed` (UX-9; since UX-11 B's share on Entries names A's payee while A shows it,
"—" otherwise, and the text search finds it only then, D-523; since UX-12 B's "Payee or person" lists A's payee with
the budget's name only while shown, choosing it lists B's share and the summary counts it, and on a record B pays a
new payee typed and A's payee from the suggestions each become B's counterparty, D-547, D-549), `themes passed`
(UX-10), `entries passed` (UX-11; since UX-12 also a payee filter by name and each category's name centred on its
buttons, D-552:
Entries' Period list the dashboard's with All time and Custom; for four filters the summary row equal to the visible
rows; Categories renamed, archived and restored through their icon buttons, and the family category's link),
`accounts passed` (UX-11; since UX-12 at 375 px the figures in two columns under each name, D-552: the three types' columns lined up at 1280 and 800 px with and without a comparison; a day of
last month and its comparison against `/api/reports/balances`, Change and %, kept in the URL and after a reload),
`cleanup passed`, both accounts signed in, their data deleted and signed out, `Password search over the artifacts: 0
hits`, `Result: PASSED`. D-58 and D-59 apply as in D4b's checklist.

Left to check by hand, before `finish`: nothing. The look of the new screens is in section 3 of UX-13's report (its
screenshots, from the demo on the local stack, `data/private/ui/UX-13/`). A browser that had the app open keeps the
old page until it loads `/` again (`index.html` is `no-cache`); nothing about it is a stop.

**6. On the server: finish**, only after step 5, alone in its block; `yes` to both only if step 5's summary says
`Result: PASSED` with 0 password hits; otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify UX-13, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-13
```

You should see `verify UX-13 at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V17, the D-25 line "on", `UX-13.expected`'s 12 lines, and step 3's 24 numbers,
the same. A participant writing meanwhile explains a difference in his own lines only; judge it before going on. From
UX-13's deploy on, step 12's 12.1 and 12.10 use `verify UX-13`.

**8. Acceptance: `rollback.sh 79125a8` goes to its question**, changing nothing. The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:79125a83167b10b6751032206b430468f5ee3185 finance-tracker-web:79125a83167b10b6751032206b430468f5ee3185; cat /var/lib/finance-deploy/last-good; }
```

You should see `79125a83167b10b6751032206b430468f5ee3185`; the api's and the web's previous images twice each (step
2's running images, as UX-12's `finish` left them); and `last-good` with `commit=` M and `finish=passed …`.

`rollback.sh 79125a8`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 79125a8
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: 79125a8 docs: UX-8's to UX-11's deploys recorded, …, the commit HEAD's deploy replaced
(…-<M's 7 characters>); its status, its newest line in the history: good`; step 3 the images accepted; step 4
`Flyway's latest row: 17 member shows payees true; the target's highest migration: V17` and no condition line (the
conditions are for targets below V7, V11, V13 and V14); then the question, and after `no`:
`REFUSED at "5. Confirmation": not confirmed` and "Nothing changed." Then the block above again: the same lines.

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
`ROLLBACK 79125a8` at its question. It goes to `79125a8`, UX-12's code and its deploy scripts, on the same V17; no
condition of its own (UX-13 writes no row). A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 79125a8
```

## UX-12's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after UX-12 and the PM's record of UX-8's to UX-11's deploys
(D-546: UX-12's second commit), the commit the PM names in full. M holds
this checklist, so the checklist can't name M's hash itself: every block below that takes it says `<M>`; type M's full
hash (40 characters) there before pasting the block (D-226). Pasted as it is, bash reads `<M>` as a redirection and
runs nothing of the line. **Stage:** `UX-12` (`deploy/checks/UX-12.sql` and `UX-12.expected`, 11 lines, structure and
invariants only, UX-11's checks and two more (D-561): Flyway V17, the column `ledger_member.shows_payees`, its check
and its trigger, no PAYMENT link outside its member's personal ledger or of a settlement, no record with another
ledger's category, no categorized posting outside equity, no entry's payee and no posting's counterparty of another
ledger than the entry's, no unbalanced entry; no count that an import, a user or a member's switch changes; tried on
production's dump of 2026-11-11, migrated to V17). UX-12 is every payee the page can show in Entries' "Payee or
person" (D-547), with the read-only `GET /api/entries/family-payees` and a `payee` filter on the list and its summary
(D-548); the family forms' payee typed freely with suggestions, a new name becoming the user's counterparty on save
(D-549); New entry's payee suggesting family payees (D-550); `npm audit fix` in `frontend/` (D-551, the web image's
build tools only: vite 8.3.8, vitest 5.1.0); and two layout fixes, Accounts compared under 40rem and Categories
(D-552). **No migration**; the api changes (one read-only endpoint, one more filter) and the web changes: no stored
entry, record, amount, report's figure, import or export changed, nobody sees a payee they didn't. **The switch:** on (`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z) before,
during and after. **The suite:** from a clean checkout of M, with `E2E_FAMILY=on`; it replaces the browser checks and
the smoke test (D-51, D-56); `payees` checks B's "Payee or person" listing A's shown payee and, on a record B pays, a
payee typed and one chosen from the suggestions becoming B's counterparties; `entries` a payee filter by name and
each category's name centred on its buttons; `family F8d` its payee typed. **The rollback target:** `136e5c2`
(UX-11's code) on V17, with no condition of its own: the same schema, and UX-12 writes no row. **The time (D-125):** no
step between 03:30 and 04:30 UTC; the last block (a rollback for a site that is down) is the exception. This checklist
is for this deploy only.

**When.** At any time the PM chooses, once UX-11's deploy is done and finished (D-519: this checklist assumes production
runs `136e5c2` on V17 with `finish=passed`, 2026-11-12T12:57:22Z). November's step 12 is rehearsed on the code
production runs then (D-220). UX-12 changes nothing of the import or the export, so a rehearsal on `136e5c2` holds for
M.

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

- `run` is the clone's script, `136e5c2`'s (bash reads it, with `common.sh`, before the merge): its step 1.1 refuses a
  scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-126, D-128, D-131); its gate
  (1.5) counts only the check runs of `ci.yml`'s runs (D-280). Step 1.3 requires M to be `origin/main` after `git
  fetch` and a fast-forward of `HEAD` (`136e5c2`), lists the commits from `136e5c2` to M (two: UX-12's and the PM's
  deploy record, D-546), `Migrations added: none`, and under `deploy/` at least three files: `RUNBOOK.md`,
  `checks/UX-12.expected` and `checks/UX-12.sql` (the record may add none; the PM restates it if it does).
  `finance.caddy`, the postgres service and `pg-backup/finance.conf` don't change.
- `backend/` and `frontend/` change (and `e2e/` and the docs, in no image). Both images are new: the api's container
  and the web's are recreated. A recreated api ends signed-in sessions; it finds nothing to migrate.
- The Flyway lines (D-519): each is what that container's own start printed. The pre-flight reads UX-11's api, which
  started on V17 already there: `Schema "app" is up to date. No migration necessary.` The new api after the deploy
  starts on V17 too: the same line, and no `Successfully applied`.
- 1.7 and 4.3 count the numbers with `numbers.sql` (24 numbers, unchanged), the same before and after.
- 3.2 keeps the running images (`136e5c2`'s, as UX-11's `finish` left them) as
  `:136e5c29feb2dd581e78d96d646b2942e8748148` and `:previous`; `/root/finance-tracker.previous` then names `136e5c2`.
- 4.4 compares `UX-12.sql`'s output with `UX-12.expected`. A difference in any line is a fault: stop and send the diff.
- **The rollback target after this deploy is `136e5c2`**, with no condition of its own: the same schema, and no row
  UX-12 writes. `136e5c2`'s api has no `/api/entries/family-payees` and ignores `payee` (a bookmark
  `/entries?payee=…` then lists every entry), and its web offers a payee from a list on the family forms again; a
  counterparty UX-12's forms created stays the user's.

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with UX-12's subject (on `feature/family-budget`); `origin/main`
`136e5c29feb2dd581e78d96d646b2942e8748148` (UX-11); `origin/feature/family-budget` M if UX-12 is pushed, else
`136e5c29feb2dd581e78d96d646b2942e8748148` too; the commits of `origin/main..feature/family-budget`, two: M (the PM's
deploy record, D-546) and UX-12's below it (any other: the PM restates this checklist's commits); `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`, another hash, or any line of `git status`: stop
and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted UX-12
and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see `Updating 136e5c2..<M's 7 characters>` and `Fast-forward` for the merge (or `Already up to date.` if
`main` is at M already), the push of both branches (or `Everything up-to-date`), and M in full with its parent
(`<UX-12's commit>…`) and the record's subject. A dirty tree stops the chain before the merge, with no message: run `git status` and tell the PM. `Not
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
- `Clone: 136e5c29feb2dd581e78d96d646b2942e8748148 feat: the month of the latest entry, Entries' periods, payees and
  summary, Accounts on a date and compared, icon buttons on Categories, D-517 to D-544 (UX-11)`; `git status --short` printing **nothing**; `previous file:
  1edc62cee898db777b23cc4e2d0e2631517927ea`.
- `last-good`, `contents` and the history's last lines as UX-11's `finish` left them: `commit=136e5c2…`, its two images
  and contents, `source=deploy`, `finish=passed 2026-11-12T12:57:22Z …`; the history ending with UX-11's `good
  136e5c2…` (and its rollback acceptance, if it ran one); the newest run folders UX-11's. UX-8's to UX-11's
  deploy notes are in the runbook by M (D-546): compare these lines with them.
- The api's and the web's containers on UX-11's images (`last-good`'s), started at UX-11's run (or at a later reboot:
  not a stop, but say so); `:previous` and `:1edc62cee898db777b23cc4e2d0e2631517927ea` UX-10's images, as UX-11's run
  kept them; `:latest` the running images.
- D-519: this block prints the running images in full (`last-good`, `contents`, the containers' image IDs and
  contents, `docker image ls --no-trunc` and the tags' contents); send them as printed, so that "Deployed revisions"
  records them in full.
- The api's start, the line UX-11's container printed itself (D-519): `Schema "app" is up to date. No migration
  necessary.` (V17 was there before it started), the D-25 line "on" and `Started FinanceTrackerApplication`; `1`; `600
  root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-11
```

You should see `verify UX-11 at 136e5c2 …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V17, the D-25 line "on", `UX-11.expected`'s 9
lines, and the 24 numbers. Keep them: step 4 prints them again and step 7 compares with them. Before November's step 12
they are October's figures' **after** numbers, as D4c's and the UX deploys left them; a participant writing in the app
since (the owner's first commit on D4c's code adds his sides to `imported_family_sides`, D-342) explains a difference in
his own lines only.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> UX-12
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot at least 2 hours away; less, and it refuses
  here).
- 1.2: `HEAD: 136e5c2 feat: the month of the latest entry, …`, the running images, `Last good deploy: 136e5c2 … (deploy)`,
  status `good`, both images "the recorded image", the read-only role's line.
- 1.3: the fetch; the commits from `136e5c2` to M, two: UX-12's and M; `Migrations added: none`; under
  `deploy/`: `RUNBOOK.md`, `checks/UX-12.expected`, `checks/UX-12.sql`.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (Backend, Dependency updates, Deploy scripts, Frontend, Web image)`, CI's own only (D-280). 1.6: the UX-12
  files. 1.7: step 3's 24 numbers.
- 1.8: a fresh dump, `PASS`, the before-dump preserved with its SHA-256. Note the dump's name.
- 2: `Deploy <M's 7 characters> (<its subject>), stage UX-12, over 136e5c2.`; type the 7 characters.
- 3.1: `Fast-forward`. 3.2: `136e5c2`'s images kept as `:136e5c29feb2dd581e78d96d646b2942e8748148` and `:previous`,
  the oldest kept revision's tags removed. 3.3: api built (Maven: a few minutes), web built. 3.4: both recreated.
  3.5: `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5 as expected`.
- 4.1: the new api's own start (D-519): `Schema "app" is up to date. No migration necessary.`, `Latest row: 17 member
  shows payees true; the highest migration in <M>: V17`, `Started: …` (this run's time). No `Successfully applied`
  line: that would be a fault, stop. 4.2: the D-25 line "on". 4.3: `The same numbers`. 4.4: `UX-12.expected`'s 11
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
`new-family skipped` (D-163, local only), `time-zone passed` (2 tests), `dashboard passed` (since UX-11 its step 2
opens at "Month of the latest entry" and keeps "This month" by name, and its step 6 opens the demo at it, D-521),
`new-entry passed` (UX-8), `payees passed` (UX-9; since UX-11 B's share on Entries names A's payee while A shows it,
"—" otherwise, and the text search finds it only then, D-523; since UX-12 B's "Payee or person" lists A's payee with
the budget's name only while shown, choosing it lists B's share and the summary counts it, and on a record B pays a
new payee typed and A's payee from the suggestions each become B's counterparty, D-547, D-549), `themes passed`
(UX-10), `entries passed` (UX-11; since UX-12 also a payee filter by name and each category's name centred on its
buttons, D-552:
Entries' Period list the dashboard's with All time and Custom; for four filters the summary row equal to the visible
rows; Categories renamed, archived and restored through their icon buttons, and the family category's link),
`accounts passed` (UX-11; since UX-12 at 375 px the figures in two columns under each name, D-552: the three types' columns lined up at 1280 and 800 px with and without a comparison; a day of
last month and its comparison against `/api/reports/balances`, Change and %, kept in the URL and after a reload),
`cleanup passed`, both accounts signed in, their data deleted and signed out, `Password search over the artifacts: 0
hits`, `Result: PASSED`. D-58 and D-59 apply as in D4b's checklist.

Left to check by hand, before `finish`: nothing. The look of the new screens is in section 3 of UX-12's report (its
screenshots, from the demo on the local stack, `data/private/ui/UX-12/`). A browser that had the app open keeps the
old page until it loads `/` again (`index.html` is `no-cache`); nothing about it is a stop.

**6. On the server: finish**, only after step 5, alone in its block; `yes` to both only if step 5's summary says
`Result: PASSED` with 0 password hits; otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify UX-12, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-12
```

You should see `verify UX-12 at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V17, the D-25 line "on", `UX-12.expected`'s 11 lines, and step 3's 24 numbers,
the same. A participant writing meanwhile explains a difference in his own lines only; judge it before going on. From
UX-12's deploy on, step 12's 12.1 and 12.10 use `verify UX-12`.

**8. Acceptance: `rollback.sh 136e5c2` goes to its question**, changing nothing. The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:136e5c29feb2dd581e78d96d646b2942e8748148 finance-tracker-web:136e5c29feb2dd581e78d96d646b2942e8748148; cat /var/lib/finance-deploy/last-good; }
```

You should see `136e5c29feb2dd581e78d96d646b2942e8748148`; the api's and the web's previous images twice each (step
2's running images, as UX-11's `finish` left them); and `last-good` with `commit=` M and `finish=passed …`.

`rollback.sh 136e5c2`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 136e5c2
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: 136e5c2 feat: the month of the latest entry, …, the commit HEAD's deploy replaced
(…-<M's 7 characters>); its status, its newest line in the history: good`; step 3 the images accepted; step 4
`Flyway's latest row: 17 member shows payees true; the target's highest migration: V17` and no condition line (the
conditions are for targets below V7, V11, V13 and V14); then the question, and after `no`:
`REFUSED at "5. Confirmation": not confirmed` and "Nothing changed." Then the block above again: the same lines.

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
`ROLLBACK 136e5c2` at its question. It goes to `136e5c2`, UX-11's code and its deploy scripts, on the same V17; no
condition of its own (UX-12 writes no row). A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 136e5c2
```

## UX-11's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after UX-11, the commit UX-11's report names in full. M holds
this checklist, so the checklist can't name M's hash itself: every block below that takes it says `<M>`; type M's full
hash (40 characters) there before pasting the block (D-226). Pasted as it is, bash reads `<M>` as a redirection and
runs nothing of the line. **Stage:** `UX-11` (`deploy/checks/UX-11.sql` and `UX-11.expected`, 9 lines, structure and
invariants only, UX-10's checks under UX-11's name (D-542): Flyway V17, the column `ledger_member.shows_payees`, its
check and its trigger, no PAYMENT link outside its member's personal ledger or of a settlement, no record with another
ledger's category, no categorized posting outside equity, no unbalanced entry; no count that an import, a user or a
member's switch changes; tried on production's dump, at V17). UX-11 is the dashboard's default period, the month of
the latest entry (D-521); Entries' periods the dashboard's (D-522), a family record's payee on an entry and in the
list's search (D-523) and a summary row (D-524, the read-only `GET /api/entries/summary`); Accounts in one table, on a
date and compared (D-525, D-526); icon buttons on Categories (D-527). **No migration**; the api changes (an additive
field, `family.recordPayee`, and one read-only endpoint) and the web changes: no stored entry, record, amount, report's
figure, import or export changed. **The switch:** on (`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z) before,
during and after. **The suite:** from a clean checkout of M, with `E2E_FAMILY=on`; it replaces the browser checks and
the smoke test (D-51, D-56); `dashboard` checks the new default period, `payees` B's share naming A's shown payee on
Entries, and the new specs `entries` (the periods, the summary row against the visible rows, Categories' icon buttons)
and `accounts` (the columns lined up, a day and a comparison against the API). **The rollback target:** `1edc62c`
(UX-10's code) on V17, with no condition of its own: the same schema, and UX-11 writes no row. **The time (D-125):** no
step between 03:30 and 04:30 UTC; the last block (a rollback for a site that is down) is the exception. This checklist
is for this deploy only.

**When.** At any time the PM chooses, once UX-10's deploy is done and finished (D-519: this checklist assumes production
runs `1edc62c` on V17 with `finish=passed`, 2026-11-12T10:20:51Z). November's step 12 is rehearsed on the code
production runs then (D-220). UX-11 changes nothing of the import or the export, so a rehearsal on `1edc62c` holds for
M.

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

- `run` is the clone's script, `1edc62c`'s (bash reads it, with `common.sh`, before the merge): its step 1.1 refuses a
  scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-126, D-128, D-131); its gate
  (1.5) counts only the check runs of `ci.yml`'s runs (D-280). Step 1.3 requires M to be `origin/main` after `git
  fetch` and a fast-forward of `HEAD` (`1edc62c`), lists the commits from `1edc62c` to M (one: M, UX-11's), `Migrations
  added: none`, and under `deploy/` three files: `RUNBOOK.md`, `checks/UX-11.expected` and `checks/UX-11.sql`.
  `finance.caddy`, the postgres service and `pg-backup/finance.conf` don't change.
- `backend/` and `frontend/` change (and `e2e/` and the docs, in no image). Both images are new: the api's container
  and the web's are recreated. A recreated api ends signed-in sessions; it finds nothing to migrate.
- The Flyway lines (D-519): each is what that container's own start printed. The pre-flight reads UX-10's api, which
  started on V17 already there: `Schema "app" is up to date. No migration necessary.` The new api after the deploy
  starts on V17 too: the same line, and no `Successfully applied`.
- 1.7 and 4.3 count the numbers with `numbers.sql` (24 numbers, unchanged), the same before and after.
- 3.2 keeps the running images (`1edc62c`'s, as UX-10's `finish` left them) as
  `:1edc62cee898db777b23cc4e2d0e2631517927ea` and `:previous`; `/root/finance-tracker.previous` then names `1edc62c`.
- 4.4 compares `UX-11.sql`'s output with `UX-11.expected`. A difference in any line is a fault: stop and send the diff.
- **The rollback target after this deploy is `1edc62c`**, with no condition of its own: the same schema, and no row
  UX-11 writes. `1edc62c`'s api has no `/api/entries/summary` and no `recordPayee`, and its web neither asks for nor
  shows them; a bookmark `period=latest-entry-month` is an unknown preset there and opens this month.

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with UX-11's subject (on `feature/family-budget`); `origin/main`
`1edc62cee898db777b23cc4e2d0e2631517927ea` (UX-10); `origin/feature/family-budget` M if UX-11 is pushed, else
`1edc62cee898db777b23cc4e2d0e2631517927ea` too; the commits of `origin/main..feature/family-budget`, one: M (or, if
the deploy record of UX-8, UX-9 and UX-10 landed first, that commit and M: then this checklist's commits and
`previous` lines are the PM's to restate); `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`, another hash, or any line of `git status`: stop
and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted UX-11
and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see `Updating 1edc62c..<M's 7 characters>` and `Fast-forward` for the merge (or `Already up to date.` if
`main` is at M already), the push of both branches (or `Everything up-to-date`), and M in full with its parent
(`1edc62c…`) and UX-11's subject. A dirty tree stops the chain before the merge, with no message: run `git status` and tell the PM. `Not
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
- `Clone: 1edc62cee898db777b23cc4e2d0e2631517927ea feat: the look of design C, three themes, IBM Plex, a permanent
  navigation, D-494 to D-516 (UX-10)`; `git status --short` printing **nothing**; `previous file:
  1417b8fa46bd06fbbb6c890a01da3a11c1d7552d`.
- `last-good`, `contents` and the history's last lines as UX-10's `finish` left them: `commit=1edc62c…`, its two images
  and contents, `source=deploy`, `finish=passed 2026-11-12T10:20:51Z …`; the history ending with UX-10's `good
  1edc62c…` (and its rollback acceptance, if it ran one); the newest run folders UX-10's. UX-8's, UX-9's and UX-10's
  deploy notes aren't in the runbook yet (D-494, D-519): compare these lines with them, which the PM holds.
- The api's and the web's containers on UX-10's images (`last-good`'s), started at UX-10's run (or at a later reboot:
  not a stop, but say so); `:previous` and `:1417b8fa46bd06fbbb6c890a01da3a11c1d7552d` UX-9's images, as UX-10's run
  kept them; `:latest` the running images.
- D-519: this block prints the running images in full (`last-good`, `contents`, the containers' image IDs and
  contents, `docker image ls --no-trunc` and the tags' contents); send them as printed, so that "Deployed revisions"
  records them in full.
- The api's start, the line UX-10's container printed itself (D-519): `Schema "app" is up to date. No migration
  necessary.` (V17 was there before it started), the D-25 line "on" and `Started FinanceTrackerApplication`; `1`; `600
  root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-10
```

You should see `verify UX-10 at 1edc62c …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V17, the D-25 line "on", `UX-10.expected`'s 9
lines, and the 24 numbers. Keep them: step 4 prints them again and step 7 compares with them. Before November's step 12
they are October's figures' **after** numbers, as D4c's and the UX deploys left them; a participant writing in the app
since (the owner's first commit on D4c's code adds his sides to `imported_family_sides`, D-342) explains a difference in
his own lines only.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> UX-11
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot at least 2 hours away; less, and it refuses
  here).
- 1.2: `HEAD: 1edc62c feat: the look of design C, …`, the running images, `Last good deploy: 1edc62c … (deploy)`,
  status `good`, both images "the recorded image", the read-only role's line.
- 1.3: the fetch; the commits from `1edc62c` to M, one: M; `Migrations added: none`; under
  `deploy/`: `RUNBOOK.md`, `checks/UX-11.expected`, `checks/UX-11.sql`.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (Backend, Dependency updates, Deploy scripts, Frontend, Web image)`, CI's own only (D-280). 1.6: the UX-11
  files. 1.7: step 3's 24 numbers.
- 1.8: a fresh dump, `PASS`, the before-dump preserved with its SHA-256. Note the dump's name.
- 2: `Deploy <M's 7 characters> (<its subject>), stage UX-11, over 1edc62c.`; type the 7 characters.
- 3.1: `Fast-forward`. 3.2: `1edc62c`'s images kept as `:1edc62cee898db777b23cc4e2d0e2631517927ea` and `:previous`,
  the oldest kept revision's tags removed. 3.3: api built (Maven: a few minutes), web built. 3.4: both recreated.
  3.5: `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5 as expected`.
- 4.1: the new api's own start (D-519): `Schema "app" is up to date. No migration necessary.`, `Latest row: 17 member
  shows payees true; the highest migration in <M>: V17`, `Started: …` (this run's time). No `Successfully applied`
  line: that would be a fault, stop. 4.2: the D-25 line "on". 4.3: `The same numbers`. 4.4: `UX-11.expected`'s 9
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
`new-family skipped` (D-163, local only), `time-zone passed` (2 tests), `dashboard passed` (since UX-11 its step 2
opens at "Month of the latest entry" and keeps "This month" by name, and its step 6 opens the demo at it, D-521),
`new-entry passed` (UX-8), `payees passed` (UX-9; since UX-11 B's share on Entries names A's payee while A shows it,
"—" otherwise, and the text search finds it only then, D-523), `themes passed` (UX-10), `entries passed` (UX-11:
Entries' Period list the dashboard's with All time and Custom; for four filters the summary row equal to the visible
rows; Categories renamed, archived and restored through their icon buttons, and the family category's link),
`accounts passed` (UX-11: the three types' columns lined up at 1280 and 800 px with and without a comparison; a day of
last month and its comparison against `/api/reports/balances`, Change and %, kept in the URL and after a reload),
`cleanup passed`, both accounts signed in, their data deleted and signed out, `Password search over the artifacts: 0
hits`, `Result: PASSED`. D-58 and D-59 apply as in D4b's checklist.

Left to check by hand, before `finish`: nothing. The look of the new screens is in section 3 of UX-11's report (its
screenshots, from the demo on the local stack, `data/private/ui/UX-11/`). A browser that had the app open keeps the
old page until it loads `/` again (`index.html` is `no-cache`); nothing about it is a stop.

**6. On the server: finish**, only after step 5, alone in its block; `yes` to both only if step 5's summary says
`Result: PASSED` with 0 password hits; otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify UX-11, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-11
```

You should see `verify UX-11 at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V17, the D-25 line "on", `UX-11.expected`'s 9 lines, and step 3's 24 numbers,
the same. A participant writing meanwhile explains a difference in his own lines only; judge it before going on. From
UX-11's deploy on, step 12's 12.1 and 12.10 use `verify UX-11`.

**8. Acceptance: `rollback.sh 1edc62c` goes to its question**, changing nothing. The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:1edc62cee898db777b23cc4e2d0e2631517927ea finance-tracker-web:1edc62cee898db777b23cc4e2d0e2631517927ea; cat /var/lib/finance-deploy/last-good; }
```

You should see `1edc62cee898db777b23cc4e2d0e2631517927ea`; the api's and the web's previous images twice each (step
2's running images, as UX-10's `finish` left them); and `last-good` with `commit=` M and `finish=passed …`.

`rollback.sh 1edc62c`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 1edc62c
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: 1edc62c feat: the look of design C, …, the commit HEAD's deploy replaced
(…-<M's 7 characters>); its status, its newest line in the history: good`; step 3 the images accepted; step 4
`Flyway's latest row: 17 member shows payees true; the target's highest migration: V17` and no condition line (the
conditions are for targets below V7, V11, V13 and V14); then the question, and after `no`:
`REFUSED at "5. Confirmation": not confirmed` and "Nothing changed." Then the block above again: the same lines.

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
`ROLLBACK 1edc62c` at its question. It goes to `1edc62c`, UX-10's code and its deploy scripts, on the same V17; no
condition of its own (UX-11 writes no row). A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 1edc62c
```

## UX-10's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after UX-10, the commit UX-10's report names in full. M holds
this checklist, so the checklist can't name M's hash itself: every block below that takes it says `<M>`; type M's full
hash (40 characters) there before pasting the block (D-226). Pasted as it is, bash reads `<M>` as a redirection and
runs nothing of the line. **Stage:** `UX-10` (`deploy/checks/UX-10.sql` and `UX-10.expected`, 9 lines, structure and
invariants only, UX-9's checks under UX-10's name (D-516): Flyway V17, the column `ledger_member.shows_payees`, its
check and its trigger, no PAYMENT link outside its member's personal ledger or of a settlement, no record with another
ledger's category, no categorized posting outside equity, no unbalanced entry; no count that an import, a user or a
member's switch changes; tried on production's dump `finance-2026-11-11T0234Z.dump`, migrated to V17). UX-10 is the
look of design C (D-495 to D-504): three themes, Blue, Light and Dark, chosen in Settings → Appearance and kept in the
browser only, IBM Plex Sans and Mono served by the web image, and a header of two rows with a permanent navigation in
place of the "My finances" menu. **Frontend only:** no migration, no API change, no stored entry, record, amount,
report, import or export changed. A new file `/theme.js` (the theme before the first paint) is served by nginx's
`location /` with `no-cache`; Caddy's CSP is unchanged (`script-src 'self'`). **The switch:** on
(`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z) before, during and after. **The suite:** from a clean
checkout of M, with `E2E_FAMILY=on`; it replaces the browser checks and the smoke test (D-51, D-56); `pages` also
checks `/theme.js`, `dashboard`'s step 11 checks the new header, and the new spec `themes` chooses each theme through
Settings → Appearance and checks the pages at 375 px in each. **The rollback target:** `1417b8f` (UX-9's code) on V17,
with no condition of its own: the same schema, and UX-10 writes no row; a theme chosen stays in each browser's
`localStorage`, which `1417b8f`'s web never reads. **The time (D-125):** no step between 03:30 and 04:30 UTC; the last
block (a rollback for a site that is down) is the exception. This checklist is for this deploy only.

**When.** At any time the PM chooses, once UX-9's deploy is done and finished (D-494: this checklist assumes production
runs `1417b8f` on V17 with `finish=passed`). November's step 12 is rehearsed on the code production runs then (D-220).
UX-10 changes nothing of the import or the export, so a rehearsal on `1417b8f` holds for M.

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

- `run` is the clone's script, `1417b8f`'s (bash reads it, with `common.sh`, before the merge): its step 1.1 refuses a
  scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-126, D-128, D-131); its gate
  (1.5) counts only the check runs of `ci.yml`'s runs (D-280). Step 1.3 requires M to be `origin/main` after `git
  fetch` and a fast-forward of `HEAD` (`1417b8f`), lists the commits from `1417b8f` to M (one: M, UX-10's), `Migrations
  added: none`, and under `deploy/` three files: `RUNBOOK.md`, `checks/UX-10.expected` and `checks/UX-10.sql`.
  `finance.caddy`, the postgres service and `pg-backup/finance.conf` don't change.
- Only `frontend/` changes (and `e2e/` and the docs, in no image). Both images are built: the web image changes and its
  container is recreated; the api's is built from the same `backend/` and should come out with the content it has, so
  its container may keep running (as in UX-5's and UX-7's deploys). Either way is no fault; a recreated api ends
  signed-in sessions and finds nothing to migrate (`Schema "app" is up to date. No migration necessary.`).
- The web image is larger by the fonts: 15 `woff2` files under `/assets/` (about 238 kB together), each loaded by a
  browser only for text that uses its subset, and cached for a year as every hashed file is.
- 1.7 and 4.3 count the numbers with `numbers.sql` (24 numbers, unchanged), the same before and after.
- 3.2 keeps the running images (`1417b8f`'s, as UX-9's `finish` left them) as
  `:1417b8fa46bd06fbbb6c890a01da3a11c1d7552d` and `:previous`; `/root/finance-tracker.previous` then names `1417b8f`.
- 4.4 compares `UX-10.sql`'s output with `UX-10.expected`. A difference in any line is a fault: stop and send the diff.
- **The rollback target after this deploy is `1417b8f`**, with no condition of its own: the same schema, and no row
  UX-10 writes. `1417b8f`'s web has the old header and no `/theme.js`; a link to `/settings/appearance` is an unknown
  part there and opens Time zone.

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with UX-10's subject (on `feature/family-budget`); `origin/main`
`1417b8fa46bd06fbbb6c890a01da3a11c1d7552d` (UX-9); `origin/feature/family-budget` M if UX-10 is pushed, else
`1417b8fa46bd06fbbb6c890a01da3a11c1d7552d` too; the commits of `origin/main..feature/family-budget`, one: M (or, if
the deploy record of UX-8 and UX-9 landed first, that commit and M: then this checklist's commits and `previous` lines are the PM's
to restate); `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`, another hash, or any line of `git status`: stop
and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted UX-10
and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see `Updating 1417b8f..<M's 7 characters>` and `Fast-forward` for the merge (or `Already up to date.` if
`main` is at M already), the push of both branches (or `Everything up-to-date`), and M in full with its parent
(`1417b8f…`) and UX-10's subject. A dirty tree stops the chain before the merge, with no message: run `git status` and tell the PM. `Not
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
- `Clone: 1417b8fa46bd06fbbb6c890a01da3a11c1d7552d feat: a family payment's category in Entries, payees a member
  chooses to show in a family budget, D-475 to D-493 (UX-9)`; `git status --short` printing **nothing**; `previous
  file: 2e34237c415f7eb90aa8359982a8da3bac0837c9`.
- `last-good`, `contents` and the history's last lines as UX-9's `finish` left them: `commit=1417b8f…`, its two images
  and contents, `source=deploy`, `finish=passed …`; the history ending with UX-9's `good 1417b8f…` (and its rollback
  acceptance, if it ran one); the newest run folders UX-9's. UX-9's deploy notes aren't in the runbook yet (D-494):
  compare these lines with them, which the PM holds; "Deployed revisions" records both deploys after UX-10's.
- The api's and the web's containers on UX-9's images (`last-good`'s), started at UX-9's run (or at a later reboot:
  not a stop, but say so); `:previous` and `:2e34237…` UX-8's images, as UX-9's run kept them (their IDs are in the
  PM's notes of UX-9's deploy); `:latest` the running images.
- D-494, as D-452: this block prints every image ID and content in full (`last-good`, `contents`, the containers,
  `docker image ls --no-trunc` and the tags' contents); send them as printed, so that "Deployed revisions" records them
  in full.
- The api's start: `Schema "app" is up to date. No migration necessary.` the D-25 line "on" and `Started
  FinanceTrackerApplication`; `1`; `600 root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-9
```

You should see `verify UX-9 at 1417b8f …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V17, the D-25 line "on", `UX-9.expected`'s 9
lines, and the 24 numbers. Keep them: step 4 prints them again and step 7 compares with them. Before November's step 12
they are October's figures' **after** numbers, as D4c's and the UX deploys left them; a participant writing in the app
since (the owner's first commit on D4c's code adds his sides to `imported_family_sides`, D-342) explains a difference in
his own lines only.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> UX-10
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot at least 2 hours away; less, and it refuses
  here).
- 1.2: `HEAD: 1417b8f feat: a family payment's category in Entries, …`, the running images, `Last good deploy: 1417b8f …
  (deploy)`, status `good`, both images "the recorded image", the read-only role's line.
- 1.3: the fetch; the commits from `1417b8f` to M, one: M; `Migrations added: none`; under
  `deploy/`: `RUNBOOK.md`, `checks/UX-10.expected`, `checks/UX-10.sql`.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (Backend, Dependency updates, Deploy scripts, Frontend, Web image)`, CI's own only (D-280). 1.6: the UX-10
  files. 1.7: step 3's 24 numbers.
- 1.8: a fresh dump, `PASS`, the before-dump preserved with its SHA-256. Note the dump's name.
- 2: `Deploy <M's 7 characters> (<its subject>), stage UX-10, over 1417b8f.`; type the 7 characters.
- 3.1: `Fast-forward`. 3.2: `1417b8f`'s images kept as `:1417b8fa46bd06fbbb6c890a01da3a11c1d7552d` and `:previous`,
  the oldest kept revision's tags removed. 3.3: api built (from cache, or Maven: a few minutes), web built. 3.4: web
  recreated, the api recreated or kept running (above). 3.5: `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5 as
  expected`.
- 4.1: `Schema "app" is up to date. No migration necessary.`, `Latest row: 17 member shows payees true; the highest
  migration in <M>: V17`, `Started: …` (UX-9's start if the api kept running). 4.2: the D-25 line "on". 4.3: `The same
  numbers`. 4.4: `UX-10.expected`'s 9 lines. 4.5: `finance.conf: not installed (unchanged)`. 4.6: an after-dump, `PASS`.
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
`new-family skipped` (D-163, local only), `time-zone passed` (2 tests), `dashboard passed` (its step 11 now the header's
two rows: the main navigation's links and the current one, Entries by its tab, Settings' six parts with Appearance,
"Demo household"'s tab current inside it with no "New entry", and at 375 px row 1 on one top, the user's panel inside
the screen and row 2 scrolling inside itself), `new-entry passed` (UX-8), `payees passed` (UX-9), `themes passed`
(UX-10: each theme through Settings → Appearance with its background, kept after a reload and on another page; no theme
control in the header; a fresh browser following a dark and a light device; each theme's pages at 375 px with nothing
scrolling sideways), `cleanup passed`,
both accounts signed in, their data deleted and signed out, `Password search over the artifacts: 0 hits`, `Result:
PASSED`. D-58 and D-59 apply as in D4b's checklist.

Left to check by hand, before `finish`: nothing. `pages` checks `/theme.js` through Caddy (`application/javascript`,
`no-cache`, the security headers); the look of each theme is in section 3 of UX-10's report (its screenshots, from the
demo on the local stack). A browser that had the app open keeps the old page until it loads `/` again (`index.html`
is `no-cache`); nothing about it is a stop.

**6. On the server: finish**, only after step 5, alone in its block; `yes` to both only if step 5's summary says
`Result: PASSED` with 0 password hits; otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify UX-10, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-10
```

You should see `verify UX-10 at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V17, the D-25 line "on", `UX-10.expected`'s 9 lines, and step 3's 24 numbers,
the same. A participant writing meanwhile explains a difference in his own lines only; judge it before going on. From
UX-10's deploy on, step 12's 12.1 and 12.10 use `verify UX-10`.

**8. Acceptance: `rollback.sh 1417b8f` goes to its question**, changing nothing. The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:1417b8fa46bd06fbbb6c890a01da3a11c1d7552d finance-tracker-web:1417b8fa46bd06fbbb6c890a01da3a11c1d7552d; cat /var/lib/finance-deploy/last-good; }
```

You should see `1417b8fa46bd06fbbb6c890a01da3a11c1d7552d`; the api's and the web's previous images twice each (step
2's running images, as UX-9's `finish` left them); and `last-good` with `commit=` M and `finish=passed …`.

`rollback.sh 1417b8f`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 1417b8f
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: 1417b8f feat: a family payment's category in Entries, …, the commit HEAD's deploy replaced
(…-<M's 7 characters>); its status, its newest line in the history: good`; step 3 the images accepted; step 4
`Flyway's latest row: 17 member shows payees true; the target's highest migration: V17` and no condition line (the
conditions are for targets below V7, V11, V13 and V14); then the question, and after `no`:
`REFUSED at "5. Confirmation": not confirmed` and "Nothing changed." Then the block above again: the same lines.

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
`ROLLBACK 1417b8f` at its question. It goes to `1417b8f`, UX-9's code and its deploy scripts, on the same V17; no
condition of its own (UX-10 writes no row; a theme chosen stays in each browser and is ignored there). A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 1417b8f
```

## UX-9's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after UX-9, the commit UX-9's report names in full. M holds this
checklist, so the checklist can't name M's hash itself: every block below that takes it says `<M>`; type M's full hash
(40 characters) there before pasting the block (D-226). Pasted as it is, bash reads `<M>` as a redirection and runs
nothing of the line. **Stage:** `UX-9` (`deploy/checks/UX-9.sql` and `UX-9.expected`, 9 lines, structure and
invariants only: Flyway V17, the column `ledger_member.shows_payees` (boolean, NOT NULL, default false), its check and
its trigger (D-483, D-485), no PAYMENT link outside its member's personal ledger or of a settlement, no record with
another ledger's category, no categorized posting outside equity, no unbalanced entry; no count that an import, a user
or a member's switch changes; tried on production's dump `finance-2026-11-11T0234Z.dump`, migrated to V17). UX-9 is a family payment's and
receipt's category in the Entries list and its Category filter (D-476 to D-478), and the payees a member chooses to
show to the other members of a family budget (D-479 to D-482). **Migration V17** (`V17__member_shows_payees.sql`):
one column of `ledger_member`, false for every member, its check and a trigger; no other row changes (D-483). **The
backend** gains `PATCH /api/family-ledgers/{id}/me` (the caller's own switch) and additive fields (`recordCategory`,
`showsPayees`, `paymentPayee`); the Category filter also finds a payment by its record's category. No stored entry,
record, amount, report, import or export changes, and every payee stays hidden until its payer switches it on.
**The switch:** on (`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z) before, during and after. **The suite:**
from a clean checkout of M, with `E2E_FAMILY=on`; it replaces the browser checks and the smoke test (D-51, D-56), and
its new spec `payees` records a family expense with a payee, switches it on, dismissed and off, and reads the Entries
row's category. **The rollback target:** `2e34237` (UX-8's code) on V17, with no condition of its own: V17 stays,
UX-8's code doesn't read the column, and every payee is hidden again, the safe side (D-483); the trigger lets UX-8's
code make a member LEFT or FORMER on V17 (D-485). **The time (D-125):** no step between 03:30 and 04:30 UTC; the last block (a rollback
for a site that is down) is the exception. This checklist is for this deploy only.

**When.** At any time the PM chooses, once UX-8's deploy is done and finished (D-475: this checklist assumes production
runs `2e34237` on V16 with `finish=passed`). November's step 12 is rehearsed on the code production runs then (D-220).
UX-9 changes nothing of the import or the export, so a rehearsal on `2e34237` holds for M.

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

- `run` is the clone's script, `2e34237`'s (bash reads it, with `common.sh`, before the merge): its step 1.1 refuses a
  scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-126, D-128, D-131); its gate
  (1.5) counts only the check runs of `ci.yml`'s runs (D-280). Step 1.3 requires M to be `origin/main` after `git
  fetch` and a fast-forward of `HEAD` (`2e34237`), lists the commits from `2e34237` to M (one: M, UX-9's), `Migrations
  added: V17__member_shows_payees.sql`, and under `deploy/` three files: `RUNBOOK.md`, `checks/UX-9.expected` and
  `checks/UX-9.sql`. `finance.caddy`, the postgres service and `pg-backup/finance.conf` don't change.
- `backend/` and `frontend/` change: **both images are new** and both containers are recreated. The api's restart ends
  signed-in sessions and migrates to V17 (`Successfully applied 1 migration to schema "app", now at version v17`): an
  `ALTER TABLE` of `ledger_member` (a few rows) with a default, so it takes a moment.
- 1.7 and 4.3 count the numbers with `numbers.sql` (24 numbers, unchanged: V17 adds no table), the same before and
  after.
- 3.2 keeps the running images (`2e34237`'s, as UX-8's `finish` left them) as
  `:2e34237c415f7eb90aa8359982a8da3bac0837c9` and `:previous`; `/root/finance-tracker.previous` then names `2e34237`.
- 4.4 compares `UX-9.sql`'s output with `UX-9.expected`. A difference in any line is a fault: stop and send the diff.
- **The rollback target after this deploy is `2e34237`**, with no condition of its own: it runs on V17 and ignores the
  column, so every payee is hidden again; its web never calls `PATCH /me` and reads none of the new fields.

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with UX-9's subject (on `feature/family-budget`); `origin/main`
`2e34237c415f7eb90aa8359982a8da3bac0837c9` (UX-8); `origin/feature/family-budget` M if UX-9 is pushed, else
`2e34237c415f7eb90aa8359982a8da3bac0837c9` too; the commits of `origin/main..feature/family-budget`, one: M (or, if
UX-8's deploy record landed first, that commit and M: then this checklist's commits and `previous` lines are the PM's
to restate); `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`, another hash, or any line of `git status`: stop
and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted UX-9
and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see `Updating 2e34237..<M's 7 characters>` and `Fast-forward` for the merge (or `Already up to date.` if
`main` is at M already), the push of both branches (or `Everything up-to-date`), and M in full with its parent
(`2e34237…`) and UX-9's subject. A dirty tree stops the chain before the merge, with no message: run `git status` and tell the PM. `Not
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
- `Clone: 2e34237c415f7eb90aa8359982a8da3bac0837c9 feat: similar entries on New entry, Copy, Save and add another
  keeping the form, two fixes at 375 px, D-453 to D-474 (UX-8)`; `git status --short` printing **nothing**; `previous
  file: 3d1fcb011e2a7ad2d10de9677b0efea6faa51333`.
- `last-good`, `contents` and the history's last lines as UX-8's `finish` left them: `commit=2e34237…`, its two images
  and contents, `source=deploy`, `finish=passed …`; the history ending with UX-8's `good 2e34237…` (and its rollback
  acceptance, if it ran one); the newest run folders UX-8's. UX-8's deploy notes aren't in the runbook yet (D-475):
  compare these lines with them, which the PM holds; "Deployed revisions" records both deploys after UX-9's.
- The api's and the web's containers on UX-8's images (`last-good`'s), started at UX-8's run (or at a later reboot:
  not a stop, but say so); `:previous` and `:3d1fcb0…` UX-7's images (the api `sha256:dc0b4e78…`, web
  `sha256:cf0a66f0…`, as UX-8's checklist kept them); `:latest` the running images.
- D-475, as D-452: this block prints every image ID and content in full (`last-good`, `contents`, the containers,
  `docker image ls --no-trunc` and the tags' contents); send them as printed, so that "Deployed revisions" records them
  in full.
- The api's start: `Schema "app" is up to date. No migration necessary.` the D-25 line "on" and `Started
  FinanceTrackerApplication`; `1`; `600 root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-8
```

You should see `verify UX-8 at 2e34237 …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V16, the D-25 line "on", `UX-8.expected`'s 23
lines, and the 24 numbers. Keep them: step 4 prints them again and step 7 compares with them. Before November's step 12
they are October's figures' **after** numbers, as D4c's and the UX deploys left them; a participant writing in the app
since (the owner's first commit on D4c's code adds his sides to `imported_family_sides`, D-342) explains a difference in
his own lines only.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> UX-9
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot at least 2 hours away; less, and it refuses
  here).
- 1.2: `HEAD: 2e34237 feat: similar entries on New entry, …`, the running images, `Last good deploy: 2e34237 …
  (deploy)`, status `good`, both images "the recorded image", the read-only role's line.
- 1.3: the fetch; the commits from `2e34237` to M, one: M; `Migrations added: V17__member_shows_payees.sql`; under
  `deploy/`: `RUNBOOK.md`, `checks/UX-9.expected`, `checks/UX-9.sql`.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (Backend, Dependency updates, Deploy scripts, Frontend, Web image)`, CI's own only (D-280). 1.6: the UX-9
  files. 1.7: step 3's 24 numbers.
- 1.8: a fresh dump, `PASS`, the before-dump preserved with its SHA-256. Note the dump's name.
- 2: `Deploy <M's 7 characters> (<its subject>), stage UX-9, over 2e34237.`; type the 7 characters.
- 3.1: `Fast-forward`. 3.2: `2e34237`'s images kept as `:2e34237c415f7eb90aa8359982a8da3bac0837c9` and `:previous`,
  the oldest kept revision's tags removed. 3.3: api built (Maven, a few minutes), web built. 3.4: both
  recreated. 3.5: `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5 as
  expected`.
- 4.1: `Successfully applied 1 migration to schema "app", now at version v17`, `Latest row: 17 member shows payees
  true; the highest migration in <M>: V17`, `Started: …` (this run's time). 4.2: the D-25 line "on". 4.3: `The same
  numbers`. 4.4: `UX-9.expected`'s 9 lines. 4.5: `finance.conf: not installed (unchanged)`. 4.6: an after-dump, `PASS`.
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
`new-family skipped` (D-163, local only), `time-zone passed` (2 tests), `dashboard passed` (with UX-7's step 11),
`new-entry passed` (UX-8), `payees passed` (UX-9: A's family expense with a payee, hidden from B; switched on after the
confirmation, B reads it on Activity and the record; a dismissed confirmation leaves it on; switched off, B reads
nothing; A's Entries row with the record's category), `cleanup passed`,
both accounts signed in, their data deleted and signed out, `Password search over the artifacts: 0 hits`, `Result:
PASSED`. D-58 and D-59 apply as in D4b's checklist.

Left to check by hand, before `finish`: nothing. The owner's Entries with Payee Odido, the Category filter on
Электроника and the partner's view of a record with the switch off and on were measured on production's dump (section
3 of UX-9's report, its screenshots). The owner's and the partner's switches stay off after the deploy: turning one on
is each member's own choice in the app, not a step of this deploy.

**6. On the server: finish**, only after step 5, alone in its block; `yes` to both only if step 5's summary says
`Result: PASSED` with 0 password hits; otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify UX-9, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-9
```

You should see `verify UX-9 at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V17, the D-25 line "on", `UX-9.expected`'s 9 lines, and step 3's 24 numbers,
the same. A participant writing meanwhile explains a difference in his own lines only; judge it before going on. From
UX-9's deploy on, step 12's 12.1 and 12.10 use `verify UX-9`.

**8. Acceptance: `rollback.sh 2e34237` goes to its question**, changing nothing. The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:2e34237c415f7eb90aa8359982a8da3bac0837c9 finance-tracker-web:2e34237c415f7eb90aa8359982a8da3bac0837c9; cat /var/lib/finance-deploy/last-good; }
```

You should see `2e34237c415f7eb90aa8359982a8da3bac0837c9`; the api's and the web's previous images twice each (step
2's running images, as UX-8's `finish` left them); and `last-good` with `commit=` M and `finish=passed …`.

`rollback.sh 2e34237`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 2e34237
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: 2e34237 feat: similar entries on New entry, …, the commit HEAD's deploy replaced
(…-<M's 7 characters>); its status, its newest line in the history: good`; step 3 the images accepted; step 4
`Flyway's latest row: 17 member shows payees true; the target's highest migration: V16` and no condition line (the
conditions are for targets below V7, V11, V13 and V14; V17 has none, D-483); then the question, and after `no`:
`REFUSED at "5. Confirmation": not confirmed` and "Nothing changed." Then the block above again: the same lines.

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
`ROLLBACK 2e34237` at its question. It goes to `2e34237`, UX-8's code and its deploy scripts, on V17, which it ignores
(every payee hidden again); no condition of its own. A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 2e34237
```

## UX-8's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after UX-8, the commit UX-8's report names in full. M holds this
checklist, so the checklist can't name M's hash itself: every block below that takes it says `<M>`; type M's full hash
(40 characters) there before pasting the block (D-226). Pasted as it is, bash reads `<M>` as a redirection and runs
nothing of the line. **Stage:** `UX-8` (`deploy/checks/UX-8.sql` and `UX-8.expected`, 23 lines, structure and
invariants only: Flyway V16, the database folding case for Latin, Cyrillic and ё and reading ё as е (D-458), the
eighteen columns the new endpoint reads, no PAYMENT link of a settlement, no categorized posting outside equity, no
unbalanced entry; no count, so nothing in it changes with an import; tried on production's dump
`finance-2026-11-10T0231Z.dump`, at V16). UX-8 is the similar entries on New entry (D-453 to D-460), Copy (D-461),
"Save and add another" keeping the form (D-462), and two fixes at 375 px (D-464): the Entries page's filters and the
header's user button. **The backend gains one read-only endpoint,** `GET /api/entries/matches` (D-463); **no
migration** (Flyway stays at V16), **it writes no data**, no existing endpoint's answer changes, and no stored entry,
import or export changes. **The switch:** on (`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z) before, during
and after. **The suite:** from a clean checkout of M, with `E2E_FAMILY=on`; it replaces the browser checks and the
smoke test (D-51, D-56), and its new spec `new-entry` saves expenses through New entry, finds them among the similar
entries, copies one and a family expense, and checks "Save and add another". **The rollback target:** `3d1fcb0`
(UX-7's code, on the same V16), with no condition of its own: UX-8 has no migration and writes no data, and UX-7's web
never calls the new endpoint. **The time (D-125):** no step between 03:30 and 04:30 UTC; the last block (a rollback
for a site that is down) is the exception. This checklist is for this deploy only.

**When.** At any time the PM chooses. November's step 12 is rehearsed on the code production runs then (D-220). UX-8
changes nothing of the import, so a rehearsal on `3d1fcb0` holds for M.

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

- `run` is the clone's script, `3d1fcb0`'s (bash reads it, with `common.sh`, before the merge): its step 1.1 refuses a
  scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-126, D-128, D-131); its gate
  (1.5) counts only the check runs of `ci.yml`'s runs (D-280). Step 1.3 requires M to be `origin/main` after `git
  fetch` and a fast-forward of `HEAD` (`3d1fcb0`), lists the commits from `3d1fcb0` to M (`625405e`, UX-7's deploy
  recorded, then M, UX-8's), `Migrations added: none`, and under `deploy/` three files: `RUNBOOK.md`,
  `checks/UX-8.expected` and `checks/UX-8.sql`. `finance.caddy`, the postgres service and `pg-backup/finance.conf` don't
  change.
- `backend/` and `frontend/` change: **both images are new** and both containers are recreated. The api's restart ends
  signed-in sessions and finds nothing to migrate (`Schema "app" is up to date. No migration necessary.`).
- 1.7 and 4.3 count the numbers with `numbers.sql` (24 numbers, unchanged), the same before and after.
- 3.2 keeps the running images (`3d1fcb0`'s, as UX-7's `finish` left them: the api UX-6's, kept by UX-7's run, and
  UX-7's web) as `:3d1fcb011e2a7ad2d10de9677b0efea6faa51333` and `:previous`; `/root/finance-tracker.previous` then
  names `3d1fcb0`.
- 4.4 compares `UX-8.sql`'s output with `UX-8.expected`. A difference in any line is a fault: stop and send the diff;
  the case-folding line reading `false` means the new endpoint's text matching (D-458) doesn't hold on this database.
- **The rollback target after this deploy is `3d1fcb0`**, with no condition of its own: the same schema, and no row
  UX-8 writes. `3d1fcb0`'s web has no similar entries and never calls `/api/entries/matches`.

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with UX-8's subject (on `feature/family-budget`); `origin/main`
`3d1fcb011e2a7ad2d10de9677b0efea6faa51333` (UX-7); `origin/feature/family-budget` M if UX-8 is pushed, else
`3d1fcb011e2a7ad2d10de9677b0efea6faa51333` too; the commits of `origin/main..feature/family-budget`, two: `625405e`
and M; `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`, another hash, or any line of `git status`: stop
and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted UX-8
and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see `Updating 3d1fcb0..<M's 7 characters>` and `Fast-forward` for the merge (or `Already up to date.` if
`main` is at M already), the push of both branches (or `Everything up-to-date`), and M in full with its parent and
UX-8's subject. A dirty tree stops the chain before the merge, with no message: run `git status` and tell the PM. `Not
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
- `Clone: 3d1fcb011e2a7ad2d10de9677b0efea6faa51333 feat: the header's two menus, Settings in parts, the period as a list, balances
  as of To, the net's % across 0, the family budget named once in Entries, D-430 to D-451 (UX-7)`; `git status --short`
  printing **nothing**; `previous file: 628a255bbc730209df3304fe3b048e698c4cb75c`.
- `last-good`, `contents` and the history's last lines as UX-7's `finish` left them (the runbook's "Deployed revisions"
  and "Production now"): `commit=3d1fcb0…`, its two images (api
  `sha256:dc0b4e78fc8155233117254ae067d1eb7f4ca6e2f58d92a73b92074a306d1d85`, web
  `sha256:cf0a66f029ec1af2b57769778bf4214c8e85e1f8ce488c29fae23475ae3b9076`) and contents (api
  `sha256:d601edb5b30b9bc369c2e19be143c60d8639c20df5e7073201a46bc8e6899ab1`, web
  `sha256:5880c47461e57e092a503be2adcc6241eec7a16092683428e229a1e40a591870`), `source=deploy`, `finish=passed
  2026-11-10T20:34:40Z`; the history ending with UX-7's `good 3d1fcb0…` and its refused rollback acceptance; the newest
  run folders UX-7's run (`2026-11-10T202047Z-3d1fcb0`) and that acceptance (`2026-11-10T203459Z-rollback-628a255`).
- The api's container on `sha256:dc0b4e78…`, started 2026-11-09T21:08:28Z (UX-6's run; UX-7's kept it running), the
  web's on `sha256:cf0a66f0…`, started at UX-7's run (its time not recorded, D-452), or both at a later reboot (not a
  stop, but say so); `:previous` and `:628a255…` UX-6's images (api `sha256:dc0b4e78…`, the same as the running one,
  web `sha256:7fd3965e…`); `:latest` the running images.
- D-452: this block prints every image ID and content in full (`last-good`, `contents`, the containers, `docker image
  ls --no-trunc` and the tags' contents); send them as printed, so that "Deployed revisions" records them in full.
- The api's start: `Schema "app" is up to date. No migration necessary.` the D-25 line "on" and `Started
  FinanceTrackerApplication`; `1`; `600 root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-7
```

You should see `verify UX-7 at 3d1fcb0 …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V16, the D-25 line "on", `UX-7.expected`'s 9
lines, and the 24 numbers. Keep them: step 4 prints them again and step 7 compares with them. Before November's step 12
they are October's figures' **after** numbers, as D4c's and the UX deploys left them; a participant writing in the app
since (the owner's first commit on D4c's code adds his sides to `imported_family_sides`, D-342) explains a difference in
his own lines only.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> UX-8
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot at least 2 hours away; less, and it refuses
  here).
- 1.2: `HEAD: 3d1fcb0 feat: the header's two menus, Settings in parts, …`, the running images, `Last good deploy:
  3d1fcb0 … (deploy)`, status `good`, both images "the recorded image", the read-only role's
  line.
- 1.3: the fetch; the commits from `3d1fcb0` to M, two: `625405e`, then M; `Migrations added: none`; under `deploy/`:
  `RUNBOOK.md`, `checks/UX-8.expected`, `checks/UX-8.sql`.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (Backend, Dependency updates, Deploy scripts, Frontend, Web image)`, CI's own only (D-280). 1.6: the UX-8
  files. 1.7: step 3's 24 numbers.
- 1.8: a fresh dump, `PASS`, the before-dump preserved with its SHA-256. Note the dump's name.
- 2: `Deploy <M's 7 characters> (<its subject>), stage UX-8, over 3d1fcb0.`; type the 7 characters.
- 3.1: `Fast-forward`. 3.2: `3d1fcb0`'s images kept as `:3d1fcb011e2a7ad2d10de9677b0efea6faa51333` and `:previous`,
  the oldest kept revision's tags removed. 3.3: api built (Maven, a few minutes), web built. 3.4: both
  recreated. 3.5: `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5 as
  expected`.
- 4.1: `Schema "app" is up to date. No migration necessary.`, `Latest row: 16 user date format true; the highest
  migration in <M>: V16`, `Started: …` (this run's time). 4.2: the D-25 line "on". 4.3: `The
  same numbers`. 4.4: `UX-8.expected`'s 23 lines. 4.5: `finance.conf: not installed (unchanged)`. 4.6: an after-dump, `PASS`.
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
`new-family skipped` (D-163, local only), `time-zone passed` (2 tests), `dashboard passed` (with UX-7's step 11), `new-entry passed` (UX-8: two expenses through New entry kept by "Save and
add another", an unchanged save asking first, the similar entries found by part of the payee and narrowed by an amount,
Copy, a family expense found with the shared icon and copied), `cleanup passed`,
both accounts signed in, their data deleted and signed out, `Password search over the artifacts: 0 hits`, `Result:
PASSED`. D-58 and D-59 apply as in D4b's checklist.

Left to check by hand, before `finish`: nothing. The owner's own similar entries (the counts, first rows and the api's
times of section 4 of UX-8's report) were measured on production's dump; how the list, a copy and "Save and add
another" look at 1280 and 375 px is in its screenshots: if the owner wants to try New entry on his own data, a search
is read only, but Copy then Save writes an entry, so it is not a step of this deploy.

**6. On the server: finish**, only after step 5, alone in its block; `yes` to both only if step 5's summary says
`Result: PASSED` with 0 password hits; otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify UX-8, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-8
```

You should see `verify UX-8 at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V16, the D-25 line "on", `UX-8.expected`'s 23 lines, and step 3's 24 numbers, the
same. A participant writing meanwhile explains a difference in his own lines only; judge it before going on. From
UX-8's deploy on, step 12's 12.1 and 12.10 use `verify UX-8`.

**8. Acceptance: `rollback.sh 3d1fcb0` goes to its question**, changing nothing. The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:3d1fcb011e2a7ad2d10de9677b0efea6faa51333 finance-tracker-web:3d1fcb011e2a7ad2d10de9677b0efea6faa51333; cat /var/lib/finance-deploy/last-good; }
```

You should see `3d1fcb011e2a7ad2d10de9677b0efea6faa51333`; the api's and the web's previous images twice each (step
2's running images, as UX-7's `finish` left them: api `sha256:dc0b4e78…`, web `sha256:cf0a66f0…`); and `last-good`
with `commit=` M and `finish=passed …`.

`rollback.sh 3d1fcb0`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 3d1fcb0
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: 3d1fcb0 feat: the header's two menus, Settings in parts, …, the commit HEAD's deploy replaced (…-<M's 7 characters>); its status, its newest line in the history: good`; step 3 the
images accepted; step 4 `Flyway's latest row: 16 user date format true; the target's highest migration: V16` and no
condition line (the conditions are for targets below V7, V11, V13 and V14); then the question, and after `no`:
`REFUSED at "5. Confirmation": not confirmed` and "Nothing changed." Then the block above again: the same lines.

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
`ROLLBACK 3d1fcb0` at its question. It goes to `3d1fcb0`, UX-7's code and its deploy scripts, on the same V16; no
condition of its own. A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 3d1fcb0
```

## UX-7's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after UX-7, the commit UX-7's report names in full. M holds this
checklist, so the checklist can't name M's hash itself: every block below that takes it says `<M>`; type M's full hash
(40 characters) there before pasting the block (D-226). Pasted as it is, bash reads `<M>` as a redirection and runs
nothing of the line. **Stage:** `UX-7` (`deploy/checks/UX-7.sql` and `UX-7.expected`, 9 lines, structure and invariants
only: Flyway V16, the five columns D-442's Entries row reads, every debt account of a family budget a system account
named `FAMILY_DEBT_<its budget's id>` (with an optional `_<n>`), no categorized posting outside equity, no unbalanced
entry; no count, so nothing in it changes with an import; tried on production's dump `finance-2026-11-10T0231Z.dump`,
at V16). UX-7 is the header's two menus (D-433 to D-436), Settings in parts with Import and Export (D-437, D-438), the
Period as a list (D-432), balances as of To, or today while the period runs (D-430, D-431, D-443), the net's % across
0 (D-439, D-440) and a family budget named once in the Entries list (D-441, D-442). **Frontend only:** **no
migration** (Flyway stays at V16), **it writes no data**, and no stored entry, import or export changes; the Import and
Export pages move to `/settings/import` and `/settings/export`, and `/import` and `/export` lead there. **The switch:** on (`FAMILY_LEDGERS_ENABLED=true` since
2026-10-03T09:25:40Z) before, during and after. **The suite:** from a clean checkout of M, with `E2E_FAMILY=on`; it
replaces the browser checks and the smoke test (D-51, D-56); every spec reaches the header through its menus and Settings
through its parts (D-449), and the `dashboard` spec's step 2 uses the Period list and its new step 11, on the demo,
goes through both menus, each of Settings' parts and "Demo household"'s header, and checks the header at 375 px.
**The rollback target:** `628a255` (UX-6's code, on the same V16), with no condition of its own: UX-7 has no migration
and writes no data. **The time (D-125):** no step between 03:30 and 04:30 UTC; the last block (a rollback for a site that is down) is
the exception. This checklist is for this deploy only.

**When.** At any time the PM chooses. November's step 12 is rehearsed on the code production runs then (D-220). UX-7
changes nothing of the import but where its page is (Settings, Import), so a rehearsal on `628a255` holds for M.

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

- `run` is the clone's script, `628a255`'s (bash reads it, with `common.sh`, before the merge): its step 1.1 refuses a
  scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-126, D-128, D-131); its gate
  (1.5) counts only the check runs of `ci.yml`'s runs (D-280). Step 1.3 requires M to be `origin/main` after `git
  fetch` and a fast-forward of `HEAD` (`628a255`), lists the commits from `628a255` to M (`e0a1830`, UX-6's deploy
  recorded, then M, UX-7's), `Migrations added: none`, and under `deploy/` three files: `RUNBOOK.md`,
  `checks/UX-7.expected` and `checks/UX-7.sql`. `finance.caddy`, the postgres service and `pg-backup/finance.conf` don't
  change.
- Only `frontend/` changes. Both images are built: the web image changes and its container is recreated; the api's is
  built from the same `backend/` and should come out with the content it has, so its container may keep running (as
  in UX-5's deploy). Either way is no fault; a recreated api ends signed-in sessions and finds nothing to migrate
  (`Schema "app" is up to date. No migration necessary.`).
- 1.7 and 4.3 count the numbers with `numbers.sql` (24 numbers, unchanged), the same before and after.
- 3.2 keeps the running images (`628a255`'s, as UX-6's `finish` left them) as
  `:628a255bbc730209df3304fe3b048e698c4cb75c` and `:previous`; `/root/finance-tracker.previous` then names `628a255`.
- 4.4 compares `UX-7.sql`'s output with `UX-7.expected`. A difference in any line is a fault: stop and send the diff.
- **The rollback target after this deploy is `628a255`**, with no condition of its own: the same schema, and no row
  UX-7 writes. `628a255`'s web has `/import` and `/export` at their old paths and the old header; a link to
  `/settings/<part>` is an unknown path there and opens the dashboard.

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with UX-7's subject (on `feature/family-budget`); `origin/main`
`628a255bbc730209df3304fe3b048e698c4cb75c` (UX-6); `origin/feature/family-budget` M if UX-7 is pushed, else
`628a255bbc730209df3304fe3b048e698c4cb75c` too; the commits of `origin/main..feature/family-budget`, two: `e0a1830`
and M; `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`, another hash, or any line of `git status`: stop
and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted UX-7
and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see `Updating 628a255..<M's 7 characters>` and `Fast-forward` for the merge (or `Already up to date.` if
`main` is at M already), the push of both branches (or `Everything up-to-date`), and M in full with its parent and
UX-7's subject. A dirty tree stops the chain before the merge, with no message: run `git status` and tell the PM. `Not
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
- `Clone: 628a255bbc730209df3304fe3b048e698c4cb75c feat: the scope chooses the family budget, a shared icon in the cash
  flow table, the cash flow's scope FAMILY, D-419 to D-428 (UX-6)`; `git status --short` printing **nothing**;
  `previous file: 18b86d0a3eee9546b228d855c2c8eed00e5b8721`.
- `last-good`, `contents` and the history's last lines as UX-6's `finish` left them (the runbook's "Deployed revisions"
  and "Production now"): `commit=628a255…`, its two images (api `sha256:dc0b4e78…`, web `sha256:7fd3965e…`) and
  contents (`sha256:d601edb5…`, `sha256:3ac5a3b9…`), `source=deploy`, `finish=passed 2026-11-09T21:16:20Z`; the history
  ending with UX-6's `good 628a255…` and its refused rollback acceptance; the newest run folders UX-6's run
  (`2026-11-09T210648Z-628a255`) and that acceptance (`2026-11-09T211700Z-rollback-18b86d0`).
- The api's container on `sha256:dc0b4e78…`, started 2026-11-09T21:08:28Z (UX-6's run), the web's on
  `sha256:7fd3965e…`, started at UX-6's run (its time not recorded, D-429), or both at a later reboot (not a stop, but
  say so); `:previous` and `:18b86d0…` UX-5's images (api `sha256:f514826ad16e…`, web `sha256:43d2c9386622…`);
  `:latest` the running images.
- D-429: this block prints every image ID and content in full (`last-good`, `contents`, the containers, `docker image
  ls --no-trunc` and the tags' contents); send them as printed, so that "Deployed revisions" records UX-6's images in
  full this time.
- The api's start: `Schema "app" is up to date. No migration necessary.` the D-25 line "on" and `Started
  FinanceTrackerApplication`; `1`; `600 root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-7
```

You should see `verify UX-6 at 628a255 …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V16, the D-25 line "on", `UX-6.expected`'s 14
lines, and the 24 numbers. Keep them: step 4 prints them again and step 7 compares with them. Before November's step 12
they are October's figures' **after** numbers, as D4c's and the UX deploys left them; a participant writing in the app
since (the owner's first commit on D4c's code adds his sides to `imported_family_sides`, D-342) explains a difference in
his own lines only.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> UX-7
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot at least 2 hours away; less, and it refuses
  here).
- 1.2: `HEAD: 628a255 feat: the scope chooses the family budget, a shared icon in the cash flow table, …`, the running
  images, `Last good deploy: 628a255 … (deploy)`, status `good`, both images "the recorded image", the read-only role's
  line.
- 1.3: the fetch; the commits from `628a255` to M, two: `e0a1830`, then M; `Migrations added: none`; under `deploy/`:
  `RUNBOOK.md`, `checks/UX-7.expected`, `checks/UX-7.sql`.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (Backend, Dependency updates, Deploy scripts, Frontend, Web image)`, CI's own only (D-280). 1.6: the UX-7
  files. 1.7: step 3's 24 numbers.
- 1.8: a fresh dump, `PASS`, the before-dump preserved with its SHA-256. Note the dump's name.
- 2: `Deploy <M's 7 characters> (<its subject>), stage UX-7, over 628a255.`; type the 7 characters.
- 3.1: `Fast-forward`. 3.2: `628a255`'s images kept as `:628a255bbc730209df3304fe3b048e698c4cb75c` and `:previous`,
  the oldest kept revision's tags removed. 3.3: api built (from cache, or Maven: a few minutes), web built. 3.4: web
  recreated, the api recreated or kept running (above). 3.5: `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5 as
  expected`.
- 4.1: `Schema "app" is up to date. No migration necessary.`, `Latest row: 16 user date format true; the highest
  migration in <M>: V16`, `Started: …` (UX-6's 21:08:28Z if the api kept running). 4.2: the D-25 line "on". 4.3: `The
  same numbers`. 4.4: `UX-7.expected`'s 9 lines. 4.5: `finance.conf: not installed (unchanged)`. 4.6: an after-dump, `PASS`.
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
`new-family skipped` (D-163, local only), `time-zone passed` (2 tests), `dashboard passed` (with step 2 on the Period
list, UX-3's step 7, UX-4's step 8, UX-5's step 9, UX-6's step 10 and UX-7's step 11: both menus, each of Settings'
parts, an old `/export` link, "Demo household"'s header and "← My finances", the header at 375 px), `cleanup passed`,
both accounts signed in, their data deleted and signed out, `Password search over the artifacts: 0 hits`, `Result:
PASSED`. D-58 and D-59 apply as in D4b's checklist.

Left to check by hand, before `finish`: nothing. The owner's own Entries rows of 2026-10-30 and 2026-10-31 and the
presets whose Net and a comparison's Net have opposite signs or a 0 are section 4 of UX-7's report, on production's
dump; how the menus look at 1280 and 375 px is in its screenshots: if the owner wants to look at his own pages, it is
read only, and not a step of this deploy.

**6. On the server: finish**, only after step 5, alone in its block; `yes` to both only if step 5's summary says
`Result: PASSED` with 0 password hits; otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify UX-7, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-7
```

You should see `verify UX-7 at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V16, the D-25 line "on", `UX-7.expected`'s 9 lines, and step 3's 24 numbers, the
same. A participant writing meanwhile explains a difference in his own lines only; judge it before going on. From
UX-7's deploy on, step 12's 12.1 and 12.10 use `verify UX-7`, and its 12.3 and 12.6 open Import from Settings.

**8. Acceptance: `rollback.sh 628a255` goes to its question**, changing nothing. The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:628a255bbc730209df3304fe3b048e698c4cb75c finance-tracker-web:628a255bbc730209df3304fe3b048e698c4cb75c; cat /var/lib/finance-deploy/last-good; }
```

You should see `628a255bbc730209df3304fe3b048e698c4cb75c`; the api's and the web's previous images twice each (step
2's running images, as UX-6's `finish` left them: api `sha256:dc0b4e78…`, web `sha256:7fd3965e…`); and `last-good`
with `commit=` M and `finish=passed …`.

`rollback.sh 628a255`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 628a255
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: 628a255 feat: the scope chooses the family budget, a shared icon in the cash flow table,
…, the commit HEAD's deploy replaced (…-<M's 7 characters>); its status, its newest line in the history: good`; step 3 the
images accepted; step 4 `Flyway's latest row: 16 user date format true; the target's highest migration: V16` and no
condition line (the conditions are for targets below V7, V11, V13 and V14); then the question, and after `no`:
`REFUSED at "5. Confirmation": not confirmed` and "Nothing changed." Then the block above again: the same lines.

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
`ROLLBACK 628a255` at its question. It goes to `628a255`, UX-6's code and its deploy scripts, on the same V16; no
condition of its own. A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 628a255
```

## UX-6's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after UX-6, the commit UX-6's report names in full. M holds this
checklist, so the checklist can't name M's hash itself: every block below that takes it says `<M>`; type M's full hash
(40 characters) there before pasting the block (D-226). Pasted as it is, bash reads `<M>` as a redirection and runs
nothing of the line. **Stage:** `UX-6` (`deploy/checks/UX-6.sql` and `UX-6.expected`, 14 lines, structure and invariants
only: Flyway V16, the ten columns the cash flow's scopes read, no SHARE link without a record of its budget naming a
payer, no categorized posting outside equity, no unbalanced entry; no count, so nothing in it changes with an import;
tried on production's dump `finance-2026-11-08T1001Z.dump`, at V16). UX-6 is the dashboard's "Show" choosing the family
budget, with "Records" below it (D-420), a shared icon in place of the budget's name in the cash flow table (D-419),
and the cash flow report's scope `FAMILY` (D-421). **Frontend and backend:** the backend gains only that scope (a
value of `scope` on `/api/reports/cash-flow`, read only), **no migration** (Flyway stays at V16), **it writes no
data**, and no stored entry, import or export changes. **The switch:** on (`FAMILY_LEDGERS_ENABLED=true` since
2026-10-03T09:25:40Z) before, during and after. **The suite:** from a clean checkout of M, with `E2E_FAMILY=on`; it
replaces the browser checks and the smoke test (D-51, D-56); its `dashboard` spec's step 3 now chooses the budget and
its records (D-420), and its new step 10, on the demo, finds the shared icon named "Shared: Demo household", chooses
"Demo household" and each of "Records", and checks the URL and the scope each asks the API for. **The rollback
target:** `18b86d0` (UX-5's code, on the same V16), with no condition of its own: UX-6 has no migration and writes no
data. **The time (D-125):** no step between 03:30 and 04:30 UTC; the last block (a rollback for a site that is down) is
the exception. This checklist is for this deploy only.

**When.** At any time the PM chooses. November's step 12 is rehearsed on the code production runs then (D-220). UX-6
changes nothing of the import, so a rehearsal on `18b86d0` holds for M.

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

- `run` is the clone's script, `18b86d0`'s (bash reads it, with `common.sh`, before the merge): its step 1.1 refuses a
  scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-126, D-128, D-131); its gate
  (1.5) counts only the check runs of `ci.yml`'s runs (D-280). Step 1.3 requires M to be `origin/main` after `git
  fetch` and a fast-forward of `HEAD` (`18b86d0`), lists the commits from `18b86d0` to M (`17f2a7e`, UX-5's deploy
  recorded, then M, UX-6's), `Migrations added: none`, and under `deploy/` three files: `RUNBOOK.md`,
  `checks/UX-6.expected` and `checks/UX-6.sql`. `finance.caddy`, the postgres service and `pg-backup/finance.conf` don't
  change.
- `backend/` and `frontend/` change. Both images are rebuilt with new content and both containers recreated (the api's
  Maven build takes a few minutes). The recreated api ends signed-in sessions and finds nothing to migrate (`Schema
  "app" is up to date. No migration necessary.`).
- 1.7 and 4.3 count the numbers with `numbers.sql` (24 numbers, unchanged), the same before and after.
- 3.2 keeps the running images (`18b86d0`'s, as UX-5's `finish` left them: the api's the same as UX-4's, since UX-5
  kept its container) as `:18b86d0a3eee9546b228d855c2c8eed00e5b8721` and `:previous`; `/root/finance-tracker.previous`
  then names `18b86d0`.
- 4.4 compares `UX-6.sql`'s output with `UX-6.expected`. A difference in any line is a fault: stop and send the diff.
- **The rollback target after this deploy is `18b86d0`**, with no condition of its own: the same schema, and no row
  UX-6 writes. `18b86d0`'s api has no scope `FAMILY` and answers it 400; its dashboard never asks for it.

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with UX-6's subject (on `feature/family-budget`); `origin/main`
`18b86d0a3eee9546b228d855c2c8eed00e5b8721` (UX-5); `origin/feature/family-budget` M if UX-6 is pushed, else
`18b86d0a3eee9546b228d855c2c8eed00e5b8721` too; the commits of `origin/main..feature/family-budget`, two: `17f2a7e`
and M; `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`, another hash, or any line of `git status`: stop
and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted UX-6
and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see `Updating 18b86d0..<M's 7 characters>` and `Fast-forward` for the merge (or `Already up to date.` if
`main` is at M already), the push of both branches (or `Everything up-to-date`), and M in full with its parent and
UX-6's subject. A dirty tree stops the chain before the merge, with no message: run `git status` and tell the PM. `Not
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
- `Clone: 18b86d0a3eee9546b228d855c2c8eed00e5b8721 fix: the chart by range oldest first and its axis labels apart at
  375 px, D-413 to D-417 (UX-5)`; `git status --short` printing **nothing**; `previous file:
  737af9d7db382ff26f292493ee4b2f4a10315039`.
- `last-good`, `contents` and the history's last lines as UX-5's `finish` left them (the runbook's "Deployed revisions"
  and "Production now"): `commit=18b86d0…`, its two images (api `sha256:f514826ad16e…`, web `sha256:43d2c9386622…`)
  and contents (`sha256:d898a8dffeb0…`, `sha256:c68c3f63f27d…`), `source=deploy`, `finish=passed
  2026-11-09T13:58:16Z`; the history ending with UX-5's `good 18b86d0…` and its refused rollback acceptance; the newest
  run folders UX-5's run (`2026-11-09T124739Z-18b86d0`) and that acceptance (`2026-11-09T135956Z-rollback-737af9d`).
- The api's container on `sha256:f514826ad16e…`, started 2026-11-08T22:10:53Z (UX-4's run; UX-5 kept it), the web's on
  `sha256:43d2c9386622…`, started at UX-5's run (its time not recorded), or both at a later reboot (not a stop, but
  say so); `:previous` and `:737af9d…` UX-4's images (api `sha256:f514826ad16e…`, the running api's too, web
  `sha256:f46b1b0c842a…`); `:latest` the running images.
- The api's start: `Schema "app" is up to date. No migration necessary.` the D-25 line "on" and `Started
  FinanceTrackerApplication`; `1`; `600 root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-5
```

You should see `verify UX-5 at 18b86d0 …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V16, the D-25 line "on", `UX-5.expected`'s 8
lines, and the 24 numbers. Keep them: step 4 prints them again and step 7 compares with them. Before November's step 12
they are October's figures' **after** numbers, as D4c's and the UX deploys left them; a participant writing in the app
since (the owner's first commit on D4c's code adds his sides to `imported_family_sides`, D-342) explains a difference in
his own lines only.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> UX-6
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot at least 2 hours away; less, and it refuses
  here).
- 1.2: `HEAD: 18b86d0 fix: the chart by range oldest first and its axis labels apart at 375 px, …`, the running
  images, `Last good deploy: 18b86d0 … (deploy)`, status `good`, both images "the recorded image", the read-only role's
  line.
- 1.3: the fetch; the commits from `18b86d0` to M, two: `17f2a7e`, then M; `Migrations added: none`; under `deploy/`:
  `RUNBOOK.md`, `checks/UX-6.expected`, `checks/UX-6.sql`.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (Backend, Dependency updates, Deploy scripts, Frontend, Web image)`, CI's own only (D-280). 1.6: the UX-6
  files. 1.7: step 3's 24 numbers.
- 1.8: a fresh dump, `PASS`, the before-dump preserved with its SHA-256. Note the dump's name.
- 2: `Deploy <M's 7 characters> (<its subject>), stage UX-6, over 18b86d0.`; type the 7 characters.
- 3.1: `Fast-forward`. 3.2: `18b86d0`'s images kept as `:18b86d0a3eee9546b228d855c2c8eed00e5b8721` and `:previous`,
  the oldest kept revision's tags removed. 3.3: api built (Maven: a few minutes), web built. 3.4: both recreated.
  3.5: `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5 as expected`.
- 4.1: `Schema "app" is up to date. No migration necessary.`, `Latest row: 16 user date format true; the highest
  migration in <M>: V16`, `Started: …` (this run's time). 4.2: the D-25 line "on". 4.3: `The same numbers`. 4.4:
  `UX-6.expected`'s 14 lines. 4.5: `finance.conf: not installed (unchanged)`. 4.6: an after-dump, `PASS`.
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
`new-family skipped` (D-163, local only), `time-zone passed` (2 tests), `dashboard passed` (with step 3 on the
budget's buttons and "Records", UX-3's step 7, UX-4's step 8, UX-5's step 9 and UX-6's step 10: the shared icon on the
demo's rows, "Demo household" chosen, each of "Records" in the URL and the API's scope, 375 px), `cleanup passed`,
both accounts signed in, their data deleted and signed out, `Password search over the artifacts: 0 hits`, `Result:
PASSED`. D-58 and D-59 apply as in D4b's checklist.

Left to check by hand, before `finish`: nothing. The scopes' figures are section 4 of UX-6's report (on production's
dump: Personal plus the budget's All records against All, and My records plus Others' records against All records, in
the base currency) and the backend's `checkCashFlowScopes` (D-421); how the icon looks is in the report's screenshots
only: if the owner wants to look at his own dashboard, it is read only, and not a step of this deploy.

**6. On the server: finish**, only after step 5, alone in its block; `yes` to both only if step 5's summary says
`Result: PASSED` with 0 password hits; otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify UX-6, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-7
```

You should see `verify UX-6 at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V16, the D-25 line "on", `UX-6.expected`'s 14 lines, and step 3's 24 numbers, the
same. A participant writing meanwhile explains a difference in his own lines only; judge it before going on. From
UX-6's deploy on, step 12's 12.1 and 12.10 use `verify UX-6`.

**8. Acceptance: `rollback.sh 18b86d0` goes to its question**, changing nothing. The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:18b86d0a3eee9546b228d855c2c8eed00e5b8721 finance-tracker-web:18b86d0a3eee9546b228d855c2c8eed00e5b8721; cat /var/lib/finance-deploy/last-good; }
```

You should see `18b86d0a3eee9546b228d855c2c8eed00e5b8721`; the api's and the web's previous images twice each (step
2's running images, as UX-5's `finish` left them: api `sha256:f514826ad16e…`, web `sha256:43d2c9386622…`); and
`last-good` with `commit=` M and `finish=passed …`.

`rollback.sh 18b86d0`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 18b86d0
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: 18b86d0 fix: the chart by range oldest first and its axis labels apart at 375 px, …, the
commit HEAD's deploy replaced (…-<M's 7 characters>); its status, its newest line in the history: good`; step 3 the
images accepted; step 4 `Flyway's latest row: 16 user date format true; the target's highest migration: V16` and no
condition line (the conditions are for targets below V7, V11, V13 and V14); then the question, and after `no`:
`REFUSED at "5. Confirmation": not confirmed` and "Nothing changed." Then the block above again: the same lines.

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
`ROLLBACK 18b86d0` at its question. It goes to `18b86d0`, UX-5's code and its deploy scripts, on the same V16; no
condition of its own. A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 18b86d0
```

## UX-5's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after UX-5, the commit UX-5's report names in full. M holds this
checklist, so the checklist can't name M's hash itself: every block below that takes it says `<M>`; type M's full hash
(40 characters) there before pasting the block (D-226). Pasted as it is, bash reads `<M>` as a redirection and runs
nothing of the line. **Stage:** `UX-5` (`deploy/checks/UX-5.sql` and `UX-5.expected`, 8 lines, structure and invariants
only: Flyway V16, the five columns the cash flow report reads, no categorized posting outside equity, no unbalanced
entry; no count, so nothing in it changes with an import; tried on production's dump `finance-2026-11-08T1001Z.dump`,
at V16). UX-5 is the dashboard's income and expenses compared with the same period a year earlier and with the previous
one (D-393 to D-400): the cash flow table by range, the chart with the comparisons, the totals' changes, a running
period to date, four more period buttons. **Frontend only:** no backend or API change, **no migration** (Flyway stays
at V16), **it writes no data**, and no stored entry, import or export changes (D-401). **The switch:** on
(`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z) before, during and after. **The suite:** from a clean
checkout of M, with `E2E_FAMILY=on`; it replaces the browser checks and the smoke test (D-51, D-56); its `dashboard`
spec now also has step 9: on the demo, "Previous month"'s table headed by the period, the year earlier and the previous
period, one category's figures and change against the test's own computation from the API, "This month" to date, and
"Compare with" in the URL and the chart's legend (D-393, D-396, D-399). **The rollback target:** `737af9d` (UX-4's
code, on the same V16), with no condition of its own: UX-5 has no migration and writes no data. **The time (D-125):** no step between 03:30 and 04:30 UTC; the last block (a rollback for a site that is down) is
the exception. This checklist is for this deploy only.

**When.** At any time the PM chooses. November's step 12 is rehearsed on the code production runs then (D-220). UX-5
changes nothing of the import, so a rehearsal on `737af9d` holds for M.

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

- `run` is the clone's script, `737af9d`'s (bash reads it, with `common.sh`, before the merge): its step 1.1 refuses a
  scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-126, D-128, D-131); its gate
  (1.5) counts only the check runs of `ci.yml`'s runs (D-280). Step 1.3 requires M to be `origin/main` after `git
  fetch` and a fast-forward of `HEAD` (`737af9d`), lists the commits from `737af9d` to M (`4f83694`, UX-4's deploy
  recorded, `b16a1b7`, UX-5's, then M, its third commit), `Migrations added: none`, and under `deploy/` three files: `RUNBOOK.md`,
  `checks/UX-5.expected` and `checks/UX-5.sql`. `finance.caddy`, the postgres service and `pg-backup/finance.conf` don't
  change.
- Only `frontend/` changes. Both images are built: the web image changes and its container is recreated; the api's is
  built from the same `backend/` and should come out with the content it has, so its container may keep running (as
  in OPS-2's and OPS-2b's deploys). Either way is no fault; a recreated api ends signed-in sessions and finds nothing to
  migrate (`Schema "app" is up to date. No migration necessary.`).
- 1.7 and 4.3 count the numbers with `numbers.sql` (24 numbers, unchanged), the same before and after.
- 3.2 keeps the running images (`737af9d`'s, as UX-4's `finish` left them) as
  `:737af9d7db382ff26f292493ee4b2f4a10315039` and `:previous`; `/root/finance-tracker.previous` then names `737af9d`.
- 4.4 compares `UX-5.sql`'s output with `UX-5.expected`. A difference in any line is a fault: stop and send the diff.
- **The rollback target after this deploy is `737af9d`**, with no condition of its own: the same schema, and no row
  UX-5 writes.

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with UX-5's subject (on `feature/family-budget`); `origin/main`
`737af9d7db382ff26f292493ee4b2f4a10315039` (UX-4); `origin/feature/family-budget` M if UX-5 is pushed, else
`737af9d7db382ff26f292493ee4b2f4a10315039` too; the commits of `origin/main..feature/family-budget`, three: `4f83694`,
`b16a1b7` and M; `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`, another hash, or any line
of `git status`: stop and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted UX-5
and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see `Updating 737af9d..<M's 7 characters>` and `Fast-forward` for the merge (or `Already up to date.` if
`main` is at M already), the push of both branches (or `Everything up-to-date`), and M in full with its parent and
UX-5's subject. A dirty tree stops the chain before the merge, with no message: run `git status` and tell the PM. `Not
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
- `Clone: 737af9d7db382ff26f292493ee4b2f4a10315039 feat: the Accounts page's archived amounts and 375 px, no decision
  number in a screen's text, D-386 to D-391 (UX-4)`; `git status --short` printing **nothing**; `previous file:
  7bacaf07e775fd8f6d635c7b6575b6fe3afacace`.
- `last-good`, `contents` and the history's last lines as UX-4's `finish` left them (the runbook's "Deployed revisions"
  and "Production now"): `commit=737af9d…`, its two images (api `sha256:f514826a…`, web `sha256:f46b1b0c…`) and
  contents (`sha256:d898a8df…`, `sha256:24e0023a…`), `source=deploy`, `finish=passed 2026-11-08T22:15:20Z`; the
  history ending with UX-4's `good 737af9d…` and its refused rollback acceptance; the newest run folders UX-4's run
  (`2026-11-08T215652Z-737af9d`) and that acceptance (`2026-11-08T221534Z-rollback-7bacaf0`).
- The containers on the images of `last-good` (and their contents), started at UX-4's run (its time not recorded,
  D-392) or at a later reboot (not a stop, but say so); `:previous` and `:7bacaf0…` as UX-4's 3.2 left them (UX-3's
  images, `43612dbd…` and `4c4a815b…`); `:latest` the running images.
- D-392: this block prints every image ID and content in full; send them as printed, so that "Deployed revisions"
  records UX-4's images in full this time.
- The api's start: `Schema "app" is up to date. No migration necessary.` the D-25 line "on" and `Started FinanceTrackerApplication`; `1`; `600 root` for
  `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-4
```

You should see `verify UX-4 at 737af9d …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V16, the D-25 line "on", `UX-4.expected`'s 9
lines, and the 24 numbers. Keep them: step 4 prints them again and step 7 compares with them. Before November's step 12
they are October's figures' **after** numbers, as D4c's, UX-2's, UX-3's and UX-4's deploys left them; a participant writing in the app
since (the owner's first commit on D4c's code adds his sides to `imported_family_sides`, D-342) explains a difference in
his own lines only.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> UX-5
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot at least 2 hours away; less, and it refuses
  here).
- 1.2: `HEAD: 737af9d feat: the Accounts page's archived amounts and 375 px, …`, the running images, `Last good
  deploy: 737af9d … (deploy)`, status `good`, both images "the recorded image", the read-only role's line.
- 1.3: the fetch; the commits from `737af9d` to M, three: `4f83694`, `b16a1b7`, then M; `Migrations added:
  none`; under `deploy/`: `RUNBOOK.md`, `checks/UX-5.expected`, `checks/UX-5.sql`.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (Backend, Dependency updates, Deploy scripts, Frontend, Web image)`, CI's own only (D-280). 1.6: the UX-5
  files. 1.7: step 3's 24 numbers.
- 1.8: a fresh dump, `PASS`, the before-dump preserved with its SHA-256. Note the dump's name.
- 2: `Deploy <M's 7 characters> (<its subject>), stage UX-5, over 737af9d.`; type the 7 characters.
- 3.1: `Fast-forward`. 3.2: `737af9d`'s images kept as `:737af9d7db382ff26f292493ee4b2f4a10315039` and `:previous`,
  the oldest kept revision's tags removed. 3.3: api built (from cache, or Maven: a few minutes), web built. 3.4: web
  recreated, the api recreated or kept running (above). 3.5:
  `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5 as expected`.
- 4.1: `Schema "app" is up to date. No migration necessary.`, `Latest row: 16 user date format true; the highest
  migration in <M>: V16`, `Started: …`. 4.2: the D-25 line "on". 4.3: `The same numbers`. 4.4: `UX-5.expected`'s 8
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
`new-family skipped` (D-163, local only), `time-zone passed` (2 tests), `dashboard passed` (with UX-3's step 7, UX-4's
step 8 and UX-5's step 9: "Previous month" compared, a category's figures and change against the API's answers,
"This month" to date, "Compare with"), `cleanup passed`, both
accounts signed in, their data deleted and signed out, `Password search over the artifacts: 0 hits`, `Result: PASSED`.
D-58 and D-59 apply as in D4b's checklist.

Left to check by hand, before `finish`: nothing. The comparisons' figures are step 9 of `dashboard` (against the API's
answers) and section 5 of UX-5's report (every column against `737af9d`'s table, on production's dump). How the chart
looks (the dashed comparison lines, their colours) is in the report's screenshots only: if the owner wants to look at
his own dashboard, it is read only, and not a step of this deploy.

**6. On the server: finish**, only after step 5, alone in its block; `yes` to both only if step 5's summary says
`Result: PASSED` with 0 password hits; otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify UX-5, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-5
```

You should see `verify UX-5 at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V16, the D-25 line "on", `UX-5.expected`'s 8 lines, and step 3's 24 numbers, the same.
A participant writing meanwhile explains a difference in his own lines only; judge it before going on. From UX-5's
deploy on, step 12's 12.1 and 12.10 use `verify UX-5`.

**8. Acceptance: `rollback.sh 737af9d` goes to its question**, changing nothing. The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:737af9d7db382ff26f292493ee4b2f4a10315039 finance-tracker-web:737af9d7db382ff26f292493ee4b2f4a10315039; cat /var/lib/finance-deploy/last-good; }
```

You should see `737af9d7db382ff26f292493ee4b2f4a10315039`; the api's and the web's previous images twice each (step
2's running images, as UX-4's `finish` left them: api `sha256:f514826a…`, web `sha256:f46b1b0c…`); and `last-good`
with `commit=` M and `finish=passed …`.

`rollback.sh 737af9d`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 737af9d
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: 737af9d feat: the Accounts page's archived amounts and 375 px, …, the commit HEAD's deploy replaced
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
`ROLLBACK 737af9d` at its question. It goes to `737af9d`, UX-4's code and its deploy scripts, on the same V16; no
condition of its own. A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 737af9d
```
