package com.alex.test.village.villagers.relichunter;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Splits a pit into one dig zone per Relic Hunter, so two never dig under
 * each other. Zones are strips across the pit's longer side; the number of
 * rows in each differs by at most one. Minecraft-free.
 */
public final class ZoneSplit {

    private ZoneSplit() {}

    /**
     * @return at most {@code hunters} zones (fewer when the pit has fewer
     *         rows), together holding every pit cell exactly once
     */
    public static List<Set<Long>> split(Set<Long> pitCells, int hunters) {
        List<Set<Long>> zones = new ArrayList<>();
        if (pitCells.isEmpty()) return zones;
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (long cell : pitCells) {
            minX = Math.min(minX, Columns.x(cell));
            maxX = Math.max(maxX, Columns.x(cell));
            minZ = Math.min(minZ, Columns.z(cell));
            maxZ = Math.max(maxZ, Columns.z(cell));
        }
        boolean alongX = maxX - minX >= maxZ - minZ;
        TreeSet<Integer> rows = new TreeSet<>();
        for (long cell : pitCells) rows.add(alongX ? Columns.x(cell) : Columns.z(cell));

        int count = Math.max(1, Math.min(hunters, rows.size()));
        List<Integer> rowList = new ArrayList<>(rows);
        int base = rowList.size() / count;
        int extra = rowList.size() % count;
        int index = 0;
        for (int zone = 0; zone < count; zone++) {
            int take = base + (zone < extra ? 1 : 0);
            Set<Integer> zoneRows = new HashSet<>(rowList.subList(index, index + take));
            index += take;
            Set<Long> cells = new LinkedHashSet<>();
            for (long cell : pitCells) {
                if (zoneRows.contains(alongX ? Columns.x(cell) : Columns.z(cell))) cells.add(cell);
            }
            zones.add(cells);
        }
        return zones;
    }
}
