package com.alex.test.animation;

import com.alex.test.village.brain.BedMoves;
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

/**
 * The states of getting into bed (bed plan round 6): getting ready standing beside the bed, then the hop into it.
 * And the states the later rounds play from the same file: startled upright in bed and lying back down (round 10),
 * the moments at home in the evening (rounds 8 and 9).
 */
class BedInStatesTest {

    private static final VillagerAnimationState[] READY = {VillagerAnimationState.BED_READY, VillagerAnimationState.BED_READY_TIRED};
    private static final VillagerAnimationState[] HOME = {VillagerAnimationState.HOME_WARM, VillagerAnimationState.HOME_WINDOW,
            VillagerAnimationState.HOME_TUCK_IN};
    /** Played lying in the bed's frame by a villager that is not asleep, besides the four ways to wake. */
    private static final VillagerAnimationState[] LYING = {VillagerAnimationState.BED_IN, VillagerAnimationState.BED_JOLT,
            VillagerAnimationState.BED_LIE_BACK};

    @Test
    void theIdsAreTheOnesTheClientsAreSent() {
        assertEquals(488, VillagerAnimationState.BED_JOLT.getId());
        assertEquals(490, VillagerAnimationState.BED_READY.getId());
        assertEquals(491, VillagerAnimationState.BED_READY_TIRED.getId());
        assertEquals(492, VillagerAnimationState.BED_IN.getId());
        assertEquals(495, VillagerAnimationState.HOME_WARM.getId());
        assertEquals(496, VillagerAnimationState.HOME_WINDOW.getId());
        assertEquals(498, VillagerAnimationState.BED_LIE_BACK.getId());
        assertEquals(499, VillagerAnimationState.HOME_TUCK_IN.getId());
        Set<Integer> ids = new HashSet<>();
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            // Two states on one id: the second would be shown as the first on every client.
            if (state.getId() >= 480) assertTrue(ids.add(state.getId()), state + " shares its id " + state.getId());
        }
        for (VillagerAnimationState state : READY) assertSame(state, VillagerAnimationState.byId(state.getId()));
        for (VillagerAnimationState state : HOME) assertSame(state, VillagerAnimationState.byId(state.getId()));
        for (VillagerAnimationState state : LYING) assertSame(state, VillagerAnimationState.byId(state.getId()));
    }

    @Test
    void gettingReadyStandsBesideTheBed() {
        for (VillagerAnimationState state : READY) {
            assertTrue(state.isBedReady(), state.toString());
            assertTrue(state.isBedStandingMove(), state.toString());
            assertFalse(state.isInBed(), state + " does not lie in the bed yet");
            assertFalse(state.isBedLyingMove(), state.toString());
            assertFalse(state.isBedSleep(), state.toString());
            assertFalse(state.isBedUp(), state.toString());
            assertFalse(state.isHomeMoment(), state.toString());
            assertNull(state.bedLoopClip(), state + " has a sleeping loop");
        }
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            assertEquals(state == VillagerAnimationState.BED_READY || state == VillagerAnimationState.BED_READY_TIRED,
                    state.isBedReady(), state.toString());
        }
    }

    @Test
    void everyWayToGetReadyHasItsOwnStateClipAndLength() {
        Set<VillagerAnimationState> states = EnumSet.noneOf(VillagerAnimationState.class);
        for (BedMoves.Ready ready : BedMoves.Ready.values()) {
            VillagerAnimationState state = VillagerAnimationState.bedReady(ready);
            assertTrue(states.add(state), ready + " shares " + state);
            assertTrue(state.isBedReady(), state.toString());
            assertEquals(ready.clip, state.bedMoveClip());
            assertEquals(ready.ticks, VillagerAnimationState.cycleTicks(state));
            // The stand eases into the move first; the server waits that out too (Ready.standingTicks).
            assertEquals(BedMoves.READY_BLEND, VillagerAnimationState.bedStandingBlend(state));
            assertEquals(ready.standingTicks(),
                    VillagerAnimationState.bedStandingBlend(state) + VillagerAnimationState.cycleTicks(state));
        }
        assertSame(VillagerAnimationState.BED_READY, VillagerAnimationState.bedReady(BedMoves.Ready.NORMAL));
        assertSame(VillagerAnimationState.BED_READY_TIRED, VillagerAnimationState.bedReady(BedMoves.Ready.TIRED));
    }

    /**
     * A state with a set length goes back to standing by itself (NpcEntity.applyAnimation). Getting ready must last
     * to the hop: cut short, the villager would stand idle for the tick it is laid in the bed. And it must end by
     * itself some time: it is a standing state, and one nobody ends would hold the top of a hop for ever.
     */
    @Test
    void gettingReadyRunsOutOnlyAfterTheHop() {
        for (BedMoves.Ready ready : BedMoves.Ready.values()) {
            float lasts = VillagerAnimationState.getDuration(VillagerAnimationState.bedReady(ready));
            assertTrue(lasts > ready.standingTicks(), ready + " would be cut by its own clock at " + lasts);
            assertFalse(Float.isInfinite(lasts), ready + " never runs out");
        }
    }

    @Test
    void theHopIntoBedLiesInTheBedButIsNotAsleep() {
        VillagerAnimationState in = VillagerAnimationState.BED_IN;
        assertTrue(in.isInBed(), "its body lies in the bed's frame");
        assertTrue(in.isBedLyingMove());
        assertFalse(in.isBedSleep(), "not asleep yet: no sleeping loop, no snore, no turn-over");
        assertFalse(in.isBedWake());
        assertFalse(in.isBedReady());
        assertFalse(in.isBedStandingMove());
        // Whoever has a sleeping loop snores (client/SleepSounds).
        assertNull(in.bedLoopClip());
        assertEquals(BedMoves.IN_CLIP, in.bedMoveClip());
        assertEquals("bed_in", in.bedMoveClip());
        assertEquals(BedMoves.IN, VillagerAnimationState.cycleTicks(in));
        // The step from the tile into the bed is a cut.
        assertEquals(0, BedMoves.IN_BLEND);
        assertEquals(0, VillagerAnimationState.bedStandingBlend(in));
        // GoHomeActivity ends it; run out by itself it would show the standing loop lying in the bed.
        assertTrue(Float.isInfinite(VillagerAnimationState.getDuration(in)));
    }

    @Test
    void aFrightAtNightIsPlayedLyingInTheBed() {
        for (VillagerAnimationState state : new VillagerAnimationState[]{VillagerAnimationState.BED_JOLT, VillagerAnimationState.BED_LIE_BACK}) {
            assertTrue(state.isInBed(), state.toString());
            assertTrue(state.isBedLyingMove(), state.toString());
            assertFalse(state.isBedSleep(), state.toString());
            assertFalse(state.isBedWake(), state.toString());
            assertFalse(state.isBedStandingMove(), state.toString());
            assertNull(state.bedLoopClip(), state + " has a sleeping loop");
            assertTrue(Float.isInfinite(VillagerAnimationState.getDuration(state)), state + " runs out");
        }
        assertEquals("bed_jolt", VillagerAnimationState.BED_JOLT.bedMoveClip());
        assertEquals("bed_lie_back", VillagerAnimationState.BED_LIE_BACK.bedMoveClip());
        assertEquals(BedMoves.LIE_BACK, VillagerAnimationState.cycleTicks(VillagerAnimationState.BED_LIE_BACK));
        // The jolt's own number is the tick it sits bolt upright; the clip goes on after that.
        assertEquals(BedMoves.JOLT_UPRIGHT, VillagerAnimationState.cycleTicks(VillagerAnimationState.BED_JOLT));
    }

    @Test
    void aMomentAtHomeStandsAndEndsByItself() {
        assertEquals("bed_home_warm", VillagerAnimationState.HOME_WARM.bedMoveClip());
        assertEquals("bed_home_window", VillagerAnimationState.HOME_WINDOW.bedMoveClip());
        assertEquals(BedMoves.HOME_WARM, VillagerAnimationState.cycleTicks(VillagerAnimationState.HOME_WARM));
        assertEquals(BedMoves.HOME_WINDOW, VillagerAnimationState.cycleTicks(VillagerAnimationState.HOME_WINDOW));
        // Tucking a child in (round 9): a home moment of its own, not the Teacher's bend over a pupil with its book.
        assertEquals("bed_tuck_in", VillagerAnimationState.HOME_TUCK_IN.bedMoveClip());
        assertEquals(BedMoves.TUCK_IN_CLIP, VillagerAnimationState.HOME_TUCK_IN.bedMoveClip());
        assertEquals(BedMoves.TUCK_IN, VillagerAnimationState.cycleTicks(VillagerAnimationState.HOME_TUCK_IN));
        assertFalse(VillagerAnimationState.HOME_TUCK_IN.isTeacherWork(), "no book, no pointer: none of the Teacher's things");
        for (VillagerAnimationState state : HOME) {
            assertTrue(state.isHomeMoment(), state.toString());
            assertTrue(state.isBedStandingMove(), state.toString());
            assertFalse(state.isInBed(), state.toString());
            assertFalse(state.isBedReady(), state.toString());
            assertFalse(state.isBedUp(), state.toString());
            assertNull(state.bedLoopClip(), state + " has a sleeping loop");
            assertEquals(BedMoves.HOME_BLEND, VillagerAnimationState.bedStandingBlend(state));
            float lasts = VillagerAnimationState.getDuration(state);
            int whole = VillagerAnimationState.bedStandingBlend(state) + VillagerAnimationState.cycleTicks(state);
            assertTrue(lasts > whole, state + " would be cut by its own clock at " + lasts);
            assertFalse(Float.isInfinite(lasts), state + " never runs out");
        }
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            assertEquals(state == VillagerAnimationState.HOME_WARM || state == VillagerAnimationState.HOME_WINDOW
                    || state == VillagerAnimationState.HOME_TUCK_IN, state.isHomeMoment(), state.toString());
        }
    }

    /** Which states lie in a bed's frame without being asleep, and which stand: nothing else, and never both. */
    @Test
    void lyingMovesAndStandingMovesAreTheseAndNoOthers() {
        Set<VillagerAnimationState> lying = EnumSet.of(VillagerAnimationState.BED_WAKE, VillagerAnimationState.BED_WAKE_SPRING,
                VillagerAnimationState.BED_WAKE_SLOW, VillagerAnimationState.BED_WAKE_LOW, VillagerAnimationState.BED_IN,
                VillagerAnimationState.BED_JOLT, VillagerAnimationState.BED_LIE_BACK, VillagerAnimationState.BED_WAKE_BRISK,
                VillagerAnimationState.BED_BOUNCE, VillagerAnimationState.BED_KID_DREAM);
        Set<VillagerAnimationState> standing = EnumSet.of(VillagerAnimationState.BED_UP, VillagerAnimationState.BED_UP_LOW,
                VillagerAnimationState.BED_READY, VillagerAnimationState.BED_READY_TIRED, VillagerAnimationState.HOME_WARM,
                VillagerAnimationState.HOME_WINDOW, VillagerAnimationState.HOME_TUCK_IN);
        for (com.alex.test.village.brain.ArmorDressing.Piece piece : com.alex.test.village.brain.ArmorDressing.Piece.values()) {
            for (boolean takesOff : new boolean[]{true, false}) {
                VillagerAnimationState move = VillagerAnimationState.armorMove(piece, takesOff);
                standing.add(move);
                assertEquals(piece, move.armorPiece());
                assertEquals(takesOff, move.takesArmorOff());
                assertEquals(com.alex.test.village.brain.ArmorDressing.clip(piece, takesOff), move.bedMoveClip());
                assertEquals(com.alex.test.village.brain.ArmorDressing.BLEND, VillagerAnimationState.bedStandingBlend(move));
                assertEquals(com.alex.test.village.brain.ArmorDressing.TICKS, VillagerAnimationState.cycleTicks(move));
                assertTrue(VillagerAnimationState.getDuration(move) > com.alex.test.village.brain.ArmorDressing.moveTicks(),
                        move + " would be cut by its own clock");
            }
        }
        for (com.alex.test.village.brain.BedsideGear.Kind kind : com.alex.test.village.brain.BedsideGear.Kind.values()) {
            for (boolean down : new boolean[]{true, false}) {
                VillagerAnimationState move = VillagerAnimationState.gearMove(kind, down);
                standing.add(move);
                assertEquals(kind, move.gearKind());
                assertEquals(down, move.putsGearDown());
                assertEquals(com.alex.test.village.brain.BedsideGear.clip(kind, down), move.bedMoveClip());
                assertEquals(com.alex.test.village.brain.BedsideGear.BLEND, VillagerAnimationState.bedStandingBlend(move));
                assertEquals(com.alex.test.village.brain.BedsideGear.TICKS, VillagerAnimationState.cycleTicks(move));
                assertTrue(VillagerAnimationState.getDuration(move) > com.alex.test.village.brain.BedsideGear.moveTicks(),
                        move + " would be cut by its own clock");
            }
        }
        for (com.alex.test.village.brain.BedEdge edge : com.alex.test.village.brain.BedEdge.values()) {
            standing.add(VillagerAnimationState.bedUp(BedMoves.Wake.NORMAL, edge));
            for (boolean low : new boolean[]{false, true}) {
                VillagerAnimationState on = VillagerAnimationState.bedOn(edge, low);
                standing.add(on);
                assertEquals(BedMoves.ON_BLEND, VillagerAnimationState.bedStandingBlend(on));
                assertEquals(low && edge.low(), on.isBedOnLow());
                assertEquals(on.isBedOnLow() ? edge.onLowClip : edge.onClip, on.bedMoveClip());
                assertEquals(on.isBedOnLow() ? BedMoves.ON_LOW : BedMoves.ON, VillagerAnimationState.cycleTicks(on));
                org.junit.jupiter.api.Assertions.assertSame(edge, on.bedEdge());
            }
            standing.add(VillagerAnimationState.bedUp(BedMoves.Wake.LOW, edge));
            assertEquals(0, VillagerAnimationState.bedStandingBlend(VillagerAnimationState.bedUp(BedMoves.Wake.NORMAL, edge)));
        }
        assertEquals(VillagerAnimationState.values().length,
                java.util.Arrays.stream(VillagerAnimationState.values()).map(VillagerAnimationState::getId).distinct().count(), "an id twice");
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            assertEquals(lying.contains(state) || state.isPatientInBed(), state.isBedLyingMove(), state.toString());   // a patient's clips: ClericClipsTest
            assertEquals(standing.contains(state), state.isBedStandingMove(), state.toString());
            assertFalse(state.isBedLyingMove() && state.isBedStandingMove(), state.toString());
            if (state.isBedStandingMove()) assertFalse(state.isInBed(), state + " stands");
            // Only a move that eases in from the stand has ticks to wait before its clip.
            if (!state.isBedStandingMove()) assertEquals(0, VillagerAnimationState.bedStandingBlend(state), state.toString());
        }
        // Out of the hop the stretch is all there at once.
        assertEquals(0, VillagerAnimationState.bedStandingBlend(VillagerAnimationState.BED_UP));
        assertEquals(0, VillagerAnimationState.bedStandingBlend(VillagerAnimationState.BED_UP_LOW));
    }

    /** Every move has a clip of its own in the bed file, and the game waits for it as long as BedMoves says. */
    @Test
    void everyBedMoveHasItsOwnClipAndItsLength() {
        Set<String> clips = new HashSet<>();
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            String clip = state.bedMoveClip();
            assertEquals(state.isBedLyingMove() && !state.isPatientInBed() || state.isBedStandingMove(), clip != null, state.toString());
            if (clip == null) continue;
            // BedClips.PREFIX; not named here, that class needs Minecraft.
            assertTrue(clip.startsWith("bed_"), state + " plays " + clip);
            assertTrue(clips.add(clip), "two states play " + clip);
            if (state == VillagerAnimationState.BED_JOLT) {
                assertFalse(BedMoves.clipTicks().containsKey(clip), "bed_jolt is not waited out to its end");
                continue;
            }
            Integer ticks = BedMoves.clipTicks().get(clip);
            assertNotNull(ticks, clip + " has no length in BedMoves");
            assertEquals(ticks.intValue(), VillagerAnimationState.cycleTicks(state), state.toString());
        }
    }

    /**
     * Awake by the campfire (round 11): three states of their own, a seat and never a sleep. Whatever means "asleep"
     * or "a move around the bed" must not list them; they are held until TravelerNight changes them.
     */
    @Test
    void theCampSeatIsASeatAndNotASleep() {
        VillagerAnimationState[] camp = {VillagerAnimationState.CAMP_SITDOWN, VillagerAnimationState.CAMP_SIT,
                VillagerAnimationState.CAMP_SITUP};
        assertEquals(500, VillagerAnimationState.CAMP_SITDOWN.getId());
        assertEquals(501, VillagerAnimationState.CAMP_SIT.getId());
        assertEquals(502, VillagerAnimationState.CAMP_SITUP.getId());
        String[] clips = {"bed_camp_sitdown", "bed_camp_sit", "bed_camp_situp"};
        for (int i = 0; i < camp.length; i++) {
            VillagerAnimationState state = camp[i];
            assertSame(state, VillagerAnimationState.byId(state.getId()), state.toString());
            assertTrue(state.isCampSeat(), state.toString());
            assertEquals(clips[i], state.campClip());
            assertFalse(state.isInBed(), state + " is not in a bed");
            assertFalse(state.isBedSleep(), state + " is not asleep");
            assertFalse(state.isWallSleep(), state + " is not the wall sleep");
            assertFalse(state.isBedWake(), state.toString());
            assertFalse(state.isBedLyingMove(), state.toString());
            assertFalse(state.isBedStandingMove(), state.toString());
            assertNull(state.bedMoveClip(), state + " is not a move around the bed");
            assertNull(state.bedLoopClip(), state + " is not a way to lie");
            assertEquals(0, VillagerAnimationState.bedStandingBlend(state), state.toString());
            // Held: the 60 ticks of an unlisted state would stand it up in the middle of its seat.
            assertEquals(Float.POSITIVE_INFINITY, VillagerAnimationState.getDuration(state), state.toString());
        }
        assertEquals(BedMoves.CAMP_SITDOWN, VillagerAnimationState.cycleTicks(VillagerAnimationState.CAMP_SITDOWN));
        assertEquals(160, VillagerAnimationState.cycleTicks(VillagerAnimationState.CAMP_SIT));
        assertEquals(BedMoves.CAMP_SITUP, VillagerAnimationState.cycleTicks(VillagerAnimationState.CAMP_SITUP));
        assertEquals(BedMoves.CAMP_SITDOWN_CLIP, VillagerAnimationState.CAMP_SITDOWN.campClip());
        assertEquals(BedMoves.CAMP_SIT_CLIP, VillagerAnimationState.CAMP_SIT.campClip());
        assertEquals(BedMoves.CAMP_SITUP_CLIP, VillagerAnimationState.CAMP_SITUP.campClip());
        // Nobody else is a camp seat: not the sleepers' seat, not a chair.
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            boolean isCamp = state == camp[0] || state == camp[1] || state == camp[2];
            assertEquals(isCamp, state.isCampSeat(), state.toString());
            assertEquals(isCamp, state.campClip() != null, state.toString());
        }
    }
}
