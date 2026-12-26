package com.alex.test.client;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SightLineTest {

    /** A wall one block thick at x = 5, with a doorway at z = 0, y 0 and 1. */
    private static final SightLine.Solid WALL = (x, y, z) -> x == 5 && !(z == 0 && (y == 0 || y == 1));

    @Test
    void aWallStopsTheLineAndADoorwayDoesNot() {
        assertFalse(SightLine.free(8.5, 1.5, 3.5, 0.5, 1.5, 3.5, WALL));
        assertTrue(SightLine.free(8.5, 1.5, 0.5, 0.5, 1.5, 0.5, WALL));
        assertFalse(SightLine.free(8.5, 1.5, 0.5, 0.5, 1.5, 6.5, WALL));
        assertTrue(SightLine.free(4.9, 1.5, 3.5, 0.5, 1.5, 3.5, WALL), "in front of the wall");
    }

    @Test
    void straightAlongEachWayAndBelowZero() {
        SightLine.Solid one = (x, y, z) -> x == -3 && y == -2 && z == -4;
        assertFalse(SightLine.free(-5.5, -1.5, -3.5, 2.5, -1.5, -3.5, one));
        assertFalse(SightLine.free(-2.5, -6.5, -3.5, -2.5, 3.5, -3.5, one));
        assertFalse(SightLine.free(-2.5, -1.5, 4.5, -2.5, -1.5, -8.5, one));
        assertTrue(SightLine.free(-5.5, -0.5, -3.5, 2.5, -0.5, -3.5, one));
    }

    @Test
    void ownBlockCountsAndTheEyesDoesNot() {
        assertFalse(SightLine.free(5.5, 3.5, 3.5, 0.5, 3.5, 3.5, WALL));
        assertTrue(SightLine.free(3.5, 3.5, 3.5, 5.5, 3.5, 3.5, WALL));
        assertTrue(SightLine.free(5.2, 3.5, 3.5, 5.6, 3.5, 3.5, WALL), "both in one block");
    }

    /** Against a slow check in tiny steps: every block the line crosses by more than a sliver is looked at, no other. */
    @Test
    void walksTheSameBlocksAsTinySteps() {
        Random random = new Random(7);
        for (int i = 0; i < 3000; i++) {
            double[] a = new double[6];
            for (int k = 0; k < 6; k++) a[k] = random.nextDouble() * 16 - 8;
            long salt = random.nextLong();
            SightLine.Solid some = (x, y, z) -> Math.floorMod((x * 73856093L ^ y * 19349663L ^ z * 83492791L) + salt, 23) == 0;
            boolean hit = false, sliver = false;
            int ex = SightLine.floor(a[3]), ey = SightLine.floor(a[4]), ez = SightLine.floor(a[5]);
            int px = 0, py = 0, pz = 0, inside = 0, steps = 20_000;
            for (int s = 0; s <= steps; s++) {
                double t = s / (double) steps;
                int x = SightLine.floor(a[0] + (a[3] - a[0]) * t), y = SightLine.floor(a[1] + (a[4] - a[1]) * t),
                        z = SightLine.floor(a[2] + (a[5] - a[2]) * t);
                if (s > 0 && (x != px || y != py || z != pz)) {
                    if (Math.abs(x - px) + Math.abs(y - py) + Math.abs(z - pz) > 1 || inside < 3) sliver = true;
                    inside = 0;
                }
                inside++;
                px = x;
                py = y;
                pz = z;
                if (!(x == ex && y == ey && z == ez) && some.at(x, y, z)) hit = true;
            }
            if (!sliver) assertEquals(!hit, SightLine.free(a[0], a[1], a[2], a[3], a[4], a[5], some), "line " + i);
        }
    }
}
