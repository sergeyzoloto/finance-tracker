package com.example.financetracker.ledger.family;

import static com.example.financetracker.ledger.family.FamilyRecordRules.SETTLEMENT;
import static com.example.financetracker.ledger.family.FamilyRecordRules.frozen;
import static com.example.financetracker.ledger.family.FamilyRecordRules.name;
import static com.example.financetracker.ledger.family.FamilyRecordRules.noun;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.example.financetracker.ledger.RuleViolationException.Violation;
import com.example.financetracker.ledger.access.LedgerScope;
import com.example.financetracker.ledger.family.FamilyRecordRules.Category;
import com.example.financetracker.ledger.family.FamilyRecordRules.Checked;
import com.example.financetracker.ledger.family.FamilyRecordRules.Member;
import com.example.financetracker.ledger.family.FamilyRecordRules.RecordRow;
import com.example.financetracker.ledger.family.FamilyRecordRules.ShareRow;
import com.example.financetracker.ledger.family.ShareSplit.Share;
import com.example.financetracker.ledger.history.Canonical;
import com.example.financetracker.ledger.history.RecordType;
import com.example.financetracker.ledger.history.RestorePlanner;
import com.example.financetracker.ledger.history.RestorePlanner.Blocker;
import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The family part of a book restore's plan (ADR 0006, 15.4, 15.12; HIST-4 part b, D-1308 to D-1315, D-1350 to D-1356):
 * for one family budget F of the snapshot that the member is ACTIVE in, what restoring his records to their state at
 * the snapshot's revision M of F would do, and what would stop it. Nothing is written. The caller
 * ({@code RestorePlanner})
 * reads the versions (who changed each record after M, and its target); this class reads the live records, their
 * shares, the members, the categories and their uses, the payment links and the pending changes, a fixed number of
 * statements whatever the number of records (D-1325), and runs the record rules in memory
 * ({@link FamilyRecordRules#restoreCheck}, D-1317).
 */
@Service
public class FamilyRestorePlanner {

    public static final String KEPT_OTHER_MEMBER = "KEPT_OTHER_MEMBER";
    public static final String NOT_A_MEMBER = "NOT_A_MEMBER";
    public static final String NOT_A_MEMBER_MESSAGE = "You are no longer a member of this family budget; its records "
            + "are left as they are";
    public static final String PAYMENT_LATER_NOTE = "the payment goes to 'paid later'; choose the account again";

    public static final String PENDING_CHANGES = "FAMILY_PENDING_CHANGES";
    public static final String JOINED_AFTER = "FAMILY_JOINED_AFTER";
    public static final String MEMBER_NOT_ACTIVE = "FAMILY_MEMBER_NOT_ACTIVE";
    public static final String RECORD_FROZEN = "FAMILY_RECORD_FROZEN";
    public static final String CATEGORY_MISSING = "FAMILY_CATEGORY_MISSING";
    public static final String SIDE_PLACED = "FAMILY_SIDE_PLACED";
    public static final String INVALID_TARGET = "FAMILY_INVALID_TARGET";
    public static final String KEY_COLLISION = "KEY_COLLISION";
    public static final String HISTORY_INCONSISTENT = "HISTORY_INCONSISTENT";

    /** The outcomes a family budget's counts hold, records and categories together (D-1352). */
    public static final List<String> OUTCOMES = List.of("RESTORED", "RETURNED", "DELETED", "ARCHIVED", "UNCHANGED",
            "KEPT", KEPT_OTHER_MEMBER);
    /** The outcomes that write a record. */
    public static final List<String> WRITTEN = List.of("RESTORED", "RETURNED", "DELETED", "ARCHIVED");

    private static final String FAMILY_RECORD = RecordType.FAMILY_RECORD.name();
    private static final String FAMILY_CATEGORY = RecordType.FAMILY_CATEGORY.name();

    /**
     * A family record or category with a version after M (D-1308).
     *
     * @param mine whether every version after M is the member's own
     * @param otherMember the display name of the actor of the latest version after M that another member made
     *        ("Former member" for one with no row); null when the only versions that are not his have no actor
     * @param targetOp the operation of its latest version at or before M; null if it has none (created after M)
     * @param targetContent that version's content; null for none
     * @param targetHash that version's hash; null for none
     * @param targetCause that version's cause (IMPORT, EDIT, ...); null for none
     */
    public record Candidate(RecordType type, long id, boolean mine, String otherMember, String targetOp,
            Map<String, Object> targetContent, byte[] targetHash, Long targetVersionId, String targetCause) {
    }

    /** One written record of a budget's preview; {@code recalculated} only when true (D-1309). */
    public record Item(String recordType, long recordId,
            @JsonInclude(JsonInclude.Include.NON_NULL) Boolean recalculated) {
    }

    /** A record another member changed after the snapshot, left as it is (D-1291, D-1354). */
    public record KeptItem(String recordType, long recordId, String label, String member) {
    }

    /** The preview of one family budget (D-1352). Lists are capped at {@code RestorePlanner.ITEM_LIMIT}. */
    public record BudgetPreview(long ledgerId, String name, Map<String, Integer> counts, Map<String, List<Item>> items,
            int paymentLater, @JsonInclude(JsonInclude.Include.NON_NULL) String paymentLaterNote, int recalculated,
            List<KeptItem> keptOtherMember, List<Blocker> blockers) {

        /** Whether the plan writes any family record or category of the budget (blocked or not). */
        public boolean writes() {
            return WRITTEN.stream().anyMatch(outcome -> counts.getOrDefault(outcome, 0) > 0);
        }
    }

    /** A budget skipped because the member is no longer in it (D-1303). */
    public record SkippedBudget(long ledgerId, String name, String reason, String message) {
    }

    /**
     * One record's or category's plan, which the write applies as it is (D-1317, D-1361): the outcome, the target
     * version, the payment the posting takes (D-1312: {@code later} for "paid later"), whether the shares moved, and
     * for a RESTORED or RETURNED record what the record rules computed: today's shares and the paying side.
     *
     * @param checked the rules' result for a RESTORED or RETURNED family record; null otherwise
     */
    public record Change(String outcome, Long targetVersionId, Map<String, Object> content, boolean later,
            boolean recalculated, FamilyRecordRules.Checked checked) {
    }

    /**
     * A budget's plan.
     *
     * @param categories the family categories after the plan that the personal part checks its entries against: the
     *        content of each RESTORED or RETURNED one, and null for each one the plan removes
     * @param paidLater by member id, the records the plan writes whose payment of that member goes to his "Payments
     *        without a specified account" (D-1312, D-1493, D-1512), the restorer included; internal only: the restorer's answer
     *        holds only his own count (D-1495, D-1501), and the restore stores every member's record ids, for
     *        the others' pending summary and notification (D-1496, D-1498, D-1500) and as the record of the
     *        restorer's own (D-1513, D-1514)
     */
    public record Plan(BudgetPreview preview, Map<Long, Map<String, Object>> categories,
            Map<RecordType, Map<Long, Change>> changes, int pending, Map<Long, Map<String, BigDecimal>> ownDeltas,
            Map<Long, Set<Long>> paidLater) {

        /**
         * The plan with one more blocker (a version restore's FAMILY_CHANGED_BY_OTHER, D-1330, D-1386), first in the
         * list.
         */
        public Plan withBlocker(Blocker blocker) {
            List<Blocker> blockers = new ArrayList<>();
            blockers.add(blocker);
            blockers.addAll(preview.blockers());
            BudgetPreview p = preview;
            return new Plan(new BudgetPreview(p.ledgerId(), p.name(), p.counts(), p.items(), p.paymentLater(),
                    p.paymentLaterNote(), p.recalculated(), p.keptOtherMember(), List.copyOf(blockers)), categories,
                    changes, pending, ownDeltas, paidLater);
        }

        /**
         * The plan with FAMILY_PENDING_CHANGES whenever he has pending changes in the budget, whether or not the plan
         * writes there (D-1474, D-1477; this supersedes D-1359's narrower rule): he accepts first.
         */
        public Plan withPending() {
            if (pending == 0) {
                return this;
            }
            List<Blocker> blockers = new ArrayList<>();
            preview.blockers().stream().filter(b -> b.reason().equals(HISTORY_INCONSISTENT)).forEach(blockers::add);
            blockers.add(new Blocker(null, null, PENDING_CHANGES, "Accept the %d pending %s in '%s' first"
                    .formatted(pending, pending == 1 ? "change" : "changes", preview.name())));
            preview.blockers().stream().filter(b -> !b.reason().equals(HISTORY_INCONSISTENT)).forEach(blockers::add);
            BudgetPreview p = preview;
            return new Plan(new BudgetPreview(p.ledgerId(), p.name(), p.counts(), p.items(), p.paymentLater(),
                    p.paymentLaterNote(), p.recalculated(), p.keptOtherMember(), List.copyOf(blockers)), categories,
                    changes, pending, ownDeltas, paidLater);
        }
    }

    /** A family snapshot's preview while the acceptance switch is off: its restore is refused then (D-1461). */
    public static final String ACCEPTANCE_OFF = "FAMILY_ACCEPTANCE_OFF";

    /**
     * The preview of restoring a family budget's own snapshot (HIST-5 part b): the shape of a book preview's budget,
     * with the budget's revision the preview was made at ({@code revision}, which the restore will send back) and the
     * snapshot's ({@code targetRevision}). {@code restorable} is false when there is any blocker. It has no
     * {@code paymentLater} nor its note (D-1495): which payments go to "paid later" depends on other members' own
     * accounts, which the restorer never learns; each member is told of his own (D-1496). {@code ownPaymentLater}
     * (with its note) counts the restorer's own payments that go there, only when there are some (D-1501).
     */
    public record FamilySnapshotPreview(String kind, long ledgerId, String name, long revision, long targetRevision,
            boolean restorable, Map<String, Integer> counts, Map<String, List<Item>> items,
            @JsonInclude(JsonInclude.Include.NON_NULL) Integer ownPaymentLater,
            @JsonInclude(JsonInclude.Include.NON_NULL) String ownPaymentLaterNote, int recalculated,
            List<Blocker> blockers) {
    }

    private final JdbcClient jdbc;
    private final FamilyAcceptanceSwitch acceptance;
    private final FamilyAcceptance pending;

    FamilyRestorePlanner(JdbcClient jdbc, FamilyAcceptanceSwitch acceptance, FamilyAcceptance pending) {
        this.jdbc = jdbc;
        this.acceptance = acceptance;
        this.pending = pending;
    }

    /** The skipped budget's answer (D-1303). */
    public static SkippedBudget skipped(long ledgerId, String name) {
        return new SkippedBudget(ledgerId, name, NOT_A_MEMBER, NOT_A_MEMBER_MESSAGE);
    }

    /**
     * The plan of the budget, or with {@code inconsistent} only its blockers (D-1307: its history doesn't match its
     * records, so nothing is planned and every count is 0).
     *
     * @param family the budget, as the restoring member
     * @param name the budget's name
     * @param m the snapshot's revision of the budget
     * @param candidates every record and category with a version after M
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Plan plan(LedgerScope family, String name, long m, List<Candidate> candidates, boolean inconsistent) {
        return plan(family, name, m, candidates, inconsistent, null);
    }

    /**
     * As {@link #plan(LedgerScope, String, long, List, boolean)}; with {@code only} set (a version restore of that one
     * record, HIST-4 part d-2), the candidates' shares and links are that record's, whatever its versions' revisions.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Plan plan(LedgerScope family, String name, long m, List<Candidate> candidates, boolean inconsistent,
            Long only) {
        List<Blocker> blockers = new ArrayList<>();
        if (inconsistent) {
            blockers.add(new Blocker(null, null, HISTORY_INCONSISTENT,
                    "The history of '" + name + "' doesn't match it yet; try again later"));
        }
        boolean acceptanceOn = acceptance.enabled();
        int pendingCount = acceptanceOn ? pending.pendingRecords(family, family.memberId()).size() : 0;
        Map<String, Integer> counts = new LinkedHashMap<>();
        OUTCOMES.forEach(outcome -> counts.put(outcome, 0));
        Map<String, List<Item>> items = new LinkedHashMap<>();
        WRITTEN.forEach(outcome -> items.put(outcome, new ArrayList<>()));
        if (inconsistent) {
            return new Plan(new BudgetPreview(family.ledgerId(), name, counts, items, 0, null, 0, List.of(),
                    List.copyOf(blockers)), Map.of(), Map.of(), pendingCount, Map.of(), Map.of());
        }
        long me = family.memberId();

        // The live state, set-based (D-1325): every record of F (for its keys and its category), the candidates'
        // shares, the members, the categories and the postings that use them, the candidates' payment links.
        Map<Long, Live> records = records(family);
        Map<Long, String> earlierRefs = earlierReferences(family, candidates.stream()
                .filter(c -> oldImportCreate(c) && records.get(c.id()) != null
                        && records.get(c.id()).externalRef() == null)
                .map(Candidate::id).toList());
        candidates = candidates.stream().map(c -> keepingTheImportReference(c, records.get(c.id()), earlierRefs))
                .toList();
        Map<Long, Map<Long, ShareRow>> liveShares = new HashMap<>();
        Map<Long, List<Object>> liveShareContent = new HashMap<>();
        candidateShares(family, m, only, liveShares, liveShareContent);
        Map<Long, Member> members = members(family);
        Map<Long, Map<String, Object>> liveCategories = categories(family);
        Map<Long, Integer> postingUses = postingUses(family);
        Map<Long, List<Link>> links = links(family, m, only, me);

        // Outcomes (D-1309, D-1310).
        Map<Key, String> outcomes = new TreeMap<>();
        Map<Key, Candidate> byKey = new HashMap<>();
        for (Candidate candidate : candidates) {
            Key key = new Key(candidate.type(), candidate.id());
            byKey.put(key, candidate);
            if (!candidate.mine()) {
                outcomes.put(key, KEPT_OTHER_MEMBER);
                continue;
            }
            boolean targetLive = candidate.targetOp() != null && !removal(candidate.targetOp())
                    && !Boolean.TRUE.equals(candidate.targetContent().get("deleted"));
            if (candidate.type() == RecordType.FAMILY_RECORD) {
                Live live = records.get(candidate.id());
                boolean liveNow = live != null && !live.deleted();
                if (targetLive) {
                    if (live == null || live.deleted()) {
                        outcomes.put(key, "RETURNED");
                    } else {
                        Map<String, Object> content = live.content(liveShareContent.getOrDefault(candidate.id(),
                                List.of()));
                        outcomes.put(key, Arrays.equals(candidate.targetHash(), Canonical.hash(content))
                                ? "UNCHANGED" : "RESTORED");
                    }
                } else if (!liveNow) {
                    outcomes.put(key, "UNCHANGED");
                } else {
                    outcomes.put(key, candidate.targetOp() == null || "ARCHIVE".equals(candidate.targetOp())
                            ? "ARCHIVED" : "DELETED");
                }
            } else {
                Map<String, Object> live = liveCategories.get(candidate.id());
                if (targetLive) {
                    outcomes.put(key, live == null ? "RETURNED"
                            : Arrays.equals(candidate.targetHash(), Canonical.hash(live)) ? "UNCHANGED" : "RESTORED");
                } else if (live == null) {
                    outcomes.put(key, "UNCHANGED");
                } else {
                    outcomes.put(key, candidate.targetOp() == null ? "ARCHIVED" : "DELETED");
                }
            }
        }

        // The records after the plan: their category (D-1310) and their import key (D-1324: ARCHIVED frees it).
        Map<Long, Long> categoryOf = new HashMap<>();
        Map<Long, String> refOf = new HashMap<>();
        records.forEach((id, live) -> {
            categoryOf.put(id, live.row().categoryId());
            refOf.put(id, live.externalRef());
        });
        outcomes.forEach((key, outcome) -> {
            if (key.type() != RecordType.FAMILY_RECORD) {
                return;
            }
            Map<String, Object> target = byKey.get(key).targetContent();
            if (outcome.equals("RESTORED") || outcome.equals("RETURNED")) {
                categoryOf.put(key.id(), asLong(target.get("category")));
                refOf.put(key.id(), (String) target.get("externalRef"));
            } else if (outcome.equals("ARCHIVED")) {
                refOf.put(key.id(), null);
            }
        });

        // A category removal is KEPT while a family record row after the plan (deleted ones too, their row keeps the
        // reference: family_record's foreign key) or any member's posting (posting's foreign key) uses it.
        Map<Long, Integer> recordUses = new HashMap<>();
        categoryOf.values().stream().filter(Objects::nonNull).forEach(id -> recordUses.merge(id, 1, Integer::sum));
        Map<Long, Map<String, Object>> categoriesAfter = new LinkedHashMap<>(liveCategories);
        Map<Long, Map<String, Object>> categoryChanges = new LinkedHashMap<>();
        for (Map.Entry<Key, String> change : outcomes.entrySet()) {
            Key key = change.getKey();
            if (key.type() != RecordType.FAMILY_CATEGORY) {
                continue;
            }
            String outcome = change.getValue();
            if (outcome.equals("DELETED") || outcome.equals("ARCHIVED")) {
                if (recordUses.getOrDefault(key.id(), 0) + postingUses.getOrDefault(key.id(), 0) > 0) {
                    change.setValue("KEPT");
                } else {
                    categoriesAfter.remove(key.id());
                    categoryChanges.put(key.id(), null);
                }
            } else if (outcome.equals("RESTORED") || outcome.equals("RETURNED")) {
                categoriesAfter.put(key.id(), byKey.get(key).targetContent());
                categoryChanges.put(key.id(), byKey.get(key).targetContent());
            }
        }

        // The records' rules (D-1314, D-1317, D-1356), in memory.
        Set<String> seen = new HashSet<>();
        Map<Long, Boolean> recalculated = new HashMap<>();
        Map<Long, Boolean> later = new HashMap<>();
        Map<Long, Checked> checkedOf = new HashMap<>();
        Map<Long, Set<Long>> foreignLater = new HashMap<>();
        Map<Long, Set<Long>> paidLater = new TreeMap<>();
        int paymentLater = 0;
        for (Map.Entry<Key, String> change : outcomes.entrySet()) {
            Key key = change.getKey();
            String outcome = change.getValue();
            if (key.type() != RecordType.FAMILY_RECORD || !WRITTEN.contains(outcome)) {
                continue;
            }
            long id = key.id();
            Live live = records.get(id);
            if (live == null) {
                // Rows are only soft-deleted, and D-1307 found the versions match them.
                throw new IllegalStateException("family record " + id + " has versions and no row");
            }
            Map<Long, ShareRow> shares = liveShares.getOrDefault(id, Map.of());
            if (frozen(live.row(), shares, members)) {
                // updateRecord and delete stop there (D-1356).
                add(blockers, seen, id, RECORD_FROZEN, null, "family record " + id
                        + " is frozen: a member it involves has left the family budget");
                continue;
            }
            List<Link> recordLinks = links.getOrDefault(id, List.of());
            RecordRow target = null;
            if (outcome.equals("RESTORED") || outcome.equals("RETURNED")) {
                target = target(byKey.get(key).targetContent(), live.row());
            }
            // D-1311: a side another member put on an account of theirs that the write would change or remove. With
            // acceptance on (D-1487) the write posts the restorer alone and the record's paying side (the payer's
            // payment, a settlement's recorder's side) follows the record at its member's own Accept, as after any
            // member's edit (in another currency: D-1493); only a settlement's other side, which no change of another
            // member may move, still blocks.
            for (Link link : recordLinks) {
                boolean original = link.type().equals("PAYMENT") || link.memberId() == live.row().authorId();
                if (link.systemOwned() || link.memberId() == me && original) {
                    continue;
                }
                if (acceptanceOn && original) {
                    // D-1493: a side on an account in another currency than the target's, whose amount the restore
                    // moves, isn't rewritten into the record's currency: it goes to "paid later" at its member's
                    // Accept, for him to place (FamilyPostingService.side); counted for him alone (D-1495, D-1496).
                    if (target != null && link.sideCurrency() != null
                            && !link.sideCurrency().equals(target.currency()) && movesAmount(target, live.row())) {
                        foreignLater.computeIfAbsent(id, k -> new HashSet<>()).add(link.memberId());
                    }
                    continue;
                }
                if (target == null || movesSides(target, live.row())) {
                    add(blockers, seen, id, SIDE_PLACED, link.memberId(), ("%s has put their side of family record %d "
                            + "on an account of theirs; only they can change it").formatted(name(members,
                                    link.memberId()), id));
                }
            }
            if (target == null) {
                continue;
            }
            // D-1312, D-1358, D-1365: the paying member's payment with no entry now goes to "paid later", whoever that
            // member is; a RETURNED record has none once its deletion is posted. One that still has an entry (another
            // member's, with acceptance on, whose Accept of the deletion is still to come) keeps it: the restore posts
            // only the restorer then, and their Accept finds it where it is.
            Long payingMember = target.type().equals(SETTLEMENT)
                    ? (target.authorId() == target.payerId() || Objects.equals(target.authorId(), target.payeeId())
                            ? Long.valueOf(target.authorId()) : null)
                    // boxed: unboxing the inner null (a settlement its recorder isn't a side of) threw before
                    : Long.valueOf(target.payerId());
            Link own = recordLinks.stream().filter(l -> l.memberId() == me).findFirst().orElse(null);
            Member payer = payingMember == null ? null : members.get(payingMember);
            boolean posted = payer != null && payer.hasAccount() && payer.status() == MemberStatus.ACTIVE
                    && !payer.joinDate().isAfter(target.date());
            boolean linked = payingMember != null && recordLinks.stream()
                    .anyMatch(l -> l.memberId() == payingMember);
            boolean goesLater = posted && !linked;
            later.put(id, goesLater);
            if (goesLater) {
                paymentLater++;
                paidLater.computeIfAbsent(payingMember, k -> new TreeSet<>()).add(id);
            }
            Map<Long, ShareRow> targetShares = targetShares(byKey.get(key).targetContent());
            Long categoryId = target.categoryId();
            Map<String, Object> category = categoryId == null ? null : categoriesAfter.get(categoryId);
            Checked checked = FamilyRecordRules.restoreCheck(target, targetShares, live.row(), shares, members,
                    category == null ? null : new Category((String) category.get("code"),
                            (String) category.get("type"), Boolean.TRUE.equals(category.get("archived"))),
                    me, own != null && !own.systemOwned() && ownSide(own, live.row())
                            ? own.accountId() : null, own == null ? null : own.accountDefault(), goesLater);
            checkedOf.put(id, checked);
            if (checked.ownLater()) {
                // D-1499 = B, D-1512: the restorer's own side in another currency, whose amount the restore moves,
                // goes to her "paid later" in the write itself (Payment.Restored with later), for her to place.
                later.put(id, true);
                paymentLater++;
                paidLater.computeIfAbsent(me, k -> new TreeSet<>()).add(id);
            }
            for (Violation violation : checked.violations()) {
                blocker(blockers, seen, id, violation, members, categoryId, category);
            }
            if (checked.shares() != null && !target.type().equals(SETTLEMENT)) {
                recalculated.put(id, differ(checked.shares(), targetShares));
            }
        }

        // D-1493's sides: each on its own member's "paid later" at his Accept. They are about another member's own
        // account (its currency), so the preview the restorer sees never counts them (D-1495, D-1497); only the
        // per-member counts, which the snapshot restore stores for each member alone (D-1496), do.
        foreignLater.forEach((id, owners) -> {
            if (!Boolean.TRUE.equals(later.get(id))) {
                owners.forEach(owner -> paidLater.computeIfAbsent(owner, k -> new TreeSet<>()).add(id));
            }
        });

        // Unique keys after the plan (D-1225, D-1355): a RESTORED or RETURNED one that another holds is refused.
        Map<String, List<Key>> byUniqueKey = new TreeMap<>();
        refOf.forEach((id, ref) -> {
            if (ref != null) {
                byUniqueKey.computeIfAbsent("ref " + ref, k -> new ArrayList<>())
                        .add(new Key(RecordType.FAMILY_RECORD, id));
            }
        });
        categoriesAfter.forEach((id, c) -> byUniqueKey.computeIfAbsent("code " + c.get("code"),
                k -> new ArrayList<>()).add(new Key(RecordType.FAMILY_CATEGORY, id)));
        for (List<Key> same : byUniqueKey.values()) {
            if (same.size() < 2) {
                continue;
            }
            for (Key key : same) {
                String outcome = outcomes.get(key);
                if ("RESTORED".equals(outcome) || "RETURNED".equals(outcome)) {
                    Key other = same.stream().filter(k -> !k.equals(key)).findFirst().orElseThrow();
                    String noun = key.type() == RecordType.FAMILY_RECORD ? "family record" : "family category";
                    blockers.add(new Blocker(key.type().name(), key.id(), KEY_COLLISION, noun + " " + key.id()
                            + " has the same unique key as " + noun + " " + other.id()));
                }
            }
        }

        // The answer and the changes.
        List<KeptItem> kept = new ArrayList<>();
        Map<RecordType, Map<Long, Change>> changes = new LinkedHashMap<>();
        changes.put(RecordType.FAMILY_RECORD, new TreeMap<>());
        changes.put(RecordType.FAMILY_CATEGORY, new TreeMap<>());
        int recalculatedCount = 0;
        for (Map.Entry<Key, String> change : outcomes.entrySet()) {
            Key key = change.getKey();
            String outcome = change.getValue();
            Candidate candidate = byKey.get(key);
            counts.merge(outcome, 1, Integer::sum);
            boolean moved = Boolean.TRUE.equals(recalculated.get(key.id())) && key.type() == RecordType.FAMILY_RECORD
                    && (outcome.equals("RESTORED") || outcome.equals("RETURNED"));
            if (moved) {
                recalculatedCount++;
            }
            if (items.containsKey(outcome) && items.get(outcome).size() < RestorePlanner.ITEM_LIMIT) {
                items.get(outcome).add(new Item(key.type().name(), key.id(), moved ? Boolean.TRUE : null));
            }
            if (outcome.equals(KEPT_OTHER_MEMBER) && kept.size() < RestorePlanner.ITEM_LIMIT) {
                kept.add(new KeptItem(key.type().name(), key.id(), label(key, records, liveCategories, candidate),
                        candidate.otherMember()));
            }
            boolean record = key.type() == RecordType.FAMILY_RECORD;
            changes.get(key.type()).put(key.id(), new Change(outcome, candidate.targetVersionId(),
                    candidate.targetContent(), record && Boolean.TRUE.equals(later.get(key.id())), moved,
                    record ? checkedOf.get(key.id()) : null));
        }
        BudgetPreview preview = new BudgetPreview(family.ledgerId(), name, counts, items, paymentLater,
                paymentLater > 0 ? PAYMENT_LATER_NOTE : null, recalculatedCount, List.copyOf(kept),
                List.copyOf(blockers));
        return new Plan(preview, categoryChanges, changes, pendingCount,
                ownDeltas(outcomes, records, links, later, checkedOf, byKey, members, me), Map.copyOf(paidLater));
    }

    /**
     * A family snapshot's preview from the budget's plan made for every member's changes (D-1458): one
     * FAMILY_MEMBER_NOT_ACTIVE blocker per member who is no longer ACTIVE and whom records the plan would restore or
     * bring back name (as payer, payee or with a share), with his name and the number of those records (D-1475, no
     * silent reallocation), and FAMILY_ACCEPTANCE_OFF while the acceptance switch is off (D-1461). Reads the members
     * once; nothing is written.
     *
     * @param m the snapshot's revision
     * @param head the budget's revision the plan was made at
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public FamilySnapshotPreview ofFamilySnapshot(LedgerScope family, Plan plan, long m, long head) {
        BudgetPreview p = plan.preview();
        List<Blocker> blockers = new ArrayList<>(p.blockers());
        Map<Long, Member> members = members(family);
        Map<Long, Integer> named = new TreeMap<>();
        plan.changes().getOrDefault(RecordType.FAMILY_RECORD, Map.of()).values().stream()
                .filter(c -> c.outcome().equals("RESTORED") || c.outcome().equals("RETURNED"))
                .forEach(c -> involved(c.content()).stream()
                        .filter(id -> members.get(id) == null || members.get(id).status() != MemberStatus.ACTIVE)
                        .forEach(id -> named.merge(id, 1, Integer::sum)));
        if (!named.isEmpty()) {
            // Once per member (D-1488): the ledger-wide blocker below says it for every record that names him.
            blockers.removeIf(b -> b.reason().equals(MEMBER_NOT_ACTIVE) && b.recordType() != null);
        }
        named.forEach((id, n) -> {
            Member member = members.get(id);
            String label = member == null || member.status() == MemberStatus.FORMER ? "a former member"
                    : member.displayName();
            blockers.add(new Blocker(null, null, MEMBER_NOT_ACTIVE, ("%d %s of the snapshot %s %s, who is no longer "
                    + "in the family budget; restore can't move them to the others").formatted(n,
                            n == 1 ? "record" : "records", n == 1 ? "names" : "name", label)));
        });
        int own = plan.paidLater().getOrDefault(family.memberId(), Set.of()).size();
        if (!acceptance.enabled()) {
            blockers.add(new Blocker(null, null, ACCEPTANCE_OFF, "A family budget's snapshot can be restored only "
                    + "while changes are accepted by every member"));
        }
        return new FamilySnapshotPreview("SNAPSHOT", family.ledgerId(), p.name(), head, m, blockers.isEmpty(),
                p.counts(), p.items(), own == 0 ? null : own, own == 0 ? null : PAYMENT_LATER_NOTE, p.recalculated(),
                List.copyOf(blockers));
    }

    /** The members a record's content names: its payer, its payee and every member with a share that isn't 0. */
    private static Set<Long> involved(Map<String, Object> content) {
        Set<Long> ids = new java.util.TreeSet<>();
        if (content == null) {
            return ids;
        }
        Long payer = asLong(content.get("payer"));
        Long payee = asLong(content.get("payee"));
        if (payer != null) {
            ids.add(payer);
        }
        if (payee != null) {
            ids.add(payee);
        }
        targetShares(content).values().stream().filter(s -> s.amount().signum() != 0)
                .forEach(s -> ids.add(s.memberId()));
        return ids;
    }

    /**
     * What the write does to the restorer's own accounts (D-1384, D-1391, D-1395 as corrected), mirroring
     * {@code FamilyPostingService.post} with {@code Payment.Restored}: per account and currency, the change of its
     * balance through his payment or settlement side on it (a link that isn't system-owned, whose line on his account
     * the links statement read). The side keeps its entry only when the target still gives him a side of the same link
     * type (an expense's or income's payer: PAYMENT; a settlement's payer or payee: SETTLEMENT) and he is posted on the
     * target's date, and the payment isn't going to "paid later"; otherwise its line leaves the account. A kept side is
     * posted again on the same account: the record's paying side (his as payer or as the settlement's recorder) with
     * the plan's paying side (amount and currency, D-1366), any other side of a settlement with the amount and currency
     * its line holds; in the direction of the target's side (out for an expense's payer and a settlement's payer, in for
     * an income's receiver and a settlement's payee), with the target's sign (negative for a refund).
     */
    private static Map<Long, Map<String, BigDecimal>> ownDeltas(Map<Key, String> outcomes, Map<Long, Live> records,
            Map<Long, List<Link>> links, Map<Long, Boolean> later, Map<Long, Checked> checkedOf,
            Map<Key, Candidate> byKey, Map<Long, Member> members, long me) {
        Map<Long, Map<String, BigDecimal>> deltas = new TreeMap<>();
        Member mine = members.get(me);
        outcomes.forEach((key, outcome) -> {
            if (key.type() != RecordType.FAMILY_RECORD || !WRITTEN.contains(outcome)) {
                return;
            }
            Live live = records.get(key.id());
            for (Link link : links.getOrDefault(key.id(), List.of())) {
                if (link.memberId() != me || link.systemOwned() || link.accountId() == null
                        || link.ownAmount() == null) {
                    continue;
                }
                Map<String, BigDecimal> account = deltas.computeIfAbsent(link.accountId(), k -> new TreeMap<>());
                // The line it holds now goes; what the posting writes instead, if anything, comes back below.
                account.merge(link.ownCurrency(), link.ownAmount().negate(), BigDecimal::add);
                boolean removed = outcome.equals("DELETED") || outcome.equals("ARCHIVED");
                if (removed || Boolean.TRUE.equals(later.get(key.id())) || live == null) {
                    continue;
                }
                RecordRow target = target(byKey.get(key).targetContent(), live.row());
                String linkType;
                boolean out;
                boolean original;
                if (target.type().equals(SETTLEMENT)) {
                    if (target.payerId() == me) {
                        linkType = "SETTLEMENT";
                        out = true;
                    } else if (Objects.equals(target.payeeId(), me)) {
                        linkType = "SETTLEMENT";
                        out = false;
                    } else {
                        continue; // no side of his any more: deleted
                    }
                    original = target.authorId() == me;
                } else if (target.payerId() == me) {
                    linkType = "PAYMENT";
                    out = !target.type().equals(FamilyRecordRules.INCOME);
                    original = true;
                } else {
                    continue; // no longer the payer: his payment is deleted
                }
                boolean posted = mine != null && mine.hasAccount() && mine.status() == MemberStatus.ACTIVE
                        && !mine.joinDate().isAfter(target.date());
                if (!posted || !link.type().equals(linkType)) {
                    continue; // not posted, or a side of another link type: written new, on his placeholder
                }
                BigDecimal amount;
                String currency;
                Checked checked = checkedOf.get(key.id());
                if (original && checked != null && checked.side() != null) {
                    amount = checked.side().amount().abs();
                    currency = checked.side().currency();
                } else {
                    amount = link.ownAmount().abs();
                    currency = link.ownCurrency();
                }
                BigDecimal signed = target.refund() ? amount.negate() : amount;
                account.merge(currency, out ? signed.negate() : signed, BigDecimal::add);
            }
        });
        return deltas;
    }

    // --- In memory ---

    private record Key(RecordType type, long id) implements Comparable<Key> {
        @Override
        public int compareTo(Key other) {
            int byType = type.compareTo(other.type);
            return byType != 0 ? byType : Long.compare(id, other.id);
        }
    }

    /** D-1422's shape: a family record's target that is an import's CREATE version without the import reference. */
    private static boolean oldImportCreate(Candidate c) {
        return c.type() == RecordType.FAMILY_RECORD && "CREATE".equals(c.targetOp()) && "IMPORT".equals(c.targetCause())
                && c.targetContent() != null && c.targetContent().get("externalRef") == null;
    }

    /**
     * D-1422, D-1425: a target that is an import's CREATE version without the import reference (a record imported
     * before D-1413, whose reference the import stamped afterwards) gets the record's reference: its current one, so the
     * restore keeps its current import columns (D-1323's second case), or, when the columns are NULL now (cleared by an
     * archive, D-1324), the latest one its own earlier versions hold, so the restore sets them with the restore marker
     * (D-1323's third case). Any other target, and a record none of whose versions holds a reference, is planned as it
     * is. In memory, from what the plan reads, and {@link #earlierReferences} (D-1325).
     */
    private static Candidate keepingTheImportReference(Candidate c, Live live, Map<Long, String> earlierRefs) {
        if (!oldImportCreate(c) || live == null) {
            return c;
        }
        String ref = live.externalRef() != null ? live.externalRef() : earlierRefs.get(c.id());
        if (ref == null) {
            return c;
        }
        Map<String, Object> content = new LinkedHashMap<>(c.targetContent());
        content.put("externalRef", ref);
        return new Candidate(c.type(), c.id(), c.mine(), c.otherMember(), c.targetOp(), content,
                Canonical.hash(content), c.targetVersionId(), c.targetCause());
    }

    /**
     * D-1425: for these records (D-1422's shape, columns NULL now), the reference of each one's latest version that holds
     * one, by record id: one statement for all of them, none when there are none (D-1325). A record's versions are its
     * own, so the reference is the one its import gave it; whether another record holds it now is KEY_COLLISION's.
     */
    private Map<Long, String> earlierReferences(LedgerScope family, List<Long> ids) {
        Map<Long, String> refs = new HashMap<>();
        if (ids.isEmpty()) {
            return refs;
        }
        jdbc.sql("""
                SELECT DISTINCT ON (record_id) record_id, content ->> 'externalRef' AS ref
                FROM record_version
                WHERE ledger_id = :ledgerId AND record_type = 'FAMILY_RECORD' AND record_id IN (:ids)
                  AND content ->> 'externalRef' IS NOT NULL
                ORDER BY record_id, seq DESC""")
                .param("ledgerId", family.ledgerId()).param("ids", ids)
                .query((r, n) -> refs.put(r.getLong("record_id"), r.getString("ref")))
                .list();
        return refs;
    }

    /** A family record as it is now: its row, deleted or not, and its import key. */
    private record Live(RecordRow row, boolean deleted, String externalRef, BigDecimal storedAmount) {

        /** Its content, as RecordContents reads it for a version (ids, the stored signs). */
        Map<String, Object> content(List<Object> shares) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", row.type());
            m.put("date", row.date());
            m.put("category", row.categoryId());
            m.put("payer", row.payerId());
            m.put("payee", row.payeeId());
            m.put("amount", storedAmount);
            m.put("currency", row.currency());
            m.put("splitMethod", row.splitMethod());
            m.put("comment", row.comment());
            m.put("deleted", deleted);
            m.put("externalRef", externalRef);
            m.put("shares", shares);
            return m;
        }
    }

    /** A payment's or a settlement side's link that isn't detached; the account of his own side on an account. */
    /** @param sideCurrency the currency of the side's line on its member's own account (any member); null for none */
    private record Link(long memberId, String type, boolean systemOwned, Long accountId, String accountDefault,
            BigDecimal ownAmount, String ownCurrency, String sideCurrency) {
    }

    private static boolean removal(String op) {
        return "DELETE".equals(op) || "ARCHIVE".equals(op);
    }

    /** The target's family fields, with the live row's author, paying side, version and import stamps. */
    private static RecordRow target(Map<String, Object> c, RecordRow live) {
        BigDecimal amount = new BigDecimal(String.valueOf(c.get("amount")));
        return new RecordRow(live.id(), (String) c.get("type"), LocalDate.parse(String.valueOf(c.get("date"))),
                asLong(c.get("category")), amount.abs(), (String) c.get("currency"), (String) c.get("comment"),
                asLong(c.get("payer")), asLong(c.get("payee")), (String) c.get("splitMethod"), live.authorId(),
                live.createdAt(), live.updatedById(), live.updatedAt(), live.version(), live.originalAmount(),
                live.originalCurrency(), live.rate(), live.rateSource(), live.rateDate(), amount.signum() < 0,
                live.importedById(), live.importedAt());
    }

    private static Map<Long, ShareRow> targetShares(Map<String, Object> c) {
        Map<Long, ShareRow> shares = new LinkedHashMap<>();
        if (c.get("shares") instanceof List<?> list) {
            for (Object one : list) {
                Map<?, ?> s = (Map<?, ?>) one;
                Object bp = s.get("basisPoints");
                shares.put(asLong(s.get("member")), new ShareRow(asLong(s.get("member")),
                        new BigDecimal(String.valueOf(s.get("amount"))).abs(),
                        bp == null ? null : Integer.valueOf(String.valueOf(bp)), 0L, null));
            }
        }
        return shares;
    }

    /** Whether the target moves what a member's side holds: its type, date, amount, currency, payer or payee. */
    private static boolean movesSides(RecordRow target, RecordRow live) {
        return !target.type().equals(live.type()) || !target.date().equals(live.date())
                || target.amount().compareTo(live.amount()) != 0 || target.refund() != live.refund()
                || !target.currency().equals(live.currency()) || target.payerId() != live.payerId()
                || !Objects.equals(target.payeeId(), live.payeeId());
    }

    /** Whether the target moves the record's amount: its amount, sign or currency. */
    private static boolean movesAmount(RecordRow target, RecordRow live) {
        return target.amount().compareTo(live.amount()) != 0 || target.refund() != live.refund()
                || !target.currency().equals(live.currency());
    }

    /** Whether the link is the record's paying side: the payer's payment, or the recorder's side of a settlement. */
    private static boolean ownSide(Link link, RecordRow live) {
        return link.type().equals("PAYMENT") || link.memberId() == live.authorId();
    }

    /** Whether the computed shares differ from the target's, member by member, shares of 0 aside (D-1350). */
    private static boolean differ(List<Share> computed, Map<Long, ShareRow> target) {
        Map<Long, BigDecimal> mine = new TreeMap<>();
        computed.stream().filter(s -> s.amount().signum() != 0)
                .forEach(s -> mine.put(s.memberId(), s.amount().stripTrailingZeros()));
        Map<Long, BigDecimal> then = new TreeMap<>();
        target.values().stream().filter(s -> s.amount().signum() != 0)
                .forEach(s -> then.put(s.memberId(), s.amount().stripTrailingZeros()));
        return !mine.equals(then);
    }

    /** One blocker per record, code and member (D-1356), from a rule's violation. */
    static void blocker(List<Blocker> blockers, Set<String> seen, long id, Violation violation,
            Map<Long, Member> members, Long categoryId, Map<String, Object> category) {
        Long memberId = violation.memberId();
        Member member = memberId == null ? null : members.get(memberId);
        String code = violation.code();
        if (code.equals(FamilyRecordService.JOINED_AFTER) && memberId != null) {
            add(blockers, seen, id, JOINED_AFTER, memberId, ("family record %d is dated before %s joined, so it can't "
                    + "be restored as it was").formatted(id, name(members, memberId)));
        } else if ((code.equals(FamilyRecordService.PAYER) || code.equals(FamilyRecordService.PAYEE)
                || code.equals(FamilyLedgerService.NOT_ACTIVE_MEMBER)) && memberId != null
                && (member == null || member.status() != MemberStatus.ACTIVE)) {
            add(blockers, seen, id, MEMBER_NOT_ACTIVE, memberId, ("family record %d names %s, who is no longer in the "
                    + "family budget").formatted(id, name(members, memberId)));
        } else if (code.equals(FamilyRecordService.CATEGORY) && categoryId != null
                && (category == null || Boolean.TRUE.equals(category.get("archived")))) {
            add(blockers, seen, id, CATEGORY_MISSING, categoryId, ("family record %d uses category %d, which is "
                    + "missing or archived; restore that category first").formatted(id, categoryId));
        } else {
            add(blockers, seen, id, INVALID_TARGET, memberId, "family record " + id + ": " + violation.message());
        }
    }

    private static void add(List<Blocker> blockers, Set<String> seen, long id, String code, Long member,
            String message) {
        if (seen.add(id + " " + code + " " + member)) {
            blockers.add(new Blocker(FAMILY_RECORD, id, code, message));
        }
    }

    /**
     * What the preview calls a kept record (D-1354): "expense of 2026-09-10, 30.00 EUR" from the live row; a category
     * by its name.
     */
    private static String label(Key key, Map<Long, Live> records, Map<Long, Map<String, Object>> categories,
            Candidate candidate) {
        if (key.type() == RecordType.FAMILY_RECORD) {
            Live live = records.get(key.id());
            if (live == null) {
                return "family record " + key.id();
            }
            RecordRow row = live.row();
            return "%s of %s, %s %s".formatted(noun(row.type()), row.date(), live.storedAmount()
                    .setScale(ShareSplit.minorUnit(row.currency()), RoundingMode.HALF_UP).toPlainString(),
                    row.currency());
        }
        Map<String, Object> category = categories.get(key.id());
        if (category == null && candidate.targetContent() != null) {
            category = candidate.targetContent();
        }
        return category == null ? FAMILY_CATEGORY.toLowerCase(java.util.Locale.ROOT).replace('_', ' ') + " "
                + key.id() : String.valueOf(category.get("name"));
    }

    private static Long asLong(Object value) {
        return switch (value) {
            case null -> null;
            case Number n -> n.longValue();
            default -> Long.parseLong(value.toString());
        };
    }

    // --- The reads (D-1325: a fixed number per budget, none per record) ---

    private Map<Long, Live> records(LedgerScope family) {
        Map<Long, Live> records = new HashMap<>();
        jdbc.sql("""
                SELECT r.id, r.type, r.record_date, r.category_id, r.base_amount, r.currency, r.comment,
                       r.payer_member_id, r.payee_member_id, r.split_method, r.author_member_id, r.created_at,
                       r.updated_by_member_id, r.updated_at, r.version, r.original_amount, r.original_currency,
                       r.base_rate, r.base_rate_source, r.base_rate_date, r.imported_by_member_id, r.imported_at,
                       r.deleted_at IS NOT NULL AS deleted, r.external_ref
                FROM family_record r WHERE r.ledger_id = :ledgerId""")
                .param("ledgerId", family.ledgerId())
                .query(row -> {
                    BigDecimal stored = row.getBigDecimal("base_amount");
                    RecordRow record = new RecordRow(row.getLong("id"), row.getString("type"),
                            row.getObject("record_date", LocalDate.class), row.getObject("category_id", Long.class),
                            stored.abs(), row.getString("currency"), row.getString("comment"),
                            row.getLong("payer_member_id"), row.getObject("payee_member_id", Long.class),
                            row.getString("split_method"), row.getLong("author_member_id"),
                            row.getTimestamp("created_at").toInstant(), row.getLong("updated_by_member_id"),
                            row.getTimestamp("updated_at").toInstant(), row.getInt("version"),
                            row.getBigDecimal("original_amount").abs(), row.getString("original_currency"),
                            row.getBigDecimal("base_rate"), row.getString("base_rate_source"),
                            row.getObject("base_rate_date", LocalDate.class), stored.signum() < 0,
                            row.getObject("imported_by_member_id", Long.class),
                            row.getTimestamp("imported_at") == null ? null
                                    : row.getTimestamp("imported_at").toInstant());
                    records.put(record.id(), new Live(record, row.getBoolean("deleted"), row.getString("external_ref"),
                            stored));
                });
        return records;
    }

    /** The shares of the records with a version after M: as rows (magnitudes) and as content (stored signs). */
    private void candidateShares(LedgerScope family, long m, Long only, Map<Long, Map<Long, ShareRow>> rows,
            Map<Long, List<Object>> content) {
        jdbc.sql("""
                SELECT s.record_id, s.member_id, s.amount, s.share_bp, s.updated_by_member_id, s.updated_at
                FROM family_share s
                WHERE s.ledger_id = :ledgerId
                  AND (s.record_id = CAST(:only AS bigint)
                       OR CAST(:only AS bigint) IS NULL
                          AND s.record_id IN (SELECT v.record_id FROM record_version v
                                              WHERE v.ledger_id = :ledgerId AND v.revision > :m
                                                AND v.record_type = 'FAMILY_RECORD'))
                ORDER BY s.record_id, s.member_id""")
                .param("ledgerId", family.ledgerId()).param("m", m).param("only", only)
                .query(row -> {
                    long record = row.getLong("record_id");
                    long member = row.getLong("member_id");
                    Integer bp = row.getObject("share_bp", Integer.class);
                    rows.computeIfAbsent(record, k -> new LinkedHashMap<>()).put(member, new ShareRow(member,
                            row.getBigDecimal("amount").abs(), bp, row.getLong("updated_by_member_id"),
                            row.getTimestamp("updated_at").toInstant()));
                    Map<String, Object> s = new LinkedHashMap<>();
                    s.put("member", member);
                    s.put("amount", row.getBigDecimal("amount"));
                    s.put("basisPoints", bp);
                    content.computeIfAbsent(record, k -> new ArrayList<>()).add(s);
                });
    }

    private Map<Long, Member> members(LedgerScope family) {
        Map<Long, Member> members = new LinkedHashMap<>();
        jdbc.sql("""
                SELECT id, display_name, status, user_sub IS NOT NULL AS has_account, join_date, share_bp, claimed_seat
                FROM ledger_member WHERE ledger_id = :ledgerId ORDER BY join_date, id""")
                .param("ledgerId", family.ledgerId())
                .query(row -> {
                    members.put(row.getLong("id"), new Member(row.getLong("id"), row.getString("display_name"),
                            MemberStatus.valueOf(row.getString("status")), row.getBoolean("has_account"),
                            row.getObject("join_date", LocalDate.class), row.getObject("share_bp", Integer.class),
                            row.getBoolean("claimed_seat")));
                });
        return members;
    }

    /** The family categories, each as its version's content (RecordContents). */
    private Map<Long, Map<String, Object>> categories(LedgerScope family) {
        Map<Long, Map<String, Object>> categories = new LinkedHashMap<>();
        jdbc.sql("""
                SELECT id, code, name, type, archived_at IS NOT NULL AS archived FROM category
                WHERE ledger_id = :ledgerId AND user_id IS NULL ORDER BY id""")
                .param("ledgerId", family.ledgerId())
                .query(row -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("code", row.getString("code"));
                    m.put("name", row.getString("name"));
                    m.put("type", row.getString("type"));
                    m.put("archived", row.getBoolean("archived"));
                    categories.put(row.getLong("id"), m);
                });
        return categories;
    }

    /** How many postings of any member's ledger use each family category (posting.category_id). */
    private Map<Long, Integer> postingUses(LedgerScope family) {
        Map<Long, Integer> uses = new HashMap<>();
        jdbc.sql("""
                SELECT p.category_id, count(*) AS n FROM posting p
                WHERE p.category_id IN (SELECT id FROM category WHERE ledger_id = :ledgerId)
                GROUP BY p.category_id""")
                .param("ledgerId", family.ledgerId())
                .query(row -> {
                    uses.put(row.getLong("category_id"), row.getInt("n"));
                });
        return uses;
    }

    /**
     * The payment and settlement links of the records with a version after M that aren't detached; for the member's
     * own side on an account of his, that account and its default currency.
     */
    private Map<Long, List<Link>> links(LedgerScope family, long m, Long only, long me) {
        Map<Long, List<Link>> links = new HashMap<>();
        jdbc.sql("""
                SELECT l.record_id, l.member_id, l.link_type, l.system_owned, own.id AS account_id,
                       own.default_currency, own.amount AS own_amount, own.currency AS own_currency,
                       side.currency AS side_currency
                FROM family_entry_link l
                LEFT JOIN LATERAL (
                    SELECT a.id, a.default_currency, p.amount, p.currency FROM posting p JOIN account a ON a.id = p.account_id
                    WHERE p.entry_id = l.entry_id AND l.member_id = :me AND NOT l.system_owned
                      AND a.family_ledger_id IS NULL AND NOT a.is_system
                    ORDER BY p.line_no LIMIT 1) own ON TRUE
                LEFT JOIN LATERAL (
                    SELECT p.currency FROM posting p JOIN account a ON a.id = p.account_id
                    WHERE p.entry_id = l.entry_id AND NOT l.system_owned
                      AND a.family_ledger_id IS NULL AND NOT a.is_system
                    ORDER BY p.line_no LIMIT 1) side ON TRUE
                WHERE l.family_ledger_id = :ledgerId AND l.detached_at IS NULL
                  AND l.link_type IN ('PAYMENT', 'SETTLEMENT')
                  AND (l.record_id = CAST(:only AS bigint)
                       OR CAST(:only AS bigint) IS NULL
                          AND l.record_id IN (SELECT v.record_id FROM record_version v
                                              WHERE v.ledger_id = :ledgerId AND v.revision > :m
                                                AND v.record_type = 'FAMILY_RECORD'))
                ORDER BY l.record_id, l.id""")
                .param("ledgerId", family.ledgerId()).param("m", m).param("me", me).param("only", only)
                .query(row -> {
                    links.computeIfAbsent(row.getLong("record_id"), k -> new ArrayList<>()).add(new Link(
                            row.getLong("member_id"), row.getString("link_type"), row.getBoolean("system_owned"),
                            row.getObject("account_id", Long.class), row.getString("default_currency"),
                            row.getBigDecimal("own_amount"), row.getString("own_currency"),
                            row.getString("side_currency")));
                });
        return links;
    }
}
