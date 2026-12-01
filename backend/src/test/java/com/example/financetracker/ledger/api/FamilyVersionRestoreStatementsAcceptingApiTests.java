package com.example.financetracker.ledger.api;

import java.io.IOException;

import com.example.financetracker.ledger.family.FamilyAcceptanceSwitch;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

/**
 * {@link FamilyVersionRestoreStatementsApiTests} with acceptance on: the preview reads his pending records once and the
 * write posts only the restorer, still as many statements for 1,000 family records as for 10.
 */
@TestPropertySource(properties = FamilyAcceptanceSwitch.PROPERTY + "=true")
@Import(FamilyRestorePreviewStatementsApiTests.CountStatements.class)
class FamilyVersionRestoreStatementsAcceptingApiTests extends FamilyVersionRestoreStatementsApiTests {

    @Override
    void catchUp(String user, String uri) throws IOException {
        ok(post(user, uri + "/accept", "{}"));
    }
}
