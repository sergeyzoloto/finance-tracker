package com.example.financetracker.ledger.api;

import static com.example.financetracker.ledger.importer.ImportFixtures.edited;
import static com.example.financetracker.ledger.importer.ImportFixtures.seatRows;
import static com.example.financetracker.ledger.importer.ImportFixtures.withoutRows;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.example.financetracker.ledger.family.FamilyInvariants;
import com.example.financetracker.ledger.history.Canonical;
import com.example.financetracker.ledger.history.RestoreService;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * HIST-4 part e (ADR 0006, 15.7, 15.16; D-1323, D-1324, D-1331, D-1406): the import round trip after a restore, through
 * the real import API with D3c's generated files. The owner Alex imports his file (and, before the claim, the rows of
 * Sam's place); a book snapshot; an import of an edited file; the restore; the re-import of the edited file (REPLANNED)
 * and of the first one (RESTAMP). Also a row created after the snapshot (ARCHIVED, then NEW, then KEY_COLLISION for the
 * archived record), the place's rows, the other member's edit in between (KEPT_OTHER_MEMBER), the bring-back and its
 * undo with the five import columns set or NULL together, and version restores of an imported personal entry and family
 * record. Round e-3 (15.18): restores to the CREATE version of a record imported before D-1413 (D-1422), and a "paid
 * later" side under D-1416. {@link FamilyRestoreImportAcceptingApiTests} runs them all with acceptance on.
 */
class FamilyRestoreImportApiTests extends MemberImportApiTest {

    /** The owner's family expense of 5 February 2024 (30.01 EUR, paid from his euro account). */
    static final String ROW = "3";
    static final String FIRST_DATE = "2024-02-05";
    static final String EDITED_DATE = "2024-02-06";

    /** With acceptance on, the member accepts what is pending for him; off, nothing to do. */
    void catchUp(String user) throws IOException {
        // Acceptance off: nothing is ever pending.
    }

    boolean accepting() {
        return false;
    }

    @AfterEach
    void theInvariantsHold() throws IOException {
        if (accepting()) {
            AcceptingMode.everybodyAccepts(this, family);
        } else {
            FamilyInvariants.check(jdbc, family);
        }
    }

    // --- Files ---

    static byte[] ownersFile() throws IOException {
        return d3c("owner-transactions.csv");
    }

    /** His file with row 3 moved by a day, the way Excel changes it. */
    static byte[] ownersEditedFile() throws IOException {
        return edited(ownersFile(), ROW, 1, "06.02.2024");
    }

    static byte[] his() throws IOException {
        return d3c("partner-transactions.csv");
    }

    // --- Imports ---

    /** The owner's import of his own file after the claim (no rows of the place), committed or a dry run. */
    JsonNode ownersImport(byte[] file, boolean dryRun) throws IOException {
        catchUp(owner);
        JsonNode report = ok(upload(owner, "owner", file, null, seat, null, String.valueOf(dryRun)));
        assertThat(report.get("errors")).as("errors").isEmpty();
        assertThat(report.get("outcome").asText()).isEqualTo(dryRun ? "DRY_RUN" : "COMMITTED");
        return report;
    }

    /** The owner's import of his file and the place's rows (before the claim). */
    JsonNode withThePlace(byte[] file, byte[] partners, boolean dryRun) throws IOException {
        catchUp(owner);
        JsonNode report = ok(upload(owner, "owner", file, seatRows(partners), seat, null, String.valueOf(dryRun)));
        assertThat(report.get("errors")).as("errors").isEmpty();
        assertThat(report.get("outcome").asText()).isEqualTo(dryRun ? "DRY_RUN" : "COMMITTED");
        return report;
    }

    static List<String> sync(JsonNode report, String list) {
        return report.get("sync").get(list).findValuesAsText("excelId");
    }

    static int total(JsonNode report, String name) {
        return report.get("totals").get(name).asInt();
    }

    // --- Snapshots and restores ---

    long snapshot() throws IOException {
        catchUp(owner);
        return body(post(owner, "/api/snapshots", "{\"name\": \"Book\"}"), HttpStatus.CREATED).get("id").asLong();
    }

    record Done(JsonNode preview, JsonNode result) {
        JsonNode home(long family) {
            for (JsonNode budget : preview.get("families")) {
                if (budget.get("ledgerId").asLong() == family) {
                    return budget;
                }
            }
            throw new AssertionError("no family budget in the preview");
        }
    }

    Done restore(long snapshot) throws IOException {
        catchUp(owner);
        JsonNode preview = ok(post(owner, "/api/snapshots/" + snapshot + "/restore-preview", "{}"));
        assertThat(FamilyRestoreApplyApiTests.blockers(preview)).as("the preview's blockers").isEmpty();
        JsonNode result = ok(post(owner, "/api/snapshots/" + snapshot + "/restore",
                FamilyRestoreApplyApiTests.at(preview)));
        return new Done(preview, result);
    }

    /** The budget's items of an outcome in a preview, as record ids. */
    static List<Long> items(JsonNode budget, String outcome) {
        List<Long> ids = new ArrayList<>();
        budget.get("items").get(outcome).forEach(i -> ids.add(i.get("recordId").asLong()));
        return ids;
    }

    int firstSeq(String type, long ledger, long id) {
        return jdbc.sql("SELECT min(seq) FROM record_version WHERE ledger_id = ? AND record_type = ? AND record_id = ?")
                .params(ledger, type, id).query(Integer.class).single();
    }

    /**
     * The first version of an imported family record that holds its import reference: its CREATE version, since the
     * import's create writes the reference in the record's own INSERT (D-1413; before it, D-1412's stamp version).
     */
    int importedSeq(long record) {
        return jdbc.sql("""
                SELECT min(seq) FROM record_version WHERE ledger_id = ? AND record_type = 'FAMILY_RECORD'
                AND record_id = ? AND content->>'externalRef' IS NOT NULL""").params(family, record)
                .query(Integer.class).single();
    }

    // --- What the record holds ---

    long partnerMember() {
        return jdbc.sql("SELECT id FROM ledger_member WHERE ledger_id = ? AND user_sub = ?").params(family, partner)
                .query(Long.class).single();
    }

    long personalLedger(String user) {
        return jdbc.sql("SELECT ledger_id FROM ledger_member WHERE user_sub = ? AND ledger_type = 'PERSONAL'")
                .param(user).query(Long.class).single();
    }

    long revision(long ledger) {
        return jdbc.sql("SELECT revision FROM ledger WHERE id = ?").param(ledger).query(Long.class).single();
    }

    /** The five import columns, the version and whether the record is deleted. */
    Map<String, Object> columns(long id) {
        Map<String, Object> row = new LinkedHashMap<>(jdbc.sql("""
                SELECT external_ref, content_hash, imported_version, imported_by_member_id, imported_at, version,
                       deleted_at IS NOT NULL AS deleted
                FROM family_record WHERE id = ? AND ledger_id = ?""").params(id, family).query().singleRow());
        long set = List.of("external_ref", "content_hash", "imported_version", "imported_by_member_id", "imported_at")
                .stream().filter(c -> row.get(c) != null).count();
        assertThat(set).as("the five import columns of record %d, set or NULL together", id).isIn(0L, 5L);
        return row;
    }

    /** The record's row and shares as text, byte for byte. */
    String rowAndShares(long id) {
        return jdbc.sql("""
                SELECT to_jsonb(r)::text || coalesce((SELECT string_agg(to_jsonb(s)::text, '|' ORDER BY s.member_id)
                                                      FROM family_share s WHERE s.record_id = r.id), '')
                FROM family_record r WHERE r.id = ? AND r.ledger_id = ?""").params(id, family)
                .query(String.class).single();
    }

    /** The record's row and shares without the stamp's three columns (hash, importer, time). */
    String withoutStamp(long id) {
        return jdbc.sql("""
                SELECT (to_jsonb(r) - 'content_hash' - 'imported_by_member_id' - 'imported_at')::text
                       || coalesce((SELECT string_agg(to_jsonb(s)::text, '|' ORDER BY s.member_id)
                                    FROM family_share s WHERE s.record_id = r.id), '')
                FROM family_record r WHERE r.id = ? AND r.ledger_id = ?""").params(id, family)
                .query(String.class).single();
    }

    /** A member's derived entries of the record: kind, date, account, currency and amount of each posting. */
    List<String> derived(long member, long record) {
        return jdbc.sql("""
                SELECT e.kind || ' ' || e.entry_date || ' ' || a.code || ' ' || p.currency || ' ' || p.amount
                FROM family_entry_link l JOIN journal_entry e ON e.id = l.entry_id
                     JOIN posting p ON p.entry_id = e.id JOIN account a ON a.id = p.account_id
                WHERE l.family_ledger_id = ? AND l.member_id = ? AND l.record_id = ?
                ORDER BY 1""").params(family, member, record).query(String.class).list();
    }

    /** Both members' derived entries of the record once both are caught up. */
    Map<String, List<String>> books(long record) throws IOException {
        catchUp(owner);
        catchUp(partner);
        return Map.of("owner", derived(ownerMember, record), "partner", derived(partnerMember(), record));
    }

    String date(long record) throws IOException {
        return ok(get(owner, records() + record)).get("date").asText();
    }

    /** The owner's first import with the place's rows, then the partner's claim, everybody caught up. */
    void importedAndClaimed() throws IOException {
        ownersFirstImport();
        claim();
        catchUp(owner);
        catchUp(partner);
    }

    // --- 1. The round trip with his file ---

    @Test
    void theRoundTripWithHisFile() throws IOException {
        importedAndClaimed();
        long r = ownersRecord(ROW);
        Map<String, Object> first = columns(r);
        String firstHash = (String) first.get("content_hash");
        Map<String, List<String>> booksFirst = books(r);
        assertThat(booksFirst.get("partner")).isNotEmpty();
        long snapshot = snapshot();

        JsonNode edit = ownersImport(ownersEditedFile(), false);
        assertThat(total(edit, "updated")).isEqualTo(1);
        assertThat(sync(edit, "replanned")).isEmpty();
        assertThat(date(r)).isEqualTo(EDITED_DATE);
        Map<String, Object> editedColumns = columns(r);
        String editedHash = (String) editedColumns.get("content_hash");
        assertThat(editedHash).isNotEqualTo(firstHash);
        assertThat(editedColumns.get("imported_version")).isEqualTo(editedColumns.get("version"));
        Map<String, List<String>> booksEdited = books(r);
        assertThat(booksEdited).isNotEqualTo(booksFirst);

        // The restore: r is his only, RESTORED; it keeps the edited file's hash and imported_version = version.
        Done done = restore(snapshot);
        assertThat(items(done.home(family), "RESTORED")).containsExactly(r);
        assertThat(done.home(family).get("counts").get("KEPT_OTHER_MEMBER").asInt()).isZero();
        assertThat(date(r)).isEqualTo(FIRST_DATE);
        Map<String, Object> restored = columns(r);
        assertThat(restored.get("external_ref")).isEqualTo(first.get("external_ref"));
        assertThat(restored.get("content_hash")).isEqualTo(editedHash);
        assertThat(restored.get("imported_version")).isEqualTo(restored.get("version"));
        assertThat(restored.get("imported_by_member_id")).isEqualTo(ownerMember);
        assertThat(restored.get("imported_at")).isEqualTo(editedColumns.get("imported_at"));
        assertThat(books(r)).isEqualTo(booksFirst);

        // The re-import of the edited file: REPLANNED, the file's version written (dry run first, which writes nothing).
        JsonNode dry = ownersImport(ownersEditedFile(), true);
        assertThat(sync(dry, "replanned")).containsExactly(ROW);
        assertThat(total(dry, "updated")).isEqualTo(1);
        assertThat(columns(r)).isEqualTo(restored);
        JsonNode again = ownersImport(ownersEditedFile(), false);
        assertThat(sync(again, "replanned")).containsExactly(ROW);
        assertThat(sync(again, "restamped")).isEmpty();
        assertThat(total(again, "updated")).isEqualTo(1);
        assertThat(total(again, "created")).isZero();
        assertThat(total(again, "conflicts")).isZero();
        assertThat(date(r)).isEqualTo(EDITED_DATE);
        Map<String, Object> replanned = columns(r);
        assertThat(replanned.get("content_hash")).isEqualTo(editedHash);
        assertThat(replanned.get("imported_version")).isEqualTo(replanned.get("version"));
        assertThat((Integer) replanned.get("version")).isGreaterThan((Integer) restored.get("version"));
        assertThat(books(r)).isEqualTo(booksEdited);

        // From a restored state again, the first file: RESTAMP, nothing in the record changes but its hash.
        restore(snapshot);
        assertThat(date(r)).isEqualTo(FIRST_DATE);
        Map<String, Object> restoredAgain = columns(r);
        String before = withoutStamp(r);
        JsonNode dryFirst = ownersImport(ownersFile(), true);
        assertThat(sync(dryFirst, "restamped")).containsExactly(ROW);
        assertThat(sync(dryFirst, "replanned")).isEmpty();
        assertThat(total(dryFirst, "updated")).isZero();
        JsonNode firstAgain = ownersImport(ownersFile(), false);
        assertThat(sync(firstAgain, "restamped")).containsExactly(ROW);
        assertThat(sync(firstAgain, "replanned")).isEmpty();
        assertThat(total(firstAgain, "updated")).isZero();
        assertThat(total(firstAgain, "created")).isZero();
        assertThat(total(firstAgain, "conflicts")).isZero();
        Map<String, Object> restamped = columns(r);
        assertThat(restamped.get("content_hash")).isEqualTo(firstHash);
        assertThat(restamped.get("version")).isEqualTo(restoredAgain.get("version"));
        assertThat(restamped.get("imported_version")).isEqualTo(restoredAgain.get("version"));
        // The stamp writes only the hash, who imported it and when (FamilyImportSync.stamp).
        assertThat(withoutStamp(r)).isEqualTo(before);
        assertThat(date(r)).isEqualTo(FIRST_DATE);
        assertThat(books(r)).isEqualTo(booksFirst);
        // And once more: the same file is UNCHANGED.
        JsonNode same = ownersImport(ownersFile(), true);
        assertThat(sync(same, "restamped")).isEmpty();
        assertThat(total(same, "updated")).isZero();
    }

    // --- 1b. The round trip with an edit of the amount (D-1416) ---

    static final String FIRST_AMOUNT = "30.01";
    static final String EDITED_AMOUNT = "40.02";

    /** His file with row 3's amount changed and the row moved by a day: his own side (his payment) moves too. */
    static byte[] ownersAmountEditedFile() throws IOException {
        return edited(ownersFile(), ROW, Map.of(1, "06.02.2024", 3, EDITED_AMOUNT));
    }

    String amount(long record) throws IOException {
        return new java.math.BigDecimal(ok(get(owner, records() + record)).get("amount").asText()).toPlainString();
    }

    /** His payment of the record: the postings of his derived entries on his euro account. */
    List<String> payment(long record) {
        return derived(ownerMember, record).stream().filter(line -> line.contains(" EURO_ACCOUNT ")).toList();
    }

    JsonNode balances() throws IOException {
        catchUp(owner);
        return ok(get(owner, "/api/family-ledgers/" + family + "/balances")).get("byCurrency");
    }

    /** His imported side of the record (D-181): its row's hash. */
    String sideHash(long record) {
        return jdbc.sql("SELECT side_hash FROM imported_family_side WHERE ledger_id = ? AND record_id = ?")
                .params(personalLedger(owner), record).query(String.class).single();
    }

    @Test
    void theRoundTripWithAnAmountEdit() throws IOException {
        importedAndClaimed();
        long r = ownersRecord(ROW);
        assertThat(amount(r)).isEqualTo(FIRST_AMOUNT);
        List<String> paymentFirst = payment(r);
        assertThat(paymentFirst).singleElement().asString().endsWith(" -30.0100");
        Map<String, List<String>> booksFirst = books(r);
        JsonNode balancesFirst = balances();
        long snapshot = snapshot();

        JsonNode edit = ownersImport(ownersAmountEditedFile(), false);
        assertThat(total(edit, "updated")).isEqualTo(1);
        assertThat(amount(r)).isEqualTo(EDITED_AMOUNT);
        assertThat(payment(r)).singleElement().asString().endsWith(" -40.0200");
        Map<String, List<String>> booksEdited = books(r);
        JsonNode balancesEdited = balances();
        assertThat(balancesEdited).isNotEqualTo(balancesFirst);

        // The restore moves the amount, his payment with it, and counts his side as untouched since the import.
        Done done = restore(snapshot);
        assertThat(items(done.home(family), "RESTORED")).containsExactly(r);
        assertThat(amount(r)).isEqualTo(FIRST_AMOUNT);
        assertThat(date(r)).isEqualTo(FIRST_DATE);
        assertThat(payment(r)).isEqualTo(paymentFirst);
        assertThat(books(r)).isEqualTo(booksFirst);
        assertThat(balances()).isEqualTo(balancesFirst);
        assertThat(sideHash(r)).isEqualTo(RestoreService.RESTORED_IMPORT_HASH);

        // The re-import of the edited file: REPLANNED, the record and his payment as the file has them.
        JsonNode dry = ownersImport(ownersAmountEditedFile(), true);
        assertThat(sync(dry, "replanned")).containsExactly(ROW);
        assertThat(sync(dry, "appEdited")).isEmpty();
        assertThat(total(dry, "updated")).isEqualTo(1);
        assertThat(total(dry, "conflicts")).isZero();
        assertThat(amount(r)).isEqualTo(FIRST_AMOUNT);
        JsonNode again = ownersImport(ownersAmountEditedFile(), false);
        assertThat(sync(again, "replanned")).containsExactly(ROW);
        assertThat(sync(again, "appEdited")).isEmpty();
        assertThat(total(again, "updated")).isEqualTo(1);
        assertThat(total(again, "created")).isZero();
        assertThat(total(again, "conflicts")).isZero();
        assertThat(amount(r)).isEqualTo(EDITED_AMOUNT);
        assertThat(date(r)).isEqualTo(EDITED_DATE);
        assertThat(payment(r)).singleElement().asString().endsWith(" -40.0200");
        assertThat(books(r)).isEqualTo(booksEdited);
        assertThat(balances()).isEqualTo(balancesEdited);
        assertThat(sideHash(r)).isNotEqualTo(RestoreService.RESTORED_IMPORT_HASH);

        // Restored again, the first file: RESTAMP, his side found as the row maps it and stamped.
        restore(snapshot);
        assertThat(amount(r)).isEqualTo(FIRST_AMOUNT);
        JsonNode first = ownersImport(ownersFile(), false);
        assertThat(sync(first, "restamped")).containsExactly(ROW);
        assertThat(sync(first, "appEdited")).isEmpty();
        assertThat(total(first, "updated")).isZero();
        assertThat(amount(r)).isEqualTo(FIRST_AMOUNT);
        assertThat(payment(r)).isEqualTo(paymentFirst);
        assertThat(books(r)).isEqualTo(booksFirst);
        assertThat(balances()).isEqualTo(balancesFirst);
        assertThat(sideHash(r)).isNotEqualTo(RestoreService.RESTORED_IMPORT_HASH);
        assertThat(total(ownersImport(ownersFile(), true), "updated")).isZero();
    }

    /** D-1416: his side changed by hand before the restore stays a change in the app: the re-import leaves it. */
    @Test
    void aSideChangedByHandBeforeTheRestoreStaysChangedInTheApp() throws IOException {
        importedAndClaimed();
        long r = ownersRecord(ROW);
        long snapshot = snapshot();
        ownersImport(ownersAmountEditedFile(), false);
        String sideAfterImport = sideHash(r);
        catchUp(owner);
        int version = ok(get(owner, records() + r)).get("version").asInt();
        ok(patch(owner, records() + r + "?version=" + version, "{\"payeeId\": null}"));

        Done done = restore(snapshot);
        assertThat(items(done.home(family), "RESTORED")).containsExactly(r);
        assertThat(amount(r)).isEqualTo(FIRST_AMOUNT);
        assertThat(sideHash(r)).isEqualTo(sideAfterImport);

        JsonNode again = ownersImport(ownersAmountEditedFile(), false);
        assertThat(sync(again, "appEdited")).containsExactly(ROW);
        assertThat(sync(again, "replanned")).isEmpty();
        assertThat(total(again, "updated")).isZero();
        assertThat(amount(r)).isEqualTo(FIRST_AMOUNT);
    }

    // --- 2. A row created by an import after the snapshot ---

    @Test
    void aRowImportedAfterTheSnapshotIsArchivedThenNewAndTheArchivedOneMeetsKeyCollision() throws IOException {
        withThePlace(withoutRows(ownersFile(), Set.of(ROW)), his(), false);
        claim();
        long snapshot = snapshot();
        JsonNode created = ownersImport(ownersFile(), false);
        assertThat(total(created, "created")).isEqualTo(1);
        long r1 = ownersRecord(ROW);
        Map<String, Object> imported = columns(r1);
        assertThat(imported.get("imported_by_member_id")).isEqualTo(ownerMember);

        Done done = restore(snapshot);
        assertThat(items(done.home(family), "ARCHIVED")).containsExactly(r1);
        Map<String, Object> archived = columns(r1);
        assertThat(archived.get("deleted")).isEqualTo(true);
        assertThat(archived.get("external_ref")).isNull();
        assertThat(derived(ownerMember, r1)).isEmpty();
        assertThat(derived(partnerMember(), r1)).isEmpty();

        JsonNode dry = ownersImport(ownersFile(), true);
        assertThat(total(dry, "created")).isEqualTo(1);
        JsonNode again = ownersImport(ownersFile(), false);
        assertThat(total(again, "created")).isEqualTo(1);
        assertThat(total(again, "conflicts")).isZero();
        long r2 = ownersRecord(ROW);
        assertThat(r2).isNotEqualTo(r1);
        assertThat(columns(r2).get("content_hash")).isEqualTo(imported.get("content_hash"));
        assertThat(books(r2).get("partner")).isNotEmpty();

        // Restoring the archived record's imported version: its key is r2's now. Preview and write agree; nothing
        // is written.
        catchUp(owner);
        int seq = importedSeq(r1);
        String path = "/api/history/FAMILY_RECORD/" + r1 + "/versions/" + seq;
        JsonNode preview = ok(post(owner, path + "/restore-preview", "{}"));
        assertThat(FamilyRestoreApplyApiTests.blockers(preview)).containsExactly("KEY_COLLISION: family record " + r1
                + " has the same unique key as family record " + r2);
        String before = rowAndShares(r1) + rowAndShares(r2);
        long familyRevision = revision(family);
        long personalRevision = revision(personalLedger(owner));
        JsonNode refused = body(post(owner, path + "/restore", FamilyRestoreApplyApiTests.at(preview)),
                HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(FamilyRestoreApplyApiTests.blockers(refused))
                .isEqualTo(FamilyRestoreApplyApiTests.blockers(preview));
        assertThat(rowAndShares(r1) + rowAndShares(r2)).isEqualTo(before);
        assertThat(revision(family)).isEqualTo(familyRevision);
        assertThat(revision(personalLedger(owner))).isEqualTo(personalRevision);
    }

    /**
     * KEY_COLLISION through a book restore: the record an import made after S0 and archived by the restore of S0 would
     * come back with the restore of S1, but the re-import's record holds its key and the other member changed it, so it
     * is KEPT_OTHER_MEMBER and stays: the restore is refused, preview and write alike, and nothing is written.
     */
    @Test
    void aBookRestoreThatWouldReturnAnArchivedImportedRecordMeetsKeyCollision() throws IOException {
        withThePlace(withoutRows(ownersFile(), Set.of(ROW)), his(), false);
        claim();
        ok(post(owner, "/api/family-ledgers/" + family + "/members/" + partnerMember() + "/owner", null));
        long before = snapshot();
        ownersImport(ownersFile(), false);
        long r1 = ownersRecord(ROW);
        long withIt = snapshot();
        assertThat(items(restore(before).home(family), "ARCHIVED")).containsExactly(r1);
        ownersImport(ownersFile(), false);
        long r2 = ownersRecord(ROW);
        assertThat(r2).isNotEqualTo(r1);
        catchUp(partner);
        int version = ok(get(partner, records() + r2)).get("version").asInt();
        ok(patch(partner, records() + r2 + "?version=" + version, "{\"comment\": \"Sam's note\"}"));
        catchUp(owner);

        JsonNode preview = ok(post(owner, "/api/snapshots/" + withIt + "/restore-preview", "{}"));
        JsonNode home = new Done(preview, null).home(family);
        assertThat(items(home, "RETURNED")).contains(r1);
        assertThat(home.get("keptOtherMember").findValuesAsText("recordId")).contains(String.valueOf(r2));
        assertThat(FamilyRestoreApplyApiTests.blockers(preview)).containsExactly("KEY_COLLISION: family record " + r1
                + " has the same unique key as family record " + r2);
        String rows = rowAndShares(r1) + rowAndShares(r2);
        long familyRevision = revision(family);
        long personalRevision = revision(personalLedger(owner));
        JsonNode refused = body(post(owner, "/api/snapshots/" + withIt + "/restore",
                FamilyRestoreApplyApiTests.at(preview)), HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(FamilyRestoreApplyApiTests.blockers(refused))
                .isEqualTo(FamilyRestoreApplyApiTests.blockers(preview));
        assertThat(rowAndShares(r1) + rowAndShares(r2)).isEqualTo(rows);
        assertThat(revision(family)).isEqualTo(familyRevision);
        assertThat(revision(personalLedger(owner))).isEqualTo(personalRevision);
    }

    // --- 3. A partner's place whose rows he imports ---

    @Test
    void theRoundTripWithThePlacesRows() throws IOException {
        withThePlace(ownersFile(), his(), false);
        long r = record("101");
        Map<String, Object> first = columns(r);
        assertThat(first.get("imported_by_member_id")).isEqualTo(ownerMember);
        List<String> booksFirst = derived(ownerMember, r);
        long snapshot = snapshot();
        byte[] edited = edited(his(), "101", 1, "02.02.2024");

        JsonNode edit = withThePlace(ownersFile(), edited, false);
        assertThat(total(edit, "updated")).isEqualTo(1);
        String editedHash = (String) columns(r).get("content_hash");
        assertThat(editedHash).isNotEqualTo(first.get("content_hash"));
        assertThat(date(r)).isEqualTo("2024-02-02");
        List<String> booksEdited = derived(ownerMember, r);

        Done done = restore(snapshot);
        assertThat(items(done.home(family), "RESTORED")).containsExactly(r);
        Map<String, Object> restored = columns(r);
        assertThat(restored.get("content_hash")).isEqualTo(editedHash);
        assertThat(restored.get("imported_version")).isEqualTo(restored.get("version"));
        assertThat(date(r)).isEqualTo("2024-02-01");
        assertThat(derived(ownerMember, r)).isEqualTo(booksFirst);

        JsonNode dry = withThePlace(ownersFile(), edited, true);
        assertThat(sync(dry, "replanned")).containsExactly("101");
        JsonNode again = withThePlace(ownersFile(), edited, false);
        assertThat(sync(again, "replanned")).containsExactly("101");
        assertThat(total(again, "updated")).isEqualTo(1);
        assertThat(date(r)).isEqualTo("2024-02-02");
        assertThat(derived(ownerMember, r)).isEqualTo(booksEdited);
        Map<String, Object> replanned = columns(r);
        assertThat(replanned.get("imported_version")).isEqualTo(replanned.get("version"));

        restore(snapshot);
        JsonNode firstAgain = withThePlace(ownersFile(), his(), false);
        assertThat(sync(firstAgain, "restamped")).containsExactly("101");
        assertThat(total(firstAgain, "updated")).isZero();
        assertThat(columns(r).get("content_hash")).isEqualTo(first.get("content_hash"));
        assertThat(date(r)).isEqualTo("2024-02-01");
        assertThat(derived(ownerMember, r)).isEqualTo(booksFirst);
    }

    // --- 4. The other member's edit in between ---

    @Test
    void theOtherMembersEditKeepsTheRecordAndTheReImportAsWithoutTheRestore() throws IOException {
        importedAndClaimed();
        ok(post(owner, "/api/family-ledgers/" + family + "/members/" + partnerMember() + "/owner", null));
        long r = ownersRecord(ROW);
        long snapshot = snapshot();
        ownersImport(ownersEditedFile(), false);
        catchUp(partner);
        int version = ok(get(partner, records() + r)).get("version").asInt();
        ok(patch(partner, records() + r + "?version=" + version, "{\"comment\": \"Sam's note\"}"));
        catchUp(owner);
        String before = rowAndShares(r);
        Map<String, List<String>> books = books(r);
        JsonNode without = ownersImport(ownersEditedFile(), true);
        JsonNode withoutFirst = ownersImport(ownersFile(), true);

        Done done = restore(snapshot);
        assertThat(done.home(family).get("counts").get("KEPT_OTHER_MEMBER").asInt()).isEqualTo(1);
        assertThat(items(done.home(family), "RESTORED")).doesNotContain(r);
        assertThat(rowAndShares(r)).isEqualTo(before);
        assertThat(books(r)).isEqualTo(books);

        JsonNode with = ownersImport(ownersEditedFile(), true);
        assertThat(outcomes(with)).isEqualTo(outcomes(without));
        // Her comment is no field the file maps: the row is UNCHANGED, with the restore and without it.
        assertThat(total(with, "updated")).isZero();
        assertThat(total(with, "conflicts")).isZero();
        assertThat(sync(with, "replanned")).isEmpty();
        assertThat(sync(with, "restamped")).isEmpty();
        assertThat(outcomes(ownersImport(ownersFile(), true))).isEqualTo(outcomes(withoutFirst));
        JsonNode committed = ownersImport(ownersEditedFile(), false);
        assertThat(total(committed, "updated")).isZero();
        assertThat(rowAndShares(r)).isEqualTo(before);
    }

    /** What an import did with the rows: its totals, sync lists and conflicts. */
    static Map<String, Object> outcomes(JsonNode report) {
        Map<String, Object> outcomes = new LinkedHashMap<>();
        outcomes.put("totals", report.get("totals"));
        outcomes.put("sync", report.get("sync"));
        outcomes.put("conflicts", report.get("conflicts"));
        outcomes.put("counts", report.get("counts"));
        return outcomes;
    }

    // --- 5. An archived imported record brought back, and its undo ---

    @Test
    void anArchivedImportedRecordBroughtBackAndItsUndoKeepTheFiveImportColumnsTogether() throws IOException {
        withThePlace(withoutRows(ownersFile(), Set.of(ROW)), his(), false);
        claim();
        long snapshot = snapshot();
        ownersImport(ownersFile(), false);
        long r = ownersRecord(ROW);
        String fileHash = (String) columns(r).get("content_hash");
        Map<String, List<String>> booksImported = books(r);

        // The restore archives it: all five NULL.
        Done archive = restore(snapshot);
        assertThat(items(archive.home(family), "ARCHIVED")).containsExactly(r);
        assertThat(columns(r).get("external_ref")).isNull();

        // The undo brings it back: all five set, the marker hash, imported by the restorer.
        Done back = restore(archive.result().get("beforeSnapshotId").asLong());
        assertThat(items(back.home(family), "RETURNED")).containsExactly(r);
        Map<String, Object> returned = columns(r);
        assertThat(returned.get("deleted")).isEqualTo(false);
        assertThat(returned.get("external_ref")).isEqualTo("xls:" + ownerMember + ":" + ROW);
        assertThat(returned.get("content_hash")).isEqualTo(RestoreService.RESTORED_IMPORT_HASH);
        assertThat(returned.get("imported_version")).isEqualTo(returned.get("version"));
        assertThat(returned.get("imported_by_member_id")).isEqualTo(ownerMember);
        assertThat(returned.get("imported_at")).isNotNull();
        Map<String, List<String>> booksBack = books(r);
        assertThat(booksBack.get("partner")).isEqualTo(booksImported.get("partner"));

        // The archive took his payment; the bring-back leaves it "paid later", his side counted as untouched since
        // import (D-1416, D-1433: the archive restamped it).
        assertThat(payment(r)).isEmpty();
        assertThat(sideHash(r)).isEqualTo(RestoreService.RESTORED_IMPORT_HASH);

        // The re-import after the bring-back: the record is what the file maps, so only its hash is stored (RESTAMP),
        // and his side is written again as the file maps it (D-337's WRITE: the one update).
        JsonNode dry = ownersImport(ownersFile(), true);
        assertThat(sync(dry, "restamped")).containsExactly(ROW);
        assertThat(sync(dry, "appEdited")).isEmpty();
        assertThat(total(dry, "created")).isZero();
        JsonNode restamp = ownersImport(ownersFile(), false);
        assertThat(sync(restamp, "restamped")).containsExactly(ROW);
        assertThat(sync(restamp, "appEdited")).isEmpty();
        assertThat(total(restamp, "updated")).isEqualTo(1);
        assertThat(restamp.get("reconciliation").get("passed").asBoolean()).isTrue();
        assertThat(payment(r)).singleElement().asString().endsWith(" -30.0100");
        Map<String, Object> stamped = columns(r);
        assertThat(stamped.get("content_hash")).isEqualTo(fileHash);
        assertThat(stamped.get("version")).isEqualTo(returned.get("version"));

        // The undo of the bring-back: archived again, all five NULL; the re-import creates it anew.
        Done undo = restore(back.result().get("beforeSnapshotId").asLong());
        assertThat(items(undo.home(family), "ARCHIVED")).containsExactly(r);
        Map<String, Object> again = columns(r);
        assertThat(again.get("deleted")).isEqualTo(true);
        assertThat(again.get("external_ref")).isNull();
        JsonNode recreated = ownersImport(ownersFile(), false);
        assertThat(total(recreated, "created")).isEqualTo(1);
        long r2 = ownersRecord(ROW);
        assertThat(r2).isNotEqualTo(r);
        assertThat(columns(r2).get("content_hash")).isEqualTo(fileHash);
    }

    // --- 6. Version restores of an imported record (D-1406) ---

    @Test
    void aVersionRestoreOfAnImportedPersonalEntry() throws IOException {
        withThePlace(ownersFile(), his(), false);
        long personal = personalLedger(owner);
        long entry = jdbc.sql("SELECT id FROM journal_entry WHERE ledger_id = ? AND external_ref = 'xls:15'")
                .param(personal).query(Long.class).single();
        int firstSeq = firstSeq("ENTRY", personal, entry);
        byte[] edited = edited(ownersFile(), "15", 1, "11.03.2024");
        JsonNode edit = withThePlace(edited, his(), false);
        assertThat(total(edit, "updated")).isEqualTo(1);
        assertThat(entryDate(entry)).isEqualTo("2024-03-11");

        versionRestore("ENTRY", entry, firstSeq);
        assertThat(entryDate(entry)).isEqualTo("2024-03-10");
        JsonNode dry = withThePlace(edited, his(), true);
        assertThat(sync(dry, "replanned")).containsExactly("15");
        JsonNode again = withThePlace(edited, his(), false);
        assertThat(sync(again, "replanned")).containsExactly("15");
        assertThat(total(again, "updated")).isEqualTo(1);
        assertThat(entryDate(entry)).isEqualTo("2024-03-11");

        versionRestore("ENTRY", entry, firstSeq);
        JsonNode first = withThePlace(ownersFile(), his(), false);
        assertThat(sync(first, "restamped")).containsExactly("15");
        assertThat(total(first, "updated")).isZero();
        assertThat(entryDate(entry)).isEqualTo("2024-03-10");
    }

    /** D-1416 for a version restore: the amount moves back with his payment, and the re-import is REPLANNED. */
    @Test
    void aVersionRestoreAfterAnAmountEdit() throws IOException {
        withThePlace(ownersFile(), his(), false);
        long r = ownersRecord(ROW);
        int firstSeq = importedSeq(r);
        List<String> paymentFirst = payment(r);
        JsonNode balancesFirst = balances();
        withThePlace(ownersAmountEditedFile(), his(), false);
        assertThat(amount(r)).isEqualTo(EDITED_AMOUNT);
        List<String> booksEdited = derived(ownerMember, r);
        JsonNode balancesEdited = balances();

        familyVersionRestore(r, firstSeq);
        assertThat(amount(r)).isEqualTo(FIRST_AMOUNT);
        assertThat(payment(r)).isEqualTo(paymentFirst);
        assertThat(balances()).isEqualTo(balancesFirst);
        assertThat(sideHash(r)).isEqualTo(RestoreService.RESTORED_IMPORT_HASH);

        JsonNode again = withThePlace(ownersAmountEditedFile(), his(), false);
        assertThat(sync(again, "replanned")).containsExactly(ROW);
        assertThat(sync(again, "appEdited")).isEmpty();
        assertThat(amount(r)).isEqualTo(EDITED_AMOUNT);
        assertThat(derived(ownerMember, r)).isEqualTo(booksEdited);
        assertThat(balances()).isEqualTo(balancesEdited);

        familyVersionRestore(r, firstSeq);
        JsonNode first = withThePlace(ownersFile(), his(), false);
        assertThat(sync(first, "restamped")).containsExactly(ROW);
        assertThat(sync(first, "appEdited")).isEmpty();
        assertThat(amount(r)).isEqualTo(FIRST_AMOUNT);
        assertThat(payment(r)).isEqualTo(paymentFirst);
    }

    @Test
    void aVersionRestoreOfAnImportedFamilyRecord() throws IOException {
        withThePlace(ownersFile(), his(), false);
        long r = ownersRecord(ROW);
        int firstSeq = importedSeq(r);
        String firstHash = (String) columns(r).get("content_hash");
        List<String> booksFirst = derived(ownerMember, r);
        withThePlace(ownersEditedFile(), his(), false);
        String editedHash = (String) columns(r).get("content_hash");
        // Every version is his (D-1386): the import's create holds the reference (D-1413), so no RECONCILE without an
        // actor follows (before D-1412, this restore was refused with FAMILY_CHANGED_BY_OTHER); its first is CREATE.
        assertThat(firstSeq).isEqualTo(1);
        assertThat(jdbc.sql("SELECT count(*) FROM record_version WHERE ledger_id = ? AND record_type = 'FAMILY_RECORD' "
                + "AND record_id = ? AND actor_member IS DISTINCT FROM ?").params(family, r, ownerMember)
                .query(Long.class).single()).isZero();

        JsonNode result = familyVersionRestore(r, firstSeq);
        assertThat(result.get("families").get(0).get("counts").get("RESTORED").asInt()).isEqualTo(1);
        assertThat(date(r)).isEqualTo(FIRST_DATE);
        Map<String, Object> restored = columns(r);
        assertThat(restored.get("content_hash")).isEqualTo(editedHash);
        assertThat(restored.get("imported_version")).isEqualTo(restored.get("version"));
        assertThat(derived(ownerMember, r)).isEqualTo(booksFirst);

        JsonNode again = withThePlace(ownersEditedFile(), his(), false);
        assertThat(sync(again, "replanned")).containsExactly(ROW);
        assertThat(date(r)).isEqualTo(EDITED_DATE);

        familyVersionRestore(r, firstSeq);
        JsonNode first = withThePlace(ownersFile(), his(), false);
        assertThat(sync(first, "restamped")).containsExactly(ROW);
        assertThat(total(first, "updated")).isZero();
        assertThat(columns(r).get("content_hash")).isEqualTo(firstHash);
        assertThat(derived(ownerMember, r)).isEqualTo(booksFirst);
    }

    /** A version restore returns an archived imported record: the marker hash, and the re-import restamps it. */
    @Test
    void aVersionRestoreReturnsAnArchivedImportedRecord() throws IOException {
        withThePlace(withoutRows(ownersFile(), Set.of(ROW)), his(), false);
        claim();
        long snapshot = snapshot();
        ownersImport(ownersFile(), false);
        long r = ownersRecord(ROW);
        int firstSeq = importedSeq(r);
        restore(snapshot);
        assertThat(columns(r).get("external_ref")).isNull();

        JsonNode result = familyVersionRestore(r, firstSeq);
        assertThat(result.get("families").get(0).get("counts").get("RETURNED").asInt()).isEqualTo(1);
        Map<String, Object> returned = columns(r);
        assertThat(returned.get("content_hash")).isEqualTo(RestoreService.RESTORED_IMPORT_HASH);
        assertThat(returned.get("imported_version")).isEqualTo(returned.get("version"));
        assertThat(returned.get("imported_by_member_id")).isEqualTo(ownerMember);
        JsonNode reimport = ownersImport(ownersFile(), false);
        assertThat(sync(reimport, "restamped")).containsExactly(ROW);
        assertThat(total(reimport, "created")).isZero();
        assertThat(ownersRecord(ROW)).isEqualTo(r);

        // Restoring its ARCHIVE version archives it again and frees the keys; the re-import makes it anew.
        int archiveSeq = jdbc.sql("SELECT max(seq) FROM record_version WHERE ledger_id = ? AND record_type = "
                + "'FAMILY_RECORD' AND record_id = ? AND op = 'ARCHIVE'").params(family, r).query(Integer.class).single();
        JsonNode archived = familyVersionRestore(r, archiveSeq);
        assertThat(archived.get("families").get(0).get("counts").get("ARCHIVED").asInt()).isEqualTo(1);
        assertThat(columns(r).get("external_ref")).isNull();
        assertThat(total(ownersImport(ownersFile(), false), "created")).isEqualTo(1);
        assertThat(ownersRecord(ROW)).isNotEqualTo(r);
    }

    // --- 7. Records imported before D-1413: restores to their CREATE version (D-1422, round e-3) ---

    @Autowired
    TransactionTemplate transaction;

    /**
     * The record as the image before D-1412 and D-1413 left it: the import created it (CREATE, cause IMPORT, the importer
     * and the batch) without its reference, then stamped the five import columns on the row without a version. Made by
     * the real import, then its CREATE version written back to that form: content without {@code externalRef} and its
     * canonical hash, with V19's immutability trigger disabled for that UPDATE only, as V26 does (the live row's five
     * columns are what the old stamp wrote: the reference, the file's hash, {@code imported_version} 0, the importer,
     * the time).
     */
    void asImportedBeforeD1413(long record) {
        String content = jdbc.sql("""
                SELECT (content - 'externalRef')::text FROM record_version
                WHERE ledger_id = ? AND record_type = 'FAMILY_RECORD' AND record_id = ? AND seq = 1
                  AND op = 'CREATE' AND cause = 'IMPORT' AND content->>'externalRef' IS NOT NULL""").params(family, record)
                .query(String.class).single();
        String text = Canonical.canonicalize(content);
        transaction.executeWithoutResult(status -> {
            jdbc.sql("ALTER TABLE record_version DISABLE TRIGGER record_version_immutable").update();
            jdbc.sql("""
                    UPDATE record_version SET content = CAST(? AS jsonb), content_hash = ?
                    WHERE ledger_id = ? AND record_type = 'FAMILY_RECORD' AND record_id = ? AND seq = 1""")
                    .params(text, Canonical.sha256(text), family, record).update();
            jdbc.sql("ALTER TABLE record_version ENABLE TRIGGER record_version_immutable").update();
        });
        assertThat(versions(record)).isEqualTo("1 CREATE IMPORT - " + ownerMember);
        assertThat(columns(record).get("external_ref")).isNotNull();
    }

    /** The record's versions: seq, op, cause, reference ("-" for none) and actor, in seq order. */
    String versions(long record) {
        return jdbc.sql("""
                SELECT string_agg(seq || ' ' || op || ' ' || cause || ' ' || coalesce(content->>'externalRef', '-')
                                  || ' ' || coalesce(actor_member::text, '-'), ', ' ORDER BY seq)
                FROM record_version WHERE ledger_id = ? AND record_type = 'FAMILY_RECORD' AND record_id = ?""")
                .params(family, record).query(String.class).single();
    }

    /** The seq of the version the record's latest RESTORE version was restored from. */
    int restoredFromSeq(long record) {
        return jdbc.sql("""
                SELECT t.seq FROM record_version v JOIN record_version t ON t.id = v.restored_from
                WHERE v.ledger_id = ? AND v.record_type = 'FAMILY_RECORD' AND v.record_id = ? AND v.op = 'RESTORE'
                ORDER BY v.seq DESC LIMIT 1""").params(family, record).query(Integer.class).single();
    }

    /** The family records whose date is row 3's first or edited date and amount its first: one, never a duplicate. */
    long rowThreeRecords() {
        return jdbc.sql("""
                SELECT count(*) FROM family_record WHERE ledger_id = ? AND deleted_at IS NULL
                AND record_date IN (DATE '2024-02-05', DATE '2024-02-06') AND abs(base_amount) IN (30.01, 40.02)""")
                .param(family).query(Long.class).single();
    }

    /**
     * D-1422 through a book restore: the snapshot's version of the record is the old import's CREATE (its drift came
     * after the snapshot's revision), so the restore keeps the record's current import columns; the re-imports are as
     * 15.7 says (REPLANNED, then RESTAMP), with his own side counted as untouched (D-1416), and no duplicate.
     */
    @Test
    void aBookRestoreToAnOldImportsCreateKeepsTheImportColumns() throws IOException {
        importedAndClaimed();
        long r = ownersRecord(ROW);
        asImportedBeforeD1413(r);
        long other = ownersRecord("2");
        Map<String, Object> first = columns(r);
        List<String> paymentFirst = payment(r);
        Map<String, List<String>> booksFirst = books(r);
        long snapshot = snapshot();
        long m = jdbc.sql("SELECT revision FROM snapshot_ledger WHERE snapshot_id = ? AND ledger_id = ?")
                .params(snapshot, family).query(Long.class).single();
        // Another change after the snapshot, so that r's drift has a revision after M (D-1422's case).
        catchUp(owner);
        int otherVersion = ok(get(owner, records() + other)).get("version").asInt();
        ok(patch(owner, records() + other + "?version=" + otherVersion, "{\"comment\": \"later\"}"));

        JsonNode edit = ownersImport(ownersAmountEditedFile(), false);
        assertThat(total(edit, "updated")).isEqualTo(1);
        // The drift (the old stamp's reference) is the importer's (D-1417, importDrift), after M; the edit follows.
        String ref = (String) first.get("external_ref");
        assertThat(versions(r)).isEqualTo("1 CREATE IMPORT - %d, 2 BASELINE IMPORT %s %d, 3 UPDATE IMPORT %s %d"
                .formatted(ownerMember, ref, ownerMember, ref, ownerMember));
        assertThat(jdbc.sql("SELECT revision FROM record_version WHERE ledger_id = ? AND record_type = 'FAMILY_RECORD' "
                + "AND record_id = ? AND seq = 2").params(family, r).query(Long.class).single()).isGreaterThan(m);
        Map<String, Object> edited = columns(r);

        Done done = restore(snapshot);
        assertThat(items(done.home(family), "RESTORED")).containsExactlyInAnyOrder(r, other);
        assertThat(restoredFromSeq(r)).isEqualTo(1);
        assertThat(amount(r)).isEqualTo(FIRST_AMOUNT);
        Map<String, Object> restored = columns(r);
        assertThat(restored.get("external_ref")).isEqualTo(ref);
        assertThat(restored.get("content_hash")).isEqualTo(edited.get("content_hash"));
        assertThat(restored.get("imported_by_member_id")).isEqualTo(ownerMember);
        assertThat(restored.get("imported_at")).isEqualTo(edited.get("imported_at"));
        assertThat(restored.get("imported_version")).isEqualTo(restored.get("version"));
        assertThat(payment(r)).isEqualTo(paymentFirst);
        assertThat(books(r)).isEqualTo(booksFirst);
        assertThat(sideHash(r)).isEqualTo(RestoreService.RESTORED_IMPORT_HASH);

        JsonNode dry = ownersImport(ownersAmountEditedFile(), true);
        assertThat(sync(dry, "replanned")).containsExactly(ROW);
        assertThat(sync(dry, "appEdited")).isEmpty();
        assertThat(total(dry, "created")).isZero();
        assertThat(columns(r)).isEqualTo(restored);
        JsonNode again = ownersImport(ownersAmountEditedFile(), false);
        assertThat(sync(again, "replanned")).containsExactly(ROW);
        assertThat(sync(again, "appEdited")).isEmpty();
        assertThat(total(again, "created")).isZero();
        assertThat(total(again, "conflicts")).isZero();
        assertThat(total(again, "updated")).isEqualTo(1);
        assertThat(ownersRecord(ROW)).isEqualTo(r);
        assertThat(rowThreeRecords()).isEqualTo(1);
        assertThat(amount(r)).isEqualTo(EDITED_AMOUNT);
        assertThat(columns(r).get("imported_version")).isEqualTo(columns(r).get("version"));

        // Restored again, the first file: RESTAMP; then the undo of that restore and the edited file: RESTAMP too.
        Done second = restore(snapshot);
        assertThat(restoredFromSeq(r)).isEqualTo(1);
        assertThat(columns(r).get("external_ref")).isEqualTo(ref);
        JsonNode dryFirst = ownersImport(ownersFile(), true);
        assertThat(sync(dryFirst, "restamped")).containsExactly(ROW);
        assertThat(total(dryFirst, "created")).isZero();
        JsonNode firstAgain = ownersImport(ownersFile(), false);
        assertThat(sync(firstAgain, "restamped")).containsExactly(ROW);
        assertThat(sync(firstAgain, "appEdited")).isEmpty();
        assertThat(total(firstAgain, "updated")).isZero();
        assertThat(total(firstAgain, "created")).isZero();
        assertThat(columns(r).get("content_hash")).isEqualTo(first.get("content_hash"));
        assertThat(rowThreeRecords()).isEqualTo(1);

        Done undo = restore(second.result().get("beforeSnapshotId").asLong());
        assertThat(items(undo.home(family), "RESTORED")).contains(r);
        assertThat(amount(r)).isEqualTo(EDITED_AMOUNT);
        Map<String, Object> undone = columns(r);
        assertThat(undone.get("external_ref")).isEqualTo(ref);
        assertThat(undone.get("imported_version")).isEqualTo(undone.get("version"));
        JsonNode afterUndo = ownersImport(ownersAmountEditedFile(), false);
        assertThat(total(afterUndo, "created")).isZero();
        assertThat(total(afterUndo, "conflicts")).isZero();
        assertThat(ownersRecord(ROW)).isEqualTo(r);
        assertThat(rowThreeRecords()).isEqualTo(1);
    }

    /**
     * D-1422 through a version restore: first while the record never drifted (its CREATE its only version), where the
     * target differs from the record only by the reference and is UNCHANGED, preview and write alike, nothing written;
     * then after an edit (the drift the importer's, D-1417), RESTORED with the import columns kept, the re-imports
     * REPLANNED and RESTAMP, no duplicate.
     */
    @Test
    void aVersionRestoreToAnOldImportsCreateKeepsTheImportColumns() throws IOException {
        withThePlace(ownersFile(), his(), false);
        long r = ownersRecord(ROW);
        asImportedBeforeD1413(r);
        String firstHash = (String) columns(r).get("content_hash");
        String ref = (String) columns(r).get("external_ref");

        catchUp(owner);
        String path = "/api/history/FAMILY_RECORD/" + r + "/versions/1";
        JsonNode preview = ok(post(owner, path + "/restore-preview", "{}"));
        assertThat(FamilyRestoreApplyApiTests.blockers(preview)).isEmpty();
        assertThat(preview.get("families").get(0).get("counts").get("UNCHANGED").asInt()).isEqualTo(1);
        assertThat(preview.get("families").get(0).get("counts").get("RESTORED").asInt()).isZero();
        String before = rowAndShares(r);
        JsonNode result = ok(post(owner, path + "/restore", FamilyRestoreApplyApiTests.at(preview)));
        // The write agrees: nothing of the record written (the run's answer lists no budget write).
        assertThat(result.get("families")).isNull();
        assertThat(rowAndShares(r)).isEqualTo(before);
        assertThat(versions(r)).isEqualTo("1 CREATE IMPORT - " + ownerMember);

        withThePlace(ownersEditedFile(), his(), false);
        String editedHash = (String) columns(r).get("content_hash");
        assertThat(versions(r)).isEqualTo("1 CREATE IMPORT - %d, 2 BASELINE IMPORT %s %d, 3 UPDATE IMPORT %s %d"
                .formatted(ownerMember, ref, ownerMember, ref, ownerMember));

        JsonNode restore = familyVersionRestore(r, 1);
        assertThat(restore.get("families").get(0).get("counts").get("RESTORED").asInt()).isEqualTo(1);
        assertThat(date(r)).isEqualTo(FIRST_DATE);
        Map<String, Object> restored = columns(r);
        assertThat(restored.get("external_ref")).isEqualTo(ref);
        assertThat(restored.get("content_hash")).isEqualTo(editedHash);
        assertThat(restored.get("imported_by_member_id")).isEqualTo(ownerMember);
        assertThat(restored.get("imported_version")).isEqualTo(restored.get("version"));
        assertThat(versions(r)).endsWith("4 RESTORE RESTORE %s %d".formatted(ref, ownerMember));

        JsonNode dry = withThePlace(ownersEditedFile(), his(), true);
        assertThat(sync(dry, "replanned")).containsExactly(ROW);
        assertThat(total(dry, "created")).isZero();
        JsonNode again = withThePlace(ownersEditedFile(), his(), false);
        assertThat(sync(again, "replanned")).containsExactly(ROW);
        assertThat(total(again, "created")).isZero();
        assertThat(ownersRecord(ROW)).isEqualTo(r);
        assertThat(rowThreeRecords()).isEqualTo(1);
        assertThat(date(r)).isEqualTo(EDITED_DATE);

        familyVersionRestore(r, 1);
        JsonNode dryFirst = withThePlace(ownersFile(), his(), true);
        assertThat(sync(dryFirst, "restamped")).containsExactly(ROW);
        assertThat(total(dryFirst, "created")).isZero();
        JsonNode first = withThePlace(ownersFile(), his(), false);
        assertThat(sync(first, "restamped")).containsExactly(ROW);
        assertThat(total(first, "updated")).isZero();
        assertThat(total(first, "created")).isZero();
        assertThat(columns(r).get("content_hash")).isEqualTo(firstHash);
        assertThat(ownersRecord(ROW)).isEqualTo(r);
        assertThat(rowThreeRecords()).isEqualTo(1);
    }

    /**
     * D-1422 for a record deleted in the app (DELETED keeps its keys, D-1324): its version restore to the old CREATE
     * returns it with its import columns kept, and the re-import of the first file finds it as imported.
     */
    @Test
    void aDeletedOldImportReturnedToItsCreateKeepsTheImportColumns() throws IOException {
        withThePlace(ownersFile(), his(), false);
        long r = ownersRecord(ROW);
        asImportedBeforeD1413(r);
        Map<String, Object> first = columns(r);
        catchUp(owner);
        int version = ok(get(owner, records() + r)).get("version").asInt();
        assertThat(delete(owner, records() + r + "?version=" + version)).hasStatus2xxSuccessful();
        assertThat(columns(r).get("external_ref")).isEqualTo(first.get("external_ref"));

        JsonNode result = familyVersionRestore(r, 1);
        assertThat(result.get("families").get(0).get("counts").get("RETURNED").asInt()).isEqualTo(1);
        Map<String, Object> returned = columns(r);
        assertThat(returned.get("deleted")).isEqualTo(false);
        assertThat(returned.get("external_ref")).isEqualTo(first.get("external_ref"));
        assertThat(returned.get("content_hash")).isEqualTo(first.get("content_hash"));
        assertThat(returned.get("imported_at")).isEqualTo(first.get("imported_at"));
        assertThat(returned.get("imported_version")).isEqualTo(returned.get("version"));
        JsonNode again = withThePlace(ownersFile(), his(), false);
        assertThat(total(again, "created")).isZero();
        assertThat(total(again, "conflicts")).isZero();
        assertThat(ownersRecord(ROW)).isEqualTo(r);
        assertThat(rowThreeRecords()).isEqualTo(1);
    }

    /** D-1425: the five columns of a record returned with its earlier reference: the restore marker, by the restorer. */
    void returnedWithTheMarker(long r, String ref) {
        Map<String, Object> returned = columns(r);
        assertThat(returned.get("deleted")).isEqualTo(false);
        assertThat(returned.get("external_ref")).isEqualTo(ref);
        assertThat(returned.get("content_hash")).isEqualTo(RestoreService.RESTORED_IMPORT_HASH);
        assertThat(returned.get("imported_by_member_id")).isEqualTo(ownerMember);
        assertThat(returned.get("imported_at")).isNotNull();
        assertThat(returned.get("imported_version")).isEqualTo(returned.get("version"));
        // His payment, removed by the archive, isn't made again by the return: "paid later" (D-1312, D-1365); his side
        // counts as untouched since import (D-1416, D-1433): the archive restamped it with the marker.
        assertThat(payment(r)).isEmpty();
        assertThat(sideHash(r)).isEqualTo(RestoreService.RESTORED_IMPORT_HASH);
    }

    /**
     * D-1425, D-1433: the re-import after the return, committed with its check passing, no duplicate, his side written
     * again (D-337's WRITE). With the first file: the record RESTAMP, his payment as the file maps it. With the
     * amount-edited file (another side for the row): EDITED (the marker isn't the file's hash, 15.7), the record and his
     * payment as that file has them.
     */
    void reImportFindsTheReturnedRecord(long r, boolean changed) throws IOException {
        byte[] file = changed ? ownersAmountEditedFile() : ownersFile();
        JsonNode dry = ownersImport(file, true);
        // The marker is no file's hash: an equal row is RESTAMP, a differing one EDITED (15.7), both written over.
        assertThat(sync(dry, "restamped")).isEqualTo(changed ? List.of() : List.of(ROW));
        assertThat(sync(dry, "replanned")).isEmpty();
        assertThat(sync(dry, "appEdited")).isEmpty();
        assertThat(total(dry, "created")).isZero();
        assertThat(total(dry, "updated")).isEqualTo(1);
        JsonNode again = ownersImport(file, false);
        assertThat(sync(again, "restamped")).isEqualTo(changed ? List.of() : List.of(ROW));
        assertThat(sync(again, "replanned")).isEmpty();
        assertThat(total(again, "updated")).isEqualTo(1);
        assertThat(sync(again, "appEdited")).isEmpty();
        assertThat(total(again, "created")).isZero();
        assertThat(total(again, "conflicts")).isZero();
        assertThat(again.get("reconciliation").get("passed").asBoolean()).isTrue();
        assertThat(again.get("reconciliation").get("failures")).isEmpty();
        assertThat(payment(r)).singleElement().asString().endsWith(changed ? " -40.0200" : " -30.0100");
        assertThat(amount(r)).isEqualTo(changed ? EDITED_AMOUNT : FIRST_AMOUNT);
        assertThat(sideHash(r)).isNotEqualTo(RestoreService.RESTORED_IMPORT_HASH);
        assertThat(ownersRecord(ROW)).isEqualTo(r);
        assertThat(rowThreeRecords()).isEqualTo(1);
        Map<String, Object> stamped = columns(r);
        assertThat(stamped.get("external_ref")).isNotNull();
        assertThat(stamped.get("content_hash")).isNotEqualTo(RestoreService.RESTORED_IMPORT_HASH);
        assertThat(total(ownersImport(file, true), "updated")).isZero();
    }

    /**
     * D-1425 (confirmed by Sergey) through a version restore: an old import's record archived by a restore (D-1324: its
     * five columns NULL) and restored to its old CREATE returns with the reference of its own earlier version and the
     * restore marker; the re-import (its check passing) restamps it, no second record.
     */
    @Test
    void anArchivedOldImportVersionRestoredToItsCreateGetsItsReferenceBack() throws IOException {
        withThePlace(withoutRows(ownersFile(), Set.of(ROW)), his(), false);
        claim();
        long snapshot = snapshot();
        ownersImport(ownersFile(), false);
        long r = ownersRecord(ROW);
        String ref = (String) columns(r).get("external_ref");
        asImportedBeforeD1413(r);
        restore(snapshot);
        assertThat(columns(r).get("external_ref")).isNull();

        catchUp(owner);
        String path = "/api/history/FAMILY_RECORD/" + r + "/versions/1";
        JsonNode preview = ok(post(owner, path + "/restore-preview", "{}"));
        assertThat(FamilyRestoreApplyApiTests.blockers(preview)).isEmpty();
        assertThat(preview.get("families").get(0).get("counts").get("RETURNED").asInt()).isEqualTo(1);
        JsonNode result = ok(post(owner, path + "/restore", FamilyRestoreApplyApiTests.at(preview)));
        assertThat(result.get("families").get(0).get("counts")).isEqualTo(preview.get("families").get(0)
                .get("counts"));
        assertThat(restoredFromSeq(r)).isEqualTo(1);
        returnedWithTheMarker(r, ref);
        reImportFindsTheReturnedRecord(r, false);
    }

    /** D-1425 through a book restore: the snapshot's version of the archived record is its old CREATE. */
    @Test
    void anArchivedOldImportBookRestoredToItsCreateGetsItsReferenceBack() throws IOException {
        withThePlace(withoutRows(ownersFile(), Set.of(ROW)), his(), false);
        claim();
        long before = snapshot();
        ownersImport(ownersFile(), false);
        long r = ownersRecord(ROW);
        String ref = (String) columns(r).get("external_ref");
        asImportedBeforeD1413(r);
        long withIt = snapshot();
        // Another change after it, so that the archive's drift version comes after its revision.
        long other = ownersRecord("2");
        catchUp(owner);
        int otherVersion = ok(get(owner, records() + other)).get("version").asInt();
        ok(patch(owner, records() + other + "?version=" + otherVersion, "{\"comment\": \"later\"}"));
        assertThat(items(restore(before).home(family), "ARCHIVED")).containsExactly(r);
        assertThat(columns(r).get("external_ref")).isNull();

        Done done = restore(withIt);
        assertThat(items(done.home(family), "RETURNED")).containsExactly(r);
        assertThat(restoredFromSeq(r)).isEqualTo(1);
        returnedWithTheMarker(r, ref);
        reImportFindsTheReturnedRecord(r, true);
    }

    /**
     * D-1425 when a re-import made the record again: the earlier reference is the new record's now, so the restore is
     * refused with KEY_COLLISION, preview and write alike, nothing written.
     */
    @Test
    void anArchivedOldImportWhoseReferenceIsHeldAgainMeetsKeyCollision() throws IOException {
        withThePlace(withoutRows(ownersFile(), Set.of(ROW)), his(), false);
        claim();
        long snapshot = snapshot();
        ownersImport(ownersFile(), false);
        long r1 = ownersRecord(ROW);
        asImportedBeforeD1413(r1);
        restore(snapshot);
        assertThat(total(ownersImport(ownersFile(), false), "created")).isEqualTo(1);
        long r2 = ownersRecord(ROW);
        assertThat(r2).isNotEqualTo(r1);

        catchUp(owner);
        String path = "/api/history/FAMILY_RECORD/" + r1 + "/versions/1";
        JsonNode preview = ok(post(owner, path + "/restore-preview", "{}"));
        assertThat(FamilyRestoreApplyApiTests.blockers(preview)).containsExactly("KEY_COLLISION: family record " + r1
                + " has the same unique key as family record " + r2);
        String rows = rowAndShares(r1) + rowAndShares(r2);
        long familyRevision = revision(family);
        JsonNode refused = body(post(owner, path + "/restore", FamilyRestoreApplyApiTests.at(preview)),
                HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(FamilyRestoreApplyApiTests.blockers(refused))
                .isEqualTo(FamilyRestoreApplyApiTests.blockers(preview));
        assertThat(rowAndShares(r1) + rowAndShares(r2)).isEqualTo(rows);
        assertThat(revision(family)).isEqualTo(familyRevision);
    }

    /**
     * D-1433 without a return: a restore archives an imported record (its keys freed, D-1324, and his side restamped);
     * the re-import makes the row anew (NEW) with his payment, and its check passes; the archived record stays.
     */
    @Test
    void anArchivedImportedRecordsRowIsNewWithItsPayment() throws IOException {
        withThePlace(withoutRows(ownersFile(), Set.of(ROW)), his(), false);
        claim();
        long snapshot = snapshot();
        ownersImport(ownersFile(), false);
        long r = ownersRecord(ROW);
        restore(snapshot);
        assertThat(sideHash(r)).isEqualTo(RestoreService.RESTORED_IMPORT_HASH);
        JsonNode again = ownersImport(ownersFile(), false);
        assertThat(total(again, "created")).isEqualTo(1);
        assertThat(total(again, "conflicts")).isZero();
        assertThat(sync(again, "appEdited")).isEmpty();
        assertThat(again.get("reconciliation").get("passed").asBoolean()).isTrue();
        long r2 = ownersRecord(ROW);
        assertThat(r2).isNotEqualTo(r);
        assertThat(payment(r2)).singleElement().asString().endsWith(" -30.0100");
        assertThat(payment(r)).isEmpty();
        assertThat(columns(r).get("deleted")).isEqualTo(true);
        assertThat(rowThreeRecords()).isEqualTo(1);
    }

    /**
     * D-1433 with a DELETED outcome: the record deleted in the app at the snapshot, returned by a version restore, then
     * deleted again by the snapshot's restore (DELETED keeps its keys, D-1324); the re-import: a conflict, no duplicate.
     */
    @Test
    void aRestoresDeletedOutcomeThenTheReImport() throws IOException {
        withThePlace(ownersFile(), his(), false);
        long r = ownersRecord(ROW);
        catchUp(owner);
        int version = ok(get(owner, records() + r)).get("version").asInt();
        assertThat(delete(owner, records() + r + "?version=" + version)).hasStatus2xxSuccessful();
        long deleted = snapshot();
        familyVersionRestore(r, 1);
        assertThat(columns(r).get("deleted")).isEqualTo(false);
        Done done = restore(deleted);
        assertThat(items(done.home(family), "DELETED")).containsExactly(r);
        Map<String, Object> keys = columns(r);
        assertThat(keys.get("external_ref")).isNotNull();
        catchUp(owner);
        JsonNode again = ok(upload(owner, "owner", ownersFile(), seatRows(his()), seat, null, "false"));
        // A DELETED outcome stays a deletion for every import (D-1324): the row is a conflict, nothing is created, and
        // the reconciliation, finding the books without the expense the file holds, refuses the commit as before.
        assertThat(again.get("outcome").asText()).isEqualTo("ABORTED");
        assertThat(again.get("refusedFor").get(0).asText()).isEqualTo("CHECK_FAILED");
        assertThat(again.get("conflicts").findValuesAsText("reason"))
                .containsExactly("deleted in the app after its import");
        assertThat(total(again, "created")).isZero();
        assertThat(ownersRecord(ROW)).isEqualTo(r);
        assertThat(columns(r).get("deleted")).isEqualTo(true);
    }

    /**
     * D-1426: a personal entry has no such target. The import has written its reference in the entry's own INSERT since
     * the first versions (EntryService.createImported, V19's commit), so its CREATE version holds it.
     */
    @Test
    void anImportedPersonalEntrysCreateHoldsItsReference() throws IOException {
        withThePlace(ownersFile(), his(), false);
        long personal = personalLedger(owner);
        assertThat(jdbc.sql("""
                SELECT count(*) FROM record_version WHERE ledger_id = ? AND record_type = 'ENTRY' AND op = 'CREATE'
                AND cause = 'IMPORT'""").param(personal).query(Long.class).single()).isPositive();
        assertThat(jdbc.sql("""
                SELECT count(*) FROM record_version WHERE ledger_id = ? AND record_type = 'ENTRY' AND op = 'CREATE'
                AND cause = 'IMPORT' AND content->>'externalRef' IS NULL""").param(personal).query(Long.class)
                .single()).isZero();
    }

    /**
     * D-1416 with "paid later" (D-1312): a record he deleted in the app comes back by a book restore without his
     * payment (no entry: paid later). His side is compared the same way: before the write the app holds none of it,
     * which isn't what his import left, so the side counts as changed in the app and isn't restamped.
     */
    @Test
    void aPaidLaterSideIsComparedAsAnyOther() throws IOException {
        withThePlace(ownersFile(), his(), false);
        long r = ownersRecord(ROW);
        String side = sideHash(r);
        assertThat(payment(r)).isNotEmpty();
        long snapshot = snapshot();
        catchUp(owner);
        int version = ok(get(owner, records() + r)).get("version").asInt();
        assertThat(delete(owner, records() + r + "?version=" + version)).hasStatus2xxSuccessful();
        assertThat(payment(r)).isEmpty();

        Done done = restore(snapshot);
        assertThat(items(done.home(family), "RETURNED")).containsExactly(r);
        assertThat(done.home(family).get("paymentLater").asInt()).isEqualTo(1);
        assertThat(payment(r)).isEmpty();
        assertThat(sideHash(r)).isEqualTo(side);
        JsonNode dry = withThePlace(ownersFile(), his(), true);
        // The re-import lists his side as changed in the app (D-339, D-1419) and leaves it; no record is created.
        assertThat(sync(dry, "appEdited")).containsExactly(ROW);
        assertThat(sync(dry, "replanned")).isEmpty();
        assertThat(sync(dry, "restamped")).isEmpty();
        assertThat(total(dry, "created")).isZero();
        assertThat(total(dry, "conflicts")).isZero();
    }

    String entryDate(long entry) {
        return jdbc.sql("SELECT entry_date::text FROM journal_entry WHERE id = ?").param(entry).query(String.class)
                .single();
    }

    void versionRestore(String type, long id, int seq) throws IOException {
        catchUp(owner);
        String path = "/api/history/" + type + "/" + id + "/versions/" + seq;
        JsonNode preview = ok(post(owner, path + "/restore-preview", "{}"));
        assertThat(FamilyRestoreApplyApiTests.blockers(preview)).isEmpty();
        ok(post(owner, path + "/restore", "{\"atRevision\": " + preview.get("atRevision").asLong() + "}"));
    }

    JsonNode familyVersionRestore(long record, int seq) throws IOException {
        catchUp(owner);
        String path = "/api/history/FAMILY_RECORD/" + record + "/versions/" + seq;
        JsonNode preview = ok(post(owner, path + "/restore-preview", "{}"));
        assertThat(FamilyRestoreApplyApiTests.blockers(preview)).isEmpty();
        return ok(post(owner, path + "/restore", FamilyRestoreApplyApiTests.at(preview)));
    }
}
