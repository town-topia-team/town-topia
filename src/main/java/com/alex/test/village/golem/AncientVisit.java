package com.alex.test.village.golem;

/**
 * The old golem's walk to the Dig Site it came from, once a day: which of its three ways to touch the ground it is, and when. No Minecraft
 * types, so it can be tested.
 */
final class AncientVisit {

    private AncientVisit() {}

    /** Kneels and listens with a hand on the ground; strokes it and takes some up; knocks on it and waits for an answer. */
    static final GolemMove[] WAYS = {GolemMove.EARTH_LISTEN, GolemMove.EARTH_STROKE, GolemMove.EARTH_KNOCK};
    /** Between these hours it sets out. */
    static final int FIRST_HOUR = 1000, LAST_HOUR = 10500;

    /** The way of this day: all three come before one comes again, in another order each time, and never the same one two days running. */
    static GolemMove way(long seed, long day) {
        long round = Math.floorDiv(day, 3);
        int[] order = order(seed, round), before = order(seed, round - 1);
        // The round before may itself have been turned round, but only its first two: its last is what the dice said.
        if (order[0] == before[2]) {
            order[0] = order[1];
            order[1] = before[2];
        }
        return WAYS[order[(int) Math.floorMod(day, 3L)]];
    }

    private static int[] order(long seed, long round) {
        long dice = seed ^ round * 0x9E3779B97F4A7C15L;
        dice = (dice ^ dice >>> 30) * 0xBF58476D1CE4E5B9L;
        dice = (dice ^ dice >>> 27) * 0x94D049BB133111EBL;
        int which = (int) Math.floorMod(dice ^ dice >>> 31, 6L), first = which / 2, second = (first + 1 + which % 2) % 3;
        return new int[]{first, second, 3 - first - second};
    }

    /** Ticks into the move at which the hand comes down on the ground. */
    static int[] touches(GolemMove way) {
        return switch (way) {
            case EARTH_LISTEN -> new int[]{24};
            case EARTH_STROKE -> new int[]{24, 38, 50};
            case EARTH_KNOCK -> new int[]{32, 39, 46, 56};
            default -> new int[0];
        };
    }

    /** From here on the ground has felt it: the next block holds something, whatever comes in between now. */
    static final int FELT_AT = 60;

    /** Where that hand is: blocks to its right (less than 0 is left) and ahead, for one of the usual size. */
    static double aside(GolemMove way) {
        return way == GolemMove.EARTH_STROKE ? 0.3 : -0.62;
    }

    static final double AHEAD = 0.95;
}
