package com.alex.test.village.villagers.farmer;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pods on a trunk at (0, 0) and on another one at (30, 0). */
class PodVisitsTest {
    private static final int QUIET = PlayerVisits.QUIET_TICKS;

    private final PodVisits visits = new PodVisits();
    /** What lies on a pod's spot now: nothing in here means empty. */
    private final Map<Long, PodVisits.Now> world = new HashMap<>();

    private static long spot(int x, int y, int z) {
        return FarmSoilMemory.key(x, y, z);
    }

    private Set<Long> judge(long now) {
        return visits.judge(spot -> world.getOrDefault(spot, PodVisits.Now.EMPTY), now, false);
    }

    @Test
    void aYoungPodPulledOffIsNotWanted() {
        visits.pulled(spot(1, 64, 0), false, 1_000);
        assertEquals(Set.of(spot(1, 64, 0)), judge(1_000 + QUIET));
        assertTrue(visits.isEmpty());
    }

    @Test
    void ripePodsAreAHarvestAlsoWithAYoungOneAmongThem() {
        visits.pulled(spot(1, 64, 0), true, 1_000);
        visits.pulled(spot(-1, 65, 0), true, 1_010);
        visits.pulled(spot(0, 66, 1), false, 1_020);
        assertTrue(judge(1_020 + QUIET).isEmpty());
        assertTrue(visits.isEmpty());
    }

    @Test
    void mostlyYoungMeansAllOfThem() {
        visits.pulled(spot(1, 64, 0), true, 1_000);
        visits.pulled(spot(-1, 65, 0), false, 1_010);
        visits.pulled(spot(0, 66, 1), false, 1_020);
        assertEquals(3, judge(1_020 + QUIET).size());
    }

    @Test
    void nothingIsDecidedAndNothingPlantedWhileThePlayerIsBusy() {
        visits.pulled(spot(1, 64, 0), false, 1_000);
        visits.pulled(spot(1, 66, 0), false, 1_000 + QUIET - 1);
        assertTrue(judge(1_000 + QUIET).isEmpty());
        assertTrue(visits.holds(spot(1, 64, 0)));
        assertEquals(2, judge(1_000 + 2 * QUIET).size());
        assertFalse(visits.holds(spot(1, 64, 0)));
    }

    @Test
    void aPodPutBackStays() {
        visits.pulled(spot(1, 64, 0), false, 1_000);
        world.put(spot(1, 64, 0), PodVisits.Now.POD);
        assertTrue(judge(1_000 + QUIET).isEmpty());
    }

    @Test
    void anotherTreeIsAnotherVisit() {
        visits.pulled(spot(1, 64, 0), true, 1_000);
        visits.pulled(spot(0, 64, 1), true, 1_000);
        visits.pulled(spot(31, 64, 0), false, 1_000);
        assertEquals(Set.of(spot(31, 64, 0)), judge(1_000 + QUIET));
    }

    @Test
    void whatCannotBeSeenIsNotJudgedUntilTheGameEnds() {
        visits.pulled(spot(1, 64, 0), false, 1_000);
        world.put(spot(1, 64, 0), PodVisits.Now.UNKNOWN);
        assertTrue(judge(1_000 + 10 * QUIET).isEmpty());
        assertFalse(visits.isEmpty());
        assertTrue(visits.judge(spot -> PodVisits.Now.UNKNOWN, 2_000, true).isEmpty());
        assertTrue(visits.isEmpty());
    }

    @Test
    void theGameEndingJudgesAtOnce() {
        visits.pulled(spot(1, 64, 0), false, 1_000);
        assertEquals(1, visits.judge(spot -> PodVisits.Now.EMPTY, 1_001, true).size());
    }

    @Test
    void aPodPutBackAndPulledOffAgainCountsAsItWasFirst() {
        visits.pulled(spot(1, 64, 0), true, 1_000);
        visits.pulled(spot(1, 64, 0), false, 1_100);
        assertTrue(judge(1_100 + QUIET).isEmpty());
    }
}
