package com.example.financetracker.ledger.api;

import static com.example.financetracker.ledger.api.FamilyRestorePreviewApiTests.blockers;
import static com.example.financetracker.ledger.api.FamilyRestorePreviewApiTests.counts;
import static com.example.financetracker.ledger.api.FamilyRestorePreviewApiTests.expected;
import static com.example.financetracker.ledger.api.FamilyRestorePreviewApiTests.items;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.example.financetracker.ledger.history.Canonical;
import com.example.financetracker.ledger.history.RecordType;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/**
 * HIST-5 part b (ADR 0006 section 16): the preview of restoring a family budget's own snapshot. Every record is
 * compared with its state at the snapshot, whoever changed it (D-1458): both members' edits are RESTORED, a deleted
 * record RETURNED, one added since ARCHIVED; shares recalculated under today's members (D-1292); an imported row is
 * planned like any other (D-1459); a member who left and whom a restored record names blocks it with his name and the
 * number of records (D-1475); with acceptance off the preview answers 200 with FAMILY_ACCEPTANCE_OFF (D-1461); nothing
 * is written. {@link FamilySnapshotAcceptingApiTests} previews with acceptance on.
 */
class FamilySnapshotPreviewApiTests extends FamilyApiTest {

    private static final String ACCEPTANCE_OFF = "FAMILY_ACCEPTANCE_OFF - -: A family budget's snapshot can be "
            + "restored only while changes are accepted by every member";

    private long takeSnapshot(String user) throws IOException {
        return body(post(user, uri + "/snapshots", "{}"), HttpStatus.CREATED).get("id").asLong();
    }

    private JsonNode preview(String user, long snapshot) throws IOException {
        return ok(post(user, uri + "/snapshots/" + snapshot + "/restore-preview", "{}"));
    }

    private JsonNode record(String user, String date, String amount, long payer) throws IOException {
        return created(post(user, uri + "/records", expense(date, groceries, amount, payer, "")));
    }

    private JsonNode edit(String user, JsonNode record, String change) throws IOException {
        long id = record.get("id").asLong();
        long version = ok(get(user, uri + "/records/" + id)).get("version").asLong();
        return ok(patch(user, uri + "/records/" + id + "?version=" + version, change));
    }

    private long revision() {
        return jdbc.sql("SELECT revision FROM ledger WHERE id = ?").param(family).query(Long.class).single();
    }

    /** What a preview must not move: the budget's revision and its history, snapshot and event rows. */
    private List<Long> footprint() {
        List<Long> rows = new ArrayList<>();
        rows.add(revision());
        for (String table : List.of("record_version", "snapshot", "activity_event", "notification", "restore_run")) {
            rows.add(jdbc.sql("SELECT count(*) FROM " + table + " WHERE ledger_id = ?").param(family)
                    .query(Long.class).single());
        }
        return rows;
    }

    @Test
    void withNoChangeEverythingStaysAndOnlyTheAcceptanceSwitchBlocks() throws IOException {
        JsonNode record = record(alice, "2026-09-10", "30", kid);
        long snapshot = takeSnapshot(bob);

        JsonNode preview = preview(alice, snapshot);

        assertThat(preview.get("kind").asText()).isEqualTo("SNAPSHOT");
        assertThat(preview.get("ledgerId").asLong()).isEqualTo(family);
        assertThat(preview.get("name").asText()).isEqualTo("Home");
        assertThat(preview.get("revision").asLong()).isEqualTo(revision());
        assertThat(counts(preview)).isEqualTo(expected());
        assertThat(blockers(preview)).containsExactly(ACCEPTANCE_OFF);
        assertThat(preview.get("restorable").asBoolean()).isFalse();

        // Changed and changed back: compared with the snapshot, UNCHANGED.
        edit(alice, record, "{\"amount\": \"40\"}");
        edit(alice, record, "{\"amount\": \"30\"}");
        assertThat(counts(preview(bob, snapshot))).isEqualTo(expected("UNCHANGED", 1));
    }

    @Test
    void everyMembersChangesAreRestoredAndAddedOrDeletedRecordsGoBack() throws IOException {
        JsonNode alices = record(alice, "2026-09-10", "30", kid);
        JsonNode bobs = record(bob, "2026-09-11", "20", kid);
        JsonNode deleted = record(bob, "2026-09-12", "15", kid);
        long snapshot = takeSnapshot(alice);
        edit(alice, alices, "{\"comment\": \"Mum's\"}");
        edit(bob, bobs, "{\"comment\": \"Dad's\"}");
        long id = deleted.get("id").asLong();
        long version = ok(get(bob, uri + "/records/" + id)).get("version").asLong();
        assertThat(delete(bob, uri + "/records/" + id + "?version=" + version)).hasStatus(HttpStatus.NO_CONTENT);
        JsonNode added = record(bob, "2026-09-13", "5", kid);
        List<Long> before = footprint();

        JsonNode preview = preview(alice, snapshot);

        assertThat(counts(preview)).isEqualTo(expected("RESTORED", 2, "RETURNED", 1, "ARCHIVED", 1));
        assertThat(items(preview, "RESTORED")).containsExactly("FAMILY_RECORD " + alices.get("id").asLong(),
                "FAMILY_RECORD " + bobs.get("id").asLong());
        assertThat(items(preview, "RETURNED")).containsExactly("FAMILY_RECORD " + id);
        assertThat(items(preview, "ARCHIVED")).containsExactly("FAMILY_RECORD " + added.get("id").asLong());
        assertThat(preview.get("targetRevision").asLong()).isEqualTo(jdbc.sql(
                "SELECT revision FROM snapshot WHERE id = ?").param(snapshot).query(Long.class).single());
        assertThat(blockers(preview)).containsExactly(ACCEPTANCE_OFF);
        // The same plan for Dad, and nothing written by either.
        assertThat(counts(preview(bob, snapshot))).isEqualTo(counts(preview));
        assertThat(footprint()).isEqualTo(before);
    }

    @Test
    void sharesAreRecalculatedUnderTodaysMembers() throws IOException {
        // 10.01 at 50/50 between Mum and Dad: the odd cent goes to the first of them in join order.
        JsonNode halves = created(post(bob, uri + "/records", expense("2026-09-11", groceries, "10.01", kid, "",
                "{\"method\": \"PERCENT\", \"shares\": [{\"memberId\": %d, \"basisPoints\": 5000}, {\"memberId\": %d, \"basisPoints\": 5000}]}"
                        .formatted(mum, dad))));
        long snapshot = takeSnapshot(alice);
        edit(bob, halves, "{\"comment\": \"Dad's\"}");
        assertThat(preview(alice, snapshot).get("recalculated").asInt()).isZero();

        // Mum's join date moves after Dad's (she left and came back): the cent moves to Dad.
        returnsOn(mum, "2026-09-05");
        try {
            JsonNode preview = preview(alice, snapshot);
            assertThat(preview.get("recalculated").asInt()).isEqualTo(1);
            assertThat(preview.get("items").get("RESTORED").get(0).get("recalculated").asBoolean()).isTrue();
            assertThat(blockers(preview)).containsExactly(ACCEPTANCE_OFF);
        } finally {
            returnsOn(mum, "2026-09-01");
        }
    }

    /** The member leaves and comes back on the date, with his role and share as they were (V5, V6). */
    private void returnsOn(long member, String joinDate) {
        String role = jdbc.sql("SELECT role FROM ledger_member WHERE id = ?").param(member).query(String.class)
                .single();
        Integer share = jdbc.sql("SELECT share_bp FROM ledger_member WHERE id = ?").param(member)
                .query(Integer.class).optional().orElse(null);
        rawSql("UPDATE ledger_member SET status = 'LEFT', role = 'MEMBER', share_bp = NULL, "
                + "left_date = DATE '2026-09-30' WHERE id = ?", member);
        rawSql("UPDATE ledger_member SET status = 'ACTIVE', role = ?, share_bp = ?, left_date = NULL, "
                + "join_date = CAST(? AS date) WHERE id = ?", role, share, joinDate, member);
    }

    @Test
    void anImportedRowIsPlannedLikeAnyOther() throws IOException {
        JsonNode imported = record(bob, "2026-09-10", "30", kid);
        long id = imported.get("id").asLong();
        // The import columns as an import leaves them, and its version (D-1459: the import key goes back with it).
        rawSql("""
                UPDATE family_record SET external_ref = 'xls:test:9', content_hash = repeat('b', 64),
                       imported_version = version, imported_by_member_id = ?, imported_at = now()
                WHERE id = ?""", mum, id);
        Map<String, Object> content = new LinkedHashMap<>(recordContents.load(RecordType.FAMILY_RECORD, family, id)
                .orElseThrow());
        String text = Canonical.text(content);
        jdbc.sql("""
                INSERT INTO record_version (ledger_id, record_type, record_id, seq, revision, op, content, content_hash,
                                            content_ver, actor_kind, actor_member, cause)
                VALUES (?, 'FAMILY_RECORD', ?, (SELECT max(seq) + 1 FROM record_version
                                                WHERE ledger_id = ? AND record_type = 'FAMILY_RECORD' AND record_id = ?),
                        (SELECT revision FROM ledger WHERE id = ?), 'UPDATE', CAST(? AS jsonb),
                        sha256(convert_to(?, 'UTF8')), 1, 'IMPORT', ?, 'IMPORT')""")
                .param(family).param(id).param(family).param(id).param(family).param(text).param(text).param(mum)
                .update();
        stampCounters(family, id);
        long snapshot = takeSnapshot(alice);
        edit(bob, imported, "{\"comment\": \"Dad's\"}");

        JsonNode preview = preview(alice, snapshot);

        assertThat(counts(preview)).isEqualTo(expected("RESTORED", 1));
        assertThat(items(preview, "RESTORED")).containsExactly("FAMILY_RECORD " + id);
        assertThat(blockers(preview)).containsExactly(ACCEPTANCE_OFF);
    }

    @Test
    void aMemberWhoLeftBlocksTheRecordsThatNameHimWithHisNameAndTheirNumber() throws IOException {
        String halves = "{\"method\": \"PERCENT\", \"shares\": [{\"memberId\": %d, \"basisPoints\": 5000}, "
                + "{\"memberId\": %d, \"basisPoints\": 5000}]}";
        JsonNode one = created(post(alice, uri + "/records", expense("2026-09-10", groceries, "30", kid, "",
                halves.formatted(mum, dad))));
        JsonNode two = created(post(alice, uri + "/records", expense("2026-09-11", groceries, "20", kid, "",
                halves.formatted(mum, dad))));
        long snapshot = takeSnapshot(alice);
        // Now on Kid alone: Dad's shares go, so the records aren't frozen once he leaves.
        for (JsonNode record : List.of(one, two)) {
            edit(alice, record, """
                    {"split": {"method": "ONE_MEMBER", "memberId": %d}}""".formatted(kid));
        }
        rawSql("UPDATE ledger_member SET status = 'LEFT', left_date = DATE '2026-09-20' WHERE id = ?", dad);
        try {
            JsonNode preview = ok(post(alice, uri + "/snapshots/" + snapshot + "/restore-preview", "{}"));
            assertThat(counts(preview)).isEqualTo(expected("RESTORED", 2));
            // Once per member (D-1488): no per-record blocker of his besides the budget-wide one.
            assertThat(blockers(preview)).containsExactly("FAMILY_MEMBER_NOT_ACTIVE - -: 2 records of the snapshot "
                    + "name Dad, who is no longer in the family budget; restore can't move them to the others",
                    ACCEPTANCE_OFF);
            assertThat(preview.get("restorable").asBoolean()).isFalse();
        } finally {
            rawSql("UPDATE ledger_member SET status = 'ACTIVE', left_date = NULL WHERE id = ?", dad);
        }
    }

    @Test
    void anUnknownSnapshotOrAnotherLedgersIsUnknownOnBothRoutes() throws IOException {
        long own = takeSnapshot(alice);
        long personal = body(post(alice, "/api/snapshots", "{}"), HttpStatus.CREATED).get("id").asLong();
        JsonNode other = newFamily(bob, """
                {"name": "Flat", "baseCurrency": "EUR", "displayName": "Bob", "startDate": "2026-09-01",
                 "categoryIds": [%d]}""".formatted(categoryId(bob, "GROCERIES")));
        long flat = body(post(bob, "/api/family-ledgers/" + other.get("id").asLong() + "/snapshots", "{}"),
                HttpStatus.CREATED).get("id").asLong();

        for (long id : List.of(own + 1_000_000, personal, flat)) {
            assertThat(post(bob, uri + "/snapshots/" + id + "/restore-preview", "{}")).as("preview of %d", id)
                    .hasStatus(HttpStatus.NOT_FOUND);
            assertThat(post(bob, uri + "/snapshots/" + id + "/restore", "{\"atRevision\": 1}")).as("restore of %d", id)
                    .hasStatus(HttpStatus.NOT_FOUND);
        }
        // This budget's own: the preview answers, the restore is refused while acceptance is off (D-1461).
        ok(post(bob, uri + "/snapshots/" + own + "/restore-preview", "{}"));
        assertThat(body(post(bob, uri + "/snapshots/" + own + "/restore", "{\"atRevision\": 1}"), HttpStatus.CONFLICT)
                .get("code").asText()).isEqualTo("FAMILY_ACCEPTANCE_OFF");
    }

    /** D-1479: a member who is FORMER (his data deleted) is named "a former member" in the blocker. */
    @Test
    void aFormerMemberIsNamedAsSuch() throws IOException {
        String halves = "{\"method\": \"PERCENT\", \"shares\": [{\"memberId\": %d, \"basisPoints\": 5000}, "
                + "{\"memberId\": %d, \"basisPoints\": 5000}]}";
        JsonNode one = created(post(alice, uri + "/records", expense("2026-09-10", groceries, "30", mum,
                "\"paymentAccountId\": " + accountId(alice, "CASH") + ",", halves.formatted(mum, kid))));
        long snapshot = takeSnapshot(alice);
        edit(alice, one, """
                {"split": {"method": "ONE_MEMBER", "memberId": %d}}""".formatted(mum));
        rawSql("UPDATE ledger_member SET status = 'FORMER', role = 'MEMBER', display_name = 'Former member', "
                + "share_bp = NULL, left_date = DATE '2026-09-20' WHERE id = ?", kid);

        JsonNode preview = preview(alice, snapshot);

        assertThat(counts(preview)).isEqualTo(expected("RESTORED", 1));
        assertThat(blockers(preview)).containsExactly("FAMILY_MEMBER_NOT_ACTIVE - -: 1 record of the snapshot names "
                + "a former member, who is no longer in the family budget; restore can't move them to the others",
                ACCEPTANCE_OFF);
    }
}
