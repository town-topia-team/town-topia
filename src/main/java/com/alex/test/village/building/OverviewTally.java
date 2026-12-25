package com.alex.test.village.building;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Overview tab's counts per item, kept apart from the world so they can be tested on their own.
 *
 * <p>Each item has six counts: in all storage rooms and in this room, each split into what the village may
 * use and what it may not (a player's own items, or another village's), and the same split for the
 * village's chests outside its storage rooms. Counting only reads: nothing here changes who owns an item.
 */
final class OverviewTally<K> {
    static final int VILLAGE = 0, ROOM = 1, PLAYER = 2, PLAYER_ROOM = 3, OTHER = 4, OTHER_PLAYER = 5;
    private static final int SIZE = 6;

    private final Map<K, int[]> counts = new LinkedHashMap<>();

    /** A stack in a storage room: {@code usable} when the village may use it, {@code here} when in this room. */
    void storage(K item, int count, boolean usable, boolean here) {
        int[] row = row(item);
        row[usable ? VILLAGE : PLAYER] += count;
        if (here) row[usable ? ROOM : PLAYER_ROOM] += count;
    }

    /** A stack in one of the village's chests outside its storage rooms. */
    void other(K item, int count, boolean usable) {
        row(item)[usable ? OTHER : OTHER_PLAYER] += count;
    }

    /** Lists the item even with nothing counted (an item with a limit, so the limit can still be changed). */
    void keep(K item) {
        row(item);
    }

    private int[] row(K item) {
        return counts.computeIfAbsent(item, ignored -> new int[SIZE]);
    }

    /**
     * At most {@code max} items: the biggest village piles in storage first, as before; items the village
     * cannot use, or that are only outside storage, after them by their size.
     */
    List<Map.Entry<K, int[]>> top(int max) {
        List<Map.Entry<K, int[]>> sorted = new ArrayList<>(counts.entrySet());
        sorted.sort((a, b) -> {
            int byVillage = Integer.compare(b.getValue()[VILLAGE], a.getValue()[VILLAGE]);
            return byVillage != 0 ? byVillage : Long.compare(total(b.getValue()), total(a.getValue()));
        });
        return sorted.size() > max ? sorted.subList(0, max) : sorted;
    }

    private static long total(int[] row) {
        // ROOM and PLAYER_ROOM are already inside VILLAGE and PLAYER.
        return (long) row[VILLAGE] + row[PLAYER] + row[OTHER] + row[OTHER_PLAYER];
    }
}
