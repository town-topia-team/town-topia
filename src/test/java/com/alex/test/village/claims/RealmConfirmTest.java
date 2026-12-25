package com.alex.test.village.claims;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Realms: Hand over and Give up always get exactly one confirm, from the screen or the server. */
class RealmConfirmTest {

    @Test
    void oneTownGoesAheadAfterTheScreensConfirm() {
        assertTrue(RealmConfirmRule.goesAhead(1, true, false));
    }

    @Test
    void oneTownTheScreenDidNotConfirmIsAskedByTheServer() {
        // The screen's view still had other towns going (they left since): it sent the first click unconfirmed.
        assertFalse(RealmConfirmRule.goesAhead(1, false, false));
        assertFalse(RealmConfirmRule.goesAhead(1, false, true));
    }

    @Test
    void aRealmAlwaysWaitsForTheServersSecondPress() {
        assertFalse(RealmConfirmRule.goesAhead(3, false, false));
        // A screen that thought only one town moved confirmed locally: the server still names the others first.
        assertFalse(RealmConfirmRule.goesAhead(3, true, false));
        assertTrue(RealmConfirmRule.goesAhead(3, true, true));
    }

    @Test
    void aFirstClickSentTwiceNeverGoesAhead() {
        // The answer to the first one came late, or the window was closed and opened again: still unconfirmed.
        assertFalse(RealmConfirmRule.goesAhead(3, false, true));
    }
}
