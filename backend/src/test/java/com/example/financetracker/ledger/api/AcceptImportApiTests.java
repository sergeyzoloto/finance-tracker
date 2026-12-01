package com.example.financetracker.ledger.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.example.financetracker.ledger.family.FamilyAcceptanceSwitch;
import com.example.financetracker.ledger.importer.ImportFixtures;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;

/**
 * An Excel import with acceptance on (HIST-3 part 3, D-1172): a lagging uploader's dry run names their pending changes
 * without failing, and a caught-up uploader's family import is pending for the other members.
 */
@TestPropertySource(properties = FamilyAcceptanceSwitch.PROPERTY + "=true")
class AcceptImportApiTests extends MemberImportApiTest {

    private final String carol = newUser();

    @AfterEach
    void everybodyAccepts() throws IOException {
        AcceptingMode.everybodyAccepts(this, family);
    }

    @Test
    void aLaggingDryRunNamesThePendingChangesAndACaughtUpImportIsPendingForTheOthers() throws IOException {
        ok(get(carol, "/api/accounts"));
        String link = body(post(owner, "/api/family-ledgers/" + family + "/invites", """
                {"kind": "NEW_MEMBER"}"""), HttpStatus.CREATED).get("link").asText();
        ok(inviteCall(carol, "accept", token(link.substring(link.indexOf('#') + 1),
                "\"displayName\": \"Carol\", \"categoryIds\": []")));
        long carolMember = jdbc.sql("SELECT id FROM ledger_member WHERE ledger_id = ? AND user_sub = ?")
                .params(family, carol).query(Long.class).single();
        body(post(carol, "/api/family-ledgers/" + family + "/settlements", """
                {"date": "%s", "amount": "5.00", "payerMemberId": %d, "payeeMemberId": %d,
                 "paymentLater": true}""".formatted(utcToday(), carolMember, ownerMember)), HttpStatus.CREATED);

        JsonNode dry = ok(ownerImport(ImportFixtures.seatRows(d3c("partner-transactions.csv")), null, "true"));
        assertThat(dry.get("outcome").asText()).isEqualTo("DRY_RUN");
        List<String> warnings = new ArrayList<>();
        dry.get("warnings").forEach(warning -> warnings.add(warning.get("message").asText()));
        assertThat(warnings).contains("1 family changes are waiting for you; accept them before committing");
        // D-1173: the family rows the author rule would refuse are no row errors; they are counted as not checked.
        dry.get("errors").forEach(error -> assertThat(error.get("message").asText())
                .doesNotContain("pending change"));
        // D-1180: the fixture's 16 family rows, each row of a grouped settlement included.
        assertThat(dry.get("totals").get("notCheckedUntilAccepted").asInt()).isEqualTo(16);

        ok(post(owner, "/api/family-ledgers/" + family + "/accept", "{}"));
        ownersFirstImport();
        JsonNode pending = ok(get(carol, "/api/family-ledgers/" + family + "/pending"));
        assertThat(pending.get("count").asInt()).isPositive();
        long imported = pending.get("recordIds").get(0).asLong();
        assertThat(ok(get(carol, "/api/family-ledgers/" + family + "/records/" + imported)).get("pendingForMe")
                .asBoolean()).isTrue();
        assertThat(ok(get(owner, "/api/family-ledgers/" + family + "/pending")).get("count").asInt()).isZero();
    }

    /**
     * HIST-4 part e (D-1314, D-1321, D-1359, D-1407): a restorer with pending changes in the budget is refused with
     * FAMILY_PENDING_CHANGES, preview and write alike, nothing written; once he accepts, the restore and the re-import of
     * his edited file (REPLANNED) are pending for the partner, whose Accept posts the record as the re-import left it.
     */
    @Test
    void acceptingAfterARestoreAndAReImport() throws IOException {
        ownersFirstImport();
        claim();
        AcceptingMode.everybodyAccepts(this, family);
        long r = ownersRecord("3");
        long snapshot = body(post(owner, "/api/snapshots", "{\"name\": \"Book\"}"), HttpStatus.CREATED).get("id")
                .asLong();
        byte[] edited = ImportFixtures.edited(d3c("owner-transactions.csv"), "3", 1, "06.02.2024");
        assertThat(ok(upload(owner, "owner", edited, null, seat, null, "false")).get("outcome").asText())
                .isEqualTo("COMMITTED");
        ok(post(partner, "/api/family-ledgers/" + family + "/accept", "{}"));
        String partnersEdited = derived(r);
        // The partner changes his own record: pending for the owner, whose restore is refused until he accepts.
        long his = record("101");
        int version = ok(get(partner, records() + his)).get("version").asInt();
        ok(patch(partner, records() + his + "?version=" + version, "{\"comment\": \"his\"}"));
        JsonNode preview = ok(post(owner, "/api/snapshots/" + snapshot + "/restore-preview", "{}"));
        assertThat(FamilyRestoreApplyApiTests.blockers(preview))
                .containsExactly("FAMILY_PENDING_CHANGES: Accept the 1 pending change in 'Home' first");
        long revision = jdbc.sql("SELECT revision FROM ledger WHERE id = ?").param(family).query(Long.class).single();
        body(post(owner, "/api/snapshots/" + snapshot + "/restore", FamilyRestoreApplyApiTests.at(preview)),
                HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(jdbc.sql("SELECT revision FROM ledger WHERE id = ?").param(family).query(Long.class).single())
                .isEqualTo(revision);

        ok(post(owner, "/api/family-ledgers/" + family + "/accept", "{}"));
        preview = ok(post(owner, "/api/snapshots/" + snapshot + "/restore-preview", "{}"));
        assertThat(FamilyRestoreApplyApiTests.blockers(preview)).isEmpty();
        ok(post(owner, "/api/snapshots/" + snapshot + "/restore", FamilyRestoreApplyApiTests.at(preview)));
        JsonNode again = ok(upload(owner, "owner", edited, null, seat, null, "false"));
        assertThat(again.get("sync").get("replanned").findValuesAsText("excelId")).containsExactly("3");
        List<Long> pending = new ArrayList<>();
        ok(get(partner, "/api/family-ledgers/" + family + "/pending")).get("recordIds")
                .forEach(id -> pending.add(id.asLong()));
        assertThat(pending).containsExactly(r);
        assertThat(derived(r)).isEqualTo(partnersEdited);
        ok(post(partner, "/api/family-ledgers/" + family + "/accept", "{}"));
        assertThat(derived(r)).isEqualTo(partnersEdited);
        assertThat(ok(get(partner, "/api/family-ledgers/" + family + "/pending")).get("count").asInt()).isZero();
    }

    /** The partner's derived entries of the record. */
    private String derived(long record) {
        return jdbc.sql("""
                SELECT coalesce(string_agg(e.kind || ' ' || e.entry_date || ' ' || p.currency || ' ' || p.amount, ', '
                                           ORDER BY e.kind, e.entry_date, p.amount), '')
                FROM family_entry_link l JOIN ledger_member m ON m.id = l.member_id
                     JOIN journal_entry e ON e.id = l.entry_id JOIN posting p ON p.entry_id = e.id
                WHERE l.family_ledger_id = ? AND m.user_sub = ? AND l.record_id = ?""")
                .params(family, partner, record).query(String.class).single();
    }
}
