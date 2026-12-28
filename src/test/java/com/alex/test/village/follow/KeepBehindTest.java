package com.alex.test.village.follow;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeepBehindTest {

    private static final double PACE = 0.163;
    private static final RouteLine LINE = RouteLine.build(SideStepTest.straight(40), (x, z, stand) -> false);

    private static double pace(double ahead, double aside, double vx, double vz) {
        return at(new KeepBehind(), 0, 5.0, new SideStep.Other(1, LINE.x(0) + 5.0 + ahead, LINE.z(0) + aside, vx, vz));
    }

    private static double at(KeepBehind keep, long now, double on, SideStep.Other... who) {
        return keep.pace(now, LINE.x(0) + on, LINE.z(0), PACE, LINE, on, List.of(who));
    }

    @Test
    void behindASlowOneItTakesTheirPace() {
        double x = 0, them = 2.5, nearest = 99;
        KeepBehind keep = new KeepBehind();
        for (int t = 0; t < 110; t++) {
            x += at(keep, t, x, new SideStep.Other(1, LINE.x(0) + them, LINE.z(0), 0.065, 0));
            them += 0.065;
            nearest = Math.min(nearest, them - x);
        }
        assertTrue(nearest > 0.9, "nearest " + nearest);
        assertTrue(them - x < 2.0, "and it does not fall far behind: " + (them - x));
    }

    @Test
    void neverForLong() {
        KeepBehind keep = new KeepBehind();
        int slow = 0, longest = 0;
        for (int t = 0; t < 600; t++) {
            boolean slows = at(keep, t, 5.0, new SideStep.Other(1, LINE.x(0) + 6.2, LINE.z(0), 0.065, 0)) < PACE;
            slow = slows ? slow + 1 : 0;
            longest = Math.max(longest, slow);
        }
        assertTrue(longest > 60 && longest < KeepBehind.MOST, "longest " + longest);
    }

    @Test
    void nobodyElseSlowsItDown() {
        assertEquals(PACE, pace(1.2, 0, 0, 0), "who stands");
        assertEquals(PACE, pace(1.2, 0, -0.1, 0), "who comes towards it");
        assertEquals(PACE, pace(1.2, 0, 0.02, 0.1), "who crosses");
        assertEquals(PACE, pace(1.2, 0, 0.216, 0), "who is faster");
        assertEquals(PACE, pace(1.2, 0.8, 0.065, 0), "who walks beside the line");
        assertEquals(PACE, pace(3.0, 0, 0.065, 0), "who is far ahead");
        assertEquals(PACE, pace(-1.2, 0, 0.065, 0), "who is behind it");
        assertEquals(PACE, at(new KeepBehind(), 0, 5.0));
    }

    /** Slipping through them after its wait, or they come up from behind: it does not take their pace while inside them. */
    @Test
    void onThemAlreadyItWalksOut() {
        for (double on : new double[]{-0.5, -0.3, 0.0, 0.2, 0.5}) assertEquals(PACE, pace(on, 0, 0.065, 0), "they are " + on + " ahead");
    }

    @Test
    void atTheEndOfTheLineNothingBreaks() {
        double end = LINE.length();
        double p = at(new KeepBehind(), 0, end - 0.1, new SideStep.Other(1, LINE.x(0) + end + 0.3, LINE.z(0), 0.065, 0));
        assertTrue(p > 0 && p <= PACE);
    }
}
