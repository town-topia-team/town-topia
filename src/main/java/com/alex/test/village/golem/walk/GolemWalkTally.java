package com.alex.test.village.golem.walk;

import com.alex.test.village.golem.GolemKind;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

/**
 * Counts how the golems' walks end, by kind and by whose pathfinding they went (golem walking, round 1). About once a minute, while golems walk,
 * one {@code [GolemWalk]} line for each. Reads only: nothing here steers. Server thread only.
 */
public final class GolemWalkTally {

    public enum Way { OWN, MINECRAFT }

    /** ASKED: walks begun. CUT: its goal ended it on the way. GAVE_UP: the walk ended by itself away from its end. NO_WAY: none was found. STILL: 5 s on one spot while walking. */
    public enum What { ASKED, ARRIVED, CUT, GAVE_UP, NO_WAY, STILL }

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long LINE_TICKS = 1200;
    private static final int KINDS = GolemKind.values().length, WAYS = Way.values().length;
    private static final int[][][] COUNTS = new int[KINDS][WAYS][What.values().length];
    private static final long[][] NANOS = new long[KINDS][WAYS];
    /** How far from the middle of the tile they ended, of those that arrived. */
    private static final double[][] BESIDE = new double[KINDS][WAYS];
    private static long from = Long.MIN_VALUE;

    private GolemWalkTally() {}

    static void note(GolemKind kind, Way way, What what) { COUNTS[kind.ordinal()][way.ordinal()][what.ordinal()]++; }
    static void time(GolemKind kind, Way way, long nanos) { NANOS[kind.ordinal()][way.ordinal()] += nanos; }
    static void beside(GolemKind kind, Way way, double blocks) { BESIDE[kind.ordinal()][way.ordinal()] += blocks; }

    public static int count(GolemKind kind, Way way, What what) { return COUNTS[kind.ordinal()][way.ordinal()][what.ordinal()]; }

    /** What was counted since the last line, or null when nobody of that kind walked that way. */
    public static String line(GolemKind kind, Way way) {
        int[] n = COUNTS[kind.ordinal()][way.ordinal()];
        if (n[What.ASKED.ordinal()] + n[What.NO_WAY.ordinal()] == 0) return null;
        StringBuilder line = new StringBuilder(kind + " " + way + ":");
        for (What what : What.values()) line.append(' ').append(what).append(' ').append(n[what.ordinal()]).append(',');
        int arrived = n[What.ARRIVED.ordinal()];
        return line.append(String.format(java.util.Locale.ROOT, " %.2f blocks beside, %.2f ms", arrived == 0 ? 0 : BESIDE[kind.ordinal()][way.ordinal()] / arrived,
                NANOS[kind.ordinal()][way.ordinal()] / 1.0e6)).toString();
    }

    static void tick(long now) {
        if (now >= from && now - from < LINE_TICKS) return;
        if (now > from && from != Long.MIN_VALUE) for (GolemKind kind : GolemKind.values()) for (Way way : Way.values()) {
            String line = line(kind, way);
            if (line != null) LOGGER.info("[GolemWalk] {}", line);
        }
        clear();
        from = now;
    }

    public static void clear() {
        for (int k = 0; k < KINDS; k++) for (int w = 0; w < WAYS; w++) {
            java.util.Arrays.fill(COUNTS[k][w], 0);
            NANOS[k][w] = 0;
            BESIDE[k][w] = 0;
        }
    }
}
