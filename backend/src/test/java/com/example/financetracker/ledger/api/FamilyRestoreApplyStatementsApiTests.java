package com.example.financetracker.ledger.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;

/**
 * D-1325, D-1363: the write of a book restore costs statements per record it writes, never per record of the budget.
 * The same fixed set of written records (RESTORED with his payment on his account, RESTORED with a new amount, RETURNED
 * with his payment to "paid later", ARCHIVED; the other member's edits KEPT_OTHER_MEMBER) in a budget of 10 records and
 * in one of 1,000 runs the same number of statements, counted as {@link FamilyRestorePreviewStatementsApiTests} counts
 * the preview's. {@link FamilyRestoreApplyStatementsAcceptingApiTests} runs it with acceptance on.
 */
@Import(FamilyRestorePreviewStatementsApiTests.CountStatements.class)
class FamilyRestoreApplyStatementsApiTests extends LedgerApiTest {

    /** With acceptance on, the member accepts what is pending for him before he changes a record. */
    void catchUp(String user, String uri) throws IOException {
        // Acceptance off: nothing is ever pending.
    }

    private record Book(String me, long snapshot, String at, String partner, String uri) {
    }

    /** A budget of {@code n} records, the written ones always the same six. */
    private Book book(int n) throws IOException {
        String me = newUser();
        String partner = newUser();
        ok(get(partner, "/api/accounts"));
        JsonNode created = newFamily(me, """
                {"name": "Write of %d", "baseCurrency": "EUR", "displayName": "Mum", "startDate": "2026-09-01",
                 "categoryIds": [%d]}""".formatted(n, categoryId(me, "GROCERIES")));
        long family = created.get("id").asLong();
        String uri = "/api/family-ledgers/" + family;
        long mum = created.get("memberId").asLong();
        join(family, partner, "Dad", "MEMBER", LocalDate.of(2026, 9, 1));
        long kid = body(post(me, uri + "/members", """
                {"displayName": "Kid"}"""), HttpStatus.CREATED).get("id").asLong();
        long groceries = ok(get(me, uri + "/categories")).get(0).get("id").asLong();
        long cash = accountId(me, "CASH");

        // The written ones: paid from his account, paid by Kid (twice), paid from his account (deleted later).
        List<JsonNode> written = new ArrayList<>();
        written.add(newRecord(me, uri, groceries, 0, mum, cash));
        written.add(newRecord(me, uri, groceries, 1, kid, null));
        written.add(newRecord(me, uri, groceries, 2, kid, null));
        written.add(newRecord(me, uri, groceries, 3, mum, cash));
        catchUp(partner, uri);
        List<JsonNode> partners = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            partners.add(newRecord(partner, uri, groceries, i, kid, null));
        }
        catchUp(me, uri);
        // The untouched rest, so that the budget holds n records after the restore's two archived ones.
        for (int i = 0; i < n - 8; i++) {
            newRecord(me, uri, groceries, i, i % 2 == 1 ? mum : kid, i % 2 == 1 ? cash : null);
        }
        long snapshot = body(post(me, "/api/snapshots", "{}"), HttpStatus.CREATED).get("id").asLong();
        patch(me, uri, written.get(0), "{\"comment\": \"after\"}");
        patch(me, uri, written.get(1), "{\"comment\": \"after\"}");
        patch(me, uri, written.get(2), "{\"amount\": \"99\"}");
        assertThat(delete(me, uri + "/records/" + written.get(3).get("id").asLong() + "?version="
                + written.get(3).get("version").asLong())).hasStatus(HttpStatus.NO_CONTENT);
        catchUp(partner, uri);
        for (JsonNode record : partners) {
            patch(partner, uri, record, "{\"comment\": \"Dad's\"}");
        }
        catchUp(me, uri);
        newRecord(me, uri, groceries, 4, kid, null);
        newRecord(me, uri, groceries, 5, mum, cash);
        JsonNode preview = ok(post(me, "/api/snapshots/" + snapshot + "/restore-preview", "{}"));
        JsonNode budget = preview.get("families").get(0);
        assertThat(budget.get("counts").get("RESTORED").asInt()).isEqualTo(3);
        assertThat(budget.get("counts").get("RETURNED").asInt()).isEqualTo(1);
        assertThat(budget.get("counts").get("ARCHIVED").asInt()).isEqualTo(2);
        assertThat(budget.get("counts").get("KEPT_OTHER_MEMBER").asInt()).isEqualTo(2);
        assertThat(budget.get("paymentLater").asInt()).isEqualTo(1);
        assertThat(budget.get("blockers")).isEmpty();
        return new Book(me, snapshot, FamilyRestoreApplyApiTests.at(preview), partner, uri);
    }

    private void patch(String user, String uri, JsonNode record, String change) throws IOException {
        long id = record.get("id").asLong();
        long version = ok(get(user, uri + "/records/" + id)).get("version").asLong();
        ok(patch(user, uri + "/records/" + id + "?version=" + version, change));
    }

    private JsonNode newRecord(String user, String uri, long category, int i, long payer, Long account)
            throws IOException {
        return body(post(user, uri + "/records", """
                {"date": "%s", "categoryId": %d, "amount": "%d.%02d", %s "payerMemberId": %d}""".formatted(
                LocalDate.of(2026, 9, 1).plusDays(i % 28), category, 10 + i % 7, i % 100,
                account == null ? "" : "\"paymentAccountId\": " + account + ",", payer)), HttpStatus.CREATED);
    }

    /** The restore, and how many statements it ran. */
    private int statements(Book book, int n) throws IOException {
        int[] counted = new int[1];
        FamilyRestorePreviewStatementsApiTests.COUNTING.set(counted);
        JsonNode result;
        try {
            result = ok(post(book.me(), "/api/snapshots/" + book.snapshot() + "/restore", book.at()));
        } finally {
            FamilyRestorePreviewStatementsApiTests.COUNTING.remove();
            System.out.println("RESTORE-APPLY statements for a book of " + n + " family records ("
                    + getClass().getSimpleName() + "): " + counted[0]);
        }
        assertThat(result.get("families").get(0).get("counts").get("RESTORED").asInt()).isEqualTo(3);
        // With acceptance on the restore posted only him: the partner accepts, so that no change stays pending in the
        // shared database (AcceptanceReconcileApiTests refuses while any member has one).
        catchUp(book.partner(), book.uri());
        return counted[0];
    }

    @Test
    void theWriteRunsAsManyStatementsForAThousandFamilyRecordsAsForTen() throws IOException {
        Book small = book(10);
        Book large = book(1000);

        int few = statements(small, 10);
        int many = statements(large, 1000);

        assertThat(few).isPositive();
        assertThat(many).isEqualTo(few);
    }
}
