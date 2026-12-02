# Runbook archive: older blocks of "Production now"

Moved verbatim from [deploy/RUNBOOK.md](../../deploy/RUNBOOK.md) (D-1447, D-1448); only link targets differ. Newest first.

### Production now

**Added by OPS-6b's commit C (2026-11-17, after OPS-6's part A):** the app runs `d6f6f3664694ba6dbe7b1ad0dacafd8e480c85b2` (OPS-6's A: `deploy.sh db-image`, run's guard for an applied postgres pin, the index query; no migration, no application change), Flyway V18, `last-good` naming `d6f6f36` (`finish` passed 2026-11-17T19:18:33Z); both images are OPS-5's (the builds were from cache, the same content) and neither container was recreated. The rollback state is `rollback.sh 132670e`, unconditional. **The app's database is still `postgres:17.11@sha256:d74eeac9…`** (created 2026-11-16T16:32:47Z); `postgres:17.12@sha256:0d938e97…` is on the host, pulled by the refused `db-image` and unused (D-947 keeps 17.11). The clone is at `d6f6f36`; `origin/main` was `618ba4d` (B, not deployed) until OPS-6b's history is pushed (D-962). The auth stack is as OPS-5 left it. The 24 numbers are still OPS-4's baseline.

**Added by OPS-6's first commit (2026-11-17, after OPS-5's deploy):** the app runs `132670ec0a9241955f9f5e05c9a37b3d0b479adc` (OPS-5: step 3.7, `prune-cache`, `verify`'s comparison; no migration; no application change), Flyway V18, `last-good` naming `132670e` (`finish=passed 2026-11-17T11:37:56Z`), the api image `sha256:35efe359536ad0ece70e13c111efad1dec7b3597a9bac9c525ddb005be376c91` (content `sha256:c8b68ed7…`, started 11:31Z) and the web the running one (content `sha256:ad3c147b…`). The rollback state is `rollback.sh 7fae522`, unconditional (the same code and schema; `:previous` holds `7fae522`'s images). The auth server runs auth_server's `b809f9d09e7f340ff34782db4488008adfebc786` (`/opt/auth/.deployed-revision` `b809f9d 20261117T085513Z`; newest backup `/root/auth-sync-backups/20261117T085513Z/`): **Postgres 16.16** (`sha256:dd2bf3ce…`, started 2026-11-17T08:55:15Z), **Caddy 2.11.9** (`sha256:4e2425f6…`, started 08:55:21Z) and Keycloak 26.8.2, not restarted (since 2026-11-16T16:32:47Z); the auth stack's way back is the old compose file from that backup and `docker compose up -d` (OPS-5's checklist, part A). Docker 29.10.0. **Disk after OPS-5's `prune-cache`:** `/` 17G used, 19G free (48%), against 22G used, 14G free (62%) before it; the build cache 272 records, 8.159GB (was 445 records, 13.71GB); from the next deploy step 3.7 bounds it by itself (D-940). **UptimeRobot is configured** (D-335, 2026-11-17, free plan, the owner's own account; see [UptimeRobot](../../deploy/RUNBOOK.md#uptimerobot-d-335)): two HTTP(S) monitors, every 5 minutes, email alerts; the api isn't covered by it. The 24 numbers are still OPS-4's baseline (2026-11-16 16:32Z). Where the paragraphs below say that UptimeRobot's setup "isn't reported yet" or name `7fae522` as what runs, this paragraph replaces them.

**Added by OPS-5's first commit (2026-11-16, after OPS-4's deploy, which changed the auth stack and the host only):** the app is as the next paragraph says (`7fae522`, `last-good` unchanged, no app container recreated by OPS-4 except the daemon's restart of 16:33Z, which restarted every container on the same images). The auth server runs auth_server's `3c7b6bab43b3a4a906573640e1b426d6b7943ed9` (`/opt/auth/.deployed-revision` `3c7b6ba 20261116T161042Z`; newest backup `/root/auth-sync-backups/20261116T161042Z/`): Keycloak **26.8.2** (`sha256:c68e286cacd87b942ac1939a0a1481461109d6acd3a57dc496969a319a76bbf0`, started 2026-11-16T16:10:45Z), Postgres 16.15 and Caddy 2.11.4, unchanged (Postgres 16.16 and Caddy 2.11.9 are D-936's, OPS-5). Docker is **29.10.0** (the host's upgrade of 16:33Z, D-925). The auth rollback point is `auth-2026-11-16T1609Z.dump` (the pre-upgrade dump, restored with 26.7.4, auth_server's PRODUCTION.md "Upgrading Keycloak"). The family numbers a checklist expects from `verify` are the 24 numbers of 2026-11-16 16:32Z in OPS-4's row of "Deployed revisions" (`entries=43029`, `family_records=12635`, `family_shares=24000`, `accounts=75`, `categories=93`, `counterparties=1416`, `family_journal=12648`, `family_links=36430`, the rest as BATCH-1's), not the numbers of BATCH-1's own row (13:13Z): the owner's use of his second account lowered them (D-936's record).

As of 2026-11-16, after BATCH-1's deploy (`finish` passed at 13:12:17Z; `verify BATCH-1` OK at 13:13:00Z; its rollback acceptance refused at its confirmation, nothing changed; recorded by D-928):

- `7fae5223d89babb92db4987d1cf35a7b9d885fb4` (BATCH-1: ENT-1 `9b53332`, ENT-2 `5f2b5b1`, ENT-3 `fb59451`, ENT-3b `1ddce05`, REH-1 `e639681`, ENT-4 `49d8ead` and BATCH-1b, D-867 to D-920; no migration) on Flyway V18, `last-good` naming `7fae522` (`finish=passed 2026-11-16T13:12:17Z`), on FX-1's `3a59219300bf150ee6eb68a9e41edfd757e7e460` (deployed 2026-11-15, V18). The containers run api `sha256:3cdc2d5ae6989fc483f9dadfe356db092160bb7239748c1b3aaf9f1f6e28ae7f` (content `sha256:e7be308846808b5ee39916fa3303e635f7dfa512a1bb57c0ceed0c7d6bcaadc2`, started 2026-11-16T08:35:30Z) and web `sha256:6fc2258ed5ceef99411b31a6c0e3b4ccb2bc58e040422c36d9aebc0a4078c2a3` (content `sha256:ad3c147bc14858325af5d1c1800e2ad2071b77ffc9eb467696e0e2545d0986bb`). The family switch is on. The 24 numbers of its `verify` are in BATCH-1's row of "Deployed revisions" (`entries=43919`, `family_ledgers=2`, the second being the demo household of the owner's own second account, D-916); a checklist expects the numbers its own `verify` printed.
- The rollback state: `rollback.sh 3a59219`, **unconditional** (images only, V18 to V18): `:previous` and `:3a59219300bf150ee6eb68a9e41edfd757e7e460` hold FX-1's images (api `fa1fe1e7…`, web `69367467…`). Below it the earlier rollback states of this section apply, one step at a time, and below V18 only by FX-1's checklist's database step (D-859). The deploy dumps: BATCH-1's before `finance-2026-11-16T0834Z.dump` (SHA-256 `2f7c10fa…`) and after `finance-2026-11-16T0835Z.dump` (`f6c53059…`), on the server until about 2026-11-30 (the laptop's pull not recorded); FX-1's dumps' names are not recorded.
- The end-to-end suite from `7fae522` passed on production after BATCH-1's deploy on its first run (2026-11-16, 08:36:14Z to 08:41:20Z, clean tree, `E2E_FAMILY=on`, 19 passed, `new-family` skipped by design, 0 password hits, `Result: PASSED`); from `3a59219` after FX-1's (2026-11-15, 16:21:37Z to 16:26:35Z, 19 passed). "CI on Ubuntu 26.04": #39 (id `43873769623`) for `7fae522`, #38 (id `43735838672`) for `3a59219`, success.
- The next step 12 (Import up to 2026-11-30) runs on the code production runs then (`7fae522`); its 12.1 and 12.10 use `verify BATCH-1`, and 12.11 checks out `last-good`'s commit (D-765).
- The auth server is unchanged by BATCH-1: auth_server's `8b19e36` below.

What follows is the state of 2026-11-15, as UX-19's record wrote it; it stays for what it says of the older commits and of the auth server (its "rollback state" and "next step 12" bullets are replaced by the bullets above):

As of 2026-11-15, after UX-19's deploy (`finish` passed at 10:46:03Z; `verify UX-19` OK at 10:46:29Z; its rollback
acceptance refused at its confirmation, nothing changed; D-838, D-840):

- `d9cf51f69e9f81420485355a719f91ccd7c8f2f0` (UX-19: the privacy policy's list of what the app keeps in the browser,
  Node 24 for `frontend/`, a test's order independent of the ids' digits, D-818 to D-837; on UX-19's `2b8e620` and
  `b2c4276` and UX-18-doc's `95cf827`; on UX-18's `6296e69ff9c66c824fc15764fedc403fd1c1e2a6`, deployed 2026-11-14: the
  Entries summary shows family records in full, D-796 to D-800; on DOC-2's `288c84f` and DOC-1d's `82af365`, the landing page's text now live; on IMP-1's
  `0c1bfb60edaf76a6085b7a4926cc1c9b2ad09ca0`, deployed 2026-11-14: a member's import compares his benefit months from
  the later of his join date and the file's first row date, D-767; on IMP-1-doc's `056ee81`, R-NOV's `9c26053`,
  DOC-1c's `718546a`, DOC-1b's `22866b7`, DOC-1's `0442d46` and UX-17-doc's `c877ba3`; on UX-17's
  `388c90a1a5aaafd80cd58754e22e787cb357d103`, deployed 2026-11-14: the dashboard leaves out what has nothing posted, a demo of 36
  months, "Past year" after loading it; on UX-16-doc's `ae75d41` and UX-16's `28c0cee`, deployed 2026-11-13, the chart
  in horizontal bars in HTML and CSS; UX-16's first commit `9478ece`, never deployed alone; UX-15-doc's `3785ff8` and
  UX-15's `56c51bb`, deployed 2026-11-13, UX-14-doc's `ed5f2c5` and UX-14's `3ed8515`, deployed 2026-11-12,
  UX-13-doc's `fd33d31` and UX-13's `a406090`, UX-12's `79125a8`, UX-11's `136e5c2`, UX-10's `1edc62c`, UX-9's
  `1417b8f` (V17, 2026-11-11), UX-8's `2e34237`, UX-7's `3d1fcb0`, UX-6's `628a255`, UX-5's `18b86d0`, UX-4's
  `737af9d`, UX-3's `7bacaf0`, UX-2's `3b2206a`, D4c's `df402d0`, UX-1's `9e7aa87`, OPS-3's `b899e3a`, D4b, D4a, D3e,
  D3c with its fixes and acceptances, D3b-accept, D3b, F8f, F8e, F8d, F8c, F8, QA-1 and QA-1b) on Flyway V17,
  `last-good` naming `d9cf51f` (`finish=passed 2026-11-15T10:46:03Z`). Family budgets are switched on since
  2026-10-03T09:25:40Z. The containers run api
  `sha256:a87c23694f4a1f330ab993ed8472cfac27280ddcb228590d54c3c8ec2c8f5545` (content
  `sha256:5e510e50bf7fbad3d180ae086ebb99888cd109a939e09d1bb45dbfea5ef2412e`, started 10:35:40Z) and web
  `sha256:973dd3588d53ce48dcfc38b8d5896273604e94e3eb1a2504bec7ce9756e5baa4` (content
  `sha256:3901f7b53aa58bff54c5db4b6f620e85f2429cf10190dbe2659762d90bcd84c1`), both UX-19's, "the recorded image" for
  `verify`. The host runs Docker 29.9.3 and containerd 2.4.2 since the PM's update of 2026-11-14 (D-812); the reboot
  scheduled for 2026-11-15T04:00:00Z happened, both stacks' containers started at 04:00:21Z (D-839), and none was
  scheduled at UX-19's pre-flight. Demos loaded before UX-17 stay as they were (D-694). UX-19-doc (D-838 to D-841 and
  its own) has no deploy of its own: it changes no image's content, and the next stage's checklist lists it among its
  commits from `d9cf51f`.
- The auth server runs auth_server's `8b19e36c5d8fcdaf1ab09cb3f1eb4da238919182` since 2026-11-15 (UX-19, D-838:
  `/opt/auth/.deployed-revision` `8b19e36 20261115T103055Z`, the sync backup of the two files it replaced
  `/root/auth-sync-backups/20261115T103055Z/`, `keycloak` restarted, started 2026-11-15T10:30:58.248850821Z; the emails
  without the plain link and with the footer "Finance Tracker · app.finance-nl.com", `login-2.css`, and `login.css`
  left unused on the server; its way back is UX-19's checklist's last block). Before it `87b478bd68380be6640771387b2ea0d23d7ff2af` (`/opt/auth/.deployed-revision`
  `87b478b 20261113T134500Z`, the sync backup of the files it replaced `/root/auth-sync-backups/20261113T134500Z/`) with
  the theme `finance-tracker` mounted read-only into `keycloak` (started 2026-11-13T13:45:03Z) and D-621's realm values
  set by kcadm (A8 to A10): `displayName` "Finance Tracker", the three themes `finance-tracker`, SMTP's
  `fromDisplayName` "Finance Tracker"; `automation-cli` disabled again (`401`). Its way back is UX-15's checklist's
  last block (the realm's old values, `displayName` `myapps` by D-628, then, only if `keycloak` fails to start, the sync
  backup's files). The realm's values stay as UX-15 set them (UX-19 changed none). auth_server's UX-19-doc changes
  nothing under `deploy/`, so `.deployed-revision` stays `8b19e36` until the next `sync.sh`, which then sends no file.
  Since OPS-3 (2026-10-27) every
  container of both stacks logs to the journal, Hetzner keeps 7 daily backups of the server, and the monitor runs from
  GitHub ([Monitoring](../../deploy/RUNBOOK.md#monitoring): its schedule runs every few hours, not every 15 minutes, D-332). UptimeRobot
  (D-335): the owner's setup isn't reported yet.
- Since UX-9's V17 every member's payees are hidden until each turns "Your payees" on in a budget's settings (D-483).
- **Both members' histories are imported up to 2026-11-13**: the owner's (D3b-run up to 2026-08-31, corrected in
  11.2a, and step 12 for September, October and to 2026-11-13) and the partner's (D3c-run from his claim of
  2019-12-01, and step 12 likewise). Each imports only his own file (D-175). Step 12's third run (2026-11-14, D-766)
  left the 24 numbers of the **after** of [the figures of 2026-11-13](step-12-figures-2026-09-to-2026-11-13.md#step-12s-figures-2026-11-13):
  `accounts=74`, `categories=92`, `counterparties=1415`,
  `entries=43024`, `family_accounts=2`, `family_import_cutoffs=2`, `family_invites=1`, `family_journal=12646`,
  `family_ledgers=1`, `family_links=36428`, `family_members=2`, `family_members_active=2`, `family_members_former=0`,
  `family_members_left=0`, `family_records=12634`, `family_shares=23998`, `import_batches=12`,
  `imported_entries_deleted=0`, `imported_family_sides=8784`, `outside_their_ledger=0`, `personal_ledgers=4`,
  `personal_members=4`, `settings=4`, `users=4`. These numbers change whenever either of them writes in the app: a
  checklist expects the numbers its own `verify` printed.
- The owner's three personal categories with a family category's code (OTHERINC, CASHBACK, CHARITY) were merged into
  the family's at October's commit (D-224; categories 95 to 92). His rows 211 and 2839, changed in the app, stay as he
  edited them, explained as APP_EDITED (D-218, D-223); so do 1262, 2497 and 2973 (D-323).
- **The next step 12** (**Import up to 2026-11-30**, early December) runs on the import page of the code production runs then
  (`d9cf51f` today), where **Import up to** is typed in the account's date format (D-304). It is rehearsed first from
  production's latest dump with that code (D-220), and its 12.1 and 12.10 use that stage's `verify` (`verify UX-19`
  today, D-840), and 12.11 checks out `last-good`'s commit (D-765). The owner's own sides were stamped by his commit of 2026-11-14 (D-342, 48 of them).
- The rollback state: the previous-commit file names `6296e69` (UX-18, V17), and `:previous` and
  `:6296e69ff9c66c824fc15764fedc403fd1c1e2a6` hold UX-18's images (api `f15fd29e…`, web `366879c4…`, in full in
  UX-18's row). `rollback.sh`'s target is `6296e69`, with no condition of its own (UX-19 has no migration and writes
  no row; D-840); `rollback.sh 6296e69` was refused at its confirmation in the acceptance (run folder
  `2026-11-15T104644Z-rollback-6296e69`). `6296e69`'s web serves the policy without the list of browser storage, and
  its api is the same code. Then `0c1bfb6` (IMP-1, `:0c1bfb60edaf76a6085b7a4926cc1c9b2ad09ca0`, api `8cf6848c…`, web
  `135a0325…`), with no condition of its own; its summary shows family payments under Transfers and shares under Out
  again. Then `388c90a` (UX-17, `:388c90a1a5aaafd80cd58754e22e787cb357d103`, api `cdb907c2…`, web `135a0325…`),
  with no condition of its own; its import compares a member's benefit months from his join date again (D-758's
  warnings). One step further back, as UX-17's acceptance named it: `28c0cee` (UX-16,
  `:28c0cee3bcad9126da3e144d95f4cf7c632fb623`, api `b3c23c23…`, web `32bd7c09…`), with no condition of its own (UX-17
  has no migration, and a demo loaded under it is ordinary rows, D-694). `28c0cee`'s
  api writes the six months' demo again for a new load, and its web shows every comparison column and opens a loaded
  demo's whole period. `28c0cee`'s tags went at UX-19's 3.2, so that step is by its row's images only if they are still
  in the store (not read); the kept tag `:56c51bb…` (UX-15's images) went at UX-18's 3.2, `:3ed8515…`
  (UX-14's) at IMP-1's, `a406090`'s at UX-17's. Whether the api image
  `1a4aab56…` (UX-16's build from cache, D-711) is left after UX-17's 3.5 wasn't read: not recorded. Below `28c0cee`
  it goes one step at a time, as each stage's row names its own way back; below V17 (UX-8's `2e34237`, V16)
  `rollback.sh` has no V17 condition: V16's code ignores `ledger_member.shows_payees`. The
  deploy dumps, each on the server 14 days from its date and on the laptop 60 days from its pull (the laptop's pull
  after UX-13's deploy, `finance-nl-backup-pull.service`, `last_success=2026-11-12T19:29:31Z`, file
  `finance-2026-11-12T1929Z.dump`; UX-8's to UX-13's are on both, D-585; the pulls after UX-14's, UX-15's, UX-16's, UX-17's, IMP-1's, UX-18's and UX-19's
  deploys aren't recorded, D-607, D-641, D-682, D-710, D-775, D-811, D-841, so their dumps are named on the server only): UX-19's before
  `finance-2026-11-15T1034Z.dump` (SHA-256 `f80a9c5a…`), after `finance-2026-11-15T1035Z.dump` (`902ca9ed…`), on the
  server until about 2026-11-29; UX-18's before
  `finance-2026-11-14T2048Z.dump` (SHA-256 `217ecaa8…`), after `finance-2026-11-14T2050Z.dump` (`dfb1fa51…`), on the
  server until about 2026-11-28; IMP-1's before
  `finance-2026-11-14T1644Z.dump` (SHA-256 `f517426b…`), after `finance-2026-11-14T1645Z.dump` (`49ed767f…`), on the
  server until about 2026-11-28; UX-17's before
  `finance-2026-11-14T0936Z.dump` (SHA-256 `14a96817…`), after `finance-2026-11-14T1015Z.dump` (`4592577d…`), on the
  server until about 2026-11-28; UX-16's before
  `finance-2026-11-13T2021Z.dump` (SHA-256 `f60bc56d…`), after `finance-2026-11-13T2022Z.dump` (`3dbffdb1…`), on the
  server until about 2026-11-27; UX-15's before `finance-2026-11-13T1424Z.dump` (SHA-256 `c0c167c2…`), after `finance-2026-11-13T1426Z.dump`
  (`b92c6e8f…`), on the server until about 2026-11-27; UX-14's before `finance-2026-11-12T2222Z.dump` (SHA-256
  `d0e02f60…`), after `finance-2026-11-12T2224Z.dump` (`b0c1857d…`), on the server until about 2026-11-26; UX-13's before `finance-2026-11-12T1924Z.dump` (SHA-256 `ac35d7fb…`), after
  `finance-2026-11-12T1929Z.dump` (`ebe0fa5d…`); UX-12's before `finance-2026-11-12T1634Z.dump` (SHA-256
  `faf7ebe4…`), after `finance-2026-11-12T1636Z.dump` (`22ebbf67…`); UX-11's before `finance-2026-11-12T1247Z.dump` (SHA-256
  `303db2f4…`), after `finance-2026-11-12T1248Z.dump` (`0355cb06…`); UX-10's before `finance-2026-11-12T1010Z.dump`
  (`3a5f6c50…`), after `finance-2026-11-12T1012Z.dump` (`cdbe52b6…`); UX-9's before `finance-2026-11-11T2113Z.dump`
  (`2bf141f0…`, V16), after `finance-2026-11-11T2114Z.dump` (`d9706cc5…`, V17); UX-8's before
  `finance-2026-11-11T1703Z.dump` (`48b513b6…`), after `finance-2026-11-11T1705Z.dump` (`5e631dba…`); all in full in
  their rows. UX-7's before `finance-2026-11-10T2020Z.dump` (SHA-256 `495ad940…`), after
  `finance-2026-11-10T2022Z.dump` (`6449aa46…`); UX-6's: before `finance-2026-11-09T2106Z.dump` (`ccc02a81…`), after
  `finance-2026-11-09T2108Z.dump` (`2d4e75ed…`); UX-5's: before `finance-2026-11-09T1256Z.dump` (`d4c58a66…`), after
  `finance-2026-11-09T1352Z.dump` (`5ac80b23…`); UX-4's: before `finance-2026-11-08T2156Z.dump` (`a0ada685…`), after
  `finance-2026-11-08T2211Z.dump` (`5a7ee0f0…`); UX-3's: before `finance-2026-11-08T0947Z.dump` (`d5c3c765…`), after
  `finance-2026-11-08T1001Z.dump` (`2f9491c2…`); UX-2's: before `finance-2026-11-07T1902Z.dump` (`72475d7d…`), after
  `finance-2026-11-07T1916Z.dump` (`1f4720c3…`); D4c's: before `finance-2026-11-07T1700Z.dump` (`fde9d548…`), after
  `finance-2026-11-07T1705Z.dump` (`75944e0b…`); these on the server until about 2026-11-21 to 2026-11-24 and on the
  laptop until about 2027-01-06 to 2027-01-09. Below that, by restores only, each of which loses everything written
  after its dump:
  - **below the step 12 of 2026-11-14**: B1 `finance-2026-11-14T1520Z.dump` (both participants' run) or B2
    `finance-2026-11-14T1526Z.dump` (the partner's); B3 `finance-2026-11-14T1530Z.dump` is the state step 12 left. On
    the server until about 2026-11-28;
  - **below October's step 12**: B1 `finance-2026-11-05T1754Z.dump` (both participants' October) or B2
    `finance-2026-11-05T1803Z.dump` (the partner's); B3 `finance-2026-11-05T1809Z.dump` is the state step 12 left.
    UX-1's deploy dumps: before `finance-2026-11-05T1836Z.dump` (SHA-256 `771e071f…`), after
    `finance-2026-11-05T1838Z.dump` (SHA-256 `684a2587…`). On the server until about 2026-11-19, on the laptop until
    about 2027-01-04;
  - **below September's step 12**: B1 `finance-2026-10-24T1413Z.dump` or B2 `finance-2026-10-24T1418Z.dump`; **below
    the claim**: `finance-2026-10-24T1123Z.dump` (11.2's). Off the server since about 2026-11-07; on the laptop until
    about 2026-12-23;
  - **below V14**: `finance-2026-10-13T2054Z.dump` (10.2's), which loses both imports. Off the server since
    2026-10-27; on the laptop until about 2026-12-12.

  The server keeps 14 days of nightly dumps (`/var/backups/pg/finance/`), the laptop 60
  (`~/backups/finance-nl-server/finance/`); a deploy's run folder keeps its before-dump 14 days. The way back from the
  family budget is `deploy/deploy.sh switch off`, which leaves the data.
- The end-to-end suite from `28c0cee` passed on production after UX-16's deploy, on its first run (2026-11-13, 20:27:05Z
  to 20:31:21Z, clean tree, `E2E_FAMILY=on`, the pages 2 passed, 18 passed, `dashboard` with its step 14 included,
  `new-family` skipped by design, D-171, 0 password hits, `Result: PASSED`).
- The end-to-end suite from `56c51bb` passed on production after UX-15's deploy, on its first run (2026-11-13, 14:34:58Z
  to 14:39:22Z, clean tree, `E2E_FAMILY=on`, 18 passed, `themes` and `account` included, `new-family` skipped by
  design, D-171, 0 password hits, `Result: PASSED`). The email from production (the checklist's step 5, the owner's,
  optional) isn't recorded (D-641).
- The end-to-end suite from `3ed8515` passed on production after UX-14's deploy, on its first run (2026-11-12, 22:24:43Z
  to 22:28:50Z, clean tree, 17 passed, `new-family` skipped by design, D-171, 0 password hits, `Result: PASSED`).
- The end-to-end suite from `a406090` after UX-13's deploy (2026-11-12, clean tree, `E2E_FAMILY=on`): run 1 (19:30:08Z
  to 19:34:32Z) failed in `accounts` alone, the spec reading the page before the demo's load had committed (D-586,
  fixed in UX-13-doc's `loadDemoData`), 16 passed; run 2 (19:34:57Z to 19:38:59Z) passed, 17 passed, `new-family`
  skipped by design, D-171, 0 password hits, `Result: PASSED`. Run 2 and `finish` came before the PM had run 1's
  summary, outside D-58 and D-59; the PM accepted the deploy afterwards (D-585), and D-588 puts the rule in every
  checklist.
- "CI on Ubuntu 26.04", each `workflow_dispatch` on `main`, attempt 1, success, its four jobs success: for `28c0cee`
  run #33 (id `43502783294`, 20:34:22Z to 20:46:50Z); for `56c51bb`
  run #32 (id `43446553459`, its times not recorded, D-641); for `3ed8515`
  run #31 (id `43320537872`, 22:30:32Z to 22:42:06Z); for `a406090` #30 (id `43292489764`); for `79125a8` #29 (id `43261652273`); for `136e5c2` #28 (id `43222785726`); for `1edc62c` #27 (id `43199661793`); for `1417b8f` #26 (id `43103341479`); for
  `2e34237` #25 (id `43073778796`); for `3d1fcb0` #24 (id `42896765044`).
- `main`, `origin/main` and `origin/feature/family-budget` are at the deployed commit (`28c0cee`), auth_server's
  `origin/main` at `87b478b`; finance's `feature/family-budget` holds UX-16-doc on top, not pushed (D-679). In
  "Later": D-639's five follow-ups of UX-15's review (the emails' plain link and footer, the dim descriptions on "Select
  login method", a check of the theme's tokens against `index.css`, the theme's local storage in the privacy policy),
  the laptop's Node for `frontend/` (D-672), and D-678's two of UX-16's (a value after a marker past its bar's end, the
  hover panel's "(—)"); D-609's two were done in UX-16 (D-654).
- OPS-3's open checks (the nightly dumps' restore line of D-279, the daily log rotation, Hetzner's backups and their
  time, the journal's oldest line at most 15 days old) were done by the owner on 2026-11-15 (D-846): "Deployed
  revisions" has the results in its row "Not a deploy: OPS-3's open checks" of 2026-11-15, and [Hetzner's backups of
  the server](../../deploy/RUNBOOK.md#hetzners-backups-of-the-server) the backups' time (D-847).
- UX-16's, UX-15's, UX-13's to UX-1's, D4c's, R-OCT's, OPS-3's, D4b's, D4a's, D3e's, D3c's, D3b-accept's, D3b's and
  F8f's checklists stay as their records (UX-16's as `28c0cee` committed it, with D-677's differences of the run;
  UX-15's as committed, with D-638's two differences of its output) and are used for no other deploy; UX-14's lives in UX-14's report, not in this runbook (D-612), and is used for no other deploy
  either. A checklist keeps `<M>`
  (D-226); the PM gives its blocks with M filled in, in the chat. Step 12 runs from this runbook on the laptop; its
  server blocks need nothing from the clone.
