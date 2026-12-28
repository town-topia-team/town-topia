package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TollerMathTest {

    @Test
    void everyClipHasABellPathOfItsLength() {
        for (TollerClip clip : TollerClip.values()) assertEquals((clip.ticks() + 1) * 3, TollerBellPath.of(clip.id()).length, clip.id());
        assertEquals((TollerClip.SHOVE_TICKS + 1) * 3, TollerBellPath.of(TollerClip.SHOVE).length);
    }

    /** Facing south (yaw 0) his right hand is to the west; facing east (yaw -90) it is to the south. */
    @Test
    void theBellHangsOnHisRight() {
        double[] south = TollerMath.bell("idle", 0, 0);
        assertTrue(south[0] < -0.4 && south[2] > 0.5, south[0] + " " + south[2]);
        double[] east = TollerMath.bell("idle", 0, -90);
        assertEquals(-south[0], east[2], 1e-9);
        assertEquals(south[2], east[0], 1e-9);
    }

    /** All through the opening the bell can be hit: at a player's chest, before him, hardly moving. */
    @Test
    void theOpenBellHangsWhereAPlayerCanHitIt() {
        for (int t = TollClock.OPENS; t < TollClock.CLOSES; t++) {
            double[] at = TollerMath.bell("toll", t, 0), next = TollerMath.bell("toll", t + 1, 0);
            assertTrue(at[1] > 0.7 && at[1] < 1.6, "height " + at[1] + " at " + t);
            double moved = Math.sqrt(Math.pow(next[0] - at[0], 2) + Math.pow(next[1] - at[1], 2) + Math.pow(next[2] - at[2], 2));
            if (t < TollClock.CLOSES - 1) assertTrue(moved < 0.2, "moves " + moved + " at " + t);
            // The front of its box stands out of his own (0.3), or a blow at the bell would hit him.
            assertTrue(Math.max(Math.abs(at[0]), Math.abs(at[2])) + TollerMath.BELL_WIDTH / 2 > 0.6, "inside him at " + t);
        }
    }

    @Test
    void distanceToABox() {
        assertEquals(0, TollerMath.distance(0, 0, 0, 0.2, 0.2, 0.2, 1, 1), 0);
        assertEquals(1.5, TollerMath.distance(2, 0, 0, 0, 0, 0, 1, 1), 1e-9);
    }

    @Test
    void theMiddleDelayIgnoresOneSlowAnswer() {
        assertEquals(50, TollerMath.middle(new double[] {50, 48, 900, 52, 49}, 5), 1e-9);
        assertEquals(0, TollerMath.middle(new double[5], 0), 0);
    }

    @Test
    void aBoneIsTurnedAsAWholeAndTheShortWay() {
        java.util.Random random = new java.util.Random(7);
        for (int n = 0; n < 20000; n++) {
            float[] from = new float[6], to = new float[6], got = new float[6];
            for (int k = 0; k < 3; k++) {
                from[k] = (random.nextFloat() - 0.5F) * 6.2F;
                to[k] = (random.nextFloat() - 0.5F) * 6.2F;
            }
            if (n % 20 == 0) to[1] = (float) (Math.PI / 2);
            double whole = apart(from, to);
            TollerMath.between(from, to, 0, got, 0);
            assertEquals(0, apart(from, got), 0.01);
            TollerMath.between(from, to, 1, got, 0);
            assertEquals(0, apart(to, got), 0.01);
            float share = random.nextFloat();
            TollerMath.between(from, to, share, got, 0);
            assertEquals(whole * share, apart(from, got), 0.01);
            assertEquals(whole * (1 - share), apart(to, got), 0.01);
        }
    }

    /** The angle between two turns of a bone (radians). */
    private static double apart(float[] one, float[] other) {
        double[] a = TollerMath.turn(one[0], one[1], one[2]), b = TollerMath.turn(other[0], other[1], other[2]);
        double dot = a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3];
        return 2 * Math.acos(Math.min(1, Math.abs(dot)));
    }
}
