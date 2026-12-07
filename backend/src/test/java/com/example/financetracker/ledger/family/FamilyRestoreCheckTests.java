package com.example.financetracker.ledger.family;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import com.example.financetracker.ledger.family.FamilyRecordRules.Category;
import com.example.financetracker.ledger.family.FamilyRecordRules.Checked;
import com.example.financetracker.ledger.family.FamilyRecordRules.Member;
import com.example.financetracker.ledger.family.FamilyRecordRules.RecordRow;
import com.example.financetracker.ledger.family.FamilyRecordRules.ShareRow;
import com.example.financetracker.ledger.history.RestorePlanner.Blocker;
import org.junit.jupiter.api.Test;

/**
 * {@link FamilyRecordRules#restoreCheck} on the restorer's own paying side (HIST-5e, D-1499 = B, D-1512): on an account
 * in another currency than the target's, an amount change sends it to "paid later" ({@code ownLater}) instead of a
 * refusal; on an account in the target's currency it follows the amount; and a target that breaks another rule is
 * still refused, as FAMILY_INVALID_TARGET.
 */
class FamilyRestoreCheckTests {

    private static final long MUM = 1;
    private static final long DAD = 2;
    private static final long CATEGORY_ID = 10;
    private static final long ACCOUNT = 100;
    private static final LocalDate DATE = LocalDate.of(2026, 9, 10);
    private static final Instant AT = Instant.parse("2026-09-10T10:00:00Z");
    private static final Map<Long, Member> MEMBERS = Map.of(
            MUM, new Member(MUM, "Mum", MemberStatus.ACTIVE, true, LocalDate.of(2026, 1, 1), 5000, false),
            DAD, new Member(DAD, "Dad", MemberStatus.ACTIVE, true, LocalDate.of(2026, 1, 1), 5000, false));
    private static final Category GROCERIES = new Category("GROCERIES", "EXPENSE", false);

    /** Mum's EUR expense, paid from her account, whose side is the given amount and currency. */
    private static RecordRow record(String amount, String sideAmount, String sideCurrency) {
        BigDecimal value = new BigDecimal(amount);
        BigDecimal side = new BigDecimal(sideAmount);
        boolean other = !sideCurrency.equals("EUR");
        return new RecordRow(1, "EXPENSE", DATE, CATEGORY_ID, value, "EUR", null, MUM, null, "EQUAL", MUM, AT, MUM, AT,
                1, side, sideCurrency, other ? side.divide(value, 8, java.math.RoundingMode.HALF_UP) : null,
                other ? "MANUAL" : null, other ? DATE : null, false, null, null);
    }

    private static Map<Long, ShareRow> shares() {
        return Map.of(MUM, new ShareRow(MUM, BigDecimal.ZERO, null, MUM, AT),
                DAD, new ShareRow(DAD, BigDecimal.ZERO, null, MUM, AT));
    }

    private static Checked check(RecordRow target, RecordRow live, String accountDefault) {
        return FamilyRecordRules.restoreCheck(target, shares(), live, shares(), MEMBERS, GROCERIES, MUM, ACCOUNT,
                accountDefault, false);
    }

    @Test
    void anAmountChangeOnAnAccountInAnotherCurrencyGoesToPaidLaterWithoutAViolation() {
        Checked checked = check(record("30", "33.00", "USD"), record("40", "44.00", "USD"), "USD");

        assertThat(checked.violations()).isEmpty();
        assertThat(checked.ownLater()).isTrue();
        assertThat(checked.side().currency()).isEqualTo("EUR");
        assertThat(checked.side().amount()).isEqualByComparingTo("30");
    }

    @Test
    void anAmountChangeOnAnAccountInTheTargetsCurrencyFollowsTheAmount() {
        Checked checked = check(record("30", "30", "EUR"), record("40", "40", "EUR"), "EUR");

        assertThat(checked.violations()).isEmpty();
        assertThat(checked.ownLater()).isFalse();
        assertThat(checked.side().currency()).isEqualTo("EUR");
        assertThat(checked.side().amount()).isEqualByComparingTo("30");
    }

    /** Another rule's refusal (an amount with more decimals than EUR has) still blocks, foreign account or not. */
    @Test
    void aTargetThatBreaksAnotherRuleIsStillRefusedAsInvalidTarget() {
        Checked checked = check(record("30.001", "33.00", "USD"), record("40", "44.00", "USD"), "USD");

        assertThat(checked.ownLater()).isFalse();
        assertThat(checked.violations()).extracting(v -> v.code()).containsExactly(FamilyRecordService.AMOUNT);
        List<Blocker> blockers = new ArrayList<>();
        FamilyRestorePlanner.blocker(blockers, new HashSet<>(), 1, checked.violations().get(0), MEMBERS, CATEGORY_ID,
                Map.of("archived", false));
        assertThat(blockers).extracting(Blocker::reason).containsExactly(FamilyRestorePlanner.INVALID_TARGET);
        assertThat(blockers.get(0).message()).startsWith("family record 1: the amount 30.001 has more decimals");
    }
}
