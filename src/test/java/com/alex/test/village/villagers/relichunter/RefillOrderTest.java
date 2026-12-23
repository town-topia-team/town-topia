package com.alex.test.village.villagers.relichunter;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RefillOrderTest {

    private static final int DIG_LINE = 60;
    private static final int LIMIT = 47;

    /** A 3x3 pit dug down three layers: soil ends at 57, open 58 to 63. */
    private static FakeGrid dug(Set<Long> pit) {
        FakeGrid grid = new FakeGrid();
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                grid.column(x, z, 50, 57);
                pit.add(Columns.key(x, z));
            }
        }
        return grid;
    }

    @Test
    void refillBottomFirstNotAboveDigLine() {
        Set<Long> pit = new HashSet<>();
        List<int[]> order = RefillOrder.order(dug(pit), pit, DIG_LINE, LIMIT);
        assertEquals(9 * 3, order.size());
        assertEquals(58, order.get(0)[1]);
        int last = Integer.MIN_VALUE;
        for (int[] cell : order) {
            assertTrue(cell[1] <= DIG_LINE);
            assertTrue(cell[1] >= last);
            last = cell[1];
        }
    }

    @Test
    void refillFillsLadderColumn() {
        Set<Long> pit = new HashSet<>();
        boolean ladderColumn = false;
        for (int[] cell : RefillOrder.order(dug(pit), pit, DIG_LINE, LIMIT)) {
            if (cell[0] == 0 && cell[2] == 0) ladderColumn = true;
        }
        assertTrue(ladderColumn);
    }

    @Test
    void refillNeverBelowLimit() {
        Set<Long> pit = new HashSet<>();
        FakeGrid grid = dug(pit);
        for (int y = 40; y <= 57; y++) grid.clear(1, y, 1); // a shaft into a cave
        for (int[] cell : RefillOrder.order(grid, pit, DIG_LINE, LIMIT)) {
            assertTrue(cell[1] >= LIMIT);
        }
    }
}
