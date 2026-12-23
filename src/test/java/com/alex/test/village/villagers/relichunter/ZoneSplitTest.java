package com.alex.test.village.villagers.relichunter;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ZoneSplitTest {

    private static Set<Long> square(int size) {
        Set<Long> cells = new HashSet<>();
        for (int x = 0; x < size; x++) for (int z = 0; z < size; z++) cells.add(Columns.key(x, z));
        return cells;
    }

    @Test
    void zonesCoverPitOnce() {
        Set<Long> pit = square(7);
        List<Set<Long>> zones = ZoneSplit.split(pit, 3);
        assertEquals(3, zones.size());
        Set<Long> union = new HashSet<>();
        int total = 0;
        int smallest = Integer.MAX_VALUE, largest = 0;
        for (Set<Long> zone : zones) {
            union.addAll(zone);
            total += zone.size();
            smallest = Math.min(smallest, zone.size());
            largest = Math.max(largest, zone.size());
        }
        assertEquals(pit, union);
        assertEquals(pit.size(), total);
        assertTrue(largest - smallest <= 7);
    }

    @Test
    void neverMoreZonesThanRows() {
        assertEquals(2, ZoneSplit.split(square(2), 5).size());
        assertEquals(1, ZoneSplit.split(square(4), 0).size());
        assertTrue(ZoneSplit.split(Set.of(), 3).isEmpty());
    }
}
