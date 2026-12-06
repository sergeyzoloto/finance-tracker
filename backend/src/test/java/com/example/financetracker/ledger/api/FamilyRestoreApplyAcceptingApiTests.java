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
}
