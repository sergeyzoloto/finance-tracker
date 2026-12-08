# ADR 0006: History, record versions, snapshots and family acceptance

Status: accepted (HIST-0 drafted it on 2026-11-18; the owner's answers, D-1026 to D-1038, and the PM's decisions
D-1039 to D-1042 were added in HIST-1's first commit, which moved it here). D-989 to D-997 were taken before
HIST-0, D-998 to D-1025 are HIST-0's own, D-1026 to D-1042 the owner's and the PM's. Measurements are in
[0006-measurements.md](0006-measurements.md). The decisions are listed in
[requirements.md](../family-budget/requirements.md) (D-989 to D-1042). Round e-2 of HIST-4 (2026-12-01, 15.17)
settled D-1413 and D-1416 and added D-1417 to D-1421; round e-3 (2026-12-01, 15.18) added D-1422 (amends D-1323 for
restores to an old import's CREATE version) and D-1423 to D-1429; round e-4 (2026-12-01, 15.19) resolved D-1425
(confirmed by Sergey: option b) and added D-1430 to D-1433 (D-1433, a removal by a restore restamps the side, after
review); part f (2026-12-01, 15.20) added the random tests and D-1434 to D-1443 (D-1436 resolved, confirmed by Sergey: option a).

## 1. Context

Today the app keeps history in three unrelated places: `family_record_change` (the family budget's journal,
written by the application, field by field), `import_batch` (one row per committed import) and
`imported_entry_deleted` (a sync memory). A personal entry has no history at all: saving it replaces its
postings and the old values are gone. Sign-in, sign-out and session expiry leave no trace in the app (the HTTP
session is in memory; Keycloak keeps its own login events for 30 days).

Decisions already taken (not reopened here):

- D-989 (PM): HIST-0 is design only.
- D-990 (PM): one model for the action log and record history: every change to a record makes a new immutable
  version, so the log and the history cannot disagree.
- D-991 (PM): a snapshot is a marker of a moment in the history, not a copy; the state then is derived from versions.
- D-992 (Sergey): in a family budget a change by one member reaches the others only when they accept it. Only
  "accept" for now. Until then a member's books keep showing the family ledger as before the change.
- D-993 (Sergey): restoring a snapshot gives "archived" status to every record changed since and makes the
  versions as of the snapshot current again; nothing is lost; the same for one record's earlier version; no
  retention or cleanup yet.
- D-994 (Sergey): versions, snapshots and restore cover personal ledgers and family budgets from the start,
  with notifications for family members.
- D-995 (Sergey): no new version when every field is unchanged; any change makes one; the Excel import follows
  the same rule.
- D-996 (Sergey): "Delete all my data" (D-20) removes the user's history too; the privacy policy states what is
  kept and for how long.
- D-997 (PM): notifications are in-app only.

What the data looks like (rehearsal database, a production restore; details in `measurements.md`):

- 43,029 journal entries, of which **36,433 (85 %) are written by the family posting** into members' ledgers
  (`FAMILY_SHARE`, `FAMILY_PAYMENT`, …). Only 6,596 are a person's own entries. 12,635 family records.
- `posting` holds 86,429 rows but its identity is at 301,258: every save replaces all postings, so about
  215,000 rows were written and deleted. Row-level history would record that churn.
- Family records are almost never edited (13 of 12,635 have a second journal row); the volume is creation:
  about 190 records and 50 personal entries a month. An import reads 7,000 to 20,000 rows and changes 0 to 190.
- The database is 89 MB; exchange rates are 20 MB of it and are shared data.

## 2. Inventory

### 2.1 What one "record" is (D-998)

A record is what a user sees as one thing, saved as one unit:

| record type | unit | stable id | notes |
|---|---|---|---|
| `ENTRY` | a personal `journal_entry` with all its `posting` rows | entry id | the user's own entries, imports included |
| `ACCOUNT` | an `account` row | account id | rename, archive, restore, default currency, `requires_counterparty` |
| `CATEGORY` | a personal `category` row | category id | rename, archive |
| `COUNTERPARTY` | a `counterparty` row | counterparty id | rename, kind, archive (payee created while saving an entry is its own record) |
| `FAMILY_RECORD` | a `family_record` row with its `family_share` rows | record id | expense, income, settlement, refund; the family fields only (D-16: never the payer's account, note or payee) |
| `FAMILY_CATEGORY` | a family `category` row (no `user_id`) | category id | rename, archive, delete |

Not records, so no versions:

- **Derived rows** the family posting writes: `FAMILY_*` entries and their postings, `family_entry_link`,
  `Debt(L)` and placeholder accounts, opening balances and corrections. They are a function of the family
  records and the memberships. They are the 85 % above. Their history is the history of the records.
- **Shared reference data**: ECB and CBR rows of `exchange_rate`, `flyway_schema_history`.
- **Sync state**: `import_hash`, `import_version`, `content_hash`, `imported_*`, `imported_family_side`,
  `imported_entry_deleted`, `family_import_cutoff`. They describe the sync, not the content (D-1006).
- V1's `transactions` and `categories` (dead tables).

Things that change but are not records, so they produce **log events only** (old and new value, no version, no
restore, outside snapshots; D-999): `user_settings` (base currency, share ratio, time zone, date format,
`shows_payees`), the user's manual exchange rates (also removed by the CBR loader's first load, D-858: log it
per affected sub), family ledger settings (name, base currency, split rule), memberships (join, claim, leave,
removal, return, owner), invites (created, revoked, accepted, declined), demo load, delete-all.

### 2.2 Every write path

| path | tables written | history effect |
|---|---|---|
| `EntryService` create / update / delete / `createImported` (REST, import page, `ImportRunner`) | journal_entry, posting, counterparty (payee created), import_batch | one `ENTRY` version per entry per call; delete = version + physical delete (D-1002) |
| `AccountService`, `CategoryService`, `CounterpartyService` | account, category, counterparty | version per row; category delete (family, unused only) = version + delete |
| `StarterLedger` (first sight of a user, `restore` for the demo) | account, category, user_settings, ledger | baseline versions with actor SYSTEM, cause `PROVISION` |
| `DemoLedgerService.load` | everything above, plus a family budget | versions, cause `DEMO`, one change set |
| `ImportService` (importer's own accounts, categories, counterparties, entries; `FamilyRecordService.createForImport` / `settleForImport` / `updateForImport`) | as above plus family_record, family_share, imported_family_side | versions, cause `IMPORT` with the `import_batch` id; unchanged rows write nothing (D-995) |
| `FamilyRecordService` create / update / delete / settle | family_record, family_share, family_record_change | `FAMILY_RECORD` version; a revision (D-1003) |
| `FamilyPostingService` / `CrossLedgerWriter` (post, join, rejoin, `openings`, `replace`, `delete`) | journal_entry, posting, family_entry_link, account | no versions (derived) |
| `CrossLedgerWriter.detach`, `relinkDebt`, `reattach` (leaving, removal, return) | account, category, **posting (category ids moved)** | system writes to a person's entries and categories: `ENTRY` / `CATEGORY` versions, actor SYSTEM, cause `LEAVE` / `RETURN` (the one derived-looking path that changes a real record) |
| `FamilyLedgerService.create`, `merge` (D-11), `importCategory`, `FamilyInviteService.accept` | category, posting, ledger, ledger_member | merge re-points postings and deletes a personal category: `ENTRY` versions and `CATEGORY` delete version, cause `MERGE` |
| `FamilyLedgerService` members, split rule, rename; `FamilyMembershipService`; `LedgerInvites` | ledger, ledger_member, ledger_invite | log events |
| `SettingsService`, `UserSettingsRepository` | user_settings | log event |
| `RateService` manual rates | exchange_rate (user's rows) | log event |
| `EcbRateLoader`, `CbrRateLoader` | exchange_rate (shared) | none (D-858's deletion of manual RUB rows: log per sub) |
| `UserDataService.deleteAll`, SQL functions `release_family_memberships`, `delete_family_ledger`, the runbook's "Delete a user" | everything | erasure path (section 8): deletes history in the same statement set; must be allowed through the `app.writer` guard |
| Flyway migrations | any | baseline job (D-1020), never silent rewrites of versions |

Two consequences. First, the database trigger guards of V7 (`app.writer`) are the model for the backstop
(D-1004). Second, the runbook's SQL and `release_family_memberships` write to tables directly, so they must
learn about versions: `UserDataApiTests` already runs the runbook's statements, so this is testable.

### 2.3 Sign-in, sign-out and session expiry

These are **log events** (`activity_event`), keyed by the Keycloak `sub`, with no email, no IP address and no
user agent (D-1007; Caddy and the app already keep IPs in logs for 15 days, and the policy lists them).

What it needs:

- sign-in: a listener on Spring Security's interactive-authentication success event (oauth2 login). It runs before
  `CurrentUserResolver` provisions the user, so the event has `actor_sub` and no ledger id (a sub, not a foreign
  key). First-ever sign-in is therefore logged before the `users` row exists.
- sign-out: the app's logout success handler (it already ends the Keycloak session) writes `SIGN_OUT`.
- session end by expiry: an `HttpSessionListener.sessionDestroyed` that finds no logout flag in the session writes
  `SESSION_EXPIRED`. `SessionAccessTokenFilter` invalidating a session after a refused refresh writes
  `SESSION_ENDED` with reason `REFRESH_REFUSED`.
- known gap: sessions live in the JVM, so a restart or deploy ends every session without any listener call. The log
  cannot show those ends; the first event after a deploy is a sign-in. It says so in the history view's note.
- bearer-token API calls have no session and write no sign-in event.
- one small insert per event, in its own transaction; a failure to log never fails the sign-in.

## 3. The existing pieces (D-1005, D-1006)

| piece | decision | why |
|---|---|---|
| `family_record_change` | **Migrate, then retire.** HIST-1 keeps writing it and also writes versions (dual write, one transaction). HIST-2 reads the family journal from versions (a change is the diff of two consecutive versions, so log and history cannot disagree, D-990). After that the table is frozen and dropped in a later migration (D-22). Its `SPLIT_RULE_RESET` rows become log events. | It stores `old`/`new` per field, which versions make redundant; 12,648 rows, 8 MB; only 13 records have a second row, so no information is lost by baselining existing records at their current state (their old journal stays readable until the table is dropped). |
| `import_batch` | **Keep.** Versions point at it (`cause_batch_id`). | It is the import event: file name, SHA-256, outcome, totals. 12 rows. |
| `imported_entry_deleted` | **Keep.** | It is sync memory read by every import; deriving it from DELETE versions would add a join to the importer for no gain. |
| import sync (`import_hash`, `import_version`, `imported_family_side`, family `content_hash`, `imported_version`) | **Keep, and exclude from version content.** | A re-stamp is not a change of the record (D-995). `import_version` compares with `journal_entry.version`, the optimistic-lock counter; with D-995 an unchanged save no longer bumps it, which the sync wants anyway. |
| `journal_entry.version`, `family_record.version` | Keep (optimistic locking, `?version=`). | Unrelated to history numbering. |

## 4. Storage options

Criteria are D-990 to D-995, effect on current-state reads (PERF-1), migration effort, restore, erasure
(D-996) and testability.

### (a) History tables kept by triggers (`valid_from` / `valid_to`)

One history table per table (`journal_entry_h`, `posting_h`, `family_record_h`, `family_share_h`, …), filled by
row triggers.

- D-990/D-991: the log and history agree, since the log is the history. But a "record" is several rows (an entry
  and its postings; a record and its shares), and a trigger sees rows. Reading "the entry as of time T" is a
  temporal join over two to four tables.
- D-995 (no version when unchanged): a row trigger can test `OLD IS DISTINCT FROM NEW`, but every save deletes and
  re-inserts all postings, so each save of an unchanged entry would still write `posting_h` rows; the aggregate
  comparison cannot be done in a row trigger. The measured churn (215,000 deleted postings) is the cost. A
  statement-level or deferred trigger could compare aggregates, at the price of a complex trigger.
- Who and why: a trigger does not know the member, the import batch or the cause, unless the app sets them with
  `SET LOCAL` first (V7 already does this for `app.writer`).
- Derived rows (85 % of entries) would be recorded too, unless excluded by a trigger condition on `kind`.
- Current-state reads: unaffected if the history is in separate tables; temporal columns on the live tables would
  touch every query, so no.
- Backstop: complete by construction: nothing can bypass it, the runbook's SQL included.
- Restore: re-assemble the aggregate from several history tables at time T and write it back.
- Erasure: delete history rows by ledger; the comment erasure walks rows of two tables.
- Testing: DB-level tests are simple; asserting aggregate semantics (D-995) is not.

### (b) Application-written version rows (typed columns or JSONB)

One table, one row per record change, holding the whole record as canonical JSON.

- D-990/D-991: a version is the unit; the log of record changes is a query over versions. A write path that
  forgets to write a version is the risk, closed by a database backstop (D-1004) and by an integrity check.
- D-995: the service computes the canonical content, hashes it, and compares with the latest version's hash
  before writing anything. One comparison per record, not per row; the unchanged save writes nothing at all.
- Who and why: known in the application (member, import batch, cause, change-set revision).
- Derived rows: simply not versioned.
- Current-state reads: unchanged (section 5).
- Restore: the version holds the aggregate; restoring is writing it back through the validators.
- Erasure: delete by ledger; comment erasure is a window query over one table's JSON.
- Testing: the project already checks invariants after every operation of random tests; add "latest version
  equals live content" and an oracle for "state at revision N". Canonicalization has unit tests.
- JSONB vs typed columns: JSONB. Four record types with different shapes and a changing schema (a column added in
  V13 would otherwise force a version-table migration each time); `content_version` says which shape.

### (c) Event sourcing

Events are the source of truth; the tables are projections.

- D-990: by construction. D-995: trivial.
- Migration effort: every write path, the 18 migrations' triggers and the posting code become projections of
  events; derived family postings become a projection of a projection; the importer's sync and the D-28 locks
  need an event model. Months of work with the highest risk in the project.
- Current-state reads: projections can stay as today, but writes pay for the event and projection both, and
  projection lag or rebuilds become an operational concern.
- Erasure: events are meant to be immutable; D-996 and D-20's comment erasure fight the model.
- Testing: replay equals state is a strong property, but rewriting the existing tests' setup is not.

### Comparison

| | (a) triggers | (b) app-written versions | (c) event sourcing |
|---|---|---|---|
| D-990 log and history agree | yes (log = rows) | yes if the log is read from versions (D-1003) and a backstop exists | yes |
| D-991 state at a moment | temporal join, several tables | one row per record | replay |
| D-995 no version when unchanged | hard (rows are rewritten; aggregate compare) | one hash comparison | trivial |
| Actor, cause, batch | needs `SET LOCAL` plumbing | native | native |
| Current-state reads (PERF-1) | same if separate tables | same | same, write path heavier |
| Migration effort | medium, wide (all tables) | medium (every service, once) | very high |
| Restore | assemble aggregates from rows | write back one document | replay + new events |
| Erasure D-996 | simple | simple | conflicts with immutability |
| Test effort | easy to prove completeness, hard to prove semantics | semantics easy, completeness needs the backstop | hardest |
| Volume | 5 to 10 times (row churn, derived rows) | 17 MB baseline, 0.23 MB/month | similar to (b) |

**Recommendation: (b) (D-1000).** It is the only option that makes D-995 simple and gives restore a unit to
write back. Its weak point, a forgotten write path, is covered by a database backstop in the style V7 already
uses (D-1004). ADR 0003 topic H chose application-written for the family journal for the same reasons.

## 5. Design of option (b)

### 5.1 Tables (draft, HIST-1's migration V19, additive)

```sql
CREATE TABLE record_version (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    ledger_id     BIGINT NOT NULL REFERENCES ledger (id) ON DELETE CASCADE,   -- erasure by ledger
    record_type   VARCHAR(16) NOT NULL,        -- ENTRY, ACCOUNT, CATEGORY, COUNTERPARTY, FAMILY_RECORD, FAMILY_CATEGORY
    record_id     BIGINT NOT NULL,             -- the live row's id; no foreign key (the live row may be gone)
    seq           INTEGER NOT NULL,            -- 1, 2, … per record
    revision      BIGINT NOT NULL,             -- the ledger's change set (D-1003)
    op            VARCHAR(10) NOT NULL,        -- BASELINE, CREATE, UPDATE, DELETE, ARCHIVE, RESTORE
    content       JSONB NOT NULL,              -- canonical aggregate; for DELETE/ARCHIVE the last content (so it can come back)
    content_hash  BYTEA NOT NULL,              -- SHA-256 of the canonical JSON
    content_ver   SMALLINT NOT NULL,           -- shape of content
    actor_kind    VARCHAR(8) NOT NULL,         -- USER, SYSTEM, IMPORT
    actor_member  BIGINT,                      -- ledger_member id (personal ledgers have one); null for SYSTEM
    at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    cause         VARCHAR(12) NOT NULL,        -- EDIT, IMPORT, DEMO, PROVISION, LEAVE, RETURN, MERGE, RESTORE, BASELINE
    cause_batch   BIGINT,                      -- import_batch id
    restored_from BIGINT,                      -- version id this one copies (RESTORE)
    tx_id         BIGINT NOT NULL DEFAULT txid_current(),   -- for the backstop
    UNIQUE (ledger_id, record_type, record_id, seq)
);
CREATE INDEX ON record_version (ledger_id, revision);
```

plus `activity_event` (id, `actor_sub`, nullable `ledger_id`, `at`, `kind`, `subject_type`, `subject_id`,
`revision`, `details` JSONB with old/new for settings and members; no email), `ledger.revision` (BIGINT, default
0), later `snapshot`, `restore_run`, `restore_item`, `notification` and `ledger_member.accepted_revision`.
Versions are immutable: a trigger refuses UPDATE and refuses DELETE unless the transaction is an erasure
(`app.writer = 'delete-all'` or the ledger's deletion), as V7's guards do.

### 5.2 Content (D-1001)

- Canonical JSON: keys sorted, amounts as normalized decimal strings (`10.50` and `10.5` are equal), dates
  ISO, absent and null the same, postings in line order, shares by member id.
- **ids, never names**: accounts, categories, counterparties and members are ids; names are read when shown, so
  FORMER anonymization and renames need no rewrite.
- **included**: everything the user can see or change, `external_ref` among it (an ID the import sets is a
  change, D-995). **excluded**: `version`, `updated_at/by`, `import_hash`, `import_version`, `content_hash`,
  `imported_version`, `imported_at/by`, posting ids.
- family records: only the family fields (type, date, category, payer, payee member, amounts and currencies,
  rate fields, split method, comment, shares, deleted state). Never the payer's account, note or payee (D-16).
- the hash is of the canonical JSON; the service writes nothing, not even the row, when the new hash equals the
  latest version's.

### 5.3 Current-state reads stay as fast (the PERF-1 answer, D-1002)

- The live tables stay the single source of the current state and gain **no column and no predicate** in HIST-1
  and HIST-2. No current-state statement joins `record_version`.
- Delete and archive remove the row from the live tables (the version holds the content, `external_ref` included),
  so no `archived_at` filter appears on hot paths. Re-insertion on restore keeps the id
  (`OVERRIDING SYSTEM VALUE`).
- PERF-1's planner workaround (`enable_nestloop = off` for the summary's count statement) concerns statements
  that HIST-1 and HIST-2 do not touch. Acceptance criterion for both: the Entries page's statements on the
  restored production dump keep their plans and timings (all under 1 s, summary under 500 ms), measured as in
  PERF-1.
- HIST-3 (acceptance) is the only stage that touches read paths, and only by adding two integers (section 7.4).
- Cost on the write path is one insert and one hash comparison per record save.

### 5.4 Revisions and the log (D-1003)

`ledger.revision` counts change sets: one transaction that changes records of that ledger gets one revision,
taken while the ledger row is locked (`FOR UPDATE`; the family code already locks the ledger first, and a personal
write would take the same lock first, so lock order does not change). An import commit, a restore, a demo load
and a delete-and-re-post are each one change set. All versions of the change set carry the revision.

The "log" of record changes is `SELECT … FROM record_version` (who, when, what, cause) with
`activity_event` merged in by time; the field-by-field diff is computed from two consecutive versions when
read. Nothing is written twice, so they cannot disagree (D-990).

### 5.5 Backstop and integrity (D-1004)

- A deferred constraint trigger on the live record tables (`journal_entry`, `posting`, `account`, `category`,
  `counterparty`, `family_record`, `family_share`; not rows written by the family posting, recognised by
  `app.writer = 'family-posting'`) requires a `record_version` row with the same `txid_current()` for the changed
  record. A path that forgets a version fails at commit, like V7's guard.
- **Rollback must work (D-1040).** The previous image knows nothing of versions, and V19 stays in place when it runs
  again. The trigger therefore enforces the rule **only for a connection that says it is version-aware**: the new
  application sets the session setting `app.history = 'on'` on every connection it takes from the pool (Hikari's
  `connection-init-sql`, plus `SET LOCAL` in the tests' plain JDBC), and the trigger returns at once when
  `current_setting('app.history', true)` is not `on`. The previous image, `psql` and the runbook's SQL never set it,
  so their writes pass unchecked, as before V19. Trade-off: the backstop does not cover a writer that forgets
  the setting (only the new application connects with the setting, so only a new bug in the pool's configuration
  could lose it; a test proves that every pooled connection has it) and a manual SQL write is not checked, as no manual
  write was before. The replaced SQL functions (`release_family_memberships`, `delete_family_ledger`) keep their
  signatures and the behaviour the previous image relies on and only add the erasure of history, and
  `family_record_change` keeps being written.
- **Drift after a rollback.** A write by the previous image changes a live record without a version. The next
  version-aware write to that record first compares the live content's hash with the latest version's hash and, when
  they differ, writes a `BASELINE` version of the live state (cause `RECONCILE`) before its own version; the baseline
  job does the same for every record (and writes a `DELETE` version, cause `RECONCILE`, for a record whose live row is
  gone). The integrity check reports drift as a count of records "not yet reconciled", never as a failure of
  a record's content.
- `/api/reports/integrity` gains a check: for every live record the latest version's hash equals the hash of the
  live content; for every record whose latest version is DELETE or ARCHIVE no live row exists.
- Random tests (`FamilyRecordRandomTests`, `FamilyLifecycleRandomTests`) run both after every operation, plus an
  oracle: the test keeps a full copy of the state at a few revisions and compares it with "latest version with
  revision ≤ N per record".

### 5.6 Baseline (D-1020)

No migration backfill (SQL-built JSON would have to match the Java canonical form byte for byte for the hash
comparison). An application job writes `BASELINE` versions for every live record, per ledger in its own
transaction, idempotent, and a lazy rule covers the gap: a first change to a record without versions writes its
`BASELINE` (the state before the change) and then the new version (and, since D-1040, the same for a record whose
latest version no longer equals its live content). About 20,800 rows; seconds.

## 6. Restore and snapshots

### 6.1 Snapshot (D-1008)

A snapshot is a row `(ledger_id, revision N, name, kind MANUAL | BEFORE_IMPORT | BEFORE_RESTORE, created_by,
created_at)`. About 150 bytes. The state at N is, per record, the latest version with `revision ≤ N`; a record
without such a version did not exist (or the version is DELETE/ARCHIVE: it was gone). Later restores do not change
that, because a restore only adds versions with higher revisions.

### 6.2 Archived versus current (D-1009)

- A version is **current** if it is the record's latest and its op is not DELETE or ARCHIVE; that is exactly what
  the live tables hold.
- A version is **archived** if a restore set it aside: it has a higher revision than the snapshot and a restore
  run covers its record. This is derived from `restore_item` rows (restore run, record, the version it replaced,
  the version it wrote), so version rows stay immutable.
- A record is **archived** (as a record) if it did not exist at the snapshot and a restore removed it from the
  live tables: its last version has op `ARCHIVE`, its content is kept, and restoring any of its versions brings it back.

### 6.3 Restoring a snapshot at revision N (D-1009)

1. Preview first (like an import's dry run): the plan, counts per outcome and every blocker. Nothing is written.
2. In one transaction: lock the ledger, make a `BEFORE_RESTORE` snapshot at the current revision (this is the undo,
   D-1011), take revision R.
3. For every record with a version after N: target = latest version with revision ≤ N.
   - target exists and differs from the live state: write a `RESTORE` version (copy of the target, `restored_from`
     set) and apply it to the live tables: update if live, re-insert with the same id if it had been deleted or
     archived. **Deleted after N: it comes back.**
   - target exists and equals the live state (changed and changed back): nothing.
   - target is DELETE or ARCHIVE, record live now: delete it (op DELETE, cause RESTORE).
   - **no target (created after N): the record becomes archived**: an `ARCHIVE` version and removal from the live
     tables. It disappears from lists, reports and balances, and its content stays and can be restored.
4. Order: reference data first when writing (accounts, categories, counterparties), entries and records after;
   the reverse when removing.
5. Every write goes through the same validators and database triggers as a normal save. All or nothing: any
   violation (a category deleted since, a frozen family record, a member who left) fails the whole restore and
   lists the blockers. Nothing is half-restored.
6. A `restore_run` and its `restore_item` rows record what happened; an `activity_event` `RESTORE` is the log line.

Reading of D-993 (the owner's D-1035): records created after the snapshot become archived and restorable, records
deleted after it return, later versions are archived, nothing is lost.

**Imports after a restore (D-1038).** The Excel file stays the source. A record that a restore **archives** is not an
in-app deletion: it writes no row to `imported_entry_deleted`, so a later import of a file that still holds the row
brings it back (created as new, its `external_ref` free again). A record that a restore **brings back** removes its
row from `imported_entry_deleted`. "Undo a bad import, fix the file, import again" must work.

Not restored (D-1009): memberships and the split rule (not records), derived family entries (they follow the
family records and acceptance), settings and manual rates (log only, D-999).

A restore can be undone: it is a normal change set, and its `BEFORE_RESTORE` snapshot is the target of a second
restore. Newer versions stay in the history, so nothing is lost (D-993).

**One record's earlier version** is the same operation for one record: pick a version, preview, write a
`RESTORE` version that copies it (also for a deleted or archived record).

### 6.4 Automatic snapshots (D-1010)

Decided yes (D-1036): a `BEFORE_IMPORT` snapshot before every import commit and a `BEFORE_RESTORE` snapshot before
every restore. A snapshot costs one 150-byte row, so there is no reason not to. An import is the one action that
changes thousands of records at once; "undo this import" is then one restore.

### 6.5 Who may do what

- personal ledger: its user creates and restores.
- family budget: any ACTIVE member creates a snapshot (a marker, no effect). Restoring a family snapshot: **owners
  only** (D-1015, D-1030). It archives records other members created since the snapshot, and with
  "accept only" they cannot refuse; the preview lists the affected records by author.

### 6.6 How a family restore meets D-992

A family restore is a change set (revision R) like any edit. It applies to the shared family ledger at once; for
each other member it is pending until they accept (section 7), and the restorer's own books follow immediately if
he is caught up. Members see "X restored 'Before the October import': 143 records changed" in their pending list.
Until they accept, their books stay as they were. Because there is no decline, the restore reaches everyone
eventually; that is the cost of D-992 and D-993 together, and D-1030 accepts it.

### 6.7 HIST-4 part 1 as built (D-1193 to D-1201)

Migration V22 adds the `snapshot` table (ledger_id with ON DELETE CASCADE, revision, name, kind without a CHECK,
created_by, created_at) and an index on (ledger_id, created_at DESC, id). Its trigger is the V19 guard
(`history_immutable()`): UPDATE is refused, DELETE only under `app.writer = 'delete-all'` or a ledger's deletion, and
it is not gated by `app.history` (the previous image never writes the table, so rollback is unaffected; D-1040).
Create (`POST /api/snapshots`) and list/get (`GET`) are personal only; the state of a ledger at a revision
(`LedgerState`) is read-only, in one transaction, and uses `DISTINCT ON` over the (ledger_id, revision) index: 18 ms
for 20,000 versions on a test database (EXPLAIN with no sequential scan). Erasure: "Delete all my data" deletes the
user's snapshots, and deleting the personal ledger takes them by the cascade. The activity event SNAPSHOT_CREATED has
no ledger id (as manual rates do), so the Activity page shows it while the family switch is off, and the delete-all
path removes it by actor. Drift is not repaired by the snapshot code: `HistoryJobs` (the baseline job, at start) and
the lazy rule in `HistoryService.write` write the missing BASELINE and RECONCILE versions; until one of them runs, a
create is refused with `HISTORY_INCONSISTENT`.

### 6.8 HIST-4 part 2b as built (D-1226 to D-1233)

`POST /api/snapshots/{id}/restore` with `{"atRevision": n}` applies the plan of `RestorePlanner` all or nothing
(`ledger.history.RestoreService`). Personal ledgers only; the family route answers 409 `FAMILY_SNAPSHOTS_UNSUPPORTED`,
another user's snapshot 404. One READ COMMITTED transaction:

1. the ledger's row `FOR UPDATE` (the lock every record writer's revision takes; readers are not blocked);
2. `ledger.revision != atRevision`: 409 `RESTORE_STALE`, nothing written (D-1222);
3. the plan again, inside the lock; blockers (also `FAMILY_GUARDED`: an entry a live system-owned family link names,
   which `journal_entry_family_guard` would refuse to change or remove): 422 with `violations`, `blockers`, `restorable: false` and `counts`;
4. the BEFORE_RESTORE snapshot at the current revision (no FOR SHARE, one `SNAPSHOT_CREATED` event; D-1010, D-1229);
5. revision R, once (D-1228: also when the plan writes no record);
6. the writes: entries ARCHIVED (under `app.writer = 'restore-archive'`, so no `imported_entry_deleted` row, D-1038,
   D-1224) and DELETED (V14's trigger as for the app's delete); the restored entries' postings, payee and external ref
   are cleared; removed counterparties, categories and accounts are deleted (the planner removes only what no posting
   uses; one a posting uses is KEPT, rule 12); the restored reference records' keys are freed with a temporary
   `~restore~<id>` and then set; RESTORED and RETURNED reference records; RESTORED (UPDATE, version + 1) and RETURNED
   (INSERT with the same id) entries, postings in line order; a RETURNED entry's `imported_entry_deleted` row goes;
7. the versions through `HistoryService.restored`: op RESTORE with `restored_from`, DELETE, or ARCHIVE holding the last
   live content, cause RESTORE, revision R, the member as actor; a drifted record gets its BASELINE or RECONCILE first;
8. the sync stamps (D-1219, D-1231, D-1233), on every RESTORED and RETURNED entry whose `external_ref IS NOT NULL`:
   `import_version = version`; `import_hash` = `RESTORED_IMPORT_HASH` (the SHA-256 hex of "restored") for a RETURNED
   entry, and `coalesce(import_hash, RESTORED_IMPORT_HASH)` for a RESTORED one;
9. `restore_run`, one `restore_item` per written record, one `RESTORE` event (revision R, details `snapshotId`, `name`,
   `beforeSnapshotId`, `runId`, `counts`); the answer `{runId, revision, beforeSnapshotId, counts}` (D-1227).

Any failure after step 3 rolls the whole transaction back. Derived FAMILY_* entries, debt accounts and
UNSPECIFIED_PAYMENTS are no outcomes of the plan and are never written (D-1031). An ARCHIVE version of a row that is
gone counts as a removal for the integrity check and the baseline job, as a DELETE does. The Activity page reads
"Restored “name”: n records changed" (D-1230).

Decisions:

- D-1226 (manager) a test seam: `RestoreService.stepHook` is called after each row write with a step name such as
  `entry:<id>`; the default does nothing, tests set it and reset it after each test.
- D-1227 (manager) the answer and the errors as listed above, in the existing problem envelope.
- D-1228 (manager) a restore always runs in full, even when the plan changes no record.
- D-1229 (manager) the BEFORE_RESTORE snapshot is named `Before restoring '<name>'`, cut to 80 characters; its creator
  is the member.
- D-1230 (manager) "n records changed" counts RESTORED + RETURNED + DELETED + ARCHIVED; KEPT is not written.
- D-1231 (manager) the sync stamp is written after the writes, in the same transaction, with no version of its own.
  It is the entry's own `version` column, read after all the writes, which the importer compares with
  `import_version`.
- D-1232 (manager) no new migration.
- D-1233 (manager; confirmed by the PM, following D-1219, including the marker for a RESTORED entry that has a ref and no hash) D-1219's marker is `import_hash` = the SHA-256 hex of the ASCII string "restored"
  (`RestoreService.RESTORED_IMPORT_HASH`): 64 hex digits, so V14's CHECK holds, and no file row's hash matches it.

Every transaction that writes rows of a personal ledger (`journal_entry`, `posting`, `account`, `ledger_category`,
`counterparty`, `imported_entry_deleted`, snapshot and restore tables) first locks that ledger's row with
`HistoryService.lockLedger` (`SELECT id FROM ledger WHERE id = :id FOR NO KEY UPDATE`), once per transaction and
without taking a revision, so a save that changes nothing still takes none (D-995). It does so before any read that
locks a row of that ledger, such as the entry validation's FOR SHARE or the archive's FOR UPDATE of an account. A family
writer locks the family ledger's row, then the family record's, then the personal ledgers' rows by ascending id, and only
then any personal row. A save during a restore therefore waits at its start and cannot deadlock with it (D-1234). In
the tests, `history.lock-order-check=true` makes a revision of a ledger whose row the transaction has not locked first
fail with "ledger <id> written before its row was locked"; the restore's own FOR UPDATE counts as that lock (D-1235).
The guard covers only writes that take a revision; writes with no version (an `imported_entry_deleted` row alone,
`UserDataService`'s raw SQL, `release_family_memberships`) are outside D-1235.

## 7. Family acceptance (D-992)

### 7.1 What has to change

Today `FamilyPostingService.post` posts a changed record into every member's ledger in the actor's transaction,
and ADR 0003's D-10 says each member's debt account equals their family balance, always. Under D-992:

- `ledger.revision` numbers the family ledger's change sets (section 5.4). Only changes of **records** are
  revisions: create, edit, delete, settle, import, restore. Membership changes, the split rule, member names and
  category renames are not (D-1014): they change no member's postings, or only labels.
  Label-only changes (a family category rename, and the other changes of D-1014 that change no record) take a ledger revision and make nothing pending: a member's accepted revision advances over them only when he was caught up (D-1159).
- `ledger_member.accepted_revision` per member with an account: the last revision whose effects his books show.
  Set to the head at join, claim and return; null for LEFT and FORMER and for members without an account.
- Pending(m) = the change sets with revision > `accepted_revision(m)`.
- The record's change posts **only for members who are caught up and only the actor's own books**, at once, as
  today (the actor is caught up by rule 7.2). For everyone else the posting waits.
- **Accept** (D-1012, D-1026: *catch-up*, no per-change accept): for member m, in one transaction, re-post from the
  live record every record changed since `accepted_revision(m)`, for m only (the existing `postRecord` already
  keys its work by member; it gets a member filter), re-run his `openings`, and set `accepted_revision` to the head.
  Because every re-post reads the live record, no "family state as of revision R" is ever needed.
  **As built (HIST-3 part 3, D-1168, D-1167):** `POST /api/family-ledgers/{ledgerId}/accept` locks the family ledger row
  FOR NO KEY UPDATE first, then, for the caller only (an ACTIVE member with an account; others are refused as the
  family endpoints refuse them): re-posts each record pending for him (D-1159; created, edited, settled, or deleted by
  removing his posting as a normal delete does), re-runs his openings, sets `posted_revision` on his links to their
  record's `last_revision`, then sets `accepted_revision` to the ledger's current revision. It takes no ledger revision
  and writes no record version of the family ledger. Idempotent: a caught-up member gets 200 with 0. In the same
  transaction his unread `FAMILY_CHANGES`, `FAMILY_IMPORTED` and `FAMILY_RESTORED` notifications up to that revision are
  marked read. With the switch off the endpoint answers 404.
- Two additive integers make pending visible without joining versions: `family_record.last_revision` (the
  revision of its latest change) and `family_entry_link.posted_revision` (the revision an entry was posted
  from). A record is pending for m when `last_revision > posted_revision` of m's link, or when m has no link and
  `last_revision > accepted_revision`.

### 7.2 Rules (D-1012, D-1016)

- **Author**: his own change is accepted for him automatically (`accepted_revision := R`), but only when he is
  caught up. A member with pending changes who tries to change, delete, settle or import a family record gets 409
  "accept the n pending changes first". Without this rule an author's change would jump over others' pending
  ones, and his books would need "state as of revision". This is the price of the cheapest variant. Decided (D-1027): the refusal offers "Accept" in the same place, one click.
- **Frozen, settlement lock (D-28), joins, leaves**: unchanged. A member who leaves with pending changes loses them
  (his books were detached at his accepted state).
- **Members without an account** have no books and accept nothing.
- Dashboards, reports, Entries, balances of the personal ledger need **no change in HIST-3's cheapest variant**:
  they read the member's own entries, which hold the accepted state. FAMILY_DEBT / `Debt(L)` balances show the
  accepted state, and D-10 becomes "equals the family balance as of the accepted revision". Every test that
  asserts D-10 (`FamilyInvariants`, six random test classes, E3's check) accepts first or skips a member with
  pending changes; `/api/reports/integrity` shows `pendingChanges: n` instead of a difference.
- **Family tab** (balances, records, report): shows the latest family state to everyone, with "pending for you"
  marks on records changed since the viewer's accepted revision (D-1014, D-1028). It is the family's
  ledger; the viewer's books lag until he accepts.
- **Where a personal page joins to the live record** (Entries' family line, UX-18's summary of a family record by
  its full amount and others' shares, the Category and payee filters by record, the cash flow's scope by the
  record's payer, export, import reconciliation) it would show the new value next to the old posting while a
  change is pending. Cheapest variant: show the live labels with a "pending change" mark; the summary's "others'
  shares" can be off for a pending record, and the mark says so. The exact variant (HIST-3b): `family_entry_link`
  carries the accepted facts (record type, payer, amount, currency, category, payee), written by the writer with
  the entry; those joins read the link, not the live record. That also removes a join from PERF-1's statements,
  but it changes the planner-sensitive Entries statements and needs its own timing check. Decided (D-1029): the cheapest variant; HIST-3b only if the marks get in the way.
- **Excel import while changes are pending** (D-1016): the importer's check compares his ledger with his file;
  while he has pending changes his ledger lags. A dry run works and lists the pending changes as a named, non-failing
  note; a **commit is refused** ("accept the n pending changes first"), in the style of D-336. If the importer is
  caught up, his import proceeds and becomes a change set that is pending for the other member, who may be
  mid-way through his own import: his commit is then refused until he accepts, and his dry run says why.
- **Restore** (6.6): same rules.

### 7.3 Notifications (D-1017, D-997)

`notification(id, recipient_sub, ledger_id, kind, from_revision, to_revision, actor_member, created_at, read_at)`:
kinds `FAMILY_CHANGES` (pending change set(s) by another member), `FAMILY_RESTORED`, `FAMILY_IMPORTED` and, since D-1034,
`MEMBER_JOINED`, `MEMBER_LEFT` and `SEAT_CLAIMED`. No text
and no record content; the text is made when read ("Mum changed 3 records"), names resolved then (FORMER reads
"Former member"). In-app only: a badge in the header and a list page with Accept. Unread `FAMILY_CHANGES` from
the same author in the same ledger are merged into one row (range widened), so a day of edits is one entry.
HIST-2 delivers notifications as information, before acceptance exists, so the model is proven first. Retention: no time limit; a row goes with its recipient's data, or with the budget (D-1146).

### 7.4 Cost, plainly

This is the expensive part. It changes the meaning of ADR 0003 D-7 and D-10, touches `FamilyPostingService`,
`CrossLedgerWriter` callers, every family test (they post for two members in one request and assert D-10 at
once; each now needs an accept step), the end-to-end family specs (03, 04, 05, 07, 09 act as two accounts),
the integrity report, the importer's rules and the deploy scripts (a switch for it). I estimate 2,500 to 4,000 lines
including tests, the highest risk of the series. **The cheapest variant that meets D-992** is the one above:
catch-up accept (no per-change accept), the author must be caught up, live labels with pending marks. Anything
that needs "state of the family ledger as of revision R" (per-change accept, the exact Entries numbers without
link facts) costs about half again as much and is deferred unless Sergey needs it. The whole feature sits behind
its own switch (`app.family.acceptance.enabled`, off by default, D-1023), so HIST-3 can be deployed dark. Here, "posted" means "checked as matching": a link whose posted_revision equals its record's last_revision needs no rewrite.

**As built (HIST-3 part 4).** The switch reaches production through `deploy/deploy.sh acceptance on|off`, modelled on
`switch`: it changes only the `FAMILY_ACCEPTANCE_ENABLED` line of `.env`, restarts the api alone and checks its
`Family acceptance: on|off` line. Its pre-check, `deploy/checks/acceptance.sql` read as `finance_checks`, lets `on` go
on only with the family switch on, every member's counter at its ledger's head, every link at its record's last
revision and nothing pending; `off` refuses while anything is pending, or when that can't be read (D-1175, D-1177,
D-1179). A lagging uploader's dry run reports the family rows it couldn't check as a count, not as row errors
(D-1173, D-1180). The acceptance screens are part 5 (D-1174); production stays off.

### 7.5 The interface as built (HIST-3 part 5, D-1184 to D-1192)

Behind the acceptance switch, with nothing changed while it is off. The UI learns that acceptance is on by asking a
budget's pending summary: an answer means on, a 404 (an unknown path) means off, and the answer is kept for the
session, so with acceptance off nothing is asked again and nothing is drawn (D-1185, D-1186).

- **Banner.** Above every page of a family budget, "3 changes by others are waiting for you" with "Accept", only above 0.
  The count is asked when a page of the budget opens, on each move between its pages and after an Accept, never by a
  timer (D-1120, D-1187). After the banner's Accept the banner goes, the activity and an open record load again and a
  line says how many changes were accepted.
- **Mark.** A record with `pendingForMe` carries "Waiting for you" in the list and on its page, titled with what it
  means: it shows the latest version and the member's own books follow once he accepts. Balances, reports and the personal
  pages are not changed (7.2, D-1029, D-1188).
- **A refused write** (409, `FAMILY_PENDING_CHANGES`, with `pendingChanges`) shows the server's message and, in the same
  box, "Accept 3 changes" (D-1027). One click accepts and says how many; the form keeps what was typed, nothing is
  retried, and the user presses the same button again (D-1184). It covers the new expense, income and settlement, a record
  page's edit and delete, the payer's own payment entry, the personal editor's family expense and the import's commit
  (D-1189).
- **Notifications.** Rows of the kinds FAMILY_CHANGES, FAMILY_IMPORTED and FAMILY_RESTORED get "Accept" while the member
  has pending changes in that budget; afterwards the list reloads, the header badge asks again and the rows the accept
  covered show as read (D-1167, D-1190).
- **Import.** The dry run's named note is shown above its totals, with "N family rows not checked until you accept"
  when above 0; a commit refused for pending changes follows the refused write above (D-1172, D-1173, D-1191).

## 8. Erasure and privacy (D-1018, D-1019, D-1025)

- **Delete all my data (D-996, D-20):** in the same transaction as today, delete the personal ledger's versions,
  snapshots, restore runs, the user's notifications and the user's `activity_event` rows (by sub). The version
  table's immutability guard allows this only under `app.writer = 'delete-all'`. The runbook's "Delete a user"
  statements get the same.
- **Family records and their versions stay** with the family budget as long as it exists, as the family records do
  (policy: "How long family records are kept"). Versions hold member ids, never names, so the leaver is "Former
  member" everywhere at once. The leaver's **comments** are erased (D-20) from every version: a comment value is
  attributed to the member of the version in which it last changed (a window query over the record's versions:
  `lag`, a running group id, `first_value` of the actor); every version carrying a value he wrote loses it.
  This runs inside `release_family_memberships` (a new migration replaces the function, as V9 and V10 did), so it
  works for delete-all and for the runbook's SQL, and the existing D-20 tests extend to versions.
- **A deleted family budget** deletes its versions, restore runs, snapshots and notifications with it
  (`delete_family_ledger`).
- **Leaving (LEFT):** the name stays in the history, the personal ledger and its history stay. **Removed or FORMER:**
  the actor of old versions reads "Former member"; the leaving itself is a log event naming him by id.
- **Notifications about a leaver** are kept in the database but are not shown to him once he has left; they go when he deletes his data or the budget is closed. Others' notifications show his name while his membership is LEFT and "Former member" once it is FORMER (D-1146).
- **Backups** keep copies as the policy already states (14 days on the server, 60 days on the laptop, Hetzner's 7).
- **Retention (D-993, D-1019, D-1033, D-1042):** versions are never deleted automatically. Sign-in, sign-out and
  expiry events are kept 13 months, with no IP address and no browser, and a daily job (HIST-1) deletes older ones, so
  the policy is true from the first day.

**Privacy policy text** (new section "History, snapshots and sign-in events", published with HIST-1, since HIST-1
starts collecting; `privacy.test.ts` and `docs/family-budget/privacy-draft.md` follow the usual way):

> Version history. When you add, change or delete an entry, an account, a category or a payee, the app keeps the
> earlier version: the values, when, and what caused the change (you, an import, the demo, the system). It lets you see what
> changed and, later, go back. Your history is kept until you use "Delete all my data", which deletes it at once.
> Family budgets. The history of a family record belongs to the family budget, like the record: it is kept as long
> as the budget exists, shown to all its members, and never holds your payment account, your private notes or your
> payees. If you leave or delete your data, your name in it becomes "Former member" and the comments you wrote
> are erased from the history too. Snapshots and notifications. A snapshot is a named point in the history, with no
> copy of your data; notifications tell you that another member changed a family record. Both are deleted
> with your data. Sign-in events. The app records when you sign in, sign out or your session expires, with the time
> and your account's id, not your email, your address or your browser. They are kept for 13 months or until you delete your data, whichever
> comes first. Backups keep copies for the periods stated under "How long it is kept".

## 9. Stages

Order as requested: versions and log; notifications and acceptance; snapshots. Each is separately deployable.
All migrations are additive (D-22). **Rollback must work after every migration of the series (D-1040, correcting
D-1024's first form, "rollback is the previous image ignoring the new tables"):** the previous image must run and
write normally against the new schema. A backstop that refuses writes of an image that knows nothing of versions
would make rollback impossible, so the backstop checks only version-aware connections (section 5.5); replaced
SQL functions keep their signatures and old callers' behaviour; `family_record_change` keeps being written until a
later stage drops it. HIST-1 is the only feature stage of the batch it ships in (D-1039); its deploy checklist
carries a rollback drill. A later stage whose rollback cannot work this way says so and has its own condition in
`rollback.sh`, as V11, V13 and V14 do.

| stage | scope | migrations | risk | size | what the user sees |
|---|---|---|---|---|---|
| **HIST-1: versions and the log** (invisible, D-1037) | `record_version`, `activity_event`, `ledger.revision`; a history module with canonical content and hashing; every personal write path (entries, accounts, categories, counterparties, demo, provisioning, merge, detach) writes versions; family records write versions beside `family_record_change` (dual write); the backstop trigger; the integrity check; the baseline job; sign-in, sign-out, expiry events; erasure paths (delete-all, `release_family_memberships`, `delete_family_ledger`, runbook SQL); the privacy policy section | V19 (tables, revision column, guards, erasure functions; the backstop only for version-aware connections, D-1040) | **medium-high**: touches every write path; mitigated by the backstop, random tests and the PERF-1 timing check | about 2,000 lines with tests | **nothing**, apart from the policy text (D-1037); history views come with HIST-2 |
| **HIST-2: history views and notifications** | family journal reads from versions (diff of two versions), `family_record_change` frozen; history views for entries, accounts, categories, payees; `notification` table, the header badge and list, informational `FAMILY_CHANGES` | V20 (`notification`, journal freeze) | low-medium | about 1,200 lines | a History view per record; a badge and a list of "X changed n records" (no effect on books yet) |
| **HIST-3: family acceptance** (dark behind its switch) | revisions on records, `accepted_revision`, `last_revision`, `posted_revision`, deferred posting, accept action, the author rule, pending marks, integrity and tests adapted, the importer's rule, deploy script's switch | V21 | **high**: changes ADR 0003 D-7 and D-10; every family test and e2e spec | 2,500 to 4,000 lines | with the switch on: family changes by others wait until "Accept"; pending marks; the Accept button |
| **HIST-3b** (optional) | accepted facts on `family_entry_link`, personal reads switch to them | the next free number, if ever built (D-1194) | medium (planner-sensitive statements) | about 600 lines | exact numbers on Entries while changes are pending |
| **HIST-4: personal snapshots and restore** | snapshots (manual, before import, before restore), preview, restore of a snapshot and of one version, archived status, undo | V22 (`snapshot`, part 1) and V23 (`restore_run`, `restore_item`, part 2) (D-1194) | medium: restore invariants; mitigated by the all-or-nothing preview and the oracle test | about 1,800 lines | "Snapshots" in Settings; "Restore this version" in history; an import page's undo |
| **HIST-5: family snapshots and restore** | the same for family budgets, owners only, as a change set that others accept | none or small | medium-high (meets HIST-3) | about 800 lines | family snapshots, restore preview by author, notifications |

Amended 2026-11-22 (HIST-2 charter, D-1075): HIST-2's V20 holds only the `notification` table and the replaced
erasure functions; `family_record_change` is not frozen in HIST-2 (HIST-1's dual write stays, so that rollback to
the previous image keeps working) and is frozen and dropped in a later migration. See section 13.

Amended 2026-11-25 (HIST-4 part 1, D-1194 to D-1201): HIST-4 part 1 is V22 (the `snapshot` table, personal ledgers
only, backend only) and part 2 is V23 (restore tables); HIST-3b, if ever built, takes the next free number. A
snapshot takes the ledger's row with `FOR SHARE`, reads the revision after the lock, checks the counts of live records
against the state at that revision, and checks the cap of 1,000 per ledger before its insert, all in one transaction.
The cap is a safety limit, not an invariant: two snapshots made at once can both read 999 and both be inserted
(D-1197); that race is accepted.

Amended 2026-11-26 (D-1296, section 15): a snapshot is a book snapshot, covering the personal ledger and the member's
part of each family budget he is ACTIVE in; `FAMILY_SNAPSHOTS_UNSUPPORTED` is retired for it. The HIST-5 row above now
means a snapshot of a whole family budget (all members' records), by consent; its owners-only rule (D-1015, D-1030)
applies to HIST-5 only.

Amended 2026-12-05 (HIST-5 part a, D-1457, section 16): the HIST-5 row's "owners only" is superseded. Any member of a
family budget may take its snapshot and restore it (D-1457 supersedes D-1015 and D-1030 for HIST-5); the restore
reaches the other members as pending changes they accept (HIST-3), and is refused while acceptance is off (D-1461).
Part a is V27 (a notification kind only); a family snapshot is a `snapshot` row on the family ledger (D-1462).

## 10. Decisions of HIST-0 (D-998 onwards)

D-998 a record is the user-visible unit (section 2.1); derived family rows are not records.
D-999 settings, manual rates, memberships, invites and ledger settings are log events with old and new values, not versions.
D-1000 option (b): application-written versions in one JSONB table; current state stays in the live tables.
D-1001 canonical content, ids not names, bookkeeping excluded; hash equal means no write at all.
D-1002 delete and archive remove the live row; the live tables hold only live records; hot paths gain no predicate.
D-1003 revisions are per ledger and per change set; the log of record changes is read from versions; other events go to `activity_event`.
D-1004 database backstop (a deferred trigger that wants a version in the same transaction) plus an integrity check and test oracle.
D-1005 `family_record_change`: dual write in HIST-1, versions are the source from HIST-2, table frozen and dropped later.
D-1006 `import_batch`, `imported_entry_deleted` and the sync stamps stay; stamps are not content.
D-1007 sign-in, sign-out and expiry events by sub only, no email, IP or browser; restarts end sessions silently and the log says so.
D-1008 a snapshot is `(ledger, revision, name, kind)`; state is derived from versions.
D-1009 restore semantics (section 6.3): all or nothing, preview first, records created after become archived, deleted ones return, memberships and derived rows untouched.
D-1010 automatic snapshots before every import commit and every restore.
D-1011 undoing a restore is restoring its `BEFORE_RESTORE` snapshot.
D-1012 family acceptance as catch-up: per-member `accepted_revision`, accept advances to the head; the author is accepted automatically when caught up; a member with pending changes may not change family records or commit an import.
D-1013 D-10 becomes "debt account equals the family balance as of the accepted revision"; integrity shows pending, not a failure.
D-1014 the Family tab shows the latest family state with pending marks; labels (category and member names) are live; only record changes are revisions.
D-1015 only owners restore a family snapshot; any ACTIVE member creates one.
D-1016 an import's dry run works with pending changes and says so; its commit is refused until the importer accepts.
D-1017 notifications are references (range of revisions, author), no content, coalesced while unread, deleted with the user.
D-1018 erasure: delete-all deletes the personal history, snapshots, notifications and events by sub; family versions stay without names and without the leaver's comments, erased by a window query inside `release_family_memberships`.
D-1019 no automatic deletion of history yet (D-993); sign-in events need a limit before release (proposal: 13 months).
D-1020 baseline by an application job plus a lazy baseline on first change, no SQL backfill.
D-1021 actor is a `ledger_member` id (personal ledgers have one) with kind USER, SYSTEM or IMPORT.
D-1022 family versions hold the family fields only, never the payer's private side (D-16).
D-1023 acceptance has its own switch, off by default, so HIST-3 deploys dark.
D-1024 all migrations additive; rollback is the previous image (corrected by D-1040: the previous image must write normally against the new schema, so the backstop only checks version-aware connections).
D-1025 the privacy policy section ships with HIST-1, before it collects anything.
D-1026 (Sergey) accept all pending changes at once (catch-up); no per-change accept.
D-1027 (Sergey) a member with pending changes accepts first before changing family records or committing an import; the refusal offers "Accept" in the same place.
D-1028 (Sergey) the Family tab shows the latest family state with "pending for you" marks.
D-1029 (Sergey) while a change is pending, Entries shows live labels with a mark; "others' shares" may be off and the mark says so; HIST-3b only if the marks get in the way.
D-1030 (Sergey) only owners restore a family snapshot; archiving other members' records without a decline is accepted for now.
D-1031 (Sergey) a personal snapshot does not undo what the family posted into the member's books.
D-1032 (Sergey) settings and manual rates are log-only, outside snapshots.
D-1033 (Sergey) sign-in events are kept 13 months; no IP address, no browser.
D-1034 (Sergey) notifications also for a member joining, leaving or claiming a seat; unread ones from the same author in the same ledger are merged.
D-1035 (Sergey) D-993 as read in section 6.3.
D-1036 (Sergey) automatic snapshots before every import commit and every restore.
D-1037 (Sergey) HIST-1 is invisible apart from the privacy policy text; history views come with HIST-2.
D-1038 (Sergey) imports after a restore: Excel stays the source; a record a restore archives is not an in-app deletion, a record it brings back leaves `imported_entry_deleted` (section 6.3).
D-1039 (PM) HIST-1 is the only feature stage of its batch.
D-1040 (PM) rollback must work after V19 (section 5.5, section 9).
D-1041 (PM) HIST-1's acceptance numbers, on the rehearsal database, median of 3: the Entries timings within PERF-1's targets and plans, an import commit at most 20 % slower, a second import of the same file writing 0 versions and 0 revisions, the baseline job's rows, duration and idempotence, the integrity check passing after the baseline and the random tests.
D-1042 (PM) sign-in events older than 13 months are deleted by a daily job in HIST-1; versions are never deleted automatically.
D-1146 (manager, HIST-2 tail) the privacy text about notifications after a member leaves follows what the code does. Code path (file and method names only): `FamilyMembershipService.end` writes MEMBER_LEFT through `Notifications.membership`; recipients are fixed in `Notifications` (RECIPIENTS: the ACTIVE members with an account, never the actor or the leaver); `Notifications.page` shows only rows of ACTIVE memberships and reads the author's name at read time ("Former member" only for a FORMER or missing member); `NotificationText.of` builds the text; the only deletions are in V20's `release_family_memberships` and `delete_family_ledger` and the cascades; the only time rule is `HistoryJobs.purgeSignInEvents`. As the code does it: a leave gives one MEMBER_LEFT notification to each other member with an account, and the leaver is named there while their membership is LEFT; the leaver no longer sees their notifications but the rows are kept until "Delete all my data" or the budget's closure; a removed member with no account and no share, not named by any record, is deleted at once and its MEMBER_LEFT notification goes with it (no notification is shown for that case). No notification and no family history record expires by time. The 13 months apply to sign-in, sign-out and ended-session events only (`purgeSignInEvents`). This states what D-1121 meant by "deleted when you leave" differently: a leave does not delete notifications (D-1142 already says so).

## 11. The owner's answers (Sergey, 2026-11-18)

The twelve questions of the draft are answered; the answers are D-1026 to D-1038 (section 10) and are folded into
sections 5.5, 6.3, 6.4, 6.5, 7, 8 and 9.

| # | question | answer |
|---|---|---|
| 1 | accept granularity | all pending at once, catch-up (D-1026) |
| 2 | a member with pending changes making changes or committing an import | accept first, with "Accept" offered in the refusal (D-1027) |
| 3 | the Family tab | the latest family state with "pending for you" marks (D-1028) |
| 4 | Entries' labels while a change is pending | live labels with a mark, "others' shares" may be off; HIST-3b only if the marks get in the way (D-1029) |
| 5 | who restores a family snapshot | owners only; archiving others' records without a decline accepted for now (D-1030) |
| 6 | a personal snapshot and what the family posted | does not undo it (D-1031) |
| 7 | settings and manual rates | log-only, outside snapshots (D-1032) |
| 8 | sign-in events | 13 months, no IP address, no browser (D-1033, D-1042) |
| 9 | which events notify | also a member joining, leaving or claiming a seat; unread ones from one author in one ledger merged (D-1034) |
| 10 | D-993's reading | as in section 6.3 (D-1035) |
| 11 | automatic snapshots | before every import commit and every restore (D-1036) |
| 12 | History view in HIST-1 | invisible; views come with HIST-2 (D-1037) |

New item (D-1038): imports after a restore; see section 6.3.

## 12. HIST-1 as built (D-1043 to D-1061)

What the first stage did, where it differs from the draft above. Nothing here changes a decision of sections 1 to 11;
the backstop and rollback sections (5.5, 9) already carry D-1040.

- **Tables (V19):** `record_version` as in 5.1, with `revision >= 1` for a change and a baseline's one revision lower
  (down to 0, the ledger's state before its first change); `activity_event` with an optional ledger and no email, address
  or browser; `ledger.revision`; `history_pending`, an unlogged table that holds one mark per changed record inside a
  transaction and is empty at rest. No `snapshot`, `restore_run`, `restore_item`, `notification` or
  `accepted_revision`: they come with their stages.
- **Backstop (D-1045, D-1046):** row triggers mark a changed record at the write, where the writer is known; a deferred
  constraint trigger on the marks requires the version at commit. The root tables only (`journal_entry`, `account`,
  `category`, `counterparty`, `family_record`), because a save of an entry or a record always changes its row's version;
  derived rows are exempt by what they are. A connection that did not set `app.history` to `on` is not checked.
- **Writing a version (D-1043, D-1044, D-1047, D-1048):** after the write, from the live record; the state before is the
  committed database, read through a pool of its own (D-1061: a nested transaction on the application's pool starves it); the revision is taken at the first version of a transaction by an
  update of the ledger's row. An entry's save that changes nothing writes nothing at all.
- **Content (D-1049):** as 5.2, with the family record's signed amount and deleted flag; the shapes are version 1.
- **Events (D-1054):** only sign-in, sign-out, expiry and an ended session; the others of D-999 come with HIST-2.
- **Erasure (D-1052):** inside `release_family_memberships`, as 8 says; the version's stored hash is stale after a comment
  is erased, so comparisons recompute it from the stored content.
- **Jobs (D-1055):** the baseline in chunks of 250 records at startup, in the background; the 13 months of sign-in events.
- **Not done in HIST-1:** the History views and the family journal read from versions (HIST-2), the log events of
  settings, manual rates, memberships and invites, snapshots and restore (HIST-4, HIST-5), acceptance (HIST-3).

## 13. HIST-2 (charter)

HIST-2 has two parts. **Part 1, backend** (this charter's four steps); **part 2, frontend** (the History views, the
header badge and the notification list), chartered separately.

Part 1:

1. **Step 1: charter and the family journal from versions.** This section; the family journal
   (`FamilyRecordService.journal`) reads a record's changes from its `FAMILY_RECORD` versions, each the difference of two
   consecutive versions, in the shape `family_record_change` held. Before a record's first version (its first
   BASELINE) the old rows are read; system changes (`SPLIT_RULE_RESET`) stay in the old table. No migration.
2. **Step 2: history endpoints** for entries, accounts, categories, counterparties and family records; the
   `notification` table (V20) and the unread-count endpoint.
3. **Step 3: the log events of D-999**: settings, manual rates, ledger settings, memberships (joined, left, seat
   claimed), invites and `SPLIT_RULE_RESET`, written as D-1079 says; the activity list endpoint.
4. **Step 4: notifications** `FAMILY_CHANGES`, `FAMILY_IMPORTED`, `MEMBER_JOINED`, `MEMBER_LEFT` and `SEAT_CLAIMED`,
   behind `FAMILY_LEDGERS_ENABLED`, with the merge rules of 7.3 and D-1034 (unread ones from the same author in the
   same ledger merged into one row, its range widened).

Decisions (author per entry; the owner can overrule):

- D-1075 `family_record_change` is not frozen and not dropped in HIST-2. HIST-1's dual write stays (a rollback to the
  previous image must keep working, and that image reads the old table). Only the reading of the family journal moves
  to versions. No migration in step 1.
- D-1076 the log events of D-999 (settings, manual rates, ledger settings, memberships: joined, left, seat claimed,
  invites; SPLIT_RULE_RESET) are written in HIST-2 (step 3) and shown in a simple "Activity" list in part 2, next to the
  user's own sign-in, sign-out and expiry events.
- D-1077 notifications are informational only, no "Accept" (HIST-3): kinds FAMILY_CHANGES, FAMILY_IMPORTED,
  MEMBER_JOINED, MEMBER_LEFT and SEAT_CLAIMED; recipients are the other ACTIVE members, never the author; no text or
  content is stored; unread FAMILY_CHANGES from one author in one ledger merge, range widened (D-1034); the unread count
  is one cheap indexed statement, fetched on load and after navigation, never by an interval poll; everything
  family-related stays behind FAMILY_LEDGERS_ENABLED.
- D-1078 history is shown as a side panel opened from a record (part 2); there is no "deleted records" list (HIST-4
  brings restore). A personal record's history is for its owner only; a family record's for the ACTIVE members of that
  ledger only.
- D-1079 the D-999 events are written in the same transaction as the change they describe.
- D-1080 (developer, HIST-2 step 1) the cut-over per record: if the record's first version is a BASELINE, journal
  rows written strictly before its time are shown, and a row written at the same instant (the lazy baseline's own
  transaction) belongs to the versions; a record whose first version is a CREATE shows versions only, a record without
  versions its journal rows only. A change read from a version carries the version's id negated.
- D-1081 (manager, HIST-2 step 1) the family journal's URL, request parameters and answer do not change when it is read
  from versions; a create row names the currency only when it differs from the ledger's current main currency.
- D-1082 (manager, HIST-2 step 1) changes the previous image writes to `family_record_change` after a rollback, between
  two versions, are not shown as rows of their own: the next version-aware write's RECONCILE baseline makes them one
  UPDATE diff at the reconcile's time, with no author. This is an accepted limitation, and criterion (a) is narrowed
  for them.
- D-1083 (manager, HIST-2 step 1) a comment that erasure removed is read from the old table's own row of the same
  change (same record, instant and action, naming the comment field), and the row then shows "comment null→null"; the
  journal reads `family_record_change` until the table is dropped, and the drop's migration must first leave the
  erasure its own mark in the version.
- D-1084 (manager, HIST-2 step 1) a create row lists its shares in join order, not in the request order of an AMOUNT
  split, which no version stores; the shares and amounts are the same. Owner to confirm.
- D-1085 (manager, HIST-2 step 1) a version whose previous version is missing is skipped as a row, unless it is a
  CREATE, DELETE or ARCHIVE, instead of failing the request. No version can be missing today (only whole-ledger erasure
  deletes versions), so the skip hides nothing yet; a known gap to close before any partial deletion of versions.
- D-1086 (manager, HIST-2 step 2) one history endpoint per record kind, `GET /api/history/{recordType}/{recordId}`,
  paged; a personal record's history is for its owner only (404 for anyone else), a family record's for the ACTIVE
  members of its ledger only, a non-member answering exactly as a missing family record (D-1093) (404), and off behind the
  family switch.
- D-1087 (manager, HIST-2 step 2) the notification table holds no text and no content; a notification row is a
  reference (kind, author, the revision range, the count); its text is built when read (step 4 builds the text).
- D-1088 (manager, HIST-2 step 2) the unread count is one indexed statement over the partial index on unread rows; the
  frontend fetches it on load and after navigation, never by a timer (part 2 decides the client side).
- D-1089 (developer, HIST-2 step 2) The personal delete-all deletes notifications inside `release_family_memberships`, where V19 deletes `activity_event`: by sub through `ledger_member` before the rows lose the sub, and per membership after the lock. `delete_family_ledger` deletes the ledger's notifications explicitly, in V19's order. Same `app.writer` handling; the rest of each function is V19's text.
- D-1090 (developer, HIST-2 step 2) `notification` has no immutability trigger, since `read_at` must be updatable; its erasure needs no guard, and the functions still set the writer as V19 does.
- D-1091 (developer, HIST-2 step 2) The author's foreign key is `ON DELETE CASCADE`, as the spec says. Member rows are never deleted today, only marked FORMER.
- D-1092 (developer, HIST-2 step 2) `notification` has the CHECKs `from_revision >= 0`, `changes_count >= 0` and `to_revision >= from_revision`, and indexes on (recipient, created_at), ledger_id and author_member_id beside the required partial index on unread rows.
- D-1093 (developer, HIST-2 step 2) A family record's history has no ledger id in its path: the API looks through the caller's ACTIVE family budgets for the one holding the record's versions, each lookup scoped to that budget's ledger. A non-member and a missing record both answer 404 "Family record N not found", not "Family budget N not found", since no budget id is known.
- D-1094 (developer, HIST-2 step 2) An unknown `recordType`, FAMILY_CATEGORY, and a FAMILY_RECORD history with the family switch off all answer like an unknown path (404 by NoResourceFoundException). The personal history endpoint works whatever the switch.
- D-1095 (developer, HIST-2 step 2) The answer is `{content, page, size, total, totalPages}`; each version has `seq`, `revision`, `op`, `at`, `cause`, `actor{kind, memberId, name}` and `changes`. `name` is null for SYSTEM and IMPORT and "Former member" for a FORMER or missing member. Personal changes are `[{field, old, new}]` over the top-level keys of the canonical content, values and ids as stored; a first version lists every key with old null.
- D-1096 (developer, HIST-2 step 2) A family version reuses `FamilyJournalDiff` and the journal's own change-building code, so names resolve exactly as in the journal. Unlike the journal, every version is listed: a BASELINE with no earlier version reads as a creation, and a version with no visible change has empty `changes`. The erased-comment rule matches the journal's.
- D-1097 (developer, HIST-2 step 2) The unread count runs one SQL statement (notification joined to `ledger_member` by sub and ACTIVE status, `read_at IS NULL`) in `ledger.history.Notifications`, which is added to the ArchitectureTests list of classes allowed SQL keyed by the user's sub.
- D-1098 (manager, HIST-2 step 3) The activity list (`GET /api/activity?page=&size=`, default 50, max 200) shows the caller's own events (`activity_event` rows whose actor is the caller's sub) and the events of the family ledgers where the caller is an ACTIVE member. Nothing else. Behind the family switch only for the ledger events; the caller's own sign-in, sign-out and expiry events show whatever the switch.
- D-1099 (manager, HIST-2 step 3) SPLIT_RULE_RESET is written to `activity_event` in addition to the `family_record_change` row it already writes (dual write, as D-1075), so the journal's reading of system changes is unchanged; the activity list shows it from `activity_event` only.
- D-1100 (manager, HIST-2 step 3) When a member's data is erased (`release_family_memberships`, V19's and V20's pattern), the leaver's own ledger events (actor sub) are deleted in the same function; other members' events about the leaver (for example "X joined") are kept, with the actor's name shown as "Former member" at read time. Keep the functions' signatures and old callers' behaviour (D-1040); a replaced function's text changes only by the delete.
- D-1101 (developer, HIST-2 step 3) No V21: `activity_event.kind` has no CHECK, and V20's `release_family_memberships` already deletes every row whose actor is the user's sub (ledger rows included) and "Delete all my data" calls it, so D-1100 holds without a change to the erasure functions.
- D-1102 (developer, HIST-2 step 3) Events name members by id only (`subject_type` MEMBER and `subject_id`, the actor by sub), never by name: the list resolves names at read time (the member's name now, "Former member" for a FORMER or missing member), so an erased member's name stays nowhere. Each row of the list carries, in addition to the fields D-1098's step names, `subject {memberId, name}` for a membership's event (null otherwise). Join events (MEMBER_JOINED, SEAT_CLAIMED) are written with the joiner as their actor, so they go with the joiner's own erasure; the events kept about a leaver are other users' (MEMBER_LEFT, SPLIT_RULE_RESET, INVITE_CREATED for their seat). Owner to confirm.
- D-1103 (developer, HIST-2 step 3) Kinds: SETTINGS_CHANGED (`details.changes`: `{field, old, new}` of each changed field of the settings, time zone or date format), MANUAL_RATE_SET, MANUAL_RATE_CHANGED and MANUAL_RATE_REMOVED (`date`, `currency`, `old`, `new`; a CSV upload writes one per changed rate), LEDGER_SETTINGS_CHANGED (name, base currency, split rule and shares by member id), MEMBER_JOINED and SEAT_CLAIMED (the invite's use: `inviteId`, `returned`), MEMBER_LEFT (`removed`: by an owner or by themselves), INVITE_CREATED (`inviteId`, `seatMemberId`, `hours`; never the token), INVITE_REVOKED and SPLIT_RULE_RESET. A save that changes nothing writes none. Not logged: the creation of a family budget, a declined invite, the invites revoked by a member's leaving, and FORMER marking and resets done inside `release_family_memberships`.
- D-1104 (developer, HIST-2 step 3) SPLIT_RULE_RESET is shown with actor kind SYSTEM (no member, no name), like a version's LEAVE cause; its row keeps the acting user's sub, so it goes with that user's erasure. Every other event is the acting user's (USER); a person-level event (no ledger) has no member and no name. A member who left still sees their own ledger events (they are the actor), but no other event of that family budget.
- D-1105 (manager, HIST-2 step 4) A notification is written in the same transaction as the change it describes (as D-1079 for events). A change that fails writes no notification; a notification insert that fails rolls the change back.
- D-1106 (manager, HIST-2 step 4) The merge: an unread FAMILY_CHANGES for the same recipient, ledger and author is updated in place (`from_revision` the smaller, `to_revision` the larger, `changes_count` added, `created_at` refreshed) instead of a new row. A read one is never changed; a new row is then created. Two transactions merging the same row must not lose a count.
- D-1107 (manager, HIST-2 step 4) Reads and marks: `GET /api/notifications?page=&size=` (default 50, max 200, newest first) returns `{content, page, size, total, totalPages}`; each row has id, kind, at, read, author `{memberId, name}` (name at read time, "Former member" for a FORMER or missing member), a revision range and a text built when read from the kind, the author's name and the count. `POST /api/notifications/{id}/read` marks one of the caller's (another user's or a missing one: 404); `POST /api/notifications/read-all` marks the caller's unread rows. Only rows of ledgers where the caller is ACTIVE are returned or marked. With the family switch off all three answer 404 like an unknown path.
- D-1108 (manager, HIST-2 step 4) An actor is never notified of their own change; the recipients are fixed when the notification is written (members ACTIVE at that instant), and no notification is written for a ledger that is not family-enabled.
- D-1109 (developer, HIST-2 step 4) No V21: V20's `notification` table has every column and CHECK needed, and its erasure functions are unchanged (`release_family_memberships` deletes the rows a user received; `delete_family_ledger` and the cascades take the rest).
- D-1110 (developer, HIST-2 step 4) The merge is one atomic statement in `Notifications.familyChanged`: a data-modifying CTE `UPDATE notification ... SET changes_count = changes_count + 1 ... WHERE read_at IS NULL RETURNING recipient_member_id`, then an INSERT for the recipients it did not update. A concurrent merge waits for the row lock and PostgreSQL re-evaluates the row after it (READ COMMITTED), so the count is never lost; a row marked read meanwhile no longer matches and a new row is created. Writers of one ledger are also serialized by the ledger's row lock. Tested with two transactions on one row.
- D-1111 (developer, HIST-2 step 4) Recipients are ACTIVE members with an account (`user_sub` set) of a SHARED ledger, other than the actor and the author; a place without an account gets none. The write is skipped when `app.family.enabled` is off. FAMILY_CHANGES counts one change per create, update, delete or settlement call and takes the ledger revision that call's transaction took (HIST-1); a call that took none (nothing changed) writes nothing. The import's own record writes (`*ForImport`) write no FAMILY_CHANGES.
- D-1112 (developer, HIST-2 step 4) Membership kinds: the author is the member the event is about (who joined, left, was removed or claimed a seat), the actor is who did it (an owner, for a removal); neither is notified. MEMBER_LEFT covers both leaving and removal (no content says which). They carry no revision range and no count. A member without an account whose row is deleted on removal takes the notification about them with it (the author's foreign key cascades).
- D-1113 (developer, HIST-2 step 4) FAMILY_IMPORTED is written once per committed import that names a family budget, at the end of the import's transaction, with the revision the import took on that budget, or no range when it changed only the importer's own side of the records. A dry run or a refused import writes none.
- D-1114 (developer, HIST-2 step 4) Texts (English, built in the pure class `NotificationText`): "{name} made a change in the family budget", "{name} made {n} changes in the family budget", "{name} imported records into the family budget", "{name} joined the family budget", "{name} left the family budget", "{name} took their place in the family budget"; "Someone" when there is no author. Each row also returns its `ledgerId` and its `changesCount`. Marking a read row again keeps its first `read_at`.
- D-1115 (PM, HIST-2 1b step 2) amends D-1113: FAMILY_IMPORTED is written only when the import took a revision on the family budget, at that revision. An import that changed only the importer's own side of the records, or nothing, notifies nobody; a second import of the same file writes none.
- D-1116 (PM, HIST-2 1b step 2): a version skipped under D-1085 (its previous version is missing, it is past seq 1, and it is not a CREATE, DELETE or ARCHIVE; a seq 1 BASELINE is no gap and is not logged) is logged at WARN with the ledger id, the record id and the version's seq, no content; `HistoryIntegrity`'s report has no place for such a count, so only the log.
- D-1117 (developer, HIST-2 1b step 2): the journal's count query finds the skipped versions in the same scan (its `changes` set keeps them, flagged, and the page query leaves them out), so a healthy read runs no extra statement; the WARN is written on every journal read that meets the gap, once per skipped version. The record history (`RecordHistory`) is not logged.

Acceptance criteria of part 1:

- (a) a record's family journal is identical before and after the cut-over: no change shown twice, none lost; narrowed
  by D-1082 (changes of a rollback), D-1083 (an erased comment read from the old table), D-1084 (the join order of an
  AMOUNT split's shares) and D-1085 (a version whose previous version is missing);
- (b) the family journal's answer has the same shape;
- (c) no version holds the payer's private side;
- (d) a personal record's history is for its owner only, a family record's for the ACTIVE members of its ledger only;
  a non-member gets the answer of a missing family budget (404);
- (e) rollback to the previous image still works: the old table is still written.

**As built for HIST-3 (part 4).** The reconcile of D-1160 for the operator is `deploy/manual/reconcile-acceptance.sql`,
V21's backfill as a rerunnable transaction with counts before and after, which refuses while anything is pending by
the stored counters (D-1165); the runbook's "Family acceptance (HIST-3)" holds it, byte for byte, after a guard that
stops unless acceptance is off in `.env`, to run after a rollback to an image older than V21 and before
`acceptance on` (D-1176). The stage check `deploy/checks/HIST-3.sql` and `.expected` keeps HIST-2's lines and adds
V21's columns, its trigger and four invariants of the counters with acceptance off (D-1179).

## 14. HIST-2 part 2 (frontend and deploy)

Status: as built (HIST-2 part 2, step 4). Part 2 is the frontend of HIST-2 over part 1's API (section 13); it changes no backend. Decisions D-1118 to D-1145 are listed below, after "As built".

### As built

- Step 1, the History panel on records (`443d41d` for D-1118 to D-1121, `25639a3`): `frontend/src/history.ts`, `HistoryPanel.tsx` (the panel is component state, not URL state, D-1122; labels as fixed maps, D-1126 and D-1127; 20 versions a page, D-1125; a sheet under 40rem, D-1128), the History action in `Entries.tsx`, `EntryEditor.tsx` (saved entries only), `Accounts.tsx`, `Categories.tsx` and `FamilyExpenses.tsx` (a family record, only with the family switch on), `icons.tsx`, `index.css`, with `history.test.ts` and `HistoryPanel.test.tsx`.
- Step 2, the Activity page (`37b5322`): `activity.ts`, `Activity.tsx` at `/activity` (D-1129, the page in the URL; D-1131, a sentence per kind; D-1132, the session note), the "Activity" entry in the name menu just above Log out in `Header.tsx` (D-1130), with `activity.test.ts` and `Activity.test.tsx`.
- Step 3, the badge and the list (`b6aba68`): `notifications.ts`, `unread.tsx`, `Notifications.tsx` at `/notifications`, the badge in `Header.tsx`, the route in `App.tsx`. The count is fetched when the shell mounts and on each route change and after a mark, never by a timer (D-1134); the badge hides at 0 and shows "99+" over 99 (D-1135); opening a row marks it read, then goes to the journal or the members of its family budget (D-1136), nothing changes before the server has answered (D-1138) and a failed mark keeps the row unread with "Try again" (D-1137); a failed count hides the badge (D-1139); the badge and the route exist only with the family switch on (D-1140). Tests: `notifications.test.ts`, `Notifications.test.tsx`.
- Step 4, this commit: the privacy page's two new sections "Record history" and "Activity and notifications" and its "How long it is kept" bullet (`frontend/public/privacy.html`, D-1141, D-1142); the deploy checks `deploy/checks/HIST-2.sql` and `.expected`, the `numbers.sql` key and the restore test's `finance.conf` line (D-1143); the RUNBOOK's note (D-1145); `e2e/specs/16-history-notifications.spec.ts` (D-1144), run only with `E2E_FAMILY=on`: A changes a family record; B's badge, the list, opening the row and the count after; A's History on the record; A's Activity from the name menu. The test catalog's and the frontend map's entries for part 2.

Not done in part 2: the payees' History action (D-1124: no screen lists payees as rows), HIST-3's acceptance of notified changes (no "Accept"), HIST-4 and HIST-5.

- D-1118 (PM, HIST-2 part 2 step 1) a "History" action on a record opens a side panel (a full-screen sheet on a phone below the existing breakpoint), no new top-level page: on Entries rows (and in the entry editor for a saved entry), accounts, categories, payees (counterparties), and family records. It lists versions newest first, with load-more paging: date and time in the user's date format and time zone (the existing helpers in `dates.ts` and `timeZone.ts`, never the browser's clock: no `new Date()` for display), who (the actor's name; "Import" and "System" for those kinds), what happened (Created, Changed, Deleted, Archived, Restored, and "State when history began" for the baseline), the cause when it is an import, demo, merge and so on, and the field changes as "field: old → new" with human labels, money formatted as elsewhere (`formatMoney`, Big.js, never JS numbers). No decision numbers and no technical words in screen text. A record that has no history (404) says so plainly in the panel. Colours only from theme tokens. Payees are not in this step: see D-1124.
- D-1119 (PM, HIST-2 part 2 step 1) the Activity page is reached from the user's name menu (next to Settings and Log out), titled "Activity": a paged list of the user's own sign-ins, sign-outs, ended sessions, settings and rates changes and, when the user is in a family budget, its membership and settings events, each with a plain sentence built from the row, the time, and a note that restarts end sessions without a sign-out event (ADR 2.3). Names as the API returns them.
- D-1120 (PM, HIST-2 part 2 step 1) the notification badge is in the header next to the user's menu, shows the unread count (hidden at 0, "99+" over 99), is fetched on page load and after each navigation or after the user marks something read, never by a timer; with the family switch off the badge and the notifications page do not exist. The list page ("Notifications") shows the text the API returns, the time, unread marked, a "Mark all as read" button; opening an item marks it read and goes to the family journal (kinds FAMILY_CHANGES, FAMILY_IMPORTED) or the members tab (membership kinds) of that ledger. No "Accept" (HIST-3).
- D-1121 (PM, HIST-2 part 2 step 1) the privacy page gets: the history of records (what a version holds, that it is kept, that "Delete all my data" erases it), the activity events and their 13 months, the notifications (in the app only, no content, hidden when you leave, and deleted with your data or when the budget is closed); every promise of the existing sections stays true. Note (D-1150): a leave hides the notifications and deletes none; they are deleted only through the deletion of the family budget (`delete_family_ledger`, V20) or the release of the memberships when the user deletes their data (`release_family_memberships`, V20).
- D-1122 (manager, HIST-2 part 2 step 1) the panel's open state and its loaded pages are component state, not URL state; opening it does not change the page's URL. It is a dialog over the page, not a page the user shares.
- D-1123 (manager, HIST-2 part 2 step 1) on Entries the History action is in each row's existing action menu (or beside the row's actions, whichever matches the screen's pattern); in the entry editor it is offered only for a saved entry, never for a new one. Entries' data loading, summary and statements do not change; only the action and the panel are added.
- D-1124 (manager, HIST-2 part 2 step 1) the payee History action waits for a screen that lists payees as rows; none exists today (the Your payees tab holds a checkbox and members). The payee action comes with a payees screen, which this step does not build (manager decision, accepted by the PM).
- D-1125 (manager, HIST-2 part 2 step 1) load-more: 20 versions per page, a "Load more" button, hidden when all versions are loaded; while a page loads the button is disabled and shows a loading text; an error on load-more keeps the loaded versions and shows the error with a retry.
- D-1126 (manager, HIST-2 part 2 step 1) field labels are a fixed map per record kind, written in the app's plain language (the same words the form uses for the field). An unknown field name shows as "Other detail" with its value, never the raw key. Values: money as `formatMoney` in its currency; dates as `formatDate` in the user's format; booleans as "Yes"/"No"; null as an em dash "—"; a reference that is an id the frontend cannot name shows as "Removed item" (not the id).
- D-1127 (manager, HIST-2 part 2 step 1) cause labels: a fixed map from the API's cause values to plain text (import, demo data, merge, and the rest as the API defines them); an unknown cause shows as "Other change". Op labels: CREATE "Created", UPDATE "Changed", DELETE "Deleted", ARCHIVE "Archived", RESTORE "Restored", BASELINE "State when history began".
- D-1128 (manager, HIST-2 part 2 step 1) on a phone (below 40rem, the app's existing breakpoint) the panel is a full-screen sheet with its own close button; above it, a right-side panel. Nothing scrolls sideways at 375 px.
- D-1129 (manager, HIST-2 part 2 step 2) the Activity page's page number is in the URL (`/activity?page=N`); the page size is the API's default (50); the list pages with "Newer" and "Older".
- D-1130 (manager, HIST-2 part 2 step 2) the "Activity" menu entry sits directly above "Log out" and below "Settings"; the page is available whatever the family switch is.
- D-1131 (manager, HIST-2 part 2 step 2) each activity row's sentence comes from a fixed map of kind to plain text; an unknown kind shows "Other activity"; a null subject name of a membership row shows "Former member" and a null actor name "Someone".
- D-1132 (manager, HIST-2 part 2 step 2) the Activity page has one session note under its title: a session can end when the browser closes or after a restart, without a sign-out event.
- D-1133 (manager, HIST-2 part 2 steps 2 and 3) times through `formatInstant` in the user's format and zone; the empty, error and loading texts; no technical word or decision number in visible text; theme tokens only.
- D-1134 (manager, HIST-2 part 2 step 3) the unread count is fetched when the signed-in shell mounts, on each pathname change, and after a mark; never by a timer, focus or visibility.
- D-1135 (manager, HIST-2 part 2 step 3) the badge links to `/notifications` with the accessible name "N unread notifications" (or "1 unread notification"); "99+" over 99.
- D-1136 (manager, HIST-2 part 2 step 3) a membership kind opens its ledger's members tab; FAMILY_CHANGES and FAMILY_IMPORTED open the family journal; the mark is sent first and the navigation follows its answer; a failed mark leaves the row unread and does not navigate.
- D-1137 (manager, HIST-2 part 2 step 3) the list pages like the Activity page: 50 a page, the page in the URL, "No notifications on this page." past the end and "No notifications yet." on an empty first page.
- D-1138 (manager, HIST-2 part 2 step 3) no optimistic update; "Mark all as read" sends read-all and then reloads the list and the count; a failed mark shows its error with "Try again" and keeps the rows.
- D-1139 (manager, HIST-2 part 2 step 3) a failed count request hides the badge, with no error text in the header.
- D-1140 (manager, HIST-2 part 2 step 3) with the family switch off there is no badge, no request to either notification endpoint, and `/notifications` redirects to `/` like the family routes.
- D-1141 (manager, HIST-2 part 2 step 4) the privacy page's new text is in two new sections, outside the Family budgets section, which stays equal to the draft.
- D-1142 (manager, HIST-2 part 2 step 4) the privacy text is plain: no decision number and no technical word; it states only what the code does (for example, the 13 months apply to sign-in, sign-out and ended-session events only, and notifications are not deleted when a member leaves). Owner decisions on these are open.
- D-1143 (manager, HIST-2 part 2 step 4) the deploy checks `HIST-2.sql` and `HIST-2.expected` follow HIST-1's pattern (read-only, invariants only, no count that moves by itself); `numbers.sql` gets the `notifications` key and the restore test's `finance.conf` gets its count. The developer and the manager both used "D-1142" for the deploy checks in messages; this number is the one that stands.
- D-1144 (manager, HIST-2 part 2 step 4) one end-to-end spec, `16-history-notifications.spec.ts`, run only with `E2E_FAMILY=on`, for two accounts: a family change, the badge and the list, the History panel and the Activity page.
- D-1145 (manager, HIST-2 part 2 step 4) the RUNBOOK gets only a note under "Deployed revisions" that HIST-2 part 2 is not deployed; its checklist follows review.

### 14.x HIST-3 part 1 (D-1154 to D-1158)

- D-1154 (PM, HIST-3) HIST-3 is developed now and deployed only if accepted and verified in production by 2026-11-28; otherwise it is deployed after the December import.
- D-1155 (manager, HIST-3 part 1) the counters are three additive columns and no index: `ledger_member.accepted_revision` (BIGINT NULL, set for ACTIVE members with an account only), `family_record.last_revision` (BIGINT NOT NULL DEFAULT 0), `family_entry_link.posted_revision` (BIGINT NOT NULL DEFAULT 0). No new index: the counters are read only by the integrity check and by HIST-3's later parts; no read statement changes.
- D-1156 (manager, HIST-3 part 1) the acceptance switch is the property `app.family.acceptance.enabled` (environment `FAMILY_ACCEPTANCE_ENABLED`, default false), read by a bean `FamilyAcceptanceSwitch` next to `FamilySwitch`. In this part nothing branches on it; it only logs its state at startup.
- D-1157 (manager, HIST-3 part 1) the backfill in V21: `accepted_revision` := the ledger's revision for each ACTIVE member with an account; `last_revision` := the revision of the record's latest version, or 0 when it has no version; `posted_revision` := its record's `last_revision`. After the migration nothing is pending.
- D-1158 (manager, HIST-3 part 1) join, claim and return set `accepted_revision` to the ledger's head at that transaction (after its lock); leave and becoming FORMER set it to null. A deleted record has no row, so it has no counter; its links are removed or re-posted by the change set that deletes it.

### 14.y HIST-3 part 2 (D-1159 to D-1164)

- D-1159 (PM, HIST-3 part 2) pending is computed from records, never from gaps in revision numbers: record R is pending for member m when R.last_revision > accepted_revision(m) (equivalently: no non-detached link and last_revision > accepted_revision, or a non-detached link with posted_revision < last_revision). A revision that changes no record (a category rename and the other label-only changes of D-1014) advances accepted_revision ONLY for members whose accepted_revision equals the previous head (revision - 1); lagging members keep theirs. With the switch off, everybody advances at each revision, as before.
- D-1160 (PM, HIST-3 part 2) an idempotent service method re-runs the V21 backfill (counters from record_version, links, and accepted_revision := head for ACTIVE members with an account). It refuses, with a clear error, while the switch is on, or when any family ledger has a member whose accepted_revision is below head. The deploy script uses it before the switch is turned on (part 4: the rollback to the V20 image writes no counters).
- D-1161 (manager, HIST-3 part 2) a family record change set (create, edit, delete, settle) with the switch on posts only into the actor's books (and, for a settlement, the actor's side) and only if the actor is caught up; it sets last_revision = R on the record, posted_revision = R on the actor's links, and accepted_revision = R for the actor. Other members are not touched; their records become pending by D-1159.
- D-1162 (manager, HIST-3 part 2) the author rule: an actor who is not caught up and tries to create, edit, delete or settle a family record gets 409 with the stable code `FAMILY_PENDING_CHANGES` and the count of pending records, in the message "accept the n pending changes first". The count is one indexed statement, in the reusable method `pendingRecords(ledger, member)`, which part 3 uses for Accept. Detached links (detached_at set) are ignored; members without an account accept nothing and are never pending. The 409 offers "Accept" in the same place only in part 4 (D-1027).
- D-1163 (manager, HIST-3 part 2) a deleted family record is recognised by its soft delete (deleted_at set, V7) and its last_revision, which the delete moves like any change; no new table. Other members' links to it are pending by D-1159 until they accept (part 3).
- D-1164 (manager, HIST-3 part 2) an Excel import commit by a lagging actor goes through the same posting path and gets the same 409 (`FAMILY_PENDING_CHANGES`); the importer's own refusal text is part 3 and is not written here.
- D-1165 (manager, HIST-3 part 2) the reconcile of D-1160 (`AcceptanceCounters`) refuses on the counters as stored, before it recomputes them: a member with a record whose last_revision is above their accepted_revision, or an attached link posted below its record's last_revision. The recomputed counters would refuse the rollback case itself (the V20 image writes no counter, so links look stale), and the stored check still refuses real lag from a switch-on period. The importer's commit (D-1164) takes the author rule's check under the ledger lock at its start, before any row or category is written, so a lagging uploader gets 409 FAMILY_PENDING_CHANGES.

### 14.z HIST-3 part 3 (D-1166 to D-1172)

- D-1166 (PM, HIST-3 part 3) HIST-3 deploys dark: the existing e2e specs 03, 04, 05, 07 and 09 stay on switch OFF and unchanged; adapting them is the later "turn acceptance on in production" step, not part of HIST-3. Part 4 adds one new local spec and the deploy script's switch.
- D-1167 (PM proposal, HIST-3 part 3) a successful accept marks the accepting member's unread FAMILY_CHANGES, FAMILY_IMPORTED and FAMILY_RESTORED notifications of that ledger with to_revision at most the head he accepted as read. Nothing else about notifications changes.
- D-1168 (manager, HIST-3 part 3) the Accept action (POST /api/family-ledgers/{ledgerId}/accept): one transaction, the family ledger's row lock first; for the calling ACTIVE member with an account only; re-posts into his books only every record with a pending change (D-1159), created, edited, deleted (soft: his posting is removed as a normal delete does) or settled; re-runs his openings; sets posted_revision on his links and then accepted_revision to the ledger's current revision. It takes no ledger revision. Idempotent: a caught-up member gets 200 with 0. Returns the number of records accepted. With the switch off the endpoint answers 404 as an unknown path does.
- D-1169 (manager, HIST-3 part 3) the pending marks on the family records list and detail: pendingForMe is computed by one batched statement per page, over the page's record ids and the caller's member row; with the switch off it is false and no statement runs.
- D-1170 (manager, HIST-3 part 3) the pending summary (GET /api/family-ledgers/{ledgerId}/pending) answers the count and the ids of the caller's pending records; with the switch off it answers 404 as an unknown path does.
- D-1171 (manager, HIST-3 part 3) the integrity report with the switch on: a member with pending records shows pendingChanges with its count and his debt-versus-family-balance comparison is skipped; a caught-up member is compared as before. With the switch off the output is byte-for-byte as now.
- D-1172 (manager, HIST-3 part 3) the importer's dry run by a lagging uploader lists the pending changes as a named note, which does not fail the run: "N family changes are waiting for you; accept them before committing". The commit refusal of D-1164 is unchanged.

### 14.w HIST-3 part 4 (D-1173 to D-1180)

- D-1173 (PM, HIST-3 part 4) the lagging uploader's dry run lists ONE named non-failing note ("N family changes are waiting for you; accept them before committing", D-1172) and NO per-row errors for family rows caused by the author rule. The family rows that would have been checked are reported in the run's summary as a count, worded "not checked until you accept". The run stays DRY_RUN and writes nothing. The commit refusal (409, FAMILY_PENDING_CHANGES, D-1164) is unchanged.
- D-1174 (PM, HIST-3 part 4) the acceptance UI is part 5, not part 4. HIST-3 deploys dark without it.
- D-1175 (manager, HIST-3 part 4) `deploy/deploy.sh acceptance on|off` copies `switch`'s preflight: `on` refuses on health, a HEAD that isn't the last good deploy, images that aren't its content and unfinished work; `off` prints each of them as a WARNING and goes on, as `switch off` does. Unlike `switch off` (D-50), both directions need the read-only role, since both read the pending count. It reads neither the pages nor the numbers: the restart changes no data and no page.
- D-1176 (manager, HIST-3 part 4) the reconcile is the manual SQL file `deploy/manual/reconcile-acceptance.sql` (V21's backfill as `AcceptanceCounters` reruns it, with counts before and after, refusing while anything is pending by the stored counters). The operator never runs the file: the runbook's block ("Family acceptance (HIST-3)") holds its text in a heredoc after a guard that stops unless `FAMILY_ACCEPTANCE_ENABLED` in `.env` is absent or `false`, and a fresh backup, run as the app's login `finance` like "Delete a user". `deploy/tests/run.sh` checks that the block is the file byte for byte; the file was tried on a throwaway database migrated by Flyway to V21.
- D-1177 (manager, HIST-3 part 4) `acceptance off` refuses while any record is pending ("accept first", with the count) and also when the count can't be read (no role, the check failing, or an unexpected line).
- D-1178 (manager, HIST-3 part 4) `verify` and `finish` print one line about family acceptance (the `.env` line and the api's logged line), for information only: never a problem, never a stop, so their verdicts don't change.
- D-1179 (manager, HIST-3 part 4) the pre-check is `deploy/checks/acceptance.sql`, a check file without an `.expected` (like `numbers.sql`): one line `acceptance members=<m> links=<l> pending=<p>` that `deploy.sh` parses; `on` needs all three 0 and the family switch on in `.env` and in the running api. `numbers.sql` gets no key (V21 adds no table). The stage check `HIST-3.sql` is HIST-2's lines with the Flyway line at V21, then V21's columns, its trigger by name and four invariants of the counters that hold with acceptance off.
- D-1180 (manager, HIST-3 part 4) D-1173's count is `totals.notCheckedUntilAccepted` of the import report (also in the stored run summary, and one line of the Markdown report when above 0); it counts each family row whose write the author rule refused in a dry run, including a payment side and each row of a grouped settlement.
- D-1181 (manager, HIST-3 part 4) detached family links (a member who left, `detached_at` set) are never stamped again (`CrossLedgerWriter` stamps attached links only), so the pre-check `deploy/checks/acceptance.sql`, the invariant of `HIST-3.sql` and the reconcile's counts before and after count attached links only (`detached_at IS NULL`). The reconcile's UPDATE of the links stays V21's (and `AcceptanceCounters`'): over every link, detached ones included, setting each to its record's `last_revision`; nothing reads a detached link's counter, and a record the leaver is in is frozen, so it doesn't move afterwards. `FamilyCountersApiTests.aDetachedLinkIsNotCountedByTheStageCheck` runs HIST-3's query after a leave and the remaining member's change sets.

## 15. Book snapshots (HIST-4 family part)

Status: design (2026-11-26); part a built (2026-11-26, section 15.11), part b built (2026-11-26, section
15.12), part c built (2026-11-27, section 15.13), part d-1 built (2026-11-29, section 15.14), part d-2 built
(2026-12-01, section 15.15), part e built (2026-12-01, section 15.16), part f built (2026-12-01, section 15.20; D-1436
resolved: option a). Section 10 holds the
decisions of HIST-0, so this part is section 15. The PM's decisions D-1290 to D-1296 are taken as given; D-1300 to
D-1334 are the manager's and settle what the PM left open. The owner can overrule any "(manager)" decision. Line
numbers refer to HEAD `398779c`.

### 15.0 The PM's decisions (given)

- D-1290 (PM) A snapshot covers the member's whole book: the personal ledger and his part of every family budget where
  he is an ACTIVE member; it stores the revision of each of these ledgers.
- D-1291 (PM) A restore returns only the family records whose every change after the snapshot was made by the restoring
  member (versions after the family ledger's snapshot revision with actor = him, imports by him included). A record
  anyone else changed after the snapshot stays as it is and is listed in the preview (KEPT_OTHER_MEMBER).
- D-1292 (PM) A restored family record is re-posted under the budget's current membership and split rules, exactly as an
  edit of the record made now would be. A record that cannot be posted under the current rules is a blocker naming it.
- D-1293 (PM) D-1219 extends to family records imported from the restoring member's own Excel.
- D-1294 (PM) "Restore this version" works for a family record too, under D-1291 to D-1293.
- D-1295 (PM) For other members a restore is the restoring member's change of those records: acceptance off, posted at
  once with the usual notification; acceptance on, a change set they accept.
- D-1296 (PM) FAMILY_SNAPSHOTS_UNSUPPORTED (D-1193) is retired for book snapshots; HIST-5 becomes "snapshot of a whole
  family budget (all members' records), by consent".
- D-1236, D-1237 and D-1238 (restoreArchived marks, the version-restore answer, `GET /api/history/archived`) stay and
  extend to FAMILY_RECORD. They were decided by the owner in chat on 2026-11-26 and are recorded here by part d-1
  (section 15.14), which implements them for the personal record types:
  - D-1236 A version is "restoreArchived" when a restore set it aside: a later RESTORE version of the same record has
    restored_from pointing to an earlier version, and this version's seq lies strictly between that target and the
    RESTORE version; also an ARCHIVE version (a record created after the target and removed by a restore). The API
    field is "restoreArchived" (not "archived", which is rule 12's flag on accounts and categories).
  - D-1237 A one-version restore makes a BEFORE_RESTORE snapshot (named "Before restoring <type> <id> version <seq>",
    cut to 80), takes the revision once per ledger written, writes restore_run with kind VERSION (snapshot_id null; if
    the schema forbids it, add a migration), restore_item rows, one RESTORE activity event, and answers like a
    snapshot restore: 200 {runId, revision, beforeSnapshotId, counts} (+ families when a budget was written); 409
    RESTORE_STALE; 422 with blockers; 404 for another user's record.
  - D-1238 GET /api/history/archived?type=&page=&size= lists records whose latest version is ARCHIVE and whose live
    row is gone, newest first, size default 50, max 200, optional type filter; each item: type, id, the ARCHIVE
    version's seq, revision, time, and a short label from the last live content.

### 15.1 What the code does today (the base this builds on)

- A snapshot is one row of one ledger (V22: `snapshot.ledger_id`, `revision`), created only for a personal ledger
  (`SnapshotService.java:73`, `:174-178`), under `SELECT revision FROM ledger … FOR SHARE` (`:77`), with the live-count
  check (`:79-85`) and the cap of 1,000 (`:87-91`).
- The restore locks the personal ledger `FOR UPDATE` and marks it locked (`RestoreService.java:102-105`), checks one
  revision (`:109-111`), plans again (`:112`), writes the BEFORE_RESTORE snapshot (`:116`), takes one revision (`:120`),
  writes, stamps the sync columns (`:221-227`), then one `restore_run` with `before_snapshot_id NOT NULL` (V23 line 17)
  and its items (`:123-138`).
- The planner is set-based over one ledger and the four personal types (`RestorePlanner.java:129-137`, `:183-200`,
  `:528-531`, `:541-546`; `LedgerState.java:22-30`). It refuses entries a family budget posted (`FAMILY_GUARDED`,
  `RestorePlanner.java:313-323`) and never touches derived rows.
- `lockLedger` takes `FOR NO KEY UPDATE` once per transaction (`HistoryService.java:101-112`); the revision fails a
  ledger not locked first when the test guard is on (`:350-353`). Family writers lock the family ledger
  (`FamilyRecordService.java:1970-1978`), the record (`:1981-1992`), then every member's personal ledger by ascending
  id (`CrossLedgerWriter.java:80-92`, called at `FamilyRecordService.java:311`, `:488`, `:771`).
- A family record's content holds `deleted` and `externalRef` and the shares (`RecordContents.java:218-255`); a soft
  delete writes op DELETE with the content kept (`HistoryService.java:229`, `:250`), and the row stays
  (`HistoryJobs.java:148`). Versions carry `actor_member` (the family `ledger_member` id) and cause IMPORT for imports
  (`HistoryService.java:271-279`).
- Posting a record re-reads the live record and members and rewrites every link (`FamilyPostingService.java:267-366`);
  with acceptance on only the actor is posted and his `accepted_revision` moves (`:177-192`). A link that is not
  system-owned and belongs to another member makes the posting throw (`:341-345`, `:637-641`).
- The import recognises a family row by `external_ref` and compares `content_hash` and `imported_version`
  (`ImportSync.java:80-97`); a record deleted in the app stays deleted (`:84-86`); the stamp is
  `FamilyImportSync.java:73-80`; V13 pairs the five import columns (V13 lines 191-209).
- `notification` already accepts the kind `FAMILY_RESTORED` (`Notifications.java:132`); nothing writes it yet.
- No code writes a `BEFORE_IMPORT` snapshot yet (D-1200).

### 15.2 Data model (point 1)

- **D-1300 (manager) A child table, not a JSON column and not one snapshot row per ledger.** V24 adds
  `snapshot_ledger (snapshot_id BIGINT NOT NULL REFERENCES snapshot (id) ON DELETE CASCADE, ledger_id BIGINT NOT NULL
  REFERENCES ledger (id) ON DELETE CASCADE, revision BIGINT NOT NULL CHECK (revision >= 0), member_id BIGINT NOT NULL,
  PRIMARY KEY (snapshot_id, ledger_id))`, an index on `(ledger_id)`, and V19's `history_immutable()` as its guard (it
  reads `OLD.ledger_id`, so a delete passes under `delete-all` or when the ledger is gone, V19 lines 61-77). `member_id`
  is the snapshot maker's `ledger_member` id in that budget (no foreign key, as `restore_item`'s versions). Options
  considered: a JSONB map on `snapshot` (no foreign key, so a deleted budget would leave a stale id, and an UPDATE would
  be needed, which the guard refuses); one `snapshot` row per ledger grouped by a book id (every list, count and cap
  query of `SnapshotService` would change, and a family ledger would "own" rows of one person's book). The child table
  is additive and leaves every existing statement as it is.
- **D-1301 (manager) The personal part stays on the `snapshot` row; old rows are not rewritten.** `snapshot.ledger_id`
  and `revision` remain the personal ledger's. `snapshot_ledger` holds only family ledgers. A snapshot with no
  `snapshot_ledger` row (every existing MANUAL and BEFORE_RESTORE row, and any snapshot taken with the family switch off
  or by a member of no budget) is a personal-only book; no backfill, no migration of old rows. A BEFORE_RESTORE
  snapshot of a book restore gets the same family rows as a book snapshot taken at that instant.
- **D-1302 (manager; confirmed by the PM) Cap: 20 family ledgers per snapshot; above it the snapshot is refused** with 409
  `SNAPSHOT_TOO_MANY_BUDGETS` ("You are in more than 20 family budgets, so a snapshot can't cover them all"), never
  truncated: a snapshot that silently left a budget out would restore a book that isn't whole. The 1,000 snapshots per
  personal ledger (D-1195) stays and also counts BEFORE_RESTORE rows, as today (`RestorePlanner.java:195-200`).
- **D-1303 (manager; confirmed by the PM) Erasure and departures.**
  - "Delete all my data": the personal ledger's snapshots go as today; their `snapshot_ledger` rows go by the
    `snapshot_id` cascade under `app.writer = 'delete-all'`. The family `restore_run` rows of the member stay with the
    budget, like the versions they wrote (section 8), and read "Former member".
  - Leaving a budget: the rows stay. A restore of that snapshot skips the budget (no blocker), and the preview lists it
    under `skippedBudgets` with reason `NOT_A_MEMBER` ("You are no longer a member of this family budget; its records
    are left as they are"). If he has returned and is ACTIVE again, the budget is included.
  - A budget deleted: its `snapshot_ledger` rows and its `restore_run` rows go by the `ledger_id` cascades (V23 line 9,
    V24); the snapshot stays as a smaller book, and the preview lists nothing for it.
- **D-1304 (manager) One `restore_run` per ledger, linked to the personal run.** V24 adds `restore_run.parent_run_id
  BIGINT` (no foreign key: the personal run goes with the user's erasure while the family runs stay), drops NOT NULL from
  `before_snapshot_id`, and adds `CHECK (before_snapshot_id IS NOT NULL OR parent_run_id IS NOT NULL)`. The personal run
  is written as in 2b (kind SNAPSHOT or VERSION). A family run has `kind` BOOK (or VERSION), `snapshot_id` and
  `before_snapshot_id` NULL (both point at personal-ledger rows that the user's erasure deletes, so a foreign key there
  would block delete-all), `parent_run_id` = the personal run, `actor_member` = his family member id. Rollback: the image
  before V24 always sets `before_snapshot_id`, never reads `snapshot_ledger` or `parent_run_id`, and treats every
  snapshot as personal (D-1031 holds for it), so it runs unchanged on V24 (D-1040).

### 15.3 Taking a book snapshot consistently (point 2)

- **D-1305 (manager) Lock order and strength.** In one READ COMMITTED transaction: (1) read the list of family ledgers
  where he is ACTIVE with his account, without a lock; (2) `SELECT revision FROM ledger WHERE id = :f FOR SHARE` for
  each, by ascending id, reading each revision after its own lock; (3) the personal ledger `FOR SHARE` as today
  (`SnapshotService.java:77`), its revision after the lock; (4) read the list again, and if it differs (he joined, left
  or was removed meanwhile) answer 409 `SNAPSHOT_RETRY` ("Your family budgets changed while the snapshot was taken; try
  again"); (5) the consistency check per ledger (D-1307), the caps, the inserts, one SNAPSHOT_CREATED event with
  `ledgers` in its details.
- **Why it is consistent.** Every writer that changes a member's personal ledger because of a family budget holds that
  budget's row `FOR NO KEY UPDATE` from its start to its commit (`FamilyRecordService.java:308-311`,
  `FamilyAcceptance.java:63`, `ImportService.java:437-446`, `CrossLedgerWriter.java:80-92`). `FOR SHARE` conflicts with
  `FOR NO KEY UPDATE` and not with itself. Once the snapshot holds every one of his budgets' rows, no family change can
  reach his personal ledger before the snapshot commits; a personal-only save that commits between steps 2 and 3 is
  seen by step 3's read. So the revisions stored are a cut no change set crosses.
- **Why no deadlock (D-1234).** The snapshot takes family rows by ascending id, then the personal row, and nothing else
  with a lock: exactly the D-1234 order with no record row. A family writer of budget F holds F, maybe the record, then
  personal rows ascending; it never waits for a family row the snapshot holds while holding a personal row the snapshot
  wants, because it takes its family row first and only one. Acceptance takes F, then personal rows
  (`FamilyPostingService.java:202-206`). A concurrent book restore by the other member takes family rows ascending,
  then records, then personal rows (D-1316): both sides go up the same order. The one writer outside the order is
  `UserDataService.deleteAll` (personal row before the family rows, the open follow-up of 2c-1): a snapshot by the same
  user at the same instant as his own delete-all can end in 40P01 for one of them, which is retried by nobody and
  answers 500. Accepted until that follow-up is fixed; part 15.10/a fixes it first (D-1334).
- **D-1306 (manager) FOR SHARE is enough (D-1196 kept).** The snapshot writes no row of the ledgers it locks, takes no
  revision and must not block other snapshots or readers; `FOR SHARE` waits for every change set in progress and keeps
  new ones out until it commits, which is all the cut needs. `FOR NO KEY UPDATE` would serialize snapshots of two
  members of one budget for no gain.
- **D-1307 (manager) The consistency check per family ledger** compares the number of `family_record` rows (deleted ones
  too, since a soft delete keeps the row, `HistoryJobs.java:148`) with the number of records that have a version at or
  before the revision, and the live family categories with the state's FAMILY_CATEGORY count. A mismatch refuses with
  `HISTORY_INCONSISTENT` as for the personal part (`SnapshotService.java:80-85`).

### 15.4 The plan (point 3)

Per family ledger F in the snapshot (ACTIVE now), with M = the snapshot's revision of F, H = F's head and me = his
member id in F:

- **D-1308 (manager; confirmed by the PM) Who changed a record.** One statement per F: `SELECT record_type, record_id, bool_and(actor_member
  = :me) AS mine FROM record_version WHERE ledger_id = :f AND revision > :m AND record_type IN ('FAMILY_RECORD',
  'FAMILY_CATEGORY') GROUP BY 1, 2`. A record is his when every such version has `actor_member = me`, whatever the
  cause (EDIT, IMPORT, RESTORE). A version with `actor_member` NULL (a BASELINE or RECONCILE, SYSTEM) counts as someone
  else's: nobody can tell whose change it was. A record not his is KEPT_OTHER_MEMBER and is not written.
- **D-1309 (manager) Outcomes of a family record** (live = the row with `deleted_at IS NULL`; target = its latest version
  at or before M):
  - RESTORED: target is a live version, the record is live now, the hashes differ;
  - RETURNED: target is a live version, the record is soft-deleted now (undeleted, `deleted_at` cleared);
  - DELETED: target is a DELETE (it was deleted at M), the record is live now (soft-deleted again);
  - ARCHIVED: no target (created after M, by him, an import of his included) or the target is an ARCHIVE: soft-deleted,
    and its import keys freed (D-1324);
  - UNCHANGED: as now, or deleted both then and now;
  - KEPT_OTHER_MEMBER: anyone else changed it after M (D-1291);
  - each item of RESTORED and RETURNED carries `recalculated: true` when the shares under today's rules differ from the
    target's shares (D-1292), so the preview can say "shares recalculated for today's members".
- **D-1310 (manager) Family categories follow the same rule.** A FAMILY_CATEGORY changed after M only by him is
  RESTORED, RETURNED or removed (ARCHIVED/DELETED) as personal reference records are; a removal is KEPT when a family
  record after the plan (KEPT_OTHER_MEMBER ones included) or any member's posting uses it (rule 12; one statement over
  `posting.category_id` and `family_record.category_id`). A category anyone else touched is KEPT_OTHER_MEMBER. Reason:
  a restored record may need its category back, and treating categories differently from records would make "every
  change after the snapshot was mine" mean two things.
- **D-1311 (manager) Settlements** are records like the others under D-1308 and D-1309. A settlement whose other side
  has been put on an account of the other member's (a link that is not system-owned) is a blocker when the plan would
  change or remove it: the posting would throw (`FamilyPostingService.java:341-345`) and `requireNotPlaced` refuses it
  today (`FamilyRecordService.java:1029-1040`).
- **D-1312 (manager; confirmed by the PM) The payer's own side is not history.** The payment account, note and payee of the payer (D-16) are
  in his derived payment entry, not in the version, so no version records a later move of them and D-1291 does not see
  it. RESTORED keeps the payment as it is now (`Unchanged`); RETURNED and a payer whose link is gone post the payment
  as "paid later" (`Later`, the UNSPECIFIED_PAYMENTS account, as `join` does at `FamilyPostingService.java:247-248`), and
  the preview counts them in `paymentLater` with the text "the payment goes to 'paid later'; choose the account again".
  (Item for the UI part, D-1333, note only: the "paid later" note must say whose payment it is when it includes other
  members' payments.)
  The payment account is not added to family record versions (D-16, rule 11). A link of another member that is not system-owned is the blocker of D-1311.
- **D-1313 (manager) The stale check covers every ledger.** The preview answers `atRevisions` (ledger id to revision,
  the personal one included); the restore request sends it back (`{"atRevisions": {...}}`; a personal-only snapshot may
  still send `atRevision`). After the locks, any ledger whose revision differs gives 409 `RESTORE_STALE` with the same
  text as D-1227; a ledger present in one and not the other (joined, left) is stale too.
- **D-1314 (manager) Blockers** (422, nothing written, the 2b envelope; record type and id set where one is named):

  | code | when | message |
  |---|---|---|
  | `FAMILY_PENDING_CHANGES` | acceptance on, he has pending changes in F, and the plan writes to F or a restored personal entry uses a category of F (D-1359; was: whenever he has pending changes in F) | "Accept the n pending changes in '<budget>' first" |
  | `FAMILY_JOINED_AFTER` | a restored record dated before a member's join date gives that member a share or a side | "family record N is dated before <member> joined, so it can't be restored as it was" |
  | `FAMILY_MEMBER_NOT_ACTIVE` | the payer, the payee or a member with a share in the target is no longer ACTIVE (left, removed, FORMER) | "family record N names <member>, who is no longer in the family budget" |
  | `FAMILY_RECORD_FROZEN` | the record is frozen now (`FamilyRecordService.java:1922-1934`) and the plan changes it | "family record N is frozen: a member it involves has left the family budget" |
  | `FAMILY_CATEGORY_MISSING` | the target's category is deleted or archived after the plan | "family record N uses category C, which is missing or archived; restore that category first" |
  | `FAMILY_SIDE_PLACED` | D-1311, or another member's side of an expense on his own account | "<member> has put their side of family record N on an account of theirs; only they can change it" |
  | `FAMILY_INVALID_TARGET` | any other refusal of the record's validators (split, amounts, currency), with the validator's own text | the validator's message, prefixed "family record N: " |
  | `KEY_COLLISION` | a RESTORED or RETURNED record's `external_ref` is held by another record now (an import created it again) | as 2b's text, "family record N has the same unique key as family record K" |
  | `HISTORY_INCONSISTENT` | D-1307 fails for F | "The history of '<budget>' doesn't match it yet; try again later" |
  | `SNAPSHOT_LIMIT_REACHED`, `REFERENCE_MISSING`, `INVALID_TARGET`, `DERIVED_RECORD`, `FAMILY_GUARDED` | as today, personal part | unchanged |

  No start-date blocker: a budget's start date never changes (V7's `ledger_fill_start_date`, V7 lines 19-37), so a
  target dated on or after it then still is.
  A personal entry that uses a family category is checked against the family part's state after the plan, so a family
  category the plan removes is a `REFERENCE_MISSING` there.
  (Amended by D-1359, 15.13: FAMILY_PENDING_CHANGES blocks only a budget the restore touches.)
- **D-1315 (manager; confirmed by the PM) Who may restore.** Any ACTIVE member with an account restores his own book; no owner rule, because
  D-1291 already limits the restore to his own changes. D-1015/D-1030 (owners only) stay for HIST-5's whole-budget
  restore.

### 15.5 The write (point 4)

- **D-1316 (manager) One transaction, one order.** READ COMMITTED: (1) `lockLedger` of every family ledger in the plan,
  ascending; (2) for each F, the candidate records `FOR UPDATE` by ascending id (one statement per F); (3) the personal
  ledgers of all members of those budgets by ascending id (`CrossLedgerWriter.lockLedgers`, which also covers his own);
  (4) the stale check (D-1313); (5) the plan again under the locks; blockers give 422; (6) the BEFORE_RESTORE book
  snapshot at the current revisions (D-1318); (7) the family writes per F, then the personal writes as 2b; (8) stamps,
  runs, items, events, notifications. The personal ledger's row is taken with `lockLedger` (`FOR NO KEY UPDATE`), not
  the 2b `FOR UPDATE`: every writer takes `FOR NO KEY UPDATE` first and it conflicts with itself and with `FOR SHARE`, so
  it excludes as much; `markLocked` is then no longer needed by the restore (kept for any other caller).
- **D-1317 (manager) Records go through the family record code.** New package-private methods of
  `FamilyRecordService`: `restoreRecord(family, recordId, target)` and `removeForRestore(family, recordId, archive)`.
  `restoreRecord` runs the checks of `updateRecord` (date, category, payer, payee, amounts, currency, split,
  JOINED_AFTER, frozen) on the target's family fields, computes the shares from the target's split method
  and basis with the current members (`ShareSplit`, as an edit), writes the row and shares, writes the version through
  `HistoryService.restored` (op RESTORE, `restored_from` = target version, cause RESTORE), stamps `last_revision`
  (`FamilyRecordService.java:2132-2139`), writes the import columns as D-1323 says (the five together, never some of
  them: V13 lines 203-204) and calls `FamilyPostingService.post(family, recordId, payment)` with D-1312's
  payment. The permission checks of `updateRecord` (author, payer, owner) are replaced by D-1308. The planner calls the
  same check code (no write) so that preview and apply refuse the same records; a refusal at apply that the plan missed
  rolls everything back (500 is a bug, the tests assert none).
  `removeForRestore` sets `deleted_at` as `delete` does (`:506-512`) and posts with `Unchanged`, so every member's
  derived entries go; with `archive` it also clears the five import columns (D-1324) and writes op ARCHIVE whose content
  is the live record after the write (deleted, no ref), so the integrity check, the baseline job and the lazy drift rule
  need no family exception (`HistoryJobs.java:157-170`, `HistoryService.java:224-241`). A DELETED one writes op DELETE.
  Family categories are written as personal reference records in 2b (`RestoreService.java:186-203`), against `category`
  rows with `user_id IS NULL`.
- **D-1318 (manager) BEFORE_RESTORE covers the whole book.** `SnapshotService.createBeforeRestore` gets the map of
  revisions and writes the `snapshot` row and one `snapshot_ledger` row per family ledger of the restore (the ledgers he
  is ACTIVE in now; none for a budget he left), at the revisions read under
  the locks, before any revision is taken. No `FOR SHARE`: the restore holds stronger locks.
- **D-1319 (manager; confirmed by the PM) Revisions.** One revision per ledger written, taken once per transaction (`HistoryService.revision`
  remembers it per ledger, `:361-367`); a family ledger in the plan with nothing to write takes none (unlike D-1228 for
  the personal ledger): such a budget gets no revision and nothing becomes pending for its other members. The personal ledger always takes
  its revision (D-1228 kept).
- **D-1320 (manager) Runs, events and notifications.** The personal `restore_run` as 2b, its `counts` holding the
  personal outcomes and a `family` map per ledger; one family `restore_run` per F written (D-1304) with its
  `restore_item` rows (FAMILY_RECORD and FAMILY_CATEGORY, written outcomes only; KEPT_OTHER_MEMBER is counted in
  `counts`, not itemised, as KEPT in 2b). One `RESTORE` activity event without ledger id (2b) plus one per F with
  `ledger_id` = F (so the budget's Activity shows "X restored their records: n records changed"). One FAMILY_RESTORED
  notification per other ACTIVE member with an account of F, range R..R, `changes_count` = the written records,
  never to the restorer (D-1108); text "{name} restored their records in the family budget" (one row of
  `NotificationText`).
- **D-1321 (manager) Acceptance (D-1295).** Off: `post` posts to every member at once (`only` null). On: the restorer must
  be caught up (blocker D-1314); `post` posts only to him and moves his `accepted_revision`
  (`FamilyPostingService.java:177-192`); the others' records are pending by `last_revision` (D-1159) and their Accept
  re-posts them from the live record. (Amended by D-1360, 15.13: "nothing new is needed on their side" was wrong; their
  Accept also puts a payment of theirs that has no entry on their "paid later". FAMILY_PENDING_CHANGES blocks the
  restorer only where the restore touches, D-1359.) FAMILY_RESTORED is marked read by their
  Accept (D-1167, `Notifications.java:128-133`).

### 15.6 Undo (point 5)

- **D-1322 (manager) Undo is a restore of the BEFORE_RESTORE book snapshot, under the same rules.** The restore's own
  versions carry `actor_member` = the restorer, so a record nobody else touched since comes back to its state before the
  restore. A record another member changed between the restore and the undo is KEPT_OTHER_MEMBER: it keeps the other
  member's state, which was made on top of the restored one, and the undo preview lists it with that member's name and
  the text "changed by <member> after your restore; left as it is". Nothing forces the undo to be complete: "nothing is
  lost" still holds (all versions stay, D-993), and the restorer can restore that record's earlier version himself if
  D-1291 allows it at that time.

### 15.7 Import sync for family records (point 6)

- **D-1323 (manager) The marker is the 2b marker, in `family_record.content_hash`.** After the writes of F, in the same
  transaction and with no version (D-1231's rule), for every RESTORED or RETURNED record. V13's CHECK
  (V13 lines 203-204) wants `external_ref`, `content_hash`, `imported_version`, `imported_by_member_id` and
  `imported_at` all NULL or all set, so `restoreRecord` always writes the five together:
  - the target has no `external_ref`: all five NULL;
  - the target has an `external_ref` and the live row holds its import columns (a RESTORED or RETURNED record that was
    never archived): `imported_version = version` (read after all the writes), the other four kept, so its stored
    hash stays the one of the last import;
  - the target has an `external_ref` and the live row's import columns are NULL (the record was ARCHIVED, D-1324, and
    is now RETURNED, restored after a `KEY_COLLISION` was cleared, or brought back by an undo, D-1322): all five set,
    `external_ref` = the target's, `content_hash = RESTORED_IMPORT_HASH`, `imported_version = version`,
    `imported_by_member_id` = the restorer's member id in F, `imported_at = now()`.
  - (D-1422, 15.18) the target is an import's CREATE version without an `external_ref` (a record imported before
    D-1413): the record keeps its current import columns, as in the second case (all NULL if they are NULL now).
  The importer then sees the record as untouched since its import (`version = imported_version`): a differing file
  row whose hash is the stored one is REPLANNED (`ImportSync.java:91-92`), a differing plan with another hash is EDITED (`ImportSync.java:94`),
  and both are written over it; with an equal plan it is UNCHANGED for the stored hash or RESTAMP for another (`:89`).
- **D-1324 (manager) An ARCHIVED family record frees its import keys.** A family record is soft-deleted, and a deleted
  one stays deleted for every import (`ImportSync.java:84-86`), so a plain soft delete would make "undo an import, fix the
  file, import again" fail. `removeForRestore(…, archive = true)` therefore sets `external_ref`, `content_hash`,
  `imported_version`, `imported_by_member_id` and `imported_at` to NULL in the same UPDATE as `deleted_at`. The next
  import finds no record with the ref and creates a new one (NEW), as D-1038 does for a personal entry; the earlier
  versions keep the ref, so restoring the archived record later meets `KEY_COLLISION` if the import made it again.
  A DELETED outcome (deleted at M) keeps its keys: it was a deletion in the app then, and stays one.
- **Round trip.** import (creates r, his IMPORT version) → book snapshot S → import of an edited file (EDITED, his IMPORT
  version) → restore S (r is his only: RESTORED; it keeps the edited file's hash, `imported_version = version`) →
  re-import of the same edited file: REPLANNED (`ImportSync.java:91-92`), the file's version is written; re-import of
  the first file: RESTAMP (`:88-89`). An import of a row created after S: ARCHIVED by
  the restore, NEW at the re-import. If the other member edited r between S and the restore: KEPT_OTHER_MEMBER, and the
  re-import's result is as without the restore. The same holds for a partner's place whose rows he imports (his
  actor, D-1308).

### 15.8 Performance (point 7)

- **D-1325 (manager) The planner's statements are a fixed number per ledger, never per record.** Personal part: 2b's
  fixed set (about 15). Per family ledger, about 10: the head; the D-1307 counts (two); D-1308's grouping; the targets
  (`DISTINCT ON` at or before M over the candidates, one statement); the live records with shares (two, set-based, as
  `RecordContents.loadAll` does for entries); members; categories and their uses (two); links not system-owned of the
  candidates (one); pending (one, when acceptance is on). Total about 15 + 10L for L budgets. The rule checks of D-1317
  run in memory over what was loaded.
- **The write** is per record, because posting is: for a budget with m members with an account, each written record
  costs about 8 statements (row, shares, version reads and insert, last_revision) plus about 4 + 3m for `post` (record,
  members, shares, links, then per member a compare and at most a replace), and each F about 3 + 3·m·c for `openings`
  (c currencies) plus run, items (one multi-row insert), event and notification. With w_F written records:
  about 15 + 10L + Σ_F (10 + 3·m_F·c_F + w_F·(12 + 3·m_F)) statements, plus 2b's personal part. A month of the rehearsal
  book (about 190 family records, m = 2) is about 3,500 statements.
  (15.16: the rehearsal timings below are taken at the deploy rehearsal, not in parts e or f.)
- **Locks held.** The family rows are held for the whole restore, so the other member's family saves wait for it; that
  is the time to measure.
- **What to time in the rehearsal** (on the restored production dump, median of 3, as D-1041): the book snapshot's
  duration; the preview of a book snapshot one month back and twelve months back (statement count and wall time, with
  the plans of the new statements, no sequential scan on `record_version`); the restore of the one-month snapshot (wall
  time, statement count, time the family ledger row was held); its undo; the import round trip of 15.7 with the
  December file; the Entries timings of PERF-1 after the restore (unchanged plans); the integrity report after each step.

### 15.9 The test oracle (point 8)

- **D-1326 (manager) After a book restore of snapshot S:**
  1. the personal ledger equals `LedgerState.at(personal, N)` for every record except KEPT (2b's oracle,
     `RestoreStateRandomTests`);
  2. for each family ledger F: every record not KEPT_OTHER_MEMBER equals its state at M in its family fields (type,
     date, category, payer, payee, amount, currency, split method and basis, comment, deleted, external ref), with the
     shares recomputed for today's members; a record created after M by him is soft-deleted with no import keys; every
     KEPT_OTHER_MEMBER record is byte for byte as before the restore. (Amended by D-1436, 15.20: a record deleted at M
     and deleted after the restore, DELETED or UNCHANGED, keeps its current fields; only `deleted`, the deleter and
     the import reference are compared.)
  3. every member's derived entries (FAMILY_* entries, links, openings) equal what posting every live record of F now
     gives: the test re-posts F into a fresh copy and compares, or, equivalently, the existing `FamilyInvariants` and
     D-10 checks pass for every member who is caught up (acceptance on: after each one's Accept);
  4. `/api/reports/integrity` passes for the personal ledger and every F;
  5. undo (D-1322) with no change in between gives back the state before the restore in every ledger (records and
     derived entries), except that the versions and runs of both restores remain. (Amended by D-1405, 15.16: the
     payment account, the paying side and the import stamps may differ too, as D-1312, D-1366 and D-1323 say; the
     oracle lists them as allowed differences.) (Amended by D-1436, 15.20: a record deleted before the restore and
     after the undo keeps its current fields; only `deleted`, the deleter and the import reference are compared.)
  `LedgerState` gets a family variant (`at(ledgerId, revision, types)` with FAMILY_RECORD and FAMILY_CATEGORY, keeping
  the soft-deleted records with their `deleted` flag) for 2.
  (Item 3's two options are settled by D-1410, 15.16: the existing `FamilyInvariants` plus explicit "paid later"
  checks.) (Built by part f, 15.20, `BookRestoreStateRandomTests`.)

### 15.10 Implementation parts (point 9)

Each part is one /team task. Tiers as README "Backend tests": targeted runs by the developer; the manager runs quick,
and full where the part adds a migration or new random code (D-1204, D-1206).

- **D-1327 (manager) a. Migration and the book snapshot.** V24 (D-1300, D-1304); `SnapshotService.create` takes the
  book (D-1305 to D-1307), `get` answers the counts per ledger; `createBeforeRestore` takes the map (D-1318);
  `LedgerState` family variant; `UserDataService.deleteAll` lock order fixed (D-1334). The family route of
  `SnapshotController` stays 409 (D-1296 is for book snapshots, which are taken on the personal route). Tests: extend
  `SnapshotApiTests`; new `BookSnapshotApiTests` (rows written, cap, retry on a membership change, a snapshot held at its
  locks while a family record is saved, accepted and restored by the other member, each with no 40P01, as
  `RestoreApplyApiTests` does for 2c-1); `SnapshotStateRandomTests` extended with a family member; deploy check
  `HIST-4.sql` for V24. Tier: targeted, then full (migration). Reuses `SnapshotService`, `lockLedger`; `markLocked`
  unchanged.
- **D-1328 (manager) b. The planner.** `RestorePlanner.ofSnapshot` reads `snapshot_ledger` and calls a new
  `FamilyRestorePlanner` per F (D-1308 to D-1314, D-1325); the check code shared with `FamilyRecordService`
  (D-1317, a package-level validator moved out of it, no behaviour change). Tests: extend `RestorePreviewApiTests`; new
  `FamilyRestorePreviewApiTests` (each outcome, each blocker code and text, statement count independent of record count
  by a statement-counting datasource). Tier: targeted, then quick.
- **D-1329 (manager) c. The write.** `RestoreService` book path (D-1316 to D-1321): `lockLedger` replaces its `FOR
  UPDATE`; `FamilyRecordService.restoreRecord` and `removeForRestore`; `FamilyPostingService.post` reused unchanged;
  `Notifications.familyRestored`; `NotificationText` row. (Amended by D-1358: `post` must also post another member's gone payment to
  their "paid later" for a restore; as built by D-1360, 15.13.) Tests: new `FamilyRestoreApplyApiTests` with acceptance off and
  on (`AcceptingMode`), every member's books, notifications and runs; extend `RestoreApplyApiTests` (concurrency with the
  other member's save, accept and restore; step hook in the family writes); `FamilyAcceptApiTests` (accepting a
  restore). Tier: targeted, then quick.
- **D-1330 (manager; confirmed by the PM) d. Version restore and archived marks for FAMILY_RECORD (D-1294, D-1236 to D-1238).**
  `RestorePlanner.ofVersion` accepts FAMILY_RECORD: D-1291 applies to the versions after the chosen one; a record
  someone else changed is refused with `FAMILY_CHANGED_BY_OTHER` ("family record N was changed by <member> after this
  version; it can't be restored") rather than a plan with nothing to do; `GET /api/history/archived` lists ARCHIVED
  family records of the budgets he is ACTIVE in. Tests: new `FamilyVersionRestoreApiTests`; extend `HistoryReadApiTests`.
  Tier: targeted, then quick. Split in two: **d-1** the personal version restore, marks and archived list for ENTRY,
  ACCOUNT, CATEGORY and COUNTERPARTY (built, section 15.14); **d-2** the same for FAMILY_RECORD (built 2026-12-01,
  section 15.15).
- **D-1331 (manager) e. Import round trip.** D-1323, D-1324 and 15.7's sequence. Tests: new `FamilyRestoreImportApiTests`
  (the round trip with his file, expecting REPLANNED on the re-import of the edited file and RESTAMP on the first
  file; with a partner's place; with the other member's edit in between; an archived imported record that a restore
  brings back and its undo, both checking the five import columns set or NULL together, no 23514); extend
  `FamilyImportSyncApiTests` and `AcceptImportApiTests`. Tier: targeted, then quick. (Amended by D-1406: part e also
  has one round trip with a version restore of an imported record, personal and family; built 2026-12-01, section
  15.16, with the fix D-1412.)
- **D-1332 (manager) f. Random tests.** New `BookRestoreStateRandomTests` (two members, random personal and family
  changes by both, imports, snapshots, restores and undos, the oracle of D-1326 after each, acceptance off and on), and a
  restore step added to `FamilyRecordRandomTests`' operation mix. Tier: targeted at `-Dtests.random.scale=0.1`, then
  full (new random code). (Settled further by D-1408 to D-1411, 15.16: refusals as valid outcomes, version restores as
  random operations, the derived-entry checks, the size of the random imports.) (Built 2026-12-01, section 15.20.)
- **D-1333 (manager) Frontend and e2e are a separate part** after a to f (the preview's KEPT_OTHER_MEMBER list,
  skipped budgets, "paid later" count; FAMILY_RESTORED rows; one e2e spec for two accounts under `E2E_FAMILY=on`).
  (15.16: D-1322's preview wording "changed by <member> after your restore; left as it is" is not built: the preview
  answers only the member's name; the sentence belongs to this UI part.)
- **D-1334 (manager) `UserDataService.deleteAll` takes the family rows by ascending id before the personal row**, the
  2c-1 follow-up, in part a, because book snapshots make the reverse order meet more often.

### 15.11 Part a as built (2026-11-26)

Built as D-1327 says, with these choices of the manager and these interim facts:

- **V24** (`V24__book_snapshots.sql`) is exactly D-1300 and D-1304: `snapshot_ledger` with the two cascades, the
  revision CHECK, the index `snapshot_ledger_ledger_idx` on `(ledger_id)` and the trigger `snapshot_ledger_immutable`
  running V19's `history_immutable()`; `restore_run.parent_run_id`, `before_snapshot_id` nullable, and the CHECK
  `restore_run_before_or_parent`. **Rollback (D-1040):** the image before V24 never reads `snapshot_ledger` or
  `parent_run_id`, always writes `before_snapshot_id` and treats every snapshot as personal, so it runs unchanged on
  V24; no refusal is added to `deploy/rollback.sh`. One limit of the guard as specified: a personal ledger deleted
  without `app.writer = 'delete-all'` (no code path or runbook block does that; "Delete a user" sets the writer) would
  have its snapshots' `snapshot_ledger` rows refused, since their family ledger still exists. Stage checks:
  `deploy/checks/HIST-4.sql` (V22, V23 and V24, as the batch takes production from V21 to V24 in one deploy);
  `numbers.sql` gets `snapshot_ledgers`, `restore_runs` and `restore_items`.
- **Interim behaviour until parts b and c:** the planner and the restore ignore `snapshot_ledger`: a book snapshot
  restores and previews as a personal snapshot, exactly as 2b; the personal restore passes no budget to
  `createBeforeRestore`, so its BEFORE_RESTORE snapshot has no `snapshot_ledger` row. No family `restore_run` is
  written yet.
- **D-1340 (manager)** the test seam `SnapshotService.stepHook` (steps `families-locked`, `locked`), as D-1226.
- **D-1341 (manager)** the additive field `ledgers` in the snapshot's answers (id, name, revision; counts in the single
  read only, and only for budgets he is still ACTIVE in); present with the switch on, absent with it off; the event's
  `ledgers` only when the snapshot covers a budget.
- **D-1342 (manager)** `createBeforeRestore(scope, name, revision, Map<LedgerScope, Long>)` and
  `LedgerState.at(LedgerScope family, revision, types)` take the budget's scope, not a raw id (the architecture rule;
  the scope carries the member id).
- **D-1343 (manager)** the cap is checked on the first, unlocked read; `SNAPSHOT_RETRY` compares budget and membership
  ids, not roles.
- **D-1344 (manager)** the family state keeps a record whose latest version is a removal when its content says
  `deleted`; D-1307 compares all `family_record` rows with that count.
- **D-1345 (manager)** `deleteAll` takes the family rows `FOR UPDATE` (the strength `release_family_memberships` takes
  later), ascending, before the personal row (D-1334); 15.3's remark on 40P01 with delete-all no longer holds.
- **D-1346 (manager)** `deleteAll` reads his budgets again after taking their locks and locks any new one, until none
  is new, still before the personal row: a budget joined after the first read is otherwise locked by
  `release_family_memberships` after the personal row (the old order). A budget found on a later read may have a
  lower id than one already held; that one step out of ascending order can meet only a book snapshot of his own
  started in the same instant as his join, which then fails with 40P01 rather than delete-all deadlocking with a
  family writer. Locks can't be released inside the transaction, so a strict order isn't possible there.
  Accepted by the PM on 2026-11-26: the case is rare and safe, since one of the two transactions rolls back and
  nothing is half written.
- The error texts end with a full stop, as `ApiExceptionHandler` writes every `detail`.
- **Interim since part b, removed by part c (D-1353; removed 2026-11-27, 15.13):** `POST /api/snapshots/{id}/restore` plans the book; a plan
  with any family outcome RESTORED, RETURNED, DELETED or ARCHIVED (record or category, blocked or not) answers 409
  `BOOK_RESTORE_NOT_AVAILABLE` ("Restoring family records comes in a later version."); otherwise its blockers (the
  family ones included) answer 422, or it restores the personal ledger as in 2b, its BEFORE_RESTORE snapshot still
  without a `snapshot_ledger` row.

### 15.12 Part b as built (2026-11-26)

`RestorePlanner.ofSnapshot` reads the snapshot's `snapshot_ledger` rows (with the family switch on); a budget he is not
ACTIVE in now goes to `skippedBudgets` (`NOT_A_MEMBER`), every other one is planned: `RestorePlanner` reads its head, the
D-1307 check at the head, D-1308's grouped statement and the targets (one `DISTINCT ON` over the candidates), and
`ledger.family.FamilyRestorePlanner` reads the live records, the candidates' shares, the members, the categories, the
postings that use them, the candidates' payment links (with his own side's account and its default currency) and, with
acceptance on, his pending records, then runs the record rules in memory. The rules `updateRecord` and
`updateSettlement` run moved, unchanged, into `ledger.family.FamilyRecordRules` (D-1317), which both call; its
`restoreCheck` runs them on a target. Nothing is written. The preview of a book of 10 and of 1,000 family records runs
34 statements each with acceptance off (`FamilyRestorePreviewStatementsApiTests`) and 35 with it on, the pending
records' read (`FamilyRestorePreviewStatementsAcceptingApiTests`).

Decisions (D-1350 to D-1356 given by the task; D-1357 on the manager's, as built):

- D-1350 (Sergey) A restored record's shares come from its own split method and basis at the snapshot, by `ShareSplit`
  for today's members (remainder by today's join order); the budget's split rule is never applied again. EQUAL among the
  target's share members, PERCENT by its basis points, ONE_MEMBER its member, AMOUNT its amounts. `recalculated` is true
  only when the computed shares differ from the target's. With the payer among the target's equal or tied members the
  payer takes the odd cent, so only a record whose payer has no top share can move it: a member who left and returned
  (a new join date) changes the join order and then the cent (tested). A target member with a share of 0 who is no
  longer ACTIVE leaves the basis (D-1357 item 1), which under EQUAL also changes who shares and can move the cent: a
  further case of `recalculated`.
- D-1351 Switch off: no family field, `atRevisions` the personal ledger only, the restore as 2b. Switch on: `families` and
  `skippedBudgets` omitted for a snapshot with no `snapshot_ledger` row.
- D-1352 The JSON as in 15.4's preview: `atRevisions`, `families` [{`ledgerId`, `name`, `counts`, `items`,
  `paymentLater`, `paymentLaterNote`, `recalculated`, `keptOtherMember`, `blockers`}], `skippedBudgets`; the top-level
  counts, items and blockers stay personal, `restorable` covers every part, the 422 lists every part's blockers.
- D-1353 The interim restore order (15.11). Removed by part c (15.13): the 409 `BOOK_RESTORE_NOT_AVAILABLE` is gone.
- D-1354 **Differs from 15.4's SQL:** `bool_and(actor_member IS NOT DISTINCT FROM :me)`, since `bool_and(actor_member
  = :me)` skips NULLs and would count a record with his version and a BASELINE or RECONCILE one as his. `member` of a
  kept record: the display name of the latest other actor after M (no row or FORMER: "Former member"), null when the
  only other versions have no actor. `label`: "expense of 2026-09-10, 30.00 EUR" from the live row; a category's name.
- D-1355 A family category RESTORED or RETURNED whose code another category after the plan holds is `KEY_COLLISION`;
  a removal is KEPT while a `family_record` row after the plan (soft-deleted too: `family_record`'s foreign key
  `(ledger_id, category_id)`) or any posting (`posting.category_id`, ON DELETE RESTRICT) uses it.
- D-1356 Blockers as 15.4's table; a record frozen now gets FAMILY_RECORD_FROZEN only; one per record, code and member;
  HISTORY_INCONSISTENT gives zero counts and keeps the budget in `atRevisions`; FAMILY_PENDING_CHANGES whenever he has
  pending changes there (amended by D-1359: only where the restore touches the budget).
- D-1357 (manager) The choices of part b:
  1. `recalculated` compares the shares member by member, shares of 0 aside; a member of the target with a share of 0
     who is no longer ACTIVE takes no part (`family_share_check_member` would refuse their row).
  2. Replaced by D-1358.
  3. FAMILY_PENDING_CHANGES reads "Accept the 1 pending change in 'Home' first" for one, as `PendingChangesException`.
  4. Placement: `FamilyRecordRules` (package-private) and `FamilyRestorePlanner` in `ledger.family`; `RestorePlanner`
     depends on `FamilyRestorePlanner` (as `SnapshotService` on `FamilySwitch`); nothing added to `PERSON_LEVEL`.
  5. A category's posting uses count every posting, the derived FAMILY_* ones too: with acceptance on, another
     member's entries are posted again only at his Accept and may still name the old category.
  6. As an edit, the record's guests come from the live record; a target share before a member's join date is
     FAMILY_JOINED_AFTER under EQUAL too (`resplit` would drop them silently), and a target share member who left is
     FAMILY_MEMBER_NOT_ACTIVE.
  7. Replaced by D-1358.
  8. FAMILY_SIDE_PLACED covers a side on its member's own account (not system-owned) that is another member's, or his
     own non-recording side of a settlement, when the plan removes the record or changes its type, date, amount,
     currency, payer or payee; a category, comment or split change leaves it.
- D-1358 (manager, review of part b) The preview follows D-1312 for every member: a record's paying member (an
  expense's or income's payer, a settlement's recorder who is a side) with an account, ACTIVE and posted on its date,
  whose payment has no live link now (or a RETURNED record) goes to "paid later", whoever that member is; no blocker.
  `paymentLater` counts one per such record, and the plan's change says `later`. **Part c must amend "post reused
  unchanged" (D-1329):** today `FamilyPostingService.post` honours `Later` for the acting member only and throws
  "payment … is missing" for another member's payment without a link, so part c lets a restore post another member's
  gone payment to their "paid later", as `join` does. Create and update keep their behaviour. (Done by D-1360, 15.13,
  which also covers the other member's Accept.)

### 15.13 Part c as built (2026-11-27)

`POST /api/snapshots/{id}/restore` performs the whole plan the preview shows, the personal ledger and every family
budget of the snapshot he is ACTIVE in (switch on), in one READ COMMITTED transaction, in D-1316's order:
`lockLedger` of each budget by ascending id; per budget its candidate records (a version after M) `FOR UPDATE` by
ascending id, one statement; the personal ledgers of all members of all those budgets and his own in one ascending pass
(`FamilyPostingService.lockBook`, `CrossLedgerWriter.lockBook`; a personal-only restore locks just his own, with
`lockLedger`, which replaces 2b's `FOR UPDATE`); the stale check; `RestorePlanner.ofSnapshot` again under the locks
(blockers: 422, nothing written); the BEFORE_RESTORE snapshot with one `snapshot_ledger` row per budget of the restore at
the revisions read under the locks; per budget `FamilyRestoreWriter.write` (records through
`FamilyRecordService.removeForRestore` and `restoreRecord`, categories as the personal reference records), then the
personal writes as 2b; the runs, items, events and notifications. The interim 409 `BOOK_RESTORE_NOT_AVAILABLE` is gone
(D-1353). The write applies the plan as it is and decides nothing again. Order inside a budget: the removed records
(ARCHIVED frees its import keys); the removed categories' content read, then their codes and the restored ones' freed
(`~restore~<id>`), the restored and returned categories written; the restored and returned records' import keys freed,
then each record written (shares, row and the five import columns in one statement, RESTORE version with
`restored_from`, `last_revision`, posting); the removed categories deleted last.

Answer: today's fields (counts = personal) plus `families` [{`ledgerId`, `runId`, `revision`, `counts`}], left out when
no budget was written (always with the switch off). Runs: the personal `restore_run` as 2b, its `counts` holding the
personal outcomes and `family` {ledger id: that budget's counts}; one family run per budget written (kind BOOK,
`snapshot_id` and `before_snapshot_id` NULL, `parent_run_id` the personal run, `actor_member` his member id,
`target_revision` M, `counts` the budget's) with an item per written record and category. Events: the personal RESTORE
event as 2b, plus one per budget written with `ledger_id` = it. Notifications: FAMILY_RESTORED to every other ACTIVE
member with an account of each budget written, range R..R. A budget with nothing to write takes no revision, run, event
or notification. Acceptance off: posted to every member at once; on: only the restorer is posted and his counter moves,
the others accept.

Decisions:

- **D-1359 (chat Claude; confirmed by Sergey)** With acceptance on, FAMILY_PENDING_CHANGES blocks only for a
  budget the plan writes to (any RESTORED, RETURNED, DELETED or ARCHIVED record or category) or whose family category a
  RESTORED or RETURNED personal entry uses. A snapshot whose effect is personal-only is not blocked by pending changes
  elsewhere. The planner still reads the pending records once per budget (D-1325's fixed count);
  `RestorePlanner.ofSnapshot` adds the blocker after the personal plan (`FamilyRestorePlanner.Plan.withPending`).
  Amends D-1314, D-1321 and D-1356.
- **D-1360 (manager)** Amends D-1329 ("post reused unchanged") and carries out D-1358. `FamilyPostingService.Payment`
  gets the variant `Restored(later)`, which only the restore passes: the restorer's own payment goes to "paid later"
  when the plan says `later`, else stays as `Unchanged` keeps it; another member's payment with no entry goes to their
  "paid later" instead of the "payment … is missing" refusal. The same holds at every later posting of a record a
  restore wrote (the record has a version of cause RESTORE in its family ledger, read only when a payment has no
  entry): the other member's Accept (with acceptance on the restore posts only the restorer), and any edit once
  acceptance is switched off, by the payer (with `Unchanged`) or by anyone else. A member who names a payment
  (`OwnAccount`, `Later`) is posted as named. Every record no restore wrote keeps today's refusal; create, update,
  delete, settle and import never pass `Restored`. No other posting path gets stuck on a restored record: a delete
  posts no side, a settlement's side without an entry always went to the placeholder, openings have no payment,
  join and rejoin name `Later`, and `wouldChange` needs a side on a member's own account, which a restore never
  writes for another member (D-1365). No API test reaches the old refusal for a record no restore wrote, since the
  record service always names a payment for a payer with an account.
- **D-1361 (manager)** `FamilyRestorePlanner.Change` carries the rules' result (`FamilyRecordRules.Checked`: today's
  shares and the paying side) for a RESTORED or RETURNED record; `restoreRecord` writes them as they are. Amends D-1317.
- **D-1362 (manager)** The request is `{"atRevisions": {"<ledgerId>": n, …}}` as the preview answers it. `atRevision`
  alone is accepted only when the restore covers the personal ledger alone (a personal-only snapshot, the switch off, or
  he left every budget of it). Covering budgets, the key set must equal the ledgers of the restore (personal and
  budgets) and every revision match, else 409 `RESTORE_STALE` with D-1227's text; a missing `atRevisions` there is
  stale too. Neither field: 400 (`AT_REVISION_MISSING`). Both: `atRevisions` decides. The family restore route stays 409.
  `atRevision` alone while a budget is in the restore is 409 `RESTORE_STALE` with "Preview the restore again and send
  its atRevisions".
- **D-1363 (manager)** The write's statement count is tested as the preview's (`FamilyRestoreApplyStatementsApiTests`,
  acceptance off and on): the same fixed set of written records in a budget of 10 and of 1,000 records runs the same
  number of statements. The write is per written record (D-1325); nothing grows with the budget's total. As built, six
  written records (three RESTORED, one RETURNED to "paid later", two ARCHIVED) with two KEPT_OTHER_MEMBER ones in a budget
  of two members with an account and a seat: 383 statements for 10 and for 1,000 records with acceptance off, 303 with it
  on (only the restorer is posted).
- **D-1364 (manager)** FAMILY_RESTORED's `changes_count` is the number of records and categories written in that
  budget; text "{name} restored their records in the family budget". V25 widens V20's CHECK on `notification.kind` to
  allow it (it didn't: 15.1's "already accepts" was about `Notifications.accepted` only).
- **D-1365 (manager)** "Paid later" (D-1312, D-1358) is decided by the payment's entry, not by the outcome alone: a
  paying member who is posted on the target's date and has no live link goes to "paid later"; one who still has a link
  keeps it, RETURNED included. The difference is reachable with acceptance on only: a RETURNED record whose deletion the
  other member hasn't accepted yet still has their link; the restore posts only the restorer, and their Accept finds the
  payment where it is, so the old rule ("RETURNED is always later") made the preview count a "paid later" the books
  never showed. Permissions keep the dangerous variant out of reach: a record paid by a member with an account is
  deleted, and its amount changed, only by that member, and a settlement whose other side is placed can't be deleted or
  have its amount changed (`requireNotPlaced`), so no restore makes another member's Accept meet a moved side on their
  own account (`wouldChange`).
- **D-1366 (manager)** `FamilyRecordRules.restoreCheck` keeps another member's paying side (`original_amount`,
  `original_currency`, rate) as it is when the restore moves neither the record's amount, currency, type, payer nor
  payee and the payment isn't "paid later", as `updateRecord`'s `changedSide` does for an edit by someone other than the
  payer. Before, a category- or comment-only restore of a record paid by another member on an account in another
  currency wrote the record's amount in the record's currency there. His own side keeps part b's rule (kept on its
  account, moved with the amount); "paid later" and a moved amount give the record's amount in its currency. So a
  restored record may differ from its target version in the paying side (`original_amount`, `original_currency` and
  rate are the live ones when nothing moves the sides; the version's content holds none of them, D-87), and an undo
  likewise gives back the live paying side, not the one before the restore.
- **D-1367 (manager)** The budget's RESTORE event has `ledger_id` = the budget, no subject, and details `runId` and
  `counts` (the budget's), without the snapshot's name, which is his own. Today's Activity page builds "Restored a
  snapshot: n records changed" from it; the wording "<name> restored their records: n records changed" is for the UI
  part (D-1333). The personal event's `counts` stay the personal outcomes, so its sentence is unchanged.
- **D-1368 (manager)** V25 (`V25__family_restored_notification.sql`) replaces `notification_kind_check`. Rollback: the
  image before V25 never writes the kind, but its `NotificationText` refuses a kind it doesn't know, so a recipient's
  notification list would answer 500 there while a FAMILY_RESTORED row exists; D-1370 refuses that rollback.
- **D-1370 (manager)** `deploy/rollback.sh` refuses to go back below V25 from a database at V25 or later while
  `app.notification` holds any row of kind FAMILY_RESTORED, in the style of the V11, V13 and V14 conditions, counted as
  the read-only role `finance_checks` (a member of `pg_read_all_data`, which reads `app.notification`; `numbers.sql`
  already counts that table as it). Going back then needs a restore from a dump taken before the first such row. Tested
  by `deploy/tests/run.sh rollback_below_v25` (refused with rows, through without, no count from a database below V25)
  and three mutations in `deploy/tests/mutate.sh`; the runbook's "Roll back with rollback.sh" and "Roll an update back"
  name it. `deploy/checks/HIST-4.*` pin Flyway 24 for HIST-4 part a's deploy and stay as they are; the batch that
  deploys part c brings its own check files (V25 adds no table, so `numbers.sql` is unchanged).
- **D-1369 (manager)** If the budgets of the restore differ between the first, unlocked read and the plan under the
  locks (he left or joined, or a budget was deleted meanwhile): 409 `RESTORE_STALE`, nothing written. A restore writes
  no `family_record_change` row: the family journal reads the versions (the RESTORE version is its row).
- **Finding (the posting's accounts).** Posting a restored record uses, in a member's personal ledger, only their debt
  account and "Payments without a specified account" (derived, never personal records: `DERIVED_RECORD` keeps them out
  of the personal plan, and the posting creates them when missing), their UNALLOCATED, OPENING_BALANCE and FX_EXCHANGE
  (system accounts of the starter ledger, which no API renames, archives or deletes, versioned before any snapshot, so
  the personal plan never removes them), and the accounts their live payment entries already use (which those FAMILY_*
  entries keep KEPT in the personal plan). A RETURNED record's payment goes to "paid later", never to an account the
  personal plan removes. So the personal plan, made before the family writes, can't remove an account they start to
  use; no planner change was needed.

### 15.14 Part d-1 as built (2026-11-29)

`POST /api/history/{recordType}/{recordId}/versions/{seq}/restore` with `{"atRevision": n}` restores one personal
record (ENTRY, ACCOUNT, CATEGORY, COUNTERPARTY) to one of its versions (`RestoreService.restoreVersion`), in one READ
COMMITTED transaction with the snapshot restore's shape: the version is looked up in the caller's personal ledger (404),
`atRevision` is required (400), `HistoryService.lockLedger` of the personal ledger before anything else (D-1234), the
stale check, `RestorePlanner.ofVersion` again under the lock (blockers: 422 in the snapshot restore's problem envelope,
`SnapshotController.blockedProblem`, nothing written), the BEFORE_RESTORE snapshot, one revision, the writes of the
snapshot restore's own `apply` (no second write path: the same sync stamps, `imported_entry_deleted` handling and step
hook), one `restore_run`, its `restore_item` rows and one RESTORE event. It works for a live record (RESTORED), a deleted
or restore-archived one (RETURNED) and a target that removes the record (DELETED, or UNCHANGED when already gone). No
migration: `restore_run.snapshot_id` is nullable since V23.

`RecordHistory.personal` adds `restoreArchived` to every version (D-1236, computed in the page's one statement over all
the record's versions, so the same on every page) and to the page (the record's latest version is ARCHIVE and its live
row is gone). `GET /api/history/archived` (`RecordHistory.archived`) lists those records in two statements whatever the
ledger's size. `RecordLabel` makes the label of both the list and the event. The Activity page reads "Restored a version
of <label>" (`frontend/src/activity.ts`).

Decisions:

- **D-1371 (manager)** The write route takes atRevision only; missing -> 400 AT_REVISION_MISSING. The 404 (no such
  version in the caller's personal ledger, so also another user's record) is checked before the stale check.
  FAMILY_RECORD answers an interim 409 VERSION_RESTORE_NOT_AVAILABLE (removed by part d-2); FAMILY_CATEGORY keeps 409
  FAMILY_SNAPSHOTS_UNSUPPORTED as the preview does; an unknown type 400 RECORD_TYPE_UNKNOWN. The restore-preview route is
  unchanged.
- **D-1372 (manager)** As D-1228, a version restore runs in full even when the outcome is UNCHANGED or KEPT (snapshot,
  revision, run, event; no item). Its BEFORE_RESTORE snapshot is personal-only (no snapshot_ledger rows), so undoing it
  touches no family budget.
- **D-1373 (manager)** restore_run: kind VERSION, snapshot_id NULL, target_revision = the chosen version's revision,
  before_snapshot_id set, parent_run_id NULL, counts = the plan's. No migration.
- **D-1374 (manager)** One label function for the archived list and the activity event, with no memo or comment text:
  an entry "entry of 2026-09-10, 30.00 EUR" (sum of the positive posting amounts per currency, currencies in code order
  joined with " + ", at least 2 decimals, never rounding stored digits away); "account <name>", "category <name>",
  "counterparty <name>".
- **D-1375 (manager)** The version restore's RESTORE activity event: no ledger id (as the snapshot restore's personal
  event), subject = record type and id, details {kind: "VERSION", runId, beforeSnapshotId, recordType, recordId, seq,
  label, counts}. The label comes from the content the restore wrote, or from the removed content. The frontend shows
  "Restored a version of <label>" when details.kind is "VERSION" ("Restored a version of a record" without a label); the
  snapshot restore's sentence is unchanged.
- **D-1376 (manager)** Restoring to a DELETE or ARCHIVE version removes the record (outcome DELETED, as the preview
  already plans it) or is UNCHANGED if it is already gone; a restore-archived record is brought back by restoring one of
  its earlier live versions.
- **D-1377 (manager)** "The record view says so" = the history page (HistoryPage) gets restoreArchived: true when the
  record's latest version is ARCHIVE and its live row is gone. In d-1 both fields are for the personal record types
  only: a family record's history JSON is unchanged (fields omitted) until d-2. (Lifted by part d-2, 15.15: a family
  record's page and versions carry them too.)
- **D-1378 (manager)** The archived list answers {content, page, size, total, totalPages}; items {type, id, seq,
  revision, at, label}; order: time descending, then version id descending; type filter one of ENTRY, ACCOUNT,
  CATEGORY, COUNTERPARTY, anything else 400 (RECORD_TYPE_UNKNOWN, or RECORD_TYPE_UNSUPPORTED for FAMILY_*); page >= 0,
  size 1..200, default 50.
- **D-1379 (manager)** Check whether a single-record restore of a reference record could leave postings that a normal
  save would refuse (domain rules 5 and 8); if so, the preview and the write refuse it with an INVALID_TARGET blocker
  naming the record. Finding: no endpoint changes an account's type or `requires_counterparty` (`AccountService`: fixed
  once created) or a category's type (`CategoryService`, decided 2026-09-25), so a record's versions differ there only
  where another writer versioned such a change (a drift's RECONCILE, a script). Then V2's `account_check_postings`
  trigger refuses the account's UPDATE (a 500) and nothing refuses the category's (an EXPENSE entry would be left with
  an INCOME category, which `LedgerValidator` refuses on a save). Carried out by D-1380.
- **D-1380 (manager)** `RestorePlanner.compute` adds an INVALID_TARGET blocker (recordType and recordId the reference
  record) for a RESTORED account whose type or `requires_counterparty` changes while a posting after the plan (a
  record's, or a derived family entry's, read in `derivedRefs`' existing statement) would break it (a category on a
  non-EQUITY account, no counterparty on an account that requires one), and for a RESTORED category whose type changes
  while an entry after the plan whose kind fixes a category type uses it. Checked in memory, so the statement count is
  unchanged; it applies to a snapshot's restore too, which had the same gap. A RETURNED record can't meet it: while it
  was gone no posting could name it.
- **D-1381 (manager)** The BEFORE_RESTORE snapshot of a version restore is named with the type in lower case, "Before
  restoring entry 12 version 3" (no quotes, unlike D-1229). The cut to 80 is kept but unreachable: the longest name
  ("counterparty", a 19-digit id, a 10-digit seq) has 68 characters.
- **D-1382 (manager)** An ARCHIVE version stays marked after its record comes back (D-1236 names every ARCHIVE
  version). A snapshot restore whose target is a DELETE writes op DELETE without `restored_from`, so it marks no version.
- **D-1383 (manager)** A request without a body is the same 400 AT_REVISION_MISSING as `{}`. FAMILY_RECORD and
  FAMILY_CATEGORY get their 409 whatever the family switch, as the preview route does. (Amended by D-1385, 15.15:
  FAMILY_RECORD is restored since part d-2 and answers 404 with the switch off; FAMILY_CATEGORY keeps its 409.)

Finding (fixed in review): `journal_entry.kind` is nullable (V2), and the history trigger versions an entry with no
kind, but `RecordContents.loadAll` and `HistoryJobs.liveIds` skipped it (`kind NOT LIKE 'FAMILY\_%'` is NULL for a NULL
kind), and the planner's `EntryKind.valueOf` threw on it. They now read `kind IS NULL OR kind NOT LIKE 'FAMILY\_%'`, and the
planner treats a NULL kind as the validator does (no category type required).

Finding (not changed in d-1; changed by part d-2, D-1384 and D-1391, 15.15): a version restore, like a snapshot
restore, may set an account archived while it still holds money. D-366 refuses that on an archive through the API, but
an archived account may hold money later anyway (its entries stay editable), so this breaks no rule the data relies
on. Since part d-2 every restore, version or snapshot, personal or family, is refused with an INVALID_TARGET blocker
when it would leave an account archived and holding money that wasn't both before it.

### 15.15 Part d-2 as built (2026-12-01)

`POST /api/history/FAMILY_RECORD/{id}/versions/{seq}/restore-preview` and `.../restore` restore one family record to one
of its versions, through the book restore's family code: `RestorePlanner.ofFamilyVersion` plans the personal ledger
(no record of it changes; its own checks, the history consistency and the snapshot cap, apply) and the record's budget
with `FamilyRestorePlanner.plan`, the chosen version as the one candidate's target; `RestoreService.restoreFamilyVersion`
writes it in one READ COMMITTED transaction in D-1316's order (`lockLedger` of the budget, the record `FOR UPDATE`, the
personal ledgers of all its members and his own in one ascending pass, `FamilyPostingService.lockBook`), with the stale
check over both ledgers, the plan again under the locks, the BEFORE_RESTORE snapshot of both, the family write through
`FamilyRestoreWriter.write` (so `FamilyRecordService.restoreRecord` and `removeForRestore`, `Payment.Restored`: no
second write path), the personal revision, the runs, items, events and notification. The answer is the snapshot
restore's: `{runId, revision, beforeSnapshotId, counts, families}`. The interim 409 `VERSION_RESTORE_NOT_AVAILABLE` is
gone. `GET /api/history/archived` lists the family records too, and a family record's history carries the
`restoreArchived` marks. No migration. As built, a version restore of one record paid from his account with its
amount moved back runs 32 statements for the preview and 156 for the write in a budget of 10 and of 1,000
records with acceptance off, 33 and 131 with it on (D-1402 added one each to the preview and two to the write; before it 31 and 154, 32 and 129) (`FamilyVersionRestoreStatements*ApiTests`); the archived list runs 4
statements for 10 and for 1,000 archived records, personal and family (`ArchivedListStatementsApiTests`).

Decisions given by the task:

- **D-1384 (chat Claude; confirmed by Sergey)** A restore, version or snapshot, personal or family, is refused when it would
  leave an account archived while it holds money, as an edit is (D-366). Blocker in preview and write, same style as
  D-1380.
- **D-1385 (manager)** Both routes for FAMILY_RECORD: the budget is found among the caller's ACTIVE budgets (as the
  history route); otherwise 404, also with the family switch off. FAMILY_CATEGORY unchanged (409
  `FAMILY_SNAPSHOTS_UNSUPPORTED` on both routes: the ADR defines no category version restore).
- **D-1386 (manager)** "Versions after the chosen one" are those of the record with a higher seq than the chosen
  version (not a higher revision, since a BASELINE takes revision - 1). All must have `actor_member` = me (a null actor
  counts as another's, D-1354); otherwise the blocker `FAMILY_CHANGED_BY_OTHER` with D-1330's text, naming the latest
  other actor as D-1354 does, and "someone else" when the others have no actor. The chosen version itself may be
  anyone's. The target is the chosen version.
- **D-1387 (manager)** The restore covers the personal ledger and that budget: `atRevisions` has both; BEFORE_RESTORE
  is "Before restoring family record N version S" with that budget's `snapshot_ledger` row (so its undo is restoring
  it); the personal ledger always takes its revision and a personal `restore_run` kind VERSION (parent); a family
  `restore_run` kind VERSION (`snapshot_id` and `before_snapshot_id` null, `parent_run_id`) with the item only when the
  budget is written; unchanged otherwise (no revision, run, event, notification for the budget).
- **D-1388 (manager)** Restoring to a version that removes the record follows D-1309 as the family planner builds it
  (an ARCHIVE target gives ARCHIVED and frees the import keys, a DELETE target gives DELETED; already gone: UNCHANGED).
- **D-1389 (manager)** Events: one personal RESTORE event as D-1375 (recordType FAMILY_RECORD, label); the budget's
  RESTORE event keeps D-1367's runId and counts and adds kind "VERSION", recordType, recordId, seq, label (label from
  `RecordLabel` in D-1354's form "expense of 2026-09-10, 30.00 EUR"; no comment text).
- **D-1390 (manager)** The archived list: a family record counts when its latest version is ARCHIVE and its row is
  soft-deleted; items carry type FAMILY_RECORD and an extra `ledgerId` (personal items unchanged); one order over all
  (time desc, then version id desc); `type=FAMILY_RECORD` filters; FAMILY_CATEGORY 400 `RECORD_TYPE_UNSUPPORTED`; with
  the family switch off no family items and `type=FAMILY_RECORD` answers 400 `RECORD_TYPE_UNSUPPORTED`.
  `restoreArchived` on a family history page: latest op ARCHIVE and the row soft-deleted.
- **D-1391 (manager; confirmed by Sergey)** D-1384 applies when the state after the plan has an account archived AND holding money AND the
  state before the restore did not have both for that account: a restore that archives an account holding money, one
  that returns it, and one that changes entries or family payments so that an account archived at zero gets a balance
  are refused; an account already archived with money before the restore (legacy) does not block. The balance after
  the plan includes the personal plan's entry changes and what the family part's posting changes do on the restorer's
  own accounts, in snapshot restores too, with a fixed number of statements.

Decisions of the build (manager, numbered on):

- **D-1392 (manager)** The preview of a family record's version: `kind` VERSION, `atRevision` the personal ledger's,
  `targetRevision` the chosen version's revision (in its budget), the personal `counts` and `items` all empty (no
  personal record changes), `atRevisions` both ledgers, `families` the one budget (its counts, items, `paymentLater`,
  `recalculated`, blockers), no `skippedBudgets`. With D-1307 failing for the budget the plan holds no candidate and the
  budget's blocker is HISTORY_INCONSISTENT.
- **D-1393 (manager)** `FAMILY_CHANGED_BY_OTHER` is a blocker of the budget (`families[0].blockers`, recordType
  FAMILY_RECORD, the record's id), first in its list; the outcome is still planned and shown, as for any blocked plan.
  The candidate is planned as his own (`mine` true): D-1386 decides "someone else's" on its own statement.
- **D-1394 (manager)** `FamilyRestorePlanner.plan` takes an optional record id (`only`): the candidates' shares and
  payment links are that record's, read by id in the same two statements, so a version restore of a record with no
  version after the chosen one (UNCHANGED, or a removal) still compares the live record with its shares. M is the chosen
  version's revision; it is the family run's `target_revision`.
- **D-1395 (manager; corrected after review round 1)** The family part's effect on his own accounts (D-1391) mirrors
  `FamilyPostingService.post` with `Payment.Restored`, read in the planner's existing links statement (the line on his
  own account, not system-owned and not a family or system account, of each of his non-system-owned PAYMENT and
  SETTLEMENT links). Per written record, the line he holds now leaves the account; what the posting writes instead
  comes back, decided from the target, not the live record:
  - removed (DELETED, ARCHIVED) or going to "paid later" (`Restored(later)` posts his side on his placeholder): nothing
    comes back;
  - the target gives him no side (an expense's or income's payer is another member; a settlement's payer and payee
    are others), or a side of another link type (an expense turned settlement or back: a new link, posted on his
    placeholder), or he isn't posted on the target's date: nothing comes back (`post` deletes the link);
  - the record's paying side (he is the payer of an expense or income, or the settlement's recorder and one of its
    sides): posted on the same account with the plan's paying side (`Checked.side()`: D-1366 keeps it as it is, a
    moved amount moves it, in its own currency), as `side()` does with `placed`;
  - his other side of a settlement: posted on the same account with the amount and currency its line holds now, as
    `side()` keeps `current` (a change of amount there is refused earlier by FAMILY_SIDE_PLACED or `wouldChange`);
  - the direction is the target side's (out for an expense's payer and a settlement's payer, in for an income's
    receiver and a settlement's payee: a swap of a settlement's sides turns −20 into +20), the sign the target's
    (negative for a refund), as `lines()` writes `paid`.
  Tested against the write: each case is blocked with the account archived and, unarchived, the same restore leaves
  exactly the amount the blocker named (`RestoreHoldsMoneyApiTests`: payer moved away, a USD account, a comment-only
  restore in USD with no block, a refund, a settlement's sides swapped, a settlement side moved to another member).
- **D-1396 (manager)** The D-1384 check (`RestorePlanner.holdsMoney`) runs after the KEPT and D-1380 checks: for each
  account archived after the plan, one statement reads the balances per currency of those accounts (only when there is
  one; no statement otherwise, so the counts of existing statement tests are unchanged), then in memory: minus the live
  postings of each changed entry, plus its postings after the plan, plus D-1395's deltas; "holds money" is
  `Money.roundsToZero` (moved from `AccountService`, which now calls it). Message: "account N (<name>) would be archived
  while it holds 10.00 EUR; an account is archived only once it holds nothing", amounts as the screens show the balance
  (rule 4's sign) and `Money.normalize`, currencies in code order joined with ", ". recordType ACCOUNT, reason
  INVALID_TARGET.
- **D-1397 (manager)** The personal run's `counts` are the personal outcomes plus `family` {ledger id: the budget's
  counts} when the budget is written, as a book restore's. The request body is `{"atRevisions": {...}}` (and
  `atRevision`, accepted as D-1362 says); for a personal record the version route still reads `atRevision` only (D-1371).
- **D-1398 (manager)** The archived list's family part is read in the same two statements as the personal part
  (`ledger_id IN` the caller's ACTIVE budgets, read once by `LedgerAccess.families`), so the count is 4 whatever the
  number of records or budgets. A family record with an ARCHIVE latest version and no live row counts (soft-deleted, the
  only way a family row goes). The `RECORD_TYPE_UNSUPPORTED` text names family records only with the switch on.
- **D-1399 (manager)** A member who left the budget is no longer ACTIVE: both routes, the history and his archived
  list's family part answer as for a stranger (404, nothing listed). His BEFORE_RESTORE snapshots keep their
  `snapshot_ledger` rows (D-1303 skips that budget at their restore).
- **D-1400 (manager)** `RestoreService.restoreVersion` and `restoreFamilyVersion` throw an `IllegalStateException`
  with a message when the plan holds no change for the record (4c), never assuming it.
- **D-1402 (manager, review round 1)** The budget is found before the transaction (`HistoryController.budgetOf`);
  leaving a budget need not move its revision, so the write re-reads his membership under the locks and answers 409
  `RESTORE_STALE` if he is no longer ACTIVE there (as D-1369 for a book restore); the preview's plan re-reads it in its
  own snapshot and answers 404, as for a stranger. One statement more in each.
- **D-1403 (manager, review round 1)** Fixed a 500 of part b: the planner's paying member of a settlement whose
  recorder is neither side (only a version can hold such a target) unboxed a null; it is now no paying member, as meant.
- **D-1404 (manager, review round 1)** A version blocked by `FAMILY_CHANGED_BY_OTHER` is planned without the family
  part's effect on his accounts (its writes never happen), so D-1384 can't add a blocker about them.
- **D-1401 (manager)** `EntryMatchService` reads an entry with no kind (NULL) as a personal entry: `(e.kind IS NULL OR
  e.kind NOT LIKE 'FAMILY\_%')` and `e.kind IS DISTINCT FROM 'SHARED_EXPENSE'` (switch on); no other clause of that
  query compared the kind.

Notes:

- D-1384 changed one existing expectation: `RestorePreviewApiTests.aReturnedEntryWhoseAccountWasArchivedIsBlocked`
  returns an entry onto an account archived at 0, which would then hold -5.00, so its preview has INVALID_TARGET (the
  account) before REFERENCE_MISSING. `RestoreStateRandomTests` and `SnapshotStateRandomTests` at scale 0.1 needed no
  change.
- Other changed tests: `RestoreVersionApiTests` and `RestorePreviewApiTests` expected 409 for FAMILY_RECORD (now 404 for
  a record outside his budgets, D-1385); `RestoreVersionApiTests` expected 400 for `type=FAMILY_RECORD` in the archived
  list (now listed, D-1390; FAMILY_CATEGORY is the 400); `HistoryReadApiTests` expected no `restoreArchived` on a family
  history (D-1377 lifted).
- The production pre-check of entries with no kind, and what the baseline job does with them, is in
  `deploy/RUNBOOK.md`, "Read-only pre-checks for the next deploy (HIST-4 part d-2)".

### 15.16 Part e as built (2026-12-01)

The import round trip after a restore (D-1323, D-1324, 15.7) is tested through `POST /api/import` with D3c's generated
files (`src/test/resources/import/d3c/`), never by seeding the import columns: `FamilyRestoreImportApiTests` and
`FamilyRestoreImportAcceptingApiTests` (acceptance on). The owner imports his file (row 3, his family expense, is r); a
book snapshot S; an import of the file with row 3 moved by a day (EDITED); the restore of S (r RESTORED, the edited
file's hash kept, `imported_version` = `version`, both members' derived entries as before the edit); the re-import of the
edited file (REPLANNED, dry run and commit, the file's version written); a second restore and the re-import of the first
file (RESTAMP: only the stamp's hash, importer and time change). Also: a row first imported after S (ARCHIVED, all five
columns NULL, NEW at the re-import, and the archived record's version restore refused with `KEY_COLLISION`, preview and
write alike, no revision taken); the same round trip for the rows of a place without an account that the owner imports
(his actor, D-1308); the partner's edit between S and the restore (KEPT_OTHER_MEMBER, r byte for byte, every import
outcome as a dry run before the restore gave); an archived imported record brought back by the undo (RESTORED_IMPORT_HASH,
`imported_by` the restorer, `imported_version` = `version`), its re-import (RESTAMP), the undo of the bring-back
(ARCHIVED again, NULL) and the re-import (NEW), the five columns set or NULL together at every step; version restores of an
imported personal entry and of an imported family record (REPLANNED, then RESTAMP), a version restore that returns an
archived imported record (the marker, then RESTAMP) and one to its ARCHIVE version (keys freed, then NEW). With acceptance
on the re-import is made once before the partner's Accept of the restore and once after it (D-1407).
`FamilyImportSyncApiTests` adds the marker as `FamilyImportSync.known` and `ImportSync.recognise` see it, and the stamp's
version; `AcceptImportApiTests` adds a restorer refused with `FAMILY_PENDING_CHANGES` ("Accept the 1 pending change in
'Home' first"), preview and write, nothing written, then the restore, the re-import and the partner's Accept. No
migration.

Finding and fix (D-1412): the import creates a family record and then stamps its reference (`FamilyImportSync.stamp`), and
the reference is part of the record's content (`RecordContents`), but the stamp wrote no version. The next write of the
record found the drift and wrote a RECONCILE version first, with no actor; D-1308 and D-1386 read a null actor as another
member's change, so a version restore of any record an import created and later changed was refused with
`FAMILY_CHANGED_BY_OTHER` (and a book restore whose snapshot lies before that RECONCILE's revision would keep the record
as KEPT_OTHER_MEMBER). `stamp` now reads whether the reference is new in its own UPDATE (`RETURNING` the old row's
reference, no extra statement) and, only then, versions the record through `HistoryService.changed` (cause IMPORT, the
importing member, the import's revision). Tested by `FamilyImportSyncApiTests.stampingANewReferenceIsTheImportersVersion`
and `FamilyRestoreImportApiTests.aVersionRestoreOfAnImportedFamilyRecord`, which failed before.

Decisions given by the task:

- **D-1405 (chat Claude)** Undo (amends D-1326 item 5): the payment account, the paying side and the import stamps may
  differ after an undo, per D-1312, D-1366 and D-1323; the oracle lists them as allowed differences.
- **D-1406 (chat Claude)** Part e includes one round trip with a version restore of an imported record, personal and
  family. Amends D-1331.
- **D-1407 (chat Claude)** With acceptance on, part e re-imports once before the other member's Accept and once after it.
- **D-1408 (chat Claude)** (part f, D-1332) A refused restore (D-1384 or any blocker) is a valid outcome of a random
  restore when preview and write agree on the refusal and nothing changes; refusals are counted per code and reported.
- **D-1409 (chat Claude)** (part f) Version restores (d-1, d-2) are random operations.
- **D-1410 (chat Claude)** (part f) Derived entries are checked with the existing `FamilyInvariants`, plus explicit "paid
  later" checks (settles D-1326 item 3's two options).
- **D-1411 (chat Claude)** (part f) Random imports use small generated files; runs and steps are sized like the existing
  random tests.

Decisions of the build:

- **D-1412 (manager)** The import's stamp of a new reference writes the record's version (the fix above). An imported
  record created by the import therefore has two versions at one revision, both his: CREATE without the reference and
  the stamp's UPDATE with it. A stamp that keeps the reference (EDITED, REPLANNED, RESTAMP) writes none. Records imported
  before the fix keep their history; their drift is versioned as RECONCILE at their next write, as before.
  Superseded by D-1413's resolution and repaired by D-1417 (15.17).
- **D-1413 (manager)** Restoring the CREATE version of a record the import created (the one without the reference) is
  D-1323's first case: all five import columns NULL, so the next import of its row makes a second record (NEW). Left as
  D-1323 says in part e; the tests restore the first version that holds the reference. Open for the owner: whether such a
  restore should keep the live import columns, or the import should create the record with its reference so that no
  such version exists. **Resolved (chat Claude, 15.17):** the import creates the record with its reference.
- **D-1414 (manager)** "From a restored state" (15.7's RESTAMP of the first file) is reached by restoring S a second time
  after the REPLANNED re-import: the re-import of the first file right after the REPLANNED one would be EDITED, as the
  record then holds the edited file.
- **D-1415 (manager)** For the other member's edit (D-1291) the partner, made an owner (D-14) so that he may change the
  owner's record, changes its comment, which no file column maps; the re-import's outcome is therefore UNCHANGED with and
  without the restore, and the tests compare the whole outcome (totals, counts, sync lists, conflicts) of a dry run before
  the restore with one after it.
- **D-1416 (manager)** The edit of the file moves a row's date only: an amount edit would also move the owner's own side
  (D-337), which the restore moves back with the amount (D-1366) without a new side stamp, so the re-import lists the side
  as changed in the app and leaves the record (D-339), not REPLANNED (checked during the build with a dry run). Whether a restore should stamp the owner's side
  as it stamps the record (D-1323) is not decided by the ADR; recorded here as open, not changed. **Resolved
  (confirmed by Sergey, 15.17):** a restore leaves the member's own side counted as untouched since import.

Notes:

- D-1322's preview wording "changed by <member> after your restore; left as it is" is not built (the preview answers the
  member's name only); it belongs to the UI part (D-1333).
- D-1325's rehearsal timings are taken at the deploy rehearsal, not in parts e or f.
- `ledger/api/FamilyCurrencyApiTests#theMembersOwnAccountIsTheFirstLineOfTheirSide` was left as it is.

### 15.17 Round e-2 (2026-12-01)

**D-1413 (chat Claude) The import creates a family record with its import reference.** `FamilyRecordService.createForImport`
and `settleForImport` take an `ImportStamp` (reference, content hash) and write the five V13 columns in the record's own
INSERT (`imported_version` 0, the importing member, `now()`); the import no longer stamps a record it created. Its
CREATE version (cause IMPORT, the importer) holds the reference, so restoring it keeps the reference and the next
import makes no duplicate. Every create path of `ImportService` goes through `ImportFamily.create` (his rows, a place's
rows he imports, a member's own import, settlements), so all are covered. Statements per created family record, with
`FamilyImportStatementsApiTests` (an import with N + K extra family rows less one with N, divided by K, in budgets of
their own): **80 before D-1412** (`d87fe4c`), **84 with D-1412** (`5545792`), **78 now**; the test pins 78 and that every
record the imports created has exactly one version, CREATE, cause IMPORT, the importer as actor, holding the reference.

**D-1418 (manager) D-1412's versioning in `FamilyImportSync.stamp` is dead code and removed.** After D-1413 `stamp` is
called only for a record the import found by the reference (EDITED, REPLANNED, RESTAMP), which holds it already, so
the reference never changes there. `stamp` now renews the hash, importer, time and `imported_version` of a record
holding the reference (one UPDATE; its old "another record has the reference" query is gone too, the unique index
guards it) and answers "not found" for any other: it never gives a reference. The tests that stamped records made in
the app seed the reference as the import's create does.

**D-1416 (confirmed by Sergey) A restore leaves the member's own side counted as untouched since import.** The import
compares the owner's side by `imported_family_side` (D-181, D-337): the row's side hash as last imported and the app's
side hash right after it. After a restore that moved the side, the app's hash differs and the row's side equals the
last imported, which read as "changed in the app" (SIDE_APP_EDITED). Now `FamilyRecordService.restoreRecord` (book and
version restores) reads the restorer's side row before the write (`FamilyImportSync.beforeRestore`); after the posting,
if the side was as his import left it and the restore moved it, `afterRestore` sets its app hash to the new side and its
row hash to `RESTORED_IMPORT_HASH`, which no file row has: a re-import of a row mapping another side is D-337's WRITE
(the record REPLANNED, the side written), one mapping this side is EQUAL and stamped (RESTAMP). Cases:
- a side changed by hand before the restore: left as it is (the re-import lists it as changed in the app, D-339), D-1419;
- a restore that doesn't move the side (a date only): nothing written;
- "paid later": the side is whatever the payment links hold, compared the same way;
- the other member's side: not restamped (D-1420): with acceptance on it moves at his Accept, a separate change set,
  and with it off his side moved by another member's restore is his to see;
- records not imported, and the place's rows (no side of his): no side row, nothing written;
- personal ledger entries: already stamped by part 2b;
- acceptance on: the restorer's own entries are posted by the restore (D-1161), so his side is restamped there.
One statement more per restored record (the side row's lookup), three more when it has one.

**D-1417 (chat Claude) Records imported before D-1412 are repaired.** The affected versions are identified exactly: a
family record's second version, op BASELINE, cause RECONCILE, no actor, whose first version is a CREATE by an import
(cause IMPORT, an actor) without a reference, and whose content is that CREATE's plus the reference and nothing else.
Only the import's stamp ever produced that: the import created the record (CREATE, IMPORT), stamped the reference
without a version, and the next write (`HistoryService.write`), a restore (`restored`) or the baseline job at a start
(`HistoryJobs`) wrote the drift first, as seq 2. A drift with any other difference (an older image's write as well),
a first version made by hand, merged, claimed or by V19's baseline, a reference changed or removed: not matched. A
reference cleared since (D-1324) or a deleted record: the drift version is still the import's and is matched. A FORMER
importer keeps his member id. V26 sets those versions' `actor_kind`, `actor_member`, `cause` (IMPORT) and
`cause_batch` to the CREATE's, keeping op, revision, time, content and hash, with V19's immutability trigger disabled
for that UPDATE only. Records not drifted yet (the CREATE their only version, the live row with a reference) need a
version V26 can't write, since its hash is the application's canonical SHA-256: `HistoryService.importDrift` applies
the same rule, comparing the canonical contents, when the drift is written (lazily, by a restore or by the baseline
job), and writes it as the importer's (op BASELINE, cause IMPORT, his member and batch), D-1421. Not repaired: a book
snapshot or version restore that targets the old CREATE (without the reference) still clears the five columns
(D-1323's first case); the targets are immutable versions and were left. **Changed by D-1422 (15.18):** such a
restore keeps the record's current import columns. Tested by
`ImportStampVersionsV26MigrationTests` (the case twice, six look-alikes untouched, a second run a no-op, the trigger
back) and `FamilyImportSyncApiTests.theDriftOfAnOldImportStampIsTheImporters`; the runbook has the read-only count
(per ledger, "Read-only pre-checks for the next deploy (HIST-4 round e-2, D-1417, …)"), tried on a local V25 database
where it counted what V26 changed.

**D-1421 (manager) No rollback guard for V26.** It changes values in columns the previous image reads as data only
(actor, cause, batch), within V19's CHECKs; that image writes drift as RECONCILE again, as before. `deploy/rollback.sh`
is unchanged. `deploy/checks/HIST-4.expected` still names V24 (V25 didn't update it either); the deploy's own check
file is the batch checklist's work. No table: `numbers.sql` unchanged.

Not matched by V26 nor by `importDrift` (round e-3, 15.18): a record whose content format changed between its two
versions (a `content_ver` with other fields, or a field added to `RecordContents` between the CREATE and the drift),
since both compare the contents as stored (V26: `v.content - 'externalRef' = c.content`; `importDrift`: the canonical
hashes of the CREATE's content plus the reference and of the drift). Such a drift stays nobody's, as before: the rule
errs towards too few, never towards attributing another change to the importer. No content format has changed since
V19 (`content_ver` 1), so none exists today. After a rollback below V26 and a new upgrade, see 15.18 (D-1428).
The runbook count's "records not drifted yet" figure stays non-zero after V26 (and after its manual re-run) by design:
those records have no drift version yet; `importDrift` attributes each one's drift when it is written.

Test-only: `FamilyCurrencyApiTests#theMembersOwnAccountIsTheFirstLineOfTheirSide` covers an expense's payment side
(two lines, the four-line cross-currency case, moved) with `containsExactly`; `FamilyRestoreImportApiTests` adds the
amount round trip (book and version restore: REPLANNED, the record, his payment entry and the balances), the side
changed by hand before the restore, and `KEY_COLLISION` through a book restore (the archived record returning while the
re-import's record is KEPT_OTHER_MEMBER: refused, preview and write alike, nothing written).

### 15.18 Round e-3 (2026-12-01)

**D-1422 (chat Claude; amends D-1323 for this case only) A restore to an old import's CREATE keeps the import
columns.** When a restore's target for a family record is an import's CREATE version (op CREATE, cause IMPORT) without
the import reference (records imported before D-1413), the record keeps its current import columns (reference, hash,
importer, time; `imported_version` = its new version), as D-1323's second case, so the next import matches it and
makes no duplicate. Version restore and book restore alike; no history is edited, no migration.

**D-1423 (manager) Where.** `FamilyRestorePlanner.plan` replaces such a target's missing `externalRef` by the live
record's reference before it computes anything (`keepingTheImportReference`), and the target's hash by the hash of that
content. The outcome (UNCHANGED or RESTORED), `KEY_COLLISION` (the reference after the plan is the record's own), the
"paid later" and side rules and the written content all follow from it, and the write applies the plan's `Change`
(D-1317), so preview and write agree; `restoreRecord`'s UPDATE then keeps hash, importer and time because the live row
holds them. The target's cause is read in the statements that already read the target (`RestorePlanner.family`'s
DISTINCT ON and `ofFamilyVersion`'s version row: `Candidate.targetCause`): no statement more, D-1325 holds. Only
imports' CREATE versions: a CREATE made by hand, merged or claimed, a BASELINE, an UPDATE or a target that holds a
reference are planned as before.

**D-1424 (manager) A target that differs from the live record only by the reference is UNCHANGED.** With the reference
filled in it equals the record: a version restore to the CREATE of a record that never drifted (the CREATE its only
version) plans UNCHANGED, writes nothing to the record (no version, the import columns untouched; the run still takes
its BEFORE_RESTORE snapshot and answers no budget), and the re-import sees the record as before.

**D-1425 (open for the owner) Current columns already NULL.** What happens now: a record whose columns were cleared
since (ARCHIVED by a restore, D-1324) and restored to such a CREATE keeps them NULL, as D-1422 says ("keeps its current
columns"): it returns without a reference. The next import plans its row as NEW, a second record; with the d3c files the
import's reconciliation then finds the books one expense off the file and refuses the commit (`CHECK_FAILED`, nothing
written). An import whose reconciliation passes anyway would write the duplicate. The member's way out today: remove
the returned record (or restore another version) before importing. Options for the owner: (a) leave it so; (b) give
such a returning record the reference of its row anyway (from the archived versions' drift, which holds it, or the
ref format `xls:<member>:<ID>`) with D-1323's restore marker, as a RETURNED record with a reference gets (third case);
(c) refuse such a restore with a blocker that says the import would make the record again. Nothing is changed until
he decides. A record deleted in the app (DELETED keeps its keys, D-1324) is RETURNED with its columns kept, and its
re-import is UNCHANGED. **Resolved (confirmed by Sergey, round e-4, 15.19): option b.**

**D-1429 (manager) The RESTORE version holds the reference while its `restored_from` doesn't, by design.** The
RESTORE version's content is the record as written (with the kept reference, D-1422); `restored_from` names the CREATE
version chosen as the target, as stored (without it). The difference is that reference alone; versions are immutable
and the CREATE is left as it is (no history edits).

**D-1426 (manager) Personal entries have no such target.** `EntryService.createImported` has passed the reference to
`JournalEntry.create` since the importer's first commit (`95ac98e`), and versions exist since V19 (`5c06b3a`, where it
still did), so every personal CREATE version of an import holds its reference; an entry from before V19 has a BASELINE
first version. `FamilyRestoreImportApiTests.anImportedPersonalEntrysCreateHoldsItsReference` checks it after a real
import. Nothing changed for personal entries.

**D-1427 (manager) `FamilyImportSync.afterRestore` checks its row count.** An UPDATE of a side row that
`beforeRestore` read in the same transaction must change exactly one row; any other count throws
`IllegalStateException` ("The imported side of family record … in ledger … wasn't restamped (n rows)"), which rolls
the restore back, as `stamp` fails on a record it can't find.

**D-1428 (manager) After a rollback below V26 and a new upgrade, V26 is re-run by hand.** The runbook's "Re-running V26
by hand after a rollback below it" has the backup, the read-only count before and after, and V26's own statement in one
transaction (`psql -1 -v ON_ERROR_STOP=1`, the trigger disabled and enabled inside it) as `finance`, the table's owner.
It repairs the drift versions the previous image wrote meanwhile (records not drifted at the first upgrade, and
records it imported meanwhile once drifted), and not a drift that isn't the record's second version or has any other
difference, nor a content-format change (15.17). Checked only on a throwaway local container.

The cases worked through:
- a record V26 or `importDrift` already attributed (CREATE, then BASELINE IMPORT with the reference): its CREATE is the
  target of a version restore to seq 1, or of a book restore whose snapshot lies before the drift's revision (a change
  in the budget came between them); RESTORED, columns kept;
- a record that never drifted: a version restore to its CREATE is UNCHANGED (D-1424); a book restore never targets it
  (the record has no version after M, so it is no candidate), and once it drifts the drift is written at the revision
  before the write, so a snapshot taken right before targets the drift (with the reference) unless the budget changed
  in between;
- the undo of such a restore restores the BEFORE_RESTORE snapshot, whose target holds the reference: D-1323's second
  case; the re-import after it creates nothing;
- soft-deleted (DELETED) records: RETURNED with the columns kept (D-1425);
- the own side (D-1416): `beforeRestore`/`afterRestore` run unchanged; the amount round trip through the book restore
  restamps his side and the re-import is REPLANNED without `appEdited`. A side the deletion removed ("paid later" after
  a return) isn't what his import left: not restamped, the re-import lists it as changed in the app (D-1419). In plain
  words: deleting a record in the app removes the member's payment entry from his own books; the restore brings the
  record back without that payment ("paid later"), because the restore doesn't recreate a payment someone removed. His
  books then differ from what his import wrote, and the difference came from his deletion, not from the restore, so the
  import treats it as his own change in the app and leaves his books alone (`appEdited`, "your side changed in the
  app, the file unchanged") instead of writing over them; recording the payment again (paid later) settles it;
- (round e-3 review) a restore that itself makes the restorer's side "paid later" while that side was untouched since
  his import is not reachable: the planner sends a payment to "paid later" only when the paying member has no link to
  the record (`goesLater = posted && !linked`, `FamilyRestorePlanner.plan`), and his side counts as untouched only when
  his links' hash equals the one his import left (`beforeRestore`), which for his own row holds his PAYMENT link, so
  `linked` is true. If an import ever left him with no link (the record already "paid later"), the restore keeps it so,
  the side doesn't move and nothing is written (`afterRestore`'s unmoved case). Another member's payment going to "paid
  later" is his side, not restamped (D-1420). No test: no API path reaches it;
- statements: none added (D-1325).

Tests: `FamilyRestoreImportApiTests` (also run with acceptance on by `FamilyRestoreImportAcceptingApiTests`):
`aBookRestoreToAnOldImportsCreateKeepsTheImportColumns` (amount edit, REPLANNED and RESTAMP, dry run and commit, his
side restamped, the undo), `aVersionRestoreToAnOldImportsCreateKeepsTheImportColumns` (UNCHANGED while never drifted,
then RESTORED, REPLANNED, RESTAMP), `aDeletedOldImportReturnedToItsCreateKeepsTheImportColumns`,
`anArchivedOldImportRestoredToItsCreateHasNoReferenceAndTheImportMakesItAgain` (D-1425; replaced in e-4, 15.19),
`anImportedPersonalEntrysCreateHoldsItsReference` (D-1426), `aPaidLaterSideIsComparedAsAnyOther` (D-1416 with "paid
later"); `FamilyRestoreImportAcceptingApiTests.anOldImportsCreateRestoredAndReImportedBeforeAndAfterTheOthersAccept`
(D-1407: REPLANNED before and after the partner's Accept, no second record); every one asserts the five columns set or NULL together and, where it imports, no second record. The old
records are made by the real import and then given the old image's history: their CREATE version's content without
`externalRef` and its canonical hash, written with V19's trigger disabled for that UPDATE only, as V26 does
(`asImportedBeforeD1413`); the live row is what the old stamp left (the five columns), with no further version.
`FamilyImportSyncApiTests` adds `importDrift` through the baseline job (`HistoryJobs.baseline`: seq 2, BASELINE,
IMPORT, the importer; a second run writes nothing) and through a restore (`HistoryService.restored`: seq 2 BASELINE
IMPORT before seq 3 ARCHIVE RESTORE), with the old record made as the e-2 test makes it (`createForImport` without a
stamp, then the old stamp's UPDATE), and D-1427's failure. The runbook's count was run with a record not drifted yet
(deploy/RUNBOOK.md, "Read-only pre-checks for the next deploy (HIST-4 round e-2, …)").

### 15.19 Round e-4 (2026-12-01)

**D-1425 resolved (confirmed by Sergey): option b.** A family record whose import columns are NULL now (archived,
D-1324) and whose restore target is an import's CREATE without the reference (D-1422's shape) gets its row's reference
again, taken from its own earlier versions, and is written as D-1323's third case: the five columns set, `content_hash
= RESTORED_IMPORT_HASH`, `imported_by_member_id` the restorer, `imported_at = now()`, `imported_version` its new
version. The next import matches it (RESTAMP for an equal row, EDITED for a differing one, as the marker isn't the file's hash, 15.7): no duplicate. Version
and book restores alike; preview and write agree because the plan carries the content (D-1317).

**D-1430 (manager) Which version supplies the reference.** The latest version (highest seq) of the same record whose
content holds an `externalRef`: for an old import that is its drift version (BASELINE, cause IMPORT after D-1417, or the
unrepaired RECONCILE) or a later UPDATE; the ARCHIVE version, written after the clearing, holds none. The import never
changes a record's reference (D-1418), so every such version holds the same one, the reference its row has in the file;
it is read from the record's own versions (`record_id` and `ledger_id`), so it can't be another record's. Whether
another record holds it now is the plan's unique-key check: `KEY_COLLISION`, preview and write alike, nothing written
(tested). `FamilyRestorePlanner.earlierReferences`: one set-based statement (`DISTINCT ON (record_id)`) for all such
candidates of the plan, and none when there are none (D-1325).

**D-1431 (manager) No version holds a reference.** The target is planned as it is (no reference: D-1323's first case,
the record returns without one). Not reachable through the app: an old import's record gets a drift version holding
the reference before any later version of it (`HistoryService.write`, `restored` and the baseline job all write the
drift first, D-1417), and an ARCHIVE comes only from HIST-4's restores, which do. Only a history edited by hand could
leave such a record.

**D-1432 (manager) Another member as the original importer.** Not reachable with an archived old import's CREATE as the
target: the drift version is the importer's (D-1417, or nobody's when unrepaired), so a version restore to seq 1 is
refused with `FAMILY_CHANGED_BY_OTHER` (D-1386), and a book restore whose snapshot holds the CREATE as the record's
target finds that drift after M and keeps the record (KEPT_OTHER_MEMBER, D-1291). If it were reached, the marker names
the restorer as importer, as D-1323's third case does for any returning record.

**D-1433 (manager; what D-1416 requires, corrected in review) A restore that removes a record restamps the
restorer's side as one that returns it does.** An archive or a deletion by a restore is a restore (D-1416):
`FamilyRecordService.removeForRestore` now reads the restorer's imported side before its write
(`FamilyImportSync.beforeRestore`) and, after the posting, restamps it if it was as his import left it and the
removal moved it (`afterRestore`: app hash = the side now, none; row hash = `RESTORED_IMPORT_HASH`). Every archived or
deleted imported record, not only old imports. A side changed or removed by hand before the restore stays as it is
(D-1419). In plain words: when a restore takes a record away and later brings it back, the member's payment stays away
while the record is back ("paid later", D-1312, D-1365), but his books are still counted as untouched by him since his
import; so the next import of his file writes his payment again as the file has it (D-337's WRITE): with the same file
the record is RESTAMP and his payment comes back, with a changed file the record is EDITED (the marker isn't the file's
hash, 15.7; not REPLANNED) and record and payment are written as the file has them; no "changed in the app", the
reconciliation passes, no second record. If the restore's removal stays (no return), the archived record's keys are
free (D-1324): the import makes the row anew (NEW) with its payment and passes; a DELETED one stays a deletion for every
import (D-1324): its row is a conflict ("deleted in the app after its import") and, with the file's expense missing
from the books, the reconciliation refuses the commit as before. The undo of the archive is a return like any other.
Statements: `beforeRestore`'s lookup (one) per removed record, three more when it has a side row, as D-1416 already
costs per restored record; fixed per record written, none per ledger more.

**D-1430 note: can a record's reference change?** No path rewrites a family record's `external_ref` but the import's
create (the INSERT, D-1413), the restore's write (from the plan's target, itself from versions) and the archive's
clearing (NULL). `FamilyRestoreWriter` sets a `~restore~<id>` placeholder inside the write's transaction only to swap
unique keys; `restoreRecord` overwrites it before any version is captured, so no version holds it. The claim of a place
(D-174) changes the member, not the rows: the place's records keep `xls:<seat's member id>:<ID>`, and the claiming
member's own imports use their own prefix. So every version of a record that holds a reference holds the same one,
and D-1430's earlier version supplies the one its import gave it.

Tests (`FamilyRestoreImportApiTests`, also run with acceptance on by `FamilyRestoreImportAcceptingApiTests`):
`anArchivedOldImportVersionRestoredToItsCreateGetsItsReferenceBack` (version restore, preview and write counts equal),
`anArchivedOldImportBookRestoredToItsCreateGetsItsReferenceBack` (book restore whose snapshot targets the CREATE), both
followed by a dry run and a committed re-import whose reconciliation passes (the version restore with the same file:
RESTAMP and his payment written again; the book restore with the amount-edited file: EDITED, record and payment as the
file; `created` 0, no `appEdited`, the same record id, one record for the row, the five columns set, the marker
replaced by the file's hash), `anArchivedOldImportWhoseReferenceIsHeldAgainMeetsKeyCollision`,
`anArchivedImportedRecordsRowIsNewWithItsPayment` (archive, no return: NEW with its payment, check passing),
`aRestoresDeletedOutcomeThenTheReImport` (DELETED: a conflict, `CHECK_FAILED`, no record created) and the e-2 test
`anArchivedImportedRecordBroughtBackAndItsUndoKeepTheFiveImportColumnsTogether` (the undo of an archive: his side
written again, one update, check passing). They replace e-3's test that expected a second
record.

Runbook: the manual V26 re-run says `SET LOCAL lock_timeout` takes effect only because of `-1`.

### 15.20 Part f as built (2026-12-01)

`BookRestoreStateRandomTests` and `BookRestoreStateRandomAcceptingTests` (acceptance on) carry out D-1332 with D-1326's
oracle and D-1408 to D-1411. Per round, D3c's budget (as `MemberImportApiTest` builds it): the owner's first import with
the place's rows, the partner's claim of the place, the partner made an owner too (D-14). Then a fixed script and a random
tail of steps by both members: family expenses and incomes created, changed by their payer (date, amount, comment,
payment account or "paid later") or by the other owner (comment, category, split), deleted; family categories renamed;
personal entries created, changed, deleted; personal accounts created, archived at zero, brought back; the owner's imports
of generated files, committed or as a dry run; book snapshots; book restores of a random snapshot of the restorer's own
(BEFORE_RESTORE ones included); version restores of a random family record and a random personal entry to a random
version; and the undo right after a restore now and then. After each step `FamilyInvariants` (with acceptance on, after
everybody's Accept three steps in four, else `checkAccepting`).

After each restore and undo:

1. the restorer's personal ledger is `LedgerState.at(personal, N)` but the plan's KEPT records (2b's oracle), and the
   other member's personal records are as before;
2. per budget, KEPT_OTHER_MEMBER is computed by the test (a version after M whose actor is anyone else or nobody,
   D-1308, D-1354) and must be the preview's list; those records are byte for byte as before (row and shares); every
   other record's content (`RecordContents`: type, date, category, payer, payee, amount, currency, split method,
   comment, deleted, external ref, shares with their basis) is its content at M, but a record deleted at M and after
   the restore, whose reference alone is compared (D-1436); a record with no version at M is soft-deleted with all five
   import columns NULL; every family category not kept is as at M;
3. once everybody is caught up, `FamilyInvariants` and the "paid later" checks (D-1439), and no soft-deleted record
   keeps a posted link;
4. `/api/reports/integrity?history=true` is empty for both members (their personal ledgers and the budget's history);
5. an undo with nothing in between gives back the book of before the restore (D-1437's allowed differences only; a
   record deleted before and after is compared by its deletion, deleter and reference, D-1436).

A version restore has its own expected state (D-1438). A refused restore is checked as D-1408 says (D-1440). The five
import columns are set or NULL together after every import and restore. One line per run, `BOOK-RESTORE-RANDOM <class>
seed …, scale …, rounds …: operations {…}; seen {…}; refusals {…}`, gives the counts of each operation, of what the run
reached and of the refusals per code; the run fails unless it reached a book restore, an undo compared, a family and a
personal version restore, a committed import, KEPT_OTHER_MEMBER, "paid later" after a restore and after an undo,
ARCHIVED, RETURNED, RESTORED and a refusal with FAMILY_CHANGED_BY_OTHER.

`FamilyRecordRandomTests` (and its accepting variant) gets a restore step (D-1441). The test helper
`HistoryOracle.verify` reads ARCHIVE as a removal (D-1442).

Decisions (manager):

- **D-1434 (manager) Seeds and size.** A fixed class seed, 20261201, round r using seed + r (as the F-series random
  classes; `tests.random.seed` replays a run); 4 rounds of a fixed script and 60 random steps at full volume
  (`RandomVolume.rounds`, `count`: 1 round and 6 steps at scale 0.1), about as many operations as
  `FamilyLifecycleRandomTests`. The script makes the reach assertions hold at every scale and seed: records of both, a
  snapshot, the partner's comment on the owner's record (KEPT_OTHER_MEMBER), the owner's deletion of a record (RETURNED to
  "paid later"), a comment change (RESTORED), a new record and an import (ARCHIVED), the owner's book restore and its
  undo (the archived record back on "paid later", D-1405), a version restore of the owner's record that the partner
  changed (FAMILY_CHANGED_BY_OTHER), the partner's version restore with its undo, a personal version restore with its
  undo.
- **D-1435 (manager) Imports (D-1411).** The owner's D3c file, generated anew for each import: row 3's date moved
  within February and its amount changed now and then, and up to three new family expenses (IDs 16 to 18, invented
  amounts, dated in February or March up to the file's last day), each kept in later files once in, its date or amount
  changed now and then (`ImportFixtures.edited`, `line`, `withLine`). Records and entries made in the app are dated
  from 2024-03-11, after the file's last row, where the import's reconciliation stops, and a payer's change or deletion
  takes a record made in the app three times in four; otherwise most imports would be refused (CHECK_FAILED) for the
  app's own changes, which a first run showed. A refused or aborted import, and a dry run, change nothing (the import's
  batch row and its event aside).
- **D-1436 (resolved, confirmed by Sergey: option a) A removed record's other fields.** Found by the plain class at
  full volume, seed 20261201 (round 0, step 11 through item 2; step 32 through item 5); minimal sequence (a throwaway
  test, one member, expense r dated 2026-09-10): snapshot S; r's date to 2026-09-20; delete r; restore S (r RETURNED,
  2026-09-10); undo (r DELETED, still 2026-09-10, where before the restore it was deleted with 2026-09-20). The write
  follows D-1309 and D-1317 (DELETED sets the deletion only); D-1326 asked for every field. Options were (a) amend
  D-1326, (b) write the target's fields with the deletion. **Decision (a), no production change:** a record a restore
  deletes (DELETED) or leaves deleted (UNCHANGED, deleted then and now) keeps its current fields; for it the oracle
  compares only `deleted`, `deleted_by_member_id` (item 5) and the import reference (D-1324), not its date, amount,
  other fields or shares, in item 2 (state at M) and item 5 (the undo). Every other record stays fully compared. The
  run counts these comparisons ("deleted fields not compared"). D-1309's DELETED is as written.
- **D-1437 (manager) Item 5's comparison.** The book: both members' personal records (`RecordContents`), every family
  record's row and shares, the family categories, every attached link with its entry (kind, date, memo, payee, the
  postings' account, currency, amount, category, counterparty) and whether it is system-owned. Left out as the
  history's own bookkeeping, which item 5 itself excludes ("the versions and runs of both restores remain"): `version`,
  `last_revision`, `updated_at` and `updated_by_member_id` of records and shares, and the time in `deleted_at` (whether
  the record is deleted, and `deleted_by_member_id`, are compared). Allowed differences (D-1405), each counted: the
  stamps `content_hash`, `imported_version`, `imported_by_member_id`, `imported_at` (D-1323; `external_ref` is
  compared); the paying member's PAYMENT or SETTLEMENT link (D-1358's paying member: the payer, or the settlement's
  recorder when a side) system-owned on "paid later" where it was on an account before (D-1312, D-1365). The paying
  side's columns (`original_amount`, `original_currency`, the rate, D-1366) are compared: every record the test makes
  is in euros on euro accounts, so D-1366's case is not reached and needs no exclusion. The imported side rows
  (`imported_family_side`, D-1416, D-1433) are not part of the book.
- **D-1438 (manager) A version restore's expected state.** FAMILY_CHANGED_BY_OTHER is in the preview exactly when a
  version of the record with a higher seq has another actor or none (D-1386, computed by the test). Written: every
  other family record byte for byte as before, both members' personal records as before (D-1387); the record's content
  is the chosen version's; a DELETE or ARCHIVE target (or one whose content is deleted) removes a live record with its
  other fields as they are (D-1388, D-1376; ARCHIVE also clears the five import columns) and leaves a removed one byte for
  byte. A personal entry's version restore: the entry is the chosen version's content or gone (a DELETE target), every
  other personal record and the budget as before. The undo of either is checked as a book restore plus item 5.
- **D-1439 (manager) "Paid later" (D-1410).** For every expense or income a restore wrote (RESTORED, RETURNED) whose
  payer has an account, is ACTIVE and is posted on its date: if his payment had an entry before the restore, it keeps its
  accounts (D-1312, D-1365); if not, its link is system-owned and posts on UNSPECIFIED_PAYMENTS; the preview's
  `paymentLater` equals that count (at least it when a settlement was written, whose paying side the test doesn't
  follow). Checked only for restores made with everybody caught up (with acceptance on, a quarter of the restores are
  not, D-1443).
- **D-1440 (manager) Refusals (D-1408).** The write answers 422 with the preview's blockers in the same order (code,
  record type and id, message), and nothing changes: `digestOf` of both members (every table they own or share, record
  versions, events and the ledgers' revisions included), their snapshots, the restore runs and the notifications.
  Counted per code.
- **D-1441 (manager) The restore step of `FamilyRecordRandomTests`.** From a sequence of its own (seed + 2), so the seed's
  other draws stay as they were: after each operation, one time in ten a member takes a book snapshot, one in ten he
  restores one of his own (D-1315), and half of those restores are undone at once; a refusal is checked as D-1440 (both
  users' digests); the model (live records, settlements, versions, placed sides) is read again from the database after a
  restore. The restores change what later operations meet, so the full-volume fingerprint changed (the old counts are
  kept in a comment): 29 restores, 9 undos, 3 refusals, 22 snapshots among 240 operations.
- **D-1442 (manager) `HistoryOracle.verify` reads ARCHIVE as a removal**, as `LedgerState` does (D-1008): it predated
  HIST-4's ARCHIVE op and read an archived family record's version (content deleted) as live, which the restore step
  showed.
- **D-1443 (manager) Acceptance on.** Every family write and import is made by a member caught up first; a quarter of
  the random restores are made without everybody accepting first, so FAMILY_PENDING_CHANGES (D-1359) is reached; items 1,
  2 and 4 are checked for them, item 3 after everybody's Accept, but neither the "paid later" before-and-after check nor
  an undo comparison (there is no caught-up state before them).

Not covered by part f: imports by the partner (only the owner's file); settlements made in the app (only D3c's imported
ones, which restores do touch); records in other currencies or paid from accounts in another currency (D-1366); family
categories created, archived or deleted (only renamed); membership changes (leaving, returning, so `recalculated`
shares and FAMILY_MEMBER_NOT_ACTIVE, FAMILY_JOINED_AFTER, FAMILY_RECORD_FROZEN are not reached); D-1384's refusal
(INVALID_TARGET) was not reached in the runs reported, as the accounts are seldom at zero.

## 16. HIST-5: family-budget snapshots

Status: design (2026-12-05); part a built (2026-12-05): create, list and get a family budget's snapshots, V27; part b
built (2026-12-05, section 16.6): the preview, BEFORE_IMPORT family snapshots, D-1474's book restore rule. Part c
built (2026-12-06, section 16.7): the restore's write. D-1457 to D-1459 are the owner's, D-1461 is Claude's (the
owner may change it), D-1462 to D-1468 are the manager's; the owner can overrule any of them. D-1460 is not used.

### 16.0 The owner's decisions (given)

- D-1457 Any member of a family budget may take its snapshot and may restore it. The restore reaches the other members as
  pending changes they must Accept (HIST-3), never applied silently. This supersedes the owners-only rule D-1015/D-1030
  for HIST-5 (section 9's HIST-5 row and its amendment of 2026-12-05).
- D-1458 Restoring a family snapshot returns all records of the budget to the snapshot's state, whoever changed them;
  shares are recalculated under the current membership and split rules.
- D-1459 The Excel-is-source rule D-1219 applies to imported family rows after a family restore too.
- D-1460 not used.
- D-1461 (Claude's; the owner may change it) While the acceptance switch is off, a family restore is refused with a clear
  error code; taking snapshots and previewing stay allowed.

### 16.1 Part a as built (manager's decisions)

- D-1462 (manager) Data model: a family snapshot is a `snapshot` row with `ledger_id` the family ledger's id,
  `created_by` the maker's `ledger_member` id in that budget, kind MANUAL, and no `snapshot_ledger` rows. `snapshot` and
  `snapshot_ledger` don't change. Book snapshots stay as they are, on the personal ledger's id.
- D-1463 (manager) V27 only widens `notification_kind_check` (as V25 did) with `FAMILY_SNAPSHOT_CREATED`. Additive: the
  previous image (`17d584f`) never writes the kind, but its `NotificationText` refuses a kind it doesn't know, so its
  notification list would answer 500 for a recipient of one; `rollback.sh` refuses that rollback (D-1469). That image
  tolerates a family `snapshot` row: it reads snapshots
  only by the personal ledger's id (its list, get, cap count, preview and restore all filter `ledger_id` on the
  personal scope, and refuse a family scope); "Delete all my data" deletes snapshots of the personal ledger only, and a
  family snapshot's `created_by` has no foreign key; `delete_family_ledger` (V20) runs under the `delete-all` writer and
  the `snapshot` row goes with the ledger by V22's cascade (`history_immutable` allows both); `release_family_memberships`
  touches no snapshot; the integrity checks and history jobs don't read `snapshot`.
- D-1464 (manager) Create: `POST /api/family-ledgers/{ledgerId}/snapshots`, body optional `{name}` with the personal
  name rules (trimmed, 1 to 80, no control character, blank is "Snapshot yyyy-MM-dd HH:mm" in the caller's zone). One
  READ COMMITTED transaction: the family ledger's row FOR SHARE, its revision read after the lock, the
  HISTORY_INCONSISTENT check of the family counts (as D-1307), the cap of 1,000 per family ledger
  (SNAPSHOT_LIMIT_REACHED, the race of D-1197 accepted), the insert, one SNAPSHOT_CREATED event logged with the family
  ledger's id (so every current member sees it in Activity), and one FAMILY_SNAPSHOT_CREATED notification at the
  snapshot's revision to each other ACTIVE member with an account. 201 with the SnapshotView (counts are the family
  counts at the revision; no `ledgers` field). Allowed with acceptance on or off. An Accept doesn't mark the
  notification read: it names no change.
- D-1465 (manager) Read: `GET /api/family-ledgers/{ledgerId}/snapshots?page=0&size=50` (page at least 0, size 1 to 200),
  newest first, the SnapshotPage of the personal list, only snapshots whose `ledger_id` is the budget's;
  `GET /api/family-ledgers/{ledgerId}/snapshots/{id}` returns one with the family counts; another ledger's snapshot is
  404.
- D-1466 (manager) Access: family switch off 404 (as an unknown path); a non-member 404; a member who left 404 (only an
  ACTIVE membership counts, `LedgerAccess.member`). Snapshots stay with the budget after membership changes; a FORMER
  maker shows as "Former member".
- D-1467 (manager) The restore routes `POST .../snapshots/{sid}/restore-preview` and `.../restore` answer 409
  `FAMILY_RESTORE_UNSUPPORTED` to a member until HIST-5b (a non-member and the switch off: 404).
  `FAMILY_SNAPSHOTS_UNSUPPORTED` is retired from the family snapshot routes; the constant stays for a family
  category's version restore (HIST-4 part d-2), which still has none. Superseded: the preview by part b (D-1481), the
  restore by D-1483 and part c (section 16.7), which no longer answers `FAMILY_RESTORE_UNSUPPORTED`.
- D-1468 (manager) The personal `SnapshotService` methods keep refusing a family scope; the family variants are separate
  methods of it (`createFamily`, `listFamily`, `getFamily`), which refuse a personal scope.
- D-1469 (manager) `deploy/rollback.sh` refuses going below V27 from a database at V27 or later while a notification of
  kind `FAMILY_SNAPSHOT_CREATED` exists, as D-1370 does below V25 for `FAMILY_RESTORED`: counted as the read-only role,
  the refusal names a restore from a dump taken before the first of them. Covered by `deploy/tests/run.sh`'s
  `rollback_below_v27` and three mutations in `deploy/tests/mutate.sh`.

### 16.2 Visibility and membership changes

Only current (ACTIVE) members see a budget's snapshots; a member who leaves or is removed loses access, and his
snapshots stay with the budget, their maker shown by his member row (as "Former member" once FORMER). A member who joined
after a snapshot sees it too (open question 1).

### 16.3 The restore flow (HIST-5b and HIST-5c, design)

- Preview (5b), by any member: every record of the budget is compared with its state at the snapshot's revision
  (D-1458, not only the restorer's own changes as D-1291), with the outcomes of section 15; restored records are
  recalculated under the current membership and split rules (as D-1292); imported rows follow D-1219 (D-1459); blockers
  as section 15's (a record that can't be posted now, a member no longer ACTIVE, joined after, frozen records). Allowed
  with acceptance off.
- Write (5c), one transaction: the budget's row locked, the stale check by the preview's revision (RESTORE_STALE), a
  BEFORE_RESTORE family snapshot (D-1462's shape) and a `restore_run` on the family ledger, the records written as the
  restorer's change, so that the other members get it as pending changes to Accept (HIST-3) with a notification.
  Refused with a code while acceptance is off (D-1461).

### 16.4 Open questions for the owner

Answered by the owner in 16.5 (D-1470 to D-1476).


1. Does a member who joined later see the snapshots taken before he joined (part a: yes)?
2. Can a family snapshot be deleted or renamed, and by whom?
3. Should a family import take a BEFORE_IMPORT family snapshot?
4. How does a pending family restore meet a member's book restore (FAMILY_PENDING_CHANGES)?
5. What does a restore do with the records and shares of a member who left after the snapshot?
6. Is 1,000 per budget the right cap?

### 16.5 The owner's answers (2026-12-05)

- D-1470 The create cap's race (two snapshots at once may both pass it, as D-1197) is accepted, not fixed.
- D-1471 A member who joined later sees the snapshots taken before he joined (question 1).
- D-1472 A family snapshot can be neither deleted nor renamed for now; deletion comes later with retention rules
  (question 2).
- D-1473 Every family import takes an automatic BEFORE_IMPORT family snapshot of each family budget it writes to, in the
  same transaction as the import commit; BEFORE_IMPORT and BEFORE_RESTORE snapshots don't count toward the cap of 1,000
  (question 3).
- D-1474 A member's book restore is blocked with FAMILY_PENDING_CHANGES while he has unaccepted family changes; he
  accepts first (question 4).
- D-1475 If the snapshot holds records or shares of a member who is no longer ACTIVE, the family restore (and its
  preview, as a blocker) is blocked; the blocker names the member and the number of records; no silent reallocation
  (question 5).
- D-1476 The cap of 1,000 per budget stays (question 6).

### 16.6 Part b as built (2026-12-05)

- D-1477 (manager) D-1474 widens D-1359, which it supersedes: the book restore's preview and write are blocked with
  FAMILY_PENDING_CHANGES whenever the member has any pending change in a family budget of the snapshot he is ACTIVE in,
  whether or not the plan writes there (`FamilyRestorePlanner.Plan.withPending()`).
- D-1478 (manager) The same rule holds for a family record's version restore (`ofFamilyVersion`), which used the old
  rule with "no personal use": one rule, one method.
- D-1479 (manager) D-1475 is read as: a record the restore would write back (RESTORED or RETURNED) whose snapshot
  content names a member who is not ACTIVE now, as payer, payee or with a share that isn't 0. Records the restore leaves
  alone aren't reallocated, so they don't block. One ledger-wide blocker per such member (code
  FAMILY_MEMBER_NOT_ACTIVE, no record type or id), its message with his display name ("a former member" once FORMER)
  and the number of records; the per-record blockers of section 15 (FAMILY_MEMBER_NOT_ACTIVE, FAMILY_RECORD_FROZEN)
  stay as they are.
- D-1480 (manager) D-1461's gate in the preview is a ledger-wide blocker FAMILY_ACCEPTANCE_OFF while the acceptance
  switch is off: the preview still answers 200 with the whole plan, `restorable` false.
- D-1481 (manager) `POST /api/family-ledgers/{ledgerId}/snapshots/{id}/restore-preview` answers a book preview's budget
  part with a header: `kind` SNAPSHOT, `ledgerId`, `name`, `revision` (the budget's revision the preview was made at,
  for the restore of part c), `targetRevision` (the snapshot's), `restorable`, `counts` (the outcomes of section 15;
  KEPT_OTHER_MEMBER is always 0), `items`, `paymentLater`, `paymentLaterNote`, `recalculated`, `blockers`. Every record
  and category changed after the snapshot is planned whoever changed it (D-1458), by the book planner's family part
  with `everyone` set (`RestorePlanner.ofFamilySnapshot`, `FamilyRestorePlanner.ofFamilySnapshot`); its other blockers
  (frozen, side placed, joined after, category missing, key collision, HISTORY_INCONSISTENT) are section 15's.
- D-1482 (manager) The caller's own pending changes don't block the family preview; part c decides how the write meets
  them.
- D-1483 (manager) An unknown snapshot id, or one of another ledger (a personal one or another budget's), answers 404 on
  both family routes before any other refusal; the restore route still answers 409 FAMILY_RESTORE_UNSUPPORTED for this
  budget's snapshot (D-1467).
- D-1484 (manager) The BEFORE_IMPORT snapshot (`SnapshotService.createBeforeImport`) is taken only for a family budget
  the commit wrote to, as D-1473 says: the import reads the budget's revision under its locks, after the author check
  and before any write (`familyRevision`), and at the end of a committed run, in the same transaction, takes the
  snapshot at that revision if the budget's revision moved (every family record, share or category write takes a
  revision; an import that changes no family row moves none and takes no snapshot and no event). A snapshot is a
  revision, so taking the row after the writes holds exactly the state before them, and nobody sees it before the
  commit; an aborted commit takes none. Created by the importer's member row, named "Before importing '<file name>'"
  (cut to 80, as a BEFORE_RESTORE name), with one SNAPSHOT_CREATED event on the budget (details kind BEFORE_IMPORT)
  that every member sees in Activity, no notification of its own and no history check (an import is never refused for
  it). A dry run and a personal-only import take none. No migration: `snapshot.kind` has no CHECK.
- D-1485 (manager) Only the family cap counts MANUAL snapshots alone (D-1473); the personal cap and a personal restore's
  room check keep counting every kind, as before.

### 16.7 Part c as built (2026-12-06)

Step 0 (the review of part b): with acceptance on, a record that another member with an account paid from his own
account (the owner's real setup: the partner pays many family records) was blocked by `FAMILY_SIDE_PLACED` (D-1311)
whenever the restore would change its date, amount, currency or payer, or remove it. A preview test of exactly that case
(Dad pays two records from his cash account; after Mum's family snapshot he edits one and deletes the other; Mum,
caught up, previews) answered `FAMILY_SIDE_PLACED` for the edited record. The write itself didn't need the refusal: with
acceptance on the posting posts the restorer alone (D-1161) and never reaches another member's link, and that member's
Accept re-posts his own paying side with the record's amounts on the account it is on (`FamilyPostingService.side`, the
acting member's original side), or deletes it with a removed record, as after any other member's edit. D-1487 is the
fix; the test now restores both records and Dad's Accept puts his edited payment back on his cash account and the
returned record's on his "paid later" (D-1312).

- D-1486 (owner) The restorer's own pending changes in the budget refuse the write with 409 `FAMILY_PENDING_CHANGES`
  (the author rule, D-1162): he accepts first. The preview stays allowed (D-1482).
- D-1487 (Claude's; the owner may change it) With acceptance on, `FAMILY_SIDE_PLACED` no longer blocks a record's
  paying side of another member (the payer's PAYMENT link, a settlement's recorder's side): the write posts the restorer
  alone and that member's Accept moves or removes his own side. A settlement's other side on its member's account still
  blocks (the posting would refuse an amount it can't keep, and an edit or delete of the settlement is refused the same
  way, `requireNotPlaced`). The rule lives in `FamilyRestorePlanner.plan`, which the book restore shares: its family part
  posts the restorer alone too with acceptance on, so the same fix holds there; with acceptance off both keep D-1311.
- D-1488 (Claude's) A family snapshot's preview names a member who is no longer ACTIVE once: when the ledger-wide
  `FAMILY_MEMBER_NOT_ACTIVE` of D-1479 is there, the per-record ones of that code are left out (they name the same
  members, as only a RESTORED or RETURNED record's payer, payee or share can). The book restore's preview keeps its
  per-record blockers.
- D-1489 (Claude's) A snapshot taken for the user (BEFORE_IMPORT, the family BEFORE_RESTORE) is named from the file's or
  the snapshot's name with every control character, NUL included, taken out, then cut to 80 characters, one fewer where
  the cut would split a surrogate pair (`SnapshotService.automaticName`); format characters (such as U+202E, U+200B)
  and line or paragraph separators (U+2028, U+2029) are taken out too (review of part c). The personal BEFORE_RESTORE names keep their
  cut (their snapshot names hold no control character).
- D-1490 (Claude's) Data model, no migration: the restore writes one `restore_run` on the family ledger, kind SNAPSHOT,
  with `snapshot_id` the restored snapshot, `before_snapshot_id` the new BEFORE_RESTORE family snapshot (D-1462's
  shape: on the budget, made by the restorer's member row, no `snapshot_ledger` row, outside the cap, D-1473, D-1485)
  and `target_revision` the snapshot's revision, and its `restore_item` rows; V23/V24's columns and CHECK allow it. The
  notification reuses FAMILY_RESTORED (no new kind, so `notification_kind_check` and `rollback.sh` don't change: the
  previous image reads the kind, with its old text); `changes_count` is what the restore wrote, and its text names the
  snapshot, found when it is read by reference (the budget's SNAPSHOT run at the notification's revision, one row by
  `LATERAL … LIMIT 1`): "Mum
  restored the family budget's snapshot '<name>': 3 records changed". `deploy/checks/HIST-5.sql` adds one invariant:
  a family SNAPSHOT run names a snapshot of its budget and a BEFORE_RESTORE snapshot of its budget.
- D-1491 (Claude's) Activity: one RESTORE event on the budget (every member sees it), subject the snapshot, details
  `kind` SNAPSHOT, `snapshotId`, `name`, `beforeSnapshotId`, `runId`, `counts`, `changed` (family records written;
  D-1494) and `text` `Restored "<name>": n records changed` (UI text, built by the api as no UI exists yet). The
  BEFORE_RESTORE snapshot logs its own SNAPSHOT_CREATED event (kind BEFORE_RESTORE), as a BEFORE_IMPORT one does. Each
  member's Accept is logged as usual.
- D-1492 (Claude's) The write, `POST /api/family-ledgers/{ledgerId}/snapshots/{id}/restore` with `{atRevision}`, one
  READ COMMITTED transaction (`RestoreService.restoreFamilySnapshot`): the access of the family routes (switch off,
  non-member, LEFT or FORMER: 404); the budget's row FOR NO KEY UPDATE (`HistoryService.lockLedger`, the lock every
  family writer takes first); an unknown snapshot or another ledger's 404 (D-1483); 409 `FAMILY_ACCEPTANCE_OFF` while
  acceptance is off (D-1461); 400 `AT_REVISION_MISSING` without a revision; 409 `RESTORE_STALE` when the budget's
  revision isn't the preview's (of two restores at one revision the second finds it moved); the candidate records FOR
  UPDATE and the members' personal ledgers (`FamilyPostingService.lockLedgers`); the plan again under the locks
  (`RestorePlanner.familySnapshot`), 422 with the preview's blockers in the book restore's refusal shape; 409
  `FAMILY_PENDING_CHANGES` (D-1486); the BEFORE_RESTORE snapshot at the revision read under the lock; the writes through
  `FamilyRestoreWriter` as the restorer's change (cause RESTORE, his sub); the run, its items, the event and one
  notification to each other ACTIVE member with an account. Shares are recalculated (D-1458) and imported rows keep their
  reference with `imported_version` the new version (D-1459, through `FamilyRecordService.restoreRecord` as in the book
  restore), so the next import treats them as untouched since import. A plan that writes nothing runs in full at a
  revision of its own, without a notification. The answer is the book restore's result without `families`: `runId`,
  `revision`, `beforeSnapshotId`, `counts`.
- D-1493 (manager, after the review of part c) A paying side that D-1487 lets through, on its member's own account in
  another currency than the target's, whose amount the restore moves, is never rewritten in the record's currency:
  the restore writes the record's paying side in its own currency (as for any payment without one, D-1312), and at the
  member's Accept `FamilyPostingService.side` finds his line in another currency than the record's paying side of a
  restored record and puts the side on his "Payments without a specified account" for him to place, never a blocker.
  The preview counts it in `paymentLater` (with its note). A side in the target's currency follows the record as
  D-1487 says. Found by the plan from the side's line currency (one more lateral join in the links statement, no
  statement per record); with acceptance off D-1311 still blocks.
- D-1494 (manager) The notification's and the Activity line's "n records" count only family records written; a family
  category the restore wrote is in the run's and the event's `counts`, not in n.

### 16.8 Part d as built (2026-12-06)

- D-1495 (Claude's) The family snapshot's preview reveals nothing about another member's own-account side: its answer
  has no `paymentLater` and no `paymentLaterNote`. The plan still computes which payments go to "paid later" for the
  write (D-1493 still applies at Accept). A test compares the preview of a record the partner paid from an account in
  its currency with one he paid in another currency, ids and revisions normalised: the same JSON.
- D-1496 (Claude's) The partner's pending summary (`GET /api/family-ledgers/{ledgerId}/pending`, `paidLater` and
  `paidLaterText`) and his FAMILY_RESTORED notification of a family snapshot's restore say how many of his own payments
  moved to "Payments without a specified account" and ask him to place them: "2 of your payments moved to 'Payments
  without a specified account': place them after you accept" ("place it" for one). Only when there are some, each
  member his own count only; the restorer never gets one. The Accept is unchanged; `notification_kind_check` and
  `rollback.sh` are unchanged (no new kind, no migration).
- D-1497 (Claude's; the owner may change it) The book restore's preview counted, in its budget's `paymentLater`, another
  member's paying side in another currency than the record (D-1493): that tells the restorer the currency of his
  account, so it no longer does. D-1358's and D-1360's count of a payment with no entry now (whoever the payer) stays:
  it follows from the record and from whether its payment has an entry, never from the other member's account.
- D-1498 (Claude's, revised after the review of part d) Where D-1496's count lives: the plan lists per member the
  records whose payment goes to "paid later" (`FamilyRestorePlanner.Plan.paidLater`: the paying member's payment with
  no entry, D-1312, and another member's side in another currency, D-1493), and the restore stores the other members'
  record ids in its family run, `restore_run.counts.paidLater` (`{memberId: [recordId, ...]}`, only non-empty), where
  the notification already finds the snapshot's name. It can't be derived at read time: after the write and the Accept
  the data no longer shows what the restore moved. Each notification shows its own run's count for its recipient. The
  pending summary takes, over the restore runs above his accepted revision, each record once, decided by the latest
  run that wrote it, and counts it when that run names it for him; so two restores, or a restore and its undo, before
  his Accept count a payment once, and the count is what his Accept puts on his "Payments without a specified
  account" (tested). It is gone once he accepts. A change by someone else that isn't a restore, between the restore and
  his Accept, doesn't update it. `counts` has no other reader and no CHECK beyond being an object: no migration.
- The notification's text stays as written after his Accept (the paid-later sentence included): it is history, as
  every notification is.
- D-1500 (manager) The count is stored on the family run of a book restore too (and of a family record's version
  restore, Claude's: the same plan, the same write), and the readers take any family run kind, so the partner's summary
  and notification tell him after those restores as well (D-1497 removed it from the restorer's view); a book or
  version restore's FAMILY_RESTORED text gets the same sentence.
- D-1501 (manager) The family snapshot's preview gives the restorer back her own count: `ownPaymentLater` and
  `ownPaymentLaterNote` ("the payment goes to 'paid later'; choose the account again"), only above 0. They count only
  her own payments with no entry (D-1312), never another member's side, so D-1495's identical-JSON test still holds.
- D-1499 (Claude's, open for the owner) As built, the restorer's own paying side in another currency than the record
  blocks a restore that moves the record's amount: the preview answers `FAMILY_INVALID_TARGET` ("your side is in USD
  and the expense in EUR: name the amount that went from the account"), since the snapshot's content holds no amount
  of her account; the write refuses it with 422 and nothing moves. A restore that moves no amount (date, comment)
  restores her record with her side kept in its currency. Part d tests both and changes neither; sending her side to
  her "paid later" as D-1493 does for another member's would be the owner's call.

### 16.9 SNAP-UI-1 as built (2026-12-07): the History page

The interface for book and family-budget snapshots (D-1460's separate page in the permanent navigation, as the task
gave it; section 16.0 had marked D-1460 unused). Frontend only: no endpoint changed.

- D-1502 (Claude's) The page is `/history`, "History" in the main navigation after Rates. It has a section "My book" and,
  with family budgets on, one per budget of `/family-ledgers` (the user's memberships), sorted by name. Each section's
  page is in the URL (`page` for the book, `page-<ledgerId>` for a budget), 20 snapshots a page.
- D-1503 (Claude's) The kinds read "Taken by hand" (MANUAL), "Before a restore" (BEFORE_RESTORE) and "Before an import"
  (BEFORE_IMPORT); an unknown kind reads "Snapshot". A family snapshot's row says who took it ("Former member" when the
  answer names nobody).
- D-1504 (Claude's) A snapshot's time is shown in the user's saved time zone (`me.timeZone`) with the user's date
  format (`snapshots.formatInZone`), not the browser's zone as `formatInstant` does.
- D-1505 (Claude's) The restore runs inside the row: the preview (counts per outcome, every blocker in words, the
  skipped budgets), "Continue" only when `restorable`, then a confirmation that says nothing is lost and a "Before a
  restore" snapshot is taken first, and for a family budget that the other members will receive the changes to Accept.
- D-1506 (Claude's) Blockers and refusals by code: FAMILY_PENDING_CHANGES offers Accept in place (and a link to the
  budget, where its banner is) and previews again after it; FAMILY_ACCEPTANCE_OFF says a family restore is not
  available yet; FAMILY_MEMBER_NOT_ACTIVE and 404 have their own sentences; any other blocker shows the server's message
  as a sentence. A 422 of the write lists its `violations` (the `ApiError` keeps no blocker codes).
- D-1507 (Claude's) RESTORE_STALE on the write previews again at once, says the data changed and nothing was restored,
  and returns to the confirmation when the new preview is restorable (else to the preview); the user presses Restore
  again.
- D-1508 (Claude's, corrected by D-1511) The "paid later" line shows when the count is above 0, in the preview, the
  confirmation and, frozen at the confirmed preview's count, with the outcome after the restore. For a family snapshot
  it is `ownPaymentLater`: "n of your payments will move to 'Payments without a specified account' — place them after
  the restore". It links to the entries of the account `UNSPECIFIED_PAYMENTS` over all time, or to Accounts while that
  account doesn't exist yet.
- D-1509 (Claude's) After a restore every section of the page reloads its list (a book restore can write family
  budgets), and the shell reloads the family budgets, `/api/me` and the unread count. There is no other cache: every
  other page loads its data when opened.
- D-1510 (Claude's) Taking a snapshot sends the trimmed name, or no body for a blank one (the server names it by the
  date and time), says "Snapshot “name” taken." and shows the first page.
- D-1511 (manager) A book snapshot's preview has no count of the restorer's own payments: its budgets' `paymentLater`
  counts other members' payments too. The page sums it and says it neutrally: "n payments in your family budgets will
  move to 'Payments without a specified account' — place them after the restore", with the same link.
- Review fixes: the preview is asked when the restore opens, keyed on the scope's kind, budget and snapshot id, never
  on a re-render of the page; the outcome shows with the section and the flow closes; one reload of the section after a
  restore; an Accept, in the preview or after a refused write, previews again; a book preview names each family budget
  with changes waiting and offers its Accept and link; Continue and Restore are disabled while a request runs.

### 16.10 HIST-5e as built (2026-12-07)

- D-1499 (owner) = B: the restorer's own paying side on an account of hers in another currency than the record, whose
  amount a restore moves (family snapshot, book snapshot through its family part, a family record's version restore),
  no longer blocks it. Her side goes to her own "Payments without a specified account" in the record's currency, as
  D-1493 does for another member's side, and she places it herself later. A restore that moves no amount (date,
  comment) keeps her side on her account in its currency, as before. FAMILY_INVALID_TARGET stays for every other cause.
- D-1512 (Claude's) Where: `FamilyRecordRules.restoreCheck` runs her side's rule as before and, when its only possible
  refusal (no amount of her account to name) comes, sets `Checked.ownLater` and takes the record's side instead of a
  violation; `FamilyRestorePlanner.plan` then marks the record's payment `later`, so the write posts
  `FamilyPostingService.Restored(true)`, which puts her side on her placeholder in the write itself (with acceptance on
  the restore posts her own books, D-1161). It counts in the book preview's `paymentLater` (D-1497 only forbids other
  members' foreign sides; hers is her own) and in `Plan.paidLater` under her member id, so the family snapshot's
  `ownPaymentLater` counts it (D-1501; D-1495's identical-JSON test is about another member's side and still holds).
  It applies with acceptance off too (the book and version restores), and to a settlement side she recorded.
- D-1513 (Claude's) The family run's `counts.paidLater` now holds the restorer's own record ids too (all her payments
  the plan sends to "paid later": D-1312's with no entry and D-1512's), each record once, under her member id.
- D-1514 (Claude's) So that her own ids never reach her pending summary or a notification, both readers skip a run
  whose `actor_member` is the reader: `FamilyAcceptance.paidLaterForMe` still decides each record by the latest run
  that wrote it, but counts it only when that run isn't the member's own; `Notifications.page` reads the paid-later
  count only from a run by someone else (she gets no notification of her own restore anyway). A later restore by
  another member decides by its own list, which names her only for what it sends to her "paid later".
- D-1515 (Claude's) The answers say her count, only above 0: the family snapshot restore's result has
  `ownPaymentLater` and `ownPaymentLaterText` ("2 of your payments moved to 'Payments without a specified account':
  place them", "place it" for one); a book or version restore has them on the family budget's entry of `families`.
- D-1516 (Claude's, reversed by D-1518) The family RESTORE event is the budget's, which every member sees, so it doesn't say "your": its
  details have `restorerPaymentLater` (only above 0), and the family snapshot's `text` ends "; n of the restorer's
  payments moved to 'Payments without a specified account'".
- D-1517 (Claude's) The History page's outcome line after a family snapshot's restore takes the count from the
  restore's answer (`ownPaymentLater`, absent meaning none); a book restore's stays the confirmed preview's neutral
  sum (D-1511). The wording of D-1508 is unchanged: it reads right for this case as well. (Changed in the review
  round: the outcome line's tense, see below.)
- D-1518 (owner, reverses D-1516) The family RESTORE Activity event, which every member sees, doesn't reveal the
  restorer's paid-later count: its details have no `restorerPaymentLater`, and the family snapshot's `text` is only
  `Restored "<name>": n records changed` (D-1491). The restorer sees her count only in the restore's answer
  (`ownPaymentLater` / `ownPaymentLaterText`, D-1515) and on the History page (D-1517). Another member's view of the
  event is the same whether or not her side moved to "paid later" (`FamilySnapshotRestoreAcceptingApiTests`).
- Review round, the outcome line's tense (against D-1508 and D-1517): after the restore the History page's outcome
  line says what happened, "n of your payments moved to 'Payments without a specified account' — place them." and, for
  a book snapshot, "n payments in your family budgets moved to 'Payments without a specified account' — place them."
  (D-1511). The preview and the confirmation, before the restore, keep "will move … — place them after the restore".
  `paidLaterText(n, own, done)` in `snapshots.ts`.

### 16.11 ACC-E2E: the e2e suite with acceptance on (2026-12-07)

- D-1519 (Claude's) The family e2e specs pass with family acceptance off and on, detected from the app as the pages do
  (a budget's `GET …/pending`: 200 on, 404 off), never from a variable. `e2e/family-steps.ts`'s `catchUp(session,
  ledgerId)` accepts the waiting changes through the budget banner's Accept in a page of its own (the spec's page keeps
  its state, as F7's settlement lock needs) before a member's next change and before he reads his own books
  (Entries, dashboard, export, integrity); off, or with nothing waiting, it does nothing. D-1166's "not adapted" ends.
- D-1520 (Claude's) D-29's hourly invite limit is raised to 1,000 for the dev stack only, by
  `APP_FAMILY_INVITES_PER_HOUR` in `docker-compose.dev.yml` (which only `./dev.sh` uses); the per-minute limit and the
  31 s between joins stay. `InviteLimitConfigurationTests` checks the api's defaults (10, 50) and that neither
  production's nor the base compose file sets the limit.
- D-1521 (Claude's) The HIST-5e review's test leftovers: a book restore working while the family restore is refused
  with acceptance off; a restore touching a settlement side (the restorer's own side in another currency to "paid
  later"; the partner's placed side blocking); D-1514's filter in `Notifications.page`, proven by a test that fails
  without it.
- D-1522 (Claude's) `e2e/lib/guards-run.test.ts`'s "everything as expected" asserted that no `finance-e2e-*` session
  folder exists in the temporary folder at all, so a folder left by an earlier, killed run failed it. It now asserts
  that the run leaves no new one. The "/api/me reports another e-mail for fake-b" text in its output is the next test's
  own, expected, abort.
- D-1523 (Claude's) The production run (`e2e:prod`) needs no setting for acceptance: the same detection, the same
  command with acceptance on or off; documented in `deploy/RUNBOOK.md` (step 3 of a deploy) and `e2e/README.md`.
- D-1524 (Claude's, after the review) `InviteLimitConfigurationTests` finds the repository's root by walking up to the
  folder that holds `deploy/app/docker-compose.yml` and fails with the cause when none does (never skipped); the
  documented Maven-in-Docker run mounts the repository root (`-v "$PWD:/repo" -w /repo/backend`). It also checks that
  production's api service has no `env_file` and that `docker-compose.local.yml` sets no limit. The e2e specs decide
  acceptance once, with `acceptanceOn` right after the budget is created, and pass it to `catchUp`, which with it on
  requires the pending summary to answer 200 (18 and 19 use `acceptanceOn` too; 19's two preparatory Accepts are
  `catchUp`, the restore's banner stays under test).

### 16.12 CI-FIX-1: the random run's fingerprint after D-1499 = B (2026-12-08)

- D-1525 (Claude's) `FamilyRecordRandomTests` (and `FamilyRecordRandomAcceptingTests`, which inherits it) failed in
  CI at scale 1.0 after HIST-5e. Seed 20260930's 14th book restore was refused at 89b64a7 with FAMILY_INVALID_TARGET
  ("your side is in RUB and the settlement in EUR"), the restorer's own side in another currency, which D-1499 = B
  sends to "paid later"; since HIST-5e it goes through. Every later step meets that ledger, so every count after it
  moves; no other refusal changed (the two FAMILY_SIDE_PLACED ones stay). The fingerprint is updated by hand (the
  test has no generator) with the earlier one kept in its comment.
- D-1526 (Claude's) A task that changes restore, posting or family-record rules runs CI's Maven tests at full
  volume (locally `./mvnw -B clean verify`, scale 1.0) before it reports green; written into `CLAUDE.md` (QA) and the /team
  command's step 4.

### 16.13 OPS-DOC-1: the HIST-5 deploy, acceptance on, the deploy flow (2026-12-08)

- D-1527 (owner) Deploy order: the code first with acceptance off (`deploy.sh run`, the suite, `finish`), then
  `deploy.sh acceptance on` as a separate step the same day. Done so for HIST-5: the deploy, then ACC-ON at
  2026-12-08T09:23:21Z.
- D-1528 (Claude's) The apex spec's skip is `E2E_APEX_LIVE` (spec 15's `beforeEach`, D-980). The variable is kept (no
  e2e change) and set in the runbook's step 3 command. It ran (3 passed) only in HIST-1's run of 2026-11-18, and was
  skipped since.
- D-1529 (Claude's) A deploy's step 1 is a laptop check of `main` (only a fast-forward pull) (no feature branch); step 3 runs from
  `main`, HEAD the deployed commit, never a detached checkout.
- D-1530 (Claude's) Checks by hand on a test account in production come only after `finish` passed (the runbook's
  step 5 of a deploy).
- Note: CI's three `setup-java` steps (two in `ci.yml`, one in `ci-ubuntu-26.yml`) already have `cache: maven`; no
  change (the 429 came anyway, on a cache miss or a first fetch).

### 16.14 SNAP-UI-2 as built (2026-12-08)

One record's history in the interface: restore one version, list the deleted records and restore them.

- D-1531 (manager) `GET /api/history/archived` lists the records whose latest version is DELETE of the cause EDIT
  (deleted by their user), IMPORT or RESTORE, or ARCHIVE (removed by a restore), and whose live row is gone. A DELETE
  of any other cause is the system's own and is not listed: MERGE (a starter category merged into a new family
  budget's, D-11, at creation, import or demo), LEAVE, RETURN, PROVISION, DEMO, BASELINE, RECONCILE. The allowlist is
  `RecordHistory.USER_DELETE_CAUSES` (a family record's soft-deleted or gone). Each item
  has `op` and `restoreSeq`, the seq of the record's latest version that is neither DELETE nor ARCHIVE, the version
  its restore goes to; an item with no such version is left out. `restoreSeq` comes from a lateral join in the same
  two statements, so `ArchivedListStatementsApiTests` still counts the same for 10 and 1,000 records.
- D-1532 (manager) An item has `imported: true` (left out otherwise) when its `restoreSeq` version came from the Excel
  import (Claude's reading of "the content's marker"): that version's content `externalRef` starts with `xls:`, for
  an entry (`xls:<ID>`) and a family record (`xls:<seat>:<ID>`) alike. That version is what a restore writes back,
  its `externalRef` with it. The page says "This row came from your Excel import: the next import may bring it back or
  overwrite it." (D-1219).
- D-1533 (Claude's) "Restore this version" is offered in the History panel for an entry and a family record only, on
  every version but the newest one loaded first (what the record is now) and never on a DELETE or ARCHIVE version;
  accounts, categories and counterparties get none for now, since their pages would not reload after it.
- D-1534 (Claude's) "Deleted records" is one section of the History page with one request a page (20, the page in the
  URL as `deleted-page`); on each page the items are grouped under "My book" and each family budget's name (with
  family budgets off only the book's). Every type the endpoint lists is shown and restorable, with its label, "Deleted"
  or "Removed by a restore" and the time in the user's zone.
- D-1535 (Claude's) The flow is shared with the snapshots' (`RestoreFlow.tsx`). A family record's confirmation says
  "The other members will receive the change to Accept." only while acceptance is on, found out through the pending
  summary as the rest of the app does; Continue waits for that answer. The outcome reads "Restored this version: n records changed." (or the deleted
  record's label in place of "this version"); its paid-later line is the restorer's own, the sum of the answer's
  `families[].ownPaymentLater` (D-1515), "moved … — place them." In the record's page the Accept of a pending refusal
  goes through the page's acceptance scope, so its banner follows.
- D-1537 (Claude's, the owner's request) Each archived item has `byRestore`: true for an ARCHIVE and for a DELETE of
  the cause RESTORE (a restore deleted it), computed in the same statement. The page reads "Removed by a restore" for
  those and "Deleted" for the user's own (and an import's) deletes.
- D-1536 (Claude's) The e2e pattern takes `20-` (`playwright.config.ts`): the new spec is `20-record-history.spec.ts`.
