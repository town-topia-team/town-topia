package com.alex.test.village.brain;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Over the edge of the bed: which edge, which tiles, and that what is drawn never changes its place in one picture. */
class BedEdgeTest {

    /** The four ways a bed can lie: from its foot to its head. */
    private static final int[][] WAYS = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
    private static final int HX = 10, HY = 64, HZ = -7;

    @Test
    void leftIsTheLeftHandOfOneWhoSitsLookingAtTheFootEnd() {
        // The pillow in the north: it looks south, its left hand is in the east (+x).
        assertSame(BedEdge.LEFT, BedEdge.at(HX, HZ, 0, -1, HX + 1, HZ + 1));
        assertSame(BedEdge.LEFT, BedEdge.at(HX, HZ, 0, -1, HX + 1, HZ));
        assertSame(BedEdge.RIGHT, BedEdge.at(HX, HZ, 0, -1, HX - 1, HZ + 1));
        assertSame(BedEdge.FOOT, BedEdge.at(HX, HZ, 0, -1, HX, HZ + 2));
        assertNull(BedEdge.at(HX, HZ, 0, -1, HX, HZ - 1), "past the pillow there is no edge to sit on");
        assertNull(BedEdge.at(HX, HZ, 0, -1, HX + 1, HZ + 2), "a corner");
        assertNull(BedEdge.at(HX, HZ, 0, -1, HX, HZ + 1), "on the bed");
    }

    @Test
    void itLooksAwayFromTheBedOnEveryTile() {
        for (int[] to : WAYS) {
            for (BedEdge.Spot spot : BedEdge.exits(HX, HZ, to[0], to[1], null)) {
                assertSame(spot.edge(), BedEdge.at(HX, HZ, to[0], to[1], spot.x(), spot.z()), spot.toString());
                int[] in = BedMoves.towardBed(HX, HZ, to[0], to[1], spot.x(), spot.z());
                assertArrayEquals(new int[]{-in[0], -in[1]}, spot.edge().out(to[0], to[1]), spot.toString());
            }
        }
    }

    @Test
    void theEdgeItCameOverGoesFirstAndThePillowTilesLast() {
        for (int[] to : WAYS) {
            for (BedEdge came : new BedEdge[]{null, BedEdge.LEFT, BedEdge.RIGHT, BedEdge.FOOT}) {
                List<BedEdge.Spot> spots = BedEdge.exits(HX, HZ, to[0], to[1], came);
                assertEquals(5, spots.size());
                assertEquals(5, new HashSet<>(spots).size(), "a tile twice");
                if (came != null) assertSame(came, spots.get(0).edge());
                for (int i = 0; i < 5; i++) {
                    BedEdge.Spot spot = spots.get(i);
                    assertEquals(i >= 3, spot.pillow());
                    assertEquals(spot.pillow(), BedMoves.tile(HX, HZ, to[0], to[1], spot.x(), spot.z()) == BedMoves.Tile.SIDE_HEAD);
                }
            }
        }
    }

    @Test
    void inTheMiddleOfItsTileNothingIsCarriedAndBesideThePillowOneBlockAlongTheBed() {
        for (int[] to : WAYS) {
            for (BedEdge.Spot spot : BedEdge.exits(HX, HZ, to[0], to[1], null)) {
                double[] gap = spot.edge().gap(HX, HY, HZ, to[0], to[1], spot.x() + 0.5, HY, spot.z() + 0.5);
                double[] want = spot.pillow() ? new double[]{-to[0], 0, -to[1]} : new double[3];
                assertArrayEquals(want, gap, 1e-9, spot.toString());
            }
        }
    }

    /**
     * The hop, worked out by hand for the pillow in the north and the tile past the foot end: drawn lying, the body
     * hangs 24.24 - 14.5 = 9.74 px south of the head block's middle and 14 px over the floor; standing on the tile, 32 px
     * south of it and 14 px over the floor.
     */
    @Test
    void theHopIsCarriedTheWholeWayFromTheBedToTheTile() {
        double[] foot = BedEdge.hop(HX, HY, HZ, 0, -1, HX + 0.5, HY, HZ + 2.5, 1, false);
        assertArrayEquals(new double[]{0, 0, -22.26 / 16}, foot, 1e-9);
        double[] side = BedEdge.hop(HX, HY, HZ, 0, -1, HX + 1.5, HY, HZ + 1.5, 1, false);
        assertArrayEquals(new double[]{-1, 0, -6.26 / 16}, side, 1e-9);
        // The same bed turned round: the same way, turned round with it.
        double[] east = BedEdge.hop(HX, HY, HZ, 1, 0, HX - 1.5, HY, HZ + 0.5, 1, false);
        assertArrayEquals(new double[]{22.26 / 16, 0, 0}, east, 1e-9);
    }

    @Test
    void theOtherWaysToWakeAreForTheEdgeAndTheHopForWhoHasNone() {
        assertSame(BedMoves.Wake.BRISK, BedMoves.Wake.SPRING.over(true));
        assertSame(BedMoves.Wake.NORMAL, BedMoves.Wake.NORMAL.over(true));
        assertSame(BedMoves.Wake.SLOW, BedMoves.Wake.SLOW.over(true));
        for (BedMoves.Wake wake : BedMoves.Wake.values()) {
            assertSame(wake == BedMoves.Wake.LOW ? wake : BedMoves.Wake.SPRING, wake.over(false), wake.toString());
            assertEquals(wake.over(true).sits(), wake != BedMoves.Wake.LOW, wake.toString());
        }
        Set<String> clips = new HashSet<>();
        for (BedEdge edge : BedEdge.values()) {
            assertTrue(clips.add(edge.offClip) && clips.add(edge.onClip), edge.toString());
            assertEquals(BedMoves.OFF, BedMoves.clipTicks().get(edge.offClip));
            assertEquals(BedMoves.ON, BedMoves.clipTicks().get(edge.onClip));
        }
        // The yawn is over before the last ticks, in which a client turns the body for the hop (NpcEntity.drawBedReadyTurn).
        for (BedMoves.Ready ready : BedMoves.Ready.values()) {
            assertTrue(ready.yawnTicks() < ready.standingTicks() - BedMoves.READY_TURN - BedMoves.READY_LEAD, ready.toString());
        }
    }
}
