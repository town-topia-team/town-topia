package com.alex.test.village.golem.day;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TugPullTest {

    @Test
    void theRopeMovesOnlyInHeavesNeverFastAndEndsWithTheWinner() {
        for (long seed = 0; seed < 4000; seed++) {
            boolean win = seed % 2 == 0;
            TugPull pull = new TugPull(seed, 4 + (int) (seed % 3), win);
            double before = 0;
            for (int t = 0; t <= pull.end() + 100; t++) {
                double now = pull.at(t);
                assertTrue(Math.abs(now - before) <= 0.05, "seed " + seed + " tick " + t + ": " + (now - before));
                int into = (t - TugPull.TAKE - 1) % TugPull.ROUND;
                boolean heaving = t > TugPull.TAKE && t <= pull.end() && (into >= 18 && into < 36 || into >= 66 && into < 84);
                if (!heaving) assertEquals(before, now, 1e-9, "seed " + seed + " tick " + t);
                assertTrue(Math.abs(now) <= TugPull.WON + 1e-9);
                if (t < pull.end() - TugPull.ROUND) assertTrue(Math.abs(now) <= TugPull.WANDERS + 1e-9, "seed " + seed + " tick " + t + " at " + now);
                before = now;
            }
            assertEquals(win ? TugPull.WON : -TugPull.WON, before, 1e-6, "seed " + seed);
        }
    }

    @Test
    void someSlipNowAndThenNeverTwiceRunning() {
        int slipped = 0, rounds = 0;
        for (long seed = 0; seed < 2000; seed++) {
            TugPull pull = new TugPull(seed, 5, false);
            assertTrue(pull.rounds >= TugPull.FEWEST_ROUNDS && pull.rounds <= TugPull.MOST_ROUNDS);
            assertEquals(-1, pull.slips(0));
            assertEquals(-1, pull.slips(pull.rounds - 1));
            for (int r = 1; r < pull.rounds; r++) {
                rounds++;
                if (pull.slips(r) < 0) continue;
                slipped++;
                assertNotEquals(pull.slips(r - 1), pull.slips(r));
                assertTrue(pull.slips(r) < 5);
            }
        }
        double share = slipped / (double) rounds;
        assertTrue(share > 0.2 && share < 0.45, "share " + share);
    }

    @Test
    void whoWinsAsOftenAsItShould() {
        java.util.Random dice = new java.util.Random(4);
        int four = 0, six = 0;
        for (int i = 0; i < 40000; i++) {
            if (TugPull.villagersWin(4, dice.nextDouble())) four++;
            if (TugPull.villagersWin(6, dice.nextDouble())) six++;
        }
        assertEquals(0.25, four / 40000.0, 0.01);
        assertEquals(0.5, six / 40000.0, 0.01);
    }

    @Test
    void theRopeComesUpWithTheHandsAndFallsWhenLetGo() {
        assertEquals(1.2 / 16, TugPull.high(0, -1), 1e-9);
        assertEquals(1.2 / 16, TugPull.high(16, -1), 1e-9);
        assertEquals(14 / 16.0, TugPull.high(30, -1), 1e-9);
        assertEquals(14 / 16.0, TugPull.high(900, 0), 1e-9);
        assertEquals(1 / 16.0, TugPull.high(900, 7), 1e-9);
        for (int t = 0; t < 60; t++) assertTrue(TugPull.high(t + 1, -1) >= TugPull.high(t, -1));
    }
}
