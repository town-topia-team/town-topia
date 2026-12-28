package com.alex.test.village.villagers.cleric.rescue;

import com.alex.test.village.villagers.cleric.rescue.SickBedRules.Side;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SickBedRulesTest {

    @Test
    void halfHisHealthOrSavedTodaySendsHimToBed() {
        assertTrue(SickBedRules.goes(10, 20, false));
        assertFalse(SickBedRules.goes(10.1f, 20, false));
        assertTrue(SickBedRules.goes(20, 20, true));
    }

    @Test
    void heGetsUpWellAndNeverLiesThereForGood() {
        assertTrue(SickBedRules.stays(19, 20, false, 0));
        assertFalse(SickBedRules.stays(20, 20, false, 0));
        assertFalse(SickBedRules.stays(1, 20, false, SickBedRules.LONGEST_TICKS));
        // Saved from death: until the next morning, however well he is.
        assertTrue(SickBedRules.stays(20, 20, true, 10 * SickBedRules.LONGEST_TICKS));
    }

    @Test
    void whoGoesAtHalfHealthIsWellBeforeHisTimeIsUp() {
        assertTrue(10 * SickBedRules.HEAL_TICKS < SickBedRules.LONGEST_TICKS);
        assertTrue(15 * SickBedRules.HEAL_TICKS < SickBedRules.LONGEST_TICKS, "a guard with 30");
    }

    @Test
    void someoneAlwaysKeepsWatchButALoneGuardMayRest() {
        assertEquals(1, SickBedRules.guardsInBed(1));
        for (int onDuty = 2; onDuty < 20; onDuty++) assertTrue(SickBedRules.guardsInBed(onDuty) <= onDuty / 2);
    }

    /** All four ways a bed can lie, all three places: the cleric looks at the bed, on the side its clip is made for, on a tile beside it. */
    @Test
    void theClericKneelsWhereItsClipsAreMadeFor() {
        int[][] ways = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] toward : ways) {
            for (Side side : Side.values()) {
                for (boolean feeding : new boolean[]{false, true}) {
                    double[] p = SickBedRules.beside(100, -50, toward[0], toward[1], side, feeding);
                    double lookX = -Math.sin(Math.toRadians(p[2])), lookZ = Math.cos(Math.toRadians(p[2]));
                    // From the bed's middle line and from the pillow's block, in blocks.
                    double x = p[0] - 100.5, z = p[1] + 49.5;
                    double up = x * toward[0] + z * toward[1], off = Math.abs(x * toward[1] - z * toward[0]);
                    String what = side + (feeding ? " feeding" : "") + " " + toward[0] + "," + toward[1];
                    if (side == Side.FOOT_END) {
                        assertEquals(0, off, 1e-6, what);
                        assertTrue(up < -1.5 && up > -2.5, what + ": on the tile past the foot end, " + up);
                        assertEquals(1, lookX * toward[0] + lookZ * toward[1], 1e-6, what);
                    } else {
                        assertTrue(off > 0.8 && off < 1.5, what + ": on the tile beside it, " + off);
                        assertTrue(up > -1.5 && up < 0.5, what + ": beside the bed, " + up);
                        // It looks across the bed, and has the pillow on the hand its clip says.
                        assertTrue(lookX * x + lookZ * z < 0, what);
                        double left = lookZ * toward[0] - lookX * toward[1];
                        assertEquals(side == Side.PILLOW_LEFT ? 1 : -1, left, 1e-6, what);
                    }
                }
            }
        }
    }
}
