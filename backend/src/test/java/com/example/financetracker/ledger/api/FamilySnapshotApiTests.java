package com.example.financetracker.ledger.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * HIST-5 part a (ADR 0006 section 16, D-1457, D-1462 to D-1468) through the API: any ACTIVE member takes a family
 * budget's snapshot (a snapshot row on the family ledger, made by his member row, no snapshot_ledger row); its name's
 * rules, its counts, the SNAPSHOT_CREATED event every member sees, the notification to the others; the paged list and
 * one snapshot; 404 for a non-member, a member who left and another ledger's snapshot; the restore's 409 until HIST-5c;
 * the cap of 1,000 counts MANUAL ones only (D-1473, D-1476). The preview is {@link FamilySnapshotPreviewApiTests}'s.
 * {@link FamilySnapshotAcceptingApiTests} takes one with acceptance on.
 */
class FamilySnapshotApiTests extends FamilyApiTest {

    private long count(String sql, Object... params) {
        var statement = jdbc.sql(sql);
        for (Object param : params) {
            statement = statement.param(param);
        }
        return statement.query(Long.class).single();
    }

    private long revision(long ledger) {
        return jdbc.sql("SELECT revision FROM ledger WHERE id = ?").param(ledger).query(Long.class).single();
    }

    private JsonNode takeSnapshot(String user, String body) throws IOException {
        return body(post(user, uri + "/snapshots", body), HttpStatus.CREATED);
    }

    private String codeOf(MvcTestResult result, HttpStatus status) throws IOException {
        return body(result, status).get("code").asText();
    }

    private static List<JsonNode> withText(JsonNode array, String field, String value) {
        List<JsonNode> found = new ArrayList<>();
        array.forEach(node -> {
            if (value.equals(node.get(field).asText())) {
                found.add(node);
            }
        });
        return found;
    }

    @Test
    void aMemberTakesTheBudgetsSnapshotWithItsCountsAndAuthor() throws IOException {
        created(post(alice, uri + "/records", expense("2026-09-10", groceries, "30", kid, "")));
        created(post(alice, uri + "/records", expense("2026-09-11", rent, "12", kid, "")));
        long before = revision(family);

        JsonNode snapshot = takeSnapshot(alice, """
                {"name": "  Before the holidays  "}""");

        long id = snapshot.get("id").asLong();
        assertThat(snapshot.get("name").asText()).isEqualTo("Before the holidays");
        assertThat(snapshot.get("kind").asText()).isEqualTo("MANUAL");
        assertThat(snapshot.get("revision").asLong()).isEqualTo(before);
        assertThat(snapshot.get("createdBy").get("kind").asText()).isEqualTo("USER");
        assertThat(snapshot.get("createdBy").get("memberId").asLong()).isEqualTo(mum);
        assertThat(snapshot.get("createdBy").get("name").asText()).isEqualTo("Mum");
        assertThat(snapshot.get("counts").get("FAMILY_RECORD").asLong()).isEqualTo(2);
        assertThat(snapshot.get("counts").get("FAMILY_CATEGORY").asLong())
                .isEqualTo(count("SELECT count(*) FROM category WHERE ledger_id = ?", family));
        assertThat(snapshot.get("counts").has("ENTRY")).isFalse();
        assertThat(snapshot.has("ledgers")).isFalse();
        // D-1462: on the family ledger, made by his member row there, no snapshot_ledger row; no revision taken.
        assertThat(jdbc.sql("SELECT ledger_id || ':' || created_by || ':' || kind FROM snapshot WHERE id = ?")
                .param(id).query(String.class).single()).isEqualTo(family + ":" + mum + ":MANUAL");
        assertThat(count("SELECT count(*) FROM snapshot_ledger WHERE snapshot_id = ?", id)).isZero();
        assertThat(revision(family)).isEqualTo(before);

        // Bob, another member, reads it with the same counts; so does its maker.
        JsonNode one = ok(get(bob, uri + "/snapshots/" + id));
        assertThat(one.get("counts")).isEqualTo(snapshot.get("counts"));
        assertThat(one.get("createdBy").get("name").asText()).isEqualTo("Mum");
        assertThat(one.has("ledgers")).isFalse();
    }

    @Test
    void theNameIsTrimmedAtMostEightyCharactersWithoutControlCharacters() throws IOException {
        assertThat(takeSnapshot(alice, null).get("name").asText()).matches("Snapshot \\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}");
        assertThat(takeSnapshot(bob, """
                {"name": "   "}""").get("name").asText()).matches("Snapshot \\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}");
        assertThat(takeSnapshot(alice, """
                {"name": "%s"}""".formatted("x".repeat(80))).get("name").asText()).hasSize(80);
        assertThat(codeOf(post(alice, uri + "/snapshots", """
                {"name": "%s"}""".formatted("x".repeat(81))), HttpStatus.BAD_REQUEST))
                .isEqualTo("SNAPSHOT_NAME_INVALID");
        assertThat(codeOf(post(alice, uri + "/snapshots", """
                {"name": "a\\u0007b"}"""), HttpStatus.BAD_REQUEST)).isEqualTo("SNAPSHOT_NAME_INVALID");
        assertThat(count("SELECT count(*) FROM snapshot WHERE ledger_id = ?", family)).isEqualTo(3);
    }

    @Test
    void everyMemberSeesTheEventAndTheOthersAreNotified() throws IOException {
        long id = takeSnapshot(alice, """
                {"name": "Week one"}""").get("id").asLong();

        for (String user : List.of(alice, bob)) {
            List<JsonNode> events = withText(ok(get(user, "/api/activity?size=200")).get("content"), "kind",
                    "SNAPSHOT_CREATED");
            assertThat(events).as(user).hasSize(1);
            assertThat(events.get(0).get("ledgerId").asLong()).isEqualTo(family);
            assertThat(events.get(0).get("details").get("snapshotId").asLong()).isEqualTo(id);
            assertThat(events.get(0).get("details").get("name").asText()).isEqualTo("Week one");
            assertThat(events.get(0).get("actor").get("name").asText()).isEqualTo("Mum");
        }
        List<JsonNode> bobs = withText(ok(get(bob, "/api/notifications")).get("content"), "kind",
                "FAMILY_SNAPSHOT_CREATED");
        assertThat(bobs).hasSize(1);
        assertThat(bobs.get(0).get("ledgerId").asLong()).isEqualTo(family);
        assertThat(bobs.get(0).get("author").get("memberId").asLong()).isEqualTo(mum);
        assertThat(bobs.get(0).get("text").asText()).isEqualTo("Mum took a snapshot of the family budget");
        assertThat(bobs.get(0).get("read").asBoolean()).isFalse();
        assertThat(withText(ok(get(alice, "/api/notifications")).get("content"), "kind", "FAMILY_SNAPSHOT_CREATED"))
                .isEmpty();
        // Kid has no account: no notification for him.
        assertThat(count("SELECT count(*) FROM notification WHERE ledger_id = ? AND kind = 'FAMILY_SNAPSHOT_CREATED'",
                family)).isEqualTo(1);
    }

    @Test
    void theListIsPagedNewestFirst() throws IOException {
        long first = takeSnapshot(alice, "{\"name\": \"one\"}").get("id").asLong();
        long second = takeSnapshot(bob, "{\"name\": \"two\"}").get("id").asLong();
        long third = takeSnapshot(alice, "{\"name\": \"three\"}").get("id").asLong();

        JsonNode page = ok(get(bob, uri + "/snapshots?page=0&size=2"));
        assertThat(page.get("total").asLong()).isEqualTo(3);
        assertThat(page.get("totalPages").asInt()).isEqualTo(2);
        assertThat(page.get("size").asInt()).isEqualTo(2);
        assertThat(ids(page.get("content"))).containsExactly(third, second);
        assertThat(page.get("content").get(0).get("counts").isNull()).isTrue();
        assertThat(page.get("content").get(0).has("ledgers")).isFalse();
        assertThat(page.get("content").get(1).get("createdBy").get("name").asText()).isEqualTo("Dad");
        assertThat(ids(ok(get(alice, uri + "/snapshots?page=1&size=2")).get("content"))).containsExactly(first);
        assertThat(ok(get(alice, uri + "/snapshots")).get("size").asInt()).isEqualTo(50);
        assertThat(get(alice, uri + "/snapshots?size=0")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(get(alice, uri + "/snapshots?size=201")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(get(alice, uri + "/snapshots?page=-1")).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void personalAndFamilySnapshotsStayApart() throws IOException {
        long familyOne = takeSnapshot(alice, "{}").get("id").asLong();
        long book = body(post(alice, "/api/snapshots", "{}"), HttpStatus.CREATED).get("id").asLong();

        assertThat(ids(ok(get(alice, "/api/snapshots")).get("content"))).containsExactly(book);
        assertThat(ids(ok(get(alice, uri + "/snapshots")).get("content"))).containsExactly(familyOne);
        assertThat(get(alice, "/api/snapshots/" + familyOne)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(get(alice, uri + "/snapshots/" + book)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(get(alice, uri + "/snapshots/" + (familyOne + 1_000_000))).hasStatus(HttpStatus.NOT_FOUND);

        // Another budget's snapshot through this budget's path.
        JsonNode other = newFamily(bob, """
                {"name": "Flat", "baseCurrency": "EUR", "displayName": "Bob", "startDate": "2026-09-01",
                 "categoryIds": [%d]}""".formatted(categoryId(bob, "GROCERIES")));
        String otherUri = "/api/family-ledgers/" + other.get("id").asLong();
        long flat = body(post(bob, otherUri + "/snapshots", "{}"), HttpStatus.CREATED).get("id").asLong();
        assertThat(get(bob, uri + "/snapshots/" + flat)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(get(alice, otherUri + "/snapshots/" + flat)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(ids(ok(get(bob, uri + "/snapshots")).get("content"))).containsExactly(familyOne);
    }

    @Test
    void aNonMemberAndAMemberWhoLeftGet404() throws IOException {
        long id = takeSnapshot(alice, "{}").get("id").asLong();
        String stranger = newUser();
        ok(get(stranger, "/api/accounts"));
        for (String user : List.of(stranger)) {
            assertThat(post(user, uri + "/snapshots", "{}")).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(get(user, uri + "/snapshots")).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(get(user, uri + "/snapshots/" + id)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(post(user, uri + "/snapshots/" + id + "/restore-preview", "{}")).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(post(user, uri + "/snapshots/" + id + "/restore", "{}")).hasStatus(HttpStatus.NOT_FOUND);
        }
        long bobs = takeSnapshot(bob, "{}").get("id").asLong();

        assertThat(delete(bob, uri + "/members/me")).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(post(bob, uri + "/snapshots", "{}")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(get(bob, uri + "/snapshots")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(get(bob, uri + "/snapshots/" + id)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(post(bob, uri + "/snapshots/" + id + "/restore-preview", "{}")).hasStatus(HttpStatus.NOT_FOUND);
        // The snapshot he took stays with the budget (D-1466).
        assertThat(ids(ok(get(alice, uri + "/snapshots")).get("content"))).containsExactly(bobs, id);
    }

    /** With acceptance off (D-1461), every member's restore is refused with its code, and nothing is written. */
    @Test
    void theRestoreIsRefusedWhileAcceptanceIsOff() throws IOException {
        long id = takeSnapshot(alice, "{}").get("id").asLong();
        long runs = count("SELECT count(*) FROM restore_run WHERE ledger_id = ?", family);
        for (String user : List.of(alice, bob)) {
            assertThat(codeOf(post(user, uri + "/snapshots/" + id + "/restore", "{\"atRevision\": "
                    + revision(family) + "}"), HttpStatus.CONFLICT)).isEqualTo("FAMILY_ACCEPTANCE_OFF");
        }
        assertThat(count("SELECT count(*) FROM restore_run WHERE ledger_id = ?", family)).isEqualTo(runs);
        assertThat(count("SELECT count(*) FROM snapshot WHERE ledger_id = ?", family)).isEqualTo(1);
    }

    /**
     * D-1461 against D-1474's book restore: with acceptance off the family snapshot's restore is refused with
     * FAMILY_ACCEPTANCE_OFF, and the same member's book restore, whose snapshot covers the budget, still restores the
     * budget's record (no pending changes exist with acceptance off).
     */
    @Test
    void aBookRestoreStillWorksWhileTheFamilyRestoreIsRefused() throws IOException {
        JsonNode record = created(post(alice, uri + "/records", expense("2026-09-10", groceries, "30", kid, "")));
        long id = record.get("id").asLong();
        long familySnapshot = takeSnapshot(alice, "{}").get("id").asLong();
        long bookSnapshot = body(post(alice, "/api/snapshots", "{}"), HttpStatus.CREATED).get("id").asLong();
        ok(patch(alice, uri + "/records/" + id + "?version=" + ok(get(alice, uri + "/records/" + id)).get("version")
                .asLong(), "{\"amount\": \"40\"}"));

        assertThat(codeOf(post(alice, uri + "/snapshots/" + familySnapshot + "/restore", "{\"atRevision\": "
                + revision(family) + "}"), HttpStatus.CONFLICT)).isEqualTo("FAMILY_ACCEPTANCE_OFF");
        assertThat(ok(get(alice, uri + "/records/" + id)).get("amount").asText()).isEqualTo("40.00");

        JsonNode preview = ok(post(alice, "/api/snapshots/" + bookSnapshot + "/restore-preview", "{}"));
        assertThat(FamilyRestoreApplyApiTests.blockers(preview)).isEmpty();
        ok(post(alice, "/api/snapshots/" + bookSnapshot + "/restore", FamilyRestoreApplyApiTests.at(preview)));
        assertThat(ok(get(alice, uri + "/records/" + id)).get("amount").asText()).isEqualTo("30.00");
        assertThat(ok(get(alice, "/api/reports/integrity"))).isEmpty();
        assertThat(ok(get(bob, "/api/reports/integrity"))).isEmpty();
    }

    @Test
    void theThousandAndFirstIsRefused() throws IOException {
        jdbc.sql("INSERT INTO snapshot (ledger_id, revision, name, kind) "
                + "SELECT ?, 0, 'Old', 'MANUAL' FROM generate_series(1, 1000)").param(family).update();
        assertThat(codeOf(post(bob, uri + "/snapshots", "{}"), HttpStatus.CONFLICT)).isEqualTo("SNAPSHOT_LIMIT_REACHED");
        assertThat(ok(get(bob, uri + "/snapshots?size=200")).get("totalPages").asInt()).isEqualTo(5);
        assertThat(count("SELECT count(*) FROM notification WHERE ledger_id = ? AND kind = 'FAMILY_SNAPSHOT_CREATED'",
                family)).isZero();
    }

    @Test
    void snapshotsTakenForAnImportOrARestoreDontCountTowardTheCap() throws IOException {
        jdbc.sql("INSERT INTO snapshot (ledger_id, revision, name, kind) "
                + "SELECT ?, 0, 'Old', 'MANUAL' FROM generate_series(1, 999)").param(family).update();
        jdbc.sql("INSERT INTO snapshot (ledger_id, revision, name, kind) "
                + "SELECT ?, 0, 'Before', k FROM generate_series(1, 5), unnest(ARRAY['BEFORE_IMPORT', "
                + "'BEFORE_RESTORE']) k").param(family).update();
        long thousandth = takeSnapshot(bob, "{}").get("id").asLong();
        assertThat(codeOf(post(bob, uri + "/snapshots", "{}"), HttpStatus.CONFLICT)).isEqualTo("SNAPSHOT_LIMIT_REACHED");
        assertThat(ok(get(bob, uri + "/snapshots?size=1")).get("total").asLong()).isEqualTo(1010);
        assertThat(ok(get(alice, uri + "/snapshots/" + thousandth)).get("kind").asText()).isEqualTo("MANUAL");
    }
}
