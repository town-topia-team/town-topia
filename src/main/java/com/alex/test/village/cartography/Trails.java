package com.alex.test.village.cartography;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * How often villagers cross each block of the village, for the map's worn trails. Minecraft-free.
 *
 * <p>Two counts per block: today's crossings, and what a usual day looks like. When a day ends the
 * usual day moves a third of the way toward it, so a path nobody takes any more fades in about a week
 * and one rainy day does not wipe a road out.
 */
public final class Trails {

    /** The usual day is kept in tenths of a crossing, so rarely walked blocks fade instead of sticking at 1. */
    private static final int TENTHS = 10;
    /** Share of a finished day that goes into the usual day. */
    private static final float DAY_SHARE = 1f / 3f;
    private static final int MOST = Short.MAX_VALUE;

    /** One chunk's counts. */
    static final class Chunk {
        final short[] usual;
        final short[] today;

        Chunk() {
            this(new short[VillageMap.CELLS], new short[VillageMap.CELLS]);
        }

        Chunk(short[] usual, short[] today) {
            this.usual = usual;
            this.today = today;
        }
    }

    final Map<Long, Chunk> chunks = new HashMap<>();
    /** The village day the "today" counts are of; {@link VillageMap#NEVER} before the first one. */
    long day = VillageMap.NEVER;
    /** Whether a whole day went into the usual counts yet. */
    boolean settled;

    /** Starts a new day when the calendar moved on. */
    void turnTo(long today) {
        if (day == VillageMap.NEVER) day = today;
        if (today <= day) return;
        long past = Math.min(14, today - day);
        for (Iterator<Chunk> it = chunks.values().iterator(); it.hasNext(); ) {
            Chunk chunk = it.next();
            boolean any = false;
            for (int i = 0; i < VillageMap.CELLS; i++) {
                float usual = chunk.usual[i];
                float walked = Math.min(MOST, chunk.today[i] * TENTHS);
                usual = settled ? usual + (walked - usual) * DAY_SHARE : walked;
                // Days nobody was there to see: the old counts fade as if nothing was walked.
                for (long gone = 1; gone < past; gone++) usual -= usual * DAY_SHARE;
                chunk.usual[i] = (short) Math.max(0, Math.min(MOST, (int) usual));
                chunk.today[i] = 0;
                any |= chunk.usual[i] != 0;
            }
            if (!any) it.remove();
        }
        settled = true;
        day = today;
    }

    /** One crossing of a block. */
    void step(int x, int z) {
        Chunk chunk = chunks.computeIfAbsent(VillageMap.key(x >> 4, z >> 4), k -> new Chunk());
        int i = VillageMap.cell(x, z);
        if (chunk.today[i] < MOST) chunk.today[i]++;
    }

    /** Every block on the straight way from one block to the next, without the first (it was counted before). */
    void walk(int fromX, int fromZ, int toX, int toZ) {
        int steps = Math.max(Math.abs(toX - fromX), Math.abs(toZ - fromZ));
        for (int i = 1; i <= steps; i++) {
            step(Math.round(fromX + (toX - fromX) * (float) i / steps),
                    Math.round(fromZ + (toZ - fromZ) * (float) i / steps));
        }
    }

    /** Crossings a day at this block; before the first whole day, today's so far. */
    public int perDay(int x, int z) {
        Chunk chunk = chunks.get(VillageMap.key(x >> 4, z >> 4));
        return chunk == null ? 0 : perDay(chunk, VillageMap.cell(x, z));
    }

    private int perDay(Chunk chunk, int i) {
        return settled ? Math.round(chunk.usual[i] / (float) TENTHS) : chunk.today[i];
    }

    /** Every chunk anyone walked, with its crossings a day. */
    public void eachChunk(BiConsumer<Long, int[]> reader) {
        chunks.forEach((key, chunk) -> {
            int[] counts = new int[VillageMap.CELLS];
            for (int i = 0; i < counts.length; i++) counts[i] = perDay(chunk, i);
            reader.accept(key, counts);
        });
    }

    public boolean isEmpty() {
        return chunks.isEmpty();
    }
}
