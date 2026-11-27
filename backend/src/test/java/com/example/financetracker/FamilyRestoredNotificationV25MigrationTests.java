package com.example.financetracker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * V25 on a database of V24 (HIST-4 part c, D-1364, D-1368): the notification kind CHECK allows FAMILY_RESTORED, the
 * older kinds stay allowed, an unknown kind is still refused, and the existing rows are kept.
 */
class FamilyRestoredNotificationV25MigrationTests {

    private static final PostgreSQLContainer<?> POSTGRES = IntegrationTest.POSTGRES;
    private static final String DATABASE = "family_restored_v25_migration_tests";
    private static final String URL = "jdbc:postgresql://%s:%d/%s".formatted(POSTGRES.getHost(),
            POSTGRES.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT), DATABASE);

    @Test
    void familyRestoredIsAllowedAndTheOtherKindsAndRowsStay() throws SQLException {
        try (Connection admin = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword())) {
            IntegrationTest.recreateDatabase(admin, DATABASE);
        }
        migrate("24");
        try (Connection db = DriverManager.getConnection(URL + "?currentSchema=app", POSTGRES.getUsername(),
                POSTGRES.getPassword())) {
            Statement sql = db.createStatement();
            long family = number(sql, """
                    INSERT INTO ledger (type, name, base_currency, split_rule, start_date)
                    VALUES ('SHARED', 'Home', 'EUR', 'EQUAL', DATE '2026-09-01') RETURNING id""");
            long member = number(sql, """
                    INSERT INTO ledger_member (ledger_id, ledger_type, display_name, role, status, join_date)
                    VALUES (%d, 'SHARED', 'Kid', 'MEMBER', 'ACTIVE', DATE '2026-09-01') RETURNING id"""
                    .formatted(family));
            String insert = "INSERT INTO notification (ledger_id, recipient_member_id, kind) VALUES (" + family + ", "
                    + member + ", '%s')";
            assertThatThrownBy(() -> sql.execute(insert.formatted("FAMILY_RESTORED")))
                    .hasMessageContaining("notification_kind_check");
            sql.execute(insert.formatted("FAMILY_CHANGES"));

            migrate("25");

            assertThat(number(sql, "SELECT count(*) FROM notification WHERE ledger_id = " + family)).isEqualTo(1);
            for (String kind : new String[] {"FAMILY_CHANGES", "FAMILY_IMPORTED", "MEMBER_JOINED", "MEMBER_LEFT",
                    "SEAT_CLAIMED", "FAMILY_RESTORED"}) {
                sql.execute(insert.formatted(kind));
            }
            assertThatThrownBy(() -> sql.execute(insert.formatted("SOMETHING_ELSE")))
                    .hasMessageContaining("notification_kind_check");
            assertThat(number(sql, "SELECT count(*) FROM notification WHERE ledger_id = " + family)).isEqualTo(7);
        }
    }

    private static void migrate(String target) {
        Flyway.configure().dataSource(URL, POSTGRES.getUsername(), POSTGRES.getPassword()).schemas("app")
                .target(target).load().migrate();
    }

    private static long number(Statement sql, String query) throws SQLException {
        try (var rows = sql.executeQuery(query)) {
            rows.next();
            return rows.getLong(1);
        }
    }
}
