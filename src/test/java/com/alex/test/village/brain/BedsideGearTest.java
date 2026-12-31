package com.alex.test.village.brain;

import com.alex.test.village.brain.BedsideGear.Kind;
import com.alex.test.village.brain.BedsideGear.Pile;
import com.alex.test.village.brain.BedsideGear.Spot;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Where a sleeper's things go beside its bed (docs/features/guard/2026-12-30-gear-beside-bed.md), in rooms drawn as letters. */
class BedsideGearTest {

    private static final int BOTH = BedsideGear.SHIELD | BedsideGear.WEAPON;
    private static final int SOUTH = 0, WEST = 1, NORTH = 2, EAST = 3;

    /** # wall, . floor, , carpet, B bed, c chest, t somebody's things on free floor; @ the villager. Up is north. */
    private record Room(List<String> rows) implements BedsideGear.Room {
        static Room of(String... rows) {
            return new Room(List.of(rows));
        }

        char at(int x, int z) {
            return z < 0 || z >= rows.size() || x < 0 || x >= rows.get(z).length() ? ' ' : rows.get(z).charAt(x);
        }

        int[] self() {
            for (int z = 0; z < rows.size(); z++) if (rows.get(z).indexOf('@') >= 0) return new int[]{rows.get(z).indexOf('@'), z};
            throw new IllegalStateException();
        }

        @Override public boolean free(int x, int z) { return ".,@t".indexOf(at(x, z)) >= 0; }
        @Override public boolean wall(int x, int z, int way) { return at(x, z) == '#'; }
        @Override public boolean taken(int x, int z) { return at(x, z) == 't'; }
        @Override public boolean carpet(int x, int z) { return at(x, z) == ','; }

        Spot choose(int toBed, int toPillow, int wants, boolean armor, boolean floorToo) {
            return BedsideGear.choose(this, self()[0], self()[1], toBed, toPillow, wants, armor, floorToo);
        }
    }

    @Test
    void theWallBehindThePillowComesFirst() {
        Spot spot = Room.of("#####", "#B..#", "#B@.#", "#...#", "#####").choose(WEST, NORTH, BOTH, true, true);
        assertEquals(Kind.FAR, spot.kind());
        assertEquals(NORTH, spot.way());
        assertEquals(2, spot.gearX());
        assertEquals(1, spot.gearZ());
        spot = Room.of("###", "#B#", "#B@", "###").choose(WEST, NORTH, BOTH, true, true);
        assertEquals(SOUTH, spot.way(), "a nook: the wall at its left, the armor before the one at its right");
        assertEquals(Pile.CLOSE, spot.pile());
    }

    @Test
    void besideThePillowItsOwnWall() {
        Spot spot = Room.of("#####", "#B@.#", "#B..#", "#...#", "#####").choose(WEST, NORTH, BOTH, true, true);
        assertNotEquals(Pile.NONE, spot.pile(), "the wall at its right is left to the armor");
        assertNotEquals(NORTH, spot.way());
        spot = Room.of("#####", "#@B.#", "#.B.#", "#...#", "#####").choose(EAST, NORTH, BOTH, true, true);
        assertEquals(Kind.WALL, spot.kind());
        assertEquals(NORTH, spot.way(), "here the wall is at its left");
        assertEquals(Pile.BESIDE, spot.pile());
        // Without armor the pillow's wall is as good as any.
        assertEquals(NORTH, Room.of("#####", "#B@.#", "#B..#", "#...#", "#####").choose(WEST, NORTH, BOTH, false, true).way());
    }

    @Test
    void notInFrontOfAChestNorOnAnothersThings() {
        assertNotEquals(NORTH, Room.of("##c##", "#B..#", "#B@.#", "#...#", "#####").choose(WEST, NORTH, BOTH, false, true).way());
        Spot spot = Room.of("#####", "#Bt.#", "#B@.#", "#...#", "#####").choose(WEST, NORTH, BOTH, false, true);
        assertFalse(spot.gearX() == 2 && spot.gearZ() == 1, "another guard's sword stands there");
    }

    @Test
    void withoutAWallAGuardUsesTheFloorAndAWorkerLeavesIt() {
        Room open = Room.of(".......", ".......", "...B...", "...B@..", ".......", ".......", ".......");
        assertEquals(Kind.FLOOR, open.choose(WEST, NORTH, BOTH, true, true).kind());
        assertNull(open.choose(WEST, NORTH, BedsideGear.WEAPON, false, false));
        assertNull(Room.of("ccc", "cBc", "c@c", "ccc").choose(NORTH, NORTH, BOTH, false, true), "no room at all: hidden as before");
    }

    @Test
    void theArmorLiesAtItsRightHandAndNeverUnderTheSword() {
        Random random = new Random(7);
        int found = 0;
        for (int round = 0; round < 20000; round++) {
            char[][] room = new char[7][7];
            for (char[] row : room) for (int x = 0; x < 7; x++) row[x] = ".....##ct,".charAt(random.nextInt(10));
            room[3][3] = '@';
            int toBed = random.nextInt(4), toPillow = random.nextInt(4);
            room[3 + BedsideGear.stepZ(toBed)][3 + BedsideGear.stepX(toBed)] = 'B';
            Room drawn = new Room(java.util.Arrays.stream(room).map(String::new).toList());
            Spot spot = drawn.choose(toBed, toPillow, BOTH, true, true);
            if (spot == null) continue;
            found++;
            assertTrue(BedsideGear.stillFits(drawn, spot), "just chosen: " + spot);
            assertEquals(spot, Spot.of(3, 3, spot.code() | BOTH), "sent and read again");
            assertNotEquals(0, spot.code());
            assertEquals(0, spot.code() & BOTH, "nothing is there yet");
            if (spot.pile() != Pile.NONE) {
                assertTrue(drawn.free(spot.pileX(), spot.pileZ()), "armor in a block");
                assertFalse(drawn.taken(spot.pileX(), spot.pileZ()), "armor on somebody else's things");
            }
            if (spot.kind() != null) {
                assertNotEquals(toBed, spot.way(), "never on the bed");
                assertFalse(drawn.taken(spot.gearX(), spot.gearZ()));
                assertTrue(drawn.free(spot.gearX(), spot.gearZ()));
                int right = toBed + 1 & 3;
                if (spot.pile() == Pile.BESIDE && spot.kind() == Kind.FLOOR) assertNotEquals(right, spot.way(), "armor on the sword");
                if (spot.pile() == Pile.CLOSE && spot.kind() == Kind.WALL) assertNotEquals(right, spot.way());
            }
        }
        assertTrue(found > 15000, "only " + found);
    }

    @Test
    void theArmorKeepsOffAnothersThings() {
        Spot spot = Room.of("#####", "#Bt.#", "#B@.#", "#...#", "#####").choose(WEST, NORTH, BOTH, true, true);
        assertNotEquals(Pile.BESIDE, spot.pile(), "another guard's shield leans on the tile at its right");
        // Put there afterwards, by whatever way: noticed, also by one with nothing but armor.
        spot = Room.of("#####", "#B..#", "#B@.#", "#...#", "#####").choose(WEST, NORTH, 0, true, true);
        assertEquals(Pile.BESIDE, spot.pile());
        assertTrue(BedsideGear.stillFits(Room.of("#####", "#B..#", "#B@.#", "#...#", "#####"), spot));
        assertFalse(BedsideGear.stillFits(Room.of("#####", "#Bt.#", "#B@.#", "#...#", "#####"), spot));
    }

    @Test
    void aShieldFlatOnTheFloorKeepsItsOwnTileAndItsArmorClear() {
        // The open middle of a hall: no wall in reach.
        Room hall = Room.of("#########", "#.......#", "#.......#", "#..B....#", "#..B@...#", "#.......#", "#.......#", "#.......#", "#########");
        Spot spot = hall.choose(WEST, NORTH, BOTH, true, true);
        assertEquals(Kind.FLOOR, spot.kind());
        assertTrue(spot.tiles().stream().anyMatch(tile -> tile[0] == spot.x() && tile[1] == spot.z()), "it reaches back over that one");
        // The tile at its right is somebody's: the heap on its own tile is not under a shield that lies behind it.
        Room full = Room.of("#########", "#.......#", "#.......#", "#..Bt...#", "#..B@...#", "#.......#", "#.......#", "#.......#", "#########");
        Spot tight = full.choose(WEST, NORTH, BOTH, true, true);
        assertEquals(Kind.FLOOR, tight.kind());
        assertFalse(tight.pile() == Pile.CLOSE && tight.way() == EAST, "the shield on its boots");
        assertEquals(Pile.CLOSE, tight.pile(), "the floor at its left is free for the shield");
    }

    /** A narrow barracks that fills up: whoever comes later keeps off the tiles of those before, and nobody has to move again. */
    @Test
    void inAFullBarracksNobodysThingsShareATile() {
        Random random = new Random(11);
        int shared = 0, laid = 0, flat = 0;
        for (int round = 0; round < 4000; round++) {
            int size = round % 2 == 0 ? 6 : 9;
            char[][] room = new char[size][size];
            for (int z = 0; z < size; z++) for (int x = 0; x < size; x++)
                room[z][x] = x == 0 || z == 0 || x == size - 1 || z == size - 1 ? '#' : "....,c".charAt(random.nextInt(6));
            Room drawn = new Room(java.util.Arrays.stream(room).map(String::new).toList());
            java.util.Map<Integer, java.util.Set<List<Integer>>> things = new java.util.HashMap<>();
            java.util.Map<Integer, Spot> spots = new java.util.HashMap<>();
            for (int who = 0; who < size - 2; who++) {
                int x = size == 6 ? 1 + random.nextInt(4) : 3 + random.nextInt(3), z = size == 6 ? 1 + random.nextInt(4) : 3 + random.nextInt(3), toBed = random.nextInt(4);
                Spot spot = BedsideGear.choose(but(drawn, things, who), x, z, toBed, random.nextInt(4), BOTH, true, true);
                if (spot == null) continue;
                java.util.Set<List<Integer>> tiles = new java.util.HashSet<>();
                for (int[] tile : spot.tiles()) tiles.add(List.of(tile[0], tile[1]));
                if (spot.kind() == Kind.FLOOR) flat++;
                things.put(who, tiles);
                spots.put(who, spot);
            }
            java.util.Set<List<Integer>> all = new java.util.HashSet<>();
            for (var tiles : things.values()) for (var tile : tiles) {
                laid++;
                if (!all.add(tile)) shared++;
            }
            for (var each : spots.entrySet()) assertTrue(BedsideGear.stillFits(but(drawn, things, each.getKey()), each.getValue()), "moved for nothing");
        }
        assertEquals(0, shared, "of " + laid);
        assertTrue(laid > 8000, "only " + laid);
        assertTrue(flat > 1000, "only " + flat + " flat on the floor");
    }

    /** {@code room} as {@code who} finds it: with everybody's things but its own. */
    private static BedsideGear.Room but(Room room, java.util.Map<Integer, java.util.Set<List<Integer>>> things, int who) {
        return new BedsideGear.Room() {
            @Override public boolean free(int x, int z) { return room.free(x, z); }
            @Override public boolean wall(int x, int z, int way) { return room.wall(x, z, way); }
            @Override public boolean carpet(int x, int z) { return room.carpet(x, z); }
            @Override public boolean taken(int x, int z) {
                return things.entrySet().stream().anyMatch(each -> each.getKey() != who && each.getValue().contains(List.of(x, z)));
            }
        };
    }

    @Test
    void aWallTakenAwayIsNoticed() {
        Spot spot = Room.of("#####", "#B..#", "#B@.#", "#...#", "#####").choose(WEST, NORTH, BOTH, true, true);
        assertFalse(BedsideGear.stillFits(Room.of("##.##", "#B..#", "#B@.#", "#...#", "#####"), spot));
        assertFalse(BedsideGear.stillFits(Room.of("#####", "#Bc.#", "#B@.#", "#...#", "#####"), spot));
    }

    @Test
    void theWaysAreMinecrafts() {
        assertEquals(SOUTH, BedsideGear.wayOf(0, 1));
        assertEquals(WEST, BedsideGear.wayOf(-1, 0));
        assertEquals(NORTH, BedsideGear.wayOf(0, -1));
        assertEquals(EAST, BedsideGear.wayOf(1, 0));
        assertEquals(-1, BedsideGear.wayOf(1, 1));
    }

    @Test
    void nothingStandsInTheWallNorUnderTheFloor() {
        for (Kind kind : Kind.values()) {
            double wall = kind == Kind.WALL ? 8 : 24;
            BedsideGear.Place shield = BedsideGear.shield(kind);
            double lean = Math.toRadians(shield.lean());
            assertTrue(shield.up() - 11 * Math.cos(lean) >= -0.01, kind + " shield in the floor");
            assertTrue(shield.ahead() + 11 * Math.sin(lean) <= Math.max(wall, 25.01), kind + " shield in the wall");
            for (boolean sword : new boolean[]{true, false}) {
                BedsideGear.Place tool = BedsideGear.tool(kind, false, sword);
                lean = Math.toRadians(tool.lean());
                assertTrue(tool.up() - 9 * Math.cos(lean) >= -0.01, kind + " tool in the floor");
                if (kind != Kind.FLOOR) assertTrue(tool.ahead() + 9 * Math.sin(lean) <= wall, kind + " tool in the wall");
                assertTrue(tool.right() - shield.right() > 6 + 1, "beside the shield, not in it");
            }
        }
    }

    @Test
    void eachThingChangesPlaceOnceInAMove() {
        for (boolean down : new boolean[]{true, false}) {
            int seen = 0;
            for (int tick = 1; tick <= BedsideGear.moveTicks(); tick++) {
                int thing = BedsideGear.changesAt(tick, down);
                assertEquals(0, seen & thing, "twice");
                seen |= thing;
            }
            assertEquals(BOTH, seen);
        }
    }

    @Test
    void bothWaysComeUp() {
        for (Kind kind : Kind.values()) {
            for (boolean down : new boolean[]{true, false}) {
                int other = 0;
                for (int day = 0; day < 40; day++) if (BedsideGear.otherWay(new UUID(day * 31L, 5), 24000L * day + 13000, kind, down)) other++;
                assertTrue(other > 5 && other < 35, kind + " " + other + " of 40");
            }
        }
    }
}
