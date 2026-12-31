package com.alex.test.animation;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which of the Builder's moves fits which cell, and the way he faces for it. */
class BuilderMoveTest {
    private static BuilderMove move(int dx, int dy, int dz) {
        return BuilderMove.pick(dx, dy, dz, false, false, false, 0f).move();
    }

    private static BuilderMove small(int dx, int dy, int dz) {
        return BuilderMove.pick(dx, dy, dz, true, false, false, 0f).move();
    }

    @Test
    void everyHeightAheadHasItsOwnMove() {
        assertEquals(BuilderMove.SET_BELOW, move(0, -1, 1));
        assertEquals(BuilderMove.SET_AHEAD, move(0, 0, 1));
        assertEquals(BuilderMove.PRESS_R, move(0, 1, 1));
        assertEquals(BuilderMove.PUSH_AHEAD, move(0, 2, 1));
        assertEquals(BuilderMove.HEAVE_R, move(0, 3, 1));
        assertEquals(BuilderMove.HEAVE_R, move(0, 5, 1));
    }

    @Test
    void straightAboveIsTheCeilingMoveAndHigherIsThrown() {
        assertEquals(BuilderMove.PUSH_ABOVE, move(0, 2, 0));
        assertEquals(BuilderMove.HEAVE_R, move(0, 3, 0));
        assertEquals(BuilderMove.HEAVE_R, move(0, 6, 0));
    }

    @Test
    void tooFarIsThrown() {
        assertEquals(BuilderMove.TOSS_R, move(0, 0, 3));
        assertEquals(BuilderMove.TOSS_R, move(3, 1, 2));
        assertEquals(BuilderMove.HEAVE_R, move(0, 2, 3));
    }

    @Test
    void smallThingsTakeOneHand() {
        assertEquals(BuilderMove.FIX_LOW, small(0, 0, 1));
        assertEquals(BuilderMove.FIX_MID, small(1, 1, 0));
        assertEquals(BuilderMove.FIX_HIGH, small(0, 2, 0));
        assertEquals(BuilderMove.TOSS_R, small(0, 2, 3));
        assertEquals(BuilderMove.TOSS_R, small(0, 4, 1));     // no hand reaches up there
    }

    @Test
    void aDoorIsNeverSetFromTheKnee() {
        assertEquals(BuilderMove.PRESS_R, BuilderMove.pick(0, 0, 1, false, true, false, 0f).move());
    }

    @Test
    void twinsTakeTurns() {
        assertEquals(BuilderMove.PRESS_L, BuilderMove.pick(0, 1, 1, false, false, true, 0f).move());
        assertEquals(BuilderMove.HEAVE_L, BuilderMove.pick(0, 4, 1, false, false, true, 0f).move());
        assertEquals(BuilderMove.TOSS_L, BuilderMove.pick(0, 0, 4, false, false, true, 0f).move());
    }

    /** South is +z, his right hand is then west (-x), as in Minecraft. */
    @Test
    void cornersGoLeftAndRightWithoutTurning() {
        var right = BuilderMove.pick(-1, 0, 1, false, false, false, 5f);
        assertEquals(BuilderMove.SET_RIGHT, right.move());
        assertEquals(0f, right.yaw(), 1e-3);
        var left = BuilderMove.pick(1, 0, 1, false, false, false, -5f);
        assertEquals(BuilderMove.SET_LEFT, left.move());
        assertEquals(0f, left.yaw(), 1e-3);
        // Facing west along the row, the same corner lies to his left.
        var west = BuilderMove.pick(-1, 0, 1, false, false, false, 80f);
        assertEquals(90f, west.yaw(), 1e-3);
        assertEquals(BuilderMove.SET_LEFT, west.move());
    }

    /** For every cell beside him, the place the clip was made for, turned his way, is the cell itself. */
    @Test
    void theNominalPlaceOfTheKneelingSetsIsTheCell() {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int yaw = -180; yaw < 180; yaw += 15) {
            if (dx == 0 && dz == 0) continue;
            var pick = BuilderMove.pick(dx, 0, dz, false, false, false, yaw);
            double a = Math.toRadians(pick.yaw());
            double forward = pick.move().forward / 16, right = pick.move().right / 16;
            double x = -Math.sin(a) * forward - Math.cos(a) * right, z = Math.cos(a) * forward - Math.sin(a) * right;
            assertEquals(dx, x, 1e-3, dx + "," + dz + " facing " + yaw);
            assertEquals(dz, z, 1e-3, dx + "," + dz + " facing " + yaw);
        }
    }

    @Test
    void everyCellInReachHasAMoveAndAFiniteFacing() {
        for (int dx = -5; dx <= 5; dx++) for (int dy = -5; dy <= 7; dy++) for (int dz = -5; dz <= 5; dz++) {
            for (boolean small : new boolean[]{false, true}) {
                var pick = BuilderMove.pick(dx, dy, dz, small, false, false, 123f);
                assertNotNull(pick.move());
                assertTrue(Float.isFinite(pick.yaw()));
            }
        }
    }

    @Test
    void whatHisHandsDontReachIsThrown() {
        assertEquals(BuilderMove.HEAVE_R, move(0, 10, 1));
        assertEquals(BuilderMove.HEAVE_R, move(0, 17, 0));
        assertEquals(BuilderMove.HEAVE_R, move(4, 3, 0));
        assertEquals(BuilderMove.TOSS_R, move(15, 0, 0));
        assertEquals(BuilderMove.TOSS_R, move(15, 3, 0));       // far more over than up
        assertEquals(BuilderMove.TOSS_R, move(0, -10, 1));      // a deep pit
        assertEquals(BuilderMove.TOSS_R, small(1, -5, 0));
        assertEquals(BuilderMove.SET_BELOW, move(0, -2, 1));
        // Everything he has to throw he really throws, also a tool: never a move made for a block beside him.
        for (int dx = -16; dx <= 16; dx++) for (int dy = -16; dy <= 33; dy++) for (int dz = -16; dz <= 16; dz++) {
            int far = Math.max(Math.abs(dx), Math.abs(dz));
            if (far > 2 || Math.abs(dy) > 3) assertTrue(move(dx, dy, dz).isThrow(), dx + "," + dy + "," + dz);
            if (BuilderMove.byHand(dx, dy, dz)) assertFalse(move(dx, dy, dz).isThrow(), dx + "," + dy + "," + dz);
        }
    }

    @Test
    void onlyLongThrowsFlyLonger() {
        assertEquals(0, BuilderMove.flightExtra(0, 4, 1));
        assertEquals(0, BuilderMove.flightExtra(0, 6, 1));
        assertEquals(4, BuilderMove.flightExtra(0, 10, 0));
        assertEquals(10, BuilderMove.flightExtra(15, 0, 0));
        assertEquals(26, BuilderMove.flightExtra(2, 32, 0));
        assertEquals(BuilderMove.MOST_EXTRA, BuilderMove.flightExtra(16, 33, 0));
        // Out, the hit and the way back fit in the clip's time limit, for a sad Builder too (three quarters pace).
        double most = (20 + BuilderMove.MOST_EXTRA + BuilderMove.backTicks(BuilderMove.MOST_EXTRA) + 7) / 0.75;
        for (BuilderMove move : BuilderMove.values()) {
            if (move.isThrow()) assertTrue(VillagerAnimationState.getDuration(move.state) > most, move.name());
        }
    }

    @Test
    void statesAndMovesMatchOneToOne() {
        Set<VillagerAnimationState> used = new HashSet<>();
        for (BuilderMove move : BuilderMove.values()) {
            assertTrue(used.add(move.state));
            assertEquals(move, BuilderMove.of(move.state));
        }
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            assertEquals(used.contains(state), state.isBuilderPlacing(), state.name());
            if (state.isBuilderWork()) {
                assertTrue(VillagerAnimationState.getDuration(state) > VillagerAnimationState.cycleTicks(state), state.name());
            }
        }
    }

    @Test
    void handyIsWhatHandsReach() {
        assertTrue(BuilderMove.handy(1, 0, 1));
        assertTrue(BuilderMove.handy(0, 2, 0));
        assertFalse(BuilderMove.handy(2, 1, 0));
        assertFalse(BuilderMove.handy(2, 2, 1));
        assertTrue(BuilderMove.handy(2, 3, 1));
        assertFalse(BuilderMove.handy(2, 0, 0));
        assertFalse(BuilderMove.handy(0, -1, 0));
        assertFalse(BuilderMove.handy(0, 1, 0));
        assertFalse(BuilderMove.handy(3, 4, 0));
        assertFalse(BuilderMove.handyToDig(0, -1, 0));
        assertTrue(BuilderMove.handyToDig(2, -1, 0));
    }

    @Test
    void theMinerStaysOnHisFeet() {
        for (int dx = -6; dx <= 6; dx++) for (int dy = -4; dy <= 5; dy++) for (int dz = -6; dz <= 6; dz++) {
            for (boolean other : new boolean[] {false, true}) {
                BuilderMove.Pick pick = BuilderMove.pickStanding(dx, dy, dz, other, 30f);
                assertTrue(!pick.move().kneels() && !pick.move().oneHand(), dx + " " + dy + " " + dz + ": " + pick.move());
            }
        }
    }
}
