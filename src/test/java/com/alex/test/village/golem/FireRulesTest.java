package com.alex.test.village.golem;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FireRulesTest {

    @Test
    void twoGolemsAtOneFire() {
        assertTrue(FireRules.mayJoin(0));
        assertTrue(FireRules.mayJoin(1));
        assertFalse(FireRules.mayJoin(2));
    }

    @Test
    void neverNearerThanThreeBlocks() {
        for (double away = 0; away <= FireRules.KEEPS_AWAY; away += 0.25) {
            assertFalse(FireRules.goesNearer(away, false), "at " + away);
            assertFalse(FireRules.goesNearer(away, true), "at " + away);
        }
    }

    @Test
    void walksUntilItCanThrow() {
        assertTrue(FireRules.goesNearer(30, true));
        assertTrue(FireRules.goesNearer(6, false), "nothing to be seen from here");
        assertFalse(FireRules.goesNearer(9, true));
        assertTrue(FireRules.throwsFrom(9, true));
        assertFalse(FireRules.throwsFrom(9, false));
        assertFalse(FireRules.throwsFrom(14, true));
    }

    /** In sight it either goes on or throws: never stands there doing neither. */
    @Test
    void alwaysDoesOneOfTheTwo() {
        for (double away = 0; away < 40; away += 0.1) assertTrue(FireRules.goesNearer(away, true) || FireRules.throwsFrom(away, true), "at " + away);
    }

    /** A golem that is still at a fire says so more often than it is forgotten; a flame ticks before it is taken for out. */
    @Test
    void waitsOutlastTheirSigns() {
        assertTrue(FireRules.LEFT > 10);
        assertTrue(FireRules.STILL_BURNS > 40);
    }
}
