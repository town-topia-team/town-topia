package com.alex.test.village.golem.copper.errand;

import com.alex.test.village.golem.copper.errand.HaulRules.Belongs;
import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

class HaulRulesTest {

    @Test
    void onlyARoomOverHalfFullGives() {
        assertFalse(HaulRules.gives(27, 54));
        assertTrue(HaulRules.gives(28, 54));
        assertFalse(HaulRules.gives(0, 0));
    }

    @Test
    void theMainRoomKeepsATenth() {
        assertTrue(HaulRules.hasRoom(89, 100));
        assertFalse(HaulRules.hasRoom(90, 100));
        assertFalse(HaulRules.hasRoom(0, 0));
    }

    @Test
    void aStackStaysAndSmallTripsAreNotMade() {
        assertEquals(64, HaulRules.goes(640, 64, 640));
        assertEquals(0, HaulRules.goes(64, 64, 64));
        assertEquals(0, HaulRules.goes(79, 64, 79));
        assertEquals(16, HaulRules.goes(80, 64, 80));
        assertEquals(0, HaulRules.goes(640, 64, 0));
        assertEquals(0, HaulRules.goes(640, 64, -5));
        assertEquals(1, HaulRules.goes(2, 1, 2));
        assertEquals(0, HaulRules.goes(1, 1, 1));
        SplittableRandom dice = new SplittableRandom(4);
        for (int i = 0; i < 100_000; i++) {
            int stack = new int[]{1, 16, 64}[dice.nextInt(3)], in = dice.nextInt(1000), free = dice.nextInt(-50, 1000);
            int goes = HaulRules.goes(in, stack, free);
            assertTrue(goes >= 0 && goes <= stack);
            if (goes > 0) assertTrue(in - goes >= stack && goes <= free);
        }
    }

    @Test
    void whatThePlayerSetDecides() {
        // named, by name, nothing, anything, accepts, changes
        assertEquals(Belongs.NAMED, HaulRules.belongs(true, true, false, true, true, false));
        assertEquals(Belongs.WRONG, HaulRules.belongs(true, false, false, true, false, false));
        assertEquals(Belongs.NAMED, HaulRules.belongs(true, true, true, false, true, false), "a frame counts before the categories");
        assertEquals(Belongs.OWN, HaulRules.belongs(false, false, true, false, false, false));
        assertEquals(Belongs.FREE, HaulRules.belongs(false, false, false, true, true, false));
        assertEquals(Belongs.WRONG, HaulRules.belongs(false, false, false, true, false, false), "Anything, but this is kept out");
        assertEquals(Belongs.CATEGORY, HaulRules.belongs(false, false, false, false, true, false));
        assertEquals(Belongs.WRONG, HaulRules.belongs(false, false, false, false, false, false));
        assertEquals(Belongs.OWN, HaulRules.belongs(true, true, false, true, true, true), "an upgrade works on it");
    }

    @Test
    void lockedAndNamedStayAndWrongGoesFirst() {
        for (Belongs belongs : Belongs.values()) for (boolean spills : new boolean[]{false, true}) assertEquals(0, HaulRules.rank(belongs, true, spills));
        assertEquals(0, HaulRules.rank(Belongs.OWN, false, true));
        assertEquals(0, HaulRules.rank(Belongs.NAMED, false, true));
        assertEquals(0, HaulRules.rank(Belongs.CATEGORY, false, false));
        assertTrue(HaulRules.rank(Belongs.CATEGORY, false, true) > 0);
        assertTrue(HaulRules.rank(Belongs.WRONG, false, false) > HaulRules.rank(Belongs.FREE, false, false));
        assertTrue(HaulRules.rank(Belongs.FREE, false, false) > 0);
    }

    @Test
    void aFullCategoryChestGoesDownToHalf() {
        boolean spills = false;
        int in = 20, trips = 0;
        assertFalse(HaulRules.spills(false, 20 / 27.0));
        for (in = 21; spills = HaulRules.spills(spills, in / 27.0); in--) trips++;
        assertEquals(13, in);
        assertEquals(8, trips);
        assertFalse(HaulRules.spills(false, in / 27.0));
    }

    @Test
    void aTripBringsWhatIsInThatChest() {
        assertEquals(64, HaulRules.fromOneChest(64, 200, 64));
        assertEquals(20, HaulRules.fromOneChest(64, 20, 64));
        assertEquals(0, HaulRules.fromOneChest(64, 15, 64), "a few pieces are no trip");
        assertEquals(0, HaulRules.fromOneChest(0, 64, 64));
        assertEquals(1, HaulRules.fromOneChest(1, 3, 1));
        assertTrue(HaulRules.TAKES_TO + 6 / 27.0 < 0.75, "six loads at once do not make it spill");
    }

    @Test
    void nobodyWaitsLongerThanTheirOwnWayTakes() {
        assertTrue(HaulRules.isWorthWaiting(30, 0.25, 40, 0.163, 400));
        assertFalse(HaulRules.isWorthWaiting(30, 0.25, 3, 0.163, 400));
        assertFalse(HaulRules.isWorthWaiting(200, 0.25, 300, 0.163, 400));
        assertFalse(HaulRules.isWorthWaiting(1, 0, 300, 0.163, 400));
    }
}
