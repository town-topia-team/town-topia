package com.alex.test.village.villagers.cartographer;

/**
 * Every Cartographer number in one place, so balance is tuned here and nowhere
 * else. Minecraft-free (JUnit runs without the game).
 *
 * <p>One skill level, 1 to 100. Levels open new things to draw; nothing already
 * drawn ever stops working because of a level (docs/features/cartographer).
 */
public final class CartographerBalance {

    private CartographerBalance() {}

    public static final int MAX_LEVEL = 100;

    // ---- experience ---------------------------------------------------------

    /** In-game days to level 100 learning at 1x, with a full day's work every day. */
    public static final int DAYS_TO_MAX = 80;
    /** Points a day that pay in full: about ten survey stops and two sittings at the table. */
    public static final int FULL_DAY_POINTS = 12;
    /** What each point past the day's full ones still pays: a fifth. */
    public static final float OVER_FULL_DAY_SHARE = 0.2f;
    /** Raw experience per point at 1x. */
    public static final float EXPERIENCE_PER_POINT = experienceForLevel(MAX_LEVEL)
            / (DAYS_TO_MAX * (float) FULL_DAY_POINTS);

    /** One look round at a survey stop. */
    public static final float POINTS_STOP = 1f;
    /** Drawing, for each stop he had in his notes, up to {@link #POINTS_DRAW_MOST} a sitting. */
    public static final float POINTS_DRAW_PER_STOP = 0.4f;
    public static final float POINTS_DRAW_MOST = 1.6f;
    /** Looking a map over at the table, with nothing new to draw. */
    public static final float POINTS_STUDY = 0.5f;
    /** One block of road laid, mended or taken up again: a full go is about one stop of looking round. */
    public static final float POINTS_ROAD_TILE = 1f / 60f;
    /** One marker post at the village's edge. */
    public static final float POINTS_POST = 0.5f;

    /** The rancher's and the Delver's curve: about 1,281 experience to level 100. */
    public static float experienceForLevel(int level) {
        int steps = Math.max(1, Math.min(MAX_LEVEL, level)) - 1;
        return 7f * steps + 0.06f * steps * steps;
    }

    // ---- what he can draw ---------------------------------------------------

    /** Guard patrols and roads. */
    public static final int LINES_LEVEL = 10;

    // ---- out surveying ------------------------------------------------------

    /** Chunks a side he takes in from one stop, and from {@link #FAR_SIGHT_LEVEL} on. */
    public static final int PART_SIZE = 5;
    public static final int PART_SIZE_FAR = 7;
    public static final int FAR_SIGHT_LEVEL = 75;
    /** With this many stops in his notes he goes home to draw them. */
    public static final int DRAW_AFTER_STOPS = 4;
    /** At midday and from the late afternoon on he draws whatever he has. */
    public static final int MIDDAY_FROM = 5_500;
    public static final int MIDDAY_TO = 6_500;
    public static final int LATE_FROM = 10_000;

    public static int partSize(int level) {
        return level >= FAR_SIGHT_LEVEL ? PART_SIZE_FAR : PART_SIZE;
    }

    /** Whether it is a time of day to draw what is noted, even if it is little. */
    public static boolean isDrawingTime(long timeOfDay) {
        return timeOfDay >= MIDDAY_FROM && timeOfDay < MIDDAY_TO || timeOfDay >= LATE_FROM;
    }

    // ---- laying roads -------------------------------------------------------

    /** Blocks of road he lays before he looks what else there is to do: about a minute of work. */
    public static final int ROAD_TILES_A_GO = 60;

    // ---- growing the village ------------------------------------------------

    /** The border every village starts with, in chunks each way; growing past it is ordered from him. */
    public static final int BORDER_START = 9;
    /** Marker posts he sees to before he looks what else there is to do. */
    public static final int BORDER_POSTS_A_GO = 4;
    /** The levels of the first, second and third step. */
    private static final int[] BORDER_LEVELS = {25, 50, 75};
    private static final int BORDER_FIRST_PRICE = 20, BORDER_PRICE_STEP = 10;

    /** The level it takes to grow the village to this many chunks each way; past the third step only the best can. */
    public static int borderLevel(int size) {
        int step = size - BORDER_START - 1;
        return step < 0 ? 0 : step < BORDER_LEVELS.length ? BORDER_LEVELS[step] : MAX_LEVEL;
    }

    /** What growing to it costs in a tiny village: 20, 30, 40 emeralds and so on. */
    public static int borderPrice(int size) {
        return BORDER_FIRST_PRICE + BORDER_PRICE_STEP * Math.max(0, size - BORDER_START - 1);
    }

    // ---- out in the world ---------------------------------------------------

    /** Trips into the world, and looking for land for a second town. */
    public static final int TRIP_LEVEL = 50, TOWN_SPOT_LEVEL = MAX_LEVEL;
    /** What a trip teaches him, paid when he is home: a full day's work for two or three days away. */
    public static final float POINTS_TRIP = FULL_DAY_POINTS;
    /** After this time of day he waits for the next morning to leave. */
    public static final int TRIP_LEAVE_UNTIL = 9_000;
    /** Something he packs was gone from the chest: he looks again after this long. */
    public static final int TRIP_RETRY_TICKS = 20 * 60;

    // ---- at the table -------------------------------------------------------

    /** Ticks he draws on one chunk of land. */
    public static final int DRAW_TICKS_PER_CHUNK = 6;

    /** How often he goes over the map with his finger, eight seconds each time. */
    public static final int STUDY_ROUNDS = 3;
    /** A table he found no way to is left alone this long. */
    public static final int TABLE_RETRY_TICKS = 20 * 60;
}
