package com.alex.test.village.golem;

/**
 * How far a golem has come at every moment of its walk through a door: it goes in heaves, one with each step, never at
 * an even pace. The server moves it by this, and tools/golem builds the moves' steps on the same numbers. No Minecraft
 * types.
 */
public final class GolemDoorWalk {

    /** Blocks from where the walk begins to the middle of the doorway, and from there to where it ends. */
    public static final double REACH = 1.5;

    /** When it hangs between the posts and wriggles, and when its brow meets the lintel (if it does), seconds. */
    static final double STICKS = 2.2, BUMPS = 0.75;

    /** When a foot comes down, seconds; tools/golem steps at the same moments. */
    private static final double[] SINGLE_STEPS = {0.88, 1.12, 1.4, 1.66, 1.94, 2.2, 2.72, 2.98, 3.42, 3.82};
    private static final double[] DOUBLE_STEPS = {0.76, 1.1, 1.44, 1.78, 2.12, 2.48};

    /** Seconds, pixels (16 to a block). */
    private static final double[] SINGLE = {0, 0, 0.6, 0, 0.82, 0.8, 1.0, 2.6, 1.25, 6, 1.5, 12, 1.72, 14.2, 1.98, 20.5, 2.14, 22.4, 2.5, 23.4, 2.78, 31.5,
            2.98, 34, 3.26, 40, 3.45, 42, 3.85, 47, 4.1, 48, 4.7, 48};
    private static final double[] DOUBLE = {0, 0, 0.4, 0, 0.68, 4, 0.98, 12.5, 1.32, 20, 1.66, 28.5, 2.0, 37, 2.32, 43.5, 2.66, 47.4, 2.9, 48, 3.4, 48};

    private GolemDoorWalk() {}

    private static double[] keys(boolean wide) {
        return wide ? DOUBLE : SINGLE;
    }

    /** Seconds the whole of it takes. */
    public static double length(boolean wide) {
        double[] k = keys(wide);
        return k[k.length - 2];
    }

    static double[] steps(boolean wide) {
        return wide ? DOUBLE_STEPS : SINGLE_STEPS;
    }

    /** When its hand hits the door, seconds; a tick before the fist would be through the shut leaf. */
    public static double opensAt(boolean wide) {
        return wide ? 0.35 : 0.31;
    }

    /** From when to when some of it is in the doorway, seconds. */
    public static double lowFrom(boolean wide) {
        return wide ? 0.6 : 0.8;
    }

    public static double lowTo(boolean wide) {
        return wide ? 2.6 : 3.85;
    }

    /** Pixels covered after that many seconds. Never goes back. */
    public static double ahead(boolean wide, double seconds) {
        double[] k = keys(wide);
        int n = k.length / 2;
        if (seconds <= 0) return 0;
        if (seconds >= k[2 * n - 2]) return k[2 * n - 1];
        int i = 0;
        while (k[2 * i + 2] < seconds) i++;
        double h = k[2 * i + 2] - k[2 * i], f = (seconds - k[2 * i]) / h, f2 = f * f, f3 = f2 * f;
        return (2 * f3 - 3 * f2 + 1) * k[2 * i + 1] + (f3 - 2 * f2 + f) * h * slope(k, i) + (3 * f2 - 2 * f3) * k[2 * i + 3]
                + (f3 - f2) * h * slope(k, i + 1);
    }

    /** The steepness at a key: flat where it stands still, and never so steep that it would overshoot. */
    private static double slope(double[] k, int i) {
        int n = k.length / 2;
        if (i == 0 || i == n - 1) return 0;
        double h0 = k[2 * i] - k[2 * i - 2], h1 = k[2 * i + 2] - k[2 * i];
        double d0 = (k[2 * i + 1] - k[2 * i - 1]) / h0, d1 = (k[2 * i + 3] - k[2 * i + 1]) / h1;
        if (d0 * d1 <= 0) return 0;
        double w1 = 2 * h1 + h0, w2 = h1 + 2 * h0;
        return (w1 + w2) / (w1 / d0 + w2 / d1);
    }
}
