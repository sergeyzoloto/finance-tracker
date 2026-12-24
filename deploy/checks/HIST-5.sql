-- The stage checks of HIST-5 (family-budget snapshots part a: V27, ADR 0006 section 16), read only; the output must
-- equal HIST-5.expected. These are HIST-4's lines (four changed by DOM-1c, below; V27 replaces one CHECK, V25 and V26
-- changed no line of them), then V27's: notification_kind_check by name and the kinds its definition names (by
-- position, D-917, D-912: no constraint's own text), and invariants of family snapshots (D-1462; part b: D-1484; part
-- c: D-1490) that hold whatever the application writes. DOM-1c changed four of HIST-4's lines for data normal use
-- creates: the notification kinds (seven), the snapshot ledgers (personal or family) and the two acceptance counters
-- (none ahead, with acceptance on or off). No table is added, so numbers.sql is unchanged. No backslash in this file.
SELECT 'flyway latest ' || version || ' ' || description || ' ' || success
FROM app.flyway_schema_history ORDER BY installed_rank DESC LIMIT 1;

-- FX-1, D-853: CBR allowed, and the source part of the key. No constraint's own text is printed (D-917, D-912): a
-- database restored from a dump renders a check constraint differently from one Flyway migrated, so the source check is
-- asked which sources its definition names (by position), the key which columns it holds, and the owner check that it
-- exists and names both columns.
SELECT 'exchange_rate_source_check names ' || coalesce(string_agg(s, ',' ORDER BY s), 'nothing')
FROM unnest(ARRAY['CBR', 'ECB', 'MANUAL', 'OTHER']) AS s
JOIN pg_constraint c ON c.conrelid = 'app.exchange_rate'::regclass AND c.conname = 'exchange_rate_source_check'
WHERE position(quote_literal(s) IN pg_get_constraintdef(c.oid)) > 0;

SELECT 'exchange_rate_key unique on ' || string_agg(a.attname, ',' ORDER BY a.attname)
       || ' nulls not distinct ' || (position('NULLS NOT DISTINCT' IN pg_get_constraintdef(c.oid)) > 0)
FROM pg_constraint c
JOIN LATERAL unnest(c.conkey) AS k(attnum) ON true
JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = k.attnum
WHERE c.conrelid = 'app.exchange_rate'::regclass AND c.conname = 'exchange_rate_key' AND c.contype = 'u'
GROUP BY c.oid;

SELECT 'exchange_rate_owner_check names source and user_id '
       || (position('source' IN pg_get_constraintdef(c.oid)) > 0 AND position('user_id' IN pg_get_constraintdef(c.oid)) > 0)
FROM pg_constraint c
WHERE c.conrelid = 'app.exchange_rate'::regclass AND c.conname = 'exchange_rate_owner_check' AND c.contype = 'c';

-- FX-1, D-852, D-853: a CBR rate is shared, RUB per one euro, positive, and from 2022-03-02 on.
SELECT 'CBR rates with a user, another currency, a non-positive rate or before 2022-03-02 ' || count(*)
FROM app.exchange_rate
WHERE source = 'CBR'
  AND (user_id IS NOT NULL OR base_currency <> 'EUR' OR quote_currency <> 'RUB' OR rate <= 0
       OR rate_date < DATE '2022-03-02');

-- FX-1, D-853: every shared rate is the ECB's or the CBR's, and every manual rate a user's.
SELECT 'shared rates of another source ' || count(*)
FROM app.exchange_rate WHERE user_id IS NULL AND source NOT IN ('ECB', 'CBR');

SELECT 'manual rates without a user ' || count(*)
FROM app.exchange_rate WHERE source = 'MANUAL' AND user_id IS NULL;

-- Rule 2, whatever users write: no entry whose postings fail to sum to zero in a currency.
SELECT 'unbalanced entries ' || count(*)
FROM (SELECT entry_id FROM app.posting GROUP BY entry_id, currency HAVING sum(amount) <> 0) AS unbalanced;

-- ENT-3b, D-900: the family payees' set has one row per entry because an entry has one family link (V7's unique key on
-- entry_id), whatever its state; the classification of the summary, the Direction filter and the breakdown knows the
-- five link types and finds a posting on every entry.
SELECT 'unique index on family_entry_link(entry_id) ' || count(*)
FROM pg_index i
WHERE i.indrelid = 'app.family_entry_link'::regclass AND i.indisunique AND i.indnatts = 1
  AND (SELECT a.attname FROM pg_attribute a WHERE a.attrelid = i.indrelid AND a.attnum = i.indkey[0]) = 'entry_id';

SELECT 'entries with more than one family link ' || count(*)
FROM (SELECT entry_id FROM app.family_entry_link WHERE entry_id IS NOT NULL GROUP BY entry_id HAVING count(*) > 1) AS many;

SELECT 'family links of an unknown type ' || count(*)
FROM app.family_entry_link
WHERE link_type NOT IN ('SHARE', 'PAYMENT', 'SETTLEMENT', 'OPENING_BALANCE', 'CORRECTION');

SELECT 'entries without a posting ' || count(*)
FROM app.journal_entry e WHERE NOT EXISTS (SELECT 1 FROM app.posting p WHERE p.entry_id = e.id);

-- ENT-3b, D-898: the indexes the Entries statements use (the plans of the restored dump of 2026-11-15); no index is added.
SELECT 'index ' || indexname
FROM pg_indexes
WHERE schemaname = 'app'
  AND indexname IN ('journal_entry_ledger_id_entry_date_idx', 'posting_category_id_idx', 'posting_entry_id_line_no_key',
                    'posting_counterparty_id_idx', 'family_entry_link_entry_id_key', 'family_entry_link_key')
ORDER BY indexname;

-- D-939: the indexes that the release notes of 17.12 advise to REINDEX (see deploy/checks/db-image-indexes.sql): none.
SELECT format('%s|%s|%s', c.oid::regclass, am.amname, why.text)
FROM pg_index i
JOIN pg_class c ON c.oid = i.indexrelid
JOIN pg_namespace n ON n.oid = c.relnamespace
JOIN pg_am am ON am.oid = c.relam
CROSS JOIN LATERAL (
  SELECT 'btree on bpchar without a length'::text AS text
  WHERE am.amname = 'btree'
    AND EXISTS (SELECT 1 FROM pg_attribute a
                WHERE a.attrelid = c.oid AND a.attnum > 0 AND a.atttypid = 'bpchar'::regtype AND a.atttypmod = -1)
  UNION ALL
  SELECT 'GIN'::text WHERE am.amname = 'gin'
  UNION ALL
  SELECT 'GiST on gist_trgm_ops'::text
  WHERE am.amname = 'gist'
    AND EXISTS (SELECT 1 FROM unnest(i.indclass::oid[]) AS k(oid) JOIN pg_opclass o ON o.oid = k.oid
                WHERE o.opcname = 'gist_trgm_ops')
) AS why
WHERE n.nspname NOT IN ('pg_catalog', 'information_schema', 'pg_toast')
ORDER BY 1;

-- HIST-1, V19: the tables, their persistence (p permanent, u unlogged: the pending marks are rows that live inside one
-- transaction) and their columns in order.
SELECT 'table ' || c.relname || ' ' || c.relpersistence::text || ' '
       || (SELECT string_agg(a.attname, ',' ORDER BY a.attnum) FROM pg_attribute a
           WHERE a.attrelid = c.oid AND a.attnum > 0 AND NOT a.attisdropped)
FROM pg_class c
WHERE c.relnamespace = 'app'::regnamespace AND c.relkind = 'r'
  AND c.relname IN ('record_version', 'activity_event', 'history_pending')
ORDER BY c.relname;

SELECT 'ledger.revision ' || data_type || ' ' || is_nullable || ' ' || column_default
FROM information_schema.columns
WHERE table_schema = 'app' AND table_name = 'ledger' AND column_name = 'revision';

-- HIST-1, D-1004, D-1040: the immutability guards, the marks on the five live record tables, and the deferred check
-- (deferrable, initially deferred).
SELECT 'trigger ' || c.relname || ' ' || t.tgname
FROM pg_trigger t JOIN pg_class c ON c.oid = t.tgrelid
WHERE NOT t.tgisinternal AND c.relnamespace = 'app'::regnamespace
  AND t.tgname IN ('record_version_immutable', 'activity_event_immutable', 'journal_entry_history', 'account_history',
                   'category_history', 'counterparty_history', 'family_record_history', 'history_pending_check')
ORDER BY c.relname, t.tgname;

SELECT 'deferred ' || t.tgname || ' ' || t.tgdeferrable || ' ' || t.tginitdeferred
FROM pg_trigger t
WHERE t.tgname = 'history_pending_check' AND t.tgrelid = 'app.history_pending'::regclass;

-- HIST-1, D-1040: the two replaced functions keep their signatures and results (the image before HIST-1 calls them), and
-- the new ones are as written.
SELECT 'function ' || p.proname || '(' || pg_get_function_identity_arguments(p.oid) || ') returns '
       || pg_get_function_result(p.oid)
FROM pg_proc p
WHERE p.pronamespace = 'app'::regnamespace
  AND p.proname IN ('release_family_memberships', 'delete_family_ledger', 'history_mark', 'history_check',
                    'history_immutable')
ORDER BY p.proname;

-- HIST-1, ADR 0006 5.1: a version's keys. The ledger's revision never falls behind its versions, a record's versions
-- are numbered 1, 2, ... without a gap, a sign-in event never outlives 14 months (the daily job keeps 13), and nothing
-- is left marked between transactions.
SELECT 'versions after their ledger''s revision ' || count(*)
FROM app.record_version v JOIN app.ledger l ON l.id = v.ledger_id WHERE v.revision > l.revision;

SELECT 'records whose versions have a gap in seq ' || count(*)
FROM (SELECT ledger_id, record_type, record_id FROM app.record_version
      GROUP BY ledger_id, record_type, record_id HAVING max(seq) <> count(*) OR min(seq) <> 1) AS gaps;

SELECT 'versions of an unknown type or op ' || count(*)
FROM app.record_version
WHERE record_type NOT IN ('ENTRY', 'ACCOUNT', 'CATEGORY', 'COUNTERPARTY', 'FAMILY_RECORD', 'FAMILY_CATEGORY')
   OR op NOT IN ('BASELINE', 'CREATE', 'UPDATE', 'DELETE', 'ARCHIVE', 'RESTORE');

SELECT 'versions that name an email-like or address-like key ' || count(*)
FROM app.record_version WHERE content ? 'email' OR content ? 'ip' OR content ? 'account_name';

SELECT 'activity events older than 14 months ' || count(*)
FROM app.activity_event
WHERE ledger_id IS NULL AND kind IN ('SIGN_IN', 'SIGN_OUT', 'SESSION_EXPIRED', 'SESSION_ENDED')
  AND at < now() - interval '14 months';

SELECT 'activity events with an email or an address in their details ' || count(*)
FROM app.activity_event WHERE details IS NOT NULL AND (details ? 'email' OR details ? 'ip' OR details ? 'userAgent');

SELECT 'pending marks left ' || count(*) FROM app.history_pending;

-- HIST-2, V20 (D-1077, D-1087): the notification table, its persistence and its columns in order: references, a kind, a
-- revision range and a count, and two times; no text and no content column.
SELECT 'table ' || c.relname || ' ' || c.relpersistence::text || ' '
       || (SELECT string_agg(a.attname, ',' ORDER BY a.attnum) FROM pg_attribute a
           WHERE a.attrelid = c.oid AND a.attnum > 0 AND NOT a.attisdropped)
FROM pg_class c
WHERE c.relnamespace = 'app'::regnamespace AND c.relkind = 'r' AND c.relname = 'notification';

SELECT 'notification columns of a text, json or binary type besides kind ' || count(*)
FROM pg_attribute a
JOIN pg_type t ON t.oid = a.atttypid
WHERE a.attrelid = 'app.notification'::regclass AND a.attnum > 0 AND NOT a.attisdropped AND a.attname <> 'kind'
  AND t.typname IN ('text', 'varchar', 'bpchar', 'json', 'jsonb', 'bytea', 'xml');

-- HIST-2, D-1088, D-1092: the unread count's partial index and the three beside it.
SELECT 'index ' || indexname
FROM pg_indexes
WHERE schemaname = 'app' AND tablename = 'notification'
  AND indexname IN ('notification_unread_idx', 'notification_recipient_idx', 'notification_ledger_idx',
                    'notification_author_idx')
ORDER BY indexname;

SELECT 'notification_unread_idx is partial ' || (i.indpred IS NOT NULL)
FROM pg_index i WHERE i.indexrelid = 'app.notification_unread_idx'::regclass;

-- HIST-2, D-1077: only the seven kinds of notification_kind_check (V20's five, FAMILY_RESTORED since V25,
-- FAMILY_SNAPSHOT_CREATED since V27; DOM-1c), and nothing a recipient should not hold (D-1105, D-1108, D-1111): a
-- range that ends before it starts, a recipient of another ledger, the author as the recipient, a ledger that is not
-- a family one.
SELECT 'notifications of a kind other than the seven ' || count(*)
FROM app.notification
WHERE kind NOT IN ('FAMILY_CHANGES', 'FAMILY_IMPORTED', 'FAMILY_RESTORED', 'FAMILY_SNAPSHOT_CREATED', 'MEMBER_JOINED',
                   'MEMBER_LEFT', 'SEAT_CLAIMED');

SELECT 'notifications whose range ends before it starts ' || count(*)
FROM app.notification WHERE to_revision < from_revision;

SELECT 'notifications whose recipient belongs to another ledger ' || count(*)
FROM app.notification n JOIN app.ledger_member m ON m.id = n.recipient_member_id WHERE m.ledger_id <> n.ledger_id;

SELECT 'notifications to their own author ' || count(*)
FROM app.notification WHERE recipient_member_id = author_member_id;

SELECT 'notifications of a ledger that is not a family one ' || count(*)
FROM app.notification n JOIN app.ledger l ON l.id = n.ledger_id WHERE l.type <> 'SHARED';

-- HIST-2, ADR 0006 5.1 and D-1004: every live record has a version (the five record tables; the same rules as the
-- backstop's marks: no family-entry, no family-owned account, no UNSPECIFIED_PAYMENTS).
SELECT 'unversioned ' || t || ' ' || n
FROM (SELECT 'accounts' AS t, count(*) AS n
      FROM app.account a
      WHERE a.family_ledger_id IS NULL AND a.code <> 'UNSPECIFIED_PAYMENTS'
        AND NOT EXISTS (SELECT 1 FROM app.record_version v
                        WHERE v.ledger_id = a.ledger_id AND v.record_type = 'ACCOUNT' AND v.record_id = a.id)
      UNION ALL
      SELECT 'categories', count(*)
      FROM app.category c
      WHERE NOT EXISTS (SELECT 1 FROM app.record_version v
                        WHERE v.ledger_id = c.ledger_id AND v.record_type IN ('CATEGORY', 'FAMILY_CATEGORY')
                          AND v.record_id = c.id)
      UNION ALL
      SELECT 'counterparties', count(*)
      FROM app.counterparty p
      WHERE NOT EXISTS (SELECT 1 FROM app.record_version v
                        WHERE v.ledger_id = p.ledger_id AND v.record_type = 'COUNTERPARTY' AND v.record_id = p.id)
      UNION ALL
      SELECT 'entries', count(*)
      FROM app.journal_entry e
      WHERE left(e.kind, 7) <> 'FAMILY_'
        AND NOT EXISTS (SELECT 1 FROM app.record_version v
                        WHERE v.ledger_id = e.ledger_id AND v.record_type = 'ENTRY' AND v.record_id = e.id)
      UNION ALL
      SELECT 'family records', count(*)
      FROM app.family_record r
      WHERE NOT EXISTS (SELECT 1 FROM app.record_version v
                        WHERE v.ledger_id = r.ledger_id AND v.record_type = 'FAMILY_RECORD' AND v.record_id = r.id)) AS x
ORDER BY t;

-- HIST-3, V21 (D-1155 to D-1158): the three counters, by type, nullability and default.
SELECT 'column ' || table_name || '.' || column_name || ' ' || data_type || ' ' || is_nullable || ' '
       || coalesce(column_default, 'no default')
FROM information_schema.columns
WHERE table_schema = 'app'
  AND (table_name, column_name) IN (('ledger_member', 'accepted_revision'), ('family_record', 'last_revision'),
                                    ('family_entry_link', 'posted_revision'))
ORDER BY table_name, column_name;

-- HIST-3, V21: the trigger that sets and clears a member's counter, by name only.
SELECT 'trigger ' || c.relname || ' ' || t.tgname
FROM pg_trigger t JOIN pg_class c ON c.oid = t.tgrelid
WHERE NOT t.tgisinternal AND c.relnamespace = 'app'::regnamespace AND t.tgname = 'ledger_member_accepted_revision';

-- HIST-3, D-1156: an ACTIVE member with an account of a family budget has a counter, and no other row has one.
SELECT 'family members with an account and no accepted revision ' || count(*)
FROM app.ledger_member
WHERE ledger_type = 'SHARED' AND status = 'ACTIVE' AND user_sub IS NOT NULL AND accepted_revision IS NULL;

SELECT 'rows that are no active family member with an account but have an accepted revision ' || count(*)
FROM app.ledger_member
WHERE (ledger_type <> 'SHARED' OR status <> 'ACTIVE' OR user_sub IS NULL) AND accepted_revision IS NOT NULL;

-- HIST-3, D-1157, D-1159, D-1166: a member's counter never passes the ledger's head (ledger.revision), and an attached
-- link is never posted past its record's last change set (a detached link is never stamped again, D-1181). DOM-1c:
-- with acceptance on (production since 2026-12-08) a member lags and a link waits until the member accepts, so these
-- count rows ahead, not rows behind. That every counter is at its head is checked only by the pre-check
-- of deploy.sh acceptance on (acceptance.sql, its members and links counts); acceptance off asks only that no
-- record is pending.
SELECT 'family members ahead of their ledger''s revision ' || count(*)
FROM app.ledger_member m JOIN app.ledger l ON l.id = m.ledger_id
WHERE m.ledger_type = 'SHARED' AND m.status = 'ACTIVE' AND m.user_sub IS NOT NULL
  AND m.accepted_revision > l.revision;

SELECT 'attached family links posted past their record''s last revision ' || count(*)
FROM app.family_entry_link k JOIN app.family_record r ON r.id = k.record_id AND r.ledger_id = k.family_ledger_id
WHERE k.detached_at IS NULL AND k.posted_revision > r.last_revision;

-- HIST-4 part 1, V22 (D-1008, D-1194): the snapshot table; HIST-4 parts 2a and 2b, V23 (D-1224): restore_run and
-- restore_item. Their columns in order, keys, CHECKs by the columns they name (no constraint's own text, D-917,
-- D-912), indexes and guards (by name), and the skip of the writer 'restore-archive' in
-- journal_entry_remember_deleted_import (whether its source names it, not the text).
SELECT 'table ' || c.relname || ' ' || c.relpersistence::text || ' '
       || (SELECT string_agg(a.attname, ',' ORDER BY a.attnum) FROM pg_attribute a
           WHERE a.attrelid = c.oid AND a.attnum > 0 AND NOT a.attisdropped)
FROM pg_class c
WHERE c.relnamespace = 'app'::regnamespace AND c.relkind = 'r' AND c.relname IN ('snapshot', 'restore_run', 'restore_item')
ORDER BY c.relname;

SELECT 'column ' || table_name || '.' || column_name || ' ' || data_type || ' ' || is_nullable
FROM information_schema.columns
WHERE table_schema = 'app' AND table_name IN ('snapshot', 'restore_run', 'restore_item')
ORDER BY table_name, ordinal_position;

SELECT 'key ' || c.conrelid::regclass::text || ' ' || c.contype::text || ' '
       || string_agg(a.attname, ',' ORDER BY k.n)
       || CASE WHEN c.contype = 'f' THEN ' to ' || c.confrelid::regclass::text || ' on delete ' || c.confdeltype::text
               ELSE '' END
FROM pg_constraint c
JOIN LATERAL unnest(c.conkey) WITH ORDINALITY AS k(attnum, n) ON true
JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = k.attnum
WHERE c.conrelid IN ('app.snapshot'::regclass, 'app.restore_run'::regclass, 'app.restore_item'::regclass)
  AND c.contype IN ('p', 'f')
GROUP BY c.oid, c.conrelid, c.contype, c.confrelid, c.confdeltype
ORDER BY 1;

SELECT 'check on ' || c.conrelid::regclass::text || ' naming '
       || coalesce((SELECT string_agg(a.attname, ',' ORDER BY a.attname) FROM pg_attribute a
                    WHERE a.attrelid = c.conrelid AND a.attnum = ANY (c.conkey)), 'nothing')
FROM pg_constraint c
WHERE c.conrelid IN ('app.snapshot'::regclass, 'app.restore_run'::regclass, 'app.restore_item'::regclass)
  AND c.contype = 'c'
ORDER BY 1;

SELECT 'index ' || i.indexrelid::regclass::text || ' on ' || i.indrelid::regclass::text || ' '
       || (SELECT string_agg(a.attname, ',' ORDER BY k.n)
           FROM unnest(i.indkey::int2[]) WITH ORDINALITY AS k(attnum, n)
           JOIN pg_attribute a ON a.attrelid = i.indrelid AND a.attnum = k.attnum)
FROM pg_index i
WHERE i.indrelid IN ('app.snapshot'::regclass, 'app.restore_run'::regclass, 'app.restore_item'::regclass)
  AND NOT i.indisprimary
ORDER BY 1;

SELECT 'trigger ' || c.relname || ' ' || t.tgname || ' runs ' || p.proname
FROM pg_trigger t JOIN pg_class c ON c.oid = t.tgrelid JOIN pg_proc p ON p.oid = t.tgfoid
WHERE NOT t.tgisinternal AND c.relnamespace = 'app'::regnamespace
  AND c.relname IN ('snapshot', 'restore_run', 'restore_item')
ORDER BY c.relname, t.tgname;

SELECT 'journal_entry_remember_deleted_import skips restore-archive '
       || (position('restore-archive' IN p.prosrc) > 0)
FROM pg_proc p
WHERE p.pronamespace = 'app'::regnamespace AND p.proname = 'journal_entry_remember_deleted_import';

-- V22 and V23 invariants whatever the application writes: snapshots of personal ledgers (D-1193) and, since HIST-5
-- (D-1462), of family ones (type SHARED; V5 knows no other type), never of another type (DOM-1c), a restore run's
-- snapshots in its own ledger, no item without its run.
SELECT 'snapshots of a ledger that is neither a personal nor a family one ' || count(*)
FROM app.snapshot s JOIN app.ledger l ON l.id = s.ledger_id WHERE l.type NOT IN ('PERSONAL', 'SHARED');

SELECT 'restore runs whose snapshot belongs to another ledger ' || count(*)
FROM app.restore_run r JOIN app.snapshot s ON s.id IN (r.snapshot_id, r.before_snapshot_id)
WHERE s.ledger_id <> r.ledger_id;

SELECT 'restore items without their run ' || count(*)
FROM app.restore_item i WHERE NOT EXISTS (SELECT FROM app.restore_run r WHERE r.id = i.run_id);

-- HIST-4 part a, V24 (D-1300): the table and its columns in order, with type and nullability.
SELECT 'table ' || c.relname || ' ' || c.relpersistence::text || ' '
       || (SELECT string_agg(a.attname, ',' ORDER BY a.attnum) FROM pg_attribute a
           WHERE a.attrelid = c.oid AND a.attnum > 0 AND NOT a.attisdropped)
FROM pg_class c
WHERE c.relnamespace = 'app'::regnamespace AND c.relkind = 'r' AND c.relname = 'snapshot_ledger';

SELECT 'column snapshot_ledger.' || column_name || ' ' || data_type || ' ' || is_nullable
FROM information_schema.columns
WHERE table_schema = 'app' AND table_name = 'snapshot_ledger'
ORDER BY ordinal_position;

-- V24, D-1300: the primary key's columns, the two foreign keys with their delete rule (c: cascade), the revision's
-- check (by the column it names).
SELECT 'snapshot_ledger primary key ' || string_agg(a.attname, ',' ORDER BY k.n)
FROM pg_constraint c
JOIN LATERAL unnest(c.conkey) WITH ORDINALITY AS k(attnum, n) ON true
JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = k.attnum
WHERE c.conrelid = 'app.snapshot_ledger'::regclass AND c.contype = 'p'
GROUP BY c.oid;

SELECT 'snapshot_ledger foreign key ' || a.attname || ' to ' || c.confrelid::regclass::text || ' on delete '
       || c.confdeltype::text
FROM pg_constraint c
JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = c.conkey[1]
WHERE c.conrelid = 'app.snapshot_ledger'::regclass AND c.contype = 'f'
ORDER BY a.attname;

SELECT 'snapshot_ledger checks naming revision ' || count(*)
FROM pg_constraint c
WHERE c.conrelid = 'app.snapshot_ledger'::regclass AND c.contype = 'c'
  AND position('revision' IN pg_get_constraintdef(c.oid)) > 0;

-- V24, D-1300: the index on ledger_id (by its first column) and the guard, V19's history_immutable.
SELECT 'index ' || i.indexrelid::regclass::text || ' on '
       || (SELECT a.attname FROM pg_attribute a WHERE a.attrelid = i.indrelid AND a.attnum = i.indkey[0])
FROM pg_index i
WHERE i.indrelid = 'app.snapshot_ledger'::regclass AND NOT i.indisprimary;

SELECT 'trigger ' || c.relname || ' ' || t.tgname || ' runs ' || p.proname
FROM pg_trigger t JOIN pg_class c ON c.oid = t.tgrelid JOIN pg_proc p ON p.oid = t.tgfoid
WHERE NOT t.tgisinternal AND c.relnamespace = 'app'::regnamespace AND t.tgname = 'snapshot_ledger_immutable';

-- V24, D-1304: restore_run's parent run, before_snapshot_id now nullable, and the CHECK that wants one of them.
SELECT 'column restore_run.' || column_name || ' ' || data_type || ' ' || is_nullable
FROM information_schema.columns
WHERE table_schema = 'app' AND table_name = 'restore_run' AND column_name IN ('before_snapshot_id', 'parent_run_id')
ORDER BY column_name;

SELECT 'restore_run_before_or_parent names before_snapshot_id and parent_run_id '
       || (position('before_snapshot_id' IN pg_get_constraintdef(c.oid)) > 0
           AND position('parent_run_id' IN pg_get_constraintdef(c.oid)) > 0)
FROM pg_constraint c
WHERE c.conrelid = 'app.restore_run'::regclass AND c.conname = 'restore_run_before_or_parent' AND c.contype = 'c';

-- D-1300, D-1301: a snapshot_ledger row names a family ledger and a member of that ledger; a restore run without a
-- BEFORE_RESTORE snapshot has a parent run (the CHECK, counted anyway).
SELECT 'snapshot_ledger rows of a ledger that is not a family one ' || count(*)
FROM app.snapshot_ledger sl JOIN app.ledger l ON l.id = sl.ledger_id WHERE l.type <> 'SHARED';

SELECT 'snapshot_ledger rows whose member belongs to another ledger ' || count(*)
FROM app.snapshot_ledger sl JOIN app.ledger_member m ON m.id = sl.member_id WHERE m.ledger_id <> sl.ledger_id;

SELECT 'restore runs without a before snapshot and a parent ' || count(*)
FROM app.restore_run WHERE before_snapshot_id IS NULL AND parent_run_id IS NULL;

-- V27, D-1463: the notification kinds the CHECK allows, FAMILY_SNAPSHOT_CREATED among them (OTHER is no kind).
SELECT 'notification_kind_check names ' || coalesce(string_agg(k, ',' ORDER BY k), 'nothing')
FROM unnest(ARRAY['FAMILY_CHANGES', 'FAMILY_IMPORTED', 'FAMILY_RESTORED', 'FAMILY_SNAPSHOT_CREATED', 'MEMBER_JOINED',
                  'MEMBER_LEFT', 'OTHER', 'SEAT_CLAIMED']) AS k
JOIN pg_constraint c ON c.conrelid = 'app.notification'::regclass AND c.conname = 'notification_kind_check'
WHERE position(quote_literal(k) IN pg_get_constraintdef(c.oid)) > 0;

-- D-1462: a family budget's own snapshot has no snapshot_ledger row, and its maker is a member of that budget.
SELECT 'snapshots of a family ledger with a snapshot_ledger row ' || count(*)
FROM app.snapshot s JOIN app.ledger l ON l.id = s.ledger_id
WHERE l.type = 'SHARED' AND EXISTS (SELECT FROM app.snapshot_ledger sl WHERE sl.snapshot_id = s.id);

SELECT 'snapshots of a family ledger made by a member of another ledger ' || count(*)
FROM app.snapshot s JOIN app.ledger l ON l.id = s.ledger_id JOIN app.ledger_member m ON m.id = s.created_by
WHERE l.type = 'SHARED' AND m.ledger_id <> s.ledger_id;

-- HIST-5 part b, D-1473, D-1484: the kinds a family budget's snapshot has (a BEFORE_IMPORT one since part b), its maker
-- a member row of that budget (never none), and no revision ahead of its budget's.
SELECT 'snapshots of a family ledger of another kind ' || count(*)
FROM app.snapshot s JOIN app.ledger l ON l.id = s.ledger_id
WHERE l.type = 'SHARED' AND s.kind NOT IN ('MANUAL', 'BEFORE_IMPORT', 'BEFORE_RESTORE');

SELECT 'snapshots of a family ledger whose maker is no member row of it ' || count(*)
FROM app.snapshot s JOIN app.ledger l ON l.id = s.ledger_id
WHERE l.type = 'SHARED'
  AND NOT EXISTS (SELECT FROM app.ledger_member m WHERE m.id = s.created_by AND m.ledger_id = s.ledger_id);

SELECT 'snapshots of a family ledger ahead of its revision ' || count(*)
FROM app.snapshot s JOIN app.ledger l ON l.id = s.ledger_id
WHERE l.type = 'SHARED' AND s.revision > l.revision;

-- HIST-5 part c (D-1490): a family budget's SNAPSHOT run restores one of that budget's snapshots and has its own
-- BEFORE_RESTORE snapshot of that budget (a book restore's family run is kind BOOK or VERSION, without either).
SELECT 'snapshot runs of a family ledger with a snapshot of another ledger ' || count(*)
FROM app.restore_run r JOIN app.ledger l ON l.id = r.ledger_id
WHERE l.type = 'SHARED' AND r.kind = 'SNAPSHOT'
  AND (NOT EXISTS (SELECT FROM app.snapshot s WHERE s.id = r.snapshot_id AND s.ledger_id = r.ledger_id)
       OR NOT EXISTS (SELECT FROM app.snapshot b WHERE b.id = r.before_snapshot_id AND b.ledger_id = r.ledger_id
                                                   AND b.kind = 'BEFORE_RESTORE'));
