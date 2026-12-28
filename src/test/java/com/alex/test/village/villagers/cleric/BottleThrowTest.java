package com.alex.test.village.villagers.cleric;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BottleThrowTest {

    /** Flies one bottle at a patient walking (pvx, pvz) from (tx, tz); returns how far off it comes down. */
    private static double miss(double tx, double tz, double pvx, double pvz, int turnsAt, boolean bends) {
        double px = 0, py = 1.3, pz = 0, ty = 0.9;
        BottleThrow.Launch l = BottleThrow.aim(px, py, pz, tx, ty, tz, pvx, pvz);
        double vx = l.vx(), vy = l.vy(), vz = l.vz();
        for (int t = 1; t <= l.ticks(); t++) {
            px += vx; py += vy; pz += vz;
            vy -= BottleThrow.GRAVITY;
            if (t == turnsAt) { pvx = -pvx; pvz = -pvz; }
            tx += pvx; tz += pvz;
            if (bends) {
                BottleThrow.Velocity v = BottleThrow.steer(px, py, pz, vx, vy, vz, l.ticks() - t, tx, ty, tz, pvx, pvz);
                assertTrue(Math.sqrt(sq(v.x() - vx) + sq(v.y() - vy) + sq(v.z() - vz)) <= BottleThrow.MAX_BEND + 1e-9);
                vx = v.x(); vy = v.y(); vz = v.z();
            }
        }
        assertEquals(ty, py, 0.35, "comes down at chest height");
        return Math.hypot(tx - px, tz - pz);
    }

    private static double sq(double v) { return v * v; }

    @Test
    void landsExactlyOnSomebodyStandingStill() {
        for (double d = 1; d <= 14; d += 0.5) assertEquals(0.0, miss(d, 0, 0, 0, -1, false), 1e-6, d + " blocks");
    }

    @Test
    void reachesAGuardAtFullRunWhateverTheDirection() {
        double run = 0.345; // the fastest guard there is, blocks per tick
        for (int deg = 0; deg < 360; deg += 15) {
            double a = Math.toRadians(deg);
            double off = miss(12, 0, run * Math.cos(a), run * Math.sin(a), -1, true);
            assertTrue(off < 1.0, deg + " degrees: " + off);
        }
    }

    @Test
    void aGuardThatTurnsRoundIsStillInTheSplash() {
        // At a walk. A full-speed about-turn just after the throw is the miss that is left (4 in 100 in ThrowSim).
        assertTrue(miss(12, 0, 0, 0.2, 8, true) < 3.0);
        assertTrue(miss(12, 0, 0, 0.2, 8, false) > 3.0, "without the bend it misses, or the bend is for nothing");
    }

    @Test
    void anArcNotAStraightLine() {
        BottleThrow.Launch l = BottleThrow.aim(0, 1.3, 0, 14, 0.9, 0, 0, 0);
        double top = l.vy() * l.vy() / (2 * BottleThrow.GRAVITY);
        assertTrue(top > 3 && top < 7, "rises " + top);
        assertTrue(l.ticks() <= 30, "in the air " + l.ticks());
    }

    /** The ways round a roof or a tree: they come down in the same place, one under it, one over it. */
    @Test
    void theOtherArcsLandThereToo() {
        double[] tops = new double[BottleThrow.arcs().length];
        for (int i = 0; i < tops.length; i++) {
            BottleThrow.Launch l = BottleThrow.aim(0, 1.6, 0, 12, 0.15, 0, 0, 0, BottleThrow.arcs()[i]);
            double x = 0, y = 1.6, vy = l.vy();
            for (int t = 0; t < l.ticks(); t++) {
                x += l.vx();
                y += vy;
                vy -= BottleThrow.GRAVITY;
                tops[i] = Math.max(tops[i], y);
            }
            assertEquals(12, x, 1e-6);
            assertEquals(0.15, y, 1e-6);
        }
        assertTrue(tops[1] < 3.0, "flat: " + tops[1]);
        assertTrue(tops[0] > tops[1] + 1 && tops[0] < 6, "usual: " + tops[0]);
        assertTrue(tops[2] > 8.0, "over a house: " + tops[2]);
    }

    @Test
    void aThrowAtItsOwnFeetIsStillAThrow() {
        BottleThrow.Launch l = BottleThrow.aim(3, 1.3, 3, 3, 0.9, 3, 0, 0);
        assertEquals(BottleThrow.MIN_FLIGHT_TICKS, l.ticks());
        assertTrue(Double.isFinite(l.vx()) && Double.isFinite(l.vy()) && Double.isFinite(l.vz()));
    }
}
