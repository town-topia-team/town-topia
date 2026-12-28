package com.alex.test.village.villagers.cook;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * How much of their work the cooks of a village stand waiting for the crafting table, counted as
 * they work: whether one more table is worth a tip ({@link KitchenMenu}). No Minecraft types.
 *
 * <p>In memory only, on the server's thread, for today and yesterday. A reload wipes it, and the
 * tip is back once the cooks have worked and waited for a while again.
 */
public final class KitchenQueue {

    private static final long DAY = 24_000L;
    /** Work of all cooks together, in ticks, before it says anything: five minutes. */
    private static final int ENOUGH_WORK = 6_000;
    /** Waiting this share of their work is often. */
    private static final double OFTEN = 0.08;

    private static final class Count {
        int tables;
        long day;
        int work, waits;
        int workBefore, waitsBefore;
    }

    private static final Map<UUID, Count> COUNTS = new HashMap<>();

    private KitchenQueue() {}

    /** The world closed. */
    public static void clear() {
        COUNTS.clear();
    }

    /** A cook of {@code village}, which has {@code tables} crafting tables, was at work for a tick; {@code waits}: for one of them. */
    public static void worked(UUID village, long now, int tables, boolean waits) {
        Count count = COUNTS.computeIfAbsent(village, id -> new Count());
        long day = now / DAY;
        if (count.tables != tables || day != count.day) {
            // With one table more or less it is another kitchen.
            boolean goesOn = count.tables == tables && day == count.day + 1;
            count.workBefore = goesOn ? count.work : 0;
            count.waitsBefore = goesOn ? count.waits : 0;
            count.work = 0;
            count.waits = 0;
            count.tables = tables;
            count.day = day;
        }
        count.work++;
        if (waits) count.waits++;
    }

    /** The share of their work the cooks waited for a table, 0 to 1; 0 while too little is known. */
    static double share(UUID village, long now, int tables) {
        Count count = COUNTS.get(village);
        long day = now / DAY;
        if (count == null || count.tables != tables || day < count.day || day > count.day + 1) return 0;
        boolean today = day == count.day;
        int work = count.work + (today ? count.workBefore : 0);
        int waits = count.waits + (today ? count.waitsBefore : 0);
        return work < ENOUGH_WORK ? 0 : waits / (double) work;
    }

    public static boolean oftenWaits(UUID village, long now, int tables) {
        return share(village, now, tables) >= OFTEN;
    }
}
