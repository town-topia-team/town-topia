package com.alex.test.village.villagers.relichunter;

import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FindTableTest {

    @Test
    void rareGrowsWithDepthAndLevel() {
        assertEquals(0.0002, FindTable.chance(FindTable.Kind.DIAMOND, 3, 1), 1e-12);
        assertEquals(0.0015, FindTable.chance(FindTable.Kind.DIAMOND, 10, 100), 1e-12);
        assertEquals(FindTable.chance(FindTable.Kind.DIAMOND, 10, 100),
                FindTable.chance(FindTable.Kind.DIAMOND, 20, 100), 1e-12);
        assertTrue(FindTable.chance(FindTable.Kind.SHERD, 6, 50) > FindTable.chance(FindTable.Kind.SHERD, 3, 1));
        assertEquals(0.02, FindTable.chance(FindTable.Kind.SHERD, 10, 100), 1e-12);
    }

    @Test
    void uncommonNeverChanges() {
        for (FindTable.Kind kind : new FindTable.Kind[] {FindTable.Kind.SEED, FindTable.Kind.RAW_ORE}) {
            assertEquals(FindTable.chance(kind, 3, 1), FindTable.chance(kind, 10, 100), 1e-12);
        }
        Map<FindTable.Kind, Integer> shallow = sweep(3, 1);
        Map<FindTable.Kind, Integer> deep = sweep(10, 100);
        // One step in the sweep is 1e-5; allow a step either way.
        assertEquals(shallow.get(FindTable.Kind.SEED), deep.get(FindTable.Kind.SEED), 2);
        assertEquals(shallow.get(FindTable.Kind.RAW_ORE), deep.get(FindTable.Kind.RAW_ORE), 2);
    }

    @Test
    void rollEnds() {
        assertEquals(FindTable.Kind.DIAMOND, FindTable.roll(3, 1, 0.0));
        assertEquals(FindTable.Kind.NONE, FindTable.roll(10, 100, 0.99));
    }

    /** The old golem's hand on the ground: always something, and no more diamonds among the finds than there ever are. */
    @Test
    void aSureFindIsAnOrdinaryOne() {
        Map<FindTable.Kind, Integer> any = sweep(6, 50), sure = new EnumMap<>(FindTable.Kind.class);
        int found = 100_000 - any.get(FindTable.Kind.NONE);
        for (int i = 0; i < 100_000; i++) sure.merge(FindTable.sure(6, 50, i / 100_000.0), 1, Integer::sum);
        assertTrue(!sure.containsKey(FindTable.Kind.NONE));
        for (FindTable.Kind kind : FindTable.Kind.values())
            if (kind != FindTable.Kind.NONE) assertEquals(any.get(kind) / (double) found, sure.getOrDefault(kind, 0) / 100_000.0, 0.01, kind.toString());
        assertTrue(FindTable.sure(6, 50, 0.9999999) != FindTable.Kind.NONE);
    }

    @Test
    void splits() {
        assertEquals(FindTable.RawOre.COPPER, FindTable.rawOre(0.59));
        assertEquals(FindTable.RawOre.IRON, FindTable.rawOre(0.6));
        assertEquals(FindTable.RawOre.GOLD, FindTable.rawOre(0.95));
        Set<FindTable.Seed> seen = EnumSet.noneOf(FindTable.Seed.class);
        for (double r = 0; r < 1; r += 0.01) seen.add(FindTable.seed(r));
        assertEquals(EnumSet.allOf(FindTable.Seed.class), seen);
        assertEquals(FindTable.Seed.POTATO, FindTable.seed(0.999999));
    }

    private static Map<FindTable.Kind, Integer> sweep(int depth, int level) {
        Map<FindTable.Kind, Integer> counts = new EnumMap<>(FindTable.Kind.class);
        for (FindTable.Kind kind : FindTable.Kind.values()) counts.put(kind, 0);
        for (int i = 0; i < 100_000; i++) {
            counts.merge(FindTable.roll(depth, level, i / 100_000.0), 1, Integer::sum);
        }
        return counts;
    }
}
