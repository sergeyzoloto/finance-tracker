package com.example.financetracker.ledger.history;

/**
 * The text of a notification, built when it is read (D-1087, D-1107): from its kind, its author's name now and its
 * count of changes only. Pure Java, no SQL.
 */
public final class NotificationText {

    private NotificationText() {
    }

    /**
     * @param author the author's name now, null for a notification without an author
     * @param count how many changes a FAMILY_CHANGES notification covers; ignored for the other kinds
     */
    public static String of(String kind, String author, Integer count) {
        return of(kind, author, count, null);
    }

    /**
     * As {@link #of(String, String, Integer)}; {@code snapshot} is the name of the family snapshot a FAMILY_RESTORED
     * notification's restore brought back (HIST-5 part c), null for a book restore's and for every other kind.
     */
    public static String of(String kind, String author, Integer count, String snapshot) {
        return of(kind, author, count, snapshot, null);
    }

    /**
     * As {@link #of(String, String, Integer, String)}; {@code paidLater} is how many of the recipient's own payments a
     * restore (a family snapshot's, a book's or a version's) put on his "Payments without a specified account" (D-1496,
     * D-1500): above 0, the text asks him to place them. Ignored for every other kind.
     */
    public static String of(String kind, String author, Integer count, String snapshot, Integer paidLater) {
        String who = author == null ? "Someone" : author;
        if ("FAMILY_RESTORED".equals(kind) && snapshot != null) {
            int n = count == null ? 0 : count;
            String text = "%s restored the family budget's snapshot '%s': %d %s changed".formatted(who, snapshot, n,
                    n == 1 ? "record" : "records");
            String later = paidLaterText(paidLater);
            return later == null ? text : text + ". " + later;
        }
        String text = text(kind, who, count);
        String later = "FAMILY_RESTORED".equals(kind) ? paidLaterText(paidLater) : null;
        return later == null ? text : text + ". " + later;
    }

    /**
     * The request to place the member's own payments a restore moved to "paid later" (D-1496), for
     * his notification and his pending summary; null for none.
     */
    public static String paidLaterText(Integer paidLater) {
        if (paidLater == null || paidLater <= 0) {
            return null;
        }
        return "%d of your payments moved to 'Payments without a specified account': place %s after you accept"
                .formatted(paidLater, paidLater == 1 ? "it" : "them");
    }

    private static String text(String kind, String who, Integer count) {
        return switch (kind) {
            case "FAMILY_CHANGES" -> count == null || count <= 1 ? who + " made a change in the family budget"
                    : who + " made " + count + " changes in the family budget";
            case "FAMILY_IMPORTED" -> who + " imported records into the family budget";
            case "MEMBER_JOINED" -> who + " joined the family budget";
            case "MEMBER_LEFT" -> who + " left the family budget";
            case "SEAT_CLAIMED" -> who + " took their place in the family budget";
            case "FAMILY_RESTORED" -> who + " restored their records in the family budget";
            case "FAMILY_SNAPSHOT_CREATED" -> who + " took a snapshot of the family budget";
            default -> throw new IllegalArgumentException("Unknown notification kind " + kind);
        };
    }
}
