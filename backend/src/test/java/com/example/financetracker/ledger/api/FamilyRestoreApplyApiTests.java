package com.example.financetracker.ledger.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.LocalDate;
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
 * HIST-4 part c through the API (ADR 0006, 15.5, 15.13; D-1316 to D-1324, D-1359 to D-1366): a book snapshot's restore
 * writes the whole plan the preview shows, the personal ledger and every family budget, in one transaction. Each outcome
 * of a family record and category, "paid later" for the restorer and for another member, recalculated shares, records
 * another member changed left byte for byte, every member's books, the runs, items, events and notifications, a budget
 * with nothing to write, the BEFORE_RESTORE book snapshot and the undo, the stale checks, the import columns, a personal
 * entry with a family category, a member who is FORMER, and that the written items are the preview's.
 * {@link FamilyRestoreApplyAcceptingApiTests} runs them all with acceptance on.
 */
class FamilyRestoreApplyApiTests extends FamilyApiTest {

    private static final List<String> WRITTEN = List.of("RESTORED", "RETURNED", "DELETED", "ARCHIVED");

    /** With acceptance on, the member accepts what is pending for him (the author rule); off, nothing to do. */
    void catchUp(String user) throws IOException {
        // Acceptance off: nothing is ever pending.
    }

    boolean accepting() {
        return false;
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

    /**
     * An EXPENSE category of the user's own personal ledger, created if it isn't there (the API's list holds his family
     * budgets' categories too, and a budget's creation takes the categories it brings).
     */
    long personalCategory(String user, String code) throws IOException {
        var found = jdbc.sql("SELECT id FROM category WHERE ledger_id = ? AND code = ?").param(personalLedger(user))
                .param(code).query(Long.class).optional();
        if (found.isPresent()) {
            return found.get();
        }
        return body(post(user, "/api/categories", """
                {"code": "%s", "name": "%s", "type": "EXPENSE"}""".formatted(code, code)), HttpStatus.CREATED)
                .get("id").asLong();
    }

    /** A book snapshot written with plain SQL at the revisions the test chooses (a cut no real snapshot takes). */
    long craftedSnapshot(long personalRevision, long familyRevision) {
        long personal = personalLedger(alice);
        long member = jdbc.sql("SELECT id FROM ledger_member WHERE ledger_id = ?").param(personal).query(Long.class)
                .single();
        long id = jdbc.sql("""
                INSERT INTO snapshot (ledger_id, revision, name, kind, created_by)
                VALUES (?, ?, 'Book', 'MANUAL', ?) RETURNING id""").param(personal).param(personalRevision)
                .param(member).query(Long.class).single();
        jdbc.sql("INSERT INTO snapshot_ledger (snapshot_id, ledger_id, revision, member_id) VALUES (?, ?, ?, ?)")
                .param(id).param(family).param(familyRevision).param(mum).update();
        return id;
    }

    long snapshot(String user) throws IOException {
        return body(post(user, "/api/snapshots", "{\"name\": \"Book\"}"), HttpStatus.CREATED).get("id").asLong();
    }

    JsonNode preview(String user, long snapshot) throws IOException {
        return ok(post(user, "/api/snapshots/" + snapshot + "/restore-preview", "{}"));
    }

    /** The restore's body with the preview's revisions of every ledger, from their parsed values. */
    static String at(JsonNode preview) {
        List<String> pairs = new ArrayList<>();
        preview.get("atRevisions").properties().forEach(e -> pairs.add("\"" + Long.parseLong(e.getKey()) + "\": "
                + e.getValue().asLong()));
        return "{\"atRevisions\": {" + String.join(", ", pairs) + "}}";
    }

    MvcTestResult restoreWith(String user, long snapshot, String body) {
        return post(user, "/api/snapshots/" + snapshot + "/restore", body);
    }

    /** The preview and the restore right after it. */
    record Done(JsonNode preview, JsonNode result) {
    }

    Done restore(String user, long snapshot) throws IOException {
        JsonNode preview = preview(user, snapshot);
        assertThat(blockers(preview)).as("the preview's blockers").isEmpty();
        return new Done(preview, ok(restoreWith(user, snapshot, at(preview))));
    }

    JsonNode budget(JsonNode preview, long ledger) {
        for (JsonNode budget : preview.get("families")) {
            if (budget.get("ledgerId").asLong() == ledger) {
                return budget;
            }
        }
        throw new AssertionError("no family budget " + ledger + " in the preview");
    }

    /** Every part's blockers, as "CODE: message". */
    static List<String> blockers(JsonNode preview) {
        List<String> blockers = new ArrayList<>();
        preview.get("blockers").forEach(b -> blockers.add(b.get("reason").asText() + ": " + b.get("message").asText()));
        if (preview.has("families")) {
            preview.get("families").forEach(f -> f.get("blockers").forEach(b -> blockers.add(b.get("reason").asText()
                    + ": " + b.get("message").asText())));
        }
        return blockers;
    }

    static Map<String, List<String>> items(JsonNode part) {
        Map<String, List<String>> items = new TreeMap<>();
        for (String outcome : WRITTEN) {
            List<String> list = new ArrayList<>();
            part.get("items").get(outcome).forEach(i -> list.add(i.get("recordType").asText() + " "
                    + i.get("recordId").asLong()));
            list.sort(null);
            items.put(outcome, list);
        }
        return items;
    }

    Map<String, List<String>> runItems(long run) {
        Map<String, List<String>> items = new TreeMap<>();
        WRITTEN.forEach(outcome -> items.put(outcome, new ArrayList<>()));
        jdbc.sql("SELECT outcome, record_type, record_id FROM restore_item WHERE run_id = ?").param(run)
                .query((row, n) -> items.get(row.getString("outcome")).add(row.getString("record_type") + " "
                        + row.getLong("record_id")))
                .list();
        items.values().forEach(list -> list.sort(null));
        return items;
    }

    long familyRun(long personalRun, long ledger) {
        return count("SELECT id FROM restore_run WHERE parent_run_id = ? AND ledger_id = ?", personalRun, ledger);
    }

    JsonNode record(String user, String date, long category, String amount, long payer, String payment)
            throws IOException {
        return created(post(user, uri + "/records", expense(date, category, amount, payer, payment)));
    }

    JsonNode edit(String user, JsonNode record, String change) throws IOException {
        long id = record.get("id").asLong();
        long version = ok(get(user, uri + "/records/" + id)).get("version").asLong();
        return ok(patch(user, uri + "/records/" + id + "?version=" + version, change));
    }

    void remove(String user, JsonNode record) throws IOException {
        long id = record.get("id").asLong();
        long version = ok(get(user, uri + "/records/" + id)).get("version").asLong();
        assertThat(delete(user, uri + "/records/" + id + "?version=" + version)).hasStatus(HttpStatus.NO_CONTENT);
    }

    long newCategory(String user, String code) throws IOException {
        return body(post(user, uri + "/categories", """
                {"code": "%s", "name": "%s", "type": "EXPENSE"}""".formatted(code, code)), HttpStatus.CREATED)
                .get("id").asLong();
    }

    String cash(String user) throws IOException {
        return "\"paymentAccountId\": " + accountId(user, "CASH") + ",";
    }

    Map<String, Object> content(RecordType type, long id) {
        return new LinkedHashMap<>(recordContents.load(type, family, id).orElseThrow());
    }

    /** A version written with plain SQL at the budget's revision now (as FamilyRestorePreviewApiTests seeds them). */
    void seed(RecordType type, long id, String op, Map<String, Object> content, Long actor) {
        String text = Canonical.text(content);
        jdbc.sql("""
                INSERT INTO record_version (ledger_id, record_type, record_id, seq, revision, op, content, content_hash,
                                            content_ver, actor_kind, actor_member, cause)
                VALUES (?, ?, ?, (SELECT coalesce(max(seq), 0) + 1 FROM record_version
                                  WHERE ledger_id = ? AND record_type = ? AND record_id = ?),
                        (SELECT revision FROM ledger WHERE id = ?), ?, CAST(? AS jsonb), sha256(convert_to(?, 'UTF8')),
                        1, 'USER', ?, 'EDIT')""")
                .param(family).param(type.name()).param(id).param(family).param(type.name()).param(id).param(family)
                .param(op).param(text).param(text).param(actor).update();
        if (type == RecordType.FAMILY_RECORD) {
            stampCounters(family, id);
        }
    }

    /** The budget's records and categories, each as its canonical content. */
    Map<String, String> familyState() {
        Map<String, String> state = new TreeMap<>();
        jdbc.sql("SELECT id FROM family_record WHERE ledger_id = ?").param(family).query(Long.class).list()
                .forEach(id -> state.put("FAMILY_RECORD " + id, Canonical.text(content(RecordType.FAMILY_RECORD, id))));
        jdbc.sql("SELECT id FROM category WHERE ledger_id = ? AND user_id IS NULL").param(family).query(Long.class)
                .list().forEach(id -> state.put("FAMILY_CATEGORY " + id,
                        Canonical.text(content(RecordType.FAMILY_CATEGORY, id))));
        return state;
    }

    /** The user's family entries as "kind link account:amount:category …", sorted (their ids change). */
    List<String> books(String user) throws IOException {
        List<String> entries = new ArrayList<>(postedEntries(user));
        entries.sort(null);
        return entries;
    }

    /** The rows of a record and its shares, as the database holds them. */
    List<String> rows(long record) {
        List<String> rows = new ArrayList<>(jdbc.sql("SELECT to_jsonb(r)::text FROM family_record r WHERE id = ?")
                .param(record).query(String.class).list());
        rows.addAll(jdbc.sql("SELECT to_jsonb(s)::text FROM family_share s WHERE record_id = ? ORDER BY member_id")
                .param(record).query(String.class).list());
        return rows;
    }

    /** Integrity of every ledger: the personal ones through the API, the histories of all of them. */
    void everyLedgerIsWhole(String... users) throws IOException {
        for (String user : users) {
            assertThat(ok(get(user, "/api/reports/integrity"))).as("integrity of %s", user).isEmpty();
            checkPersonalHistory(user);
        }
        checkHistory(family);
    }

    void othersAccept() throws IOException {
        if (accepting()) {
            ok(post(bob, uri + "/accept", "{}"));
        }
    }

    // --- The write ---

    @Test
    void eachOutcomeIsWrittenAsThePreviewSaidAndTheUndoGivesItBack() throws IOException {
        JsonNode restored = record(alice, "2026-09-10", groceries, "30", kid, "");
        JsonNode returned = record(alice, "2026-09-11", groceries, "12", kid, "");
        JsonNode deleted = record(alice, "2026-09-13", groceries, "7", kid, "");
        JsonNode income = created(post(alice, uri + "/records", """
                {"type": "INCOME", "date": "2026-09-12", "categoryId": %d, "amount": "100", "payerMemberId": %d}"""
                .formatted(salary, kid)));
        JsonNode settlement = created(post(alice, uri + "/settlements", """
                {"date": "2026-09-14", "amount": "20", "payerMemberId": %d, "payeeMemberId": %d,
                 "paymentAccountId": %d}""".formatted(kid, mum, accountId(alice, "CASH"))));
        long toys = newCategory(alice, "TOYS");
        long old = newCategory(alice, "OLD");
        // Deleted at the snapshot (a version that says so), live now: DELETED, for a record and a category.
        Map<String, Object> gone = content(RecordType.FAMILY_RECORD, deleted.get("id").asLong());
        gone.put("deleted", true);
        seed(RecordType.FAMILY_RECORD, deleted.get("id").asLong(), "DELETE", gone, mum);
        seed(RecordType.FAMILY_CATEGORY, old, "DELETE", content(RecordType.FAMILY_CATEGORY, old), mum);
        // A category deleted at M and live now is a cut no real snapshot takes (its consistency check): written here.
        long m = revision(family);
        long snapshot = craftedSnapshot(revision(personalLedger(alice)), m);

        edit(alice, restored, """
                {"comment": "after the snapshot", "amount": "31"}""");
        remove(alice, returned);
        edit(alice, income, """
                {"comment": "paid twice"}""");
        edit(alice, settlement, """
                {"amount": "25"}""");
        JsonNode archived = record(alice, "2026-09-15", groceries, "5", kid, "");
        ok(patch(alice, uri + "/categories/" + rent, """
                {"name": "Rent and bills"}"""));
        assertThat(delete(alice, uri + "/categories/" + toys)).hasStatus(HttpStatus.NO_CONTENT);
        long fresh = newCategory(alice, "FRESH");
        // His versions after M, as the rows are now (no drift).
        seed(RecordType.FAMILY_RECORD, deleted.get("id").asLong(), "UPDATE",
                content(RecordType.FAMILY_RECORD, deleted.get("id").asLong()), mum);
        seed(RecordType.FAMILY_CATEGORY, old, "UPDATE", content(RecordType.FAMILY_CATEGORY, old), mum);
        // The other member's record, changed by him after the snapshot: left as it is, byte for byte.
        catchUp(bob);
        JsonNode dads = record(bob, "2026-09-16", groceries, "40", kid, "");
        edit(bob, dads, """
                {"comment": "Dad's"}""");
        catchUp(alice);
        long dadsId = dads.get("id").asLong();
        List<String> dadsRows = rows(dadsId);
        Map<String, String> before = familyState();
        List<String> aliceBefore = books(alice);
        List<String> bobBefore = books(bob);
        long personal = personalLedger(alice);
        long personalRevision = revision(personal);
        long familyRevision = revision(family);

        Done done = restore(alice, snapshot);

        JsonNode home = budget(done.preview(), family);
        JsonNode result = done.result();
        long run = result.get("runId").asLong();
        long r = revision(family);
        // The answer: today's fields, plus the budget written.
        assertThat(result.get("counts")).isEqualTo(done.preview().get("counts"));
        assertThat(result.get("families")).hasSize(1);
        JsonNode written = result.get("families").get(0);
        assertThat(written.get("ledgerId").asLong()).isEqualTo(family);
        assertThat(written.get("revision").asLong()).isEqualTo(r).isEqualTo(familyRevision + 1);
        assertThat(written.get("counts")).isEqualTo(home.get("counts"));
        long familyRunId = written.get("runId").asLong();
        assertThat(familyRun(run, family)).isEqualTo(familyRunId);
        // The preview and the restore agree, item for item.
        assertThat(runItems(familyRunId)).isEqualTo(items(home));
        assertThat(runItems(run)).isEqualTo(items(done.preview()));
        assertThat(items(home).get("RESTORED")).containsExactlyInAnyOrder(
                "FAMILY_RECORD " + restored.get("id").asLong(), "FAMILY_RECORD " + income.get("id").asLong(),
                "FAMILY_RECORD " + settlement.get("id").asLong(), "FAMILY_CATEGORY " + rent);
        assertThat(items(home).get("RETURNED")).containsExactlyInAnyOrder(
                "FAMILY_RECORD " + returned.get("id").asLong(), "FAMILY_CATEGORY " + toys);
        assertThat(items(home).get("DELETED")).containsExactlyInAnyOrder(
                "FAMILY_RECORD " + deleted.get("id").asLong(), "FAMILY_CATEGORY " + old);
        assertThat(items(home).get("ARCHIVED")).containsExactlyInAnyOrder(
                "FAMILY_RECORD " + archived.get("id").asLong(), "FAMILY_CATEGORY " + fresh);
        assertThat(home.get("counts").get("KEPT_OTHER_MEMBER").asInt()).isEqualTo(1);

        // The records are as at M in their family fields; deleted ones stay as rows.
        JsonNode back = ok(get(alice, uri + "/records/" + restored.get("id").asLong()));
        assertThat(back.get("amount").asText()).isEqualTo("30.00");
        assertThat(back.get("comment").isNull()).isTrue();
        assertThat(ok(get(alice, uri + "/records/" + returned.get("id").asLong())).get("amount").asText())
                .isEqualTo("12.00");
        assertThat(ok(get(alice, uri + "/records/" + settlement.get("id").asLong())).get("amount").asText())
                .isEqualTo("20.00");
        assertThat(get(alice, uri + "/records/" + deleted.get("id").asLong())).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(get(alice, uri + "/records/" + archived.get("id").asLong())).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(count("SELECT count(*) FROM category WHERE id IN (?, ?)", old, fresh)).isZero();
        assertThat(jdbc.sql("SELECT name FROM category WHERE id = ?").param(rent).query(String.class).single())
                .isEqualTo("Rent");
        assertThat(count("SELECT count(*) FROM category WHERE id = ? AND code = 'TOYS'", toys)).isEqualTo(1);
        assertThat(rows(dadsId)).isEqualTo(dadsRows);

        // The versions: one per written item, at R, cause RESTORE, by him.
        assertThat(count("SELECT count(*) FROM record_version WHERE ledger_id = ? AND revision = ? AND cause = 'RESTORE' "
                + "AND actor_member = ?", family, r, mum)).isEqualTo(count("SELECT count(*) FROM restore_item "
                + "WHERE run_id = ?", familyRunId));
        assertThat(count("SELECT count(*) FROM record_version WHERE ledger_id = ? AND revision = ? AND op = 'RESTORE' "
                + "AND restored_from IS NOT NULL", family, r)).isEqualTo(6);
        assertThat(count("SELECT count(*) FROM restore_run WHERE id = ? AND kind = 'BOOK' AND snapshot_id IS NULL "
                + "AND before_snapshot_id IS NULL AND parent_run_id = ? AND actor_member = ? AND target_revision = ?",
                familyRunId, run, mum, m)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM restore_run WHERE id = ? AND (counts -> 'family' -> ?) IS NOT NULL",
                run, String.valueOf(family))).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM family_record WHERE ledger_id = ? AND last_revision = ?", family, r))
                .isEqualTo(6);

        // BEFORE_RESTORE holds the whole book, at the revisions before the restore.
        long beforeSnapshot = result.get("beforeSnapshotId").asLong();
        assertThat(count("SELECT revision FROM snapshot WHERE id = ?", beforeSnapshot)).isEqualTo(personalRevision);
        assertThat(count("SELECT revision FROM snapshot_ledger WHERE snapshot_id = ? AND ledger_id = ?",
                beforeSnapshot, family)).isEqualTo(familyRevision);

        // Events and notifications.
        assertThat(count("SELECT count(*) FROM activity_event WHERE actor_sub = ? AND kind = 'RESTORE' AND ledger_id = ? "
                + "AND revision = ? AND (details->>'runId')::bigint = ? AND NOT jsonb_exists(details, 'name')", alice, family, r,
                familyRunId)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM activity_event WHERE actor_sub = ? AND kind = 'RESTORE' "
                + "AND ledger_id IS NULL AND (details->>'runId')::bigint = ?", alice, run)).isEqualTo(1);
        JsonNode note = ok(get(bob, "/api/notifications")).get("content").get(0);
        assertThat(note.get("kind").asText()).isEqualTo("FAMILY_RESTORED");
        assertThat(note.get("text").asText()).isEqualTo("Mum restored their records in the family budget");
        assertThat(note.get("fromRevision").asLong()).isEqualTo(r);
        assertThat(note.get("toRevision").asLong()).isEqualTo(r);
        assertThat(note.get("changesCount").asInt()).isEqualTo(10);
        assertThat(count("SELECT count(*) FROM notification n JOIN ledger_member m ON m.id = n.recipient_member_id "
                + "WHERE n.ledger_id = ? AND n.kind = 'FAMILY_RESTORED' AND m.id = ?", family, mum)).isZero();
        othersAccept();
        everyLedgerIsWhole(alice, bob);

        // The undo: the BEFORE_RESTORE snapshot gives back the budget and his books as they were.
        catchUp(alice);
        restore(alice, beforeSnapshot);
        othersAccept();
        assertThat(familyState()).isEqualTo(before);
        assertThat(books(alice)).isEqualTo(aliceBefore);
        // The other member's books too, after his Accept where acceptance is on.
        assertThat(books(bob)).isEqualTo(bobBefore);
        assertThat(rows(dadsId)).isEqualTo(dadsRows);
        everyLedgerIsWhole(alice, bob);
    }

    @Test
    void aReturnedRecordHisPaymentGoesToPaidLater() throws IOException {
        JsonNode paid = record(alice, "2026-09-10", groceries, "30", mum, cash(alice));
        long snapshot = snapshot(alice);
        remove(alice, paid);

        Done done = restore(alice, snapshot);

        assertThat(budget(done.preview(), family).get("paymentLater").asInt()).isEqualTo(1);
        JsonNode back = ok(get(alice, uri + "/records/" + paid.get("id").asLong()));
        assertThat(back.get("yourPayment").get("later").asBoolean()).isTrue();
        assertThat(back.get("yourPayment").get("amount").asText()).isEqualTo("30.00");
        othersAccept();
        everyLedgerIsWhole(alice, bob);
    }

    /**
     * D-1358, D-1360: Kid paid; he deleted the record after the snapshot; then the seat is taken by an account (written
     * with plain SQL, as a claim leaves it). The restore puts Kid's payment on their "paid later"; with acceptance on,
     * their Accept does.
     */
    @Test
    void anotherMembersGonePaymentGoesToTheirPaidLater() throws IOException {
        JsonNode paid = record(alice, "2026-09-10", groceries, "30", kid, "");
        long snapshot = snapshot(alice);
        remove(alice, paid);
        String carol = newUser();
        ok(get(carol, "/api/accounts"));
        rawSql("UPDATE ledger_member SET user_sub = ?, claimed_seat = TRUE, join_date = DATE '2026-09-01', "
                + "accepted_revision = (SELECT revision FROM ledger WHERE id = ?) WHERE id = ?", carol, family, kid);

        Done done = restore(alice, snapshot);

        assertThat(budget(done.preview(), family).get("paymentLater").asInt()).isEqualTo(1);
        if (accepting()) {
            assertThat(ok(get(carol, uri + "/records/" + paid.get("id").asLong())).get("pendingForMe").asBoolean())
                    .isTrue();
            assertThat(ok(post(carol, uri + "/accept", "{}")).get("accepted").asInt()).isEqualTo(1);
        }
        JsonNode theirs = ok(get(carol, uri + "/records/" + paid.get("id").asLong()));
        assertThat(theirs.get("yourPayment").get("later").asBoolean()).isTrue();
        assertThat(theirs.get("yourPayment").get("amount").asText()).isEqualTo("30.00");
        othersAccept();
        everyLedgerIsWhole(alice, bob, carol);
    }

    /** Another member's payment on their own account in another currency stays as it is through a comment's restore. */
    @Test
    void anotherMembersSideInAnotherCurrencyIsKeptThroughACommentRestore() throws IOException {
        long dollars = body(post(bob, "/api/accounts", """
                {"code": "USD_CASH", "name": "Dollars", "type": "ASSET", "defaultCurrency": "USD"}"""),
                HttpStatus.CREATED).get("id").asLong();
        catchUp(bob);
        JsonNode dads = created(post(bob, uri + "/records", """
                {"date": "2026-09-10", "categoryId": %d, "amount": "30", "payerMemberId": %d,
                 "paymentAccountId": %d, "accountAmount": "33.00"}""".formatted(groceries, dad, dollars)));
        catchUp(alice);
        long snapshot = snapshot(alice);
        // An owner's change of the comment of Dad's expense: his payment stays where it is.
        rawSql("UPDATE ledger_member SET role = 'OWNER' WHERE id = ?", mum);
        edit(alice, dads, """
                {"comment": "Mum's note"}""");
        long id = dads.get("id").asLong();
        List<String> side = jdbc.sql("SELECT original_amount::text || ' ' || original_currency FROM family_record "
                + "WHERE id = ?").param(id).query(String.class).list();
        List<String> dadsBooks = books(bob);

        restore(alice, snapshot);

        assertThat(jdbc.sql("SELECT original_amount::text || ' ' || original_currency FROM family_record WHERE id = ?")
                .param(id).query(String.class).list()).isEqualTo(side).containsExactly("33.0000 USD");
        assertThat(ok(get(bob, uri + "/records/" + id)).get("comment").isNull()).isTrue();
        othersAccept();
        assertThat(books(bob)).isEqualTo(dadsBooks);
        everyLedgerIsWhole(alice, bob);
    }

    @Test
    void sharesAreRecalculatedForTodaysMembersAsThePreviewSaid() throws IOException {
        JsonNode halves = created(post(alice, uri + "/records", expense("2026-09-11", groceries, "10.01", kid, "",
                "{\"method\": \"PERCENT\", \"shares\": [{\"memberId\": %d, \"basisPoints\": 5000}, {\"memberId\": %d, \"basisPoints\": 5000}]}"
                        .formatted(mum, dad))));
        long snapshot = snapshot(alice);
        edit(alice, halves, """
                {"comment": "two"}""");
        catchUp(alice);
        catchUp(bob);
        // Mum's join date moves after Dad's (as a member who left and returned): the odd cent moves to Dad.
        rawSql("UPDATE ledger_member SET status = 'LEFT', role = 'MEMBER', left_date = DATE '2026-09-04' WHERE id = ?",
                mum);
        rawSql("UPDATE ledger_member SET status = 'ACTIVE', role = 'OWNER', left_date = NULL, "
                + "join_date = DATE '2026-09-05' WHERE id = ?", mum);

        Done done = restore(alice, snapshot);

        JsonNode home = budget(done.preview(), family);
        assertThat(home.get("recalculated").asInt()).isEqualTo(1);
        assertThat(home.get("items").get("RESTORED").get(0).get("recalculated").asBoolean()).isTrue();
        assertThat(shares(ok(get(alice, uri + "/records/" + halves.get("id").asLong()))))
                .containsExactlyInAnyOrder("Mum 5.00 5000", "Dad 5.01 5000");
        othersAccept();
        everyLedgerIsWhole(alice, bob);
    }

    @Test
    void aBudgetWithNothingToWriteTakesNoRevisionAndIsInTheUndoSnapshot() throws IOException {
        long away = newFamily(alice, """
                {"name": "Away", "baseCurrency": "EUR", "displayName": "Me", "startDate": "2026-09-01",
                 "categoryIds": []}""").get("id").asLong();
        join(away, bob, "Dad", "OWNER", LocalDate.of(2026, 9, 1));
        JsonNode entry = newEntry(alice, """
                {"kind": "EXPENSE", "entryDate": "2026-09-10", "memo": "one", "accountId": %d,
                 "currency": "EUR", "amount": "5.00", "categoryId": %d}""".formatted(accountId(alice, "CASH"),
                personalCategory(alice, "BOOKS")));
        long snapshot = snapshot(alice);
        ok(put(alice, "/api/entries/" + entry.get("id").asLong() + "?version=" + entry.get("version").asLong(), """
                {"kind": "EXPENSE", "entryDate": "2026-09-11", "memo": "two", "accountId": %d,
                 "currency": "EUR", "amount": "6.00", "categoryId": %d}""".formatted(accountId(alice, "CASH"),
                personalCategory(alice, "BOOKS"))));
        long homeRevision = revision(family);
        long awayRevision = revision(away);

        JsonNode result = restore(alice, snapshot).result();

        assertThat(result.has("families")).isFalse();
        assertThat(result.get("counts").get("RESTORED").asInt()).isEqualTo(1);
        assertThat(revision(family)).isEqualTo(homeRevision);
        assertThat(revision(away)).isEqualTo(awayRevision);
        assertThat(count("SELECT count(*) FROM restore_run WHERE ledger_id IN (?, ?)", family, away)).isZero();
        assertThat(count("SELECT count(*) FROM activity_event WHERE ledger_id IN (?, ?) AND kind = 'RESTORE'", family,
                away)).isZero();
        assertThat(count("SELECT count(*) FROM notification WHERE ledger_id IN (?, ?) AND kind = 'FAMILY_RESTORED'",
                family, away)).isZero();
        assertThat(jdbc.sql("SELECT ledger_id FROM snapshot_ledger WHERE snapshot_id = ? ORDER BY ledger_id")
                .param(result.get("beforeSnapshotId").asLong()).query(Long.class).list())
                .containsExactly(Math.min(family, away), Math.max(family, away));
    }

    @Test
    void aPersonalEntryAndTheFamilyCategoryItUsesAreRestoredTogether() throws IOException {
        long toys = newCategory(alice, "TOYS");
        JsonNode entry = newEntry(alice, """
                {"kind": "EXPENSE", "entryDate": "2026-09-10", "memo": "with a family category", "accountId": %d,
                 "currency": "EUR", "amount": "5.00", "categoryId": %d}""".formatted(accountId(alice, "CASH"), toys));
        long snapshot = snapshot(alice);
        ok(put(alice, "/api/entries/" + entry.get("id").asLong() + "?version=" + entry.get("version").asLong(), """
                {"kind": "EXPENSE", "entryDate": "2026-09-10", "memo": "moved", "accountId": %d,
                 "currency": "EUR", "amount": "5.00", "categoryId": %d}""".formatted(accountId(alice, "CASH"),
                personalCategory(alice, "BOOKS"))));
        assertThat(delete(alice, uri + "/categories/" + toys)).hasStatus(HttpStatus.NO_CONTENT);

        Done done = restore(alice, snapshot);

        assertThat(done.result().get("counts").get("RESTORED").asInt()).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM posting WHERE entry_id = ? AND category_id = ?",
                entry.get("id").asLong(), toys)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM category WHERE id = ? AND user_id IS NULL", toys)).isEqualTo(1);
        othersAccept();
        everyLedgerIsWhole(alice, bob);
    }

    /** D-1323, D-1324: an imported record RESTORED keeps its import keys, stamped; one ARCHIVED loses all five. */
    @Test
    void theImportColumnsOfARestoredRecordAreKeptAndOfAnArchivedOneCleared() throws IOException {
        JsonNode kept = record(alice, "2026-09-10", groceries, "30", kid, "");
        long id = kept.get("id").asLong();
        imported(id, "xls:test:1");
        long snapshot = snapshot(alice);
        edit(alice, kept, """
                {"comment": "edited in the app"}""");
        JsonNode later = record(alice, "2026-09-11", groceries, "20", kid, "");
        imported(later.get("id").asLong(), "xls:test:2");

        restore(alice, snapshot);

        assertThat(jdbc.sql("""
                SELECT external_ref || ' ' || content_hash || ' ' || (imported_version = version)::text
                       || ' ' || imported_by_member_id
                FROM family_record WHERE id = ?""").param(id).query(String.class).single())
                .isEqualTo("xls:test:1 " + "a".repeat(64) + " true " + mum);
        assertThat(count("""
                SELECT count(*) FROM family_record WHERE id = ? AND deleted_at IS NOT NULL AND external_ref IS NULL
                  AND content_hash IS NULL AND imported_version IS NULL AND imported_by_member_id IS NULL
                  AND imported_at IS NULL""", later.get("id").asLong())).isEqualTo(1);
        othersAccept();
        everyLedgerIsWhole(alice, bob);
    }

    /** The record's five import columns as an import leaves them, with his IMPORT-like version of it. */
    private void imported(long id, String ref) {
        rawSql("""
                UPDATE family_record SET external_ref = ?, content_hash = repeat('a', 64), imported_version = version,
                       imported_by_member_id = ?, imported_at = now()
                WHERE id = ?""", ref, mum, id);
        seed(RecordType.FAMILY_RECORD, id, "UPDATE", content(RecordType.FAMILY_RECORD, id), mum);
    }

    // --- Refusals ---

    @Test
    void theStaleChecksCoverEveryLedger() throws IOException {
        JsonNode record = record(alice, "2026-09-10", groceries, "30", kid, "");
        long snapshot = snapshot(alice);
        edit(alice, record, """
                {"comment": "changed"}""");
        JsonNode preview = preview(alice, snapshot);
        long personal = personalLedger(alice);
        long p = preview.get("atRevisions").get(String.valueOf(personal)).asLong();
        long f = preview.get("atRevisions").get(String.valueOf(family)).asLong();
        Map<String, Long> versions = state();

        // atRevision alone with a budget in the restore: stale, saying what to send.
        JsonNode alone = body(restoreWith(alice, snapshot, "{\"atRevision\": " + p + "}"), HttpStatus.CONFLICT);
        assertThat(alone.get("code").asText()).isEqualTo(RestoreService.STALE);
        assertThat(alone.get("detail").asText()).isEqualTo("Preview the restore again and send its atRevisions.");
        // A missing, an extra and a wrong revision: stale.
        for (String body : List.of("{\"atRevisions\": {\"" + personal + "\": " + p + "}}",
                "{\"atRevisions\": {\"" + personal + "\": " + p + ", \"" + family + "\": " + f + ", \"1\": 0}}",
                "{\"atRevisions\": {\"" + personal + "\": " + p + ", \"" + family + "\": " + (f - 1) + "}}",
                "{\"atRevision\": " + p + ", \"atRevisions\": {\"" + personal + "\": " + p + "}}")) {
            JsonNode problem = body(restoreWith(alice, snapshot, body), HttpStatus.CONFLICT);
            assertThat(problem.get("code").asText()).as(body).isEqualTo(RestoreService.STALE);
            assertThat(problem.get("detail").asText()).isEqualTo("The ledger changed since the preview; preview again.");
        }
        // Neither: 400.
        assertThat(restoreWith(alice, snapshot, "{}")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(state()).isEqualTo(versions);
        // Both, atRevisions decides.
        ok(restoreWith(alice, snapshot, at(preview).replaceFirst("\\{", "{\"atRevision\": 0, ")));
        othersAccept();
    }

    /** A budget joined after the preview: its revision isn't in atRevisions, so the restore is stale. */
    @Test
    void aBudgetJoinedAfterThePreviewIsStale() throws IOException {
        long snapshot = snapshot(alice);
        JsonNode preview = preview(alice, snapshot);
        long other = newFamily(bob, """
                {"name": "Other", "baseCurrency": "EUR", "displayName": "Dad", "startDate": "2026-09-01",
                 "categoryIds": []}""").get("id").asLong();
        long joined = join(other, alice, "Mum", "MEMBER", LocalDate.of(2026, 9, 1));
        rawSql("INSERT INTO snapshot_ledger (snapshot_id, ledger_id, revision, member_id) VALUES (?, ?, ?, ?)",
                snapshot, other, revision(other), joined);

        assertThat(body(restoreWith(alice, snapshot, at(preview)), HttpStatus.CONFLICT).get("code").asText())
                .isEqualTo(RestoreService.STALE);
    }

    private Map<String, Long> state() {
        Map<String, Long> state = new TreeMap<>();
        for (String table : List.of("record_version", "snapshot", "restore_run", "family_record")) {
            state.put(table, count("SELECT count(*) FROM " + table + " WHERE ledger_id IN (?, ?)",
                    personalLedger(alice), family));
        }
        state.put("revisions", revision(family) + revision(personalLedger(alice)));
        return state;
    }

    /** A member of the target who is FORMER now: the preview names him, the restore answers 422 and writes nothing. */
    @Test
    void aTargetThatNamesAFormerMemberIsBlocked() throws IOException {
        long gran = body(post(alice, uri + "/members", """
                {"displayName": "Gran"}"""), HttpStatus.CREATED).get("id").asLong();
        JsonNode record = created(post(alice, uri + "/records", expense("2026-09-10", groceries, "30", kid, "",
                "{\"method\": \"PERCENT\", \"shares\": [{\"memberId\": %d, \"basisPoints\": 5000}, {\"memberId\": %d, \"basisPoints\": 5000}]}"
                        .formatted(mum, gran))));
        long snapshot = snapshot(alice);
        edit(alice, record, """
                {"split": {"method": "ONE_MEMBER", "memberId": %d}}""".formatted(kid));
        long id = record.get("id").asLong();
        // Gone with her data (as the release of a membership leaves it): FORMER, final.
        rawSql("UPDATE ledger_member SET status = 'FORMER', display_name = 'Former member', share_bp = NULL, "
                + "left_date = DATE '2026-09-20' WHERE id = ?", gran);
        JsonNode preview = preview(alice, snapshot);
        assertThat(blockers(preview)).containsExactly("FAMILY_MEMBER_NOT_ACTIVE: family record " + id
                + " names Former member, who is no longer in the family budget");
        Map<String, Long> versions = state();
        List<String> rows = rows(id);

        JsonNode refused = body(restoreWith(alice, snapshot, at(preview)), HttpStatus.UNPROCESSABLE_ENTITY);

        assertThat(refused.get("restorable").asBoolean()).isFalse();
        assertThat(refused.get("violations").get(0).asText())
                .isEqualTo("family record " + id + " names Former member, who is no longer in the family budget");
        assertThat(state()).isEqualTo(versions);
        assertThat(rows(id)).isEqualTo(rows);
    }
}
