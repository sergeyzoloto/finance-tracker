package com.example.financetracker.ledger.api;

import com.example.financetracker.ledger.family.FamilyAcceptanceSwitch;
import org.junit.jupiter.api.Tag;
import org.springframework.test.context.TestPropertySource;

/**
 * {@link BookRestoreStateRandomTests} with family acceptance on (D-1295, D-1321): a restorer sometimes not caught up
 * (FAMILY_PENDING_CHANGES, D-1359), the derived entries and "paid later" checked after every member's Accept (D-1326
 * item 3), and the undo compared once both have accepted it.
 */
@Tag("random")
@TestPropertySource(properties = FamilyAcceptanceSwitch.PROPERTY + "=true")
class BookRestoreStateRandomAcceptingTests extends BookRestoreStateRandomTests {

    @Override
    protected boolean accepting() {
        return true;
    }
}
