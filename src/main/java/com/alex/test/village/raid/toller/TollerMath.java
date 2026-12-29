package com.alex.test.village.raid.toller;

import java.util.Arrays;

/** The Toller's numbers and sums. No Minecraft in here, so it is tested. */
public final class TollerMath {

    /** CLANGs until he goes. */
    public static final int CLANGS = 4;
    /** The bell's hit box, about one and a half times the bell. */
    public static final double BELL_WIDTH = 0.85, BELL_HEIGHT = 0.95;
    /** A strike is good this much (blocks) beyond the player's own reach: both moved while the word was on its way. */
    static final double REACH_SPARE = 1.0;
    /** Until here (clip time) a toll of act one struck too early is broken off for the shove; later his swing itself does the pushing. */
    static final double SHOVE_UNTIL = TollerAct.ONE.shoveUntil();
    static final double SHOVE_PUSH = 0.7, SHOVE_LIFT = 0.33;

    private TollerMath() {}

    /** The middle of the bell seen from his feet (east, up, south), {@code time} ticks into a clip, his body turned to {@code yaw}. */
    public static double[] bell(String clip, double time, float yaw) {
        short[] path = TollerBellPath.of(clip);
        int last = path.length / 3 - 1;
        double t = Math.max(0, Math.min(last, time));
        int i = Math.min(last - 1, (int) t);
        double part = t - i;
        double[] side = new double[3];
        for (int k = 0; k < 3; k++) side[k] = (path[3 * i + k] + (path[3 * i + 3 + k] - path[3 * i + k]) * part) / 100;
        double turn = Math.toRadians(yaw), sin = Math.sin(turn), cos = Math.cos(turn);
        // To his right is (-cos, -sin), ahead is (-sin, cos).
        return new double[] {-cos * side[0] - sin * side[2], side[1], -sin * side[0] + cos * side[2]};
    }

    /**
     * A bone part of the way from one turn to another, the short way round. Angles in radians at {@code i}: about x, y, z, and
     * the bone is turned about z, then y, then x. Our own sums: JOML 1.10.5's {@code getEulerAnglesZYX} gives wrong angles.
     */
    static void between(float[] from, float[] to, float share, float[] into, int i) {
        double[] a = turn(from[i], from[i + 1], from[i + 2]), b = turn(to[i], to[i + 1], to[i + 2]);
        double dot = a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3], sign = dot < 0 ? -1 : 1, angle = Math.acos(Math.min(1, Math.abs(dot)));
        double p = angle < 1.0e-4 ? 1 - share : Math.sin((1 - share) * angle) / Math.sin(angle), q = sign * (angle < 1.0e-4 ? share : Math.sin(share * angle) / Math.sin(angle));
        double x = a[0] * p + b[0] * q, y = a[1] * p + b[1] * q, z = a[2] * p + b[2] * q, w = a[3] * p + b[3] * q, n = 1 / Math.sqrt(x * x + y * y + z * z + w * w);
        x *= n;
        y *= n;
        z *= n;
        w *= n;
        double sine = Math.max(-1, Math.min(1, 2 * (w * y - x * z)));
        into[i + 1] = (float) Math.asin(sine);
        if (Math.abs(sine) > 0.999999) {
            into[i] = 0;
            into[i + 2] = (float) Math.atan2(2 * (w * z - x * y), 1 - 2 * (x * x + z * z));
        } else {
            into[i] = (float) Math.atan2(2 * (w * x + y * z), 1 - 2 * (x * x + y * y));
            into[i + 2] = (float) Math.atan2(2 * (w * z + x * y), 1 - 2 * (y * y + z * z));
        }
    }

    /** The turn about z, then y, then x as a quaternion (x, y, z, w). */
    static double[] turn(double ax, double ay, double az) {
        double sx = Math.sin(ax / 2), cx = Math.cos(ax / 2), sy = Math.sin(ay / 2), cy = Math.cos(ay / 2), sz = Math.sin(az / 2), cz = Math.cos(az / 2);
        return new double[] {sx * cy * cz - cx * sy * sz, cx * sy * cz + sx * cy * sz, cx * cy * sz - sx * sy * cz, cx * cy * cz + sx * sy * sz};
    }

    /** How far a point is from a box (0 inside it). */
    static double distance(double x, double y, double z, double midX, double midY, double midZ, double width, double height) {
        double dx = Math.max(0, Math.abs(x - midX) - width / 2), dy = Math.max(0, Math.abs(y - midY) - height / 2),
                dz = Math.max(0, Math.abs(z - midZ) - width / 2);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** The middle one of the first {@code count} values. */
    static double middle(double[] values, int count) {
        if (count <= 0) return 0;
        double[] sorted = Arrays.copyOf(values, count);
        Arrays.sort(sorted);
        return count % 2 == 1 ? sorted[count / 2] : (sorted[count / 2 - 1] + sorted[count / 2]) / 2;
    }
}
