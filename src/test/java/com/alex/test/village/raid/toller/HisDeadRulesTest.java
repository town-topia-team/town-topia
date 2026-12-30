package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class HisDeadRulesTest {

    private static final int CHILD = 3;

    private static double[] spot(long seed, int one, int tried) {
        double turn = Math.toRadians(HisDeadRules.angle(seed, one, tried)), far = HisDeadRules.radius(seed, one, tried);
        return new double[] {Math.cos(turn) * far, Math.sin(turn) * far};
    }

    @Test
    void thereIsOneForEveryTollUntilHeHasWon() {
        assertEquals(ThirdRules.TOLLS_TO_WIN, HisDeadRules.COUNT);
    }

    @Test
    void everybodyComesOnceAndTheChildEarly() {
        boolean differ = false;
        for (long seed = 0; seed < 500; seed++) {
            int[] who = HisDeadRules.people(seed, CHILD), sorted = who.clone();
            Arrays.sort(sorted);
            for (int i = 0; i < sorted.length; i++) assertEquals(i, sorted[i]);
            assertTrue(who[1] == CHILD || who[2] == CHILD || who[3] == CHILD);
            assertArrayEquals(who, HisDeadRules.people(seed, CHILD));
            differ |= who[0] != HisDeadRules.people(seed + 1, CHILD)[0];
        }
        assertTrue(differ);
    }

    /** Whatever place each of them ends up with, nobody stands in another. */
    @Test
    void theRingIsWideEnoughForAll() {
        for (long seed = 0; seed < 300; seed++) for (int one = 0; one < HisDeadRules.COUNT; one++) for (int tried = 0; tried < HisDeadRules.tries(); tried++) {
            double far = HisDeadRules.radius(seed, one, tried);
            if (tried < 9) assertTrue(far >= HisDeadRules.NEAR && far <= HisDeadRules.FAR);
            else assertTrue(far >= HisDeadRules.NEAREST && far <= HisDeadRules.FARTHEST);
            double[] a = spot(seed, one, tried);
            for (int other = 0; other < one; other++) for (int its = 0; its < HisDeadRules.tries(); its++) {
                double[] b = spot(seed, other, its);
                assertTrue(Math.hypot(a[0] - b[0], a[1] - b[1]) > 0.55, seed + ": " + one + " and " + other);
            }
        }
    }

    @Test
    void theyDoNotComeRoundTheRingInARow() {
        for (long seed = 0; seed < 100; seed++) for (int one = 1; one < HisDeadRules.COUNT; one++) {
            assertTrue(Math.abs(HisDeadRules.between((float) HisDeadRules.angle(seed, one - 1, 0), (float) HisDeadRules.angle(seed, one, 0))) > 60);
        }
    }

    @Test
    void itRisesSlowlyAndStandsStill() {
        assertEquals(HisDeadRules.DEEP, HisDeadRules.under(0), 1e-9);
        assertEquals(0, HisDeadRules.under(HisDeadRules.RISES), 1e-9);
        assertEquals(0, HisDeadRules.under(10_000), 1e-9);
        for (int age = 0; age < HisDeadRules.RISES; age++) {
            double by = HisDeadRules.under(age) - HisDeadRules.under(age + 1);
            assertTrue(by >= 0 && by < 0.06);
        }
        assertEquals(0, HisDeadRules.comes(0), 1e-9);
        assertEquals(1, HisDeadRules.comes(HisDeadRules.RISES), 1e-9);
        assertEquals(1, HisDeadRules.hangs(0), 1e-9);
        assertEquals(0, HisDeadRules.hangs(2 * HisDeadRules.RISES), 1e-9);
        // The next toll finds the last one standing.
        assertTrue(HisDeadRules.LATE + HisDeadRules.RISES < ThirdRules.ROUND * ThirdRules.BEAT);
    }

    /** From the burst at tick 48 to about tick 110, and still on the screen while the bow is seen. */
    @Test
    void theyBowAndThenTheyAreGone() {
        assertEquals(110, TollerClip.BURSTS + HisDeadRules.GONE);
        assertTrue(TollerClip.BURSTS + HisDeadRules.GONE <= TollerClip.THIRD_SHATTER.ticks());
        assertEquals(1, HisDeadRules.bow(HisDeadRules.BOWED), 1e-9);
        assertEquals(1, HisDeadRules.stays(HisDeadRules.BOWED), 1e-9);
        assertEquals(0, HisDeadRules.lift(HisDeadRules.BOWED), 1e-9);
        assertEquals(0, HisDeadRules.stays(HisDeadRules.GONE), 1e-9);
        assertEquals(HisDeadRules.LIFTS, HisDeadRules.lift(HisDeadRules.GONE), 1e-9);
        assertEquals(0, HisDeadRules.fades(HisDeadRules.FADES), 1e-9);
        for (int t = 0; t < HisDeadRules.GONE; t++) {
            assertTrue(HisDeadRules.stays(t + 1) <= HisDeadRules.stays(t));
            assertTrue(HisDeadRules.lift(t + 1) >= HisDeadRules.lift(t));
        }
    }

    @Test
    void theySinkNoDeeperThanTheyCame() {
        assertEquals(0, HisDeadRules.sunk(0), 1e-9);
        assertEquals(HisDeadRules.DEEP, HisDeadRules.sunk(HisDeadRules.SINKS), 1e-9);
    }

    @Test
    void nowAndThenOneLooksRound() {
        int looks = 0, all = 200 * HisDeadRules.GLANCE_EVERY;
        boolean[] seen = new boolean[6];
        for (int t = 0; t < all; t++) {
            int who = HisDeadRules.glances(7, t, 6);
            assertTrue(who >= -1 && who < 6);
            if (who < 0) continue;
            looks++;
            seen[who] = true;
            // The same one for as long as it lasts.
            if (t % HisDeadRules.GLANCE_EVERY > 0) assertEquals(who, HisDeadRules.glances(7, t - 1, 6));
        }
        assertTrue(looks > all / 5 && looks < all / 2);
        for (boolean one : seen) assertTrue(one);
        assertEquals(-1, HisDeadRules.glances(7, 3, 0));
    }

    @Test
    void headsTurnTheShortWayAndNeverJump() {
        assertEquals(20, HisDeadRules.between(170, -170), 1e-4);
        assertEquals(-20, HisDeadRules.between(-170, 170), 1e-4);
        float now = 170;
        for (int t = 0; t < 200; t++) {
            float next = HisDeadRules.turn(now, -100, 3);
            assertTrue(Math.abs(next - now) <= 3.001F);
            now = next;
        }
        assertEquals(0, HisDeadRules.between(now, -100), 0.5);
        assertEquals(0, HisDeadRules.over(50, 62));
        assertEquals(18, HisDeadRules.over(80, 62));
        assertEquals(-18, HisDeadRules.over(-80, 62));
    }
}
