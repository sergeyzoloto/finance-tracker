# Runbook archive: deploy checklists, UX-17 to HIST-1 (2026-11-14 to 2026-11-18)

Moved verbatim from [deploy/RUNBOOK.md](../../deploy/RUNBOOK.md) (D-1447, D-1448); only link targets differ. Deployed stages' records: never run them again.

## HIST-1's deploy checklist with the suite

**What this is, in one paragraph.** One stage, HIST-1 (record versions and the activity log, ADR 0006, D-989 to D-1061), two commits: `f8349ac7a4858d1e57f938738a5b7593a7e24276` (documents only: the records of OPS-6b, PERF-1 and WEB-1, ADR 0006 accepted) and `<M>`, the stage (**one migration, V19**; both images new; nothing visible but the privacy policy's new section). The migration is additive and written so that the previous image runs on it and writes normally (D-1040): the checklist ends with a drill that shows `rollback.sh` going to `d44df66` is not refused, and the proof that the previous image works on V19 was made on the laptop (the report). The api, when it starts on V19, runs the baseline job in the background (D-1020) and everyone signs in again (the api is recreated).

**Commits and state.** Production runs `d44df6674d527e05fa356b830912aec6491e7439` (WEB-1, `last-good`), Flyway V18, the family switch **on**, the database `postgres:17.12`, the apex site file installed. Stage name for `deploy.sh run`: `HIST-1` (`deploy/checks/HIST-1.sql` and `.expected`: WEB-1's 18 lines and V19's, tried on a database that Flyway migrated to V19; `numbers.sql` gets three keys, `record_versions`, `activity_events` and `history_pending`, which count from the next deploy; the deploy's own numbers are the 24 it knows). Type the full 40 characters where a block says `<M>` (D-226).

**The time (D-125).** Not between 03:30Z and 04:30Z, not across the dumps at about 02:30Z, not while Hetzner's backup runs (about 10:49Z: keep 10:30Z to 11:30Z free); a scheduled shutdown less than 2 hours away stops `run` (D-131). Only the rollback is the exception. Allow the baseline about a minute after `run` returns before step A3.

**The order (D-965).** Every commit that is deployed has its own CI run: step 1a pushes the first commit alone and waits for its CI, step 1b pushes M and waits for its CI. DNS and the apex are not touched.

Rules for every block: as WEB-1's (CLAUDE.md, "Deploy checklists" and "Production safety"): one block at a time and the next only once the prompt has returned; server blocks start with `cd /opt/finance-tracker &&` or are wrapped in `cd /opt/finance-tracker && {` … `}`; laptop blocks start with `cd ~/dev/finance-tracker &&` (or `~/dev/finance-tracker/e2e`) or are wrapped likewise; a command that asks a question stands alone in its block and its answer is typed, never pasted. If the suite runs after a DNS change, check the laptop's resolver first (`resolvectl dns wlp4s0`): none is changed here.

### Step 0. On the laptop, read only: where things stand

```bash
# On the laptop (read only)
cd ~/dev/finance-tracker && {
M=<M>
git fetch origin
git --no-pager log -1 --format='HEAD %H %s'
git --no-pager log -1 --format='origin/main %H %s' origin/main
test "$(git rev-parse HEAD)" = "$M" && echo HEAD-IS-M
git --no-pager log --oneline d44df6674d527e05fa356b830912aec6491e7439..HEAD
git --no-pager diff --name-only d44df6674d527e05fa356b830912aec6491e7439 "$M" -- deploy/
git --no-pager diff --name-only --diff-filter=A d44df6674d527e05fa356b830912aec6491e7439 "$M" -- backend/src/main/resources/db/migration
git --no-pager diff --quiet d44df6674d527e05fa356b830912aec6491e7439 "$M" -- deploy/finance.caddy deploy/finance-apex.caddy deploy/app/docker-compose.yml deploy/app/postgres-init.sh && echo SITE-AND-POSTGRES-UNCHANGED
git merge-base --is-ancestor f8349ac7a4858d1e57f938738a5b7593a7e24276 origin/main && echo FIRST-PUSHED || echo FIRST-NOT-PUSHED
git merge-base --is-ancestor "$M" origin/main && echo M-PUSHED || echo M-NOT-PUSHED
test -z "$(git status --porcelain)" && echo CLEAN
}
```

You should see `HEAD` = M, the commits **as git prints them** from `d44df66` to M (the first commit and M; compare with the report), under `deploy/` `checks/HIST-1.expected`, `checks/HIST-1.sql` and `checks/numbers.sql` (and the tests' files if the report lists them), the one added migration `V19__record_versions_and_activity_events.sql`, `SITE-AND-POSTGRES-UNCHANGED`, `FIRST-NOT-PUSHED` and `M-NOT-PUSHED` before step 1 (the report says the owner pushes after it) and `CLEAN`. Anything else: stop.

### Step 1a. On the laptop: push the first commit alone, then CI on it, read only

```bash
# On the laptop: a fast-forward of main to the first commit
cd ~/dev/finance-tracker && git push origin f8349ac7a4858d1e57f938738a5b7593a7e24276:main
```

Skip it if step 0 printed `FIRST-PUSHED`. When its CI has finished (about fifteen minutes), type the commit:

```bash
# On the laptop (read only)
cd ~/dev/finance-tracker && {
C=f8349ac7a4858d1e57f938738a5b7593a7e24276; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(sys.argv[1][:7], runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$C"
}
```

You should see `CI`, `push`, `main`, `completed success` with its five jobs `completed success`. Only a Frontend job may be re-run once (D-94).

### Step 1b. On the laptop: push M, then CI on M, read only

```bash
# On the laptop: a fast-forward of main to M; refused if origin/main isn't an ancestor of M
cd ~/dev/finance-tracker && git push origin <M>:main
```

Then the same read-only block with `C=<M>` in place of the first commit. You should see the same: `completed success`, five jobs. A failure of `Backend` or `Deploy scripts` is a real fault: stop.

### Pre-flight. On the server, read only (send the whole output to the PM before part A)

```bash
# On the server (read only)
cd /opt/finance-tracker && {
date -u '+Now: %Y-%m-%dT%H:%M:%SZ, %s seconds since the epoch'
echo "Scheduled shutdown: $(cat /run/systemd/shutdown/scheduled 2>&1)"
echo "Reboot required: $(cat /var/run/reboot-required 2>&1)"
docker version -f 'Docker server {{.Server.Version}}, {{.Server.Os}}/{{.Server.Arch}}'
docker info -f 'Image store: {{json .DriverStatus}}'
git log -1 --format='Clone: %H %s'; git status --short
cat /var/lib/finance-deploy/last-good
tail -n 6 /var/lib/finance-deploy/history
ls -1 /var/lib/finance-deploy/runs | tail -n 4
docker inspect -f '{{.Name}} created from {{.Config.Image}} image {{.Image}} started {{.State.StartedAt}} {{.State.Health.Status}}' finance-tracker-postgres
docker inspect -f '{{.Name}} image {{.Image}} content {{with .ImageManifestDescriptor}}{{.Digest}}{{end}} started {{.State.StartedAt}}' finance-tracker-api finance-tracker-web
ls -l /opt/caddy-sites
(cd deploy/app && docker compose exec -T postgres psql -X -At -U finance_checks -d finance -c "SELECT (SELECT max(installed_rank) FROM app.flyway_schema_history) || ' migrations, entries ' || (SELECT count(*) FROM app.journal_entry) || ', family records ' || (SELECT count(*) FROM app.family_record) || ', ledgers ' || (SELECT count(*) FROM app.ledger)" </dev/null)
docker image ls --digests --format '{{.Repository}}:{{.Tag}} {{.Digest}} {{.ID}} {{.Size}}'
df -h /
}
```

You should see: `Now:` outside the forbidden windows; no scheduled shutdown (or one at least 2 hours after part A starts); Docker 29.10.0 containerd; `Clone:` equal to `last-good`'s commit (`d44df66…`), clean; `last-good` with `finish=passed 2026-11-18T12:05:13Z` (the file's own text decides); the postgres container on `postgres:17.12`, healthy; both app containers running; `/opt/caddy-sites` with `finance.caddy` and `finance-apex.caddy`; `18 migrations` and the counts (the `entries` count and the rest are whatever this block prints; no figure is written here because the owner's use moves them from day to day, and step 1.7 of `run` must print the same 24 numbers again; write down `entries` from this output, and send it to the PM if it is lower than the number recorded in the last row of "Deployed revisions"); the disk before. Anything else: stop and send it to the PM.

### Part A: the deploy (`deploy.sh run <M> HIST-1`)

**A1. On the server: the deploy**, alone in its block; type M's 7 characters at the confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> HIST-1
```

It prints: 1.1 the shutdown line; 1.2 `HEAD` and `Last good deploy` equal, status `good`; 1.3 `<M> is origin/main`, the commits **git prints** from there to M (as step 0), `Migrations added: 1` naming V19, the files under `deploy/` (as step 0); 1.4 `deploy/finance.caddy and the postgres service unchanged`; 1.5 CI success; 1.6 the HIST-1 files; 1.7 the 24 numbers (the old file's: `numbers.sql` of the running commit is what counts, D-941); 1.8 a fresh dump, `PASS`. 2: type the 7 characters. 3.2 the running images kept as `:<last-good>` and `:previous`; 3.3 both images built (new content); 3.5 healthy; 3.6 `Pages: 5 of 5`; 3.7 the build cache pruned; 4.1 **`Successfully applied 1 migration to schema "app", now at version v19`**, Flyway V19; 4.2 D-25 "on"; 4.3 the same 24 numbers as before; 4.4 `HIST-1.expected`'s lines (WEB-1's 18 and V19's); 4.6 an after-dump `PASS` (**the restore test has two more checks since D-1063**: `finance.conf` changes, so 4.5 installs it, and the test compares `record_version` and `activity_event` counts, 21 lines instead of 19; the baseline job writes versions for about a minute after the api starts and a sign-in writes an event, so a dump taken then can differ from production in `record_versions` or `activity_events`, which is **not a fault** (HIST-1's own deploy: 20,815 against 11,992). Since D-1073 `run` absorbs it: a first restore-test FAIL prints `Restore test FAILED at the first attempt`, waits `DEPLOY_RESTORE_RETRY_WAIT` seconds (90), takes a fresh dump and tries once more; a PASS there prints `Restore test: PASS at the second attempt`, the run goes on and ends `deployed`, and `finish` works as usual (the first attempt's table stays in the run folder as `restore-test-after-first.txt`). Do **not** run `pg-restore-test` by hand to "fix" it. If the second attempt fails too, the run is `failed` (`FAILED at 4.6`, the rollback command printed, not to be run unless the PM says so): then stop and send the run folder's `restore-test-after-first.txt` and `restore-test-after.txt` to the PM; `finish` refuses a failed run, and if the PM judges the stop harmless the way out is `deploy/deploy.sh adopt` **first** and `deploy/deploy.sh verify HIST-1` **second** (`verify` compares the running images with `last-good`, which names the previous deploy until `adopt` has recorded this one; HIST-1's own deploy went this way); 5 the summary, `Left for you: … finish`. A FAILED line: stop and send it to the PM; the rollback command it prints is the last block here, run only if the PM says so.

**A2. On the server, read only: the baseline job's line**, a minute after `run` returned.

```bash
# On the server (read only)
cd /opt/finance-tracker && docker logs finance-tracker-api 2>&1 | grep -E 'History baseline|Flyway|Started FinanceTracker' | tail -n 6
```

You should see `History baseline: 8 ledgers, about 20800 baseline versions, 0 reconciled, 0 deleted records, and a duration of seconds` (the report gives the rehearsal's numbers; the ledger count and the rows move with use) after the application's start. If the line isn't there yet, wait a minute and run it again; if it says "failed", send it to the PM (the lazy baseline covers the gap, D-1020).

**A3. On the server, read only: what has no version yet, and the history's own invariants.**

```bash
# On the server (read only)
cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -At -U finance_checks -d finance -c "SELECT 'unversioned ' || t || ' ' || n FROM (SELECT 'entries' AS t, count(*) AS n FROM app.journal_entry e WHERE left(e.kind, 7) <> 'FAMILY_' AND NOT EXISTS (SELECT 1 FROM app.record_version v WHERE v.ledger_id = e.ledger_id AND v.record_type = 'ENTRY' AND v.record_id = e.id) UNION ALL SELECT 'accounts', count(*) FROM app.account a WHERE a.family_ledger_id IS NULL AND a.code <> 'UNSPECIFIED_PAYMENTS' AND NOT EXISTS (SELECT 1 FROM app.record_version v WHERE v.ledger_id = a.ledger_id AND v.record_type = 'ACCOUNT' AND v.record_id = a.id) UNION ALL SELECT 'categories', count(*) FROM app.category c WHERE NOT EXISTS (SELECT 1 FROM app.record_version v WHERE v.ledger_id = c.ledger_id AND v.record_type IN ('CATEGORY', 'FAMILY_CATEGORY') AND v.record_id = c.id) UNION ALL SELECT 'counterparties', count(*) FROM app.counterparty p WHERE NOT EXISTS (SELECT 1 FROM app.record_version v WHERE v.ledger_id = p.ledger_id AND v.record_type = 'COUNTERPARTY' AND v.record_id = p.id) UNION ALL SELECT 'family records', count(*) FROM app.family_record r WHERE NOT EXISTS (SELECT 1 FROM app.record_version v WHERE v.ledger_id = r.ledger_id AND v.record_type = 'FAMILY_RECORD' AND v.record_id = r.id)) x UNION ALL SELECT 'versions ' || count(*) || ', events ' || (SELECT count(*) FROM app.activity_event) || ', pending ' || (SELECT count(*) FROM app.history_pending) FROM app.record_version" </dev/null
```

You should see five `unversioned … 0` lines once the baseline has run (the idempotent job writes the rest if it has not: a number above 0 before the job's line appears is not a fault; above 0 after it, send it to the PM) and one line `versions N, events E, pending 0` (N about 20800 plus what was written since; E small).

### Step 9a. The suite

**On the laptop**, from a clean checkout of M:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout <M> && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s'
```

You should see M in full. Then the suite, alone in its block; read its banner (https://app.finance-nl.com, `e2e-a`, `e2e-b`, `E2E_FAMILY: on`, M and "clean tree"), type `E2E PROD` after the question. `E2E_APEX_LIVE=1` keeps the apex spec on (the DNS is live).

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on E2E_APEX_LIVE=1 npm run e2e:prod
```

Paste its summary, from `===== E2E summary =====` to `=======================`: `Commit:` M `(clean tree)`, every spec passed (`new-family` skipped), `cleanup passed`, 0 password hits, `Result: PASSED`. The suite signs in, edits and deletes records and runs "Delete all my data" for both accounts, so it also exercises V19's versions, the backstop and the erasure in production. If any spec fails, or the cleanup does: don't run the suite again and don't run `finish`; send the whole summary to the PM, who decides (D-58, D-59).

### Step 10. On the server: finish, then verify

First, read only, the marks of the backstop after the suite (D-1064: the table is empty outside a transaction):

```bash
# On the server (read only)
cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -At -U finance_checks -d finance -c "SELECT 'pending marks ' || count(*) FROM app.history_pending" </dev/null
```

You should see `pending marks 0`, as after `run` (A3). Anything else: stop and send it to the PM; `verify HIST-1` below prints the same line.

Then, only after step 9a, alone in its block; `yes` to both only if the summary says `Result: PASSED` with 0 password hits.

```bash
# On the server: only after the end-to-end suite of step 9a (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify HIST-1
```

You should see `verify HIST-1 at <M's 7 characters> …: OK`, the images `last-good`'s, the pages 5 of 5, V19, `HIST-1.expected`'s lines and `Compared with the numbers after …: same as the last run` (the suite's accounts leave nothing behind; if `family_*` or the versions differ, the deploy's own use may be the reason: say so).

### Step 11. On the laptop, read only: CI on Ubuntu 26.04

After `finish`, the owner starts "CI on Ubuntu 26.04" on `main` in GitHub's Actions page, then the read-only block of step 1a with `workflows/ci-ubuntu-26.yml/runs?head_sha=` in place of `runs?head_sha=` and `C=<M>`. You should see a run on `main`, `workflow_dispatch`, attempt 1, `completed success` with its jobs.

### The rollback drill (read only in effect: it is refused at its confirmation)

D-1040 says the previous image works on V19; this shows the script lets it. After `finish` and the suite, alone in its block, type `no` at the confirmation:

```bash
# On the server: DRILL ONLY, answer no at the confirmation; nothing changes
cd /opt/finance-tracker && deploy/rollback.sh d44df6674d527e05fa356b830912aec6491e7439
```

You should see it name `d44df66…` as the commit HEAD's deploy replaced, find the images `:<last-good>` and `:previous`, **refuse nothing** (no V7, V11, V13 or V14 condition applies, and V19 has none), and ask for the confirmation; you answer `no` and it stops with nothing changed. If it refuses, send the refusal to the PM.

### The rollback (last, only for a failed deploy)

```bash
# On the server: ONLY FOR A FAILED DEPLOY, at any hour; images only, V19 stays and the previous image ignores it; type last-good's commit (the pre-flight's) where it stands
cd /opt/finance-tracker && deploy/rollback.sh d44df6674d527e05fa356b830912aec6491e7439
```

It goes one step back to the commit the run replaced, with its images (both containers recreated), refuses nothing (V19 is additive and the previous image writes normally on it, D-1040); then `verify WEB-1`. Versions and events stay in the database and the previous image ignores them; a later start of this stage's image reconciles what the previous image wrote (D-1044, D-1055).

## PERF-1 and WEB-1's deploy checklist with the suite

**What this is, in one paragraph.** One deploy of two stages (D-879, D-971): PERF-1 (the Entries summary's query, D-969 to D-978; the api's image) and WEB-1 (the author's link in both footers, the landing page on finance-nl.com, the sign-in hint cookie `ft_session`, D-979 to D-988; the web image, the privacy policy, a new site file `deploy/finance-apex.caddy`). **No migration, no change of the postgres service, no change of `deploy/finance.caddy`** (D-983: the apex is a second site file because `deploy.sh run` refuses a changed `deploy/finance.caddy`). Used only for this deploy.

**Commit.** finance: `<M>`, WEB-1's commit, on `main` on top of PERF-1's `12d51d2` (type the full 40 characters where a block says `<M>`, D-226). **Stage:** `WEB-1` (`deploy/checks/WEB-1.sql` and `.expected`: OPS-6b's 18 lines, no index line; tried on a database migrated by Flyway to V18). **State expected: production runs what `last-good` says (the pre-flight prints it; the checklist starts from that, D-917; it is `d6f6f36…` or OPS-6b's part B's commit `4445627…`), Flyway V18, the family switch on, the postgres container created from the image line that `deploy/app/docker-compose.yml` names at `<M>` (OPS-6b's part B applied: `run`'s guard accepts only the image line the running container already has, D-954; if the pre-flight shows otherwise, stop: OPS-6b's checklist comes first).** After the deploy: the same, both images new, `finance-apex.caddy` installed.

**The time (D-125).** Not between 03:30Z and 04:30Z (the host may reboot by itself), not across the dumps at about 02:30Z, not while Hetzner's backup runs (about 10:49Z: keep 10:30Z to 11:30Z free); a scheduled shutdown less than 2 hours away stops `run` (D-131). Only the rollback is the exception. The api is recreated: everyone signs in again.

**The order.** DNS first (nothing of this deploy depends on it until the site file is installed, but Caddy asks Let's Encrypt for the apex's certificate the moment it is, and fails if the name doesn't point here): step D. Then step 0 and 1 (push, CI), the pre-flight, part A (`run`), part B (the site file), the suite, `finish`.

Rules for every block: as OPS-6b's (CLAUDE.md, "Deploy checklists" and "Production safety"): one block at a time and the next only once the prompt has returned; server blocks start with `cd /opt/finance-tracker &&` or are wrapped in `cd /opt/finance-tracker && {` … `}`; laptop blocks start with `cd ~/dev/finance-tracker &&` (or `~/dev/finance-tracker/e2e`) or are wrapped likewise; a command that asks a question (`deploy.sh run`, `finish`, `e2e:prod`) is alone in its block and its answer is typed; every laptop git command that can page runs as `git --no-pager`; each step closes with its output pasted. **Read-only steps say "read only"; every other step changes something.** Don't start "CI on Ubuntu 26.04" before the end of part B.

**Added after the deploy (HIST-1's first commit):** after a DNS change, before `e2e:prod` check the laptop's own resolver (`resolvectl dns wlp4s0`): the owner's router cached the old records and the first two suite runs failed in `apex` for that alone (11:33Z, 11:39Z); the third ran with the laptop on 1.1.1.1 and 8.8.8.8 and passed. Restore the automatic resolvers afterwards with `nmcli device reapply wlp4s0`.

### Step D. DNS for the apex and www

**D1. On the laptop, read only: what the names resolve to now.**

```bash
# On the laptop (read only)
cd ~/dev/finance-tracker && {
for r in 1.1.1.1 8.8.8.8; do
  echo "== resolver $r"
  for h in app.finance-nl.com finance-nl.com www.finance-nl.com; do
    echo "-- $h: A $(dig +short A "$h" @"$r" | paste -sd' ') | AAAA $(dig +short AAAA "$h" @"$r" | paste -sd' ') | CNAME $(dig +short CNAME "$h" @"$r" | paste -sd' ')"
  done
  echo "-- finance-nl.com: MX $(dig +short MX finance-nl.com @"$r" | paste -sd' ') | TXT $(dig +short TXT finance-nl.com @"$r" | paste -sd' ')"
done
}
```

You should see, for `app.finance-nl.com`, `A 2.28.108.199`, no AAAA, no CNAME. The apex and `www` probably show something else (a parking address of the registrar, or nothing). **Write down the apex's and www's records, MX and TXT included, before changing anything.**

**D2. The owner, in the browser** (Squarespace: Domains → finance-nl.com → DNS → DNS Settings → Custom records): make the apex (`@`) an `A` record `2.28.108.199` and `www` an `A` record `2.28.108.199` (or a CNAME to `finance-nl.com`), replacing any other A, AAAA or CNAME of those two names (a default parking record included) and **leaving every other record, MX, TXT (SPF, DKIM, DMARC) and the `app` and `auth` records, as it is**; no AAAA (the auth server's Caddy network is IPv4-only, so one would send IPv6 visitors nowhere). The mail of `noreply@` and `serge@finance-nl.com` doesn't depend on the apex's A record.

**D3. On the laptop, read only: the check that stops the deploy.** Repeat it until it prints `DNS-OK`, which can take minutes to hours.

```bash
# On the laptop (read only)
cd ~/dev/finance-tracker && {
ok=1
for r in 1.1.1.1 8.8.8.8; do
  want4=$(dig +short A app.finance-nl.com @"$r" | grep -E '^[0-9.]+$' | sort | paste -sd,)
  want6=$(dig +short AAAA app.finance-nl.com @"$r" | grep ':' | sort | paste -sd,)
  for h in finance-nl.com www.finance-nl.com; do
    got4=$(dig +short A "$h" @"$r" | grep -E '^[0-9.]+$' | sort | paste -sd,)
    got6=$(dig +short AAAA "$h" @"$r" | grep ':' | sort | paste -sd,)
    echo "$r $h: A '$got4' AAAA '$got6' (app: A '$want4' AAAA '$want6')"
    if [ -z "$want4" ] || [ "$got4" != "$want4" ] || [ "$got6" != "$want6" ]; then ok=0; fi
  done
done
if [ "$ok" = 1 ]; then echo DNS-OK; else echo DNS-STOP; fi
}
```

You should see four lines per resolver with the same `A '2.28.108.199'` and `AAAA ''` as app's, then `DNS-OK`. `DNS-STOP`: **stop, nothing else of this checklist runs**.

### Step 0. On the laptop, read only: where things stand

```bash
# On the laptop (read only)
cd ~/dev/finance-tracker && {
M=<M>
git fetch origin
git --no-pager log -1 --format='HEAD %H %s'
git --no-pager log -1 --format='origin/main %H %s' origin/main
test "$(git rev-parse HEAD)" = "$M" && echo HEAD-IS-M
git --no-pager log --oneline <last-good commit>..HEAD
git --no-pager diff --name-only <last-good commit> "$M" -- deploy/
git --no-pager diff --name-only --diff-filter=A <last-good commit> "$M" -- backend/src/main/resources/db/migration | wc -l
git --no-pager diff --quiet <last-good commit> "$M" -- deploy/finance.caddy deploy/app/docker-compose.yml deploy/app/postgres-init.sh && echo SITE-AND-POSTGRES-UNCHANGED
git merge-base --is-ancestor "$M" origin/main && echo PUSHED || echo NOT-PUSHED
test -z "$(git status --porcelain)" && echo CLEAN
}
```

Type the commit `last-good` will show (from the pre-flight below; if you haven't run it yet, run it first) where `<last-good commit>` stands. You should see `HEAD` = M, the commits **as git prints them** from production's commit to M (compare with the report; don't count), `HEAD-IS-M`, under `deploy/` `RUNBOOK.md`, `check-site.sh`, `checks/WEB-1.expected`, `checks/WEB-1.sql`, `finance-apex.caddy` (and whatever earlier commits of the range changed), `0` migrations, `SITE-AND-POSTGRES-UNCHANGED`, `NOT-PUSHED` (or `PUSHED` if the owner pushed already), `CLEAN`. A migration, or a changed `finance.caddy` or postgres service: stop.

### Step 1. On the laptop: push M (a fast-forward), then CI on M, read only

```bash
# On the laptop: a fast-forward of main to M; refused if origin/main isn't an ancestor of M
cd ~/dev/finance-tracker && git push origin <M>:main
```

Skip it if step 0 printed `PUSHED`. Then, once the jobs have finished (about fifteen minutes), type M:

```bash
# On the laptop (read only)
cd ~/dev/finance-tracker && {
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(sys.argv[1][:7], runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
}
```

You should see `CI`, `push`, `main`, attempt 1, `completed success` with its five jobs `completed success`. A failure of `Backend` or `Deploy scripts` is a real fault: stop; only a Frontend job may be re-run once (D-94). PERF-1's commit is deployed as part of M, so M's run is the one that counts (D-965).

### Pre-flight. On the server, read only (send the whole output to the PM before part A)

```bash
# On the server (read only)
cd /opt/finance-tracker && {
date -u '+Now: %Y-%m-%dT%H:%M:%SZ, %s seconds since the epoch'
echo "Scheduled shutdown: $(cat /run/systemd/shutdown/scheduled 2>&1)"
echo "Reboot required: $(cat /var/run/reboot-required 2>&1)"
docker version -f 'Docker server {{.Server.Version}}, {{.Server.Os}}/{{.Server.Arch}}'
docker info -f 'Image store: {{json .DriverStatus}}'
git log -1 --format='Clone: %H %s'; git status --short
cat /var/lib/finance-deploy/last-good
tail -n 6 /var/lib/finance-deploy/history
ls -1 /var/lib/finance-deploy/runs | tail -n 4
docker inspect -f '{{.Name}} created from {{.Config.Image}} image {{.Image}} started {{.State.StartedAt}} {{.State.Health.Status}}' finance-tracker-postgres
docker inspect -f '{{.Name}} image {{.Image}} content {{with .ImageManifestDescriptor}}{{.Digest}}{{end}} started {{.State.StartedAt}}' finance-tracker-api finance-tracker-web
grep -n 'image: postgres' deploy/app/docker-compose.yml
ls -l /opt/caddy-sites
(cd deploy/app && docker compose exec -T postgres psql -X -At -U finance_checks -d finance -c "SELECT version()" </dev/null)
docker image ls --digests --format '{{.Repository}}:{{.Tag}} {{.Digest}} {{.ID}} {{.Size}}'
df -h /
docker system df
}
```

You should see: `Now:` outside the forbidden windows; no scheduled shutdown (or one at least 2 hours after part A starts); Docker 29.10.0 containerd; `Clone:` equal to `last-good`'s commit, clean; `last-good` with `finish=passed`; the postgres container `created from postgres:17.12@sha256:0d938e97…` when the compose file's line says the same (the file at the clone, which is `last-good`'s commit: both must name the same image; **if the container is on 17.11 and the file's line says 17.12, or the reverse, stop**: OPS-6b's part B comes first); `/opt/caddy-sites` with `finance.caddy` only (no `finance-apex.caddy`); the disk before. Anything else: stop and send it to the PM.

### Part A: the deploy (`deploy.sh run <M> WEB-1`)

**A1. On the server: the deploy**, alone in its block; type M's 7 characters at the confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> WEB-1
```

It prints: 1.1 the shutdown line; 1.2 `HEAD` and `Last good deploy` equal, status `good`; 1.3 `<M> is origin/main`, the commits **git prints** from there to M, `Migrations added: none`, the files under `deploy/` (as step 0); 1.4 `deploy/finance.caddy and the postgres service unchanged`; 1.5 CI success; 1.6 the WEB-1 files; 1.7 the 24 numbers (your own use may have changed some: say so, D-941); 1.8 a fresh dump, `PASS`. 2: type the 7 characters. 3.2 the running images kept as `:<last-good>` and `:previous`; 3.3 **both images built (the api's and the web's content are new)**; 3.5 healthy; 3.6 `Pages: 5 of 5`; 3.7 the build cache pruned; 4.1 `Schema "app" is up to date. No migration necessary.`, V18; 4.2 D-25 "on"; 4.3 the same numbers; 4.4 `WEB-1.expected`'s 18 lines; 4.6 an after-dump `PASS`; 5 the summary, `Left for you: … finish`. A FAILED line: stop and send it to the PM; the rollback command it prints is the last block here, run only if the PM says so.

### Part B: the apex's site file

Only now (the web image serves the landing page's apex branch, and `run` has finished). The site file is a second one; the app's own stays as it is (D-983).

**B1. On the laptop, read only: the file as the clone will install it.**

```bash
# On the laptop (read only)
cd ~/dev/finance-tracker && git --no-pager show <M>:deploy/finance-apex.caddy | head -n 40
```

You should see the file as the report describes it: the `finance-nl.com` block (`@landing path / /privacy /privacy.html /theme.js /favicon.svg /favicon.ico /assets/*` to `finance-tracker-web:8080`, everything else `redir https://app.finance-nl.com{uri} 308`) and the `www.finance-nl.com` block (`redir https://finance-nl.com{uri} 308`).

**B2. On the server: install it**, one line at a time. `caddy-site` validates the file with the running Caddy's own image and environment before it goes live and keeps what it replaces.

```bash
# On the server
cd /opt/finance-tracker && git log -1 --format='%H' && cp deploy/finance-apex.caddy /root/finance-apex.caddy
caddy-site install /root/finance-apex.caddy
```

The first line must print M's full hash (the clone after `run`). You should see `✅ /opt/caddy-sites/finance-apex.caddy installed and live`. Caddy asks Let's Encrypt for the certificates of `finance-nl.com` and `www.finance-nl.com` now; the first request may take a few seconds. An error from `caddy-site` leaves everything as it was: send it to the PM.

**B3. On the laptop, read only: the apex from outside.** The requests are plain GETs.

```bash
# On the laptop (read only)
cd ~/dev/finance-tracker && {
for u in https://finance-nl.com/ https://finance-nl.com/privacy https://finance-nl.com/favicon.svg 'https://finance-nl.com/entries?page=2' https://finance-nl.com/api/me https://finance-nl.com/oauth2/authorization/keycloak 'https://www.finance-nl.com/entries?x=1' https://www.finance-nl.com/ https://app.finance-nl.com/; do
  echo "$u -> $(curl -s -o /dev/null -w '%{http_code} %{redirect_url} ssl_verify=%{ssl_verify_result}' "$u")"
done
curl -sI https://finance-nl.com/ | grep -iE '^(strict-transport-security|content-security-policy|x-content-type-options|referrer-policy|server|via):' | cut -c1-80
echo | openssl s_client -connect finance-nl.com:443 -servername finance-nl.com 2>/dev/null | openssl x509 -noout -issuer -subject -dates
}
```

You should see `200` with `ssl_verify=0` for the first three and for app's `/`; `308` to `https://app.finance-nl.com/entries?page=2`, `/api/me` and `/oauth2/authorization/keycloak` at app; `308` from `www` to `https://finance-nl.com/entries?x=1` and `https://finance-nl.com/`; the four security headers and no `server` or `via`; a certificate for `finance-nl.com` issued by Let's Encrypt. Anything else: **the way back of the site file** (below) and send it to the PM; the app's own host is unaffected by it.

### Step 9a. The suite

**On the laptop**, from a clean checkout of M:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout <M> && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s'
```

You should see M in full. Then the suite, alone in its block; read its banner (https://app.finance-nl.com, `e2e-a`, `e2e-b`, `E2E_FAMILY: on`, M and "clean tree"), type `E2E PROD` after the question. `E2E_APEX_LIVE=1` switches on the apex spec (`15-apex`: the landing page, the hint's redirect, the 308s, www; no account):

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on E2E_APEX_LIVE=1 npm run e2e:prod
```

Paste its summary, from `===== E2E summary =====` to `=======================`: `Commit:` M `(clean tree)`, every spec passed (`new-family` skipped, D-163; `apex` among them, 3 tests, not skipped), `cleanup passed`, 0 password hits, `Result: PASSED`. **D-959:** a lone failure of `dashboard at 375 px` or `entries at 375 px`, everything else passed and the cleanup too, may be re-run once. If any spec fails, or the cleanup does: don't run the suite again and don't run `finish`; send the whole summary to the PM, who decides (D-58, D-59).

**Not automated, by hand after the suite and before `finish`:** with the owner's own browser signed in at https://app.finance-nl.com, open https://finance-nl.com/ in the same browser: it should land on the app. Sign out in the app, open https://finance-nl.com/ again: the landing page (the cookie `ft_session` is gone). Reason: the suite's accounts sign in at Keycloak with a password the spec never types in a page of the apex, and the hint's `Domain` cookie across `app.` and the apex is what the unit tests and the spec's own cookie only imitate.

### Step 10. On the server: finish, then verify

Only after step 9a, alone in its block; `yes` to both only if the summary says `Result: PASSED` with 0 password hits.

```bash
# On the server: only after the end-to-end suite of step 9a (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify WEB-1
```

You should see `verify WEB-1 at <M's 7 characters> …: OK`, the images `last-good`'s, the pages 5 of 5, V18, `WEB-1.expected`'s 18 lines and `Compared with the numbers after …: same as the last run`.

### Step 11. The owner: UptimeRobot (D-982)

Nothing in the scripts touches it. Add a monitor for `https://finance-nl.com/` (HTTP(s), 5 minutes, email alerts, as the two existing ones; the page answers 200 without a backend). Say here when it is done.

### Step 12. On the laptop, read only: CI on Ubuntu 26.04

After `finish`, the owner starts "CI on Ubuntu 26.04" on `main` in GitHub's Actions page, then (type M):

```bash
# On the laptop (read only)
cd ~/dev/finance-tracker && {
M=<M>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("workflows/ci-ubuntu-26.yml/runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(sys.argv[1][:7], runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
}
```

### The way back of the site file (only if step B3 or the hand check shows the apex wrong; the app is unaffected)

```bash
# On the server: ONLY IF THE APEX IS WRONG; takes finance-apex.caddy offline and nothing else (the file is kept in /root/caddy-sites-removed/)
caddy-site remove finance-apex
```

You should see the file moved and Caddy reloaded; finance-nl.com then answers as it did before (its DNS stays pointing here and gets no answer from this Caddy). The DNS records can stay.

### The rollback (last, only for a failed deploy)

```bash
# On the server: ONLY FOR A FAILED DEPLOY, at any hour; images only, no database change; type last-good's commit (the pre-flight's) where it stands
cd /opt/finance-tracker && deploy/rollback.sh <last-good commit>
```

It goes one step back to the commit the run replaced, with its images (both containers recreated), refuses nothing here (no migration, V18 stays); then `verify` of the earlier stage. The site file, if installed, can stay: the old web image shows the app's old landing page on the apex, which still links to the login at the apex (a path the apex sends on to the app with a 308), so nothing is lost.

## OPS-6b's deploy checklist with the suite

**What happened, in one paragraph.** OPS-6's part A is deployed and finished (`d6f6f36`, `last-good` `d6f6f36`, 19:18:33Z); part B was refused at its step 1.5 with nothing changed, because `db-image` expected the wrong format of `postgres --version` (D-963); OPS-6's part C named two images the host doesn't have. B (`618ba4d`) is on GitHub and not deployed. This checklist replaces OPS-6's parts B and C (D-962) and is used only for this deploy.

**Commits.** finance: `<C>`, OPS-6b's first commit (the fixed version checks and their tests, the records of OPS-6's part A, the two new template rules, this checklist; **nothing under `deploy/app/`**), on `d6f6f3664694ba6dbe7b1ad0dacafd8e480c85b2` (A, what production runs), and `<B2>`, its second (exactly B's changes: the pin `postgres:17.12@sha256:0d938e975177bef9f1f61f3f9dbcf2e0aa0a139568f66d3415ed8892eb97f6ac` and the places that name it), on `<C>`. Type each full hash (40 characters) where a block says `<C>` or `<B2>` (D-226): pasted as it is, bash reads it as a redirection and runs nothing. **Stage:** `OPS-6b` (`deploy/checks/OPS-6b.sql` and `.expected`: OPS-6's, the 18 lines and the index query). **State expected: production runs A on V18, the family switch on, the app's database container created from `postgres:17.11@sha256:d74eeac9a635390a49bc21bd49fccd973de707e2a53a76ac49b552b8712ec46f`, `postgres:17.12@sha256:0d938e97…` already on the host and unused, `origin/main` = `618ba4d` (B) until step 1.**

**The order (D-965).** `deploy.sh run` and `db-image` deploy only `origin/main`, and every commit that is deployed has its own CI run. So: step 1 pushes C alone (replacing B on GitHub); CI on C; Part A deploys C and its `finish`; only then step 4 pushes B2 (a fast-forward); CI on B2; Part B applies it.

**The time (D-125, D-945).** 13:00Z to 15:00Z; not between 03:30Z and 04:30Z, not across the dumps at about 02:30Z, not while Hetzner's backup runs (about 10:49Z: keep 10:30Z to 11:30Z free); only the rollback is the exception. A scheduled shutdown less than 2 hours away stops both commands (D-131). **The downtime of part B, rehearsed (OPS-6, OPS-6b):** the database is away for about a second (the recreate to accepting connections 0.44 s to 0.85 s; Docker's own `healthy` about 10 s later); the api reconnects by itself and answers one or two requests with an error meanwhile. UptimeRobot checks every 5 minutes and doesn't touch the database, so an email is unlikely. **Part A changes no container** (neither image is recreated). **The rollback** is the last block.

Rules for every block: as OPS-6's (CLAUDE.md, "Deploy checklists" and "Production safety"): one block at a time and the next only once the prompt has returned; server blocks start with `cd /opt/finance-tracker &&` or are wrapped in `cd /opt/finance-tracker && {` … `}`; laptop blocks start with `cd ~/dev/finance-tracker &&` (or `~/dev/finance-tracker/e2e`) or are wrapped likewise; a command that asks a question (`deploy.sh run`, `db-image`, `finish`, `e2e:prod`) is alone in its block and its answer is typed; every laptop git command that can page runs as `git --no-pager`; each step closes with its output pasted. **Read-only steps say "read only"; every other step changes something.** Don't start "CI on Ubuntu 26.04" before the end of part B.

### Step 0. On the laptop, read only: where things stand

```bash
# On the laptop (read only)
cd ~/dev/finance-tracker && {
C=<C>; B2=<B2>
git fetch origin
git --no-pager log -1 --format='HEAD %H %s'
git --no-pager log -1 --format='origin/main %H' origin/main
git --no-pager log --oneline d6f6f3664694ba6dbe7b1ad0dacafd8e480c85b2..HEAD
test "$(git rev-parse HEAD)" = "$B2" && echo HEAD-IS-B2
test "$(git rev-parse "$B2^")" = "$C" && echo B2-PARENT-IS-C
test "$(git rev-parse "$C^")" = d6f6f3664694ba6dbe7b1ad0dacafd8e480c85b2 && echo C-PARENT-IS-A
test "$(git rev-parse origin/main)" = 618ba4db31a36ed8dccee888388c53f0ea5b1963 && echo ORIGIN-MAIN-STILL-B
git --no-pager diff --name-only d6f6f3664694ba6dbe7b1ad0dacafd8e480c85b2 "$C" -- deploy/app/ | wc -l
git --no-pager diff --name-only "$C" "$B2"
test -z "$(git status --porcelain)" && echo CLEAN
}
```

You should see `HEAD` = B2, the commits **as git prints them** from `d6f6f36` (C and B2; compare with the report, don't count), `HEAD-IS-B2`, `B2-PARENT-IS-C`, `C-PARENT-IS-A`, `ORIGIN-MAIN-STILL-B`, `0` (nothing under `deploy/app/` in C), the files B2 changes (`CLAUDE.md`, `README.md`, `change_log.mdx`, `deploy/app/docker-compose.yml`, `docs/database-hosting.md`), `CLEAN`. Anything else: stop.

### Step 1. On the laptop: push C alone (D-962)

```bash
# On the laptop: replaces B (618ba4d) on GitHub's main by C; the lease makes it fail if main is not B
cd ~/dev/finance-tracker && git push --force-with-lease=main:618ba4db31a36ed8dccee888388c53f0ea5b1963 origin <C>:main
```

You should see `+ 618ba4d...<C's 7 characters> <C> -> main (forced update)`. A rejection (`stale info`): stop, someone moved main.

**CI on C, read only**, once its jobs have finished (about fifteen minutes); type C:

```bash
# On the laptop (read only)
cd ~/dev/finance-tracker && {
M=<C>; python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(sys.argv[1][:7], runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"
}
```

You should see `CI`, `push`, `main`, attempt 1, `completed success` with its five jobs `completed success`. A failure of `Backend` or `Deploy scripts` is a real fault: stop; only a Frontend job may be re-run once (D-94). No run, or a failure: don't go on.

### Pre-flight. On the server, read only (send the whole output to the PM before part A)

```bash
# On the server (read only)
cd /opt/finance-tracker && {
date -u '+Now: %Y-%m-%dT%H:%M:%SZ, %s seconds since the epoch'
echo "Scheduled shutdown: $(cat /run/systemd/shutdown/scheduled 2>&1)"
echo "Reboot required: $(cat /var/run/reboot-required 2>&1)"
docker version -f 'Docker server {{.Server.Version}}, {{.Server.Os}}/{{.Server.Arch}}'
docker info -f 'Image store: {{json .DriverStatus}}'
git log -1 --format='Clone: %H %s'; git status --short
cat /var/lib/finance-deploy/last-good
tail -n 6 /var/lib/finance-deploy/history
ls -1 /var/lib/finance-deploy/runs | tail -n 4
docker inspect -f '{{.Name}} created from {{.Config.Image}} image {{.Image}} started {{.State.StartedAt}} {{.State.Health.Status}}' finance-tracker-postgres
docker inspect -f '{{.Name}} image {{.Image}} content {{with .ImageManifestDescriptor}}{{.Digest}}{{end}} started {{.State.StartedAt}}' finance-tracker-api finance-tracker-web
(cd deploy/app && docker compose exec -T postgres psql -X -At -U finance_checks -d finance -c "SELECT version()" </dev/null)
docker image ls --digests --format '{{.Repository}}:{{.Tag}} {{.Digest}} {{.ID}} {{.Size}}'
docker image inspect --platform linux/amd64 -f '17.12 present: {{.Id}}' postgres:17.12@sha256:0d938e975177bef9f1f61f3f9dbcf2e0aa0a139568f66d3415ed8892eb97f6ac 2>&1
docker image inspect --platform linux/amd64 -f '17.11 present: {{.Id}}' postgres:17.11@sha256:d74eeac9a635390a49bc21bd49fccd973de707e2a53a76ac49b552b8712ec46f 2>&1
(cd deploy/app && docker compose exec -T postgres psql -X -At -U finance_checks -d finance -c "SELECT c.oid::regclass, am.amname FROM pg_index i JOIN pg_class c ON c.oid = i.indexrelid JOIN pg_am am ON am.oid = c.relam JOIN pg_namespace n ON n.oid = c.relnamespace WHERE n.nspname NOT IN ('pg_catalog', 'information_schema', 'pg_toast') AND (am.amname = 'gin' OR (am.amname = 'gist' AND EXISTS (SELECT 1 FROM unnest(i.indclass::oid[]) AS k(oid) JOIN pg_opclass o ON o.oid = k.oid WHERE o.opcname = 'gist_trgm_ops')) OR (am.amname = 'btree' AND EXISTS (SELECT 1 FROM pg_attribute a WHERE a.attrelid = c.oid AND a.attnum > 0 AND a.atttypid = 'bpchar'::regtype AND a.atttypmod = -1))) ORDER BY 1" </dev/null; echo "indexes to REINDEX: exit status $?")
df -h /
docker system df
}
```

You should see: `Now:` outside 03:30 to 04:30 UTC and 10:30Z to 11:30Z; no scheduled shutdown (or one at least 2 hours after part B starts); Docker 29.10.0 containerd; `Clone:` `d6f6f36…` clean; `last-good` `commit=d6f6f36…` with `finish=passed 2026-11-17T19:18:33Z`, source `deploy`; the postgres container `created from postgres:17.11@sha256:d74eeac9…`, healthy; `PostgreSQL 17.11 (Debian 17.11-1.pgdg13+2) on x86_64-pc-linux-gnu, …`; the image list with `postgres:17.12` (or `<none>`) digest `sha256:0d938e97…` and the 17.11 one (`d74eeac9…`); both `present:` lines with an image ID (no error: **an error here, on the containerd store, is a finding to send to the PM before part B**); the index query nothing and `exit status 0`; the disk before. Anything else: stop and send it to the PM.

### Part A: C (`deploy.sh run <C> OPS-6b`)

**A1. On the server: the deploy**, alone in its block; type C's 7 characters at the confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <C> OPS-6b
```

It prints: 1.1 the shutdown line; 1.2 `HEAD: d6f6f36 …`, `Last good deploy: d6f6f36 …`, status `good`; 1.3 `<C> is origin/main` accepted, the commits **git prints** from `d6f6f36` to C, `Migrations added: none`, the files under `deploy/` (`RUNBOOK.md`, `checks/OPS-6b.expected`, `checks/OPS-6b.sql`, `deploy.sh`, `tests/mutate.sh`, `tests/run.sh`, `tests/stubs/docker`); 1.4 `deploy/finance.caddy and the postgres service unchanged`; 1.5 CI (10 check runs success); 1.6 the OPS-6b files; 1.7 the 24 numbers (OPS-4's baseline; your own use may have changed some: say so, D-941); 1.8 a fresh dump, `PASS`. 2: type the 7 characters. 3.2 `d6f6f36`'s images kept as `:d6f6f36…` and `:previous`; 3.3 both built from cache (the same content), neither recreated; 3.5 healthy; 3.6 `Pages: 5 of 5`; 3.7 `Build cache: pruned …`. 4.1 `Schema "app" is up to date. No migration necessary.`, V18; 4.2 D-25 "on"; 4.3 the same numbers; 4.4 `OPS-6b.expected`'s 18 lines; 4.6 an after-dump `PASS`; 5 the summary, `Left for you: … finish`. A FAILED line: stop and send it to the PM; the rollback command it prints is `rollback.sh d6f6f36` (images only), run only if the PM says so.

**A2. On the laptop: the end-to-end suite** from a clean checkout of C:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout <C> && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s'
```

You should see C in full. Then the suite, alone in its block; read its banner (https://app.finance-nl.com, `e2e-a`, `e2e-b`, `E2E_FAMILY: on`, C and "clean tree"), type `E2E PROD` after the question.

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

Paste its summary, from `===== E2E summary =====` to `=======================`: `Commit:` C `(clean tree)`, 19 passed (`new-family` skipped, D-163), `cleanup passed`, 0 password hits, `Result: PASSED`. **D-959:** a lone failure of `dashboard at 375 px` or `entries at 375 px`, everything else passed and the cleanup too, may be re-run once (the whole suite once more, alone in its block). If any other spec fails, or the cleanup does: don't run the suite again and don't run `finish`; send the whole summary to the PM, who decides (D-58, D-59).

**A3. On the server: finish**, only after step A2, alone in its block; `yes` to both only if A2's summary says `Result: PASSED` with 0 password hits.

```bash
# On the server: only after the end-to-end suite of step A2 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

**A4. On the server: verify OPS-6b, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify OPS-6b
```

You should see `verify OPS-6b at <C's 7 characters> …: OK`, `finance-tracker-postgres was created from: postgres:17.11@sha256:d74eeac9…`, `Server: PostgreSQL 17.11 (Debian 17.11-1.pgdg13+2)`, the pages 5 of 5, V18, `OPS-6b.expected`'s 18 lines and `Compared with the numbers after …: same as the last run`. **Part B starts only now.**

### Step 4. On the laptop: push B2 (a fast-forward), then CI on B2, read only

```bash
# On the laptop: C is on GitHub's main; this adds B2 on top of it (no force)
cd ~/dev/finance-tracker && git push origin <B2>:main
```

You should see `<C's 7 characters>..<B2's 7 characters>  <B2> -> main`. Then, once the jobs have finished, the read-only block of step 1's CI check with `M=<B2>`: `CI`, `push`, `main`, attempt 1, `completed success`, five jobs. No run or a failure: don't start part B.

### Part B: the database image (`deploy.sh db-image <B2>`)

**B1. On the server: the upgrade**, alone in its block; type B2's 7 characters at the confirmation. `db-image` refuses, with nothing changed, unless the clone is clean at the last good deploy C with a clean finish, B2 is `origin/main` and a fast-forward, CI passed on B2, **in `deploy/app/` only the postgres image line changes**, outside it only files that are never deployed, the pin is a newer minor of the same major, the old image is on the host and the index query prints nothing; it pulls the new image and runs `postgres --version` from it, which must print `postgres (PostgreSQL) 17.12 (Debian …)` (D-963).

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh db-image <B2>
```

It prints: 1.2 `HEAD: <C> …`, `Last good deploy … finish passed …`, `postgres, api and web healthy`; 1.3 the commits **git prints** from C to B2, `Files changed: …`, `Only deploy/app/docker-compose.yml's postgres image line changes among the deployed files: postgres:17.11@sha256:d74eeac9… to postgres:17.12@sha256:0d938e97…`, `The old image … is on this host and stays (D-947)`; 1.4 CI; 1.5 `Disk before:`, `Status: Image is up to date …` (already pulled), `postgres (PostgreSQL) 17.12 (Debian 17.12-1.pgdg13+1)`, `Disk after:`; 1.6 `No such index`; 1.7 the 24 numbers; 1.8 a fresh dump `PASS`. 2: type B2's 7 characters. 3.1 `Fast-forward`; 3.2 `Downtime: postgres accepted connections about 0.4 to 1 s after the recreate began; the api's health answered UP again …`; 3.3 healthy (up to 10 s) and `The api was not restarted: it reconnected by itself`; 3.4 `PostgreSQL 17.12 (Debian 17.12-1.pgdg13+1) on x86_64-pc-linux-gnu, …`; 3.5 `database system is ready to accept connections` and no `ERROR`, `FATAL` or `PANIC` but possibly "the database system is starting up"; 4.1 `Latest row: 18 cbr rates true …: V18`; 4.2 `Pages: 5 of 5`; 4.3 the same numbers; 4.4 an after-dump restored by **17.12**, `PASS`; 5 the summary, `Left for you: … finish`. **A FAILED line: stop, don't run `finish`, send the output to the PM; it prints the way back written out (the last block of this checklist). Nothing is rolled back by the script (D-946).**

**B2. On the laptop: the end-to-end suite** from a clean checkout of B2:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout <B2> && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s'
```

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

Paste the summary: `Commit:` B2 `(clean tree)`, 19 passed, `new-family` skipped, `cleanup passed`, 0 password hits, `Result: PASSED` (D-959's one re-run for a lone `dashboard at 375 px` or `entries at 375 px`). Otherwise: don't run it again and don't run `finish`; send the whole summary to the PM (D-58, D-59).

**B3. On the server: finish**, only after step B2, alone in its block; `yes` to both only if B2's summary says `Result: PASSED`.

```bash
# On the server: only after the end-to-end suite of step B2 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

**B4. On the server: verify OPS-6b, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify OPS-6b
```

You should see `verify OPS-6b at <B2's 7 characters> …: OK`, `finance-tracker-postgres was created from: postgres:17.12@sha256:0d938e97…`, `Server: PostgreSQL 17.12 (Debian 17.12-1.pgdg13+1)`, the images "the recorded image", the pages 5 of 5, the 18 lines with no index line, and the numbers as the run printed them. The next ordinary `deploy.sh run` needs no flag (D-954).

**B5. On the server: one more dump and its restore test by 17.12.**

```bash
# On the server (read only but for the dump pg-backup writes)
cd /opt/finance-tracker && systemctl start pg-backup@finance.service && cat /var/backups/pg/finance/last-success && pg-restore-test finance
```

You should see `last_success=` a time just now and `pg-restore-test finance` ending `PASS` with `Image: postgres:17.12@sha256:0d938e97…`.

### Part C: the old images (D-948, D-966)

Only after part B passed. **Never `docker image prune`, `docker system prune` or any prune.** Kept, untouched: every image a container uses (the auth stack's postgres 16.16, keycloak 26.8.2 and caddy 2.11.9, all pulled by digest and listed as `<none>`), `postgres:17.11` (`d74eeac9…`, listed `<none>`, the way back, D-947), `postgres:17.12`, the api and web tags. **Candidates, by tag only:** `quay.io/keycloak/keycloak:26.7`, `postgres:16`, `caddy:2` and `hello-world:latest`. No untagged image is removed in this package.

**C0. On the laptop, read only: no compose file names those tags for the server.** The auth stack's deployed `deploy/docker-compose.yml` names `postgres:16.16@sha256:dd2bf3ce…`, `quay.io/keycloak/keycloak:26.8.2@sha256:c68e286c…` and `caddy:2.11.9@sha256:4e2425f6…`; the finance stack's names `postgres:17.11` (then `17.12`) by digest and builds api and web; auth_server's root `docker-compose.yml` is the laptop's dev stack and names `postgres:16`, which never runs on the server.

```bash
# On the laptop (read only)
cd ~/dev/finance-tracker && grep -rnE 'image:' deploy/app/docker-compose.yml ../auth_server/deploy/docker-compose.yml; echo "--- the candidates in either repository's deploy folder (none expected):"; grep -rnE 'keycloak:26\.7|postgres:16([^.0-9]|$)|caddy:2([^.0-9]|$)|hello-world' deploy/app deploy/finance.caddy ../auth_server/deploy --include='docker-compose.yml' --include='*.sh' --include='Caddyfile'; echo "grep exit $?"
```

You should see the finance stack's three `image:` lines (postgres by digest, `finance-tracker-api`, `finance-tracker-web`) and the auth stack's three (postgres 16.16, keycloak 26.8.2 and caddy 2.11.9, each by digest), then `--- the candidates …`, `grep exit 1` and nothing between them. A line before it: stop.

**C1. On the server, read only: which image each container uses.**

```bash
# On the server (read only)
cd /opt/finance-tracker && {
docker system df
docker image ls --digests
docker ps -a --format '{{.Names}} {{.Image}} {{.Status}}'
docker inspect -f '{{.Name}} {{.Config.Image}} {{.Image}}' $(docker ps -aq)
df -h /
}
```

Send it to the PM: no container (running or stopped) uses an image whose tag is one of the four candidates.

**C2. On the server: remove the four tags**, one command each, written in full; each fails by itself, harmlessly, if a container uses the image.

```bash
# On the server (removes exactly these four tags; nothing is pruned)
cd /opt/finance-tracker && {
docker image rm quay.io/keycloak/keycloak:26.7
docker image rm postgres:16
docker image rm caddy:2
docker image rm hello-world:latest
}
```

**C4. On the server, read only: the disk after.**

```bash
# On the server (read only)
cd /opt/finance-tracker && { docker system df; docker image ls --digests; df -h /; docker ps --format '{{.Names}} {{.Image}} {{.Status}}'; }
```

You should see the images' size down by `keycloak:26.7` (about 750 MB), `postgres:16` (about 450 MB), `caddy:2` (about 60 MB) and `hello-world` (about 10 KB) at most (shared layers may stay), every container still running and healthy, `postgres:17.11` and `postgres:17.12` present. Paste the before and after.

**CI on Ubuntu 26.04 (D-44, D-124)**, last: Actions → "CI on Ubuntu 26.04" → "Run workflow" on `main`, exactly once; then OPS-5's read-only block of step B7 with `M=<B2>`.

### Last step. On the laptop: delete the branch `ops-6-a` (D-960, D-968)

```bash
# On the laptop
cd ~/dev/finance-tracker && git push origin --delete ops-6-a
```

You should see `- [deleted] ops-6-a`.

### The rollback (last, only for a failed upgrade of part B)

```bash
# On the server: ONLY FOR A FAILED UPGRADE (part B), at any hour, one line at a time; type C's hash where <C> stands
cd /opt/finance-tracker && git checkout --detach <C>
cd /opt/finance-tracker/deploy/app && docker compose up -d --no-deps postgres
docker inspect -f '{{.Config.Image}}' finance-tracker-postgres
cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -At -U finance_checks -d finance -c "SELECT version()" </dev/null
cd /opt/finance-tracker && deploy/deploy.sh verify OPS-6b
```

The first line puts C's compose file (the old pin) back in the clone, the second recreates `postgres` alone on the same volume (never `down`, never the volume), the third must print `postgres:17.11@sha256:d74eeac9…` and the fourth `PostgreSQL 17.11`. The old image is on the host (D-947). Rehearsed on the laptop with these lines: 0.7 s to 1.7 s to accepting connections (the checkout included), `verify` OK. The clone is then detached at C while `main` stays at B2: tell the PM before anything else runs. If the container does not start, or its data directory is unreadable: "Restore from a backup", from the before-dump of the run (`/var/lib/finance-deploy/runs/<the run's folder>/finance-….dump`).

## OPS-6's deploy checklist with the suite

**Commits to deploy.** finance: `<A>`, OPS-6's second commit (`deploy.sh db-image`, its tests and this checklist; the
postgres pin stays `17.11`), and `<B>`, its third (only the pin, `postgres:17.12@sha256:0d938e975177bef9f1f61f3f9dbcf2e0aa0a139568f66d3415ed8892eb97f6ac`,
and the places that name it), on `7e385e4` (its first: OPS-5's deploy and UptimeRobot recorded) on
`132670ec0a9241955f9f5e05c9a37b3d0b479adc` (OPS-5, what production runs). Type A's and B's full hashes (40 characters)
where a block says `<A>` or `<B>`: M's hash can't be written into the commit it is in (D-226), and pasted as it is,
bash reads `<A>` as a redirection and runs nothing of the line. auth_server's `1b5549f` only records OPS-5 and is not
deployed (no file of `deploy/` changed). Both finance commits are on `origin/main` before step 0 (the owner pushes after
the report, D-867, D-878). **Stage:** `OPS-6` (`deploy/checks/OPS-6.sql` and `.expected`: BATCH-1's 18 lines, equal on a
database Flyway migrated to V18 and on the restored dump, plus the index query of D-939, which prints nothing).
**State expected: production runs OPS-5 (`132670e`) on V18, the family switch on, the app's database container created
from `postgres:17.11@sha256:d74eeac9a635390a49bc21bd49fccd973de707e2a53a76ac49b552b8712ec46f`, the auth stack on `b809f9d`
(Keycloak 26.8.2, Postgres 16.16, Caddy 2.11.9), Docker 29.10.0.**

**What this deploys, in three parts (D-945, D-948).** **Part A:** `deploy.sh run <A> OPS-6`: no migration, no change of the
application (the commits are documents, the deploy scripts, their tests and one check file); the clone gets the new
`deploy.sh`, with the command `db-image` and `run`'s guard that accepts a postgres pin the running container already has.
**Part B:** `deploy.sh db-image <B>`: the app's database from 17.11 to **17.12** (a minor release of the same major, the
same data directory, the old image kept on the host, D-947); only the `postgres` container is recreated, the api and the
web are neither rebuilt nor recreated. **Part C:** the old images are removed by name (D-948), read only first. **The
switch:** on before, during and after.

**The time (D-125, D-945).** Window **13:00Z to 15:00Z**, before December's import. Not between 03:30Z and 04:30Z (the host
may reboot by itself; the script stops for a scheduled shutdown less than 2 hours away, D-131, and nothing else guards
this window), not across the nightly dumps at about 02:30Z, not while Hetzner's backup of the server runs (about 10:49Z:
keep 10:30Z to 11:30Z free); only the rollback is the exception. Parts A and B are separate runs, each with its own
suite: start B only when A's checks passed.

**The downtime of part B, rehearsed on the laptop (OPS-6).** A production dump restored on 17.11 (a named volume), the
api (the real jar, a pool of 5 connections as in production) answering a request every 100 to 250 ms; the postgres
container recreated with the new pin on the same volume: **the old container stopped in about 0.1 s, the new one accepted
connections about 1 s after the recreate began**; Docker's own `healthy` took about 10 s longer (its check runs every
10 s: the script measures with its own probe every 0.2 s and then waits for `healthy`). **The api reconnected by itself**
(HikariCP dropped the dead connections and opened new ones; no restart): the requests in that second answered 500 and
`/actuator/health` answered 503, one or two requests in the rehearsal, then 200 again; no request waited more than 1 s.
Expect the same: **about one second of failed requests**. **UptimeRobot checks every 5 minutes** and its pages (the site's
`/` and the realm's discovery document) don't touch the database, so it is unlikely to email; if it does, that is why.
**The rollback** (the last block) puts the old pin back on the same data directory: rehearsed, about the same second;
the restore from the before-dump (this runbook's "Restore from a backup") is the last resort.

Rules for every block (CLAUDE.md, "Deploy checklists" and "Production safety"): paste one block at a time, and the next
only once the shell prompt (`root@auth-1:…#` on the server, yours on the laptop) has returned. A server block starts with
`cd /opt/finance-tracker &&`, or is wrapped in `cd /opt/finance-tracker && {` … `}`; a laptop block starts with
`cd ~/dev/finance-tracker &&` (or `cd ~/dev/finance-tracker/e2e &&`), or is wrapped likewise (D-330, D-334). Every server
command is written out; nothing is piped into a remote shell and no variable is filled from a file. A command that asks
a question (`deploy.sh run`, `deploy.sh db-image`, `finish`, `e2e:prod`) is alone in its block; type its answer, never
paste it. Every laptop git command that can page runs as `git --no-pager`, and a dirty tree stops a chain (D-127).
Each step closes with its output pasted (D-222). **Read-only steps say "read only"; every other step changes something.**
Don't start "CI on Ubuntu 26.04" before the end of part B.

### Step 0. On the laptop, read only: where things stand

```bash
# On the laptop (read only)
cd ~/dev/finance-tracker && {
A=<A>; B=<B>
git fetch origin
git --no-pager log -1 --format='HEAD %H %s'
git --no-pager log -1 --format='origin/main %H' origin/main
git --no-pager log --oneline 132670ec0a9241955f9f5e05c9a37b3d0b479adc..origin/main
git --no-pager diff --name-only "$A" "$B"
git merge-base --is-ancestor "$A" "$B" && echo A-BEFORE-B
test "$(git rev-parse origin/main)" = "$B" && echo ORIGIN-MAIN-IS-B
git merge-base --is-ancestor "$B" origin/main && echo B-PUSHED || echo B-NOT-PUSHED
test -z "$(git status --porcelain)" && echo CLEAN
}
```

You should see `HEAD` and `origin/main` as the report names them (B), the commits **as git prints them** from
`132670e` (the report lists the same; compare, don't count), the files B changes (the pin's compose file, `README.md`,
`docs/database-hosting.md`, `CLAUDE.md`, `deploy/RUNBOOK.md`, `change_log.mdx`: nothing outside the allowlist of
`db-image`), `A-BEFORE-B`, `ORIGIN-MAIN-IS-B`, `B-PUSHED`, `CLEAN`. Anything else: stop.

**CI on A and on B, read only**, once the jobs have had time to finish (about fifteen minutes after the push); type A and B:

```bash
# On the laptop (read only)
cd ~/dev/finance-tracker && {
A=<A>; B=<B>
for M in "$A" "$B"; do python3 -c 'import json, sys, urllib.request
api = "https://api.github.com/repos/sergeyzoloto/finance-tracker/actions/"
get = lambda path: json.load(urllib.request.urlopen(urllib.request.Request(api + path, headers={"Accept": "application/vnd.github+json"})))
runs = get("runs?head_sha=" + sys.argv[1] + "&per_page=100")
print(sys.argv[1][:7], runs["total_count"], "runs")
for r in runs["workflow_runs"]:
    print(r["name"], "#%d" % r["run_number"], r["event"], r["head_branch"], "attempt", r["run_attempt"], r["status"], r["conclusion"])
    for j in get("runs/%d/jobs?per_page=100" % r["id"])["jobs"]:
        print("   ", j["name"], j["status"], j["conclusion"])' "$M"; done
}
```

You should see, for each of A and B, `CI`, `push`, once, on `main`, attempt 1, `completed success` with its five jobs
(`Backend`, `Frontend`, `Web image`, `Deploy scripts`, `Dependency updates`), and none or some `Monitor` runs. No "CI on
Ubuntu 26.04" run. CI doesn't exercise the new pin: the backend's tests use `postgres:17-alpine` (D-955); the
rehearsal did. A failure of `Backend` or `Deploy scripts` is a real fault: stop; a failure only of a Frontend job may be
re-run once (D-94).

### Pre-flight. On the server, read only (send the whole output to the PM before part A)

```bash
# On the server (read only)
cd /opt/finance-tracker && {
date -u '+Now: %Y-%m-%dT%H:%M:%SZ, %s seconds since the epoch'
echo "Scheduled shutdown: $(cat /run/systemd/shutdown/scheduled 2>&1)"
echo "Reboot required: $(cat /var/run/reboot-required 2>&1)"
docker version -f 'Docker server {{.Server.Version}}, {{.Server.Os}}/{{.Server.Arch}}'
docker info -f 'Image store: {{json .DriverStatus}}'
git log -1 --format='Clone: %H %s'; git status --short; echo "previous file: $(cat /root/finance-tracker.previous)"
cat /var/lib/finance-deploy/last-good
tail -n 6 /var/lib/finance-deploy/history
ls -1 /var/lib/finance-deploy/runs | tail -n 4
docker inspect -f '{{.Name}} created from {{.Config.Image}} image {{.Image}} started {{.State.StartedAt}} {{.State.Health.Status}}' finance-tracker-postgres
docker inspect -f '{{.Name}} image {{.Image}} content {{with .ImageManifestDescriptor}}{{.Digest}}{{end}} started {{.State.StartedAt}}' finance-tracker-api finance-tracker-web
(cd deploy/app && docker compose exec -T postgres psql -X -At -U finance_checks -d finance -c "SELECT version()" </dev/null)
docker image ls --digests --format '{{.Repository}}:{{.Tag}} {{.Digest}} {{.ID}} {{.Size}}' postgres
(cd deploy/app && docker compose exec -T postgres psql -X -At -U finance_checks -d finance -c "SELECT c.oid::regclass, am.amname FROM pg_index i JOIN pg_class c ON c.oid = i.indexrelid JOIN pg_am am ON am.oid = c.relam JOIN pg_namespace n ON n.oid = c.relnamespace WHERE n.nspname NOT IN ('pg_catalog', 'information_schema', 'pg_toast') AND (am.amname = 'gin' OR (am.amname = 'gist' AND EXISTS (SELECT 1 FROM unnest(i.indclass::oid[]) AS k(oid) JOIN pg_opclass o ON o.oid = k.oid WHERE o.opcname = 'gist_trgm_ops')) OR (am.amname = 'btree' AND EXISTS (SELECT 1 FROM pg_attribute a WHERE a.attrelid = c.oid AND a.attnum > 0 AND a.atttypid = 'bpchar'::regtype AND a.atttypmod = -1))) ORDER BY 1" </dev/null; echo "indexes to REINDEX: exit status $?")
df -h /
docker system df
docker image ls --digests
}
```

You should see:

- `Now:` outside 03:30 to 04:30 UTC and outside 10:30Z to 11:30Z; `Scheduled shutdown:` `No such file or directory`, or a
  reboot at least 2 hours after you start part B (D-131).
- `Docker server 29.10.0, linux/amd64`; `Image store: [["driver-type","io.containerd.snapshotter.v1"]]`.
- `Clone:` `132670e…` or a later documents commit (say which); `git status --short` printing **nothing**; `last-good`
  with `commit=132670e…` and `finish=passed 2026-11-17T11:37:56Z`, the newest history lines OPS-5's `run` and `finish`.
- The postgres container `created from postgres:17.11@sha256:d74eeac9a635390a49bc21bd49fccd973de707e2a53a76ac49b552b8712ec46f`,
  `healthy`, started 2026-11-16T16:32Z or later (the daemon's restart; say which), and `PostgreSQL 17.11 (Debian …`.
- `docker image ls … postgres`: `postgres:17.11` (digest `sha256:d74eeac9…`) **present**, which the way back needs;
  `postgres:16.15` (the old auth image) and the untagged ones may be listed.
- **The index query: nothing printed and `indexes to REINDEX: exit status 0`.** A line (`index|method`): stop and send it
  to the PM (the release notes of 17.12 advise a `REINDEX` for it; `db-image` stops on it too, D-953). The rehearsal's
  answer on the production dump of 2026-11-16 was none: the three `bpchar` indexes are on `CHAR(3)` columns, and no
  GIN or `pg_trgm` GiST index exists.
- `df -h /` (about 19G free after OPS-5's prune) and `docker system df`, the disk before this window; `docker image ls
  --digests` the images before part C.

If anything differs, stop and send it to the PM.

### Part A: the deploy scripts (`deploy.sh run <A> OPS-6`)

**A1. On the server: the deploy**, alone in its block, inside the window; type A's 7 characters at the confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <A> OPS-6
```

It prints: 1.1 the shutdown line; 1.2 `HEAD: 132670e …`, `Last good deploy: 132670e …`, status `good`, both images "the
recorded image"; 1.3 the commits **git prints** from `132670e` to A, `Migrations added: none`, under `deploy/`: `RUNBOOK.md`,
`checks/OPS-6.expected`, `checks/OPS-6.sql`, `checks/db-image-indexes.sql`, `common.sh`, `deploy.sh`, `tests/mutate.sh`,
`tests/run.sh`, `tests/stubs/docker`; 1.4 `deploy/finance.caddy and the postgres service unchanged`; 1.5 CI; 1.6 the
OPS-6 files; 1.7 the 24 numbers (OPS-4's baseline; your own use of the app may have changed some: say so, not a stop,
D-941); 1.8 a fresh dump, `PASS`. 2: type the 7 characters. 3.2: OPS-5's images kept as `:132670e…` and `:previous`, 3.3: both built (from cache, the same
content: the build contexts didn't change), **neither recreated**, health, `Pages: 5 of 5`, **3.7 `Build cache: pruned
…`** (this run is OPS-5's script: it has step 3.7). 4.1 `Schema "app" is up to date. No migration necessary.`, V18;
4.2 the D-25 line "on"; 4.3 `The same numbers`; 4.4 `OPS-6.expected`'s 18 lines; 4.6 an after-dump, `PASS`; 5 the summary and
`Left for you: … deploy/deploy.sh finish`. A FAILED line: stop, send it to the PM; the rollback command it prints is
`rollback.sh 132670e` (images only), run only if the PM says so.

**A2. On the laptop: the end-to-end suite** (D-51), from a clean checkout of A; not between 03:30 and 04:30 UTC.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout <A> && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s'
```

You should see A in full. Then the suite, alone in its block; read its banner (https://app.finance-nl.com, `e2e-a`,
`e2e-b`, `E2E_FAMILY: on`, A and "clean tree"), then type `E2E PROD` after the question.

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

Paste its summary, from `===== E2E summary =====` to `=======================`: `Commit:` A `(clean tree)`, every spec
passed (19; `new-family` skipped, D-163), `cleanup passed`, `Password search over the artifacts: 0 hits`, `Result: PASSED`.
If any spec fails, or the cleanup does: don't run the suite again and don't run `finish`; send the whole summary to the PM,
who decides (D-58, D-59).

**A3. On the server: finish**, only after step A2, alone in its block; `yes` to both only if A2's summary says
`Result: PASSED` with 0 password hits; otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step A2 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see the pages 5 of 5, the two answers, the family numbers as before, "Done". After `no`: `NOT PASSED: …`, exit status 3.

**A4. On the server: verify OPS-6, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify OPS-6
```

You should see `verify OPS-6 at <A's 7 characters> …: OK`, both images "the recorded image", the new section `The database
image`: `finance-tracker-postgres was created from: postgres:17.11@sha256:d74eeac9…` and `Server: PostgreSQL 17.11 (Debian
…)`, the pages 5 of 5, Flyway V18, the D-25 line "on", `OPS-6.expected`'s 18 lines and, with them, nothing from the index
query, the 24 numbers and `Compared with the numbers after …: same as the last run`. **Part B starts only now.**

### Part B: the database image (`deploy.sh db-image <B>`)

**Superseded by [OPS-6b's checklist](#ops-6bs-deploy-checklist-with-the-suite) (D-962):** B (`618ba4d`) was refused at 1.5 (D-963) and is replaced by a fixed C and B'. Don't run this part.

**B1. On the server: the upgrade**, alone in its block, inside the window; type B's 7 characters at the confirmation.
`db-image` refuses, with nothing changed, unless the clone is clean at the last good deploy A with a clean finish, B is
`origin/main` and a fast-forward, CI passed on B, **in `deploy/app/` only the postgres image line of the compose file
changes** (no volume, environment, command, healthcheck or other service), outside it only files that are never deployed
(documents, tests, CI, the laptop's scripts, the local compose files, `deploy/checks` but `numbers.sql`, the runbook),
the pin is a newer minor release of the same major, the old image is on the host, and the index query prints nothing.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh db-image <B>
```

It prints: 1.1 the shutdown line; 1.2 `HEAD: <A> …`, `Last good deploy A … finish passed …; the running images are its
content`, `postgres, api and web healthy`; 1.3 the commits **git prints** from A to B, `Files changed:` the list, `Only
deploy/app/docker-compose.yml's postgres image line changes among the deployed files: postgres:17.11@sha256:d74eeac9… to
postgres:17.12@sha256:0d938e97…; api and web would be neither rebuilt nor recreated`, `The old image … is on this host and
stays (D-947)`; 1.4 CI on B; 1.5 `Disk before:`, the pull of `postgres:17.12@sha256:0d938e97…`, `postgres (PostgreSQL 17.12
(Debian 17.12-1.pgdg13+1))`, `Disk after:` (about 470 MB less free); 1.6 `No such index`; 1.7 the 24 numbers; 1.8 a fresh
dump, `PASS` (note its name). 2: `Upgrade the database from … to …`; type B's 7 characters. 3.1 `Fast-forward`; 3.2 `Downtime:
postgres accepted connections about 1 s after the recreate began; the api's health answered UP again about 1 s after it (1
or 2 of ~10 probes answered something else)` (a few seconds would still be fine; more than 60 s fails); 3.3 `postgres,
api and web` healthy (up to 10 s: Docker's own check) and `The api was not restarted: it reconnected by itself`; 3.4 `PostgreSQL
17.12 (Debian 17.12-1.pgdg13+1)`; 3.5 postgres's log since its start: `database system is ready to accept connections`, and
**no** `ERROR`, `FATAL` or `PANIC` line but possibly one or two `FATAL: the database system is starting up` (a probe that came
too early); 4.1 `Latest row: 18 cbr rates true; the highest migration in <B>: V18`; 4.2 `Pages: 5 of 5`; 4.3 `The same
numbers`; 4.4 an after-dump, restored by **17.12**, `PASS`; 5 the summary and `Left for you: … deploy/deploy.sh finish`.
**A FAILED line: stop, don't run `finish`, send the output to the PM; it prints the way back written out (the same as the
last block of this checklist). Nothing is rolled back by the script (D-946).**

**B2. On the laptop: the end-to-end suite** against production on 17.12, from a clean checkout of B, as in step A2:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout <B> && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s'
```

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

Paste the summary: `Commit:` B `(clean tree)`, 19 passed, `new-family` skipped, `cleanup passed`, 0 password hits,
`Result: PASSED`. If any spec fails, or the cleanup does: don't run the suite again and don't run `finish`; send the whole
summary to the PM, who decides (D-58, D-59).

**B3. On the server: finish**, only after step B2, alone in its block; `yes` to both only if B2's summary says `Result: PASSED`.

```bash
# On the server: only after the end-to-end suite of step B2 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

**B4. On the server: verify OPS-6, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify OPS-6
```

You should see `verify OPS-6 at <B's 7 characters> …: OK`, `finance-tracker-postgres was created from:
postgres:17.12@sha256:0d938e97…`, `Server: PostgreSQL 17.12 (Debian 17.12-1.pgdg13+1)`, the images "the recorded image", the
pages 5 of 5, `OPS-6.expected`'s 18 lines with no index line, and the numbers as the run printed them. **The next ordinary
`deploy.sh run` needs no flag**: `run` accepts a postgres image line that the running container already has, and only
that (D-954). From OPS-6's deploy on, step 12's 12.1 and 12.10 use `verify OPS-6`, and 12.11 checks out `last-good`'s
commit (the first commit of the next batch records this, D-867).

**B5. On the server, read only: one more dump and its restore test by 17.12** (`db-image` did one; this is a second, a
day later or now, as the PM wishes).

```bash
# On the server (read only but for the dump pg-backup writes)
cd /opt/finance-tracker && systemctl start pg-backup@finance.service && cat /var/backups/pg/finance/last-success && pg-restore-test finance
```

You should see `last_success=` a time just now, and `pg-restore-test finance` ending `PASS` with `Image: postgres:17.12@sha256:0d938e97…`.

### Part C: the old images (D-948)

**Superseded by OPS-6b's checklist:** its C2 and C3 named `postgres:16.15` and `caddy:2.11.4`, which the host doesn't have. Don't run this part.

Not removed by any script. **Only after part B passed**, and never `docker image prune -a`, `docker system prune` or any
prune on this host (CLAUDE.md). Kept: `postgres:17.11` (the way back of part B, D-947), the previous api and web tags and
every image a container uses.

**C1. On the server, read only: what is there and what uses it.**

```bash
# On the server (read only)
cd /opt/finance-tracker && {
docker system df
docker image ls --digests
docker ps -a --format '{{.Names}} {{.Image}} {{.Status}}'
docker inspect -f '{{.Name}} {{.Config.Image}} {{.Image}}' $(docker ps -aq)
docker image ls --filter dangling=true --digests
df -h /
}
```

Send the output to the PM, who checks it before C2: `quay.io/keycloak/keycloak:26.7`, `postgres:16.15`, `caddy:2.11.4` and
`hello-world` are used by no container (the auth stack runs 26.8.2, 16.16 and 2.11.9); the untagged postgres and
keycloak images are used by none either, and their IDs are what the PM puts into C3.

**C2. On the server: remove the old tags**, one command per image, written in full; each fails by itself, harmlessly,
if a container still uses it.

```bash
# On the server (removes exactly these tags; nothing is pruned)
cd /opt/finance-tracker && {
docker image rm quay.io/keycloak/keycloak:26.7
docker image rm postgres:16.15
docker image rm caddy:2.11.4
docker image rm hello-world
}
```

**C3. On the server: the untagged images**, only the IDs the PM filled in from C1 (`<ID1>` and `<ID2>` are replaced by the
PM with the IDs `docker image ls` printed for the untagged postgres and keycloak images no container uses; pasted as they
are, bash reads them as redirections and runs nothing).

```bash
# On the server (removes exactly these image IDs; the PM fills them in from C1)
cd /opt/finance-tracker && {
docker image rm <ID1>
docker image rm <ID2>
}
```

**C4. On the server, read only: the disk after.**

```bash
# On the server (read only)
cd /opt/finance-tracker && { docker system df; docker image ls --digests; df -h /; }
```

You should see about 1.6 GB less in `docker system df`'s images and more free space in `df`; `postgres:17.11`, `postgres:17.12`,
the api and web tags and the auth stack's three images (`postgres:16.16`, `caddy:2.11.9`, `keycloak:26.8.2`) all still
listed. Paste the before and after.

**CI on Ubuntu 26.04 (D-44, D-124)**, last, on B deployed and finished: Actions → "CI on Ubuntu 26.04" → "Run workflow" on
`main`, exactly once; then the read-only block of OPS-5's step B7 with `M=<B>`.

### The rollback (last, only for a failed upgrade of part B)

```bash
# On the server: ONLY FOR A FAILED UPGRADE (part B), at any hour, one line at a time; type A's hash where <A> stands
cd /opt/finance-tracker && git checkout --detach <A>
cd /opt/finance-tracker/deploy/app && docker compose up -d --no-deps postgres
docker inspect -f '{{.Config.Image}}' finance-tracker-postgres
cd /opt/finance-tracker/deploy/app && docker compose exec -T postgres psql -X -At -U finance_checks -d finance -c "SELECT version()" </dev/null
cd /opt/finance-tracker && deploy/deploy.sh verify OPS-6
```

The first line puts the compose file of A (the old pin) back in the clone, the second recreates `postgres` alone on the
same volume (never `down`, never the volume), the third must print `postgres:17.11@sha256:d74eeac9…` and the fourth
`PostgreSQL 17.11`. The old image is on the host (D-947). The clone is then detached at A while `main` stays at B: tell the
PM before anything else runs (`deploy.sh run` refuses a `main` whose postgres line the running container doesn't have). If
the container does not start, or its data directory is unreadable: this runbook's "Restore from a backup", from the
before-dump of the run (`/var/lib/finance-deploy/runs/<the run's folder>/finance-….dump`, mode 600, SHA-256 in its `meta`).

## OPS-5's deploy checklist with the suite

**Commits to deploy.** auth_server: `b809f9d09e7f340ff34782db4488008adfebc786` (A, "OPS-5: Postgres 16.16 and Caddy 2.11.9"),
on `4c652fa9e3fe0933864b7c546682fdd28a3f5761` ("OPS-5-doc: OPS-4's deploy recorded") on
`3c7b6bab43b3a4a906573640e1b426d6b7943ed9` (OPS-4, what the auth server runs). finance: `<M>`, OPS-5's second commit, on
`54c9a3e5469df23ae81143de37ccd4f2882eccc1` (its first: OPS-4's deploy recorded, D-936 and D-937) on
`5edec79fbe4c092dac8e74b1e58402c15219b8df` (OPS-4) on `7fae5223d89babb92db4987d1cf35a7b9d885fb4` (BATCH-1, what
production runs); the commit the PM names in full once OPS-5 is accepted. M holds this checklist, so it can't name M's
hash itself: type M's full hash (40 characters) where a block says `<M>` before pasting it (D-226); pasted as it is,
bash reads `<M>` as a redirection and runs nothing of the line. Both repositories are on `origin/main` before step A0:
the owner pushes them after the agent's report (D-867, D-878). **Stage:** `OPS-5` (D-936 to D-944;
`deploy/checks/OPS-5.sql` and `OPS-5.expected`: BATCH-1's 18 lines, the schema of V18 and invariants, equal on a database
Flyway migrated to V18 and on the restored dump of 2026-11-16). **State expected: production runs BATCH-1 (`7fae522`) on
V18, the family switch on, the auth stack on `3c7b6ba` (Keycloak 26.8.2, Postgres 16.15, Caddy 2.11.4), Docker 29.10.0.**

**The gate (the PM's):** the owner's `pg-restore-test finance` on a **fresh** dump printed `PASS` (OPS-4's step 12 had run
it against the morning's dump and failed, D-942). Without that `PASS` nothing below starts; step A4 repeats it.

**What this deploys, in two parts, each its own run (D-943).** **Part A, the auth window (D-936, D-938):** Postgres
16.15 to 16.16 and Caddy 2.11.4 to 2.11.9, by `sync.sh` of auth_server's A (one file changes: `deploy/docker-compose.yml`,
the two image lines). **Part B, the finance deploy (D-940, D-941):** `deploy.sh run <M> OPS-5`: no migration, no change of
the application (the commits from `7fae522` to M are documents, the deploy scripts and their tests, and one local e2e
script); the scripts gain step 3.7 (the build cache's bound), the command `prune-cache` and `verify`'s comparison of the
numbers with the last run's. **Part B starts only when part A's checks passed.** Postgres 17.12 for the app's database is
rehearsed and **not** deployed (D-939). **The switch:** on before, during and after. **The auth server's Keycloak:**
unchanged (26.8.2).

**The downtime of part A.** `sync.sh`'s `docker compose up -d` recreates `postgres` and `caddy`, and may recreate
`keycloak` too (it depends on `postgres`; not tried: see D-938). Rehearsed on the laptop (D-938): the database container
replaced in 1.1 s with Keycloak running, which kept answering. Expect on the server: the database away for a few seconds
(sign-in and the app's refreshes fail for that long); **both sites unreachable for a few seconds** while `caddy` is
replaced (its certificates are in the `caddy_data` volume; no new certificate is requested); if `keycloak` is recreated
as well, sign-in is down for 30 to 90 s as in OPS-4. The external monitors (UptimeRobot every 5 minutes, GitHub's every
few hours) may email a failure; sessions already signed in continue. **What changes at the edge** (D-938, by the notes of
Caddy 2.11.6 to 2.11.9, rehearsed): a request with an invalid or dots-only `Host` gets 400 (it got 200 and an empty
body); a POST over 20 MiB gets 413 at once; every request with a valid host answers as before. **The rollback of part A**
is the old compose file put back and `docker compose up -d` (step A10): no restore, the data directory of a minor release
is read by both versions, as rehearsed in both directions. **The rollback of part B** is `deploy/rollback.sh 7fae522`
(images only, the same V18 schema, no condition). **The time (D-125):** no step between 03:30 and 04:30 UTC (the host
may reboot by itself), not across the nightly dumps at about 02:30Z and not while Hetzner's backup of the server runs
(about 10:49Z: keep 10:30Z to 11:30Z free); the PM proposes 13:00Z to 15:00Z; the rollbacks are the exception. This
checklist is for this deploy only.

Rules for every block (CLAUDE.md, "Deploy checklists" and "Production safety"; auth_server's CLAUDE.md): paste one block at a
time, and the next only once the shell prompt (`root@auth-1:…#` on the server, yours on the laptop) has returned. A server
block starts with `cd /opt/finance-tracker &&`, or is wrapped in `cd /opt/finance-tracker && {` … `}`; where it needs
`/opt/auth` its first line is `cd /opt/finance-tracker && cd /opt/auth && {`, so that pasted on the laptop, where neither
folder exists, none of it runs. A laptop block starts with `cd ~/dev/finance-tracker &&`, `cd ~/dev/finance-tracker/e2e &&`
or `cd ~/dev/auth_server &&`, or is wrapped likewise (D-330, D-334). Every server command is written out; nothing is piped
into a remote shell and no variable is filled from a file: a name printed by one step is typed into the next by hand
(`<TS>`, replace it with nothing else before pasting). A command that asks a question (`sync.sh`, `deploy.sh run`,
`finish`, `e2e:prod`, `rollback.sh`) is alone in its block; type its answer, never paste it. Every laptop git command that
can page runs as `git --no-pager`, and a dirty tree stops a chain (D-127). A read-only `apt list` ends with `| cat`, and
a restore test is preceded by a fresh dump (D-942). Each step closes with its output pasted (D-222). Don't start "CI on
Ubuntu 26.04" before step B7.

What runs and why:

- `sync.sh` copies auth_server's `deploy/`: exactly one file changes, `docker-compose.yml`, and in it only the `postgres`
  and `caddy` image lines (`postgres:16.15@sha256:a3b7f434…` to `16.16@sha256:dd2bf3ce…`, `caddy:2.11.4@sha256:14a9c00d…`
  to `2.11.9@sha256:4e2425f6…`). The Caddyfile and the themes don't change.
- Part B's `run` is the clone's script, `7fae522`'s: it knows no step 3.7 and no `prune-cache`, and its `verify` prints the
  numbers without comparing them. The merge brings the new script; it takes effect from the next command (D-940, like
  `numbers.sql`). That is why step B6 runs `prune-cache` by hand once `finish` has passed.
- Step 1.3 of `run` lists the commits from `7fae522` to M: `5edec79` (OPS-4), `54c9a3e` (OPS-5's first) and M, three,
  fewer if the clone was pulled since; `Migrations added: none`; under `deploy/`: `RUNBOOK.md`, `checks/OPS-5.expected`,
  `checks/OPS-5.sql`, `deploy.sh`, `tests/mutate.sh`, `tests/run.sh` and `tests/stubs/docker`. `finance.caddy`, the postgres
  service and `pg-backup/finance.conf` don't change; `numbers.sql` doesn't either.
- The Flyway line (D-519): the api's own start printed `Schema "app" is up to date. No migration necessary.`
  (the Docker upgrade of OPS-4 restarted it at 16:33Z), so the same line is expected, never `Successfully applied`.
- Both images are likely built from cache with the same content (D-711): the build contexts don't change. Either outcome
  is fine; the scripts compare by content.
- The 24 numbers: the baseline of OPS-4's row of "Deployed revisions" (2026-11-16 16:32Z, `entries=43029` and the rest),
  not BATCH-1's own row; your own use of the app since may have changed some (D-941): say so, it is not a stop.

### Part A: the auth window

**A0. On the laptop, read only: where things stand.** Type M.

```bash
# On the laptop
cd ~/dev/finance-tracker && {
M=<M>; A=b809f9d09e7f340ff34782db4488008adfebc786
git fetch origin
git --no-pager log -1 --format='finance HEAD %H %s'
git --no-pager log -1 --format='finance origin/main %H' origin/main
git --no-pager log --oneline 7fae5223d89babb92db4987d1cf35a7b9d885fb4..HEAD
test "$(git rev-parse HEAD)" = "$M" && echo HEAD-IS-M
git merge-base --is-ancestor "$M" origin/main && echo PUSHED || echo NOT-PUSHED
test -z "$(git status --porcelain)" && echo FINANCE-CLEAN
cd ~/dev/auth_server && git fetch origin
git --no-pager log -1 --format='auth HEAD %H %s'
git --no-pager log -1 --format='auth origin/main %H' origin/main
git --no-pager log --oneline 3c7b6bab43b3a4a906573640e1b426d6b7943ed9..HEAD
test "$(git rev-parse HEAD)" = "$A" && echo AUTH-IS-A
git merge-base --is-ancestor "$A" origin/main && echo AUTH-PUSHED || echo AUTH-NOT-PUSHED
test -z "$(git status --porcelain)" && echo AUTH-CLEAN
}
```

You should see finance `HEAD` M with OPS-5's subject, `origin/main` M, the three commits since `7fae522`, `HEAD-IS-M`,
`PUSHED`, `FINANCE-CLEAN`; auth `HEAD` A with its subject, `origin/main` A, the two commits since `3c7b6ba` (the
documents commit and A), `AUTH-IS-A`, `AUTH-PUSHED`, `AUTH-CLEAN`. Anything else: stop. `NOT-PUSHED` or `AUTH-NOT-PUSHED`:
the owner pushes both repositories first (D-867).

**A1. On the server: the pre-flight, read only.** Send its whole output to the PM before going on.

```bash
# On the server (read only)
cd /opt/finance-tracker && cd /opt/auth && {
date -u '+Now: %Y-%m-%dT%H:%M:%SZ'
echo "Scheduled shutdown: $(cat /run/systemd/shutdown/scheduled 2>&1)"
echo "Reboot required: $(cat /var/run/reboot-required 2>&1)"
echo "auth deployed: $(cat /opt/auth/.deployed-revision)"; ls -1 /root/auth-sync-backups | tail -n 2
docker version -f 'Docker server {{.Server.Version}}, {{.Server.Os}}/{{.Server.Arch}}'
for c in auth-postgres-1 auth-keycloak-1 auth-caddy-1; do docker inspect -f '{{.Name}} {{.Config.Image}} {{.State.Status}} {{if .State.Health}}{{.State.Health.Status}}{{end}} started {{.State.StartedAt}}' "$c"; done
docker compose ps
apt list --upgradable 2>/dev/null | cat
echo "auth last-success: $(cat /var/backups/pg/auth/last-success)"; echo "finance last-success: $(cat /var/backups/pg/finance/last-success)"
docker compose exec -T postgres psql -X -U keycloak -d keycloak -At -c "select version from migration_model order by update_time" </dev/null
}
```

You should see `Now:` outside the windows above, and no scheduled shutdown within 2 hours (a nearer one: wait); `Docker
server 29.10.0, linux/amd64`; `auth deployed: 3c7b6ba… 20261116T161042Z` and the newest sync backups `20261115T103055Z`
and `20261116T161042Z`; the three containers running, `postgres` on `postgres:16.15@sha256:a3b7f434…`, `keycloak` on
`26.8.2@sha256:c68e286c…`, `caddy` on `caddy:2.11.4@sha256:14a9c00d…`, `postgres` and `keycloak` healthy, all started
2026-11-16T16:33Z (the daemon's restart of OPS-4's step 12) or later (a reboot; say so); `apt list` with whatever Ubuntu
had phased (`distro-info`, `software-properties`: not part of this deploy); the last-success lines of the nightly dumps;
`26.7.4` and `26.8.2` ending `migration_model`. Anything else: stop and tell the PM.

**A1b. On the server: the disk's measurement (D-848, D-944), read only.** Send its output to the PM too.

```bash
# On the server (read only)
cd /opt/finance-tracker && {
date -u '+Disk measured: %Y-%m-%dT%H:%M:%SZ'
df -h / /var/lib/docker
du -xsh /var/lib/docker /var/lib/containerd /var/log /var/backups/pg /var/lib/finance-deploy /root/auth-sync-backups /opt 2>&1
journalctl --disk-usage
docker system df
docker image ls --format '{{.Repository}}:{{.Tag}} {{.Size}}' | sort
echo "build cache records: $(docker buildx du | grep -cE ' (true|false) ')"
docker buildx du | tail -n 4
docker buildx du --filter type=exec.cachemount
for h in 72 168 336; do echo "records last used more than ${h}h ago: $(docker buildx du --filter until=${h}h | grep -cE ' (true|false) ')"; done
docker builder prune --help | head -n 30
}
```

What each answer decides (D-944): `df -h /` (15 GB free of 38 GB on 2026-11-16) is the figure to improve. `du` says where the
space is (`/var/lib/containerd` holds the images and BuildKit's cache in this image store); the largest of the
folders is the cause, and if it is not the Docker ones, the build cache isn't the problem and the PM decides what next.
`docker system df` (the build cache's 13.63 GB with 12.83 GB reclaimable on 2026-11-16, images 2.8 GB) and `docker buildx
du | tail -n 4` (Private, Shared, Reclaimable, Total) give the cache's share; the mount `exec.cachemount` is the
Maven cache (one record; hundreds of MB expected, not growing per deploy); the counts of records last used more than 72,
168 and 336 hours ago say how much the bound (72 h) frees: **the hypothesis holds if most records are older than 72 h and
the Maven cache is small beside the total**. The help text must list `--filter`, `--reserved-space` and `--force` (else the
PM changes step 3.7's flags before part B). Nothing is changed.

**A2. On the server: the images, pulled by digest before the downtime.**

```bash
# On the server (pulls two images)
cd /opt/finance-tracker && docker pull postgres:16.16@sha256:dd2bf3ce2dc83a81674cf7f217fcfd8a5009a4b325dda5b843bfee82a06cff6f && docker pull caddy:2.11.9@sha256:4e2425f6009577e7c651010f16679c28f7d12df3e7b1914f941a7a3370746b3c && docker image inspect postgres:16.16@sha256:dd2bf3ce2dc83a81674cf7f217fcfd8a5009a4b325dda5b843bfee82a06cff6f caddy:2.11.9@sha256:4e2425f6009577e7c651010f16679c28f7d12df3e7b1914f941a7a3370746b3c --format '{{.Id}} {{.Size}} {{json .RepoDigests}}' && df -h /
```

You should see `Digest: sha256:dd2bf3ce…` and `Digest: sha256:4e2425f6…` (each `Status: Downloaded newer image …` or
`Image is up to date`), the digests in `RepoDigests`, and the free space still above 12 GB. A different digest: stop.

**A3. On the server: the dumps and the gate (D-942).** A fresh dump of each database, then each restore test, alone in its
block.

```bash
# On the server
cd /opt/finance-tracker && { systemctl start pg-backup@auth.service; echo "auth exit $?"; cat /var/backups/pg/auth/last-success; systemctl start pg-backup@finance.service; echo "finance exit $?"; cat /var/backups/pg/finance/last-success; ls -l /var/backups/pg/auth | tail -n 2; ls -l /var/backups/pg/finance | tail -n 2; }
```

You should see `auth exit 0` and `finance exit 0`, both `last-success` within a minute of now, and the two new dumps listed
last. Then, alone, `cd /opt/finance-tracker && pg-restore-test auth`, then, alone, `cd /opt/finance-tracker && pg-restore-test finance`:
each restores the newest dump in a throwaway container and prints `PASS` (the finance one against the dump just made, not
the morning's). `FAIL`: stop, nothing was changed, send the output to the PM.

**A4. On the laptop: `sync.sh --dry-run`, read only.**

```bash
# On the laptop
cd ~/dev/auth_server && git --no-pager log -1 --format='%H %s' && deploy/sync.sh --dry-run
```

You should see A; `== Dry run: root@2.28.108.199:/opt/auth (revision b809f9d)` (no `-dirty`); **exactly one file,
`docker-compose.yml`**, with the diff of two image lines (`postgres:16.15@sha256:a3b7f434…` to `16.16@sha256:dd2bf3ce…`
and `caddy:2.11.4@sha256:14a9c00d…` to `2.11.9@sha256:4e2425f6…`) and nothing else; `== Checking docker-compose.yml
against the server's .env` `OK`; the Caddyfile validated (Caddy's warning on `srv1` as before). Any other file, or a
failed check: stop.

**A5. On the laptop: `sync.sh`**, alone in its block, inside the window above; type `y` at its question.

```bash
# On the laptop
cd ~/dev/auth_server && deploy/sync.sh
```

You should see the dry run again, the question, `== Copying (replaced files go to /root/auth-sync-backups/<UTC time>/)`
(**note that time** as `<TS>`, `YYYYMMDDTHHMMSSZ`: step A10 needs it), `docker compose up -d` recreating
`auth-postgres-1` and `auth-caddy-1` and, perhaps, `auth-keycloak-1` (say which), the three services up and `✅ All 3
services are up. Deployed revision b809f9d.` Not healthy after 300 s: stop, send the output to the PM, who decides on
step A10.

**A6. On the server: the window's lines, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && cd /opt/auth && {
date -u '+Now: %Y-%m-%dT%H:%M:%SZ'
echo "auth deployed: $(cat /opt/auth/.deployed-revision)"
docker compose ps
for c in auth-postgres-1 auth-keycloak-1 auth-caddy-1; do docker inspect -f '{{.Name}} {{.Config.Image}} {{.State.Status}} {{if .State.Health}}{{.State.Health.Status}}{{end}} started {{.State.StartedAt}}' "$c"; done
docker compose exec -T postgres postgres --version </dev/null
docker compose exec -T caddy caddy version </dev/null
docker compose exec -T postgres psql -X -U keycloak -d keycloak -At -c "select version from migration_model order by update_time" </dev/null
echo "postgres ERROR, FATAL or PANIC lines since 20m:"; docker compose logs --since 20m postgres | grep -E 'ERROR|FATAL|PANIC' | cut -c1-200 | tail -n 8
echo "caddy error lines since 20m: $(docker compose logs --since 20m caddy | grep -c '"level":"error"')"
echo "caddy certificate requests since 20m: $(docker compose logs --since 20m caddy | grep -ciE 'obtaining|certificate obtained')"
echo "keycloak ERROR lines since 20m: $(docker compose logs --since 20m keycloak | grep -c ' ERROR ')"
}
```

You should see `auth deployed: b809f9d… <TS>`; `postgres` on `postgres:16.16@sha256:dd2bf3ce…` and `caddy` on
`caddy:2.11.9@sha256:4e2425f6…`, both started at about step A5's time, `healthy` for `postgres`; `keycloak` on 26.8.2,
healthy, started either as before (not recreated) or at step A5's time (recreated); `postgres (PostgreSQL) 16.16 (Debian
16.16-…)`; `Caddy v2.11.9`; `26.7.4` and `26.8.2` still ending `migration_model`; the postgres lines: a few `FATAL: the
database system is starting up` from the health check at the recreate are expected, nothing else; `caddy error lines: 0`;
`caddy certificate requests: 0` (the certificates were kept in `caddy_data`; a nonzero count: send the lines to the PM);
`keycloak ERROR lines: 0`. An `ERROR` or a version missing: send the output to the PM before anything else.

**A7. On the laptop: the smoke test, the sign-in page, the monitor and the new edge's answer.**

```bash
# On the laptop
cd ~/dev/auth_server && deploy/smoke-test.sh
```

You should see `== Summary: 11 ok, 0 fail ==`. Then:

```bash
# On the laptop
cd ~/dev/finance-tracker && .github/scripts/monitor.sh && curl -sS -o /dev/null -w 'valid host: %{http_code}\n' https://app.finance-nl.com/ && curl -sS -o /dev/null -w 'invalid host: %{http_code}\n' -H 'Host: ..' https://auth.finance-nl.com/ && curl -s 'https://auth.finance-nl.com/realms/myapps/protocol/openid-connect/auth?client_id=finance-tracker&redirect_uri=https%3A%2F%2Fapp.finance-nl.com%2Flogin%2Foauth2%2Fcode%2Fkeycloak&response_type=code&scope=openid&state=x&nonce=y' | grep -oE '<title>[^<]*</title>|login-3.css|id="social-(github|google)"' | sort -u
```

You should see the monitor's four checks `ok` and `Every check passed.`; `valid host: 200`; `invalid host: 400` (Caddy
2.11.4 would have answered 200: this proves the new edge is the one answering); and `<title>Sign in to Finance
Tracker</title>`, `login-3.css`, `id="social-github"` and `id="social-google"`. Anything else: stop and send it to the
PM.

**A8. By the owner, by hand, in a private window** (the suite isn't run here: it runs once, after part B). Sign in at
https://app.finance-nl.com with Google and paste the text of the page's heading and the line in the header that names you.
It proves Caddy 2.11.9, Keycloak on Postgres 16.16, Google's round trip and the app's callback.

**A9. On the server: `verify`, read only, and the dumps of the new version.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify BATCH-1
```

You should see `verify BATCH-1 at 7fae522 …: OK`: api and web healthy and "the recorded image" (the app wasn't touched), the
pages 5 of 5 (through the new Caddy), Flyway V18, the D-25 line "on", `BATCH-1.expected`'s 18 lines and the 24 numbers
(OPS-4's baseline, or yours: say if they differ). Then, one at a time, alone in their blocks:
`cd /opt/finance-tracker && systemctl start pg-backup@auth.service` and `cd /opt/finance-tracker && pg-restore-test auth`
(`PASS`: a dump taken by Postgres 16.16 restores and its checks match production). **Part B starts only now.**

**A10. Last for part A, only for a failed window: the rollback**, at any hour, alone in its block; the PM fills `<TS>` (step
A5's time) in. It puts the old compose file back and recreates `postgres` and `caddy` (and `keycloak` if compose wants) on
the old images; no restore: a minor release's data directory is read by both versions. If the database misbehaves
afterwards, the dump of step A3 is the last resort (auth_server's PRODUCTION.md, "Restore production from a dump").

```bash
# On the server: ONLY for a failed window of part A (OPS-5). Puts Postgres 16.15 and Caddy 2.11.4 back.
cd /opt/finance-tracker && cd /opt/auth && {
cp /root/auth-sync-backups/<TS>/docker-compose.yml /opt/auth/docker-compose.yml &&
docker compose up -d &&
docker compose ps
}
```

You should see `postgres` and `caddy` recreated on `16.15@sha256:a3b7f434…` and `2.11.4@sha256:14a9c00d…`, `healthy`, then
on the laptop `deploy/smoke-test.sh` (`11 ok, 0 fail`). auth_server's `deploy/docker-compose.yml` in git still names the
new pins: until it is put back and `sync.sh` run, a later `sync.sh` would swap again, so say so to the PM.

### Part B: the finance deploy

**B0. On the laptop: CI on M**, read only, once the jobs have had time to finish (about fifteen minutes after the push).
The runs with their jobs; type M:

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

You should see `CI`, `push`, once, on `main`, attempt 1, `completed success` with its five jobs `Backend`, `Frontend`, `Web
image`, `Deploy scripts` and `Dependency updates`, `completed success`; and none or some `Monitor` runs (D-280). No "CI
on Ubuntu 26.04" run. Then the check runs:

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && curl -fsS -H 'Accept: application/vnd.github+json' "https://api.github.com/repos/sergeyzoloto/finance-tracker/commits/$M/check-runs?per_page=100" | python3 -c 'import json, sys; d = json.load(sys.stdin); print(d["total_count"], "check runs"); [print(r["name"], r["status"], r["conclusion"]) for r in d["check_runs"]]'
```

You should see 5 plus the number of `Monitor` runs, the five names once each, each `completed success`. A failure of
`Backend` or `Deploy scripts` is a real fault: stop. A failure only of a Frontend job may be re-run once (D-94). Anything
else: stop.

**B1. On the server: the pre-flight, read only.** Send its whole output to the PM before going on.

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
df -h /
docker system df
}
```

You should see:

- `Now:` outside 03:30 to 04:30 UTC (D-125); `Scheduled shutdown:` `No such file or directory`, or a reboot at least 2 hours after
  you start step B2 (D-131); `Reboot required:` either answer, neither a stop by itself.
- `Docker server 29.10.0, linux/amd64`; `Image store: [["driver-type","io.containerd.snapshotter.v1"]]`.
- `Clone: 7fae5223d89babb92db4987d1cf35a7b9d885fb4 …` (BATCH-1b's subject; or a later documents commit if the clone was
  pulled since: say so); `git status --short` printing **nothing**; `previous file:` the commit BATCH-1's run replaced
  (`3a59219300bf150ee6eb68a9e41edfd757e7e460`; another one: say so).
- `last-good`, `contents` and the history as BATCH-1's `finish` left them (`commit=7fae522…`, `finish=passed
  2026-11-16T13:12:17Z`, the newest history lines BATCH-1's `run` and `finish`). Both containers on BATCH-1's images, started by
  the daemon's restart of 2026-11-16T16:33Z or later (say which). D-519: send the images as printed. A history ending with
  anything but a passed BATCH-1 `finish`: stop.
- The api's start: `Schema "app" is up to date. No migration necessary.`, the D-25 line "on", `Started
  FinanceTrackerApplication`; `1`; `600 root`.
- `df -h /` and `docker system df` as the record of the disk before part B (part A's pull took a little).

If anything differs, stop and send it to the PM.

**B2. On the server: the deploy**, alone in its block, inside the window above; type M's 7 characters at the confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> OPS-5
```

It prints:

- 1.1: `Scheduled shutdown: none (…)` (or a reboot at least 2 hours away). 1.2: `HEAD: 7fae522 …`, `Last good deploy:
  7fae522 … (deploy)`, status `good`, both images "the recorded image", the read-only role's line.
- 1.3: the commits from `7fae522` to M (`5edec79`, `54c9a3e` and M); `Migrations added: none`; under `deploy/`: the files
  above. 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 5 check runs, every one completed with success
  (…)`. 1.6: the OPS-5 files. 1.7: the 24 numbers. 1.8: a fresh dump, `PASS`; note its name.
- 2: `Deploy <M's 7 characters> (<its subject>), stage OPS-5, over 7fae522.`; type the 7 characters.
- 3.1: `Fast-forward`. 3.2: BATCH-1's images kept as `:7fae5223d89babb92db4987d1cf35a7b9d885fb4` and `:previous`. 3.3: both built
  (from cache; a new content or the same one). 3.4: both recreated or not, as the contents say. 3.5: `api: healthy, web:
  healthy`. 3.6: `Pages: 5 of 5 as expected`. **No step 3.7: this run is the old script's (D-943).**
- 4.1: `Schema "app" is up to date. No migration necessary.`, `Latest row: 18 cbr rates true; the highest migration in <M>: V18`.
  4.2: the D-25 line "on". 4.3: `The same numbers`. 4.4: `OPS-5.expected`'s 18 lines. 4.5: `finance.conf: not installed
  (unchanged)`. 4.6: an after-dump, `PASS`.
- 5: the summary, then `Left for you: … deploy/deploy.sh finish`: here, after step B3.

A FAILED line: stop, send it to the PM; it prints the rollback command, which isn't run (step B8).

**B3. On the laptop: the end-to-end suite against production** (D-51, D-56), once, for both parts: it signs in through
Keycloak on 16.16, behind Caddy 2.11.9, and runs the app's specs. Not between 03:30 and 04:30 UTC, from a clean checkout of M:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout main && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s'
```

You should see M in full. Then the suite, alone in its block. Read its banner (https://app.finance-nl.com, `e2e-a`,
`e2e-b`, `E2E_FAMILY: on`, M and "clean tree"), then type `E2E PROD` after the question.

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

Paste its summary, from `===== E2E summary =====` to `=======================`. You should see `Commit:` M `(clean tree)`,
`E2E_FAMILY: on`, every spec as in BATCH-1's run passed (19; `new-family` skipped, D-163), `cleanup passed`, `Password search
over the artifacts: 0 hits`, `Result: PASSED`.

If any spec fails, or the cleanup does: don't run the suite again and don't run `finish`; send the whole summary to the PM,
who decides (D-58, D-59). Nothing is left to check by hand for part B: the application's code is BATCH-1's (part A's
sign-in with Google was step A8).

**B4. On the server: finish**, only after step B3, alone in its block; `yes` to both only if step B3's summary says
`Result: PASSED` with 0 password hits; otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step B3 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the
deploy", the images and "Done". After `no`: `NOT PASSED: …`, exit status 3.

**B5. On the server: verify OPS-5, read only**, with the new script (`finish` has brought it).

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify OPS-5
```

You should see `verify OPS-5 at <M's 7 characters> …: OK`, both images "the recorded image", the pages 5 of 5, Flyway V18, the
D-25 line "on", `OPS-5.expected`'s 18 lines, the 24 numbers and, new (D-941), `Compared with the numbers after
<this deploy's run folder>: same as the last run` (a user's own use since the deploy would list `key: was X, now Y`: not a
fault). From OPS-5's deploy on, step 12's 12.1 and 12.10 use `verify OPS-5`, and 12.11 checks out M (the first commit of
the next batch records this, D-867).

**B6. On the server: the build cache's bound once by hand (D-940)**, now that the clone has the new script; alone in its
block; it asks nothing.

```bash
# On the server (prunes the build cache only)
cd /opt/finance-tracker && { df -h /; docker system df; deploy/deploy.sh prune-cache; df -h /; docker system df; docker buildx du | tail -n 4; }
```

You should see `prune-cache at …`, `Tools present: …`, `Disk before:` with the used and free space, `Build cache: pruned (used
more than 72h ago, 3GB kept): Total: <size>` (the reclaimed size), `Disk after:` with more free space, `prune-cache: done`,
and `docker system df` with the build cache's size down towards 3 GB plus whatever was used in the last 72 hours
(BATCH-1's and this deploy's builds stay). A `WARNING: the build cache wasn't pruned` and exit status 1: send the output to
the PM, nothing else was changed (the flags of step A1b's help text decide). Paste both `df` lines: they and
step A1b's numbers are what D-944's hypothesis is judged on. From the next deploy on, `run` does this itself at its step
3.7 and prints `Build cache: pruned …`.

**B7. CI on Ubuntu 26.04 (D-44, D-124)**, last, only now, on M deployed and finished: Actions → "CI on Ubuntu 26.04" → "Run
workflow" on `main`, exactly once (D-60 if `main` has moved past M). Then, read only, type M:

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

You should see `1 runs`, `workflow_dispatch main attempt 1 completed success`, and Backend, Frontend, Web image and Deploy
scripts each `completed success`.

**B8. Last, only for a failed deploy of part B: the rollback**, at any hour, alone in its block; type `ROLLBACK 7fae522` at
its question. Images only: BATCH-1's code runs on the same V18 schema, so no database step comes first. A scheduled shutdown
is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy of OPS-5 (part B)
cd /opt/finance-tracker && deploy/rollback.sh 7fae522
```

You should see step 2 `Target: 7fae522 …, the commit HEAD's deploy replaced`; step 4 `Flyway's latest row: 18 cbr rates true;
the target's highest migration: V18` and no condition line; then the question; after the confirmation, the restart of api and
web on BATCH-1's images, their health and the pages 5 of 5 (the summary's wording is `rollback.sh`'s own).

## OPS-4's deploy checklist

**Commits to deploy.** auth_server: `3c7b6bab43b3a4a906573640e1b426d6b7943ed9` (A, "OPS-4: Keycloak 26.8.2, login-3.css
for its provider buttons, D-926's copies described as deleted"), on `8d6bcd21da9bb90351a9e21294e115581a24f1ab`
(UX-19-doc, auth's `origin/main`). finance: `<M>`, OPS-4's second commit, on `0ed597ea27a6efcde060e1d3541d098ddd267a4a`
(its first, D-928) on `7fae5223d89babb92db4987d1cf35a7b9d885fb4` (BATCH-1b, what production runs); the commit the PM
names in full once OPS-4 is accepted. M holds this checklist, so it can't name M's hash itself: type M's full hash (40
characters) where a block says `<M>` before pasting it (D-226); pasted as it is, bash reads `<M>` as a redirection and
runs nothing of the line. **Stage:** `OPS-4` (D-921 to D-935): production's Keycloak goes from 26.7.4 to 26.8.2
(`quay.io/keycloak/keycloak:26.8.2@sha256:c68e286cacd87b942ac1939a0a1481461109d6acd3a57dc496969a319a76bbf0`, the
manifest-list digest `docker pull` printed on the laptop) with the auth host's monthly session (D-925) and D-926's
deletion of two safety copies. **The app is not deployed (D-921):** no `deploy.sh run`, no `finish`; `last-good`
stays `7fae522` and the server's clone stays at `7fae522` (`/root/finance-tracker.previous` `d9cf51f`), the switch on.
What stands in for `finish`: step 9's end-to-end suite and step 10's two checks by the owner, then step 11's
`deploy.sh verify BATCH-1` (read only) and step 13's last look; the record of this deploy is the first commit of the next
batch (D-867). **The suite** (`e2e:prod`, step 9) runs from a clean checkout of M with `E2E_FAMILY=on` (it prints M as its
commit; the app it tests is `7fae522`, whose `e2e/` M changes only by one local script). **Postgres 16.15 and Caddy
2.11.4 keep their pins (D-922).** **The downtime:** Keycloak's recreate by `sync.sh`'s `up -d`. Rehearsed on the laptop
(D-930): the schema migration about 5 s, healthy 22 s after the start (18 to 22 s for every start); on the server's 2
vCPU expect 30 to 90 s. Nobody can sign in meanwhile and the external monitors (UptimeRobot every 5 minutes, GitHub's
every few hours) may email a failure; sessions of the app that are signed in continue (their access tokens last 5
minutes; a refresh that falls into the downtime is retried by the next request). **The rollback of a failed upgrade is
the pre-upgrade dump restored with 26.7.4 (D-924)**, in step 14's order: Keycloak stopped first, then the database
replaced, then 26.7.4 started. Rehearsed (D-930): stop 1.9 s, rename and create 0.1 s, restore 0.7 s, start to healthy
19 s, 21 s in all, and the realm's state afterwards equalled the state before. 26.7.4 does **not** refuse a migrated
database (it only logs "Possibly incorrect state of migration" and runs on a 26.8 schema): never start it on one.
**Registrations and changes made between step 4's dump and a rollback are lost.** **The time (D-125):** no step
between 03:30 and 04:30 UTC (the host may reboot by itself), not across the nightly dumps at about 02:30Z and not
while Hetzner's backup of the server runs (about 10:49Z: keep 10:30Z to 11:30Z free); step 14 is the exception. This
checklist is for this deploy only.

Rules for every block (CLAUDE.md, "Deploy checklists" and "Production safety"; auth_server's CLAUDE.md): paste one
block at a time, and the next only once the shell prompt (`root@auth-1:…#` on the server, yours on the laptop) has
returned. A server block starts with `cd /opt/finance-tracker &&`, or is wrapped in `cd /opt/finance-tracker && {` …
`}`; where it needs `/opt/auth` its first line is `cd /opt/finance-tracker && cd /opt/auth && {`, so that pasted on the
laptop, where neither folder exists, none of it runs. A laptop block starts with `cd ~/dev/finance-tracker &&`, `cd
~/dev/finance-tracker/e2e &&` or `cd ~/dev/auth_server &&`, or is wrapped in `cd ~/dev/auth_server && {` … `}` (D-330,
D-334). Every server command is written out; nothing is piped into a remote shell and no variable is filled from a
file: a name printed by one step is typed into the next by hand (`<DUMP>`, `<TS>`: replace them, with nothing else,
before pasting). A command that asks a question (`sync.sh`, `e2e:prod`) is alone in its block; type its answer, never
paste it. Every laptop git command that can page runs as `git --no-pager`, and a dirty tree stops a chain (D-127). Each
step closes with its output pasted (D-222). Don't start "CI on Ubuntu 26.04" for this deploy: no finance commit is
deployed.

What runs and why:

- `sync.sh` copies `deploy/` of auth_server: five files change, `docker-compose.yml` (the image line),
  `smoke-test.sh` (comments), `themes/finance-tracker/account/theme.properties` (a comment),
  `themes/finance-tracker/login/theme.properties` (names `login-3.css`) and `themes/finance-tracker/login/resources/css/login-3.css`
  (new); `login-2.css` stays on the server, unused, since `sync.sh` never deletes. Only the `keycloak` service's
  definition changes, so `docker compose up -d` recreates `keycloak` alone (it reads the new theme) and `postgres` and
  `caddy` keep running.
- Keycloak's migration is run by the new container's start (27 changesets and the realms' migration to 26.8.0 and 26.8.2);
  it can't migrate back, which is why step 4's dump is the rollback point.
- What 26.8.2 changes for the sign-in (D-931 to D-933, tried in the dev stack): the provider buttons ("Sign in with
  GitHub", "Sign in with Google", drawn by `login-3.css`), "Add to existing account" the primary button, a user who
  exists but never verified their email and links a provider by the email link stays unverified (and is asked to verify),
  the QR code in a box; refresh tokens of the app's online sessions and the smoke test's two answers are unchanged.

**0. On the laptop, read only: where things stand.** Type M.

```bash
# On the laptop
cd ~/dev/finance-tracker && A=3c7b6bab43b3a4a906573640e1b426d6b7943ed9 && M=<M> && git fetch origin && git --no-pager log -1 --format='finance HEAD %H %s' && git --no-pager log -1 --format='finance origin/main %H' origin/main && git --no-pager log --oneline 7fae522..HEAD && test "$(git rev-parse HEAD)" = "$M" && echo "HEAD-IS-M" && test -z "$(git status --porcelain)" && echo "FINANCE-CLEAN" && cd ~/dev/auth_server && git fetch origin && git --no-pager log -1 --format='auth HEAD %H %s' && git --no-pager log -1 --format='auth origin/main %H' origin/main && git --no-pager log --oneline origin/main..main && test "$(git rev-parse HEAD)" = "$A" && echo "AUTH-IS-A" && test -z "$(git status --porcelain)" && echo "AUTH-CLEAN"
```

You should see finance `HEAD` M with OPS-4's subject; `origin/main` M if the owner pushed, else `7fae522…`; the two commits
since `7fae522`; `HEAD-IS-M`, `FINANCE-CLEAN`; auth `HEAD` A with its subject, `origin/main` `8d6bcd21…` before the push
(or A after it), `origin/main..main` A alone before it; `AUTH-IS-A`, `AUTH-CLEAN`. Anything else: stop. The owner pushes
both repositories after the PM's acceptance and before step 1 (D-867).

**1. On the server: the pre-flight, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && cd /opt/auth && {
date -u '+Now: %Y-%m-%dT%H:%M:%SZ'
echo "Scheduled shutdown: $(cat /run/systemd/shutdown/scheduled 2>&1)"
echo "auth deployed: $(cat /opt/auth/.deployed-revision)"; ls -1 /root/auth-sync-backups | tail -n 2
df -h / /var/lib/docker
docker system df
for c in auth-postgres-1 auth-keycloak-1 auth-caddy-1; do docker inspect -f '{{.Name}} {{.Image}} {{.Config.Image}} {{.State.Status}} {{if .State.Health}}{{.State.Health.Status}}{{end}} started {{.State.StartedAt}}' "$c"; done
docker compose ps
cat /var/backups/pg/auth/last-success; ls -1 /var/backups/pg/auth | tail -n 3
docker compose exec -T postgres psql -X -U keycloak -d keycloak -c "select to_char(to_timestamp(event_time/1000) at time zone 'UTC', 'YYYY-MM-DD') as day, coalesce(details_json::json->>'register_method', 'form') as method, count(*) from event_entity where type = 'REGISTER' and realm_id = (select id from realm where name = 'myapps') and event_time > (extract(epoch from now()) - 30*86400) * 1000 group by 1, 2 order by 1, 2" </dev/null
docker compose exec -T postgres psql -X -U keycloak -d keycloak -At -c "select version from migration_model order by update_time" </dev/null
}
```

You should see `Now:` outside the windows above and no scheduled shutdown within 2 hours (a nearer one: wait);
`auth deployed: 8b19e36 20261115T103055Z`; the newest sync backup `20261115T103055Z`; the free space on `/var/lib/docker`
at least 2 GB (the new image is 473 MB uncompressed and the old one stays, D-848); `docker system df` as a record;
the three containers running, `keycloak` and `postgres` healthy, `keycloak` on
`quay.io/keycloak/keycloak:26.7.4@sha256:82a77884…`; `last-success` of tonight's nightly dump (a file of
`auth-2026-11-…T02…Z.dump`); the registrations of the last 30 days as counts per day and method (D-927: no address, no
id; the dump of 2026-11-16 held one `form` registration, on 2026-10-24); and `26.7.4` as the last `migration_model`
row (`26.7.4` alone, or `26.7.0` then `26.7.4`). A burst of registrations from one day: tell the PM before the upgrade.

**2. On the server: the package lists, which changes the lists only.** `apt-get update` rewrites the package lists and
nothing installed; the upgrade itself is step 12's.

```bash
# On the server (changes the package lists only)
cd /opt/finance-tracker && { DEBIAN_FRONTEND=noninteractive apt-get update && apt list --upgradable; }
```

Send the list to the PM. `docker-ce`, `docker-ce-cli`, `containerd.io` or the Docker plugins among them mean step 12
restarts every container of both stacks (about a minute).

**3. On the server: the image, pulled by digest before the downtime.**

```bash
# On the server (pulls one image)
cd /opt/finance-tracker && docker pull quay.io/keycloak/keycloak:26.8.2@sha256:c68e286cacd87b942ac1939a0a1481461109d6acd3a57dc496969a319a76bbf0 && docker image inspect quay.io/keycloak/keycloak:26.8.2@sha256:c68e286cacd87b942ac1939a0a1481461109d6acd3a57dc496969a319a76bbf0 --format '{{.Id}} {{.Size}} {{json .RepoDigests}}' && df -h /var/lib/docker
```

You should see `Digest: sha256:c68e286cacd87b942ac1939a0a1481461109d6acd3a57dc496969a319a76bbf0` and `Status:
Downloaded newer image …` (or `Image is up to date`), a size near 473 million bytes (a number of the store's own for
the containerd store) and the digest in `RepoDigests`. A different digest: stop.

**4. On the server: the rollback point.** A fresh dump of the pre-upgrade database and its restore test.

```bash
# On the server
cd /opt/finance-tracker && { systemctl start pg-backup@auth.service; echo "exit $?"; cat /var/backups/pg/auth/last-success; ls -l /var/backups/pg/auth | tail -n 3; }
```

You should see `exit 0`, `last-success` naming the new dump (its time within a minute) and the dump listed last: note its
name, `auth-YYYY-MM-DDTHHMMZ.dump`, as `<DUMP>` (step 14 needs it). Then, alone:

```bash
# On the server
cd /opt/finance-tracker && pg-restore-test auth
```

You should see the newest dump (the one just written) restored in a throwaway container, its comparison with
production's tables and checks, and `PASS`. `FAIL`: stop, nothing was changed.

**5. On the laptop: `sync.sh --dry-run`, read only.**

```bash
# On the laptop
cd ~/dev/auth_server && git --no-pager log -1 --format='%H %s' && deploy/sync.sh --dry-run
```

You should see A; `== Dry run: root@2.28.108.199:/opt/auth (revision 3c7b6ba)` (no `-dirty`); exactly the five files
above (`docker-compose.yml`, `smoke-test.sh`, the two `theme.properties` and `login-3.css`), and nothing else, with the
diffs (the image line `26.7.4@sha256:82a77884…` to `26.8.2@sha256:c68e286c…`); `== Checking docker-compose.yml against
the server's .env` `OK`; the Caddyfile validated (Caddy's warning on `srv1` as before); and `== Theme: a file under
themes/ would change…`. Any other file, or a failed check: stop.

**6. On the laptop: `sync.sh`**, alone in its block, outside the windows above; type `y` at its question. Sign-in is
unavailable for 30 to 90 s.

```bash
# On the laptop
cd ~/dev/auth_server && deploy/sync.sh
```

You should see the dry run again, the question, `== Copying (replaced files go to /root/auth-sync-backups/<UTC time>/)`
(**note that time** as `<TS>`: step 14 needs it, `YYYYMMDDTHHMMSSZ`), `themes/: files 644, directories 755`, `docker
compose up -d` recreating `auth-keycloak-1` only (`auth-postgres-1` and `auth-caddy-1` `Running`), `== keycloak was
recreated by docker compose up -d: it reads the new theme`, the three services up and `✅ All 3 services are up.
Deployed revision 3c7b6ba.` Not healthy after 300 s: stop, send the output to the PM, who decides on step 14.

**7. On the server: the upgrade's lines, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && cd /opt/auth && {
date -u '+Now: %Y-%m-%dT%H:%M:%SZ'
echo "auth deployed: $(cat /opt/auth/.deployed-revision)"
docker compose ps
docker inspect -f '{{.Config.Image}} started {{.State.StartedAt}}' auth-keycloak-1
docker compose logs --since 20m keycloak | grep -E 'Keycloak 26|Updating database|Migrating older model|migrated realm'
echo "ERROR lines since 20m: $(docker compose logs --since 20m keycloak | grep -c ' ERROR ')"
docker compose exec -T postgres psql -X -U keycloak -d keycloak -At -c "select version from migration_model order by update_time" </dev/null
echo "files not 644: $(find /opt/auth/themes -type f ! -perm 644 | wc -l), directories not 755: $(find /opt/auth/themes -type d ! -perm 755 | wc -l)"
}
```

You should see `auth deployed: 3c7b6ba… <TS>`; `keycloak` on `quay.io/keycloak/keycloak:26.8.2@sha256:c68e286c…`,
healthy, started at about step 6's time, `postgres` and `caddy` not restarted; `Keycloak 26.8.2 on JVM (powered by
Quarkus 3.40.1.1) started`, `Updating database. Using changelog META-INF/jpa-changelog-master.xml`, `Migrating older
model to 26.8.0`, `migrated realm myapps to 26.8.0`, `migrated realm master to 26.8.0`, `Migrating older model to 26.8.2`
and both realms migrated to 26.8.2; `ERROR lines since 20m: 0` (WARN lines are expected: the deprecated features
`identity-brokering-api:v1, twitter-broker:v1`, the sticky-session `shouldAttachRoute` option; a `type=` event line is a
WARN, not an ERROR); `migration_model` ending in `26.8.2`; `files not 644: 0, directories not 755: 0`. An `ERROR` or a
migration line missing: send the output to the PM before anything else.

**8. On the laptop: the smoke test and the sign-in page.**

```bash
# On the laptop
cd ~/dev/auth_server && deploy/smoke-test.sh
```

You should see `== Summary: 11 ok, 0 fail ==` (the two negative answers are the 26.7.4 ones, D-932). Then:

```bash
# On the laptop
cd ~/dev/auth_server && curl -s 'https://auth.finance-nl.com/realms/myapps/protocol/openid-connect/auth?client_id=finance-tracker&redirect_uri=https%3A%2F%2Fapp.finance-nl.com%2Flogin%2Foauth2%2Fcode%2Fkeycloak&response_type=code&scope=openid&state=x&nonce=y&code_challenge=E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM&code_challenge_method=S256' | grep -oE '<title>[^<]*</title>|[A-Za-z0-9.-]+\.css|id="social-[a-z]+"|Sign in with [A-Za-z]+'
```

You should see `<title>Sign in to Finance Tracker</title>`, `patternfly.min.css`, `patternfly-addons.css`, `styles.css`,
`tokens.css`, `login-3.css` (and neither `login-2.css` nor `login.css`), `id="social-github"`, `id="social-google"`, `Sign in
with GitHub` and `Sign in with Google`. (The resource paths carry a new version since 26.8.2; only the file names
count.)

**9. On the laptop: the end-to-end suite**, by the owner, alone in its block, from a clean checkout of M (D-51, D-56;
CLAUDE.md, "QA"); type its confirmation at its question.

```bash
# On the laptop
cd ~/dev/finance-tracker && git --no-pager log -1 --format='%H %s' && test -z "$(git status --porcelain)" && cd e2e && nvm use && E2E_FAMILY=on npm run e2e:prod
```

The summary is pasted whole: every spec passed (the 19 of BATCH-1's run, `new-family` skipped by design), the cleanup
deleted both accounts' data, 0 password hits, `Result: PASSED`. If any spec fails, or the cleanup does: don't run the
suite again and don't go on; send the whole summary to the PM, who decides (D-58, D-59).

**10. By the owner, by hand, in a private window** (anything the suite can't do: it can't sign in with Google or read an
inbox). Paste page text or the email's subject line, not a verbal yes:

- Open https://app.finance-nl.com, sign in with Google (and with GitHub if that account has it linked), and paste the
  text of the page's heading and the line in the header that names you. (Proves the provider button, Google's round
  trip, the first-broker flow for a linked account and the app's callback on 26.8.2.)
- At the sign-in page choose "Forgot Password?", give your own address, and paste the received email's subject line and
  the sender's display name (do not open its link). It arrives through Brevo over STARTTLS, which 26.8.1 requires to
  succeed (D-934); if it hasn't arrived after 5 minutes, send that to the PM and go on to nothing else.

**11. On the server: the after-dump and the app's `verify`, read only but for the dump.**

```bash
# On the server
cd /opt/finance-tracker && { systemctl start pg-backup@auth.service; echo "exit $?"; cat /var/backups/pg/auth/last-success; }
```

Then alone `cd /opt/finance-tracker && pg-restore-test auth` (`PASS`: a dump of the 26.8.2 schema restores and its
checks match production), then alone:

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify BATCH-1
```

You should see `OK` (the app is unchanged: V18, the 24 numbers of BATCH-1's row, the pages, the images of `last-good`).
Not OK: send the output to the PM.

**12. On the server: the monthly session (D-925)**, only now that steps 7 to 11 are as expected, and not across the
windows. `docker-ce` among step 2's list restarts both stacks' containers (about a minute without logins; the app's
sessions end), and a reboot, if one is needed, is left to the 04:00 automatic one.

```bash
# On the server (installs the packages step 2 listed)
cd /opt/finance-tracker && cd /opt/auth && { DEBIAN_FRONTEND=noninteractive apt-get -y -o Dpkg::Options::=--force-confold upgrade; docker compose ps; test -e /var/run/reboot-required && echo "reboot needed"; docker ps --format '{{.Names}} {{.Status}}'; }
```

Then, one at a time: `cd /opt/finance-tracker && pg-restore-test auth` and `cd /opt/finance-tracker && pg-restore-test finance`
(each `PASS`), and on the laptop `cd ~/dev/auth_server && deploy/smoke-test.sh` (`11 ok, 0 fail`). If Docker restarted
the containers, check `cd /opt/finance-tracker && deploy/deploy.sh verify BATCH-1` again (`OK`) and say whether
the app's api and web are healthy.

**13. On the server: D-926's deletion** of `/root/keycloak-2026-09-27.sql` and `/root/auth-config-2026-09-27/`
(the first a 26.7-era realm from before any user but the owner, the second an old `.env`), only after step 12 is as
expected. The firewall-rule copies stay.

```bash
# On the server (read only)
cd /opt/finance-tracker && ls -la /root/keycloak-2026-09-27.sql /root/auth-config-2026-09-27/
```

You should see the SQL file (about 348 KiB) and the folder with its files, and nothing else. Then, alone:

```bash
# On the server (deletes exactly these two paths)
cd /opt/finance-tracker && rm -f /root/keycloak-2026-09-27.sql && rm -rf /root/auth-config-2026-09-27 && ls -la /root/keycloak-2026-09-27.sql /root/auth-config-2026-09-27/ ; ls -d /root/iptables-before-ufw-2026-09-27.rules /root/ip6tables-before-ufw-2026-09-27.rules
```

You should see two `No such file or directory` lines for the deleted paths and the two firewall-rule files listed.

**14. Last, only for a failed upgrade: the rollback (D-924)**, at any hour, alone in its block, in the order rehearsed;
the PM fills `<DUMP>` (step 4's name) and `<TS>` (step 6's time) in. It puts the old compose file back (so that
`keycloak` runs 26.7.4), stops Keycloak, replaces the database by step 4's dump and starts 26.7.4: **registrations and
changes after the dump are lost.** The failed upgrade's database stays as `keycloak_before_restore` until dropped
(PRODUCTION.md, "Restore production from a dump").

```bash
# On the server: ONLY for a failed upgrade of Keycloak (OPS-4). Loses everything written after <DUMP>.
cd /opt/finance-tracker && cd /opt/auth && {
systemctl stop pg-backup@auth.timer &&
docker compose stop keycloak &&
cp /root/auth-sync-backups/<TS>/docker-compose.yml /opt/auth/docker-compose.yml &&
docker compose exec -T postgres psql -X -v ON_ERROR_STOP=1 -U keycloak -d postgres -c 'ALTER DATABASE keycloak RENAME TO keycloak_before_restore' -c 'CREATE DATABASE keycloak OWNER keycloak' </dev/null &&
docker compose exec -T postgres pg_restore -U keycloak -d keycloak --exit-on-error --single-transaction < /var/backups/pg/auth/<DUMP> &&
docker compose up -d keycloak &&
docker compose ps keycloak &&
systemctl start pg-backup@auth.timer
}
```

You should see `keycloak` recreated on `26.7.4@sha256:82a77884…` and `healthy` after about a minute, then on the
laptop `deploy/smoke-test.sh` (`11 ok, 0 fail`) and the sign-in page of step 8 (the old provider buttons: no
"Sign in with"). The laptop's `deploy/docker-compose.yml` in git still names 26.8.2: until it is put back and
`sync.sh` run, a later `sync.sh` would upgrade again, so say so to the PM.

A command of the block that fails stops it there (each is chained with `&&`): send the output to the PM and run nothing further, in particular not `docker compose up -d keycloak` on a database that wasn't restored.

## BATCH-1's deploy checklist with the suite

**Commit to deploy.** finance: `<M>`, `main`'s head after BATCH-1b's commit, which holds this checklist (D-867, D-879,
D-917), on `49d8ead` (ENT-4), `e639681` (REH-1), `1ddce05` (ENT-3b), `fb59451` (ENT-3), `5f2b5b1` (ENT-2), `9b53332`
(ENT-1) and `3a59219300bf150ee6eb68a9e41edfd757e7e460` (FX-1, running); the commit the PM names in full once BATCH-1b is
accepted. M holds this checklist, so it can't name M's hash itself: type M's full hash (40 characters) where a block says
`<M>` before pasting it (D-226); pasted as it is, bash reads `<M>` as a redirection and runs nothing of the line. M is on
`origin/main` already: the owner pushes after each of the agent's reports (D-867, D-878); `feature/family-budget` is no
longer pushed and stays as it was. **Stage:** `BATCH-1` (`deploy/checks/BATCH-1.sql` and `BATCH-1.expected`: V18's schema
and invariants, and what ENT-3b's queries rely on, 18 lines, no count, no time and no constraint's own text, D-917; equal
on a database migrated by Flyway to V18 and on the restored dump of 2026-11-16). **Production already runs FX-1**
(D-917): `3a59219` was deployed on 2026-11-15 by FX-1's own checklist (`run … FX-1` at about 15:43Z, V18 applied at
15:44:16Z, the CBR's first load, the end-to-end suite passed, `finish`, "CI on Ubuntu 26.04" #38 success at
16:42:11Z). This checklist starts from that. **The batch** (D-867), what is left to deploy: ENT-1 (D-869 to D-877, D-884
to D-887: Entries opens on the month of the latest entry, each tab remembers its pages' state, the summary is a panel
with an amount table that folds), ENT-2 (D-873, D-880, D-888 to D-892: several values per filter, Direction and Origin),
ENT-3 (D-873, D-881, D-893 to D-896: the breakdown with "only"), ENT-3b (D-897, D-898, D-900 to D-906, D-915: the same
answers, under a second on the restored dump of 2026-11-16), REH-1 (D-899, D-907 to D-909, D-916: `scripts/rehearsal-db.sh`
only, nothing on the server) and ENT-4 (D-882, D-883: the monthly result chart, `GET /api/entries/monthly`); FX-1's
deploy is recorded together with this one, in the first commit of the next batch (D-867, D-917). **No migration** (Flyway
stays at V18); **both images new** (the api's code, the web's pages). **The switch:** on before, during and after.
**Auth:** unchanged. **The suite:** from a clean checkout of M with `E2E_FAMILY=on`; `entries` runs the batch's steps
(the default month, a filter kept through the dashboard, chips and toggles, the breakdown's "only", the monthly chart
against `/api/entries/monthly`). **The rollback target:** `3a59219` (FX-1's code, on V18), **unconditional**: images
only, no database step (D-917). **The time (D-125):** no step between 03:30 and 04:30 UTC; the last block is the
exception. This checklist is for this deploy only.

**When.** At any time the PM chooses, never during a step 12; once FX-1's deploy is finished (production runs `3a59219` on V18, `finish=passed`).

Rules for every block (CLAUDE.md, "Deploy checklists"): paste one block at a time, and the next only once the shell
prompt has returned. A server block starts with `cd /opt/finance-tracker`, or is wrapped in `cd /opt/finance-tracker
&& {` … `}`; a laptop block starts with `cd ~/dev/finance-tracker` or is wrapped likewise (D-330, D-334). Every server
command is written out; nothing is piped into a remote shell. A command that asks a question is alone in its block;
type its answer, never paste it. Every laptop git command that can page runs as `git --no-pager`, and a dirty tree
stops a chain (D-127). Don't start "CI on Ubuntu 26.04" before step 9.

What runs and why:

- `run` is the clone's script, `3a59219`'s. Step 1.3 lists the commits from `3a59219` to M, seven: `9b53332` (ENT-1),
  `5f2b5b1` (ENT-2), `fb59451` (ENT-3), `1ddce05` (ENT-3b), `e639681` (REH-1), `49d8ead` (ENT-4) and M (BATCH-1b), fewer
  if the clone was pulled since; `Migrations added: none`; under `deploy/`: `RUNBOOK.md`, `checks/BATCH-1.expected`,
  `checks/BATCH-1.sql` and `tests/rehearsal-db-test.sh`. `finance.caddy`, the postgres service and
  `pg-backup/finance.conf` don't change; `numbers.sql` doesn't either. `.github/workflows/ci.yml` changed (D-878): the
  gate counts only that workflow's runs, and now there is one push, to `main`, so 5 check runs, not 10.
- The Flyway line (D-519): V18 is applied already, so the new api's own start prints `Schema "app" is up to date. No
  migration necessary.`; `Successfully applied` there would be a fault.
- The CBR's rates are loaded already (FX-1's deploy): nothing here waits for a load, and no step reads one. The api's
  start runs the ECB's and the CBR's loaders again in the background; they add at most the days since.
- `BATCH-1.sql` is read-only and prints no constraint's text (D-917, D-912): the same lines come out of a database Flyway
  migrated and of one restored from a dump, so 4.4's comparison doesn't depend on how the database was made.
- **The rollback target after this deploy is `3a59219`**: images only (the same V18 schema; ENT-1 to ENT-4 write nothing
  that FX-1's code can't read), no condition, no step before `rollback.sh` (step 10).

**0. On the laptop, read only: where things stand.** Type M.

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git branch --show-current && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log --oneline 3a59219300bf150ee6eb68a9e41edfd757e7e460..origin/main && { git merge-base --is-ancestor "$M" origin/main && echo PUSHED || echo NOT-PUSHED; } && git status --porcelain
```

You should see `HEAD` M with BATCH-1b's subject, `main`, `origin/main` M (or a later documents commit: say so), the
seven commits (`9b53332` to M, newest first), `PUSHED` and nothing from `git status --porcelain`. `NOT-PUSHED`, or anything
else: stop and tell the PM (M must be on `origin/main` before anything runs on the server; the owner pushes it, D-867).

**1. On the laptop: CI on M**, read only (D-878: no merge, no push here; M was pushed to `main` after BATCH-1b's report, and
CI ran on that push), once the jobs have had time to finish (about fifteen minutes). The runs with their jobs; type M:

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

You should see `CI`, `push`, once, on `main` (D-878; none on `feature/family-budget`), attempt 1, `completed
success` with its five jobs `Backend`, `Frontend`, `Web image`, `Deploy scripts` and `Dependency updates`, `completed
success`; and none or some `Monitor` runs (D-280). No "CI on Ubuntu 26.04" run. Then the check runs:

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && curl -fsS -H 'Accept: application/vnd.github+json' "https://api.github.com/repos/sergeyzoloto/finance-tracker/commits/$M/check-runs?per_page=100" | python3 -c 'import json, sys; d = json.load(sys.stdin); print(d["total_count"]); [print(r["name"], r["status"], r["conclusion"]) for r in d["check_runs"]]'
```

You should see 5 plus the number of `Monitor` runs, the five names once each, each `completed success`. A failure of
`Backend` is a real fault: stop. A failure only of a Frontend job may be re-run once (D-94). Anything else: stop.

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
(cd deploy/app && docker compose exec -T -e PGOPTIONS='-c default_transaction_read_only=on' postgres psql -X -q -At -U finance_checks -d finance -c "SELECT 'rates ' || source || ' ' || count(*) || ' ' || min(rate_date) || ' ' || max(rate_date) FROM app.exchange_rate WHERE quote_currency = 'RUB' GROUP BY source ORDER BY source" </dev/null)
}
```

You should see:

- `Now:` outside 03:30 to 04:30 UTC (D-125); `Scheduled shutdown:` `No such file or directory`, or a reboot at least 2
  hours after you start step 4 (D-131); `Reboot required:` either answer, neither a stop by itself.
- Docker server 29.9.3, linux/amd64 (D-812); `Image store: [["driver-type","io.containerd.snapshotter.v1"]]`.
- `Clone: 3a59219300bf150ee6eb68a9e41edfd757e7e460 …` (FX-1's subject; or a later documents commit if the clone was pulled since: say so); `git status
  --short` printing **nothing**; `previous file: d9cf51f69e9f81420485355a719f91ccd7c8f2f0`.
- `last-good`, `contents` and the history as FX-1's `finish` left them (`commit=3a59219…`, `finish=passed <FX-1's
  time>`, the history's newest lines FX-1's `run`, `finish` and, if it ran, `adopt`). Both containers on FX-1's images,
  or restarted by the reboot of 2026-11-16T04:00Z (say so). D-519: send the images as printed. The history ending with
  anything but a passed FX-1 `finish`: stop.
- The api's start: `Schema "app" is up to date. No migration necessary.`, the D-25 line "on", `Started
  FinanceTrackerApplication`; `1`; `600 root`.
- The RUB rates: `rates CBR <about 1170> 2022-03-02 <today or tomorrow>`, `rates ECB <n> <first> 2022-03-01` (the ECB's
  history up to its last RUB rate) and, if any user still has one, `rates MANUAL <n> …`: only a line `rates CBR` missing
  or with a last day older than 4 days is a stop.

If anything differs, stop and send it to the PM.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify FX-1
```

You should see `verify FX-1 at 3a59219 …: OK`, both images "the recorded image", the pages 5 of 5, Flyway V18, the
D-25 line "on", `FX-1.expected`'s 8 lines and the 24 numbers. Keep them for step 7.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> BATCH-1
```

It prints:

- 1.1: `Scheduled shutdown: none (…)` (or a reboot at least 2 hours away). 1.2: `HEAD: 3a59219 …`, `Last good deploy:
  3a59219 … (deploy)`, status `good`, both images "the recorded image", the read-only role's line.
- 1.3: the commits from `3a59219` to M, seven (`9b53332`, `5f2b5b1`, `fb59451`, `1ddce05`, `e639681`, `49d8ead`, M);
  `Migrations added: none`; under `deploy/`: `RUNBOOK.md`, `checks/BATCH-1.expected`, `checks/BATCH-1.sql` and
  `tests/rehearsal-db-test.sh`.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 5 check runs, every one completed with
  success (…)`. 1.6: the BATCH-1 files. 1.7: step 3's 24 numbers. 1.8: a fresh dump, `PASS`; note its name.
- 2: `Deploy <M's 7 characters> (<its subject>), stage BATCH-1, over 3a59219.`; type the 7 characters.
- 3.1: `Fast-forward`. 3.2: `3a59219`'s images kept as `:3a59219300bf150ee6eb68a9e41edfd757e7e460` and `:previous`.
  3.3: both built, each with a new content. 3.4: both recreated. 3.5: `api: healthy, web: healthy`. 3.6: `Pages: 5 of
  5 as expected`.
- 4.1: `Schema "app" is up to date. No migration necessary.` (the new api's start, D-519), `Latest row: 18 cbr rates
  true; the highest migration in <M>: V18`. 4.2: the D-25 line "on". 4.3: `The same numbers`. 4.4:
  `BATCH-1.expected`'s 18 lines. 4.5: `finance.conf: not installed (unchanged)`. 4.6: an after-dump, `PASS`.
- 5: the summary, then `Left for you: … deploy/deploy.sh finish`: here, after step 5.

A FAILED line: stop, send it to the PM; it prints the rollback command, which isn't run (step 10).

**5. On the laptop: the end-to-end suite against production** (D-51, D-56), not between 03:30 and 04:30 UTC, from a
clean checkout of M:

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout main && test -z "$(git status --porcelain)" && git --no-pager log -1 --format='%H %s'
```

You should see M in full. Then the suite, alone in its block. Read its banner (https://app.finance-nl.com, `e2e-a`,
`e2e-b`, `E2E_FAMILY: on`, M and "clean tree"), then type `E2E PROD` after the question.

```bash
# On the laptop
cd ~/dev/finance-tracker/e2e && nvm use && npm ci && E2E_FAMILY=on npm run e2e:prod
```

Paste its summary, from `===== E2E summary =====` to `=======================`. You should see `Commit:` M `(clean
tree)`, `E2E_FAMILY: on`, every spec as in FX-1's run passed (`new-family` skipped, D-163; `entries` now with the batch's steps), `cleanup
passed`, `Password search over the artifacts: 0 hits`, `Result: PASSED`. `family F8` reads the CBR's RUB rate as in
FX-1's run (D-864).

If any spec fails, or the cleanup does: don't run the suite again and don't run `finish`; send the whole summary to the
PM, who decides (D-58, D-59).

Left to check by hand, before `finish`, because no spec reaches production's own data (the test accounts have none but
the specs', and the suite deletes them): sign in with your own account and open `/entries` with no query: it opens on
the month of your latest entry, with no "Clear filters"; the summary panel is unfolded at desktop width, its amount table,
the three breakdown tabs and the monthly result chart show, and the browser's network panel (requests of `/api/entries`)
shows each answer within about a second (ENT-3b's targets were met on the restored dump, on the laptop: say the times
if any is slower, D-898). Nothing of FX-1 is checked here: its deploy
was.

**6. On the server: finish**, only after step 5, alone in its block; `yes` to both only if step 5's summary says
`Result: PASSED` with 0 password hits and the checks by hand were as described; otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before
the deploy", the images and "Done". After `no`: `NOT PASSED: …`, exit status 3.

**7. On the server: verify BATCH-1, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify BATCH-1
```

You should see `verify BATCH-1 at <M's 7 characters> …: OK`, both images "the recorded image", the pages 5 of 5, Flyway
V18, the D-25 line "on", `BATCH-1.expected`'s 18 lines and step 3's 24 numbers. From BATCH-1's deploy on, step 12's 12.1 and
12.10 use `verify BATCH-1`, and 12.11 checks out M (the first commit of the next batch records this, D-867).

**8. Acceptance: `rollback.sh 3a59219` goes to its question**, changing nothing; type `no`.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 3a59219
```

You should see step 2 `Target: 3a59219 …, the commit HEAD's deploy replaced`; step 4 `Flyway's latest row: 18 cbr rates
true; the target's highest migration: V18` and no condition line (`rollback.sh` has none for V18); then the question, and
after `no`: `REFUSED at "5. Confirmation": not confirmed` and "Nothing changed."

**9. CI on Ubuntu 26.04 (D-44, D-124)**, last, only now, on M deployed and finished: Actions → "CI on Ubuntu 26.04" →
"Run workflow" on `main`, exactly once (D-60 if `main` has moved past M). Then, read only, type M:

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

You should see `1 runs`, `workflow_dispatch main attempt 1 completed success`, and Backend, Frontend, Web image and
Deploy scripts each `completed success`.

**10. Last, only for a failed deploy: the rollback**, at any hour, alone in its block; type `ROLLBACK 3a59219` at its
question. Images only (D-917): FX-1's code runs on the same V18 schema, so no database step comes first, and the CBR
rows and the manual rates stay as they are. A scheduled shutdown is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy of BATCH-1
cd /opt/finance-tracker && deploy/rollback.sh 3a59219
```

## UX-19's deploy checklist with the suite

**Commits to deploy.** auth_server: `8b19e36c5d8fcdaf1ab09cb3f1eb4da238919182` (A, "UX-19: the emails without the
plain link and with a footer naming the service, …"), on top of `0f842ae57fa785f66a062d438f53bf86e9233573`
(UX-15-doc, auth's `origin/main`). finance: `<M>`, `feature/family-budget`'s head after UX-19's third commit (D-832, D-833: a test's
order), on top of `2b8e620` (UX-19's second, D-828), on `b2c4276` (UX-19's first), on UX-18-doc's `95cf8277…` (D-818); the commit the PM names in full once UX-19 is accepted. M holds
this checklist, so it can't name M's hash itself: type M's full hash (40 characters) where a block says `<M>` before
pasting it (D-226); pasted as it is, bash reads `<M>` as a redirection and runs nothing of the line. If the PM asks for
another auth commit than A, the PM restates A. **Stage:** `UX-19` (`deploy/checks/UX-19.sql` and `UX-19.expected`,
UX-18's 12 lines unchanged, structure and invariants only, tried on production's dump `finance-2026-11-14T1645Z.dump`,
IMP-1's after-dump, at V17; UX-18's after-dump wasn't pulled yet). UX-19 is four small fixes (D-818): in auth, the
emails without the plain link under the button and with the footer "Finance Tracker · app.finance-nl.com" (D-819),
and "Select login method"'s descriptions in `--muted` (D-822, `login-2.css`, D-823); in finance, the privacy policy's
list of what the app keeps in the browser (D-821, D-824, D-828, D-829) and Node 24 for `frontend/` (`.nvmrc`,
`engines`, D-820). **No migration; both images new in finance**: `backend/`'s application code doesn't change, but
its image does (D-835): the Dockerfile copies `src/`, tests included, so the third commit's test change rebuilds the
jar, whose classes and resources are byte for byte the same and whose zip timestamps are new; the api's content is
new, its container recreated, and signed-in sessions end (they live in the api's memory). **The switch:** on
(`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z) before, during and after. **The order (as UX-15, D-622):**
auth first, then finance. Neither needs the other, but the theme's deploy restarts Keycloak, so it comes first and
alone. **The realm's values don't change:** no kcadm and no maintenance access. **Keycloak's theme cache:**
production runs with it on, so Keycloak reads the changed files only after a restart; `sync.sh` restarts `keycloak`
by itself after copying a file under `themes/` (A4; sign-in unavailable for about a minute, signed-in users of the app
stay signed in). **The suite:** from a clean checkout of M with `E2E_FAMILY=on`; it replaces the browser checks and the
smoke test (D-51, D-56); `pages` reads `/privacy`, and `themes` Keycloak's sign-in page in each theme. **The rollback
targets:** finance `6296e69` (UX-18's code) on V17, with no condition of its own; auth: A4's sync backup (the two
replaced files) and a restart of `keycloak`. **The time (D-125):** no step between 03:30 and 04:30 UTC; the last
blocks (a rollback for a site that is down) are the exception. This checklist is for this deploy only.

**When.** At any time the PM chooses, once UX-18's deploy is done and finished (D-811: production runs `6296e69` on
V17 with `finish=passed`, 2026-11-14T20:58:51Z) and auth runs `87b478b`. UX-19 changes nothing of the import or the
export, so December's step 12 may come before or after it; never during a step 12.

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

- auth: `sync.sh` copies `deploy/`: three files under `themes/finance-tracker/` change
  (`email/html/template.ftl`, `login/theme.properties`, and `login/resources/css/login-2.css`, new); `login.css`
  stays on the server, unused, since `sync.sh` never deletes (D-823). It sets the theme's files 644 and folders 755
  and runs `docker compose up -d`, which recreates nothing (`docker-compose.yml` is unchanged), so it restarts
  `keycloak` itself for the theme cache. `postgres` and `caddy` stay.
- finance `run` is the clone's script, `6296e69`'s (bash reads it, with `common.sh`, before the merge): its step 1.1
  refuses a scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-126, D-128, D-131);
  its gate (1.5) counts only the check runs of `ci.yml`'s runs (D-280) on M itself. Step 1.3 requires M to be
  `origin/main` after `git fetch` and a fast-forward of `HEAD` (`6296e69`, or `95cf827` if the clone was pulled
  since), lists the commits from `6296e69` to M, four: `95cf827` (UX-18-doc), `b2c4276` (UX-19's first), `2b8e620` (UX-19's
  second) and M; `Migrations added: none`; under
  `deploy/`: `RUNBOOK.md`, `checks/UX-19.expected`, `checks/UX-19.sql`. `finance.caddy`, the postgres service and
  `pg-backup/finance.conf` don't change. (DOC-2's `288c84f` came before `6296e69` and is deployed already.)
- 3.3 builds both images anew: the web (`privacy.html`; the `engines` field, which `node:24-alpine` satisfies, and
  `.nvmrc`, which the image doesn't read), and the api, since `backend/src/test/` changed (D-835: on the laptop, the
  api built at `2b8e620` and at the third commit gave different image contents and jar checksums, every entry of the
  two jars the same). 3.4 recreates both; the api's restart ends signed-in sessions, which sign in again.
- The Flyway lines (D-519): each is what that container's own start printed: UX-18's api (or the reboot's start)
  before, the new api's start after, each `Schema "app" is up to date. No migration necessary.`; never `Successfully
  applied`.
- 1.7 and 4.3: `numbers.sql`'s 24 numbers, the same before and after. 3.2 keeps `6296e69`'s images as
  `:6296e69ff9c66c824fc15764fedc403fd1c1e2a6` and `:previous`; `/root/finance-tracker.previous` then names
  `6296e69`. 4.4 compares `UX-19.sql`'s output with `UX-19.expected`: a difference in any line is a fault.
- **The rollback target after this deploy is `6296e69`**, with no condition of its own: its web serves the policy
  without the list, and `rollback.sh` puts back both of `6296e69`'s images (3.2 keeps them), the api the same code.

**A0. On the laptop, read only: where things stand.** Type M.

```bash
# On the laptop
cd ~/dev/finance-tracker && A=8b19e36c5d8fcdaf1ab09cb3f1eb4da238919182 && M=<M> && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain && cd ~/dev/auth_server && git fetch origin && git --no-pager log -1 --format='auth HEAD %H %s' && git --no-pager log -1 --format='auth origin/main %H' origin/main && git --no-pager log --oneline origin/main..main && { git merge-base --is-ancestor origin/main "$A" && echo AUTH-FF-OK || echo AUTH-NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with UX-19's subject (on `feature/family-budget`); `origin/main` `95cf8277…` (UX-18-doc);
`origin/feature/family-budget` the same or M; `origin/main..feature/family-budget` `b2c4276`, `2b8e620` and M; `FF-OK`; nothing from `git
status --porcelain`; `auth HEAD` A with UX-19's subject, `auth origin/main` `0f842ae57fa785f66a062d438f53bf86e9233573`,
`origin/main..main` A alone, `AUTH-FF-OK`, and nothing from auth's `git status --porcelain`. Anything else: stop and
tell the PM.

**A1. On the laptop: auth's push.** Only once the PM has accepted UX-19.

```bash
# On the laptop
cd ~/dev/auth_server && git checkout main && test -z "$(git status --porcelain)" && git push origin main && git --no-pager log -1 --format='%H %P %s'
```

You should see the push (`0f842ae..8b19e36  main -> main`) and A in full with its parent `0f842ae…` and its subject.
Nothing after the checkout means a dirty tree: stop.

**A2. On the server: auth's pre-flight, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && {
date -u '+Now: %Y-%m-%dT%H:%M:%SZ'
echo "Scheduled shutdown: $(cat /run/systemd/shutdown/scheduled 2>&1)"
echo "auth deployed: $(cat /opt/auth/.deployed-revision)"; ls -1 /root/auth-sync-backups | tail -n 2
ls /opt/auth/themes/finance-tracker/login/resources/css /opt/auth/themes/finance-tracker/email/html
for c in auth-postgres-1 auth-keycloak-1 auth-caddy-1; do docker inspect -f '{{.Name}} {{.Config.Image}} {{.State.Status}} {{if .State.Health}}{{.State.Health.Status}}{{end}} started {{.State.StartedAt}}' "$c"; done
docker inspect -f '{{range .Mounts}}{{.Source}} -> {{.Destination}} rw={{.RW}}{{"\n"}}{{end}}' auth-keycloak-1
}
```

You should see `Now:` outside 03:30 to 04:30 UTC and no scheduled shutdown within 2 hours (a nearer one: wait); `auth
deployed: 87b478b 20261113T134500Z` (UX-15's); the newest sync backup `20261113T134500Z`; `login.css tokens.css` and
`template.ftl`; the three containers running, `keycloak` and `postgres` healthy, `keycloak` on
`quay.io/keycloak/keycloak:26.7.4@sha256:82a77884…`; Keycloak's mounts `/opt/auth/vault -> /opt/keycloak/vault
rw=false` and `/opt/auth/themes/finance-tracker -> /opt/keycloak/themes/finance-tracker rw=false`. The start times:
the reboot scheduled for 2026-11-15T04:00:00Z, the host update's (2026-11-14 about 17:57Z), or a later reboot's; say
which. Send the output to the PM.

**A3. On the laptop: `sync.sh --dry-run`, read only.**

```bash
# On the laptop
cd ~/dev/auth_server && git --no-pager log -1 --format='%H %s' && deploy/sync.sh --dry-run
```

You should see A; `== Dry run: root@2.28.108.199:/opt/auth (revision 8b19e36)` (no `-dirty`); the files it would
send: `themes/finance-tracker/email/html/template.ftl`, `themes/finance-tracker/login/theme.properties` and
`themes/finance-tracker/login/resources/css/login-2.css`, and nothing else; `== Checking docker-compose.yml against
the server's .env` `OK`; the Caddyfile validated (with Caddy's warning on `srv1` as before); and last `== Theme: a file
under themes/ would change. sync.sh would restart keycloak to load it (unless docker compose up -d recreates it
anyway)…`. Any other file, or a failed check: stop.

**A4. On the laptop: `sync.sh`**, alone in its block, not between 03:30 and 04:30 UTC; type `y` at its question.
Sign-in is unavailable for about a minute.

```bash
# On the laptop
cd ~/dev/auth_server && deploy/sync.sh
```

You should see the dry run again, `⚠️  A file under themes/ changed: keycloak restarts to load it, and sign-in is
unavailable for about a minute.`, the question, `== Copying (replaced files go to /root/auth-sync-backups/<UTC
time>/)` (**note that time**: the auth rollback needs it), `themes/: files 644, directories 755`, `docker compose up
-d` recreating nothing, `== A file under themes/ changed: keycloak restarts to load it, …` (the restart; not "keycloak
was recreated"), `caddy runs the current Caddyfile`, then the three services `running healthy` (caddy `running`) and
`✅ All 3 services are up. Deployed revision 8b19e36.` Not healthy after 300 s: stop, and send the output to the PM.

**A5. On the server: the theme in place, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && {
echo "auth deployed: $(cat /opt/auth/.deployed-revision)"
grep -c 'login-2.css' /opt/auth/themes/finance-tracker/login/theme.properties
grep -c 'app.finance-nl.com' /opt/auth/themes/finance-tracker/email/html/template.ftl
echo "files not 644: $(find /opt/auth/themes -type f ! -perm 644 | wc -l), directories not 755: $(find /opt/auth/themes -type d ! -perm 755 | wc -l), files: $(find /opt/auth/themes -type f | wc -l)"
docker inspect -f '{{.State.StartedAt}} {{.State.Health.Status}}' auth-keycloak-1
}
```

You should see `auth deployed: 8b19e36 <A4's time>`; `2` (the comment and `styles=`) and `1`; `files not 644: 0,
directories not 755: 0, files: 32` (UX-15's 31, `login-2.css` new, `login.css` kept); a start time at A4 and
`healthy`. Then the sign-in page as a browser gets it, from the laptop (UX-15's A11 form), read only:

```bash
# On the laptop (read only)
cd ~/dev/auth_server && curl -fsS 'https://auth.finance-nl.com/realms/myapps/protocol/openid-connect/auth?client_id=account-console&response_type=code&redirect_uri=https%3A%2F%2Fauth.finance-nl.com%2Frealms%2Fmyapps%2Faccount%2F&code_challenge=E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM&code_challenge_method=S256' | grep -o -E '<title>[^<]*|finance-tracker/(css|js)/[a-z0-9-]+\.(css|js)'
```

You should see `<title>Sign in to Finance Tracker`, `finance-tracker/css/styles.css`, `finance-tracker/css/tokens.css`,
`finance-tracker/css/login-2.css` and `finance-tracker/js/theme.js` (each after Keycloak's resource prefix), and no
`login.css`.

**A6. On the laptop: the smoke test.**

```bash
# On the laptop
cd ~/dev/auth_server && deploy/smoke-test.sh 2>&1 | tail -n 1
```

You should see `== Summary: 11 ok, 0 fail ==`. Anything else: stop.

**0. On the laptop, read only: the finance side.** As in A0, its first half; type M.

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see what A0 showed for finance. Anything else: stop.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.**

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see `Updating 95cf827..<M's 7 characters>` and `Fast-forward`, the push of both branches, and M in full
with its parent (`2b8e620…`, UX-19's second) and its subject. A dirty tree stops the chain before the merge, with no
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
`completed success`; and none or some `Monitor #n schedule main` (D-276; `run`'s gate doesn't count them, D-280). No
"CI on Ubuntu 26.04" run. The Frontend job's `npm ci` must pass on M's lock (D-669; tried in `node:24.22.2`). Then the
check runs:

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && curl -fsS -H 'Accept: application/vnd.github+json' "https://api.github.com/repos/sergeyzoloto/finance-tracker/commits/$M/check-runs?per_page=100" | python3 -c 'import json, sys; d = json.load(sys.stdin); print(d["total_count"]); [print(r["name"], r["status"], r["conclusion"]) for r in d["check_runs"]]'
```

You should see 10 plus the number of `Monitor` runs, the five names twice each, each `completed success`. A failure of
`Backend` is a real fault: stop. A failure only of a Frontend job may be re-run once (D-94). A failed `Monitor` run is
production's, not M's: send it to the PM, who decides whether to go on. Anything else: stop.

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

- `Now:` outside 03:30 to 04:30 UTC (D-125). `Scheduled shutdown:` `No such file or directory`, or a reboot `run`
  judges in its step 1.1 (D-131): start step 4 only if it is at least 2 hours after the moment you start it. Send the
  line either way. `Reboot required:` either `No such file or directory` or `*** System restart required ***`,
  neither a stop by itself.
- Docker server 29.9.3, linux/amd64 (D-812; or a later patch the PM knows of); Compose v5.7.1; `Image store:
  [["driver-type","io.containerd.snapshotter.v1"]]`.
- `Clone: 6296e69ff9c66c824fc15764fedc403fd1c1e2a6 feat: the Entries summary shows family spending in full, D-794 to
  D-810 (UX-18)` (or `95cf827…` UX-18-doc's, if the clone was pulled since: no stop, say so); `git status --short`
  printing **nothing**; `previous file: 0c1bfb60edaf76a6085b7a4926cc1c9b2ad09ca0`.
- `last-good`, `contents` and the history's last lines as UX-18's `finish` left them: `commit=6296e69…`, its two
  images and contents (api `sha256:f15fd29e…`, content `sha256:c8b569f7…`; web `sha256:366879c4…`, content
  `sha256:49b34a81…`), `source=deploy`, `finish=passed 2026-11-14T20:58:51Z …`; the history ending with UX-18's `good
  6296e69…` lines (its rollback acceptance, refused, wrote none); the newest run folder
  `2026-11-14T210005Z-rollback-0c1bfb6`. Compare these lines with UX-18's row in "Deployed revisions".
- Both containers on UX-18's images, started 2026-11-14T20:49:xxZ, or at the reboot scheduled for
  2026-11-15T04:00:00Z or a later one (not a stop, but say so); `:previous` and
  `:0c1bfb60edaf76a6085b7a4926cc1c9b2ad09ca0` IMP-1's api `8cf6848c…` and UX-17's web `135a0325…`; `:latest` the
  running images (or an image of the same content, D-711).
- D-519: this block prints the running images in full; send them as printed, so that "Deployed revisions" records
  them in full.
- The api's start, the line its container printed itself: `Schema "app" is up to date. No migration necessary.`, the
  D-25 line "on" and `Started FinanceTrackerApplication`; `1`; `600 root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-18
```

You should see `verify UX-18 at 6296e69 …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V17, the D-25 line "on", `UX-18.expected`'s
12 lines, and the 24 numbers. Keep them: step 4 prints them again and step 7 compares with them.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> UX-19
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot at least 2 hours away; less, and it refuses
  here).
- 1.2: `HEAD: 6296e69 feat: the Entries summary shows family spending in full, …` (or `95cf827`'s), the running
  images, `Last good deploy: 6296e69 … (deploy)`, status `good`, both images "the recorded image", the read-only
  role's line.
- 1.3: the fetch; the commits from `6296e69` to M, four: `95cf827`, `b2c4276`, `2b8e620` and M (fewer if the clone
  was pulled since);
  `Migrations added: none`; under `deploy/`: `RUNBOOK.md`, `checks/UX-19.expected`, `checks/UX-19.sql`.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (Backend, Dependency updates, Deploy scripts, Frontend, Web image)`, CI's own only (D-280). 1.6: the UX-19
  files. 1.7: step 3's 24 numbers.
- 1.8: a fresh dump, `PASS`, the before-dump preserved with its SHA-256. Note the dump's name.
- 2: `Deploy <M's 7 characters> (<its subject>), stage UX-19, over 6296e69.`; type the 7 characters.
- 3.1: `Fast-forward`. 3.2: `6296e69`'s images kept as `:6296e69ff9c66c824fc15764fedc403fd1c1e2a6` and `:previous`,
  the oldest kept revision's tags removed. 3.3: api and web built, each with a new content (D-835). 3.4: both
  recreated. The api `Running` with its old content: not a stop by itself, but send it to the PM after the step. 3.5: `api: healthy, web: healthy`. 3.6: `Pages:
  5 of 5 as expected`.
- 4.1: `Schema "app" is up to date. No migration necessary.` (the new api's own start, D-519), `Latest row: 17 member shows
  payees true; the highest migration in <M>: V17`. No `Successfully applied` line: that would be a fault, stop. 4.2:
  the D-25 line "on". 4.3: `The same numbers`. 4.4: `UX-19.expected`'s 12 lines. 4.5: `finance.conf: not installed
  (unchanged)`. 4.6: an after-dump, `PASS`.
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
local only), `time-zone passed` (2 tests), `dashboard passed`, `new-entry passed`, `payees passed`, `themes passed`,
`entries passed`, `accounts passed`, `account passed`, `demo passed`, `cleanup passed`, both accounts signed in, their
data deleted and signed out, `Password search over the artifacts: 0 hits`, `Result: PASSED` (19 passed and
`new-family` skipped, as UX-18's run).

If any spec fails, or the cleanup does: don't run the suite again and don't run `finish`; send the whole summary to the
PM, who decides (D-58, D-59).

Left to check by hand, before `finish`, each because no spec reaches it:

- The emails (D-819): no spec reads production's mail. Send yourself a password reset from the sign-in page ("Forgot
  password?") with your own account's email, and look at the email: the button with no plain link under it, the footer
  "Finance Tracker · app.finance-nl.com". Don't follow the link unless you want to change the password.
- "Select login method" (D-822): reached only at a first sign-in through Google or GitHub into an existing account,
  which needs a fresh account; nothing to do here. A5 showed `login-2.css` served, the file whose mapping fixes it.
- `/privacy`'s new list: `pages` reads the page (200, its title); open https://app.finance-nl.com/privacy#cookies and
  read on after the cookies' list: "The app also keeps a few things in your browser, on this device only:", five
  items (session storage's page to go back to, the theme, an invite's code, the family forms' last account, the time
  zone hint), then "What is in local storage stays until …"; the date reads "Last updated: 15 November 2026".

**6. On the server: finish**, only after step 5, alone in its block; `yes` to both only if step 5's summary says
`Result: PASSED` with 0 password hits and the checks by hand above were as described; otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify UX-19, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-19
```

You should see `verify UX-19 at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image" (both new contents, as 3.3 printed them), the pages 5 of 5, Flyway V17, the D-25 line "on",
`UX-19.expected`'s 12 lines, and step 3's 24 numbers, the same. A participant writing meanwhile explains a difference
in his own lines only; judge it before going on. From UX-19's deploy on, step 12's 12.1 and 12.10 use `verify UX-19`,
and 12.11 checks out M.

**8. Acceptance: `rollback.sh 6296e69` goes to its question**, changing nothing. The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:6296e69ff9c66c824fc15764fedc403fd1c1e2a6 finance-tracker-web:6296e69ff9c66c824fc15764fedc403fd1c1e2a6; cat /var/lib/finance-deploy/last-good; }
```

You should see `6296e69ff9c66c824fc15764fedc403fd1c1e2a6`; the api's and the web's previous images twice each (step
2's running images); and `last-good` with `commit=` M and `finish=passed …`.

`rollback.sh 6296e69`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 6296e69
```

You should see in step 1 the `Scheduled shutdown:` line (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: 6296e69 feat: the Entries summary shows family spending in full, …, the commit HEAD's
deploy replaced (…-<M's 7 characters>); its status, its newest line in the history: good`; step 3 the images
accepted; step 4 `Flyway's latest row: 17 member shows payees true; the target's highest migration: V17` and no
condition line; then the question, and after `no`: `REFUSED at "5. Confirmation": not confirmed` and "Nothing
changed." Then the block above again: the same lines.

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

**10. Last, only for a failed deploy where the site is down: the finance rollback**, alone in its block, at any hour;
type `ROLLBACK 6296e69` at its question. It goes to `6296e69`, UX-18's code and its deploy scripts, on the same V17; no
condition of its own. A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 6296e69
```

**11. Last, only if the auth side fails (sign-in or the emails broken by the theme): the auth rollback**, at any hour.
Type the UTC time A4 printed in place of `<TS>`. It puts back the two files `sync.sh` replaced (`theme.properties`,
which names `login.css` again, and `template.ftl`) and restarts `keycloak` for the theme cache (sign-in down for about
a minute); `login-2.css` stays in `/opt/auth/themes`, unused. `.deployed-revision` keeps `8b19e36` until the next
`sync.sh`: say so to the PM.

```bash
# On the server: only for a failed auth side
cd /opt/finance-tracker && cp /root/auth-sync-backups/<TS>/themes/finance-tracker/login/theme.properties /opt/auth/themes/finance-tracker/login/theme.properties && cp /root/auth-sync-backups/<TS>/themes/finance-tracker/email/html/template.ftl /opt/auth/themes/finance-tracker/email/html/template.ftl && chmod 644 /opt/auth/themes/finance-tracker/login/theme.properties /opt/auth/themes/finance-tracker/email/html/template.ftl && cd /opt/auth && docker compose restart --no-deps keycloak && docker compose ps
```

You should see `auth-keycloak-1` restarted and, after about a minute, the three services running and healthy; then
A6's smoke test on the laptop.

## UX-18's deploy checklist with the suite

**Commit to deploy (M):** UX-18's commit (subject ending "(UX-18)"), on top of DOC-2's
`288c84f`; the commit the PM names in full once it is accepted. M holds this checklist, so the checklist can't name
M's hash itself: every block below that takes it says `<M>`; type M's full hash (40 characters) there before pasting
the block (D-226). Pasted as it is, bash reads `<M>` as a redirection and runs nothing of the line. **Stage:** `UX-18`
(`deploy/checks/UX-18.sql` and `UX-18.expected`, IMP-1's 12 lines unchanged: Flyway V17, the column
`ledger_member.shows_payees`, its check and its trigger, and the ledger's invariants; no count that an import, a user
or a member's switch changes; tried on a throwaway database restored from IMP-1's after-dump, at V17). UX-18 makes the
Entries summary show family records in full (D-796 to D-800): `GET /api/entries/summary` adds per currency `spent`,
`spentOthersShares`, `received` and `receivedOthersShares`, and leaves the paying side of a counted record out of
`transfers`; the summary row shows "Spent", "Others’ shares", "Received" lines. **Backend and frontend, no migration**
(D-801): no stored row, report, import or export changed. It also takes DOC-1d's landing page text (the demo's 36
months) to production. **The switch:** on (`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z) before, during
and after. **The suite:** from a clean checkout of M, with `E2E_FAMILY=on`; it replaces the browser checks and the
smoke test (D-51, D-56); `entries` (`11-entries`) compares the summary with the rows by D-800's rule. **The rollback
target:** `0c1bfb6` (IMP-1's code) on V17, with no condition of its own: the same schema, and UX-18 writes no row.
**The time (D-125):** no step between 03:30 and 04:30 UTC; the last block (a rollback for a site that is down) is the
exception. This checklist is for this deploy only.

**When.** At any time the PM chooses once UX-18 is accepted (this checklist assumes production runs `0c1bfb6` on V17
with `finish=passed`, 2026-11-14T16:53:55Z), and never during a step 12.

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

- `run` is the clone's script, `0c1bfb6`'s (bash reads it, with `common.sh`, before the merge): its step 1.1 refuses a
  scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-126, D-128, D-131); its gate
  (1.5) counts only the check runs of `ci.yml`'s runs (D-280) on M itself. Step 1.3 requires M to be `origin/main`
  after `git fetch` and a fast-forward of `HEAD` (`0c1bfb6`, or `288c84f` if the clone was pulled since: either way
  a fast-forward), lists the commits from `0c1bfb6` to M (three: `82af365` DOC-1d, `288c84f` DOC-2, and M),
  `Migrations added: none`, and under `deploy/` three files: `RUNBOOK.md`, `checks/UX-18.expected` and
  `checks/UX-18.sql`. `finance.caddy`, the postgres
  service and `pg-backup/finance.conf` don't change.
- `backend/` and `frontend/` change: both images are new and both containers recreated (the web's content new with
  `Entries.tsx`, `entrySummary.ts` and DOC-1d's `Landing.tsx`); the api's restart ends signed-in sessions, which sign
  in again.
- The Flyway lines (D-519): each is what that container's own start printed. The pre-flight reads IMP-1's api, which
  started on V17 already there (16:45:28Z, 2026-11-14, or a later reboot's start): `Schema "app" is up to date. No
  migration necessary.` After the deploy the same line from the new api's start; never `Successfully applied`.
- 1.7 and 4.3 count the numbers with `numbers.sql` (24 numbers, unchanged), the same before and after.
- 3.2 keeps the running images (IMP-1's api `8cf6848c…`, and the web `135a0325…` UX-17 built) as
  `:0c1bfb60edaf76a6085b7a4926cc1c9b2ad09ca0` and `:previous`; `/root/finance-tracker.previous` then names `0c1bfb6`.
- 4.4 compares `UX-18.sql`'s output with `UX-18.expected`. A difference in any line is a fault: stop and send the diff.
- **The rollback target after this deploy is `0c1bfb6`**, with no condition of its own. `0c1bfb6`'s summary shows
  family payments under Transfers and shares under Out again, and ignores nothing UX-18 wrote (it writes nothing).

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with UX-18's subject (on `feature/family-budget`); `origin/main` `288c84f…` (DOC-2, pushed
to both branches, D-794); `origin/feature/family-budget` M if M is pushed, else `288c84f…` too; one commit in
`origin/main..feature/family-budget`, M (any other: the PM restates this checklist's commits); `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`, another hash, or
any line of `git status`: stop and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted UX-18
and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see `Updating 288c84f..<M's 7 characters>` and `Fast-forward` for the merge (or `Already up to date.` if
`main` is at M already), the push of both branches (or `Everything up-to-date`), and M in full with its parent
(`288c84f…`, DOC-2) and its subject. A dirty tree stops the chain before the merge, with no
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
- `Clone: 0c1bfb60edaf76a6085b7a4926cc1c9b2ad09ca0 fix: the benefit check takes the file's period, D-767 to D-769
  (IMP-1)` (or `288c84f…` DOC-2's, if the clone was pulled since: no stop, say so); `git status --short` printing
  **nothing**; `previous file: 388c90a1a5aaafd80cd58754e22e787cb357d103`.
- `last-good`, `contents` and the history's last lines as IMP-1's `finish` left them: `commit=0c1bfb6…`, its two
  images and contents (api `sha256:8cf6848c…`, content `sha256:c955b717…`; web `sha256:135a0325…`, content
  `sha256:b3e623b4…`), `source=deploy`, `finish=passed 2026-11-14T16:53:55Z …`; the history ending with IMP-1's `good
  0c1bfb6…` (its rollback acceptance, refused, wrote no line); the newest run folder IMP-1's rollback acceptance's,
  `2026-11-14T165419Z-rollback-388c90a`. Compare these lines with IMP-1's row in "Deployed revisions".
- The api on IMP-1's image, started 2026-11-14T16:45:2xZ, and the web on UX-17's, started 2026-11-14T10:14:41Z (or
  both at the reboot scheduled for 2026-11-15T04:00:00Z or a later one: not a stop, but say so); `:previous` and
  `:388c90a1a5aaafd80cd58754e22e787cb357d103` UX-17's images (api `cdb907c2…`, web `135a0325…`), as IMP-1's run kept
  them; `:latest` the running images (or an image of the same content, D-711).
- D-519: this block prints the running images in full (`last-good`, `contents`, the containers' image IDs and
  contents, `docker image ls --no-trunc` and the tags' contents); send them as printed, so that "Deployed revisions"
  records them in full.
- The api's start, the line IMP-1's container printed itself (D-519): `Schema "app" is up to date. No migration
  necessary.` (V17 was there before it started), the D-25 line "on" and `Started FinanceTrackerApplication`; `1`; `600
  root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify IMP-1
```

You should see `verify IMP-1 at 0c1bfb6 …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V17, the D-25 line "on", `IMP-1.expected`'s
12 lines, and the 24 numbers (as IMP-1's `verify` of 16:54:04Z printed them, unless a participant wrote since). Keep them: step 4 prints them again and step 7 compares with them.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> UX-18
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot at least 2 hours away; less, and it refuses
  here).
- 1.2: `HEAD: 0c1bfb6 fix: the benefit check takes the file's period, …` (or `288c84f`'s), the running
  images, `Last good deploy: 0c1bfb6 … (deploy)`, status `good`, both images "the recorded image", the read-only role's line.
- 1.3: the fetch; the commits from `0c1bfb6` to M, three: `82af365`, `288c84f` and M (fewer if the clone was pulled
  since, from its HEAD); `Migrations added: none`; under `deploy/`: `RUNBOOK.md`, `checks/UX-18.expected`,
  `checks/UX-18.sql`.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (Backend, Dependency updates, Deploy scripts, Frontend, Web image)` (15 with a review branch's run), CI's own
  only (D-280). 1.6: the UX-18 files. 1.7: step 3's 24 numbers.
- 1.8: a fresh dump, `PASS`, the before-dump preserved with its SHA-256. Note the dump's name.
- 2: `Deploy <M's 7 characters> (<its subject>), stage UX-18, over 0c1bfb6.`; type the 7 characters.
- 3.1: `Fast-forward`. 3.2: `0c1bfb6`'s images kept as `:0c1bfb60edaf76a6085b7a4926cc1c9b2ad09ca0` and
  `:previous`, the oldest kept revision's tags removed. 3.3: api and web built, each new content. 3.4: both
  recreated. 3.5: `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5 as expected`.
- 4.1: `Schema "app" is up to date. No migration necessary.` (the new api's own start, D-519), `Latest row: 17 member
  shows payees true; the highest migration in <M>: V17`. No `Successfully applied` line: that would be a fault, stop.
  4.2: the D-25 line "on". 4.3: `The same numbers`. 4.4: `UX-18.expected`'s 12 lines. 4.5: `finance.conf: not
  installed (unchanged)`. 4.6: an after-dump, `PASS`.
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
passed`, `export passed`, `family F8d passed`, `import passed`, `member import passed`, `new-family skipped` (D-163,
local only), `time-zone passed` (2 tests), `dashboard passed`, `new-entry passed`, `payees passed`, `themes passed`,
`entries passed`, `accounts passed`, `account passed`, `demo passed`, `cleanup passed`, both accounts signed in, their
data deleted and signed out, `Password search over the artifacts: 0 hits`, `Result: PASSED` (19 passed and
`new-family` skipped, as IMP-1's run).

If any spec fails, or the cleanup does: don't run the suite again and don't run `finish`; send the whole summary to the
PM, who decides (D-58, D-59).

Left to check by hand, before `finish`: nothing. `entries` compares the summary row with the rows on the demo under
D-800's rule, its family records included; the owner's own figures (a payee he pays for the family, all time) are his
to look at whenever he likes, and need no step here.

**6. On the server: finish**, only after step 5, alone in its block; `yes` to both only if step 5's summary says
`Result: PASSED` with 0 password hits; otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify UX-18, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-18
```

You should see `verify UX-18 at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V17, the D-25 line "on", `UX-18.expected`'s 12 lines, and step 3's 24 numbers, the
same. A participant writing meanwhile explains a difference in his own lines only; judge it before going on. From
UX-18's deploy on, step 12's 12.1 and 12.10 use `verify UX-18`, and 12.11 checks out M.

**8. Acceptance: `rollback.sh 0c1bfb6` goes to its question**, changing nothing. The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:0c1bfb60edaf76a6085b7a4926cc1c9b2ad09ca0 finance-tracker-web:0c1bfb60edaf76a6085b7a4926cc1c9b2ad09ca0; cat /var/lib/finance-deploy/last-good; }
```

You should see `0c1bfb60edaf76a6085b7a4926cc1c9b2ad09ca0`; the api's and the web's previous images twice each (step
2's running images, IMP-1's api and UX-17's web); and `last-good` with `commit=` M and `finish=passed …`.

`rollback.sh 0c1bfb6`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 0c1bfb6
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: 0c1bfb6 fix: the benefit check takes the file's period, …, the commit HEAD's deploy
replaced (…-<M's 7 characters>); its status, its newest line in the history: good`; step 3 the images accepted; step 4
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
`ROLLBACK 0c1bfb6` at its question. It goes to `0c1bfb6`, IMP-1's code and its deploy scripts, on the same V17; no
condition of its own (UX-18 writes no row). A scheduled shutdown, however near, is only a warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 0c1bfb6
```

## IMP-1's deploy checklist with the suite

**Commit to deploy (M):** IMP-1's commit (subject ending "(IMP-1)"), on top of IMP-1-doc's
`056ee8153a72a2c4358eab2eebfa240812fbe8a5`; the commit the PM names in full once it is accepted. M holds this
checklist, so the checklist can't name M's hash itself: every block below that takes it says `<M>`; type M's full hash
(40 characters) there before pasting the block (D-226). Pasted as it is, bash reads `<M>` as a redirection and runs
nothing of the line. **Stage:** `IMP-1` (`deploy/checks/IMP-1.sql` and `IMP-1.expected`, UX-17's 12 lines unchanged,
D-768: Flyway V17, the column `ledger_member.shows_payees`, its check and its trigger, no PAYMENT link outside its
member's personal ledger or of a settlement, no record with another ledger's category, no categorized posting outside
equity, no entry's payee and no posting's counterparty of another ledger than the entry's, no categorized posting on
another personal ledger's category, no unbalanced entry; no count that an import, a user or a member's switch changes;
tried on a throwaway database migrated to V17). IMP-1 is the fix of D-758: a member's import compares his benefit rows
with his shares of the incomes the others received from the later of his join date and the file's first row date, not
from his join date (D-767). **Backend only, no migration**: the import report's benefit months and their warnings; no
API's shape, stored row, report's figure, other import behaviour or export changed. **The switch:** on
(`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z) before, during and after. **The suite:** from a clean
checkout of M, with `E2E_FAMILY=on`; it replaces the browser checks and the smoke test (D-51, D-56); no spec changes.
**The rollback target:** `388c90a` (UX-17's code) on V17, with no condition of its own: the same schema, and IMP-1
writes nothing an import of `388c90a` doesn't. **No step 12** (D-768): the next run's rehearsal (Import up to
2026-11-30) shows the fix, "Benefit months: … none differ" for the partner. **The time (D-125):** no step between
03:30 and 04:30 UTC; the last block (a rollback for a site that is down) is the exception. This checklist is for this
deploy only.

**When.** At any time the PM chooses, once step 12 of 2026-11-14 is recorded (D-766: this checklist assumes
production runs `388c90a` on V17 with `finish=passed`, 2026-11-14T10:32:58Z, and the 24 numbers step 12 left) and
`main` is at `0442d46` or later, and never during a step 12.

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

- `run` is the clone's script, `388c90a`'s (bash reads it, with `common.sh`, before the merge): its step 1.1 refuses a
  scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-126, D-128, D-131); its gate
  (1.5) counts only the check runs of `ci.yml`'s runs (D-280) on M itself. Step 1.3 requires M to be `origin/main`
  after `git fetch` and a fast-forward of `HEAD` (`388c90a`, or `0442d46` if the clone was pulled since: either way
  a fast-forward), lists the commits from `388c90a` to M (seven: `c877ba3` UX-17-doc, `0442d46` DOC-1, `22866b7`
  DOC-1b, `718546a` DOC-1c, `9c26053` R-NOV, `056ee81` IMP-1-doc, and M), `Migrations added: none`, and under
  `deploy/` three files: `RUNBOOK.md`, `checks/IMP-1.expected` and `checks/IMP-1.sql`. `finance.caddy`, the postgres
  service and `pg-backup/finance.conf` don't change.
- `backend/` changes: the api's image is new and its container recreated; the api's restart ends signed-in sessions,
  which sign in again. `frontend/` changes only in a test (`src/UX13.test.tsx`, DOC-1c), which no built file holds: the
  web image is built again and its content may be the running one's (its container then not recreated, as the api's at
  UX-14's deploy) or new; either is fine, and the scripts compare by content (D-711).
- The Flyway lines (D-519): each is what that container's own start printed. The pre-flight reads UX-17's api, which
  started on V17 already there (10:14:50Z, 2026-11-14, or a later reboot's start): `Schema "app" is up to date. No
  migration necessary.` After the deploy the same line from the new api's start; never `Successfully applied`.
- 1.7 and 4.3 count the numbers with `numbers.sql` (24 numbers, unchanged), the same before and after.
- 3.2 keeps the running images (UX-17's, api `cdb907c2…`, web `135a0325…`) as
  `:388c90a1a5aaafd80cd58754e22e787cb357d103` and `:previous`; `/root/finance-tracker.previous` then names `388c90a`.
- 4.4 compares `IMP-1.sql`'s output with `IMP-1.expected`. A difference in any line is a fault: stop and send the diff.
- **The rollback target after this deploy is `388c90a`**, with no condition of its own. `388c90a`'s import compares a
  member's benefit months from his join date again (D-757's warnings for a file that starts later).

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with IMP-1's subject (on `feature/family-budget`); `origin/main`
`0442d463d15ae4c155770b030441060cfd9616c6` (DOC-1); `origin/feature/family-budget` M if M is pushed,
else `0442d463d15ae4c155770b030441060cfd9616c6` too; five commits in `origin/main..feature/family-budget`, M,
`056ee81` (IMP-1-doc), `9c26053` (R-NOV), `718546a` (DOC-1c) and `22866b7` (DOC-1b) (any other: the PM restates this
checklist's commits); `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`, another hash, or
any line of `git status`: stop and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted IMP-1
and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see `Updating 0442d46..<M's 7 characters>` and `Fast-forward` for the merge (or `Already up to date.` if
`main` is at M already), the push of both branches (or `Everything up-to-date`), and M in full with its parent
(`056ee8153a72a2c4358eab2eebfa240812fbe8a5`) and its subject. A dirty tree stops the chain before the merge, with no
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
- `Clone: 388c90a1a5aaafd80cd58754e22e787cb357d103 feat: the dashboard leaves out what has nothing posted, a demo of
  36 months, D-684 to D-708 (UX-17)` (or `0442d463d15ae4c155770b030441060cfd9616c6` DOC-1's, if the clone was pulled
  since: no stop, say so); `git status --short` printing **nothing**; `previous file:
  28c0cee3bcad9126da3e144d95f4cf7c632fb623`.
- `last-good`, `contents` and the history's last lines as UX-17's `finish` left them: `commit=388c90a…`, its two
  images and contents (api `sha256:cdb907c2…`, content `sha256:dfdb19c4…`; web `sha256:135a0325…`, content
  `sha256:b3e623b4…`), `source=deploy`, `finish=passed 2026-11-14T10:32:58Z …`; the history ending with UX-17's `good
  388c90a…` (its rollback acceptance, refused, wrote no line; step 12 writes none); the newest run folder UX-17's
  rollback acceptance's, `2026-11-14T103325Z-rollback-28c0cee`. Compare these lines with UX-17's row in "Deployed
  revisions".
- Both containers on UX-17's images, started at UX-17's run, 2026-11-14T10:1xZ (or at the reboot scheduled for
  2026-11-15T04:00:00Z or a later one: not a stop, but say so); `:previous` and
  `:28c0cee3bcad9126da3e144d95f4cf7c632fb623` UX-16's running images (api `b3c23c23…`, web `32bd7c09…`), as UX-17's run
  kept them; `:latest` the running images (or an image of the same content, D-711).
- D-519: this block prints the running images in full (`last-good`, `contents`, the containers' image IDs and
  contents, `docker image ls --no-trunc` and the tags' contents); send them as printed, so that "Deployed revisions"
  records them in full.
- The api's start, the line UX-17's container printed itself (D-519): `Schema "app" is up to date. No migration
  necessary.` (V17 was there before it started), the D-25 line "on" and `Started FinanceTrackerApplication`; `1`; `600
  root` for `.env` and its copies.

If anything differs, stop and send it to the PM: a difference in the images or `last-good` changes what 3.2 does.

**3. On the server: verify, read only**, with the running script.

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-17
```

You should see `verify UX-17 at 388c90a …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V17, the D-25 line "on", `UX-17.expected`'s
12 lines, and the 24 numbers (after step 12 of 2026-11-14: `entries=43024`, `family_records=12634`, `users=4`, unless
a participant wrote since). Keep them: step 4 prints them again and step 7 compares with them.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> IMP-1
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot at least 2 hours away; less, and it refuses
  here).
- 1.2: `HEAD: 388c90a feat: the dashboard leaves out what has nothing posted, …` (or `0442d46`'s), the running
  images, `Last good deploy: 388c90a … (deploy)`, status `good`, both images "the recorded image", the read-only role's line.
- 1.3: the fetch; the commits from `388c90a` to M, seven: `c877ba3`, `0442d46`, `22866b7`, `718546a`, `9c26053`,
  `056ee81` and M (fewer if the clone was pulled since, from its HEAD); `Migrations added: none`; under `deploy/`:
  `RUNBOOK.md`, `checks/IMP-1.expected`, `checks/IMP-1.sql`.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (Backend, Dependency updates, Deploy scripts, Frontend, Web image)` (15 with a review branch's run), CI's own
  only (D-280). 1.6: the IMP-1 files. 1.7: step 3's 24 numbers.
- 1.8: a fresh dump, `PASS`, the before-dump preserved with its SHA-256. Note the dump's name.
- 2: `Deploy <M's 7 characters> (<its subject>), stage IMP-1, over 388c90a.`; type the 7 characters.
- 3.1: `Fast-forward`. 3.2: `388c90a`'s images kept as `:388c90a1a5aaafd80cd58754e22e787cb357d103` and `:previous`,
  the oldest kept revision's tags removed. 3.3: api built (new content: the import), web built (its content the running
  one's, or new). 3.4: the api recreated, the web recreated only for new content. 3.5:
  `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5 as expected`.
- 4.1: `Schema "app" is up to date. No migration necessary.` (the new api's own start, D-519), `Latest row: 17 member
  shows payees true; the highest migration in <M>: V17`. No `Successfully applied` line: that would be a fault, stop.
  4.2: the D-25 line "on". 4.3: `The same numbers`. 4.4: `IMP-1.expected`'s 12 lines. 4.5: `finance.conf: not
  installed (unchanged)`. 4.6: an after-dump, `PASS`.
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
passed`, `export passed`, `family F8d passed`, `import passed`, `member import passed`, `new-family skipped` (D-163,
local only), `time-zone passed` (2 tests), `dashboard passed`, `new-entry passed`, `payees passed`, `themes passed`,
`entries passed`, `accounts passed`, `account passed`, `demo passed`, `cleanup passed`, both accounts signed in, their
data deleted and signed out, `Password search over the artifacts: 0 hits`, `Result: PASSED` (19 passed and
`new-family` skipped, as step 12's run of 2026-11-14).

If any spec fails, or the cleanup does: don't run the suite again and don't run `finish`; send the whole summary to the
PM, who decides (D-58, D-59).

Left to check by hand, before `finish`: nothing. The fix itself shows only in an import of a file that starts after a
member's join date, which the suite's `member import` spec doesn't run and production's participants run only in step
12: the next run's rehearsal shows it (D-768), and `MemberImportApiTests` proves it in CI.

**6. On the server: finish**, only after step 5, alone in its block; `yes` to both only if step 5's summary says
`Result: PASSED` with 0 password hits; otherwise `no` to both.

```bash
# On the server: only after the end-to-end suite of step 5 (the browser checks and the smoke test)
cd /opt/finance-tracker && deploy/deploy.sh finish
```

You should see `Finish of /var/lib/finance-deploy/runs/<UTC time>-<M's 7 characters>`, its `Scheduled shutdown:` line,
the pages 5 of 5, the two answers, "Family numbers after the smoke test: the family lines as before the deploy", the
images and "Done". After `no`: `NOT PASSED: …`, exit status 3, and the rollback command, which isn't run.

**7. On the server: verify IMP-1, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify IMP-1
```

You should see `verify IMP-1 at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V17, the D-25 line "on", `IMP-1.expected`'s 12 lines, and step 3's 24 numbers, the
same. A participant writing meanwhile explains a difference in his own lines only; judge it before going on. From
IMP-1's deploy on, step 12's 12.1 and 12.10 use `verify IMP-1`, and 12.11 checks out M.

**8. Acceptance: `rollback.sh 388c90a` goes to its question**, changing nothing. The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:388c90a1a5aaafd80cd58754e22e787cb357d103 finance-tracker-web:388c90a1a5aaafd80cd58754e22e787cb357d103; cat /var/lib/finance-deploy/last-good; }
```

You should see `388c90a1a5aaafd80cd58754e22e787cb357d103`; the api's and the web's previous images twice each (step
2's running images, as UX-17's `finish` left them); and `last-good` with `commit=` M and `finish=passed …`.

`rollback.sh 388c90a`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 388c90a
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: 388c90a feat: the dashboard leaves out what has nothing posted, …, the commit HEAD's deploy
replaced (…-<M's 7 characters>); its status, its newest line in the history: good`; step 3 the images accepted; step 4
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
`ROLLBACK 388c90a` at its question. It goes to `388c90a`, UX-17's code and its deploy scripts, on the same V17; no
condition of its own (IMP-1 writes no row of its own). A scheduled shutdown, however near, is only a
warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 388c90a
```

## UX-17's deploy checklist with the suite

**Commit to deploy (M):** UX-17's commit (subject ending "(UX-17)"), on top of UX-16-doc's
`ae75d41a6d209266825140c08d3ae6f386ff02cd`; the commit the PM names in full once it is accepted. M holds this
checklist, so the checklist can't name M's hash itself: every block below that takes it says `<M>`; type M's full hash
(40 characters) there before pasting the block (D-226). Pasted as it is, bash reads `<M>` as a redirection and runs
nothing of the line. **Stage:** `UX-17` (`deploy/checks/UX-17.sql` and `UX-17.expected`, UX-16's 12 lines unchanged,
D-707: Flyway V17, the column `ledger_member.shows_payees`, its check and its trigger, no PAYMENT link outside its
member's personal ledger or of a settlement, no record with another ledger's category, no categorized posting outside
equity, no entry's payee and no posting's counterparty of another ledger than the entry's, no categorized posting on
another personal ledger's category, no unbalanced entry; no count that an import, a user or a member's switch changes;
tried read only on the dev stack's database at V17). UX-17 leaves out of the dashboard what has nothing posted: a
comparison in each currency, empty leading rows, charts and daily spending panels, and an empty comparison month in the
hover panel (D-684 to D-687); the demo covers 36 months whose years differ, its family budget the same months, and the
dashboard opens "Past year" after loading it (D-688 to D-692); the landing page's two screenshots (D-693). **Backend and
frontend, no migration** (D-694): the api's demo (what `POST /api/demo-data` writes for a new load) and the web; no
API's shape, stored row, report's figure, import or export changed; demos already loaded stay as they are. **The
switch:** on (`FAMILY_LEDGERS_ENABLED=true` since 2026-10-03T09:25:40Z) before, during and after. **The suite:** from a
clean checkout of M, with `E2E_FAMILY=on`; it replaces the browser checks and the smoke test (D-51, D-56); the new
`demo` spec checks D-692's "Past year" after the load and D-685's comparisons on the demo (D-702). **The rollback
target:** `28c0cee` (UX-16's code) on V17, with no condition of its own: the same schema, and a demo loaded under
UX-17 is ordinary entries and family records, valid under UX-16's code (D-694). **The time (D-125):** no step between
03:30 and 04:30 UTC; the last block (a rollback for a site that is down) is the exception. This checklist is for this
deploy only.

**When.** At any time the PM chooses, once UX-16's deploy is done and finished (D-676: this checklist assumes
production runs `28c0cee` on V17 with `finish=passed`, 2026-11-13T20:32:54Z) and UX-16-doc is on `origin/main`.
UX-17 changes nothing of the import or the export, so a step 12 rehearsed on `28c0cee` holds for M.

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

- `run` is the clone's script, `28c0cee`'s (bash reads it, with `common.sh`, before the merge): its step 1.1 refuses a
  scheduled shutdown less than 2 hours away, a passed one, or a file it can't parse (D-126, D-128, D-131); its gate
  (1.5) counts only the check runs of `ci.yml`'s runs (D-280) on M itself. Step 1.3 requires M to be `origin/main`
  after `git fetch` and a fast-forward of `HEAD` (`28c0cee`), lists the commits from `28c0cee` to M (two: `ae75d41`,
  UX-16-doc, and M), `Migrations added: none`, and under `deploy/` three files: `RUNBOOK.md`, `checks/UX-17.expected`
  and `checks/UX-17.sql`. `finance.caddy`, the postgres service and `pg-backup/finance.conf` don't change.
- `backend/` and `frontend/` change (and `e2e/` and the docs, in no image): both images are new and both containers
  recreated, as at UX-15's deploy; the api's restart ends signed-in sessions, which sign in again.
- The Flyway lines (D-519): each is what that container's own start printed. The pre-flight reads UX-15's api, which
  started on V17 already there (14:26:17Z, 2026-11-13, or a later reboot's start): `Schema "app" is up to date. No
  migration necessary.` After the deploy the same line from the new api's start; never `Successfully applied`.
- 1.7 and 4.3 count the numbers with `numbers.sql` (24 numbers, unchanged), the same before and after: the deploy
  loads no demo.
- 3.2 keeps the running images (api `b3c23c23…`, UX-15's, and web `32bd7c09…`, UX-16's, as UX-16's `finish` left them)
  as `:28c0cee3bcad9126da3e144d95f4cf7c632fb623` and `:previous`; `/root/finance-tracker.previous` then names `28c0cee`.
- 4.4 compares `UX-17.sql`'s output with `UX-17.expected`. A difference in any line is a fault: stop and send the diff.
- A demo load takes longer now: 5 to 7 s on the laptop's dev stack against 1 s before (D-706); the suite's
  `loadDemoData` waits up to 60 s for it.
- **The rollback target after this deploy is `28c0cee`**, with no condition of its own. `28c0cee`'s api writes the demo
  of six months again for a new load, and its web shows every comparison column, dashes and all, and opens the demo's
  whole period after loading it.

**0. On the laptop, read only: where things stand.** Before anything else; type M.

```bash
# On the laptop
cd ~/dev/finance-tracker && M=<M> && git fetch origin && git --no-pager log -1 --format='HEAD %H %s' && git --no-pager log -1 --format='origin/main %H' origin/main && git --no-pager log -1 --format='origin/feature/family-budget %H' origin/feature/family-budget && git --no-pager log --oneline origin/main..feature/family-budget && { git merge-base --is-ancestor origin/main "$M" && echo FF-OK || echo NOT-FF; } && git status --porcelain
```

You should see `HEAD` M with UX-17's subject (on `feature/family-budget`); `origin/main`
`ae75d41a6d209266825140c08d3ae6f386ff02cd` (UX-16-doc); `origin/feature/family-budget` M if M is pushed,
else `ae75d41a6d209266825140c08d3ae6f386ff02cd` too; one commit in `origin/main..feature/family-budget`, M (any other: the
PM restates this checklist's commits); `FF-OK`; and nothing from `git status --porcelain`. `NOT-FF`, another hash, or
any line of `git status`: stop and tell the PM.

**1. On the laptop: `main` and `feature/family-budget` to M, the push, and CI on M.** Only once the PM has accepted UX-17
and named M.

```bash
# On the laptop
cd ~/dev/finance-tracker && git checkout feature/family-budget && test -z "$(git status --porcelain)" && git checkout main && git merge --ff-only feature/family-budget && git push origin main feature/family-budget && git --no-pager log -1 --format='%H %P %s'
```

You should see `Updating ae75d41..<M's 7 characters>` and `Fast-forward` for the merge (or `Already up to date.` if
`main` is at M already), the push of both branches (or `Everything up-to-date`), and M in full with its parent
(`ae75d41a6d209266825140c08d3ae6f386ff02cd`) and its subject. A dirty tree stops the chain before the merge, with no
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
- `Clone: 28c0cee3bcad9126da3e144d95f4cf7c632fb623 fix: the frontend's lock made again with CI's npm, npm ci from a
  clean copy for a changed lock, D-668 to D-674 (UX-16)`; `git status --short` printing **nothing**; `previous file:
  56c51bb8b0da1705b9c0624645cc0692025d2252`.
- `last-good`, `contents` and the history's last lines as UX-16's `finish` left them: `commit=28c0cee…`, its two
  images and contents (api `sha256:b3c23c23…`, content `sha256:8f0c568a…`; web `sha256:32bd7c09…`, content
  `sha256:e1aefb23…`), `source=deploy`, `finish=passed 2026-11-13T20:32:54Z …`; the history ending with UX-16's `good
  28c0cee…` (its rollback acceptance, refused, wrote no line); the newest run folder UX-16's rollback acceptance's,
  `…-rollback-56c51bb`. Compare these lines with UX-16's row in "Deployed revisions".
- The api's container on UX-15's image, started at UX-15's run, 2026-11-13T14:26:11Z, and the web's on UX-16's,
  started at UX-16's run, 2026-11-13T20:2xZ (or either at a later reboot: not a stop, but say so); `:previous` and
  `:56c51bb8b0da1705b9c0624645cc0692025d2252` UX-15's images (api `b3c23c23…`, web `8729ec22…`), as UX-16's run kept
  them; `:latest` the running images.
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
cd /opt/finance-tracker && deploy/deploy.sh verify UX-16
```

You should see `verify UX-16 at 28c0cee …: OK`, its `Scheduled shutdown:` line, both images "the recorded image",
`Image store: containerd, platform linux/amd64`, the pages 5 of 5, Flyway V17, the D-25 line "on", `UX-16.expected`'s
12 lines, and the 24 numbers (after UX-16: `entries=42743`, `family_records=12549`, `users=4`, unless a participant
wrote since). Keep them: step 4 prints them again and step 7 compares with them.

**4. On the server: the deploy**, alone in its block, not between 03:30 and 04:30 UTC; type M's 7 characters at the
confirmation.

```bash
# On the server
cd /opt/finance-tracker && deploy/deploy.sh run <M> UX-17
```

It prints ("Deploying with deploy.sh" lists the steps):

- 1.1: `Tools present: …` and `Scheduled shutdown: none (…)` (or a reboot at least 2 hours away; less, and it refuses
  here).
- 1.2: `HEAD: 28c0cee fix: the frontend's lock made again with CI's npm, …`, the running images, `Last good deploy:
  28c0cee … (deploy)`, status `good`, both images "the recorded image", the read-only role's line.
- 1.3: the fetch; the commits from `28c0cee` to M, two: `ae75d41` and M; `Migrations added: none`; under `deploy/`:
  `RUNBOOK.md`, `checks/UX-17.expected`, `checks/UX-17.sql`.
- 1.4: `deploy/finance.caddy and the postgres service unchanged`. 1.5: `CI: 10 check runs, every one completed with
  success (Backend, Dependency updates, Deploy scripts, Frontend, Web image)` (15 with a review branch's run), CI's own
  only (D-280). 1.6: the UX-17 files. 1.7: step 3's 24 numbers.
- 1.8: a fresh dump, `PASS`, the before-dump preserved with its SHA-256. Note the dump's name.
- 2: `Deploy <M's 7 characters> (<its subject>), stage UX-17, over 28c0cee.`; type the 7 characters.
- 3.1: `Fast-forward`. 3.2: `28c0cee`'s images kept as `:28c0cee3bcad9126da3e144d95f4cf7c632fb623` and `:previous`,
  the oldest kept revision's tags removed. 3.3: api built (new content: the demo), web built. 3.4: both recreated. 3.5:
  `api: healthy, web: healthy`. 3.6: `Pages: 5 of 5 as expected`.
- 4.1: `Schema "app" is up to date. No migration necessary.` (the new api's own start, D-519), `Latest row: 17 member
  shows payees true; the highest migration in <M>: V17`. No `Successfully applied` line: that would be a fault, stop.
  4.2: the D-25 line "on". 4.3: `The same numbers`. 4.4: `UX-17.expected`'s 12 lines. 4.5: `finance.conf: not
  installed (unchanged)`. 4.6: an after-dump, `PASS`.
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
passed`, `export passed`, `family F8d passed`, `import passed`, `member import passed`, `new-family skipped` (D-163,
local only), `time-zone passed` (2 tests), `dashboard passed`, `new-entry passed`, `payees passed`, `themes passed`,
`entries passed` (since UX-17 the demo opening "Past year", and its filters within "Last 3 months"), `accounts
passed`, `account passed`, `demo passed` (UX-17: "Past year" after the load with 13 months and the previous year's
markers, both comparison columns on "This month" and "Previous month", the demo's first month with neither, and in
each currency a day where dollars have no "Previous period" and euros do, D-702), `cleanup passed`, both accounts
signed in, their data deleted and signed out, `Password search over the artifacts: 0 hits`, `Result: PASSED`. The run
takes longer than UX-16's, as every spec that loads the demo waits for 36 months of it.

If any spec fails, or the cleanup does: don't run the suite again and don't run `finish`; send the whole summary to the
PM, who decides (D-58, D-59).

Left to check by hand, before `finish`: nothing. The look of the dashboard on the new demo is in UX-17's report (its
screenshots, from the demo on the local stack, `data/private/ui/UX-17/`). A browser that had the app open keeps the old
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

**7. On the server: verify UX-17, read only.**

```bash
# On the server (read only)
cd /opt/finance-tracker && deploy/deploy.sh verify UX-17
```

You should see `verify UX-17 at <M's 7 characters> …: OK`, its `Scheduled shutdown:` line, both images "the recorded
image", the pages 5 of 5, Flyway V17, the D-25 line "on", `UX-17.expected`'s 12 lines, and step 3's 24 numbers, the
same. A participant writing meanwhile explains a difference in his own lines only; judge it before going on. From
UX-17's deploy on, step 12's 12.1 and 12.10 use `verify UX-17`.

**8. Acceptance: `rollback.sh 28c0cee` goes to its question**, changing nothing. The rollback state, before:

```bash
# On the server (read only)
cd /opt/finance-tracker && { cat /root/finance-tracker.previous; docker image inspect -f '{{.Id}}' finance-tracker-api:previous finance-tracker-web:previous finance-tracker-api:28c0cee3bcad9126da3e144d95f4cf7c632fb623 finance-tracker-web:28c0cee3bcad9126da3e144d95f4cf7c632fb623; cat /var/lib/finance-deploy/last-good; }
```

You should see `28c0cee3bcad9126da3e144d95f4cf7c632fb623`; the api's and the web's previous images twice each (step
2's running images, as UX-16's `finish` left them); and `last-good` with `commit=` M and `finish=passed …`.

`rollback.sh 28c0cee`, alone in its block; type `no` at its question.

```bash
# On the server: type no at the question
cd /opt/finance-tracker && deploy/rollback.sh 28c0cee
```

You should see in step 1 `Scheduled shutdown: none (…)` (a scheduled one would only be a `WARNING`) and the image store
and platform; step 2 `Target: 28c0cee fix: the frontend's lock made again with CI's npm, …, the commit HEAD's deploy
replaced (…-<M's 7 characters>); its status, its newest line in the history: good`; step 3 the images accepted; step 4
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
`ROLLBACK 28c0cee` at its question. It goes to `28c0cee`, UX-16's code and its deploy scripts, on the same V17; no
condition of its own (a demo loaded under UX-17 is ordinary rows). A scheduled shutdown, however near, is only a
warning here (D-126, D-131).

```bash
# On the server: only for a failed deploy where the site is down
cd /opt/finance-tracker && deploy/rollback.sh 28c0cee
```
