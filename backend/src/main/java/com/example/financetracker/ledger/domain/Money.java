package com.example.financetracker.ledger.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;

public final class Money {

    private Money() {
    }

    /**
     * The amount without trailing zeros beyond the cents: 190.0000 as stored becomes 190.00, and 0.0050 becomes 0.005.
     * Only the scale changes, never the value.
     */
    public static BigDecimal normalize(BigDecimal amount) {
        BigDecimal stripped = amount.stripTrailingZeros();
        return stripped.scale() < 2 ? stripped.setScale(2) : stripped;
    }

    /**
     * Whether an amount is nothing in its currency (D-366): it rounds HALF_UP to 0 at the currency's minor unit, so that
     * RUB 0.004 left by the import's four decimals counts as nothing. Shared by an account's archive and a restore's
     * check (D-1384).
     */
    public static boolean roundsToZero(BigDecimal amount, String currency) {
        int digits = Math.max(Currency.getInstance(currency).getDefaultFractionDigits(), 0);
        return amount.setScale(digits, RoundingMode.HALF_UP).signum() == 0;
    }

    static String format(BigDecimal amount) {
        return normalize(amount).toPlainString();
    }
}
