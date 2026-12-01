-- HIST-4 round e-2 (ADR 0006, 15.17; D-1417): the versions that hold only the import reference an import stamped on
-- the family record it had just created, written before D-1412 and D-1413 as nobody's (op BASELINE, cause RECONCILE, no
-- actor) by the next write's drift check, a restore's or the baseline job, are attributed to the member who imported
-- the record, as D-1412 and D-1413 would have written them; a restore no longer reads them as another member's change
-- (D-1308, D-1386).
--
-- Exact: a version is changed only if it is a family record's second version, op BASELINE, cause RECONCILE, without an
-- actor; the record's first version is its CREATE by an import (cause IMPORT, an actor) without a reference; and the
-- second's content is the first's plus the reference, nothing else (jsonb equality of the canonical contents). Its op,
-- revision, time, content and hash stay; actor_kind, actor_member, cause and cause_batch become the CREATE's. Nothing
-- else is touched: a drift with any other difference, a first version of another kind or cause, a reference changed or
-- removed. Runs once and matches nothing a second time (the cause is IMPORT then). Records that have not drifted yet
-- are attributed by the application when it writes their drift (HistoryService.importDrift, same rule): their missing
-- version's hash is the application's canonical SHA-256, which this file doesn't compute.
--
-- Versions are immutable (V19's trigger record_version_immutable); the trigger is disabled for this UPDATE only, in
-- Flyway's transaction. The previous image reads these columns as data only: a rollback below V26 is safe.
ALTER TABLE record_version DISABLE TRIGGER record_version_immutable;

UPDATE record_version v
SET actor_kind = 'IMPORT', actor_member = c.actor_member, cause = 'IMPORT', cause_batch = c.cause_batch
FROM record_version c
WHERE v.record_type = 'FAMILY_RECORD' AND v.seq = 2 AND v.op = 'BASELINE' AND v.cause = 'RECONCILE'
  AND v.actor_member IS NULL
  AND c.ledger_id = v.ledger_id AND c.record_type = 'FAMILY_RECORD' AND c.record_id = v.record_id AND c.seq = 1
  AND c.op = 'CREATE' AND c.cause = 'IMPORT' AND c.actor_member IS NOT NULL
  AND NOT c.content ? 'externalRef'
  AND jsonb_typeof(v.content -> 'externalRef') = 'string'
  AND v.content - 'externalRef' = c.content;

ALTER TABLE record_version ENABLE TRIGGER record_version_immutable;
