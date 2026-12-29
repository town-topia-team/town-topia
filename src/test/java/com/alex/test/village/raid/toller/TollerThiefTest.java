package com.alex.test.village.raid.toller;

import com.alex.test.village.raid.ThiefMath;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The sums of the Toller's thief ({@link ThiefMath}). What he does in the world needs a game. */
class TollerThiefTest {

    @Test
    void hisBagIsSmallInASmallVillageAndGrowsWithTheStorage() {
        assertEquals(ThiefMath.BAG_STACKS, ThiefMath.tollerBag(0));
        assertEquals(ThiefMath.BAG_STACKS, ThiefMath.tollerBag(40));
        assertEquals(7, ThiefMath.tollerBag(41));
        assertEquals(30, ThiefMath.tollerBag(200));
        assertEquals(ThiefMath.TOLLER_BAG_MOST, ThiefMath.tollerBag(360));
        assertEquals(ThiefMath.TOLLER_BAG_MOST, ThiefMath.tollerBag(5000));
    }

    @Test
    void aBagIsFullAfterTenGrabsAtMost() {
        for (int piles = 0; piles < 2000; piles++) {
            int bag = ThiefMath.tollerBag(piles), grab = ThiefMath.tollerGrab(bag);
            assertTrue(grab >= 1 && grab * 10 >= bag, piles + " piles");
        }
        assertEquals(1, ThiefMath.tollerGrab(ThiefMath.BAG_STACKS));
        assertEquals(6, ThiefMath.tollerGrab(ThiefMath.TOLLER_BAG_MOST));
    }

    @Test
    void neverMoreThanIsStillOpen() {
        assertEquals(64, ThiefMath.fill(64, 1, 1000));
        assertEquals(9, ThiefMath.fill(64, 1, 9.6));
        assertEquals(10, ThiefMath.fill(64, 0.1, 1.0));
        // Unlike in other raids: one that is too dear stays.
        assertEquals(0, ThiefMath.fill(1, 500, 3));
        assertEquals(0, ThiefMath.fill(64, 0, 3));
        assertEquals(0, ThiefMath.fill(64, 1, 0));
        assertEquals(0, ThiefMath.fill(0, 1, 5));
    }

    /** Villages of every size, chests of 27 piles, the richest chest first and in it the dearest pile, as he does it. */
    @Test
    void inTwoTripsHeReachesHisShareAndNeverPassesIt() {
        Random rng = new Random(12);
        for (int village = 0; village < 400; village++) {
            int chests = 1 + rng.nextInt(24);
            double[][] each = new double[chests][27];
            int[][] count = new int[chests][27];
            double all = 0;
            for (int c = 0; c < chests; c++) {
                for (int s = 0; s < 27; s++) {
                    each[c][s] = 0.02 + rng.nextDouble() * rng.nextDouble() * 0.5;
                    count[c][s] = 1 + rng.nextInt(64);
                    all += each[c][s] * count[c][s];
                }
            }
            double cap = ThiefMath.TOLLER_SHARE * all, took = 0;
            int room = 2 * ThiefMath.tollerBag(chests * 27);
            while (room > 0) {
                int chest = -1, slot = -1;
                double richest = 0;
                for (int c = 0; c < chests; c++) {
                    double worth = 0;
                    for (int s = 0; s < 27; s++) worth += each[c][s] * ThiefMath.fill(count[c][s], each[c][s], cap - took);
                    if (worth > richest) {
                        richest = worth;
                        chest = c;
                    }
                }
                if (chest < 0) break;
                double most = 0;
                for (int s = 0; s < 27; s++) {
                    double worth = each[chest][s] * ThiefMath.fill(count[chest][s], each[chest][s], cap - took);
                    if (worth > most) {
                        most = worth;
                        slot = s;
                    }
                }
                took += most;
                count[chest][slot] -= ThiefMath.fill(count[chest][slot], each[chest][slot], cap - took + most);
                room--;
            }
            assertTrue(took <= cap + 1.0e-3, "took " + took + " of " + cap);
            assertTrue(took >= 0.95 * cap, chests + " chests: took " + took + " of " + cap + ", left " + Arrays.stream(count).mapToInt(c -> c.length).sum());
        }
    }

    @Test
    void hisPatienceEndsOnlyWhenHeGetsNoNearer() {
        ThiefMath.Patience walks = new ThiefMath.Patience(100);
        for (int tick = 0; tick < 2000; tick++) assertFalse(walks.isOut(400 - tick * 0.2, true), "tick " + tick);
        ThiefMath.Patience known = new ThiefMath.Patience(100), lost = new ThiefMath.Patience(100);
        assertFalse(known.isOut(50, true));
        assertFalse(lost.isOut(50, false));
        int onWay = 0, off = 0;
        while (!known.isOut(50, true)) onWay++;
        while (!lost.isOut(49, false)) off++;
        assertEquals(100, onWay);
        assertEquals(25, off);
    }
}
