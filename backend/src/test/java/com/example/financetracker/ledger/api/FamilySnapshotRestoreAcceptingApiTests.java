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
import com.fasterxml.jackson.databind.node.ObjectNode;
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
        // D-1496: nothing of Dad's moved to "paid later", so neither his summary nor his notification asks him.
        JsonNode dadsSummary = ok(get(bob, uri + "/pending"));
        assertThat(dadsSummary.has("paidLater")).isFalse();
        assertThat(dadsSummary.has("paidLaterText")).isFalse();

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
        // D-1495: nothing about Dad's side in what Mum sees.
        assertThat(preview.has("paymentLater")).isFalse();
        assertThat(preview.has("paymentLaterNote")).isFalse();

        ok(restoreAt(alice, snapshot, preview.get("revision").asLong()));
        assertThat(pending(bob)).isEqualTo(2);
        // D-1496: Dad's own summary and notification ask him to place the returned record's payment; Mum's don't.
        JsonNode dadsSummary = ok(get(bob, uri + "/pending"));
        assertThat(dadsSummary.get("paidLater").asInt()).isEqualTo(1);
        assertThat(dadsSummary.get("paidLaterText").asText()).isEqualTo(ONE_PAID_LATER);
        assertThat(restoredNotes(bob).getFirst().get("text").asText()).isEqualTo("Mum restored the family budget's "
                + "snapshot 'Paid by Dad': 2 records changed. " + ONE_PAID_LATER);
        JsonNode mumsSummary = ok(get(alice, uri + "/pending"));
        assertThat(mumsSummary.has("paidLater")).isFalse();
        assertThat(mumsSummary.has("paidLaterText")).isFalse();
        assertThat(restoredNotes(alice)).isEmpty();
        accept(bob);
        // Accepted: the summary no longer asks (the payment is on his "paid later" for him to place, as before).
        assertThat(ok(get(bob, uri + "/pending")).has("paidLater")).isFalse();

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
        assertThat(preview.has("paymentLater")).isFalse();
        ok(restoreAt(alice, snapshot, preview.get("revision").asLong()));
        assertThat(ok(get(bob, uri + "/pending")).get("paidLater").asInt()).isEqualTo(1);
        assertThat(restoredNotes(bob).getFirst().get("text").asText()).endsWith(". " + ONE_PAID_LATER);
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

    private static final String ONE_PAID_LATER = "1 of your payments moved to 'Payments without a specified "
            + "account': place it after you accept";

    /** A preview with what necessarily differs between two runs (ids, revisions, names) replaced by placeholders. */
    private static JsonNode normalised(JsonNode preview) {
        ObjectNode copy = preview.deepCopy();
        copy.put("revision", 0).put("targetRevision", 0);
        copy.get("items").forEach(list -> list.forEach(item ->
                ((ObjectNode) item).put("recordId", 0)));
        return copy;
    }

    private long dollars(String user) throws IOException {
        return body(post(user, "/api/accounts", """
                {"code": "USD_CASH", "name": "Dollars", "type": "ASSET", "defaultCurrency": "USD"}"""),
                HttpStatus.CREATED).get("id").asLong();
    }

    /**
     * D-1495: what Mum's preview shows is the same whether Dad paid the record from an account in its currency or in
     * another one (which sends his side to "paid later" at his Accept, D-1493): two otherwise identical scenarios, one
     * after the other in the budget, the second record untouched after the first's snapshot.
     */
    @Test
    void thePreviewTellsNothingOfTheCurrencyThePartnerPaysIn() throws IOException {
        long usd = dollars(bob);
        JsonNode euros = record(bob, "2026-09-10", "30", dad, cash(bob));
        AcceptingMode.everybodyAccepts(this, family);
        long first = snapshot(alice, "In euros");
        edit(bob, euros, "{\"amount\": \"40\"}");
        accept(alice);
        JsonNode same = preview(alice, first);

        accept(bob);
        JsonNode dollarRecord = created(post(bob, uri + "/records", """
                {"date": "2026-09-10", "categoryId": %d, "amount": "30", "payerMemberId": %d,
                 "paymentAccountId": %d, "accountAmount": "33.00"}""".formatted(groceries, dad, usd)));
        AcceptingMode.everybodyAccepts(this, family);
        long second = snapshot(alice, "In dollars");
        edit(bob, dollarRecord, "{\"amount\": \"40\", \"accountAmount\": \"44.00\"}");
        accept(alice);
        JsonNode other = preview(alice, second);

        assertThat(counts(other)).isEqualTo(expected("RESTORED", 1));
        assertThat(normalised(other)).isEqualTo(normalised(same));
        assertThat(other.has("paymentLater")).isFalse();
        assertThat(other.has("ownPaymentLater")).isFalse();
        // Dad alone learns of it, from his own summary once the restore is written.
        ok(restoreAt(alice, second, other.get("revision").asLong()));
        assertThat(ok(get(bob, uri + "/pending")).get("paidLater").asInt()).isEqualTo(1);
        assertThat(ok(get(alice, uri + "/pending")).has("paidLater")).isFalse();
    }

    private int paidLater(String user) throws IOException {
        JsonNode summary = ok(get(user, uri + "/pending"));
        if (!summary.has("paidLater")) {
            assertThat(summary.has("paidLaterText")).isFalse();
            return 0;
        }
        return summary.get("paidLater").asInt();
    }

    /** The records whose payment of the member is on his "Payments without a specified account" now. */
    private long onPaidLater(long member) {
        return jdbc.sql("""
                SELECT count(DISTINCT l.record_id) FROM family_entry_link l
                JOIN posting p ON p.entry_id = l.entry_id JOIN account a ON a.id = p.account_id
                WHERE l.family_ledger_id = ? AND l.member_id = ? AND l.link_type = 'PAYMENT'
                  AND l.detached_at IS NULL AND a.code = 'UNSPECIFIED_PAYMENTS'""").param(family).param(member)
                .query(Long.class).single();
    }

    /**
     * D-1496 with two restores before Dad's Accept (the review of part d): Dad's payment of a record he deleted after
     * the snapshot goes to his "paid later" by Mum's restore; she changes the record and restores again, and his
     * summary still counts the one payment, which is what his Accept puts there.
     */
    @Test
    void twoRestoresBeforeHisAcceptCountHisPaymentOnce() throws IOException {
        JsonNode dads = record(bob, "2026-09-10", "30", dad, cash(bob));
        AcceptingMode.everybodyAccepts(this, family);
        long snapshot = snapshot(alice, "Twice");
        remove(bob, dads);
        accept(alice);
        restore(alice, snapshot);
        assertThat(paidLater(bob)).isEqualTo(1);
        // Mum's own change of the record, then the same restore again: Dad still hasn't accepted.
        long id = dads.get("id").asLong();
        long version = ok(get(alice, uri + "/records/" + id)).get("version").asLong();
        ok(patch(alice, uri + "/records/" + id + "?version=" + version, "{\"comment\": \"again\"}"));
        JsonNode second = restore(alice, snapshot);
        assertThat(counts(second)).isEqualTo(expected("RESTORED", 1));
        List<JsonNode> notes = restoredNotes(bob);
        assertThat(notes).hasSize(2).allSatisfy(n -> assertThat(n.get("text").asText()).endsWith(ONE_PAID_LATER));

        assertThat(paidLater(bob)).isEqualTo(1);
        accept(bob);
        assertThat(onPaidLater(dad)).isEqualTo(1);
        assertThat(paidLater(bob)).isZero();
        everyLedgerIsWhole();
    }

    /**
     * D-1496 with a restore and its undo before Dad's Accept: his side in dollars (D-1493). His summary counts what
     * the latest restore decides for the record, never twice, and it is what his Accept puts on his "paid later".
     */
    @Test
    void aRestoreAndItsUndoBeforeHisAcceptCountWhatHisAcceptDoes() throws IOException {
        long usd = dollars(bob);
        accept(bob);
        JsonNode dads = created(post(bob, uri + "/records", """
                {"date": "2026-09-10", "categoryId": %d, "amount": "30", "payerMemberId": %d,
                 "paymentAccountId": %d, "accountAmount": "33.00"}""".formatted(groceries, dad, usd)));
        AcceptingMode.everybodyAccepts(this, family);
        long snapshot = snapshot(alice, "Undo");
        edit(bob, dads, "{\"amount\": \"40\", \"accountAmount\": \"44.00\"}");
        accept(alice);
        long before = restore(alice, snapshot).get("beforeSnapshotId").asLong();
        assertThat(paidLater(bob)).isEqualTo(1);

        restore(alice, before);
        int summary = paidLater(bob);
        // The undo moves the amount back over his dollar side, so it goes to "paid later" too (D-1493): once.
        assertThat(summary).isEqualTo(1);
        accept(bob);
        assertThat(onPaidLater(dad)).isEqualTo(summary);
        assertThat(jdbc.sql("SELECT count(*) FROM posting WHERE account_id = ? AND currency <> 'USD'").param(usd)
                .query(Long.class).single()).isZero();
        everyLedgerIsWhole();
    }

    /**
     * D-1496 per recipient: Carol takes Kid's place with an account; Dad pays two records and Carol one, each deleted
     * by its payer after the snapshot. After Mum's restore Dad reads 2 and Carol 1, each only his own, Mum none; their
     * Accepts put exactly those on their "paid later". Mum's preview counts none of theirs (D-1495).
     */
    @Test
    void eachMemberReadsOnlyHisOwnCount() throws IOException {
        String carol = newUser();
        ok(get(carol, "/api/accounts"));
        rawSql("UPDATE ledger_member SET user_sub = ?, claimed_seat = TRUE, join_date = DATE '2026-09-01', "
                + "accepted_revision = (SELECT revision FROM ledger WHERE id = ?) WHERE id = ?", carol, family, kid);
        JsonNode one = record(bob, "2026-09-10", "30", dad, cash(bob));
        JsonNode two = record(bob, "2026-09-11", "20", dad, cash(bob));
        JsonNode hers = record(carol, "2026-09-12", "10", kid, cash(carol));
        AcceptingMode.everybodyAccepts(this, family);
        long snapshot = snapshot(alice, "Three");
        remove(bob, one);
        remove(bob, two);
        remove(carol, hers);
        accept(alice);

        JsonNode preview = preview(alice, snapshot);
        assertThat(counts(preview)).isEqualTo(expected("RETURNED", 3));
        assertThat(preview.has("ownPaymentLater")).isFalse();
        restore(alice, snapshot);

        assertThat(paidLater(bob)).isEqualTo(2);
        assertThat(ok(get(bob, uri + "/pending")).get("paidLaterText").asText()).isEqualTo("2 of your payments moved "
                + "to 'Payments without a specified account': place them after you accept");
        assertThat(paidLater(carol)).isEqualTo(1);
        assertThat(paidLater(alice)).isZero();
        assertThat(restoredNotes(bob).getFirst().get("text").asText()).endsWith("place them after you accept");
        assertThat(restoredNotes(carol).getFirst().get("text").asText()).endsWith(ONE_PAID_LATER);
        assertThat(restoredNotes(alice)).isEmpty();
        accept(bob);
        accept(carol);
        assertThat(onPaidLater(dad)).isEqualTo(2);
        assertThat(onPaidLater(kid)).isEqualTo(1);
    }

    /** D-1501: the restorer's own payment with no entry is counted for her, in her preview only. */
    @Test
    void theRestorerSeesHerOwnPaymentsGoingToPaidLater() throws IOException {
        JsonNode mums = record(alice, "2026-09-10", "30", mum, cash(alice));
        AcceptingMode.everybodyAccepts(this, family);
        long snapshot = snapshot(alice, "Own");
        remove(alice, mums);

        JsonNode preview = preview(alice, snapshot);
        assertThat(preview.get("ownPaymentLater").asInt()).isEqualTo(1);
        assertThat(preview.get("ownPaymentLaterNote").asText())
                .isEqualTo("the payment goes to 'paid later'; choose the account again");
        accept(bob);
        JsonNode dads = preview(bob, snapshot);
        assertThat(dads.has("ownPaymentLater")).isFalse();
        assertThat(dads.has("ownPaymentLaterNote")).isFalse();
        restore(alice, snapshot);
        assertThat(paidLater(bob)).isZero();
        assertThat(paidLater(alice)).isZero();
    }

    /** Every family entry of the user: per entry and currency, the sum of its postings (each must be 0). */
    private List<String> unbalanced(String user) {
        return jdbc.sql("""
                SELECT e.id || ' ' || p.currency || ' ' || sum(p.amount) FROM journal_entry e
                JOIN posting p ON p.entry_id = e.id JOIN ledger l ON l.id = e.ledger_id
                JOIN ledger_member m ON m.ledger_id = l.id AND m.user_sub = ? AND l.type = 'PERSONAL'
                GROUP BY e.id, p.currency HAVING sum(p.amount) <> 0""").param(user).query(String.class).list();
    }

    /** Mum's EUR record of 30 paid from her new dollar account (33 USD), everybody caught up. */
    private JsonNode mumsDollarRecord(long usd) throws IOException {
        accept(alice);
        JsonNode mums = created(post(alice, uri + "/records", """
                {"date": "2026-09-10", "categoryId": %d, "amount": "30", "payerMemberId": %d,
                 "paymentAccountId": %d, "accountAmount": "33.00"}""".formatted(groceries, mum, usd)));
        AcceptingMode.everybodyAccepts(this, family);
        return mums;
    }

    /**
     * The restorer's own side in another currency than the record (HIST-5d, item 3a): Mum paid a EUR record from her
     * dollar account and moved its date and comment after the snapshot. Her restore brings the record back as at the
     * snapshot; her dollar side stays in dollars on her account, her books and Dad's (after his Accept) are as at the
     * snapshot, and every entry sums to zero per currency.
     */
    @Test
    void theRestorerPaysFromAnAccountInAnotherCurrency() throws IOException {
        long usd = dollars(alice);
        JsonNode mums = mumsDollarRecord(usd);
        long snapshot = snapshot(alice, "Dollars");
        Map<Long, String> atSnapshot = records();
        List<String> mumsBooks = books(alice);
        List<String> dadsBooks = books(bob);
        edit(alice, mums, "{\"date\": \"2026-09-12\", \"comment\": \"moved\"}");
        assertThat(records()).isNotEqualTo(atSnapshot);

        JsonNode result = restore(alice, snapshot);

        assertThat(counts(result)).isEqualTo(expected("RESTORED", 1));
        Map<Long, String> now = records();
        atSnapshot.forEach((id, content) -> assertThat(now.get(id)).as("record %d", id).isEqualTo(content));
        assertThat(books(alice)).isEqualTo(mumsBooks);
        assertThat(jdbc.sql("SELECT count(*) FROM posting WHERE account_id = ? AND currency <> 'USD'").param(usd)
                .query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM posting WHERE account_id = ? AND amount = -33").param(usd)
                .query(Long.class).single()).isEqualTo(1);
        assertThat(ok(get(alice, uri + "/pending")).has("paidLater")).isFalse();
        // HIST-5e: nothing moves to "paid later" when the amount stays (D-1499 = B changes only an amount change).
        assertThat(result.has("ownPaymentLater")).isFalse();
        assertThat(paidLaterLines(jdbc, alice)).isEmpty();
        assertThat(runPaidLater(result.get("runId").asLong(), mum)).isEqualTo("null");
        assertThat(restoreEvent().has("restorerPaymentLater")).isFalse();
        // D-1518: Dad's view of the event is the same as after the restore that moves her side (the test below).
        assertThat(dadsViewOfTheRestore(result)).isEqualTo(expectedRestoreEvent("Dollars", result, 1));
        accept(bob);
        assertThat(books(bob)).isEqualTo(dadsBooks);
        assertThat(unbalanced(alice)).isEmpty();
        assertThat(unbalanced(bob)).isEmpty();
        everyLedgerIsWhole();
    }

    /**
     * The user's lines on her "Payments without a specified account" as "CURRENCY amount" (2 decimals), sorted. Shared
     * by the HIST-5e tests of the book and the version restore.
     */
    static List<String> paidLaterLines(org.springframework.jdbc.core.simple.JdbcClient jdbc, String user) {
        List<String> lines = new ArrayList<>(jdbc.sql("""
                SELECT p.currency, p.amount FROM posting p
                JOIN account a ON a.id = p.account_id
                JOIN ledger_member m ON m.ledger_id = a.ledger_id AND m.user_sub = ? AND m.ledger_type = 'PERSONAL'
                WHERE a.code = 'UNSPECIFIED_PAYMENTS'""").param(user)
                .query((row, n) -> row.getString(1) + " " + row.getBigDecimal(2)
                        .setScale(2, java.math.RoundingMode.UNNECESSARY).toPlainString()).list());
        lines.sort(null);
        return lines;
    }

    /** The record ids a run's {@code counts.paidLater} names for the member, as JSON text ("null" for none). */
    private String runPaidLater(long run, long member) {
        return jdbc.sql("SELECT coalesce(counts -> 'paidLater' -> ?, 'null'::jsonb)::text FROM restore_run WHERE id = ?")
                .param(String.valueOf(member)).param(run).query(String.class).single();
    }

    /**
     * Dad's view, through the Activity API, of the RESTORE event of the run the answer names: its details with the ids
     * that differ from one restore to another (snapshot, before snapshot, run) replaced by 0 (D-1518).
     */
    private JsonNode dadsViewOfTheRestore(JsonNode result) throws IOException {
        long run = result.get("runId").asLong();
        for (JsonNode event : ok(get(bob, "/api/activity?size=200")).get("content")) {
            JsonNode details = event.get("details");
            if (event.get("kind").asText().equals("RESTORE") && details.path("runId").asLong() == run) {
                com.fasterxml.jackson.databind.node.ObjectNode normalised = details.deepCopy();
                normalised.put("snapshotId", 0).put("beforeSnapshotId", 0).put("runId", 0);
                return normalised;
            }
        }
        throw new AssertionError("Dad sees no RESTORE event of run " + run);
    }

    /** A family snapshot restore's event details, normalised as {@link #dadsViewOfTheRestore} does them. */
    private JsonNode expectedRestoreEvent(String name, JsonNode result, int changed) {
        com.fasterxml.jackson.databind.node.ObjectNode details = json.createObjectNode();
        details.put("kind", "SNAPSHOT").put("snapshotId", 0).put("name", name).put("beforeSnapshotId", 0)
                .put("runId", 0).set("counts", result.get("counts"));
        details.put("changed", changed)
                .put("text", "Restored \"%s\": %d %s changed".formatted(name, changed, changed == 1 ? "record" : "records"));
        return details;
    }

    /** The budget's latest RESTORE event's details. */
    private JsonNode restoreEvent() throws IOException {
        return json.readTree(jdbc.sql("""
                SELECT details::text FROM activity_event WHERE ledger_id = ? AND kind = 'RESTORE'
                ORDER BY id DESC LIMIT 1""").param(family).query(String.class).single());
    }

    /**
     * D-1499 = B (HIST-5e, D-1512 to D-1516): when the restore moves the amount of a record the restorer paid from an
     * account in another currency, her side goes to her own "Payments without a specified account" in the record's
     * currency, for her to place; the preview and the answer count it, the run stores it for her, the Activity says it,
     * and neither her pending summary nor Dad's counts it. Restoring the BEFORE_RESTORE snapshot afterwards works.
     */
    @Test
    void theRestorersOwnSideInAnotherCurrencyGoesToPaidLaterOnAnAmountChange() throws IOException {
        long usd = dollars(alice);
        JsonNode mums = mumsDollarRecord(usd);
        long id = mums.get("id").asLong();
        long snapshot = snapshot(alice, "Dollars");
        edit(alice, mums, "{\"amount\": \"40\", \"accountAmount\": \"44.00\"}");
        accept(bob);

        JsonNode preview = preview(alice, snapshot);
        assertThat(blockers(preview)).isEmpty();
        assertThat(preview.get("restorable").asBoolean()).isTrue();
        assertThat(preview.get("ownPaymentLater").asInt()).isEqualTo(1);
        assertThat(preview.get("ownPaymentLaterNote").asText())
                .isEqualTo("the payment goes to 'paid later'; choose the account again");
        JsonNode result = ok(restoreAt(alice, snapshot, preview.get("revision").asLong()));

        assertThat(counts(result)).isEqualTo(expected("RESTORED", 1));
        assertThat(result.get("ownPaymentLater").asInt()).isEqualTo(1);
        assertThat(result.get("ownPaymentLaterText").asText())
                .isEqualTo("1 of your payments moved to 'Payments without a specified account': place it");
        assertThat(count("SELECT count(*) FROM posting WHERE account_id = ?", usd)).isZero();
        assertThat(paidLaterLines(jdbc, alice)).containsExactly("EUR -30.00");
        assertThat(ok(get(alice, uri + "/records/" + id)).get("yourPayment").get("later").asBoolean()).isTrue();
        long run = result.get("runId").asLong();
        assertThat(runPaidLater(run, mum)).isEqualTo("[" + id + "]");
        assertThat(runPaidLater(run, dad)).isEqualTo("null");
        // D-1518 (reverses D-1516): the event every member sees doesn't reveal her count; Dad's view of it is the
        // same as after the restore above that moves nothing to "paid later".
        JsonNode event = restoreEvent();
        assertThat(event.has("restorerPaymentLater")).isFalse();
        assertThat(event.get("text").asText()).isEqualTo("Restored \"Dollars\": 1 record changed");
        assertThat(dadsViewOfTheRestore(result)).isEqualTo(expectedRestoreEvent("Dollars", result, 1));
        assertThat(paidLater(alice)).isZero();
        assertThat(paidLater(bob)).isZero();
        accept(bob);
        assertThat(unbalanced(alice)).isEmpty();
        assertThat(unbalanced(bob)).isEmpty();
        everyLedgerIsWhole();

        // The BEFORE_RESTORE snapshot: her side is on "paid later" in the record's currency now, so it follows the
        // amount there and nothing more goes to "paid later".
        JsonNode undo = restore(alice, result.get("beforeSnapshotId").asLong());
        assertThat(counts(undo)).isEqualTo(expected("RESTORED", 1));
        assertThat(undo.has("ownPaymentLater")).isFalse();
        assertThat(paidLaterLines(jdbc, alice)).containsExactly("EUR -40.00");
        assertThat(ok(get(alice, uri + "/records/" + id)).get("amount").asText()).isEqualTo("40.00");
        assertThat(paidLater(alice)).isZero();
        accept(bob);
        assertThat(unbalanced(alice)).isEmpty();
        everyLedgerIsWhole();
    }

    /** Mum's settlement to Dad of 20 EUR, her side paid from `account` (with `accountAmount`, or none), all caught up. */
    private JsonNode mumsSettlement(long account, String accountAmount) throws IOException {
        accept(alice);
        JsonNode settlement = created(post(alice, uri + "/settlements", """
                {"date": "2026-09-12", "amount": "20", "payerMemberId": %d, "payeeMemberId": %d,
                 "paymentAccountId": %d%s}""".formatted(mum, dad, account,
                accountAmount == null ? "" : ", \"accountAmount\": \"" + accountAmount + "\"")));
        AcceptingMode.everybodyAccepts(this, family);
        return settlement;
    }

    /**
     * A restore touching a settlement side (HIST-5e, D-1512): Mum recorded a settlement to Dad from her dollar account;
     * the restore moves its amount back, so her side goes to her own "Payments without a specified account" in the
     * settlement's currency, counted in the answer for her alone; Dad's receiving side, never placed, follows at his
     * Accept, and every book balances.
     */
    @Test
    void theRestorersOwnSettlementSideInAnotherCurrencyGoesToPaidLater() throws IOException {
        long usd = dollars(alice);
        JsonNode settlement = mumsSettlement(usd, "22.00");
        long id = settlement.get("id").asLong();
        long snapshot = snapshot(alice, "Settled");
        edit(alice, settlement, "{\"amount\": \"25\", \"accountAmount\": \"27.50\"}");
        accept(bob);

        JsonNode preview = preview(alice, snapshot);
        assertThat(blockers(preview)).isEmpty();
        assertThat(preview.get("ownPaymentLater").asInt()).isEqualTo(1);
        JsonNode result = ok(restoreAt(alice, snapshot, preview.get("revision").asLong()));

        assertThat(counts(result)).isEqualTo(expected("RESTORED", 1));
        assertThat(result.get("ownPaymentLater").asInt()).isEqualTo(1);
        assertThat(result.get("ownPaymentLaterText").asText())
                .isEqualTo("1 of your payments moved to 'Payments without a specified account': place it");
        assertThat(ok(get(alice, uri + "/records/" + id)).get("amount").asText()).isEqualTo("20.00");
        assertThat(count("SELECT count(*) FROM posting WHERE account_id = ?", usd)).isZero();
        assertThat(paidLaterLines(jdbc, alice)).containsExactly("EUR -20.00");
        assertThat(runPaidLater(result.get("runId").asLong(), mum)).isEqualTo("[" + id + "]");
        assertThat(paidLater(alice)).isZero();
        assertThat(paidLater(bob)).isZero();
        assertThat(pending(bob)).isEqualTo(1);
        accept(bob);
        assertThat(unbalanced(alice)).isEmpty();
        assertThat(unbalanced(bob)).isEmpty();
        everyLedgerIsWhole();
    }

    /**
     * D-1487's limit on a settlement: once Dad put his receiving side of Mum's settlement on an account of his, a
     * restore that would move its amount is refused with FAMILY_SIDE_PLACED, and nothing moves.
     */
    @Test
    void aSettlementSideThePartnerPlacedBlocksARestoreOfItsAmount() throws IOException {
        JsonNode settlement = mumsSettlement(accountId(alice, "CASH"), null);
        long id = settlement.get("id").asLong();
        long snapshot = snapshot(alice, "Settled");
        edit(alice, settlement, "{\"amount\": \"25\"}");
        edit(bob, settlement, "{\"paymentAccountId\": %d}".formatted(accountId(bob, "CASH")));
        accept(alice);
        List<Long> before = footprint();

        JsonNode preview = preview(alice, snapshot);
        assertThat(blockers(preview)).containsExactly("FAMILY_SIDE_PLACED FAMILY_RECORD " + id + ": Dad has put their "
                + "side of family record " + id + " on an account of theirs; only they can change it");
        assertThat(preview.get("restorable").asBoolean()).isFalse();
        assertThat(restoreAt(alice, snapshot, preview.get("revision").asLong()))
                .hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(footprint()).isEqualTo(before);
        assertThat(ok(get(alice, uri + "/records/" + id)).get("amount").asText()).isEqualTo("25.00");
    }

    /**
     * D-1514's filter where the restorer isn't caught up past her own run: the natural flow leaves her accepted at her
     * run's revision (her own restore needs no Accept of hers), so this sets her member's accepted_revision below her run
     * in SQL, as a partner's change she hasn't accepted would leave her. The run names her record under her own id
     * (D-1513), and still her pending summary has no paidLater; without the actor filter it would count 1.
     */
    @Test
    void theRestorersOwnPaidLaterStaysOutOfHerSummaryWhileSheIsBehindHerRun() throws IOException {
        long usd = dollars(alice);
        JsonNode mums = mumsDollarRecord(usd);
        long id = mums.get("id").asLong();
        long snapshot = snapshot(alice, "Dollars");
        edit(alice, mums, "{\"amount\": \"40\", \"accountAmount\": \"44.00\"}");
        accept(bob);
        JsonNode result = restore(alice, snapshot);
        long run = result.get("runId").asLong();
        assertThat(runPaidLater(run, mum)).isEqualTo("[" + id + "]");

        // Forced: Mum behind her own run (accepted_revision below the run's revision).
        jdbc.sql("UPDATE ledger_member SET accepted_revision = ? WHERE id = ?")
                .param(result.get("revision").asLong() - 1).param(mum).update();

        JsonNode summary = ok(get(alice, uri + "/pending"));
        assertThat(summary.has("paidLater")).isFalse();
        assertThat(summary.has("paidLaterText")).isFalse();
    }

    /**
     * D-1514's filter in the notification lookup (`Notifications.page`): the restorer gets no notification of her own
     * restore, so this copies Dad's FAMILY_RESTORED notification to her member row in SQL, at her run's revision. Her
     * run names her record under her own id (D-1513), and still her copy reads exactly as Dad's, with no paid-later
     * sentence; without the actor filter it would say "1 of your payments moved …".
     */
    @Test
    void theRestorersOwnPaidLaterNeverReachesANotificationOfHerOwnRun() throws IOException {
        long usd = dollars(alice);
        JsonNode mums = mumsDollarRecord(usd);
        long id = mums.get("id").asLong();
        long snapshot = snapshot(alice, "Dollars");
        edit(alice, mums, "{\"amount\": \"40\", \"accountAmount\": \"44.00\"}");
        accept(bob);
        JsonNode result = restore(alice, snapshot);
        assertThat(runPaidLater(result.get("runId").asLong(), mum)).isEqualTo("[" + id + "]");
        assertThat(restoredNotes(alice)).isEmpty();
        List<JsonNode> dads = restoredNotes(bob);
        assertThat(dads).hasSize(1);

        // This test depends on the actor_member filter of the paid-later lookup in Notifications.page
        // (Notifications.java:206, `rr.actor_member IS DISTINCT FROM n.recipient_member_id`); without it it fails.
        // Forced: a copy of Dad's notification of her run, addressed to her.
        jdbc.sql("""
                INSERT INTO notification (ledger_id, recipient_member_id, kind, author_member_id, from_revision,
                                          to_revision, changes_count)
                SELECT ledger_id, ?, kind, author_member_id, from_revision, to_revision, changes_count
                FROM notification WHERE id = ?""").param(mum).param(dads.get(0).get("id").asLong()).update();

        List<JsonNode> hers = restoredNotes(alice);
        assertThat(hers).hasSize(1);
        assertThat(hers.get(0).get("text").asText()).isEqualTo(dads.get(0).get("text").asText())
                .doesNotContain("your payments");
    }

    /**
     * A restore of Dad's after Mum's (HIST-5e, D-1514): her own record ids in Mum's run never count in her pending
     * summary, nor in Dad's, whose restore writes the record again.
     */
    @Test
    void theRestorersOwnPaidLaterNeverCountsInHerSummaryAfterAnotherRestore() throws IOException {
        long usd = dollars(alice);
        JsonNode mums = mumsDollarRecord(usd);
        long snapshot = snapshot(alice, "Dollars");
        edit(alice, mums, "{\"amount\": \"40\", \"accountAmount\": \"44.00\"}");
        accept(bob);
        long before = restore(alice, snapshot).get("beforeSnapshotId").asLong();
        accept(bob);
        JsonNode dads = restore(bob, before);
        assertThat(dads.has("ownPaymentLater")).isFalse();
        assertThat(paidLater(alice)).isZero();
        assertThat(paidLater(bob)).isZero();
        accept(alice);
        assertThat(unbalanced(alice)).isEmpty();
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
