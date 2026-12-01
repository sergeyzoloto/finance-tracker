package com.example.financetracker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * V26 on a database of V25 (HIST-4 round e-2, D-1417): the version that holds only the reference an import stamped on
 * the record it had just created, written as nobody's (op BASELINE, cause RECONCILE), becomes the importer's (cause
 * IMPORT, his member and batch); every look-alike stays as it is; a second run changes nothing, and versions stay
 * immutable after it.
 */
class ImportStampVersionsV26MigrationTests {

    private static final PostgreSQLContainer<?> POSTGRES = IntegrationTest.POSTGRES;
    private static final String DATABASE = "import_stamp_versions_v26_migration_tests";
    private static final String URL = "jdbc:postgresql://%s:%d/%s".formatted(POSTGRES.getHost(),
            POSTGRES.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT), DATABASE);

    private static final String CONTENT = """
            {"type": "EXPENSE", "date": "2024-02-05", "category": 7, "payer": %d, "amount": "30.01", "currency": "EUR",
             "splitMethod": "EQUAL", "deleted": false, "shares": [{"member": %d, "amount": "15.01", "basisPoints": 5000}]}""";

    @Test
    void onlyTheImportersStampDriftIsAttributedToHim() throws SQLException {
        try (Connection admin = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword())) {
            IntegrationTest.recreateDatabase(admin, DATABASE);
        }
        migrate("25");
        try (Connection db = DriverManager.getConnection(URL + "?currentSchema=app", POSTGRES.getUsername(),
                POSTGRES.getPassword())) {
            Statement sql = db.createStatement();
            long family = number(sql, """
                    INSERT INTO ledger (type, name, base_currency, split_rule, start_date)
                    VALUES ('SHARED', 'Home', 'EUR', 'EQUAL', DATE '2024-01-01') RETURNING id""");
            long member = number(sql, """
                    INSERT INTO ledger_member (ledger_id, ledger_type, display_name, role, status, join_date)
                    VALUES (%d, 'SHARED', 'Alex', 'MEMBER', 'ACTIVE', DATE '2024-01-01') RETURNING id"""
                    .formatted(family));
            String c = CONTENT.formatted(member, member);
            String withRef = "jsonb_set('" + c + "'::jsonb, '{externalRef}', '\"xls:1:3\"')";
            String other = "jsonb_set(" + withRef + ", '{date}', '\"2024-02-06\"')";
            // record, seq, op, cause, actor, content
            List<String[]> versions = new ArrayList<>();
            // 1: the case: CREATE by the import without the reference, then the drift adding it.
            versions.add(new String[] {"1", "1", "CREATE", "IMPORT", "m", "'" + c + "'::jsonb"});
            versions.add(new String[] {"1", "2", "BASELINE", "RECONCILE", null, withRef});
            // 2: a record made by hand (cause EDIT), the same drift.
            versions.add(new String[] {"2", "1", "CREATE", "EDIT", "m", "'" + c + "'::jsonb"});
            versions.add(new String[] {"2", "2", "BASELINE", "RECONCILE", null, withRef});
            // 3: the import's record, a drift with another difference too.
            versions.add(new String[] {"3", "1", "CREATE", "IMPORT", "m", "'" + c + "'::jsonb"});
            versions.add(new String[] {"3", "2", "BASELINE", "RECONCILE", null, other});
            // 4: a V19 baseline as the first version.
            versions.add(new String[] {"4", "1", "BASELINE", "BASELINE", null, "'" + c + "'::jsonb"});
            versions.add(new String[] {"4", "2", "BASELINE", "RECONCILE", null, withRef});
            // 5: the reference changed, not added.
            versions.add(new String[] {"5", "1", "CREATE", "IMPORT", "m",
                    "jsonb_set('" + c + "'::jsonb, '{externalRef}', '\"xls:1:9\"')"});
            versions.add(new String[] {"5", "2", "BASELINE", "RECONCILE", null, withRef});
            // 6: the drift after a later version (third, not second).
            versions.add(new String[] {"6", "1", "CREATE", "IMPORT", "m", "'" + c + "'::jsonb"});
            versions.add(new String[] {"6", "2", "UPDATE", "IMPORT", "m", "'" + c + "'::jsonb"});
            versions.add(new String[] {"6", "3", "BASELINE", "RECONCILE", null, withRef});
            // 7: the case, its drift written by the baseline job of a later deploy (a revision of its own).
            versions.add(new String[] {"7", "1", "CREATE", "IMPORT", "m", "'" + c + "'::jsonb"});
            versions.add(new String[] {"7", "2", "BASELINE", "RECONCILE", null, withRef});
            for (String[] v : versions) {
                boolean imported = "IMPORT".equals(v[3]);
                sql.execute("""
                        INSERT INTO record_version (ledger_id, record_type, record_id, seq, revision, op, content,
                            content_hash, content_ver, actor_kind, actor_member, cause, cause_batch)
                        VALUES (%d, 'FAMILY_RECORD', %s, %s, %s, '%s', %s, decode(repeat('ab', 32), 'hex'), 1, '%s', %s,
                            '%s', %s)""".formatted(family, v[0], v[1], v[0].equals("7") && v[1].equals("2") ? "9" : "1",
                        v[2], v[5], imported ? "IMPORT" : v[4] == null ? "SYSTEM" : "USER",
                        v[4] == null ? "NULL" : String.valueOf(member), v[3], imported ? "42" : "NULL"));
            }
            String before = text(sql, family);

            migrate("26");

            String after = text(sql, family);
            assertThat(after).isEqualTo(before
                    .replace("1:2:BASELINE:RECONCILE:SYSTEM:-:-:1", "1:2:BASELINE:IMPORT:IMPORT:" + member + ":42:1")
                    .replace("7:2:BASELINE:RECONCILE:SYSTEM:-:-:9", "7:2:BASELINE:IMPORT:IMPORT:" + member + ":42:9"));
            assertThat(after).isNotEqualTo(before);

            // A second run changes nothing; versions are immutable again.
            migrate(null);
            assertThat(text(sql, family)).isEqualTo(after);
            assertThatThrownBy(() -> sql.execute("UPDATE record_version SET cause = 'EDIT' WHERE ledger_id = "
                    + family)).hasMessageContaining("immutable");
        }
    }

    /** Every version as record:seq:op:cause:kind:actor:batch:revision, with its content's hash, in order. */
    private static String text(Statement sql, long family) throws SQLException {
        StringBuilder out = new StringBuilder();
        try (var rows = sql.executeQuery("""
                SELECT record_id || ':' || seq || ':' || op || ':' || cause || ':' || actor_kind || ':'
                       || coalesce(actor_member::text, '-') || ':' || coalesce(cause_batch::text, '-') || ':' || revision
                       || ' ' || md5(content::text)
                FROM record_version WHERE ledger_id = %d ORDER BY record_id, seq""".formatted(family))) {
            while (rows.next()) {
                out.append(rows.getString(1)).append('\n');
            }
        }
        return out.toString();
    }

    private static void migrate(String target) {
        var configuration = Flyway.configure().dataSource(URL, POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas("app");
        (target == null ? configuration : configuration.target(target)).load().migrate();
    }

    private static long number(Statement sql, String query) throws SQLException {
        try (var rows = sql.executeQuery(query)) {
            rows.next();
            return rows.getLong(1);
        }
    }
}
