package com.alex.test.animation;

/** One turn written as three angles (applied Z, then Y, then X, radians) can be written in several ways; this picks among them. */
public final class EulerForms {

    private EulerForms() {}

    /** The way of writing the turn (x, y, z) whose numbers lie nearest to (toX, toY, toZ). The turn itself is unchanged. */
    public static double[] nearest(double x, double y, double z, double toX, double toY, double toZ) {
        double[] plain = {near(x, toX), near(y, toY), near(z, toZ)};
        double[] flipped = {near(x + Math.PI, toX), near(Math.PI - y, toY), near(z + Math.PI, toZ)};
        return far(flipped, toX, toY, toZ) < far(plain, toX, toY, toZ) - 1.0e-6 ? flipped : plain;
    }

    private static double far(double[] a, double x, double y, double z) {
        return Math.abs(a[0] - x) + Math.abs(a[1] - y) + Math.abs(a[2] - z);
    }

    /** {@code angle} moved by whole turns to within half a turn of {@code to}; untouched when it is there already. */
    private static double near(double angle, double to) {
        double off = angle - to;
        if (Math.abs(off) <= Math.PI) return angle;
        return angle - 2 * Math.PI * Math.rint(off / (2 * Math.PI));
    }
}
