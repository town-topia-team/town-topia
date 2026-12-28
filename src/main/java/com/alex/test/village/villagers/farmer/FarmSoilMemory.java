package com.alex.test.village.villagers.farmer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.ToLongFunction;

/**
 * Remembers which soil around each water block can be farmed, empty answers
 * included. A redo of the fields used to ask the world about every water
 * block again (22k of them, up to 80 block reads and a buildings walk each)
 * although almost none had changed.
 *
 * <p>A chunk whose water all answered "no soil" is marked and skipped whole:
 * beside a lake that is nearly every chunk. The mark lives with the answers it
 * stands for, so whatever forgets an answer drops the mark. A missing mark only
 * costs looking the answers up; a wrong one would hide new soil.
 * Game-independent, for plain JUnit tests.
 *
 * @param <P> a soil position
 */
final class FarmSoilMemory<P> {

    /** How far water hydrates soil sideways: the reach of a block change on the answers around it. */
    static final int REACH = 4;

    private static final class ChunkMemory<P> {
        final Map<Long, List<P>> answers = new HashMap<>();
        /** How many water blocks were walked when none had soil; -1 without the mark. */
        int noSoilAround = -1;
    }

    private final Map<Long, ChunkMemory<P>> chunks = new HashMap<>();
    private final List<P> noLoneSource = Collections.unmodifiableList(new ArrayList<>(0));

    /**
     * The answer for water that has a source beside it, or is no source any
     * more: no soil, decided before any building is looked at, so a changed
     * building leaves it standing. That is nearly all water (22,235 of 22,442
     * in the city). Told apart by identity, so it must be a list of its own:
     * {@code List.of()} is one shared object, also used for answers a
     * building did affect.
     */
    List<P> noLoneSource() {
        return noLoneSource;
    }

    static int x(long key) {
        return (int) (key >> 38);
    }

    static int y(long key) {
        return (int) (key << 52 >> 52);
    }

    static int z(long key) {
        return (int) (key << 26 >> 38);
    }

    /** Packed like the game's own {@code BlockPos.asLong}. */
    static long key(int x, int y, int z) {
        return (x & 0x3FFFFFFL) << 38 | (z & 0x3FFFFFFL) << 12 | (y & 0xFFFL);
    }

    /**
     * Hands every soil position around {@code waters}, all the water of one
     * chunk, to {@code found}.
     *
     * @param ask the world's answer for one water block; {@code null} when part
     *            of its surroundings is not loaded, which is not remembered
     * @return how many water blocks had to be asked
     */
    <W> int collect(long chunk, List<W> waters, ToLongFunction<W> key,
                    Function<W, List<P>> ask, Consumer<P> found) {
        ChunkMemory<P> memory = chunks.computeIfAbsent(chunk, ignored -> new ChunkMemory<>());
        if (memory.noSoilAround == waters.size()) return 0;
        int asked = 0;
        boolean noSoil = true;
        for (W water : waters) {
            long waterKey = key.applyAsLong(water);
            List<P> soil = memory.answers.get(waterKey);
            if (soil == null) {
                asked++;
                soil = ask.apply(water);
                if (soil == null) {
                    noSoil = false;
                    continue;
                }
                // copyOf would swap the marker for the shared empty list.
                if (soil != noLoneSource) soil = List.copyOf(soil);
                memory.answers.put(waterKey, soil);
            }
            if (soil.isEmpty()) continue;
            noSoil = false;
            soil.forEach(found);
        }
        memory.noSoilAround = noSoil ? waters.size() : -1;
        return asked;
    }

    /**
     * Forgets the answers a block change can affect: water within the 9x9
     * footprint sideways, at the soil's level or one below (the soil is read
     * at the water's y, the cover above it at y+1).
     */
    void forgetAround(int x, int y, int z) {
        for (int chunkX = (x - REACH) >> 4; chunkX <= (x + REACH) >> 4; chunkX++) {
            for (int chunkZ = (z - REACH) >> 4; chunkZ <= (z + REACH) >> 4; chunkZ++) {
                ChunkMemory<P> memory = chunks.get(FarmNotesByChunk.chunkKey(chunkX << 4, chunkZ << 4));
                if (memory == null) continue;
                memory.noSoilAround = -1;
                for (int waterX = Math.max(x - REACH, chunkX << 4);
                     waterX <= Math.min(x + REACH, (chunkX << 4) + 15); waterX++) {
                    for (int waterZ = Math.max(z - REACH, chunkZ << 4);
                         waterZ <= Math.min(z + REACH, (chunkZ << 4) + 15); waterZ++) {
                        for (int waterY = y - 1; waterY <= y + 1; waterY++) {
                            memory.answers.remove(key(waterX, waterY, waterZ));
                        }
                    }
                }
            }
        }
    }

    void forgetChunk(long chunk) {
        chunks.remove(chunk);
    }

    /** Forgets every answer that was given after looking at the buildings. */
    void forgetWhatBuildingsChange() {
        for (ChunkMemory<P> memory : chunks.values()) {
            if (memory.answers.values().removeIf(soil -> soil != noLoneSource)) memory.noSoilAround = -1;
        }
    }

    void forgetAll() {
        chunks.clear();
    }
}
