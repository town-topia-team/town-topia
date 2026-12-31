package com.alex.test.village.villagers.builder.behavior;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The Builder's next cell and next spot (round 22 of the 12-28 plan). */
class StretchTest {
    private static Stretch.Cell cell(int index, int x, int y, int z) {
        return new Stretch.Cell(index, x, y, z, true, true);
    }

    @Test
    void aWallGoesFromOneEndToTheOther() {
        // At 0,0,0 facing south, three cells of a wall before him: an end first, then along it.
        List<Stretch.Cell> row = new ArrayList<>(List.of(cell(0, -1, 0, 1), cell(1, 0, 0, 1), cell(2, 1, 0, 1)));
        List<Integer> order = new ArrayList<>();
        float yaw = 10;
        while (!row.isEmpty()) {
            Stretch.Cell next = Stretch.next(0, 0, 0, row, yaw, true);
            order.add(next.x());
            row.remove(next);
            yaw = com.alex.test.animation.BuilderMove.yawTo(next.x(), next.z());
        }
        assertEquals(List.of(-1, 0, 1), order);
    }

    @Test
    void whatLeavesHimOnHisKneeComesFirst() {
        Stretch.Cell low = cell(0, 1, 0, 0), high = new Stretch.Cell(1, 0, 0, 1, true, false);
        assertEquals(low, Stretch.next(0, 0, 0, List.of(high, low), 0, true));
        assertEquals(high, Stretch.next(0, 0, 0, List.of(high, low), -90, false));
        assertNull(Stretch.next(0, 0, 0, List.of(), 0, false));
    }

    @Test
    void neverTheCellHeIsInNorTheFloorUnderHim() {
        for (int dy = -1; dy <= 1; dy++) for (boolean placing : new boolean[]{true, false}) {
            assertFalse(Stretch.byHand(5, 64, 5, new Stretch.Cell(0, 5, 64 + dy, 5, placing, false)));
        }
        assertTrue(Stretch.byHand(5, 64, 5, cell(0, 6, 63, 5)));
        assertFalse(Stretch.byHand(5, 64, 5, cell(0, 7, 64, 5)));
        assertTrue(Stretch.heaves(5, 64, 5, cell(0, 9, 67, 5)));
        assertFalse(Stretch.heaves(5, 64, 5, cell(0, 10, 67, 5)));
        assertFalse(Stretch.heaves(5, 64, 5, cell(0, 5, 67, 5)));
    }

    @Test
    void everyBuildableCellIsDoneOnce() {
        Random random = new Random(22);
        for (int round = 0; round < 300; round++) {
            List<Stretch.Cell> open = new ArrayList<>();
            for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) if (random.nextInt(3) == 0) open.add(cell(x * 8 + z, x, 0, z));
            int cells = open.size(), done = 0, fx = -1, fz = -1;
            List<int[]> ground = new ArrayList<>();
            for (int x = -2; x < 10; x++) for (int z = -2; z < 10; z++) ground.add(new int[]{x, z});
            while (!open.isEmpty()) {
                int hx = fx, hz = fz;
                List<Stretch.Cell> here = new ArrayList<>(open);
                here.removeIf(c -> !Stretch.byHand(hx, 0, hz, c));
                if (!here.isEmpty()) {
                    assertTrue(open.remove(Stretch.next(fx, 0, fz, here, random.nextInt(360), true)));
                    done++;
                    continue;
                }
                List<Stretch.Tile> tiles = new ArrayList<>();
                for (int[] at : ground) if (at[0] != fx || at[1] != fz) {
                    tiles.add(new Stretch.Tile(at[0], 0, at[1], Math.hypot(at[0] - fx, at[1] - fz)));
                }
                assertTrue(Stretch.outOfHand(tiles, open).isEmpty());
                Stretch.Tile spot = Stretch.spot(tiles, open, false);
                assertNotNull(spot);
                fx = spot.x();
                fz = spot.z();
            }
            assertEquals(cells, done);
        }
    }
}
