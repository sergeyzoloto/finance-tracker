package com.example.financetracker.ledger.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import com.example.financetracker.ledger.family.FamilyAcceptanceSwitch;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;

/**
 * {@link FamilyVersionRestoreApiTests} with acceptance on (D-1321, D-1359, D-1360): the restore posts only the restorer;
 * the other members' Accept posts the record (a gone payment to their "paid later") and reads the notification; his own
 * pending changes block a restore that writes to the budget. After each test everybody accepts.
 */
@TestPropertySource(properties = FamilyAcceptanceSwitch.PROPERTY + "=true")
class FamilyVersionRestoreAcceptingApiTests extends FamilyVersionRestoreApiTests {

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

    /**
     * D-1500: a family record's version restore that sends another member's payment to his "paid later" tells him,
     * in his pending summary and his notification, and nobody else; his Accept puts it there.
     */
    @Test
    void thePartnersSummaryAndNotificationCountHisPaymentAfterAVersionRestore() throws IOException {
        long id = record(alice, "2026-09-10", groceries, "30", kid, "").get("id").asLong();
        remove(alice, id);
        String carol = newUser();
        ok(get(carol, "/api/accounts"));
        rawSql("UPDATE ledger_member SET user_sub = ?, claimed_seat = TRUE, join_date = DATE '2026-09-01', "
                + "accepted_revision = (SELECT revision FROM ledger WHERE id = ?) WHERE id = ?", carol, family, kid);

        restore(alice, id, 1);

        String sentence = "1 of your payments moved to 'Payments without a specified account': place it after you "
                + "accept";
        JsonNode carols = ok(get(carol, uri + "/pending"));
        assertThat(carols.get("paidLater").asInt()).isEqualTo(1);
        assertThat(carols.get("paidLaterText").asText()).isEqualTo(sentence);
        assertThat(ok(get(carol, "/api/notifications")).get("content").get(0).get("text").asText())
                .isEqualTo("Mum restored their records in the family budget. " + sentence);
        assertThat(ok(get(alice, uri + "/pending")).has("paidLater")).isFalse();
        assertThat(ok(get(bob, uri + "/pending")).has("paidLater")).isFalse();
        catchUp(carol);
        assertThat(ok(get(carol, uri + "/pending")).has("paidLater")).isFalse();
        assertThat(ok(get(carol, uri + "/records/" + id)).get("yourPayment").get("later").asBoolean()).isTrue();
    }

    /**
     * D-1499 = B through a family record's version restore (HIST-5e, D-1512, D-1515): Mum paid a EUR record from her
     * dollar account and changed its amount; restoring version 1 sends her side to her own "Payments without a
     * specified account" in euros, the preview's {@code paymentLater} and the budget's result count it, and the family
     * run stores her record id. A comment-only version restore keeps her side in dollars.
     */
    @Test
    void theRestorersOwnSideInAnotherCurrencyGoesToPaidLater() throws IOException {
        long usd = body(post(alice, "/api/accounts", """
                {"code": "USD_CASH", "name": "Dollars", "type": "ASSET", "defaultCurrency": "USD"}"""),
                HttpStatus.CREATED).get("id").asLong();
        long id = created(post(alice, uri + "/records", """
                {"date": "2026-09-10", "categoryId": %d, "amount": "30", "payerMemberId": %d,
                 "paymentAccountId": %d, "accountAmount": "33.00"}""".formatted(groceries, mum, usd)))
                .get("id").asLong();
        edit(alice, id, """
                {"comment": "noted"}""");
        catchUp(bob);

        Done comment = restore(alice, id, 1);
        assertThat(comment.preview().get("families").get(0).get("paymentLater").asInt()).isZero();
        assertThat(comment.result().get("families").get(0).has("ownPaymentLater")).isFalse();
        assertThat(count("SELECT count(*) FROM posting WHERE account_id = ? AND currency = 'USD' AND amount = -33",
                usd)).isEqualTo(1);
        catchUp(bob);
        edit(alice, id, """
                {"amount": "40", "accountAmount": "44.00"}""");
        catchUp(bob);

        Done done = restore(alice, id, 1);

        assertThat(done.preview().get("families").get(0).get("paymentLater").asInt()).isEqualTo(1);
        JsonNode written = done.result().get("families").get(0);
        assertThat(written.get("ownPaymentLater").asInt()).isEqualTo(1);
        assertThat(written.get("ownPaymentLaterText").asText())
                .isEqualTo("1 of your payments moved to 'Payments without a specified account': place it");
        assertThat(count("SELECT count(*) FROM posting WHERE account_id = ?", usd)).isZero();
        assertThat(FamilySnapshotRestoreAcceptingApiTests.paidLaterLines(jdbc, alice)).containsExactly("EUR -30.00");
        assertThat(jdbc.sql("SELECT (counts -> 'paidLater' -> ?)::text FROM restore_run WHERE id = ?")
                .param(String.valueOf(mum)).param(written.get("runId").asLong()).query(String.class).single())
                .isEqualTo("[" + id + "]");
        assertThat(ok(get(alice, uri + "/pending")).has("paidLater")).isFalse();
        assertThat(ok(get(bob, uri + "/pending")).has("paidLater")).isFalse();
        catchUp(bob);
        everyLedgerIsWhole(alice, bob);
    }

    /** The restorer is caught up at once; Dad's books wait for his Accept, which reads the notification. */
    @Test
    void theOtherMemberAcceptsTheRestore() throws IOException {
        long id = record(alice, "2026-09-10", groceries, "30", kid, "").get("id").asLong();
        edit(alice, id, """
                {"amount": "40"}""");
        catchUp(bob);
        List<String> dadsBefore = books(bob);

        restore(alice, id, 1);

        assertThat(ok(get(alice, uri + "/pending")).get("count").asInt()).isZero();
        assertThat(ok(get(bob, uri + "/pending")).get("count").asInt()).isEqualTo(1);
        assertThat(books(bob)).isEqualTo(dadsBefore);
        assertThat(ok(get(bob, "/api/notifications")).get("content").get(0).get("read").asBoolean()).isFalse();

        assertThat(ok(post(bob, uri + "/accept", "{}")).get("accepted").asInt()).isEqualTo(1);

        assertThat(ok(get(bob, "/api/notifications")).get("content").get(0).get("read").asBoolean()).isTrue();
        assertThat(books(bob)).isNotEqualTo(dadsBefore);
        everyLedgerIsWhole(alice, bob);
    }

    /** D-1359: his pending changes block a restore that writes to the budget; nothing is written. */
    @Test
    void hisPendingChangesBlock() throws IOException {
        long id = record(alice, "2026-09-10", groceries, "30", kid, "").get("id").asLong();
        edit(alice, id, """
                {"comment": "changed"}""");
        catchUp(bob);
        record(bob, "2026-09-12", groceries, "8", kid, "");
        JsonNode preview = preview(alice, id, 1);
        assertThat(blockers(preview)).containsExactly("FAMILY_PENDING_CHANGES: Accept the 1 pending change in 'Home' "
                + "first");
        Map<String, Long> before = state();

        assertThat(restoreWith(alice, id, 1, FamilyRestoreApplyApiTests.at(preview)))
                .hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);

        assertThat(state()).isEqualTo(before);
    }
}
