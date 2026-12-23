package com.alex.test.animation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GuardSwingTest {

    @Test
    void everyNextSequenceIsNewAndReadsBackAsItsBlow() {
        for (int start = -25; start < 25; start++) {
            for (GuardSwing swing : GuardSwing.values()) {
                for (boolean step : new boolean[] {false, true}) {
                    int next = swing.sequenceAfter(start, step);
                    assertTrue(next > start && next <= start + 2 * GuardSwing.values().length);
                    assertEquals(swing, GuardSwing.forSequence(next));
                    assertEquals(step && swing.movable, GuardSwing.stepsIn(next));
                }
            }
        }
    }

    @Test
    void theBladeArrivesOnTheHitTickWhateverTheBlend() {
        for (int strike = 8; strike <= 30; strike++) {
            for (int blend : new int[] {GuardSwing.CHAIN_BLEND, GuardSwing.BLEND}) {
                float speed = GuardSwing.speed(strike) * GuardSwing.blendPace(blend);
                assertEquals(strike, (blend + GuardSwing.CONTACT_TICK) / speed, 1.0e-3);
            }
        }
    }

    @Test
    void cutsGoRightThenBackFromTheLeft() {
        assertEquals(GuardSwing.CUT_RIGHT, GuardSwing.nextCut(null, 0, 6));
        assertEquals(GuardSwing.CUT_LEFT, GuardSwing.nextCut(GuardSwing.CUT_RIGHT, 1, 6));
        assertEquals(GuardSwing.CUT_RIGHT, GuardSwing.nextCut(GuardSwing.CUT_RIGHT, 7, 6));
        assertEquals(GuardSwing.CUT_RIGHT, GuardSwing.nextCut(GuardSwing.CUT_LEFT, 1, 6));
        assertEquals(GuardSwing.CUT_LEFT, GuardSwing.nextCut(GuardSwing.SWEEP, 0, 6));
    }

    @Test
    void anotherWayOfWritingATurnIsTheSameTurn() {
        java.util.Random random = new java.util.Random(5);
        for (int i = 0; i < 2000; i++) {
            double[] a = new double[3], to = new double[3];
            for (int k = 0; k < 3; k++) {
                a[k] = (random.nextDouble() - 0.5) * 4 * Math.PI;
                to[k] = (random.nextDouble() - 0.5) * 4 * Math.PI;
            }
            double[] near = EulerForms.nearest(a[0], a[1], a[2], to[0], to[1], to[2]);
            assertArrayEquals(turned(a, 1, 0, 0), turned(near, 1, 0, 0), 1.0e-9);
            assertArrayEquals(turned(a, 0, 1, 0), turned(near, 0, 1, 0), 1.0e-9);
            for (int k = 0; k < 3; k++) assertTrue(Math.abs(near[k] - to[k]) <= Math.PI + 1.0e-6);
        }
        assertArrayEquals(new double[] {0.1, 0.2, 0.3}, EulerForms.nearest(0.1, 0.2, 0.3, 0.2, 0.1, 0), 0);
    }

    /** The point (x, y, z) turned about X, then Y, then Z. No Minecraft library here: the tests have none. */
    private static double[] turned(double[] a, double x, double y, double z) {
        double y1 = y * Math.cos(a[0]) - z * Math.sin(a[0]), z1 = y * Math.sin(a[0]) + z * Math.cos(a[0]);
        double x2 = x * Math.cos(a[1]) + z1 * Math.sin(a[1]), z2 = -x * Math.sin(a[1]) + z1 * Math.cos(a[1]);
        return new double[] {x2 * Math.cos(a[2]) - y1 * Math.sin(a[2]), x2 * Math.sin(a[2]) + y1 * Math.cos(a[2]), z2};
    }
}
