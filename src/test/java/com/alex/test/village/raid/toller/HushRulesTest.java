package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HushRulesTest {

    @Test
    void takesOnlyDefendersOnTheirFeet() {
        assertTrue(HushRules.takes(true, false, false, false, false));
        assertFalse(HushRules.takes(false, false, false, false, false), "a farmer walks on");
        assertFalse(HushRules.takes(true, true, false, false, false), "whoever holds a called one goes on holding");
        assertFalse(HushRules.takes(true, false, true, false, false), "on the ground");
        assertFalse(HushRules.takes(true, false, false, true, false), "called or cursed");
        assertFalse(HushRules.takes(true, false, false, false, true), "asleep");
    }

    @Test
    void aSavedOneIsNeverLongerThanItCanLast() {
        assertEquals(0, HushRules.left(-5));
        assertEquals(77, HushRules.left(77));
        assertEquals(HushRules.LASTS, HushRules.left(100000));
    }

    @Test
    void tellingAgainEveryTickLeavesNoGap() {
        assertTrue(HushRules.TOLD_FOR >= 2 && HushRules.TOLD_FOR <= 5);
    }
}
