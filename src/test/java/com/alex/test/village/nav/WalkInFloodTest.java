package com.alex.test.village.nav;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.BiPredicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The raiders' walk-in map: which ground leads to the village, how far, and to which door. */
class WalkInFloodTest {

    /** A flat world drawn as text: '#' no tile, '.' ground, 'D' a door tile, 'o' ground beside a door. */
    private static ToyWorld world(String... rows) {
        ToyWorld w = new ToyWorld();
        for (int z = 0; z < rows.length; z++) {
            for (int x = 0; x < rows[z].length(); x++) {
                if (rows[z].charAt(x) != '#') w.add(x, 0, z);
            }
        }
        for (ToyWorld.Tile t : w.tiles) {
            ToyWorld.Tile east = w.at(t.x + 1, 0, t.z);
            ToyWorld.Tile south = w.at(t.x, 0, t.z + 1);
            if (east != null) ToyWorld.link(t, east);
            if (south != null) ToyWorld.link(t, south);
        }
        return w;
    }

    private static WalkInFlood.Ground<ToyWorld.Tile> ground(BiPredicate<ToyWorld.Tile, ToyWorld.Tile> walks) {
        return new WalkInFlood.Ground<>() {
            @Override
            public ToyWorld.Tile[] beside(ToyWorld.Tile tile) {
                return tile.neighbours.toArray(new ToyWorld.Tile[0]);
            }

            @Override
            public boolean canWalk(ToyWorld.Tile from, ToyWorld.Tile to) {
                return !from.dropOnlyFrom.contains(to) && walks.test(from, to);
            }
        };
    }

    private static final WalkInFlood.Ground<ToyWorld.Tile> OPEN = ground((a, b) -> true);

    private static int stepsAt(WalkInFlood<ToyWorld.Tile> flood, ToyWorld.Tile tile) {
        int i = flood.tiles().indexOf(tile);
        return i < 0 ? -1 : flood.steps(i);
    }

    private static int doorAt(WalkInFlood<ToyWorld.Tile> flood, ToyWorld.Tile tile) {
        return flood.door(flood.tiles().indexOf(tile));
    }

    @Test
    void countsTheWalkRoundAWallNotTheStraightLine() {
        ToyWorld w = world(
                ".....",
                "####.",
                ".....");
        WalkInFlood<ToyWorld.Tile> flood = WalkInFlood.of(List.of(List.of(w.at(0, 0, 0))), OPEN, 1000);
        assertNotNull(flood);
        assertEquals(0, stepsAt(flood, w.at(0, 0, 0)));
        assertEquals(10, stepsAt(flood, w.at(0, 0, 2)), "two blocks off as the crow flies, ten to walk");
    }

    @Test
    void groundAcrossARiverIsNotReached() {
        ToyWorld w = world("...#...");
        WalkInFlood<ToyWorld.Tile> flood = WalkInFlood.of(List.of(List.of(w.at(0, 0, 0))), OPEN, 1000);
        assertEquals(2, stepsAt(flood, w.at(2, 0, 0)));
        assertEquals(-1, stepsAt(flood, w.at(4, 0, 0)));
    }

    @Test
    void aLedgeRaidersCanDropDownLeadsInButOneTheyCannotClimbDoesNot() {
        ToyWorld w = new ToyWorld();
        ToyWorld.Tile door = w.add(0, 0, 0);
        ToyWorld.Tile above = w.add(1, 3, 0);
        ToyWorld.Tile below = w.add(-1, -3, 0);
        ToyWorld.dropInto(above, door);
        ToyWorld.dropInto(door, below);
        WalkInFlood<ToyWorld.Tile> flood = WalkInFlood.of(List.of(List.of(door)), OPEN, 1000);
        assertEquals(1, stepsAt(flood, above));
        assertEquals(-1, stepsAt(flood, below));
    }

    @Test
    void aVillageOfOneHouseIsItsStreetNotItsRoom() {
        ToyWorld w = world(
                "..",
                "D#",
                "...");
        ToyWorld.Tile shut = w.at(0, 0, 1);
        List<List<ToyWorld.Tile>> doors = List.of(List.of(w.at(0, 0, 0), w.at(0, 0, 2)));
        WalkInFlood<ToyWorld.Tile> flood = WalkInFlood.of(doors, ground((a, b) -> a != shut && b != shut), 1000);
        assertSame(w.at(0, 0, 2), flood.doorTile(0));
    }

    @Test
    void theDeadComeToTheOutsideOfADoorNotToTheRoomBehindIt() {
        // Two houses (rooms of two tiles) whose doors D nobody may pass; the street runs below.
        ToyWorld w = world(
                "..#..",
                "D###D",
                ".....");
        ToyWorld.Tile west = w.at(0, 0, 1), east = w.at(4, 0, 1);
        WalkInFlood.Ground<ToyWorld.Tile> dead = ground((a, b) -> b != west && b != east && a != west && a != east);
        // Each door offers the tile inside first, as the nearest-tile search did.
        List<List<ToyWorld.Tile>> doors = List.of(
                List.of(w.at(0, 0, 0), w.at(0, 0, 2)),
                List.of(w.at(4, 0, 0), w.at(4, 0, 2)));
        WalkInFlood<ToyWorld.Tile> flood = WalkInFlood.of(doors, dead, 1000);
        assertSame(w.at(0, 0, 2), flood.doorTile(0));
        assertSame(w.at(4, 0, 2), flood.doorTile(1));
        assertEquals(-1, stepsAt(flood, w.at(0, 0, 0)), "the room is no part of the way in");
        assertEquals(2, stepsAt(flood, w.at(2, 0, 2)));
    }

    @Test
    void theVillageIsWhereMostDoorsAreNotALoneHutAcrossTheWater() {
        // The hut's door is listed first (nearest the middle), the three houses stand on the other shore.
        ToyWorld w = world("...##........");
        List<List<ToyWorld.Tile>> doors = List.of(
                List.of(w.at(0, 0, 0)), List.of(w.at(6, 0, 0)), List.of(w.at(8, 0, 0)), List.of(w.at(10, 0, 0)));
        WalkInFlood<ToyWorld.Tile> flood = WalkInFlood.of(doors, OPEN, 1000);
        assertNull(flood.doorTile(0));
        assertNotNull(flood.doorTile(1));
        assertEquals(-1, stepsAt(flood, w.at(2, 0, 0)));
        assertEquals(2, stepsAt(flood, w.at(12, 0, 0)));
        assertEquals(3, doorAt(flood, w.at(12, 0, 0)), "it leads to the door nearest on foot");
    }

    @Test
    void noDoorTilesNoWayIn() {
        assertNull(WalkInFlood.of(List.of(), OPEN, 1000));
        assertNull(WalkInFlood.of(List.of(List.<ToyWorld.Tile>of()), OPEN, 1000));
    }

    @Test
    void everyReachedTileHasANeighbourOneStepNearer() {
        Random rng = new Random(12);
        for (int round = 0; round < 40; round++) {
            String[] rows = new String[24];
            for (int z = 0; z < rows.length; z++) {
                StringBuilder row = new StringBuilder();
                for (int x = 0; x < 24; x++) row.append(rng.nextInt(100) < 30 ? '#' : '.');
                rows[z] = row.toString();
            }
            ToyWorld w = world(rows);
            // Some steps only go down.
            for (ToyWorld.Tile t : w.tiles) {
                for (ToyWorld.Tile n : new ArrayList<>(t.neighbours)) {
                    if (rng.nextInt(100) < 5 && !t.dropOnlyFrom.contains(n)) n.dropOnlyFrom.add(t);
                }
            }
            List<List<ToyWorld.Tile>> doors = new ArrayList<>();
            for (int i = 0; i < 6; i++) doors.add(List.of(w.tiles.get(rng.nextInt(w.tiles.size()))));
            WalkInFlood<ToyWorld.Tile> flood = WalkInFlood.of(doors, OPEN, 100000);
            for (int i = 0; i < flood.tiles().size(); i++) {
                ToyWorld.Tile t = flood.tiles().get(i);
                if (flood.steps(i) == 0) continue;
                boolean nearer = false;
                for (ToyWorld.Tile n : t.neighbours) {
                    nearer |= OPEN.canWalk(t, n) && stepsAt(flood, n) == flood.steps(i) - 1;
                }
                assertTrue(nearer, "round " + round + " tile " + t);
            }
        }
    }
}
