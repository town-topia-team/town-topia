package com.alex.test.village.golem.waking;

import com.alex.test.village.golem.GolemMove;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WakingClockTest {

    @Test
    void theLightClimbsAndNeverFallsBack() {
        assertEquals(0, WakingClock.climbed(0));
        assertEquals(0, WakingClock.climbed(WakingClock.REACHES_FEET));
        assertEquals(1, WakingClock.climbed(WakingClock.REACHES_TOP), 1e-5);
        assertEquals(1, WakingClock.climbed(WakingClock.LENGTH), 1e-5);
        for (int t = 1; t <= WakingClock.LENGTH; t++) assertTrue(WakingClock.climbed(t) >= WakingClock.climbed(t - 1), "tick " + t);
    }

    @Test
    void theBeatsComeInOrder() {
        assertTrue(WakingClock.FIRST_TAP < WakingClock.LAST_TAP && WakingClock.LAST_TAP < WakingClock.REACHES_FEET);
        assertTrue(WakingClock.REACHES_TOP < WakingClock.SWAP && WakingClock.SWAP < WakingClock.LENGTH);
        // The villagers watch most of its first move.
        assertTrue(WakingClock.LENGTH - WakingClock.SWAP >= GolemMove.WAKE_MAGE.reached() - 10);
    }
}
