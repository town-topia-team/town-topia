package com.alex.test.village.villagers.builder;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BuilderBalanceTest {

    @Test
    void everyLevelCostsMoreThanTheLast() {
        assertEquals(0f, BuilderBalance.experienceForLevel(1));
        float last = 0f;
        for (int level = 2; level <= BuilderBalance.MAX_LEVEL; level++) {
            float step = BuilderBalance.experienceForLevel(level) - BuilderBalance.experienceForLevel(level - 1);
            assertTrue(step > last, "level " + level);
            last = step;
        }
    }

    @Test
    void eightyFullDaysReachTheTop() {
        float day = BuilderBalance.FULL_DAY_BLOCKS * BuilderBalance.EXPERIENCE_PER_BLOCK;
        assertEquals(BuilderBalance.experienceForLevel(100), day * BuilderBalance.DAYS_TO_MAX, 0.5f);
    }

    @Test
    void handsGetQuickerAndLoadsBigger() {
        assertEquals(20, BuilderBalance.blockTicks(1));
        assertEquals(12, BuilderBalance.blockTicks(100));
        assertEquals(64, BuilderBalance.carry(1));
        assertEquals(192, BuilderBalance.carry(100));
        for (int level = 2; level <= 100; level++) {
            assertTrue(BuilderBalance.blockTicks(level) <= BuilderBalance.blockTicks(level - 1), "level " + level);
            assertTrue(BuilderBalance.carry(level) >= BuilderBalance.carry(level - 1), "level " + level);
        }
    }

    @Test
    void twiceTheKindsComeAlongNearTheTop() {
        assertEquals(4, BuilderBalance.kindsPerTrip(1));
        assertEquals(4, BuilderBalance.kindsPerTrip(BuilderBalance.BOTH_HANDS_LEVEL - 1));
        assertEquals(8, BuilderBalance.kindsPerTrip(BuilderBalance.BOTH_HANDS_LEVEL));
        assertEquals(8, BuilderBalance.kindsPerTrip(100));
    }

    @Test
    void outOfRangeLevelsAreHeldAtTheEnds() {
        assertEquals(BuilderBalance.experienceForLevel(1), BuilderBalance.experienceForLevel(-5));
        assertEquals(BuilderBalance.experienceForLevel(100), BuilderBalance.experienceForLevel(400));
        assertEquals(20, BuilderBalance.blockTicks(0));
        assertEquals(192, BuilderBalance.carry(400));
    }
}
