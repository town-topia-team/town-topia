package com.alex.test.village.raid.toller;

/**
 * His Dead in numbers: one pale villager of his old village for every toll that rang, in a ring round the bell. Where they stand, who
 * comes when, and how they rise, bow and fade. Times in ticks, places in blocks, turns in degrees. No Minecraft in here, so it is tested.
 */
public final class HisDeadRules {

    /** As many as tolls that win. */
    public static final int COUNT = ThirdRules.TOLLS_TO_WIN;

    /** The first comes so long after the toll, when its noise has gone by; several at once so far apart. */
    public static final int LATE = 12, APART = 7;
    /** Out of the ground, slowly. */
    public static final int RISES = 70;
    /** So deep under the ground they begin: a grown one with a hat is wholly in it. */
    static final double DEEP = 2.15;

    /** From the burst of his bell on: bowed after so long, up and thinner from then on, and gone. */
    static final int BOWED = 28, PARTS = 32;
    public static final int GONE = 62;
    /** So high they are when nothing is left of them. */
    static final double LIFTS = 0.9;

    /** Any other end: gone in a second. */
    public static final int FADES = 20;
    /** He has won and goes: they begin to sink so far into his own sinking, and are under so long after. */
    public static final int SINKS_FROM = 10, SINKS = 30;

    /** The ring, and the last resort where that is built up. */
    static final double NEAR = 4.0, FAR = 5.5, NEAREST = 3.3, FARTHEST = 6.4;
    /** Each leaves the even spread by so much, and tries so much further beside when something is in the way. */
    static final double UNEVEN = 6, BESIDE = 7;

    /** Every so often one of them looks at the player, for so long. */
    static final int GLANCE_EVERY = 110, GLANCE = 55;

    private HisDeadRules() {}

    // -------------------------------------------------------------------------
    // Who and where
    // -------------------------------------------------------------------------

    /** Even spread numbers from 0 to 1, the same on every screen: the {@code nth} of what is asked about {@code one}. */
    static double chance(long seed, int one, int nth) {
        long z = seed + one * 0x9E3779B97F4A7C15L + nth * 0xD1B54A32D192ED03L;
        z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L;
        z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
        return ((z ^ z >>> 31) >>> 11) * 0x1.0p-53;
    }

    /** Which of the ten people comes with which toll. The child ({@code child}) is always one of the second to fourth, so that most fights see it. */
    public static int[] people(long seed, int child) {
        int[] who = new int[COUNT];
        for (int i = 0; i < COUNT; i++) who[i] = i;
        for (int i = COUNT - 1; i > 0; i--) swap(who, i, (int) (chance(seed, i, 1) * (i + 1)));
        int at = 0;
        while (who[at] != child) at++;
        swap(who, at, 1 + (int) (chance(seed, 0, 2) * 3));
        return who;
    }

    private static void swap(int[] who, int a, int b) {
        int was = who[a];
        who[a] = who[b];
        who[b] = was;
    }

    /** Places to try for one of them: the first is its own, the others are beside it. */
    public static int tries() {
        return 15;
    }

    /** Which way from the bell (degrees). One after the other they come on different sides, never round the ring in a row. */
    public static double angle(long seed, int one, int tried) {
        int slot = one * 3 % COUNT;
        double own = chance(seed, 0, 3) * 360 + slot * 360.0 / COUNT + (chance(seed, one, 4) * 2 - 1) * UNEVEN;
        return own + (tried % 3 == 0 ? 0 : tried % 3 == 1 ? BESIDE : -BESIDE);
    }

    /** How far from the bell (blocks). */
    public static double radius(long seed, int one, int tried) {
        return switch (tried / 3) {
            case 0 -> 4.2 + chance(seed, one, 5) * 1.1;
            case 1 -> NEAR;
            case 2 -> FAR;
            case 3 -> FARTHEST;
            default -> NEAREST;
        };
    }

    /** Who looks at the player now; -1: nobody. {@code time}: any count of ticks. */
    public static int glances(long seed, long time, int standing) {
        long round = Math.floorDiv(time, GLANCE_EVERY);
        if (standing <= 0 || Math.floorMod(time, GLANCE_EVERY) >= GLANCE || chance(seed + round, 0, 6) < 0.25) return -1;
        return (int) (chance(seed + round, 0, 7) * standing);
    }

    // -------------------------------------------------------------------------
    // Rising, bowing, fading
    // -------------------------------------------------------------------------

    /** Slow at both ends, 0 to 1. */
    static double ease(double share) {
        double s = Math.max(0, Math.min(1, share));
        return s * s * (3 - 2 * s);
    }

    /** How deep in the ground, so long after it began to rise: it comes to rest more slowly than it starts. */
    public static double under(double age) {
        double left = 1 - Math.max(0, Math.min(1, age / RISES));
        return DEEP * Math.pow(left, 1.8);
    }

    /** How bowed the head still is while it rises (1 to 0): only at the end it looks up. */
    public static double hangs(double age) {
        return 1 - ease((age - RISES * 0.6) / (RISES * 0.6));
    }

    /** How much of it is to be seen while it rises. */
    public static double comes(double age) {
        return ease(age / (RISES * 0.5));
    }

    /** The bow, so long after his bell has burst (0 to 1). All together. */
    public static double bow(double since) {
        return ease(since / BOWED);
    }

    /** How high over the ground they are by then. */
    public static double lift(double since) {
        double s = Math.max(0, Math.min(1, (since - PARTS) / (GONE - PARTS)));
        return LIFTS * s * s;
    }

    /** What is left of them by then. */
    public static double stays(double since) {
        return 1 - ease((since - PARTS) / (GONE - PARTS));
    }

    /** What is left of one that just goes. */
    public static double fades(double since) {
        return 1 - ease(since / FADES);
    }

    /** How deep they are once they sink with him. */
    public static double sunk(double since) {
        double s = Math.max(0, Math.min(1, since / SINKS));
        return DEEP * s * s;
    }

    // -------------------------------------------------------------------------
    // Looking
    // -------------------------------------------------------------------------

    /** The short way round from one turn to another (-180 to 180). */
    public static float between(float from, float to) {
        float by = (to - from) % 360;
        return by >= 180 ? by - 360 : by < -180 ? by + 360 : by;
    }

    /** One tick nearer to where it wants to look: never faster than {@code most}, and it comes to rest softly. */
    public static float turn(float now, float to, float most) {
        float by = between(now, to) * 0.12F;
        return now + Math.max(-most, Math.min(most, by));
    }

    /** What is over the {@code most} a neck turns: so much the body has to turn as well. */
    public static float over(float turned, float most) {
        return turned > most ? turned - most : turned < -most ? turned + most : 0;
    }
}
