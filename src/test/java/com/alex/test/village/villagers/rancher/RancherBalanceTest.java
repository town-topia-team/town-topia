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
        assertEquals(70, RancherBalance.actTicks(1));
        assertEquals(40, RancherBalance.actTicks(100));
        assertEquals(2.0, RancherBalance.averageWool(1), 1e-9);
        assertEquals(2.5, RancherBalance.averageWool(100), 1e-9);
        assertEquals(9000L, RancherBalance.eggIntervalTicks(24));
        assertEquals(7500L, RancherBalance.eggIntervalTicks(25));
        assertEquals(2, RancherBalance.foodPerPair(99));
        assertEquals(1, RancherBalance.foodPerPair(100));
    }

    @Test
    void wholeClipFitsEveryLevel() {
        // startWorkAnimation caps a clip at 3x; faster than that and its end is cut.
        for (int level = 1; level <= RancherBalance.MAX_LEVEL; level++) {
            float speed = RancherBalance.clipSpeed(level, VillagerAnimationState.RANCH_TICKS);
            assertTrue(speed >= 1f && speed <= 3f, "level " + level + " speed " + speed);
        }
        assertEquals(68f / 66f, RancherBalance.clipSpeed(1, VillagerAnimationState.RANCH_TICKS), 1e-6);
        assertEquals(68f / 36f, RancherBalance.clipSpeed(100, VillagerAnimationState.RANCH_TICKS), 1e-6);
    }

    @Test
    void theJobIsDoneInsideItsClip() {
        int clips = 0;
        for (VillagerAnimationState clip : VillagerAnimationState.values()) {
            if (!clip.isRanchWork()) continue;
            clips++;
            assertEquals(VillagerAnimationState.RANCH_TICKS, VillagerAnimationState.cycleTicks(clip), clip.name());
            assertTrue(Float.isInfinite(VillagerAnimationState.getDuration(clip)), clip.name());
            assertTrue(clip.ranchMoment() > 0 && clip.ranchMoment() < VillagerAnimationState.RANCH_TICKS, clip.name());
            for (int level = 1; level <= RancherBalance.MAX_LEVEL; level++) {
                int at = RancherBalance.ticksTo(clip.ranchMoment(),
                        RancherBalance.clipSpeed(level, VillagerAnimationState.RANCH_TICKS));
                assertTrue(at > 0 && at < RancherBalance.actTicks(level), clip + " at level " + level + ": " + at);
            }
        }
        assertEquals(7, clips);
        // The wool, 40 ticks into the clip and 8 of blend: 48 at 1.03x and at 1.89x.
        assertEquals(47, RancherBalance.ticksTo(40, RancherBalance.clipSpeed(1, VillagerAnimationState.RANCH_TICKS)));
        assertEquals(25, RancherBalance.ticksTo(40, RancherBalance.clipSpeed(100, VillagerAnimationState.RANCH_TICKS)));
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
