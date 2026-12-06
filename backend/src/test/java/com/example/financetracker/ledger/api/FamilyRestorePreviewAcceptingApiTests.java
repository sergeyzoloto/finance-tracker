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
 * gets FAMILY_PENDING_CHANGES whether or not the plan writes there (D-1474, D-1477, superseding D-1359). After each test everybody accepts and the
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

    /** D-1474, D-1477: pending changes block a budget of the snapshot even where the plan writes nothing. */
    @Test
    void pendingChangesBlockABudgetEvenWhereThePlanWritesNothing() throws IOException {
        record(alice, "2026-09-09", groceries, "10", kid, "");
        long snapshot = snapshot(alice);
        catchUp(bob);
        record(bob, "2026-09-10", groceries, "30", kid, "");

        JsonNode preview = preview(alice, snapshot);
        JsonNode home = budget(preview, family);

        assertThat(counts(home)).isEqualTo(expected("KEPT_OTHER_MEMBER", 1));
        assertThat(blockers(home)).containsExactly(
                "FAMILY_PENDING_CHANGES - -: Accept the 1 pending change in 'Home' first");
        assertThat(preview.get("restorable").asBoolean()).isFalse();

        catchUp(alice);
        JsonNode accepted = preview(alice, snapshot);
        assertThat(blockers(budget(accepted, family))).isEmpty();
        assertThat(accepted.get("restorable").asBoolean()).isTrue();
    }
}
