package com.alex.test.village.cartography;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One village's map: the ground as its Cartographers last drew it, chunk by chunk, with the day each
 * chunk was looked at; what they saw but have not drawn yet (their notes); and the worn trails.
 *
 * <p>It belongs to the village, not to the Cartographer: it stays when he dies or takes another job.
 * Everything is kept in world coordinates, so a Town Hall that moves loses nothing.
 *
 * <p>Minecraft-free (JUnit runs without the game). Server thread only.
 */
public final class VillageMap {

    /** Blocks in a chunk, seen from above. */
    public static final int CELLS = 256;
    /** The day of land nobody looked at. */
    public static final long NEVER = -1L;

    /** One chunk of ground: a byte per block (map colour and shade, 0 = nothing), row by row from the north west. */
    public static final class Sheet {
        private final byte[] ink;
        private final long day;
        private final int version;

        Sheet(byte[] ink, long day, int version) {
            this.ink = ink;
            this.day = day;
            this.version = version;
        }

        /** Never write to it. */
        public byte[] ink() { return ink; }
        public long day() { return day; }
    }

    /** A Cartographer: his name and level. */
    public record Mapmaker(String name, int level) {}

    /** A drawn chunk and where it is. */
    public record Placed(int x, int z, Sheet sheet) {}

    final Map<Long, Sheet> drawn = new HashMap<>();
    /** Seen, not drawn yet, in the order it was seen. */
    final Map<Long, Sheet> noted = new LinkedHashMap<>();
    final Trails trails = new Trails();
    /** The village's Cartographers as last seen, so what a level opened is known while he is far away. */
    final Map<java.util.UUID, Mapmaker> mapmakers = new HashMap<>();
    int stopsNoted;
    long firstFullDay = NEVER;
    /** The last history page: its day, and a sum of what was on it, so an unchanged day makes no page. */
    long pageDay = NEVER;
    long pageSum;

    /** Chunks he went to look at and could not (their land did not load), so today's round goes on without them. Not saved. */
    private final Map<Long, Long> missed = new HashMap<>();
    private int version;
    private boolean dirty;

    // =========================================================================
    // Keys
    // =========================================================================

    public static long key(int chunkX, int chunkZ) {
        return (chunkX & 0xFFFFFFFFL) | (chunkZ & 0xFFFFFFFFL) << 32;
    }

    public static int keyX(long key) { return (int) key; }
    public static int keyZ(long key) { return (int) (key >>> 32); }

    /** Where a block stands in its chunk's 256. */
    public static int cell(int x, int z) {
        return (z & 15) << 4 | x & 15;
    }

    // =========================================================================
    // Looking and drawing
    // =========================================================================

    /** What he saw of a chunk goes into his notes. */
    public void note(int chunkX, int chunkZ, byte[] ink, long day) {
        if (ink.length != CELLS) throw new IllegalArgumentException("a chunk is " + CELLS + " blocks, not " + ink.length);
        long key = key(chunkX, chunkZ);
        noted.remove(key);
        noted.put(key, new Sheet(ink, day, 0));
        missed.remove(key);
        dirty = true;
    }

    public void miss(int chunkX, int chunkZ, long day) {
        missed.put(key(chunkX, chunkZ), day);
    }

    /** One more spot he looked round from since he last sat down to draw. */
    public void noteStop() {
        stopsNoted++;
        dirty = true;
    }

    public int stopsNoted() { return stopsNoted; }
    public int sheetsNoted() { return noted.size(); }

    /** Draws the chunk he saw first of what is still in his notes; false when there is nothing left to draw. */
    public boolean drawNext() {
        Iterator<Map.Entry<Long, Sheet>> it = noted.entrySet().iterator();
        if (!it.hasNext()) return false;
        Map.Entry<Long, Sheet> next = it.next();
        it.remove();
        drawn.put(next.getKey(), new Sheet(next.getValue().ink, next.getValue().day, ++version));
        if (noted.isEmpty()) stopsNoted = 0;
        dirty = true;
        return true;
    }

    // =========================================================================
    // Asking
    // =========================================================================

    public boolean hasGround() { return !drawn.isEmpty(); }

    /** The drawn chunk, or null for blank paper. */
    public Sheet at(int chunkX, int chunkZ) {
        return drawn.get(key(chunkX, chunkZ));
    }

    /** The last day anyone went to look at a chunk, drawn or not; {@link #NEVER} for new land. */
    public long lookedDay(int chunkX, int chunkZ) {
        long key = key(chunkX, chunkZ);
        Sheet seen = noted.get(key);
        Sheet old = drawn.get(key);
        Long gone = missed.get(key);
        return Math.max(gone == null ? NEVER : gone,
                Math.max(seen == null ? NEVER : seen.day, old == null ? NEVER : old.day));
    }

    /** The drawn chunk's day, or {@link #NEVER}. */
    public long drawnDay(int chunkX, int chunkZ) {
        Sheet sheet = at(chunkX, chunkZ);
        return sheet == null ? NEVER : sheet.day;
    }

    /** How many chunks of the land {minX, minZ, maxX, maxZ} are drawn. */
    public int drawnOf(int[] land) {
        int count = 0;
        for (int x = land[0]; x <= land[2]; x++) {
            for (int z = land[1]; z <= land[3]; z++) if (drawn.containsKey(key(x, z))) count++;
        }
        return count;
    }

    public boolean isFull(int[] land) {
        return drawnOf(land) == (land[2] - land[0] + 1) * (land[3] - land[1] + 1);
    }

    /** Moves with every chunk drawn. */
    public int version() { return version; }

    /** The chunks of the land drawn since {@code version} (0 = all of them). */
    public List<Placed> drawnSince(int since, int[] land) {
        List<Placed> out = new ArrayList<>();
        for (Map.Entry<Long, Sheet> entry : drawn.entrySet()) {
            int x = keyX(entry.getKey()), z = keyZ(entry.getKey());
            if (entry.getValue().version <= since) continue;
            if (x < land[0] || z < land[1] || x > land[2] || z > land[3]) continue;
            out.add(new Placed(x, z, entry.getValue()));
        }
        return out;
    }

    /** The day the whole land was drawn for the first time, or {@link #NEVER}. */
    public long firstFullDay() { return firstFullDay; }

    // =========================================================================
    // Who draws it
    // =========================================================================

    /** The village's best living Cartographer, or null when it has none. */
    public Mapmaker best() {
        Mapmaker best = null;
        for (Mapmaker one : mapmakers.values()) {
            if (best == null || one.level > best.level || one.level == best.level && one.name.compareTo(best.name) < 0) best = one;
        }
        return best;
    }

    /** The best living Cartographer's level; 0 with none. */
    public int bestLevel() {
        Mapmaker best = best();
        return best == null ? 0 : best.level;
    }

    /** Seen at his job; {@code maker} null for one who does something else now. */
    void mapmaker(java.util.UUID villager, Mapmaker maker) {
        Mapmaker before = maker == null ? mapmakers.remove(villager) : mapmakers.put(villager, maker);
        if (!java.util.Objects.equals(before, maker)) dirty = true;
    }

    // =========================================================================
    // Trails
    // =========================================================================

    public Trails trails() { return trails; }

    /** A villager walked from one block to another. */
    public void walked(int fromX, int fromZ, int toX, int toZ) {
        trails.walk(fromX, fromZ, toX, toZ);
        dirty = true;
    }

    public void turnTrailsTo(long today) {
        if (trails.day == today) return;
        trails.turnTo(today);
        dirty = true;
    }

    // =========================================================================
    // Saving
    // =========================================================================

    /** Read back from a file: the drawn chunks count as one version, and nothing needs saving. */
    void loaded() {
        version = 1;
        dirty = false;
    }

    void put(Map<Long, Sheet> into, long key, byte[] ink, long day) {
        into.put(key, new Sheet(ink, day, into == drawn ? 1 : 0));
    }

    public boolean isDirty() { return dirty; }
    void markDirty() { dirty = true; }
    void saved() { dirty = false; }
}
