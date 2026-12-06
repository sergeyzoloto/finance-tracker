package com.example.financetracker.ledger.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;

import com.example.financetracker.ledger.family.FamilyAcceptanceSwitch;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;

/**
 * HIST-5 part a with acceptance on (D-1461, D-1464): taking a family budget's snapshot works as with it off, and its
 * notification is no pending change; the preview has no acceptance blocker; the restore runs.
 */
@TestPropertySource(properties = FamilyAcceptanceSwitch.PROPERTY + "=true")
class FamilySnapshotAcceptingApiTests extends FamilyApiTest {

    /** Everybody accepts first, as the other accepting classes do; then the invariants hold. */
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
    void aMemberTakesASnapshotWithAcceptanceOn() throws IOException {
        created(post(alice, uri + "/records", expense("2026-09-10", groceries, "30", kid, "")));
        JsonNode snapshot = body(post(bob, uri + "/snapshots", "{\"name\": \"Accepting\"}"), HttpStatus.CREATED);
        assertThat(snapshot.get("counts").get("FAMILY_RECORD").asLong()).isEqualTo(1);
        assertThat(snapshot.get("createdBy").get("memberId").asLong()).isEqualTo(dad);
        assertThat(ok(get(alice, uri + "/snapshots")).get("total").asLong()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT count(*) FROM notification WHERE ledger_id = ? AND recipient_member_id = ? "
                + "AND kind = 'FAMILY_SNAPSHOT_CREATED'").param(family).param(mum).query(Long.class).single())
                .isEqualTo(1);
        // The preview: nothing changed since, nothing blocks (no FAMILY_ACCEPTANCE_OFF with acceptance on).
        JsonNode preview = ok(post(alice, uri + "/snapshots/" + snapshot.get("id").asLong() + "/restore-preview",
                "{}"));
        assertThat(preview.get("blockers")).isEmpty();
        assertThat(preview.get("restorable").asBoolean()).isTrue();
        // The restore (HIST-5 part c) runs: nothing to change, one run on the budget.
        ok(post(alice, uri + "/accept", "{}"));
        JsonNode restored = ok(post(alice, uri + "/snapshots/" + snapshot.get("id").asLong() + "/restore",
                "{\"atRevision\": " + preview.get("revision").asLong() + "}"));
        assertThat(restored.get("beforeSnapshotId").asLong()).isPositive();
    }
}
