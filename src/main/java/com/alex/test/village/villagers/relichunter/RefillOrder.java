package com.alex.test.village.villagers.relichunter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Where a druid grows earth back into a Dig Site, in order: lowest open cell
 * first, so nobody is ever buried and a pit left half-filled is still a pit.
 * The ladder column is filled too (the druid takes the rungs back to storage). Never above the dig line (the pit floor as it
 * was when the site was registered), never below the dig limit.
 * Minecraft-free. The druid still checks no villager stands in a cell before
 * filling it.
 */
public final class RefillOrder {

    private RefillOrder() {}

    /** @return {x, y, z} cells to fill, in order */
    public static List<int[]> order(DigGrid grid, Set<Long> pit, int digLineY, int digLimitY) {
        List<int[]> cells = new ArrayList<>();
        for (long cell : pit) {
            int x = Columns.x(cell), z = Columns.z(cell);
            for (int y = digLineY; y >= digLimitY && grid.open(x, y, z); y--) {
                cells.add(new int[] {x, y, z});
            }
        }
        cells.sort(Comparator.<int[]>comparingInt(c -> c[1])
                .thenComparingLong(c -> Columns.key(c[0], c[2])));
        return cells;
    }
}
