package com.alex.test.village.villagers.farmer;

import org.junit.jupiter.api.Test;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FarmSoilMemoryTest {

    private record Water(int x, int y, int z) {}

    /**
     * Against the plain way: one remembered answer per water block, looked up
     * every time. Both must report the same soil in the same order and ask the
     * world the same questions, whatever is forgotten, unloaded or changed
     * without anyone saying so.
     */
    @Test
    void aSpotComesBackOutOfItsNumber() {
        for (int[] at : new int[][] {{0, 0, 0}, {-1, -64, -1}, {29_999_999, 319, -29_999_999}, {-500, 63, 12}}) {
            long key = FarmSoilMemory.key(at[0], at[1], at[2]);
            assertEquals(at[0], FarmSoilMemory.x(key));
            assertEquals(at[1], FarmSoilMemory.y(key));
            assertEquals(at[2], FarmSoilMemory.z(key));
        }
    }

    @Test
    void skippingLakeChunksNeverChangesAnAnswer() {
        int soilReported = 0;
        for (long seed = 0; seed < 40; seed++) {
            Random random = new Random(seed);
            FarmSoilMemory<String> memory = new FarmSoilMemory<>();
            Map<Water, List<String>> plain = new HashMap<>();
            Map<Water, List<String>> world = new HashMap<>();
            Map<Long, List<Water>> lake = new TreeMap<>();
            for (int i = 0; i < 150; i++) {
                Water water = new Water(random.nextInt(64) - 32, random.nextInt(3) - 60, random.nextInt(64) - 32);
                if (world.containsKey(water)) continue;
                world.put(water, randomAnswer(random, memory));
                lake.computeIfAbsent(chunkOf(water), ignored -> new ArrayList<>()).add(water);
            }
            for (int step = 0; step < 400; step++) {
                int x = random.nextInt(64) - 32, y = random.nextInt(3) - 60, z = random.nextInt(64) - 32;
                switch (random.nextInt(8)) {
                    case 0, 1, 2 -> { // a block changed and was reported
                        for (Water water : world.keySet()) {
                            if (Math.abs(water.x() - x) <= 4 && Math.abs(water.y() - y) <= 1
                                    && Math.abs(water.z() - z) <= 4) {
                                world.put(water, randomAnswer(random, memory));
                                plain.remove(water);
                            }
                        }
                        memory.forgetAround(x, y, z);
                    }
                    case 3 -> { // a scanned chunk came back different
                        long chunk = FarmNotesByChunk.chunkKey(x, z);
                        for (Water water : world.keySet()) {
                            if (chunkOf(water) == chunk) {
                                world.put(water, randomAnswer(random, memory));
                                plain.remove(water);
                            }
                        }
                        memory.forgetChunk(chunk);
                    }
                    case 4 -> { // a building changed: only answers it can change
                        for (Water water : world.keySet()) {
                            if (world.get(water) != memory.noLoneSource() && world.get(water) != null) {
                                world.put(water, random.nextBoolean() ? List.of() : List.of("near " + water));
                            }
                        }
                        plain.values().removeIf(soil -> soil != memory.noLoneSource());
                        memory.forgetWhatBuildingsChange();
                    }
                    case 5 -> { // a change nobody reports, or a chunk loading or unloading
                        for (Water water : world.keySet()) {
                            if (random.nextInt(10) == 0) world.put(water, randomAnswer(random, memory));
                        }
                    }
                    case 6 -> {
                        if (random.nextInt(10) == 0) {
                            plain.clear();
                            memory.forgetAll();
                        }
                    }
                    default -> { }
                }

                List<String> expected = new ArrayList<>(), actual = new ArrayList<>();
                List<Water> expectedAsked = new ArrayList<>(), actualAsked = new ArrayList<>();
                for (List<Water> waters : lake.values()) {
                    for (Water water : waters) {
                        List<String> soil = plain.get(water);
                        if (soil == null) {
                            expectedAsked.add(water);
                            soil = world.get(water);
                            if (soil != null) plain.put(water, soil);
                        }
                        if (soil != null) expected.addAll(soil);
                    }
                }
                for (Map.Entry<Long, List<Water>> chunk : lake.entrySet()) {
                    collect(memory, chunk.getKey(), chunk.getValue(), world, actualAsked, actual);
                }
                assertEquals(expected, actual, "seed " + seed + ", step " + step);
                assertEquals(expectedAsked, actualAsked, "seed " + seed + ", step " + step);
                soilReported += expected.size();
            }
        }
        assertTrue(soilReported > 10_000, "the toy lakes must have soil: " + soilReported);
    }

    @Test
    void aChunkKnownToHaveNoSoilIsNotWalkedAgain() {
        FarmSoilMemory<String> memory = new FarmSoilMemory<>();
        Water water = new Water(3, 64, 3);
        Map<Water, List<String>> world = new HashMap<>(Map.of(water, memory.noLoneSource()));
        int[] walks = {0};
        List<Water> counted = new AbstractList<>() {
            @Override
            public Water get(int index) {
                walks[0]++;
                return water;
            }

            @Override
            public int size() {
                return 1;
            }
        };
        List<Water> asked = new ArrayList<>();
        List<String> soil = new ArrayList<>();

        collect(memory, chunkOf(water), counted, world, asked, soil);
        collect(memory, chunkOf(water), counted, world, asked, soil);
        assertEquals(1, walks[0]);

        // Another water block in the chunk: the old "no soil here" does not speak for it.
        Water second = new Water(9, 64, 9);
        world.put(second, memory.noLoneSource());
        collect(memory, chunkOf(water), List.of(water, second), world, asked, soil);
        assertEquals(List.of(water, second), asked);
        asked.remove(second);

        // A tile dug five blocks away, in the next chunk, is out of reach; one four blocks away is not.
        memory.forgetAround(-2, 64, 3);
        collect(memory, chunkOf(water), counted, world, asked, soil);
        assertEquals(1, asked.size());
        world.put(water, List.of("dirt"));
        memory.forgetAround(-1, 64, 3);
        collect(memory, chunkOf(water), counted, world, asked, soil);
        assertEquals(2, asked.size());
        assertEquals(List.of("dirt"), soil);
    }

    @Test
    void anAnswerABuildingEmptiedIsAskedAgainWhenBuildingsChange() {
        FarmSoilMemory<String> memory = new FarmSoilMemory<>();
        Water inRoom = new Water(3, 64, 3), inLake = new Water(9, 64, 9);
        // An empty answer like any other, not the marker: a building covers the soil.
        Map<Water, List<String>> world = new HashMap<>(Map.of(inRoom, List.of(), inLake, memory.noLoneSource()));
        List<Water> asked = new ArrayList<>();
        List<String> soil = new ArrayList<>();
        collect(memory, chunkOf(inRoom), List.of(inRoom, inLake), world, asked, soil);

        world.put(inRoom, List.of("dirt"));
        memory.forgetWhatBuildingsChange();
        asked.clear();
        collect(memory, chunkOf(inRoom), List.of(inRoom, inLake), world, asked, soil);

        assertEquals(List.of(inRoom), asked);
        assertEquals(List.of("dirt"), soil);
    }

    private static void collect(FarmSoilMemory<String> memory, long chunk, List<Water> waters,
                                Map<Water, List<String>> world, List<Water> asked, List<String> soil) {
        int askedBefore = asked.size();
        int count = memory.collect(chunk, waters, water -> FarmSoilMemory.key(water.x(), water.y(), water.z()), water -> {
            asked.add(water);
            return world.get(water);
        }, soil::add);
        assertEquals(asked.size() - askedBefore, count, "reported questions");
    }

    private static long chunkOf(Water water) {
        return FarmNotesByChunk.chunkKey(water.x(), water.z());
    }

    /** Mostly lake; now and then soil, soil under a building, or a chunk that is not loaded. */
    private static List<String> randomAnswer(Random random, FarmSoilMemory<String> memory) {
        return switch (random.nextInt(40)) {
            case 0 -> List.of("a" + random.nextInt(100), "b" + random.nextInt(100));
            case 1 -> List.of();
            case 2 -> null;
            default -> memory.noLoneSource();
        };
    }
}
