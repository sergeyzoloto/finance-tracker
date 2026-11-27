package com.example.financetracker.ledger.api;

import java.io.IOException;

import com.example.financetracker.ledger.family.FamilyAcceptanceSwitch;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

/**
 * {@link FamilyRestorePreviewStatementsApiTests} with acceptance on (D-1325): the preview also reads his pending records,
 * one statement more, still as many for 1,000 family records as for 10. Each member accepts before he changes a record.
 */
@TestPropertySource(properties = FamilyAcceptanceSwitch.PROPERTY + "=true")
@Import(FamilyRestorePreviewStatementsApiTests.CountStatements.class)
class FamilyRestorePreviewStatementsAcceptingApiTests extends FamilyRestorePreviewStatementsApiTests {

    @Override
    void catchUp(String user, String uri) throws IOException {
        ok(post(user, uri + "/accept", "{}"));
    }
}
