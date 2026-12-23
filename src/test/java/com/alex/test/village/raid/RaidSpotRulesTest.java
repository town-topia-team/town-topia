package com.alex.test.village.raid;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which walkable ground a raid comes from: the edge of the running world, a fair walk, the warned side. */
class RaidSpotRulesTest {

    /** Simulation distance 12: nomads use 2 chunks spare, so 10 at most and 9 or 10 is the edge. */
    private static final int MOST = 10;

    private static int rank(boolean fair, int ring, boolean mapEdge, double off) {
        return RaidSpotRules.rank(fair, true, ring, MOST, mapEdge, off);
    }

    @Test
    void theEdgeOfTheRunningWorldBeatsEverythingNearer() {
        assertTrue(rank(true, 9, false, Math.PI) > rank(true, 8, false, 0));
        assertTrue(rank(true, 8, false, Math.PI) > rank(true, 5, false, 0));
        assertEquals(rank(true, 9, false, 0), rank(true, 10, false, 0), "both outermost rings are the edge");
    }

    @Test
    void whereTheVillageMapEndsFirstItsOwnEdgeCounts() {
        assertEquals(rank(true, 9, false, 0), rank(true, 7, true, 0));
        assertTrue(rank(true, 6, false, 3) > rank(true, 4, true, 0), "not with a player standing right there");
    }

    @Test
    void atTheEdgeTheWarnedSideComesFirst() {
        assertTrue(rank(true, 9, false, 0.2) > rank(true, 9, false, 1.2));
        assertTrue(rank(true, 9, false, 1.2) > rank(true, 9, false, 3.0));
        assertEquals(rank(true, 9, false, 0.3), rank(true, 9, false, 2 * Math.PI - 0.3), "angles wrap");
    }

    @Test
    void aFairWalkNearerInBeatsAHugeDetourAtTheEdge() {
        assertTrue(rank(true, 5, false, Math.PI) > rank(false, 9, false, 0));
    }


    @Test
    void neverAmongTheHousesWhileThereIsGroundOutside() {
        assertTrue(RaidSpotRules.rank(true, true, 4, MOST, false, 3)
                > RaidSpotRules.rank(true, false, 10, MOST, true, 0));
        assertTrue(RaidSpotRules.rank(true, false, 4, MOST, false, 3)
                > RaidSpotRules.rank(false, true, 10, MOST, true, 0), "but a walk of 300 blocks is worse still");
    }

    @Test
    void aSideIsOnlyALastWord() {
        int tier = RaidSpotRules.tier(rank(true, 9, false, 0));
        assertEquals(tier, RaidSpotRules.tier(rank(true, 9, false, 3)));
        assertTrue(tier > RaidSpotRules.tier(rank(true, 8, false, 0)));
    }

    @Test
    void fairWalks() {
        assertTrue(RaidSpotRules.fairWalk(110, 100, 0), "straight in");
        assertTrue(RaidSpotRules.fairWalk(200, 100, 100), "200 tiles slantwise are 141 blocks");
        assertFalse(RaidSpotRules.fairWalk(170, 160, 0), "too far");
        assertFalse(RaidSpotRules.fairWalk(120, 20, 10), "120 tiles for a door 30 off: round a river");
        assertTrue(RaidSpotRules.fairWalk(40, 20, 5), "a short way round a house");
        assertTrue(RaidSpotRules.fairWalk(0, 0, 0));
    }
}
