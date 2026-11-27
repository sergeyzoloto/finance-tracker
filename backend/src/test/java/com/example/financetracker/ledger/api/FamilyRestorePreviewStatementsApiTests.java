package com.example.financetracker.ledger.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import javax.sql.DataSource;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.datasource.DelegatingDataSource;

/**
 * D-1325: the preview of a book snapshot runs a fixed number of statements per family budget, none per record. The
 * application's {@link DataSource} is wrapped, for this class only, in one that counts the statements a thread prepares
 * while it is asked to; the preview of a book whose budget has 10 records and of one whose budget has 1,000 then run as
 * many. Each budget's records are real candidates: his edits after the snapshot (RESTORED, validated with their shares),
 * his deletions (RETURNED), his records created after it (ARCHIVED), the other member's edits (KEPT_OTHER_MEMBER), some
 * paid from his own account, the rest untouched.
 */
class FamilyRestorePreviewStatementsApiTests extends LedgerApiTest {

    static final ThreadLocal<int[]> COUNTING = new ThreadLocal<>();

    /** Wraps the application's data source in the counting one (no other class's context sees it). */
    @TestConfiguration(proxyBeanMethods = false)
    static class CountStatements {

        @Bean
        static BeanPostProcessor countingDataSource() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    return bean instanceof DataSource source && !(bean instanceof Counting) ? new Counting(source)
                            : bean;
                }
            };
        }
    }

    static final class Counting extends DelegatingDataSource {

        private static final Set<String> STATEMENTS = Set.of("prepareStatement", "createStatement", "prepareCall");

        Counting(DataSource target) {
            super(target);
        }

        @Override
        public Connection getConnection() throws SQLException {
            return counted(super.getConnection());
        }

        @Override
        public Connection getConnection(String username, String password) throws SQLException {
            return counted(super.getConnection(username, password));
        }

        private static Connection counted(Connection connection) {
            return (Connection) Proxy.newProxyInstance(Counting.class.getClassLoader(),
                    new Class<?>[] {Connection.class}, (proxy, method, args) -> {
                        int[] count = COUNTING.get();
                        if (count != null && STATEMENTS.contains(method.getName())) {
                            count[0]++;
                        }
                        try {
                            return method.invoke(connection, args);
                        } catch (InvocationTargetException e) {
                            throw e.getCause();
                        }
                    });
        }
    }

    /** With acceptance on, the member accepts what is pending for him before he changes a record. */
    void catchUp(String user, String uri) throws IOException {
        // Acceptance off: nothing is ever pending.
    }

    private record Book(String me, long snapshot, String partner, String uri) {
    }

    /**
     * A family budget of two members and one without an account, with {@code n} records: six in ten his before the
     * snapshot (three edited after it, one deleted, two untouched), one in ten the other member's (edited by him after
     * it), three in ten his after it. Every other one of his is paid from his own account.
     */
    private Book book(int n) throws IOException {
        String me = newUser();
        String partner = newUser();
        ok(get(partner, "/api/accounts"));
        JsonNode created = newFamily(me, """
                {"name": "Book of %d", "baseCurrency": "EUR", "displayName": "Mum", "startDate": "2026-09-01",
                 "categoryIds": [%d]}""".formatted(n, categoryId(me, "GROCERIES")));
        long family = created.get("id").asLong();
        String uri = "/api/family-ledgers/" + family;
        long mum = created.get("memberId").asLong();
        join(family, partner, "Dad", "MEMBER", LocalDate.of(2026, 9, 1));
        long kid = body(post(me, uri + "/members", """
                {"displayName": "Kid"}"""), HttpStatus.CREATED).get("id").asLong();
        long groceries = ok(get(me, uri + "/categories")).get(0).get("id").asLong();
        long cash = accountId(me, "CASH");

        List<JsonNode> mine = new ArrayList<>();
        for (int i = 0; i < n * 6 / 10; i++) {
            mine.add(newRecord(me, uri, groceries, i, i % 2 == 1 ? mum : kid, i % 2 == 1 ? cash : null));
        }
        catchUp(partner, uri);
        List<JsonNode> partners = new ArrayList<>();
        for (int i = 0; i < n / 10; i++) {
            partners.add(newRecord(partner, uri, groceries, i, kid, null));
        }
        catchUp(me, uri);
        long snapshot = body(post(me, "/api/snapshots", "{}"), HttpStatus.CREATED).get("id").asLong();
        for (int i = 0; i < n * 3 / 10; i++) {
            JsonNode record = mine.get(i);
            ok(patch(me, uri + "/records/" + record.get("id").asLong() + "?version=" + record.get("version").asLong(),
                    """
                    {"comment": "after %d"}""".formatted(i)));
        }
        for (int i = n * 3 / 10; i < n * 4 / 10; i++) {
            JsonNode record = mine.get(i);
            assertThat(delete(me, uri + "/records/" + record.get("id").asLong() + "?version="
                    + record.get("version").asLong())).hasStatus(HttpStatus.NO_CONTENT);
        }
        catchUp(partner, uri);
        for (JsonNode record : partners) {
            ok(patch(partner, uri + "/records/" + record.get("id").asLong() + "?version="
                    + record.get("version").asLong(), """
                    {"comment": "Dad's"}"""));
        }
        catchUp(me, uri);
        for (int i = 0; i < n * 3 / 10; i++) {
            newRecord(me, uri, groceries, i, i % 2 == 1 ? mum : kid, i % 2 == 1 ? cash : null);
        }
        return new Book(me, snapshot, partner, uri);
    }

    private JsonNode newRecord(String user, String uri, long category, int i, long payer, Long account)
            throws IOException {
        return body(post(user, uri + "/records", """
                {"date": "%s", "categoryId": %d, "amount": "%d.%02d", %s "payerMemberId": %d}""".formatted(
                LocalDate.of(2026, 9, 1).plusDays(i % 28), category, 10 + i % 7, i % 100,
                account == null ? "" : "\"paymentAccountId\": " + account + ",", payer)), HttpStatus.CREATED);
    }

    /** The preview, and how many statements it ran. */
    private int statements(Book book, int n) throws IOException {
        int[] counted = new int[1];
        COUNTING.set(counted);
        JsonNode preview;
        try {
            preview = ok(post(book.me(), "/api/snapshots/" + book.snapshot() + "/restore-preview", "{}"));
        } finally {
            COUNTING.remove();
            System.out.println("RESTORE-PREVIEW statements for a book of " + n + " family records ("
                    + getClass().getSimpleName() + "): " + counted[0]);
        }
        JsonNode budget = preview.get("families").get(0);
        assertThat(budget.get("counts").get("RESTORED").asInt()).isEqualTo(n * 3 / 10);
        assertThat(budget.get("counts").get("RETURNED").asInt()).isEqualTo(n / 10);
        assertThat(budget.get("counts").get("ARCHIVED").asInt()).isEqualTo(n * 3 / 10);
        assertThat(budget.get("counts").get("KEPT_OTHER_MEMBER").asInt()).isEqualTo(n / 10);
        assertThat(budget.get("paymentLater").asInt()).isPositive();
        assertThat(budget.get("blockers")).isEmpty();
        // With acceptance on his records after the last catch-up are pending for the partner: they accept them, so
        // that nothing stays pending in the shared database (AcceptanceReconcileApiTests refuses while any is).
        catchUp(book.partner(), book.uri());
        return counted[0];
    }

    @Test
    void thePreviewRunsAsManyStatementsForAThousandFamilyRecordsAsForTen() throws IOException {
        Book small = book(10);
        Book large = book(1000);

        int few = statements(small, 10);
        int many = statements(large, 1000);

        assertThat(few).isPositive();
        assertThat(many).isEqualTo(few);
    }
}
