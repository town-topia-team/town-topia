package com.alex.test.animation;

import com.alex.test.village.brain.SleepStyle;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The states of a villager asleep in a bed: one for each way to lie, the old one for "on the back". */
class BedSleepStatesTest {

    @Test
    void onTheBackIsTheStateSavedWorldsKnow() {
        assertSame(VillagerAnimationState.SLEEP_LYING_DOWN, VillagerAnimationState.bedSleep(SleepStyle.Pose.BACK));
        assertEquals(9, VillagerAnimationState.SLEEP_LYING_DOWN.getId());
        assertSame(VillagerAnimationState.SLEEP_LYING_DOWN, VillagerAnimationState.byId(9));
    }

    @Test
    void everyWayToLieHasItsOwnStateAndItsOwnLoop() {
        Set<VillagerAnimationState> states = EnumSet.noneOf(VillagerAnimationState.class);
        Set<String> loops = new HashSet<>();
        for (SleepStyle.Pose pose : SleepStyle.Pose.values()) {
            VillagerAnimationState state = VillagerAnimationState.bedSleep(pose);
            assertTrue(states.add(state), pose + " shares " + state);
            assertTrue(state.isBedSleep(), state + " is asleep in a bed");
            String loop = state.bedLoopClip();
            assertNotNull(loop, state + " has no loop");
            // BedClips.PREFIX; not named here, that class needs Minecraft.
            assertTrue(loop.startsWith("bed_"), loop);
            assertTrue(loops.add(loop), "two states play " + loop);
            // What a client is sent comes back as the same state.
            assertSame(state, VillagerAnimationState.byId(state.getId()));
        }
        assertEquals(480, VillagerAnimationState.BED_SIDE_L.getId());
        assertEquals(481, VillagerAnimationState.BED_SIDE_R.getId());
        assertEquals(482, VillagerAnimationState.BED_CURLED.getId());
        assertEquals(483, VillagerAnimationState.BED_SPRAWL.getId());
        assertEquals(484, VillagerAnimationState.BED_BELLY.getId());
        // A loop is only for a way to lie.
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!states.contains(state)) assertNull(state.bedLoopClip(), state + " has a bed loop");
        }
    }

    /** A state with a set length goes back to standing by itself (NpcEntity.applyAnimation): 60 ticks into the night. */
    @Test
    void aSleeperNeverStandsUpByItself() {
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (state.isBedSleep()) assertTrue(Float.isInfinite(VillagerAnimationState.getDuration(state)), state + " runs out");
        }
    }

    @Test
    void sittingAndStandingAreNotAsleepInABed() {
        for (VillagerAnimationState state : new VillagerAnimationState[]{VillagerAnimationState.IDLE, VillagerAnimationState.WALK,
                VillagerAnimationState.SITDOWN, VillagerAnimationState.SLEEP_SITTING_DOWN, VillagerAnimationState.SITUP,
                VillagerAnimationState.CHAIR_SIT, VillagerAnimationState.WALL_SITDOWN, VillagerAnimationState.WALL_SLEEP,
                VillagerAnimationState.WALL_SITUP, VillagerAnimationState.LIB_PULL_STUCK}) {
            assertFalse(state.isBedSleep(), state.toString());
        }
    }
}
