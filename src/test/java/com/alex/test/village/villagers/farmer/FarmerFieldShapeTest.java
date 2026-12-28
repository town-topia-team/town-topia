package com.alex.test.village.villagers.farmer;

import com.alex.test.village.villagers.farmer.FarmerPlanning.Point;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which tiles make one field, and how far a field may grow from its water. */
class FarmerFieldShapeTest {
    /** Ground level of the test fields: water lies in the ground (63), crops stand on it (64). */
    private static final int FEET = 64;
    private static final Point WATER = new Point(0, FEET - 1, 0);

    @Test
    void aFieldStopsAtAWallAcrossIt() {
        Set<Point> ground = rectangle(0, -3, 10, 3);
        ground.removeIf(tile -> tile.x() == 5);

        Set<Point> reached = FarmerPlanning.reachableFromWater(ground, Set.of(WATER));

        assertTrue(reached.contains(new Point(4, FEET, 3)));
        assertTrue(reached.stream().noneMatch(tile -> tile.x() > 5), "grew through the wall");
    }

    @Test
    void aFieldGoesRoundAWallWithAnOpenEnd() {
        Set<Point> ground = rectangle(0, -3, 10, 3);
        ground.removeIf(tile -> tile.x() == 5 && tile.z() < 3);

        assertEquals(ground, FarmerPlanning.reachableFromWater(ground, Set.of(WATER)));
    }

    /** A border whose corner block is missing used to let the field grow out through the gap. */
    @Test
    void aFieldDoesNotSlipOutBetweenTwoBlocksTouchingAtACorner() {
        Point inside = new Point(1, FEET, 0);
        Point outside = new Point(2, FEET, 1);

        Set<Point> reached = FarmerPlanning.reachableFromWater(Set.of(inside, outside), Set.of(WATER));

        assertEquals(Set.of(inside), reached);
    }

    @Test
    void aFieldClimbsOneBlockButNotTwo() {
        Point beside = new Point(1, FEET, 0);
        Point oneUp = new Point(2, FEET + 1, 0);
        Point threeUp = new Point(3, FEET + 3, 0);

        Set<Point> reached = FarmerPlanning.reachableFromWater(Set.of(beside, oneUp, threeUp), Set.of(WATER));

        assertEquals(Set.of(beside, oneUp), reached);
    }

    @Test
    void groundWithNoWaterBesideItIsNotReached() {
        assertTrue(FarmerPlanning.reachableFromWater(rectangle(0, 0, 4, 4), Set.of()).isEmpty());
        assertTrue(FarmerPlanning.reachableFromWater(rectangle(2, 0, 4, 4), Set.of(WATER)).isEmpty());
    }

    /** One missing column is a water channel inside a field; two are a path between two fields. */
    @Test
    void aFieldIsCutInTwoByAPathTwoWideButNotByAChannel() {
        assertEquals(1, FarmerPlanning.connectedComponents(cut(12, 5, 6, 1)).size());
        assertEquals(2, FarmerPlanning.connectedComponents(cut(12, 5, 6, 2)).size());
        assertEquals(2, FarmerPlanning.connectedComponents(cut(12, 5, 6, 3)).size());
    }

    /** Rows with a channel between them are one field, but each keeps its own crop. */
    @Test
    void rowsBesideAChannelAreOneFieldWithTwoPlots() {
        Set<Point> rows = cut(12, 5, 6, 1);

        assertEquals(1, FarmerPlanning.connectedComponents(rows).size());
        assertEquals(2, FarmerPlanning.tightlyConnectedComponents(rows).size());
    }

    /** However a field is cut up, every tile ends in exactly one of the pieces. */
    @Test
    void groupingLosesNoTileAndCountsNoneTwice() {
        Random random = new Random(20261228L);
        for (int round = 0; round < 500; round++) {
            List<Point> tiles = new ArrayList<>();
            int count = random.nextInt(150);
            for (int i = 0; i < count; i++) {
                tiles.add(new Point(random.nextInt(30) - 15, FEET + random.nextInt(3), random.nextInt(30) - 15));
            }
            assertEachTileOnce(tiles, FarmerPlanning.connectedComponents(tiles), "fields, round " + round);
            assertEachTileOnce(tiles, FarmerPlanning.tightlyConnectedComponents(tiles), "plots, round " + round);
        }
    }

    private static void assertEachTileOnce(List<Point> tiles, List<Set<Point>> groups, String what) {
        Set<Point> seen = new HashSet<>();
        for (Set<Point> group : groups) {
            assertFalse(group.isEmpty(), what);
            for (Point tile : group) assertTrue(seen.add(tile), what + ": " + tile + " is in two groups");
        }
        assertEquals(new HashSet<>(tiles), seen, what);
    }

    /** Crop tiles from (x, z) to (toX, toZ), both included. */
    private static Set<Point> rectangle(int x, int z, int toX, int toZ) {
        Set<Point> tiles = new HashSet<>();
        for (int atX = x; atX <= toX; atX++) {
            for (int atZ = z; atZ <= toZ; atZ++) tiles.add(new Point(atX, FEET, atZ));
        }
        return tiles;
    }

    /** A field {@code length} x {@code width} without the {@code gap} columns from {@code at} on. */
    private static Set<Point> cut(int length, int width, int at, int gap) {
        Set<Point> tiles = rectangle(0, 0, length - 1, width - 1);
        tiles.removeIf(tile -> tile.x() >= at && tile.x() < at + gap);
        return tiles;
    }
}
