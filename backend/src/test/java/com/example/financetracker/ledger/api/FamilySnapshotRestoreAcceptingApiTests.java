package com.example.financetracker.ledger.api;

import static com.example.financetracker.ledger.api.FamilyRestorePreviewApiTests.blockers;
import static com.example.financetracker.ledger.api.FamilyRestorePreviewApiTests.counts;
import static com.example.financetracker.ledger.api.FamilyRestorePreviewApiTests.expected;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;

import com.example.financetracker.ledger.family.FamilyAcceptanceSwitch;
import com.example.financetracker.ledger.history.Canonical;
import com.example.financetracker.ledger.history.RecordType;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * HIST-5 part c (ADR 0006 section 16.7): restoring a family budget's own snapshot with acceptance on. Any member
 * restores every record to its state at the snapshot (D-1457, D-1458); the others get it as pending changes and one
 * FAMILY_RESTORED notification naming the snapshot, and their Accept brings it into their books; a record another
 * member paid from his own account is restored too, his side following at his Accept (D-1487); every refusal in its
 * order; the BEFORE_RESTORE family snapshot (outside the cap, restorable); the Activity line every member sees.
 * With acceptance off the restore is refused: {@link FamilySnapshotApiTests}, {@link FamilySnapshotPreviewApiTests}.
 */
@TestPropertySource(properties = FamilyAcceptanceSwitch.PROPERTY + "=true")
class FamilySnapshotRestoreAcceptingApiTests extends FamilyApiTest {

    @AfterEach
    @Override
    void theInvariantsHold() {
        try {
            AcceptingMode.everybodyAccepts(this, family);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private long count(String sql, Object... params) {
        var statement = jdbc.sql(sql);
        for (Object param : params) {
            statement = statement.param(param);
        }
        return statement.query(Long.class).single();
    }

    private String codeOf(MvcTestResult result, HttpStatus status) throws IOException {
        return body(result, status).get("code").asText();
    }

    private String cash(String user) throws IOException {
        return "\"paymentAccountId\": " + accountId(user, "CASH") + ",";
    }

    /** Each write by a member caught up first (the author rule, D-1162). */
    private JsonNode record(String user, String date, String amount, long payer, String payment) throws IOException {
        accept(user);
        return created(post(user, uri + "/records", expense(date, groceries, amount, payer, payment)));
    }

    private void edit(String user, JsonNode record, String change) throws IOException {
        accept(user);
        long id = record.get("id").asLong();
        long version = ok(get(user, uri + "/records/" + id)).get("version").asLong();
        ok(patch(user, uri + "/records/" + id + "?version=" + version, change));
    }

    private void remove(String user, JsonNode record) throws IOException {
        accept(user);
        long id = record.get("id").asLong();
        long version = ok(get(user, uri + "/records/" + id)).get("version").asLong();
        assertThat(delete(user, uri + "/records/" + id + "?version=" + version)).hasStatus(HttpStatus.NO_CONTENT);
    }

    private long snapshot(String user, String name) throws IOException {
        return body(post(user, uri + "/snapshots", "{\"name\": \"" + name + "\"}"), HttpStatus.CREATED).get("id")
                .asLong();
    }

    private JsonNode preview(String user, long snapshot) throws IOException {
        return ok(post(user, uri + "/snapshots/" + snapshot + "/restore-preview", "{}"));
    }

    private MvcTestResult restoreAt(String user, long snapshot, long revision) {
        return post(user, uri + "/snapshots/" + snapshot + "/restore", "{\"atRevision\": " + revision + "}");
    }

    /** The preview, then the restore at its revision. */
    private JsonNode restore(String user, long snapshot) throws IOException {
        accept(user);
        JsonNode preview = preview(user, snapshot);
        assertThat(blockers(preview)).as("the preview's blockers").isEmpty();
        return ok(restoreAt(user, snapshot, preview.get("revision").asLong()));
    }

    private long revision() {
        return count("SELECT revision FROM ledger WHERE id = ?", family);
    }

    private void accept(String user) throws IOException {
        ok(post(user, uri + "/accept", "{}"));
    }

    private int pending(String user) throws IOException {
        return ok(get(user, uri + "/pending")).get("count").asInt();
    }

    /** Every record of the budget as its canonical content (soft-deleted ones included). */
    private Map<Long, String> records() {
        Map<Long, String> state = new TreeMap<>();
        jdbc.sql("SELECT id FROM family_record WHERE ledger_id = ?").param(family).query(Long.class).list()
                .forEach(id -> state.put(id, Canonical.text(recordContents.load(RecordType.FAMILY_RECORD, family, id)
                        .orElseThrow())));
        return state;
    }

    /** The user's family entries as "kind link account:amount:category", sorted (their ids change). */
    private List<String> books(String user) throws IOException {
        List<String> entries = new ArrayList<>(postedEntries(user));
        entries.sort(null);
        return entries;
    }

    private List<JsonNode> restoredNotes(String user) throws IOException {
        List<JsonNode> notes = new ArrayList<>();
        ok(get(user, "/api/notifications")).get("content").forEach(n -> {
            if (n.get("kind").asText().equals("FAMILY_RESTORED") && n.get("ledgerId").asLong() == family) {
                notes.add(n);
            }
        });
        return notes;
    }

    private void everyLedgerIsWhole() throws IOException {
        for (String user : List.of(alice, bob)) {
            assertThat(ok(get(user, "/api/reports/integrity"))).as("integrity of %s", user).isEmpty();
            checkPersonalHistory(user);
        }
        checkHistory(family);
    }

    /** What a refused restore must not move. */
    private List<Long> footprint() {
        List<Long> rows = new ArrayList<>();
        rows.add(revision());
        for (String table : List.of("record_version", "snapshot", "activity_event", "notification", "restore_run")) {
            rows.add(count("SELECT count(*) FROM " + table + " WHERE ledger_id = ?", family));
        }
        return rows;
    }

    // --- The write ---

    @Test
    void theOtherMemberAcceptsTheRestoreAndEveryBookMatchesTheSnapshot() throws IOException {
        JsonNode kids = record(alice, "2026-09-10", "30", kid, "");
        JsonNode dads = record(bob, "2026-09-11", "20", dad, cash(bob));
        AcceptingMode.everybodyAccepts(this, family);
        long snapshot = snapshot(alice, "Before the trip");
        Map<Long, String> atSnapshot = records();
        List<String> mumsBooks = books(alice);
        List<String> dadsBooks = books(bob);

        edit(alice, kids, "{\"amount\": \"40\"}");
        edit(bob, dads, "{\"amount\": \"25\"}");
        JsonNode added = record(bob, "2026-09-12", "5", kid, "");
        accept(alice);

        JsonNode result = restore(alice, snapshot);

        assertThat(counts(result)).isEqualTo(expected("RESTORED", 2, "ARCHIVED", 1));
        assertThat(result.get("revision").asLong()).isEqualTo(revision());
        long before = result.get("beforeSnapshotId").asLong();
        JsonNode beforeView = ok(get(alice, uri + "/snapshots/" + before));
        assertThat(beforeView.get("kind").asText()).isEqualTo("BEFORE_RESTORE");
        assertThat(beforeView.get("name").asText()).isEqualTo("Before restoring 'Before the trip'");
        assertThat(beforeView.get("createdBy").get("memberId").asLong()).isEqualTo(mum);
        assertThat(count("SELECT count(*) FROM restore_run WHERE ledger_id = ? AND kind = 'SNAPSHOT' "
                + "AND snapshot_id = ? AND before_snapshot_id = ? AND actor_member = ?", family, snapshot, before, mum))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM restore_item WHERE run_id = ?", result.get("runId").asLong()))
                .isEqualTo(3);

        // The restorer is caught up; Dad has the three records pending and one notification naming the snapshot.
        assertThat(pending(alice)).isZero();
        assertThat(books(alice)).isEqualTo(mumsBooks);
        assertThat(pending(bob)).isEqualTo(3);
        List<JsonNode> notes = restoredNotes(bob);
        assertThat(notes).hasSize(1);
        assertThat(notes.getFirst().get("text").asText())
                .isEqualTo("Mum restored the family budget's snapshot 'Before the trip': 3 records changed");
        assertThat(notes.getFirst().get("changesCount").asInt()).isEqualTo(3);
        assertThat(notes.getFirst().get("read").asBoolean()).isFalse();
        assertThat(restoredNotes(alice)).isEmpty();

        assertThat(ok(post(bob, uri + "/accept", "{}")).get("accepted").asInt()).isEqualTo(3);

        assertThat(restoredNotes(bob).getFirst().get("read").asBoolean()).isTrue();
        Map<Long, String> now = records();
        atSnapshot.forEach((id, content) -> assertThat(now.get(id)).as("record %d", id).isEqualTo(content));
        assertThat(count("SELECT count(*) FROM family_record WHERE id = ? AND deleted_at IS NOT NULL",
                added.get("id").asLong())).isEqualTo(1);
        assertThat(books(alice)).isEqualTo(mumsBooks);
        // Dad's own payment is back on his cash account at 20, as at the snapshot (D-1487).
        assertThat(books(bob)).isEqualTo(dadsBooks);
        everyLedgerIsWhole();
        // The last statement of deploy/checks/HIST-5.sql, narrowed to this family budget (the database is shared).
        assertThat(jdbc.sql("""
                SELECT 'snapshot runs of a family ledger with a snapshot of another ledger ' || count(*)
                FROM app.restore_run r JOIN app.ledger l ON l.id = r.ledger_id
                WHERE l.type = 'SHARED' AND r.kind = 'SNAPSHOT'
                  AND (NOT EXISTS (SELECT FROM app.snapshot s WHERE s.id = r.snapshot_id AND s.ledger_id = r.ledger_id)
                       OR NOT EXISTS (SELECT FROM app.snapshot b WHERE b.id = r.before_snapshot_id
                                                                   AND b.ledger_id = r.ledger_id
                                                                   AND b.kind = 'BEFORE_RESTORE'))
                  AND r.ledger_id = ?""").param(family).query(String.class).single())
                .isEqualTo("snapshot runs of a family ledger with a snapshot of another ledger 0");
        assertThat(count("SELECT count(*) FROM restore_run WHERE ledger_id = ? AND kind = 'SNAPSHOT'", family))
                .isEqualTo(1);
    }

    /**
     * Step 0 of part c (D-1487): Dad pays records from his own account; one is edited and one deleted after the
     * snapshot. The preview by Mum isn't blocked (FAMILY_SIDE_PLACED was), the write goes through, and Dad's Accept puts
     * his edited side back on his account and the returned record's payment on his "paid later".
     */
    @Test
    void aRecordThePartnerPaidFromHisAccountIsRestoredThroughHisAccept() throws IOException {
        JsonNode edited = record(bob, "2026-09-10", "30", dad, cash(bob));
        JsonNode deleted = record(bob, "2026-09-11", "20", dad, cash(bob));
        AcceptingMode.everybodyAccepts(this, family);
        long snapshot = snapshot(alice, "Paid by Dad");
        Map<Long, String> atSnapshot = records();
        List<String> dadsBooks = books(bob);
        edit(bob, edited, "{\"amount\": \"40\"}");
        remove(bob, deleted);
        accept(alice);

        JsonNode preview = preview(alice, snapshot);
        assertThat(blockers(preview)).isEmpty();
        assertThat(preview.get("restorable").asBoolean()).isTrue();
        assertThat(counts(preview)).isEqualTo(expected("RESTORED", 1, "RETURNED", 1));
        assertThat(preview.get("paymentLater").asInt()).isEqualTo(1);

        ok(restoreAt(alice, snapshot, preview.get("revision").asLong()));
        assertThat(pending(bob)).isEqualTo(2);
        accept(bob);

        Map<Long, String> now = records();
        atSnapshot.forEach((id, content) -> assertThat(now.get(id)).as("record %d", id).isEqualTo(content));
        long cash = accountId(bob, "CASH");
        List<String> dads = books(bob);
        // The edited record's payment is on his cash account at 30 again; the returned one's isn't (paid later).
        assertThat(dads.stream().filter(e -> e.contains(" " + cash + ":")).toList())
                .containsExactly(dadsBooks.stream().filter(e -> e.contains(" " + cash + ":") && e.contains(":-30.00"))
                        .toArray(String[]::new));
        assertThat(dads).hasSameSizeAs(dadsBooks);
        everyLedgerIsWhole();
    }

    @Test
    void theActivityLineIsEveryMembers() throws IOException {
        JsonNode one = record(alice, "2026-09-10", "30", kid, "");
        long snapshot = snapshot(alice, "Quiet");
        edit(alice, one, "{\"comment\": \"later\"}");

        long run = restore(bob, snapshot).get("runId").asLong();

        for (String user : List.of(alice, bob)) {
            JsonNode event = null;
            for (JsonNode e : ok(get(user, "/api/activity")).get("content")) {
                if (e.get("kind").asText().equals("RESTORE") && e.get("ledgerId").asLong() == family) {
                    event = e;
                    break;
                }
            }
            assertThat(event).as("the restore in %s's Activity", user).isNotNull();
            assertThat(event.get("details").get("text").asText()).isEqualTo("Restored \"Quiet\": 1 record changed");
            assertThat(event.get("details").get("runId").asLong()).isEqualTo(run);
            assertThat(event.get("details").get("changed").asInt()).isEqualTo(1);
            assertThat(event.get("actor").get("memberId").asLong()).isEqualTo(dad);
        }
    }

    // --- Refusals ---

    @Test
    void anUnknownSnapshotOrAnotherLedgersIs404BeforeAnyOtherRefusal() throws IOException {
        JsonNode one = record(alice, "2026-09-10", "30", kid, "");
        long own = snapshot(alice, "Own");
        long personal = body(post(bob, "/api/snapshots", "{}"), HttpStatus.CREATED).get("id").asLong();
        JsonNode other = newFamily(bob, """
                {"name": "Flat", "baseCurrency": "EUR", "displayName": "Bob", "startDate": "2026-09-01",
                 "categoryIds": [%d]}""".formatted(categoryId(bob, "GROCERIES")));
        long flat = body(post(bob, "/api/family-ledgers/" + other.get("id").asLong() + "/snapshots", "{}"),
                HttpStatus.CREATED).get("id").asLong();
        // Bob has a pending change and every revision sent is stale: still 404.
        edit(alice, one, "{\"amount\": \"40\"}");
        for (long id : List.of(own + 1_000_000, personal, flat)) {
            assertThat(restoreAt(bob, id, 0)).as("restore of %d", id).hasStatus(HttpStatus.NOT_FOUND);
        }
    }

    @Test
    void aNonMemberAndAMemberWhoLeftGet404() throws IOException {
        long id = snapshot(alice, "Own");
        String stranger = newUser();
        ok(get(stranger, "/api/accounts"));
        assertThat(restoreAt(stranger, id, revision())).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(delete(bob, uri + "/members/me")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(restoreAt(bob, id, revision())).hasStatus(HttpStatus.NOT_FOUND);
    }

    /** A member who deleted all his data is FORMER in the budget (release_family_memberships): 404. */
    @Test
    void aFormerMemberGets404() throws IOException {
        long id = snapshot(alice, "Own");
        assertThat(delete(bob, "/api/me/data")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(jdbc.sql("SELECT status FROM ledger_member WHERE id = ?").param(dad).query(String.class).single())
                .isEqualTo("FORMER");
        assertThat(restoreAt(bob, id, revision())).hasStatus(HttpStatus.NOT_FOUND);
    }

    /** Dad's lines of his payment of the record: "account-code currency amount", sorted. */
    private List<String> dadsPayment(long record) {
        return jdbc.sql("""
                SELECT a.code || ' ' || p.currency || ' ' || p.amount FROM family_entry_link l
                JOIN journal_entry e ON e.id = l.entry_id JOIN posting p ON p.entry_id = e.id
                JOIN account a ON a.id = p.account_id
                WHERE l.family_ledger_id = ? AND l.member_id = ? AND l.record_id = ? AND l.link_type = 'PAYMENT'
                  AND l.detached_at IS NULL AND a.family_ledger_id IS NULL
                ORDER BY 1""").param(family).param(dad).param(record).query(String.class).list();
    }

    /**
     * D-1493: Dad paid a EUR record from his dollar account; Mum changed its amount after the snapshot. Her family
     * restore never writes a EUR line onto his dollar account: at his Accept his payment goes to "paid later", and the
     * budget matches the snapshot.
     */
    @Test
    void aPartnersSideInAnotherCurrencyGoesToPaidLaterWhenTheAmountMoves() throws IOException {
        long dollars = body(post(bob, "/api/accounts", """
                {"code": "USD_CASH", "name": "Dollars", "type": "ASSET", "defaultCurrency": "USD"}"""),
                HttpStatus.CREATED).get("id").asLong();
        accept(bob);
        JsonNode dads = created(post(bob, uri + "/records", """
                {"date": "2026-09-10", "categoryId": %d, "amount": "30", "payerMemberId": %d,
                 "paymentAccountId": %d, "accountAmount": "33.00"}""".formatted(groceries, dad, dollars)));
        long id = dads.get("id").asLong();
        AcceptingMode.everybodyAccepts(this, family);
        long snapshot = snapshot(alice, "Dollars");
        Map<Long, String> atSnapshot = records();
        assertThat(dadsPayment(id)).anyMatch(line -> line.startsWith("USD_CASH USD"));
        // Dad's own change of the amount, with what went from his dollars (only the payer changes it).
        edit(bob, dads, "{\"amount\": \"40\", \"accountAmount\": \"44.00\"}");
        accept(alice);
        assertThat(dadsPayment(id)).anyMatch(line -> line.startsWith("USD_CASH USD"));

        JsonNode preview = preview(alice, snapshot);
        assertThat(blockers(preview)).isEmpty();
        assertThat(preview.get("paymentLater").asInt()).isEqualTo(1);
        ok(restoreAt(alice, snapshot, preview.get("revision").asLong()));
        accept(bob);

        assertThat(dadsPayment(id)).noneMatch(line -> line.startsWith("USD_CASH"))
                .anyMatch(line -> line.startsWith("UNSPECIFIED_PAYMENTS EUR"));
        assertThat(jdbc.sql("SELECT count(*) FROM posting WHERE account_id = ? AND currency <> 'USD'").param(dollars)
                .query(Long.class).single()).isZero();
        Map<Long, String> now = records();
        atSnapshot.forEach((record, content) -> assertThat(now.get(record)).as("record %d", record)
                .isEqualTo(content));
        everyLedgerIsWhole();
    }

    @Test
    void aStaleRevisionAMissingOneAndPendingChangesAreRefusedAndNothingMoves() throws IOException {
        JsonNode one = record(alice, "2026-09-10", "30", kid, "");
        long snapshot = snapshot(alice, "Own");
        edit(alice, one, "{\"amount\": \"40\"}");
        List<Long> before = footprint();

        JsonNode preview = preview(bob, snapshot);
        assertThat(codeOf(restoreAt(bob, snapshot, preview.get("revision").asLong() - 1), HttpStatus.CONFLICT))
                .isEqualTo("RESTORE_STALE");
        assertThat(codeOf(post(bob, uri + "/snapshots/" + snapshot + "/restore", "{}"), HttpStatus.BAD_REQUEST))
                .isEqualTo("AT_REVISION_MISSING");
        // Dad hasn't accepted Mum's edit (D-1486): he accepts first.
        assertThat(pending(bob)).isEqualTo(1);
        assertThat(codeOf(restoreAt(bob, snapshot, preview.get("revision").asLong()), HttpStatus.CONFLICT))
                .isEqualTo("FAMILY_PENDING_CHANGES");
        assertThat(footprint()).isEqualTo(before);

        accept(bob);
        ok(restoreAt(bob, snapshot, revision()));
    }

    @Test
    void aBlockedPlanIsRefusedWithThePreviewsBlockers() throws IOException {
        String halves = "{\"method\": \"PERCENT\", \"shares\": [{\"memberId\": %d, \"basisPoints\": 5000}, "
                + "{\"memberId\": %d, \"basisPoints\": 5000}]}";
        JsonNode one = created(post(alice, uri + "/records", expense("2026-09-10", groceries, "30", mum, cash(alice),
                halves.formatted(mum, kid))));
        long snapshot = snapshot(alice, "Own");
        edit(alice, one, """
                {"split": {"method": "ONE_MEMBER", "memberId": %d}}""".formatted(mum));
        rawSql("UPDATE ledger_member SET status = 'LEFT', left_date = DATE '2026-09-20' WHERE id = ?", kid);
        try {
            List<Long> before = footprint();
            JsonNode preview = preview(alice, snapshot);
            JsonNode refused = body(restoreAt(alice, snapshot, preview.get("revision").asLong()),
                    HttpStatus.UNPROCESSABLE_ENTITY);
            assertThat(blockers(refused)).isEqualTo(blockers(preview)).containsExactly("FAMILY_MEMBER_NOT_ACTIVE - -: "
                    + "1 record of the snapshot names Kid, who is no longer in the family budget; restore can't move "
                    + "them to the others");
            assertThat(refused.get("restorable").asBoolean()).isFalse();
            assertThat(counts(refused)).isEqualTo(expected("RESTORED", 1));
            assertThat(footprint()).isEqualTo(before);
        } finally {
            rawSql("UPDATE ledger_member SET status = 'ACTIVE', left_date = NULL WHERE id = ?", kid);
        }
    }

    /** Two restores at the same revision, one after the other's commit: the second is stale. */
    @Test
    void ofTwoRestoresAtOneRevisionOneWins() throws Exception {
        JsonNode one = record(alice, "2026-09-10", "30", kid, "");
        long snapshot = snapshot(alice, "Own");
        edit(alice, one, "{\"amount\": \"40\"}");
        accept(bob);
        long at = preview(alice, snapshot).get("revision").asLong();

        CompletableFuture<MvcTestResult> first = CompletableFuture.supplyAsync(() -> restoreAt(alice, snapshot, at));
        CompletableFuture<MvcTestResult> second = CompletableFuture.supplyAsync(() -> restoreAt(bob, snapshot, at));
        MvcTestResult a = first.get();
        MvcTestResult b = second.get();
        List<Integer> statuses = new ArrayList<>(List.of(a.getResponse().getStatus(), b.getResponse().getStatus()));
        statuses.sort(null);
        assertThat(statuses).containsExactly(200, 409);
        MvcTestResult loser = a.getResponse().getStatus() == 409 ? a : b;
        assertThat(codeOf(loser, HttpStatus.CONFLICT)).isEqualTo("RESTORE_STALE");

        // A write between the preview and the restore: stale too.
        accept(alice);
        accept(bob);
        long again = preview(alice, snapshot).get("revision").asLong();
        edit(alice, one, "{\"comment\": \"between\"}");
        assertThat(codeOf(restoreAt(alice, snapshot, again), HttpStatus.CONFLICT)).isEqualTo("RESTORE_STALE");
    }

    // --- The BEFORE_RESTORE snapshot ---

    @Test
    void theBeforeRestoreSnapshotIsOutsideTheCapAndUndoesTheRestore() throws IOException {
        JsonNode one = record(alice, "2026-09-10", "30", kid, "");
        JsonNode two = record(bob, "2026-09-11", "20", dad, cash(bob));
        AcceptingMode.everybodyAccepts(this, family);
        long snapshot = snapshot(alice, "Start");
        edit(alice, one, "{\"amount\": \"40\"}");
        remove(bob, two);
        record(alice, "2026-09-12", "5", kid, "");
        AcceptingMode.everybodyAccepts(this, family);
        Map<Long, String> beforeRestore = records();
        List<String> mumsBooks = books(alice);

        long before = restore(alice, snapshot).get("beforeSnapshotId").asLong();
        AcceptingMode.everybodyAccepts(this, family);
        assertThat(records()).isNotEqualTo(beforeRestore);

        // Restore of the restore: back where it was.
        JsonNode undo = restore(bob, before);
        assertThat(undo.get("beforeSnapshotId").asLong()).isNotEqualTo(before);
        AcceptingMode.everybodyAccepts(this, family);
        Map<Long, String> now = records();
        assertThat(now).isEqualTo(beforeRestore);
        assertThat(books(alice)).isEqualTo(mumsBooks);
        everyLedgerIsWhole();

        // Two BEFORE_RESTORE snapshots and one MANUAL: 998 more MANUAL ones still leave room for one.
        assertThat(count("SELECT count(*) FROM snapshot WHERE ledger_id = ? AND kind = 'BEFORE_RESTORE'", family))
                .isEqualTo(2);
        jdbc.sql("INSERT INTO snapshot (ledger_id, revision, name, kind) "
                + "SELECT ?, 0, 'Old', 'MANUAL' FROM generate_series(1, 998)").param(family).update();
        assertThat(post(alice, uri + "/snapshots", "{}")).hasStatus(HttpStatus.CREATED);
        assertThat(codeOf(post(alice, uri + "/snapshots", "{}"), HttpStatus.CONFLICT))
                .isEqualTo("SNAPSHOT_LIMIT_REACHED");
    }

    @Test
    void aRestoreThatChangesNothingRunsInFullWithoutANotification() throws IOException {
        record(alice, "2026-09-10", "30", kid, "");
        long snapshot = snapshot(alice, "Same");

        JsonNode result = restore(bob, snapshot);

        assertThat(counts(result)).isEqualTo(expected());
        assertThat(result.get("revision").asLong()).isEqualTo(revision());
        assertThat(restoredNotes(alice)).isEmpty();
        assertThat(pending(alice)).isZero();
        everyLedgerIsWhole();
    }
}
