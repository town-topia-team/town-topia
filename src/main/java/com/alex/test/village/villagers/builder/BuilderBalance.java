package com.alex.test.village.villagers.builder;

/**
 * How a Builder learns, and what each level gives him: quicker hands, bigger loads, and near the top a second kind of block
 * on the same trip (round 21 of the 12-28 plan). Minecraft-free (JUnit runs without the game).
 */
public final class BuilderBalance {

    private BuilderBalance() {}

    public static final int MAX_LEVEL = 100;

    // ---- Learning -----------------------------------------------------------

    /** In-game days to level 100 learning at 1x, with a full day's work every day. */
    public static final int DAYS_TO_MAX = 80;
    /** Blocks a day that pay in full, put in place or taken out: about what a new Builder gets done in one. */
    public static final int FULL_DAY_BLOCKS = 160;
    /** What each block past the day's full ones still pays: a fifth. */
    public static final float OVER_FULL_DAY_SHARE = 0.2f;
    /** Raw experience per block at 1x. */
    public static final float EXPERIENCE_PER_BLOCK = experienceForLevel(MAX_LEVEL) / (DAYS_TO_MAX * (float) FULL_DAY_BLOCKS);
    /** A finished building pays this much of all its blocks once more, whatever the day already paid. */
    public static final float FINISHED_SHARE = 0.2f;

    /** The rancher's, the Delver's, the Cartographer's and the Sculptor's curve: about 1,281 experience to level 100. */
    public static float experienceForLevel(int level) {
        int steps = clamp(level) - 1;
        return 7f * steps + 0.06f * steps * steps;
    }

    // ---- What a level gives -------------------------------------------------

    /** Ticks one block takes a Builder of ordinary pace, from his hands into its place: a second, at the top 0.6 of one. */
    public static final int BLOCK_TICKS_FIRST = 20, BLOCK_TICKS_LAST = 12;
    /** Blocks he brings from storage on one trip, all kinds together. */
    public static final int CARRY_FIRST = 64, CARRY_LAST = 192;
    /** Kinds of block on one trip: the next ones he will need. From this level on both his hands are full: twice as many. */
    public static final int KINDS_FIRST = 4, KINDS_BOTH_HANDS = 8, BOTH_HANDS_LEVEL = 80;

    public static int blockTicks(int level) {
        return Math.round(between(BLOCK_TICKS_FIRST, BLOCK_TICKS_LAST, level));
    }

    public static int carry(int level) {
        return Math.round(between(CARRY_FIRST, CARRY_LAST, level));
    }

    public static int kindsPerTrip(int level) {
        return level >= BOTH_HANDS_LEVEL ? KINDS_BOTH_HANDS : KINDS_FIRST;
    }

    private static float between(float first, float last, int level) {
        return first + (last - first) * (clamp(level) - 1) / (MAX_LEVEL - 1f);
    }

    private static int clamp(int level) {
        return Math.max(1, Math.min(MAX_LEVEL, level));
    }
}
