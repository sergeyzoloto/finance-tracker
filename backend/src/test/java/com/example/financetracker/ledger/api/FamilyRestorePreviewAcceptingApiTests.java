package com.example.financetracker.ledger.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;

import com.example.financetracker.ledger.family.FamilyAcceptanceSwitch;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * {@link FamilyRestorePreviewApiTests} with acceptance on (D-1314, D-1321): each member accepts what is pending for him
 * before he changes a record (the author rule), the plans are the same, and a member with pending changes in a budget
 * gets FAMILY_PENDING_CHANGES whether or not the plan writes there. After each test everybody accepts and the
 * invariants of acceptance hold.
 */
@TestPropertySource(properties = FamilyAcceptanceSwitch.PROPERTY + "=true")
class FamilyRestorePreviewAcceptingApiTests extends FamilyRestorePreviewApiTests {

    @Override
    void catchUp(String user) throws IOException {
        ok(post(user, uri + "/accept", "{}"));
    }

    @AfterEach
    @Override
    void theInvariantsHold() {
        try {
            AcceptingMode.everybodyAccepts(this, family);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void pendingChangesInABudgetBlockTheRestoreEvenWithNoWriteThere() throws IOException {
        long snapshot = snapshot(alice);
        record(bob, "2026-09-10", groceries, "30", kid, "");

        JsonNode preview = preview(alice, snapshot);
        JsonNode home = budget(preview, family);

        assertThat(counts(home)).isEqualTo(expected("KEPT_OTHER_MEMBER", 1));
        assertThat(blockers(home)).containsExactly("FAMILY_PENDING_CHANGES - -: Accept the 1 pending change in 'Home' "
                + "first");
        assertThat(preview.get("restorable").asBoolean()).isFalse();

        record(bob, "2026-09-11", groceries, "20", kid, "");
        assertThat(blockers(budget(preview(alice, snapshot), family))).containsExactly(
                "FAMILY_PENDING_CHANGES - -: Accept the 2 pending changes in 'Home' first");

        catchUp(alice);
        assertThat(blockers(budget(preview(alice, snapshot), family))).isEmpty();
    }
}
