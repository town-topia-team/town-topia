package com.alex.test.village.visitors;

import java.util.ArrayList;
import java.util.List;

/** The plain rules of an explorer map buy, kept apart from the game for the tests. */
final class ExplorerMapRules {

    private ExplorerMapRules() {}

    /**
     * The cells on ring {@code r} around the start, as {dx, dz} in vanilla's order (dx from -r to r, then dz): the
     * centre for 0, else the 8r cells of the square's edge.
     */
    static int[][] ringCells(int r) {
        List<int[]> out = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++)
                if (dx == -r || dx == r || dz == -r || dz == r) out.add(new int[]{dx, dz});
        return out.toArray(new int[0][]);
    }

    /** {@code count} items as full stacks of {@code max} and the rest. */
    static int[] stacks(int count, int max) {
        int[] out = new int[(Math.max(0, count) + max - 1) / max];
        for (int i = 0; i < out.length; i++) out[i] = Math.min(max, count - i * max);
        return out;
    }
}
