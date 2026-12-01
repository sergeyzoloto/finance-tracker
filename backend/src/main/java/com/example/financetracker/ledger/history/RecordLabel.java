package com.example.financetracker.ledger.history;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * A short label of a personal or family record from its content, for the list of archived records and a version restore's
 * activity event (HIST-4 part d-1, D-1374): never a memo or a comment. An entry is "entry of 2026-09-10, 30.00 EUR" (the
 * sum of its positive posting amounts per currency, currencies in code order joined with " + ", at least two decimals,
 * no stored digit rounded away); an account, category or counterparty is its type and its name.
 */
public final class RecordLabel {

    private RecordLabel() {
    }

    /** The label, or null when there is no content to make one from. */
    public static String of(RecordType type, Map<String, Object> content) {
        if (content == null) {
            return null;
        }
        return switch (type) {
            case ENTRY -> entry(content);
            case ACCOUNT -> "account " + content.get("name");
            case CATEGORY -> "category " + content.get("name");
            case COUNTERPARTY -> "counterparty " + content.get("name");
            case FAMILY_RECORD -> familyRecord(content);
            default -> null;
        };
    }

    /** D-1354's form, "expense of 2026-09-10, 30.00 EUR": the stored amount at the currency's minor unit, no comment. */
    private static String familyRecord(Map<String, Object> content) {
        String noun = switch (String.valueOf(content.get("type"))) {
            case "INCOME" -> "income";
            case "SETTLEMENT" -> "settlement";
            default -> "expense";
        };
        String label = noun + " of " + content.get("date");
        Object amount = content.get("amount");
        Object currency = content.get("currency");
        if (amount == null || currency == null) {
            return label;
        }
        int digits = Math.max(java.util.Currency.getInstance(currency.toString()).getDefaultFractionDigits(), 0);
        return label + ", " + new BigDecimal(amount.toString()).setScale(digits, java.math.RoundingMode.HALF_UP)
                .toPlainString() + " " + currency;
    }

    private static String entry(Map<String, Object> content) {
        Map<String, BigDecimal> sums = new TreeMap<>();
        if (content.get("postings") instanceof List<?> postings) {
            for (Object posting : postings) {
                Map<?, ?> p = (Map<?, ?>) posting;
                Object amount = p.get("amount");
                if (amount == null || p.get("currency") == null) {
                    continue;
                }
                BigDecimal value = new BigDecimal(amount.toString());
                if (value.signum() > 0) {
                    sums.merge(p.get("currency").toString(), value, BigDecimal::add);
                }
            }
        }
        String label = "entry of " + content.get("date");
        if (sums.isEmpty()) {
            return label;
        }
        return label + ", " + sums.entrySet().stream().map(e -> plain(e.getValue()) + " " + e.getKey())
                .collect(Collectors.joining(" + "));
    }

    /** At least two decimals; more only where the stored amount has them (never rounding). */
    static String plain(BigDecimal amount) {
        BigDecimal stripped = amount.stripTrailingZeros();
        return amount.setScale(Math.max(2, Math.max(stripped.scale(), 0))).toPlainString();
    }
}
