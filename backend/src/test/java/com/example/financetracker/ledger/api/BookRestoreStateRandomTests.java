package com.example.financetracker.ledger.api;

import static com.example.financetracker.ledger.importer.ImportFixtures.edited;
import static com.example.financetracker.ledger.importer.ImportFixtures.line;
import static com.example.financetracker.ledger.importer.ImportFixtures.seatRows;
import static com.example.financetracker.ledger.importer.ImportFixtures.withLine;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;

import com.example.financetracker.RandomVolume;
import com.example.financetracker.ledger.access.LedgerAccess;
import com.example.financetracker.ledger.access.LedgerScope;
import com.example.financetracker.ledger.family.FamilyInvariants;
import com.example.financetracker.ledger.history.Canonical;
import com.example.financetracker.ledger.history.LedgerState;
import com.example.financetracker.ledger.history.RecordType;
import com.example.financetracker.ledger.history.RestorePlanner;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * HIST-4 part f (ADR 0006, D-1332, D-1326, D-1408 to D-1411): book restores, version restores and undos at random, with
 * the oracle of D-1326 after each. Per round two members with an account share D3c's budget "Home" (the owner's first
 * import with the place's rows, the partner's claim of the place, both owners, D-14); then random steps by both: family
 * records created, changed (by the payer, or the record's other owner: comment, category, split), deleted; family
 * categories renamed; personal entries created, changed, deleted; personal accounts created, archived at zero and
 * brought back; imports of small files generated from the owner's D3c file (rows moved or changed, new family rows,
 * D-1411); book snapshots; book restores of a random snapshot of the restorer's (his BEFORE_RESTORE ones included);
 * version restores of a family record and of a personal entry (D-1409); and undos (D-1322) right after a restore. Each
 * round starts with a fixed script that reaches every path the end of the test asserts (D-1434).
 * <p>
 * After each successful restore and undo: (1) the restorer's personal ledger is {@link LedgerState#at} its revision N
 * but the plan's KEPT records, and the other member's personal records are as before; (2) every family record and
 * category not KEPT_OTHER_MEMBER is its state at M in its family fields (D-1309 for the removals), a record created
 * after M by him is soft-deleted with no import keys, every KEPT_OTHER_MEMBER one byte for byte as before; (3) once
 * every member is caught up, {@link FamilyInvariants} and the "paid later" checks (D-1410, D-1312, D-1365); (4) the
 * integrity report with history for both members; (5) an undo with no change in between gives back the book of before
 * the restore but the differences D-1405 allows. A version restore has its own expected state (D-1386 to D-1388). A
 * refused restore (D-1408) is valid when its preview and its write give the same blockers and nothing changes; the
 * refusals are counted per code and printed with the operations in one line per run ({@code BOOK-RESTORE-RANDOM}).
 * {@link BookRestoreStateRandomAcceptingTests} runs it with family acceptance on.
 */
@Tag("random")
class BookRestoreStateRandomTests extends LedgerApiTest {

    private static final long SEED = 20_261_201L;
    private static final int ROUNDS = 4;
    private static final int STEPS = 60;
    private static final AtomicInteger ADDRESSES = new AtomicInteger();
    private static final DateTimeFormatter EXCEL = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(com.fasterxml.jackson.databind.DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    /** The record columns an undo may give back otherwise: the import stamps (D-1323, D-1405). */
    static final List<String> STAMPS = List.of("content_hash", "imported_version", "imported_by_member_id",
            "imported_at");
    /**
     * The record and share columns that are the history's own bookkeeping, which item 5 of D-1326 leaves out ("the
     * versions and runs of both restores remain"): the version counters and who wrote the last one when.
     */
    static final List<String> BOOKKEEPING = List.of("version", "last_revision", "updated_at", "updated_by_member_id",
            "deleted_at");

    @Autowired
    private LedgerState state;
    @Autowired
    private LedgerAccess access;
    @Autowired
    private RestorePlanner planner;

    /** How many of each operation ran, over every round. */
    private final Map<String, Integer> ops = new TreeMap<>();
    /** The refusals by blocker code (D-1408) and by an import's reason. */
    private final Map<String, Integer> refusals = new TreeMap<>();
    /** The paths a run must reach (book and version restores, undos, KEPT_OTHER_MEMBER, "paid later", ...). */
    private final Map<String, Integer> seen = new TreeMap<>();

    /** With acceptance on (the subclass), every member accepts his pending changes before what needs it. */
    protected boolean accepting() {
        return false;
    }

    @Test
    void restoresAndUndosKeepTheOracle() {
        long seed = RandomVolume.seedOr(SEED);
        RandomVolume.run(getClass(), seed, () -> {
            int rounds = RandomVolume.rounds(ROUNDS);
            int done = 0;
            try {
                for (int round = 0; round < rounds; round++) {
                    new Round(seed + round, round).run();
                    done++;
                }
            } finally {
                // Also when a round fails: the totals up to the failure.
                System.out.println("BOOK-RESTORE-RANDOM " + getClass().getSimpleName() + " seed " + seed + ", scale "
                        + RandomVolume.scale() + ", rounds " + done + " of " + rounds + ": operations " + ops
                        + "; seen " + seen + "; refusals " + refusals);
            }
            // It can't pass vacuously: every round's script reaches these, at any scale.
            for (String path : List.of("book restore", "undo", "undo compared", "family version restore",
                    "personal version restore", "import committed", "KEPT_OTHER_MEMBER", "paid later",
                    "undo paid later", "ARCHIVED", "RETURNED", "RESTORED", "refused")) {
                assertThat(seen.getOrDefault(path, 0)).as("how often the run reached '%s'", path).isPositive();
            }
            assertThat(refusals).containsKey("FAMILY_CHANGED_BY_OTHER");
        });
    }

    /** The answer, which must have the status; otherwise the failure names the step and the problem's detail. */
    JsonNode expect(MvcTestResult result, HttpStatus status, String step) throws IOException {
        int actual = result.getResponse().getStatus();
        if (actual != status.value()) {
            JsonNode problem = com.example.financetracker.Answers.of(result);
            List<String> violations = new ArrayList<>();
            problem.path("violations").forEach(v -> violations.add(v.asText()));
            throw new AssertionError(step + ": expected " + status.value() + ", got " + actual + ": "
                    + problem.path("detail").asText() + " " + violations);
        }
        return com.example.financetracker.Answers.of(result);
    }

    private void count(Map<String, Integer> counts, String key) {
        counts.merge(key, 1, Integer::sum);
    }

    /** One round: its own two members, budget and random sequence. */
    private final class Round {

        private final Random random;
        private final int round;
        private final String owner = newUser();
        private final String partner = newUser();
        private long family;
        private long ownerMember;
        private long partnerMember;
        private final Map<String, List<Long>> snapshots = new LinkedHashMap<>();
        /** The generated file's new family rows: ID to {date, amount}; once in the file, a row stays (D-1411). */
        private final Map<String, String[]> extraRows = new LinkedHashMap<>();
        private String row3Date = "05.02.2024";
        private String row3Amount = "30.01";
        private String step = "setup";
        /** In the script every restore runs with everybody caught up and its undo as the script says. */
        private boolean scripted;

        Round(long seed, int round) {
            this.random = new Random(seed);
            this.round = round;
        }

        // ---- the round

        void run() throws IOException {
            setUp();
            script();
            int steps = RandomVolume.count(STEPS);
            for (int i = 0; i < steps; i++) {
                step = "round " + round + ", step " + i;
                randomStep();
                afterStep();
            }
            step = "round " + round + ", end";
            everybodyCaughtUp();
            integrity();
        }

        private void setUp() throws IOException {
            okay(get(owner, "/api/accounts"));
            okay(get(partner, "/api/accounts"));
            JsonNode created = newFamily(owner, """
                    {"name": "Home", "baseCurrency": "EUR", "displayName": "Alex", "startDate": "2024-01-01",
                     "categoryIds": []}""");
            family = created.get("id").asLong();
            ownerMember = created.get("memberId").asLong();
            long seat = expect(post(owner, uri() + "/members", """
                    {"displayName": "Sam"}"""), HttpStatus.CREATED, step).get("id").asLong();
            JsonNode first = okay(upload(owner, ownersFile(), seatRows(fixture("d3c/partner-transactions.csv")), seat,
                    "false"));
            assertThat(first.get("outcome").asText()).as("the first import").isEqualTo("COMMITTED");
            String link = expect(post(owner, uri() + "/invites", """
                    {"kind": "CLAIM", "seatMemberId": %d, "joinDate": "2024-02-01"}""".formatted(seat)),
                    HttpStatus.CREATED, step).get("link").asText();
            String token = link.substring(link.indexOf('#') + 1);
            String address = "203.0.113." + (ADDRESSES.incrementAndGet() % 250 + 1);
            okay(mvc.post().uri("/api/invites/accept").with(member(partner)).with(request -> {
                request.setRemoteAddr(address);
                return request;
            }).contentType(org.springframework.http.MediaType.APPLICATION_JSON).content("""
                    {"token": "%s", "displayName": "Sam B", "categoryIds": []}""".formatted(token)).exchange());
            partnerMember = jdbc.sql("SELECT id FROM ledger_member WHERE ledger_id = ? AND user_sub = ?")
                    .params(family, partner).query(Long.class).single();
            // Both owners (D-14), so that each may change the other's records: KEPT_OTHER_MEMBER both ways.
            okay(post(owner, uri() + "/members/" + partnerMember + "/owner", null));
            snapshots.put(owner, new ArrayList<>());
            snapshots.put(partner, new ArrayList<>());
            everybodyCaughtUp();
        }

        /**
         * The fixed start of each round (D-1434): records of both, a snapshot, the partner's change of the owner's
         * record, the owner's deletion and new record, a personal change and an import; the owner's book restore
         * (KEPT_OTHER_MEMBER, RETURNED to "paid later", ARCHIVED, RESTORED) and its undo (the archived record back
         * on "paid later", D-1405); version restores refused (another member's change) and done, family and personal.
         */
        private void script() throws IOException {
            step = "round " + round + ", script";
            scripted = true;
            long a = createRecord(owner, false);
            long c = createRecord(owner, false);
            long e = createRecord(owner, false);
            long b = createRecord(partner, false);
            long entry = createEntry(owner);
            afterStep();
            long snapshot = snapshot(owner);
            changeByOther(partner, a);
            deleteRecord(c);
            changeComment(owner, e);
            createRecord(owner, false);
            changeEntry(owner, entry);
            importFile(owner, true);
            afterStep();
            everybodyCaughtUp();
            bookRestore(owner, snapshot, true);
            familyVersionRestore(owner, a, 1, false);
            familyVersionRestore(partner, b, 1, true);
            personalVersionRestore(owner, entry, 1, true);
            afterStep();
            scripted = false;
        }

        private void randomStep() throws IOException {
            int choice = random.nextInt(100);
            String actor = random.nextBoolean() ? owner : partner;
            if (choice < 16 || liveRecords().isEmpty()) {
                createRecord(actor, random.nextInt(4) == 0);
            } else if (choice < 27) {
                changeByPayer(pickMostlyFromTheApp());
            } else if (choice < 33) {
                long record = pick(liveRecords());
                changeByOther(payerUser(record).equals(owner) ? partner : owner, record);
            } else if (choice < 38) {
                deleteRecord(pickMostlyFromTheApp());
            } else if (choice < 41) {
                renameCategory(actor);
            } else if (choice < 50) {
                List<Long> entries = personalEntries(actor);
                if (entries.isEmpty() || random.nextInt(3) == 0) {
                    createEntry(actor);
                } else if (random.nextBoolean()) {
                    changeEntry(actor, pick(entries));
                } else {
                    deleteEntry(actor, pick(entries));
                }
            } else if (choice < 54) {
                accountStep(actor);
            } else if (choice < 61) {
                importFile(owner, random.nextInt(4) != 0);
            } else if (choice < 68) {
                snapshot(actor);
            } else if (choice < 84) {
                List<Long> own = snapshots.get(actor);
                if (own.isEmpty()) {
                    snapshot(actor);
                } else {
                    bookRestore(actor, pick(own), random.nextBoolean());
                }
            } else if (choice < 93) {
                List<Long> all = allRecords();
                long record = pick(all);
                familyVersionRestore(actor, record, 1 + random.nextInt(maxSeq("FAMILY_RECORD", family, record)),
                        random.nextInt(3) == 0);
            } else {
                long personal = access.personal(actor).ledgerId();
                List<Long> versioned = jdbc.sql("""
                        SELECT DISTINCT record_id FROM record_version WHERE ledger_id = ? AND record_type = 'ENTRY'
                        ORDER BY 1""").param(personal).query(Long.class).list();
                if (versioned.isEmpty()) {
                    createEntry(actor);
                    return;
                }
                long id = pick(versioned);
                personalVersionRestore(actor, id, 1 + random.nextInt(maxSeq("ENTRY", personal, id)),
                        random.nextInt(3) == 0);
            }
        }

        /** After every step: the invariants, with acceptance on after everybody's Accept now and then. */
        private void afterStep() throws IOException {
            if (!accepting()) {
                FamilyInvariants.check(jdbc, family);
            } else if (random.nextInt(4) != 0) {
                AcceptingMode.everybodyAccepts(BookRestoreStateRandomTests.this, family);
            } else {
                FamilyInvariants.checkAccepting(jdbc, family);
            }
        }

        // ---- family records

        private long createRecord(String actor, boolean later) throws IOException {
            catchUp(actor);
            count(ops, "family create");
            long payer = memberOf(actor);
            String type = random.nextInt(5) == 0 ? "INCOME" : "EXPENSE";
            String payment = later ? "\"paymentLater\": true" : "\"paymentAccountId\": " + pick(eurAccounts(actor));
            JsonNode record = expect(post(actor, uri() + "/records", """
                    {"type": "%s", "date": "%s", "categoryId": %d, "amount": "%s", "currency": "EUR", %s,
                     "payerMemberId": %d, "split": %s, "comment": "made at %s"}""".formatted(type, date(),
                    pick(categories(type)), amount(), payment, payer, split(), step)), HttpStatus.CREATED, step);
            return record.get("id").asLong();
        }

        /** The payer changes the date, the amount, the comment or the account. */
        private void changeByPayer(long record) throws IOException {
            String payer = payerUser(record);
            catchUp(payer);
            count(ops, "family change by payer");
            List<String> fields = new ArrayList<>();
            if (random.nextBoolean()) {
                fields.add("\"date\": \"" + date() + "\"");
            }
            if (random.nextBoolean()) {
                fields.add("\"amount\": \"" + amount() + "\"");
                if (splitMethod(record).equals("AMOUNT")) {
                    fields.add("\"split\": {\"method\": \"RULE\"}");
                }
            }
            if (random.nextInt(3) == 0) {
                fields.add(random.nextInt(4) == 0 ? "\"paymentLater\": true"
                        : "\"paymentAccountId\": " + pick(eurAccounts(payer)));
            }
            if (fields.isEmpty()) {
                fields.add("\"comment\": \"payer at " + step + "\"");
            }
            okay(patch(payer, uri() + "/records/" + record + "?version=" + version(record),
                    "{" + String.join(", ", fields) + "}"));
        }

        /** The payer's own comment: a change of the record's content and nothing else. */
        private void changeComment(String payer, long record) throws IOException {
            catchUp(payer);
            count(ops, "family change by payer");
            okay(patch(payer, uri() + "/records/" + record + "?version=" + version(record),
                    "{\"comment\": \"payer at " + step + "\"}"));
        }

        /** An owner other than the payer changes the comment, the category or the split (D-14). */
        private void changeByOther(String editor, long record) throws IOException {
            catchUp(editor);
            count(ops, "family change by other");
            String type = jdbc.sql("SELECT type FROM family_record WHERE id = ?").param(record).query(String.class)
                    .single();
            String change = switch (type.equals("SETTLEMENT") ? 0 : random.nextInt(3)) {
                case 0 -> "\"comment\": \"%s's note at %s\"".formatted(editor.equals(owner) ? "Alex" : "Sam", step);
                case 1 -> "\"categoryId\": " + pick(categories(type));
                default -> "\"split\": " + split();
            };
            okay(patch(editor, uri() + "/records/" + record + "?version=" + version(record), "{" + change + "}"));
        }

        private void deleteRecord(long record) throws IOException {
            String payer = payerUser(record);
            catchUp(payer);
            count(ops, "family delete");
            assertThat(delete(payer, uri() + "/records/" + record + "?version=" + version(record)))
                    .as(step).hasStatus(HttpStatus.NO_CONTENT);
        }

        private void renameCategory(String actor) throws IOException {
            catchUp(actor);
            count(ops, "family category rename");
            List<Long> ids = jdbc.sql("SELECT id FROM category WHERE ledger_id = ? AND user_id IS NULL ORDER BY id")
                    .param(family).query(Long.class).list();
            okay(patch(actor, uri() + "/categories/" + pick(ids), """
                    {"name": "Renamed at %s"}""".formatted(step)));
        }

        // ---- personal records

        private long createEntry(String user) throws IOException {
            count(ops, "personal create");
            return newEntry(user, """
                    {"kind": "EXPENSE", "entryDate": "%s", "memo": "made at %s", "accountId": %d, "currency": "EUR",
                     "amount": "%s", "categoryId": %d}""".formatted(date(), step, pick(eurAccounts(user)), amount(),
                    categoryId(user, "GROCERIES"))).get("id").asLong();
        }

        private void changeEntry(String user, long entry) throws IOException {
            count(ops, "personal change");
            long version = jdbc.sql("SELECT version FROM journal_entry WHERE id = ?").param(entry).query(Long.class)
                    .single();
            okay(put(user, "/api/entries/" + entry + "?version=" + version, """
                    {"kind": "EXPENSE", "entryDate": "%s", "memo": "changed at %s", "accountId": %d,
                     "currency": "EUR", "amount": "%s", "categoryId": %d}""".formatted(date(), step,
                    pick(eurAccounts(user)), amount(), categoryId(user, "GROCERIES"))));
        }

        private void deleteEntry(String user, long entry) {
            count(ops, "personal delete");
            long version = jdbc.sql("SELECT version FROM journal_entry WHERE id = ?").param(entry).query(Long.class)
                    .single();
            assertThat(delete(user, "/api/entries/" + entry + "?version=" + version)).as(step)
                    .hasStatus(HttpStatus.NO_CONTENT);
        }

        /** A new account, or one of his own archived at zero (D-366) or brought back: D-1384's ground. */
        private void accountStep(String user) throws IOException {
            List<Long> made = jdbc.sql("""
                    SELECT id FROM account WHERE ledger_id = ? AND code LIKE 'RANDOM\\_%' ORDER BY id""")
                    .param(access.personal(user).ledgerId()).query(Long.class).list();
            if (made.isEmpty() || random.nextInt(3) == 0) {
                count(ops, "account create");
                expect(post(user, "/api/accounts", """
                        {"code": "RANDOM_%d", "name": "Account %d", "type": "ASSET", "defaultCurrency": "EUR"}"""
                        .formatted(made.size(), made.size())), HttpStatus.CREATED, step);
                return;
            }
            long account = pick(made);
            boolean archived = jdbc.sql("SELECT archived_at IS NOT NULL FROM account WHERE id = ?").param(account)
                    .query(Boolean.class).single();
            BigDecimal balance = jdbc.sql("SELECT coalesce(sum(amount), 0) FROM posting WHERE account_id = ?")
                    .param(account).query(BigDecimal.class).single();
            if (archived) {
                count(ops, "account unarchive");
                okay(patch(user, "/api/accounts/" + account, "{\"archived\": false}"));
            } else if (balance.signum() == 0) {
                count(ops, "account archive");
                okay(patch(user, "/api/accounts/" + account, "{\"archived\": true}"));
            } else {
                count(ops, "account archive skipped");
            }
        }

        // ---- imports (D-1411)

        /** The owner's import of a file generated from his D3c file: committed, or refused with nothing written. */
        private void importFile(String user, boolean commit) throws IOException {
            catchUp(user);
            byte[] file = generated();
            Map<String, String> before = world(false);
            MvcTestResult answer = upload(user, file, null, partnerMember, String.valueOf(!commit));
            if (answer.getResponse().getStatus() != 200) {
                JsonNode problem = com.example.financetracker.Answers.of(answer);
                count(ops, "import refused");
                count(refusals, "import " + problem.path("code").asText(String.valueOf(answer.getResponse()
                        .getStatus())));
                assertThat(world(false)).as("%s: a refused import writes nothing", step).isEqualTo(before);
                return;
            }
            JsonNode report = okay(answer);
            String outcome = report.get("outcome").asText();
            if (!commit) {
                count(ops, "import dry run");
                assertThat(outcome).as(step).isEqualTo("DRY_RUN");
                assertThat(world(false)).as("%s: a dry run writes nothing", step).isEqualTo(before);
            } else if (outcome.equals("COMMITTED")) {
                count(ops, "import committed");
                count(seen, "import committed");
            } else {
                count(ops, "import aborted");
                report.get("refusedFor").forEach(code -> count(refusals, "import " + code.asText()));
                assertThat(outcome).as(step).isEqualTo("ABORTED");
                assertThat(world(false)).as("%s: an aborted import writes nothing", step).isEqualTo(before);
            }
            assertThat(fiveColumnsTogether()).as(step).isEmpty();
        }

        /**
         * The owner's file with row 3 moved or changed now and then and up to three new family expenses (IDs 16 to
         * 18), each kept once it is in, with a date or an amount changed now and then: small, invented, no real
         * names or amounts.
         */
        private byte[] generated() throws IOException {
            if (random.nextInt(3) == 0) {
                row3Date = LocalDate.of(2024, 2, 2 + random.nextInt(26)).format(EXCEL);
            }
            if (random.nextInt(4) == 0) {
                row3Amount = amount();
            }
            if (extraRows.size() < 3 && random.nextInt(3) == 0) {
                extraRows.put(String.valueOf(16 + extraRows.size()), new String[] {fileDate(), amount()});
            }
            for (String[] row : extraRows.values()) {
                if (random.nextInt(5) == 0) {
                    row[0] = fileDate();
                }
                if (random.nextInt(5) == 0) {
                    row[1] = amount();
                }
            }
            byte[] file = edited(ownersFile(), "3", Map.of(1, row3Date, 3, row3Amount));
            for (Map.Entry<String, String[]> row : extraRows.entrySet()) {
                file = withLine(file, line(row.getKey() + ";" + row.getValue()[0] + ";Продукты;" + row.getValue()[1]
                        + ";EUR;;;Свободный остаток;Евро-счёт;да;;;;;", "UNALLOCATED:LIABILITIES", "EURO_ACCOUNT:ASSET",
                        "FOOD:EXPENSE"));
            }
            return file;
        }

        private MvcTestResult upload(String user, byte[] transactions, byte[] seatRows, long seatId, String dryRun) {
            var request = mvc.post().uri("/api/import").multipart()
                    .file(new MockMultipartFile("transactions", "owner-transactions.csv", "text/csv", transactions))
                    .param("familyLedgerId", String.valueOf(family)).param("seatMemberId", String.valueOf(seatId))
                    .param("dryRun", dryRun).with(member(user));
            if (seatRows != null) {
                request.file(new MockMultipartFile("partnerTransactions", "partner-family-rows.csv", "text/csv",
                        seatRows));
            }
            return request.exchange();
        }

        // ---- snapshots and restores

        private long snapshot(String user) throws IOException {
            count(ops, "snapshot");
            long id = expect(post(user, "/api/snapshots", "{\"name\": \"At " + step + "\"}"), HttpStatus.CREATED, step)
                    .get("id").asLong();
            snapshots.get(user).add(id);
            return id;
        }

        /** A book restore of the snapshot with D-1326's oracle; with {@code undo}, its undo right after. */
        private void bookRestore(String user, long snapshot, boolean undo) throws IOException {
            boolean caughtUp = scripted || !accepting() || random.nextInt(4) != 0;
            if (caughtUp) {
                everybodyCaughtUp();
            }
            count(ops, "book restore");
            Map<String, String> book = caughtUp ? book() : null;
            Long before = restoreSnapshot(user, snapshot, caughtUp, "book restore");
            if (before != null && undo && caughtUp) {
                undo(user, before, book);
            }
        }

        /**
         * Restores the snapshot and checks items 1 to 4 of D-1326; a refusal is checked as D-1408 says.
         *
         * @return the BEFORE_RESTORE snapshot, or null when refused
         */
        private Long restoreSnapshot(String user, long snapshot, boolean caughtUp, String what) throws IOException {
            String path = "/api/snapshots/" + snapshot;
            JsonNode preview = okay(post(user, path + "/restore-preview", "{}"));
            if (!blockers(preview).isEmpty()) {
                refused(user, path + "/restore", FamilyRestoreApplyApiTests.at(preview), preview);
                return null;
            }
            LedgerScope personal = access.personal(user);
            long n = preview.get("targetRevision").asLong();
            Map<RecordType, Set<Long>> keptPersonal = planner.ofSnapshot(personal, snapshot).kept();
            Map<RecordType, Map<Long, String>> personalBefore = live(personal.ledgerId());
            String other = user.equals(owner) ? partner : owner;
            Map<RecordType, Map<Long, String>> othersBefore = live(access.personal(other).ledgerId());
            JsonNode budget = budget(preview);
            Map<Long, String> rowsBefore = rowsAndShares();
            Map<Long, Map<String, Object>> contentsBefore = familyContents();
            Map<String, Link> linksBefore = links();
            Long m = budget == null ? null : jdbc.sql("""
                    SELECT revision FROM snapshot_ledger WHERE snapshot_id = ? AND ledger_id = ?""")
                    .params(snapshot, family).query(Long.class).single();
            Set<String> kept = m == null ? Set.of() : keptOtherMember(memberOf(user), m);
            if (budget != null) {
                Set<String> answered = new TreeSet<>();
                budget.get("keptOtherMember").forEach(k -> answered.add(k.get("recordType").asText() + " "
                        + k.get("recordId").asLong()));
                assertThat(answered).as("%s: KEPT_OTHER_MEMBER of the preview (D-1308)", step).isEqualTo(kept);
                if (!kept.isEmpty()) {
                    count(seen, "KEPT_OTHER_MEMBER");
                }
            }
            Map<RecordType, Map<Long, String>> atM = m == null ? null
                    : state.at(access.member(user, family), m, LedgerState.FAMILY);

            JsonNode result = okay(post(user, path + "/restore", FamilyRestoreApplyApiTests.at(preview)));
            count(seen, what);
            if (budget != null) {
                for (String outcome : List.of("RESTORED", "RETURNED", "DELETED", "ARCHIVED")) {
                    if (budget.get("counts").path(outcome).asInt() > 0) {
                        count(seen, outcome);
                    }
                }
            }

            // (1) the personal ledger at N, KEPT aside; the other member's personal records as they were.
            Map<RecordType, Map<Long, String>> at = state.at(personal, n);
            Map<RecordType, Map<Long, String>> after = live(personal.ledgerId());
            for (RecordType type : LedgerStateTypes.PERSONAL) {
                Set<Long> ids = new TreeSet<>(at.get(type).keySet());
                ids.addAll(after.get(type).keySet());
                for (long id : ids) {
                    String expected = keptPersonal.get(type).contains(id) ? personalBefore.get(type).get(id)
                            : at.get(type).containsKey(id) ? Canonical.canonicalize(at.get(type).get(id)) : null;
                    assertThat(after.get(type).get(id)).as("%s: %s %d after the restore of snapshot %d (N %d)", step,
                            type, id, snapshot, n).isEqualTo(expected);
                }
            }
            assertThat(live(access.personal(other).ledgerId())).as("%s: the other member's personal records", step)
                    .isEqualTo(othersBefore);

            // (2) the family records and categories.
            Map<Long, String> rowsAfter = rowsAndShares();
            Map<Long, Map<String, Object>> contentsAfter = familyContents();
            if (m == null) {
                assertThat(rowsAfter).as("%s: a personal-only restore leaves the budget", step).isEqualTo(rowsBefore);
            } else {
                for (long id : union(atM.get(RecordType.FAMILY_RECORD).keySet(), rowsAfter.keySet())) {
                    String label = "%s: family record %d after the restore of snapshot %d (M %d)".formatted(step, id,
                            snapshot, m);
                    if (kept.contains("FAMILY_RECORD " + id)) {
                        assertThat(rowsAfter.get(id)).as(label + ", KEPT_OTHER_MEMBER byte for byte")
                                .isEqualTo(rowsBefore.get(id));
                        continue;
                    }
                    String target = atM.get(RecordType.FAMILY_RECORD).get(id);
                    Map<String, Object> was = contentsBefore.get(id);
                    String now = Canonical.text(contentsAfter.get(id));
                    if (target == null) {
                        // Created after M by him (D-1309 ARCHIVED, D-1326 item 2): soft-deleted, no import keys.
                        assertThat(now).as(label + ", created after M").isEqualTo(Canonical.text(removed(was, true)));
                        assertThat(importColumns(id)).as(label + ", its import keys").containsOnlyNulls();
                    } else if (deleted(JSON.readValue(target, Map.class)) && deleted(contentsAfter.get(id))) {
                        // D-1436 (amends D-1326 item 2): deleted at M and after the restore (DELETED, or UNCHANGED as
                        // deleted then and now), the record keeps its current fields; only the deletion and the
                        // import reference (D-1324) are compared.
                        @SuppressWarnings("unchecked")
                        Map<String, Object> then = JSON.readValue(target, Map.class);
                        assertThat(contentsAfter.get(id).get("externalRef")).as(label + ", its reference (D-1324)")
                                .isEqualTo(then.get("externalRef"));
                        count(seen, "deleted fields not compared");
                    } else {
                        assertThat(now).as(label).isEqualTo(Canonical.canonicalize(target));
                    }
                }
                Map<Long, String> categoriesAfter = familyCategories();
                for (long id : union(atM.get(RecordType.FAMILY_CATEGORY).keySet(), categoriesAfter.keySet())) {
                    if (kept.contains("FAMILY_CATEGORY " + id)) {
                        continue;
                    }
                    String target = atM.get(RecordType.FAMILY_CATEGORY).get(id);
                    assertThat(categoriesAfter.get(id)).as("%s: family category %d", step, id)
                            .isEqualTo(target == null ? null : Canonical.canonicalize(target));
                }
            }
            assertThat(fiveColumnsTogether()).as(step).isEmpty();

            // (3) and (4).
            caughtUpChecks(budget, linksBefore, caughtUp);
            integrity();
            long beforeSnapshot = result.get("beforeSnapshotId").asLong();
            snapshots.get(user).add(beforeSnapshot);
            return beforeSnapshot;
        }

        /** The undo (D-1322) right after a restore, then item 5 of D-1326 against the book before the restore. */
        private void undo(String user, long beforeSnapshot, Map<String, String> before) throws IOException {
            count(ops, "undo");
            Long again = restoreSnapshot(user, beforeSnapshot, true, "undo");
            assertThat(again).as("%s: the undo of a restore with nothing in between is not refused", step).isNotNull();
            everybodyCaughtUp();
            compareBooks(before, book());
            count(seen, "undo compared");
        }

        /** A family record's version restore (D-1294, D-1386 to D-1388), with its undo now and then. */
        private void familyVersionRestore(String user, long record, int seq, boolean undo) throws IOException {
            boolean caughtUp = scripted || !accepting() || random.nextInt(4) != 0;
            if (caughtUp) {
                everybodyCaughtUp();
            }
            count(ops, "family version restore");
            String path = "/api/history/FAMILY_RECORD/" + record + "/versions/" + seq;
            JsonNode preview = okay(post(user, path + "/restore-preview", "{}"));
            boolean byOther = jdbc.sql("""
                    SELECT count(*) > 0 FROM record_version WHERE ledger_id = ? AND record_type = 'FAMILY_RECORD'
                    AND record_id = ? AND seq > ? AND actor_member IS DISTINCT FROM ?""")
                    .params(family, record, seq, memberOf(user)).query(Boolean.class).single();
            assertThat(codes(preview).contains("FAMILY_CHANGED_BY_OTHER")).as("%s: FAMILY_CHANGED_BY_OTHER of "
                    + "record %d version %d (D-1386)", step, record, seq).isEqualTo(byOther);
            if (!blockers(preview).isEmpty()) {
                refused(user, path + "/restore", FamilyRestoreApplyApiTests.at(preview), preview);
                return;
            }
            Map<String, String> book = caughtUp ? book() : null;
            Map<Long, String> rowsBefore = rowsAndShares();
            Map<Long, Map<String, Object>> contentsBefore = familyContents();
            Map<String, Link> linksBefore = links();
            Map<RecordType, Map<Long, String>> ownersBefore = live(access.personal(owner).ledgerId());
            Map<RecordType, Map<Long, String>> partnersBefore = live(access.personal(partner).ledgerId());
            Map<String, Object> target = version("FAMILY_RECORD", family, record, seq);

            JsonNode result = okay(post(user, path + "/restore", FamilyRestoreApplyApiTests.at(preview)));
            count(seen, "family version restore");

            String label = "%s: family record %d restored to version %d".formatted(step, record, seq);
            Map<Long, String> rowsAfter = rowsAndShares();
            for (long id : union(rowsBefore.keySet(), rowsAfter.keySet())) {
                if (id != record) {
                    assertThat(rowsAfter.get(id)).as(label + ": record %d byte for byte (D-1387)", id)
                            .isEqualTo(rowsBefore.get(id));
                }
            }
            String op = (String) target.get("op");
            @SuppressWarnings("unchecked")
            Map<String, Object> content = (Map<String, Object>) target.get("content");
            Map<String, Object> was = contentsBefore.get(record);
            String now = Canonical.text(familyContents().get(record));
            if (op.equals("DELETE") || op.equals("ARCHIVE") || deleted(content)) {
                // D-1388: a removal; already gone it is UNCHANGED.
                if (deleted(was)) {
                    assertThat(rowsAfter.get(record)).as(label + ", already gone").isEqualTo(rowsBefore.get(record));
                } else {
                    assertThat(now).as(label + ", removed").isEqualTo(Canonical.text(removed(was,
                            op.equals("ARCHIVE"))));
                    if (op.equals("ARCHIVE")) {
                        assertThat(importColumns(record)).as(label + ", its import keys").containsOnlyNulls();
                    }
                }
            } else {
                assertThat(now).as(label).isEqualTo(target.get("canonical"));
            }
            assertThat(live(access.personal(owner).ledgerId())).as(label + ": the owner's personal records")
                    .isEqualTo(ownersBefore);
            assertThat(live(access.personal(partner).ledgerId())).as(label + ": the partner's personal records")
                    .isEqualTo(partnersBefore);
            assertThat(fiveColumnsTogether()).as(step).isEmpty();
            caughtUpChecks(budget(preview), linksBefore, caughtUp);
            integrity();
            long beforeSnapshot = result.get("beforeSnapshotId").asLong();
            snapshots.get(user).add(beforeSnapshot);
            if (undo && caughtUp) {
                undo(user, beforeSnapshot, book);
            }
        }

        /** A personal entry's version restore (D-1237, d-1), with its undo now and then. */
        private void personalVersionRestore(String user, long entry, int seq, boolean undo) throws IOException {
            boolean caughtUp = scripted || !accepting() || random.nextInt(4) != 0;
            if (caughtUp) {
                everybodyCaughtUp();
            }
            count(ops, "personal version restore");
            String path = "/api/history/ENTRY/" + entry + "/versions/" + seq;
            JsonNode preview = okay(post(user, path + "/restore-preview", "{}"));
            String body = "{\"atRevision\": " + preview.get("atRevision").asLong() + "}";
            if (!blockers(preview).isEmpty()) {
                refused(user, path + "/restore", body, preview);
                return;
            }
            LedgerScope personal = access.personal(user);
            Map<String, String> book = caughtUp ? book() : null;
            Map<RecordType, Map<Long, String>> before = live(personal.ledgerId());
            String other = user.equals(owner) ? partner : owner;
            Map<RecordType, Map<Long, String>> othersBefore = live(access.personal(other).ledgerId());
            Map<Long, String> rowsBefore = rowsAndShares();
            Map<String, Object> target = version("ENTRY", personal.ledgerId(), entry, seq);

            JsonNode result = okay(post(user, path + "/restore", body));
            count(seen, "personal version restore");

            Map<RecordType, Map<Long, String>> expected = new EnumMap<>(RecordType.class);
            before.forEach((type, records) -> expected.put(type, new TreeMap<>(records)));
            String op = (String) target.get("op");
            if (op.equals("DELETE") || op.equals("ARCHIVE")) {
                expected.get(RecordType.ENTRY).remove(entry);
            } else {
                expected.get(RecordType.ENTRY).put(entry, (String) target.get("canonical"));
            }
            assertThat(live(personal.ledgerId())).as("%s: entry %d restored to version %d", step, entry, seq)
                    .isEqualTo(expected);
            assertThat(live(access.personal(other).ledgerId())).as("%s: the other member's personal records", step)
                    .isEqualTo(othersBefore);
            assertThat(rowsAndShares()).as("%s: a personal version restore leaves the budget", step)
                    .isEqualTo(rowsBefore);
            integrity();
            long beforeSnapshot = result.get("beforeSnapshotId").asLong();
            snapshots.get(user).add(beforeSnapshot);
            if (undo && caughtUp) {
                undo(user, beforeSnapshot, book);
            }
        }

        /** D-1408: the write refuses with the preview's blockers, and nothing changes. */
        private void refused(String user, String path, String body, JsonNode preview) throws IOException {
            Map<String, String> before = world(true);
            JsonNode problem = expect(post(user, path, body), HttpStatus.UNPROCESSABLE_ENTITY, step);
            List<String> written = new ArrayList<>();
            problem.get("blockers").forEach(b -> written.add(b.get("reason").asText() + " " + b.path("recordType")
                    .asText() + " " + b.path("recordId").asText() + ": " + b.get("message").asText()));
            assertThat(written).as("%s: the write's blockers are the preview's (D-1408)", step)
                    .isEqualTo(detailedBlockers(preview));
            assertThat(world(true)).as("%s: a refused restore changes nothing (D-1408)", step).isEqualTo(before);
            codes(preview).forEach(code -> count(refusals, code));
            count(seen, "refused");
        }

        // ---- item 3: the derived entries and "paid later"

        /**
         * Once every member is caught up: {@link FamilyInvariants}, and D-1410's "paid later" checks for every
         * expense or income the restore wrote (RESTORED, RETURNED) whose payer has an account and is posted on its
         * date: a payment that had an entry before keeps its account (D-1312, D-1365), one without goes to his
         * "paid later" (system-owned, on UNSPECIFIED_PAYMENTS); the preview's paymentLater counts them (D-1358).
         * Every deleted record has no posted entry left.
         */
        private void caughtUpChecks(JsonNode budget, Map<String, Link> before, boolean caughtUp) throws IOException {
            everybodyCaughtUp();
            if (!accepting()) {
                FamilyInvariants.check(jdbc, family);
            }
            assertThat(jdbc.sql("""
                    SELECT l.id FROM family_entry_link l JOIN family_record r ON r.id = l.record_id
                    WHERE l.family_ledger_id = ? AND r.deleted_at IS NOT NULL AND l.detached_at IS NULL
                      AND l.entry_id IS NOT NULL""").param(family).query(Long.class).list())
                    .as("%s: links of deleted records still posted", step).isEmpty();
            if (budget == null || !caughtUp) {
                return;
            }
            Map<String, Link> after = links();
            int later = 0;
            boolean settlements = false;
            for (String outcome : List.of("RESTORED", "RETURNED")) {
                for (JsonNode item : budget.get("items").get(outcome)) {
                    if (!item.get("recordType").asText().equals("FAMILY_RECORD")) {
                        continue;
                    }
                    long id = item.get("recordId").asLong();
                    Map<String, Object> row = jdbc.sql("""
                            SELECT r.type, m.id AS payer, m.user_sub IS NOT NULL AND m.status = 'ACTIVE'
                                   AND m.join_date <= r.record_date AS posted
                            FROM family_record r JOIN ledger_member m ON m.id = r.payer_member_id
                            WHERE r.id = ?""").param(id).query().singleRow();
                    if (row.get("type").equals("SETTLEMENT")) {
                        settlements = true;
                        continue;
                    }
                    if (!(Boolean) row.get("posted")) {
                        continue;
                    }
                    String key = id + " " + row.get("payer") + " PAYMENT";
                    Link now = after.get(key);
                    assertThat(now).as("%s: the payment of record %d (%s)", step, id, outcome).isNotNull();
                    Link was = before.get(key);
                    if (was == null) {
                        later++;
                        count(seen, "paid later");
                        assertThat(now.later() && now.systemOwned()).as("%s: record %d's payment goes to 'paid "
                                + "later' (D-1312)", step, id).isTrue();
                    } else {
                        assertThat(now.accounts()).as("%s: record %d keeps its payment's account (D-1312, D-1365)",
                                step, id).isEqualTo(was.accounts());
                    }
                }
            }
            if (settlements) {
                assertThat(budget.get("paymentLater").asInt()).as(step).isGreaterThanOrEqualTo(later);
            } else {
                assertThat(budget.get("paymentLater").asInt()).as("%s: the preview's paymentLater (D-1358)", step)
                        .isEqualTo(later);
            }
        }

        // ---- item 5: the book before a restore and after its undo

        /**
         * The book: both members' personal records, every family record (all columns but the history's bookkeeping,
         * D-1326 item 5) with its shares, the family categories, and every member's derived entries by link.
         */
        private Map<String, String> book() {
            Map<String, String> book = new TreeMap<>();
            for (String user : List.of(owner, partner)) {
                live(access.personal(user).ledgerId()).forEach((type, records) -> records.forEach((id, content) ->
                        book.put("personal " + (user.equals(owner) ? "owner " : "partner ") + type + " " + id,
                                content)));
            }
            jdbc.sql("""
                    SELECT r.id, jsonb_build_object('content_hash', r.content_hash, 'imported_version',
                                                    r.imported_version, 'imported_by_member_id',
                                                    r.imported_by_member_id, 'imported_at', r.imported_at)::text AS stamps,
                           (to_jsonb(r) - :bookkeeping::text[] - :stamps::text[])::text
                           || ' deleted ' || (r.deleted_at IS NOT NULL)
                           || coalesce((SELECT string_agg((to_jsonb(s) - :bookkeeping::text[])::text, '|'
                                                       ORDER BY s.member_id)
                                        FROM family_share s WHERE s.record_id = r.id), '') AS row,
                           (r.deleted_at IS NOT NULL) || ' by ' || coalesce(r.deleted_by_member_id::text, '-')
                           || ' ref ' || coalesce(r.external_ref, '-') AS removed
                    FROM family_record r WHERE r.ledger_id = :family""")
                    .param("bookkeeping", BOOKKEEPING.toArray(String[]::new))
                    .param("stamps", STAMPS.toArray(String[]::new)).param("family", family)
                    .query((row, n) -> {
                        book.put("record " + row.getLong("id"), row.getString("row"));
                        book.put("removed " + row.getLong("id"), row.getString("removed"));
                        return book.put("stamps " + row.getLong("id"), row.getString("stamps"));
                    }).list();
            familyCategories().forEach((id, content) -> book.put("category " + id, content));
            links().forEach((key, link) -> book.put("link " + key, link.toString()));
            return book;
        }

        /**
         * Item 5 with exactly D-1405's allowed differences: a record's import stamps (D-1323) and, for the record's
         * paying member, a payment or settlement side that came back on "paid later" (D-1312, D-1365) where it was on
         * an account. Nothing else may differ.
         */
        private void compareBooks(Map<String, String> before, Map<String, String> after) throws IOException {
            for (String key : union(before.keySet(), after.keySet())) {
                String was = before.get(key);
                String now = after.get(key);
                if (java.util.Objects.equals(was, now)) {
                    continue;
                }
                String label = "%s: '%s' after the undo".formatted(step, key);
                assertThat(was).as(label + " (was missing)").isNotNull();
                assertThat(now).as(label + " (is missing)").isNotNull();
                if (key.startsWith("record ") && was.contains(" deleted true") && now.contains(" deleted true")) {
                    // D-1436 (amends D-1326 item 5): deleted before the restore and after the undo, the record keeps
                    // its current fields; its deletion, deleter and reference are compared under "removed".
                    count(seen, "deleted fields not compared");
                    continue;
                }
                if (key.startsWith("stamps ")) {
                    // A record's import stamps (D-1323, D-1405); the record itself, its reference included, is compared
                    // under its own key.
                    count(seen, "undo import stamps");
                } else if (key.startsWith("link ")) {
                    String[] parts = key.split(" ");
                    assertThat(parts[1]).as(label + ": an opening balance").isNotEqualTo("opening");
                    long record = Long.parseLong(parts[1]);
                    long member = Long.parseLong(parts[2]);
                    assertThat(payingMember(record)).as(label + ": only the paying member's side (D-1312)")
                            .isEqualTo(member);
                    assertThat(Link.parse(now).later() && Link.parse(now).systemOwned() && !Link.parse(was).later())
                            .as(label + ": a payment back on 'paid later' (D-1405), was " + was + ", is " + now)
                            .isTrue();
                    count(seen, "undo paid later");
                } else {
                    assertThat(now).as(label).isEqualTo(was);
                }
            }
        }

        /** An expense's or income's payer, a settlement's recorder when he is a side (D-1358). */
        private Long payingMember(long record) {
            Map<String, Object> row = jdbc.sql("""
                    SELECT type, payer_member_id, payee_member_id, author_member_id FROM family_record WHERE id = ?""")
                    .param(record).query().singleRow();
            if (!row.get("type").equals("SETTLEMENT")) {
                return ((Number) row.get("payer_member_id")).longValue();
            }
            long author = ((Number) row.get("author_member_id")).longValue();
            return author == ((Number) row.get("payer_member_id")).longValue()
                    || author == ((Number) row.get("payee_member_id")).longValue() ? author : null;
        }

        // ---- reading the state

        /** Every attached link of the budget, by "record member type" ("opening" for a record-less one). */
        private Map<String, Link> links() {
            Map<String, Link> links = new TreeMap<>();
            jdbc.sql("""
                    SELECT coalesce(l.record_id::text, 'opening') || ' ' || l.member_id || ' ' || l.link_type AS key,
                           l.system_owned,
                           e.kind || ' ' || e.entry_date || ' ' || coalesce(e.memo, '-') || ' '
                           || coalesce(e.payee_id::text, '-') || ' ' || coalesce((
                               SELECT string_agg(p.account_id || ' ' || p.currency || ' ' || p.amount || ' '
                                                 || coalesce(p.category_id::text, '-') || ' '
                                                 || coalesce(p.counterparty_id::text, '-'), '|' ORDER BY p.line_no)
                               FROM posting p WHERE p.entry_id = e.id), '') AS entry,
                           coalesce((SELECT string_agg(a.id::text, ',' ORDER BY a.id) FROM posting p
                                     JOIN account a ON a.id = p.account_id
                                     WHERE p.entry_id = e.id AND a.family_ledger_id IS NULL), '') AS accounts,
                           EXISTS (SELECT FROM posting p JOIN account a ON a.id = p.account_id
                                   WHERE p.entry_id = e.id AND a.code = 'UNSPECIFIED_PAYMENTS') AS later
                    FROM family_entry_link l LEFT JOIN journal_entry e ON e.id = l.entry_id
                    WHERE l.family_ledger_id = ? AND l.detached_at IS NULL""").param(family)
                    .query((row, n) -> links.put(row.getString("key"), new Link(row.getBoolean("system_owned"),
                            row.getString("entry"), row.getString("accounts"), row.getBoolean("later"))))
                    .list();
            return links;
        }

        /** Each record's row (every column) and shares as text: byte for byte. */
        private Map<Long, String> rowsAndShares() {
            Map<Long, String> rows = new TreeMap<>();
            jdbc.sql("""
                    SELECT r.id, to_jsonb(r)::text || coalesce((SELECT string_agg(to_jsonb(s)::text, '|'
                                                                ORDER BY s.member_id)
                                                                FROM family_share s WHERE s.record_id = r.id), '')
                    FROM family_record r WHERE r.ledger_id = ?""").param(family)
                    .query((row, n) -> rows.put(row.getLong(1), row.getString(2))).list();
            return rows;
        }

        private Map<Long, Map<String, Object>> familyContents() {
            Map<Long, Map<String, Object>> contents = new TreeMap<>();
            for (long id : allRecords()) {
                recordContents.load(RecordType.FAMILY_RECORD, family, id).ifPresent(c -> contents.put(id, c));
            }
            return contents;
        }

        private Map<Long, String> familyCategories() {
            Map<Long, String> categories = new TreeMap<>();
            for (long id : jdbc.sql("SELECT id FROM category WHERE ledger_id = ? AND user_id IS NULL")
                    .param(family).query(Long.class).list()) {
                recordContents.load(RecordType.FAMILY_CATEGORY, family, id)
                        .ifPresent(c -> categories.put(id, Canonical.text(c)));
            }
            return categories;
        }

        private Map<RecordType, Map<Long, String>> live(long ledger) {
            Map<RecordType, Map<Long, String>> rows = new EnumMap<>(RecordType.class);
            for (RecordType type : LedgerStateTypes.PERSONAL) {
                Map<Long, String> byId = new TreeMap<>();
                recordContents.loadAll(type, ledger).forEach((id, c) -> byId.put(id, Canonical.text(c)));
                rows.put(type, byId);
            }
            return rows;
        }

        /** The records and categories anyone but him changed after M (D-1308, D-1354: no actor is someone else). */
        private Set<String> keptOtherMember(long me, long m) {
            return new TreeSet<>(jdbc.sql("""
                    SELECT DISTINCT record_type || ' ' || record_id FROM record_version
                    WHERE ledger_id = ? AND revision > ? AND record_type IN ('FAMILY_RECORD', 'FAMILY_CATEGORY')
                      AND actor_member IS DISTINCT FROM ?""").params(family, m, me).query(String.class).list());
        }

        /**
         * What may change nowhere for a refusal or a dry run: every row both users own or share ({@link #digestOf}),
         * their snapshots, runs and notifications; with {@code all} false (an import), its batch row and event aside.
         */
        private Map<String, String> world(boolean all) {
            Map<String, String> world = new TreeMap<>();
            for (String user : List.of(owner, partner)) {
                digestOf(user).forEach((table, digest) -> world.put(user + " " + table, digest));
                world.put(user + " snapshots", jdbc.sql("""
                        SELECT count(*)::text FROM snapshot s JOIN ledger_member m ON m.ledger_id = s.ledger_id
                        WHERE m.user_sub = ?""").param(user).query(String.class).single());
                world.put(user + " notifications", jdbc.sql("""
                        SELECT md5(coalesce(string_agg(t::text, '|' ORDER BY t::text), ''))
                        FROM notification t JOIN ledger_member m ON m.id = t.recipient_member_id
                        WHERE m.user_sub = ?""").param(user).query(String.class).single());
            }
            world.put("runs", jdbc.sql("""
                    SELECT count(*)::text FROM restore_run WHERE ledger_id IN (SELECT ledger_id FROM ledger_member
                                                                             WHERE user_sub IN (?, ?))""")
                    .params(owner, partner).query(String.class).single());
            if (!all) {
                world.keySet().removeIf(key -> key.endsWith(" import_batch") || key.endsWith(" activity_event"));
            }
            return world;
        }

        private List<String> fiveColumnsTogether() {
            return jdbc.sql("""
                    SELECT id::text FROM family_record WHERE ledger_id = ?
                    AND num_nonnulls(external_ref, content_hash, imported_version, imported_by_member_id, imported_at)
                        NOT IN (0, 5)""").param(family).query(String.class).list();
        }

        private List<Object> importColumns(long record) {
            Map<String, Object> row = jdbc.sql("""
                    SELECT external_ref, content_hash, imported_version, imported_by_member_id, imported_at
                    FROM family_record WHERE id = ?""").param(record).query().singleRow();
            return new ArrayList<>(row.values());
        }

        private Map<String, Object> version(String type, long ledger, long id, int seq) {
            return jdbc.sql("""
                    SELECT op, content::text AS content FROM record_version
                    WHERE ledger_id = ? AND record_type = ? AND record_id = ? AND seq = ?""")
                    .params(ledger, type, id, seq).query((row, n) -> {
                        Map<String, Object> v = new LinkedHashMap<>();
                        v.put("op", row.getString("op"));
                        v.put("canonical", Canonical.canonicalize(row.getString("content")));
                        try {
                            v.put("content", JSON.readValue(Canonical.canonicalize(row.getString("content")),
                                    Map.class));
                        } catch (IOException e) {
                            throw new IllegalStateException(e);
                        }
                        return v;
                    }).single();
        }

        private int maxSeq(String type, long ledger, long id) {
            return jdbc.sql("SELECT max(seq) FROM record_version WHERE ledger_id = ? AND record_type = ? "
                    + "AND record_id = ?").params(ledger, type, id).query(Integer.class).single();
        }

        private List<Long> liveRecords() {
            // Expenses and incomes: settlements are the import's (D3c's rows), changed only through it.
            return jdbc.sql("""
                    SELECT id FROM family_record WHERE ledger_id = ? AND deleted_at IS NULL AND type <> 'SETTLEMENT'
                      AND payer_member_id IN (?, ?) ORDER BY id""").params(family, ownerMember, partnerMember)
                    .query(Long.class).list();
        }

        /**
         * A live record, three times in four one made in the app: a payer's change of an imported one leaves the
         * owner's file and books apart, and his imports refused (CHECK_FAILED), until a restore brings it back.
         */
        private long pickMostlyFromTheApp() {
            List<Long> app = jdbc.sql("""
                    SELECT id FROM family_record WHERE ledger_id = ? AND deleted_at IS NULL AND type <> 'SETTLEMENT'
                      AND payer_member_id IN (?, ?) AND external_ref IS NULL ORDER BY id""")
                    .params(family, ownerMember, partnerMember).query(Long.class).list();
            return app.isEmpty() || random.nextInt(4) == 0 ? pick(liveRecords()) : pick(app);
        }

        private List<Long> allRecords() {
            return jdbc.sql("SELECT id FROM family_record WHERE ledger_id = ? ORDER BY id").param(family)
                    .query(Long.class).list();
        }

        private List<Long> personalEntries(String user) {
            return jdbc.sql("""
                    SELECT id FROM journal_entry WHERE ledger_id = ? AND kind = 'EXPENSE' AND external_ref IS NULL
                    ORDER BY id""").param(access.personal(user).ledgerId()).query(Long.class).list();
        }

        private List<Long> eurAccounts(String user) {
            return jdbc.sql("""
                    SELECT id FROM account WHERE ledger_id = ? AND type = 'ASSET' AND default_currency = 'EUR'
                      AND archived_at IS NULL AND family_ledger_id IS NULL AND code <> 'UNSPECIFIED_PAYMENTS'
                      AND NOT requires_counterparty ORDER BY id""")
                    .param(access.personal(user).ledgerId()).query(Long.class).list();
        }

        private List<Long> categories(String type) {
            return jdbc.sql("""
                    SELECT id FROM category WHERE ledger_id = ? AND user_id IS NULL AND type = ? AND archived_at IS NULL
                    ORDER BY id""").params(family, type).query(Long.class).list();
        }

        private String splitMethod(long record) {
            return jdbc.sql("SELECT coalesce(split_method, '') FROM family_record WHERE id = ?").param(record)
                    .query(String.class).single();
        }

        private int version(long record) {
            return jdbc.sql("SELECT version FROM family_record WHERE id = ?").param(record).query(Integer.class)
                    .single();
        }

        private String payerUser(long record) {
            long payer = jdbc.sql("SELECT payer_member_id FROM family_record WHERE id = ?").param(record)
                    .query(Long.class).single();
            return payer == ownerMember ? owner : partner;
        }

        private long memberOf(String user) {
            return user.equals(owner) ? ownerMember : partnerMember;
        }

        private JsonNode budget(JsonNode preview) {
            if (preview.has("families")) {
                for (JsonNode budget : preview.get("families")) {
                    if (budget.get("ledgerId").asLong() == family) {
                        return budget;
                    }
                }
            }
            return null;
        }

        // ---- acceptance

        private void catchUp(String user) throws IOException {
            if (accepting()) {
                okay(post(user, uri() + "/accept", "{}"));
            }
        }

        private void everybodyCaughtUp() throws IOException {
            if (accepting()) {
                AcceptingMode.everybodyAccepts(BookRestoreStateRandomTests.this, family);
            }
        }

        private void integrity() throws IOException {
            for (String user : List.of(owner, partner)) {
                assertThat(okay(get(user, "/api/reports/integrity?history=true"))).as("%s: the integrity of %s", step,
                        user.equals(owner) ? "the owner's book" : "the partner's book").isEmpty();
            }
        }

        // ---- random values

        private String uri() {
            return "/api/family-ledgers/" + family;
        }

        /**
         * A date of a change made in the app: after the owner's file's last row (2024-03-10), so that the import's
         * reconciliation, which stops there, isn't disturbed by them.
         */
        private String date() {
            return LocalDate.of(2024, 3, 11).plusDays(random.nextInt(50)).toString();
        }

        /** A date of a generated file's row: in February or March, up to the file's last date. */
        private String fileDate() {
            return LocalDate.of(2024, 2, 2).plusDays(random.nextInt(38)).format(EXCEL);
        }

        private String amount() {
            return BigDecimal.valueOf(100 + random.nextInt(9_900), 2).toPlainString();
        }

        private String split() {
            return switch (random.nextInt(3)) {
                case 0 -> "{\"method\": \"RULE\"}";
                case 1 -> "{\"method\": \"ONE_MEMBER\", \"memberId\": %d}".formatted(random.nextBoolean()
                        ? ownerMember : partnerMember);
                default -> {
                    int first = random.nextInt(10_001);
                    yield ("{\"method\": \"PERCENT\", \"shares\": [{\"memberId\": %d, \"basisPoints\": %d}, "
                            + "{\"memberId\": %d, \"basisPoints\": %d}]}").formatted(ownerMember, first,
                            partnerMember, 10_000 - first);
                }
            };
        }

        private JsonNode okay(MvcTestResult result) throws IOException {
            return expect(result, HttpStatus.OK, step);
        }

        private <T> T pick(List<T> values) {
            return values.get(random.nextInt(values.size()));
        }
    }

    // ---- helpers without state

    private static byte[] ownersFile() throws IOException {
        return fixture("d3c/owner-transactions.csv");
    }

    /** The content with its deleted flag set, and with {@code archived} its import reference gone (D-1324). */
    private static Map<String, Object> removed(Map<String, Object> content, boolean archived) {
        assertThat(content).as("the record's content before the restore").isNotNull();
        Map<String, Object> copy = new LinkedHashMap<>(content);
        copy.put("deleted", true);
        if (archived) {
            copy.put("externalRef", null);
        }
        return copy;
    }

    private static boolean deleted(Map<?, ?> content) {
        return content != null && Boolean.TRUE.equals(content.get("deleted"));
    }

    private static <T extends Comparable<T>> Set<T> union(Set<T> a, Set<T> b) {
        Set<T> all = new TreeSet<>(a);
        all.addAll(b);
        return all;
    }

    private static List<String> blockers(JsonNode preview) {
        return FamilyRestoreApplyApiTests.blockers(preview);
    }

    /** Every part's blockers with the record they name, in the 422's order (personal first, D-1352). */
    private static List<String> detailedBlockers(JsonNode preview) {
        List<String> all = new ArrayList<>();
        List<JsonNode> lists = new ArrayList<>();
        lists.add(preview.get("blockers"));
        if (preview.has("families")) {
            preview.get("families").forEach(f -> lists.add(f.get("blockers")));
        }
        lists.forEach(list -> list.forEach(b -> all.add(b.get("reason").asText() + " " + b.path("recordType")
                .asText() + " " + b.path("recordId").asText() + ": " + b.get("message").asText())));
        return all;
    }

    private static Set<String> codes(JsonNode preview) {
        Set<String> codes = new TreeSet<>();
        blockers(preview).forEach(b -> codes.add(b.substring(0, b.indexOf(':'))));
        return codes;
    }

    /** A link as the book compares it. */
    record Link(boolean systemOwned, String entry, String accounts, boolean later) {

        static Link parse(String text) {
            String[] parts = text.split("\u0001", -1);
            return new Link(Boolean.parseBoolean(parts[0]), parts[1], parts[2], Boolean.parseBoolean(parts[3]));
        }

        @Override
        public String toString() {
            return systemOwned + "\u0001" + entry + "\u0001" + accounts + "\u0001" + later;
        }
    }

    /** The personal record types, as {@link LedgerState} reads them. */
    private static final class LedgerStateTypes {
        static final List<RecordType> PERSONAL =
                List.of(RecordType.ENTRY, RecordType.ACCOUNT, RecordType.CATEGORY, RecordType.COUNTERPARTY);
    }

}
