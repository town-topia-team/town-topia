package com.alex.test.entity.merchant.stall;

import com.alex.test.entity.merchant.MerchantKind;
import com.alex.test.entity.merchant.stall.StallFrame.Dir;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class StallFitTest {

    /**
     * A stall drawn as rows (north at the top, x to the right): {@code #} solid, {@code .} floor, {@code B} barrel,
     * {@code c} counter on the floor (open stall, no barrel), {@code D} the door's inside tile, {@code E} an entry
     * (open stall edge), {@code o} ground outside a person can stand on, {@code d} the door's inside tile a step off
     * the floor level, {@code h} furniture (a chest, a bed: not floor, not a wall a sign hangs on), a space nothing.
     */
    static StallSpace grid(boolean room, Dir openFacing, String... rows) {
        Set<Tile> floor = new HashSet<>(), walls = new HashSet<>(), entries = new HashSet<>(), outside = new HashSet<>();
        Tile counter = null, door = null;
        boolean barrel = false;
        for (int z = 0; z < rows.length; z++)
            for (int x = 0; x < rows[z].length(); x++) {
                Tile t = new Tile(x, z);
                switch (rows[z].charAt(x)) {
                    case '#' -> walls.add(t);
                    case '.' -> floor.add(t);
                    case 'B' -> { counter = t; barrel = true; }
                    case 'c' -> { counter = t; floor.add(t); }
                    case 'D' -> { door = t; floor.add(t); entries.add(t); }
                    case 'E' -> { floor.add(t); entries.add(t); }
                    case 'o' -> outside.add(t);
                    case 'd' -> door = t;
                    case 'h' -> walls.add(t);
                    default -> { }
                }
            }
        if (room && door != null && entries.isEmpty()) entries.add(door);
        return new StallSpace(floor, counter, barrel, room, door, entries, openFacing, walls, outside);
    }

    static StallSpace openSquare(boolean barrel) {
        return grid(false, Dir.SOUTH,
                "EEEEE",
                "E...E",
                barrel ? "E.B.E" : "E.c.E",
                "E...E",
                "EEEEE");
    }

    @Test
    void openSquareWithBarrelGetsFull() {
        for (MerchantKind kind : MerchantKind.values()) {
            StallPlan p = StallFit.fit(openSquare(true), kind);
            assertEquals("full", p.layout().name(), kind + " " + p.why());
            assertEquals(Dir.SOUTH, p.frame().forward());
            assertEquals(new Tile(2, 1), p.frame().stand());
            assertFalse(p.goods().contains(new Tile(2, 3)), "customer tile clear");
        }
    }

    @Test
    void openStallWithoutBarrelNeverUsesSmallest() {
        StallPlan p = StallFit.fit(grid(false, Dir.SOUTH,
                "#E#",
                "#.#",
                "#c#",
                "#E#"), MerchantKind.MINI);
        assertSame(StallLayouts.FALLBACK, p.layout(), p.why().toString());
        assertEquals(new Tile(1, 1), p.frame().stand());
        assertTrue(p.why().stream().anyMatch(w -> w.startsWith("smallest") && w.contains("no barrel")), p.why().toString());
    }

    @Test
    void heNeverClimbsOverHisCounter() {
        // 12-07 film: walking in, the path finder hopped him over the barrel to the stand behind it
        StallSpace room = grid(true, null, ROOM);
        assertEquals(java.util.Set.of(room.counter()), room.offLimits());
        assertTrue(openSquare(false).offLimits().isEmpty(), "no barrel: he trades over the middle tile and may cross it");
    }

    static final String[] ROOM = {
            "#######",
            "#.....#",
            "#..B..#",
            "#.....#",
            "#..D..#",
            "#######"};

    @Test
    void roomBarrelFacesTheDoor() {
        StallPlan p = StallFit.fit(grid(true, null, ROOM), MerchantKind.MINI);
        assertEquals(Dir.SOUTH, p.frame().forward());
        assertEquals(new Tile(3, 1), p.frame().stand());
        assertEquals("full", p.layout().name());
        assertFalse(p.goods().contains(new Tile(3, 3)));
        assertTrue(p.keepClear().contains(new Tile(3, 3)));
        assertTrue(p.keepClear().contains(new Tile(3, 4)));
    }

    @Test
    void midHangsRugsOnAWall() {
        StallPlan p = StallFit.fit(grid(true, null, ROOM), MerchantKind.MID);
        assertEquals("smallest", p.layout().name(), p.why().toString());
        assertEquals("hang", p.variant());
        StallPlan open = StallFit.fit(grid(false, Dir.SOUTH,
                "E#E",
                "E.E",
                "EBE",
                "E.E"), MerchantKind.MID);
        assertEquals("smallest", open.layout().name(), open.why().toString());
        assertEquals("hang", open.variant());
    }

    @Test
    void barrelAgainstWallStandsBeside() {
        StallPlan p = StallFit.fit(grid(true, null,
                "#######",
                "#..B..#",
                "#.....#",
                "#.....#",
                "#..D..#",
                "#######"), MerchantKind.MINI);
        Tile stand = p.frame().stand();
        assertTrue(stand.equals(new Tile(2, 1)) || stand.equals(new Tile(4, 1)), stand.toString());
        assertEquals(new Tile(3, 1), p.frame().barrel(), "he faces across the barrel");
        assertFalse(p.goods().contains(new Tile(3, 2)), "the customer tile stays clear");
        assertNotSame(StallLayouts.FALLBACK, p.layout());
    }

    @Test
    void shopWindow() {
        StallPlan p = StallFit.fit(grid(true, null,
                "#######",
                "#.....#",
                "#D....#",
                "#.....#",
                "###B###",
                "ooooooo"), MerchantKind.MINI);
        assertEquals(Dir.SOUTH, p.frame().forward());
        assertEquals(new Tile(3, 3), p.frame().stand());
        assertEquals("smaller", p.layout().name(), p.why().toString());
    }

    @Test
    void furnitureBesideTheBarrelIsNotAShopWindow() {
        // review 12-07: a chest (or a bed, a slab, a lower tile) next to the barrel made him face it
        StallPlan p = StallFit.fit(grid(true, null,
                "#######",
                "#.....#",
                "#..Bh.#",
                "#.....#",
                "#..D..#",
                "#######"), MerchantKind.MINI);
        assertEquals(Dir.SOUTH, p.frame().forward(), p.why().toString());
        StallPlan open = StallFit.fit(grid(true, null,
                "#######",
                "#.....#",
                "#..B .#",
                "#.....#",
                "#..D..#",
                "#######"), MerchantKind.MINI);
        assertEquals(Dir.SOUTH, open.frame().forward(), "a gap he cannot stand in is not the street: " + open.why());
    }

    @Test
    void doorAStepOffTheFloorStillFindsCustomers() {
        // review 12-07: the door's inside tile a step up: no path from it, and every layout fell back
        StallPlan p = StallFit.fit(grid(true, null,
                "#######",
                "#.....#",
                "#..B..#",
                "#.....#",
                "#..E..#",
                "###d###"), MerchantKind.MID);
        assertEquals(Dir.SOUTH, p.frame().forward(), p.why().toString());
        assertNotSame(StallLayouts.FALLBACK, p.layout(), p.why().toString());
    }

    @Test
    void neverUsesDoorTile() {
        StallPlan p = StallFit.fit(grid(true, null,
                "######",
                "#B..D#",
                "######"), MerchantKind.LARGE);
        assertNotEquals(new Tile(4, 1), p.frame().stand());
        assertFalse(p.goods().contains(new Tile(4, 1)));
        assertSame(StallLayouts.FALLBACK, p.layout());
    }

    @Test
    void keepsTheWayIn() {
        StallPlan p = StallFit.fit(grid(false, Dir.SOUTH,
                "EEEEE",
                ".....",
                "#.B.#",
                "#...#",
                "#####"), MerchantKind.LARGE);
        assertEquals("smallest", p.layout().name(), p.why().toString());
        assertTrue(p.why().stream().anyMatch(w -> w.startsWith("full") && w.contains("blocks the way in")), p.why().toString());
    }

    @Test
    void otherLevelsDoNotCount() {
        Map<Tile, Integer> y = new HashMap<>();
        y.put(new Tile(0, 0), 64);
        y.put(new Tile(1, 0), 65);
        y.put(new Tile(2, 0), 64);
        assertEquals(Set.of(new Tile(0, 0), new Tile(2, 0)), StallSpace.onLevel(y, 64));
    }
}
