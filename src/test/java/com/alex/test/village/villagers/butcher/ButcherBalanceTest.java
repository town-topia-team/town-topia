package com.alex.test.village.villagers.butcher;

import com.alex.test.village.stats.VillagerSkills;
import com.alex.test.village.villagers.core.Profession;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ButcherBalanceTest {

    /** Full days of kills, learning at 1x, to reach {@code level}. */
    private static double daysTo(int level) {
        return ButcherBalance.experienceForLevel(level)
                / (ButcherBalance.EXPERIENCE_PER_KILL * ButcherBalance.FULL_DAY_KILLS);
    }

    @Test
    void levelOneHundredTakesEightyFullDays() {
        assertEquals(80.0, daysTo(100), 0.01);
        assertEquals(12.6, daysTo(ButcherBalance.SKINNER_LEVEL), 0.5);
        assertEquals(30.4, daysTo(ButcherBalance.CLEAN_KILL_LEVEL), 0.5);
        assertEquals(52.9, daysTo(ButcherBalance.PRIME_CUTS_LEVEL), 0.5);
    }

    @Test
    void curveRisesEveryLevel() {
        for (int level = 2; level <= ButcherBalance.MAX_LEVEL; level++) {
            assertTrue(ButcherBalance.experienceForLevel(level) > ButcherBalance.experienceForLevel(level - 1));
        }
    }

    @Test
    void effectsStartAtNothingAndPeakAtOneHundred() {
        assertEquals(0.0, ButcherBalance.extraMeatChance(1));
        assertEquals(0.0, ButcherBalance.extraHideChance(1));
        assertEquals(0.5, ButcherBalance.extraMeatChance(100), 1e-9);
        assertEquals(0.5, ButcherBalance.extraHideChance(100), 1e-9);
        assertEquals(3, ButcherBalance.cullsPerShift(1));
        assertEquals(5, ButcherBalance.cullsPerShift(100));
        assertEquals(0, ButcherBalance.hideFloor(24));
        assertEquals(1, ButcherBalance.hideFloor(25));
        assertFalse(ButcherBalance.alwaysCrit(49));
        assertTrue(ButcherBalance.alwaysCrit(50));
        assertEquals(1, ButcherBalance.extraMeatMax(74));
        assertEquals(2, ButcherBalance.extraMeatMax(75));
        assertEquals(0, ButcherBalance.bonusLooting(99));
        assertEquals(1, ButcherBalance.bonusLooting(100));
        assertEquals(6f, ButcherBalance.blowDamage(1, 6f));
        assertEquals(9f, ButcherBalance.blowDamage(50, 6f));
    }

    @Test
    void yieldGrowsWithLevel() {
        assertEquals(1.0, ButcherBalance.yieldMultiplier(1), 1e-9);
        assertEquals(1.5, ButcherBalance.yieldMultiplier(50), 0.01);
        assertEquals(2.0, ButcherBalance.yieldMultiplier(100), 1e-9);
        // Level 1 changes nothing; level 100 doubles; nothing stays nothing.
        assertEquals(3, ButcherBalance.scaledYield(3, 1, 0.99));
        assertEquals(6, ButcherBalance.scaledYield(3, 100, 0.99));
        assertEquals(0, ButcherBalance.scaledYield(0, 100, 0.0));
        // The half left over at x1.5 rounds up half the time.
        double average = 0;
        for (int i = 0; i < 100; i++) average += ButcherBalance.scaledYield(1, 50, (i + 0.5) / 100.0);
        assertEquals(1.5, average / 100, 0.02);
    }

    @Test
    void killsLevelTheVisibleButcherTrack() {
        VillagerSkills skills = new VillagerSkills();
        assertEquals(1, skills.level(Profession.BUTCHER));
        skills.setButcherLevelAtLeast(30);
        assertEquals(30, skills.level(Profession.BUTCHER));
        // Intelligence 30 matches the level: learning at 1x.
        skills.addIntelligence(30);
        float step = ButcherBalance.experienceForLevel(31) - ButcherBalance.experienceForLevel(30);
        assertTrue(skills.addWorkExperience(Profession.BUTCHER,
                step / skills.learningSpeed(Profession.BUTCHER) + 0.01f));
        assertEquals(31, skills.level(Profession.BUTCHER));
    }
}
