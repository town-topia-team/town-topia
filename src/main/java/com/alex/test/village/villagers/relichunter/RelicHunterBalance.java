package com.alex.test.village.villagers.relichunter;

/**
 * Every Relic Hunter and Dig Site number in one place, so balance is tuned
 * here and nowhere else. Minecraft-free (JUnit runs without the game).
 *
 * <p>One skill level, 1 to 100, in five bands that open at 1, 25, 50, 75 and
 * 100, the same bands the druid uses:
 *
 * <pre>
 *   level   seconds a block   chance a brush is not worn
 *   1       8                 0
 *   25      7                 0
 *   50      6                 25%
 *   75      5                 25%
 *   100     4                 50%
 * </pre>
 *
 * <p>Depth is how far below the rim a brushed block was: a block in the rim's
 * own ground layer is depth 0. Rare finds get better with depth (counted from
 * {@link #MIN_DEPTH} up to {@link #ODDS_DEPTH_CAP}) and with level, half each.
 * Uncommon finds (seeds, raw ore) never change, as the player who suggested
 * the job asked.
 */
public final class RelicHunterBalance {

    private RelicHunterBalance() {}

    public static final int MAX_LEVEL = 100;
    private static final int[] BAND_STARTS = {1, 25, 50, 75, 100};

    // ---- the Dig Site -------------------------------------------------------

    /** Fewest tiles below the rim a Dig Site needs. */
    public static final int MIN_PIT_TILES = 20;
    /** Its deepest spot must be at least this far below the rim. */
    public static final int MIN_DEPTH = 3;
    /** Most tiles inside the ring, as for every open-air building. */
    public static final int MAX_INSIDE_TILES = 512;
    /** One Relic Hunter per this many pit tiles (at least one). */
    public static final int PIT_TILES_PER_HUNTER = 16;
    /** Nothing deeper than this below the rim is ever brushed. */
    public static final int DIG_LIMIT = 16;
    /** Depth stops improving the odds here; deeper is allowed, no better. */
    public static final int ODDS_DEPTH_CAP = 10;

    // ---- experience ---------------------------------------------------------

    /** In-game days to level 100 learning at 1x, brushing a full day every day. */
    public static final int DAYS_TO_MAX = 80;
    /** Blocks a day that pay in full: about a working day at the slow start. */
    public static final int FULL_DAY_BLOCKS = 60;
    /** What each block past the day's full ones still pays: a fifth. */
    public static final float OVER_FULL_DAY_SHARE = 0.2f;
    /** Raw experience per brushed block at 1x. */
    public static final float EXPERIENCE_PER_BLOCK = experienceForLevel(MAX_LEVEL)
            / (DAYS_TO_MAX * (float) FULL_DAY_BLOCKS);
    /** A pot, a batch of bricks or ladders made at the workshop counts as this many blocks. */
    public static final float WORKSHOP_JOBS = 2f;

    /** The rancher's and cook's curve: about 1,281 experience to level 100. */
    public static float experienceForLevel(int level) {
        int steps = Math.max(1, Math.min(MAX_LEVEL, level)) - 1;
        return 7f * steps + 0.06f * steps * steps;
    }

    // ---- finds: chance per brushed block ------------------------------------

    public static final double DIAMOND_LOW = 0.0002, DIAMOND_HIGH = 0.0015;
    public static final double EMERALD_LOW = 0.0005, EMERALD_HIGH = 0.0025;
    public static final double DISC_LOW = 0.0005, DISC_HIGH = 0.003;
    public static final double RARE_SEED_LOW = 0.002, RARE_SEED_HIGH = 0.01;
    public static final double SHERD_LOW = 0.005, SHERD_HIGH = 0.02;
    /** Uncommon: never changes with depth or level. */
    public static final double RAW_ORE = 0.03;
    /** Uncommon: never changes with depth or level. */
    public static final double SEED = 0.04;

    /** Which band a level is in, 0 to 4. */
    public static int band(int level) {
        int band = 0;
        for (int i = 1; i < BAND_STARTS.length; i++) {
            if (level >= BAND_STARTS[i]) band = i;
        }
        return band;
    }

    /** Ticks to brush one block away. */
    public static int brushTicks(int level) {
        return (8 - band(level)) * 20;
    }

    /** Chance one brushed block costs the brush nothing. */
    public static double noWearChance(int level) {
        return switch (band(level)) {
            case 0, 1 -> 0.0;
            case 2, 3 -> 0.25;
            default -> 0.5;
        };
    }

    // ---- the grindstone (2026-12-21, the Quarryman's numbers and skills) -----

    /** Ticks per item ground or made, whichever is more. */
    public static final int GRIND_TICKS_PER_ITEM = 50;
    /** Skill levels: 12 at a time; sifting finds; gravel into sand twice as fast; seam finds. */
    public static final int STRONG_BACK_LEVEL = 25, SIFTER_LEVEL = 50, FINE_SAND_LEVEL = 75, DEEP_SEAMS_LEVEL = 100;
    /** Sifter, per gravel ground into sand: flint, clay. */
    public static final double SIFT_FLINT = 0.10, SIFT_CLAY = 0.05;
    /** Sifter, per item ground: coal making sand or red sand, coal making gravel. */
    public static final double SIFT_COAL_SAND = 0.05, SIFT_COAL_GRAVEL = 0.02;
    /** Deep Seams, per item ground: iron nugget, gold nugget, diamond. */
    public static final double SEAM_IRON = 0.07, SEAM_GOLD = 0.025, SEAM_DIAMOND = 0.0025;

    /** Most items made at the grindstone in one go. */
    public static int grindBatch(int level) {
        return level >= STRONG_BACK_LEVEL ? 12 : 8;
    }

    /** How far below the rim a block is; the rim's own ground layer is 0. */
    public static int depth(int blockY, int rimY) {
        return rimY - 1 - blockY;
    }

    /** 0 at the shallowest and least skilled, 1 at depth 10 and level 100. */
    public static double share(int depth, int level) {
        double depthShare = clamp((depth - MIN_DEPTH) / (double) (ODDS_DEPTH_CAP - MIN_DEPTH));
        double levelShare = clamp((level - 1) / (double) (MAX_LEVEL - 1));
        return 0.5 * depthShare + 0.5 * levelShare;
    }

    /** A rare find's chance at this depth and level, between its low and high. */
    public static double rareValue(double low, double high, int depth, int level) {
        return low + (high - low) * share(depth, level);
    }

    /** How many Relic Hunters a pit of this size has room for. */
    public static int hunterSlots(int pitTiles) {
        return Math.max(1, pitTiles / PIT_TILES_PER_HUNTER);
    }

    private static double clamp(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }
}
