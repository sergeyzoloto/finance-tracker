package com.example.financetracker.ledger.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.example.financetracker.ledger.history.Canonical;
import com.example.financetracker.ledger.history.RecordType;
import com.example.financetracker.ledger.history.RestoreService;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * HIST-4 part d-2 through the API (ADR 0006, 15.15; D-1330, D-1385 to D-1390): restoring one family record to one of
 * its versions, with the preview and the write of a book restore's family part. Each outcome (RESTORED, RETURNED,
 * DELETED, ARCHIVED, UNCHANGED) as the preview said, every member's books, "paid later" for him and another member, the
 * runs, items, events, notifications, the BEFORE_RESTORE snapshot of both ledgers and the undo through it, the stale
 * checks, the blockers (another member's or nobody's version after the chosen one, a missing category, a member who is
 * FORMER) writing nothing, a restorer who left the budget, the import columns, the restoreArchived marks and the family
 * part of the archived list. {@link FamilyVersionRestoreAcceptingApiTests} runs them with acceptance on.
 */
class FamilyVersionRestoreApiTests extends FamilyApiTest {

    /** With acceptance on, the member accepts what is pending for him; off, nothing to do. */
    void catchUp(String user) throws IOException {
        // Acceptance off: nothing is ever pending.
    }

    boolean accepting() {
        return false;
    }

    void othersAccept() throws IOException {
        if (accepting()) {
            ok(post(bob, uri + "/accept", "{}"));
        }
    }

    // --- Helpers ---

    long personalLedger(String user) {
        return jdbc.sql("SELECT ledger_id FROM ledger_member WHERE user_sub = ? AND ledger_type = 'PERSONAL'")
                .param(user).query(Long.class).single();
    }

    long revision(long ledger) {
        return jdbc.sql("SELECT revision FROM ledger WHERE id = ?").param(ledger).query(Long.class).single();
    }

    long count(String sql, Object... params) {
        var statement = jdbc.sql(sql);
        for (Object param : params) {
            statement = statement.param(param);
        }
        return statement.query(Long.class).single();
    }

    int latestSeq(long record) {
        return Math.toIntExact(count("SELECT max(seq) FROM record_version WHERE ledger_id = ? "
                + "AND record_type = 'FAMILY_RECORD' AND record_id = ?", family, record));
    }

    String path(long record, int seq) {
        return "/api/history/FAMILY_RECORD/" + record + "/versions/" + seq;
    }

    JsonNode preview(String user, long record, int seq) throws IOException {
        return ok(post(user, path(record, seq) + "/restore-preview", "{}"));
    }

    MvcTestResult restoreWith(String user, long record, int seq, String body) {
        return post(user, path(record, seq) + "/restore", body);
    }

    record Done(JsonNode preview, JsonNode result) {
    }

    Done restore(String user, long record, int seq) throws IOException {
        JsonNode preview = preview(user, record, seq);
        assertThat(blockers(preview)).as("the preview's blockers").isEmpty();
        return new Done(preview, ok(restoreWith(user, record, seq, FamilyRestoreApplyApiTests.at(preview))));
    }

    static List<String> blockers(JsonNode preview) {
        return FamilyRestoreApplyApiTests.blockers(preview);
    }

    /** The budget's counts in the preview, the outcomes that are not 0, as "OUTCOME n". */
    static List<String> counts(JsonNode counts) {
        List<String> list = new ArrayList<>();
        counts.properties().forEach(e -> {
            if (e.getValue().asInt() != 0) {
                list.add(e.getKey() + " " + e.getValue().asInt());
            }
        });
        return list;
    }

    JsonNode record(String user, String date, long category, String amount, long payer, String payment)
            throws IOException {
        return created(post(user, uri + "/records", expense(date, category, amount, payer, payment)));
    }

    JsonNode edit(String user, long id, String change) throws IOException {
        long version = ok(get(user, uri + "/records/" + id)).get("version").asLong();
        return ok(patch(user, uri + "/records/" + id + "?version=" + version, change));
    }

    void remove(String user, long id) throws IOException {
        long version = ok(get(user, uri + "/records/" + id)).get("version").asLong();
        assertThat(delete(user, uri + "/records/" + id + "?version=" + version)).hasStatus(HttpStatus.NO_CONTENT);
    }

    String cash(String user) throws IOException {
        return "\"paymentAccountId\": " + accountId(user, "CASH") + ",";
    }

    Map<String, Object> content(long id) {
        return new LinkedHashMap<>(recordContents.load(RecordType.FAMILY_RECORD, family, id).orElseThrow());
    }

    /** A version written with plain SQL at the budget's revision now, by {@code actor} (null: a SYSTEM version). */
    void seed(long id, Map<String, Object> content, Long actor) {
        String text = Canonical.text(content);
        jdbc.sql("""
                INSERT INTO record_version (ledger_id, record_type, record_id, seq, revision, op, content, content_hash,
                                            content_ver, actor_kind, actor_member, cause)
                VALUES (?, 'FAMILY_RECORD', ?, (SELECT coalesce(max(seq), 0) + 1 FROM record_version
                                                WHERE ledger_id = ? AND record_type = 'FAMILY_RECORD' AND record_id = ?),
                        (SELECT revision FROM ledger WHERE id = ?), 'UPDATE', CAST(? AS jsonb),
                        sha256(convert_to(?, 'UTF8')), 1, ?, ?, ?)""")
                .param(family).param(id).param(family).param(id).param(family).param(text).param(text)
                .param(actor == null ? "SYSTEM" : "USER").param(actor).param(actor == null ? "BASELINE" : "EDIT")
                .update();
        stampCounters(family, id);
    }

    /** The budget's records, each as its canonical content. */
    Map<String, String> familyState() {
        Map<String, String> state = new TreeMap<>();
        jdbc.sql("SELECT id FROM family_record WHERE ledger_id = ?").param(family).query(Long.class).list()
                .forEach(id -> state.put("FAMILY_RECORD " + id, Canonical.text(content(id))));
        return state;
    }

    List<String> books(String user) throws IOException {
        List<String> entries = new ArrayList<>(postedEntries(user));
        entries.sort(null);
        return entries;
    }

    List<String> rows(long record) {
        List<String> rows = new ArrayList<>(jdbc.sql("SELECT to_jsonb(r)::text FROM family_record r WHERE id = ?")
                .param(record).query(String.class).list());
        rows.addAll(jdbc.sql("SELECT to_jsonb(s)::text FROM family_share s WHERE record_id = ? ORDER BY member_id")
                .param(record).query(String.class).list());
        return rows;
    }

    /** What a refused restore must leave alone: the versions, snapshots, runs, records and the revisions. */
    Map<String, Long> state() {
        Map<String, Long> state = new TreeMap<>();
        for (String table : List.of("record_version", "snapshot", "restore_run", "family_record")) {
            state.put(table, count("SELECT count(*) FROM " + table + " WHERE ledger_id IN (?, ?)",
                    personalLedger(alice), family));
        }
        state.put("revisions", revision(family) + revision(personalLedger(alice)));
        return state;
    }

    void everyLedgerIsWhole(String... users) throws IOException {
        for (String user : users) {
            assertThat(ok(get(user, "/api/reports/integrity"))).as("integrity of %s", user).isEmpty();
            checkPersonalHistory(user);
        }
        checkHistory(family);
    }

    JsonNode history(String user, long id) throws IOException {
        return ok(get(user, "/api/history/FAMILY_RECORD/" + id));
    }

    /** The marks of a record's versions, as "seq op restoreArchived". */
    List<String> marks(String user, long id) throws IOException {
        List<String> marks = new ArrayList<>();
        history(user, id).get("content").forEach(v -> marks.add(v.get("seq").asInt() + " " + v.get("op").asText()
                + " " + v.get("restoreArchived").asBoolean()));
        return marks;
    }

    // --- The outcomes ---

    @Test
    void aRestoredRecordIsWrittenAsThePreviewSaidAndTheUndoGivesItBack() throws IOException {
        long id = record(alice, "2026-09-10", groceries, "30", kid, "").get("id").asLong();
        long v1 = count("SELECT revision FROM record_version WHERE ledger_id = ? AND record_type = 'FAMILY_RECORD' "
                + "AND record_id = ? AND seq = 1", family, id);
        edit(alice, id, """
                {"comment": "after", "amount": "31"}""");
        catchUp(bob);
        Map<String, String> before = familyState();
        List<String> aliceBefore = books(alice);
        List<String> bobBefore = books(bob);
        long personal = personalLedger(alice);
        long personalRevision = revision(personal);
        long familyRevision = revision(family);

        Done done = restore(alice, id, 1);

        JsonNode preview = done.preview();
        assertThat(preview.get("atRevisions").get(String.valueOf(personal)).asLong()).isEqualTo(personalRevision);
        assertThat(preview.get("atRevisions").get(String.valueOf(family)).asLong()).isEqualTo(familyRevision);
        assertThat(counts(preview.get("counts"))).isEmpty();
        JsonNode home = preview.get("families").get(0);
        assertThat(counts(home.get("counts"))).containsExactly("RESTORED 1");
        JsonNode result = done.result();
        assertThat(result.get("counts")).isEqualTo(preview.get("counts"));
        JsonNode written = result.get("families").get(0);
        assertThat(written.get("counts")).isEqualTo(home.get("counts"));
        long r = revision(family);
        assertThat(written.get("revision").asLong()).isEqualTo(r).isEqualTo(familyRevision + 1);
        assertThat(result.get("revision").asLong()).isEqualTo(revision(personal)).isEqualTo(personalRevision + 1);
        JsonNode back = ok(get(alice, uri + "/records/" + id));
        assertThat(back.get("amount").asText()).isEqualTo("30.00");
        assertThat(back.get("comment").isNull()).isTrue();

        // Runs (D-1387): the personal VERSION run, the family VERSION run under it with the record's item.
        long run = result.get("runId").asLong();
        long familyRun = written.get("runId").asLong();
        long beforeSnapshot = result.get("beforeSnapshotId").asLong();
        assertThat(count("SELECT count(*) FROM restore_run WHERE id = ? AND ledger_id = ? AND kind = 'VERSION' "
                + "AND snapshot_id IS NULL AND before_snapshot_id = ? AND parent_run_id IS NULL "
                + "AND (counts -> 'family' -> ?) IS NOT NULL", run, personal, beforeSnapshot, String.valueOf(family)))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM restore_run WHERE id = ? AND ledger_id = ? AND kind = 'VERSION' "
                + "AND snapshot_id IS NULL AND before_snapshot_id IS NULL AND parent_run_id = ? AND actor_member = ? "
                + "AND target_revision = ? AND revision = ?", familyRun, family, run, mum, v1, r)).isEqualTo(1);
        assertThat(jdbc.sql("SELECT outcome || ' ' || record_type || ' ' || record_id FROM restore_item "
                + "WHERE run_id = ?").param(familyRun).query(String.class).list())
                .containsExactly("RESTORED FAMILY_RECORD " + id);
        assertThat(count("SELECT count(*) FROM restore_item WHERE run_id = ?", run)).isZero();
        assertThat(count("SELECT count(*) FROM record_version WHERE ledger_id = ? AND record_id = ? AND op = 'RESTORE' "
                + "AND cause = 'RESTORE' AND actor_member = ? AND revision = ?", family, id, mum, r)).isEqualTo(1);

        // BEFORE_RESTORE: both ledgers at the revisions before the restore, named after the version.
        assertThat(jdbc.sql("SELECT name FROM snapshot WHERE id = ?").param(beforeSnapshot).query(String.class)
                .single()).isEqualTo("Before restoring family record " + id + " version 1");
        assertThat(count("SELECT revision FROM snapshot WHERE id = ?", beforeSnapshot)).isEqualTo(personalRevision);
        assertThat(count("SELECT revision FROM snapshot_ledger WHERE snapshot_id = ? AND ledger_id = ?",
                beforeSnapshot, family)).isEqualTo(familyRevision);

        // Events (D-1389) and the notification.
        String label = "expense of 2026-09-10, 30.00 EUR";
        assertThat(count("SELECT count(*) FROM activity_event WHERE actor_sub = ? AND kind = 'RESTORE' "
                + "AND ledger_id IS NULL AND details ->> 'kind' = 'VERSION' AND (details ->> 'runId')::bigint = ? "
                + "AND details ->> 'recordType' = 'FAMILY_RECORD' AND (details ->> 'recordId')::bigint = ? "
                + "AND (details ->> 'seq')::int = 1 AND details ->> 'label' = ?", alice, run, id, label)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM activity_event WHERE actor_sub = ? AND kind = 'RESTORE' "
                + "AND ledger_id = ? AND revision = ? AND details ->> 'kind' = 'VERSION' "
                + "AND (details ->> 'runId')::bigint = ? AND details ->> 'recordType' = 'FAMILY_RECORD' "
                + "AND (details ->> 'recordId')::bigint = ? AND (details ->> 'seq')::int = 1 "
                + "AND details ->> 'label' = ? AND (details -> 'counts' ->> 'RESTORED')::int = 1", alice, family, r,
                familyRun, id, label)).isEqualTo(1);
        JsonNode note = ok(get(bob, "/api/notifications")).get("content").get(0);
        assertThat(note.get("kind").asText()).isEqualTo("FAMILY_RESTORED");
        assertThat(note.get("changesCount").asInt()).isEqualTo(1);
        assertThat(note.get("fromRevision").asLong()).isEqualTo(r);
        othersAccept();
        everyLedgerIsWhole(alice, bob);
        assertThat(books(bob)).isNotEqualTo(bobBefore);

        // The undo: the BEFORE_RESTORE snapshot gives back the record and every member's books.
        catchUp(alice);
        JsonNode undoPreview = ok(post(alice, "/api/snapshots/" + beforeSnapshot + "/restore-preview", "{}"));
        assertThat(blockers(undoPreview)).isEmpty();
        ok(post(alice, "/api/snapshots/" + beforeSnapshot + "/restore", FamilyRestoreApplyApiTests.at(undoPreview)));
        othersAccept();
        assertThat(familyState()).isEqualTo(before);
        assertThat(books(alice)).isEqualTo(aliceBefore);
        assertThat(books(bob)).isEqualTo(bobBefore);
        everyLedgerIsWhole(alice, bob);
    }

    @Test
    void aReturnedRecordHisPaymentGoesToPaidLater() throws IOException {
        long id = record(alice, "2026-09-10", groceries, "30", mum, cash(alice)).get("id").asLong();
        remove(alice, id);

        Done done = restore(alice, id, 1);

        JsonNode home = done.preview().get("families").get(0);
        assertThat(counts(home.get("counts"))).containsExactly("RETURNED 1");
        assertThat(home.get("paymentLater").asInt()).isEqualTo(1);
        assertThat(done.result().get("families").get(0).get("counts")).isEqualTo(home.get("counts"));
        JsonNode back = ok(get(alice, uri + "/records/" + id));
        assertThat(back.get("yourPayment").get("later").asBoolean()).isTrue();
        assertThat(back.get("yourPayment").get("amount").asText()).isEqualTo("30.00");
        othersAccept();
        everyLedgerIsWhole(alice, bob);
    }

    /** D-1360, D-1365: another member's payment with no entry goes to their "paid later", at their Accept if on. */
    @Test
    void anotherMembersGonePaymentGoesToTheirPaidLater() throws IOException {
        long id = record(alice, "2026-09-10", groceries, "30", kid, "").get("id").asLong();
        remove(alice, id);
        String carol = newUser();
        ok(get(carol, "/api/accounts"));
        rawSql("UPDATE ledger_member SET user_sub = ?, claimed_seat = TRUE, join_date = DATE '2026-09-01', "
                + "accepted_revision = (SELECT revision FROM ledger WHERE id = ?) WHERE id = ?", carol, family, kid);

        Done done = restore(alice, id, 1);

        assertThat(done.preview().get("families").get(0).get("paymentLater").asInt()).isEqualTo(1);
        if (accepting()) {
            assertThat(ok(get(carol, uri + "/records/" + id)).get("pendingForMe").asBoolean()).isTrue();
            assertThat(ok(post(carol, uri + "/accept", "{}")).get("accepted").asInt()).isEqualTo(1);
        }
        JsonNode theirs = ok(get(carol, uri + "/records/" + id));
        assertThat(theirs.get("yourPayment").get("later").asBoolean()).isTrue();
        assertThat(theirs.get("yourPayment").get("amount").asText()).isEqualTo("30.00");
        othersAccept();
        everyLedgerIsWhole(alice, bob, carol);
    }

    /**
     * D-1531: a record its member deleted is listed for every ACTIVE member (op DELETE, the version to restore to);
     * restored by that version it comes back and leaves the list; a stranger sees nothing.
     */
    @Test
    void aDeletedRecordIsListedForTheMembersAndLeavesTheListWhenRestored() throws IOException {
        long id = record(alice, "2026-09-10", groceries, "30", kid, "").get("id").asLong();
        remove(alice, id);
        int deleted = latestSeq(id);

        for (String member : List.of(alice, bob)) {
            JsonNode listed = ok(get(member, "/api/history/archived?type=FAMILY_RECORD"));
            assertThat(listed.get("content")).singleElement().satisfies(item -> {
                assertThat(item.get("id").asLong()).isEqualTo(id);
                assertThat(item.get("op").asText()).isEqualTo("DELETE");
                assertThat(item.get("seq").asInt()).isEqualTo(deleted);
                assertThat(item.get("byRestore").asBoolean()).isFalse();
                assertThat(item.get("restoreSeq").asInt()).isEqualTo(deleted - 1);
                assertThat(item.get("ledgerId").asLong()).isEqualTo(family);
                assertThat(item.has("imported")).isFalse();
            });
        }
        String stranger = newUser();
        assertThat(ok(get(stranger, "/api/history/archived")).get("total").asLong()).isZero();

        Done back = restore(alice, id, deleted - 1);

        assertThat(counts(back.preview().get("families").get(0).get("counts"))).containsExactly("RETURNED 1");
        assertThat(ok(get(alice, "/api/history/archived?type=FAMILY_RECORD")).get("total").asLong()).isZero();
        othersAccept();
        catchUp(alice);
        everyLedgerIsWhole(alice, bob);
    }

    /** D-1388: a DELETE target deletes the record again; restoring the version it already has is UNCHANGED. */
    @Test
    void aDeleteVersionDeletesAndTheCurrentVersionChangesNothing() throws IOException {
        long id = record(alice, "2026-09-10", groceries, "30", kid, "").get("id").asLong();
        remove(alice, id);
        int deleted = latestSeq(id);
        restore(alice, id, 1);
        catchUp(alice);
        othersAccept();

        Done done = restore(alice, id, deleted);

        assertThat(counts(done.preview().get("families").get(0).get("counts"))).containsExactly("DELETED 1");
        assertThat(done.result().get("families").get(0).get("counts").get("DELETED").asInt()).isOne();
        assertThat(get(alice, uri + "/records/" + id)).hasStatus(HttpStatus.NOT_FOUND);
        // D-1537: a DELETE the restore wrote is listed as removed by a restore.
        assertThat(ok(get(alice, "/api/history/archived?type=FAMILY_RECORD")).get("content")).singleElement()
                .satisfies(item -> {
                    assertThat(item.get("id").asLong()).isEqualTo(id);
                    assertThat(item.get("op").asText()).isEqualTo("DELETE");
                    assertThat(item.get("byRestore").asBoolean()).isTrue();
                });
        othersAccept();
        catchUp(alice);

        // Already gone: UNCHANGED, the budget takes no revision, run, event or notification (D-1387).
        long other = record(alice, "2026-09-11", groceries, "5", kid, "").get("id").asLong();
        othersAccept();
        long familyRevision = revision(family);
        long notes = count("SELECT count(*) FROM notification WHERE ledger_id = ?", family);
        Done unchanged = restore(alice, other, latestSeq(other));

        assertThat(counts(unchanged.preview().get("families").get(0).get("counts"))).containsExactly("UNCHANGED 1");
        assertThat(unchanged.result().has("families")).isFalse();
        assertThat(revision(family)).isEqualTo(familyRevision);
        assertThat(count("SELECT count(*) FROM restore_run WHERE parent_run_id = ?",
                unchanged.result().get("runId").asLong())).isZero();
        assertThat(count("SELECT count(*) FROM notification WHERE ledger_id = ?", family)).isEqualTo(notes);
        assertThat(count("SELECT count(*) FROM activity_event WHERE ledger_id = ? AND revision > ?", family,
                familyRevision)).isZero();
        // Its BEFORE_RESTORE snapshot still covers the budget.
        assertThat(count("SELECT count(*) FROM snapshot_ledger WHERE snapshot_id = ? AND ledger_id = ?",
                unchanged.result().get("beforeSnapshotId").asLong(), family)).isOne();
        everyLedgerIsWhole(alice, bob);
    }

    /**
     * D-1388, D-1390: a record a book restore archived is listed (with its budget) and marked; restoring an earlier
     * version brings it back, restoring its ARCHIVE version archives it again with its import keys freed.
     */
    @Test
    void anArchivedRecordIsListedMarkedReturnedAndArchivedAgain() throws IOException {
        long snapshot = body(post(alice, "/api/snapshots", "{}"), HttpStatus.CREATED).get("id").asLong();
        long id = record(alice, "2026-09-10", groceries, "30", kid, "").get("id").asLong();
        rawSql("""
                UPDATE family_record SET external_ref = 'xls:v:1', content_hash = repeat('a', 64),
                       imported_version = version, imported_by_member_id = ?, imported_at = now()
                WHERE id = ?""", mum, id);
        seed(id, content(id), mum);
        JsonNode book = ok(post(alice, "/api/snapshots/" + snapshot + "/restore-preview", "{}"));
        ok(post(alice, "/api/snapshots/" + snapshot + "/restore", FamilyRestoreApplyApiTests.at(book)));
        othersAccept();
        catchUp(alice);
        int archive = latestSeq(id);

        // The marks and the list.
        assertThat(history(alice, id).get("restoreArchived").asBoolean()).isTrue();
        assertThat(marks(alice, id).getFirst()).isEqualTo(archive + " ARCHIVE true");
        assertThat(history(bob, id).get("restoreArchived").asBoolean()).isTrue();
        JsonNode listed = ok(get(alice, "/api/history/archived?type=FAMILY_RECORD"));
        assertThat(listed.get("content")).singleElement().satisfies(item -> {
            assertThat(item.get("type").asText()).isEqualTo("FAMILY_RECORD");
            assertThat(item.get("id").asLong()).isEqualTo(id);
            assertThat(item.get("seq").asInt()).isEqualTo(archive);
            assertThat(item.get("ledgerId").asLong()).isEqualTo(family);
            assertThat(item.get("label").asText()).isEqualTo("expense of 2026-09-10, 30.00 EUR");
            assertThat(item.get("op").asText()).isEqualTo("ARCHIVE");
            assertThat(item.get("restoreSeq").asInt()).isEqualTo(archive - 1);
            // D-1532: its content holds the import's reference.
            assertThat(item.get("imported").asBoolean()).isTrue();
        });
        assertThat(ok(get(alice, "/api/history/archived")).findValues("id").stream().map(JsonNode::asLong).toList())
                .contains(id);
        // Bob, an ACTIVE member, sees it in his list too; a stranger doesn't.
        assertThat(ok(get(bob, "/api/history/archived?type=FAMILY_RECORD")).get("total").asLong()).isOne();
        String stranger = newUser();
        assertThat(ok(get(stranger, "/api/history/archived")).get("total").asLong()).isZero();
        assertThat(body(get(alice, "/api/history/archived?type=FAMILY_CATEGORY"), HttpStatus.BAD_REQUEST).get("code")
                .asText()).isEqualTo("RECORD_TYPE_UNSUPPORTED");

        Done back = restore(alice, id, 1);
        assertThat(counts(back.preview().get("families").get(0).get("counts"))).containsExactly("RETURNED 1");
        assertThat(history(alice, id).get("restoreArchived").asBoolean()).isFalse();
        assertThat(marks(alice, id)).contains(archive + " ARCHIVE true");
        assertThat(ok(get(alice, "/api/history/archived?type=FAMILY_RECORD")).get("total").asLong()).isZero();
        othersAccept();
        catchUp(alice);

        Done again = restore(alice, id, archive);
        assertThat(counts(again.preview().get("families").get(0).get("counts"))).containsExactly("ARCHIVED 1");
        assertThat(count("""
                SELECT count(*) FROM family_record WHERE id = ? AND deleted_at IS NOT NULL AND external_ref IS NULL
                  AND content_hash IS NULL AND imported_version IS NULL AND imported_by_member_id IS NULL
                  AND imported_at IS NULL""", id)).isOne();
        assertThat(history(alice, id).get("restoreArchived").asBoolean()).isTrue();
        othersAccept();
        everyLedgerIsWhole(alice, bob);
    }

    /** D-1323: an imported record restored to its import's version keeps its keys, stamped as untouched. */
    @Test
    void anImportedRecordKeepsItsFiveImportColumns() throws IOException {
        long id = record(alice, "2026-09-10", groceries, "30", kid, "").get("id").asLong();
        rawSql("""
                UPDATE family_record SET external_ref = 'xls:v:2', content_hash = repeat('b', 64),
                       imported_version = version, imported_by_member_id = ?, imported_at = now()
                WHERE id = ?""", mum, id);
        seed(id, content(id), mum);
        int imported = latestSeq(id);
        edit(alice, id, """
                {"comment": "edited in the app"}""");

        Done done = restore(alice, id, imported);

        assertThat(counts(done.preview().get("families").get(0).get("counts"))).containsExactly("RESTORED 1");
        assertThat(jdbc.sql("""
                SELECT external_ref || ' ' || content_hash || ' ' || (imported_version = version)::text
                       || ' ' || imported_by_member_id || ' ' || (imported_at IS NOT NULL)::text
                FROM family_record WHERE id = ?""").param(id).query(String.class).single())
                .isEqualTo("xls:v:2 " + "b".repeat(64) + " true " + mum + " true");
        othersAccept();
        everyLedgerIsWhole(alice, bob);
    }

    // --- Refusals ---

    /** D-1330, D-1386: a version after the chosen one by another member, or by nobody known, blocks it. */
    @Test
    void aVersionAfterTheChosenOneByAnotherBlocksAndWritesNothing() throws IOException {
        long id = record(alice, "2026-09-10", groceries, "30", kid, "").get("id").asLong();
        edit(alice, id, """
                {"comment": "mine"}""");
        seed(id, content(id), dad);
        String text = "family record " + id + " was changed by Dad after this version; it can't be restored";
        JsonNode preview = preview(alice, id, 1);
        assertThat(blockers(preview)).containsExactly("FAMILY_CHANGED_BY_OTHER: " + text);
        assertThat(preview.get("restorable").asBoolean()).isFalse();
        Map<String, Long> before = state();
        List<String> rows = rows(id);

        JsonNode refused = body(restoreWith(alice, id, 1, FamilyRestoreApplyApiTests.at(preview)),
                HttpStatus.UNPROCESSABLE_ENTITY);

        assertThat(refused.get("violations").get(0).asText()).isEqualTo(text);
        assertThat(state()).isEqualTo(before);
        assertThat(rows(id)).isEqualTo(rows);
        // The chosen version itself may be anyone's: Dad's own, the latest, is UNCHANGED.
        assertThat(blockers(preview(alice, id, latestSeq(id)))).isEmpty();

        // A version with no actor counts as someone else's.
        seed(id, content(id), null);
        assertThat(blockers(preview(alice, id, 1))).containsExactly("FAMILY_CHANGED_BY_OTHER: family record " + id
                + " was changed by Dad after this version; it can't be restored");
        long other = record(alice, "2026-09-11", groceries, "5", kid, "").get("id").asLong();
        edit(alice, other, """
                {"comment": "mine"}""");
        seed(other, content(other), null);
        assertThat(blockers(preview(alice, other, 1))).containsExactly("FAMILY_CHANGED_BY_OTHER: family record "
                + other + " was changed by someone else after this version; it can't be restored");
        othersAccept();
    }

    @Test
    void aMissingCategoryBlocksAndWritesNothing() throws IOException {
        long id = record(alice, "2026-09-10", rent, "30", kid, "").get("id").asLong();
        edit(alice, id, "{\"categoryId\": " + groceries + "}");
        ok(patch(alice, uri + "/categories/" + rent, "{\"archived\": true}"));
        JsonNode preview = preview(alice, id, 1);
        String text = "family record " + id + " uses category " + rent
                + ", which is missing or archived; restore that category first";
        assertThat(blockers(preview)).containsExactly("FAMILY_CATEGORY_MISSING: " + text);
        Map<String, Long> before = state();

        JsonNode refused = body(restoreWith(alice, id, 1, FamilyRestoreApplyApiTests.at(preview)),
                HttpStatus.UNPROCESSABLE_ENTITY);

        assertThat(refused.get("violations").get(0).asText()).isEqualTo(text);
        assertThat(state()).isEqualTo(before);
        othersAccept();
    }

    /** A member of the target who is FORMER now: the preview names him, the restore answers 422 and writes nothing. */
    @Test
    void aTargetThatNamesAFormerMemberIsBlocked() throws IOException {
        long gran = body(post(alice, uri + "/members", """
                {"displayName": "Gran"}"""), HttpStatus.CREATED).get("id").asLong();
        long id = created(post(alice, uri + "/records", expense("2026-09-10", groceries, "30", kid, "",
                "{\"method\": \"PERCENT\", \"shares\": [{\"memberId\": %d, \"basisPoints\": 5000}, {\"memberId\": %d, \"basisPoints\": 5000}]}"
                        .formatted(mum, gran)))).get("id").asLong();
        edit(alice, id, """
                {"split": {"method": "ONE_MEMBER", "memberId": %d}}""".formatted(kid));
        rawSql("UPDATE ledger_member SET status = 'FORMER', display_name = 'Former member', share_bp = NULL, "
                + "left_date = DATE '2026-09-20' WHERE id = ?", gran);
        JsonNode preview = preview(alice, id, 1);
        String text = "family record " + id + " names Former member, who is no longer in the family budget";
        assertThat(blockers(preview)).containsExactly("FAMILY_MEMBER_NOT_ACTIVE: " + text);
        Map<String, Long> before = state();
        List<String> rows = rows(id);

        JsonNode refused = body(restoreWith(alice, id, 1, FamilyRestoreApplyApiTests.at(preview)),
                HttpStatus.UNPROCESSABLE_ENTITY);

        assertThat(refused.get("violations").get(0).asText()).isEqualTo(text);
        assertThat(state()).isEqualTo(before);
        assertThat(rows(id)).isEqualTo(rows);
        othersAccept();
    }

    @Test
    void theStaleChecksCoverBothLedgers() throws IOException {
        long id = record(alice, "2026-09-10", groceries, "30", kid, "").get("id").asLong();
        edit(alice, id, """
                {"comment": "changed"}""");
        JsonNode preview = preview(alice, id, 1);
        long personal = personalLedger(alice);
        long p = preview.get("atRevisions").get(String.valueOf(personal)).asLong();
        long f = preview.get("atRevisions").get(String.valueOf(family)).asLong();
        Map<String, Long> before = state();

        JsonNode alone = body(restoreWith(alice, id, 1, "{\"atRevision\": " + p + "}"), HttpStatus.CONFLICT);
        assertThat(alone.get("code").asText()).isEqualTo(RestoreService.STALE);
        assertThat(alone.get("detail").asText()).isEqualTo("Preview the restore again and send its atRevisions.");
        for (String body : List.of("{\"atRevisions\": {\"" + personal + "\": " + p + "}}",
                "{\"atRevisions\": {\"" + personal + "\": " + p + ", \"" + family + "\": " + f + ", \"1\": 0}}",
                "{\"atRevisions\": {\"" + personal + "\": " + p + ", \"" + family + "\": " + (f - 1) + "}}")) {
            JsonNode problem = body(restoreWith(alice, id, 1, body), HttpStatus.CONFLICT);
            assertThat(problem.get("code").asText()).as(body).isEqualTo(RestoreService.STALE);
            assertThat(problem.get("detail").asText()).isEqualTo("The ledger changed since the preview; preview again.");
        }
        assertThat(body(restoreWith(alice, id, 1, "{}"), HttpStatus.BAD_REQUEST).get("code").asText())
                .isEqualTo("AT_REVISION_MISSING");
        assertThat(restoreWith(alice, id, 1, null)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(state()).isEqualTo(before);
        // Both: atRevisions decides, either way (a right atRevision with stale atRevisions is stale).
        JsonNode both = body(restoreWith(alice, id, 1, "{\"atRevision\": " + p + ", \"atRevisions\": {\"" + personal
                + "\": " + p + ", \"" + family + "\": " + (f - 1) + "}}"), HttpStatus.CONFLICT);
        assertThat(both.get("code").asText()).isEqualTo(RestoreService.STALE);
        assertThat(state()).isEqualTo(before);
        ok(restoreWith(alice, id, 1, FamilyRestoreApplyApiTests.at(preview).replaceFirst("\\{", "{\"atRevision\": 0, ")));
        othersAccept();
    }

    /** D-1385: a member who left the budget, a stranger and an unknown version get 404; a family category 409. */
    @Test
    void aRestorerWhoLeftAStrangerAndAFamilyCategoryAreRefused() throws IOException {
        long id = record(alice, "2026-09-10", groceries, "30", kid, "").get("id").asLong();
        edit(alice, id, """
                {"comment": "changed"}""");
        Map<String, Long> before = state();
        String stranger = newUser();
        ok(get(stranger, "/api/accounts"));
        assertThat(post(stranger, path(id, 1) + "/restore-preview", "{}")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(restoreWith(stranger, id, 1, "{\"atRevisions\": {}}")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(post(alice, path(id, 99) + "/restore-preview", "{}")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(restoreWith(alice, id, 99, "{\"atRevisions\": {}}")).hasStatus(HttpStatus.NOT_FOUND);
        for (String route : List.of("/restore-preview", "/restore")) {
            assertThat(body(post(alice, "/api/history/FAMILY_CATEGORY/" + groceries + "/versions/1" + route,
                    "{\"atRevisions\": {}}"), HttpStatus.CONFLICT).get("code").asText())
                    .isEqualTo("FAMILY_SNAPSHOTS_UNSUPPORTED");
        }
        catchUp(bob);
        rawSql("UPDATE ledger_member SET status = 'LEFT', left_date = DATE '2026-09-20' WHERE id = ?", dad);
        try {
            assertThat(post(bob, path(id, 1) + "/restore-preview", "{}")).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(restoreWith(bob, id, 1, "{\"atRevisions\": {}}")).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(get(bob, "/api/history/FAMILY_RECORD/" + id)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(ok(get(bob, "/api/history/archived?type=FAMILY_RECORD")).get("total").asLong()).isZero();
        } finally {
            rawSql("UPDATE ledger_member SET status = 'ACTIVE', left_date = NULL WHERE id = ?", dad);
        }
        assertThat(state()).isEqualTo(before);
        othersAccept();
    }

    @org.springframework.beans.factory.annotation.Autowired
    private com.example.financetracker.ledger.access.LedgerAccess access;
    @org.springframework.beans.factory.annotation.Autowired
    private RestoreService restoring;
    @org.springframework.beans.factory.annotation.Autowired
    private com.example.financetracker.ledger.history.RestorePlanner planning;

    /**
     * D-1402: the budget is found before the transaction; a member who left it in between (leaving need not move its
     * revision) is refused under the locks with RESTORE_STALE, and the preview's plan answers 404, nothing written.
     */
    @Test
    void aMemberWhoLeftAfterTheBudgetWasFoundIsRefusedUnderTheLocks() throws IOException {
        catchUp(bob);
        long id = record(bob, "2026-09-10", groceries, "30", kid, "").get("id").asLong();
        edit(bob, id, """
                {"comment": "changed"}""");
        JsonNode preview = preview(bob, id, 1);
        var personal = access.personal(bob);
        var budget = access.families(bob).stream().filter(f -> f.ledgerId() == family).findFirst().orElseThrow();
        Map<Long, Long> revisions = new java.util.HashMap<>();
        preview.get("atRevisions").properties().forEach(e -> revisions.put(Long.parseLong(e.getKey()),
                e.getValue().asLong()));
        long versions = count("SELECT count(*) FROM record_version WHERE ledger_id = ?", family);
        long budgetRevision = revision(family);
        rawSql("UPDATE ledger_member SET status = 'LEFT', left_date = DATE '2026-09-20' WHERE id = ?", dad);
        try {
            assertThat(revision(family)).isEqualTo(budgetRevision);
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> restoring.restoreFamilyVersion(personal, budget,
                    id, 1, null, revisions))
                    .isInstanceOfSatisfying(com.example.financetracker.ledger.ConflictException.class,
                            e -> assertThat(e.code()).isEqualTo(RestoreService.STALE));
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> planning.ofFamilyVersion(personal, budget, id, 1))
                    .isInstanceOf(com.example.financetracker.ledger.NotFoundException.class);
            assertThat(count("SELECT count(*) FROM record_version WHERE ledger_id = ?", family)).isEqualTo(versions);
        } finally {
            rawSql("UPDATE ledger_member SET status = 'ACTIVE', left_date = NULL WHERE id = ?", dad);
        }
        othersAccept();
    }
}
