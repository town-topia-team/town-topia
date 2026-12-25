package com.alex.test.village.visitors;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExplorerMapRulesTest {
    @Test
    void ringZeroIsTheCentre() {
        int[][] cells = ExplorerMapRules.ringCells(0);
        assertEquals(1, cells.length);
        assertArrayEquals(new int[]{0, 0}, cells[0]);
    }

    @Test
    void ringsAreTheSquaresEdgeOnceInVanillaOrder() {
        for (int r = 1; r <= 6; r++) {
            int[][] cells = ExplorerMapRules.ringCells(r);
            assertEquals(8 * r, cells.length);
            Set<String> seen = new HashSet<>();
            int[] last = null;
            for (int[] c : cells) {
                assertEquals(r, Math.max(Math.abs(c[0]), Math.abs(c[1])));
                assertTrue(seen.add(c[0] + "," + c[1]));
                if (last != null)                         // dx first, then dz, both rising
                    assertTrue(c[0] > last[0] || c[0] == last[0] && c[1] > last[1]);
                last = c;
            }
            assertArrayEquals(new int[]{-r, -r}, cells[0]);
            assertArrayEquals(new int[]{r, r}, cells[cells.length - 1]);
        }
    }

    @Test
    void refundIsSplitIntoStacksWithNothingLost() {
        assertEquals(0, ExplorerMapRules.stacks(0, 64).length);
        assertArrayEquals(new int[]{20}, ExplorerMapRules.stacks(20, 64));
        assertArrayEquals(new int[]{64}, ExplorerMapRules.stacks(64, 64));
        assertArrayEquals(new int[]{64, 64, 2}, ExplorerMapRules.stacks(130, 64));
    }
}
