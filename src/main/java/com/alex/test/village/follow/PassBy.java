package com.alex.test.village.follow;

/**
 * Two villagers walking towards each other on (nearly) the same line: each goes a little to its own right, so that they
 * pass shoulder to shoulder instead of through each other (2026-12-26). Both move the same, so whichever of them looks
 * first can decide for both. No Minecraft types.
 */
public final class PassBy {

    /** So far apart they pass, middle to middle: a body is 0.6 wide. */
    public static final double APART = 0.74;
    /** Passing further apart than this already, nobody moves. */
    static final double FINE = 0.62;
    /** They agree while they are this far apart along the way: later there is no time left to do it gently. */
    static final double NEAREST = 1.8, FURTHEST = 5.5;
    /** Towards each other: up to about 40 degrees off. */
    private static final double HEAD_ON = -0.76;
    /** The other is this much off to one side: each keeps to the side it is on. Else both go right. */
    private static final double SIDED = 0.12;

    private PassBy() {}

    /**
     * How far each of them goes to its own right (below 0: to its left), or 0 for nothing to do. Both of them get the
     * same answer. {@code (dx, dz)}, {@code (ex, ez)}: which way each goes, length 1.
     */
    public static double shift(double x, double z, double dx, double dz, double ox, double oz, double ex, double ez) {
        if (dx * ex + dz * ez > HEAD_ON) return 0.0;
        // The way half between the two, so that both work with the same one.
        double wx = dx - ex, wz = dz - ez, len = Math.hypot(wx, wz);
        wx /= len;
        wz /= len;
        double on = (ox - x) * wx + (oz - z) * wz;
        if (on < NEAREST || on > FURTHEST) return 0.0;
        double right = (ox - x) * -wz + (oz - z) * wx;
        if (Math.abs(right) >= FINE) return 0.0;
        double each = (APART - Math.abs(right)) / 2.0;
        return right > SIDED ? -each : right < -SIDED ? each : (APART + right) / 2.0;
    }

    /** Whether the other one, met going {@code (dx, dz)}, is behind now. */
    public static boolean passed(double x, double z, double dx, double dz, double ox, double oz) {
        return (ox - x) * dx + (oz - z) * dz < -0.2;
    }
}
