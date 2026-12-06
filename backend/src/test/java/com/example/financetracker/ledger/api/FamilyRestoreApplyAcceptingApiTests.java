package com.example.financetracker.ledger.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.example.financetracker.ledger.family.FamilyAcceptanceSwitch;
import com.example.financetracker.ledger.family.FamilyInvariants;
import com.example.financetracker.ledger.history.RestoreService;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * {@link FamilyRestoreApplyApiTests} with acceptance on (D-1321, D-1360, D-1474, D-1477): the restore posts only the
 * restorer and moves his counter; the other members' records are pending and their Accept posts them (a gone payment to their
 * "paid later") and reads the FAMILY_RESTORED notification. Pending changes in a budget of the snapshot block it.
 * After each test everybody accepts and the invariants of acceptance hold.
 */
@TestPropertySource(properties = FamilyAcceptanceSwitch.PROPERTY + "=true")
class FamilyRestoreApplyAcceptingApiTests extends FamilyRestoreApplyApiTests {

    @Override
    void catchUp(String user) throws IOException {
        ok(post(user, uri + "/accept", "{}"));
    }

    @Override
    boolean accepting() {
        return true;
    }

    @AfterEach
    @Override
    void theInvariantsHold() {
        try {
            AcceptingMode.everybodyAccepts(this, family);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Accepting a restore: the restorer is caught up at once; Dad's records wait for his Accept, which reads the note. */
    @Test
    void theOthersAcceptTheRestore() throws IOException {
        JsonNode record = record(alice, "2026-09-10", groceries, "30", kid, "");
        long snapshot = snapshot(alice);
        edit(alice, record, """
                {"amount": "40"}""");
        catchUp(bob);
        java.util.List<String> dadsBefore = books(bob);

        restore(alice, snapshot);

        assertThat(ok(get(alice, uri + "/pending")).get("count").asInt()).isZero();
        assertThat(count("SELECT accepted_revision FROM ledger_member WHERE id = ?", mum)).isEqualTo(revision(family));
        assertThat(ok(get(bob, uri + "/pending")).get("count").asInt()).isEqualTo(1);
        // Dad's books still show the amount he accepted last.
        assertThat(books(bob)).isEqualTo(dadsBefore);
        assertThat(ok(get(bob, "/api/notifications")).get("content").get(0).get("read").asBoolean()).isFalse();

        assertThat(ok(post(bob, uri + "/accept", "{}")).get("accepted").asInt()).isEqualTo(1);

        assertThat(ok(get(bob, "/api/notifications")).get("content").get(0).get("read").asBoolean()).isTrue();
        assertThat(books(bob)).isNotEqualTo(dadsBefore);
        everyLedgerIsWhole(alice, bob);
    }

    @Autowired
    private RestoreService restoring;

    @AfterEach
    void resetTheHook() {
        restoring.stepHook(null);
    }

    /**
     * Dad's Accept while her restore is held in its family writes: it waits on the budget's row, then posts what the
     * restore wrote; no deadlock (40P01), nothing above 400.
     */
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void anAcceptDuringARestoreWaitsForIt(CapturedOutput output) throws Exception {
        JsonNode record = record(alice, "2026-09-10", groceries, "30", kid, "");
        long id = record.get("id").asLong();
        long snapshot = snapshot(alice);
        edit(alice, record, """
                {"amount": "40"}""");
        JsonNode preview = preview(alice, snapshot);
        CountDownLatch reached = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger pid = new AtomicInteger();
        restoring.stepHook(step -> {
            if (step.equals("family_record:" + id) && reached.getCount() > 0) {
                pid.set(jdbc.sql("SELECT pg_backend_pid()").query(Integer.class).single());
                reached.countDown();
                try {
                    release.await(60, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        });
        CompletableFuture<MvcTestResult> restore = CompletableFuture.supplyAsync(() -> restoreWith(alice, snapshot,
                at(preview)));
        CompletableFuture<MvcTestResult> accept = null;
        try {
            assertThat(reached.await(30, TimeUnit.SECONDS)).isTrue();
            accept = CompletableFuture.supplyAsync(() -> post(bob, uri + "/accept", "{}"));
            boolean waits = false;
            for (int i = 0; i < 200 && !waits; i++) {
                // The Accept's first statement: the budget's row, which the restore holds.
                waits = count("SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock' "
                        + "AND ? = ANY(pg_blocking_pids(pid)) "
                        + "AND query LIKE 'SELECT revision FROM ledger WHERE id = % FOR NO KEY UPDATE'", pid.get()) > 0;
                Thread.sleep(100);
            }
            assertThat(waits).as("the accept waits for the restore").isTrue();
            assertThat(accept).isNotDone();
        } finally {
            release.countDown();
        }
        assertThat(restore.get(60, TimeUnit.SECONDS)).hasStatus(HttpStatus.OK);
        assertThat(accept.get(60, TimeUnit.SECONDS).getResponse().getStatus()).isLessThan(400);
        assertThat(output.getAll()).doesNotContain("40P01").doesNotContain("deadlock detected");
        assertThat(ok(get(bob, uri + "/pending")).get("count").asInt()).isZero();
        assertThat(ok(get(bob, uri + "/records/" + id)).get("amount").asText()).isEqualTo("30.00");
    }

    @Autowired
    private FamilyAcceptanceSwitch acceptance;

    /**
     * D-1360: a restore with acceptance on leaves another member's payment without an entry until their Accept. Once
     * acceptance is switched off, every posting of that record puts it on their "paid later": the payer's own edit and
     * another member's edit answer 200 and the books stay whole.
     */
    @Test
    void aRestoredRecordStaysEditableOnceAcceptanceIsSwitchedOff() throws IOException {
        JsonNode paid = record(alice, "2026-09-10", groceries, "30", kid, "");
        long id = paid.get("id").asLong();
        long snapshot = snapshot(alice);
        remove(alice, paid);
        String carol = newUser();
        ok(get(carol, "/api/accounts"));
        rawSql("UPDATE ledger_member SET user_sub = ?, claimed_seat = TRUE, join_date = DATE '2026-09-01', "
                + "accepted_revision = (SELECT revision FROM ledger WHERE id = ?) WHERE id = ?", carol, family, kid);
        restore(alice, snapshot);
        assertThat(count("SELECT count(*) FROM family_entry_link WHERE record_id = ? AND member_id = ? "
                + "AND link_type = 'PAYMENT'", id, kid)).isZero();

        ReflectionTestUtils.setField(acceptance, "enabled", false);
        try {
            // The payer's own edit, then another member's.
            ok(patch(carol, uri + "/records/" + id + "?version=" + ok(get(carol, uri + "/records/" + id))
                    .get("version").asLong(), """
                    {"amount": "31"}"""));
            JsonNode theirs = ok(get(carol, uri + "/records/" + id));
            assertThat(theirs.get("yourPayment").get("later").asBoolean()).isTrue();
            assertThat(theirs.get("yourPayment").get("amount").asText()).isEqualTo("31.00");
            ok(patch(alice, uri + "/records/" + id + "?version=" + theirs.get("version").asLong(), """
                    {"comment": "after the switch"}"""));
            assertThat(ok(get(carol, uri + "/records/" + id)).get("yourPayment").get("later").asBoolean()).isTrue();
            FamilyInvariants.check(jdbc, family);
            everyLedgerIsWhole(alice, bob, carol);
        } finally {
            ReflectionTestUtils.setField(acceptance, "enabled", true);
        }
    }

    // --- D-1474, D-1477: pending changes in a budget of the snapshot block the restore ---

    @Test
    void pendingChangesBlockABudgetTheRestoreWritesTo() throws IOException {
        JsonNode record = record(alice, "2026-09-10", groceries, "30", kid, "");
        long snapshot = snapshot(alice);
        edit(alice, record, """
                {"comment": "changed"}""");
        catchUp(bob);
        record(bob, "2026-09-11", groceries, "20", kid, "");

        JsonNode preview = preview(alice, snapshot);

        assertThat(blockers(preview)).containsExactly("FAMILY_PENDING_CHANGES: Accept the 1 pending change in 'Home' "
                + "first");
        assertThat(restoreWith(alice, snapshot, at(preview))).hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
    }

    @Test
    void pendingChangesBlockABudgetWhoseCategoryARestoredEntryUses() throws IOException {
        JsonNode entry = newEntry(alice, """
                {"kind": "EXPENSE", "entryDate": "2026-09-10", "memo": "family category", "accountId": %d,
                 "currency": "EUR", "amount": "5.00", "categoryId": %d}""".formatted(accountId(alice, "CASH"),
                groceries));
        long snapshot = snapshot(alice);
        ok(put(alice, "/api/entries/" + entry.get("id").asLong() + "?version=" + entry.get("version").asLong(), """
                {"kind": "EXPENSE", "entryDate": "2026-09-10", "memo": "moved", "accountId": %d,
                 "currency": "EUR", "amount": "5.00", "categoryId": %d}""".formatted(accountId(alice, "CASH"),
                personalCategory(alice, "BOOKS"))));
        record(bob, "2026-09-11", groceries, "20", kid, "");

        JsonNode preview = preview(alice, snapshot);

        assertThat(budget(preview, family).get("counts").get("RESTORED").asInt()).isZero();
        assertThat(blockers(preview)).containsExactly("FAMILY_PENDING_CHANGES: Accept the 1 pending change in 'Home' "
                + "first");
        assertThat(restoreWith(alice, snapshot, at(preview))).hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
    }

    @Test
    void pendingChangesBlockEvenAPersonalOnlyRestore() throws IOException {
        JsonNode entry = newEntry(alice, """
                {"kind": "EXPENSE", "entryDate": "2026-09-10", "memo": "one", "accountId": %d,
                 "currency": "EUR", "amount": "5.00", "categoryId": %d}""".formatted(accountId(alice, "CASH"),
                personalCategory(alice, "BOOKS")));
        long snapshot = snapshot(alice);
        ok(put(alice, "/api/entries/" + entry.get("id").asLong() + "?version=" + entry.get("version").asLong(), """
                {"kind": "EXPENSE", "entryDate": "2026-09-11", "memo": "two", "accountId": %d,
                 "currency": "EUR", "amount": "6.00", "categoryId": %d}""".formatted(accountId(alice, "CASH"),
                personalCategory(alice, "BOOKS"))));
        record(bob, "2026-09-11", groceries, "20", kid, "");

        JsonNode preview = preview(alice, snapshot);

        assertThat(blockers(preview)).containsExactly("FAMILY_PENDING_CHANGES: Accept the 1 pending change in 'Home' "
                + "first");
        assertThat(restoreWith(alice, snapshot, at(preview))).hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
        catchUp(alice);
        Done done = restore(alice, snapshot);
        assertThat(done.result().get("counts").get("RESTORED").asInt()).isEqualTo(1);
    }

    /** Dad's lines of his payment of the record: "account-code currency amount", sorted. */
    private java.util.List<String> dadsPayment(long record) {
        return jdbc.sql("""
                SELECT a.code || ' ' || p.currency || ' ' || p.amount FROM family_entry_link l
                JOIN journal_entry e ON e.id = l.entry_id JOIN posting p ON p.entry_id = e.id
                JOIN account a ON a.id = p.account_id
                WHERE l.family_ledger_id = ? AND l.member_id = ? AND l.record_id = ? AND l.link_type = 'PAYMENT'
                  AND l.detached_at IS NULL AND a.family_ledger_id IS NULL
                ORDER BY 1""").param(family).param(dad).param(record).query(String.class).list();
    }

    /**
     * D-1493 through a book restore: Dad paid a EUR record from his dollar account, Mum (an owner) changed its amount
     * after her snapshot. Her restore isn't blocked (D-1487), her preview doesn't count his side (D-1497), and at
     * Dad's Accept his payment goes to "paid later", never a EUR line on his dollar account.
     */
    @Test
    void aPartnersSideInAnotherCurrencyGoesToPaidLaterThroughABookRestore() throws IOException {
        long dollars = body(post(bob, "/api/accounts", """
                {"code": "USD_CASH", "name": "Dollars", "type": "ASSET", "defaultCurrency": "USD"}"""),
                HttpStatus.CREATED).get("id").asLong();
        catchUp(bob);
        JsonNode dads = created(post(bob, uri + "/records", """
                {"date": "2026-09-10", "categoryId": %d, "amount": "30", "payerMemberId": %d,
                 "paymentAccountId": %d, "accountAmount": "33.00",
                 "split": {"method": "ONE_MEMBER", "memberId": %d}}""".formatted(groceries, dad, dollars, mum)));
        long id = dads.get("id").asLong();
        catchUp(alice);
        long snapshot = snapshot(alice);
        String atSnapshot = rowAmount(id);
        mumsAmount(id, "40");
        assertThat(dadsPayment(id)).anyMatch(line -> line.startsWith("USD_CASH USD"));

        Done done = restore(alice, snapshot);
        // D-1495, D-1497: Mum's preview doesn't count Dad's side, which only the currency of his account sends there.
        assertThat(budget(done.preview(), family).get("paymentLater").asInt()).isZero();
        // D-1500: Dad's own summary tells him, after a book restore too.
        assertThat(ok(get(bob, uri + "/pending")).get("paidLater").asInt()).isEqualTo(1);
        assertThat(ok(get(alice, uri + "/pending")).has("paidLater")).isFalse();
        JsonNode note = ok(get(bob, "/api/notifications")).get("content").get(0);
        assertThat(note.get("kind").asText()).isEqualTo("FAMILY_RESTORED");
        assertThat(note.get("text").asText()).endsWith(". 1 of your payments moved to 'Payments without a specified "
                + "account': place it after you accept");
        catchUp(bob);
        assertThat(ok(get(bob, uri + "/pending")).has("paidLater")).isFalse();

        assertThat(dadsPayment(id)).noneMatch(line -> line.startsWith("USD_CASH"))
                .anyMatch(line -> line.startsWith("UNSPECIFIED_PAYMENTS EUR"));
        assertThat(count("SELECT count(*) FROM posting WHERE account_id = ? AND currency <> 'USD'", dollars)).isZero();
        assertThat(rowAmount(id)).isEqualTo(atSnapshot);
        everyLedgerIsWhole(alice, bob);
    }

    /**
     * Mum's change of the record's amount, which only its payer can make through the API: written with plain SQL (the
     * row, its one share, its paying side in the record's currency) with Mum's version, so that her book restore plans
     * it as hers.
     */
    private void mumsAmount(long id, String amount) {
        rawSql(("DO $$ BEGIN UPDATE family_record SET base_amount = %s, original_amount = %s, "
                + "original_currency = currency, base_rate = NULL, base_rate_source = NULL, base_rate_date = NULL, "
                + "version = version + 1 WHERE id = %d; UPDATE family_share SET amount = %s WHERE record_id = %d; "
                + "END $$").formatted(amount, amount, id, amount, id));
        jdbc.sql("UPDATE ledger SET revision = revision + 1 WHERE id = ?").param(family).update();
        seed(com.example.financetracker.ledger.history.RecordType.FAMILY_RECORD, id, "UPDATE",
                content(com.example.financetracker.ledger.history.RecordType.FAMILY_RECORD, id), mum);
        // Mum, its author, has accepted it, as her own change leaves her.
        rawSql("UPDATE ledger_member SET accepted_revision = (SELECT revision FROM ledger WHERE id = ?) WHERE id = ?",
                family, mum);
    }

    private String rowAmount(long id) {
        return jdbc.sql("SELECT base_amount::text || ' ' || currency FROM family_record WHERE id = ?").param(id)
                .query(String.class).single();
    }

    /**
     * Minor 1 of HIST-5c's review: a book restore by Mum of a record Dad paid from his own account in the record's
     * currency (D-1487): not blocked; at Dad's Accept his payment is back on his account at the snapshot's amount.
     */
    @Test
    void aPartnerAsPayerInTheRecordsCurrencyIsRestoredThroughABookRestore() throws IOException {
        catchUp(bob);
        JsonNode dads = created(post(bob, uri + "/records", """
                {"date": "2026-09-10", "categoryId": %d, "amount": "20", "payerMemberId": %d,
                 "paymentAccountId": %d, "split": {"method": "ONE_MEMBER", "memberId": %d}}"""
                .formatted(groceries, dad, accountId(bob, "CASH"), mum)));
        long id = dads.get("id").asLong();
        catchUp(alice);
        catchUp(bob);
        java.util.List<String> dadsBooks = books(bob);
        long snapshot = snapshot(alice);
        String atSnapshot = rowAmount(id);
        mumsAmount(id, "25");

        restore(alice, snapshot);
        catchUp(bob);

        assertThat(rowAmount(id)).isEqualTo(atSnapshot);
        assertThat(dadsPayment(id)).anyMatch(line -> line.equals("CASH EUR -20.0000"));
        assertThat(books(bob)).isEqualTo(dadsBooks);
        everyLedgerIsWhole(alice, bob);
    }
}
