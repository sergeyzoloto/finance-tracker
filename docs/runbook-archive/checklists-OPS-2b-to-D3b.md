# Runbook archive: deploy checklists, OPS-2b to D3b (2026-10-05 to 2026-10-12)

Moved verbatim from [deploy/RUNBOOK.md](../../deploy/RUNBOOK.md) (D-1447, D-1448); only link targets differ. Deployed stages' records: never run them again.

## D3b's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after D3b, the last commit D3b's report names in full. M holds
this checklist, so the checklist can't name M's hash itself: the report does, and every block below that takes it says
`<M>`; type M's full hash (40 characters) there before pasting the block. Pasted as it is, bash reads `<M>` as a
redirection from a file `M` that doesn't exist, and runs nothing. **Stage:** `D3b` (`deploy/checks/D3b.sql` and
`D3b.expected`, 29 lines: F8f's 23 and V14's 6). D3b is the Excel import's code (D-137): the importer, its page, the
browser's filter of the partner's file (D-140), settlement sides on accounts that require a counterparty and on
FX_EXCHANGE (D-148, D-71), and **V14** (additive: `journal_entry.import_hash` and `import_version`, the table
`imported_entry_deleted` and its trigger; D-139, D-150). **It imports nothing**: the production import is D3b-run, step
10, a task of its own after this deploy is accepted. **The switch:** on (`FAMILY_LEDGERS_ENABLED=true` since
2026-10-03T09:25:40Z) before, during and after this deploy. **The suite:** run from a clean checkout of M itself, with
`E2E_FAMILY=on`; it replaces the browser checks and the smoke test (D-51, D-56); its specs are F8e's and the new
`import` (on the synthetic export of `backend/src/test/resources/import/`, which Delete all my data removes with its
family budget, D-36). **The rollback target:** `fe35e26`, with V14's condition (D-148). **The time (D-125):** no step of
this checklist between 03:30 and 04:30 UTC, when the host may reboot by itself; the last block (a rollback for a site
that is down) is the exception. This checklist is for this deploy only.

Rules for every block (CLAUDE.md, "Deploy checklists"): paste one block at a time, and the next only once the shell
prompt (`root@auth-1:…#` on the server, yours on the laptop) has returned. A server block starts with
`cd /opt/finance-tracker &&`, or is wrapped in `cd /opt/finance-tracker && {` … `}`, so that pasted on the laptop it
does nothing. A command that asks a question (`deploy.sh run`, `finish`, `rollback.sh`, and on the laptop
`npm run e2e:prod`) is alone in its block; type its answer on the keyboard, after the question, never paste it. Every
laptop git command that can page runs as `git --no-pager`, and a dirty tree stops a chain (`test -z "$(git status
--porcelain)"`), D-127.

What runs and why:

- `run` is the clone's script, `fe35e26`'s (bash reads it, with `common.sh`, before the merge): **the first deploy whose
  `run` applies D-126 and D-131 by itself**. Its step 1.1 prints `Scheduled shutdown: none (…)`, or a reboot with how far
  away it is and goes on, and refuses a scheduled shutdown less than 2 hours away, a passed one, or a file it can't
  parse (D-128), before CI, any backup and any image. Step 2 still prints the file (D-127). Step 1.3 requires M to be
  `origin/main` after `git fetch` and a fast-forward of `HEAD` (`fe35e26`), lists the commits from `fe35e26` to M (D3b's,
  the last of them M), `Migrations added:` V14 (`V14__import_sync_of_personal_entries.sql`), and under `deploy/` eight
  files: `RUNBOOK.md`, `checks/D3b.expected`, `checks/D3b.sql`, `checks/numbers.sql`, `rollback.sh`, `tests/mutate.sh`,
  `tests/run.sh` and `tests/stubs/docker`. `finance.caddy`, the postgres service and `pg-backup/finance.conf` don't
  change.
- Both images' build contexts change (`backend/`, `frontend/`): both are rebuilt with new content and recreated, and
  signed-in browser sessions end. The api starts on V13, applies V14 (a few milliseconds: two nullable columns, a
  table, a function and a trigger), and starts.
- 1.7 and 4.3 count the numbers with `numbers.sql` as `fe35e26` has it (21 numbers; `run` reads that file from the
  running commit before the merge), the same before and after. M's `numbers.sql` adds `imported_entries_deleted`, which
  `verify D3b` (step 7) and the next deploy count: 22 numbers, the new one 0.
- 3.2 keeps the running images (`fe35e26`'s api `sha256:08213ef9…`, web `sha256:0c666829ecd4…`) as
  `:fe35e26ad194243af798ce5c313b5d45f53ac6bb` and `:previous`, `/root/finance-tracker.previous` then names `fe35e26`,
  and it removes the tags of the oldest revision it keeps, as "Deploying with deploy.sh" says.
- 4.4 compares `D3b.sql`'s output with `D3b.expected`: Flyway's row of V14, V13's objects and invariants as in F8f's
  file, and V14's columns, check, table, trigger and the check that every imported entry has its reference. A difference
  in any line is a fault: stop and send the diff to the PM.
- **The rollback target after this deploy is `fe35e26`** (F8f's code on V13, with F8f's deploy scripts). V14 is
  additive and `fe35e26`'s code ignores its columns and table; its deletes of an imported entry fill the table through
  V14's trigger as M's do. Its writer refuses a settlement side on an account that requires a counterparty or on
  FX_EXCHANGE alone, which only the import writes (D-148, D-71): `rollback.sh fe35e26` counts them as the read-only role
  and refuses while one exists. Until D3b-run there is none.
- `finish` has no time limit after `run`'s summary; run nothing else of `deploy.sh` or `rollback.sh` between `run` and
  `finish` but what this checklist names.

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
M=<M>; cd ~/dev/finance-tracker && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with D3b's last subject (on `feature/family-budget`); `origin/main` and
`origin/feature/family-budget` both `fe35e26ad194243af798ce5c313b5d45f53ac6bb` (F8f-fix, deployed); D3b's commits,
`fe35e26..M`, the last of them M; `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`, another hash, or any
line of `git status`: stop and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted D3b
and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see a fast-forward of `main` from `fe35e26` (`Updating fe35e26..` and M's 7 characters), the push of both
branches (`fe35e26..` M's 7 characters on each), and M in full with its parent and D3b's last subject: exactly the
commit D3b's report names. A dirty tree stops the chain before the merge, with no message: run `git status` and tell the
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
updates`, `completed success`. The Frontend job's step "End-to-end guards" now installs `zip` and `unzip` first (D-134).
No "CI on Ubuntu 26.04" run (step 9 is later). Then the check runs, which `run`'s gate (1.5) counts:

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
for i in finance-tracker-api:previous finance-tracker-api:latest finance-tracker-api:39e6e616ba60731caca7683f8e309bf34aa0f3ec finance-tracker-api:05397a77f1df1b5e4989fbbb29a54126479b07a3 finance-tracker-web:previous finance-tracker-web:latest finance-tracker-web:39e6e616ba60731caca7683f8e309bf34aa0f3ec finance-tracker-web:05397a77f1df1b5e4989fbbb29a54126479b07a3; do echo "$i content: $(docker image inspect --platform linux/amd64 -f '{{.Id}}' "$i" 2>&1)"; done
docker logs --since "$(docker inspect -f '{{.State.StartedAt}}' finance-tracker-api)" finance-tracker-api 2>&1 | grep -E 'Successfully applied|Schema "app" is up to date|Family ledgers \(D-25\)|Started FinanceTrackerApplication'
grep -c '^FAMILY_LEDGERS_ENABLED=true$' deploy/app/.env; stat -c '%a %U %n' deploy/app/.env deploy/app/.env.2*
}
```

You should see, as "Production now" left it after F8f (2026-10-12):

- `Now:` outside 03:30 to 04:30 UTC (D-125), with the seconds since the epoch.
- `Scheduled shutdown: cat: /run/systemd/shutdown/scheduled: No such file or directory`: nothing is scheduled. A
  scheduled reboot is no longer a stop by hand: `run` (`fe35e26`'s) decides by D-131 itself in its step 1.1. Start step
  4 only if the reboot is at least 2 hours after the moment you start it; otherwise `run` refuses, which changes
  nothing. Send the line to the PM either way.
- `Reboot required:` either `No such file or directory` or `*** System restart required ***`; the second is not a stop
  by itself (the line above says whether a reboot is scheduled).
- Docker server 29.8.2, linux/amd64 (or a later patch the PM knows of); Compose; `Image store:
  [["driver-type","io.containerd.snapshotter.v1"]]`.
- `Clone: fe35e26ad194243af798ce5c313b5d45f53ac6bb docs: F8f-fix's change log entry (F8f-fix)`, or a later commit of
  `main` if only documentation was pulled since; `git status --short` printing **nothing**, so only `previous file:
  39e6e616ba60731caca7683f8e309bf34aa0f3ec` follows.
- `last-good`: `commit=fe35e26ad194243af798ce5c313b5d45f53ac6bb`, `api_image=sha256:08213ef9…`,
  `web_image=sha256:0c666829ecd4…`, `web_content=sha256:ac2729a6dd40…`, the api's content `sha256:4cbbce4e…`,
  `source=deploy`, `finish=passed 2026-10-12T08:49:54Z`. `contents` holds the contents of the revisions it keeps,
  `fe35e26`'s among them.
- The history ending with F8f's `good fe35e26…` lines (a refused rollback writes none). The newest run folders F8f's run
  of `fe35e26` and, last, its rollback acceptance (`…-rollback-39e6e61`, refused).
- The containers on api `sha256:08213ef9…` (content `sha256:4cbbce4e…`) and web `sha256:0c666829ecd4…` (content
  `sha256:ac2729a6dd40…`). If the host rebooted since, both show that reboot's time: not a stop by itself, but say so.
- `:previous` and `:39e6e61…` as F8f's 3.2 left them (`39e6e61`'s api `sha256:e2d0f8534444…`, web
  `sha256:0c666829ecd4…`); `:05397a7…` as before; `:latest` the running images. No tag of `fe35e26…` yet: this deploy's
  3.2 creates it.
- The log lines of the api's start by F8f's run: `Schema "app" is up to date. No migration necessary.`, the D-25 line
  "on" and `Started FinanceTrackerApplication`; `1`; `600 root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify F8f
```

You should see `verify F8f at fe35e26 …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V13, the D-25 line "on", `F8f.expected`'s 23
lines, and the 21 numbers. Keep the numbers: step 4 prints them again, and step 7 compares with them. Real users may have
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
- 1.2: `HEAD: fe35e26 docs: F8f-fix's change log entry (F8f-fix)`, the running images, `Last good deploy: fe35e26 …
  (deploy)`, its status `good`, both images "the recorded image", the read-only role's line.
- 1.3: the fetch; D3b's commits from `fe35e26` to M, the last of them M; `Migrations added:` V14's file; under `deploy/`
  the eight files listed above.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (…)`. 1.6: the D3b files. 1.7: the 21 numbers of step 3.
- 1.8: a fresh dump, its restore test `PASS`, and the before-dump preserved in the run folder (D-43), with its SHA-256.
- 2: `Deploy <M's 7 characters> (<its subject>), stage D3b, over fe35e26.` and the commits line; type the 7 characters.
- 3.1: `git merge --ff-only <M>`: `Fast-forward` and the files. 3.2: the running images kept as
  `:fe35e26ad194243af798ce5c313b5d45f53ac6bb` and `:previous`, and the oldest kept revision's tags removed. 3.3: api built
  (Maven: a few minutes), web built. 3.4: both recreated. 3.5: `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5 as
  expected`.
- 4.1: Flyway's `Successfully applied 1 migration to schema "app", now at version v14`, `Latest row: 14 import sync of
  personal entries true; the highest migration in <M>: V14` and `Started: …` of this deploy's time. 4.2: the D-25 line
  "on". 4.3: `The same numbers`. 4.4: the 29 lines of `D3b.expected`. 4.5: `finance.conf: not installed (unchanged)`.
  4.6: an after-dump and `PASS` (migration 14).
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
`family F8 passed`, `family F8d passed`, `import passed` (new: A's synthetic import into a budget of its own, which its
own Delete all my data removes), `time-zone passed` (2 tests), `cleanup passed`, both accounts `sign-in checked (/api/me:
…)` with their data deleted and signed out, `Password search over the artifacts: 0 hits` and `Result: PASSED`. Since
D-135 the search's line is inside the summary, before `Result`, and an archive it can't read makes the Result `FAILED`.

- A second run is allowed once, after fixing the cause, only if the first stopped before sending anything (D-58). After
  a failed sign-in or `ABORTED` there is no retry: do the checks of [OPS-2b's
  appendix](#appendix-ops-2bs-browser-checks-and-smoke-test-by-hand) by hand, and answer `finish` from them.
- If a spec or the cleanup failed (`Result: FAILED`): don't run `finish` until the PM has read the summary (D-59).
- Left to check by hand, each with its reason: **the real export's import**, which is D3b-run's (step 10), never this
  deploy's: production gets no real row from D3b (D-137); the local run on the real export (D-144) is in D3b's report.
  **A settlement side on an account that requires a counterparty or on FX_EXCHANGE**: only the import writes the latter,
  and the suite's import writes both, on its own budget, which Delete all my data removes; nothing to check by hand.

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
image", the pages 5 of 5, Flyway V14, the D-25 line "on", `D3b.expected`'s 29 lines, and 22 numbers: step 4's 21, the
same, and the new `imported_entries_deleted=0` (M's `numbers.sql`). A real user writing meanwhile explains a difference
in their own lines only; judge it before going on.

**8. Acceptance: `rollback.sh fe35e26` goes to its question**, changing nothing. Each block alone, in this order.

The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:fe35e26ad194243af798ce5c313b5d45f53ac6bb finance-tracker-web:fe35e26ad194243af798ce5c313b5d45f53ac6bb; cat /var/lib/finance-deploy/last-good; }
```

You should see `fe35e26ad194243af798ce5c313b5d45f53ac6bb`; the api's and the web's previous images twice each
(`sha256:08213ef9…` and `sha256:0c666829ecd4…`, or other IDs of the same content); and `last-good` with `commit=` M and
`finish=passed …`.

`rollback.sh fe35e26`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh fe35e26
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: fe35e26 docs: F8f-fix's change log entry (F8f-fix), the commit HEAD's deploy replaced
(…-<M's 7 characters>); its status, its newest line in the history: good`; step 3 the images accepted; step 4
`Flyway's latest row: 14 import sync of personal entries true; the target's highest migration: V13` and then **V14's
count**: `No settlement side on an account that requires a counterparty or on FX_EXCHANGE alone: the code before V14
posts every side as it is.`; then the question, and after `no`: `REFUSED at "5. Confirmation": not confirmed` and
"Nothing changed." Then the block "The rollback state, before" again: the same lines.

**9. CI on Ubuntu 26.04 (D-44, D-124)**, last, only now, on M deployed and finished. On GitHub, Actions → "CI on Ubuntu
26.04" → "Run workflow" on `main`, **exactly once**, and wait for it to the end (about fifteen minutes). Its Frontend
job's guards now install `zip` and `unzip` themselves (D-134), as D3b proved in a clean `ubuntu:26.04` container (D-133).
If `main` has moved past M by then, run it under D-60: a temporary branch at exactly M, deleted afterwards. Then, read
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
`ROLLBACK fe35e26` at its question. It goes to `fe35e26`, F8f's code and deploy scripts on the V14 schema, which that
code reads; it refuses while a settlement side is on an account that requires a counterparty or on FX_EXCHANGE alone
(D-148), which only D3b-run's import writes. A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh fe35e26
```

## F8f's deploy checklist with the suite

**Commit to deploy (M′):** `feature/family-budget`'s head after F8f-fix, the last commit F8f-fix's report names in full.
F8f's own M, `1eac50506b6a2e44e4224e16cc295a3f8c8e7478` (`1eac505`), was pushed to `main` and `feature/family-budget` on
2026-10-12 and never deployed: CI on it failed in the Frontend job's step "End-to-end guards" ("Deployed revisions" has
the row), so `main` stands at a commit with failed CI until this checklist's step 1. F8f-fix goes on top of it, and
`main` fast-forwards from `1eac505` to M′ in step 1 (D-57), so M′ is `origin/main` and a fast-forward of the running
`39e6e61`. M′ holds this checklist, so the checklist can't name M′'s hash itself: the report does, and every block below
that takes it says `<M>`; type M′'s full hash (40 characters) there before pasting the block. Pasted as it is, bash
reads `<M>` as a redirection from a file `M` that doesn't exist, and runs nothing. **Stage:** `F8f`
(`deploy/checks/F8f.sql` and `F8f.expected`, 23 lines, F8e's: neither F8f nor F8f-fix changes the schema). F8f with
F8f-fix changes the deploy scripts (D-126 with D-128 and D-131: a scheduled shutdown less than 2 hours away, or whose
time has passed, or a file that can't be parsed stops `run`; one further away is named, with its distance, and `run`
goes on; `verify` and `finish` name it, and `rollback.sh` warns), CI's workflows (the end-to-end guards in the Frontend
job of both, with the Chromium headless shell installed, D-129, D-132), the tests (D-117's rule extended, D-121's list,
D-130) and documents; **no application code and no migration**: Flyway stays at V13. **The switch:** on
(`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z) before, during and after this deploy. **The suite:** run from
a clean checkout of M′ itself, with `E2E_FAMILY=on`; it replaces the browser checks and the smoke test (D-51, D-56); its
specs are F8e's, unchanged. **The rollback target:** `39e6e61`, with no condition of its own. **The time (D-125):** no
step of this checklist between 03:30 and 04:30 UTC, when the host may reboot by itself; the last block (a rollback for a
site that is down) is the exception. This checklist is for this deploy only.

Rules for every block (CLAUDE.md, "Deploy checklists"): paste one block at a time, and the next only once the shell
prompt (`root@auth-1:…#` on the server, yours on the laptop) has returned. A server block starts with
`cd /opt/finance-tracker &&`, or is wrapped in `cd /opt/finance-tracker && {` … `}`, so that pasted on the laptop it
does nothing. A command that asks a question (`deploy.sh run`, `finish`, `rollback.sh`, and on the laptop
`npm run e2e:prod`) is alone in its block; type its answer on the keyboard, after the question, never paste it. Every
laptop git command that can page runs as `git --no-pager`, and a dirty tree stops a chain (`test -z "$(git status
--porcelain)"`), D-127.

What runs and why:

- `run` is the clone's script, `39e6e61`'s (bash reads it, with `common.sh`, before the merge). **It has neither
  D-126's guard nor D-131's window:** it refuses nothing for a scheduled shutdown and prints no line about one. So this
  deploy applies D-131 by hand: step 2 prints the file and the time, a scheduled shutdown less than 2 hours away (or
  whose time has passed, or a file that can't be read as one) stops the deploy there, one further away lets it go on
  with step 4 started at least 2 hours before it, and step 4 is never started between 03:30 and 04:30 UTC. Everything
  else it does as for F8e: step 1.3 requires M′ to be `origin/main` after `git fetch` and a fast-forward of `HEAD`
  (`39e6e61`), lists the 10 commits from `39e6e61` to M′ (F8f's five, `e4bce7f` to `1eac505`, and F8f-fix's five, the
  last of them M′), `Migrations added: none`, and under `deploy/` eight files: `RUNBOOK.md`, `checks/F8f.expected`,
  `checks/F8f.sql`, `common.sh`, `deploy.sh`, `rollback.sh`, `tests/mutate.sh` and `tests/run.sh`. `finance.caddy`, the
  postgres service and `pg-backup/finance.conf` don't change.
- After the merge, the clone's scripts are M′'s: `finish` (step 6), `verify F8f` (step 7) and `rollback.sh` (steps 8 and
  10) print D-131's line, `Scheduled shutdown: none (/run/systemd/shutdown/scheduled doesn't exist)`, or the scheduled
  time with how far away it is (`Scheduled shutdown: a reboot at 2026-10-13T04:00:00Z, in 21h 49m (…)`); `finish` and
  `verify` never refuse for it, and `rollback.sh` only warns. The deploy after this one is the first whose `run` applies
  D-126 and D-131 by itself.
- The api image's build context (`backend/`) holds the tests, which F8f and F8f-fix change (`TestHygieneTests` and a
  fixture), so the api is rebuilt with new content and recreated by Compose, and signed-in browser sessions end; its
  main code is F8e's. The web image's build context is `frontend/`, which neither F8f nor F8f-fix touches: its build is fully cached, its content
  the running one's, `sha256:ac2729a6dd40…`, and Compose leaves `web` running. The api starts on Flyway V13 and finds
  nothing to do, so the numbers don't change and the deploy writes no row.
- 3.2 keeps the running images (`39e6e61`'s api `sha256:e2d0f8534444…`, web `sha256:0c666829ecd4…`) as
  `:39e6e616ba60731caca7683f8e309bf34aa0f3ec` and `:previous`, `/root/finance-tracker.previous` then names `39e6e61`, and
  it removes the tags of the oldest revision it keeps, as "Deploying with deploy.sh" says.
- 4.4 compares `F8f.sql`'s output with `F8f.expected`: F8e's 23 lines, unchanged (`F8f.sql` is `F8e.sql` with a new
  header). A difference in any line is a fault: stop and send the diff to the PM.
- **The rollback target after this deploy is `39e6e61`** (F8e's code on the same V13 schema, with F8e's deploy
  scripts). F8f has no migration, so its rollback has no new condition: `rollback.sh 39e6e61` prints Flyway's V13
  against the target's V13 and no further line. A rollback to `39e6e61` also brings back the scripts without D-126's
  guard and D-131's window; the manual check of step 2 then applies again.
- `finish` has no time limit after `run`'s summary; run nothing else of `deploy.sh` or `rollback.sh` between `run` and
  `finish` but what this checklist names.

**0. On the laptop, read only: where things stand.** Before anything else; type M′.

```bash
# On the laptop
M=<M>; cd ~/dev/finance-tracker && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M′ with F8f-fix's last subject (on `feature/family-budget`); `origin/main` and
`origin/feature/family-budget` both `1eac50506b6a2e44e4224e16cc295a3f8c8e7478` (F8f's M, pushed on 2026-10-12, CI
failed); F8f-fix's five commits, `1eac505..M′`, the last of them M′; `FF-OK`; and nothing from `git status --porcelain`.
`NOT-FF`, another hash, or any line of `git status`: stop and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M′, the push, and CI on M′.** Only once the PM has
accepted F8f-fix and named M′.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see a fast-forward of `main` from `1eac505` (`Updating 1eac505..` and M′'s 7 characters), the push of both
branches (`1eac505..` M′'s 7 characters on each), and M′ in full with its parent and F8f-fix's last subject: exactly the
commit F8f-fix's report names. A dirty tree stops the chain before the merge, with no message: run `git status` and
tell the PM. If the merge says `Not possible to fast-forward`, or the hash is another, stop. CI starts with the push, on
M′; don't start "CI on Ubuntu 26.04" now (step 9 says when, D-44).

CI on M′, read only, from GitHub's public API, once the jobs have had time to finish (about ten minutes). First the runs
with their jobs; type M′:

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
updates`, `completed success`. The Frontend job now also runs the step "End-to-end guards" (F8f), which installs the
Chromium headless shell first (D-132). No "CI on Ubuntu 26.04" run (step 9 is later). `1eac505`'s failed runs (#71 and
#72) belong to `1eac505`, not to M′, and appear in neither block. Then the check runs, which `run`'s gate (1.5) counts:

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
for i in finance-tracker-api:previous finance-tracker-api:latest finance-tracker-api:05397a77f1df1b5e4989fbbb29a54126479b07a3 finance-tracker-api:b6258f6fd25e996f06afa71789614a16d7046e35 finance-tracker-api:bfb8cc68f8ae405f1b344eefd72c9f14a1e410ed finance-tracker-web:previous finance-tracker-web:latest finance-tracker-web:05397a77f1df1b5e4989fbbb29a54126479b07a3 finance-tracker-web:b6258f6fd25e996f06afa71789614a16d7046e35 finance-tracker-web:bfb8cc68f8ae405f1b344eefd72c9f14a1e410ed; do echo "$i content: $(docker image inspect --platform linux/amd64 -f '{{.Id}}' "$i" 2>&1)"; done
docker logs --since "$(docker inspect -f '{{.State.StartedAt}}' finance-tracker-api)" finance-tracker-api 2>&1 | grep -E 'Successfully applied|Schema "app" is up to date|Family ledgers \(D-25\)|Started FinanceTrackerApplication'
grep -c '^FAMILY_LEDGERS_ENABLED=true$' deploy/app/.env; stat -c '%a %U %n' deploy/app/.env deploy/app/.env.2*
}
```

You should see, as "Production now" left it after F8e (2026-10-08):

- `Now:` outside 03:30 to 04:30 UTC (D-125), with the seconds since the epoch.
- `Scheduled shutdown: cat: /run/systemd/shutdown/scheduled: No such file or directory`: nothing is scheduled. Otherwise
  D-131 decides, **by hand**, since the clone's `run`, `39e6e61`'s, applies neither it nor D-126: the file's `USEC=` is
  microseconds since the epoch, so its first ten digits are the seconds of the shutdown (16 digits in all until 2286).
  **Go on only if those seconds less `Now:`'s seconds are at least 7200** (2 hours), and then start step 4 at least 2
  hours before the shutdown's time. **Stop** if they are less than 7200 or negative (its time has passed), or if the
  file holds no `USEC=` of 16 digits or prints a permission error: it can't be read as a time (D-128). A `USEC=`
  without `MODE=` is a shutdown like any other (D-128). Stopped or not, send the lines to the PM, who decides to wait
  for the reboot or to cancel it (`shutdown -c`) when it stops the deploy.
- `Reboot required:` either `No such file or directory` or `*** System restart required ***`. The second is not a
  stop by itself: unattended-upgrades schedules the reboot at its next run (about 06:00 UTC) for 04:00 UTC the next day;
  the line above says whether one is scheduled already.
- Docker server 29.8.2, linux/amd64 (or a later patch the PM knows of); Compose; `Image store:
  [["driver-type","io.containerd.snapshotter.v1"]]`.
- `Clone: 39e6e616ba60731caca7683f8e309bf34aa0f3ec docs: CI run #6 and #7 facts, D-120 to D-124 (F8e)`, or a later
  commit of `main` if only documentation was pulled since; `git status --short` printing **nothing**, so only `previous
  file: 05397a77f1df1b5e4989fbbb29a54126479b07a3` follows.
- `last-good`: `commit=39e6e616ba60731caca7683f8e309bf34aa0f3ec`, `api_image=sha256:e2d0f8534444…`,
  `web_image=sha256:0c666829ecd4…`, `api_content=sha256:c37de31fd63b…`, `web_content=sha256:ac2729a6dd40…`,
  `source=deploy`, `finish=passed 2026-10-08T08:14:14Z`. `contents` holds the contents of the revisions it keeps,
  `39e6e61`'s among them.
- The history ending with F8e's `good 39e6e61…` lines (a refused rollback writes none). The newest run folders
  `2026-10-08T080730Z-39e6e61` (F8e's run) and, last, `2026-10-08T081455Z-rollback-05397a7` (the acceptance, refused).
- The containers on api `sha256:e2d0f8534444…` (content `sha256:c37de31fd63b…`), started 2026-10-08T08:09Z, and web
  `sha256:0c666829ecd4…` (content `sha256:ac2729a6dd40…`), started 2026-10-08T04:00:19Z (the reboot; F8e left it
  running). If the host rebooted again since, both show that reboot's time: not a stop by itself, but say so to the PM.
- `:previous` and `:05397a7…` of the api `sha256:5ecd17d1a6cc…`, of the web `sha256:0c666829ecd4…` (F8e's 3.2);
  `:b6258f6…` and `:bfb8cc6…` as F8e's run left them; `:latest` the running images. No tag of `8d75f83…` and none of
  `39e6e61…` yet: this deploy's 3.2 creates them.
- The log lines of the api's start of 2026-10-08T08:09Z: `Schema "app" is up to date. No migration necessary.`, the
  D-25 line "on" and `Started FinanceTrackerApplication`; `1`; `600 root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify F8e
```

You should see `verify F8e at 39e6e61 …: OK`: both images "the recorded image", `Image store: containerd, platform
linux/amd64`, the pages 5 of 5, Flyway V13, the D-25 line "on", `F8e.expected`'s 23 lines, and the 21 numbers (no
shutdown line: that is F8f's). Keep the numbers: step 4 prints them again, and step 7 compares with them. Real users may
have made rows since: that is not a difference.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC, and only after step 2 showed no
scheduled shutdown, or one at least 2 hours after the moment you start this step (D-131, by hand); type M′'s 7
characters at the confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> F8f
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …`, and no shutdown line (`39e6e61`'s script).
- 1.2: `HEAD: 39e6e61 docs: CI run #6 and #7 facts, …`, the running images, `Last good deploy: 39e6e61 … (deploy)`, its
  status `good`, both images "the recorded image", the read-only role's line.
- 1.3: the fetch; the 10 commits from `39e6e61` to M′ (`e4bce7f`, `6aa5b68`, `5499e7c`, `bdbba24`, `1eac505`, then
  F8f-fix's five, the last of them M′); `Migrations added: none`; under `deploy/` the eight files listed above.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (…)`. 1.6: the F8f files. 1.7: the 21 numbers of step 3.
- 1.8: a fresh dump, its restore test `PASS`, and the before-dump preserved in the run folder (D-43), with its SHA-256.
- 2: `Deploy <M′'s 7 characters> (<its subject>), stage F8f, over 39e6e61.` and the commits line; type the 7 characters.
- 3.1: `git merge --ff-only <M′>`: `Fast-forward` and the files. 3.2: the running images kept as
  `:39e6e616ba60731caca7683f8e309bf34aa0f3ec` and `:previous`, and the oldest kept revision's tags removed. 3.3: api
  built (Maven: a few minutes), web built from cache. 3.4: the api recreated; the web left running. 3.5: `api: healthy,
  web: healthy`. 3.6: `Pages: 5 of 5 as expected`.
- 4.1: `Latest row: 13 refunds counterparty payments journal currency import sync true; the highest migration in <M′>:
  V13`, `Schema "app" is up to date. No migration necessary.` and `Started: …` of this deploy's time. 4.2: the D-25 line
  "on". 4.3: `The same numbers`. 4.4: the 23 lines of `F8f.expected`. 4.5: `finance.conf: not installed (unchanged)`.
  4.6: an after-dump and `PASS` (migration 13).
- 5: the summary, with `Numbers: the same before and after (…)` (keep it for step 7), then `Left for you: …
  deploy/deploy.sh finish`: here, the suite of step 5.

A FAILED line: stop, read it, and send it to the PM; it prints the rollback command, which isn't run. The way back is
the last block, and only for a failed deploy.

**5. On the laptop: the end-to-end suite against production** (D-51, D-56), not between 03:30 and 04:30 UTC, from a
clean checkout of M′:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout main && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s'
```

You should see M′ in full. If nothing prints after the checkout, the tree is dirty: stop. If the commit is another,
stop.

Then the suite, alone in its block. Read its banner (the target https://app.finance-nl.com, `e2e-a
(e2e-a@finance-nl.com)`, `e2e-b (e2e-b@finance-nl.com)`, `E2E_FAMILY: on`, M′ and "clean tree"), then type `E2E PROD`
after the question and press Enter.

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

Paste its summary into the chat, from `===== E2E summary =====` to the password search's line. You should see `Commit:`
M′ `(clean tree)`, `E2E_FAMILY: on`, `pages passed` (2 tests), `sign-in passed`, `smoke passed`, `family F7 passed`,
`family F8 passed`, `family F8d passed`, `time-zone passed` (2 tests), `cleanup passed`, both accounts `sign-in checked
(/api/me: …)` with their data deleted and signed out, `Result: PASSED` and `Password search over the artifacts: 0
hits`. The specs are F8e's, unchanged.

- A second run is allowed once, after fixing the cause, only if the first stopped before sending anything (D-58). After
  a failed sign-in or `ABORTED` there is no retry: do the checks of [OPS-2b's
  appendix](#appendix-ops-2bs-browser-checks-and-smoke-test-by-hand) by hand, and answer `finish` from them.
- If a spec or the cleanup failed (`Result: FAILED`): don't run `finish` until the PM has read the summary (D-59).
- Left to check by hand, each with its reason: **D-126's and D-131's decision by `run`**, which this deploy's `run`
  (`39e6e61`'s) doesn't have; step 2 checks the file by hand instead, and `deploy/tests/run.sh` proves the new script's
  decisions against a stub of the file and a fixed "now" (no file, a reboot 21h 49m away going on, 1h 59m away and a
  passed time refused, the 2-hour boundary, a `USEC` without `MODE`, a file that can't be parsed). Nothing of F8f or
  F8f-fix changes what users see, so no spec is new.

**6. On the server: finish**, only after step 5, alone in its block; type `yes` or `no` to each question: `yes` to both
only if step 5's summary says `Result: PASSED` with 0 password hits (or, after a run that stopped before the specs, only
if the appendix's checks passed in full); otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M′'s 7 characters>`, then (M′'s script, D-126,
D-131) `Scheduled shutdown: none (/run/systemd/shutdown/scheduled doesn't exist)`, or a scheduled time with its
distance (`…, in 21h 49m (…)`), which `finish` never refuses for, the pages 5 of 5, the two answers, "Family
numbers after the smoke test: the family lines as before the deploy", the images and "Done". After `no`: `NOT PASSED:
…`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify F8f, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify F8f
```

You should see `verify F8f at <M′'s 7 characters> …: OK`, its second line `Scheduled shutdown: none (…)` or a scheduled
time with its distance (D-126, D-131; never a refusal), both
images "the recorded image", the pages 5 of 5, Flyway V13, the D-25 line "on", `F8f.expected`'s 23 lines, and the
numbers exactly those of step 4's `Numbers:` line. A real user writing meanwhile explains a difference in their own
lines only; judge it before going on.

**8. Acceptance: `rollback.sh 39e6e61` goes to its question**, changing nothing. Each block alone, in this order.

The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:39e6e616ba60731caca7683f8e309bf34aa0f3ec finance-tracker-web:39e6e616ba60731caca7683f8e309bf34aa0f3ec; cat /var/lib/finance-deploy/last-good; }
```

You should see `39e6e616ba60731caca7683f8e309bf34aa0f3ec`; the api's and the web's previous images twice each
(`sha256:e2d0f8534444…` and `sha256:0c666829ecd4…`, or other IDs of the same content); and `last-good` with `commit=` M′
and `finish=passed …`.

`rollback.sh 39e6e61`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 39e6e61
```

You should see in step 1 `Scheduled shutdown: none (…)` (M′'s script; a scheduled one, however near, would be a
`WARNING` with its distance and the script would go on, D-126, D-131) and the image store and platform; step 2 `Target:
39e6e61 docs: CI run #6 and #7 facts, D-120 to D-124 (F8e), the commit HEAD's deploy replaced (…-<M′'s 7 characters>); its status, its newest line in the history:
good`; step 3 the images accepted; step 4 `Flyway's latest row: 13 …; the target's highest migration: V13` and **no
further line**; then the question, and after `no`: `REFUSED at "5. Confirmation": not confirmed` and "Nothing changed."
Then the block "The rollback state, before" again: the same lines.

**9. CI on Ubuntu 26.04 (D-44, D-124)**, last, only now, on M′ deployed and finished. On GitHub, Actions → "CI on Ubuntu
26.04" → "Run workflow" on `main`, **exactly once**, and wait for it to the end (about fifteen minutes). Its Frontend
job now runs the end-to-end guards too, with the headless shell and its libraries installed for Ubuntu 26.04 (D-129,
D-132; tried in a clean `ubuntu:26.04` container by F8f-fix with the runner image's `zip` and `unzip` added, D-133, never yet on GitHub's runner, whose 26.04 image must carry `zip` and `unzip` for the guards' password search, as its 24.04 image does). If `main` has moved
past M′ by then, run it under D-60: a temporary branch at exactly M′, deleted afterwards. Then, read only, type M′:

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
`ROLLBACK 39e6e61` at its question. It goes to `39e6e61`, F8e's code and deploy scripts on the same V13 schema; there is
no migration to go back over and no condition of its own. A scheduled shutdown, however near, is only a warning here
(D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 39e6e61
```

## F8e's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after F8e, the last commit F8e's report names in full; `main`
fast-forwards to it in step 1 (D-57), so M is `origin/main` and a fast-forward of the running `05397a7`. M holds this
checklist, so the checklist can't name M's hash itself: the report does, and every block below that takes it says
`<M>`; type M's full hash (40 characters) there before pasting the block. Pasted as it is, bash reads `<M>` as a
redirection from a file `M` that doesn't exist, and runs nothing. **Stage:** `F8e` (`deploy/checks/F8e.sql` and
`F8e.expected`, 23 lines): no implicit clock in the application or its tests (D-117), a leaving or removal date never
before the member's join date (D-118), tests that read answers as parsed values (D-119) and the time-zone spec's fixed
titles. **No migration**: Flyway stays at V13. The application changes in two places only: `FamilyMembershipService`
writes `left_date = GREATEST(today, join_date)` (D-118), and eight calls in five classes use `WallClock.now()` in
place of `Instant.now()` (the same moment). **The switch:** on (`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z) before,
during and after this deploy. **The suite:** run from a clean checkout of M itself, with `E2E_FAMILY=on`; it replaces the
browser checks and the smoke test (D-51, D-56) and has F8d's specs; the time-zone spec's two tests have fixed titles now
(`time zone: Los Angeles`, `time zone: a zone whose date isn't UTC's`), so a run no longer fails when it crosses 10:00
UTC. This checklist is for this deploy only.

Rules for every block (CLAUDE.md, "Deploy checklists"): paste one block at a time, and the next only once the shell
prompt (`root@auth-1:…#` on the server, yours on the laptop) has returned. A server block starts with
`cd /opt/finance-tracker &&`, or is wrapped in `cd /opt/finance-tracker && {` … `}`, so that pasted on the laptop it
does nothing. A command that asks a question (`deploy.sh run`, `finish`, `rollback.sh`, and on the laptop
`npm run e2e:prod`) is alone in its block; type its answer on the keyboard, after the question, never paste it.

What runs and why:

- `run` is the clone's script, `05397a7`'s, which F8e doesn't change (`deploy.sh`, `common.sh`, `rollback.sh` and the
  tests are the same; of `deploy/` only this runbook and the two check files differ; bash reads the script before the
  merge). Its step 1.3 requires M to be `origin/main` after `git fetch` and a fast-forward of `HEAD` (`05397a7`). 1.3
  lists the commits of F8e (the report says how many), `Migrations added: none`, and under `deploy/`: three files,
  `RUNBOOK.md`, `checks/F8e.expected` and `checks/F8e.sql`. `finance.caddy`, the postgres service and
  `pg-backup/finance.conf` don't change.
- The api image is rebuilt with new content (the backend's main code and its tests are in its build context) and
  recreated by Compose; signed-in browser sessions end. The web image's build context is `frontend/`, which F8e doesn't
  touch (nor `e2e/`, `docs/`, `deploy/` or `change_log.mdx`, which are outside both contexts): its build is fully cached
  and its content is the running one's, `sha256:ac2729a6dd40…`; Compose leaves `web` running or recreates it, and either
  way `verify` and `finish` compare it by content. The api starts on Flyway V13 and finds nothing to do (`Schema "app" is
  up to date. No migration necessary.`), so the numbers (`numbers.sql`) don't change and no row is written by the deploy.
- 3.2 keeps the running images (`05397a7`'s api `sha256:5ecd17d1a6cc…`, web `sha256:0c666829ecd4…`) as
  `:05397a77f1df1b5e4989fbbb29a54126479b07a3` and `:previous`, and `/root/finance-tracker.previous` then names
  `05397a7`; it removes the tags of the oldest of the revisions it keeps (`8d75f83…`), as "Deploying with deploy.sh"
  says.
- 4.4 compares `F8e.sql`'s output with `F8e.expected`, 23 lines: F8d's 22 (Flyway's latest row V13; the six V13 columns
  nullable; the four constraints of V13 once each and the three V7 checks of an amount's sign gone; the index of the
  import's reference; the guard's and the shares' check's text; the trigger that fills a journal row's currency; 0
  records or shares of the wrong sign; 0 journal rows without their currency; 0 unbalanced entries; 0 ECB rouble rates
  after 2022-03-01) and one new, after the journal's: `left members whose left date is before their join date 0`
  (D-118; LEFT members only, since a deleted account's FORMER member keeps `release_family_memberships`' UTC
  `current_date`, which D-118 leaves alone). No line can differ legitimately: it counts no refund, no counterparty
  payment, no imported record and no member, which real users may create at any time. A difference in any line is a
  fault: stop and send the diff to the PM.
- **The rollback target after this deploy is `05397a7`** (F8d's code on the same V13 schema). F8e has no migration, so its
  rollback has no new condition: `rollback.sh 05397a7` prints Flyway's V13 against the target's V13 and no further line
  (the V7, V11 and V13 checks apply only to a target below those migrations). V13's condition (D-116) still applies to any
  target below V13, `b6258f6` included: `rollback.sh b6258f6` refuses while a live family refund or a payment line on an
  account that requires a counterparty exists, as F8d's checklist says; that is for a later deploy to name, not this one.
- `finish` has no time limit after `run`'s summary: the suite may take its time; run nothing else of `deploy.sh` or
  `rollback.sh` between `run` and `finish` but what this checklist names.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted
F8e and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git fetch origin && git checkout feature/family-budget && git status --short && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git log -1 --format='%H %P %s'
```

You should see no line from `git status --short`, a fast-forward of `main` from `05397a7`, the push of both branches,
and M in full with its parent and F8e's last subject: exactly the commit F8e's report names. If the merge says `Not
possible to fast-forward`, or the hash is another, stop and tell the PM. CI starts with the push, on M; don't start
"CI on Ubuntu 26.04" now (step 9 says when, D-44).

CI on M, read only, from GitHub's public API, once the five jobs have had time to finish (about ten minutes); type M:

```bash
# On the laptop
M=<M>; curl -fsS -H 'Accept: application/vnd.github+json' "https://api.github.com/repos/sergeyzoloto/finance-tracker/commits/$M/check-runs?per_page=100" | python3 -c 'import json, sys; d = json.load(sys.stdin); print(d["total_count"]); [print(r["name"], r["status"], r["conclusion"]) for r in d["check_runs"]]'
```

You should see `10`, then `Backend`, `Deploy scripts`, `Dependency updates`, `Frontend` and `Web image` twice each,
each `completed success` (D-95: pushing `main` and `feature/family-budget` at one commit starts CI twice); `5`, each name
once, if only one run happened. The two Backend runs have run the test classes in random order with their run numbers
as seeds (D-99); a failure of either is a real fault: stop. A failure only of the Frontend job may be re-run once
(D-94); if the re-run passes the deploy goes on, if it fails again stop. Anything else: stop; `run`'s gate (1.5) would
refuse anyway.

**2. On the server: the pre-flight, read only.** Send its whole output to the PM before going on.

```bash
# On the server (read only)
cd /opt/finance-tracker && {
docker version -f 'Docker server {{.Server.Version}}, {{.Server.Os}}/{{.Server.Arch}}'; docker compose version
docker info -f 'Image store: {{json .DriverStatus}}'
git log -1 --format='Clone: %H %s'; git status --short; echo "previous file: $(cat /root/finance-tracker.previous)"
cat /var/lib/finance-deploy/last-good
cat /var/lib/finance-deploy/contents
tail -n 6 /var/lib/finance-deploy/history
ls -1 /var/lib/finance-deploy/runs | tail -n 5
docker inspect -f '{{.Name}} image {{.Image}} content {{with .ImageManifestDescriptor}}{{.Digest}}{{end}} started {{.State.StartedAt}}' finance-tracker-api finance-tracker-web
docker image ls -a --no-trunc --format '{{.ID}} {{.Repository}}:{{.Tag}}' | grep finance-tracker-
for i in finance-tracker-api:previous finance-tracker-api:latest finance-tracker-api:b6258f6fd25e996f06afa71789614a16d7046e35 finance-tracker-api:bfb8cc68f8ae405f1b344eefd72c9f14a1e410ed finance-tracker-api:8d75f839eb980666c674f7b000de7ec0ec0b2959 finance-tracker-web:previous finance-tracker-web:latest finance-tracker-web:b6258f6fd25e996f06afa71789614a16d7046e35 finance-tracker-web:bfb8cc68f8ae405f1b344eefd72c9f14a1e410ed finance-tracker-web:8d75f839eb980666c674f7b000de7ec0ec0b2959; do echo "$i content: $(docker image inspect --platform linux/amd64 -f '{{.Id}}' "$i" 2>&1)"; done
docker logs --since "$(docker inspect -f '{{.State.StartedAt}}' finance-tracker-api)" finance-tracker-api 2>&1 | grep -E 'Successfully applied|Schema "app" is up to date|Family ledgers \(D-25\)|Started FinanceTrackerApplication'
grep -c '^FAMILY_LEDGERS_ENABLED=true$' deploy/app/.env; stat -c '%a %U %n' deploy/app/.env deploy/app/.env.2*
}
```

You should see, as "Production now" left it after F8d (2026-10-07):

- Docker server 29.8.2, linux/amd64 (or a later patch the PM knows of); Compose; `Image store:
  [["driver-type","io.containerd.snapshotter.v1"]]`.
- `Clone: 05397a77f1df1b5e4989fbbb29a54126479b07a3 docs: F8d's change log entry, the commit count in F8d's checklist
  (F8d)`, or a later commit of `main` if only documentation was pulled since; `git status --short` printing **nothing**
  (the `.env` copies are ignored), so only `previous file: b6258f6fd25e996f06afa71789614a16d7046e35` follows.
- `last-good`: `commit=05397a77f1df1b5e4989fbbb29a54126479b07a3`, `api_image=sha256:5ecd17d1a6cc…`,
  `web_image=sha256:0c666829ecd4…`, `api_content=sha256:7c4485cbfbd1…`, `web_content=sha256:ac2729a6dd40…`,
  `source=deploy`, `finish=passed 2026-10-07T12:32:1…Z` (after the two answers of 12:32:15Z and 12:32:17Z). `contents`
  holds the contents of the revisions it keeps, `05397a7`'s among them.
- The history ending with F8d's `good 05397a7…` lines. A refused rollback writes no line in `history`: the acceptance of
  2026-10-07 (12:34:16Z) left none. The newest run folders `2026-10-07T122543Z-05397a7` (F8d's run) and, last,
  `2026-10-07T123416Z-rollback-b6258f6` (the acceptance, status refused).
- The containers on api `sha256:5ecd17d1a6cc…` (content `sha256:7c4485cbfbd1…`) and web `sha256:0c666829ecd4…` (content
  `sha256:ac2729a6dd40…`), **both started 2026-10-07T12:26Z** (F8d's step 3.4 recreated both).
- `:previous` and `:b6258f6…` of the api `sha256:f36e890b54a2…`, of the web `sha256:47ab893a8202…` (F8d's 3.2 kept
  `b6258f6`'s images); `:bfb8cc6…` and `:8d75f83…` as F8d's run left them; `:latest` the running images. No tag of
  `b6870f2…` (F8d's 3.2 removed them) and none of `05397a7…` yet: this deploy's 3.2 creates them.
- The log lines of the api's start of 2026-10-07: `Successfully applied 1 migration to schema "app", now at version
  v13`, the D-25 line "on" and `Started FinanceTrackerApplication`; `1`; `600 root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify F8d
```

You should see `verify F8d at 05397a7 …: OK`: both images "the recorded image", `Image store: containerd, platform
linux/amd64`, the pages 5 of 5, Flyway V13, the D-25 line "on", `F8d.expected`'s 22 lines, and the 21 numbers. Keep the
numbers: step 4 prints them again, and step 7 compares with them. Real users may have made family rows since F8d (the
numbers' `family_*` are no longer all 0): that is not a difference.

**4. On the server: the deploy**, alone in its block; type M's 7 characters at the confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> F8e
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.2: `HEAD: 05397a7 docs: F8d's change log entry …`, the running images, `Last good deploy: 05397a7 … (deploy)`, its status
  `good`, both images "the recorded image", the read-only role's line.
- 1.3: the fetch; the commits from `05397a7` to M; `Migrations added: none`; under `deploy/` the three files listed
  above.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (…)` (D-95; `5 check runs` if only one run happened). 1.6: the F8e files. 1.7: the 21 numbers of step 3.
- 1.8: a fresh dump, its restore test `PASS`, and the before-dump preserved in the run folder (D-43), with its SHA-256.
- 2: `Deploy <M's 7 characters> (<its subject>), stage F8e, over 05397a7.` and the commits line; type the 7 characters.
- 3.1: `git merge --ff-only <M>`: `Fast-forward` and the files. 3.2: the running images kept as
  `:05397a77f1df1b5e4989fbbb29a54126479b07a3` and `:previous`, and the oldest kept revision's tags removed. 3.3: api
  built (the api's build runs Maven: a few minutes), web built from cache. 3.4: the api recreated; the web recreated or
  left running. 3.5: `api: healthy, web: healthy` (the api takes up to two minutes). 3.6: `Pages: 5 of 5 as expected`.
- 4.1: `Latest row: 13 refunds counterparty payments journal currency import sync true; the highest migration in <M>:
  V13`, the line `Schema "app" is up to date. No migration necessary.` and `Started: …`, of this deploy's time (no
  `Successfully applied` line: nothing was migrated). 4.2: the D-25 line "on" of this deploy's time. 4.3: `The same
  numbers`. 4.4: the 23 lines of `F8e.expected`. 4.5: `finance.conf: not installed (unchanged)`. 4.6: an after-dump and
  `PASS` (migration 13).
- 5: the summary, with `Numbers: the same before and after (…)` (keep it for step 7), then `Left for you: the browser
  checks and the smoke test of the stage's checklist, then: deploy/deploy.sh finish`: here, the suite of step 5.

A FAILED line: stop, read it, and send it to the PM; it prints the rollback command, which isn't run. The way back is
the last block, and only for a failed deploy.

**5. On the laptop: the end-to-end suite against production** (D-51, D-56), in place of the browser checks and the
smoke test, from a clean checkout of M:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout main && git status --short && git log -1 --format='%H %s'
```

You should see no line from `git status --short`, then M in full. If `git status` lists anything, or the commit is
another, stop.

Then the suite, alone in its block. Read its banner (the target https://app.finance-nl.com, `e2e-a
(e2e-a@finance-nl.com)`, `e2e-b (e2e-b@finance-nl.com)`, `E2E_FAMILY: on`, M and "clean tree"), then type `E2E PROD`
after the question and press Enter.

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

It takes about eight minutes (each family spec has B join the budget, at least 31 s after the one before). Paste its
summary into the chat, from `===== E2E summary =====` to the password search's line. You should see `Commit:` M
`(clean tree)`, `E2E_FAMILY: on`, `pages passed` (2 tests), `sign-in passed`, `smoke passed`, `family F7 passed`,
`family F8 passed`, `family F8d passed`, `time-zone passed` (2 tests), `cleanup passed`, both accounts `sign-in
checked (/api/me: …)` with their data deleted and signed out, `Result: PASSED` and `Password search over the artifacts:
0 hits`. The specs are F8d's as they were, with two changes in how they look: they look for an amount in a page with
`wholeNumber()`, a whole number and not a substring (D-119), and the time-zone spec's two tests have fixed titles and pick
their zone when they run (America/Los_Angeles, and Pacific/Kiritimati from 10:00 UTC or Etc/GMT+12 before), so the run
may be started at any time of day.

- A second run is allowed once, after fixing the cause, only if the first stopped before sending anything ("Refused,
  nothing done", "Not confirmed", "No terminal … nothing done", D-58). After a failed sign-in or `ABORTED` there is no
  retry: do the browser checks and the smoke test of [OPS-2b's appendix](#appendix-ops-2bs-browser-checks-and-smoke-test-by-hand)
  by hand, and answer `finish` from them.
- If a spec or the cleanup failed (`Result: FAILED`): don't run `finish` until the PM has read the summary (D-59). If
  the app is broken, `finish` is answered `no` and the PM decides on the rollback; if the suite is wrong, that item is
  checked by hand instead. A failed cleanup names what to delete by hand.
- Left to check by hand, each with its reason: **nothing of F8e's plan.** D-118's clamp shows only for a member whose
  today is before the budget's start date, which no spec of the suite sets up (the time-zone spec has one account, with no
  second member), and production holds no family member to show it; `UserTimeZoneApiTests.aLeavingDateIsNeverBeforeTheJoinDate`
  proves it, and the clamp changes a left date only, which nothing reads.

**6. On the server: finish**, only after step 5, alone in its block; type `yes` or `no` to each question: `yes` to both
only if step 5's summary says `Result: PASSED` with 0 password hits (or, after a run that stopped before the specs, only
if the appendix's checks passed in full); otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, the pages 5 of 5, the two
answers, "Family numbers after the smoke test: the family lines as before the deploy" (the suite deletes everything it
made), the images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify F8e, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify F8e
```

You should see `verify F8e at <M's 7 characters> …: OK`: both images "the recorded image", the pages 5 of 5, Flyway V13,
the D-25 line "on", `F8e.expected`'s 23 lines, and the numbers exactly those of step 4's `Numbers:` line: the suite leaves
no row of `e2e-a` or `e2e-b`. A real user signing up or writing meanwhile explains a difference in their own lines only;
judge it before going on.

**8. Acceptance: `rollback.sh 05397a7` goes to its question**, changing nothing. Each block alone, in this order.

The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:05397a77f1df1b5e4989fbbb29a54126479b07a3 finance-tracker-web:05397a77f1df1b5e4989fbbb29a54126479b07a3; cat /var/lib/finance-deploy/last-good; }
```

You should see `05397a77f1df1b5e4989fbbb29a54126479b07a3`; the api's and the web's previous images twice each
(`sha256:5ecd17d1a6cc…` and `sha256:0c666829ecd4…`, or other IDs of the same content, as the containerd store gives);
and `last-good` with `commit=` M and `finish=passed …`.

`rollback.sh 05397a7`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 05397a7
```

You should see step 1 the image store and platform; step 2 `Target: 05397a7 docs: F8d's change log entry, the commit count
in F8d's checklist (F8d), the commit HEAD's deploy replaced (…-<M's 7 characters>); its status, its newest line in the
history: good`; step 3 the api and web images accepted (by ID or by content); step 4 `Flyway's latest row: 13 refunds
counterparty payments journal currency import sync true; the target's highest migration: V13` and **no further line**
(neither the V7, the V11 nor the V13 check applies to a target whose highest migration is V13, and F8e has no migration
of its own); then the question, and after `no`: `REFUSED at "5. Confirmation": not confirmed` and "Nothing changed."
Then the block "The rollback state, before" again: the same lines. A refused rollback writes no line in `history`.

**9. CI on Ubuntu 26.04 (D-44, D-124)**, last, only now: CLAUDE.md allows it only on a commit that is deployed and
finished, which M now is, and "Run workflow" runs on the branch's head, which is M as long as nothing else is pushed to
`main`. On GitHub, Actions → "CI on Ubuntu 26.04" → "Run workflow" on `main`, **exactly once**: check that the run names
M, and wait for it to the end (its Deploy scripts job takes about ten minutes). A second dispatch on the same ref cancels
the first: the workflow's concurrency group is `${{ github.workflow }}-${{ github.ref }}` with `cancel-in-progress: true`
(D-124). Run #6 for `05397a7` was cancelled that way, in its "Mutations" step, when run #7 was dispatched at 12:42:51Z
(confirmed by the job's annotation); #7 then passed. Expected: every job green, Backend included: run #6's Backend failed
on one test that looked for an amount in the text of an answer (D-119), which F8e fixed. If the Backend fails again,
send the failing test and its message to the PM. If `main` has moved past M by then, run it under D-60: a temporary
branch at exactly M, deleted afterwards. Send its result to the PM.

**10. Last, only for a failed deploy where the site is down: the rollback**, alone in its block; type `ROLLBACK 05397a7`
at its question. It goes to `05397a7`, F8d's code on the same V13 schema; there is no migration to go back over and no
condition of its own (V13's applies only below V13). The before-dump of this run is kept in the run folder, but nothing
in this deploy writes a row, so a restore is not expected.

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 05397a7
```

**Results of this deploy (2026-10-08).** Each step went as written above.

- Step 1: `main` and `feature/family-budget` fast-forwarded `05397a7..39e6e61`; CI #69 (`main`) and #70
  (`feature/family-budget`), 10 check runs, all `completed success`.
- Step 2: the pre-flight at about 07:53Z matched "Production now" of F8d, except that both containers had started at
  2026-10-08T04:00:19Z: the host's automatic reboot at 04:00 UTC ("Automatic reboots").
- Step 3: `verify F8d` OK at 08:04:02Z, the numbers unchanged.
- Step 4: run folder `/var/lib/finance-deploy/runs/2026-10-08T080730Z-39e6e61`; 7 commits; `Migrations added: none`;
  before-dump `finance-2026-10-08T0807Z.dump`, 1453545 bytes, SHA-256
  `cdce44bc8de2191ae0f9fd2243c4fc05e853ca406d9e4a6f048f734a768d9511`, restore test PASS; 3.2 kept `05397a7`'s images as
  `:05397a77f1df1b5e4989fbbb29a54126479b07a3` and `:previous` and removed `8d75f83`'s tags; the api rebuilt (image
  `sha256:e2d0f8534444c94a17729a455b0e4f1053eca4b04bf47b8c01fbce5f23f83fed`, content
  `sha256:c37de31fd63bbb9c3aadf781455491683bfbef6adf9c7ad9a72b42000833a179`); the web fully cached, unchanged, its
  container left running (image `sha256:0c666829ecd4a23ac6a5e83e919c81a2da2ec4bd052fa098baab8bb305c55146`, content
  `sha256:ac2729a6dd402190ec34040bf024185e218b0ccd4a3431ee4de42110fcd695da`); Flyway V13 "up to date", the api started
  at 08:09:14Z; the same numbers (users=3, every `family_*` 0); `F8e.expected`'s 23 lines; after-dump
  `finance-2026-10-08T0809Z.dump`, 1453544 bytes, SHA-256
  `e25074b81a841a038c6a605af9a67be5229a1bcbc365f17171013dffc87583fd`, PASS.
- Step 5: `e2e:prod` from a clean checkout of M, 08:10:53Z to 08:12:45Z: every spec passed (time zone: 2 tests),
  `Result: PASSED`, 0 password hits.
- Step 6: `finish` passed, answers at 08:14:09Z and 08:14:13Z; `last-good` `finish=passed 2026-10-08T08:14:14Z`.
- Step 7: `verify F8e` OK at 08:14:29Z, the numbers unchanged.
- Step 8: `rollback.sh 05397a7` refused at its question (folder `2026-10-08T081455Z-rollback-05397a7`), V13 against V13
  and no further line; the rollback state the same before and after.
- Step 9: "CI on Ubuntu 26.04" run #8, id `37748791216`, `workflow_dispatch` on `main` at `39e6e61`, attempt 1: Backend,
  Frontend, Web image and Deploy scripts all success.
- Step 10: not used.

## F8d's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after F8d, the last commit F8d's report names in full; `main`
fast-forwards to it in step 1 (D-57), so M is `origin/main` and a fast-forward of the running `b6258f6`. M holds this
checklist, so the checklist can't name M's hash itself: the report does, and every block below that takes it says
`<M>`; type M's full hash (40 characters) there before pasting the block. Pasted as it is, bash reads `<M>` as a
redirection from a file `M` that doesn't exist, and runs nothing. **Stage:** `F8d` (`deploy/checks/F8d.sql` and
`F8d.expected`, 22 lines): refunds (D-79), payments from accounts that require a counterparty (D-80), the payer's payee
(D-81), the journal's currencies (D-93), the import's sync fields (D-48), join dates never before the start date (D-104)
and the midnight request that waits for a visible tab (D-107), with the agent's choices D-108 to D-116 (V13). **The
switch:** on (`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z) before, during and after this deploy. **The
suite:** run from a clean checkout of M itself, with `E2E_FAMILY=on`; it replaces the browser checks and the smoke test
(D-51, D-56) and has a spec more than F8c's, family F8d (`05-family-f8d.spec.ts`); the time zone spec is
`06-time-zone.spec.ts` now. This checklist is for this deploy only.

Rules for every block (CLAUDE.md, "Deploy checklists"): paste one block at a time, and the next only once the shell
prompt (`root@auth-1:…#` on the server, yours on the laptop) has returned. A server block starts with
`cd /opt/finance-tracker &&`, or is wrapped in `cd /opt/finance-tracker && {` … `}`, so that pasted on the laptop it
does nothing. A command that asks a question (`deploy.sh run`, `finish`, `rollback.sh`, and on the laptop
`npm run e2e:prod`) is alone in its block; type its answer on the keyboard, after the question, never paste it.

What runs and why:

- `run` is the clone's script, `b6258f6`'s, which F8d doesn't change (`deploy.sh` and `common.sh` are the same; of
  `deploy/` this runbook, the two check files, `rollback.sh` and its tests differ; bash reads the script before the
  merge). Its step 1.3 requires M to be `origin/main` after `git fetch` and a fast-forward of `HEAD` (`b6258f6`). 1.3
  lists the 13 commits of F8d, "Migrations added: V13__refunds_counterparty_payments_journal_currency_import_sync.sql",
  and under `deploy/`: seven files, `RUNBOOK.md`, `checks/F8d.expected`, `checks/F8d.sql`, `rollback.sh`,
  `tests/mutate.sh`, `tests/run.sh` and `tests/stubs/docker`. `finance.caddy`, the postgres service and
  `pg-backup/finance.conf` don't change.
- Both images are rebuilt with new content: the backend (V13, refunds, the counterparty and the payee, the journal's
  currencies, the import's sync fields) and the frontend (the Refund toggle, the counterparty and payee fields, the
  journal's currencies, the midnight request) change. Compose recreates `api` and `web`; signed-in browser sessions
  end. The api migrates the database to V13 at its start (Flyway: "Successfully applied 1 migration to schema "app",
  now at version v13"), additive (ADR 0004, "F8d"): columns, checks, an index and three replaced trigger functions, no
  table, so the numbers (`numbers.sql`) don't change. V13 gives every existing family journal row its currency (none in
  production unless real families have recorded since the last check); no other row changes.
- 3.2 keeps the running images (`b6258f6`'s api `sha256:f36e890b54a2…`, web `sha256:47ab893a8202…`) as
  `:b6258f6fd25e996f06afa71789614a16d7046e35` and `:previous`, and `/root/finance-tracker.previous` then names
  `b6258f6`; it removes the tags of the oldest of the revisions it keeps (`b6870f2…`), as "Deploying with deploy.sh"
  says.
- 4.4 compares `F8d.sql`'s output with `F8d.expected`, 22 lines: Flyway's latest row V13; the six new columns (the
  journal's `currency` and the five sync fields) nullable; the four constraints of V13 once each and the three V7
  checks of an amount's sign gone; the index of the import's reference; the guard's and the shares' check's new text;
  the trigger that fills a journal row's currency; 0 records or shares of the wrong sign; 0 journal rows without their
  currency; 0 unbalanced entries; 0 ECB rouble rates after 2022-03-01. No line can differ legitimately: it counts no
  refund, no counterparty payment and no imported record, which real users may create at any time. A difference in any
  line is a fault: stop and send the diff to the PM.
- **The rollback target after this deploy is `b6258f6`** (V12's code on the V13 schema), and unlike F8c's it has a
  condition: `rollback.sh b6258f6` refuses to go back below V13 while a live family refund, or a payment line on an
  account that requires a counterparty, exists (ADR 0004, "F8d"; V12's code would turn a refund into an expense when its
  amount changes, fail on another member's change of it, and refuse to re-post such a payment). It names the count, the
  reason and the dump taken before the deploy, which is kept in the run folder: going back then needs a restore from it
  ("Restore from a backup"), and everything written since is lost. Until a real user writes either, the way back is
  `rollback.sh`.
- `finish` has no time limit after `run`'s summary: the suite may take its time; run nothing else of `deploy.sh` or
  `rollback.sh` between `run` and `finish` but what this checklist names.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted
F8d and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git fetch origin && git checkout feature/family-budget && git status --short && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git log -1 --format='%H %P %s'
```

You should see no line from `git status --short`, a fast-forward of `main` from `b6258f6`, the push of both branches,
and M in full with its parent and F8d's last subject: exactly the commit F8d's report names. If the merge says `Not
possible to fast-forward`, or the hash is another, stop and tell the PM. CI starts with the push, on M; don't start
"CI on Ubuntu 26.04" now (step 9 says when, D-44).

CI on M, read only, from GitHub's public API, once the five jobs have had time to finish (about ten minutes); type M:

```bash
# On the laptop
M=<M>; curl -fsS -H 'Accept: application/vnd.github+json' "https://api.github.com/repos/sergeyzoloto/finance-tracker/commits/$M/check-runs?per_page=100" | python3 -c 'import json, sys; d = json.load(sys.stdin); print(d["total_count"]); [print(r["name"], r["status"], r["conclusion"]) for r in d["check_runs"]]'
```

You should see `10`, then `Backend`, `Deploy scripts`, `Dependency updates`, `Frontend` and `Web image` twice each,
each `completed success` (D-95: pushing `main` and `feature/family-budget` at one commit starts CI twice); `5`, each name
once, if only one run happened. The two Backend runs have run the test classes in random order with their run numbers
as seeds (D-99); a failure of either is a real fault: stop. A failure only of the Frontend job may be re-run once
(D-94); if the re-run passes the deploy goes on, if it fails again stop. Anything else: stop; `run`'s gate (1.5) would
refuse anyway.

**2. On the server: the pre-flight, read only.** Send its whole output to the PM before going on.

```bash
# On the server (read only)
cd /opt/finance-tracker && {
docker version -f 'Docker server {{.Server.Version}}, {{.Server.Os}}/{{.Server.Arch}}'; docker compose version
docker info -f 'Image store: {{json .DriverStatus}}'
git log -1 --format='Clone: %H %s'; git status --short; echo "previous file: $(cat /root/finance-tracker.previous)"
cat /var/lib/finance-deploy/last-good
cat /var/lib/finance-deploy/contents
tail -n 6 /var/lib/finance-deploy/history
ls -1 /var/lib/finance-deploy/runs | tail -n 5
docker inspect -f '{{.Name}} image {{.Image}} content {{with .ImageManifestDescriptor}}{{.Digest}}{{end}} started {{.State.StartedAt}}' finance-tracker-api finance-tracker-web
docker image ls -a --no-trunc --format '{{.ID}} {{.Repository}}:{{.Tag}}' | grep finance-tracker-
for i in finance-tracker-api:previous finance-tracker-api:latest finance-tracker-api:bfb8cc68f8ae405f1b344eefd72c9f14a1e410ed finance-tracker-api:8d75f839eb980666c674f7b000de7ec0ec0b2959 finance-tracker-api:b6870f2b6272aebe0b5989a2128f2a28bf63af44 finance-tracker-web:previous finance-tracker-web:latest finance-tracker-web:bfb8cc68f8ae405f1b344eefd72c9f14a1e410ed finance-tracker-web:8d75f839eb980666c674f7b000de7ec0ec0b2959 finance-tracker-web:b6870f2b6272aebe0b5989a2128f2a28bf63af44; do echo "$i content: $(docker image inspect --platform linux/amd64 -f '{{.Id}}' "$i" 2>&1)"; done
docker logs --since "$(docker inspect -f '{{.State.StartedAt}}' finance-tracker-api)" finance-tracker-api 2>&1 | grep -E 'Schema "app" is up to date|Family ledgers \(D-25\)|Started FinanceTrackerApplication'
grep -c '^FAMILY_LEDGERS_ENABLED=true$' deploy/app/.env; stat -c '%a %U %n' deploy/app/.env deploy/app/.env.2*
}
```

You should see, as "Production now" left it after F8c (2026-10-07):

- Docker server 29.8.2, linux/amd64 (or a later patch the PM knows of); Compose; `Image store:
  [["driver-type","io.containerd.snapshotter.v1"]]`.
- `Clone: b6258f6fd25e996f06afa71789614a16d7046e35 docs: F8c-fix's change log entry (F8c-fix)`, or a later commit of
  `main` if only documentation was pulled since; `git status --short` printing **nothing** (the `.env` copies are
  ignored), so only `previous file: bfb8cc68f8ae405f1b344eefd72c9f14a1e410ed` follows.
- `last-good`: `commit=b6258f6fd25e996f06afa71789614a16d7046e35`, `api_image=sha256:f36e890b54a2…`,
  `web_image=sha256:47ab893a8202…`, `api_content=sha256:153c2f163ee3…`, `web_content=sha256:933c26a171a0…`,
  `source=deploy`, `finish=passed 2026-10-07T08:02:3…Z` (after the two answers of 08:02:33Z and 08:02:35Z). `contents`
  holds the contents of the revisions it keeps, `b6258f6`'s among them.
- The history ending with F8c's `good b6258f6…` lines. A refused rollback writes no line in `history`: the acceptance of
  2026-10-07 (08:24:32Z) left none, and F8c's pre-flight expected one by mistake. The newest run folders
  `2026-10-07T075247Z-b6258f6` (F8c's run) and, last, `2026-10-07T082432Z-rollback-bfb8cc6` (the acceptance, status
  refused).
- The containers on api `sha256:f36e890b54a2…` (content `sha256:153c2f163ee3…`) and web `sha256:47ab893a8202…` (content
  `sha256:933c26a171a0…`), **both started 2026-10-07T07:53Z** (F8c's step 3.4 recreated both).
- `:previous` and `:bfb8cc68…` of the api `sha256:62511293a8f3…`, of the web `sha256:6315d9c555f8…` (F8c's 3.2 kept
  `bfb8cc6`'s images); `:8d75f83…` and `:b6870f2…` as F8c's run left them; `:latest` the running images. No tag of
  `4510003…` (F8c's 3.2 removed them) and none of `b6258f6…` yet: this deploy's 3.2 creates them.
- The log lines of the api's start of 2026-10-07 (the migration to v12 line, "Successfully applied 1 migration", and
  the D-25 line "on"); `1`; `600 root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify F8c
```

You should see `verify F8c at b6258f6 …: OK`: both images "the recorded image", `Image store: containerd, platform
linux/amd64`, the pages 5 of 5, Flyway V12, the D-25 line "on", `F8c.expected`'s 6 lines, and the 21 numbers. Keep the
numbers: step 4 prints them again, and step 7 compares with them. Real users may have made family rows since F8c (the
numbers' `family_*` are no longer all 0): that is not a difference.

**4. On the server: the deploy**, alone in its block; type M's 7 characters at the confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> F8d
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.2: `HEAD: b6258f6 docs: F8c-fix's change log entry …`, the running images, `Last good deploy: b6258f6 … (deploy)`,
  its status `good`, both images "the recorded image", the read-only role's line.
- 1.3: the fetch; the 13 commits from `b6258f6` to M; `Migrations added: V13__refunds_counterparty_payments_journal_currency_import_sync.sql`;
  under `deploy/` the seven files listed above.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (…)` (D-95; `5 check runs` if only one run happened). 1.6: the F8d files. 1.7: the 21 numbers of step 3.
- 1.8: a fresh dump, its restore test `PASS`, and the before-dump preserved in the run folder (D-43), with its SHA-256.
- 2: `Deploy <M's 7 characters> (<its subject>), stage F8d, over b6258f6.` and the commits line; type the 7 characters.
- 3.1: `git merge --ff-only <M>`: `Fast-forward` and the files. 3.2: the running images kept as
  `:b6258f6fd25e996f06afa71789614a16d7046e35` and `:previous`, and the oldest kept revision's tags removed. 3.3: api and
  web built (the api's build runs Maven: a few minutes). 3.4: both recreated. 3.5: `api: healthy, web: healthy` (the
  api takes up to two minutes: it migrates first). 3.6: `Pages: 5 of 5 as expected`.
- 4.1: `Latest row: 13 refunds counterparty payments journal currency import sync true; the highest migration in <M>:
  V13`, the line `Successfully applied 1 migration to schema "app", now at version v13` and `Started: …`, of this deploy's
  time. 4.2: the D-25 line "on" of this deploy's time. 4.3: `The same numbers`. 4.4: the 22 lines of `F8d.expected`.
  4.5: `finance.conf: not installed (unchanged)`. 4.6: an after-dump and `PASS`.
- 5: the summary, with `Numbers: the same before and after (…)` (keep it for step 7), then `Left for you: the browser
  checks and the smoke test of the stage's checklist, then: deploy/deploy.sh finish`: here, the suite of step 5.

A FAILED line: stop, read it, and send it to the PM; it prints the rollback command, which isn't run. The way back is
the last block, and only for a failed deploy.

**5. On the laptop: the end-to-end suite against production** (D-51, D-56), in place of the browser checks and the
smoke test, from a clean checkout of M:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout main && git status --short && git log -1 --format='%H %s'
```

You should see no line from `git status --short`, then M in full. If `git status` lists anything, or the commit is
another, stop.

Then the suite, alone in its block. Read its banner (the target https://app.finance-nl.com, `e2e-a
(e2e-a@finance-nl.com)`, `e2e-b (e2e-b@finance-nl.com)`, `E2E_FAMILY: on`, M and "clean tree"), then type `E2E PROD`
after the question and press Enter.

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

It takes about eight minutes (each family spec has B join the budget, at least 31 s after the one before). Paste its
summary into the chat, from `===== E2E summary =====` to the password search's line. You should see `Commit:` M
`(clean tree)`, `E2E_FAMILY: on`, `pages passed` (2 tests), `sign-in passed`, `smoke passed`, `family F7 passed`,
`family F8 passed`, **`family F8d passed`**, `time-zone passed` (2 tests), `cleanup passed`, both accounts `sign-in
checked (/api/me: …)` with their data deleted and signed out, `Result: PASSED` and `Password search over the artifacts:
0 hits`. The F8d spec is new here: e2e-a marks a new personal expense as a family expense and types a payee for the
first time ("Corner shop", created with it), and another with "The bank"; the payee is on e2e-a's own payment entry and
page of the record, and nowhere in e2e-b's page, list or journal; e2e-a's refund of €10.00 ("Add a refund") shows with
its minus on the record, in the list and in the journal, with e2e-b's share -€5.00; e2e-a pays €30.00 from "Debts to
creditors", which asks for its counterparty ("The bank"), and e2e-b never sees the account or the counterparty; B owes A
€33.00, the month's Groceries total is €66.00, the integrity check passes for both; both leave, and Delete all my data
for both.

- A second run is allowed once, after fixing the cause, only if the first stopped before sending anything ("Refused,
  nothing done", "Not confirmed", "No terminal … nothing done", D-58). After a failed sign-in or `ABORTED` there is no
  retry: do the browser checks and the smoke test of [OPS-2b's appendix](#appendix-ops-2bs-browser-checks-and-smoke-test-by-hand)
  by hand, and answer `finish` from them.
- If a spec or the cleanup failed (`Result: FAILED`): don't run `finish` until the PM has read the summary (D-59). If
  the app is broken, `finish` is answered `no` and the PM decides on the rollback; if the suite is wrong, that item is
  checked by hand instead. A failed cleanup names what to delete by hand.
- Left to check by hand, each with its reason: **nothing of F8d's plan.** The suite makes its own refund, payee and
  counterparty payment with two test accounts and deletes them; a real family's first refund or credit payment is the
  moment after which `rollback.sh b6258f6` stops being possible (see "What runs and why"), which is no check but the
  PM's to know.

**6. On the server: finish**, only after step 5, alone in its block; type `yes` or `no` to each question: `yes` to both
only if step 5's summary says `Result: PASSED` with 0 password hits (or, after a run that stopped before the specs, only
if the appendix's checks passed in full); otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, the pages 5 of 5, the two
answers, "Family numbers after the smoke test: the family lines as before the deploy" (the suite deletes everything it
made), the images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify F8d, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify F8d
```

You should see `verify F8d at <M's 7 characters> …: OK`: both images "the recorded image", the pages 5 of 5, Flyway V13,
the D-25 line "on", `F8d.expected`'s 22 lines, and the numbers exactly those of step 4's `Numbers:` line: the suite leaves
no row of `e2e-a` or `e2e-b`. A real user signing up or writing meanwhile explains a difference in their own lines only;
judge it before going on.

**8. Acceptance: `rollback.sh b6258f6` goes to its question**, changing nothing. Each block alone, in this order.

The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:b6258f6fd25e996f06afa71789614a16d7046e35 finance-tracker-web:b6258f6fd25e996f06afa71789614a16d7046e35; cat /var/lib/finance-deploy/last-good; }
```

You should see `b6258f6fd25e996f06afa71789614a16d7046e35`; the api's and the web's previous images twice each
(`sha256:f36e890b54a2…` and `sha256:47ab893a8202…`, or other IDs of the same content, as the containerd store gives);
and `last-good` with `commit=` M and `finish=passed …`.

`rollback.sh b6258f6`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh b6258f6
```

You should see step 1 the image store and platform; step 2 `Target: b6258f6 docs: F8c-fix's change log entry …, the
commit HEAD's deploy replaced (…-<M's 7 characters>); its status, its newest line in the history: good`; step 3 the api
and web images accepted (by ID or by content); step 4 `Flyway's latest row: 13 refunds counterparty payments journal
currency import sync true; the target's highest migration: V12` and then, **new in F8d**, `No family refund and no
payment on an account that requires a counterparty: the code before V13 reads every record and payment as it is.` (the
V7 and V11 checks don't apply to a target whose highest migration is V12); then the question, and after `no`:
`REFUSED at "5. Confirmation": not confirmed` and "Nothing changed." Then the block "The rollback state, before"
again: the same lines.

If step 4 instead says `REFUSED at "4. The database (D-22)"` with `production holds N family refunds` or `N family
payment lines on accounts that require a counterparty`, a real user has already written one: nothing changed, and the
deploy stays; send it to the PM, who knows from then on that the way back below V13 is a restore from the run's
before-dump, as the message says.

**9. CI on Ubuntu 26.04 (D-44)**, last, only now: CLAUDE.md allows it only on a commit that is deployed and finished,
which M now is, and "Run workflow" runs on the branch's head, which is M as long as nothing else is pushed to `main`.
On GitHub, Actions → "CI on Ubuntu 26.04" → "Run workflow" on `main`; check that the run names M. Expected: every job
green, Backend included (it keeps the file system's class order, which F8c-0's fix made green on this runner, run #5
for `b6258f6`). If `main` has moved past M by then, run it under D-60: a temporary branch at exactly M, deleted
afterwards. Send its result to the PM.

**10. Last, only for a failed deploy where the site is down: the rollback**, alone in its block; type `ROLLBACK b6258f6`
at its question. It goes to `b6258f6`, V12's code on the V13 schema, which runs unchanged while no live refund and no
payment on an account that requires a counterparty exists; the database stays at V13, additive. `rollback.sh` refuses
otherwise (its V13 condition, step 8), naming the count and the dump preserved before the deploy: then the way back is
"Restore from a backup" from that dump. After a failed deploy no real user has had time to write either, and the
suite's own data, if the suite failed halfway, is deleted by its cleanup, so the refusal is not expected.

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh b6258f6
```

## F8c's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after F8c-fix (the PM's review of F8c, D-103 to D-106), the last commit F8c-fix's report names in full; `main`
fast-forwards to it in step 1 (D-57), so M is `origin/main` and a fast-forward of the running `bfb8cc6`. M holds this
checklist, so the checklist can't name M's hash itself: the report does, and every block below that takes it says
`<M>`; type M's full hash (40 characters) there before pasting the block. Pasted as it is, bash reads `<M>` as a
redirection from a file `M` that doesn't exist, and runs nothing. **Stage:** `F8c` (`deploy/checks/F8c.sql` and
`F8c.expected`, 6 lines): D-100, D-101 and D-103 to D-106, each user's time zone (V12), with F8c-0's test fixes, the error
boundaries and the guards, and CI's random test order (D-99). **The switch:** on (`FAMILY_LEDGERS_ENABLED=true` since
2026-10-03T09:25:40Z) before, during and after this deploy. **The suite:** run from a clean checkout of M itself, with
`E2E_FAMILY=on`; it replaces the browser checks and the smoke test (D-51, D-56) and has a spec more than F8's, the time
zone (`05-time-zone.spec.ts`). This checklist is for this deploy only; don't run it again for another (D-98 is lifted:
real family records may exist now, in another currency than their budget's too, and the numbers below allow for them: D-105).

Rules for every block (CLAUDE.md, "Deploy checklists"): paste one block at a time, and the next only once the shell
prompt (`root@auth-1:…#` on the server, yours on the laptop) has returned. A server block starts with
`cd /opt/finance-tracker &&`, or is wrapped in `cd /opt/finance-tracker && {` … `}`, so that pasted on the laptop it
does nothing. A command that asks a question (`deploy.sh run`, `finish`, `rollback.sh`, and on the laptop
`npm run e2e:prod`) is alone in its block; type its answer on the keyboard, after the question, never paste it.

What runs and why:

- `run` is the clone's script, `bfb8cc6`'s, which F8c doesn't change (no file of `deploy/` but this runbook and the two
  check files differs; bash reads the script before the merge). Its step 1.3 requires M to be `origin/main` after `git
  fetch` and a fast-forward of `HEAD` (`bfb8cc6`): M descends from it through F8c-0 (`e058c9b`, `46bf9eb`), F8c's
  eight commits and F8c-fix's five commits. 1.3 lists those 15 commits, "Migrations added: V12__user_time_zone.sql", and under `deploy/`: three
  files, `RUNBOOK.md`, `checks/F8c.expected` and `checks/F8c.sql`. `finance.caddy`, the postgres service and
  `pg-backup/finance.conf` don't change.
- Both images are rebuilt with new content: the backend (V12, `Today`, the endpoints `PUT /api/settings/time-zone` and
  `GET /api/settings/time-zones`, `/api/me`) and the frontend (the zone, today from `/api/me`, the boundaries) change. Compose recreates `api` and `web`;
  signed-in browser sessions end, and the first page each user loads afterwards saves the browser's zone. The api
  migrates the database to V12 at its start (Flyway: "Successfully applied 1 migration to schema "app", now at version
  v12"), additive: a nullable column `user_settings.time_zone` and V9's invite check replaced (ADR 0002, "Amendment,
  F8c"); no row changes.
- 3.2 keeps the running images (`bfb8cc6`'s api `sha256:62511293a8f3…`, web `sha256:6315d9c555f8…`) as
  `:bfb8cc68f8ae405f1b344eefd72c9f14a1e410ed` and `:previous`, and `/root/finance-tracker.previous` then names
  `bfb8cc6`; it removes the tags of the oldest of the revisions it keeps, as "Deploying with deploy.sh" says.
- 4.4 compares `F8c.sql`'s output with `F8c.expected`, 6 lines: Flyway's latest row V12, `user_settings.time_zone` a
  nullable text column, its length check, V9's invite check now at the date at UTC+14 and without `current_date`, 0
  unbalanced entries, 0 ECB rouble rates after 2022-03-01. The numbers (`numbers.sql`) are unchanged by V12, which adds
  no table. No line of it can differ legitimately: since D-105 the file has no line for records in another currency than
  their budget's (F8's file had it as ADR 0004's rollback condition), because this deploy's rollback target, `bfb8cc6`,
  is V11's code and reads such records correctly; a real member may have recorded in another currency before this
  deploy, or may after it. A difference in any of the 6 lines is a fault: stop and send the diff to the PM.
- The rollback target after this deploy is `bfb8cc6` (the V11 code on the V12 schema): its code ignores the new
  column, so `rollback.sh bfb8cc6` has no V12 condition: its target's highest migration is V11, so neither of its
  refusals (below V7, below V11) applies, and the users' zones stay in the database, unused.
- `finish` has no time limit after `run`'s summary: the suite may take its time; run nothing else of `deploy.sh` or
  `rollback.sh` between `run` and `finish` but what this checklist names.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted
F8c and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git fetch origin && git checkout feature/family-budget && git status --short && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git log -1 --format='%H %P %s'
```

You should see no line from `git status --short`, a fast-forward of `main` from `bfb8cc6`, the push of both branches,
and M in full with its parent and F8c's last subject: exactly the commit F8c's report names. If the merge says `Not
possible to fast-forward`, or the hash is another, stop and tell the PM. CI starts with the push, on M; don't start
"CI on Ubuntu 26.04" now (step 9 says when, D-44).

CI on M, read only, from GitHub's public API, once the five jobs have had time to finish (about ten minutes); type M:

```bash
# On the laptop
M=<M>; curl -fsS -H 'Accept: application/vnd.github+json' "https://api.github.com/repos/sergeyzoloto/finance-tracker/commits/$M/check-runs?per_page=100" | python3 -c 'import json, sys; d = json.load(sys.stdin); print(d["total_count"]); [print(r["name"], r["status"], r["conclusion"]) for r in d["check_runs"]]'
```

You should see `10`, then `Backend`, `Deploy scripts`, `Dependency updates`, `Frontend` and `Web image` twice each,
each `completed success` (D-95: pushing `main` and `feature/family-budget` at one commit starts CI twice); `5`, each name
once, if only one run happened. The two Backend runs have run the test classes in random order with their run numbers
as seeds (D-99); a failure of either is a real fault: stop. Anything else: stop; `run`'s gate (1.5) would refuse anyway.

**2. On the server: the pre-flight, read only.** Send its whole output to the PM before going on.

```bash
# On the server (read only)
cd /opt/finance-tracker && {
docker version -f 'Docker server {{.Server.Version}}, {{.Server.Os}}/{{.Server.Arch}}'; docker compose version
docker info -f 'Image store: {{json .DriverStatus}}'
git log -1 --format='Clone: %H %s'; git status --short; echo "previous file: $(cat /root/finance-tracker.previous)"
cat /var/lib/finance-deploy/last-good
cat /var/lib/finance-deploy/contents
tail -n 6 /var/lib/finance-deploy/history
ls -1 /var/lib/finance-deploy/runs | tail -n 5
docker inspect -f '{{.Name}} image {{.Image}} content {{with .ImageManifestDescriptor}}{{.Digest}}{{end}} started {{.State.StartedAt}}' finance-tracker-api finance-tracker-web
docker image ls -a --no-trunc --format '{{.ID}} {{.Repository}}:{{.Tag}}' | grep finance-tracker-
for i in finance-tracker-api:previous finance-tracker-api:latest finance-tracker-api:8d75f839eb980666c674f7b000de7ec0ec0b2959 finance-tracker-api:b6870f2b6272aebe0b5989a2128f2a28bf63af44 finance-tracker-api:45100032b97bc2809ab7b8ec9538735ebbd8426a finance-tracker-web:previous finance-tracker-web:latest finance-tracker-web:8d75f839eb980666c674f7b000de7ec0ec0b2959 finance-tracker-web:b6870f2b6272aebe0b5989a2128f2a28bf63af44 finance-tracker-web:45100032b97bc2809ab7b8ec9538735ebbd8426a; do echo "$i content: $(docker image inspect --platform linux/amd64 -f '{{.Id}}' "$i" 2>&1)"; done
docker logs --since "$(docker inspect -f '{{.State.StartedAt}}' finance-tracker-api)" finance-tracker-api 2>&1 | grep -E 'Schema "app" is up to date|Family ledgers \(D-25\)|Started FinanceTrackerApplication'
grep -c '^FAMILY_LEDGERS_ENABLED=true$' deploy/app/.env; stat -c '%a %U %n' deploy/app/.env deploy/app/.env.2*
}
```

You should see, as "Production now" left it after F8 (2026-10-06):

- Docker server 29.8.2, linux/amd64 (or a later patch the PM knows of); Compose; `Image store:
  [["driver-type","io.containerd.snapshotter.v1"]]`.
- `Clone: bfb8cc68f8ae405f1b344eefd72c9f14a1e410ed docs: F8b-fix in F8's checklist, D-92 to D-96`, or a later commit of
  `main` if only documentation was pulled since; `git status --short` printing **nothing**: the `.env` copies are
  ignored (`.gitignore:38`, `deploy/app/.env.[0-9]*`), so only `previous file: 8d75f839eb980666c674f7b000de7ec0ec0b2959`
  follows.
- `last-good`: `commit=bfb8cc68f8ae405f1b344eefd72c9f14a1e410ed`, `api_image=sha256:62511293a8f3…`,
  `web_image=sha256:6315d9c555f8…`, `api_content=sha256:6df207b65fc0…`, `web_content=sha256:5995f2252d25…`,
  `source=deploy`, `finish=passed 2026-10-06T18:55:5…Z` (after the two answers of 18:55:50Z and 18:55:53Z). `contents`
  holds the contents of the revisions it keeps, `bfb8cc6`'s among them.
- The history ending with F8's lines (`good bfb8cc6…`): a refused rollback writes no line in `history` (F8c's pre-flight
  expected one and found none, 2026-10-07); the newest run folders `2026-10-06T185034Z-bfb8cc6` (F8's run) and, last,
  `2026-10-06T185727Z-rollback-8d75f83` (the acceptance, status refused).
- The containers on api `sha256:62511293a8f3…` (content `sha256:6df207b65fc0…`) and web `sha256:6315d9c555f8…` (content
  `sha256:5995f2252d25…`), **both started 2026-10-06T18:51Z** (F8's step 3.4 recreated both).
- `:previous` and `:8d75f83…` of the api `sha256:fc9004a8611f…`, of the web `sha256:bba7ff04771a…` (F8's 3.2 kept
  `8d75f83`'s images); `:b6870f2…` and `:4510003…` as F8's run left them; `:latest` the running images. No tag of
  `f0425c0…` (F8's 3.2 removed them) and none of `bfb8cc6…` yet: this deploy's 3.2 creates them.
- The log lines of the api's start of 2026-10-06 (Flyway "Schema "app" is up to date" or the migration to v11 line,
  the D-25 line "on"); `1`; `600 root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify F8
```

You should see `verify F8 at bfb8cc6 …: OK`: both images "the recorded image", `Image store: containerd, platform
linux/amd64`, the pages 5 of 5, Flyway V11, the D-25 line "on", `F8.expected`'s 9 lines, and the 21 numbers. Keep the
numbers: step 4 prints them again, and step 7 compares with them. With D-98 lifted, real users may have made family
rows since F8 (the numbers' `family_*` are no longer all 0): that is not a difference.

**4. On the server: the deploy**, alone in its block; type M's 7 characters at the confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> F8c
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.2: `HEAD: bfb8cc6 docs: F8b-fix …`, the running images, `Last good deploy: bfb8cc6 … (deploy)`, its status `good`,
  both images "the recorded image", the read-only role's line.
- 1.3: the fetch; the 15 commits from `bfb8cc6` to M; `Migrations added: V12__user_time_zone.sql`; under `deploy/`
  the three files listed above.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (…)` (D-95; `5 check runs` if only one run happened). 1.6: the F8c files. 1.7: the 21 numbers of step 3.
- 1.8: a fresh dump, its restore test `PASS`, and the before-dump preserved in the run folder (D-43), with its SHA-256.
- 2: `Deploy <M's 7 characters> (<its subject>), stage F8c, over bfb8cc6.` and the commits line; type the 7 characters.
- 3.1: `git merge --ff-only <M>`: `Fast-forward` and the files. 3.2: the running images kept as
  `:bfb8cc68f8ae405f1b344eefd72c9f14a1e410ed` and `:previous`, and the oldest kept revision's tags removed. 3.3: api and
  web built (the api's build runs Maven: a few minutes). 3.4: both recreated. 3.5: `api: healthy, web: healthy` (the
  api takes up to two minutes: it migrates first). 3.6: `Pages: 5 of 5 as expected`.
- 4.1: `Latest row: 12 user time zone true; the highest migration in <M>: V12`, the line `Successfully applied 1
  migration to schema "app", now at version v12` and `Started: …`, of this deploy's time. 4.2: the D-25 line "on" of
  this deploy's time. 4.3: `The same numbers`. 4.4: the 6 lines of `F8c.expected`. 4.5: `finance.conf: not installed (unchanged)`. 4.6: an after-dump and `PASS`.
- 5: the summary, with `Numbers: the same before and after (…)` (keep it for step 7), then `Left for you: the browser
  checks and the smoke test of the stage's checklist, then: deploy/deploy.sh finish`: here, the suite of step 5.

A FAILED line: stop, read it, and send it to the PM; it prints the rollback command, which isn't run. The way back is
the last block, and only for a failed deploy.

**5. On the laptop: the end-to-end suite against production** (D-51, D-56), in place of the browser checks and the
smoke test, from a clean checkout of M:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout main && git status --short && git log -1 --format='%H %s'
```

You should see no line from `git status --short`, then M in full. If `git status` lists anything, or the commit is
another, stop.

Then the suite, alone in its block. Read its banner (the target https://app.finance-nl.com, `e2e-a
(e2e-a@finance-nl.com)`, `e2e-b (e2e-b@finance-nl.com)`, `E2E_FAMILY: on`, M and "clean tree"), then type `E2E PROD`
after the question and press Enter.

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

It takes about five minutes. Paste its summary into the chat, from `===== E2E summary =====` to the password search's
line. You should see `Commit:` M `(clean tree)`, `E2E_FAMILY: on`, `pages passed` (2 tests), `sign-in passed`, `smoke
passed`, `family F7 passed`, `family F8 passed`, **`time-zone passed`** (2 tests), `cleanup passed`, both accounts
`sign-in checked (/api/me: …)` with their data deleted and signed out, `Result: PASSED` and `Password search over the
artifacts: 0 hits`. The time-zone spec is new here: for e2e-a it runs once with the browser in America/Los_Angeles and
once in Pacific/Kiritimati (UTC+14, from 10:00 UTC) or Etc/GMT+12 (UTC-12, before 10:00 UTC), each time after "Delete
all my data": the first load saves the browser's zone (`/api/me`'s `timeZone`), `/api/me`'s `today` is the date in it
(the test works it out with `Intl`), Settings names both, and a family budget created with no start date typed and an
expense dated on the form's date are accepted; it ends with "Delete all my data", which takes the zone. Each run leaves
no zone for e2e-a, and e2e-b has none.

- A second run is allowed once, after fixing the cause, only if the first stopped before sending anything ("Refused,
  nothing done", "Not confirmed", "No terminal … nothing done", D-58). After a failed sign-in or `ABORTED` there is no
  retry: do the browser checks and the smoke test of [OPS-2b's appendix](#appendix-ops-2bs-browser-checks-and-smoke-test-by-hand)
  by hand, and answer `finish` from them.
- If a spec or the cleanup failed (`Result: FAILED`): don't run `finish` until the PM has read the summary (D-59). If
  the app is broken, `finish` is answered `no` and the PM decides on the rollback; if the suite is wrong, that item is
  checked by hand instead. A failed cleanup names what to delete by hand.
- Left to check by hand, each with its reason: **nothing of F8c's plan.** One thing the suite can't see: a real user's
  zone, since both test accounts are reset by their specs. After `finish`, the owner may open Settings on their own
  account in their own browser and read that the zone shown is theirs (their own first load saved it); that is a look,
  not a gate.

**6. On the server: finish**, only after step 5, alone in its block; type `yes` or `no` to each question: `yes` to both
only if step 5's summary says `Result: PASSED` with 0 password hits (or, after a run that stopped before the specs, only
if the appendix's checks passed in full); otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, the pages 5 of 5, the two
answers, "Family numbers after the smoke test: the family lines as before the deploy" (the suite deletes everything it
made), the images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify F8c, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify F8c
```

You should see `verify F8c at <M's 7 characters> …: OK`: both images "the recorded image", the pages 5 of 5, Flyway V12,
the D-25 line "on", `F8c.expected`'s 6 lines, and the numbers exactly those of step 4's `Numbers:` line: the suite leaves
no row of `e2e-a` or `e2e-b`, manual rates and the zone included. A real user signing up or writing meanwhile explains
a difference in their own lines only; judge it before going on.

**8. Acceptance: `rollback.sh bfb8cc6` goes to its question**, changing nothing. Each block alone, in this order.

The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:bfb8cc68f8ae405f1b344eefd72c9f14a1e410ed finance-tracker-web:bfb8cc68f8ae405f1b344eefd72c9f14a1e410ed; cat /var/lib/finance-deploy/last-good; }
```

You should see `bfb8cc68f8ae405f1b344eefd72c9f14a1e410ed`; the api's and the web's previous images twice each
(`sha256:62511293a8f3…` and `sha256:6315d9c555f8…`, or other IDs of the same content, as the containerd store gives);
and `last-good` with `commit=` M and `finish=passed …`.

`rollback.sh bfb8cc6`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh bfb8cc6
```

You should see step 1 the image store and platform; step 2 `Target: bfb8cc6 docs: F8b-fix …, the commit HEAD's deploy
replaced (…-<M's 7 characters>); its status, its newest line in the history: good`; step 3 the api and web images
accepted (by ID or by content); step 4 `Flyway's latest row: 12 user time zone true; the target's highest migration:
V11` and **no further line**: neither the V7 check nor the V11 check applies to a target whose highest migration is
V11, and V12 has no check of its own (the target's code ignores the column); then the question, and after `no`:
`REFUSED at "5. Confirmation": not confirmed` and "Nothing changed." Then the block "The rollback state, before"
again: the same lines.

**9. CI on Ubuntu 26.04 (D-44)**, last, only now: CLAUDE.md allows it only on a commit that is deployed and finished,
which M now is, and "Run workflow" runs on the branch's head, which is M as long as nothing else is pushed to `main`.
On GitHub, Actions → "CI on Ubuntu 26.04" → "Run workflow" on `main`; check that the run names M. Expected: every job
green, Backend included: that run keeps the file system's class order, which on this runner failed on `bfb8cc6`
(run #4, F8c-0's finding), so a green Backend confirms F8c-0's fix on that runner. If `main` has moved past M by then,
run it under D-60: a temporary branch at exactly M, deleted afterwards. Send its result to the PM.

**10. Last, only for a failed deploy where the site is down: the rollback**, alone in its block; type `ROLLBACK bfb8cc6`
at its question. It goes to `bfb8cc6`, the V11 code on the V12 schema, which runs unchanged (it ignores `time_zone`); the
database stays at V12, additive. `rollback.sh` has no refusal for it: its target's highest migration is V11, so its V11
condition (a record in another currency than its budget's) doesn't apply, and such records, which `bfb8cc6`'s code reads
correctly, may exist (D-105).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh bfb8cc6
```

## F8's deploy checklist with the suite

**Commit to deploy (M):** `feature/family-budget`'s head after F8b-fix (D-96), the last commit F8b-fix's report names
in full, not F8b's last commit; `main` fast-forwards to it in step 1 (D-57), so M is `origin/main` and a fast-forward
of the running `8d75f83`. M holds this checklist, so the checklist can't name M's hash itself: the report does, and every block below that takes it says
`<M>`; type M's full hash (40 characters) there before pasting the block. Pasted as it is, bash reads `<M>` as a
redirection from a file `M` that doesn't exist, and runs nothing. **Stage:** `F8` (`deploy/checks/F8.sql` and `F8.expected`): F8a and
F8b together, once (D-77). **The switch:** on (`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z) before,
during and after this deploy. **The suite:** run from a clean checkout of M itself (QA-1 and QA-1b are in M), with
`E2E_FAMILY=on`; it replaces the browser checks and the smoke test (D-51, D-56). This checklist is for this deploy only;
don't run it again for another.

Rules for every block (CLAUDE.md, "Deploy checklists"): paste one block at a time, and the next only once the shell
prompt (`root@auth-1:…#` on the server, yours on the laptop) has returned. A server block starts with
`cd /opt/finance-tracker &&`, or is wrapped in `cd /opt/finance-tracker && {` … `}`, so that pasted on the laptop it
does nothing. A command that asks a question (`deploy.sh run`, `finish`, `rollback.sh`, and on the laptop
`npm run e2e:prod`) is alone in its block; type its answer on the keyboard, after the question, never paste it.

What runs and why:

- `run` is the clone's script, `8d75f83`'s (OPS-2b's `deploy.sh`, which F8 doesn't change; bash reads it before the
  merge). Its step 1.3 requires M to be `origin/main` after `git fetch` and a fast-forward of `HEAD` (`8d75f83`): M
  descends from it through QA-1, QA-1b (`6fdc989`), F8a, F8b and F8b-fix. 1.3 lists every commit from `8d75f83` to M
  (QA-1's, F8a's eight, F8b's and F8b-fix's), "Migrations added: V11__multi_currency_family_records.sql", and under
  `deploy/`: `RUNBOOK.md`, `checks/F8.expected`, `checks/F8.sql`, `rollback.sh`, `tests/mutate.sh`, `tests/run.sh` and
  `tests/stubs/docker`. `finance.caddy`, the postgres service and `pg-backup/finance.conf` don't change.
- Both images are rebuilt with new content: the backend (F8a, F8b) and the frontend (F8b) change. Compose recreates
  `api` and `web`; signed-in browser sessions end. The api migrates the database to V11 at its start (Flyway: "Successfully
  applied 1 migration to schema "app", now at version v11"), additive (ADR 0004, "Why V11 is additive"): a column
  filled from each record's budget, a trigger function replaced, V7's freeze dropped; production holds no family record
  now, so nothing is filled.
- 3.2 keeps the running images (`8d75f83`'s api `sha256:fc9004a8611f…`, web `sha256:bba7ff04771a…`) as
  `:8d75f839eb980666c674f7b000de7ec0ec0b2959` and `:previous`, and `/root/finance-tracker.previous` then names `8d75f83`;
  it removes the tags of the oldest of the revisions it keeps, as "Deploying with deploy.sh" says.
- 4.4 compares `F8.sql`'s output with `F8.expected`: Flyway's latest row V11, `family_record.currency` not null, V11's
  function and trigger, V8's and V7's functions gone, 0 records in another currency than their budget's (ADR 0004's
  rollback condition), 0 unbalanced entries, 0 ECB rouble rates after 2022-03-01. The numbers (`numbers.sql`) are
  unchanged by V11, which adds no table.
- After the merge the clone holds F8a's `rollback.sh`: below V11 from a database at V11 it counts the records in another
  currency than their budget's, refuses while that isn't 0, and goes on otherwise. So `8d75f83` (the V10 code on the V11
  schema) is a safe rollback target while the count is 0, which the suite's cleanup keeps (step 7 checks it), and
  becomes one that needs a restore once members record in other currencies (ADR 0004, "The rollback condition").
- `finish` has no time limit after `run`'s summary: the suite may take its time; run nothing else of `deploy.sh` or
  `rollback.sh` between `run` and `finish` but what this checklist names.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted
F8b-fix and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git fetch origin && git checkout feature/family-budget && git status --short && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git log -1 --format='%H %P %s'
```

You should see no line from `git status --short`, a fast-forward of `main` from `6fdc989`, the push of both branches,
and M in full with its parent and F8b-fix's last subject: exactly the commit F8b-fix's report names. If the merge says `Not
possible to fast-forward`, or the hash is another, stop and tell the PM. CI starts with the push, on M; don't start
"CI on Ubuntu 26.04" now (step 9 says when, D-44).

CI on M, read only, from GitHub's public API, once the five jobs have had time to finish (about ten minutes); type M:

```bash
# On the laptop
M=<M>; curl -fsS -H 'Accept: application/vnd.github+json' "https://api.github.com/repos/sergeyzoloto/finance-tracker/commits/$M/check-runs?per_page=100" | python3 -c 'import json, sys; d = json.load(sys.stdin); print(d["total_count"]); [print(r["name"], r["status"], r["conclusion"]) for r in d["check_runs"]]'
```

You should see `10`, then `Backend`, `Deploy scripts`, `Dependency updates`, `Frontend` and `Web image` twice each,
each `completed success` (D-95: pushing `main` and `feature/family-budget` at one commit starts CI twice); `5`, each name
once, if only one run happened. Anything else: stop; `run`'s gate (1.5) would refuse anyway.

**2. On the server: the pre-flight, read only.** Send its whole output to the PM before going on.

```bash
# On the server (read only)
cd /opt/finance-tracker && {
docker version -f 'Docker server {{.Server.Version}}, {{.Server.Os}}/{{.Server.Arch}}'; docker compose version
docker info -f 'Image store: {{json .DriverStatus}}'
git log -1 --format='Clone: %H %s'; git status --short; echo "previous file: $(cat /root/finance-tracker.previous)"
cat /var/lib/finance-deploy/last-good
cat /var/lib/finance-deploy/contents
tail -n 6 /var/lib/finance-deploy/history
ls -1 /var/lib/finance-deploy/runs | tail -n 5
docker inspect -f '{{.Name}} image {{.Image}} content {{with .ImageManifestDescriptor}}{{.Digest}}{{end}} started {{.State.StartedAt}}' finance-tracker-api finance-tracker-web
docker image ls -a --no-trunc --format '{{.ID}} {{.Repository}}:{{.Tag}}' | grep finance-tracker-
for i in finance-tracker-api:previous finance-tracker-api:latest finance-tracker-api:b6870f2b6272aebe0b5989a2128f2a28bf63af44 finance-tracker-api:45100032b97bc2809ab7b8ec9538735ebbd8426a finance-tracker-api:f0425c09b2d4492d9e836dc77bc384319e2003c1 finance-tracker-web:previous finance-tracker-web:latest finance-tracker-web:b6870f2b6272aebe0b5989a2128f2a28bf63af44 finance-tracker-web:45100032b97bc2809ab7b8ec9538735ebbd8426a finance-tracker-web:f0425c09b2d4492d9e836dc77bc384319e2003c1; do echo "$i content: $(docker image inspect --platform linux/amd64 -f '{{.Id}}' "$i" 2>&1)"; done
docker logs --since "$(docker inspect -f '{{.State.StartedAt}}' finance-tracker-api)" finance-tracker-api 2>&1 | grep -E 'Schema "app" is up to date|Family ledgers \(D-25\)|Started FinanceTrackerApplication'
grep -c '^FAMILY_LEDGERS_ENABLED=true$' deploy/app/.env; stat -c '%a %U %n' deploy/app/.env deploy/app/.env.2*
}
```

You should see, as "Production now" left it after OPS-2b (2026-10-05):

- Docker server 29.8.2, linux/amd64 (or a later patch the PM knows of); Compose; `Image store:
  [["driver-type","io.containerd.snapshotter.v1"]]`.
- `Clone: 8d75f839eb980666c674f7b000de7ec0ec0b2959 Merge pull request #13 from sergeyzoloto/feature/family-budget`, or a
  later commit of `main` if only documentation was pulled since; `git status --short` listing only the three
  `?? deploy/app/.env.2…` copies; `previous file: b6870f2b6272aebe0b5989a2128f2a28bf63af44`.
- `last-good`: `commit=8d75f839eb980666c674f7b000de7ec0ec0b2959`, `api_image=sha256:fc9004a8611f…`,
  `web_image=sha256:bba7ff04771a…`, `api_content=sha256:f4add3bcaa8f…`, `web_content=sha256:2a604232772e…`,
  `source=deploy`, `finish=passed 2026-10-05T18:19:27Z`.
- The history ending with OPS-2b's `good 8d75f83…` lines; the newest run folder `…-8d75f83`.
- The containers on api `sha256:fc9004a8611f…` (content `sha256:f4add3bcaa8f…`) and web `sha256:bba7ff04771a…`
  (content `sha256:2a604232772e…`).
- `:previous` and `:b6870f2…` of the api `sha256:6d6f35b8…`, of the web `sha256:bba7ff04…`; the tags of `4510003…` and
  `f0425c0…` as OPS-2b's run left them.
- The log lines of the api's start of 2026-10-05, the D-25 line "on"; `1`; `600 root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify OPS-2b
```

You should see `verify OPS-2b: OK`: both images "the recorded image", `Image store: containerd, platform linux/amd64`,
the pages 5 of 5, Flyway V10, the D-25 line "on", `OPS-2b.expected`'s 6 lines, and the 21 numbers. Keep the numbers:
step 4 prints them again, and step 7 compares with them.

**4. On the server: the deploy**, alone in its block; type M's 7 characters at the confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> F8
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.2: `HEAD: 8d75f83 Merge pull request #13 …`, the running images, `Last good deploy: 8d75f83 … (deploy)`, its status
  `good`, both images "the recorded image", the read-only role's line.
- 1.3: the fetch; the commits from `8d75f83` to M; `Migrations added: V11__multi_currency_family_records.sql`; under
  `deploy/` the seven files listed above.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (…)` (D-95; `5 check runs` if only one run happened). 1.6: the F8 files. 1.7: the 21 numbers of step 3.
- 1.8: a fresh dump, its restore test `PASS`, and the before-dump preserved in the run folder (D-43), with its SHA-256.
- 2: `Deploy <M's 7 characters> (<its subject>), stage F8, over 8d75f83.` and the commits line; type the 7 characters.
- 3.1: `git merge --ff-only <M>`: `Fast-forward` and the files. 3.2: the running images kept as
  `:8d75f839eb980666c674f7b000de7ec0ec0b2959` and `:previous`, and the oldest kept revision's tags removed. 3.3: api and
  web built (the api's build runs Maven: a few minutes). 3.4: both recreated. 3.5: `api: healthy, web: healthy` (the api
  takes up to two minutes: it migrates first). 3.6: `Pages: 5 of 5 as expected`.
- 4.1: `Latest row: 11 multi currency family records true; the highest migration in <M>: V11`, the line `Successfully
  applied 1 migration to schema "app", now at version v11` and `Started: …`, of this deploy's time. 4.2: the D-25 line
  "on" of this deploy's time. 4.3: `The same numbers`. 4.4: the 9 lines of `F8.expected`. 4.5: `finance.conf: not
  installed (unchanged)`. 4.6: an after-dump and `PASS`.
- 5: the summary, with `Numbers: the same before and after (…)` (keep it for step 7), then `Left for you: the browser
  checks and the smoke test of the stage's checklist, then: deploy/deploy.sh finish`: here, the suite of step 5.

A FAILED line: stop, read it, and send it to the PM; it prints the rollback command, which isn't run. The way back is
the last block, and only for a failed deploy.

**5. On the laptop: the end-to-end suite against production** (D-51, D-56), in place of the browser checks and the
smoke test, from a clean checkout of M:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout main && git status --short && git log -1 --format='%H %s'
```

You should see no line from `git status --short`, then M in full. If `git status` lists anything, or the commit is
another, stop.

Then the suite, alone in its block. Read its banner (the target https://app.finance-nl.com, `e2e-a
(e2e-a@finance-nl.com)`, `e2e-b (e2e-b@finance-nl.com)`, `E2E_FAMILY: on`, M and "clean tree"), then type `E2E PROD`
after the question and press Enter.

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

It takes about three minutes. Since F8 the identity check compares `/api/me`'s email with the account's (D-54). Paste
its summary into the chat, from `===== E2E summary =====` to the password search's line. You should see `Commit:` M
`(clean tree)`, `E2E_FAMILY: on`, `pages passed` (2 tests), `sign-in passed`, `smoke passed`, `family F7 passed`,
`family F8 passed`, `cleanup passed`, both accounts `sign-in checked (/api/me: E2E Account A)` (and B) with their data
deleted and signed out, `Result: PASSED` and `Password search over the artifacts: 0 hits`. Family F8 enters a manual
RUB rate for `e2e-a` and checks after Delete all my data that none is left; the cleanup deletes both accounts' data
again.

- A second run is allowed once, after fixing the cause, only if the first stopped before sending anything ("Refused,
  nothing done", "Not confirmed", "No terminal … nothing done", D-58). After a failed sign-in or `ABORTED` there is no
  retry: do the browser checks and the smoke test of [OPS-2b's appendix](#appendix-ops-2bs-browser-checks-and-smoke-test-by-hand)
  by hand, and answer `finish` from them.
- If a spec or the cleanup failed (`Result: FAILED`): don't run `finish` until the PM has read the summary (D-59). If
  the app is broken, `finish` is answered `no` and the PM decides on the rollback; if the suite is wrong, that item is
  checked by hand instead. A failed cleanup names what to delete by hand.
- Nothing of F8 is left to check by hand: every point of its plan is a spec of the suite.

**6. On the server: finish**, only after step 5, alone in its block; type `yes` or `no` to each question: `yes` to both
only if step 5's summary says `Result: PASSED` with 0 password hits (or, after a run that stopped before the specs, only
if the appendix's checks passed in full); otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, the pages 5 of 5, the two
answers, "Family numbers after the smoke test: the family lines as before the deploy" (the suite deletes everything it
made), the images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify F8, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify F8
```

You should see `verify F8 at <M's 7 characters> …: OK`: both images "the recorded image", the pages 5 of 5, Flyway V11,
the D-25 line "on", `F8.expected`'s 9 lines (among them `records in another currency than their budget's 0`: after
the suite, ADR 0004's rollback condition still holds, so `8d75f83` stays a rollback target), and the numbers exactly
those of step 4's `Numbers:` line: the suite leaves no row of `e2e-a` or `e2e-b`, manual rates included. A real user
signing up or writing meanwhile explains a difference in their own lines only, and a real member recording in another
currency than their budget's a count above 0 (then the rollback in the last block needs a restore); judge it before
going on.

**8. Acceptance: `rollback.sh 8d75f83` goes past V11 to its question**, changing nothing. Each block alone, in this
order.

The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:8d75f839eb980666c674f7b000de7ec0ec0b2959 finance-tracker-web:8d75f839eb980666c674f7b000de7ec0ec0b2959; cat /var/lib/finance-deploy/last-good; }
```

You should see `8d75f839eb980666c674f7b000de7ec0ec0b2959`; the api's and the web's previous images twice each
(`sha256:fc9004a8…` and `sha256:bba7ff04…`, or other IDs of the same content, as the containerd store gives); and
`last-good` with `commit=` M and `finish=passed …`.

`rollback.sh 8d75f83`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 8d75f83
```

You should see step 1 the image store and platform; step 2 `Target: 8d75f83 Merge pull request #13 …, the commit HEAD's
deploy replaced (…-<M's 7 characters>); its status, its newest line in the history: good`; step 3 the api and web
images accepted (by ID or by content); step 4 `Flyway's latest row: 11 multi currency family records true; the
target's highest migration: V10` and `No family record in another currency than its family budget's main currency: the
code before V11 reads every record as it is.`, and no REFUSED for V11; then the question, and after `no`: `REFUSED at
"5. Confirmation": not confirmed` and "Nothing changed." Then the block "The rollback state, before" again: the same
lines.

**9. CI on Ubuntu 26.04 (D-44)**, only now: CLAUDE.md allows it only on a commit that is deployed and finished, which
M now is, and "Run workflow" runs on the branch's head, which is M as long as nothing else is pushed to `main`. On
GitHub, Actions → "CI on Ubuntu 26.04" → "Run workflow" on `main`; check that the run names M. Expected: every job
green. If `main` has moved past M by then, run it under D-60: a temporary branch at exactly M, deleted afterwards. Send
its result to the PM.

**10. Last, only for a failed deploy where the site is down: the rollback**, alone in its block; type `ROLLBACK
8d75f83` at its question. It goes to `8d75f83`, the V10 code on the V11 schema, which works while no family record is
in another currency than its budget's (step 7's count); `rollback.sh` refuses otherwise, and then only a restore from
the dump preserved before this deploy goes back.

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 8d75f83
```

## OPS-2b's deploy checklist with the suite

**Commit to deploy:** `8d75f839eb980666c674f7b000de7ec0ec0b2959`, `origin/main`: PR #13's merge commit, "Merge pull
request #13 from sergeyzoloto/feature/family-budget", with the parents `b6870f2` (running now) and `aade401` (OPS-2b's
last commit) and `aade401`'s tree, so it deploys exactly OPS-2b (D-57). **Stage:** `OPS-2b` (`deploy/checks/OPS-2b.sql`
and `OPS-2b.expected`). **The switch:** on (`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z) before, during
and after this deploy. **The suite's commit:** the last commit of `feature/qa-1`, which QA-1b's report names in full;
it isn't in the deployed commit (QA-1 and QA-1b come after it), and changes no file of either image. The suite
replaces OPS-2b's browser checks and smoke test, and this run is also QA-1's first production run, F7's check (D-56).
This checklist is for this deploy only; don't run it again for another.

Rules for every block (CLAUDE.md, "Deploy checklists"): paste one block at a time, and the next only once the shell
prompt (`root@auth-1:…#` on the server, yours on the laptop) has returned. A server block starts with
`cd /opt/finance-tracker &&`, or is wrapped in `cd /opt/finance-tracker && {` … `}`, so that pasted on the laptop it
does nothing. A command that asks a question (`deploy.sh run`, `finish`, `rollback.sh`, and on the laptop
`npm run e2e:prod`) is alone in its block; type its answer on the keyboard, after the question, never paste it.

What runs and why (OPS-2b's analysis, from `b6870f2`'s scripts, updated for the merge commit by QA-1b;
`deploy/tests/run.sh` proves each on a model of production now with the pre-flight's IDs, cases
`b6870f2_scripts_on_production_now`, `b6870f2_run_deploys_ops2b`, `b6870f2_run_deploys_ops2b_same_api` and, for the
merge commit, `b6870f2_run_deploys_a_merge_commit`):

- `run` is `b6870f2`'s (bash reads the script before the merge). Its step 1.3 requires the commit to be `origin/main`
  after `git fetch`, exactly, and a fast-forward of the clone's `HEAD`: `8d75f83` is both, since its first parent is
  `b6870f2`. Its gate (1.5) reads the check runs of that hash: CI ran on `8d75f83` once, for the push to `main`
  (2026-10-05T10:21Z), with 5 check runs, every one completed with success (read from GitHub's public API on
  2026-10-05). The check runs of `aade401` don't count for it.
- 1.3 lists seven commits, `git log --oneline HEAD..8d75f83`: the merge commit and OPS-2b's six, `2d4797b` to
  `aade401`; its commits line reads `2d4797b, aaf8391, 2550102, 133178e, 9e10fae, aade401, 8d75f83 (b6870f2 to
  8d75f83)`. Migrations added: none. Under `deploy/`, the same nine files as OPS-2b's.
- 3.1, `git merge --ff-only 8d75f83`, moves the clone's `main` to the merge commit itself: a fast-forward, no new
  commit on the server, and `HEAD^1` and `HEAD^2` are `b6870f2` and `aade401`. The files are `aade401`'s, so
  everything OPS-2b's analysis says of the images holds: step 1.2 still prints defect 5's line, "Image store: unknown,
  platform unknown", but reads both contents from the containers and finds the running images to be the last good
  deploy's, by ID and by content. Step 3.2 looks for the api's content (`9315f0d9…`) in the recorded ID `bb3bdef3…`
  (gone from the store), then in `finance-tracker-api:b6870f2…` (not there yet), then in `:previous` (`6d6f35b8…`,
  which holds it): it tags `:previous` as `finance-tracker-api:b6870f2b6272aebe0b5989a2128f2a28bf63af44`, and
  `:previous` stays `6d6f35b8…`; web `bba7ff04…` by its own ID; `/root/finance-tracker.previous` then names `b6870f2`.
  It removes the tags of the oldest of the four commits, `8ede02e…`, keeping `b6870f2…`, `4510003…` and `f0425c0…`.
  Nothing fails and nothing is tagged wrong: **no remedy is needed**. If the pre-flight differs from what step 2
  lists, stop and send it to the PM.
- What the run records names the merge commit: the run folder `…-8d75f83`, `last-good`'s `commit=8d75f83…` and the
  history's `good 8d75f83…` line; the previous-commit file and `rollback.sh`'s target are `b6870f2`, the commit the
  run replaced. The merge commit's images take a tag only at the next deploy, as every deployed commit's.
- Its step 1.8 is the first in production that preserves the before-dump (D-43): the copy, mode 600, in the run folder.
- The api is rebuilt with new content: OPS-2b changes the backend's tests and `pom.xml`, which are in the api's build
  context (`COPY pom.xml` and `COPY src`), and the build writes a new jar. Compose recreates api; web, whose context
  `frontend/` doesn't change, keeps running. So api restarts: 4.1 and 4.2 read a new start's lines, the D-25 line "on"
  at the time of this deploy, and signed-in browser sessions end.
- `finish` has no time limit after `run`'s summary, neither `b6870f2`'s nor the merged one, which runs it (the clone
  holds it after the merge): it finishes the latest run that isn't refused, if that run is deployed (or finished
  before) and `HEAD` is still its commit. So the suite may take its time; run nothing else of `deploy.sh` or
  `rollback.sh` between `run` and `finish` but what this checklist names.
- After it, OPS-2b's `finish`, `verify`, `switch` and `rollback.sh` read what `b6870f2`'s `run` wrote. `verify` prints
  "Image store: containerd, platform linux/amd64". `rollback.sh` accepts `:b6870f2…`'s api `6d6f35b8…` by content,
  from `contents`, and its web by ID; it checks the images (step 3) before its question (step 5), so step 8 shows that
  answered `no`.

**1. On the laptop: `main` to `origin/main`, nothing to push.** The merge commit is on GitHub already (D-57: PR
#13's merge commit stays; no force-push, no revert).

```bash
# On the laptop
cd ~/dev/finance-tracker && git fetch origin && git checkout main && git merge --ff-only origin/main && git status -sb | head -n 1 && git log -1 --format='%H %P %s'
```

You should see a fast-forward of `main` from `b6870f2` (or "Already up to date"), `## main...origin/main` with
nothing ahead or behind, and `8d75f839eb980666c674f7b000de7ec0ec0b2959
b6870f2b6272aebe0b5989a2128f2a28bf63af44 aade401bf83ad1fe41a187efe539516a37fc4e05 Merge pull request #13 from
sergeyzoloto/feature/family-budget`. If the merge says `Not possible to fast-forward`, stop. Don't push anything now:
`run` refuses any commit that isn't `origin/main`, so `main` moves on only in step 10, after the deploy.

CI on the merge commit, read only, from GitHub's public API:

```bash
# On the laptop
curl -fsS -H 'Accept: application/vnd.github+json' 'https://api.github.com/repos/sergeyzoloto/finance-tracker/commits/8d75f839eb980666c674f7b000de7ec0ec0b2959/check-runs?per_page=100' | python3 -c 'import json, sys; d = json.load(sys.stdin); print(d["total_count"]); [print(r["name"], r["status"], r["conclusion"]) for r in d["check_runs"]]'
```

You should see `5`, then `Backend`, `Deploy scripts`, `Dependency updates`, `Frontend` and `Web image`, each
`completed success`. Don't start "CI on Ubuntu 26.04" now (step 9 says when).

**2. On the server: the pre-flight, read only.** Send its whole output to the PM before going on.

```bash
# On the server (read only)
cd /opt/finance-tracker && {
docker version -f 'Docker server {{.Server.Version}}, {{.Server.Os}}/{{.Server.Arch}}'; docker compose version
docker info -f 'Image store: {{json .DriverStatus}}'
git log -1 --format='Clone: %H %s'; git status --short; echo "previous file: $(cat /root/finance-tracker.previous)"
cat /var/lib/finance-deploy/last-good
cat /var/lib/finance-deploy/contents
tail -n 6 /var/lib/finance-deploy/history
ls -1 /var/lib/finance-deploy/runs | tail -n 5
docker inspect -f '{{.Name}} image {{.Image}} content {{with .ImageManifestDescriptor}}{{.Digest}}{{end}} started {{.State.StartedAt}}' finance-tracker-api finance-tracker-web
docker image ls -a --no-trunc --format '{{.ID}} {{.Repository}}:{{.Tag}}' | grep finance-tracker-
for i in finance-tracker-api:previous finance-tracker-api:latest finance-tracker-api:45100032b97bc2809ab7b8ec9538735ebbd8426a finance-tracker-api:f0425c09b2d4492d9e836dc77bc384319e2003c1 finance-tracker-api:8ede02e97d745e2cd06b8b07e7a48ffb2852d65c finance-tracker-web:previous finance-tracker-web:latest finance-tracker-web:45100032b97bc2809ab7b8ec9538735ebbd8426a finance-tracker-web:f0425c09b2d4492d9e836dc77bc384319e2003c1 finance-tracker-web:8ede02e97d745e2cd06b8b07e7a48ffb2852d65c sha256:bb3bdef3d2a94a71dc4f76c3970ab0981a58baed9d688edc65280f48584ec6b4; do echo "$i content: $(docker image inspect --platform linux/amd64 -f '{{.Id}}' "$i" 2>&1)"; done
docker logs --since "$(docker inspect -f '{{.State.StartedAt}}' finance-tracker-api)" finance-tracker-api 2>&1 | grep -E 'Schema "app" is up to date|Family ledgers \(D-25\)|Started FinanceTrackerApplication'
grep -c '^FAMILY_LEDGERS_ENABLED=true$' deploy/app/.env; stat -c '%a %U %n' deploy/app/.env deploy/app/.env.2*
}
```

You should see, as on 2026-10-04 after OPS-2's deploy:

- Docker server 29.8.2, linux/amd64; Compose v5.5.1; `Image store: [["driver-type","io.containerd.snapshotter.v1"]]`.
- `Clone: b6870f2b6272aebe0b5989a2128f2a28bf63af44 docs: OPS-2's deploy analysis and checklist`; `git status
  --short` listing only `?? deploy/app/.env.20261002T212046Z`, `.env.20261002T213540Z` and `.env.20261003T092523Z`;
  `previous file: 45100032b97bc2809ab7b8ec9538735ebbd8426a`.
- `last-good`: `commit=b6870f2b6272aebe0b5989a2128f2a28bf63af44`, `time=2026-10-04T19:14:27Z` (or close), `api_image=
  sha256:bb3bdef3d2a9…`, `web_image=sha256:bba7ff04771a…`, `api_content=sha256:9315f0d932d0…`, `web_content=
  sha256:2a6042327728…`, `source=deploy`, `finish=passed 2026-10-04T19:14:2…Z`.
- `contents` holding the lines `sha256:bb3bdef3… sha256:9315f0d9…` and `sha256:bba7ff04… sha256:2a604232…` (the
  rollback in step 8 reads the first).
- The history ending with `good b6870f2…` lines; the run folders ending with `2026-10-04T191023Z-b6870f2`,
  `…191458Z-b6870f2`, `…191629Z-switch-off`, `…191644Z-switch-off`.
- `/finance-tracker-api image sha256:bb3bdef3… content sha256:9315f0d9… started 2026-10-03T09:25:24…`;
  `/finance-tracker-web image sha256:bba7ff04… content sha256:2a604232… started 2026-10-03T09:03:08…`.
- The image list: api `6d6f35b8…` as `:previous`, `:45100032…` and `:f0425c09…`, `5bd35f99…` as `:8ede02e9…`,
  `41e46a73…` as `:latest`; web `bba7ff04…` as `:previous` and `:45100032…`, `a01f9202…` as `:f0425c09…`,
  `ddf2a902…` as `:8ede02e9…`, `827620f3…` as `:latest`; no line for `bb3bdef3…`.
- The contents: api `:previous`, `:latest`, `:45100032…` and `:f0425c09…` `sha256:9315f0d9…`; web `:previous`,
  `:latest` and `:45100032…` `sha256:2a604232…`; the `8ede02e…` tags and web `:f0425c09…` other contents; and for
  `sha256:bb3bdef3…` "No such image".
- The three log lines of 2026-10-03T09:25:3xZ (the api hasn't restarted since), the D-25 line "on".
- `1`; `600 root` for `.env` and its three copies.

**3. On the server: verify, read only**, with `b6870f2`'s script as it runs now.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify OPS-2
```

You should see `The checks run as finance_checks: …`, both healthy, "Image store: unknown, platform unknown" (defect 5,
for the last time), `api: the recorded image, image sha256:bb3bdef3… (content sha256:9315f0d9…)` and the same for web,
the pages 5 of 5, Flyway V10, the D-25 line "on", OPS-2's 5 lines, the 21 numbers, and `verify OPS-2: OK`. Keep the
numbers: step 4 prints them again.

There is no remedy block: none is needed (above).

**4. On the server: the deploy**, alone in its block; type `8d75f83` at the confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run 8d75f839eb980666c674f7b000de7ec0ec0b2959 OPS-2b
```

It prints (`b6870f2`'s steps; [Deploying with deploy.sh](../../deploy/RUNBOOK.md#deploying-with-deploysh) lists them):

- 1.2: `HEAD: b6870f2 docs: OPS-2's deploy analysis and checklist`; `Running images: api sha256:bb3bdef3…, web
  sha256:bba7ff04…`; `Image store: unknown, platform unknown; content: api sha256:9315f0d9…, web sha256:2a604232…`;
  `Last good deploy: b6870f2 … at 2026-10-04T19:14:27Z (deploy)`; `Its status, its newest line in the history: good`;
  `api: the recorded image, …` and `web: the recorded image, …`; `The running images are the last good deploy's
  content`; the read-only role's line.
- 1.3: the fetch (`b6870f2..8d75f83  main -> origin/main`, and the other branches); the seven commits, from
  `8d75f83 Merge pull request #13 from sergeyzoloto/feature/family-budget` down to `2d4797b docs: OPS-2's deploy
  facts`; "Migrations added: none"; under `deploy/`: `RUNBOOK.md`, `checks/OPS-2b.expected`, `checks/OPS-2b.sql`,
  `common.sh`, `deploy.sh`, `rollback.sh`, `tests/mutate.sh`, `tests/run.sh` and `tests/stubs/docker`.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: the 5 check runs, then `CI: 5 check runs,
  every one completed with success (Backend, Dependency updates, Deploy scripts, Frontend, Web image)`. 1.6: the
  OPS-2b files. 1.7: the 21 numbers of step 3.
- 1.8: `Dump finance-….dump, … bytes, written at …, SHA-256 …`, the restore test's table, `PASS`, then (D-43, the first
  time in production) `The before-dump preserved as /var/lib/finance-deploy/runs/<UTC time>-8d75f83/finance-….dump
  (mode 600, … bytes, SHA-256 …)`: the same SHA-256 as the dump's line.
- 2: `Deploy 8d75f83 (Merge pull request #13 from sergeyzoloto/feature/family-budget), stage OPS-2b, over b6870f2.`
  and `Commits: 2d4797b, aaf8391, 2550102, 133178e, 9e10fae, aade401, 8d75f83 (b6870f2 to 8d75f83)`.
- 3.1: `git merge --ff-only 8d75f83`: `Fast-forward` and the files.
- 3.2: `The running images, the last good deploy's content, kept as :b6870f2b6272aebe0b5989a2128f2a28bf63af44 and
  :previous; /root/finance-tracker.previous names it`, then `Removed finance-tracker-api:8ede02e97d745e2cd06b8b07e7a48ffb2852d65c,
  older than the last three revisions` and the same for web. No WARNING.
- 3.3: api built (its build stage runs Maven again: a few minutes), web built from cache. 3.4: `finance-tracker-api`
  recreated and started; `finance-tracker-web` "Running". 3.5: `api: healthy, web: healthy` (the api takes up to two
  minutes), the prune. 3.6: `Pages: 5 of 5 as expected through https://app.finance-nl.com`.
- 4.1: `Latest row: 10 claimed seats and family deletion true; the highest migration in 8d75f83: V10`, the line
  `Schema "app" is up to date. No migration necessary.` and `Started: …`, both of this deploy's time. 4.2: `Logged:
  "Family ledgers (D-25): on" at <this deploy's time>` (not 2026-10-03), `as production sets it
  (FAMILY_LEDGERS_ENABLED=true, so on)`.
- 4.3: `The same numbers` (a user's sign-in during the deploy shows up here; judge before rolling back). 4.4: the 6
  lines of `OPS-2b.expected`. 4.5: `finance.conf: not installed (unchanged)`.
- 4.6: perhaps `Waiting for the next minute: …`, then a dump, `PASS`, and `The dumps: before …, after …; the
  preserved copy as recorded (SHA-256 …)`.
- 5: the summary: `New commit: 8d75f83 (Merge pull request #13 from sergeyzoloto/feature/family-budget)`, `Previous
  commit: b6870f2 (docs: OPS-2's deploy analysis and checklist), the last good deploy`, the commits line of step 2,
  `Numbers: the same before and after (…)` (keep this line for step 7), the "Before:" line ending with `preserved as
  /var/lib/finance-deploy/runs/…/finance-….dump (mode 600, …)`, the "Images:" line naming the new api and
  `bba7ff04…` with their contents, "before the build, the last good deploy's … kept as :b6870f2" (`b6870f2`'s summary
  names the tag by 7 characters; OPS-2b's by the full hash). Then `Left for you: the browser checks and the smoke
  test of the stage's checklist, then: deploy/deploy.sh finish`: here, the suite of step 5.

**5. On the laptop: the end-to-end suite against production** (D-56), in place of the browser checks and the smoke
test. First a clean checkout of `feature/qa-1`'s last commit, which holds QA-1b's fix of the confirmation:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/qa-1 && git status --short && git log -1 --format='%H %s'
```

You should see no line from `git status --short`, then the last commit of `feature/qa-1`, in full, exactly as QA-1b's
report names it. If `git status` lists anything, or the commit is another, stop.

Then the suite, alone in its block. Read its banner (the target https://app.finance-nl.com, `e2e-a
(e2e-a@finance-nl.com)`, `e2e-b (e2e-b@finance-nl.com)`, `E2E_FAMILY: on`, the commit above and "clean tree"), then
type `E2E PROD` after the question and press Enter.

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

Lines already waiting at the terminal when it asks are discarded, and it says how many: only what you type after the
question counts (QA-1b). It takes about two minutes. Paste its summary into the chat, from `===== E2E summary =====`
to the password search's line. You should see:

- `Commit:` the commit above, `(clean tree)`; `E2E_FAMILY: on`;
- `pages passed` (2 tests), `sign-in passed`, `smoke passed`, `family F7 passed`, `cleanup passed`;
- `e2e-a: sign-in checked (/api/me: E2E Account A); cleanup deleted …, signed out`, and the same for `e2e-b`
  (`E2E Account B`);
- `Result: PASSED` and `Password search over the artifacts: 0 hits`.

If it stops before the specs that need a sign-in ran (a refusal before the question, `Refused, nothing done: …`; a
stop at it, `Not confirmed` or `No terminal …: stopped, nothing done`; a failed sign-in; or `ABORTED: …`, with smoke
and family F7 `not run`), send the output to the PM, then do the
[appendix's](#appendix-ops-2bs-browser-checks-and-smoke-test-by-hand) browser checks and smoke test by hand, all of
them, and answer `finish` (step 6) from them. A failed sign-in is not tried again (Keycloak counts failed logins).

If a spec failed (`failed` in the summary, `Result: FAILED`) or a cleanup didn't delete: step 6 answered `no` to both
questions, then nothing more until the PM has read the summary. A failed cleanup names what to delete by hand.

**6. On the server: finish**, only after step 5, alone in its block; type `yes` or `no` to each question. `yes` to
both only if the summary of step 5 says `Result: PASSED` with `Password search over the artifacts: 0 hits` (or, after
a run that stopped before smoke and family F7, only if the appendix's checks and smoke test passed in full); otherwise `no` to
both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-8d75f83`, the pages 5 of 5, the two answers,
"Family numbers after the smoke test: the family lines as before the deploy" (the suite deletes everything it made),
`Images: api … (content …), web sha256:bba7ff04… (content sha256:2a604232…)` and "Done". After answers of `no`:
`NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify, read only**, now with OPS-2b's script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify OPS-2b
```

You should see `verify OPS-2b at 8d75f83 Merge pull request #13 from sergeyzoloto/feature/family-budget`, `Image
store: containerd, platform linux/amd64` (defect 5 fixed), `api: the recorded image, image … (content …)` with the
new api, `web: the recorded image, image sha256:bba7ff04… (content sha256:2a604232…)`, the pages 5 of 5, Flyway V10,
the D-25 line "on" of this deploy's time, `OPS-2b.expected`'s 6 lines, `verify OPS-2b: OK`, and the numbers exactly
those of step 4's `Numbers:` line: the suite leaves no row of `e2e-a` or `e2e-b` (its cleanup deletes both through
the API last, and nothing provisions them again), so `users`, `settings`, `personal_ledgers`, `personal_members`,
`accounts`, `categories`, `counterparties`, `entries` and `import_batches` are as before, and every `family_*` as
before. A real user signing up or writing meanwhile explains a difference in their own lines only; judge it before
going on.

**8. Acceptance: `rollback.sh` accepts `b6870f2`'s images by content**, changing nothing. `rollback.sh` checks the
images (its step 3) before its question (step 5), so answering `no` shows them. Each block alone, in this order.

The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:b6870f2b6272aebe0b5989a2128f2a28bf63af44 finance-tracker-web:b6870f2b6272aebe0b5989a2128f2a28bf63af44; cat /var/lib/finance-deploy/last-good; }
```

You should see `b6870f2b6272aebe0b5989a2128f2a28bf63af44`; `sha256:6d6f35b8…`, `sha256:bba7ff04…`, `sha256:6d6f35b8…`,
`sha256:bba7ff04…`; and `last-good` with `commit=8d75f839eb980666c674f7b000de7ec0ec0b2959`, the new api and
`finish=passed …`.

`rollback.sh b6870f2`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh b6870f2
```

You should see step 1 `Image store: containerd, platform linux/amd64`; step 2 `Target: b6870f2 docs: OPS-2's deploy
analysis and checklist, the commit HEAD's deploy replaced (…-8d75f83); its status, its newest line in the history:
good`; step 3 `INFO finance-tracker-api:b6870f2b6272aebe0b5989a2128f2a28bf63af44 is sha256:6d6f35b8…, another ID with
the recorded content sha256:9315f0d9… (recorded sha256:bb3bdef3…)` and `api sha256:6d6f35b8…, web sha256:bba7ff04…`;
step 4 Flyway V10; then the question, and after `no`: `REFUSED at "5. Confirmation": not confirmed` and "Nothing
changed." Then the block "The rollback state, before" again: the same lines.

**9. CI on Ubuntu 26.04 (D-44)**, only now, and before step 10: CLAUDE.md's rule allows it only on a commit that is
deployed and finished, which `8d75f83` now is, and "Run workflow" runs on the branch's head, which is `8d75f83` only
until step 10 pushes `main`. On GitHub, Actions → "CI on Ubuntu 26.04" → "Run workflow" on `main`; check that the run
names commit `8d75f83` before going on to step 10 (you needn't wait for it to end). Expected: every job green,
Backend's 407 tests included. Send its result to the PM before 2026-10-19.

**10. On the laptop: `main` and `feature/family-budget` to `feature/qa-1`, and the push** (D-57), only after steps 5
to 8 passed. QA-1 and QA-1b change no file of either image, so nothing is deployed for them; the next stage's deploy
carries them, and its checklist names that commit.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && git merge --ff-only feature/qa-1 && git checkout main && git merge --ff-only feature/qa-1 && git push origin main feature/family-budget && git log -1 --format='%H %s'
```

You should see two fast-forwards, the push, and QA-1b's last commit, the one of step 5. If a merge says `Not possible
to fast-forward`, stop: the branch has commits that `feature/qa-1` doesn't, and the PM decides. CI starts with the
push, on that commit: expected green (the five jobs of `ci.yml`). Don't start "CI on Ubuntu 26.04" for it (D-44).

**11. Last, only for a failed deploy where the site is down: the rollback**, alone in its block; type `ROLLBACK
b6870f2` at its question.

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh b6870f2
```

### Appendix: OPS-2b's browser checks and smoke test by hand

Only if the suite of step 5 stopped before smoke and family F7 ran; then step 6 answers from these. With the suite's results
none of this is done.

**The browser checks.** In a private window, at https://app.finance-nl.com: `/` (sign in: the api restarted, so any
earlier session ended), `/privacy` and `/privacy.html` (the policy, with "Family budgets"), `/favicon.svg` and
`/favicon.ico` (the icon). Signed in: the header has the family budget switcher, and `/api/me` holds
`"familyLedgers":true`.

**The smoke test**, with one of the two test accounts, never the owner's main one; every step, in full, before
`finish`:

1. Sign in; the dashboard and the switcher load.
2. Switcher → "New family budget…": name "OPS-2b smoke", EUR, bring one personal expense category, add the member
   "Sam" without an account, the split rule equal; create it.
3. Activity → add an expense: 10.00 EUR, that category, paid by you from an account, split equally.
4. The expense shows your share 5.00 and Sam's 5.00; Balances says Sam owes you 5.00.
5. Personal → Entries: the family share and payment lines of that expense. Then `/api/reports/integrity` answers `[]`.
6. The family budget → Members → Leave: the confirmation says the budget and its records will be deleted ("Leave and
   delete the family budget"); confirm. The switcher no longer lists it.
7. Settings → "Delete all my data", typing `DELETE`: the empty dashboard.
