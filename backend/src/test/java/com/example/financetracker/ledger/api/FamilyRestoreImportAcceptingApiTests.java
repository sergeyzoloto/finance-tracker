package com.example.financetracker.ledger.api;

import static com.example.financetracker.ledger.importer.ImportFixtures.edited;
import static com.example.financetracker.ledger.importer.ImportFixtures.withoutRows;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.example.financetracker.ledger.family.FamilyAcceptanceSwitch;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;

/**
 * {@link FamilyRestoreImportApiTests} with acceptance on (D-1321, D-1407): every import and restore is the owner's,
 * caught up first; the partner accepts before the books are compared. And the re-import once before the partner's
 * Accept of the restore and once after it.
 */
@TestPropertySource(properties = FamilyAcceptanceSwitch.PROPERTY + "=true")
class FamilyRestoreImportAcceptingApiTests extends FamilyRestoreImportApiTests {

    @Override
    void catchUp(String user) throws IOException {
        ok(post(user, "/api/family-ledgers/" + family + "/accept", "{}"));
    }

    @Override
    boolean accepting() {
        return true;
    }

    List<Long> pending(String user) throws IOException {
        JsonNode pending = ok(get(user, "/api/family-ledgers/" + family + "/pending"));
        return java.util.stream.StreamSupport.stream(pending.get("recordIds").spliterator(), false)
                .map(JsonNode::asLong).toList();
    }

    JsonNode latestNotification(String user) throws IOException {
        return ok(get(user, "/api/notifications")).get("content").get(0);
    }

    /** D-1407: the re-import before the partner's Accept of the restore, and after it. */
    @Test
    void theReImportBeforeAndAfterTheOthersAccept() throws IOException {
        importedAndClaimed();
        long r = ownersRecord(ROW);
        long partnerMember = partnerMember();
        List<String> partnersFirst = derived(partnerMember, r);
        long snapshot = snapshot();
        ownersImport(ownersEditedFile(), false);
        ok(post(partner, "/api/family-ledgers/" + family + "/accept", "{}"));
        List<String> partnersEdited = derived(partnerMember, r);
        assertThat(partnersEdited).isNotEqualTo(partnersFirst);

        // Before: the restore is pending for him, with its note; the owner's re-import is REPLANNED all the same.
        restore(snapshot);
        assertThat(pending(partner)).containsExactly(r);
        assertThat(pending(owner)).isEmpty();
        JsonNode note = latestNotification(partner);
        assertThat(note.get("kind").asText()).isEqualTo("FAMILY_RESTORED");
        assertThat(note.get("read").asBoolean()).isFalse();
        assertThat(derived(partnerMember, r)).isEqualTo(partnersEdited);
        assertThat(derived(ownerMember, r)).isNotEmpty();
        JsonNode before = ownersImport(ownersEditedFile(), false);
        assertThat(sync(before, "replanned")).containsExactly(ROW);
        assertThat(date(r)).isEqualTo(EDITED_DATE);
        assertThat(pending(partner)).containsExactly(r);
        assertThat(pending(owner)).isEmpty();
        // His Accept posts the record as it is now (the edited file's), and reads the note.
        ok(post(partner, "/api/family-ledgers/" + family + "/accept", "{}"));
        assertThat(pending(partner)).isEmpty();
        assertThat(derived(partnerMember, r)).isEqualTo(partnersEdited);
        assertThat(ok(get(partner, "/api/notifications")).get("content").findValuesAsText("kind"))
                .contains("FAMILY_RESTORED");
        assertThat(jdbc.sql("""
                SELECT count(*) FROM notification WHERE ledger_id = ? AND recipient_member_id = ?
                AND kind = 'FAMILY_RESTORED' AND read_at IS NULL""").params(family, partnerMember)
                .query(Long.class).single()).isZero();

        // After: the restore again, his Accept, then the re-import.
        restore(snapshot);
        assertThat(pending(partner)).containsExactly(r);
        ok(post(partner, "/api/family-ledgers/" + family + "/accept", "{}"));
        assertThat(pending(partner)).isEmpty();
        assertThat(derived(partnerMember, r)).isEqualTo(partnersFirst);
        JsonNode after = ownersImport(ownersEditedFile(), false);
        assertThat(sync(after, "replanned")).containsExactly(ROW);
        assertThat(pending(partner)).containsExactly(r);
        assertThat(pending(owner)).isEmpty();
        ok(post(partner, "/api/family-ledgers/" + family + "/accept", "{}"));
        assertThat(derived(partnerMember, r)).isEqualTo(partnersEdited);
    }

    /**
     * D-1422 with D-1407: a version restore of a record imported before D-1413 to its CREATE; the re-import of the edited
     * file is REPLANNED before the partner's Accept of the restore and after it, with no second record.
     */
    @Test
    void anOldImportsCreateRestoredAndReImportedBeforeAndAfterTheOthersAccept() throws IOException {
        importedAndClaimed();
        long r = ownersRecord(ROW);
        asImportedBeforeD1413(r);
        String ref = (String) columns(r).get("external_ref");
        ownersImport(ownersEditedFile(), false);
        ok(post(partner, "/api/family-ledgers/" + family + "/accept", "{}"));

        // Before: the restore is pending for him; the re-import is REPLANNED all the same.
        familyVersionRestore(r, 1);
        assertThat(columns(r).get("external_ref")).isEqualTo(ref);
        assertThat(pending(partner)).containsExactly(r);
        JsonNode before = ownersImport(ownersEditedFile(), false);
        assertThat(sync(before, "replanned")).containsExactly(ROW);
        assertThat(total(before, "created")).isZero();
        assertThat(ownersRecord(ROW)).isEqualTo(r);
        ok(post(partner, "/api/family-ledgers/" + family + "/accept", "{}"));

        // After: the restore again, his Accept, then the re-import.
        familyVersionRestore(r, 1);
        ok(post(partner, "/api/family-ledgers/" + family + "/accept", "{}"));
        assertThat(pending(partner)).isEmpty();
        assertThat(columns(r).get("external_ref")).isEqualTo(ref);
        JsonNode after = ownersImport(ownersEditedFile(), false);
        assertThat(sync(after, "replanned")).containsExactly(ROW);
        assertThat(total(after, "created")).isZero();
        assertThat(ownersRecord(ROW)).isEqualTo(r);
        assertThat(rowThreeRecords()).isEqualTo(1);
    }

    /**
     * HIST-5 part c, D-1459: a family snapshot's restore by the partner brings the owner's imported row back with its
     * import reference, counted as untouched since its import, so the owner's next import of the edited file applies
     * it again (D-1219: Excel is the source), and of the first file only restamps it.
     */
    @Test
    void aFamilySnapshotsRestoreKeepsExcelTheSource() throws IOException {
        importedAndClaimed();
        long r = ownersRecord(ROW);
        Map<String, Object> first = columns(r);
        Map<String, List<String>> booksFirst = books(r);
        catchUp(partner);
        String budget = "/api/family-ledgers/" + family;
        long snapshot = body(post(partner, budget + "/snapshots", "{\"name\": \"Before the edit\"}"),
                HttpStatus.CREATED).get("id").asLong();
        ownersImport(ownersEditedFile(), false);
        assertThat(date(r)).isEqualTo(EDITED_DATE);

        catchUp(partner);
        JsonNode preview = ok(post(partner, budget + "/snapshots/" + snapshot + "/restore-preview", "{}"));
        assertThat(preview.get("blockers")).isEmpty();
        ok(post(partner, budget + "/snapshots/" + snapshot + "/restore",
                "{\"atRevision\": " + preview.get("revision").asLong() + "}"));
        assertThat(pending(owner)).containsExactly(r);
        assertThat(date(r)).isEqualTo(FIRST_DATE);
        Map<String, Object> restored = columns(r);
        assertThat(restored.get("external_ref")).isEqualTo(first.get("external_ref"));
        assertThat(restored.get("imported_version")).isEqualTo(restored.get("version"));
        assertThat(books(r)).isEqualTo(booksFirst);

        JsonNode again = ownersImport(ownersEditedFile(), false);
        assertThat(sync(again, "replanned")).containsExactly(ROW);
        assertThat(total(again, "created")).isZero();
        assertThat(total(again, "conflicts")).isZero();
        assertThat(date(r)).isEqualTo(EDITED_DATE);
        assertThat(ownersRecord(ROW)).isEqualTo(r);
        everyLedgerIsWholeAfterTheImports();
    }

    /** The owner's family expense of 10 January 2024 (20.01 EUR), the month's first import. */
    static final String JANUARY_ROW = "2";

    private long beforeImportSnapshots() {
        return jdbc.sql("SELECT count(*) FROM snapshot WHERE ledger_id = ? AND kind = 'BEFORE_IMPORT'")
                .param(family).query(Long.class).single();
    }

    /** The partner's import of his own file (D-175), without the two rows it refuses, committed. */
    private JsonNode partnersImport() throws IOException {
        catchUp(partner);
        JsonNode report = ok(memberImport(withoutRows(his(), Set.of("111", "112")), null, "false"));
        assertThat(report.get("errors")).as("errors").isEmpty();
        assertThat(report.get("outcome").asText()).isEqualTo("COMMITTED");
        return report;
    }

    private static void changesNothing(JsonNode report) {
        assertThat(total(report, "created")).isZero();
        assertThat(total(report, "updated")).isZero();
        assertThat(total(report, "conflicts")).isZero();
        assertThat(sync(report, "replanned")).isEmpty();
        assertThat(sync(report, "restamped")).isEmpty();
        assertThat(report.get("reconciliation").get("passed").asBoolean()).isTrue();
    }

    /**
     * HIST-5d, item 3b (D-1459, D-1219): after the partner restores a family snapshot over the owner's January import
     * (the monthly import moved row 2 by a day), both members import their files: the restored row is untouched since
     * its import, so the owner's file only restamps it, the partner's import changes nothing; the same files again
     * change nothing and take no new BEFORE_IMPORT snapshot.
     */
    @Test
    void afterAFamilySnapshotsRestoreBothMembersImportsAreRightAndIdempotent() throws IOException {
        importedAndClaimed();
        partnersImport();
        long r = ownersRecord(JANUARY_ROW);
        Map<String, Object> first = columns(r);
        assertThat(date(r)).isEqualTo("2024-01-10");
        Map<String, List<String>> booksFirst = books(r);
        String budget = "/api/family-ledgers/" + family;
        catchUp(partner);
        long snapshot = body(post(partner, budget + "/snapshots", "{\"name\": \"Start of January\"}"),
                HttpStatus.CREATED).get("id").asLong();
        byte[] edited = edited(ownersFile(), JANUARY_ROW, 1, "11.01.2024");
        assertThat(total(ownersImport(edited, false), "updated")).isEqualTo(1);
        assertThat(date(r)).isEqualTo("2024-01-11");

        catchUp(partner);
        JsonNode preview = ok(post(partner, budget + "/snapshots/" + snapshot + "/restore-preview", "{}"));
        assertThat(preview.get("blockers")).isEmpty();
        ok(post(partner, budget + "/snapshots/" + snapshot + "/restore",
                "{\"atRevision\": " + preview.get("revision").asLong() + "}"));
        assertThat(date(r)).isEqualTo("2024-01-10");
        Map<String, Object> restored = columns(r);
        assertThat(restored.get("external_ref")).isEqualTo(first.get("external_ref"));
        assertThat(restored.get("imported_version")).isEqualTo(restored.get("version"));
        assertThat(books(r)).isEqualTo(booksFirst);

        // The partner's import first, then the owner's of his first file: only the restamp of the restored row.
        changesNothing(partnersImport());
        JsonNode owners = ownersImport(ownersFile(), false);
        assertThat(sync(owners, "restamped")).containsExactly(JANUARY_ROW);
        assertThat(sync(owners, "replanned")).isEmpty();
        assertThat(total(owners, "updated")).isZero();
        assertThat(total(owners, "created")).isZero();
        assertThat(total(owners, "conflicts")).isZero();
        assertThat(columns(r).get("content_hash")).isEqualTo(first.get("content_hash"));
        assertThat(date(r)).isEqualTo("2024-01-10");
        assertThat(ownersRecord(JANUARY_ROW)).isEqualTo(r);
        assertThat(books(r)).isEqualTo(booksFirst);

        // The same files again: nothing changes, no revision and no BEFORE_IMPORT snapshot.
        long snapshots = beforeImportSnapshots();
        long revision = revision(family);
        Map<String, Object> now = columns(r);
        changesNothing(partnersImport());
        changesNothing(ownersImport(ownersFile(), false));
        assertThat(beforeImportSnapshots()).isEqualTo(snapshots);
        assertThat(revision(family)).isEqualTo(revision);
        assertThat(columns(r)).isEqualTo(now);
        assertThat(books(r)).isEqualTo(booksFirst);
        everyLedgerIsWholeAfterTheImports();
    }

    private void everyLedgerIsWholeAfterTheImports() throws IOException {
        catchUp(owner);
        catchUp(partner);
        checkHistory(family);
    }
}
