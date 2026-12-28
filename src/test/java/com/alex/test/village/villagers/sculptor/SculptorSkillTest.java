package com.alex.test.village.villagers.sculptor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SculptorSkillTest {

    @Test
    void everyLevelCostsMoreThanTheLast() {
        assertEquals(0f, SculptorSkill.experienceForLevel(1));
        float last = 0f;
        for (int level = 2; level <= SculptorSkill.MAX_LEVEL; level++) {
            float step = SculptorSkill.experienceForLevel(level) - SculptorSkill.experienceForLevel(level - 1);
            assertTrue(step > last, "level " + level);
            last = step;
        }
    }

    @Test
    void eightyFullDaysReachTheTop() {
        float day = SculptorSkill.FULL_DAY_POINTS * SculptorSkill.EXPERIENCE_PER_POINT;
        assertEquals(SculptorSkill.experienceForLevel(100), day * SculptorSkill.DAYS_TO_MAX, 0.5f);
    }

    @Test
    void outOfRangeLevelsAreHeldAtTheEnds() {
        assertEquals(SculptorSkill.experienceForLevel(1), SculptorSkill.experienceForLevel(-5));
        assertEquals(SculptorSkill.experienceForLevel(100), SculptorSkill.experienceForLevel(400));
    }

    @Test
    void oneGolemIsOneFullDay() {
        assertEquals(SculptorSkill.FULL_DAY_POINTS, SculptorSkill.POINTS_GOLEM);
    }
}
