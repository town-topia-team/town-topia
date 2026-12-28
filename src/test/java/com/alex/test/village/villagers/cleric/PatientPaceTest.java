package com.alex.test.village.villagers.cleric;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The pace a throw is aimed by. */
class PatientPaceTest {

    @Test
    void whoStandsOrWasSeenOnceHasNone() {
        PatientPace pace = new PatientPace();
        assertEquals(0, pace.x());
        pace.see(5, 5);
        assertEquals(0, pace.x());
        for (int i = 0; i < 30; i++) pace.see(5, 5);
        assertEquals(0, Math.hypot(pace.x(), pace.z()));
    }

    @Test
    void aSteadyRunIsItsSpeedFromTheSecondLookOn() {
        PatientPace pace = new PatientPace();
        for (int i = 0; i < 70; i++) {
            pace.see(100 + 0.3 * i, -4 - 0.1 * i);
            if (i == 0) continue;
            assertEquals(0.3, pace.x(), 1e-9, "tick " + i);
            assertEquals(-0.1, pace.z(), 1e-9, "tick " + i);
        }
    }

    /** Dodging to and fro in a fight comes out as nearly nothing: he will be about where he is. */
    @Test
    void dodgingToAndFroEvensOut() {
        PatientPace pace = new PatientPace();
        double x = 0;
        for (int i = 0; i < 100; i++) pace.see(x += i / 5 % 2 == 0 ? 0.3 : -0.3, 0);
        assertEquals(0, pace.x(), 0.03);
    }

    @Test
    void aDoorOrABoatIsNoRunning() {
        PatientPace pace = new PatientPace();
        for (int i = 0; i < 20; i++) pace.see(0.1 * i, 0);
        pace.see(40, 0);
        assertEquals(0, pace.x());
        pace.see(40.1, 0);
        assertEquals(0.1, pace.x(), 1e-9);
    }
}
