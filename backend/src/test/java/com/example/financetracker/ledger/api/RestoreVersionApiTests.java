package com.example.financetracker.ledger.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.example.financetracker.Answers;
import com.example.financetracker.ledger.history.Canonical;
import com.example.financetracker.ledger.history.HistoryService;
import com.example.financetracker.ledger.history.RecordLabel;
import com.example.financetracker.ledger.history.RecordType;
import com.example.financetracker.ledger.history.RestoreService;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * HIST-4 part d-1 through the API (ADR 0006, 15.14, D-1236 to D-1238, D-1371 to D-1379): one personal record restored to
 * an earlier version, all or nothing, as a snapshot's restore; the restoreArchived marks of a record's versions and of
 * the record; the list of records a restore removed.
 */
class RestoreVersionApiTests extends FamilyApiTest {

    private static final List<RecordType> TYPES =
            List.of(RecordType.ENTRY, RecordType.ACCOUNT, RecordType.CATEGORY, RecordType.COUNTERPARTY);

    @Autowired
    private RestoreService restoring;
    @Autowired
    private HistoryService history;
    @Autowired
    private PlatformTransactionManager transactions;

    @AfterEach
    void resetTheHook() {
        restoring.stepHook(null);
    }

    private long ledgerOf(String user) {
        return jdbc.sql("SELECT ledger_id FROM ledger_member WHERE user_sub = ? AND ledger_type = 'PERSONAL'")
                .param(user).query(Long.class).single();
    }

    private long revision(long ledger) {
        return jdbc.sql("SELECT revision FROM ledger WHERE id = ?").param(ledger).query(Long.class).single();
    }

    private String fresh() throws IOException {
        String user = newUser();
        ok(get(user, "/api/accounts"));
        return user;
    }

    private long count(String sql, Object... params) {
        var statement = jdbc.sql(sql);
        for (Object param : params) {
            statement = statement.param(param);
        }
        return statement.query(Long.class).single();
    }

    private static String path(String type, long id, int seq) {
        return "/api/history/" + type + "/" + id + "/versions/" + seq;
    }

    private JsonNode preview(String user, String type, long id, int seq) throws IOException {
        return ok(post(user, path(type, id, seq) + "/restore-preview", "{}"));
    }

    private MvcTestResult restoreAt(String user, String type, long id, int seq, long at) {
        return post(user, path(type, id, seq) + "/restore", "{\"atRevision\": " + at + "}");
    }

    /** Preview, then restore at the preview's revision; the answer's counts are the preview's (they agree). */
    private JsonNode restore(String user, String type, long id, int seq) throws IOException {
        JsonNode preview = preview(user, type, id, seq);
        assertThat(preview.get("restorable").asBoolean()).isTrue();
        JsonNode result = ok(restoreAt(user, type, id, seq, preview.get("atRevision").asLong()));
        assertThat(result.get("counts")).isEqualTo(preview.get("counts"));
        assertThat(result.has("families")).isFalse();
        return result;
    }

    private JsonNode snapshotRestore(String user, long snapshot) throws IOException {
        long at = ok(post(user, "/api/snapshots/" + snapshot + "/restore-preview", "{}")).get("atRevision").asLong();
        return ok(post(user, "/api/snapshots/" + snapshot + "/restore", "{\"atRevision\": " + at + "}"));
    }

    private long snapshot(String user, String name) throws IOException {
        return body(post(user, "/api/snapshots", "{\"name\": \"" + name + "\"}"), HttpStatus.CREATED).get("id")
                .asLong();
    }

    private JsonNode editEntry(String user, JsonNode entry, String memo) throws IOException {
        return ok(put(user, "/api/entries/" + entry.get("id").asLong() + "?version=" + entry.get("version").asLong(), """
                {"kind": "EXPENSE", "entryDate": "2026-09-20", "memo": "%s", "accountId": %d,
                 "currency": "EUR", "amount": "7.25", "categoryId": %d}""".formatted(memo, accountId(user, "CASH"),
                categoryId(user, "GROCERIES"))));
    }

    private Map<RecordType, Map<Long, String>> live(long ledger) {
        Map<RecordType, Map<Long, String>> state = new EnumMap<>(RecordType.class);
        for (RecordType type : TYPES) {
            Map<Long, String> rows = new TreeMap<>();
            recordContents.loadAll(type, ledger).forEach((id, c) -> rows.put(id, Canonical.text(c)));
            state.put(type, rows);
        }
        return state;
    }

    /** The rows of every table a restore writes, for the user's ledger. */
    private Map<String, List<String>> dump(String user, long ledger) {
        Map<String, String> queries = new LinkedHashMap<>();
        for (String table : List.of("snapshot", "record_version", "restore_run", "journal_entry", "account", "category",
                "counterparty", "imported_entry_deleted")) {
            queries.put(table, "SELECT to_jsonb(t)::text FROM " + table + " t WHERE ledger_id = ? ORDER BY 1");
        }
        queries.put("restore_item", "SELECT to_jsonb(i)::text FROM restore_item i JOIN restore_run r ON r.id = i.run_id "
                + "WHERE r.ledger_id = ? ORDER BY 1");
        queries.put("posting", "SELECT to_jsonb(p)::text FROM posting p JOIN journal_entry e ON e.id = p.entry_id "
                + "WHERE e.ledger_id = ? ORDER BY 1");
        queries.put("ledger", "SELECT to_jsonb(l)::text FROM ledger l WHERE id = ?");
        Map<String, List<String>> rows = new LinkedHashMap<>();
        queries.forEach((table, sql) -> rows.put(table, jdbc.sql(sql).param(ledger).query(String.class).list()));
        rows.put("activity_event", jdbc.sql("SELECT to_jsonb(a)::text FROM activity_event a WHERE actor_sub = ? "
                + "ORDER BY id").param(user).query(String.class).list());
        return rows;
    }

    /** The marks of a record's versions on one page, as "seq op restoreArchived". */
    private List<String> marks(String user, String type, long id, int page, int size) throws IOException {
        JsonNode answer = ok(get(user, "/api/history/" + type + "/" + id + "?page=" + page + "&size=" + size));
        List<String> marks = new ArrayList<>();
        answer.get("content").forEach(v -> marks.add(v.get("seq").asInt() + " " + v.get("op").asText() + " "
                + v.get("restoreArchived").asBoolean()));
        return marks;
    }

    private boolean recordArchived(String user, String type, long id) throws IOException {
        return ok(get(user, "/api/history/" + type + "/" + id)).get("restoreArchived").asBoolean();
    }

    private List<String> reasons(JsonNode answer) {
        List<String> reasons = new ArrayList<>();
        answer.get("blockers").forEach(b -> reasons.add(b.get("reason").asText()));
        return reasons;
    }

    /** A 422 with the preview's blockers; nothing written. */
    private JsonNode refused(String user, long ledger, String type, long id, int seq, String reason) throws IOException {
        JsonNode preview = preview(user, type, id, seq);
        assertThat(preview.get("restorable").asBoolean()).isFalse();
        assertThat(reasons(preview)).contains(reason);
        Map<String, List<String>> before = dump(user, ledger);
        JsonNode problem = body(restoreAt(user, type, id, seq, preview.get("atRevision").asLong()),
                HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(problem.get("restorable").asBoolean()).isFalse();
        assertThat(reasons(problem)).isEqualTo(reasons(preview));
        assertThat(problem.get("violations")).isNotEmpty();
        assertThat(dump(user, ledger)).isEqualTo(before);
        return problem;
    }

    @Test
    void aLiveEntryIsRestoredWithItsRunItemEventAndSnapshotAndTheUndoGivesItBack() throws IOException {
        String user = fresh();
        long ledger = ledgerOf(user);
        JsonNode entry = newExpense(user, "2026-09-10", "30.00", null, "first");
        long id = entry.get("id").asLong();
        editEntry(user, entry, "second");
        Map<RecordType, Map<Long, String>> before = live(ledger);
        long targetRevision = count("SELECT revision FROM record_version WHERE ledger_id = ? AND record_type = 'ENTRY' "
                + "AND record_id = ? AND seq = 1", ledger, id);

        JsonNode result = restore(user, "ENTRY", id, 1);

        long r = result.get("revision").asLong();
        long run = result.get("runId").asLong();
        long beforeSnapshot = result.get("beforeSnapshotId").asLong();
        assertThat(result.get("counts").get("RESTORED").asInt()).isEqualTo(1);
        assertThat(revision(ledger)).isEqualTo(r);
        assertThat(jdbc.sql("SELECT memo FROM journal_entry WHERE id = ?").param(id).query(String.class).single())
                .isEqualTo("first");
        // D-1373: kind VERSION, no snapshot, the chosen version's revision, the BEFORE_RESTORE snapshot, no parent.
        assertThat(count("SELECT count(*) FROM restore_run WHERE id = ? AND ledger_id = ? AND kind = 'VERSION' "
                + "AND snapshot_id IS NULL AND target_revision = ? AND revision = ? AND before_snapshot_id = ? "
                + "AND parent_run_id IS NULL AND (counts->>'RESTORED')::int = 1", run, ledger, targetRevision, r,
                beforeSnapshot)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM restore_item i JOIN record_version w ON w.id = i.written_version_id "
                + "WHERE i.run_id = ? AND i.record_type = 'ENTRY' AND i.record_id = ? AND i.outcome = 'RESTORED' "
                + "AND w.op = 'RESTORE' AND w.seq = 3 AND w.revision = ? AND i.replaced_version_id = (SELECT id FROM "
                + "record_version WHERE ledger_id = ? AND record_type = 'ENTRY' AND record_id = ? AND seq = 2)",
                run, id, r, ledger, id)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM restore_item WHERE run_id = ?", run)).isEqualTo(1);
        // D-1237, D-1372: the personal BEFORE_RESTORE snapshot (no family ledger), named after the version.
        assertThat(jdbc.sql("SELECT name FROM snapshot WHERE id = ? AND ledger_id = ? AND kind = 'BEFORE_RESTORE'")
                .param(beforeSnapshot).param(ledger).query(String.class).single())
                .isEqualTo("Before restoring entry " + id + " version 1");
        assertThat(count("SELECT count(*) FROM snapshot_ledger WHERE snapshot_id = ?", beforeSnapshot)).isZero();
        // D-1375: one RESTORE event, no ledger id, the record as subject, its details.
        JsonNode details = Answers.json(jdbc.sql("SELECT details::text FROM activity_event WHERE actor_sub = ? "
                + "AND kind = 'RESTORE' AND ledger_id IS NULL AND subject_type = 'ENTRY' AND subject_id = ? "
                + "AND revision = ?").param(user).param(id).param(r).query(String.class).single());
        assertThat(details.get("kind").asText()).isEqualTo("VERSION");
        assertThat(details.get("runId").asLong()).isEqualTo(run);
        assertThat(details.get("beforeSnapshotId").asLong()).isEqualTo(beforeSnapshot);
        assertThat(details.get("recordType").asText()).isEqualTo("ENTRY");
        assertThat(details.get("recordId").asLong()).isEqualTo(id);
        assertThat(details.get("seq").asInt()).isEqualTo(1);
        assertThat(details.get("label").asText()).isEqualTo("entry of 2026-09-10, 30.00 EUR");
        assertThat(details.get("counts")).isEqualTo(result.get("counts"));
        assertThat(ok(get(user, "/api/reports/integrity"))).isEmpty();
        checkHistory(ledger);

        // D-1236: the version set aside is marked, on any page; the record is live.
        assertThat(marks(user, "ENTRY", id, 0, 50)).containsExactly("3 RESTORE false", "2 UPDATE true",
                "1 CREATE false");
        assertThat(marks(user, "ENTRY", id, 1, 1)).containsExactly("2 UPDATE true");
        assertThat(recordArchived(user, "ENTRY", id)).isFalse();

        // The undo: the BEFORE_RESTORE snapshot restored gives back the live state.
        snapshotRestore(user, beforeSnapshot);
        assertThat(live(ledger)).isEqualTo(before);
        checkHistory(ledger);
    }

    @Test
    void aDeletedEntryReturnsAndADeleteVersionRemovesItAgain() throws IOException {
        String user = fresh();
        long ledger = ledgerOf(user);
        JsonNode entry = newExpense(user, "2026-09-10", "5.00", null, "gone");
        long id = entry.get("id").asLong();
        assertThat(delete(user, "/api/entries/" + id + "?version=" + entry.get("version").asLong()))
                .hasStatus(HttpStatus.NO_CONTENT);

        JsonNode returned = restore(user, "ENTRY", id, 1);

        assertThat(returned.get("counts").get("RETURNED").asInt()).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM journal_entry WHERE id = ? AND ledger_id = ?", id, ledger)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM restore_item WHERE run_id = ? AND outcome = 'RETURNED'",
                returned.get("runId").asLong())).isEqualTo(1);
        assertThat(marks(user, "ENTRY", id, 0, 50)).containsExactly("3 RESTORE false", "2 DELETE true",
                "1 CREATE false");

        // D-1376: restoring the DELETE version removes the live record; again, it is already gone (UNCHANGED).
        JsonNode deleted = restore(user, "ENTRY", id, 2);
        assertThat(deleted.get("counts").get("DELETED").asInt()).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM journal_entry WHERE id = ?", id)).isZero();
        assertThat(jdbc.sql("SELECT details->>'label' FROM activity_event WHERE actor_sub = ? AND kind = 'RESTORE' "
                + "AND (details->>'runId')::bigint = ?").param(user).param(deleted.get("runId").asLong())
                .query(String.class).single()).isEqualTo("entry of 2026-09-10, 5.00 EUR");
        JsonNode again = restore(user, "ENTRY", id, 2);
        assertThat(again.get("counts").get("UNCHANGED").asInt()).isEqualTo(1);
        checkHistory(ledger);
    }

    @Test
    void aVersionRestoreThatChangesNothingStillRunsInFull() throws IOException {
        String user = fresh();
        long ledger = ledgerOf(user);
        long id = newExpense(user, "2026-09-10", "5.00", null, "same").get("id").asLong();
        long at = revision(ledger);

        JsonNode result = restore(user, "ENTRY", id, 1);

        assertThat(result.get("counts").get("UNCHANGED").asInt()).isEqualTo(1);
        assertThat(result.get("revision").asLong()).isEqualTo(at + 1);
        assertThat(count("SELECT count(*) FROM restore_run WHERE id = ?", result.get("runId").asLong())).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM restore_item WHERE run_id = ?", result.get("runId").asLong())).isZero();
        assertThat(count("SELECT count(*) FROM snapshot WHERE id = ?", result.get("beforeSnapshotId").asLong()))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM activity_event WHERE actor_sub = ? AND kind = 'RESTORE'", user))
                .isEqualTo(1);
    }

    @Test
    void aReferenceRecordIsRestoredLiveAndAfterARestoreArchivedIt() throws IOException {
        String user = fresh();
        long ledger = ledgerOf(user);
        long account = body(post(user, "/api/accounts", """
                {"code": "SAVINGS", "name": "Savings", "type": "ASSET", "defaultCurrency": "EUR"}"""),
                HttpStatus.CREATED).get("id").asLong();
        ok(patch(user, "/api/accounts/" + account, "{\"name\": \"Savings renamed\"}"));

        JsonNode renamed = restore(user, "ACCOUNT", account, 1);

        assertThat(renamed.get("counts").get("RESTORED").asInt()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT name FROM account WHERE id = ?").param(account).query(String.class).single())
                .isEqualTo("Savings");
        assertThat(jdbc.sql("SELECT details->>'label' FROM activity_event WHERE actor_sub = ? AND kind = 'RESTORE' "
                + "AND subject_id = ?").param(user).param(account).query(String.class).single())
                .isEqualTo("account Savings");

        // A counterparty made after a snapshot: the snapshot's restore archives it; restoring its version returns it.
        long snapshot = snapshot(user, "Before the shop");
        long shop = newCounterparty(user, "Shop");
        ok(patch(user, "/api/counterparties/" + shop, "{\"name\": \"Shop two\"}"));
        snapshotRestore(user, snapshot);
        assertThat(count("SELECT count(*) FROM counterparty WHERE id = ?", shop)).isZero();
        assertThat(recordArchived(user, "COUNTERPARTY", shop)).isTrue();
        assertThat(marks(user, "COUNTERPARTY", shop, 0, 50)).containsExactly("3 ARCHIVE true", "2 UPDATE false",
                "1 CREATE false");

        JsonNode back = restore(user, "COUNTERPARTY", shop, 1);

        assertThat(back.get("counts").get("RETURNED").asInt()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT name FROM counterparty WHERE id = ? AND ledger_id = ?").param(shop).param(ledger)
                .query(String.class).single()).isEqualTo("Shop");
        assertThat(recordArchived(user, "COUNTERPARTY", shop)).isFalse();
        // The RESTORE copies version 1: version 2 (and the ARCHIVE) lie between and are set aside.
        assertThat(marks(user, "COUNTERPARTY", shop, 0, 50)).containsExactly("4 RESTORE false", "3 ARCHIVE true",
                "2 UPDATE true", "1 CREATE false");
        checkHistory(ledger);
    }

    @Test
    void aSnapshotRestoreMarksTheVersionsAfterItsTarget() throws IOException {
        String user = fresh();
        JsonNode entry = newExpense(user, "2026-09-10", "5.00", null, "one");
        long id = entry.get("id").asLong();
        long snapshot = snapshot(user, "S");
        JsonNode two = editEntry(user, entry, "two");
        editEntry(user, two, "three");

        snapshotRestore(user, snapshot);

        assertThat(marks(user, "ENTRY", id, 0, 50)).containsExactly("4 RESTORE false", "3 UPDATE true",
                "2 UPDATE true", "1 CREATE false");
        assertThat(marks(user, "ENTRY", id, 1, 2)).containsExactly("2 UPDATE true", "1 CREATE false");
        assertThat(recordArchived(user, "ENTRY", id)).isFalse();
    }

    @Test
    void aStaleRevisionAndAMissingOneWriteNothing() throws IOException {
        String user = fresh();
        long ledger = ledgerOf(user);
        JsonNode entry = newExpense(user, "2026-09-10", "5.00", null, "one");
        long id = entry.get("id").asLong();
        editEntry(user, entry, "two");
        long at = preview(user, "ENTRY", id, 1).get("atRevision").asLong();
        newCounterparty(user, "After the preview");
        Map<String, List<String>> before = dump(user, ledger);

        JsonNode stale = body(restoreAt(user, "ENTRY", id, 1, at), HttpStatus.CONFLICT);
        assertThat(stale.get("code").asText()).isEqualTo("RESTORE_STALE");
        JsonNode missing = body(post(user, path("ENTRY", id, 1) + "/restore", "{}"), HttpStatus.BAD_REQUEST);
        assertThat(missing.get("code").asText()).isEqualTo("AT_REVISION_MISSING");
        assertThat(post(user, path("ENTRY", id, 1) + "/restore", null)).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(dump(user, ledger)).isEqualTo(before);
    }

    @Test
    void unknownVersionsOtherUsersRecordsAndOtherTypesAreRefused() throws IOException {
        String user = fresh();
        long ledger = ledgerOf(user);
        long id = newExpense(user, "2026-09-10", "5.00", null, "one").get("id").asLong();
        String other = fresh();
        Map<String, List<String>> before = dump(user, ledger);

        // D-1371: the 404 comes before the stale check and before the missing revision.
        assertThat(restoreAt(user, "ENTRY", id, 9, revision(ledger))).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(restoreAt(other, "ENTRY", id, 1, revision(ledgerOf(other)))).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(restoreAt(other, "ENTRY", id, 1, -5)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(post(other, path("ENTRY", id, 1) + "/restore", "{}")).hasStatus(HttpStatus.NOT_FOUND);
        // Part d-2 (D-1385): a family record not in one of his budgets answers as missing.
        assertThat(restoreAt(user, "FAMILY_RECORD", id, 1, 0)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(body(restoreAt(user, "FAMILY_CATEGORY", id, 1, 0), HttpStatus.CONFLICT).get("code").asText())
                .isEqualTo("FAMILY_SNAPSHOTS_UNSUPPORTED");
        assertThat(body(restoreAt(user, "WIDGET", id, 1, 0), HttpStatus.BAD_REQUEST).get("code").asText())
                .isEqualTo("RECORD_TYPE_UNKNOWN");

        assertThat(dump(user, ledger)).isEqualTo(before);
    }

    @Test
    void aMissingReferenceBlocksTheRestore() throws IOException {
        String user = fresh();
        long ledger = ledgerOf(user);
        long account = body(post(user, "/api/accounts", """
                {"code": "ARCHIVED_LATER", "name": "Later", "type": "ASSET", "defaultCurrency": "EUR"}"""),
                HttpStatus.CREATED).get("id").asLong();
        JsonNode entry = newEntry(user, """
                {"kind": "EXPENSE", "entryDate": "2026-09-10", "memo": "uses later", "accountId": %d,
                 "currency": "EUR", "amount": "5.00", "categoryId": %d}""".formatted(account,
                categoryId(user, "GROCERIES")));
        editEntry(user, entry, "moved");
        ok(patch(user, "/api/accounts/" + account, "{\"archived\": true}"));

        JsonNode problem = refused(user, ledger, "ENTRY", entry.get("id").asLong(), 1, "REFERENCE_MISSING");

        assertThat(problem.get("blockers").get(0).get("recordId").asLong()).isEqualTo(account);
    }

    @Test
    void aKeyCollisionBlocksTheRestore() throws IOException {
        String user = fresh();
        long first = newCounterparty(user, "Shop");
        ok(patch(user, "/api/counterparties/" + first, "{\"name\": \"Other\"}"));
        newCounterparty(user, "Shop");

        refused(user, ledgerOf(user), "COUNTERPARTY", first, 1, "KEY_COLLISION");
    }

    @Test
    void anEntryAFamilyBudgetPostedBlocksTheRestore() throws IOException {
        long ledger = ledgerOf(alice);
        JsonNode entry = newExpense(alice, "2026-09-10", "5.00", null, "guarded");
        long id = entry.get("id").asLong();
        editEntry(alice, entry, "changed");
        rawSql("DO $$ BEGIN PERFORM set_config('app.writer', 'family-posting', true); "
                + "INSERT INTO family_entry_link (entry_id, family_ledger_id, member_id, link_type, system_owned) "
                + "VALUES (" + id + ", " + family + ", " + mum + ", 'CORRECTION', true); END $$");

        JsonNode problem = refused(alice, ledger, "ENTRY", id, 1, "FAMILY_GUARDED");

        assertThat(problem.get("blockers").get(0).get("recordId").asLong()).isEqualTo(id);
    }

    /** A versioned writer that changes what no endpoint changes (D-1379's case), as the swap test of 2b does. */
    private void versionedUpdate(long ledger, RecordType type, long id, String sql) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            history.lockLedger(ledger);
            jdbc.sql(sql).param(id).update();
            history.changed(ledger, type, id);
        });
    }

    @Test
    void anAccountVersionThatItsPostingsWouldBreakIsBlocked() throws IOException {
        String user = fresh();
        long ledger = ledgerOf(user);
        long account = body(post(user, "/api/accounts", """
                {"code": "WALLET2", "name": "Wallet", "type": "ASSET", "defaultCurrency": "EUR"}"""),
                HttpStatus.CREATED).get("id").asLong();
        versionedUpdate(ledger, RecordType.ACCOUNT, account, "UPDATE account SET requires_counterparty = true WHERE id = ?");
        versionedUpdate(ledger, RecordType.ACCOUNT, account, "UPDATE account SET requires_counterparty = false WHERE id = ?");
        newEntry(user, """
                {"kind": "EXPENSE", "entryDate": "2026-09-10", "memo": "no counterparty", "accountId": %d,
                 "currency": "EUR", "amount": "5.00", "categoryId": %d}""".formatted(account,
                categoryId(user, "GROCERIES")));

        JsonNode problem = refused(user, ledger, "ACCOUNT", account, 2, "INVALID_TARGET");

        assertThat(problem.get("blockers").get(0).get("recordType").asText()).isEqualTo("ACCOUNT");
        assertThat(problem.get("blockers").get(0).get("recordId").asLong()).isEqualTo(account);
        assertThat(problem.get("blockers").get(0).get("message").asText()).contains("account " + account)
                .contains("without a counterparty");
    }

    @Test
    void aCategoryVersionOfAnotherTypeThatItsEntriesWouldBreakIsBlocked() throws IOException {
        String user = fresh();
        long ledger = ledgerOf(user);
        long category = body(post(user, "/api/categories", """
                {"code": "FLIP", "name": "Flip", "type": "EXPENSE"}"""), HttpStatus.CREATED).get("id").asLong();
        versionedUpdate(ledger, RecordType.CATEGORY, category, "UPDATE category SET type = 'INCOME' WHERE id = ?");
        versionedUpdate(ledger, RecordType.CATEGORY, category, "UPDATE category SET type = 'EXPENSE' WHERE id = ?");
        newEntry(user, """
                {"kind": "EXPENSE", "entryDate": "2026-09-10", "memo": "flip", "accountId": %d,
                 "currency": "EUR", "amount": "5.00", "categoryId": %d}""".formatted(accountId(user, "CASH"),
                category));

        JsonNode problem = refused(user, ledger, "CATEGORY", category, 2, "INVALID_TARGET");

        assertThat(problem.get("blockers").get(0).get("recordId").asLong()).isEqualTo(category);
    }

    /** An entry with no kind (journal_entry.kind is nullable), written by a versioned writer. */
    private long entryWithoutKind(String user, long ledger, Long category) throws IOException {
        long id = newEntry(user, """
                {"kind": "EXPENSE", "entryDate": "2026-09-10", "memo": "no kind", "accountId": %d,
                 "currency": "EUR", "amount": "5.00", "categoryId": %d}""".formatted(accountId(user, "CASH"),
                category == null ? categoryId(user, "GROCERIES") : category)).get("id").asLong();
        versionedUpdate(ledger, RecordType.ENTRY, id,
                "UPDATE journal_entry SET kind = NULL, version = version + 1 WHERE id = ?");
        return id;
    }

    @Test
    void aCategoryTypeRestoreSkipsAnEntryWithNoKind() throws IOException {
        String user = fresh();
        long ledger = ledgerOf(user);
        long category = body(post(user, "/api/categories", """
                {"code": "FLIP", "name": "Flip", "type": "EXPENSE"}"""), HttpStatus.CREATED).get("id").asLong();
        versionedUpdate(ledger, RecordType.CATEGORY, category, "UPDATE category SET type = 'INCOME' WHERE id = ?");
        versionedUpdate(ledger, RecordType.CATEGORY, category, "UPDATE category SET type = 'EXPENSE' WHERE id = ?");
        entryWithoutKind(user, ledger, category);

        JsonNode result = restore(user, "CATEGORY", category, 2);

        assertThat(result.get("counts").get("RESTORED").asInt()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT type FROM category WHERE id = ?").param(category).query(String.class).single())
                .isEqualTo("INCOME");
        checkHistory(ledger);
    }

    @Test
    void anEntryVersionWithNoKindIsRestoredByVersionAndBySnapshot() throws IOException {
        String user = fresh();
        long ledger = ledgerOf(user);
        long id = entryWithoutKind(user, ledger, null);
        long snapshot = snapshot(user, "No kind");
        versionedUpdate(ledger, RecordType.ENTRY, id,
                "UPDATE journal_entry SET kind = 'EXPENSE', memo = 'kind again', version = version + 1 WHERE id = ?");

        JsonNode byVersion = restore(user, "ENTRY", id, 2);

        assertThat(byVersion.get("counts").get("RESTORED").asInt()).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM journal_entry WHERE id = ? AND kind IS NULL AND memo = 'no kind'", id))
                .isEqualTo(1);
        versionedUpdate(ledger, RecordType.ENTRY, id,
                "UPDATE journal_entry SET kind = 'EXPENSE', memo = 'kind again', version = version + 1 WHERE id = ?");

        JsonNode bySnapshot = snapshotRestore(user, snapshot);

        assertThat(bySnapshot.get("counts").get("RESTORED").asInt()).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM journal_entry WHERE id = ? AND kind IS NULL", id)).isEqualTo(1);
        checkHistory(ledger);
    }

    private long deletedRows(long ledger) {
        return count("SELECT count(*) FROM imported_entry_deleted WHERE ledger_id = ?", ledger);
    }

    @Test
    void aReturnedImportedEntryIsStampedAndForgetsItsDeletion() throws IOException {
        String user = fresh();
        long ledger = ledgerOf(user);
        assertThat(importWorkbook(user, personalRows(), "false")).hasStatus(HttpStatus.OK);
        long id = jdbc.sql("SELECT min(id) FROM journal_entry WHERE ledger_id = ? AND import_hash IS NOT NULL")
                .param(ledger).query(Long.class).single();
        long version = count("SELECT version FROM journal_entry WHERE id = ?", id);
        assertThat(delete(user, "/api/entries/" + id + "?version=" + version)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(deletedRows(ledger)).isEqualTo(1);
        int live = (int) count("SELECT max(seq) FROM record_version WHERE ledger_id = ? AND record_type = 'ENTRY' "
                + "AND record_id = ? AND op <> 'DELETE'", ledger, id);

        JsonNode result = restore(user, "ENTRY", id, live);

        assertThat(result.get("counts").get("RETURNED").asInt()).isEqualTo(1);
        assertThat(deletedRows(ledger)).isZero();
        assertThat(jdbc.sql("SELECT import_hash FROM journal_entry WHERE id = ?").param(id).query(String.class).single())
                .isEqualTo(RestoreService.RESTORED_IMPORT_HASH);
        assertThat(count("SELECT import_version FROM journal_entry WHERE id = ?", id))
                .isEqualTo(count("SELECT version FROM journal_entry WHERE id = ?", id));
        checkHistory(ledger);
    }

    @Test
    void aRestoredImportedEntryKeepsItsHashAndTakesTheStamp() throws IOException {
        String user = fresh();
        long ledger = ledgerOf(user);
        assertThat(importWorkbook(user, personalRows(), "false")).hasStatus(HttpStatus.OK);
        long id = jdbc.sql("SELECT min(id) FROM journal_entry WHERE ledger_id = ? AND import_hash IS NOT NULL")
                .param(ledger).query(Long.class).single();
        String hash = jdbc.sql("SELECT import_hash FROM journal_entry WHERE id = ?").param(id).query(String.class)
                .single();
        int imported = (int) count("SELECT max(seq) FROM record_version WHERE ledger_id = ? AND record_type = 'ENTRY' "
                + "AND record_id = ?", ledger, id);
        versionedUpdate(ledger, RecordType.ENTRY, id,
                "UPDATE journal_entry SET memo = 'edited in the app', version = version + 1 WHERE id = ?");

        JsonNode result = restore(user, "ENTRY", id, imported);

        assertThat(result.get("counts").get("RESTORED").asInt()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT import_hash FROM journal_entry WHERE id = ?").param(id).query(String.class).single())
                .isEqualTo(hash);
        assertThat(count("SELECT import_version FROM journal_entry WHERE id = ?", id))
                .isEqualTo(count("SELECT version FROM journal_entry WHERE id = ?", id));
        checkHistory(ledger);
    }

    @Test
    void aFailureInTheMiddleRollsEverythingBack() throws IOException {
        String user = fresh();
        long ledger = ledgerOf(user);
        JsonNode entry = newExpense(user, "2026-09-10", "5.00", null, "one");
        long id = entry.get("id").asLong();
        editEntry(user, entry, "two");
        long at = preview(user, "ENTRY", id, 1).get("atRevision").asLong();
        Map<String, List<String>> before = dump(user, ledger);
        restoring.stepHook(step -> {
            if (step.startsWith("entry:")) {
                throw new IllegalStateException("forced failure after " + step);
            }
        });

        assertThat(restoreAt(user, "ENTRY", id, 1, at)).hasStatus(HttpStatus.INTERNAL_SERVER_ERROR);

        assertThat(dump(user, ledger)).isEqualTo(before);
    }

    @Test
    void deletingAllMyDataAfterAVersionRestoreSucceeds() throws IOException {
        String user = fresh();
        long ledger = ledgerOf(user);
        JsonNode entry = newExpense(user, "2026-09-10", "5.00", null, "one");
        editEntry(user, entry, "two");
        long run = restore(user, "ENTRY", entry.get("id").asLong(), 1).get("runId").asLong();
        assertThat(count("SELECT count(*) FROM activity_event WHERE actor_sub = ? AND kind = 'RESTORE' "
                + "AND details->>'label' IS NOT NULL", user)).isEqualTo(1);

        assertThat(delete(user, "/api/me/data")).hasStatus(HttpStatus.NO_CONTENT);

        // The event with the label (amounts, names) goes with the user: erasure deletes events by actor_sub.
        assertThat(count("SELECT count(*) FROM activity_event WHERE actor_sub = ?", user)).isZero();

        assertThat(count("SELECT count(*) FROM snapshot WHERE ledger_id = ?", ledger)).isZero();
        assertThat(count("SELECT count(*) FROM restore_run WHERE ledger_id = ?", ledger)).isZero();
        assertThat(count("SELECT count(*) FROM restore_item WHERE run_id = ?", run)).isZero();
    }

    private JsonNode archived(String user, String query) throws IOException {
        return ok(get(user, "/api/history/archived" + query));
    }

    private static List<String> archivedItems(JsonNode page) {
        List<String> items = new ArrayList<>();
        page.get("content").forEach(i -> items.add(i.get("type").asText() + " " + i.get("id").asLong() + " "
                + i.get("label").asText()));
        return items;
    }

    @Test
    void theArchivedListPagesFiltersAndForgetsWhatComesBack() throws IOException {
        String user = fresh();
        long snapshot = snapshot(user, "Before");
        long shop = newCounterparty(user, "Shop");
        long account = body(post(user, "/api/accounts", """
                {"code": "LATER", "name": "Later", "type": "ASSET", "defaultCurrency": "EUR"}"""),
                HttpStatus.CREATED).get("id").asLong();
        long entry = newExpense(user, "2026-09-12", "8.00", null, "a memo never shown").get("id").asLong();
        long r = snapshotRestore(user, snapshot).get("revision").asLong();

        JsonNode all = archived(user, "");
        // One restore: one time; then the version id, newest first (accounts are written after entries are removed).
        assertThat(archivedItems(all)).containsExactly("ACCOUNT " + account + " account Later",
                "COUNTERPARTY " + shop + " counterparty Shop", "ENTRY " + entry + " entry of 2026-09-12, 8.00 EUR");
        assertThat(all.get("total").asLong()).isEqualTo(3);
        assertThat(all.get("size").asInt()).isEqualTo(50);
        all.get("content").forEach(i -> assertThat(i.get("revision").asLong()).isEqualTo(r));
        assertThat(all.get("content").get(2).get("seq").asInt()).isEqualTo(2);
        all.get("content").forEach(i -> assertThat(i.get("op").asText()).isEqualTo("ARCHIVE"));
        all.get("content").forEach(i -> assertThat(i.get("byRestore").asBoolean()).isTrue());
        assertThat(all.get("content").get(2).get("restoreSeq").asInt()).isEqualTo(1);
        assertThat(Answers.mentions(all, "a memo never shown")).isFalse();

        JsonNode first = archived(user, "?size=2");
        assertThat(archivedItems(first)).hasSize(2);
        assertThat(first.get("totalPages").asInt()).isEqualTo(2);
        assertThat(archivedItems(archived(user, "?size=2&page=1"))).containsExactly(
                "ENTRY " + entry + " entry of 2026-09-12, 8.00 EUR");
        assertThat(archivedItems(archived(user, "?type=COUNTERPARTY"))).containsExactly(
                "COUNTERPARTY " + shop + " counterparty Shop");

        // Part d-2 (D-1390): family records are listed too (none here); a family category is refused.
        assertThat(archivedItems(archived(user, "?type=FAMILY_RECORD"))).isEmpty();
        assertThat(body(get(user, "/api/history/archived?type=FAMILY_CATEGORY"), HttpStatus.BAD_REQUEST).get("code")
                .asText()).isEqualTo("RECORD_TYPE_UNSUPPORTED");
        assertThat(body(get(user, "/api/history/archived?type=WIDGET"), HttpStatus.BAD_REQUEST).get("code").asText())
                .isEqualTo("RECORD_TYPE_UNKNOWN");
        assertThat(get(user, "/api/history/archived?size=201")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(get(user, "/api/history/archived?size=0")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(get(user, "/api/history/archived?page=-1")).hasStatus(HttpStatus.BAD_REQUEST);

        // Another user sees none of it.
        assertThat(archived(fresh(), "").get("total").asLong()).isZero();

        // The shop brought back by its version leaves the list.
        restore(user, "COUNTERPARTY", shop, 1);
        assertThat(archivedItems(archived(user, ""))).containsExactly("ACCOUNT " + account + " account Later",
                "ENTRY " + entry + " entry of 2026-09-12, 8.00 EUR");
    }

    private static JsonNode item(JsonNode page, String type, long id) {
        for (JsonNode i : page.get("content")) {
            if (i.get("type").asText().equals(type) && i.get("id").asLong() == id) {
                return i;
            }
        }
        return null;
    }

    /** D-1531: an entry its user deleted is listed (op DELETE, the version to restore to), comes back, leaves the list. */
    @Test
    void aDeletedEntryIsListedRestoredByItsVersionAndLeavesTheList() throws IOException {
        String user = fresh();
        JsonNode entry = newExpense(user, "2026-09-10", "5.00", null, "one");
        long id = entry.get("id").asLong();
        JsonNode edited = editEntry(user, entry, "two");
        assertThat(delete(user, "/api/entries/" + id + "?version=" + edited.get("version").asLong()))
                .hasStatus(HttpStatus.NO_CONTENT);

        JsonNode listed = item(archived(user, "?type=ENTRY"), "ENTRY", id);
        assertThat(listed).isNotNull();
        assertThat(listed.get("op").asText()).isEqualTo("DELETE");
        assertThat(listed.get("byRestore").asBoolean()).isFalse();
        assertThat(listed.get("seq").asInt()).isEqualTo(3);
        assertThat(listed.get("restoreSeq").asInt()).isEqualTo(2);
        assertThat(listed.has("imported")).isFalse();
        assertThat(listed.has("ledgerId")).isFalse();
        assertThat(listed.get("label").asText()).isEqualTo("entry of 2026-09-20, 7.25 EUR");
        // Another user sees nothing of it.
        String other = fresh();
        assertThat(archived(other, "").get("total").asLong()).isZero();
        assertThat(post(other, path("ENTRY", id, 2) + "/restore-preview", "{}")).hasStatus(HttpStatus.NOT_FOUND);

        JsonNode result = restore(user, "ENTRY", id, listed.get("restoreSeq").asInt());

        assertThat(result.get("counts").get("RETURNED").asInt()).isOne();
        assertThat(ok(get(user, "/api/entries/" + id)).get("memo").asText()).isEqualTo("two");
        assertThat(item(archived(user, ""), "ENTRY", id)).isNull();
    }

    /** D-1531: the system's own deletes, such as a starter category merged into a new family budget's, aren't listed. */
    @Test
    void aCategoryMergedIntoANewFamilyBudgetIsNotListed() throws IOException {
        String user = fresh();
        newExpense(user, "2026-09-02", "12.50", null, "Market");
        newFamily(user, """
                {"name": "Home", "baseCurrency": "EUR", "displayName": "Me", "startDate": "2026-09-01",
                 "categoryIds": [%d]}""".formatted(categoryId(user, "GROCERIES")));
        assertThat(count("SELECT count(*) FROM record_version WHERE ledger_id = ? AND record_type = 'CATEGORY' "
                + "AND op = 'DELETE' AND cause = 'MERGE'", ledgerOf(user))).as("the merge's DELETE versions").isPositive();

        assertThat(archived(user, "").get("total").asLong()).isZero();
    }

    /** D-1532: a deleted entry that came from the Excel import is marked imported. */
    @Test
    void aDeletedImportedEntryIsMarkedImported() throws IOException {
        String user = fresh();
        long ledger = ledgerOf(user);
        assertThat(importWorkbook(user, personalRows(), "false")).hasStatus(HttpStatus.OK);
        long id = jdbc.sql("SELECT min(id) FROM journal_entry WHERE ledger_id = ? AND external_ref LIKE 'xls:%'")
                .param(ledger).query(Long.class).single();
        long version = ok(get(user, "/api/entries/" + id)).get("version").asLong();
        assertThat(delete(user, "/api/entries/" + id + "?version=" + version)).hasStatus(HttpStatus.NO_CONTENT);

        JsonNode listed = item(archived(user, "?type=ENTRY"), "ENTRY", id);
        assertThat(listed).isNotNull();
        assertThat(listed.get("op").asText()).isEqualTo("DELETE");
        assertThat(listed.get("imported").asBoolean()).isTrue();
    }

    @Test
    void anEntrysLabelSumsItsPositiveAmountsPerCurrencyWithoutRounding() {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("date", "2026-09-10");
        entry.put("memo", "private");
        entry.put("postings", List.of(
                Map.of("currency", "USD", "amount", new BigDecimal("1.2345")),
                Map.of("currency", "USD", "amount", "-1.2345"),
                Map.of("currency", "EUR", "amount", "10"),
                Map.of("currency", "EUR", "amount", "20.5000"),
                Map.of("currency", "EUR", "amount", "-30.5")));
        assertThat(RecordLabel.of(RecordType.ENTRY, entry)).isEqualTo("entry of 2026-09-10, 30.50 EUR + 1.2345 USD");
        assertThat(RecordLabel.of(RecordType.CATEGORY, Map.of("name", "Books"))).isEqualTo("category Books");
        assertThat(RecordLabel.of(RecordType.ENTRY, Map.of("date", "2026-09-10"))).isEqualTo("entry of 2026-09-10");
    }
}
