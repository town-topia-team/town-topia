package com.alex.test.animation;

import javax.annotation.Nullable;

/** One turn written as three angles (applied Z, then Y, then X, radians) can be written in several ways; this picks among them. */
public final class EulerForms {

    private EulerForms() {}

    /** The way of writing the turn (x, y, z) whose numbers lie nearest to (toX, toY, toZ). The turn itself is unchanged. */
    public static double[] nearest(double x, double y, double z, double toX, double toY, double toZ) {
        double[] plain = {near(x, toX), near(y, toY), near(z, toZ)};
        double[] flipped = {near(x + Math.PI, toX), near(Math.PI - y, toY), near(z + Math.PI, toZ)};
        return far(flipped, toX, toY, toZ) < far(plain, toX, toY, toZ) - 1.0e-6 ? flipped : plain;
    }

    /**
     * The turn (x, y, z) taken round the upright by the quarter turns that (toX, toY, toZ) is turned round it (to the
     * nearest quarter), written with the numbers nearest to those; null when that is none.
     */
    @Nullable
    public static double[] quarterLike(double x, double y, double z, double toX, double toY, double toZ) {
        // Which way a figure turned so looks, seen from above (its front is -z).
        double[][] to = matrix(toX, toY, toZ);
        double quarters = Math.rint(Math.atan2(to[0][2], to[2][2]) / (Math.PI / 2));
        if (quarters == 0) return null;
        double[][] from = matrix(x, y, z), round = matrix(0, quarters * Math.PI / 2, 0), turned = new double[3][3];
        for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++)
            turned[r][c] = round[r][0] * from[0][c] + round[r][1] * from[1][c] + round[r][2] * from[2][c];
        return nearest(Math.atan2(turned[2][1], turned[2][2]), Math.asin(Math.max(-1, Math.min(1, -turned[2][0]))),
                Math.atan2(turned[1][0], turned[0][0]), toX, toY, toZ);
    }

    /** Rows of the turn Z, then Y, then X. */
    private static double[][] matrix(double x, double y, double z) {
        double sx = Math.sin(x), cx = Math.cos(x), sy = Math.sin(y), cy = Math.cos(y), sz = Math.sin(z), cz = Math.cos(z);
        return new double[][]{{cz * cy, cz * sy * sx - sz * cx, cz * sy * cx + sz * sx},
                {sz * cy, sz * sy * sx + cz * cx, sz * sy * cx - cz * sx}, {-sy, cy * sx, cy * cx}};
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
