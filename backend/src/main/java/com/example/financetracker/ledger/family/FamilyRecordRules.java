package com.example.financetracker.ledger.family;

import static com.example.financetracker.ledger.family.FamilyRecordService.ACCOUNT_AMOUNT;
import static com.example.financetracker.ledger.family.FamilyRecordService.AMOUNT;
import static com.example.financetracker.ledger.family.FamilyRecordService.AMOUNTS_DONT_ADD_UP;
import static com.example.financetracker.ledger.family.FamilyRecordService.AMOUNTS_NEEDED;
import static com.example.financetracker.ledger.family.FamilyRecordService.CATEGORY;
import static com.example.financetracker.ledger.family.FamilyRecordService.JOINED_AFTER;
import static com.example.financetracker.ledger.family.FamilyRecordService.NO_MEMBERS;
import static com.example.financetracker.ledger.family.FamilyRecordService.PAYER;
import static com.example.financetracker.ledger.family.FamilyRecordService.PAYMENT;
import static com.example.financetracker.ledger.family.FamilyRecordService.SHARE;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.example.financetracker.ledger.ConflictException;
import com.example.financetracker.ledger.RuleViolationException.Violation;
import com.example.financetracker.ledger.family.RecordSplit.ShareInput;
import com.example.financetracker.ledger.family.ShareSplit.Share;
import com.example.financetracker.ledger.family.ShareSplit.Weight;
import com.example.financetracker.ledger.family.posting.FamilyPostingService;
import com.example.financetracker.ledger.family.posting.FamilyPostingService.Payment;

/**
 * The rules a change of a family record runs (date, category, payer, payee, amounts, currency, split, join dates,
 * frozen), over data the caller has loaded: no query and no write (ADR 0006, D-1317). {@link FamilyRecordService}'s
 * create, change and settlement paths call them as they always did; {@link FamilyRestorePlanner} calls the same code on
 * a restore's target ({@link #restoreCheck}), so that a preview and the later write refuse the same records.
 */
final class FamilyRecordRules {

    static final String EXPENSE = "EXPENSE";
    static final String INCOME = "INCOME";
    static final String SETTLEMENT = "SETTLEMENT";

    private FamilyRecordRules() {
    }

    // --- What the rules read ---

    record Ledger(LocalDate startDate, String baseCurrency, SplitRule splitRule) {
    }

    /** @param claimedSeat whether the member took a seat by a claim and hasn't left and returned since (D-35, V10) */
    record Member(long id, String displayName, MemberStatus status, boolean hasAccount, LocalDate joinDate,
            Integer share, boolean claimedSeat) {
    }

    /**
     * @param categoryId null for a settlement
     * @param amount the record's amount, in {@code currency} (D-45), above 0: the stored amount of a refund is negative
     *        and read as its magnitude, with {@code refund} (D-79)
     * @param originalAmount the paying side, in {@code originalCurrency} (D-87), above 0 likewise
     * @param payeeId who received a settlement; null otherwise
     * @param splitMethod null for a settlement
     */
    record RecordRow(long id, String type, LocalDate date, Long categoryId, BigDecimal amount,
            String currency, String comment,
            long payerId, Long payeeId, String splitMethod, long authorId, Instant createdAt, long updatedById,
            Instant updatedAt, int version, BigDecimal originalAmount, String originalCurrency, BigDecimal rate,
            String rateSource, LocalDate rateDate, boolean refund, Long importedById, Instant importedAt) {
    }

    record ShareRow(long memberId, BigDecimal amount, Integer basisPoints, long updatedById,
            Instant updatedAt) {
    }

    /** A family category as the category rule reads it. */
    record Category(String code, String type, boolean archived) {
    }

    /**
     * The paying side (D-87): what went from or into the account of the payer, the receiver or a settlement's recorder,
     * in that account's currency, as {@code original_amount} and {@code original_currency} hold it. It is the record's
     * amount in the record's currency, unless it is on an account in another currency, with the amount entered
     * ({@code ENTERED}); a record converted at a rate before V11 keeps its rate and source (D-13).
     */
    record Side(BigDecimal amount, String currency, BigDecimal rate, String source, LocalDate rateDate) {

        static Side of(BigDecimal amount, String currency) {
            return new Side(amount, currency, null, null, null);
        }

        static Side entered(BigDecimal amount, String currency) {
            return new Side(amount, currency, null, "ENTERED", null);
        }
    }

    // --- Names ---

    /** What the screens call a record of the type: "expense", "income" or "settlement". */
    static String noun(String type) {
        return switch (type) {
            case INCOME -> "income";
            case SETTLEMENT -> "settlement";
            default -> "expense";
        };
    }

    static String article(String type) {
        return (type.equals(SETTLEMENT) ? "a " : "an ") + noun(type);
    }

    /** What the payer of a record of the type did with its amount: "paid" an expense, "received" an income. */
    static String paid(String type) {
        return type.equals(INCOME) ? "received" : "paid";
    }

    static String capitalized(String type) {
        String noun = noun(type);
        return Character.toUpperCase(noun.charAt(0)) + noun.substring(1);
    }

    static String name(Map<Long, Member> members, long memberId) {
        Member member = members.get(memberId);
        return member == null ? "Member " + memberId : member.displayName();
    }

    // --- The rules ---

    static void requireStarted(Ledger ledger, LocalDate date, String type) {
        if (date.isBefore(ledger.startDate())) {
            throw new ConflictException(("The family budget starts on %s, and %s can't be dated before its start date")
                    .formatted(ledger.startDate(), article(type)));
        }
    }

    /** The category rule over the category as read: null for one that isn't the family budget's. */
    static void categoryViolations(Category category, long categoryId, String type, List<Violation> violations) {
        if (category == null) {
            violations.add(new Violation(CATEGORY, null,
                    "category %d is not a category of the family budget".formatted(categoryId)));
        } else if (category.archived()) {
            violations.add(new Violation(CATEGORY, null,
                    "the category %s is archived".formatted(category.code())));
        } else if (!category.type().equals(type)) {
            violations.add(new Violation(CATEGORY, null,
                    "the category %s is %s, and %s needs an %s category"
                            .formatted(category.code(), category.type(), article(type), type)));
        }
    }

    static void checkAmount(BigDecimal amount, String currency, int scale, List<Violation> violations) {
        if (amount.signum() <= 0) {
            violations.add(new Violation(AMOUNT, null, "the amount must be above 0"));
        } else if (amount.stripTrailingZeros().scale() > scale) {
            violations.add(new Violation(AMOUNT, null, "the amount %s has more decimals than %s has (%d)"
                    .formatted(amount.toPlainString(), currency, scale)));
        } else if (amount.precision() - amount.scale() > 15) {
            violations.add(new Violation(AMOUNT, null, "the amount %s is too large".formatted(amount.toPlainString())));
        }
    }

    /** The member, if they are an ACTIVE member of the family ledger; else a violation with the code. */
    static Member active(Map<Long, Member> members, long memberId, String code, List<Violation> violations) {
        Member member = members.get(memberId);
        if (member == null || member.status() != MemberStatus.ACTIVE) {
            violations.add(new Violation(code, memberId,
                    "Member %d is not an active member of the family budget".formatted(memberId)));
            return null;
        }
        return member;
    }

    static Side sideOf(RecordRow record) {
        return new Side(record.originalAmount(), record.originalCurrency(), record.rate(), record.rateSource(),
                record.rateDate());
    }

    static boolean sameSide(Side one, Side other) {
        return one.amount().compareTo(other.amount()) == 0 && one.currency().equals(other.currency())
                && Objects.equals(one.source(), other.source()) && Objects.equals(one.rateDate(), other.rateDate())
                && (one.rate() == null ? other.rate() == null
                        : other.rate() != null && one.rate().compareTo(other.rate()) == 0);
    }

    /** Which way a side's money went: "from" the account that paid, "into" the one that received. */
    static String way(String type, boolean pays) {
        return switch (type) {
            case INCOME -> "into";
            case SETTLEMENT -> pays ? "from" : "into";
            default -> "from";
        };
    }

    /**
     * The paying side of the member who names how they paid or received (D-87, D-89), as
     * {@code FamilyRecordService.payingSide} describes it; {@code accountDefault} is the default currency of the
     * account an {@link FamilyPostingService.OwnAccount} names (null if it holds any), which the caller read.
     */
    static Side side(Payment payment, String accountDefault, BigDecimal amount, String currency,
            BigDecimal accountAmount, String requested, RecordRow before, Long currentAccountId, boolean amountMoves,
            long memberId, List<Violation> violations, String type, String way) {
        if (payment instanceof FamilyPostingService.OwnAccount own) {
            Side current = before == null ? null : sideOf(before);
            boolean sameAccount = current != null && currentAccountId != null && currentAccountId == own.accountId();
            // The paying currency: as named; else on the same account the one chosen before, when it isn't the
            // default that account then had; else the account's default, else the record's (D-89).
            String paying;
            if (requested != null) {
                paying = requested;
            } else if (sameAccount && !current.currency().equals(
                    accountDefault == null ? before.currency() : accountDefault)) {
                paying = current.currency();
            } else {
                paying = accountDefault == null ? currency : accountDefault;
            }
            if (paying.equals(currency)) {
                if (accountAmount != null && accountAmount.compareTo(amount) != 0) {
                    violations.add(new Violation(ACCOUNT_AMOUNT, memberId, ("your side is in %s, the %s's currency, "
                            + "so what went %s the account is the %s's amount").formatted(currency, noun(type), way,
                            noun(type))));
                }
                return Side.of(amount, currency);
            }
            if (accountAmount == null) {
                if (sameAccount && !amountMoves && current.currency().equals(paying)) {
                    return current;
                }
                violations.add(new Violation(ACCOUNT_AMOUNT, memberId, ("your side is in %s and the %s in %s: name "
                        + "the amount that went %s the account").formatted(paying, noun(type), currency, way)));
                return Side.of(amount, currency);
            }
            int before0 = violations.size();
            checkAmount(accountAmount, paying, ShareSplit.minorUnit(paying), violations);
            violations.replaceAll(v -> violations.indexOf(v) >= before0 && v.code().equals(AMOUNT)
                    ? new Violation(ACCOUNT_AMOUNT, memberId, v.message()) : v);
            return violations.size() > before0 ? Side.of(amount, currency)
                    : Side.entered(inMinorUnits(accountAmount, paying), paying);
        }
        if (accountAmount != null) {
            violations.add(new Violation(ACCOUNT_AMOUNT, memberId, ("name the amount only with an account of yours in "
                    + "another currency than the %s's, %s").formatted(noun(type), currency)));
        } else if (requested != null && !requested.equals(currency)) {
            violations.add(otherCurrencyWithoutAccount(memberId, type, currency));
        }
        return Side.of(amount, currency);
    }

    /** A paying currency named without an account of the member's: "Specify later" is in the record's currency. */
    static Violation otherCurrencyWithoutAccount(long memberId, String type, String currency) {
        return new Violation(ACCOUNT_AMOUNT, memberId, ("a paying currency other than the %s's, %s, goes only with an "
                + "account of yours; \"Specify later\" is in %s").formatted(noun(type), currency, currency));
    }

    /** The amount as the database stores it: a refund's, an expense with a minus, is negative (D-79). */
    static BigDecimal signed(BigDecimal magnitude, boolean refund) {
        return refund ? magnitude.negate() : magnitude;
    }

    static BigDecimal inMinorUnits(BigDecimal amount, String currency) {
        return amount.setScale(ShareSplit.minorUnit(currency), RoundingMode.UNNECESSARY);
    }

    /** Whether no amount was refused, so that shares can follow from it. */
    static boolean amountValid(List<Violation> violations) {
        return violations.stream().noneMatch(v -> v.code().equals(AMOUNT));
    }

    static Violation noAccount(Member payer) {
        return new Violation(PAYMENT, payer.id(), ("%s has no account, so there is no account of theirs to pay with")
                .formatted(payer.displayName()));
    }

    static Violation notYou(Member payer, String type) {
        return new Violation(PAYER, payer.id(), ("%s has an account: only they can record what they %s; name "
                + "yourself, or a member without an account").formatted(payer.displayName(), paid(type)));
    }

    static Violation notYourPayment(long payerId, String type) {
        return new Violation(PAYMENT, payerId, type.equals(INCOME)
                ? "a private note goes only on your own receipt, and you didn't receive this"
                : "a private note goes only on your own payment, and you didn't pay this");
    }

    /**
     * The shares after a new amount, date or payer, by the record's stored split (D-12, D-14): equal shares among its
     * members as of the new date, the same percentages, the same member, or the same amounts. Among the members of
     * equal shares, a member with an account drops out when the date moves before their join date, and comes in when it
     * moves from before their join date to it or after, so that their share entry appears or goes (D-7); not one who
     * took a seat, who takes part either way, their part moving between the opening balance and an entry (D-35); a member added
     * since doesn't come in (D-18: records are never split again for a new member). A new amount of a split by amounts
     * needs the new amounts with it.
     */
    static List<Share> resplit(RecordRow record, Map<Long, ShareRow> old, BigDecimal amount, boolean amountChanged,
            int scale, LocalDate date, long payerId, Map<Long, Member> members, Set<Long> guests,
            List<Violation> violations) {
        List<Member> byJoinDate = members.values().stream()
                .sorted(Comparator.comparing(Member::joinDate).thenComparing(Member::id)).toList();
        int before = violations.size();
        String type = record.type();
        switch (record.splitMethod()) {
            case "EQUAL" -> {
                List<Long> participants = byJoinDate.stream()
                        .filter(m -> m.status() == MemberStatus.ACTIVE && sharesOn(m, date, guests)
                                && (old.containsKey(m.id()) || m.hasAccount() && !m.claimedSeat()
                                        && m.joinDate().isAfter(record.date())))
                        .map(Member::id).toList();
                if (participants.isEmpty()) {
                    violations.add(new Violation(NO_MEMBERS, null, "no active member shares %s of %s"
                            .formatted(article(type), date)));
                    return List.of();
                }
                return ShareSplit.equal(amount, scale, participants, payerId);
            }
            case "PERCENT" -> {
                List<Weight> weights = new ArrayList<>();
                for (Member member : byJoinDate) {
                    ShareRow share = old.get(member.id());
                    if (share == null) {
                        continue;
                    }
                    int basisPoints = share.basisPoints() == null ? 0 : share.basisPoints();
                    if (basisPoints > 0 && !sharesOn(member, date, guests)) {
                        violations.add(joinedAfter(member, date, type));
                    }
                    weights.add(new Weight(member.id(), basisPoints, basisPoints));
                }
                return violations.size() > before ? List.of() : ShareSplit.percent(amount, scale, weights, payerId);
            }
            case "ONE_MEMBER" -> {
                ShareRow on = old.values().stream().max(Comparator.comparing(ShareRow::amount)).orElseThrow();
                Member member = members.get(on.memberId());
                if (!sharesOn(member, date, guests)) {
                    violations.add(joinedAfter(member, date, type));
                    return List.of();
                }
                return ShareSplit.oneMember(amount, scale, member.id());
            }
            case "AMOUNT" -> {
                if (amountChanged) {
                    violations.add(new Violation(AMOUNTS_NEEDED, null, ("the %s is split by amounts: send the new "
                            + "amounts with the new amount").formatted(noun(type))));
                    return List.of();
                }
                List<Share> shares = new ArrayList<>();
                for (Member member : byJoinDate) {
                    ShareRow share = old.get(member.id());
                    if (share == null) {
                        continue;
                    }
                    if (share.amount().signum() > 0 && !sharesOn(member, date, guests)) {
                        violations.add(joinedAfter(member, date, type));
                    }
                    shares.add(new Share(member.id(), share.amount(), null));
                }
                return violations.size() > before ? List.of() : shares;
            }
            default -> throw new IllegalStateException("Unknown split method " + record.splitMethod());
        }
    }

    /**
     * The shares of the amount (D-12). Shares go to ACTIVE members only, and to a member with an account only for a
     * record on or after their join date, which is when records are posted to them (D-7, D-18).
     */
    static List<Share> split(RecordSplit split, BigDecimal amount, int scale, LocalDate date, long payerId,
            Ledger ledger, Map<Long, Member> members, Set<Long> guests, List<Violation> violations, String type) {
        RecordSplit wanted = split == null ? RecordSplit.rule() : split;
        List<Member> byJoinDate = members.values().stream()
                .sorted(Comparator.comparing(Member::joinDate).thenComparing(Member::id)).toList();
        int before = violations.size();
        switch (wanted.method()) {
            case RULE -> {
                if (ledger.splitRule() == SplitRule.EQUAL) {
                    List<Long> participants = byJoinDate.stream()
                            .filter(m -> m.status() == MemberStatus.ACTIVE && sharesOn(m, date, guests))
                            .map(Member::id).toList();
                    if (participants.isEmpty()) {
                        violations.add(new Violation(NO_MEMBERS, null, "no active member shares %s of %s"
                                .formatted(article(type), date)));
                        return List.of();
                    }
                    return ShareSplit.equal(amount, scale, participants, payerId);
                }
                List<Weight> weights = new ArrayList<>();
                for (Member member : byJoinDate) {
                    if (member.status() == MemberStatus.ACTIVE && member.share() != null) {
                        if (member.share() > 0 && !sharesOn(member, date, guests)) {
                            violations.add(joinedAfter(member, date, type));
                        }
                        weights.add(new Weight(member.id(), member.share(), member.share()));
                    }
                }
                return violations.size() > before ? List.of() : ShareSplit.percent(amount, scale, weights, payerId);
            }
            case PERCENT -> {
                Map<Long, ShareInput> inputs = inputs(wanted, members, date, guests, violations, true, type);
                long total = 0;
                boolean valid = true;
                for (ShareInput input : inputs.values()) {
                    if (input.basisPoints() == null || input.basisPoints() < 0 || input.basisPoints() > 10_000) {
                        violations.add(new Violation(SHARE, input.memberId(), ("%s needs a share from 0 to 10000 "
                                + "basis points").formatted(name(members, input.memberId()))));
                        valid = false;
                    } else {
                        total += input.basisPoints();
                    }
                }
                if (valid && !inputs.isEmpty() && total != BasisPoints.WHOLE) {
                    violations.add(FamilyLedgerService.sumNotWhole(total));
                }
                if (violations.size() > before) {
                    return List.of();
                }
                List<Weight> weights = byJoinDate.stream().filter(m -> inputs.containsKey(m.id()))
                        .map(m -> new Weight(m.id(), inputs.get(m.id()).basisPoints(), inputs.get(m.id()).basisPoints()))
                        .toList();
                return ShareSplit.percent(amount, scale, weights, payerId);
            }
            case AMOUNT -> {
                Map<Long, ShareInput> inputs = inputs(wanted, members, date, guests, violations, false, type);
                boolean valid = true;
                for (ShareInput input : inputs.values()) {
                    BigDecimal share = input.amount();
                    if (share == null || share.signum() < 0 || share.stripTrailingZeros().scale() > scale) {
                        violations.add(new Violation(SHARE, input.memberId(), ("%s needs an amount of 0 or more, with "
                                + "at most %d decimals").formatted(name(members, input.memberId()), scale)));
                        valid = false;
                    }
                }
                List<Share> shares = List.of();
                if (valid && !inputs.isEmpty()) {
                    try {
                        shares = ShareSplit.amounts(amount, scale, inputs.values().stream()
                                .map(input -> new Share(input.memberId(), input.amount(), null)).toList());
                    } catch (IllegalArgumentException e) {
                        violations.add(new Violation(AMOUNTS_DONT_ADD_UP, null, e.getMessage()));
                    }
                }
                if (violations.size() > before) {
                    return List.of();
                }
                Map<Long, Share> byMember = new HashMap<>();
                shares.forEach(share -> byMember.put(share.memberId(), share));
                return byJoinDate.stream().filter(m -> byMember.containsKey(m.id())).map(m -> byMember.get(m.id()))
                        .toList();
            }
            case ONE_MEMBER -> {
                Long memberId = wanted.memberId();
                Member member = memberId == null ? null : members.get(memberId);
                if (member == null || member.status() != MemberStatus.ACTIVE) {
                    violations.add(memberId == null
                            ? new Violation(SHARE, null, "name the member the whole amount is on")
                            : FamilyLedgerService.notActive(memberId));
                    return List.of();
                }
                if (!sharesOn(member, date, guests)) {
                    violations.add(joinedAfter(member, date, type));
                    return List.of();
                }
                return ShareSplit.oneMember(amount, scale, memberId);
            }
            default -> throw new IllegalArgumentException("Unknown split " + wanted.method());
        }
    }

    /** The shares as entered, by member, each of an ACTIVE member who shares records of the date, once. */
    static Map<Long, ShareInput> inputs(RecordSplit split, Map<Long, Member> members, LocalDate date,
            Set<Long> guests, List<Violation> violations, boolean percent, String type) {
        Map<Long, ShareInput> inputs = new LinkedHashMap<>();
        Set<Long> reported = new HashSet<>();
        for (ShareInput input : split.shares()) {
            Member member = members.get(input.memberId());
            if (inputs.putIfAbsent(input.memberId(), input) != null) {
                // The first one counts; the others are reported once.
                if (reported.add(input.memberId())) {
                    violations.add(FamilyLedgerService.duplicate(input.memberId()));
                }
            } else if (member == null || member.status() != MemberStatus.ACTIVE) {
                violations.add(FamilyLedgerService.notActive(input.memberId()));
            } else if (!sharesOn(member, date, guests) && (percent ? input.basisPoints() != null && input.basisPoints() > 0
                    : input.amount() != null && input.amount().signum() > 0)) {
                violations.add(joinedAfter(member, date, type));
            }
        }
        if (inputs.isEmpty()) {
            violations.add(new Violation(SHARE, null, "the shares are missing"));
        }
        return inputs;
    }

    /**
     * Whether the member takes part in a record of the date (D-18 as amended, D-35, D-39): a member without an account,
     * and a member who took a seat, in any record from the family ledger's start date (a claim changes nothing about who
     * takes part, only where the claimer's postings go); a new member and one who returned, in those on or after their
     * join date. Records are posted to a member with an account only from their join date (FamilyPostingService), so a
     * claimed seat's part of a record before its claim's date is in their opening balance.
     */
    static boolean joinedBy(Member member, LocalDate date) {
        return !member.hasAccount() || member.claimedSeat() || !member.joinDate().isAfter(date);
    }

    /**
     * Whether the member may have a share of a record of the date: as {@link #joinedBy}, or as one of the record's
     * {@link #guests}, who keeps their part in it.
     */
    static boolean sharesOn(Member member, LocalDate date, Set<Long> guests) {
        return joinedBy(member, date) || guests.contains(member.id());
    }

    /**
     * The record's members from before their join date (F5, D-18; D-39): members with an account who joined after the
     * record's date, and who were in it already, as its payer, its receiver or with a share. They stay in it as they
     * were, through any change that keeps it before their join date: their part of it is in their opening balance, or
     * for a member who returned in their correction (FamilyPostingService). A member who took a seat takes part in any
     * record anyway ({@link #joinedBy}, D-35); for them this says only that the record has no payment entry of theirs.
     * Nobody else with an account comes into a record dated before their join date.
     */
    static Set<Long> guests(RecordRow record, Map<Long, ShareRow> shares, Map<Long, Member> members) {
        Set<Long> involved = new HashSet<>(shares.keySet());
        involved.add(record.payerId());
        if (record.payeeId() != null) {
            involved.add(record.payeeId());
        }
        Set<Long> guests = new HashSet<>();
        for (long memberId : involved) {
            Member member = members.get(memberId);
            if (member != null && member.hasAccount() && member.joinDate().isAfter(record.date())) {
                guests.add(memberId);
            }
        }
        return guests;
    }

    /** A member's own part of a record dated before they took their seat, which no entry of theirs holds (D-18). */
    static Violation beforeJoining(Member member, String type) {
        return new Violation(PAYMENT, member.id(), ("this %s is dated before %s took their place in the family budget "
                + "on %s, so it is part of their opening balance and has no account of theirs")
                .formatted(noun(type), member.displayName(), member.joinDate()));
    }

    static Violation joinedAfter(Member member, LocalDate date, String type) {
        return new Violation(JOINED_AFTER, member.id(), "%s joined on %s, after the %s's date %s"
                .formatted(member.displayName(), member.joinDate(), noun(type), date));
    }

    /** The split method a record stores (topic D): the rule's EQUAL or, for its custom shares, PERCENT. */
    static String method(RecordSplit split, Ledger ledger) {
        RecordSplit.Method method = split == null ? RecordSplit.Method.RULE : split.method();
        return switch (method) {
            case RULE -> ledger.splitRule() == SplitRule.EQUAL ? "EQUAL" : "PERCENT";
            case PERCENT -> "PERCENT";
            case AMOUNT -> "AMOUNT";
            case ONE_MEMBER -> "ONE_MEMBER";
        };
    }

    /** The answer of a change of a frozen record (D-19, D-20). */
    static String frozenMessage(String type) {
        return ("The %s is frozen: a member it involves has left the family budget or "
                + "deleted their data, so nobody can change it").formatted(noun(type));
    }

    /** A record whose payer, or a member with a share, has left or deleted their data is frozen (D-19, D-20). */
    static boolean frozen(RecordRow record, Map<Long, ShareRow> shares, Map<Long, Member> members) {
        return members.get(record.payerId()).status() != MemberStatus.ACTIVE
                || record.payeeId() != null && members.get(record.payeeId()).status() != MemberStatus.ACTIVE
                || shares.values().stream().anyMatch(s -> s.amount().signum() > 0
                        && members.get(s.memberId()).status() != MemberStatus.ACTIVE);
    }

    // --- A restore's target (HIST-4 part b, D-1317, D-1350) ---

    /**
     * What a restore of a record to its target would hit: the violations, the shares the target's own split method
     * and basis give with today's members, and the paying side.
     *
     * @param shares null when a violation stopped the split
     * @param ownLater whether the restorer's own paying side, on an account of hers in another currency than the
     *        target's whose amount the restore moves, goes to her "Payments without a specified account" (D-1499 = B,
     *        D-1512): the snapshot holds no amount of her account, so the side is the record's, in its currency
     */
    record Checked(List<Violation> violations, List<Share> shares, Side side, boolean ownLater) {
    }

    /**
     * The rules of a change, run on a restore's target as an edit of the record made now would run them (D-1317), with
     * no permission check (D-1308 replaces them): the category, the payer or a settlement's two sides, the amount, the
     * member's own side on an account of theirs, and the shares from the target's split method and basis for today's
     * members (D-1350): equal among the target's share members, the target's basis points, the target's member, the
     * target's amounts. A member with a share in the target who is no longer ACTIVE is a violation of their own, never
     * left out silently.
     *
     * @param target the target's family fields, with the live row's author and paying side
     * @param targetShares the target's shares, by member
     * @param live the record as it is now (deleted or not)
     * @param liveShares its shares now: as for an edit, its guests (members from before their join date who are in it
     *        now) are the live record's
     * @param category the target's category after the plan; null if there is none
     * @param me the restoring member
     * @param ownAccountId the account the restorer's own paying side is on now; null for "Specify later" or none
     * @param ownAccountDefault that account's default currency
     * @param later whether the record's payment goes to "paid later" (D-1312, D-1358)
     */
    static Checked restoreCheck(RecordRow target, Map<Long, ShareRow> targetShares, RecordRow live,
            Map<Long, ShareRow> liveShares, Map<Long, Member> members, Category category, long me,
            Long ownAccountId, String ownAccountDefault, boolean later) {
        List<Violation> violations = new ArrayList<>();
        String type = target.type();
        LocalDate date = target.date();
        String currency = target.currency();
        int scale = ShareSplit.minorUnit(currency);
        Set<Long> guests = guests(live, liveShares, members);
        boolean amountChanged = target.amount().compareTo(live.amount()) != 0 || !currency.equals(live.currency());
        boolean ownSide;
        if (type.equals(SETTLEMENT)) {
            checkAmount(target.amount(), currency, scale, violations);
            Member payer = active(members, target.payerId(), PAYER, violations);
            Member payee = active(members, target.payeeId(), FamilyRecordService.PAYEE, violations);
            for (Member side : java.util.Arrays.asList(payer, payee)) {
                if (side != null && !sharesOn(side, date, guests)) {
                    violations.add(joinedAfter(side, date, SETTLEMENT));
                }
            }
            ownSide = target.authorId() == me && (target.payerId() == me || Objects.equals(target.payeeId(), me));
        } else {
            categoryViolations(category, target.categoryId(), type, violations);
            Member payer = members.get(target.payerId());
            if (payer == null || payer.status() != MemberStatus.ACTIVE) {
                violations.add(new Violation(PAYER, target.payerId(),
                        "Member %d is not an active member of the family budget".formatted(target.payerId())));
            } else if (payer.hasAccount() && !sharesOn(payer, date, guests)) {
                violations.add(joinedAfter(payer, date, type));
            }
            checkAmount(target.amount(), currency, scale, violations);
            ownSide = target.payerId() == me;
        }
        Side side = Side.of(target.amount(), currency);
        boolean ownLater = false;
        // The same paying member and the same sides as now: whoever's the paying side is, it stays where it is.
        boolean sameSides = target.type().equals(live.type()) && target.payerId() == live.payerId()
                && Objects.equals(target.payeeId(), live.payeeId());
        if (violations.isEmpty() && ownSide && !later && ownAccountId != null) {
            // His own side stays on the account it is on (FamilyPostingService.Unchanged): it follows the record's
            // amount there, as a change of the amount would (keptSide).
            if (amountChanged) {
                // D-1512: with no amount of her account to name, a side in another currency than the target's (the
                // only refusal side() can give here) goes to her "paid later" in the record's currency instead.
                List<Violation> own = new ArrayList<>();
                Side kept = side(new FamilyPostingService.OwnAccount(ownAccountId, null), ownAccountDefault,
                        target.amount(), currency, null, null, live, ownAccountId, true, me, own, type,
                        way(type, !type.equals(SETTLEMENT) || target.payerId() == me));
                ownLater = !own.isEmpty();
                side = ownLater ? Side.of(target.amount(), currency) : kept;
            } else {
                side = sideOf(live);
            }
        } else if (!later && !amountChanged && sameSides && !ownSide) {
            // Another member's paying side, which the record's amount doesn't move: as it is, in its own currency
            // (D-87), as an edit of the category, split or comment keeps it (changedSide). A move of it is
            // FAMILY_SIDE_PLACED when it is on their own account; on "paid later" or with no entry it is the record's.
            side = sideOf(live);
        }
        if (type.equals(SETTLEMENT) || !amountValid(violations)) {
            return new Checked(violations, type.equals(SETTLEMENT) ? List.of() : null, side, ownLater);
        }
        // Today's members: a share member who left is named, not dropped; one of 0 who left takes no part.
        Map<Long, ShareRow> basis = new LinkedHashMap<>();
        int before = violations.size();
        for (ShareRow share : targetShares.values()) {
            Member member = members.get(share.memberId());
            boolean takesPart = share.amount().signum() != 0
                    || share.basisPoints() != null && share.basisPoints() > 0;
            if (member == null || member.status() != MemberStatus.ACTIVE) {
                if (takesPart) {
                    violations.add(FamilyLedgerService.notActive(share.memberId()));
                }
            } else {
                if (takesPart && !sharesOn(member, date, guests)) {
                    // Equal shares would leave them out silently (resplit): a share before their join date is named.
                    violations.add(joinedAfter(member, date, type));
                }
                basis.put(share.memberId(), share);
            }
        }
        if (violations.size() > before || basis.isEmpty()) {
            if (basis.isEmpty() && violations.size() == before) {
                violations.add(new Violation(NO_MEMBERS, null, "no active member shares %s of %s"
                        .formatted(article(type), date)));
            }
            return new Checked(violations, null, side, ownLater);
        }
        List<Share> shares = resplit(target, basis, target.amount(), false, scale, date, target.payerId(), members,
                guests, violations);
        return new Checked(violations, violations.size() > before ? null : shares, side, ownLater);
    }
}
