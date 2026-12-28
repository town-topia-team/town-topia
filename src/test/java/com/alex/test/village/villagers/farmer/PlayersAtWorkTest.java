package com.alex.test.village.villagers.farmer;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayersAtWorkTest {
    private final PlayersAtWork work = new PlayersAtWork();

    private static long spot(int x, int z) {
        return FarmSoilMemory.key(x, 64, z);
    }

    @Test
    void theFarmerKeepsAwayOnlyWhereThePlayerIsBusy() {
        work.touched(spot(0, 0), 100);
        assertTrue(work.isBusy(spot(8, -8)));
        assertFalse(work.isBusy(spot(16, 0)));
    }

    @Test
    void twentySecondsAfterTheLastTouchThePlaceIsFree() {
        work.touched(spot(0, 0), 100);
        work.touched(spot(1, 0), 300);
        assertFalse(work.letGo(500));
        assertTrue(work.isBusy(spot(0, 0)));
        assertTrue(work.letGo(700));
        assertFalse(work.isBusy(spot(0, 0)));
        assertFalse(work.letGo(701));
    }

    @Test
    void workingOnAlongTheFieldIsOneVisit() {
        long visit = work.touched(spot(0, 0), 100);
        for (int x = 1; x < 60; x++) assertEquals(visit, work.touched(spot(x, 0), 100 + 50 * x));
    }

    @Test
    void comingBackLaterIsANewVisit() {
        assertEquals(100, work.touched(spot(0, 0), 100));
        work.letGo(900);
        assertEquals(900, work.touched(spot(0, 0), 900));
        assertEquals(1_300, work.touched(spot(0, 0), 1_300));
    }

    @Test
    void theEndOfAVisitIsItsLastTouch() {
        long visit = work.touched(spot(0, 0), 100);
        work.touched(spot(3, 0), 350);
        assertEquals(350, work.lastTouch(visit));
        assertEquals(77, work.lastTouch(77));
    }

    @Test
    void theOtherEndOfTheVillageIsAnotherVisit() {
        work.touched(spot(0, 0), 100);
        assertEquals(200, work.touched(spot(100, 0), 200));
    }
}
