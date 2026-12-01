package com.example.financetracker.ledger.family;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.example.financetracker.ledger.NotFoundException;
import com.example.financetracker.ledger.access.LedgerScope;
import com.example.financetracker.ledger.family.ImportSync.Known;
import com.example.financetracker.ledger.history.RestoreService;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the import of a family ledger's records reads and writes to recognise its rows again (D-48, D-86; V13): the
 * stable reference, the content hash, the record's version as the import left it, and who imported it. There is no
 * endpoint: the import (D3b) calls it, in the transaction of its own writes, as the member who imports; the rules for a
 * known row are {@link ImportSync}'s.
 */
@Service
public class FamilyImportSync {

    private final JdbcClient jdbc;

    FamilyImportSync(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * The records of the family ledger that an import wrote under these references, deleted ones too, by reference.
     */
    @Transactional(readOnly = true)
    public Map<String, Known> known(LedgerScope family, Collection<String> references) {
        Map<String, Known> known = new HashMap<>();
        if (references.isEmpty()) {
            return known;
        }
        jdbc.sql("""
                SELECT id, external_ref, content_hash, imported_version, version, deleted_at IS NOT NULL AS deleted
                FROM family_record
                WHERE ledger_id = :ledgerId AND external_ref IN (:references)""")
                .param("ledgerId", family.ledgerId()).param("references", references)
                .query(row -> {
                    known.put(row.getString("external_ref"), new Known(row.getLong("id"),
                            row.getString("content_hash"), row.getInt("imported_version"), row.getInt("version"),
                            row.getBoolean("deleted")));
                });
        return known;
    }

    /**
     * Records that the import wrote the record from the source row with this reference and content: the hash, its version as it is now (so that a later change in the app shows), the importing member (the one who acts)
     * and the time. Called for a record the import knows by this reference: after it changed it for an
     * {@link ImportSync.Outcome#EDITED} or {@link ImportSync.Outcome#REPLANNED} row, or for a
     * {@link ImportSync.Outcome#RESTAMP}; the record's version is not changed. A record the import creates is stamped by
     * its own INSERT ({@link FamilyRecordService#createForImport}, D-1413).
     *
     * @param family the family ledger, as the member who imports
     * @throws NotFoundException if the family ledger has no such record holding the reference
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void stamp(LedgerScope family, long recordId, String reference, String contentHash) {
        // Only a record that holds the reference comes here (D-1413, D-1418): the import's create writes it in its own
        // INSERT, so the reference, which is part of the record's content (RecordContents), never changes here and no
        // version is due; the unique index keeps it the only record with it.
        int updated = jdbc.sql("""
                UPDATE family_record
                SET content_hash = :hash, imported_version = version, imported_by_member_id = :memberId,
                    imported_at = now()
                WHERE id = :recordId AND ledger_id = :ledgerId AND external_ref = :reference""")
                .param("reference", reference).param("hash", contentHash).param("memberId", family.memberId())
                .param("recordId", recordId).param("ledgerId", family.ledgerId())
                .update();
        if (updated == 0) {
            throw new NotFoundException("Record %d with the import reference %s not found".formatted(recordId,
                    reference));
        }
    }
    /**
     * D-181: what the app holds of the member's side of the record (the member is the scope's), his own entry for it in
     * his personal ledger: each line's account, currency, amount and counterparty, and the entry's payee and note. A
     * change in the app changes it.
     */
    public String sideAppHash(LedgerScope family, long personalLedgerId, long recordId) {
        List<String> fields = new ArrayList<>();
        jdbc.sql("""
                SELECT e.payee_id, e.memo, p.account_id, p.currency, p.amount, p.counterparty_id
                FROM family_entry_link l
                JOIN journal_entry e ON e.id = l.entry_id
                JOIN posting p ON p.entry_id = e.id
                WHERE l.family_ledger_id = :familyId AND l.record_id = :recordId AND l.member_id = :memberId
                  AND l.link_type IN ('PAYMENT', 'SETTLEMENT') AND l.detached_at IS NULL
                  AND e.ledger_id = :ledgerId
                ORDER BY e.id, p.line_no""")
                .param("familyId", family.ledgerId()).param("recordId", recordId)
                .param("memberId", family.memberId()).param("ledgerId", personalLedgerId)
                .query(row -> {
                    fields.add(String.valueOf(row.getObject("payee_id")));
                    fields.add(row.getString("memo"));
                    fields.add(String.valueOf(row.getLong("account_id")));
                    fields.add(row.getString("currency"));
                    BigDecimal amount = row.getBigDecimal("amount");
                    fields.add(amount == null ? null : amount.stripTrailingZeros().toPlainString());
                    fields.add(String.valueOf(row.getObject("counterparty_id")));
                });
        return ImportSync.contentHash(fields.toArray(String[]::new));
    }

    /** The acting member's imported side of a record (D-181), as his import left it, while a restore writes it. */
    public record RestoredSide(long personalLedgerId, String appHashBefore, boolean untouched) {
    }

    /**
     * Before a restore writes the record (D-1416): the restorer's imported side of it, if his import attached one, with
     * what the app holds of it now and whether that is still as his import left it. Null if he has none.
     *
     * @param family the budget, as the restorer
     */
    public RestoredSide beforeRestore(LedgerScope family, long recordId) {
        Object[] row = jdbc.sql("""
                SELECT s.ledger_id, s.app_hash
                FROM ledger_member f
                JOIN ledger_member p ON p.user_sub = f.user_sub AND p.ledger_type = 'PERSONAL'
                JOIN imported_family_side s ON s.ledger_id = p.ledger_id AND s.record_id = :recordId
                WHERE f.id = :memberId AND f.ledger_id = :familyId""")
                .param("recordId", recordId).param("memberId", family.memberId()).param("familyId", family.ledgerId())
                .query((r, n) -> new Object[] {r.getLong("ledger_id"), r.getString("app_hash")})
                .optional().orElse(null);
        if (row == null) {
            return null;
        }
        long personal = (long) row[0];
        String now = sideAppHash(family, personal, recordId);
        return new RestoredSide(personal, now, now.equals(row[1]));
    }

    /**
     * After a restore wrote and posted the record (D-1416): a side that was as his import left it and that the restore
     * moved counts as untouched since the import, as the record does (D-1323). Its app hash becomes what the app holds
     * now and its row hash the restore marker, which no row of a file has: a re-import of a row that maps another side
     * writes it (D-337's WRITE), one that maps this side finds it equal and stamps it. A side changed by hand before the
     * restore, or one the restore didn't move, is left as it is.
     *
     * @throws IllegalStateException if the side row read by {@link #beforeRestore} isn't updated (as {@link #stamp}
     *         fails on a missing record)
     */
    public void afterRestore(LedgerScope family, long recordId, RestoredSide before) {
        if (before == null || !before.untouched()) {
            return;
        }
        String after = sideAppHash(family, before.personalLedgerId(), recordId);
        if (after.equals(before.appHashBefore())) {
            return;
        }
        int updated = jdbc.sql("""
                UPDATE imported_family_side SET side_hash = :marker, app_hash = :appHash, imported_at = now()
                WHERE ledger_id = :personal AND record_id = :recordId
                  AND EXISTS (SELECT FROM family_record r WHERE r.id = :recordId AND r.ledger_id = :familyId)""")
                .param("marker", RestoreService.RESTORED_IMPORT_HASH).param("appHash", after)
                .param("personal", before.personalLedgerId()).param("recordId", recordId)
                .param("familyId", family.ledgerId())
                .update();
        if (updated != 1) {
            // beforeRestore read the row in this transaction, which holds the record: it can't be gone.
            throw new IllegalStateException("The imported side of family record %d in ledger %d wasn't restamped "
                    .formatted(recordId, before.personalLedgerId()) + "(" + updated + " rows)");
        }
    }
}
