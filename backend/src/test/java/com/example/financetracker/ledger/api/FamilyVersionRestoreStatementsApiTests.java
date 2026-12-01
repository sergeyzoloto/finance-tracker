package com.example.financetracker.ledger.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.LocalDate;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;

/**
 * HIST-4 part d-2 (D-1325, D-1363 for one record): the preview and the write of a family record's version restore run
 * as many statements in a budget of 1,000 records as in one of 10, counted as
 * {@link FamilyRestorePreviewStatementsApiTests} counts. The restored record is paid from his account and its amount
 * moves back. {@link FamilyVersionRestoreStatementsAcceptingApiTests} runs it with acceptance on.
 */
@Import(FamilyRestorePreviewStatementsApiTests.CountStatements.class)
class FamilyVersionRestoreStatementsApiTests extends LedgerApiTest {

    /** With acceptance on, the member accepts what is pending for him before he changes a record. */
    void catchUp(String user, String uri) throws IOException {
        // Acceptance off: nothing is ever pending.
    }

    private record Budget(String me, String partner, String uri, long record) {
    }

    private Budget budget(int n) throws IOException {
        String me = newUser();
        String partner = newUser();
        ok(get(partner, "/api/accounts"));
        JsonNode created = newFamily(me, """
                {"name": "Version of %d", "baseCurrency": "EUR", "displayName": "Mum", "startDate": "2026-09-01",
                 "categoryIds": [%d]}""".formatted(n, categoryId(me, "GROCERIES")));
        long family = created.get("id").asLong();
        String uri = "/api/family-ledgers/" + family;
        long mum = created.get("memberId").asLong();
        join(family, partner, "Dad", "MEMBER", LocalDate.of(2026, 9, 1));
        long kid = body(post(me, uri + "/members", """
                {"displayName": "Kid"}"""), HttpStatus.CREATED).get("id").asLong();
        long groceries = ok(get(me, uri + "/categories")).get(0).get("id").asLong();
        long cash = accountId(me, "CASH");
        for (int i = 0; i < n - 1; i++) {
            body(post(me, uri + "/records", """
                    {"date": "%s", "categoryId": %d, "amount": "%d.%02d", %s "payerMemberId": %d}""".formatted(
                    LocalDate.of(2026, 9, 1).plusDays(i % 28), groceries, 10 + i % 7, i % 100,
                    i % 2 == 1 ? "\"paymentAccountId\": " + cash + "," : "", i % 2 == 1 ? mum : kid)),
                    HttpStatus.CREATED);
        }
        JsonNode record = body(post(me, uri + "/records", """
                {"date": "2026-09-10", "categoryId": %d, "amount": "30", "paymentAccountId": %d, "payerMemberId": %d}"""
                .formatted(groceries, cash, mum)), HttpStatus.CREATED);
        long id = record.get("id").asLong();
        ok(patch(me, uri + "/records/" + id + "?version=" + record.get("version").asLong(), """
                {"amount": "35", "comment": "after"}"""));
        return new Budget(me, partner, uri, id);
    }

    /** The preview's and the write's statements. */
    private int[] statements(Budget budget, int n) throws IOException {
        String path = "/api/history/FAMILY_RECORD/" + budget.record() + "/versions/1";
        int[] preview = new int[1];
        JsonNode planned;
        FamilyRestorePreviewStatementsApiTests.COUNTING.set(preview);
        try {
            planned = ok(post(budget.me(), path + "/restore-preview", "{}"));
        } finally {
            FamilyRestorePreviewStatementsApiTests.COUNTING.remove();
        }
        assertThat(planned.get("families").get(0).get("counts").get("RESTORED").asInt()).isOne();
        assertThat(planned.get("restorable").asBoolean()).isTrue();
        int[] write = new int[1];
        JsonNode result;
        FamilyRestorePreviewStatementsApiTests.COUNTING.set(write);
        try {
            result = ok(post(budget.me(), path + "/restore", FamilyRestoreApplyApiTests.at(planned)));
        } finally {
            FamilyRestorePreviewStatementsApiTests.COUNTING.remove();
        }
        assertThat(result.get("families").get(0).get("counts").get("RESTORED").asInt()).isOne();
        System.out.println("VERSION-RESTORE statements for a budget of " + n + " family records ("
                + getClass().getSimpleName() + "): preview " + preview[0] + ", write " + write[0]);
        // With acceptance on the partner accepts, so that nothing stays pending in the shared database.
        catchUp(budget.partner(), budget.uri());
        return new int[] {preview[0], write[0]};
    }

    @Test
    void thePreviewAndTheWriteRunAsManyStatementsForAThousandFamilyRecordsAsForTen() throws IOException {
        Budget small = budget(10);
        Budget large = budget(1000);

        int[] few = statements(small, 10);
        int[] many = statements(large, 1000);

        assertThat(few[0]).isPositive();
        assertThat(few[1]).isPositive();
        assertThat(many).containsExactly(few);
    }
}
