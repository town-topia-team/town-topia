package com.alex.test.village.villagers.tradesman.behavior;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class BoxReachTest {

    /** The barrel of the round in which he gave up (12-22). */
    private static final int BX = 12, BY = -60, BZ = 13;
    /** Where he stands, over the floor the barrel is on: a block lower, half a block lower, level, half a block higher. */
    private static final double[] HEIGHTS = {-1, -0.5, 0, 0.5};

    private record Cell(int x, double y, int z) {
        boolean middleReaches() { return BoxReach.from(x + 0.5, y, z + 0.5, BX, BY, BZ); }
        boolean anywhere() { return BoxReach.fromAnywhereIn(x, y, z, BX, BY, BZ); }
        double from(double px, double pz) { return (x + 0.5 - px) * (x + 0.5 - px) + (z + 0.5 - pz) * (z + 0.5 - pz); }
        /** Every place in it, both edges too, 5 cm apart. */
        boolean everyPlaceReaches() {
            for (int i = 0; i <= 20; i++) for (int j = 0; j <= 20; j++)
                if (!BoxReach.from(x + i / 20.0, y, z + j / 20.0, BX, BY, BZ)) return false;
            return true;
        }
    }

    private static List<Cell> round(double height) {
        List<Cell> cells = new ArrayList<>();
        for (int x = BX - 3; x <= BX + 3; x++) for (int z = BZ - 3; z <= BZ + 3; z++)
            if (x != BX || z != BZ) cells.add(new Cell(x, BY + height, z));
        return cells;
    }

    /** As {@code barrelStand} takes it, for one who comes from {@code px, pz}. */
    private static Cell chosen(List<Cell> cells, double px, double pz) {
        Cell best = null;
        boolean bestAnywhere = false;
        double bestDistance = Double.MAX_VALUE;
        for (Cell cell : cells) {
            if (!cell.middleReaches() || !BoxReach.better(cell.anywhere(), cell.from(px, pz), bestAnywhere, bestDistance)) continue;
            best = cell;
            bestAnywhere = cell.anywhere();
            bestDistance = cell.from(px, pz);
        }
        return best;
    }

    @Test
    void anywhereMeansFromEveryPlaceInTheCell() {
        for (double height : HEIGHTS)
            for (Cell cell : round(height)) assertEquals(cell.everyPlaceReaches(), cell.anywhere(), cell.toString());
    }

    @Test
    void fromWhereverHeComesHeReachesFromEveryPlaceInTheCellHeIsSentTo() {
        for (double height : HEIGHTS)
            for (double px = BX - 9.5; px <= BX + 10; px += 0.5) for (double pz = BZ - 9.5; pz <= BZ + 10; pz += 0.5) {
                Cell cell = chosen(round(height), px, pz);
                assertNotNull(cell);
                assertTrue(cell.everyPlaceReaches(), "from " + px + ", " + pz + " to " + cell);
            }
    }

    @Test
    void aCellHeReachesFromItsMiddleOnlyIsTakenWhenThereIsNoOther() {
        Random random = new Random(9);
        int onlyFromTheMiddle = 0;
        for (int round = 0; round < 4000; round++) {
            List<Cell> free = round(HEIGHTS[round % HEIGHTS.length]);
            free.removeIf(cell -> random.nextInt(8) > 0);
            Cell cell = chosen(free, BX + random.nextInt(19) - 9, BZ + random.nextInt(19) - 9);
            assertEquals(free.stream().anyMatch(Cell::middleReaches), cell != null);
            if (cell == null || cell.anywhere()) continue;
            onlyFromTheMiddle++;
            assertTrue(free.stream().noneMatch(Cell::anywhere));
        }
        assertTrue(onlyFromTheMiddle > 0);
    }

    /** From 6.5, 11.5 he was sent to the cell two over and two across, came in over its west edge and did not reach. */
    @Test
    void theCellHeGaveUpFrom() {
        Cell seen = new Cell(10, BY, 11);
        assertTrue(seen.middleReaches());
        assertFalse(seen.anywhere());
        for (int j = 0; j <= 20; j++) assertFalse(BoxReach.from(10 + 0.3, BY, 11 + j / 40.0, BX, BY, BZ));
        assertEquals(new Cell(10, BY, 12), chosen(round(0), 6.5, 11.5));
    }
}
