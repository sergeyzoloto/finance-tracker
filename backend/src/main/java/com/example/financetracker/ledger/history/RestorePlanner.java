package com.example.financetracker.ledger.history;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import com.example.financetracker.ledger.ConflictException;
import com.example.financetracker.ledger.InvalidRequestException;
import com.example.financetracker.ledger.NotFoundException;
import com.example.financetracker.ledger.access.LedgerAccess;
import com.example.financetracker.ledger.access.LedgerScope;
import com.example.financetracker.ledger.access.LedgerType;
import com.example.financetracker.ledger.domain.AccountType;
import com.example.financetracker.ledger.domain.CategoryType;
import com.example.financetracker.ledger.domain.EntryDraft;
import com.example.financetracker.ledger.domain.EntryKind;
import com.example.financetracker.ledger.domain.LedgerReferences;
import com.example.financetracker.ledger.domain.LedgerReferences.AccountInfo;
import com.example.financetracker.ledger.domain.LedgerReferences.CategoryInfo;
import com.example.financetracker.ledger.domain.LedgerValidator;
import com.example.financetracker.ledger.domain.PostingLine;
import com.example.financetracker.ledger.family.FamilyRestorePlanner;
import com.example.financetracker.ledger.family.FamilySwitch;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The read-only plan of a restore (ADR 0006, 6.3, HIST-4 part 2a, D-1220 to D-1225): what a restore of a snapshot, or of
 * one record's earlier version, would do, and what would stop it. Nothing is written; the plan is computed in one
 * REPEATABLE READ transaction, with a fixed number of statements (the live state is read set-based, and the
 * references are counted in memory).
 * <p>
 * For every record with a version after the target revision N (or the one record of a version restore), the target is
 * its latest version at or before N. The outcomes are RESTORED, RETURNED, DELETED, ARCHIVED, UNCHANGED, and KEPT for a
 * removal that a posting still needs (rule 12, D-1221).
 */
@Service
public class RestorePlanner {

    /** Items listed per outcome; the counts are always complete. */
    public static final int ITEM_LIMIT = 200;

    public enum Outcome { RESTORED, RETURNED, DELETED, ARCHIVED, UNCHANGED, KEPT }

    public static final String INVALID_TARGET = "INVALID_TARGET";
    public static final String REFERENCE_MISSING = "REFERENCE_MISSING";
    public static final String KEY_COLLISION = "KEY_COLLISION";
    public static final String DERIVED_RECORD = "DERIVED_RECORD";
    public static final String FAMILY_GUARDED = "FAMILY_GUARDED";
    /** A version restore of a family record that another member, or nobody known, changed after it (D-1330, D-1386). */
    public static final String FAMILY_CHANGED_BY_OTHER = "FAMILY_CHANGED_BY_OTHER";

    private static final LedgerValidator VALIDATOR = new LedgerValidator();
    private static final TypeReference<LinkedHashMap<String, Object>> MAP = new TypeReference<>() { };
    private static final ObjectMapper JSON = new ObjectMapper();

    /** One record in a preview; {@code referenceCount} is set for KEPT only: the entries that still use it. */
    public record Item(String recordType, long recordId, @JsonInclude(JsonInclude.Include.NON_NULL) Integer referenceCount) {
    }

    /** A reason the plan is refused. The record is null for a blocker about the whole ledger. */
    public record Blocker(String recordType, Long recordId, String reason, String message) {
    }

    /**
     * The JSON answer of a preview. {@code counts}, {@code items} and {@code blockers} are the personal ledger's; a book
     * snapshot's family budgets are in {@code families} and {@code skippedBudgets} (HIST-4 part b, D-1352), and
     * {@code restorable} is false when any part has a blocker.
     *
     * @param atRevisions a snapshot's preview: each ledger's revision now, the personal one included (D-1313); null
     *        for a version's preview
     * @param families the family budgets of a book snapshot he is ACTIVE in; null with the family switch off or for a
     *        snapshot that covers none
     * @param skippedBudgets those he left (D-1303); null as {@code families}
     */
    public record Preview(String kind, long atRevision, long targetRevision, boolean restorable,
            Map<String, Integer> counts, Map<String, List<Item>> items, List<Blocker> blockers,
            @JsonInclude(JsonInclude.Include.NON_NULL) Map<Long, Long> atRevisions,
            @JsonInclude(JsonInclude.Include.NON_NULL) List<FamilyRestorePlanner.BudgetPreview> families,
            @JsonInclude(JsonInclude.Include.NON_NULL) List<FamilyRestorePlanner.SkippedBudget> skippedBudgets) {

        /** The personal blockers, then each family budget's: what the restore's 422 lists. */
        @JsonIgnore
        public List<Blocker> allBlockers() {
            List<Blocker> all = new ArrayList<>(blockers);
            if (families != null) {
                families.forEach(f -> all.addAll(f.blockers()));
            }
            return List.copyOf(all);
        }

    }

    /**
     * The plan with what the tests need beyond the answer: the live state after the plan, per type and id, as canonical
     * text, and the KEPT records (whose live state stays and differs from the state at N, by design).
     */
    public record Plan(Preview preview, Map<RecordType, Map<Long, String>> afterState,
            Map<RecordType, Set<Long>> kept, Map<RecordType, Map<Long, Change>> changes, List<Budget> budgets) {
    }

    /**
     * A family budget of a book restore that he is ACTIVE in (HIST-4 part c): its scope (his membership), its revision
     * at the snapshot (M), its revision now and its plan; the write applies the plan as it is (D-1317, D-1361).
     */
    public record Budget(LedgerScope scope, long m, long head, FamilyRestorePlanner.Plan plan) {
    }

    /** A family budget of a book snapshot that he is ACTIVE in now: his scope there and the snapshot's revision M. */
    public record BookBudget(LedgerScope scope, long m) {
    }

    /**
     * One record's outcome, for the restore that applies the plan (HIST-4 part 2b): the target version's id and content
     * (null when the target removes the record or the record has no version at or before N).
     */
    public record Change(Outcome outcome, Long targetVersionId, Map<String, Object> content) {
    }

    private record Key(RecordType type, long id) implements Comparable<Key> {
        @Override
        public int compareTo(Key other) {
            int byType = type.compareTo(other.type);
            return byType != 0 ? byType : Long.compare(id, other.id);
        }
    }

    /** A version: its operation, its content (null for a removal) and the stored hash of its canonical content. */
    private record Target(String op, Map<String, Object> content, byte[] hash, Long id) {
    }

    private final JdbcClient jdbc;
    private final LedgerState state;
    private final HistoryJobs jobs;
    private final RecordContents contents;
    private final LedgerAccess access;
    private final FamilyRestorePlanner families;
    private final FamilySwitch familySwitch;

    RestorePlanner(JdbcClient jdbc, LedgerState state, HistoryJobs jobs, RecordContents contents,
            LedgerAccess access, FamilyRestorePlanner families, FamilySwitch familySwitch) {
        this.jdbc = jdbc;
        this.state = state;
        this.jobs = jobs;
        this.contents = contents;
        this.access = access;
        this.families = families;
        this.familySwitch = familySwitch;
    }

    /**
     * The plan of restoring a snapshot: the personal ledger at the snapshot's revision, and with the family switch on,
     * each family budget of a book snapshot (HIST-4 part b, D-1351): planned by {@link FamilyRestorePlanner} if he is an
     * ACTIVE member of it now, else skipped (D-1303). A personal entry that uses a family category is checked against
     * the family categories after the plan.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Plan ofSnapshot(LedgerScope scope, long snapshotId) {
        personalOnly(scope);
        long target = jdbc.sql("SELECT revision FROM snapshot WHERE id = :id AND ledger_id = :l")
                .param("id", snapshotId).param("l", scope.ledgerId()).query(Long.class).optional()
                .orElseThrow(() -> new NotFoundException("Snapshot " + snapshotId + " not found"));
        Map<Key, Target> latest = latestAt(scope, target);
        Map<Key, Target> targets = new TreeMap<>();
        for (Key key : changedSince(scope, target)) {
            targets.put(key, latest.get(key));
        }
        List<FamilyPlan> planned = null;
        List<FamilyRestorePlanner.SkippedBudget> skipped = null;
        Map<Long, Long> atRevisions = new LinkedHashMap<>();
        Map<Long, Map<String, Object>> familyCategories = new HashMap<>();
        Map<Long, Map<String, BigDecimal>> familyDeltas = new HashMap<>();
        List<BookLedger> rows = familySwitch.enabled() ? bookLedgers(scope, snapshotId) : List.of();
        if (!rows.isEmpty()) {
            planned = new ArrayList<>();
            skipped = new ArrayList<>();
            Map<Long, LedgerScope> active = new HashMap<>();
            access.families(scope.userId()).forEach(f -> active.put(f.ledgerId(), f));
            for (BookLedger row : rows) {
                LedgerScope family = active.get(row.ledgerId());
                if (family == null) {
                    // D-1303: no data of a budget he left beyond what the snapshot itself reads (its name).
                    skipped.add(FamilyRestorePlanner.skipped(row.ledgerId(), row.name()));
                    continue;
                }
                FamilyPlan plan = family(family, row);
                atRevisions.put(family.ledgerId(), plan.head());
                planned.add(plan);
                familyCategories.putAll(plan.plan().categories());
                plan.plan().ownDeltas().forEach((account, byCurrency) -> byCurrency.forEach((currency, amount) ->
                        familyDeltas.computeIfAbsent(account, k -> new TreeMap<>()).merge(currency, amount,
                                BigDecimal::add)));
            }
        }
        Plan personal = compute(scope, "SNAPSHOT", target, targets, false, familyCategories, familyDeltas);
        Preview p = personal.preview();
        // D-1474, D-1477: his pending changes in a budget of the snapshot block the restore, whatever it writes.
        List<FamilyRestorePlanner.BudgetPreview> budgets = null;
        List<Budget> parts = new ArrayList<>();
        if (planned != null) {
            budgets = new ArrayList<>();
            for (FamilyPlan plan : planned) {
                FamilyRestorePlanner.Plan complete = plan.plan().withPending();
                budgets.add(complete.preview());
                parts.add(new Budget(plan.scope(), plan.m(), plan.head(), complete));
            }
        }
        Map<Long, Long> revisions = new LinkedHashMap<>();
        revisions.put(scope.ledgerId(), p.atRevision());
        revisions.putAll(atRevisions);
        boolean restorable = p.restorable() && (budgets == null
                || budgets.stream().allMatch(b -> b.blockers().isEmpty()));
        Preview book = new Preview(p.kind(), p.atRevision(), p.targetRevision(), restorable, p.counts(), p.items(),
                p.blockers(), revisions, budgets == null ? null : List.copyOf(budgets),
                skipped == null ? null : List.copyOf(skipped));
        return new Plan(book, personal.afterState(), personal.kept(), personal.changes(), List.copyOf(parts));
    }

    /**
     * The read-only plan of restoring a family budget's own snapshot (HIST-5 part b, ADR 0006 section 16): every record
     * and category of the budget back to its state at the snapshot's revision, whoever changed it (D-1458), planned by
     * {@link FamilyRestorePlanner} as a book restore's budget is (D-1292, D-1459), with D-1475's and D-1461's blockers.
     * Another ledger's snapshot, or none, is unknown. Nothing is written.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public FamilyRestorePlanner.FamilySnapshotPreview ofFamilySnapshot(LedgerScope family, long snapshotId) {
        return familySnapshot(family, snapshotId).preview();
    }

    /**
     * A family snapshot's plan for its restore (HIST-5 part c): the snapshot's name, the budget's plan made for every
     * member's changes (D-1458) and its preview, as {@link #ofFamilySnapshot} answers it.
     */
    public record FamilySnapshotPlan(String snapshotName, FamilyRestorePlanner.Plan plan,
            FamilyRestorePlanner.FamilySnapshotPreview preview) {
    }

    /** As {@link #ofFamilySnapshot}, with the plan the restore writes. Another ledger's snapshot, or none, is unknown. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public FamilySnapshotPlan familySnapshot(LedgerScope family, long snapshotId) {
        if (family.type() != LedgerType.SHARED) {
            throw new IllegalArgumentException("a family snapshot's preview is of a family budget");
        }
        record Row(BookLedger ledger, String snapshotName) {
        }
        Row row = jdbc.sql("""
                SELECT s.revision, s.name AS snapshot_name, l.name FROM snapshot s JOIN ledger l ON l.id = s.ledger_id
                WHERE s.id = :id AND s.ledger_id = :l""")
                .param("id", snapshotId).param("l", family.ledgerId())
                .query((r, n) -> new Row(new BookLedger(family.ledgerId(), r.getLong("revision"), r.getString("name")),
                        r.getString("snapshot_name")))
                .optional().orElseThrow(() -> new NotFoundException("Snapshot " + snapshotId + " not found"));
        FamilyPlan plan = family(family, row.ledger(), true);
        return new FamilySnapshotPlan(row.snapshotName(), plan.plan(),
                families.ofFamilySnapshot(family, plan.plan(), plan.m(), plan.head()));
    }

    /**
     * The family budgets of a book snapshot that he is ACTIVE in now, by ascending id, with the snapshot's revision of
     * each (D-1303, D-1316); none with the family switch off. Read without a lock: the restore locks them, then plans.
     */
    @Transactional(readOnly = true)
    public List<BookBudget> bookBudgets(LedgerScope scope, long snapshotId) {
        personalOnly(scope);
        if (!familySwitch.enabled()) {
            return List.of();
        }
        Map<Long, LedgerScope> active = new HashMap<>();
        access.families(scope.userId()).forEach(f -> active.put(f.ledgerId(), f));
        List<BookBudget> budgets = new ArrayList<>();
        for (BookLedger row : bookLedgers(scope, snapshotId)) {
            LedgerScope family = active.get(row.ledgerId());
            if (family != null) {
                budgets.add(new BookBudget(family, row.revision()));
            }
        }
        return List.copyOf(budgets);
    }

    /** A family budget of a book snapshot: its id, its revision at the snapshot (M) and its name. */
    private record BookLedger(long ledgerId, long revision, String name) {
    }

    private record FamilyPlan(LedgerScope scope, long m, long head, FamilyRestorePlanner.Plan plan) {
    }

    private List<BookLedger> bookLedgers(LedgerScope scope, long snapshotId) {
        return jdbc.sql("""
                SELECT sl.ledger_id, sl.revision, l.name
                FROM snapshot s
                JOIN snapshot_ledger sl ON sl.snapshot_id = s.id
                JOIN ledger l ON l.id = sl.ledger_id
                WHERE s.ledger_id = :l AND s.id = :id
                ORDER BY sl.ledger_id""")
                .param("l", scope.ledgerId()).param("id", snapshotId)
                .query((r, n) -> new BookLedger(r.getLong("ledger_id"), r.getLong("revision"), r.getString("name")))
                .list();
    }

    /**
     * One family budget's plan (D-1308 to D-1314, D-1325): its head, the D-1307 check at the head (the BEFORE_RESTORE
     * snapshot holds it), who changed each record after M (one grouped statement, D-1354), and the targets (one
     * DISTINCT ON over the candidates); the rest is {@link FamilyRestorePlanner}'s.
     */
    private FamilyPlan family(LedgerScope family, BookLedger row) {
        return family(family, row, false);
    }

    /**
     * As {@link #family(LedgerScope, BookLedger)}; with {@code everyone} (a family snapshot's restore, D-1458) every
     * record and category with a version after M is planned, whoever changed it: none is KEPT_OTHER_MEMBER.
     */
    private FamilyPlan family(LedgerScope family, BookLedger row, boolean everyone) {
        long f = family.ledgerId();
        long m = row.revision();
        long head = jdbc.sql("SELECT revision FROM ledger WHERE id = :f").param("f", f).query(Long.class).single();
        Map<RecordType, Long> counts = state.counts(family, head, LedgerState.FAMILY);
        boolean inconsistent = false;
        for (RecordType type : LedgerState.FAMILY) {
            if (jobs.liveIds(type, f).size() != counts.get(type)) {
                inconsistent = true;
            }
        }
        if (inconsistent) {
            return new FamilyPlan(family, m, head, families.plan(family, row.name(), m, List.of(), true));
        }
        record Changed(RecordType type, long id, boolean mine, String other) {
        }
        List<Changed> changed = jdbc.sql("""
                SELECT g.record_type, g.record_id, g.mine,
                       CASE WHEN g.other IS NULL THEN NULL
                            WHEN o.id IS NULL OR o.status = 'FORMER' THEN 'Former member'
                            ELSE o.display_name END AS other_name
                FROM (SELECT record_type, record_id,
                             bool_and(actor_member IS NOT DISTINCT FROM :me) AS mine,
                             -- seq counts one record's versions; each group is one record, so it orders them
                             (array_agg(actor_member ORDER BY revision DESC, seq DESC)
                                  FILTER (WHERE actor_member IS NOT NULL AND actor_member <> :me))[1] AS other
                      FROM record_version
                      WHERE ledger_id = :f AND revision > :m AND record_type IN ('FAMILY_RECORD', 'FAMILY_CATEGORY')
                      GROUP BY record_type, record_id) g
                LEFT JOIN ledger_member o ON o.id = g.other AND o.ledger_id = :f
                ORDER BY g.record_type, g.record_id""")
                .param("f", f).param("m", m).param("me", family.memberId())
                .query((r, n) -> new Changed(RecordType.valueOf(r.getString("record_type")), r.getLong("record_id"),
                        r.getBoolean("mine"), r.getString("other_name")))
                .list();
        Map<Key, Target> targets = new HashMap<>();
        Map<Key, String> causes = new HashMap<>();
        jdbc.sql("""
                SELECT DISTINCT ON (v.record_type, v.record_id) v.id, v.record_type, v.record_id, v.op,
                       v.content::text AS content, v.content_hash, v.cause
                FROM record_version v
                WHERE v.ledger_id = :f AND v.revision <= :m AND v.record_type IN ('FAMILY_RECORD', 'FAMILY_CATEGORY')
                  AND (v.record_type, v.record_id) IN (SELECT c.record_type, c.record_id FROM record_version c
                                                       WHERE c.ledger_id = :f AND c.revision > :m
                                                         AND c.record_type IN ('FAMILY_RECORD', 'FAMILY_CATEGORY'))
                ORDER BY v.record_type, v.record_id, v.revision DESC, v.seq DESC""")
                .param("f", f).param("m", m)
                .query((r, n) -> {
                    Key key = new Key(RecordType.valueOf(r.getString("record_type")), r.getLong("record_id"));
                    causes.put(key, r.getString("cause"));
                    return targets.put(key, new Target(r.getString("op"), read(r.getString("content")),
                            r.getBytes("content_hash"), r.getLong("id")));
                })
                .list();
        List<FamilyRestorePlanner.Candidate> candidates = new ArrayList<>();
        for (Changed c : changed) {
            Target t = targets.get(new Key(c.type(), c.id()));
            // A family record's removal keeps its content (deleted set); the planner reads the op and the flag.
            candidates.add(new FamilyRestorePlanner.Candidate(c.type(), c.id(), everyone || c.mine(),
                    everyone ? null : c.other(),
                    t == null ? null : t.op(), t == null ? null : t.content(), t == null ? null : t.hash(),
                    t == null ? null : t.id(), causes.get(new Key(c.type(), c.id()))));
        }
        return new FamilyPlan(family, m, head, families.plan(family, row.name(), m, candidates, false));
    }

    /** The plan of restoring one record to its version {@code seq} (target revision: that version's). */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Plan ofVersion(LedgerScope scope, RecordType type, long recordId, int seq) {
        personalOnly(scope);
        if (!LedgerState.PERSONAL.contains(type)) {
            throw new InvalidRequestException("Only entries, accounts, categories and counterparties can be restored "
                    + "from here", "RECORD_TYPE_UNSUPPORTED");
        }
        var row = jdbc.sql("""
                SELECT id, revision, op, content::text AS content, content_hash FROM record_version
                WHERE ledger_id = :l AND record_type = :t AND record_id = :id AND seq = :seq""")
                .param("l", scope.ledgerId()).param("t", type.name()).param("id", recordId).param("seq", seq)
                .query((r, n) -> new Object[] {r.getLong("revision"), r.getString("op"), r.getString("content"),
                        r.getBytes("content_hash"), r.getLong("id")})
                .optional().orElseThrow(() -> new NotFoundException("Version " + seq + " of " + type + " " + recordId
                        + " not found"));
        long revision = (long) row[0];
        Target target = target((String) row[1], (String) row[2], (byte[]) row[3], (Long) row[4]);
        Map<Key, Target> targets = new TreeMap<>();
        targets.put(new Key(type, recordId), target);
        return compute(scope, "VERSION", revision, targets, true, Map.of(), Map.of());
    }

    /**
     * The plan of restoring one family record to its version {@code seq} (HIST-4 part d-2, D-1330, D-1385 to D-1388):
     * the personal ledger (no record of it changes, but its own checks apply and a family payment may move money on
     * one of his accounts, D-1391) and the record's budget, planned by {@link FamilyRestorePlanner} with the chosen
     * version as the target. Every version after the chosen one (a higher seq) must be his own; else the blocker
     * FAMILY_CHANGED_BY_OTHER names the latest other actor (D-1354's names; "someone else" when none has an actor).
     *
     * @param family the record's budget, as the restorer (one he is ACTIVE in)
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Plan ofFamilyVersion(LedgerScope scope, LedgerScope family, long recordId, int seq) {
        personalOnly(scope);
        long f = family.ledgerId();
        // D-1402: the budget was found before this transaction; in its snapshot he must still be an ACTIVE member.
        boolean active = jdbc.sql("""
                SELECT EXISTS (SELECT FROM ledger_member WHERE id = :m AND ledger_id = :f AND status = 'ACTIVE')""")
                .param("m", family.memberId()).param("f", f).query(Boolean.class).single();
        if (!active) {
            throw new NotFoundException("Family record " + recordId + " not found");
        }
        var row = jdbc.sql("""
                SELECT id, revision, op, content::text AS content, content_hash, cause FROM record_version
                WHERE ledger_id = :f AND record_type = 'FAMILY_RECORD' AND record_id = :id AND seq = :seq""")
                .param("f", f).param("id", recordId).param("seq", seq)
                .query((r, n) -> new Object[] {r.getLong("revision"), r.getString("op"), r.getString("content"),
                        r.getBytes("content_hash"), r.getLong("id"), r.getString("cause")})
                .optional().orElseThrow(() -> new NotFoundException("Version " + seq + " of family record " + recordId
                        + " not found"));
        long revision = (long) row[0];
        record LedgerRow(String name, long head) {
        }
        LedgerRow ledgerRow = jdbc.sql("SELECT name, revision FROM ledger WHERE id = :f").param("f", f)
                .query((r, n) -> new LedgerRow(r.getString("name"), r.getLong("revision"))).single();
        Map<RecordType, Long> counts = state.counts(family, ledgerRow.head(), LedgerState.FAMILY);
        boolean inconsistent = false;
        for (RecordType type : LedgerState.FAMILY) {
            if (jobs.liveIds(type, f).size() != counts.get(type)) {
                inconsistent = true;
            }
        }
        // D-1386: the versions after the chosen one, by seq (a BASELINE takes revision - 1, so not by revision).
        record After(Boolean mine, String other, boolean anyOther) {
        }
        After after = jdbc.sql("""
                SELECT g.mine, g.other IS NOT NULL AS any_other,
                       CASE WHEN g.other IS NULL THEN NULL
                            WHEN o.id IS NULL OR o.status = 'FORMER' THEN 'Former member'
                            ELSE o.display_name END AS other_name
                FROM (SELECT bool_and(actor_member IS NOT DISTINCT FROM :me) AS mine,
                             (array_agg(actor_member ORDER BY seq DESC)
                                  FILTER (WHERE actor_member IS NOT NULL AND actor_member <> :me))[1] AS other
                      FROM record_version
                      WHERE ledger_id = :f AND record_type = 'FAMILY_RECORD' AND record_id = :id AND seq > :seq) g
                LEFT JOIN ledger_member o ON o.id = g.other AND o.ledger_id = :f""")
                .param("f", f).param("id", recordId).param("seq", seq).param("me", family.memberId())
                .query((r, n) -> new After(r.getObject("mine", Boolean.class), r.getString("other_name"),
                        r.getBoolean("any_other")))
                .single();
        FamilyRestorePlanner.Candidate candidate = new FamilyRestorePlanner.Candidate(RecordType.FAMILY_RECORD,
                recordId, true, null, (String) row[1], read((String) row[2]), (byte[]) row[3], (Long) row[4],
                (String) row[5]);
        FamilyRestorePlanner.Plan part = families.plan(family, ledgerRow.name(), revision,
                inconsistent ? List.of() : List.of(candidate), inconsistent, recordId);
        // A record changed by someone else is refused as a whole: its family writes don't count for D-1384 (D-1393).
        Plan personal = compute(scope, "VERSION", revision, new TreeMap<>(), true, Map.of(),
                Boolean.FALSE.equals(after.mine()) ? Map.of() : part.ownDeltas());
        part = part.withPending();
        if (Boolean.FALSE.equals(after.mine())) {
            part = part.withBlocker(new Blocker(RecordType.FAMILY_RECORD.name(), recordId, FAMILY_CHANGED_BY_OTHER,
                    "family record %d was changed by %s after this version; it can't be restored".formatted(recordId,
                            after.other() == null ? "someone else" : after.other())));
        }
        Preview p = personal.preview();
        Map<Long, Long> revisions = new LinkedHashMap<>();
        revisions.put(scope.ledgerId(), p.atRevision());
        revisions.put(f, ledgerRow.head());
        boolean restorable = p.restorable() && part.preview().blockers().isEmpty();
        Preview preview = new Preview(p.kind(), p.atRevision(), p.targetRevision(), restorable, p.counts(), p.items(),
                p.blockers(), revisions, List.of(part.preview()), null);
        return new Plan(preview, personal.afterState(), personal.kept(), personal.changes(),
                List.of(new Budget(family, revision, ledgerRow.head(), part)));
    }

    /** Whether a version's operation removes its record (DELETE or ARCHIVE). */
    private static boolean removal(String op) {
        return "DELETE".equals(op) || "ARCHIVE".equals(op);
    }

    private Target target(String op, String content, byte[] hash, Long id) {
        return new Target(op, removal(op) ? null : read(content), hash, id);
    }

    private static Map<String, Object> read(String json) {
        try {
            return JSON.readValue(json, MAP);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("A stored version isn't JSON", e);
        }
    }

    /**
     * @param familyCategories the family categories a book restore's family part changes: the content after the plan,
     *        or null for one it removes (D-1314: a personal entry is checked against them)
     */
    private Plan compute(LedgerScope scope, String kind, long target, Map<Key, Target> targets, boolean single,
            Map<Long, Map<String, Object>> familyCategories, Map<Long, Map<String, BigDecimal>> familyDeltas) {
        long ledger = scope.ledgerId();
        List<Blocker> blockers = new ArrayList<>();
        long atRevision = jdbc.sql("SELECT revision FROM ledger WHERE id = :l").param("l", ledger)
                .query(Long.class).single();

        // The state the BEFORE_RESTORE snapshot would hold must be consistent, and there must be room for it (D-1222).
        Map<RecordType, Long> counts = state.counts(scope, atRevision);
        for (RecordType type : LedgerState.PERSONAL) {
            if (jobs.liveIds(type, ledger).size() != counts.get(type)) {
                blockers.add(new Blocker(null, null, SnapshotService.HISTORY_INCONSISTENT,
                        "The history of your data doesn't match it yet; try again later"));
                break;
            }
        }
        long snapshots = jdbc.sql("SELECT count(*) FROM snapshot WHERE ledger_id = :l").param("l", ledger)
                .query(Long.class).single();
        if (snapshots >= SnapshotService.CAP) {
            blockers.add(new Blocker(null, null, SnapshotService.LIMIT_REACHED, "The ledger has "
                    + SnapshotService.CAP + " snapshots, so there is no room for the snapshot taken before a restore"));
        }

        // The live state, set-based, and the references the derived rows (not records) hold.
        EnumMap<RecordType, Map<Long, Map<String, Object>>> live = new EnumMap<>(RecordType.class);
        for (RecordType type : LedgerState.PERSONAL) {
            live.put(type, contents.loadAll(type, ledger));
        }
        Map<Long, AccountInfo> derivedAccounts = new HashMap<>();
        Map<Long, String> derivedCodes = new HashMap<>();
        jdbc.sql("""
                SELECT id, code, type, requires_counterparty FROM account
                WHERE ledger_id = :l AND (family_ledger_id IS NOT NULL OR code = 'UNSPECIFIED_PAYMENTS')""")
                .param("l", ledger)
                .query((r, n) -> {
                    derivedAccounts.put(r.getLong("id"), new AccountInfo(r.getString("code"),
                            AccountType.valueOf(r.getString("type")), r.getBoolean("requires_counterparty")));
                    derivedCodes.put(r.getLong("id"), r.getString("code"));
                    return null;
                }).list();
        Map<Long, boolean[]> derivedUse = new HashMap<>();
        Map<Long, Set<Key>> derivedRefs = derivedRefs(scope, derivedUse);
        Map<Long, Map<String, Object>> categories = new HashMap<>(live.get(RecordType.CATEGORY));
        categories.putAll(externalCategories(scope));
        familyCategories.forEach((id, content) -> {
            if (content == null) {
                categories.remove(id);
            } else {
                categories.put(id, content);
            }
        });

        // The state after the plan: the live records, with the changed ones replaced by their targets.
        EnumMap<RecordType, Map<Long, Map<String, Object>>> after = new EnumMap<>(RecordType.class);
        for (RecordType type : LedgerState.PERSONAL) {
            after.put(type, new LinkedHashMap<>(live.get(type)));
        }
        Map<Key, Outcome> outcomes = new TreeMap<>();
        Map<Key, Integer> referenceCounts = new HashMap<>();
        for (Map.Entry<Key, Target> change : targets.entrySet()) {
            Key key = change.getKey();
            Target version = change.getValue();
            Map<String, Object> now = live.get(key.type()).get(key.id());
            if (key.type() == RecordType.ACCOUNT && derivedAccounts.containsKey(key.id())) {
                blockers.add(new Blocker(key.type().name(), key.id(), DERIVED_RECORD,
                        "The account " + key.id() + " belongs to a family budget and can't be restored"));
                continue;
            }
            if (version != null && !removal(version.op())) {
                if (now == null) {
                    after.get(key.type()).put(key.id(), version.content());
                    outcomes.put(key, Outcome.RETURNED);
                } else if (Arrays.equals(version.hash(), Canonical.hash(now))) {
                    outcomes.put(key, Outcome.UNCHANGED);
                } else {
                    after.get(key.type()).put(key.id(), version.content());
                    outcomes.put(key, Outcome.RESTORED);
                }
            } else if (now == null) {
                outcomes.put(key, Outcome.UNCHANGED);
            } else {
                after.get(key.type()).remove(key.id());
                outcomes.put(key, version == null ? Outcome.ARCHIVED : Outcome.DELETED);
            }
        }

        // A removed account, category or counterparty stays (KEPT, rule 12, D-1221) while a posting after the plan uses it.
        Map<Key, Integer> uses = referencedBy(after.get(RecordType.ENTRY), derivedRefs);
        for (Map.Entry<Key, Outcome> change : outcomes.entrySet()) {
            Key key = change.getKey();
            boolean removed = change.getValue() == Outcome.DELETED || change.getValue() == Outcome.ARCHIVED;
            int users = uses.getOrDefault(key, 0);
            if (removed && key.type() != RecordType.ENTRY && users > 0) {
                change.setValue(Outcome.KEPT);
                referenceCounts.put(key, users);
                after.get(key.type()).put(key.id(), live.get(key.type()).get(key.id()));
            }
        }

        // A restored account or category must still fit the postings that use it after the plan (D-1379): an account's
        // type and whether it requires a counterparty, and a category's type, never change through a save, and
        // account_check_postings would refuse the write. Checked in memory, so no statement is added.
        for (Map.Entry<Key, Outcome> change : outcomes.entrySet()) {
            Key key = change.getKey();
            if (change.getValue() != Outcome.RESTORED) {
                continue;
            }
            // RESTORED is given above only where the record is live (now != null), so its live content is there.
            Map<String, Object> was = live.get(key.type()).get(key.id());
            Map<String, Object> will = after.get(key.type()).get(key.id());
            boolean typeChanges = !java.util.Objects.equals(was.get("type"), will.get("type"));
            boolean ruleChanges = !java.util.Objects.equals(was.get("requiresCounterparty"),
                    will.get("requiresCounterparty"));
            if (key.type() == RecordType.ACCOUNT && (typeChanges || ruleChanges)) {
                String problem = accountMisfit(key.id(), will, typeChanges, ruleChanges, after.get(RecordType.ENTRY),
                        derivedUse.get(key.id()));
                if (problem != null) {
                    blockers.add(new Blocker(key.type().name(), key.id(), INVALID_TARGET, problem));
                }
            } else if (key.type() == RecordType.CATEGORY && !java.util.Objects.equals(was.get("type"), will.get("type"))) {
                String problem = categoryMisfit(key.id(), will, after.get(RecordType.ENTRY));
                if (problem != null) {
                    blockers.add(new Blocker(key.type().name(), key.id(), INVALID_TARGET, problem));
                }
            }
        }

        holdsMoney(scope, live, after, outcomes, familyDeltas, blockers);

        // The restored entries must pass the rules a save passes, against the state after the plan (D-1225 aside).
        for (Map.Entry<Key, Outcome> change : outcomes.entrySet()) {
            Key key = change.getKey();
            if (key.type() != RecordType.ENTRY || (change.getValue() != Outcome.RESTORED
                    && change.getValue() != Outcome.RETURNED)) {
                continue;
            }
            Map<String, Object> content = after.get(RecordType.ENTRY).get(key.id());
            EntryDraft draft = draft(content);
            LedgerReferences refs = references(after, categories, derivedAccounts);
            List<Blocker> missing = new ArrayList<>();
            // A single record's restore doesn't bring back a reference it needs (D-1223): a missing or archived one
            // is a blocker. Derived accounts and family categories are no records of this ledger, so only their
            // existence counts.
            for (long id : draft.accountIds()) {
                if (!refs.accounts().containsKey(id)
                        || single && !derivedAccounts.containsKey(id) && archived(after.get(RecordType.ACCOUNT).get(id))) {
                    missing.add(reference(key, RecordType.ACCOUNT, id));
                }
            }
            for (long id : draft.categoryIds()) {
                if (!categories.containsKey(id) || single && archived(categories.get(id))) {
                    missing.add(reference(key, RecordType.CATEGORY, id));
                }
            }
            for (long id : draft.counterpartyIds()) {
                if (!refs.counterparties().contains(id)
                        || single && archived(after.get(RecordType.COUNTERPARTY).get(id))) {
                    missing.add(reference(key, RecordType.COUNTERPARTY, id));
                }
            }
            if (!missing.isEmpty()) {
                blockers.addAll(missing);
                continue;
            }
            for (String violation : VALIDATOR.violations(draft, refs)) {
                blockers.add(new Blocker(RecordType.ENTRY.name(), key.id(), INVALID_TARGET, violation));
            }
        }

        // An entry a family budget posted (a live system-owned link) changes only through its family record
        // (journal_entry_family_guard): a restore that would update or remove it is refused, never a failed write.
        List<Long> touched = outcomes.entrySet().stream().filter(c -> c.getKey().type() == RecordType.ENTRY
                && (c.getValue() == Outcome.RESTORED || c.getValue() == Outcome.DELETED
                        || c.getValue() == Outcome.ARCHIVED)).map(c -> c.getKey().id()).toList();
        if (!touched.isEmpty()) {
            jdbc.sql("""
                    SELECT DISTINCT l.entry_id FROM family_entry_link l JOIN journal_entry e ON e.id = l.entry_id
                    WHERE e.ledger_id = :l AND l.system_owned AND l.detached_at IS NULL AND l.entry_id IN (:ids)
                    ORDER BY l.entry_id""")
                    .param("l", ledger).param("ids", touched).query(Long.class).list()
                    .forEach(id -> blockers.add(new Blocker(RecordType.ENTRY.name(), id, FAMILY_GUARDED, "entry " + id
                            + " was posted from a family budget and changes only through its family record")));
        }

        // Unique keys (D-1225): two rows of the state after the plan with one key are refused, whatever the order.
        Map<String, List<Key>> byKey = new TreeMap<>();
        after.get(RecordType.ACCOUNT).forEach((id, c) -> byKey.computeIfAbsent("account code "
                + c.get("code"), k -> new ArrayList<>()).add(new Key(RecordType.ACCOUNT, id)));
        derivedCodes.forEach((id, code) -> byKey.computeIfAbsent("account code " + code, k -> new ArrayList<>())
                .add(new Key(RecordType.ACCOUNT, id)));
        after.get(RecordType.CATEGORY).forEach((id, c) -> byKey.computeIfAbsent("category code " + c.get("code"),
                k -> new ArrayList<>()).add(new Key(RecordType.CATEGORY, id)));
        after.get(RecordType.COUNTERPARTY).forEach((id, c) -> byKey.computeIfAbsent("counterparty name "
                + String.valueOf(c.get("name")).toLowerCase(Locale.ROOT), k -> new ArrayList<>())
                .add(new Key(RecordType.COUNTERPARTY, id)));
        after.get(RecordType.ENTRY).forEach((id, c) -> {
            if (c.get("externalRef") != null) {
                byKey.computeIfAbsent("entry external ref " + c.get("externalRef"), k -> new ArrayList<>())
                        .add(new Key(RecordType.ENTRY, id));
            }
        });
        for (List<Key> same : byKey.values()) {
            if (same.size() < 2) {
                continue;
            }
            for (Key key : same) {
                Outcome outcome = outcomes.get(key);
                if (outcome == Outcome.RESTORED || outcome == Outcome.RETURNED) {
                    Key other = same.stream().filter(k -> !k.equals(key)).findFirst().orElseThrow();
                    blockers.add(new Blocker(key.type().name(), key.id(), KEY_COLLISION, key.type().name().toLowerCase(Locale.ROOT)
                            + " " + key.id() + " has the same unique key as " + other.type().name().toLowerCase(Locale.ROOT)
                            + " " + other.id()));
                }
            }
        }

        Map<RecordType, Map<Long, Change>> changes = new EnumMap<>(RecordType.class);
        LedgerState.PERSONAL.forEach(t -> changes.put(t, new TreeMap<>()));
        outcomes.forEach((key, outcome) -> {
            Target version = targets.get(key);
            changes.get(key.type()).put(key.id(), new Change(outcome, version == null ? null : version.id(),
                    version == null ? null : version.content()));
        });
        return new Plan(preview(kind, atRevision, target, outcomes, referenceCounts, blockers), toCanonical(after),
                kept(outcomes), changes, List.of());
    }

    /**
     * D-1384, D-1391: a restore may not leave an account archived while it holds money, as an archive through the API
     * may not (D-366, {@link com.example.financetracker.ledger.domain.Money#roundsToZero}). The balance after the plan
     * is the one of all its postings now, less those of the entries the plan changes or removes, plus those of the
     * entries it restores, plus what the family part does to his payment sides on it. An account that is archived and
     * holds money already now (legacy) doesn't block. One statement, and only when an account is archived after the plan.
     */
    private void holdsMoney(LedgerScope scope, EnumMap<RecordType, Map<Long, Map<String, Object>>> live,
            EnumMap<RecordType, Map<Long, Map<String, Object>>> after, Map<Key, Outcome> outcomes,
            Map<Long, Map<String, BigDecimal>> familyDeltas, List<Blocker> blockers) {
        List<Long> archivedAfter = after.get(RecordType.ACCOUNT).entrySet().stream()
                .filter(e -> Boolean.TRUE.equals(e.getValue().get("archived"))).map(Map.Entry::getKey).sorted()
                .toList();
        if (archivedAfter.isEmpty()) {
            return;
        }
        Map<Long, Map<String, BigDecimal>> now = new HashMap<>();
        jdbc.sql("""
                SELECT p.account_id, p.currency, sum(p.amount) AS amount
                FROM posting p JOIN journal_entry e ON e.id = p.entry_id
                WHERE e.ledger_id = :l AND p.account_id IN (:ids)
                GROUP BY p.account_id, p.currency""")
                .param("l", scope.ledgerId()).param("ids", archivedAfter)
                .query((r, n) -> now.computeIfAbsent(r.getLong("account_id"), k -> new TreeMap<>())
                        .put(r.getString("currency"), r.getBigDecimal("amount")))
                .list();
        Map<Long, Map<String, BigDecimal>> then = new HashMap<>();
        now.forEach((id, byCurrency) -> then.put(id, new TreeMap<>(byCurrency)));
        outcomes.forEach((key, outcome) -> {
            if (key.type() != RecordType.ENTRY || outcome == Outcome.UNCHANGED || outcome == Outcome.KEPT) {
                return;
            }
            addPostings(then, live.get(RecordType.ENTRY).get(key.id()), true);
            addPostings(then, after.get(RecordType.ENTRY).get(key.id()), false);
        });
        familyDeltas.forEach((id, byCurrency) -> byCurrency.forEach((currency, amount) ->
                then.computeIfAbsent(id, k -> new TreeMap<>()).merge(currency, amount, BigDecimal::add)));
        for (long id : archivedAfter) {
            Map<String, Object> account = after.get(RecordType.ACCOUNT).get(id);
            Map<String, BigDecimal> remaining = held(then.get(id));
            if (remaining.isEmpty()) {
                continue;
            }
            Map<String, Object> was = live.get(RecordType.ACCOUNT).get(id);
            if (was != null && Boolean.TRUE.equals(was.get("archived")) && !held(now.get(id)).isEmpty()) {
                continue; // archived with money before the restore: left as it is
            }
            boolean asset = "ASSET".equals(account.get("type"));
            String amounts = remaining.entrySet().stream()
                    .map(e -> com.example.financetracker.ledger.domain.Money.normalize(asset ? e.getValue()
                            : e.getValue().negate()).toPlainString() + " " + e.getKey())
                    .collect(Collectors.joining(", "));
            blockers.add(new Blocker(RecordType.ACCOUNT.name(), id, INVALID_TARGET, ("account %d (%s) would be "
                    + "archived while it holds %s; an account is archived only once it holds nothing")
                    .formatted(id, account.get("name"), amounts)));
        }
    }

    private static void addPostings(Map<Long, Map<String, BigDecimal>> balances, Map<String, Object> entry,
            boolean subtract) {
        if (entry == null) {
            return;
        }
        for (Object posting : postings(entry)) {
            Map<?, ?> p = (Map<?, ?>) posting;
            Long account = asLong(p.get("account"));
            if (account == null || p.get("amount") == null) {
                continue;
            }
            BigDecimal amount = asDecimal(p.get("amount"));
            balances.computeIfAbsent(account, k -> new TreeMap<>()).merge((String) p.get("currency"),
                    subtract ? amount.negate() : amount, BigDecimal::add);
        }
    }

    /** The currencies whose balance doesn't round to 0 at their minor unit (D-366). */
    private static Map<String, BigDecimal> held(Map<String, BigDecimal> balances) {
        Map<String, BigDecimal> held = new TreeMap<>();
        if (balances != null) {
            balances.forEach((currency, amount) -> {
                if (!com.example.financetracker.ledger.domain.Money.roundsToZero(amount, currency)) {
                    held.put(currency, amount);
                }
            });
        }
        return held;
    }

    /** Why an account's restored type or counterparty rule breaks a posting that uses it after the plan, or null. */
    private static String accountMisfit(long id, Map<String, Object> account, boolean typeChanges,
            boolean ruleChanges, Map<Long, Map<String, Object>> entries, boolean[] derived) {
        // Only the rule whose field the restore changes: the other one held on the live account already.
        boolean equity = !typeChanges || "EQUITY".equals(account.get("type"));
        boolean counterparty = ruleChanges && Boolean.TRUE.equals(account.get("requiresCounterparty"));
        for (Map.Entry<Long, Map<String, Object>> entry : new TreeMap<>(entries).entrySet()) {
            for (Object posting : postings(entry.getValue())) {
                Map<?, ?> p = (Map<?, ?>) posting;
                if (!Long.valueOf(id).equals(asLong(p.get("account")))) {
                    continue;
                }
                if (!equity && p.get("category") != null) {
                    return "account " + id + " can't be restored: entry " + entry.getKey()
                            + " has a posting with a category on it, which needs an EQUITY account";
                }
                if (counterparty && p.get("counterparty") == null) {
                    return "account " + id + " can't be restored: entry " + entry.getKey()
                            + " has a posting on it without a counterparty, which it would require";
                }
            }
        }
        if (derived != null && (!equity && derived[0] || counterparty && derived[1])) {
            return "account " + id + " can't be restored: a family budget's entry has a posting on it that the restored "
                    + "account would not allow";
        }
        return null;
    }

    /** Why a category's restored type breaks an entry that uses it after the plan, or null. */
    private static String categoryMisfit(long id, Map<String, Object> category, Map<Long, Map<String, Object>> entries) {
        String type = String.valueOf(category.get("type"));
        for (Map.Entry<Long, Map<String, Object>> entry : new TreeMap<>(entries).entrySet()) {
            // An entry may have no kind (journal_entry.kind is nullable); then, as for the validator, no type is needed.
            Object kind = entry.getValue().get("kind");
            CategoryType wanted = kind == null ? null : EntryKind.valueOf(kind.toString()).categoryType();
            if (wanted == null || wanted.name().equals(type)) {
                continue;
            }
            for (Object posting : postings(entry.getValue())) {
                if (Long.valueOf(id).equals(asLong(((Map<?, ?>) posting).get("category")))) {
                    return "category " + id + " can't be restored: entry " + entry.getKey() + " is "
                            + wanted.name().toLowerCase(Locale.ROOT) + " and uses it, so it must stay "
                            + wanted.name().toLowerCase(Locale.ROOT);
                }
            }
        }
        return null;
    }

    private static Blocker reference(Key entry, RecordType type, long id) {
        return new Blocker(type.name(), id, REFERENCE_MISSING, "entry " + entry.id() + " uses " + type.name()
                .toLowerCase(Locale.ROOT) + " " + id + ", which is missing or archived; restore that record first");
    }

    private static boolean archived(Map<String, Object> row) {
        return row == null || Boolean.TRUE.equals(row.get("archived"));
    }

    private Preview preview(String kind, long atRevision, long target, Map<Key, Outcome> outcomes,
            Map<Key, Integer> referenceCounts, List<Blocker> blockers) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        Map<String, List<Item>> items = new LinkedHashMap<>();
        for (Outcome outcome : Outcome.values()) {
            counts.put(outcome.name(), 0);
            items.put(outcome.name(), new ArrayList<>());
        }
        for (Map.Entry<Key, Outcome> change : outcomes.entrySet()) {
            Key key = change.getKey();
            String name = change.getValue().name();
            counts.merge(name, 1, Integer::sum);
            List<Item> list = items.get(name);
            if (list.size() < ITEM_LIMIT) {
                list.add(new Item(key.type().name(), key.id(), referenceCounts.get(key)));
            }
        }
        return new Preview(kind, atRevision, target, blockers.isEmpty(), counts, items, List.copyOf(blockers), null,
                null, null);
    }

    private static Map<RecordType, Set<Long>> kept(Map<Key, Outcome> outcomes) {
        Map<RecordType, Set<Long>> kept = new EnumMap<>(RecordType.class);
        LedgerState.PERSONAL.forEach(t -> kept.put(t, new HashSet<>()));
        outcomes.forEach((key, outcome) -> {
            if (outcome == Outcome.KEPT) {
                kept.get(key.type()).add(key.id());
            }
        });
        return kept;
    }

    private static Map<RecordType, Map<Long, String>> toCanonical(EnumMap<RecordType, Map<Long, Map<String, Object>>> after) {
        Map<RecordType, Map<Long, String>> text = new EnumMap<>(RecordType.class);
        after.forEach((type, rows) -> {
            Map<Long, String> canonical = new TreeMap<>();
            rows.forEach((id, content) -> canonical.put(id, Canonical.text(content)));
            text.put(type, canonical);
        });
        return text;
    }

    /** How many entries of the state after the plan (and the derived ones, which stay) use each reference row. */
    private static Map<Key, Integer> referencedBy(Map<Long, Map<String, Object>> entries,
            Map<Long, Set<Key>> derived) {
        Map<Key, Integer> uses = new HashMap<>();
        entries.forEach((id, content) -> refsOf(content).forEach(key -> uses.merge(key, 1, Integer::sum)));
        derived.forEach((id, keys) -> keys.forEach(key -> uses.merge(key, 1, Integer::sum)));
        return uses;
    }

    private static Set<Key> refsOf(Map<String, Object> entry) {
        Set<Key> refs = new HashSet<>();
        Long payee = asLong(entry.get("payee"));
        if (payee != null) {
            refs.add(new Key(RecordType.COUNTERPARTY, payee));
        }
        for (Object posting : postings(entry)) {
            Map<?, ?> p = (Map<?, ?>) posting;
            addKey(refs, RecordType.ACCOUNT, asLong(p.get("account")));
            addKey(refs, RecordType.CATEGORY, asLong(p.get("category")));
            addKey(refs, RecordType.COUNTERPARTY, asLong(p.get("counterparty")));
        }
        return refs;
    }

    private static void addKey(Set<Key> refs, RecordType type, Long id) {
        if (id != null) {
            refs.add(new Key(type, id));
        }
    }

    /**
     * @param use filled per account with what the derived postings on it hold: [0] one with a category, [1] one without
     *        a counterparty (D-1379)
     */
    private Map<Long, Set<Key>> derivedRefs(LedgerScope scope, Map<Long, boolean[]> use) {
        long ledger = scope.ledgerId();
        Map<Long, Set<Key>> refs = new HashMap<>();
        jdbc.sql("""
                SELECT e.id, e.payee_id, p.account_id, p.category_id, p.counterparty_id
                FROM journal_entry e LEFT JOIN posting p ON p.entry_id = e.id
                WHERE e.ledger_id = :l AND e.kind LIKE 'FAMILY\\_%'""")
                .param("l", ledger)
                .query((r, n) -> {
                    Set<Key> set = refs.computeIfAbsent(r.getLong("id"), k -> new HashSet<>());
                    addKey(set, RecordType.COUNTERPARTY, r.getObject("payee_id", Long.class));
                    addKey(set, RecordType.ACCOUNT, r.getObject("account_id", Long.class));
                    addKey(set, RecordType.CATEGORY, r.getObject("category_id", Long.class));
                    addKey(set, RecordType.COUNTERPARTY, r.getObject("counterparty_id", Long.class));
                    Long account = r.getObject("account_id", Long.class);
                    if (account != null) {
                        boolean[] flags = use.computeIfAbsent(account, k -> new boolean[2]);
                        flags[0] |= r.getObject("category_id", Long.class) != null;
                        flags[1] |= r.getObject("counterparty_id", Long.class) == null;
                    }
                    return null;
                }).list();
        return refs;
    }

    /** The categories of the family budgets the user is an ACTIVE member of: a personal entry may use one (D-11). */
    private Map<Long, Map<String, Object>> externalCategories(LedgerScope scope) {
        List<Long> families = access.families(scope.userId()).stream().map(LedgerScope::ledgerId).toList();
        Map<Long, Map<String, Object>> rows = new HashMap<>();
        if (!families.isEmpty()) {
            jdbc.sql("SELECT id, code, name, type, archived_at IS NOT NULL AS archived FROM category "
                            + "WHERE ledger_id IN (:ls)")
                    .param("ls", families)
                    .query((r, n) -> rows.put(r.getLong("id"), RecordContents.categoryContent(r))).list();
        }
        return rows;
    }

    private static LedgerReferences references(EnumMap<RecordType, Map<Long, Map<String, Object>>> after,
            Map<Long, Map<String, Object>> categories, Map<Long, AccountInfo> derivedAccounts) {
        Map<Long, AccountInfo> accounts = new HashMap<>(derivedAccounts);
        after.get(RecordType.ACCOUNT).forEach((id, c) -> accounts.put(id, new AccountInfo((String) c.get("code"),
                AccountType.valueOf((String) c.get("type")), Boolean.TRUE.equals(c.get("requiresCounterparty")))));
        Map<Long, CategoryInfo> infos = categories.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey,
                e -> new CategoryInfo((String) e.getValue().get("code"),
                        CategoryType.valueOf((String) e.getValue().get("type")))));
        return new LedgerReferences(accounts, infos, after.get(RecordType.COUNTERPARTY).keySet());
    }

    /** The entry's content as a draft for {@link LedgerValidator}, from a stored version or a live record. */
    private static EntryDraft draft(Map<String, Object> content) {
        List<PostingLine> lines = new ArrayList<>();
        for (Object posting : postings(content)) {
            Map<?, ?> p = (Map<?, ?>) posting;
            lines.add(new PostingLine(asLong(p.get("account")), (String) p.get("currency"), asDecimal(p.get("amount")),
                    asLong(p.get("category")), asLong(p.get("counterparty"))));
        }
        Object kind = content.get("kind"); // nullable, as journal_entry.kind
        return new EntryDraft(asDate(content.get("date")), kind == null ? null : EntryKind.valueOf(kind.toString()),
                asLong(content.get("payee")), (String) content.get("memo"), lines);
    }

    private static List<?> postings(Map<String, Object> entry) {
        return entry.get("postings") instanceof List<?> list ? list : List.of();
    }

    private static Long asLong(Object value) {
        return switch (value) {
            case null -> null;
            case Number n -> n.longValue();
            default -> Long.parseLong(value.toString());
        };
    }

    private static BigDecimal asDecimal(Object value) {
        return value == null ? null : value instanceof BigDecimal d ? d : new BigDecimal(value.toString());
    }

    private static LocalDate asDate(Object value) {
        return value == null ? null : value instanceof LocalDate d ? d : LocalDate.parse(value.toString());
    }

    /** The versions of the ledger after N: one (type, id) each. */
    private Set<Key> changedSince(LedgerScope scope, long revision) {
        long ledger = scope.ledgerId();
        Set<Key> keys = new HashSet<>();
        jdbc.sql("""
                SELECT DISTINCT record_type, record_id FROM record_version
                WHERE ledger_id = :l AND revision > :n AND record_type IN (:types)""")
                .param("l", ledger).param("n", revision).param("types", names())
                .query((r, n) -> keys.add(new Key(RecordType.valueOf(r.getString("record_type")), r.getLong("record_id"))))
                .list();
        return keys;
    }

    /** The latest version of every record at or before N, as {@link LedgerState#LATEST} picks it, with its hash. */
    private Map<Key, Target> latestAt(LedgerScope scope, long revision) {
        long ledger = scope.ledgerId();
        Map<Key, Target> latest = new HashMap<>();
        jdbc.sql("""
                SELECT DISTINCT ON (record_type, record_id) id, record_type, record_id, op, content::text AS content,
                       content_hash
                FROM record_version
                WHERE ledger_id = :l AND revision <= :n AND record_type IN (:types)
                ORDER BY record_type, record_id, revision DESC, seq DESC""")
                .param("l", ledger).param("n", revision).param("types", names())
                .query((r, n) -> latest.put(new Key(RecordType.valueOf(r.getString("record_type")), r.getLong("record_id")),
                        target(r.getString("op"), r.getString("content"), r.getBytes("content_hash"), r.getLong("id"))))
                .list();
        return latest;
    }

    private static List<String> names() {
        return LedgerState.PERSONAL.stream().map(Enum::name).toList();
    }

    private static void personalOnly(LedgerScope scope) {
        if (scope.type() != LedgerType.PERSONAL) {
            throw new ConflictException("A family budget has no restores yet", SnapshotService.FAMILY_UNSUPPORTED);
        }
    }
}
