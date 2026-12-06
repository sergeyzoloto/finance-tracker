package com.example.financetracker.ledger.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** D-1107: a notification's text, from its kind, its author's name and its count only; no decision number. */
class NotificationTextTests {

    @Test
    void eachKindReadsShortWithTheAuthorsName() {
        assertThat(NotificationText.of("FAMILY_CHANGES", "Mum", 1)).isEqualTo("Mum made a change in the family budget");
        assertThat(NotificationText.of("FAMILY_CHANGES", "Mum", 4)).isEqualTo("Mum made 4 changes in the family budget");
        assertThat(NotificationText.of("FAMILY_IMPORTED", "Dad", null))
                .isEqualTo("Dad imported records into the family budget");
        assertThat(NotificationText.of("MEMBER_JOINED", "Gran", null)).isEqualTo("Gran joined the family budget");
        assertThat(NotificationText.of("MEMBER_LEFT", "Former member", null))
                .isEqualTo("Former member left the family budget");
        assertThat(NotificationText.of("SEAT_CLAIMED", "Sam", null))
                .isEqualTo("Sam took their place in the family budget");
        assertThat(NotificationText.of("FAMILY_RESTORED", "Mum", 3))
                .isEqualTo("Mum restored their records in the family budget");
        // A family snapshot's restore (HIST-5 part c): the snapshot's name and the number of records it changed.
        assertThat(NotificationText.of("FAMILY_RESTORED", "Mum", 3, "Before the trip"))
                .isEqualTo("Mum restored the family budget's snapshot 'Before the trip': 3 records changed");
        assertThat(NotificationText.of("FAMILY_RESTORED", "Mum", 1, "One"))
                .isEqualTo("Mum restored the family budget's snapshot 'One': 1 record changed");
        assertThat(NotificationText.of("FAMILY_RESTORED", "Mum", 3, null))
                .isEqualTo("Mum restored their records in the family budget");
        assertThat(NotificationText.of("FAMILY_SNAPSHOT_CREATED", "Dad", null))
                .isEqualTo("Dad took a snapshot of the family budget");
        assertThat(NotificationText.of("MEMBER_JOINED", null, null)).isEqualTo("Someone joined the family budget");
        for (Notifications.Kind kind : Notifications.Kind.values()) {
            assertThat(NotificationText.of(kind.name(), "A", 2)).doesNotContainPattern("D-\\d");
        }
        assertThatThrownBy(() -> NotificationText.of("OTHER", "A", 1)).isInstanceOf(IllegalArgumentException.class);
    }
}
