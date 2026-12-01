package com.example.financetracker.ledger.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import com.example.financetracker.ledger.family.FamilyAcceptanceSwitch;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;

/**
 * {@link FamilyVersionRestoreApiTests} with acceptance on (D-1321, D-1359, D-1360): the restore posts only the restorer;
 * the other members' Accept posts the record (a gone payment to their "paid later") and reads the notification; his own
 * pending changes block a restore that writes to the budget. After each test everybody accepts.
 */
@TestPropertySource(properties = FamilyAcceptanceSwitch.PROPERTY + "=true")
class FamilyVersionRestoreAcceptingApiTests extends FamilyVersionRestoreApiTests {

    @Override
    void catchUp(String user) throws IOException {
        ok(post(user, uri + "/accept", "{}"));
    }

    @Override
    boolean accepting() {
        return true;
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

    /** The restorer is caught up at once; Dad's books wait for his Accept, which reads the notification. */
    @Test
    void theOtherMemberAcceptsTheRestore() throws IOException {
        long id = record(alice, "2026-09-10", groceries, "30", kid, "").get("id").asLong();
        edit(alice, id, """
                {"amount": "40"}""");
        catchUp(bob);
        List<String> dadsBefore = books(bob);

        restore(alice, id, 1);

        assertThat(ok(get(alice, uri + "/pending")).get("count").asInt()).isZero();
        assertThat(ok(get(bob, uri + "/pending")).get("count").asInt()).isEqualTo(1);
        assertThat(books(bob)).isEqualTo(dadsBefore);
        assertThat(ok(get(bob, "/api/notifications")).get("content").get(0).get("read").asBoolean()).isFalse();

        assertThat(ok(post(bob, uri + "/accept", "{}")).get("accepted").asInt()).isEqualTo(1);

        assertThat(ok(get(bob, "/api/notifications")).get("content").get(0).get("read").asBoolean()).isTrue();
        assertThat(books(bob)).isNotEqualTo(dadsBefore);
        everyLedgerIsWhole(alice, bob);
    }

    /** D-1359: his pending changes block a restore that writes to the budget; nothing is written. */
    @Test
    void hisPendingChangesBlock() throws IOException {
        long id = record(alice, "2026-09-10", groceries, "30", kid, "").get("id").asLong();
        edit(alice, id, """
                {"comment": "changed"}""");
        catchUp(bob);
        record(bob, "2026-09-12", groceries, "8", kid, "");
        JsonNode preview = preview(alice, id, 1);
        assertThat(blockers(preview)).containsExactly("FAMILY_PENDING_CHANGES: Accept the 1 pending change in 'Home' "
                + "first");
        Map<String, Long> before = state();

        assertThat(restoreWith(alice, id, 1, FamilyRestoreApplyApiTests.at(preview)))
                .hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);

        assertThat(state()).isEqualTo(before);
    }
}
