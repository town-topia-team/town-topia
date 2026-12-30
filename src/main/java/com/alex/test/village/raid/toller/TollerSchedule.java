package com.alex.test.village.raid.toller;

/** When he comes to a village, counted in the village's own days, and the tolls from far off that say so. No Minecraft in here. */
public final class TollerSchedule {

    /** The first day a village can hear him, and how many grown villagers it needs. */
    public static final int FIRST_DAY = 8, GROWN = 6;
    /** Days from one raid to the next, both ends counted. */
    static final int LEAST = 10, MOST = 15;
    /** Time of day: the first toll from far off, one more each hour, and he climbs out. */
    public static final int NOON = 6000, HOUR = 1000, DUSK = 12500;

    private TollerSchedule() {}

    /** The day of the next raid; {@code dice}: 0 to 1. */
    public static long next(long today, double dice) {
        return today + LEAST + (long) Math.min(MOST - LEAST, Math.floor(Math.max(0, dice) * (MOST - LEAST + 1)));
    }

    /** What a saved date becomes: none yet, or one of the raids there were before him, is a full gap from now, never before the first day. */
    public static long begins(long today, double dice) {
        return Math.max(FIRST_DAY, next(today, dice) - (today < FIRST_DAY ? LEAST : 0));
    }

    /** Nobody was there at noon: the day after. */
    public static long waits(long today) {
        return today + 1;
    }

    /** How many tolls have rung from far off by that time of day: the first at noon, seven by dusk. 0: none yet, or the day is over. */
    public static int tolls(long timeOfDay) {
        return timeOfDay < NOON || timeOfDay >= 24000 ? 0 : (int) Math.min((DUSK - NOON) / HOUR + 1, (timeOfDay - NOON) / HOUR + 1);
    }

    /** How near that toll sounds, 0 (far) to 1 (he is here). */
    public static double near(int toll) {
        int all = (DUSK - NOON) / HOUR + 1;
        return Math.max(0, Math.min(1, (toll - 1.0) / (all - 1)));
    }

    /** The village that has him when two are due on one server: the one with a player in it, else the one that has waited longer. Below 0: the first. */
    public static int first(boolean playerInOne, long dueOne, boolean playerInTwo, long dueTwo) {
        return playerInOne != playerInTwo ? playerInOne ? -1 : 1 : Long.compare(dueOne, dueTwo);
    }
}
