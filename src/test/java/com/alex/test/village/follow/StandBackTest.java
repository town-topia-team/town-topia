package com.alex.test.village.follow;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A villager on a straight line with no room beside it, and somebody in its way. */
class StandBackTest {

    private static final double PACE = 0.163;

    interface Where { double at(int t); }

    private static final class Go {
        double x, vx, nearest = 99;
        int waited, waits, arrived = -1, firstWait = -1;
        double stoodAt = Double.NaN;
    }

    /** {@code again}: ticks after a wait before the next may begin. */
    private static Go go(Where px, Where pz, int again) {
        RouteLine line = RouteLine.build(SideStepTest.straight(14), (x, z, stand) -> false);
        StandBack back = new StandBack();
        Go g = new Go();
        g.x = line.x(0);
        double z = line.z(0);
        int next = 0;
        for (int t = 0; t < 600; t++) {
            double ox = px.at(t), oz = pz.at(t);
            SideStep.Other o = new SideStep.Other(7, ox, oz, px.at(t + 1) - ox, pz.at(t + 1) - oz);
            boolean was = back.waiting();
            boolean waits = back.update(g.x, z, PACE, line, g.x - line.x(0), List.of(o), t >= next);
            if (waits && !was) { g.waits++; if (g.firstWait < 0) g.firstWait = t; }
            if (was && !waits) next = t + again;
            if (waits) { g.waited++; g.stoodAt = g.x; assertEquals(7, back.who()); }
            g.vx = g.vx * 0.546 + (waits ? 0 : PACE * 0.454);
            g.x += g.vx;
            g.nearest = Math.min(g.nearest, Math.hypot(ox - g.x, oz - z));
            if (g.x >= line.x(0) + 13.9) { g.arrived = t; break; }
        }
        return g;
    }

    private static double middle() { return RouteLine.build(SideStepTest.straight(14), (x, z, stand) -> false).x(0); }

    @Test
    void somebodyInTheDoorwayIsWaitedForAndThenPassed() {
        double at = middle() + 7;
        Go g = go(t -> at, t -> middle(), 200);
        assertTrue(g.arrived > 0, "never shut in");
        assertEquals(1, g.waits);
        assertEquals(StandBack.MOST, g.waited, 1);
        double off = at - g.stoodAt;
        assertTrue(off > 0.85 && off < 1.35, "stands a step away: " + off);
    }

    @Test
    void itGoesOnAsSoonAsTheyStepAside() {
        double at = middle() + 7;
        Go g = go(t -> at, t -> middle() + Math.max(0, t - 50) * 0.2, 200);
        assertEquals(1, g.waits);
        assertTrue(g.waited < 25, "waited " + g.waited);
        assertTrue(g.nearest > 0.75, "nearest " + g.nearest);
    }

    @Test
    void whoeverCrossesGoesFirst() {
        for (double from = -9; from <= -3; from += 0.25) {
            double f = from;
            Go g = go(t -> middle() + 7, t -> middle() + f + 0.2 * t, 200);
            assertTrue(g.arrived > 0);
            assertTrue(g.waits <= 1 && g.waited < 20, "from " + f + " waited " + g.waited);
            assertTrue(g.nearest > 0.4, "from " + f + " nearest " + g.nearest);
        }
    }

    @Test
    void somebodyAheadGoingTheSameWayIsLetGo() {
        Go g = go(t -> middle() + 3 + 0.065 * t, t -> middle(), 200);
        assertTrue(g.waits == 1 && g.waited <= StandBack.MOST);
        assertTrue(g.arrived > 0);
    }

    @Test
    void shoulderToShoulderNobodyStops() {
        Go g = go(t -> middle() + 7, t -> middle() + 0.55, 200);
        assertEquals(0, g.waits);
    }

    @Test
    void noNewWaitForAWhile() {
        Go g = go(t -> middle() + 4 + 0.05 * t, t -> middle(), 200);
        assertTrue(g.waited <= 2 * StandBack.MOST, "waited " + g.waited);
        assertTrue(g.arrived > 0);
    }

    /** Somebody who came by quickly and stopped before it: it stops too, though they stand nearer than it would have chosen. */
    @Test
    void whoStopsShortBeforeItIsWaitedFor() {
        RouteLine line = RouteLine.build(SideStepTest.straight(14), (x, z, stand) -> false);
        StandBack back = new StandBack();
        List<SideStep.Other> near = List.of(new SideStep.Other(1, line.x(0) + 3.7, line.z(0), 0, 0));
        assertTrue(back.update(line.x(0) + 3, line.z(0), PACE, line, 3.0, near, true));
    }

    /** Two about it, one of them touching already and beside it: that one is no reason not to stop for the other. */
    @Test
    void whoStandsBesideItDoesNotKeepItFromStopping() {
        RouteLine line = RouteLine.build(SideStepTest.straight(14), (x, z, stand) -> false);
        StandBack back = new StandBack();
        List<SideStep.Other> two = List.of(new SideStep.Other(1, line.x(0) + 2.9, line.z(0) + 0.6, 0, 0),
                new SideStep.Other(2, line.x(0) + 4.0, line.z(0), 0, 0));
        assertTrue(back.update(line.x(0) + 3, line.z(0), PACE, line, 3.0, two, true));
        assertEquals(2, back.who());
    }

    @Test
    void onThemAlreadyItWalksOut() {
        RouteLine line = RouteLine.build(SideStepTest.straight(14), (x, z, stand) -> false);
        StandBack back = new StandBack();
        List<SideStep.Other> on = List.of(new SideStep.Other(1, line.x(0) + 3.4, line.z(0), 0, 0));
        assertFalse(back.update(line.x(0) + 3, line.z(0), PACE, line, 3.0, on, true));
    }
}
