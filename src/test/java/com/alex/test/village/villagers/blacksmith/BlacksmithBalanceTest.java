package com.alex.test.village.villagers.blacksmith;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BlacksmithBalanceTest {

    /** Busy days at the forge, learning at 1x, to reach {@code level}. */
    private static double daysTo(int level) {
        return BlacksmithBalance.experienceForLevel(level)
                / (BlacksmithBalance.EXPERIENCE_PER_POINT * BlacksmithBalance.FULL_DAY_POINTS);
    }

    @Test
    void levelOneHundredTakesEightyBusyDays() {
        assertEquals(80.0, daysTo(100), 0.01);
    }

    @Test
    void twoIronToolsOrOneDiamondToolIsAFullDay() {
        assertEquals(BlacksmithBalance.FULL_DAY_POINTS, 2 * BlacksmithBalance.craftPoints(ForgeOrderBook.TIER_IRON), 0.001);
        assertEquals(BlacksmithBalance.FULL_DAY_POINTS, BlacksmithBalance.craftPoints(ForgeOrderBook.TIER_DIAMOND), 0.001);
    }
}
