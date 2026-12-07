package com.example.financetracker.ledger.history;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

import com.example.financetracker.ledger.ConflictException;
import com.example.financetracker.ledger.InvalidRequestException;
import com.example.financetracker.ledger.NotFoundException;
import com.example.financetracker.ledger.access.LedgerScope;
import com.example.financetracker.ledger.access.LedgerType;
import com.example.financetracker.ledger.family.FamilyAcceptance;
import com.example.financetracker.ledger.family.FamilyAcceptanceSwitch;
import com.example.financetracker.ledger.family.FamilyRestorePlanner;
import com.example.financetracker.ledger.family.FamilyRestoreWriter;
import com.example.financetracker.ledger.family.posting.FamilyPostingService;
import com.example.financetracker.ledger.history.HistoryService.RestoreWrite;
import com.example.financetracker.ledger.history.RestorePlanner.Change;
import com.example.financetracker.ledger.history.RestorePlanner.Outcome;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * A snapshot's restore, all or nothing (ADR 0006, 6.3, 6.8, 15.5, 15.13; HIST-4 parts 2b and c, D-1009 to D-1011,
 * D-1226 to D-1232, D-1316 to D-1324, D-1359 to D-1366): in one READ COMMITTED transaction, the locks of every ledger of
 * the book (family budgets, their candidate records, the members' personal ledgers), the stale check, the plan of
 * {@link RestorePlanner} again, the BEFORE_RESTORE book snapshot, the family writes per budget
 * ({@link FamilyRestoreWriter}), the personal writes with one revision, the sync stamps, one run per ledger written with
 * its items, the RESTORE events and the family notifications. KEPT, UNCHANGED and KEPT_OTHER_MEMBER records are never
 * written, nor any derived row except through a family record's posting.
 */
@Service
public class RestoreService {

    public static final String STALE = "RESTORE_STALE";
    public static final String EVENT = "RESTORE";
    private static final String STALE_MESSAGE = "The ledger changed since the preview; preview again";

    /**
     * The answer of a restore: the personal plan's count per outcome, and with the family switch on each family budget
     * the restore wrote to (HIST-4 part c, D-1320); {@code families} is null, and left out of the JSON, when none. A
     * family snapshot's restore also says how many of the restorer's own payments it moved to "Payments without a
     * specified account" ({@code ownPaymentLater} and its text, only above 0, D-1515).
     */
    public record Result(long runId, long revision, long beforeSnapshotId, Map<String, Integer> counts,
            @JsonInclude(JsonInclude.Include.NON_NULL) List<FamilyResult> families,
            @JsonInclude(JsonInclude.Include.NON_NULL) Integer ownPaymentLater,
            @JsonInclude(JsonInclude.Include.NON_NULL) String ownPaymentLaterText) {

        Result(long runId, long revision, long beforeSnapshotId, Map<String, Integer> counts,
                List<FamilyResult> families) {
            this(runId, revision, beforeSnapshotId, counts, families, null, null);
        }
    }

    /**
     * One family budget the restore wrote to: its run, the revision it took there, its plan's counts and how many of
     * the restorer's own payments there it moved to "Payments without a specified account" (only above 0, D-1515).
     */
    public record FamilyResult(long ledgerId, long runId, long revision, Map<String, Integer> counts,
            @JsonInclude(JsonInclude.Include.NON_NULL) Integer ownPaymentLater,
            @JsonInclude(JsonInclude.Include.NON_NULL) String ownPaymentLaterText) {

        FamilyResult(long ledgerId, long runId, long revision, Map<String, Integer> counts, int own) {
            this(ledgerId, runId, revision, counts, own > 0 ? own : null, ownPaidLaterSentence(own));
        }
    }

    /**
     * The restorer's own count's sentence (D-1515): "2 of your payments moved to 'Payments without a specified
     * account': place them"; null for 0.
     */
    public static String ownPaidLaterSentence(int own) {
        return own <= 0 ? null : "%d of your payments moved to 'Payments without a specified account': place %s"
                .formatted(own, own == 1 ? "it" : "them");
    }

    /** How many of the restorer's own payments the plan sends to "paid later" (D-1312, D-1512). */
    private static int own(FamilyRestorePlanner.Plan plan, long restorer) {
        return plan.paidLater().getOrDefault(restorer, java.util.Set.of()).size();
    }


    /** The plan has blockers: nothing was written. */
    public static final class BlockedException extends RuntimeException {
        private final transient RestorePlanner.Preview preview;

        BlockedException(RestorePlanner.Preview preview) {
            super("The restore is blocked");
            this.preview = preview;
        }

        public RestorePlanner.Preview preview() {
            return preview;
        }
    }

    /** A family snapshot's plan has blockers: nothing was written (HIST-5 part c). */
    public static final class FamilyBlockedException extends RuntimeException {
        private final transient FamilyRestorePlanner.FamilySnapshotPreview preview;

        FamilyBlockedException(FamilyRestorePlanner.FamilySnapshotPreview preview) {
            super("The restore is blocked");
            this.preview = preview;
        }

        public FamilyRestorePlanner.FamilySnapshotPreview preview() {
            return preview;
        }
    }

    /**
     * The import hash of an entry a restore brings back (D-1219, D-1233): the SHA-256 hex of "restored", which V14's
     * CHECK accepts and no file row's hash matches, so the next import counts the entry as untouched since its import.
     */
    public static final String RESTORED_IMPORT_HASH = sha256Hex("restored");

    private static String sha256Hex(String text) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(java.nio.charset.StandardCharsets.US_ASCII)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final Consumer<String> NO_HOOK = step -> { };
    private static final ObjectMapper JSON = new ObjectMapper();

    /**
     * The key of a family run's {@code counts} (SNAPSHOT, BOOK or VERSION) that holds, by member id, the ids of the
     * records whose payment of that member the restore sent to "paid later" (D-1498, D-1500), the restorer's own too
     * (D-1513). Its only readers, {@code Notifications} and {@code FamilyAcceptance}, name the same key in their SQL,
     * each for one member other than the run's actor (D-1514).
     */
    public static final String PAID_LATER = "paidLater";

    private final JdbcClient jdbc;
    private final RestorePlanner planner;
    private final SnapshotService snapshots;
    private final HistoryService history;
    private final ActivityLog activity;
    private final FamilyRestoreWriter families;
    private final FamilyPostingService posting;
    private final Notifications notifications;
    private final FamilyAcceptanceSwitch acceptance;
    private final FamilyAcceptance accepting;
    /** The test seam (D-1226): called after each row write with its step name; inert unless a test sets it. */
    private volatile Consumer<String> hook = NO_HOOK;

    RestoreService(JdbcClient jdbc, RestorePlanner planner, SnapshotService snapshots, HistoryService history,
            ActivityLog activity, FamilyRestoreWriter families, FamilyPostingService posting,
            Notifications notifications, FamilyAcceptanceSwitch acceptance, FamilyAcceptance accepting) {
        this.acceptance = acceptance;
        this.accepting = accepting;
        this.jdbc = jdbc;
        this.planner = planner;
        this.snapshots = snapshots;
        this.history = history;
        this.activity = activity;
        this.families = families;
        this.posting = posting;
        this.notifications = notifications;
    }

    /** For tests only (D-1226); null puts back the hook that does nothing. */
    public void stepHook(Consumer<String> stepHook) {
        this.hook = stepHook == null ? NO_HOOK : stepHook;
    }

    private record Item(RecordType type, long id, Outcome outcome, RestoreWrite write) {
    }

    /** As {@link #restore(LedgerScope, long, Long, Map)} with the personal ledger's revision alone. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result restore(LedgerScope scope, long snapshotId, long atRevision) {
        return restore(scope, snapshotId, atRevision, null);
    }

    /**
     * Restores a snapshot, the whole book (HIST-4 part c, D-1316 to D-1321): the personal ledger and each family budget
     * of the snapshot he is ACTIVE in, in one READ COMMITTED transaction. The family budgets' rows by ascending id, then
     * each one's candidate records, then the personal ledgers of all their members and his own by ascending id; the
     * stale check (D-1313, D-1362); the plan again under the locks (422 for a blocker); the BEFORE_RESTORE book snapshot;
     * the family writes per budget, then the personal ones; runs, items, events and notifications.
     *
     * @param atRevision the personal ledger's revision at the preview; enough only for a restore of the personal
     *        ledger alone
     * @param atRevisions each ledger's revision at the preview (the preview's {@code atRevisions}); decides when given
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result restore(LedgerScope scope, long snapshotId, Long atRevision, Map<Long, Long> atRevisions) {
        if (scope.type() != LedgerType.PERSONAL) {
            throw new ConflictException("A family budget has no restores yet", SnapshotService.FAMILY_UNSUPPORTED);
        }
        long ledger = scope.ledgerId();
        String name = jdbc.sql("SELECT name FROM snapshot WHERE id = :id AND ledger_id = :l")
                .param("id", snapshotId).param("l", ledger).query(String.class).optional()
                .orElseThrow(() -> new NotFoundException("Snapshot " + snapshotId + " not found"));
        if (atRevision == null && atRevisions == null) {
            throw new InvalidRequestException("Send atRevisions (or atRevision) from the preview", "AT_REVISION_MISSING");
        }

        // 1. to 3. The locks (D-1316): the budgets of the restore, read without a lock, then their rows ascending, each
        // one's candidate records, and every personal ledger concerned in one ascending pass.
        List<RestorePlanner.BookBudget> budgets = planner.bookBudgets(scope, snapshotId);
        for (RestorePlanner.BookBudget budget : budgets) {
            history.lockLedger(budget.scope().ledgerId());
        }
        for (RestorePlanner.BookBudget budget : budgets) {
            jdbc.sql("""
                    SELECT r.id FROM family_record r
                    WHERE r.ledger_id = :f
                      AND r.id IN (SELECT v.record_id FROM record_version v
                                   WHERE v.ledger_id = :f AND v.revision > :m AND v.record_type = 'FAMILY_RECORD')
                    ORDER BY r.id FOR UPDATE""")
                    .param("f", budget.scope().ledgerId()).param("m", budget.m()).query(Long.class).list();
        }
        posting.lockBook(scope, budgets.stream().map(RestorePlanner.BookBudget::scope).toList());

        // 4. The stale check, every ledger at the revision read under its lock (D-1313, D-1362).
        Map<Long, Long> now = new LinkedHashMap<>();
        now.put(ledger, revisionOf(scope));
        budgets.forEach(b -> now.put(b.scope().ledgerId(), revisionOf(b.scope())));
        if (atRevisions == null && !budgets.isEmpty()) {
            // His personal revision alone can't say whether his budgets moved (D-1362).
            throw new ConflictException("Preview the restore again and send its atRevisions", STALE);
        }
        boolean stale = atRevisions != null ? !atRevisions.equals(now)
                : !budgets.isEmpty() || !atRevision.equals(now.get(ledger));
        if (stale) {
            throw new ConflictException(STALE_MESSAGE, STALE);
        }

        // 5. The plan again, under the locks; the budgets it covers must be the ones locked (he joined or left).
        RestorePlanner.Plan plan = planner.ofSnapshot(scope, snapshotId);
        if (!plan.budgets().stream().map(b -> b.scope().ledgerId()).toList()
                .equals(budgets.stream().map(b -> b.scope().ledgerId()).toList())) {
            throw new ConflictException(STALE_MESSAGE, STALE);
        }
        if (!plan.preview().restorable()) {
            throw new BlockedException(plan.preview());
        }

        // 6. The BEFORE_RESTORE book snapshot at those revisions, before any write (D-1318).
        Map<LedgerScope, Long> familyRevisions = new LinkedHashMap<>();
        budgets.forEach(b -> familyRevisions.put(b.scope(), now.get(b.scope().ledgerId())));
        long before = snapshots.createBeforeRestore(scope, name, now.get(ledger), familyRevisions);

        // 7. The family writes per budget, then the personal ones.
        record Family(RestorePlanner.Budget budget, List<FamilyRestoreWriter.Written> written, long revision) {
        }
        List<Family> written = new ArrayList<>();
        List<Item> items = new ArrayList<>();
        long taken;
        try (HistoryContext.Frame frame = HistoryContext.open(Cause.RESTORE, scope.userId())) {
            for (RestorePlanner.Budget budget : plan.budgets()) {
                List<FamilyRestoreWriter.Written> done = families.write(budget.scope(), budget.plan(), hook);
                if (!done.isEmpty()) {
                    written.add(new Family(budget, done, history.revisionTaken(budget.scope().ledgerId())
                            .orElseThrow()));
                }
            }
            taken = history.takeRevision(ledger);
            apply(scope, plan.changes(), items);
        }

        // 8. Runs, items, events and notifications.
        Map<String, Object> runCounts = new LinkedHashMap<>(plan.preview().counts());
        if (!written.isEmpty()) {
            Map<String, Object> byLedger = new LinkedHashMap<>();
            written.forEach(w -> byLedger.put(String.valueOf(w.budget().scope().ledgerId()),
                    w.budget().plan().preview().counts()));
            runCounts.put("family", byLedger);
        }
        long run = jdbc.sql("""
                INSERT INTO restore_run (ledger_id, kind, snapshot_id, target_revision, revision, before_snapshot_id,
                                         actor_member, counts)
                VALUES (:l, 'SNAPSHOT', :s, :target, :r, :before, :member, CAST(:counts AS jsonb)) RETURNING id""")
                .param("l", ledger).param("s", snapshotId).param("target", plan.preview().targetRevision())
                .param("r", taken).param("before", before).param("member", scope.memberId())
                .param("counts", json(runCounts)).query(Long.class).single();
        insertItems(scope, run, items);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("snapshotId", snapshotId);
        details.put("name", name);
        details.put("beforeSnapshotId", before);
        details.put("runId", run);
        details.put("counts", plan.preview().counts());
        activity.log(scope.userId(), null, EVENT, "SNAPSHOT", snapshotId, taken, details);

        List<FamilyResult> results = new ArrayList<>();
        for (Family family : written) {
            LedgerScope f = family.budget().scope();
            Map<String, Integer> counts = family.budget().plan().preview().counts();
            long familyRun = jdbc.sql("""
                    INSERT INTO restore_run (ledger_id, kind, snapshot_id, target_revision, revision,
                                             before_snapshot_id, actor_member, counts, parent_run_id)
                    VALUES (:l, 'BOOK', NULL, :target, :r, NULL, :member, CAST(:counts AS jsonb), :parent)
                    RETURNING id""")
                    .param("l", f.ledgerId()).param("target", family.budget().m()).param("r", family.revision())
                    .param("member", f.memberId())
                    .param("counts", json(familyRunCounts(counts, family.budget().plan())))
                    .param("parent", run).query(Long.class).single();
            insertItems(f, familyRun, family.written().stream()
                    .map(w -> new Item(w.type(), w.id(), Outcome.valueOf(w.outcome()), w.write())).toList());
            // The budget's Activity: what the restore did there, without the snapshot's name, which is his own.
            Map<String, Object> event = new LinkedHashMap<>();
            event.put("runId", familyRun);
            event.put("counts", counts);
            // D-1518: the event, which every member sees, doesn't carry the restorer's own count.
            int own = own(family.budget().plan(), f.memberId());
            activity.log(scope.userId(), f.ledgerId(), EVENT, null, null, family.revision(), event);
            notifications.familyRestored(f.ledgerId(), f.memberId(), family.revision(), family.written().size());
            results.add(new FamilyResult(f.ledgerId(), familyRun, family.revision(), counts, own));
        }
        return new Result(run, taken, before, plan.preview().counts(), results.isEmpty() ? null : List.copyOf(results));
    }

    /**
     * Restores a family budget's own snapshot (HIST-5 part c, ADR 0006 section 16.7, D-1457 to D-1459, D-1486 to
     * D-1492), by any ACTIVE member, in one READ COMMITTED transaction: the budget's row locked first; an unknown
     * snapshot or another ledger's 404 before any other refusal (D-1483); 409 FAMILY_ACCEPTANCE_OFF while acceptance is
     * off (D-1461); 400 without a revision; 409 RESTORE_STALE if the budget moved past the preview's revision; the
     * candidate records and the members' personal ledgers locked; the plan again under the locks (422 with its
     * blockers); 409 FAMILY_PENDING_CHANGES while the restorer has pending changes there (D-1486); the BEFORE_RESTORE
     * family snapshot at the revision before any write; the writes as the restorer's change through
     * {@link FamilyRestoreWriter} (with acceptance on it posts the restorer alone; every other member's books wait for
     * their Accept, D-1457); one run of kind SNAPSHOT on the budget with its items, one RESTORE event on the budget
     * that every member sees, and one FAMILY_RESTORED notification to each other ACTIVE member with an account.
     *
     * @param family the budget, as the restoring member
     * @param atRevision the budget's revision the preview was made at (its {@code revision})
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result restoreFamilySnapshot(LedgerScope family, long snapshotId, Long atRevision) {
        if (family.type() != LedgerType.SHARED) {
            throw new IllegalArgumentException("a family snapshot's restore is of a family budget");
        }
        long f = family.ledgerId();
        history.lockLedger(f);
        boolean known = jdbc.sql("SELECT EXISTS (SELECT FROM snapshot WHERE id = :id AND ledger_id = :l)")
                .param("id", snapshotId).param("l", f).query(Boolean.class).single();
        if (!known) {
            throw new NotFoundException("Snapshot " + snapshotId + " not found");
        }
        if (!acceptance.enabled()) {
            throw new ConflictException("A family budget's snapshot can be restored only while changes are accepted "
                    + "by every member", FamilyRestorePlanner.ACCEPTANCE_OFF);
        }
        if (atRevision == null) {
            throw new InvalidRequestException("Send atRevision from the preview", "AT_REVISION_MISSING");
        }
        long head = revisionOf(family);
        if (head != atRevision) {
            throw new ConflictException(STALE_MESSAGE, STALE);
        }
        long m = jdbc.sql("SELECT revision FROM snapshot WHERE id = :id AND ledger_id = :l")
                .param("id", snapshotId).param("l", f).query(Long.class).single();
        jdbc.sql("""
                SELECT r.id FROM family_record r
                WHERE r.ledger_id = :f
                  AND r.id IN (SELECT v.record_id FROM record_version v
                               WHERE v.ledger_id = :f AND v.revision > :m AND v.record_type = 'FAMILY_RECORD')
                ORDER BY r.id FOR UPDATE""")
                .param("f", f).param("m", m).query(Long.class).list();
        posting.lockLedgers(family);

        RestorePlanner.FamilySnapshotPlan planned = planner.familySnapshot(family, snapshotId);
        if (!planned.preview().restorable()) {
            throw new FamilyBlockedException(planned.preview());
        }
        // D-1486: the restorer accepts first; the write is his change, which the author rule asks him to be caught up for.
        accepting.requireCaughtUp(family);

        long before = snapshots.createBeforeFamilyRestore(family, planned.snapshotName(), head);
        List<FamilyRestoreWriter.Written> written;
        long revision;
        try (HistoryContext.Frame frame = HistoryContext.open(Cause.RESTORE, family.userId())) {
            written = families.write(family, planned.plan(), hook);
            // A plan that writes nothing still runs in full, at a revision of its own (as D-1372 for a version).
            revision = history.revisionTaken(f).orElseGet(() -> history.takeRevision(f));
        }

        Map<String, Integer> counts = planned.preview().counts();
        Map<String, Object> runCounts = familyRunCounts(counts, planned.plan());
        long run = jdbc.sql("""
                INSERT INTO restore_run (ledger_id, kind, snapshot_id, target_revision, revision, before_snapshot_id,
                                         actor_member, counts)
                VALUES (:l, 'SNAPSHOT', :s, :target, :r, :before, :member, CAST(:counts AS jsonb)) RETURNING id""")
                .param("l", f).param("s", snapshotId).param("target", m).param("r", revision)
                .param("before", before).param("member", family.memberId())
                .param("counts", json(runCounts)).query(Long.class).single();
        insertItems(family, run, written.stream()
                .map(w -> new Item(w.type(), w.id(), Outcome.valueOf(w.outcome()), w.write())).toList());
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("kind", "SNAPSHOT");
        details.put("snapshotId", snapshotId);
        details.put("name", planned.snapshotName());
        details.put("beforeSnapshotId", before);
        details.put("runId", run);
        details.put("counts", counts);
        // The records it wrote (D-1491, D-1494): categories are in the counts, not in "n records".
        int changed = (int) written.stream().filter(w -> w.type() == RecordType.FAMILY_RECORD).count();
        details.put("changed", changed);
        details.put("text", familyRestoreText(planned.snapshotName(), changed));
        // D-1518: the event, which every member sees, doesn't carry the restorer's own count; only her answer does.
        int own = own(planned.plan(), family.memberId());
        activity.log(family.userId(), f, EVENT, "SNAPSHOT", snapshotId, revision, details);
        if (!written.isEmpty()) {
            notifications.familyRestored(f, family.memberId(), revision, changed);
        }
        return new Result(run, revision, before, counts, null, own > 0 ? own : null, ownPaidLaterSentence(own));
    }

    /** The Activity line of a family snapshot's restore (D-1491): {@code Restored "<name>": n records changed}. */
    public static String familyRestoreText(String snapshotName, int changed) {
        return "Restored \"%s\": %d %s changed".formatted(snapshotName, changed, changed == 1 ? "record" : "records");
    }

    /**
     * Restores one personal record to its version {@code seq} (HIST-4 part d-1, D-1237, D-1371 to D-1376), in one READ
     * COMMITTED transaction as a snapshot's restore: 404 for a version the caller's personal ledger doesn't hold, 400
     * without a revision, the ledger's row locked first (D-1234), the stale check, the plan of
     * {@link RestorePlanner#ofVersion} again under the lock (422 for a blocker), the personal BEFORE_RESTORE snapshot,
     * one revision, the writes of {@link #apply}, one run of kind VERSION with its items and one RESTORE event. It runs
     * in full when the plan writes nothing (D-1372).
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result restoreVersion(LedgerScope scope, RecordType type, long recordId, int seq, Long atRevision) {
        if (scope.type() != LedgerType.PERSONAL || !LedgerState.PERSONAL.contains(type)) {
            throw new ConflictException("A family budget has no restores yet", SnapshotService.FAMILY_UNSUPPORTED);
        }
        long ledger = scope.ledgerId();
        boolean exists = jdbc.sql("""
                SELECT EXISTS (SELECT FROM record_version
                               WHERE ledger_id = :l AND record_type = :t AND record_id = :id AND seq = :seq)""")
                .param("l", ledger).param("t", type.name()).param("id", recordId).param("seq", seq)
                .query(Boolean.class).single();
        if (!exists) {
            throw new NotFoundException("Version " + seq + " of " + type + " " + recordId + " not found");
        }
        if (atRevision == null) {
            throw new InvalidRequestException("Send atRevision from the preview", "AT_REVISION_MISSING");
        }

        // The ledger's row before anything (D-1234), then the stale check and the plan under the lock.
        history.lockLedger(ledger);
        long now = revisionOf(scope);
        if (now != atRevision) {
            throw new ConflictException(STALE_MESSAGE, STALE);
        }
        RestorePlanner.Plan plan = planner.ofVersion(scope, type, recordId, seq);
        if (!plan.preview().restorable()) {
            throw new BlockedException(plan.preview());
        }
        Change change = plan.changes().get(type).get(recordId);
        if (change == null) {
            // The plan of a version restore always holds its one record (4c of part d-2): never assume it.
            throw new IllegalStateException("The plan of version " + seq + " of " + type + " " + recordId
                    + " holds no change for that record");
        }
        // The label from the content the restore writes, else from the record's last content (D-1375).
        Map<String, Object> labelled = change.content() != null ? change.content() : lastContent(scope, type, recordId);
        String label = RecordLabel.of(type, labelled);

        long before = snapshots.createBeforeVersionRestore(scope, "Before restoring "
                + type.name().toLowerCase(java.util.Locale.ROOT) + " " + recordId + " version " + seq, now);
        List<Item> items = new ArrayList<>();
        long taken;
        try (HistoryContext.Frame frame = HistoryContext.open(Cause.RESTORE, scope.userId())) {
            taken = history.takeRevision(ledger);
            apply(scope, plan.changes(), items);
        }
        long run = jdbc.sql("""
                INSERT INTO restore_run (ledger_id, kind, snapshot_id, target_revision, revision, before_snapshot_id,
                                         actor_member, counts)
                VALUES (:l, 'VERSION', NULL, :target, :r, :before, :member, CAST(:counts AS jsonb)) RETURNING id""")
                .param("l", ledger).param("target", plan.preview().targetRevision()).param("r", taken)
                .param("before", before).param("member", scope.memberId())
                .param("counts", json(new LinkedHashMap<>(plan.preview().counts()))).query(Long.class).single();
        insertItems(scope, run, items);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("kind", "VERSION");
        details.put("runId", run);
        details.put("beforeSnapshotId", before);
        details.put("recordType", type.name());
        details.put("recordId", recordId);
        details.put("seq", seq);
        details.put("label", label);
        details.put("counts", plan.preview().counts());
        activity.log(scope.userId(), null, EVENT, type.name(), recordId, taken, details);
        return new Result(run, taken, before, plan.preview().counts(), null);
    }

    /**
     * Restores one family record to its version {@code seq} (HIST-4 part d-2, D-1330, D-1385 to D-1389): the personal
     * ledger and the record's budget in one READ COMMITTED transaction, in D-1316's order (the budget's row, the record
     * FOR UPDATE, the personal ledgers of all its members and his own in one ascending pass), the stale check over both
     * ledgers (D-1362), the plan of {@link RestorePlanner#ofFamilyVersion} again under the locks (422 for a blocker),
     * the BEFORE_RESTORE snapshot of both, the family write through {@link FamilyRestoreWriter} (no second write path),
     * the personal revision, the runs (personal VERSION run, and a family VERSION run with its item when the budget is
     * written), the RESTORE events and the notifications.
     *
     * @param family the record's budget, as the restorer
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result restoreFamilyVersion(LedgerScope scope, LedgerScope family, long recordId, int seq, Long atRevision,
            Map<Long, Long> atRevisions) {
        if (scope.type() != LedgerType.PERSONAL || family.type() != LedgerType.SHARED) {
            throw new IllegalArgumentException("a family version restore takes the personal ledger and a budget");
        }
        long ledger = scope.ledgerId();
        long f = family.ledgerId();
        boolean exists = jdbc.sql("""
                SELECT EXISTS (SELECT FROM record_version
                               WHERE ledger_id = :f AND record_type = 'FAMILY_RECORD' AND record_id = :id
                                 AND seq = :seq)""")
                .param("f", f).param("id", recordId).param("seq", seq).query(Boolean.class).single();
        if (!exists) {
            throw new NotFoundException("Version " + seq + " of family record " + recordId + " not found");
        }
        if (atRevision == null && atRevisions == null) {
            throw new InvalidRequestException("Send atRevisions from the preview", "AT_REVISION_MISSING");
        }

        // The locks (D-1316, D-1234): the budget's row, the record, every personal ledger concerned ascending.
        history.lockLedger(f);
        jdbc.sql("SELECT id FROM family_record WHERE ledger_id = :f AND id = :id FOR UPDATE")
                .param("f", f).param("id", recordId).query(Long.class).list();
        posting.lockBook(scope, List.of(family));
        // D-1402: the budget was found before the transaction; under the locks he must still be an ACTIVE member there
        // (leaving need not move the budget's revision), else the restore is stale as D-1369 says.
        boolean active = jdbc.sql("""
                SELECT EXISTS (SELECT FROM ledger_member WHERE id = :m AND ledger_id = :f AND status = 'ACTIVE')""")
                .param("m", family.memberId()).param("f", f).query(Boolean.class).single();
        if (!active) {
            throw new ConflictException(STALE_MESSAGE, STALE);
        }

        Map<Long, Long> now = new LinkedHashMap<>();
        now.put(ledger, revisionOf(scope));
        now.put(f, revisionOf(family));
        if (atRevisions == null) {
            // His personal revision alone can't say whether the budget moved (D-1362).
            throw new ConflictException("Preview the restore again and send its atRevisions", STALE);
        }
        if (!atRevisions.equals(now)) {
            throw new ConflictException(STALE_MESSAGE, STALE);
        }
        RestorePlanner.Plan plan = planner.ofFamilyVersion(scope, family, recordId, seq);
        if (!plan.preview().restorable()) {
            throw new BlockedException(plan.preview());
        }
        RestorePlanner.Budget budget = plan.budgets().getFirst();
        FamilyRestorePlanner.Change change = budget.plan().changes().get(RecordType.FAMILY_RECORD).get(recordId);
        if (change == null) {
            throw new IllegalStateException("The plan of version " + seq + " of family record " + recordId
                    + " holds no change for that record");
        }
        Map<String, Object> labelled = change.content() != null ? change.content()
                : lastContent(family, RecordType.FAMILY_RECORD, recordId);
        String label = RecordLabel.of(RecordType.FAMILY_RECORD, labelled);

        long before = snapshots.createBeforeVersionRestore(scope, "Before restoring family record " + recordId
                + " version " + seq, now.get(ledger), Map.of(family, now.get(f)));
        List<FamilyRestoreWriter.Written> done;
        List<Item> items = new ArrayList<>();
        long taken;
        try (HistoryContext.Frame frame = HistoryContext.open(Cause.RESTORE, scope.userId())) {
            done = families.write(family, budget.plan(), hook);
            taken = history.takeRevision(ledger);
            apply(scope, plan.changes(), items);
        }

        Map<String, Integer> familyCounts = budget.plan().preview().counts();
        Map<String, Object> runCounts = new LinkedHashMap<>(plan.preview().counts());
        if (!done.isEmpty()) {
            runCounts.put("family", Map.of(String.valueOf(f), familyCounts));
        }
        long run = jdbc.sql("""
                INSERT INTO restore_run (ledger_id, kind, snapshot_id, target_revision, revision, before_snapshot_id,
                                         actor_member, counts)
                VALUES (:l, 'VERSION', NULL, :target, :r, :before, :member, CAST(:counts AS jsonb)) RETURNING id""")
                .param("l", ledger).param("target", plan.preview().targetRevision()).param("r", taken)
                .param("before", before).param("member", scope.memberId()).param("counts", json(runCounts))
                .query(Long.class).single();
        insertItems(scope, run, items);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("kind", "VERSION");
        details.put("runId", run);
        details.put("beforeSnapshotId", before);
        details.put("recordType", RecordType.FAMILY_RECORD.name());
        details.put("recordId", recordId);
        details.put("seq", seq);
        details.put("label", label);
        details.put("counts", plan.preview().counts());
        activity.log(scope.userId(), null, EVENT, RecordType.FAMILY_RECORD.name(), recordId, taken, details);

        List<FamilyResult> results = new ArrayList<>();
        if (!done.isEmpty()) {
            long revision = history.revisionTaken(f).orElseThrow();
            long familyRun = jdbc.sql("""
                    INSERT INTO restore_run (ledger_id, kind, snapshot_id, target_revision, revision,
                                             before_snapshot_id, actor_member, counts, parent_run_id)
                    VALUES (:l, 'VERSION', NULL, :target, :r, NULL, :member, CAST(:counts AS jsonb), :parent)
                    RETURNING id""")
                    .param("l", f).param("target", budget.m()).param("r", revision)
                    .param("member", family.memberId())
                    .param("counts", json(familyRunCounts(familyCounts, budget.plan())))
                    .param("parent", run).query(Long.class).single();
            insertItems(family, familyRun, done.stream()
                    .map(w -> new Item(w.type(), w.id(), Outcome.valueOf(w.outcome()), w.write())).toList());
            Map<String, Object> event = new LinkedHashMap<>();
            event.put("runId", familyRun);
            event.put("counts", familyCounts);
            event.put("kind", "VERSION");
            event.put("recordType", RecordType.FAMILY_RECORD.name());
            event.put("recordId", recordId);
            event.put("seq", seq);
            event.put("label", label);
            // D-1518: the event, which every member sees, doesn't carry the restorer's own count.
            int own = own(budget.plan(), family.memberId());
            activity.log(scope.userId(), f, EVENT, null, null, revision, event);
            notifications.familyRestored(f, family.memberId(), revision, done.size());
            results.add(new FamilyResult(f, familyRun, revision, familyCounts, own));
        }
        return new Result(run, taken, before, plan.preview().counts(), results.isEmpty() ? null : List.copyOf(results));
    }

    /** The content of the record's latest version (a removal keeps the last live content), or null. */
    private Map<String, Object> lastContent(LedgerScope scope, RecordType type, long recordId) {
        return jdbc.sql("""
                SELECT content::text FROM record_version
                WHERE ledger_id = :l AND record_type = :t AND record_id = :id
                ORDER BY seq DESC LIMIT 1""")
                .param("l", scope.ledgerId()).param("t", type.name()).param("id", recordId).query(String.class)
                .optional().map(RestoreService::read).orElse(null);
    }

    private static Map<String, Object> read(String text) {
        try {
            return JSON.readValue(text, new com.fasterxml.jackson.core.type.TypeReference<LinkedHashMap<String, Object>>() { });
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("A stored version isn't JSON", e);
        }
    }

    private long revisionOf(LedgerScope ledger) {
        return jdbc.sql("SELECT revision FROM ledger WHERE id = :l").param("l", ledger.ledgerId()).query(Long.class)
                .single();
    }

    /**
     * A family run's counts: the plan's outcomes and, under {@link #PAID_LATER}, each member's record ids whose
     * payment goes to his "paid later" (D-1496, D-1498, D-1500), the restorer's own included (D-1513; their readers
     * skip the run's own actor, D-1514).
     */
    private static Map<String, Object> familyRunCounts(Map<String, Integer> counts, FamilyRestorePlanner.Plan plan) {
        Map<String, Object> runCounts = new LinkedHashMap<>(counts);
        Map<String, List<Long>> paidLater = new TreeMap<>();
        plan.paidLater().forEach((member, records) -> {
            if (!records.isEmpty()) {
                paidLater.put(String.valueOf(member), List.copyOf(records));
            }
        });
        if (!paidLater.isEmpty()) {
            runCounts.put(PAID_LATER, paidLater);
        }
        return runCounts;
    }

    /** The run's items; {@code scope} is the run's ledger, as the restorer. */
    private void insertItems(LedgerScope scope, long run, List<Item> items) {
        for (Item item : items) {
            jdbc.sql("""
                    INSERT INTO restore_item (run_id, record_type, record_id, outcome, replaced_version_id,
                                              written_version_id)
                    VALUES (:run, :t, :id, :o, :replaced, :written)""")
                    .param("run", run).param("t", item.type().name()).param("id", item.id())
                    .param("o", item.outcome().name()).param("replaced", item.write().replacedVersionId())
                    .param("written", item.write().versionId()).update();
        }
    }

    /** The plan's writes, in an order that keeps every key and reference valid at each statement. */
    private void apply(LedgerScope scope, Map<RecordType, Map<Long, Change>> changes, List<Item> items) {
        long l = scope.ledgerId();
        Map<Long, Change> entries = changes.get(RecordType.ENTRY);
        List<Long> restoredEntries = ids(entries, Outcome.RESTORED);

        // 1. Removals: entries (ARCHIVED ones without an imported_entry_deleted row, D-1038, D-1224), then what the
        // restored entries hold now (postings, payee, external ref), then the removed reference records.
        writer(scope, "restore-archive");
        for (long id : ids(entries, Outcome.ARCHIVED)) {
            removeEntry(scope, id, Outcome.ARCHIVED, items);
        }
        writer(scope, "");
        for (long id : ids(entries, Outcome.DELETED)) {
            removeEntry(scope, id, Outcome.DELETED, items);
        }
        if (!restoredEntries.isEmpty()) {
            jdbc.sql("DELETE FROM posting WHERE entry_id IN (SELECT id FROM journal_entry WHERE ledger_id = :l "
                    + "AND id IN (:ids))").param("l", l).param("ids", restoredEntries).update();
            jdbc.sql("""
                    UPDATE journal_entry SET payee_id = NULL,
                           external_ref = CASE WHEN external_ref IS NULL THEN NULL ELSE '~restore~' || id END
                    WHERE ledger_id = :l AND id IN (:ids)""").param("l", l).param("ids", restoredEntries).update();
        }
        for (RecordType type : List.of(RecordType.COUNTERPARTY, RecordType.CATEGORY, RecordType.ACCOUNT)) {
            for (Outcome outcome : List.of(Outcome.DELETED, Outcome.ARCHIVED)) {
                for (long id : ids(changes.get(type), outcome)) {
                    Map<String, Object> last = history.capture(type, l, id).orElseThrow();
                    jdbc.sql("DELETE FROM " + table(type) + " WHERE ledger_id = :l AND id = :id")
                            .param("l", l).param("id", id).update();
                    items.add(new Item(type, id, outcome, history.restored(l, type, id,
                            outcome == Outcome.DELETED ? "DELETE" : "ARCHIVE", last, null)));
                    hook.accept(step(type, id));
                }
            }
        }

        // 2. Reference records: every restored one's key is freed first, then each takes its target.
        for (RecordType type : List.of(RecordType.COUNTERPARTY, RecordType.CATEGORY, RecordType.ACCOUNT)) {
            List<Long> restored = ids(changes.get(type), Outcome.RESTORED);
            if (!restored.isEmpty()) {
                jdbc.sql("UPDATE " + table(type) + " SET " + (type == RecordType.COUNTERPARTY ? "name" : "code")
                        + " = '~restore~' || id WHERE ledger_id = :l AND id IN (:ids)")
                        .param("l", l).param("ids", restored).update();
            }
            for (Outcome outcome : List.of(Outcome.RESTORED, Outcome.RETURNED)) {
                for (long id : ids(changes.get(type), outcome)) {
                    Change change = changes.get(type).get(id);
                    writeReference(scope, type, id, change.content(), outcome == Outcome.RETURNED);
                    items.add(new Item(type, id, outcome, history.restored(l, type, id, "RESTORE", change.content(),
                            change.targetVersionId())));
                    hook.accept(step(type, id));
                }
            }
        }

        // 3. Entries, postings in line order; then the sync stamps (D-1219, D-1231), which are no content.
        for (Outcome outcome : List.of(Outcome.RESTORED, Outcome.RETURNED)) {
            for (long id : ids(entries, outcome)) {
                Change change = entries.get(id);
                writeEntry(scope, id, change.content(), outcome == Outcome.RETURNED);
                items.add(new Item(RecordType.ENTRY, id, outcome, history.restored(l, RecordType.ENTRY, id, "RESTORE",
                        change.content(), change.targetVersionId())));
                hook.accept(step(RecordType.ENTRY, id));
            }
        }
        // The importer compares import_version with the entry's version (ImportSync): equal is untouched. A RETURNED
        // entry, and a RESTORED one that has no import hash (its ref is new to it), take the marker hash, since V14
        // pairs the two columns (D-1219, D-1233).
        List<Long> written = new ArrayList<>(restoredEntries);
        written.addAll(ids(entries, Outcome.RETURNED));
        if (!written.isEmpty()) {
            jdbc.sql("""
                    UPDATE journal_entry SET import_version = version,
                           import_hash = CASE WHEN id IN (:returned) THEN :hash ELSE coalesce(import_hash, :hash) END
                    WHERE ledger_id = :l AND id IN (:ids) AND external_ref IS NOT NULL""")
                    .param("hash", RESTORED_IMPORT_HASH).param("l", l).param("ids", written)
                    .param("returned", ids(entries, Outcome.RETURNED).isEmpty() ? List.of(-1L)
                            : ids(entries, Outcome.RETURNED)).update();
        }
    }

    private void removeEntry(LedgerScope scope, long id, Outcome outcome, List<Item> items) {
        long l = scope.ledgerId();
        Map<String, Object> last = history.capture(RecordType.ENTRY, l, id).orElseThrow();
        jdbc.sql("DELETE FROM journal_entry WHERE ledger_id = :l AND id = :id").param("l", l).param("id", id).update();
        items.add(new Item(RecordType.ENTRY, id, outcome, history.restored(l, RecordType.ENTRY, id,
                outcome == Outcome.DELETED ? "DELETE" : "ARCHIVE", last, null)));
        hook.accept(step(RecordType.ENTRY, id));
    }

    private void writeReference(LedgerScope scope, RecordType type, long id, Map<String, Object> c, boolean insert) {
        boolean archived = Boolean.TRUE.equals(c.get("archived"));
        var sql = switch (type) {
            case ACCOUNT -> jdbc.sql(insert ? """
                    INSERT INTO account (id, user_id, ledger_id, code, name, type, default_currency,
                                         requires_counterparty, is_system, archived_at)
                    OVERRIDING SYSTEM VALUE
                    VALUES (:id, :u, :l, :code, :name, :type, :currency, :rc, :system,
                            CASE WHEN :archived THEN now() END)""" : """
                    UPDATE account SET code = :code, name = :name, type = :type, default_currency = :currency,
                           requires_counterparty = :rc, is_system = :system,
                           archived_at = CASE WHEN :archived THEN coalesce(archived_at, now()) END
                    WHERE ledger_id = :l AND id = :id""")
                    .param("code", c.get("code")).param("name", c.get("name")).param("type", c.get("type"))
                    .param("currency", c.get("defaultCurrency"))
                    .param("rc", Boolean.TRUE.equals(c.get("requiresCounterparty")))
                    .param("system", Boolean.TRUE.equals(c.get("system")));
            case CATEGORY -> jdbc.sql(insert ? """
                    INSERT INTO category (id, user_id, ledger_id, code, name, type, archived_at)
                    OVERRIDING SYSTEM VALUE
                    VALUES (:id, :u, :l, :code, :name, :type, CASE WHEN :archived THEN now() END)""" : """
                    UPDATE category SET code = :code, name = :name, type = :type,
                           archived_at = CASE WHEN :archived THEN coalesce(archived_at, now()) END
                    WHERE ledger_id = :l AND id = :id""")
                    .param("code", c.get("code")).param("name", c.get("name")).param("type", c.get("type"));
            default -> jdbc.sql(insert ? """
                    INSERT INTO counterparty (id, user_id, ledger_id, name, kind, archived_at)
                    OVERRIDING SYSTEM VALUE
                    VALUES (:id, :u, :l, :name, :kind, CASE WHEN :archived THEN now() END)""" : """
                    UPDATE counterparty SET name = :name, kind = :kind,
                           archived_at = CASE WHEN :archived THEN coalesce(archived_at, now()) END
                    WHERE ledger_id = :l AND id = :id""")
                    .param("name", c.get("name")).param("kind", c.get("kind"));
        };
        sql = sql.param("id", id).param("l", scope.ledgerId()).param("archived", archived);
        if (insert) {
            sql = sql.param("u", scope.userId());
        }
        sql.update();
    }

    private void writeEntry(LedgerScope scope, long id, Map<String, Object> c, boolean insert) {
        long l = scope.ledgerId();
        String ref = (String) c.get("externalRef");
        var sql = jdbc.sql(insert ? """
                INSERT INTO journal_entry (id, user_id, ledger_id, entry_date, kind, payee_id, memo, external_ref)
                OVERRIDING SYSTEM VALUE
                VALUES (:id, :u, :l, :date, :kind, :payee, :memo, :ref)""" : """
                UPDATE journal_entry SET entry_date = :date, kind = :kind, payee_id = :payee, memo = :memo,
                       external_ref = :ref,
                       import_hash = CASE WHEN CAST(:ref AS text) IS NULL THEN NULL ELSE import_hash END,
                       import_version = CASE WHEN CAST(:ref AS text) IS NULL THEN NULL ELSE import_version END,
                       version = version + 1, updated_at = now()
                WHERE ledger_id = :l AND id = :id""")
                .param("id", id).param("l", l).param("date", LocalDate.parse(String.valueOf(c.get("date"))))
                .param("kind", c.get("kind")).param("payee", asLong(c.get("payee"))).param("memo", c.get("memo"))
                .param("ref", ref);
        if (insert) {
            sql = sql.param("u", scope.userId());
        }
        sql.update();
        int line = 0;
        for (Object posting : c.get("postings") instanceof List<?> list ? list : List.of()) {
            Map<?, ?> p = (Map<?, ?>) posting;
            jdbc.sql("""
                    INSERT INTO posting (entry_id, line_no, account_id, currency, amount, category_id, counterparty_id)
                    VALUES (:e, :n, :a, :c, :amount, :cat, :cp)""")
                    .param("e", id).param("n", line++).param("a", asLong(p.get("account")))
                    .param("c", p.get("currency")).param("amount", new BigDecimal(String.valueOf(p.get("amount"))))
                    .param("cat", asLong(p.get("category"))).param("cp", asLong(p.get("counterparty"))).update();
        }
        if (ref != null) {
            // A RETURNED entry, or a RESTORED one whose ref is back: the import's memory of its deletion goes (D-1038).
            jdbc.sql("DELETE FROM imported_entry_deleted WHERE ledger_id = :l AND external_ref = :ref")
                    .param("l", l).param("ref", ref).update();
        }
    }

    private void writer(LedgerScope scope, String writer) {
        jdbc.sql("SELECT set_config('app.writer', :w, true)").param("w", writer).query(String.class).single();
    }

    private static List<Long> ids(Map<Long, Change> changes, Outcome outcome) {
        return changes.entrySet().stream().filter(e -> e.getValue().outcome() == outcome).map(Map.Entry::getKey)
                .toList();
    }

    private static String table(RecordType type) {
        return switch (type) {
            case ACCOUNT -> "account";
            case CATEGORY -> "category";
            case COUNTERPARTY -> "counterparty";
            default -> throw new IllegalArgumentException(type.name());
        };
    }

    private static String step(RecordType type, long id) {
        return type.name().toLowerCase(java.util.Locale.ROOT) + ":" + id;
    }

    private static Long asLong(Object value) {
        return value == null ? null : value instanceof Number n ? n.longValue() : Long.parseLong(value.toString());
    }

    private static String json(Map<String, ?> counts) {
        try {
            return JSON.writeValueAsString(counts);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
