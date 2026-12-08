package com.example.financetracker.ledger.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;

/**
 * HIST-4 part d-2 (4b; D-1238, D-1390): the list of archived records runs as many statements for 1,000 archived records
 * (personal and family, in two budgets) as for 10, counted as {@link FamilyRestorePreviewStatementsApiTests} counts. The
 * archived records are ARCHIVE versions written with plain SQL for rows that don't exist, in ledgers of a fresh user
 * only, so no other class reads them.
 */
@Import(FamilyRestorePreviewStatementsApiTests.CountStatements.class)
class ArchivedListStatementsApiTests extends LedgerApiTest {

    private String userWith(int n) throws IOException {
        String user = newUser();
        ok(get(user, "/api/accounts"));
        long first = newFamily(user, """
                {"name": "First", "baseCurrency": "EUR", "displayName": "Me"}""").get("id").asLong();
        long second = newFamily(user, """
                {"name": "Second", "baseCurrency": "EUR", "displayName": "Me"}""").get("id").asLong();
        long personal = jdbc.sql("SELECT ledger_id FROM ledger_member WHERE user_sub = ? AND ledger_type = 'PERSONAL'")
                .param(user).query(Long.class).single();
        archived(personal, "COUNTERPARTY", n / 2);
        archived(first, "FAMILY_RECORD", n / 4);
        archived(second, "FAMILY_RECORD", n - n / 2 - n / 4);
        return user;
    }

    /**
     * {@code n} records with no row, in the ledger: each a CREATE version (seq 1, the one to restore to, D-1531) and
     * then a removing one (seq 2), DELETE for odd records and ARCHIVE for even ones.
     */
    private void archived(long ledger, String type, int n) {
        rawSql("""
                INSERT INTO record_version (ledger_id, record_type, record_id, seq, revision, op, content, content_hash,
                                            content_ver, actor_kind, actor_member, cause)
                SELECT ?, ?, 9000000000 + g, s, (SELECT revision FROM ledger WHERE id = ?),
                       CASE WHEN s = 1 THEN 'CREATE' WHEN g % 2 = 1 THEN 'DELETE' ELSE 'ARCHIVE' END,
                       CAST('{"name": "gone", "type": "EXPENSE", "date": "2026-09-10", "amount": "1.00",
                              "currency": "EUR", "deleted": true, "externalRef": "xls:1"}' AS jsonb),
                       sha256(convert_to('gone', 'UTF8')), 1, 'SYSTEM', NULL, 'RESTORE'
                FROM generate_series(1, ?) g CROSS JOIN generate_series(1, 2) s""", ledger, type, ledger, n);
    }

    private int statements(String user, int n) throws IOException {
        int[] counted = new int[1];
        JsonNode page;
        FamilyRestorePreviewStatementsApiTests.COUNTING.set(counted);
        try {
            page = ok(get(user, "/api/history/archived?size=20"));
        } finally {
            FamilyRestorePreviewStatementsApiTests.COUNTING.remove();
        }
        assertThat(page.get("total").asLong()).isEqualTo(n);
        System.out.println("ARCHIVED-LIST statements for " + n + " archived records: " + counted[0]);
        return counted[0];
    }

    @Test
    void theListRunsAsManyStatementsForAThousandArchivedRecordsAsForTen() throws IOException {
        String small = userWith(10);
        String large = userWith(1000);

        int few = statements(small, 10);
        int many = statements(large, 1000);

        assertThat(few).isPositive();
        assertThat(many).isEqualTo(few);
    }
}
