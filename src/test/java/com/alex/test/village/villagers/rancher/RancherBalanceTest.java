package com.alex.test.village.villagers.rancher;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.village.stats.VillagerSkills;
import com.alex.test.village.villagers.core.Profession;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RancherBalanceTest {

    /** Full days of jobs, learning at 1x, to reach {@code level}. */
    private static double daysTo(int level) {
        return RancherBalance.experienceForLevel(level)
                / (RancherBalance.EXPERIENCE_PER_JOB * RancherBalance.FULL_DAY_JOBS);
    }

    @Test
    void levelOneHundredTakesEightyFullDays() {
        assertEquals(80.0, daysTo(100), 0.01);
    }

    @Test
    void curveRisesEveryLevel() {
        for (int level = 2; level <= RancherBalance.MAX_LEVEL; level++) {
            assertTrue(RancherBalance.experienceForLevel(level) > RancherBalance.experienceForLevel(level - 1));
        }
    }

    @Test
    void bonusesGrowWithLevel() {
        assertEquals(50, RancherBalance.actTicks(1));
        assertEquals(30, RancherBalance.actTicks(100));
        assertEquals(2.0, RancherBalance.averageWool(1), 1e-9);
        assertEquals(2.5, RancherBalance.averageWool(100), 1e-9);
        assertEquals(9000L, RancherBalance.eggIntervalTicks(24));
        assertEquals(7500L, RancherBalance.eggIntervalTicks(25));
        assertEquals(2, RancherBalance.foodPerPair(99));
        assertEquals(1, RancherBalance.foodPerPair(100));
    }

    @Test
    void wholeSwingFitsEveryLevel() {
        // startWorkAnimation caps a clip at 3x; faster than that and the swing is cut again.
        int chop = VillagerAnimationState.cycleTicks(VillagerAnimationState.CHOP);
        for (int level = 1; level <= RancherBalance.MAX_LEVEL; level++) {
            float speed = RancherBalance.clipSpeed(level, chop);
            assertTrue(speed >= 1f && speed <= 3f, "level " + level + " speed " + speed);
        }
        assertEquals(56f / 46f, RancherBalance.clipSpeed(1, chop), 1e-6);
        assertEquals(56f / 26f, RancherBalance.clipSpeed(100, chop), 1e-6);
    }

    @Test
    void feathersStopOnceAStackIsStored() {
        assertTrue(RancherBalance.featherWithEgg(0));
        assertTrue(RancherBalance.featherWithEgg(RancherBalance.FEATHER_STORAGE_STOP - 1));
        assertFalse(RancherBalance.featherWithEgg(RancherBalance.FEATHER_STORAGE_STOP));
    }

    @Test
    void workExperienceRaisesTheTrack() {
        VillagerSkills skills = new VillagerSkills();
        skills.setRancherLevelAtLeast(30);
        assertEquals(30, skills.level(Profession.RANCHER));
        float step = RancherBalance.experienceForLevel(31) - RancherBalance.experienceForLevel(30);
        assertTrue(skills.addWorkExperience(Profession.RANCHER,
                step / skills.learningSpeed(Profession.RANCHER) + 0.01f));
        assertEquals(31, skills.level(Profession.RANCHER));
    }
}
