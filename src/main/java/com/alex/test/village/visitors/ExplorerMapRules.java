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
}
