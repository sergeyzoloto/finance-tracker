package com.example.financetracker.ledger.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.example.financetracker.ledger.importer.ImportFixtures;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;

/**
 * D-1413: the import creates a family record with its import reference in the same INSERT, so the record ends with one
 * version (CREATE, cause IMPORT, the importer as actor) that holds the reference, and each created record costs a fixed
 * number of statements. The cost per record is the difference between an import of the owner's file with N extra
 * family rows and one with N + K, divided by K, in two budgets of their own, counted as
 * {@link FamilyRestorePreviewStatementsApiTests} counts.
 */
@Import(FamilyRestorePreviewStatementsApiTests.CountStatements.class)
class FamilyImportStatementsApiTests extends MemberImportApiTest {

    private static final int N = 5;
    private static final int K = 10;
    /** Statements per created family record (D-1413): 84 with D-1412's stamp and its version, 80 before D-1412. */
    static final int PER_RECORD = 78;

    /** The owner's file with {@code n} copies of row 3 (a family expense paid from his euro account), new ids. */
    static byte[] withCopies(int n) throws IOException {
        byte[] file = d3c("owner-transactions.csv");
        List<String> lines = ImportFixtures.lines(file);
        String row = lines.stream().filter(l -> l.startsWith("3;")).findFirst().orElseThrow();
        List<String> out = new ArrayList<>(lines);
        for (int i = 0; i < n; i++) {
            out.add((100 + i) + row.substring(1));
        }
        return (String.join("\r\n", out) + "\r\n").getBytes(StandardCharsets.UTF_8);
    }

    private int counted(byte[] file) throws IOException {
        int[] counted = new int[1];
        FamilyRestorePreviewStatementsApiTests.COUNTING.set(counted);
        JsonNode report;
        try {
            report = ok(upload(owner, "owner", file, ImportFixtures.seatRows(d3c("partner-transactions.csv")), seat, null, "false"));
        } finally {
            FamilyRestorePreviewStatementsApiTests.COUNTING.remove();
        }
        assertThat(report.get("errors")).as("errors").isEmpty();
        assertThat(report.get("outcome").asText()).isEqualTo("COMMITTED");
        return counted[0];
    }

    /** A second budget and place of the same owner's kind, for the second count: new users, as the setup makes them. */
    private void anotherBudget() throws IOException {
        String other = newUser();
        ok(get(other, "/api/accounts"));
        JsonNode created = newFamily(other, """
                {"name": "Home", "baseCurrency": "EUR", "displayName": "Alex", "startDate": "2024-01-01",
                 "categoryIds": []}""");
        family = created.get("id").asLong();
        ownerMember = created.get("memberId").asLong();
        seat = body(post(other, "/api/family-ledgers/" + family + "/members", """
                {"displayName": "Sam"}"""), HttpStatus.CREATED).get("id").asLong();
        ownerOfTheSecond = other;
    }

    private String ownerOfTheSecond;

    @Test
    void eachCreatedRecordCostsAFixedNumberOfStatementsAndHasOneVersion() throws IOException {
        int few = counted(withCopies(N));
        long firstFamily = family;
        long firstOwner = ownerMember;
        anotherBudget();
        int[] counted = new int[1];
        FamilyRestorePreviewStatementsApiTests.COUNTING.set(counted);
        JsonNode report;
        try {
            report = ok(upload(ownerOfTheSecond, "owner", withCopies(N + K),
                    ImportFixtures.seatRows(d3c("partner-transactions.csv")), seat, null, "false"));
        } finally {
            FamilyRestorePreviewStatementsApiTests.COUNTING.remove();
        }
        assertThat(report.get("errors")).as("errors").isEmpty();
        int many = counted[0];
        System.out.println("IMPORT statements: " + few + " with " + N + " extra family rows, " + many + " with "
                + (N + K) + "; per created family record: " + (double) (many - few) / K);

        assertThat((many - few) % K).isZero();
        assertThat((many - few) / K).isEqualTo(PER_RECORD);

        // Every family record the imports created: one version, CREATE by the import, its actor the importer, with
        // the reference; the live row's import columns set, imported_version its version.
        for (long[] budget : new long[][] {{firstFamily, firstOwner}, {family, ownerMember}}) {
            List<Map<String, Object>> versions = jdbc.sql("""
                    SELECT r.id, count(v.id) AS versions, min(v.op) AS op, min(v.cause) AS cause,
                           min(v.actor_kind) AS kind, min(v.actor_member) AS actor,
                           bool_and(v.content->>'externalRef' = r.external_ref) AS holds_ref,
                           bool_and(r.imported_version = r.version) AS untouched,
                           bool_and(r.imported_by_member_id = ?) AS by_importer
                    FROM family_record r JOIN record_version v ON v.ledger_id = r.ledger_id
                         AND v.record_type = 'FAMILY_RECORD' AND v.record_id = r.id
                    WHERE r.ledger_id = ? GROUP BY r.id""").params(budget[1], budget[0]).query().listOfRows();
            assertThat(versions).isNotEmpty();
            for (Map<String, Object> v : versions) {
                assertThat(v.get("versions")).as("versions of %s", v.get("id")).isEqualTo(1L);
                assertThat(v.get("op")).isEqualTo("CREATE");
                assertThat(v.get("cause")).isEqualTo("IMPORT");
                assertThat(v.get("kind")).isEqualTo("IMPORT");
                assertThat(((Number) v.get("actor")).longValue()).isEqualTo(budget[1]);
                assertThat(v.get("holds_ref")).isEqualTo(true);
                assertThat(v.get("untouched")).isEqualTo(true);
                assertThat(v.get("by_importer")).isEqualTo(true);
            }
        }
    }
}
