package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TollerCatchTest {

    private static final double[] HIM = {0, 0, 0};

    /** Flat ground at 0; {@code NaN} from x {@code bad} to {@code bad + 1}. */
    private static TollerWave.Ground flatBut(double bad) {
        return (x, z, from, reach) -> x >= bad && x < bad + 1 ? Double.NaN : Math.abs(from) <= reach ? 0 : Double.NaN;
    }

    @Test
    void hauledToThreeBlocksBeforeHim() {
        List<double[]> way = TollerCatch.way(flatBut(100), new double[] {20, 0, 0}, HIM);
        int ticks = TollerCatch.takes(way);
        double[] end = TollerCatch.at(way, ticks, ticks);
        assertEquals(3, end[0], 0.01);
        assertTrue(ticks <= TollerCatch.HAUL_MOST);
        assertTrue(TollerCatch.passes(TollerCatch.FAR) + ticks <= TollerCatch.BACK, "all of it within the clip");
        double before = Double.MAX_VALUE;
        for (int i = 0; i < ticks; i++) {
            double step = TollerCatch.at(way, i, ticks)[0] - TollerCatch.at(way, i + 1, ticks)[0];
            assertTrue(step >= 0 && step < 3.5 && step <= before + 1.0e-9, "tick " + i + ": " + step);
            before = step;
        }
        assertTrue(before < 0.6, "slow at the end: " + before);
    }

    @Test
    void whoStandsCloseIsNotMoved() {
        assertTrue(TollerCatch.way(flatBut(100), new double[] {3.2, 0, 0}, HIM).isEmpty());
    }

    @Test
    void neverIntoWhatHarms() {
        for (double bad = 3.5; bad < 18; bad += 0.7) {
            List<double[]> way = TollerCatch.way(flatBut(bad), new double[] {20, 0, 0}, HIM);
            for (double[] at : way) assertTrue(at[0] >= bad + 1 + TollerCatch.SPARE - 0.41, bad + ": " + at[0]);
        }
        assertTrue(TollerCatch.way(flatBut(17.5), new double[] {20, 0, 0}, HIM).size() < 3);
    }

    @Test
    void besideItCountsToo() {
        TollerWave.Ground narrow = (x, z, from, reach) -> z > 0.3 && x > 9 && x < 10 ? Double.NaN : 0;
        List<double[]> way = TollerCatch.way(narrow, new double[] {20, 0, 0}, HIM);
        assertTrue(way.get(way.size() - 1)[0] > 11, "a shoulder would brush it");
    }

    @Test
    void upAStepAndNotDownAnEdge() {
        TollerWave.Ground step = (x, z, from, reach) -> { double top = x < 10 ? 1 : 0; return Math.abs(top - from) <= reach ? top : Double.NaN; };
        List<double[]> way = TollerCatch.way(step, new double[] {20, 0, 0}, HIM);
        assertEquals(3, way.get(way.size() - 1)[0], 0.01);
        for (double[] at : way) if (at[0] < 10.4) assertTrue(at[1] > 1, "over the step in time, at " + at[0]);
        TollerWave.Ground edge = (x, z, from, reach) -> { double top = x < 10 ? -3 : 0; return Math.abs(top - from) <= reach ? top : Double.NaN; };
        way = TollerCatch.way(edge, new double[] {20, 0, 0}, HIM);
        assertTrue(way.get(way.size() - 1)[0] > 11);
    }

    @Test
    void theBellGoesOutAndComesBack() {
        for (double reach : new double[] {2, 9, 24}) {
            assertEquals(0, TollerCatch.out(TollerCatch.THROWN, reach));
            assertEquals(1, TollerCatch.out(TollerCatch.passes(reach) + 0.01, reach), 0.01);
            assertEquals(0, TollerCatch.out(TollerCatch.BACK, reach));
            double before = 0;
            for (double t = 0; t <= 60; t += 0.25) {
                double now = TollerCatch.out(t, reach);
                assertTrue(Math.abs(now - before) * reach <= 0.25 * 3.6, reach + " blocks at " + t);
                before = now;
            }
        }
        assertEquals(0, TollerCatch.holds(40, 0));
        assertEquals(1, TollerCatch.holds(45, 5));
        assertEquals(0, TollerCatch.holds(TollerCatch.BACK, 20));
    }

    @Test
    void aStepAsideIsEnough() {
        assertTrue(TollerCatch.meets(12, 0.9, 0.3, 24));
        assertFalse(TollerCatch.meets(12, 1.3, 0.3, 24));
        assertFalse(TollerCatch.meets(-1, 0, 0.3, 24));
        assertFalse(TollerCatch.meets(12, 0, 0.3, 8), "behind the wall it ended at");
        // From where its aim stands until it is there, at a walk of 4.3 blocks a second.
        for (double far = 4; far <= 24; far += 4) assertTrue((TollerCatch.passes(far) - TollerCatch.AIMED) / 20 * 4.3 > 1.1, "from " + far + " blocks");
    }

    @Test
    void theHumWarnsForTwoBeats() {
        assertEquals(30, TollerClip.CHAIN_BELOW.ticks() - TollerCatch.HUMS);
        assertEquals(1, TollerCatch.gone(TollerCatch.HUMS));
        // Three blocks away at a walk, before he bursts out.
        assertTrue((30 + TollerCatch.BURSTS) / 20.0 * 4.3 > TollerCatch.BURST_WIDE + TollerCatch.BEHIND);
    }
}
