package com.example.financetracker.ledger.history;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * HIST-5 part c, D-1489: the name of a snapshot taken for the user (BEFORE_IMPORT, a family BEFORE_RESTORE) holds no
 * control character, NUL included, and is cut to 80 characters without splitting a surrogate pair.
 */
class SnapshotAutomaticNameTests {

    @Test
    void controlCharactersAndNulsAreTakenOut() {
        assertThat(SnapshotService.automaticName("Before importing '", "tr\u0000ans\nac\ttions\u007f.csv", "'"))
                .isEqualTo("Before importing 'transactions.csv'");
        assertThat(SnapshotService.automaticName("Before restoring '", null, "'")).isEqualTo("Before restoring ''");
        // Format characters (a right-to-left override, a zero-width space) and line or paragraph separators too.
        assertThat(SnapshotService.automaticName("Before importing '", "evil\u202Efdp.\u200Bcsv\u2028x\u2029y", "'"))
                .isEqualTo("Before importing 'evilfdp.csvxy'");
    }

    @Test
    void theCutIsAt80Characters() {
        String name = SnapshotService.automaticName("Before importing '", "x".repeat(100), "'");
        assertThat(name).hasSize(SnapshotService.NAME_MAX).startsWith("Before importing 'xxx").endsWith("x");
    }

    @Test
    void theCutNeverSplitsASurrogatePair() {
        String prefix = "Before importing '";
        // The emoji (two chars) starts at index 79: the cut would keep only its high surrogate, so it goes whole.
        String text = "x".repeat(SnapshotService.NAME_MAX - 1 - prefix.length()) + "😀" + "tail";
        String name = SnapshotService.automaticName(prefix, text, "'");
        assertThat(name).hasSize(SnapshotService.NAME_MAX - 1);
        assertThat(Character.isHighSurrogate(name.charAt(name.length() - 1))).isFalse();
        // One char earlier it fits whole.
        String fits = SnapshotService.automaticName(prefix, text.substring(1), "'");
        assertThat(fits).hasSize(SnapshotService.NAME_MAX).endsWith("😀");
    }
}
