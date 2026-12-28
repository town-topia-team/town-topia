package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CallRulesTest {

    @Test
    void oneForEachStartedTenAndFiveAtMost() {
        assertEquals(0, CallRules.howMany(0));
        assertEquals(1, CallRules.howMany(1));
        assertEquals(1, CallRules.howMany(10));
        assertEquals(2, CallRules.howMany(11));
        assertEquals(5, CallRules.howMany(41));
        assertEquals(5, CallRules.howMany(300));
    }

    @Test
    void theWayIsFifteenToTwentyFiveSeconds() {
        assertEquals(0, CallRules.offBy(10.6), 1e-9);
        assertEquals(0, CallRules.offBy(17.4), 1e-9);
        assertTrue(CallRules.offBy(7) > 4.9);
        assertTrue(CallRules.offBy(21) > 4.9);
    }

    @Test
    void theBestOfATradeAndParentsAreKnown() {
        assertEquals(0, CallRules.known(9, 9, false));
        assertEquals(1, CallRules.known(12, 12, false));
        assertEquals(0, CallRules.known(12, 30, false));
        assertEquals(1, CallRules.known(1, 30, true));
        assertEquals(2, CallRules.known(30, 30, true));
    }

    @Test
    void aSecondOfHoldingWakes() {
        CallRules.Hold hold = new CallRules.Hold();
        boolean woke = false;
        long at = 100;
        // The game repeats a held button every four ticks.
        for (; at < 120; at += 4) assertFalse(hold.press("a", at));
        assertTrue(hold.press("a", at));
    }

    @Test
    void lettingGoBeginsAnew() {
        CallRules.Hold hold = new CallRules.Hold();
        for (long at = 0; at <= 16; at += 4) hold.press("a", at);
        assertFalse(hold.isHeld(30));
        assertFalse(hold.press("a", 30));
        assertFalse(hold.press("a", 38));
        assertFalse(hold.press("a", 46));
        assertTrue(hold.press("a", 50));
    }

    @Test
    void ofTwoTheFirstCounts() {
        CallRules.Hold hold = new CallRules.Hold();
        for (long at = 0; at <= 16; at += 4) {
            assertFalse(hold.press("a", at));
            assertFalse(hold.press("b", at + 1));
        }
        assertFalse(hold.press("b", 19));
        assertTrue(hold.press("a", 20));
    }

    @Test
    void theSecondMayGoOnWhenTheFirstLetsGo() {
        CallRules.Hold hold = new CallRules.Hold();
        for (long at = 0; at <= 8; at += 4) hold.press("a", at);
        boolean woke = false;
        long at = 10;
        for (; at < 80 && !woke; at += 4) woke = hold.press("b", at);
        assertTrue(woke);
        assertTrue(at - 4 >= 18 + CallRules.HOLD, "only from when the first had let go");
    }
}
