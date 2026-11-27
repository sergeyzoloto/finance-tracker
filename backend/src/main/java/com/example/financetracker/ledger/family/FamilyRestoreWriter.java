package com.example.financetracker.ledger.family;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import com.example.financetracker.ledger.access.LedgerScope;
import com.example.financetracker.ledger.history.HistoryService;
import com.example.financetracker.ledger.history.HistoryService.RestoreWrite;
import com.example.financetracker.ledger.history.RecordType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The family part of a book restore's write (ADR 0006, 15.5, 15.13; HIST-4 part c, D-1316 to D-1324, D-1361): one
 * budget's plan of {@link FamilyRestorePlanner}, applied as it is, in the restore's transaction. Records go through
 * {@link FamilyRecordService} (D-1317); family categories are written as the personal reference records are. The order
 * keeps every key and foreign key valid at each statement: the removed records first (an ARCHIVED one frees its import
 * key), then the categories' codes freed and the restored or returned categories written, then the restored and
 * returned records (their import keys freed first), and last the removed categories, which no record row and no posting
 * uses any more (the plan made the others KEPT).
 */
@Service
public class FamilyRestoreWriter {

    /** One record or category the restore wrote, for its run's items. */
    public record Written(RecordType type, long id, String outcome, RestoreWrite write) {
    }

    private final JdbcClient jdbc;
    private final FamilyRecordService records;
    private final HistoryService history;

    FamilyRestoreWriter(JdbcClient jdbc, FamilyRecordService records, HistoryService history) {
        this.jdbc = jdbc;
        this.records = records;
        this.history = history;
    }

    /**
     * Writes the budget's plan. The caller holds the budget's row, its candidate records and every member's personal
     * ledger, has checked the plan has no blocker and opened the restore's history frame (cause RESTORE, the restorer's
     * sub, so every version names him as its actor).
     *
     * @param family the budget, as the restorer
     * @param hook called after each record's or category's write with its step name (D-1226)
     * @return what was written, in order; empty, with no revision taken, when the plan writes nothing there (D-1319)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Written> write(LedgerScope family, FamilyRestorePlanner.Plan plan, Consumer<String> hook) {
        List<Written> written = new ArrayList<>();
        if (!plan.preview().writes()) {
            return written;
        }
        long f = family.ledgerId();
        Map<Long, FamilyRestorePlanner.Change> recordChanges = plan.changes().get(RecordType.FAMILY_RECORD);
        Map<Long, FamilyRestorePlanner.Change> categoryChanges = plan.changes().get(RecordType.FAMILY_CATEGORY);

        // 1. Removed records: soft-deleted, every member's entries of them gone; an ARCHIVED one frees its import keys.
        for (String outcome : List.of("ARCHIVED", "DELETED")) {
            for (long id : ids(recordChanges, outcome)) {
                written.add(new Written(RecordType.FAMILY_RECORD, id, outcome,
                        records.removeForRestore(family, id, outcome.equals("ARCHIVED"))));
                hook.accept(step(RecordType.FAMILY_RECORD, id));
            }
        }

        // 2. Categories: the removed ones' content read before their code is freed, every restored and removed code
        // freed, then each restored or returned one written.
        Map<Long, Map<String, Object>> removed = new LinkedHashMap<>();
        for (String outcome : List.of("DELETED", "ARCHIVED")) {
            for (long id : ids(categoryChanges, outcome)) {
                removed.put(id, history.capture(RecordType.FAMILY_CATEGORY, f, id).orElseThrow());
            }
        }
        List<Long> freed = new ArrayList<>(removed.keySet());
        freed.addAll(ids(categoryChanges, "RESTORED"));
        if (!freed.isEmpty()) {
            jdbc.sql("UPDATE category SET code = '~restore~' || id WHERE ledger_id = :l AND user_id IS NULL "
                    + "AND id IN (:ids)").param("l", f).param("ids", freed).update();
        }
        for (String outcome : List.of("RESTORED", "RETURNED")) {
            for (long id : ids(categoryChanges, outcome)) {
                FamilyRestorePlanner.Change change = categoryChanges.get(id);
                writeCategory(family, id, change.content(), outcome.equals("RETURNED"));
                written.add(new Written(RecordType.FAMILY_CATEGORY, id, outcome, history.restored(f,
                        RecordType.FAMILY_CATEGORY, id, "RESTORE", change.content(), change.targetVersionId())));
                hook.accept(step(RecordType.FAMILY_CATEGORY, id));
            }
        }

        // 3. Restored and returned records: the import keys they hold now freed first (a key may move between two of
        // them), then each written with the plan's shares, paying side and payment, and posted.
        List<Long> back = new ArrayList<>(ids(recordChanges, "RESTORED"));
        back.addAll(ids(recordChanges, "RETURNED"));
        if (!back.isEmpty()) {
            jdbc.sql("""
                    UPDATE family_record SET external_ref = '~restore~' || id
                    WHERE ledger_id = :l AND id IN (:ids) AND external_ref IS NOT NULL""")
                    .param("l", f).param("ids", back).update();
        }
        for (String outcome : List.of("RESTORED", "RETURNED")) {
            for (long id : ids(recordChanges, outcome)) {
                written.add(new Written(RecordType.FAMILY_RECORD, id, outcome,
                        records.restoreRecord(family, id, recordChanges.get(id))));
                hook.accept(step(RecordType.FAMILY_RECORD, id));
            }
        }

        // 4. Removed categories, last: no record row uses them now, and no posting (the plan kept those).
        for (Map.Entry<Long, Map<String, Object>> category : removed.entrySet()) {
            long id = category.getKey();
            String outcome = categoryChanges.get(id).outcome();
            jdbc.sql("DELETE FROM category WHERE ledger_id = :l AND user_id IS NULL AND id = :id")
                    .param("l", f).param("id", id).update();
            written.add(new Written(RecordType.FAMILY_CATEGORY, id, outcome, history.restored(f,
                    RecordType.FAMILY_CATEGORY, id, outcome.equals("DELETED") ? "DELETE" : "ARCHIVE",
                    category.getValue(), null)));
            hook.accept(step(RecordType.FAMILY_CATEGORY, id));
        }
        return written;
    }

    private void writeCategory(LedgerScope family, long id, Map<String, Object> c, boolean insert) {
        jdbc.sql(insert ? """
                INSERT INTO category (id, user_id, ledger_id, code, name, type, archived_at)
                OVERRIDING SYSTEM VALUE
                VALUES (:id, NULL, :l, :code, :name, :type, CASE WHEN :archived THEN now() END)""" : """
                UPDATE category SET code = :code, name = :name, type = :type,
                       archived_at = CASE WHEN :archived THEN coalesce(archived_at, now()) END
                WHERE ledger_id = :l AND user_id IS NULL AND id = :id""")
                .param("id", id).param("l", family.ledgerId()).param("code", c.get("code"))
                .param("name", c.get("name")).param("type", c.get("type"))
                .param("archived", Boolean.TRUE.equals(c.get("archived"))).update();
    }

    private static List<Long> ids(Map<Long, FamilyRestorePlanner.Change> changes, String outcome) {
        return changes == null ? List.of() : changes.entrySet().stream()
                .filter(e -> e.getValue().outcome().equals(outcome)).map(Map.Entry::getKey).toList();
    }

    private static String step(RecordType type, long id) {
        return type.name().toLowerCase(Locale.ROOT) + ":" + id;
    }
}
