package com.alex.test.village.raid;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RaidResultTest {

    @Test
    void cleanWinIsFlawless() {
        assertEquals(RaidResult.FLAWLESS, RaidResult.grade(true, 0, 0, 0, 12));
    }

    @Test
    void oneDeathIsStillAVictory() {
        assertEquals(RaidResult.VICTORY, RaidResult.grade(true, 1, 0, 0, 12));
        assertEquals(RaidResult.VICTORY, RaidResult.grade(true, 0, 1, 0, 12));
    }

    @Test
    void twoDeathsMakeACostlyWin() {
        assertEquals(RaidResult.COSTLY, RaidResult.grade(true, 2, 0, 0, 12));
        assertEquals(RaidResult.COSTLY, RaidResult.grade(true, 0, 3, 0, 12));
    }

    @Test
    void threeDeathsOrAQuarterOfTheVillageIsADefeat() {
        assertEquals(RaidResult.DEFEAT, RaidResult.grade(true, 3, 0, 0, 40));
        assertEquals(RaidResult.DEFEAT, RaidResult.grade(true, 1, 0, 0, 4));
    }

    @Test
    void aTakenVillagerIsADefeat() {
        assertEquals(RaidResult.DEFEAT, RaidResult.grade(true, 0, 0, 1, 12));
    }

    @Test
    void raidersGivingUpEmptyHandedIsAVictory() {
        assertEquals(RaidResult.VICTORY, RaidResult.grade(false, 0, 0, 0, 12));
    }

    @Test
    void raidersLeavingWithLootIsADefeat() {
        assertEquals(RaidResult.DEFEAT, RaidResult.grade(false, 0, 1, 0, 12));
    }

    @Test
    void oneFullBagGotAwayIsStillAVictory() {
        assertEquals(0, RaidResult.lossOf(0));
        assertEquals(1, RaidResult.lossOf(1));
        assertEquals(1, RaidResult.lossOf(ThiefMath.BAG_STACKS));
        assertEquals(7, RaidResult.lossOf(7));
        assertEquals(RaidResult.VICTORY, RaidResult.grade(true, 0, RaidResult.lossOf(6), 0, 12));
        assertEquals(RaidResult.COSTLY, RaidResult.grade(true, 0, RaidResult.lossOf(7), 0, 12));
        assertEquals(RaidResult.DEFEAT, RaidResult.grade(false, 0, RaidResult.lossOf(6), 0, 12));
        assertEquals(RaidResult.VICTORY, RaidOmenMath.grade(true, 0, RaidResult.lossOf(6), false));
        assertEquals(RaidResult.COSTLY, RaidOmenMath.grade(true, 0, RaidResult.lossOf(7), false));
    }

    @Test
    void rewardsFollowTheResult() {
        assertEquals(15, RaidResult.FLAWLESS.moodChange());
        assertEquals(-10, RaidResult.DEFEAT.moodChange());
        assertEquals(8, RaidResult.FLAWLESS.fameChange());
        assertEquals(-5, RaidResult.DEFEAT.fameChange());
        assertTrue(RaidResult.COSTLY.isWin());
        assertFalse(RaidResult.DEFEAT.isWin());
        assertEquals("Costly win", RaidResult.COSTLY.label());
    }
}
