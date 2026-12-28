package com.alex.test.village.follow;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerPaceTest {

    @Test
    void aSteadyWalkIsItsPace() {
        PlayerPace p = new PlayerPace();
        for (int t = 0; t < 10; t++) p.at(0.216 * t, 5);
        assertEquals(0.216, p.vx(), 1.0E-9);
        assertEquals(0.0, p.vz(), 1.0E-9);
    }

    @Test
    void whoStopsStandsTwoTicksLater() {
        PlayerPace p = new PlayerPace();
        for (int t = 0; t < 10; t++) p.at(0.216 * t, 0);
        p.at(0.216 * 9, 0);
        assertTrue(p.vx() > 0, "one tick without news is no stop");
        p.at(0.216 * 9, 0);
        assertEquals(0.0, p.vx());
    }

    /** A bad connection: two ticks nothing, then all of it at once. */
    @Test
    void whoComesInJerksIsNotTakenForStanding() {
        PlayerPace p = new PlayerPace();
        for (int t = 0; t < 60; t++) {
            p.at(0.216 * (t / 3 * 3), 0);
            if (t > 12) assertTrue(p.vx() > 0.1, "tick " + t + ": " + p.vx());
        }
    }

    @Test
    void afterSmoothStepsTheJerksAreForgotten() {
        PlayerPace p = new PlayerPace();
        for (int t = 0; t < 30; t++) p.at(0.216 * (t / 3 * 3), 0);
        double x = 0.216 * 27;
        for (int t = 0; t < 10; t++) p.at(x += 0.216, 0);
        p.at(x, 0);
        p.at(x, 0);
        assertEquals(0.0, p.vx());
    }

    @Test
    void aTeleportIsNoPace() {
        PlayerPace p = new PlayerPace();
        for (int t = 0; t < 10; t++) p.at(0.216 * t, 0);
        p.at(80, 0);
        assertEquals(0.0, p.vx());
        p.forget();
        p.at(80.9, 0);
        assertEquals(0.0, p.vx());
    }
}
