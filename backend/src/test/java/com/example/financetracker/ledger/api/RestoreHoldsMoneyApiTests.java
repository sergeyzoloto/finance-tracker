package com.example.financetracker.ledger.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import com.example.financetracker.ledger.history.Canonical;
import com.example.financetracker.ledger.history.RecordType;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/**
 * D-1384, D-1391 (HIST-4 part d-2): a restore, version or snapshot, personal or family, is refused when it would leave
 * an account archived while it holds money (D-366), with an INVALID_TARGET blocker naming the account, in the preview
 * and in the write (422, nothing written). The balance after the plan counts the entries the plan changes and what the
 * family part does to his payments; an account that is archived with money already (legacy) doesn't block.
 */
class RestoreHoldsMoneyApiTests extends FamilyApiTest {

    private long personal() {
        return jdbc.sql("SELECT ledger_id FROM ledger_member WHERE user_sub = ? AND ledger_type = 'PERSONAL'")
                .param(alice).query(Long.class).single();
    }

    private long revision(long ledger) {
        return jdbc.sql("SELECT revision FROM ledger WHERE id = ?").param(ledger).query(Long.class).single();
    }

    private long versions() {
        return jdbc.sql("SELECT count(*) FROM record_version WHERE ledger_id IN (?, ?)").param(personal()).param(family)
                .query(Long.class).single();
    }

    private long account(String code) throws IOException {
        return account(code, "EUR");
    }

    private long account(String code, String currency) throws IOException {
        return body(post(alice, "/api/accounts", """
                {"code": "%s", "name": "Spare", "type": "ASSET", "defaultCurrency": "%s"}""".formatted(code, currency)),
                HttpStatus.CREATED).get("id").asLong();
    }

    private void income(long account, String amount, String currency) throws IOException {
        newEntry(alice, """
                {"kind": "INCOME", "entryDate": "2026-09-09", "memo": "in", "accountId": %d,
                 "currency": "%s", "amount": "%s", "categoryId": %d}""".formatted(account, currency, amount,
                categoryId(alice, "SALARY")));
    }

    /** The account's balance per currency, as "amount currency" with the stored digits normalized. */
    private List<String> balance(long account) {
        return jdbc.sql("SELECT sum(amount) AS a, currency FROM posting WHERE account_id = ? GROUP BY currency "
                + "HAVING sum(amount) <> 0 ORDER BY currency").param(account)
                .query((r, n) -> com.example.financetracker.ledger.domain.Money.normalize(r.getBigDecimal("a"))
                        .toPlainString() + " " + r.getString("currency")).list();
    }

    private long patchRecord(long id, String change) throws IOException {
        long version = ok(get(alice, uri + "/records/" + id)).get("version").asLong();
        ok(patch(alice, uri + "/records/" + id + "?version=" + version, change));
        return id;
    }

    /**
     * Preview equals write for the money check: with the account archived the version restore is blocked, naming
     * {@code held}, in the preview and the write; with it unarchived the same restore goes through and leaves the
     * account holding exactly {@code held} (or nothing, for null).
     */
    private void blockedThenWritten(long id, int seq, long spare, String held) throws IOException {
        String path = "/api/history/FAMILY_RECORD/" + id + "/versions/" + seq;
        archive(spare, true);
        JsonNode preview = ok(post(alice, path + "/restore-preview", "{}"));
        if (held == null) {
            assertThat(FamilyRestoreApplyApiTests.blockers(preview)).isEmpty();
        } else {
            assertThat(FamilyRestoreApplyApiTests.blockers(preview)).containsExactly(held(spare, held));
            long before = versions();
            assertThat(post(alice, path + "/restore", FamilyRestoreApplyApiTests.at(preview)))
                    .hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
            assertThat(versions()).isEqualTo(before);
        }
        archive(spare, false);
        JsonNode open = ok(post(alice, path + "/restore-preview", "{}"));
        assertThat(FamilyRestoreApplyApiTests.blockers(open)).isEmpty();
        ok(post(alice, path + "/restore", FamilyRestoreApplyApiTests.at(open)));
        assertThat(balance(spare)).isEqualTo(held == null ? List.of() : List.of(held));
    }

    private void archive(long account, boolean archived) throws IOException {
        ok(patch(alice, "/api/accounts/" + account, "{\"archived\": " + archived + "}"));
    }

    private void spend(long account, String amount) throws IOException {
        newEntry(alice, """
                {"kind": "EXPENSE", "entryDate": "2026-09-10", "memo": "spent", "accountId": %d,
                 "currency": "EUR", "amount": "%s", "categoryId": %d}""".formatted(account, amount,
                categoryId(alice, "GROCERIES")));
    }

    private static String held(long account, String amounts) {
        return "INVALID_TARGET: account " + account + " (Spare) would be archived while it holds " + amounts
                + "; an account is archived only once it holds nothing";
    }

    private long snapshot() throws IOException {
        return body(post(alice, "/api/snapshots", "{}"), HttpStatus.CREATED).get("id").asLong();
    }

    private JsonNode snapshotPreview(long snapshot) throws IOException {
        return ok(post(alice, "/api/snapshots/" + snapshot + "/restore-preview", "{}"));
    }

    /** The account archived with plain SQL while it holds money, with a version that says so (a legacy state). */
    private void archivedWithMoney(long account) {
        rawSql("UPDATE account SET archived_at = now() WHERE id = ?", account);
        String text = Canonical.text(recordContents.load(RecordType.ACCOUNT, personal(), account).orElseThrow());
        rawSql("""
                INSERT INTO record_version (ledger_id, record_type, record_id, seq, revision, op, content, content_hash,
                                            content_ver, actor_kind, actor_member, cause)
                VALUES (?, 'ACCOUNT', ?, (SELECT max(seq) + 1 FROM record_version WHERE ledger_id = ?
                                          AND record_type = 'ACCOUNT' AND record_id = ?),
                        (SELECT revision FROM ledger WHERE id = ?), 'UPDATE', CAST(? AS jsonb),
                        sha256(convert_to(?, 'UTF8')), 1, 'SYSTEM', NULL, 'BASELINE')""",
                personal(), account, personal(), account, personal(), text, text);
    }

    @Test
    void aPersonalVersionRestoreThatArchivesAnAccountWithMoneyIsBlocked() throws IOException {
        long spare = account("SPARE_V");
        archive(spare, true);
        archive(spare, false);
        spend(spare, "5.00");
        String path = "/api/history/ACCOUNT/" + spare + "/versions/2";
        JsonNode preview = ok(post(alice, path + "/restore-preview", "{}"));
        assertThat(FamilyRestoreApplyApiTests.blockers(preview)).containsExactly(held(spare, "-5.00 EUR"));
        assertThat(preview.get("blockers").get(0).get("recordType").asText()).isEqualTo("ACCOUNT");
        assertThat(preview.get("blockers").get(0).get("recordId").asLong()).isEqualTo(spare);
        long before = versions();

        assertThat(post(alice, path + "/restore", "{\"atRevision\": " + preview.get("atRevision").asLong() + "}"))
                .hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);

        assertThat(versions()).isEqualTo(before);
    }

    @Test
    void aSnapshotRestoreThatArchivesAnAccountWithMoneyIsBlockedButALegacyOneIsLeft() throws IOException {
        long spare = account("SPARE_S");
        spend(spare, "5.00");
        archivedWithMoney(spare);
        long snapshot = snapshot();
        archive(spare, false);
        JsonNode preview = snapshotPreview(snapshot);
        assertThat(FamilyRestoreApplyApiTests.blockers(preview)).containsExactly(held(spare, "-5.00 EUR"));
        long before = versions();
        assertThat(post(alice, "/api/snapshots/" + snapshot + "/restore", FamilyRestoreApplyApiTests.at(preview)))
                .hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(versions()).isEqualTo(before);

        // Archived with money already before the restore: the restore leaves it and isn't blocked.
        archivedWithMoney(spare);
        long legacy = snapshot();
        newCounterparty(alice, "After the legacy snapshot");
        JsonNode untouched = snapshotPreview(legacy);
        assertThat(FamilyRestoreApplyApiTests.blockers(untouched)).isEmpty();
        ok(post(alice, "/api/snapshots/" + legacy + "/restore", FamilyRestoreApplyApiTests.at(untouched)));
    }

    /** His payment moves back from 30 to 20 on an account archived at 0: it would hold 10. */
    @Test
    void aFamilyVersionRestoreThatPutsMoneyOnAnArchivedAccountIsBlocked() throws IOException {
        long spare = account("SPARE_F");
        newEntry(alice, """
                {"kind": "INCOME", "entryDate": "2026-09-09", "memo": "in", "accountId": %d,
                 "currency": "EUR", "amount": "30.00", "categoryId": %d}""".formatted(spare,
                categoryId(alice, "SALARY")));
        JsonNode record = created(post(alice, uri + "/records", expense("2026-09-10", groceries, "20", mum,
                "\"paymentAccountId\": " + spare + ",")));
        long id = record.get("id").asLong();
        ok(patch(alice, uri + "/records/" + id + "?version=" + record.get("version").asLong(), """
                {"amount": "30"}"""));
        archive(spare, true);
        String path = "/api/history/FAMILY_RECORD/" + id + "/versions/1";
        JsonNode preview = ok(post(alice, path + "/restore-preview", "{}"));
        assertThat(FamilyRestoreApplyApiTests.blockers(preview)).containsExactly(held(spare, "10.00 EUR"));
        long before = versions();
        List<String> books = postedEntries(alice);

        assertThat(post(alice, path + "/restore", FamilyRestoreApplyApiTests.at(preview)))
                .hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);

        assertThat(versions()).isEqualTo(before);
        assertThat(postedEntries(alice)).isEqualTo(books);
    }

    /**
     * A book restore archives an account again: blocked while a payment another member's change keeps there holds
     * money; through when the family part removes his own payment from it (the family part counts).
     */
    @Test
    void aBookRestoreCountsTheFamilyPartOnHisAccounts() throws IOException {
        long spare = account("SPARE_B");
        archive(spare, true);
        long snapshot = snapshot();
        archive(spare, false);
        long his = created(post(alice, uri + "/records", expense("2026-09-10", groceries, "20", mum,
                "\"paymentAccountId\": " + spare + ","))).get("id").asLong();

        // His record created after the snapshot is ARCHIVED with its payment: the account ends at 0.
        JsonNode through = snapshotPreview(snapshot);
        assertThat(FamilyRestoreApplyApiTests.blockers(through)).isEmpty();
        assertThat(through.get("families").get(0).get("counts").get("ARCHIVED").asInt()).isOne();

        // Changed by Dad too: KEPT_OTHER_MEMBER, its payment stays, so the archived account would hold -20.
        String text = Canonical.text(recordContents.load(RecordType.FAMILY_RECORD, family, his).orElseThrow());
        rawSql("""
                INSERT INTO record_version (ledger_id, record_type, record_id, seq, revision, op, content, content_hash,
                                            content_ver, actor_kind, actor_member, cause)
                VALUES (?, 'FAMILY_RECORD', ?, (SELECT max(seq) + 1 FROM record_version WHERE ledger_id = ?
                                                AND record_type = 'FAMILY_RECORD' AND record_id = ?),
                        (SELECT revision FROM ledger WHERE id = ?), 'UPDATE', CAST(? AS jsonb),
                        sha256(convert_to(?, 'UTF8')), 1, 'USER', ?, 'EDIT')""",
                family, his, family, his, family, text, text, dad);
        stampCounters(family, his);
        JsonNode blocked = snapshotPreview(snapshot);
        assertThat(FamilyRestoreApplyApiTests.blockers(blocked)).containsExactly(held(spare, "-20.00 EUR"));
        long before = versions();

        assertThat(post(alice, "/api/snapshots/" + snapshot + "/restore", FamilyRestoreApplyApiTests.at(blocked)))
                .hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);

        assertThat(versions()).isEqualTo(before);
        assertThat(revision(family)).isPositive();
    }

    /** The payer moves away from him (v1 Kid, v2 Mum from SPARE): restoring v1 deletes his payment, +30. */
    @Test
    void aPayerMovedAwayFromHimTakesHisPaymentOffTheAccount() throws IOException {
        long spare = account("SPARE_P");
        income(spare, "30.00", "EUR");
        long id = created(post(alice, uri + "/records", expense("2026-09-10", groceries, "30", kid, "")))
                .get("id").asLong();
        patchRecord(id, "{\"payerMemberId\": " + mum + ", \"paymentAccountId\": " + spare + "}");
        assertThat(balance(spare)).isEmpty();

        blockedThenWritten(id, 1, spare, "30.00 EUR");
    }

    /** The same on a USD account: the line leaves in USD, never the record's EUR amount. */
    @Test
    void aPaymentInAnotherCurrencyLeavesInItsOwnCurrency() throws IOException {
        long dollars = account("SPARE_USD", "USD");
        income(dollars, "33.00", "USD");
        long id = created(post(alice, uri + "/records", expense("2026-09-10", groceries, "30", kid, "")))
                .get("id").asLong();
        patchRecord(id, "{\"payerMemberId\": " + mum + ", \"paymentAccountId\": " + dollars
                + ", \"accountAmount\": \"33.00\"}");
        assertThat(balance(dollars)).isEmpty();

        blockedThenWritten(id, 1, dollars, "33.00 USD");
    }

    /** A comment-only restore of his payment in USD keeps the line as it is: no false block. */
    @Test
    void aCommentRestoreOfAPaymentInAnotherCurrencyDoesntBlock() throws IOException {
        long dollars = account("SPARE_USD2", "USD");
        income(dollars, "33.00", "USD");
        long id = created(post(alice, uri + "/records", """
                {"date": "2026-09-10", "categoryId": %d, "amount": "30", "payerMemberId": %d,
                 "paymentAccountId": %d, "accountAmount": "33.00"}""".formatted(groceries, mum, dollars)))
                .get("id").asLong();
        patchRecord(id, "{\"comment\": \"later\"}");
        assertThat(balance(dollars)).isEmpty();

        blockedThenWritten(id, 1, dollars, null);
    }

    /** A refund (v1 Kid, v2 Mum received 20 into SPARE, spent since): restoring v1 takes the receipt off, -20. */
    @Test
    void aRefundsReceiptLeavesTheAccount() throws IOException {
        long spare = account("SPARE_R");
        spend(spare, "20.00");
        long id = created(post(alice, uri + "/records", """
                {"date": "2026-09-10", "categoryId": %d, "amount": "20", "payerMemberId": %d, "refund": true}"""
                .formatted(groceries, kid))).get("id").asLong();
        patchRecord(id, "{\"payerMemberId\": " + mum + ", \"paymentAccountId\": " + spare + "}");
        assertThat(balance(spare)).isEmpty();

        blockedThenWritten(id, 1, spare, "-20.00 EUR");
    }

    /** A version of the record written with plain SQL by Mum, with some fields changed (a state no edit makes). */
    private void seedRecord(long id, Map<String, Object> changes) {
        Map<String, Object> content = new java.util.LinkedHashMap<>(
                recordContents.load(RecordType.FAMILY_RECORD, family, id).orElseThrow());
        content.putAll(changes);
        String text = Canonical.text(content);
        rawSql("""
                INSERT INTO record_version (ledger_id, record_type, record_id, seq, revision, op, content, content_hash,
                                            content_ver, actor_kind, actor_member, cause)
                VALUES (?, 'FAMILY_RECORD', ?, (SELECT max(seq) + 1 FROM record_version WHERE ledger_id = ?
                                                AND record_type = 'FAMILY_RECORD' AND record_id = ?),
                        (SELECT revision FROM ledger WHERE id = ?), 'UPDATE', CAST(? AS jsonb),
                        sha256(convert_to(?, 'UTF8')), 1, 'USER', ?, 'EDIT')""",
                family, id, family, id, family, text, text, mum);
        stampCounters(family, id);
    }

    /** Mum paid Kid 20 from SPARE; a version (written as no edit can) where Kid paid Mum. */
    private long settlementWithVersions(long spare, Map<String, Object> target) throws IOException {
        income(spare, "20.00", "EUR");
        long id = created(post(alice, uri + "/settlements", """
                {"date": "2026-09-14", "amount": "20", "payerMemberId": %d, "payeeMemberId": %d,
                 "paymentAccountId": %d}""".formatted(mum, kid, spare))).get("id").asLong();
        seedRecord(id, target);
        seedRecord(id, Map.of());
        assertThat(balance(spare)).isEmpty();
        return id;
    }

    /**
     * A settlement's sides swap (only a version can hold that: the API refuses changing them): restoring the version
     * where Kid paid Mum turns his side from out to in on the same account, +40 against the 0 it holds now.
     */
    @Test
    void aSettlementsSidesSwapOnHisAccount() throws IOException {
        long spare = account("SPARE_S2");
        long id = settlementWithVersions(spare, Map.of("payer", kid, "payee", mum));

        blockedThenWritten(id, latestSeq(id) - 1, spare, "40.00 EUR");
    }

    /** His side moves to another member (a version where Gran paid Kid): his line leaves the account, +20. */
    @Test
    void aSettlementSideMovedFromHimLeavesTheAccount() throws IOException {
        long spare = account("SPARE_S3");
        long gran = body(post(alice, uri + "/members", """
                {"displayName": "Gran"}"""), HttpStatus.CREATED).get("id").asLong();
        long id = settlementWithVersions(spare, Map.of("payer", gran, "payee", kid));

        blockedThenWritten(id, latestSeq(id) - 1, spare, "20.00 EUR");
    }

    private int latestSeq(long id) {
        return jdbc.sql("SELECT max(seq) FROM record_version WHERE ledger_id = ? AND record_type = 'FAMILY_RECORD' "
                + "AND record_id = ?").param(family).param(id).query(Integer.class).single();
    }
}
