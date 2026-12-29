package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TollerDefenceTest {

    @Test
    void moreDefendersMoreChanceUpToFour() {
        assertEquals(0, TollerDefence.chance(0));
        assertEquals(1 / 6F, TollerDefence.chance(1));
        assertEquals(0.27F, TollerDefence.chance(4));
        assertEquals(0.27F, TollerDefence.chance(30));
        for (int n = 1; n < 6; n++) assertTrue(TollerDefence.chance(n) >= TollerDefence.chance(n - 1));
        assertFalse(TollerDefence.strikesTrue(0, 0));
    }

    /** Eleven tolls, four notes to win. */
    private static double won(int defenders) {
        Random random = new Random(9);
        int won = 0;
        for (int raid = 0; raid < 40000; raid++) {
            int notes = 0;
            for (int toll = 0; toll < 11; toll++) if (TollerDefence.strikesTrue(defenders, random.nextFloat())) notes++;
            if (notes >= 4) won++;
        }
        return won / 40000.0;
    }

    @Test
    void guardsAloneSeldomWin() {
        assertEquals(0.09, won(1), 0.02);
        assertEquals(0.34, won(4), 0.02);
    }

    @Test
    void theRingLeavesHisWayFree() {
        Set<Float> places = new HashSet<>();
        for (int i = 0; i < TollerDefence.RING_MOST; i++) {
            float way = TollerDefence.placeInRing(i);
            assertTrue(places.add(way), "two on one place");
            assertTrue(Math.abs(way) >= 45, "in his way");
        }
    }

    @Test
    void theBadlyHurtBackOut() {
        assertTrue(TollerDefence.isFit(20, 20));
        assertFalse(TollerDefence.isFit(6, 20));
        assertFalse(TollerDefence.isFit(0, 0));
    }
}
