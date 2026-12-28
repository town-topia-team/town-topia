package com.alex.test.animation;

import com.alex.test.village.brain.BedEdge;
import com.alex.test.village.brain.BedMoves;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The states of getting out of bed: waking up lying in the bed, then the stretch standing beside it. */
class BedWakeStatesTest {

    private static final VillagerAnimationState[] WAKING = {VillagerAnimationState.BED_WAKE, VillagerAnimationState.BED_WAKE_SPRING,
            VillagerAnimationState.BED_WAKE_SLOW, VillagerAnimationState.BED_WAKE_LOW, VillagerAnimationState.BED_WAKE_BRISK};
    private static final Set<VillagerAnimationState> UP = EnumSet.of(VillagerAnimationState.BED_UP, VillagerAnimationState.BED_UP_LOW,
            VillagerAnimationState.BED_OFF_L, VillagerAnimationState.BED_OFF_R, VillagerAnimationState.BED_OFF_F,
            VillagerAnimationState.BED_OFF_LOW_L, VillagerAnimationState.BED_OFF_LOW_R);

    @Test
    void theIdsAreTheOnesTheClientsAreSent() {
        assertEquals(485, VillagerAnimationState.BED_WAKE.getId());
        assertEquals(486, VillagerAnimationState.BED_WAKE_SPRING.getId());
        assertEquals(487, VillagerAnimationState.BED_WAKE_SLOW.getId());
        assertEquals(489, VillagerAnimationState.BED_UP.getId());
        assertEquals(493, VillagerAnimationState.BED_WAKE_LOW.getId());
        assertEquals(497, VillagerAnimationState.BED_UP_LOW.getId());
        for (VillagerAnimationState state : WAKING) assertSame(state, VillagerAnimationState.byId(state.getId()));
        assertSame(VillagerAnimationState.BED_UP, VillagerAnimationState.byId(489));
        assertSame(VillagerAnimationState.BED_UP_LOW, VillagerAnimationState.byId(497));
    }

    @Test
    void wakingUpLiesInTheBedButIsNotAsleep() {
        for (VillagerAnimationState state : WAKING) {
            assertTrue(state.isBedWake(), state.toString());
            assertTrue(state.isInBed(), state + " lies in the bed");
            assertFalse(state.isBedSleep(), state + " is not asleep");
            // Whoever has a sleeping loop snores (client/SleepSounds): a waking villager has none.
            assertNull(state.bedLoopClip(), state + " has a sleeping loop");
        }
    }

    @Test
    void everySleeperLiesInTheBed() {
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (state.isBedSleep()) assertTrue(state.isInBed(), state.toString());
            // Asleep, or in a move played lying there (waking up is one of those; BedInStatesTest has the others).
            assertEquals(state.isBedSleep() || state.isBedLyingMove(), state.isInBed(), state.toString());
            if (state.isBedWake()) assertTrue(state.isBedLyingMove(), state.toString());
            if (state.isBedSleep()) assertFalse(state.isBedLyingMove(), state.toString());
            if (state.isBedSleep()) assertFalse(state.isBedWake(), state.toString());
        }
    }

    @Test
    void theStretchBesideTheBedStands() {
        for (VillagerAnimationState up : UP) {
            assertTrue(up.isBedUp(), up.toString());
            assertFalse(up.isInBed(), up.toString());
            assertFalse(up.isBedWake(), up.toString());
            assertFalse(up.isBedSleep(), up.toString());
        }
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            assertEquals(UP.contains(state), state.isBedUp(), state.toString());
        }
        for (VillagerAnimationState state : new VillagerAnimationState[]{VillagerAnimationState.IDLE, VillagerAnimationState.WALK,
                VillagerAnimationState.SITDOWN, VillagerAnimationState.SLEEP_SITTING_DOWN, VillagerAnimationState.SITUP,
                VillagerAnimationState.WALL_SLEEP, VillagerAnimationState.CHAIR_SIT}) {
            assertFalse(state.isInBed(), state.toString());
        }
    }

    /**
     * A state with a set length goes back to standing by itself (NpcEntity.applyAnimation). A waking villager must
     * not: it would show the idle clip lying in the bed before the game stands it up.
     */
    @Test
    void wakingUpNeverRunsOutByItselfAndTheStretchOnlyAfterItsEnd() {
        for (VillagerAnimationState state : WAKING) {
            assertTrue(Float.isInfinite(VillagerAnimationState.getDuration(state)), state + " runs out");
        }
        float up = VillagerAnimationState.getDuration(VillagerAnimationState.BED_UP);
        assertTrue(up > BedMoves.UP, "the stretch would be cut by its own clock at " + up);
        assertFalse(Float.isInfinite(up), "a stretch nobody ends would hold its last picture for ever");
        float upLow = VillagerAnimationState.getDuration(VillagerAnimationState.BED_UP_LOW);
        assertTrue(upLow > BedMoves.UP_LOW, "the stretch beside a low bed would be cut by its own clock at " + upLow);
        assertFalse(Float.isInfinite(upLow), "a stretch nobody ends would hold its last picture for ever");
        for (VillagerAnimationState state : UP) {
            float lasts = VillagerAnimationState.getDuration(state);
            assertTrue(lasts > VillagerAnimationState.cycleTicks(state) && !Float.isInfinite(lasts), state + " lasts " + lasts);
        }
    }

    @Test
    void everyWayToWakeHasItsOwnStateClipAndLength() {
        Set<VillagerAnimationState> states = EnumSet.noneOf(VillagerAnimationState.class);
        for (BedMoves.Wake wake : BedMoves.Wake.values()) {
            VillagerAnimationState state = VillagerAnimationState.bedWake(wake);
            assertTrue(states.add(state), wake + " shares " + state);
            assertTrue(state.isBedWake(), state.toString());
            assertEquals(wake.clip, state.bedMoveClip());
            assertEquals(wake.ticks, VillagerAnimationState.cycleTicks(state));
            // ... and the standing state that follows it, with that one's clip and length.
            for (BedEdge edge : BedEdge.values()) {
                VillagerAnimationState up = VillagerAnimationState.bedUp(wake, edge);
                assertTrue(up.isBedUp(), wake + " is followed by " + up);
                assertEquals(wake.upClip(edge), up.bedMoveClip());
                assertEquals(wake.upTicks(edge), VillagerAnimationState.cycleTicks(up));
                assertSame(wake.sits() || wake == BedMoves.Wake.LOW && edge.low() ? edge : null, up.bedEdge());
                states.add(up);
            }
        }
        assertSame(VillagerAnimationState.BED_UP_LOW, VillagerAnimationState.bedUp(BedMoves.Wake.LOW, null));
        // The tile was taken while it woke: beside the bed all the same.
        assertSame(VillagerAnimationState.BED_UP, VillagerAnimationState.bedUp(BedMoves.Wake.NORMAL, null));
        assertSame(VillagerAnimationState.BED_WAKE, VillagerAnimationState.bedWake(BedMoves.Wake.NORMAL));
        assertSame(VillagerAnimationState.BED_WAKE_SPRING, VillagerAnimationState.bedWake(BedMoves.Wake.SPRING));
        assertSame(VillagerAnimationState.BED_WAKE_SLOW, VillagerAnimationState.bedWake(BedMoves.Wake.SLOW));
        assertSame(VillagerAnimationState.BED_WAKE_LOW, VillagerAnimationState.bedWake(BedMoves.Wake.LOW));
        assertEquals(BedMoves.UP_CLIP, VillagerAnimationState.BED_UP.bedMoveClip());
        assertEquals(BedMoves.UP, VillagerAnimationState.cycleTicks(VillagerAnimationState.BED_UP));
        states.add(VillagerAnimationState.BED_UP);
        // A bed move's clip is only for a bed move; a sleeper has a loop instead. The moves of the later rounds
        // (getting in, a fright at night, the moments at home) are held to their own clips in BedInStatesTest.
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (states.contains(state)) continue;
            if (state.isBedLyingMove() || state.isBedStandingMove()) {
                assertFalse(state.isBedWake() || state.isBedUp(), state + " is a way to get up that no Wake leads to");
            } else {
                assertNull(state.bedMoveClip(), state + " has a bed move");
            }
        }
    }
}
