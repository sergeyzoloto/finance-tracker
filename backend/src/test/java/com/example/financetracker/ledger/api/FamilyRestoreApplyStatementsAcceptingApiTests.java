package com.example.financetracker.ledger.api;

import java.io.IOException;

import com.example.financetracker.ledger.family.FamilyAcceptanceSwitch;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

/**
 * {@link FamilyRestoreApplyStatementsApiTests} with acceptance on (D-1363): the write posts only the restorer and still
 * runs as many statements for 1,000 family records as for 10. Each member accepts before he changes a record.
 */
@TestPropertySource(properties = FamilyAcceptanceSwitch.PROPERTY + "=true")
@Import(FamilyRestorePreviewStatementsApiTests.CountStatements.class)
class FamilyRestoreApplyStatementsAcceptingApiTests extends FamilyRestoreApplyStatementsApiTests {

    @Override
    void catchUp(String user, String uri) throws IOException {
        ok(post(user, uri + "/accept", "{}"));
    }
}
