package com.example.financetracker.ledger.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.example.financetracker.RandomVolume;
import com.example.financetracker.ledger.family.FamilyInvariants;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/**
 * Family expenses and incomes (F4d) created, changed and deleted at random, from a fixed seed, by two members with an
 * account and for one without (ADR 0003, topic K), with the default split rule changed now and then, payment edits
 * (F4c): a new
 * date, amount, payer or paying account, and settlements (F4d): recorded by a side with an account, changed by their
 * recorder (date, amount, comment, account) or put on an account by their other side, and deleted; while the other
 * side's part is on an account of theirs, the recorder's change of the date or amount and their deletion answer 409
 * (D-28). Since F8a the family's records and settlements are in euros, dollars or roubles (D-45, D-46), paid from the
 * members' accounts in all three, which name what went from or into them in their own currency whenever it isn't the
 * record's (D-87), on creation and on each new amount. After every operation the family ledger's invariants hold, in
 * each currency
 * ({@link FamilyInvariants}): the balances sum to zero, each debt account shows its member's family balance on every
 * record's date, and every posted entry balances; and since F6c the family report agrees with the balances and with each
 * member's personal cash flow (E1, E3; {@link #checkFamilyReport}), and since UX-1 each member's cash flow scopes add up
 * to the whole (D-302, {@link #checkCashFlowScopes}). Since HIST-4 part f a restore step from a sequence of its own:
 * book snapshots, book restores of them and undos, a refused restore changing nothing (D-1332, D-1408, D-1441).
 */
@Tag("random")
class FamilyRecordRandomTests extends LedgerApiTest {

    private static final long SEED = 20_260_930L;
    private static final int OPERATIONS = 240;

    /** The seed: the class's own, or {@code tests.random.seed} (TEST-1b). */
    private final long seed = RandomVolume.seedOr(SEED);
    private final Random random = new Random(seed);
    /** A sequence of its own for the refunds, so that adding them left the seed's other operations as they were. */
    private final Random refunds = new Random(seed + 1);
    /**
     * A sequence of its own for the book snapshots and restores (HIST-4 part f, D-1332), so that adding them left the
     * seed's other draws as they were.
     */
    private final Random restores = new Random(seed + 2);
    private final String alice = newUser();
    private final String bob = newUser();

    /**
     * A record that isn't deleted: its type, who wrote it, who paid or received it, its version, and its currency
     * (D-45).
     */
    private record Live(long id, String type, String author, long payer, int version, String currency) {
    }

    /**
     * A settlement that isn't deleted: who recorded it, the other side if they have an account, its version, whether
     * the other side has put its part on an account of theirs (D-28), and its currency (D-46).
     */
    private record Settlement(long id, String recorder, String other, int version, boolean placed, String currency) {
    }

    /** Each account's currency, for what went from or into it (D-87). */
    private final Map<Long, String> accountCurrency = new LinkedHashMap<>();

    @Test
    void randomRecordsKeepTheInvariants() {
        RandomVolume.run(getClass(), seed, this::randomRecords);
    }

    private void randomRecords() throws IOException {
        ok(get(bob, "/api/accounts"));
        JsonNode created = newFamily(alice, """
                {"name": "Home", "baseCurrency": "EUR", "displayName": "Mum", "startDate": "2026-09-01",
                 "categoryIds": [%d, %d, %d]}""".formatted(categoryId(alice, "GROCERIES"), categoryId(alice, "HOUSING"),
                categoryId(alice, "SALARY")));
        long family = created.get("id").asLong();
        String uri = "/api/family-ledgers/" + family;
        long mum = created.get("memberId").asLong();
        long dad = join(family, bob, "Dad", "MEMBER", LocalDate.of(2026, 9, 1));
        long kid = body(post(alice, uri + "/members", """
                {"displayName": "Kid"}"""), HttpStatus.CREATED).get("id").asLong();
        long[] members = {mum, dad, kid};
        Map<String, List<Long>> categories = new LinkedHashMap<>();
        for (JsonNode category : ok(get(alice, uri + "/categories"))) {
            categories.computeIfAbsent(category.get("type").asText(), type -> new ArrayList<>())
                    .add(category.get("id").asLong());
        }
        // Each member's own dollar rate, which no record uses since F8a (D-87); a dollar card of Alice's and a rouble
        // account of Bob's beside their euro accounts.
        ok(post(alice, "/api/rates/manual", """
                {"date": "2026-08-31", "base": "EUR", "quote": "USD", "rate": "1.10"}"""));
        ok(post(bob, "/api/rates/manual", """
                {"date": "2026-08-31", "base": "EUR", "quote": "USD", "rate": "1.20"}"""));
        long dollarCard = body(post(alice, "/api/accounts", """
                {"code": "USD_CARD", "name": "Dollar card", "type": "ASSET", "defaultCurrency": "USD"}"""),
                HttpStatus.CREATED).get("id").asLong();
        long roubles = body(post(bob, "/api/accounts", """
                {"code": "RUB_ACCOUNT", "name": "Rouble account", "type": "ASSET", "defaultCurrency": "RUB"}"""),
                HttpStatus.CREATED).get("id").asLong();
        Map<String, List<Long>> accounts = Map.of(
                alice, List.of(accountId(alice, "CASH"), accountId(alice, "CURRENT_ACCOUNT"), dollarCard),
                bob, List.of(accountId(bob, "CASH"), roubles));
        accounts.values().forEach(ids -> ids.forEach(id -> accountCurrency.put(id, "EUR")));
        accountCurrency.put(dollarCard, "USD");
        accountCurrency.put(roubles, "RUB");
        Map<String, Long> self = Map.of(alice, mum, bob, dad);

        Map<Long, Live> live = new LinkedHashMap<>();
        Map<Long, Settlement> settlements = new LinkedHashMap<>();
        Map<Long, String> users = Map.of(mum, alice, dad, bob);
        Map<String, Integer> done = new LinkedHashMap<>();
        List<HistoryOracle.Snapshot> snapshots = new java.util.ArrayList<>();
        for (int i = 0; i < RandomVolume.count(OPERATIONS); i++) {
            int choice = random.nextInt(100);
            String actor = random.nextBoolean() ? alice : bob;
            if (choice < 5) {
                String rule = random.nextBoolean() ? """
                        {"rule": "EQUAL"}""" : """
                        {"rule": "CUSTOM", "shares": [%s]}""".formatted(percentShares(members, "share"));
                ok(put(alice, uri + "/split-rule", rule));
                done.merge("split rule", 1, Integer::sum);
            } else if (choice < 45 || live.isEmpty()) {
                long payer = random.nextInt(3) == 0 ? kid : self.get(actor);
                String currency = currency();
                String payment = payer == kid ? "" : payment(accounts.get(actor), currency) + ",";
                BigDecimal amount = BigDecimal.valueOf(1 + random.nextInt(50_000), 2);
                String type = random.nextInt(4) == 0 ? "INCOME" : "EXPENSE";
                // One expense in five is a refund (F8d, D-79): an expense with a minus, the same invariants.
                boolean refund = type.equals("EXPENSE") && refunds.nextInt(5) == 0;
                String split = split(members, amount);
                JsonNode record = body(post(actor, uri + "/records", """
                        {"type": "%s", "date": "%s", "categoryId": %d, "amount": "%s", "currency": "%s", %s
                         "payerMemberId": %d, "split": %s, "refund": %b}""".formatted(type,
                                LocalDate.of(2026, 9, 1).plusDays(random.nextInt(30)), pick(categories.get(type)),
                                amount, currency, payment, payer, split, refund)),
                        HttpStatus.CREATED);
                live.put(record.get("id").asLong(), new Live(record.get("id").asLong(), type, actor, payer, 0,
                        currency));
                counted(done, currency, payment);
                done.merge(type.equals("INCOME") ? "income" : "create", 1, Integer::sum);
                if (refund) {
                    done.merge("refund", 1, Integer::sum);
                }
            } else if (choice < 55 || choice < 85 && choice >= 78 && settlements.isEmpty()) {
                // The actor pays or receives, with one of the other two members.
                long own = self.get(actor);
                long other = pick(List.of(mum, dad, kid).stream().filter(m -> m != own).toList());
                boolean pays = random.nextBoolean();
                BigDecimal amount = BigDecimal.valueOf(1 + random.nextInt(50_000), 2);
                String currency = currency();
                String payment = payment(accounts.get(actor), currency);
                JsonNode settled = body(post(actor, uri + "/settlements", """
                        {"date": "%s", "amount": "%s", "currency": "%s", "payerMemberId": %d, "payeeMemberId": %d,
                         %s}""".formatted(LocalDate.of(2026, 9, 1).plusDays(random.nextInt(30)), amount, currency,
                                pays ? own : other, pays ? other : own, payment)), HttpStatus.CREATED);
                counted(done, currency, payment);
                settlements.put(settled.get("id").asLong(), new Settlement(settled.get("id").asLong(), actor,
                        users.get(other), 0, false, currency));
                done.merge("settle", 1, Integer::sum);
            } else if (choice < 68) {
                Live record = pick(new ArrayList<>(live.values()));
                // The author or an owner (D-14): Alice owns the ledger.
                String editor = record.author().equals(bob) && random.nextBoolean() ? bob : alice;
                JsonNode changed = ok(patch(editor, uri + "/records/" + record.id() + "?version=" + record.version(),
                        """
                        {"categoryId": %d, "comment": "Change %d", "split": %s}""".formatted(
                                pick(categories.get(record.type())), i, split(members, amount(uri, record.id())))));
                live.put(record.id(), new Live(record.id(), record.type(), record.author(), record.payer(),
                        changed.get("version").asInt(), record.currency()));
                done.merge("change", 1, Integer::sum);
            } else if (choice >= 78 && choice < 85) {
                Settlement settlement = pick(new ArrayList<>(settlements.values()));
                String path = uri + "/records/" + settlement.id() + "?version=" + settlement.version();
                JsonNode changed;
                boolean placed = settlement.placed();
                if (settlement.other() != null && random.nextInt(3) == 0) {
                    // The other side puts its part on an account, or back: the version stays.
                    String payment = payment(accounts.get(settlement.other()), settlement.currency());
                    changed = ok(patch(settlement.other(), path, "{" + payment + "}"));
                    placed = !payment.contains("paymentLater");
                } else {
                    List<String> fields = new ArrayList<>();
                    if (random.nextBoolean()) {
                        fields.add("\"date\": \"%s\"".formatted(LocalDate.of(2026, 9, 1).plusDays(random.nextInt(30))));
                    }
                    boolean newAmount = fields.isEmpty() || random.nextBoolean();
                    if (newAmount) {
                        fields.add("\"amount\": \"%s\"".formatted(BigDecimal.valueOf(1 + random.nextInt(50_000), 2)));
                    }
                    if (random.nextBoolean()) {
                        fields.add(payment(accounts.get(settlement.recorder()), settlement.currency()));
                    } else if (newAmount && elsewhere(ok(get(settlement.recorder(), path.replaceAll("\\?.*", ""))))) {
                        // The recorder's side on an account in another currency follows the amount (D-87).
                        fields.add(accountAmount());
                    }
                    var answer = patch(settlement.recorder(), path, "{" + String.join(", ", fields) + "}");
                    if (placed) {
                        // The lock (D-28): its date and amount wait for the other side.
                        assertThat(answer).hasStatus(HttpStatus.CONFLICT);
                        done.merge("locked", 1, Integer::sum);
                        invariants(family);
                        continue;
                    }
                    changed = ok(answer);
                }
                settlements.put(settlement.id(), new Settlement(settlement.id(), settlement.recorder(),
                        settlement.other(), changed.get("version").asInt(), placed, settlement.currency()));
                done.merge("settlement change", 1, Integer::sum);
            } else if (choice < 78) {
                Live record = pick(new ArrayList<>(live.values()));
                // The payer with an account, else the author or an owner (D-14).
                String editor = record.payer() == mum ? alice : record.payer() == dad ? bob
                        : record.author().equals(bob) && random.nextBoolean() ? bob : alice;
                JsonNode current = ok(get(editor, uri + "/records/" + record.id()));
                List<String> fields = new ArrayList<>();
                long payer = record.payer();
                boolean named = false;
                if (random.nextInt(3) == 0) {
                    // To a member without an account, or to the editor, who says how they paid.
                    payer = random.nextBoolean() ? kid : self.get(editor);
                    if (payer != record.payer()) {
                        fields.add("\"payerMemberId\": " + payer);
                        if (payer != kid) {
                            fields.add(payment(accounts.get(editor), record.currency()));
                            named = true;
                        }
                    }
                } else if (payer != kid && random.nextBoolean()) {
                    fields.add(payment(accounts.get(editor), record.currency()));
                    named = true;
                }
                boolean byAmounts = current.get("splitMethod").asText().equals("AMOUNT");
                // The editor's own side on an account in another currency, which a new amount asks the amount of
                // (D-87), unless they name an account now.
                boolean elsewhere = !named && payer == record.payer() && elsewhere(current);
                if (random.nextBoolean()) {
                    fields.add("\"date\": \"%s\"".formatted(LocalDate.of(2026, 9, 1).plusDays(random.nextInt(30))));
                }
                if (fields.isEmpty() || random.nextBoolean()) {
                    BigDecimal amount = BigDecimal.valueOf(1 + random.nextInt(50_000), 2);
                    fields.add("\"amount\": \"%s\"".formatted(amount));
                    if (elsewhere) {
                        fields.add(accountAmount());
                    }
                    if (byAmounts) {
                        fields.add("\"split\": " + amounts(members, amount));
                    }
                }
                JsonNode changed = ok(patch(editor, uri + "/records/" + record.id() + "?version=" + record.version(),
                        "{" + String.join(", ", fields) + "}"));
                live.put(record.id(), new Live(record.id(), record.type(), record.author(), payer,
                        changed.get("version").asInt(), record.currency()));
                done.merge("payment", 1, Integer::sum);
            } else if (!settlements.isEmpty() && random.nextInt(4) == 0) {
                // Its recorder deletes a settlement.
                Settlement settlement = pick(new ArrayList<>(settlements.values()));
                var answer = delete(settlement.recorder(), uri + "/records/" + settlement.id() + "?version="
                        + settlement.version());
                if (settlement.placed()) {
                    assertThat(answer).hasStatus(HttpStatus.CONFLICT);
                    done.merge("locked", 1, Integer::sum);
                } else {
                    assertThat(answer).hasStatus(HttpStatus.NO_CONTENT);
                    settlements.remove(settlement.id());
                    done.merge("settlement delete", 1, Integer::sum);
                }
            } else {
                Live record = pick(new ArrayList<>(live.values()));
                // The payer with an account, else the author or an owner (D-14).
                String deleter = record.payer() == mum ? alice : record.payer() == dad ? bob
                        : record.author().equals(bob) && random.nextBoolean() ? bob : alice;
                assertThat(delete(deleter, uri + "/records/" + record.id() + "?version=" + record.version()))
                        .hasStatus(HttpStatus.NO_CONTENT);
                live.remove(record.id());
                done.merge("delete", 1, Integer::sum);
            }
            invariants(family);
            // HIST-1: every record's latest version is the record, and the history says what the ledger held (the
            // oracle: a copy every tenth operation, compared at the end with the versions at its revision).
            checkHistory(family);
            if (i % 10 == 0) {
                snapshots.add(HistoryOracle.capture(jdbc, recordContents, family));
            }
            // E1's report against the balances, and E3's check for both members with an account (F6c).
            checkFamilyReport(i % 2 == 0 ? alice : bob, family,
                    Map.of(alice, LocalDate.of(2026, 9, 1), bob, LocalDate.of(2026, 9, 1)));
            // HIST-4 part f (D-1332): now and then a book snapshot, or a book restore of one with its undo at times.
            if (restoreStep(family, users, live, settlements, done)) {
                invariants(family);
                checkHistory(family);
                checkFamilyReport(i % 2 == 0 ? alice : bob, family,
                        Map.of(alice, LocalDate.of(2026, 9, 1), bob, LocalDate.of(2026, 9, 1)));
            }
        }

        snapshots.forEach(snapshot -> HistoryOracle.verify(jdbc, snapshot));
        // A copy every tenth operation: more than 10 at full volume, the same share of it at a lower scale (TEST-1b).
        assertThat(snapshots).hasSizeGreaterThan(RandomVolume.scale() == 1 ? 10
                : Math.max(1, (int) Math.round(10 * RandomVolume.scale())));
        checkPersonalHistory(alice);
        checkPersonalHistory(bob);

        // What the seed gives: every kind of operation, many times. A fixed mix cannot hold at another volume or seed, so
        // the fingerprint (the counts and what they leave live) is checked only at full volume (TEST-1b, D-1204).
        if (RandomVolume.fullVolume()) {
            assertFingerprint(done, live, settlements);
        }
        Map<Long, BigDecimal> balances = invariants(family);
        JsonNode answered = ok(get(bob, uri + "/balances")).get("byCurrency").get(0).get("members");
        for (JsonNode member : answered) {
            assertThat(new BigDecimal(member.get("balance").asText())).as(member.get("displayName").asText())
                    .isEqualByComparingTo(balances.get(member.get("memberId").asLong()));
        }
        assertThat(ok(get(alice, uri + "/records?size=200")).get("totalElements").asInt())
                .isEqualTo(live.size() + settlements.size());
    }

    /** Each member's book snapshots, BEFORE_RESTORE ones included. */
    private final Map<String, List<Long>> bookSnapshots = new LinkedHashMap<>();

    /**
     * The restore step (HIST-4 part f, D-1332), from its own sequence: one time in ten a member takes a book
     * snapshot, one in ten restores one of his own (D-1315), and half of those restores are undone at once (D-1322).
     * A restore is either done (200) or refused, its write with the preview's blockers and nothing changed (D-1408).
     * The records' versions, the deletions a restore made or undid and the settlements' placed sides are read again
     * afterwards, as the later operations need them.
     *
     * @return whether it changed the books (a restore or an undo was written)
     */
    private boolean restoreStep(long family, Map<Long, String> users, Map<Long, Live> live,
            Map<Long, Settlement> settlements, Map<String, Integer> done) throws IOException {
        int roll = restores.nextInt(20);
        String user = restores.nextBoolean() ? alice : bob;
        List<Long> own = bookSnapshots.computeIfAbsent(user, u -> new ArrayList<>());
        if (roll < 2) {
            own.add(body(post(user, "/api/snapshots", "{}"), HttpStatus.CREATED).get("id").asLong());
            done.merge("book snapshot", 1, Integer::sum);
            return false;
        }
        if (roll > 3 || own.isEmpty()) {
            return false;
        }
        long snapshot = own.get(restores.nextInt(own.size()));
        Long before = restore(user, snapshot, done);
        if (before != null && restores.nextBoolean()) {
            own.add(before);
            Long again = restore(user, before, done);
            assertThat(again).as("the undo of a restore with nothing in between").isNotNull();
            done.merge("undo", 1, Integer::sum);
        } else if (before != null) {
            own.add(before);
        }
        if (before == null) {
            return false;
        }
        resync(family, users, live, settlements);
        return true;
    }

    /** A book restore by the user: its BEFORE_RESTORE snapshot, or null when it is refused as D-1408 says. */
    private Long restore(String user, long snapshot, Map<String, Integer> done) throws IOException {
        JsonNode preview = ok(post(user, "/api/snapshots/" + snapshot + "/restore-preview", "{}"));
        List<String> blockers = FamilyRestoreApplyApiTests.blockers(preview);
        String body = FamilyRestoreApplyApiTests.at(preview);
        if (!blockers.isEmpty()) {
            Map<String, String> before = new LinkedHashMap<>(digestOf(alice));
            digestOf(bob).forEach((table, digest) -> before.put("bob " + table, digest));
            JsonNode refused = body(post(user, "/api/snapshots/" + snapshot + "/restore", body),
                    HttpStatus.UNPROCESSABLE_ENTITY);
            List<String> written = new ArrayList<>();
            refused.get("blockers").forEach(b -> written.add(b.get("reason").asText() + ": "
                    + b.get("message").asText()));
            assertThat(written).as("the write's blockers are the preview's (D-1408)").isEqualTo(blockers);
            Map<String, String> after = new LinkedHashMap<>(digestOf(alice));
            digestOf(bob).forEach((table, digest) -> after.put("bob " + table, digest));
            assertThat(after).as("a refused restore changes nothing (D-1408)").isEqualTo(before);
            done.merge("restore refused", 1, Integer::sum);
            return null;
        }
        JsonNode result = ok(post(user, "/api/snapshots/" + snapshot + "/restore", body));
        done.merge("restore", 1, Integer::sum);
        return result.get("beforeSnapshotId").asLong();
    }

    /** The model after a restore: the live records and settlements as the family ledger holds them now. */
    private void resync(long family, Map<Long, String> users, Map<Long, Live> live,
            Map<Long, Settlement> settlements) {
        Map<Long, Live> records = new LinkedHashMap<>();
        Map<Long, Settlement> sides = new LinkedHashMap<>();
        jdbc.sql("""
                SELECT r.id, r.type, r.author_member_id, r.payer_member_id, r.payee_member_id, r.version, r.currency,
                       EXISTS (SELECT FROM family_entry_link l
                               WHERE l.record_id = r.id AND l.link_type = 'SETTLEMENT' AND l.detached_at IS NULL
                                 AND NOT l.system_owned AND l.member_id <> r.author_member_id) AS placed
                FROM family_record r WHERE r.ledger_id = ? AND r.deleted_at IS NULL ORDER BY r.id""")
                .param(family).query((row, n) -> {
                    long id = row.getLong("id");
                    String author = users.get(row.getLong("author_member_id"));
                    if (row.getString("type").equals("SETTLEMENT")) {
                        long recorder = row.getLong("author_member_id");
                        long other = row.getLong("payer_member_id") == recorder ? row.getLong("payee_member_id")
                                : row.getLong("payer_member_id");
                        sides.put(id, new Settlement(id, author, users.get(other), row.getInt("version"),
                                row.getBoolean("placed"), row.getString("currency")));
                    } else {
                        records.put(id, new Live(id, row.getString("type"), author, row.getLong("payer_member_id"),
                                row.getInt("version"), row.getString("currency")));
                    }
                    return id;
                }).list();
        live.clear();
        live.putAll(records);
        settlements.clear();
        settlements.putAll(sides);
    }

    private static void assertFingerprint(Map<String, Integer> done, Map<Long, Live> live,
            Map<Long, Settlement> settlements) {
        // Since HIST-4 part f the restore step (its own sequence) changes what the later operations meet: the counts
        // before it were create 70, income 28, change 36, payment 20, delete 31, split rule 6, settle 25, settlement
        // change 13, settlement delete 5, locked 6, in USD 30, in RUB 17, from another currency 36, refund 17, with 67
        // records and 20 settlements left.
        // Since HIST-5e (D-1499 = B) the seed's 14th restore, once refused (the restorer's own side in RUB, the
        // settlement in EUR), goes through and its side goes to "paid later"; every later step meets that ledger. The
        // counts before it were create 62, income 26, change 41, payment 23, delete 26, split rule 11, settle 29,
        // settlement change 12, settlement delete 8, locked 2, in USD 35, in RUB 10, from another currency 38,
        // refund 15, book snapshot 22, restore 29, restore refused 3, undo 9, with 35 records and 14 settlements left
        // (CI-FIX-1, D-1525).
        assertThat(done).containsExactlyInAnyOrderEntriesOf(Map.ofEntries(Map.entry("create", 62),
                Map.entry("income", 23), Map.entry("change", 39), Map.entry("payment", 25), Map.entry("delete", 28),
                Map.entry("split rule", 10), Map.entry("settle", 30), Map.entry("settlement change", 13),
                Map.entry("settlement delete", 8), Map.entry("locked", 2), Map.entry("in USD", 35),
                Map.entry("in RUB", 9), Map.entry("from another currency", 36), Map.entry("refund", 15),
                Map.entry("book snapshot", 23), Map.entry("restore", 28), Map.entry("restore refused", 2),
                Map.entry("undo", 8)));
        assertThat(live).hasSize(29);
        assertThat(live.values()).extracting(Live::currency).contains("EUR", "USD", "RUB");
        assertThat(live.values()).filteredOn(record -> record.type().equals("INCOME")).isNotEmpty();
        assertThat(settlements).hasSize(16);
        assertThat(settlements.values()).extracting(Settlement::currency).contains("EUR", "USD");
    }

    /** A record's or a settlement's currency: euros mostly, a quarter dollars, an eighth roubles (D-45). */
    private String currency() {
        return switch (random.nextInt(8)) {
            case 0, 1 -> "USD";
            case 2 -> "RUB";
            default -> "EUR";
        };
    }

    /** Counts what a new record or settlement was in, and whether an account in another currency paid it. */
    private static void counted(Map<String, Integer> done, String currency, String payment) {
        if (!currency.equals("EUR")) {
            done.merge("in " + currency, 1, Integer::sum);
        }
        if (payment.contains("accountAmount")) {
            done.merge("from another currency", 1, Integer::sum);
        }
    }

    /** Whether the reader's own side of the record is on an account in another currency than the record's (D-87). */
    private static boolean elsewhere(JsonNode record) {
        return record.has("yourPayment")
                && !record.get("yourPayment").get("currency").asText().equals(record.get("currency").asText());
    }

    /** What went from or into an account in another currency than the record's (D-87). */
    private String accountAmount() {
        return "\"accountAmount\": \"%s\"".formatted(BigDecimal.valueOf(1 + random.nextInt(50_000), 2));
    }

    /** The record's amount, as the family reads it. */
    private String amount(String uri, long recordId) throws IOException {
        return ok(get(alice, uri + "/records/" + recordId)).get("amount").asText();
    }

    /**
     * How the payer paid: one of their accounts, with what went from or into it when its currency isn't the record's
     * (D-87), or "Specify later" now and then.
     */
    private String payment(List<Long> accounts, String currency) {
        if (random.nextInt(4) == 0) {
            return "\"paymentLater\": true";
        }
        long account = pick(accounts);
        return accountCurrency.get(account).equals(currency) ? "\"paymentAccountId\": " + account
                : "\"paymentAccountId\": %d, %s".formatted(account, accountAmount());
    }

    /** A split by amounts of the amount among the three members. */
    private String amounts(long[] members, BigDecimal amount) {
        long cents = amount.movePointRight(2).longValueExact();
        long first = (long) (random.nextDouble() * (cents + 1));
        long second = (long) (random.nextDouble() * (cents - first + 1));
        return """
                {"method": "AMOUNT", "shares": [{"memberId": %d, "amount": "%s"},
                 {"memberId": %d, "amount": "%s"}, {"memberId": %d, "amount": "%s"}]}""".formatted(
                members[0], BigDecimal.valueOf(first, 2), members[1], BigDecimal.valueOf(second, 2),
                members[2], BigDecimal.valueOf(cents - first - second, 2));
    }

    /** A split of each kind: the ledger's rule, percentages, amounts, or all on one member. */
    private String split(long[] members, Object amount) {
        return switch (random.nextInt(4)) {
            case 0 -> """
                    {"method": "RULE"}""";
            case 1 -> """
                    {"method": "PERCENT", "shares": [%s]}""".formatted(percentShares(members, "basisPoints"));
            case 2 -> amounts(members, new BigDecimal(amount.toString()));
            default -> """
                    {"method": "ONE_MEMBER", "memberId": %d}""".formatted(members[random.nextInt(members.length)]);
        };
    }

    /** Every member's share in basis points, summing to 10000, under the given field name. */
    private String percentShares(long[] members, String field) {
        int first = random.nextInt(10_001);
        int second = random.nextInt(10_001 - first);
        int[] shares = {first, second, 10_000 - first - second};
        List<String> entries = new ArrayList<>();
        for (int i = 0; i < members.length; i++) {
            entries.add("{\"memberId\": %d, \"%s\": %d}".formatted(members[i], field, shares[i]));
        }
        return String.join(", ", entries);
    }

    private <T> T pick(List<T> values) {
        return values.get(random.nextInt(values.size()));
    }

    /**
     * The family ledger's invariants after a step ({@link FamilyInvariants#check}); the accepting mode (HIST-3) has
     * every member accept first.
     */
    protected Map<Long, BigDecimal> invariants(long family) throws IOException {
        return FamilyInvariants.check(jdbc, family);
    }
}
