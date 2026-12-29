package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TollerWaveTest {

    /** Floors by x alone; NaN where the change is too big. */
    private static TollerWave.Ground ground(java.util.function.DoubleUnaryOperator high) {
        return (x, z, from, reach) -> Math.abs(high.applyAsDouble(x) - from) <= reach ? high.applyAsDouble(x) : Double.NaN;
    }

    private static double at(java.util.function.DoubleUnaryOperator high, double x) {
        return TollerWave.groundAt(ground(high), 0, 64, 0, x, 0);
    }

    @Test
    void tenBlocksASecondForTwentyFour() {
        assertEquals(10, (TollerWave.radius(30) - TollerWave.radius(10)), 1e-9);
        assertEquals(24, TollerWave.radius(TollerWave.TICKS), 1e-9);
        assertTrue(Double.isNaN(at(x -> 64, 24.5)));
        assertEquals(64, at(x -> 64, 23.9));
        assertEquals(64, at(x -> 64, 0.2));
    }

    @Test
    void goesUpAndDownStepsButNotOverWallsOrIntoHoles() {
        assertEquals(74, at(x -> 64 + Math.floor(x), 10.3), "stairs");
        assertEquals(54, at(x -> 64 - Math.floor(x), 10.3), "down again");
        assertTrue(Double.isNaN(at(x -> x > 5 && x < 6 ? 66 : 64, 10)), "behind a wall two high");
        assertEquals(64, at(x -> x > 5 && x < 6 ? 66 : 64, 4.4), "before it");
        assertEquals(64, at(x -> x > 5 && x < 6 ? 65 : 64, 10), "over one block");
        assertTrue(Double.isNaN(at(x -> x > 5 && x < 7 ? 61 : 64, 10)), "over a hole");
    }

    /** Minecraft's own jump: how high the feet are so many ticks after it. */
    private static double jump(int ticks) {
        double y = 0, v = 0.42;
        for (int i = 0; i < ticks; i++) {
            y += v;
            v = (v - 0.08) * 0.98;
            if (y <= 0) return 0;
        }
        return y;
    }

    @Test
    void aPlainJumpHasHalfASecond() {
        int good = 0;
        for (int jumped = -5; jumped < 25; jumped++) {
            TollerWave.Meeting meeting = new TollerWave.Meeting();
            for (int tick = 0; tick < 40; tick++) {
                boolean over = meeting.isOver(jump(Math.max(0, tick - jumped)));
                if (meeting.passes(8, TollerWave.radius(tick)) && over) good++;
            }
        }
        assertTrue(good >= 9 && good <= 11, good + " ticks");
    }

    @Test
    void passesOnceAndCatchesWhoeverStandsOnHisFeet() {
        TollerWave.Meeting meeting = new TollerWave.Meeting();
        assertTrue(meeting.passes(0.3, TollerWave.radius(0)));
        assertFalse(meeting.passes(9, TollerWave.radius(20)));
    }

    @Test
    void firstTheCallingAndNeverThreeAlike() {
        java.util.Random random = new java.util.Random(4);
        for (int raid = 0; raid < 200; raid++) {
            TollerOrder order = new TollerOrder();
            assertEquals(TollerClip.TOLL, order.next(1, true, random.nextFloat()));
            TollerClip a = null, b = TollerClip.TOLL;
            for (int i = 0; i < 12; i++) {
                TollerClip c = order.next(1, false, random.nextFloat());
                assertFalse(c == b && b == a);
                a = b;
                b = c;
            }
            assertEquals(TollerClip.WAVE, order.next(1, true, 0));
        }
    }

    @Test
    void bothTollsOpenAlike() {
        assertEquals(TollerClip.TOLL.ticks(), TollerClip.WAVE.ticks());
        assertTrue(TollerClip.TOLL.isToll() && TollerClip.WAVE.isToll() && !TollerClip.WALK.isToll());
        for (double t = TollClock.OPENS; t < TollClock.CLOSES - 2; t++) {
            double[] calling = TollerMath.bell("toll", t, 0), wave = TollerMath.bell("wave", t, 0);
            for (int k = 0; k < 3; k++) assertEquals(calling[k], wave[k], 0.12, "the bell hangs in another place at " + t);
        }
    }
}
