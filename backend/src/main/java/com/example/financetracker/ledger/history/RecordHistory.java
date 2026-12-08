package com.example.financetracker.ledger.history;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.function.Function;

import com.example.financetracker.ledger.NotFoundException;
import com.example.financetracker.ledger.access.LedgerScope;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * A record's versions as a page, newest first (ADR 0006, section 13, D-1086), from the ledger of the caller's scope
 * only: a record of another ledger has no version there and answers 404.
 */
@Service
public class RecordHistory {

    /**
     * A page of a record's versions; {@code total} counts them all.
     *
     * @param restoreArchived whether a restore removed it (its latest version is ARCHIVE and its live row is gone, or
     *        for a family record soft-deleted; D-1236, D-1377, D-1390)
     */
    public record HistoryPage(List<VersionView> content, int page, int size, long total, int totalPages,
            @JsonInclude(JsonInclude.Include.NON_NULL) Boolean restoreArchived) {
    }

    /** A page of the removed records: deleted by their user or removed by a restore (D-1238, D-1378, D-1531). */
    public record ArchivedPage(List<ArchivedRecord> content, int page, int size, long total, int totalPages) {
    }

    /**
     * A removed record: its removing version's seq, revision, time and op, and a short label of its last live content
     * (D-1374); a family record's also names its budget (D-1390), null and left out for a personal one.
     *
     * @param op DELETE (its user deleted it) or ARCHIVE (a restore removed it) (D-1531)
     * @param byRestore whether a restore removed it: an ARCHIVE, or a DELETE of the cause RESTORE (D-1537)
     * @param restoreSeq the seq of its latest version that is neither DELETE nor ARCHIVE: the version a restore of it
     *        goes to (D-1531)
     * @param imported true when that version came from the Excel import (its content's {@code externalRef} starts
     *        with {@code xls:}), left out otherwise (D-1532)
     */
    public record ArchivedRecord(String type, long id, int seq, long revision, Instant at, String label,
            @JsonInclude(JsonInclude.Include.NON_NULL) Long ledgerId, String op, boolean byRestore, int restoreSeq,
            @JsonInclude(JsonInclude.Include.NON_NULL) Boolean imported) {
    }

    /**
     * One version.
     *
     * @param op BASELINE, CREATE, UPDATE, DELETE, ARCHIVE or RESTORE
     * @param cause why it was written, such as EDIT or IMPORT
     * @param changes what differs from the version before it
     * @param restoreArchived whether a restore set this version aside (D-1236; family records too since part d-2)
     */
    public record VersionView(int seq, long revision, String op, Instant at, String cause, Actor actor,
            List<?> changes, @JsonInclude(JsonInclude.Include.NON_NULL) Boolean restoreArchived) {
    }

    /**
     * Who wrote a version.
     *
     * @param kind USER, SYSTEM or IMPORT
     * @param memberId the member, for a user; null otherwise
     * @param name the member's name as it is now, "Former member" for one who left; null for the system or the import
     */
    public record Actor(String kind, Long memberId, String name) {
    }

    /** A field of a personal record's content that differs: the values as the content holds them, ids by id. */
    public record FieldChange(String field, @JsonProperty("old") JsonNode oldValue,
            @JsonProperty("new") JsonNode newValue) {
    }

    /**
     * A version as stored, with the content of the version before it.
     *
     * @param before null for the record's first version
     * @param erasedComment whether the family journal's own row of the same change names a comment (D-20, D-1018)
     */
    public record VersionRow(String op, Long actorMember, JsonNode before, JsonNode after, boolean erasedComment,
            String currency) {
    }

    private final JdbcClient jdbc;
    private final ObjectMapper json;

    RecordHistory(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** Whether the record has a version in the scope's ledger. */
    public boolean exists(LedgerScope scope, RecordType type, long recordId) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT FROM record_version
                               WHERE ledger_id = :ledgerId AND record_type = :type AND record_id = :recordId)""")
                .param("ledgerId", scope.ledgerId()).param("type", type.name()).param("recordId", recordId)
                .query(Boolean.class).single();
    }

    /** A personal record's versions, each with the fields that differ from the version before it. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public HistoryPage personal(LedgerScope scope, RecordType type, long recordId, int page, int size) {
        HistoryPage versions = page(scope, type, recordId, page, size, row -> fieldChanges(row.before(), row.after()),
                true);
        return withArchived(scope, type, recordId, versions);
    }

    /** The page with its restoreArchived mark: the latest version is ARCHIVE and the live row is gone (D-1377, D-1390). */
    private HistoryPage withArchived(LedgerScope scope, RecordType type, long recordId, HistoryPage versions) {
        boolean archived = jdbc.sql("""
                SELECT v.op = 'ARCHIVE' AND NOT EXISTS (SELECT FROM %s t WHERE t.ledger_id = :l AND t.id = :id%s)
                FROM record_version v
                WHERE v.ledger_id = :l AND v.record_type = :type AND v.record_id = :id
                ORDER BY v.seq DESC LIMIT 1""".formatted(table(type),
                        type == RecordType.FAMILY_RECORD ? " AND t.deleted_at IS NULL" : ""))
                .param("l", scope.ledgerId()).param("type", type.name()).param("id", recordId)
                .query(Boolean.class).single();
        return new HistoryPage(versions.content(), versions.page(), versions.size(), versions.total(),
                versions.totalPages(), archived);
    }

    /**
     * The causes of a DELETE the deleted records list (D-1531): a user's delete, an import's and a restore's; never the
     * system's own, such as a category merged into a family budget's (MERGE) or a member's leave.
     */
    private static final List<Cause> USER_DELETE_CAUSES = List.of(Cause.EDIT, Cause.IMPORT, Cause.RESTORE);

    /** The personal record types, each with its live table ({@link #table}). */
    private static final List<RecordType> PERSONAL_TYPES =
            List.of(RecordType.ENTRY, RecordType.ACCOUNT, RecordType.CATEGORY, RecordType.COUNTERPARTY);

    private static String table(RecordType type) {
        return switch (type) {
            case ENTRY -> "journal_entry";
            case ACCOUNT -> "account";
            case CATEGORY -> "category";
            case COUNTERPARTY -> "counterparty";
            case FAMILY_RECORD -> "family_record";
            default -> throw new IllegalArgumentException(type.name());
        };
    }

    /**
     * The removed records (D-1238, D-1378, D-1390, D-1531): a personal record whose latest version is DELETE (of a
     * cause in {@link #USER_DELETE_CAUSES}) or ARCHIVE and whose live row is gone, and a family record of one of {@code families} whose latest version is
     * DELETE or ARCHIVE and whose row is soft-deleted or gone; each only with a version to restore to (the latest that
     * is neither, its {@code restoreSeq}); newest first (time, then version id), optionally of some types. Two
     * statements, whatever the number of records or budgets.
     *
     * @param types the personal types listed (may be empty)
     * @param families the budgets whose family records are listed, as the caller (his ACTIVE ones); empty for none
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ArchivedPage archived(LedgerScope scope, List<RecordType> types, List<LedgerScope> families, int page,
            int size) {
        String archived = """
                FROM (SELECT DISTINCT ON (ledger_id, record_type, record_id) id, ledger_id, record_type, record_id,
                             seq, revision, at, op, cause, content::text AS content
                      FROM record_version
                      WHERE (ledger_id = :l AND record_type IN (:types))
                         OR (ledger_id IN (:fs) AND record_type = 'FAMILY_RECORD')
                      ORDER BY ledger_id, record_type, record_id, seq DESC) v
                CROSS JOIN LATERAL (SELECT r.seq AS restore_seq,
                                           starts_with(r.content ->> 'externalRef', 'xls:') AS imported
                                    FROM record_version r
                                    WHERE r.ledger_id = v.ledger_id AND r.record_type = v.record_type
                                      AND r.record_id = v.record_id AND r.op NOT IN ('DELETE', 'ARCHIVE')
                                    ORDER BY r.seq DESC LIMIT 1) g
                WHERE (v.op = 'ARCHIVE' OR (v.op = 'DELETE' AND v.cause IN (%s)))
                  AND NOT CASE v.record_type %s
                          WHEN 'FAMILY_RECORD' THEN EXISTS (SELECT FROM family_record t WHERE t.ledger_id = v.ledger_id
                                                              AND t.id = v.record_id AND t.deleted_at IS NULL)
                          ELSE FALSE END
                """.formatted(USER_DELETE_CAUSES.stream().map(c -> "'" + c.name() + "'")
                        .collect(java.util.stream.Collectors.joining(", ")), PERSONAL_TYPES.stream().map(t -> "WHEN '" + t.name() + "' THEN EXISTS (SELECT FROM "
                        + table(t) + " t WHERE t.ledger_id = :l AND t.id = v.record_id)")
                        .collect(java.util.stream.Collectors.joining(" ")));
        // An IN list can't be empty: a name and an id no row has stand for none.
        List<String> names = types.isEmpty() ? List.of("NONE") : types.stream().map(Enum::name).toList();
        List<Long> budgets = families.isEmpty() ? List.of(-1L) : families.stream().map(LedgerScope::ledgerId).toList();
        long total = jdbc.sql("SELECT count(*) " + archived).param("l", scope.ledgerId()).param("types", names)
                .param("fs", budgets).query(Long.class).single();
        List<ArchivedRecord> content = jdbc.sql("SELECT v.id, v.ledger_id, v.record_type, v.record_id, v.seq, "
                        + "v.revision, v.at, v.content, v.op, v.op = 'ARCHIVE' OR v.cause = 'RESTORE' AS by_restore, g.restore_seq, g.imported " + archived
                        + " ORDER BY v.at DESC, v.id DESC LIMIT :limit OFFSET :offset")
                .param("l", scope.ledgerId()).param("types", names).param("fs", budgets).param("limit", size)
                .param("offset", (long) page * size)
                .query((row, n) -> {
                    RecordType type = RecordType.valueOf(row.getString("record_type"));
                    return new ArchivedRecord(type.name(), row.getLong("record_id"), row.getInt("seq"),
                            row.getLong("revision"), row.getTimestamp("at").toInstant(),
                            RecordLabel.of(type, map(row.getString("content"))),
                            type == RecordType.FAMILY_RECORD ? row.getLong("ledger_id") : null,
                            row.getString("op"), row.getBoolean("by_restore"), row.getInt("restore_seq"),
                            row.getBoolean("imported") ? Boolean.TRUE : null);
                }).list();
        return new ArchivedPage(content, page, size, total, Math.toIntExact((total + size - 1) / size));
    }

    private Map<String, Object> map(String text) {
        try {
            return json.readValue(text, new TypeReference<LinkedHashMap<String, Object>>() { });
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot read a version", e);
        }
    }

    /**
     * The record's versions, stable newest first (by time, then id); {@code changes} makes each version's changes.
     *
     * @throws NotFoundException if the record has no version in the scope's ledger
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public HistoryPage page(LedgerScope scope, RecordType type, long recordId, int page, int size,
            Function<VersionRow, List<?>> changes) {
        if (type == RecordType.FAMILY_RECORD) {
            // A family record's marks as a personal record's (HIST-4 part d-2, lifts D-1377).
            return withArchived(scope, type, recordId, page(scope, type, recordId, page, size, changes, true));
        }
        return page(scope, type, recordId, page, size, changes, false);
    }

    /** @param marks whether to compute the restoreArchived mark of each version (personal records only, D-1377) */
    private HistoryPage page(LedgerScope scope, RecordType type, long recordId, int page, int size,
            Function<VersionRow, List<?>> changes, boolean marks) {
        long total = jdbc.sql("""
                SELECT count(*) FROM record_version
                WHERE ledger_id = :ledgerId AND record_type = :type AND record_id = :recordId""")
                .param("ledgerId", scope.ledgerId()).param("type", type.name()).param("recordId", recordId)
                .query(Long.class).single();
        if (total == 0) {
            throw new NotFoundException(switch (type) {
                case ENTRY -> "Entry";
                case ACCOUNT -> "Account";
                case CATEGORY, FAMILY_CATEGORY -> "Category";
                case COUNTERPARTY -> "Counterparty";
                case FAMILY_RECORD -> "Family record";
            } + " " + recordId + " not found");
        }
        List<VersionView> content = jdbc.sql("""
                SELECT v.id, v.seq, v.revision, v.op, v.at, v.cause, v.actor_kind, v.actor_member,
                       CASE WHEN v.actor_kind <> 'USER' THEN NULL
                            WHEN m.id IS NULL OR m.status = 'FORMER' THEN 'Former member'
                            ELSE m.display_name END AS actor_name,
                       p.content::text AS before, v.content::text AS after, v.content ->> 'currency' AS currency,
                       EXISTS (SELECT FROM family_record_change c
                               WHERE c.ledger_id = v.ledger_id AND c.record_id = v.record_id AND c.changed_at = v.at
                                 AND c.action = v.op AND c.changes @> '[{"field": "comment"}]') AS erased_comment,
                       -- set aside by a restore (a later RESTORE copied a version before this one), or an
                       -- ARCHIVE; over all the record's versions, whatever the page
                       v.op = 'ARCHIVE' OR EXISTS (
                           SELECT FROM record_version r JOIN record_version t ON t.id = r.restored_from
                           WHERE r.ledger_id = v.ledger_id AND r.record_type = v.record_type
                             AND r.record_id = v.record_id AND r.op = 'RESTORE'
                             AND t.ledger_id = v.ledger_id AND t.record_type = v.record_type
                             AND t.record_id = v.record_id AND t.seq < v.seq AND v.seq < r.seq) AS restore_archived
                FROM record_version v
                LEFT JOIN record_version p ON p.ledger_id = v.ledger_id AND p.record_type = v.record_type
                     AND p.record_id = v.record_id AND p.seq = v.seq - 1
                LEFT JOIN ledger_member m ON m.id = v.actor_member AND m.ledger_id = v.ledger_id
                WHERE v.ledger_id = :ledgerId AND v.record_type = :type AND v.record_id = :recordId
                ORDER BY v.at DESC, v.id DESC LIMIT :limit OFFSET :offset""")
                .param("ledgerId", scope.ledgerId()).param("type", type.name()).param("recordId", recordId)
                .param("limit", size).param("offset", (long) page * size)
                .query((row, n) -> {
                    String before = row.getString("before");
                    Long member = row.getObject("actor_member", Long.class);
                    VersionRow version = new VersionRow(row.getString("op"), member,
                            before == null ? null : tree(before), tree(row.getString("after")),
                            row.getBoolean("erased_comment"), row.getString("currency"));
                    String kind = row.getString("actor_kind");
                    return new VersionView(row.getInt("seq"), row.getLong("revision"), version.op(),
                            row.getTimestamp("at").toInstant(), row.getString("cause"),
                            new Actor(kind, "USER".equals(kind) ? member : null, row.getString("actor_name")),
                            changes.apply(version), marks ? row.getBoolean("restore_archived") : null);
                }).list();
        return new HistoryPage(content, page, size, total, Math.toIntExact((total + size - 1) / size), null);
    }

    /**
     * The top-level keys of the canonical content whose values differ, in key order, with the old and the new value
     * (null where the key is missing); for the first version, every key with a null old value.
     */
    public static List<FieldChange> fieldChanges(JsonNode before, JsonNode after) {
        TreeSet<String> keys = new TreeSet<>();
        for (JsonNode node : new JsonNode[] {before, after}) {
            if (node != null) {
                for (Iterator<String> names = node.fieldNames(); names.hasNext();) {
                    keys.add(names.next());
                }
            }
        }
        List<FieldChange> changes = new ArrayList<>();
        for (String key : keys) {
            JsonNode old = before == null ? null : before.get(key);
            JsonNode now = after.get(key);
            if (!Objects.equals(old, now)) {
                changes.add(new FieldChange(key, old, now));
            }
        }
        return changes;
    }

    private JsonNode tree(String text) {
        try {
            return json.readTree(text);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot read a version", e);
        }
    }
}
