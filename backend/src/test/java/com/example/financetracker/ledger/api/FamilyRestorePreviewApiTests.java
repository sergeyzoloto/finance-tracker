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
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * HIST-4 book snapshots, part b (ADR 0006, 15.4, 15.12; D-1308 to D-1315, D-1350 to D-1356): the preview of a book
 * snapshot plans every family budget of the snapshot he is still ACTIVE in. Each outcome of a family record and a family
 * category, KEPT_OTHER_MEMBER for another member's edit, import or restore and for a version with no actor, a skipped
 * budget, "paid later", the shares recalculated for today's members, each blocker with its exact text, the restore
 * that now writes the family records (part c, the 409 of part b gone) and a book with no family write restoring its
 * personal ledger, and a preview that writes nothing.
 * {@link FamilyRestorePreviewAcceptingApiTests} runs them all with acceptance on, and adds FAMILY_PENDING_CHANGES.
 */
class FamilyRestorePreviewApiTests extends FamilyApiTest {

    /** With acceptance on, the member accepts what is pending for him (the author rule); off, nothing to do. */
    void catchUp(String user) throws IOException {
        // Acceptance off: nothing is ever pending.
    }

    // --- Helpers ---

    private long personalLedger(String user) {
        return jdbc.sql("SELECT ledger_id FROM ledger_member WHERE user_sub = ? AND ledger_type = 'PERSONAL'")
                .param(user).query(Long.class).single();
    }

    long revision(long ledger) {
        return jdbc.sql("SELECT revision FROM ledger WHERE id = ?").param(ledger).query(Long.class).single();
    }

    private long count(String sql, Object... params) {
        var statement = jdbc.sql(sql);
        for (Object param : params) {
            statement = statement.param(param);
        }
        return statement.query(Long.class).single();
    }

    long snapshot(String user) throws IOException {
        return body(post(user, "/api/snapshots", "{}"), HttpStatus.CREATED).get("id").asLong();
    }

    JsonNode preview(String user, long snapshot) throws IOException {
        return ok(post(user, "/api/snapshots/" + snapshot + "/restore-preview", "{}"));
    }

    /** The family budget's part of the preview. */
    JsonNode budget(JsonNode preview, long ledger) {
        for (JsonNode budget : preview.get("families")) {
            if (budget.get("ledgerId").asLong() == ledger) {
                return budget;
            }
        }
        throw new AssertionError("no family budget " + ledger + " in the preview");
    }

    static int count(JsonNode budget, String outcome) {
        return budget.get("counts").get(outcome).asInt();
    }

    static List<String> items(JsonNode budget, String outcome) {
        List<String> items = new ArrayList<>();
        budget.get("items").get(outcome).forEach(i -> items.add(i.get("recordType").asText() + " "
                + i.get("recordId").asLong()));
        return items;
    }

    /** The budget's (or the personal part's) blockers as "CODE type id: message". */
    static List<String> blockers(JsonNode part) {
        List<String> blockers = new ArrayList<>();
        part.get("blockers").forEach(b -> blockers.add(b.get("reason").asText() + " "
                + (b.get("recordType").isNull() ? "-" : b.get("recordType").asText()) + " "
                + (b.get("recordId").isNull() ? "-" : String.valueOf(b.get("recordId").asLong())) + ": "
                + b.get("message").asText()));
        return blockers;
    }

    /** Every outcome's count, as a map. */
    static Map<String, Integer> counts(JsonNode budget) {
        Map<String, Integer> counts = new TreeMap<>();
        budget.get("counts").properties().forEach(e -> counts.put(e.getKey(), e.getValue().asInt()));
        return counts;
    }

    static Map<String, Integer> expected(Object... pairs) {
        Map<String, Integer> counts = new TreeMap<>();
        for (String outcome : List.of("RESTORED", "RETURNED", "DELETED", "ARCHIVED", "UNCHANGED", "KEPT",
                "KEPT_OTHER_MEMBER")) {
            counts.put(outcome, 0);
        }
        for (int i = 0; i < pairs.length; i += 2) {
            counts.put((String) pairs[i], (Integer) pairs[i + 1]);
        }
        return counts;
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
                {"code": "%s", "name": "%s", "type": "EXPENSE"}""".formatted(code, code.charAt(0)
                + code.substring(1).toLowerCase(java.util.Locale.ROOT))), HttpStatus.CREATED).get("id").asLong();
    }

    String cash(String user) throws IOException {
        return "\"paymentAccountId\": " + accountId(user, "CASH") + ",";
    }

    /** The live record or category as its version's content. */
    Map<String, Object> content(RecordType type, long id) {
        return new LinkedHashMap<>(recordContents.load(type, family, id).orElseThrow());
    }

    /**
     * A version written with plain SQL at the family budget's revision now, as the test chooses it: content, operation,
     * actor and cause (its hash is the content's).
     */
    void seed(RecordType type, long id, String op, Map<String, Object> content, Long actor, String actorKind,
            String cause) {
        String text = Canonical.text(content);
        jdbc.sql("""
                INSERT INTO record_version (ledger_id, record_type, record_id, seq, revision, op, content, content_hash,
                                            content_ver, actor_kind, actor_member, cause)
                VALUES (?, ?, ?, (SELECT coalesce(max(seq), 0) + 1 FROM record_version
                                  WHERE ledger_id = ? AND record_type = ? AND record_id = ?),
                        (SELECT revision FROM ledger WHERE id = ?), ?, CAST(? AS jsonb), sha256(convert_to(?, 'UTF8')),
                        1, ?, ?, ?)""")
                .param(family).param(type.name()).param(id).param(family).param(type.name()).param(id).param(family)
                .param(op).param(text).param(text).param(actorKind).param(actor).param(cause).update();
        if (type == RecordType.FAMILY_RECORD) {
            stampCounters(family, id);
        }
    }

    /** A book snapshot written with plain SQL at the revisions the test chooses (a cut no real snapshot takes). */
    long craftedSnapshot(long personalRevision, long familyRevision) {
        long personal = personalLedger(alice);
        long member = jdbc.sql("SELECT id FROM ledger_member WHERE ledger_id = ?").param(personal).query(Long.class)
                .single();
        long id = jdbc.sql("""
                INSERT INTO snapshot (ledger_id, revision, name, kind, created_by)
                VALUES (?, ?, 'Crafted', 'MANUAL', ?) RETURNING id""").param(personal).param(personalRevision)
                .param(member).query(Long.class).single();
        jdbc.sql("INSERT INTO snapshot_ledger (snapshot_id, ledger_id, revision, member_id) VALUES (?, ?, ?, ?)")
                .param(id).param(family).param(familyRevision).param(mum).update();
        return id;
    }

    /** The member leaves and comes back on the date: the one way a join date changes (V5's check). */
    void returnsOn(long member, String joinDate) {
        // An owner and a share of the split rule are an ACTIVE member's (V5, V6): away, neither; back, as they were.
        String role = jdbc.sql("SELECT role FROM ledger_member WHERE id = ?").param(member).query(String.class)
                .single();
        Integer share = jdbc.sql("SELECT share_bp FROM ledger_member WHERE id = ?").param(member)
                .query(Integer.class).optional().orElse(null);
        rawSql("UPDATE ledger_member SET status = 'LEFT', role = 'MEMBER', share_bp = NULL, "
                + "left_date = DATE '2026-09-30' WHERE id = ?", member);
        rawSql("UPDATE ledger_member SET status = 'ACTIVE', role = ?, share_bp = ?, left_date = NULL, "
                + "join_date = CAST(? AS date) WHERE id = ?", role, share, joinDate, member);
    }

    private JsonNode personalEntry(String user, long category) throws IOException {
        return newEntry(user, """
                {"kind": "EXPENSE", "entryDate": "2026-09-10", "memo": "with a family category", "accountId": %d,
                 "currency": "EUR", "amount": "5.00", "categoryId": %d}""".formatted(accountId(user, "CASH"), category));
    }

    private JsonNode editEntry(String user, JsonNode entry, long category) throws IOException {
        return ok(put(user, "/api/entries/" + entry.get("id").asLong() + "?version=" + entry.get("version").asLong(), """
                {"kind": "EXPENSE", "entryDate": "2026-09-10", "memo": "moved", "accountId": %d,
                 "currency": "EUR", "amount": "5.00", "categoryId": %d}""".formatted(accountId(user, "CASH"), category)));
    }

    // --- Outcomes ---

    @Test
    void eachOutcomeOfAFamilyRecordAndCategoryIsCountedAndListed() throws IOException {
        JsonNode restored = record(alice, "2026-09-10", groceries, "30", kid, "");
        JsonNode returned = record(alice, "2026-09-11", groceries, "12", kid, "");
        JsonNode same = created(post(alice, uri + "/records", """
                {"date": "2026-09-12", "categoryId": %d, "amount": "9", "payerMemberId": %d, "comment": "c"}"""
                .formatted(groceries, kid)));
        JsonNode deleted = record(alice, "2026-09-13", groceries, "7", kid, "");
        long toys = newCategory(alice, "TOYS");
        // Deleted at the snapshot (a version that says so), live now: DELETED.
        Map<String, Object> gone = content(RecordType.FAMILY_RECORD, deleted.get("id").asLong());
        gone.put("deleted", true);
        seed(RecordType.FAMILY_RECORD, deleted.get("id").asLong(), "DELETE", gone, mum, "USER", "EDIT");
        long snapshot = snapshot(alice);
        long m = revision(family);

        edit(alice, restored, """
                {"comment": "after the snapshot"}""");
        remove(alice, returned);
        edit(alice, same, """
                {"comment": "x"}""");
        edit(alice, same, """
                {"comment": "c"}""");
        JsonNode archived = record(alice, "2026-09-14", groceries, "5", kid, "");
        remove(alice, record(alice, "2026-09-15", groceries, "6", kid, ""));
        ok(patch(alice, uri + "/categories/" + rent, """
                {"name": "Rent and bills"}"""));
        assertThat(delete(alice, uri + "/categories/" + toys)).hasStatus(HttpStatus.NO_CONTENT);
        long fresh = newCategory(alice, "FRESH");
        long used = newCategory(alice, "USED");
        JsonNode usesIt = record(alice, "2026-09-16", used, "4", kid, "");
        // His version after M that makes it live again, as it is now (so no drift: HistoryService's lazy rule).
        seed(RecordType.FAMILY_RECORD, deleted.get("id").asLong(), "UPDATE",
                content(RecordType.FAMILY_RECORD, deleted.get("id").asLong()), mum, "USER", "EDIT");

        JsonNode preview = preview(alice, snapshot);
        JsonNode home = budget(preview, family);

        assertThat(home.get("name").asText()).isEqualTo("Home");
        assertThat(counts(home)).isEqualTo(expected("RESTORED", 2, "RETURNED", 2, "DELETED", 1, "ARCHIVED", 3,
                "UNCHANGED", 2, "KEPT", 1));
        assertThat(items(home, "RESTORED")).containsExactly("FAMILY_RECORD " + restored.get("id").asLong(),
                "FAMILY_CATEGORY " + rent);
        assertThat(items(home, "RETURNED")).containsExactly("FAMILY_RECORD " + returned.get("id").asLong(),
                "FAMILY_CATEGORY " + toys);
        assertThat(items(home, "DELETED")).containsExactly("FAMILY_RECORD " + deleted.get("id").asLong());
        assertThat(items(home, "ARCHIVED")).containsExactly("FAMILY_RECORD " + archived.get("id").asLong(),
                "FAMILY_RECORD " + usesIt.get("id").asLong(), "FAMILY_CATEGORY " + fresh);
        assertThat(home.get("items").has("KEPT")).isFalse();
        assertThat(home.get("keptOtherMember")).isEmpty();
        assertThat(blockers(home)).isEmpty();
        assertThat(home.get("paymentLater").asInt()).isZero();
        assertThat(home.has("paymentLaterNote")).isFalse();
        assertThat(home.get("recalculated").asInt()).isZero();
        assertThat(preview.get("skippedBudgets")).isEmpty();
        assertThat(preview.get("restorable").asBoolean()).isTrue();
        // Every ledger's revision now, the personal one included (D-1313); the budget's M is behind it.
        assertThat(preview.get("atRevisions").get(String.valueOf(family)).asLong()).isEqualTo(revision(family))
                .isGreaterThan(m);
        assertThat(preview.get("atRevisions").get(String.valueOf(personalLedger(alice))).asLong())
                .isEqualTo(preview.get("atRevision").asLong());
        assertThat(preview.get("atRevisions")).hasSize(2);
        // The personal part answers as in 2b.
        assertThat(preview.get("counts").get("RESTORED").asInt()).isZero();
    }

    @Test
    void aRecordAnotherMemberEditedImportedOrRestoredIsKeptWithTheirName() throws IOException {
        JsonNode byDad = record(bob, "2026-09-10", groceries, "30", kid, "");
        catchUp(alice);
        JsonNode imported = record(alice, "2026-09-11", groceries, "20", kid, "");
        JsonNode restoredByDad = record(alice, "2026-09-12", groceries, "16", kid, "");
        JsonNode baseline = record(alice, "2026-09-13", groceries, "14", kid, "");
        JsonNode reconciled = record(alice, "2026-09-14", groceries, "13", kid, "");
        JsonNode mixed = record(alice, "2026-09-15", groceries, "11", kid, "");
        long snapshot = snapshot(alice);

        catchUp(bob);
        edit(bob, byDad, """
                {"comment": "Dad's"}""");
        catchUp(alice);
        long[] ids = {imported.get("id").asLong(), restoredByDad.get("id").asLong(), baseline.get("id").asLong(),
                reconciled.get("id").asLong(), mixed.get("id").asLong()};
        seed(RecordType.FAMILY_RECORD, ids[0], "UPDATE", content(RecordType.FAMILY_RECORD, ids[0]), dad, "IMPORT",
                "IMPORT");
        seed(RecordType.FAMILY_RECORD, ids[1], "RESTORE", content(RecordType.FAMILY_RECORD, ids[1]), dad, "USER",
                "RESTORE");
        seed(RecordType.FAMILY_RECORD, ids[2], "BASELINE", content(RecordType.FAMILY_RECORD, ids[2]), null, "SYSTEM",
                "BASELINE");
        // His own version and one with no actor: nobody can tell whose the second change was (D-1354).
        edit(alice, reconciled, """
                {"comment": "mine"}""");
        seed(RecordType.FAMILY_RECORD, ids[3], "UPDATE", content(RecordType.FAMILY_RECORD, ids[3]), null, "SYSTEM",
                "RECONCILE");
        edit(alice, mixed, """
                {"comment": "mine too"}""");
        seed(RecordType.FAMILY_RECORD, ids[4], "UPDATE", content(RecordType.FAMILY_RECORD, ids[4]), dad, "IMPORT",
                "IMPORT");
        seed(RecordType.FAMILY_RECORD, ids[4], "UPDATE", content(RecordType.FAMILY_RECORD, ids[4]), null, "SYSTEM",
                "RECONCILE");

        JsonNode home = budget(preview(alice, snapshot), family);

        assertThat(counts(home)).isEqualTo(expected("KEPT_OTHER_MEMBER", 6));
        Map<Long, String> kept = new TreeMap<>();
        home.get("keptOtherMember").forEach(k -> kept.put(k.get("recordId").asLong(), k.get("recordType").asText()
                + " | " + k.get("label").asText() + " | " + (k.get("member").isNull() ? "null"
                        : k.get("member").asText())));
        Map<Long, String> wanted = new TreeMap<>();
        wanted.put(byDad.get("id").asLong(), "FAMILY_RECORD | expense of 2026-09-10, 30.00 EUR | Dad");
        wanted.put(ids[0], "FAMILY_RECORD | expense of 2026-09-11, 20.00 EUR | Dad");
        wanted.put(ids[1], "FAMILY_RECORD | expense of 2026-09-12, 16.00 EUR | Dad");
        wanted.put(ids[2], "FAMILY_RECORD | expense of 2026-09-13, 14.00 EUR | null");
        wanted.put(ids[3], "FAMILY_RECORD | expense of 2026-09-14, 13.00 EUR | null");
        wanted.put(ids[4], "FAMILY_RECORD | expense of 2026-09-15, 11.00 EUR | Dad");
        assertThat(kept).isEqualTo(wanted);
        assertThat(blockers(home)).isEmpty();
    }

    /** D-1354: another actor with no member row (gone with his data) reads "Former member". */
    @Test
    void aRecordChangedByAMemberWithNoRowNamesAFormerMember() throws IOException {
        JsonNode record = record(alice, "2026-09-10", groceries, "30", kid, "");
        long snapshot = snapshot(alice);
        long id = record.get("id").asLong();
        edit(alice, record, """
                {"comment": "mine"}""");
        long gone = jdbc.sql("SELECT coalesce(max(id), 0) + 1000000 FROM ledger_member").query(Long.class).single();
        seed(RecordType.FAMILY_RECORD, id, "UPDATE", content(RecordType.FAMILY_RECORD, id), gone, "USER", "EDIT");

        JsonNode home = budget(preview(alice, snapshot), family);

        assertThat(counts(home)).isEqualTo(expected("KEPT_OTHER_MEMBER", 1));
        assertThat(home.get("keptOtherMember").get(0).get("member").asText()).isEqualTo("Former member");
    }

    /** D-1309: a record deleted at the snapshot and deleted now is UNCHANGED, whatever he did in between. */
    @Test
    void aRecordDeletedThenAndNowIsUnchanged() throws IOException {
        JsonNode record = record(alice, "2026-09-10", groceries, "30", kid, "");
        remove(alice, record);
        long snapshot = snapshot(alice);
        record(alice, "2026-09-11", groceries, "5", kid, "");
        long id = record.get("id").asLong();
        // His version after M, as the record is now: deleted.
        seed(RecordType.FAMILY_RECORD, id, "DELETE", content(RecordType.FAMILY_RECORD, id), mum, "USER", "EDIT");

        JsonNode home = budget(preview(alice, snapshot), family);

        assertThat(counts(home)).isEqualTo(expected("UNCHANGED", 1, "ARCHIVED", 1));
        assertThat(blockers(home)).isEmpty();
    }

    @Test
    void aBudgetHeLeftIsSkippedAndHoldsNoRevision() throws IOException {
        long away = newFamily(alice, """
                {"name": "Away", "baseCurrency": "EUR", "displayName": "Me", "startDate": "2026-09-01",
                 "categoryIds": []}""").get("id").asLong();
        join(away, bob, "Dad", "OWNER", java.time.LocalDate.of(2026, 9, 1));
        long snapshot = snapshot(alice);
        assertThat(delete(alice, "/api/family-ledgers/" + away + "/members/me")).hasStatus(HttpStatus.NO_CONTENT);

        JsonNode preview = preview(alice, snapshot);

        assertThat(preview.get("families")).hasSize(1);
        assertThat(preview.get("families").get(0).get("ledgerId").asLong()).isEqualTo(family);
        assertThat(preview.get("skippedBudgets")).hasSize(1);
        JsonNode skipped = preview.get("skippedBudgets").get(0);
        assertThat(skipped.get("ledgerId").asLong()).isEqualTo(away);
        assertThat(skipped.get("name").asText()).isEqualTo("Away");
        assertThat(skipped.get("reason").asText()).isEqualTo("NOT_A_MEMBER");
        assertThat(skipped.get("message").asText())
                .isEqualTo("You are no longer a member of this family budget; its records are left as they are");
        assertThat(preview.get("atRevisions").has(String.valueOf(away))).isFalse();
        assertThat(preview.get("restorable").asBoolean()).isTrue();
    }

    @Test
    void aReturnedRecordHisPaymentGoesToPaidLater() throws IOException {
        JsonNode paid = record(alice, "2026-09-10", groceries, "30", mum, cash(alice));
        JsonNode kept = record(alice, "2026-09-11", groceries, "20", mum, cash(alice));
        long snapshot = snapshot(alice);
        remove(alice, paid);
        edit(alice, kept, """
                {"comment": "his payment stays on his account"}""");

        JsonNode home = budget(preview(alice, snapshot), family);

        assertThat(counts(home)).isEqualTo(expected("RESTORED", 1, "RETURNED", 1));
        assertThat(home.get("paymentLater").asInt()).isEqualTo(1);
        assertThat(home.get("paymentLaterNote").asText())
                .isEqualTo("the payment goes to 'paid later'; choose the account again");
        assertThat(blockers(home)).isEmpty();
    }

    /**
     * D-1312, D-1358: Kid, a seat without an account, paid; he deleted the record after the snapshot; then the seat is
     * taken by an account from before the record's date (written with plain SQL, as a claim leaves it). Kid's payment
     * has no entry now, so it goes to "paid later" too: RETURNED, counted, no blocker.
     */
    @Test
    void aPartnersGonePaymentGoesToPaidLaterToo() throws IOException {
        JsonNode paid = record(alice, "2026-09-10", groceries, "30", kid, "");
        long snapshot = snapshot(alice);
        remove(alice, paid);
        String carol = newUser();
        ok(get(carol, "/api/accounts"));
        String joined = jdbc.sql("SELECT join_date::text FROM ledger_member WHERE id = ?").param(kid)
                .query(String.class).single();
        rawSql("UPDATE ledger_member SET user_sub = ?, claimed_seat = TRUE, join_date = DATE '2026-09-01' WHERE id = ?",
                carol, kid);
        try {
            JsonNode home = budget(preview(alice, snapshot), family);
            assertThat(counts(home)).isEqualTo(expected("RETURNED", 1));
            assertThat(home.get("paymentLater").asInt()).isEqualTo(1);
            assertThat(home.get("paymentLaterNote").asText())
                    .isEqualTo("the payment goes to 'paid later'; choose the account again");
            assertThat(blockers(home)).isEmpty();
        } finally {
            // A seat's join date changes only while it has no account (V5): the account goes first.
            rawSql("UPDATE ledger_member SET user_sub = NULL, claimed_seat = FALSE WHERE id = ?", kid);
            rawSql("UPDATE ledger_member SET join_date = CAST(? AS date) WHERE id = ?", joined, kid);
        }
    }

    @Test
    void sharesAreRecalculatedOnlyWhenTodaysMembersMoveThem() throws IOException {
        JsonNode equal = record(alice, "2026-09-10", groceries, "10", kid, "");
        // 10.01 at 50/50 between Mum and Dad, paid by Kid: the cent goes to the first of them in join order.
        JsonNode halves = created(post(alice, uri + "/records", expense("2026-09-11", groceries, "10.01", kid, "",
                "{\"method\": \"PERCENT\", \"shares\": [{\"memberId\": %d, \"basisPoints\": 5000}, {\"memberId\": %d, \"basisPoints\": 5000}]}"
                        .formatted(mum, dad))));
        long snapshot = snapshot(alice);
        edit(alice, equal, """
                {"comment": "one"}""");
        edit(alice, halves, """
                {"comment": "two"}""");
        // A new split rule and a member added since change nothing (D-12, D-18, D-1350).
        ok(put(alice, uri + "/split-rule", """
                {"rule": "CUSTOM", "shares": [{"memberId": %d, "share": 5000}, {"memberId": %d, "share": 3000},
                                              {"memberId": %d, "share": 2000}]}""".formatted(mum, dad, kid)));
        body(post(alice, uri + "/members", """
                {"displayName": "Grandma"}"""), HttpStatus.CREATED);

        JsonNode home = budget(preview(alice, snapshot), family);
        assertThat(counts(home)).isEqualTo(expected("RESTORED", 2));
        assertThat(home.get("recalculated").asInt()).isZero();
        home.get("items").get("RESTORED").forEach(item -> assertThat(item.has("recalculated")).isFalse());

        // Mum's join date moves after Dad's (as a member who left and returned): the odd cent moves to Dad.
        ok(put(alice, uri + "/split-rule", """
                {"rule": "EQUAL"}"""));
        catchUp(alice);
        returnsOn(mum, "2026-09-05");
        try {
            home = budget(preview(alice, snapshot), family);
            assertThat(home.get("recalculated").asInt()).isEqualTo(1);
            Map<Long, Boolean> recalculated = new TreeMap<>();
            home.get("items").get("RESTORED").forEach(item -> recalculated.put(item.get("recordId").asLong(),
                    item.has("recalculated") && item.get("recalculated").asBoolean()));
            assertThat(recalculated).containsEntry(halves.get("id").asLong(), true)
                    .containsEntry(equal.get("id").asLong(), false);
            assertThat(blockers(home)).isEmpty();
        } finally {
            returnsOn(mum, "2026-09-01");
        }
    }

    // --- Blockers ---

    @Test
    void aRecordFrozenNowIsBlockedAsFrozenOnly() throws IOException {
        JsonNode record = record(alice, "2026-09-10", groceries, "30", kid, "");
        long snapshot = snapshot(alice);
        edit(alice, record, """
                {"comment": "changed"}""");
        long id = record.get("id").asLong();
        // His counter goes with his status (V21): he is caught up before he leaves.
        catchUp(bob);
        jdbc.sql("UPDATE ledger_member SET status = 'LEFT', left_date = DATE '2026-09-20' WHERE id = ?").param(dad)
                .update();
        try {
            JsonNode preview = preview(alice, snapshot);
            assertThat(blockers(budget(preview, family))).containsExactly("FAMILY_RECORD_FROZEN FAMILY_RECORD " + id
                    + ": family record " + id + " is frozen: a member it involves has left the family budget");
            assertThat(preview.get("restorable").asBoolean()).isFalse();
            assertThat(preview.get("blockers")).isEmpty();
        } finally {
            jdbc.sql("UPDATE ledger_member SET status = 'ACTIVE', left_date = NULL WHERE id = ?").param(dad).update();
        }
    }

    @Test
    void aTargetThatNamesAMemberWhoLeftIsBlocked() throws IOException {
        JsonNode record = record(alice, "2026-09-10", groceries, "30", kid, "");
        long snapshot = snapshot(alice);
        // Now on Kid alone: Dad's share goes, so the record isn't frozen once he leaves.
        edit(alice, record, """
                {"split": {"method": "ONE_MEMBER", "memberId": %d}}""".formatted(kid));
        long id = record.get("id").asLong();
        // His counter goes with his status (V21): he is caught up before he leaves.
        catchUp(bob);
        jdbc.sql("UPDATE ledger_member SET status = 'LEFT', left_date = DATE '2026-09-20' WHERE id = ?").param(dad)
                .update();
        try {
            assertThat(blockers(budget(preview(alice, snapshot), family))).containsExactly(
                    "FAMILY_MEMBER_NOT_ACTIVE FAMILY_RECORD " + id + ": family record " + id
                            + " names Dad, who is no longer in the family budget");
        } finally {
            jdbc.sql("UPDATE ledger_member SET status = 'ACTIVE', left_date = NULL WHERE id = ?").param(dad).update();
        }
    }

    @Test
    void aTargetThatGivesAShareBeforeAMembersJoinDateIsBlocked() throws IOException {
        JsonNode record = record(alice, "2026-09-10", groceries, "30", kid, "");
        long snapshot = snapshot(alice);
        edit(alice, record, """
                {"split": {"method": "ONE_MEMBER", "memberId": %d}}""".formatted(kid));
        long id = record.get("id").asLong();
        catchUp(bob);
        returnsOn(dad, "2026-09-15");
        try {
            assertThat(blockers(budget(preview(alice, snapshot), family))).containsExactly(
                    "FAMILY_JOINED_AFTER FAMILY_RECORD " + id + ": family record " + id
                            + " is dated before Dad joined, so it can't be restored as it was");
        } finally {
            returnsOn(dad, "2026-09-01");
        }
    }

    @Test
    void aTargetWhoseCategoryIsArchivedIsBlocked() throws IOException {
        JsonNode record = record(alice, "2026-09-10", rent, "30", kid, "");
        long snapshot = snapshot(alice);
        edit(alice, record, """
                {"categoryId": %d}""".formatted(groceries));
        long id = record.get("id").asLong();
        // Archived without a version of his: the category stays archived after the plan.
        rawSql("UPDATE category SET archived_at = now() WHERE id = ?", rent);

        assertThat(blockers(budget(preview(alice, snapshot), family))).containsExactly(
                "FAMILY_CATEGORY_MISSING FAMILY_RECORD " + id + ": family record " + id + " uses category " + rent
                        + ", which is missing or archived; restore that category first");
    }

    @Test
    void aSideTheOtherMemberPlacedBlocksAChangeOfItsAmountAndACategoryChangeDoesNot() throws IOException {
        JsonNode settlement = created(post(alice, uri + "/settlements", """
                {"date": "2026-09-12", "amount": "20", "payerMemberId": %d, "payeeMemberId": %d,
                 "paymentAccountId": %d}""".formatted(mum, dad, accountId(alice, "CASH"))));
        catchUp(bob);
        JsonNode dads = record(bob, "2026-09-13", groceries, "40", dad, cash(bob));
        catchUp(alice);
        long snapshot = snapshot(alice);
        edit(alice, settlement, """
                {"amount": "25"}""");
        // An owner's change of the category of Dad's expense, whose payment is on Dad's own account: it stays as it is.
        edit(alice, dads, """
                {"categoryId": %d}""".formatted(rent));
        catchUp(bob);
        edit(bob, settlement, """
                {"paymentAccountId": %d}""".formatted(accountId(bob, "CASH")));
        catchUp(alice);
        long id = settlement.get("id").asLong();

        JsonNode home = budget(preview(alice, snapshot), family);

        assertThat(counts(home)).isEqualTo(expected("RESTORED", 2));
        assertThat(blockers(home)).containsExactly("FAMILY_SIDE_PLACED FAMILY_RECORD " + id + ": Dad has put their "
                + "side of family record " + id + " on an account of theirs; only they can change it");
    }

    @Test
    void hisOwnSideInAnotherCurrencyThatTheAmountWouldMoveGoesToPaidLater() throws IOException {
        long dollars = body(post(alice, "/api/accounts", """
                {"code": "USD_CASH", "name": "Dollars", "type": "ASSET", "defaultCurrency": "USD"}"""),
                HttpStatus.CREATED).get("id").asLong();
        JsonNode record = created(post(alice, uri + "/records", """
                {"date": "2026-09-10", "categoryId": %d, "amount": "30", "payerMemberId": %d,
                 "paymentAccountId": %d, "accountAmount": "33.00"}""".formatted(groceries, mum, dollars)));
        long snapshot = snapshot(alice);
        edit(alice, record, """
                {"amount": "40", "accountAmount": "44.00"}""");

        // D-1499 = B, D-1512: no refusal; her side goes to her "paid later" in the expense's currency.
        JsonNode home = budget(preview(alice, snapshot), family);
        assertThat(blockers(home)).isEmpty();
        assertThat(counts(home)).isEqualTo(expected("RESTORED", 1));
        assertThat(home.get("paymentLater").asInt()).isEqualTo(1);
        assertThat(home.get("paymentLaterNote").asText()).isNotBlank();
    }

    @Test
    void aKeyAnotherRecordOrCategoryHoldsNowIsACollision() throws IOException {
        JsonNode record = record(alice, "2026-09-10", groceries, "30", kid, "");
        JsonNode other = record(alice, "2026-09-11", groceries, "20", kid, "");
        long id = record.get("id").asLong();
        Map<String, Object> imported = content(RecordType.FAMILY_RECORD, id);
        imported.put("externalRef", "xls:test:1");
        seed(RecordType.FAMILY_RECORD, id, "UPDATE", imported, mum, "IMPORT", "IMPORT");
        long toys = newCategory(alice, "TOYS");
        long snapshot = snapshot(alice);
        assertThat(delete(alice, uri + "/categories/" + toys)).hasStatus(HttpStatus.NO_CONTENT);
        // His version after M, as the record is now (no ref): the target's ref comes back.
        seed(RecordType.FAMILY_RECORD, id, "UPDATE", content(RecordType.FAMILY_RECORD, id), mum, "USER", "EDIT");
        rawSql("""
                UPDATE family_record SET external_ref = 'xls:test:1', content_hash = repeat('a', 64),
                       imported_version = version, imported_by_member_id = ?, imported_at = now()
                WHERE id = ?""", mum, other.get("id").asLong());
        catchUp(bob);
        long dadsToys = body(post(bob, uri + "/categories", """
                {"code": "TOYS", "name": "Toys", "type": "EXPENSE"}"""), HttpStatus.CREATED).get("id").asLong();

        JsonNode home = budget(preview(alice, snapshot), family);

        assertThat(blockers(home)).containsExactlyInAnyOrder(
                "KEY_COLLISION FAMILY_RECORD " + id + ": family record " + id + " has the same unique key as family "
                        + "record " + other.get("id").asLong(),
                "KEY_COLLISION FAMILY_CATEGORY " + toys + ": family category " + toys + " has the same unique key as "
                        + "family category " + dadsToys);
    }

    @Test
    void aBudgetWhoseHistoryDoesntMatchIsBlockedWithNoCountsAndTheRestoreAnswers422() throws IOException {
        JsonNode record = record(alice, "2026-09-10", groceries, "30", kid, "");
        long snapshot = snapshot(alice);
        edit(alice, record, """
                {"comment": "changed"}""");
        rawSql("INSERT INTO category (ledger_id, code, name, type) VALUES (?, 'UNVERSIONED', 'Unversioned', 'EXPENSE')",
                family);
        long unversioned = jdbc.sql("SELECT id FROM category WHERE ledger_id = ? AND code = 'UNVERSIONED'")
                .param(family).query(Long.class).single();
        try {
            JsonNode preview = preview(alice, snapshot);
            JsonNode home = budget(preview, family);
            assertThat(blockers(home)).containsExactly(
                    "HISTORY_INCONSISTENT - -: The history of 'Home' doesn't match it yet; try again later");
            assertThat(counts(home)).isEqualTo(expected());
            assertThat(preview.get("atRevisions").get(String.valueOf(family)).asLong()).isEqualTo(revision(family));
            assertThat(preview.get("restorable").asBoolean()).isFalse();

            // The restore answers the blockers, the family one included.
            JsonNode refused = body(post(alice, "/api/snapshots/" + snapshot + "/restore",
                    FamilyRestoreApplyApiTests.at(preview)), HttpStatus.UNPROCESSABLE_ENTITY);
            assertThat(refused.get("restorable").asBoolean()).isFalse();
            assertThat(blockers(refused)).containsExactly(
                    "HISTORY_INCONSISTENT - -: The history of 'Home' doesn't match it yet; try again later");
            assertThat(refused.get("violations").get(0).asText())
                    .isEqualTo("The history of 'Home' doesn't match it yet; try again later");
            assertThat(refused.get("detail").asText())
                    .isEqualTo("The restore is blocked: The history of 'Home' doesn't match it yet; try again later.");
        } finally {
            rawSql("DELETE FROM category WHERE id = ?", unversioned);
        }
    }

    @Test
    void aPersonalEntryIsCheckedAgainstTheFamilyCategoriesAfterThePlan() throws IOException {
        // A family category the plan returns is there for the entry that uses it.
        long toys = newCategory(alice, "TOYS");
        JsonNode entry = personalEntry(alice, toys);
        long snapshot = snapshot(alice);
        editEntry(alice, entry, categoryId(alice, "GROCERIES"));
        assertThat(delete(alice, uri + "/categories/" + toys)).hasStatus(HttpStatus.NO_CONTENT);

        JsonNode preview = preview(alice, snapshot);
        assertThat(preview.get("counts").get("RESTORED").asInt()).isEqualTo(1);
        assertThat(items(budget(preview, family), "RETURNED")).containsExactly("FAMILY_CATEGORY " + toys);
        assertThat(blockers(preview)).isEmpty();
        assertThat(preview.get("restorable").asBoolean()).isTrue();
    }

    /**
     * A cut no real book snapshot takes (the family revision before the category, the personal one after the entry
     * that uses it): the family part removes the category, so the personal entry's restore misses it; and a family
     * category whose version at the cut is a removal is DELETED while it is live now.
     */
    @Test
    void aFamilyCategoryThePlanRemovesIsMissingForAPersonalEntryAndARemovedOneIsDeleted() throws IOException {
        long old = newCategory(alice, "OLD");
        seed(RecordType.FAMILY_CATEGORY, old, "DELETE", content(RecordType.FAMILY_CATEGORY, old), mum, "USER",
                "EDIT");
        long m = revision(family);
        long toys = newCategory(alice, "TOYS");
        JsonNode entry = personalEntry(alice, toys);
        long personalRevision = revision(personalLedger(alice));
        editEntry(alice, entry, categoryId(alice, "GROCERIES"));
        seed(RecordType.FAMILY_CATEGORY, old, "UPDATE", content(RecordType.FAMILY_CATEGORY, old), mum, "USER",
                "EDIT");
        long snapshot = craftedSnapshot(personalRevision, m);

        JsonNode preview = preview(alice, snapshot);

        long id = entry.get("id").asLong();
        assertThat(blockers(preview)).containsExactly("REFERENCE_MISSING CATEGORY " + toys + ": entry " + id
                + " uses category " + toys + ", which is missing or archived; restore that record first");
        JsonNode home = budget(preview, family);
        assertThat(items(home, "ARCHIVED")).containsExactly("FAMILY_CATEGORY " + toys);
        assertThat(items(home, "DELETED")).containsExactly("FAMILY_CATEGORY " + old);
        assertThat(preview.get("restorable").asBoolean()).isFalse();
    }

    // --- The restore since part c, and a preview that writes nothing ---

    /** Part c removed the interim 409 (D-1353): the restore writes the family record; its stale check comes first. */
    @Test
    void aRestoreThatWritesAFamilyRecordIsNoLongerRefused() throws IOException {
        JsonNode record = record(alice, "2026-09-10", groceries, "30", kid, "");
        long snapshot = snapshot(alice);
        edit(alice, record, """
                {"comment": "changed"}""");
        long personal = personalLedger(alice);
        JsonNode preview = preview(alice, snapshot);

        // His personal revision alone doesn't cover the budget the restore writes to (D-1362).
        assertThat(body(post(alice, "/api/snapshots/" + snapshot + "/restore", """
                {"atRevision": %d}""".formatted(revision(personal))), HttpStatus.CONFLICT).get("code").asText())
                .isEqualTo("RESTORE_STALE");
        JsonNode restored = ok(post(alice, "/api/snapshots/" + snapshot + "/restore",
                FamilyRestoreApplyApiTests.at(preview)));

        assertThat(restored.get("families").get(0).get("counts").get("RESTORED").asInt()).isEqualTo(1);
        assertThat(ok(get(alice, uri + "/records/" + record.get("id").asLong())).get("comment").isNull()).isTrue();
        assertThat(count("SELECT count(*) FROM restore_run WHERE ledger_id = ?", family)).isEqualTo(1);
    }

    @Test
    void aBookSnapshotWithNoFamilyWriteRestoresThePersonalLedgerAsBefore() throws IOException {
        record(alice, "2026-09-10", groceries, "30", kid, "");
        JsonNode entry = newExpense(alice, "2026-09-10", "5.00", null, "one");
        long snapshot = snapshot(alice);
        ok(put(alice, "/api/entries/" + entry.get("id").asLong() + "?version=" + entry.get("version").asLong(), """
                {"kind": "EXPENSE", "entryDate": "2026-09-11", "memo": "two", "accountId": %d,
                 "currency": "EUR", "amount": "6.00", "categoryId": %d}""".formatted(accountId(alice, "CASH"),
                categoryId(alice, "GROCERIES"))));
        long familyRevision = revision(family);

        JsonNode restored = ok(post(alice, "/api/snapshots/" + snapshot + "/restore",
                FamilyRestoreApplyApiTests.at(preview(alice, snapshot))));

        assertThat(restored.get("counts").get("RESTORED").asInt()).isEqualTo(1);
        assertThat(restored.has("families")).isFalse();
        long before = restored.get("beforeSnapshotId").asLong();
        // The BEFORE_RESTORE snapshot covers the book (D-1318); the budget, with nothing written, took no revision.
        assertThat(count("SELECT count(*) FROM snapshot_ledger WHERE snapshot_id = ?", before)).isEqualTo(1);
        assertThat(revision(family)).isEqualTo(familyRevision);
    }

    @Test
    void aPreviewWritesNothing() throws IOException {
        JsonNode record = record(alice, "2026-09-10", groceries, "30", mum, cash(alice));
        long snapshot = snapshot(alice);
        edit(alice, record, """
                {"comment": "changed"}""");
        remove(alice, record);
        long personal = personalLedger(alice);
        String[] tables = {"record_version", "snapshot", "restore_run", "activity_event", "family_record",
                "family_share"};
        Map<String, Long> before = new TreeMap<>();
        for (String table : tables) {
            before.put(table, count("SELECT count(*) FROM " + table + " WHERE ledger_id IN (?, ?)", personal, family));
        }
        long revisions = revision(personal) + revision(family);
        long links = count("SELECT count(*) FROM family_entry_link WHERE family_ledger_id = ?", family);
        long events = count("SELECT count(*) FROM activity_event WHERE actor_sub = ?", alice);

        MvcTestResult answer = post(alice, "/api/snapshots/" + snapshot + "/restore-preview", "{}");
        assertThat(answer).hasStatus(HttpStatus.OK);

        for (String table : tables) {
            assertThat(count("SELECT count(*) FROM " + table + " WHERE ledger_id IN (?, ?)", personal, family))
                    .as(table).isEqualTo(before.get(table));
        }
        assertThat(revision(personal) + revision(family)).isEqualTo(revisions);
        assertThat(count("SELECT count(*) FROM family_entry_link WHERE family_ledger_id = ?", family)).isEqualTo(links);
        assertThat(count("SELECT count(*) FROM activity_event WHERE actor_sub = ?", alice)).isEqualTo(events);
    }

    @Test
    void anotherUsersSnapshotStays404() throws IOException {
        long snapshot = snapshot(alice);
        assertThat(post(bob, "/api/snapshots/" + snapshot + "/restore-preview", "{}")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(post(bob, "/api/snapshots/" + snapshot + "/restore", """
                {"atRevision": 1}""")).hasStatus(HttpStatus.NOT_FOUND);
    }
}
