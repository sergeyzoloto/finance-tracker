package com.example.financetracker.ledger.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import com.example.financetracker.Answers;
import com.example.financetracker.ledger.NotFoundException;
import com.example.financetracker.ledger.access.LedgerAccess;
import com.example.financetracker.ledger.access.LedgerScope;
import com.example.financetracker.ledger.family.FamilyImportSync;
import com.example.financetracker.ledger.family.ImportSync;
import com.example.financetracker.ledger.family.ImportSync.Known;
import com.example.financetracker.ledger.family.ImportSync.Outcome;
import com.example.financetracker.ledger.history.Cause;
import com.example.financetracker.ledger.history.HistoryContext;
import com.example.financetracker.ledger.history.HistoryService;
import com.example.financetracker.ledger.history.RecordType;
import com.example.financetracker.ledger.history.RestoreService;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The import's sync fields on family records (F8d; D-48, D-86; V13): the reference of a row of the source, its content
 * hash, the record's version as the import left it and the member who imported it. There is no endpoint (D3b's import
 * calls the service), so the tests call it as the import would, in a transaction, as a member, and the records are made
 * and changed through the API as a member makes and changes them.
 */
class FamilyImportSyncApiTests extends FamilyApiTest {

    @Autowired
    private FamilyImportSync sync;

    @Autowired
    private LedgerAccess access;

    @Autowired
    private TransactionTemplate transaction;

    private LedgerScope as(String user) {
        return access.member(user, family);
    }

    @Autowired
    private HistoryService history;

    /**
     * As the import stamps: in its transaction and its history frame (cause IMPORT, the importer as the actor), with the
     * family ledger's row locked first (D-1234). A record made in the app that has no reference yet first gets it as the
     * import's create gives it (D-1413): the five columns in one write, versioned as the importer's.
     */
    private void stamp(String user, long record, String reference, String hash) {
        try (HistoryContext.Frame frame = HistoryContext.open(Cause.IMPORT, user)) {
            transaction.executeWithoutResult(status -> {
                history.lockLedger(family);
                LedgerScope scope = as(user);
                int given = jdbc.sql("""
                        UPDATE family_record
                        SET external_ref = ?, content_hash = ?, imported_version = version,
                            imported_by_member_id = ?, imported_at = now()
                        WHERE id = ? AND ledger_id = ? AND external_ref IS NULL""")
                        .params(reference, hash, scope.memberId(), record, family).update();
                if (given == 1) {
                    history.changed(family, RecordType.FAMILY_RECORD, record);
                } else {
                    sync.stamp(scope, record, reference, hash);
                }
            });
        }
    }

    private Known known(String user, String reference) {
        return sync.known(as(user), List.of(reference)).get(reference);
    }

    private long newRecord(String amount) throws IOException {
        return created(post(alice, uri + "/records", expense("2026-09-10", groceries, amount, kid, ""))).get("id")
                .asLong();
    }

    /** A row of the source is new, then unchanged, then edited and written over, as its ID never changes (D-86). */
    @Test
    void anEditedRowIsRecognisedByItsPermanentIdAndWrittenOverWhenNobodyChangedItInTheApp() throws IOException {
        String reference = "xls:export-2026-10-01:1042";
        String hash = ImportSync.contentHash("2026-09-10", "GROCERIES", "12.50", "EUR");
        assertThat(ImportSync.recognise(known(bob, reference), hash)).isEqualTo(Outcome.NEW);

        long record = newRecord("12.50");
        stamp(bob, record, reference, hash);
        Known imported = known(alice, reference);
        assertThat(imported.recordId()).isEqualTo(record);
        assertThat(imported.contentHash()).isEqualTo(hash);
        assertThat(imported.importedVersion()).isEqualTo(imported.version()).isZero();
        assertThat(ImportSync.recognise(imported, hash)).isEqualTo(Outcome.UNCHANGED);
        // Who imported it is on the record, for every member, and no reference, hash or version is.
        JsonNode view = ok(get(alice, uri + "/records/" + record));
        assertThat(view.get("importedBy").get("displayName").asText()).isEqualTo("Dad");
        assertThat(view.has("importedAt")).isTrue();
        Answers.assertNoneMention(view, reference, hash, "importedVersion");

        // The Excel row is edited (its ID stays): recognised by the ID, and the app didn't touch the record.
        String edited = ImportSync.contentHash("2026-09-10", "GROCERIES", "13.00", "EUR");
        assertThat(ImportSync.recognise(imported, edited)).isEqualTo(Outcome.EDITED);
        ok(patch(alice, uri + "/records/%d?version=0".formatted(record), "{\"amount\": \"13.00\"}"));
        stamp(alice, record, reference, edited);
        Known again = known(bob, reference);
        assertThat(again.version()).isEqualTo(1);
        assertThat(again.importedVersion()).isEqualTo(1);
        assertThat(ImportSync.recognise(again, edited)).isEqualTo(Outcome.UNCHANGED);
        // The last importer is the one who wrote it last.
        assertThat(ok(get(alice, uri + "/records/" + record)).get("importedBy").get("displayName").asText())
                .isEqualTo("Mum");

        // A member edits the record in the app: a source row that changed too is a conflict, one that didn't is not.
        ok(patch(alice, uri + "/records/%d?version=1".formatted(record), "{\"comment\": \"Mum's\"}"));
        Known touched = known(alice, reference);
        assertThat(touched.version()).isEqualTo(2);
        assertThat(touched.importedVersion()).isEqualTo(1);
        String editedAgain = ImportSync.contentHash("2026-09-10", "GROCERIES", "14.00", "EUR");
        assertThat(ImportSync.recognise(touched, editedAgain)).isEqualTo(Outcome.CONFLICT);
        assertThat(ImportSync.recognise(touched, edited)).isEqualTo(Outcome.UNCHANGED);

        // Deleted in the app: it stays deleted, and the reference is still its.
        assertThat(delete(alice, uri + "/records/%d?version=2".formatted(record))).hasStatus(HttpStatus.NO_CONTENT);
        Known gone = known(alice, reference);
        assertThat(gone.deleted()).isTrue();
        assertThat(ImportSync.recognise(gone, editedAgain)).isEqualTo(Outcome.DELETED);
        assertThat(ok(get(alice, uri + "/records")).get("content")).isEmpty();
    }

    /** A reference names one record per family ledger, and only the ledger's own members' records. */
    @Test
    void aReferenceNamesOneRecordPerFamilyLedger() throws IOException {
        long one = newRecord("5");
        long two = newRecord("6");
        String hash = ImportSync.contentHash("a");
        stamp(alice, one, "xls:f:1", hash);
        assertThatThrownBy(() -> stamp(alice, two, "xls:f:1", hash)).isInstanceOf(DuplicateKeyException.class)
                .hasMessageContaining("family_record_external_ref_key");
        stamp(alice, one, "xls:f:1", ImportSync.contentHash("b"));
        // D-1418: the import's stamp only renews the stamp of a record holding the reference; it never gives one.
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> sync.stamp(as(alice), two, "xls:f:1",
                hash))).isInstanceOf(NotFoundException.class).hasMessageContaining("not found");
        stamp(alice, two, "xls:f:2", hash);
        Map<String, Known> both = sync.known(as(bob), List.of("xls:f:1", "xls:f:2", "xls:f:3"));
        assertThat(both).containsOnlyKeys("xls:f:1", "xls:f:2");
        assertThat(both.get("xls:f:2").recordId()).isEqualTo(two);
        // Another family ledger sees none of them, and a record of another ledger can't be stamped from this one.
        String carol = newUser();
        ok(get(carol, "/api/accounts"));
        long elsewhere = newFamily(carol, """
                {"name": "Elsewhere", "baseCurrency": "EUR", "displayName": "Carol"}""").get("id").asLong();
        assertThat(sync.known(access.member(carol, elsewhere), List.of("xls:f:1"))).isEmpty();
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> sync.stamp(as(alice), 9_000_000_000L,
                "xls:f:9", hash))).hasMessageContaining("not found");
        // A record entered in the app has none.
        assertThat(ok(get(alice, uri + "/records/" + one)).has("importedBy")).isTrue();
        long plain = newRecord("7");
        assertThat(ok(get(alice, uri + "/records/" + plain)).has("importedBy")).isFalse();
    }

    /**
     * A record that holds its reference keeps it at every stamp (D-1413, D-1418): the stamp renews the hash, the importer
     * and the time, never the record's content, so it writes no version and no later write finds a drift to version as
     * nobody's (RECONCILE, no actor), which a restore would read as another member's change (D-1308, D-1386).
     */
    @Test
    void aStampOfAKnownRecordWritesNoVersion() throws IOException {
        long record = newRecord("8");
        stamp(alice, record, "xls:f:7", ImportSync.contentHash("a"));
        stamp(alice, record, "xls:f:7", ImportSync.contentHash("b"));
        ok(patch(alice, uri + "/records/%d?version=0".formatted(record), "{\"comment\": \"later\"}"));
        assertThat(jdbc.sql("""
                SELECT string_agg(op || ' ' || cause || ' ' || coalesce(content->>'externalRef', '-')
                                  || ' ' || (actor_member IS NOT NULL), ', ' ORDER BY seq)
                FROM record_version WHERE ledger_id = ? AND record_type = 'FAMILY_RECORD' AND record_id = ?""")
                .params(family, record).query(String.class).single())
                .isEqualTo("CREATE EDIT - true, UPDATE IMPORT xls:f:7 true, UPDATE EDIT xls:f:7 true");
    }

    @Autowired
    private com.example.financetracker.ledger.family.FamilyRecordService records;

    /**
     * D-1417: a record an import created before D-1413 (its CREATE version without the reference, which the import then
     * stamped without a version) that hasn't been written since: its drift, versioned at the next write, is the
     * importer's (cause IMPORT, his member), not nobody's RECONCILE. A record made by hand whose reference drifts the
     * same way stays RECONCILE.
     */
    @Test
    void theDriftOfAnOldImportStampIsTheImporters() throws IOException {
        long imported;
        try (HistoryContext.Frame frame = HistoryContext.open(Cause.IMPORT, alice)) {
            imported = transaction.execute(status -> records.createForImport(as(alice), access.personal(alice),
                    new com.example.financetracker.ledger.family.NewFamilyRecord("EXPENSE",
                            java.time.LocalDate.of(2026, 9, 10), groceries, new java.math.BigDecimal("12.00"), null, kid,
                            null, false, null, null, null, null, null, false, null, null), null));
        }
        long byHand = newRecord("13");
        for (long record : new long[] {imported, byHand}) {
            // The stamp of the image before D-1412: the five columns, no version.
            jdbc.sql("""
                    UPDATE family_record SET external_ref = ?, content_hash = ?, imported_version = version,
                        imported_by_member_id = (SELECT id FROM ledger_member WHERE ledger_id = ? AND user_sub = ?),
                        imported_at = now()
                    WHERE id = ? AND ledger_id = ?""").params("xls:old:" + record, ImportSync.contentHash("old"),
                    family, alice, record, family).update();
            ok(patch(alice, uri + "/records/%d?version=0".formatted(record), "{\"comment\": \"later\"}"));
        }
        String versions = """
                SELECT string_agg(op || ' ' || cause || ' ' || coalesce(content->>'externalRef', '-')
                                  || ' ' || coalesce(actor_member = (SELECT id FROM ledger_member
                                                                     WHERE ledger_id = ? AND user_sub = ?), false),
                                  ', ' ORDER BY seq)
                FROM record_version WHERE ledger_id = ? AND record_type = 'FAMILY_RECORD' AND record_id = ?""";
        assertThat(jdbc.sql(versions).params(family, alice, family, imported).query(String.class).single())
                .isEqualTo("CREATE IMPORT - true, BASELINE IMPORT xls:old:%d true, UPDATE EDIT xls:old:%d true"
                        .formatted(imported, imported));
        assertThat(jdbc.sql(versions).params(family, alice, family, byHand).query(String.class).single())
                .isEqualTo("CREATE EDIT - true, BASELINE RECONCILE xls:old:%d false, UPDATE EDIT xls:old:%d true"
                        .formatted(byHand, byHand));
    }

    @Autowired
    private com.example.financetracker.ledger.history.HistoryJobs jobs;

    /**
     * A record as the image before D-1412 left an imported one: created by the import (CREATE, cause IMPORT, the
     * importer) without its reference, then the old stamp's five columns written on the row, with no version.
     */
    private long importedBeforeD1412(String reference) {
        long imported;
        try (HistoryContext.Frame frame = HistoryContext.open(Cause.IMPORT, alice)) {
            imported = transaction.execute(status -> records.createForImport(as(alice), access.personal(alice),
                    new com.example.financetracker.ledger.family.NewFamilyRecord("EXPENSE",
                            java.time.LocalDate.of(2026, 9, 10), groceries, new java.math.BigDecimal("12.00"), null, kid,
                            null, false, null, null, null, null, null, false, null, null), null));
        }
        jdbc.sql("""
                UPDATE family_record SET external_ref = ?, content_hash = ?, imported_version = version,
                    imported_by_member_id = (SELECT id FROM ledger_member WHERE ledger_id = ? AND user_sub = ?),
                    imported_at = now()
                WHERE id = ? AND ledger_id = ?""").params(reference, ImportSync.contentHash("old"), family, alice,
                imported, family).update();
        return imported;
    }

    /** The record's versions: seq, op, cause, reference ("-" for none), whether Alice is the actor. */
    private String versionsOf(long record) {
        return jdbc.sql("""
                SELECT string_agg(seq || ' ' || op || ' ' || cause || ' ' || coalesce(content->>'externalRef', '-')
                                  || ' ' || coalesce(actor_member = (SELECT id FROM ledger_member
                                                                     WHERE ledger_id = ? AND user_sub = ?), false),
                                  ', ' ORDER BY seq)
                FROM record_version WHERE ledger_id = ? AND record_type = 'FAMILY_RECORD' AND record_id = ?""")
                .params(family, alice, family, record).query(String.class).single();
    }

    /** D-1417 through the baseline job at a start (HistoryService.baseline): the drift is written as the importer's. */
    @Test
    void theBaselineJobWritesAnOldImportStampsDriftAsTheImporters() {
        long imported = importedBeforeD1412("xls:job:1");
        assertThat(versionsOf(imported)).isEqualTo("1 CREATE IMPORT - true");
        jobs.baseline();
        assertThat(versionsOf(imported)).isEqualTo("1 CREATE IMPORT - true, 2 BASELINE IMPORT xls:job:1 true");
        // A second run finds nothing to write.
        jobs.baseline();
        assertThat(versionsOf(imported)).isEqualTo("1 CREATE IMPORT - true, 2 BASELINE IMPORT xls:job:1 true");
    }

    /**
     * D-1417 through a restore (HistoryService.restored): a book restore archives a record the old image imported after
     * the snapshot; its drift is written first, as the importer's, then the restore's ARCHIVE (without the reference,
     * D-1324).
     */
    @Test
    void aRestoreWritesAnOldImportStampsDriftAsTheImporters() throws IOException {
        long snapshot = body(post(alice, "/api/snapshots", "{\"name\": \"Book\"}"), HttpStatus.CREATED).get("id")
                .asLong();
        long imported = importedBeforeD1412("xls:restore:1");
        restoreAsAlice(snapshot);
        assertThat(versionsOf(imported)).isEqualTo(
                "1 CREATE IMPORT - true, 2 BASELINE IMPORT xls:restore:1 true, 3 ARCHIVE RESTORE - true");
    }

    /**
     * D-1416, round e-3 (D-1427): a side row that {@code beforeRestore} read and the restore can't restamp fails the
     * restore clearly, as {@code stamp} fails on a record it can't find, instead of leaving the side counted as edited.
     */
    @Test
    void aRestampOfASideThatIsGoneFailsClearly() throws IOException {
        long record = newRecord("14");
        long personal = access.personal(alice).ledgerId();
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> sync.afterRestore(as(alice), record,
                new FamilyImportSync.RestoredSide(personal, "not what the app holds", true))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("The imported side of family record %d in ledger %d wasn't restamped (0 rows)"
                        .formatted(record, personal));
    }

    /**
     * The restore marker as the family sync sees it (D-1323, D-1324): a stamped record created after a book snapshot is
     * archived by its restore (no record has the reference: NEW); the undo brings it back with the marker hash and
     * {@code imported_version} = its version, so a row the record holds is RESTAMP and a differing one EDITED.
     */
    @Test
    void theRestoreMarkerAsTheSyncSeesIt() throws IOException {
        long snapshot = body(post(alice, "/api/snapshots", "{\"name\": \"Book\"}"), HttpStatus.CREATED).get("id")
                .asLong();
        long record = newRecord("9");
        String hash = ImportSync.contentHash("nine");
        stamp(alice, record, "xls:f:9", hash);
        assertThat(known(bob, "xls:f:9").contentHash()).isEqualTo(hash);

        JsonNode archive = restoreAsAlice(snapshot);
        assertThat(known(alice, "xls:f:9")).isNull();
        assertThat(ImportSync.recognise(known(alice, "xls:f:9"), hash, false)).isEqualTo(Outcome.NEW);

        restoreAsAlice(archive.get("beforeSnapshotId").asLong());
        Known back = known(bob, "xls:f:9");
        assertThat(back.recordId()).isEqualTo(record);
        assertThat(back.deleted()).isFalse();
        assertThat(back.contentHash()).isEqualTo(RestoreService.RESTORED_IMPORT_HASH);
        assertThat(back.importedVersion()).isEqualTo(back.version());
        assertThat(ImportSync.recognise(back, hash, true)).isEqualTo(Outcome.RESTAMP);
        assertThat(ImportSync.recognise(back, hash, false)).isEqualTo(Outcome.EDITED);
        assertThat(ImportSync.recognise(back, RestoreService.RESTORED_IMPORT_HASH, false))
                .isEqualTo(Outcome.REPLANNED);
        assertThat(ok(get(bob, uri + "/records/" + record)).get("importedBy").get("displayName").asText())
                .isEqualTo("Mum");
    }

    private JsonNode restoreAsAlice(long snapshot) throws IOException {
        JsonNode preview = ok(post(alice, "/api/snapshots/" + snapshot + "/restore-preview", "{}"));
        assertThat(FamilyRestoreApplyApiTests.blockers(preview)).isEmpty();
        return ok(post(alice, "/api/snapshots/" + snapshot + "/restore", FamilyRestoreApplyApiTests.at(preview)));
    }
}
