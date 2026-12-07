package com.example.financetracker.ledger.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;

import com.example.financetracker.ledger.family.FamilyAcceptanceSwitch;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;

/**
 * {@link BookSnapshotApiTests} with acceptance on (D-1327): the other member's save posts to him only and his Accept
 * takes the family row as a save does; after each test everybody accepts, and the invariants of acceptance hold.
 */
@TestPropertySource(properties = FamilyAcceptanceSwitch.PROPERTY + "=true")
class BookSnapshotAcceptingApiTests extends BookSnapshotApiTests {

    @Override
    HttpStatus acceptAnswers() {
        return HttpStatus.OK;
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
     * D-1499 = B through a book restore (HIST-5e, D-1512, D-1515): Mum paid a EUR record from her dollar account and
     * changed its amount after her book snapshot; the book restore sends her side to her own "Payments without a
     * specified account" in euros, counts it in the budget's {@code paymentLater} and in the budget's result, and
     * stores her record id in the family run.
     */
    @Test
    void theRestorersOwnSideInAnotherCurrencyGoesToPaidLater() throws IOException {
        AcceptingMode.everybodyAccepts(this, family);
        long usd = body(post(alice, "/api/accounts", """
                {"code": "USD_CASH", "name": "Dollars", "type": "ASSET", "defaultCurrency": "USD"}"""),
                HttpStatus.CREATED).get("id").asLong();
        JsonNode record = created(post(alice, uri + "/records", """
                {"date": "2026-09-10", "categoryId": %d, "amount": "30", "payerMemberId": %d,
                 "paymentAccountId": %d, "accountAmount": "33.00"}""".formatted(groceries, mum, usd)));
        long id = record.get("id").asLong();
        AcceptingMode.everybodyAccepts(this, family);
        long snapshot = body(post(alice, "/api/snapshots", "{}"), HttpStatus.CREATED).get("id").asLong();
        ok(patch(alice, uri + "/records/" + id + "?version=" + ok(get(alice, uri + "/records/" + id)).get("version")
                .asLong(), """
                {"amount": "40", "accountAmount": "44.00"}"""));
        AcceptingMode.everybodyAccepts(this, family);

        JsonNode preview = ok(post(alice, "/api/snapshots/" + snapshot + "/restore-preview", "{}"));
        assertThat(FamilyRestoreApplyApiTests.blockers(preview)).isEmpty();
        JsonNode budget = preview.get("families").get(0);
        assertThat(budget.get("paymentLater").asInt()).isEqualTo(1);
        JsonNode result = ok(post(alice, "/api/snapshots/" + snapshot + "/restore",
                FamilyRestoreApplyApiTests.at(preview)));

        JsonNode written = result.get("families").get(0);
        assertThat(written.get("ownPaymentLater").asInt()).isEqualTo(1);
        assertThat(written.get("ownPaymentLaterText").asText())
                .isEqualTo("1 of your payments moved to 'Payments without a specified account': place it");
        assertThat(result.has("ownPaymentLater")).isFalse();
        assertThat(FamilySnapshotRestoreAcceptingApiTests.paidLaterLines(jdbc, alice)).containsExactly("EUR -30.00");
        assertThat(jdbc.sql("SELECT count(*) FROM posting WHERE account_id = ?").param(usd).query(Long.class).single())
                .isZero();
        assertThat(jdbc.sql("SELECT (counts -> 'paidLater' -> ?)::text FROM restore_run WHERE id = ?")
                .param(String.valueOf(mum)).param(written.get("runId").asLong()).query(String.class).single())
                .isEqualTo("[" + id + "]");
        assertThat(json.readTree(jdbc.sql("""
                SELECT details::text FROM activity_event WHERE ledger_id = ? AND kind = 'RESTORE'
                ORDER BY id DESC LIMIT 1""").param(family).query(String.class).single())
                .has("restorerPaymentLater")).isFalse(); // D-1518: the event every member sees doesn't carry it
        assertThat(ok(get(alice, uri + "/pending")).has("paidLater")).isFalse();
        assertThat(ok(get(bob, uri + "/pending")).has("paidLater")).isFalse();
    }
}
