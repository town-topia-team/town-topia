package com.alex.test.client.golem;

import com.alex.test.village.golem.SnowMove;

/**
 * How a village's snow golem holds its body in every move: a few key pictures each, turns in degrees, places in pixels.
 * They are added to how it stands or walks, so a throw on the walk keeps the walk. No Minecraft types, so it can be tested.
 */
public final class SnowGolemPoses {

    /** Up off the ground, then the whole body: forward, to its left, turned (its right shoulder goes back); how tall it is pressed (1 = as ever). */
    public static final int HOP = 0, LEAN = 1, SWAY = 2, TURN = 3, TALL = 4;
    /** The upper ball on the lower one, and the head on that. */
    public static final int BEND = 5, NOD = 6, TILT = 7, LOOK = 8;
    /** Each arm: above level, and from straight out to the side (0) to straight ahead (90). */
    public static final int R_UP = 9, R_AHEAD = 10, L_UP = 11, L_AHEAD = 12;
    public static final int SIZE = 13;

    /** Minecraft's own stand: the arms hang out to the sides. */
    static final float ARM_UP = -57.3F;
    private static final float[] REST = {0, 0, 0, 0, 1, 0, 0, 0, 0, ARM_UP, 0, ARM_UP, 0};

    /** One picture: the tick, then the values in the order above. */
    private static float[] at(float tick, float... values) {
        float[] key = new float[SIZE + 1];
        key[0] = tick;
        System.arraycopy(values, 0, key, 1, SIZE);
        return key;
    }

    private static float[] rest(float tick) {
        return at(tick, REST);
    }

    //                                            hop lean sway turn tall  bend nod tilt look  rUp  rAhead lUp lAhead
    private static final float[][] OVER = {rest(0),
            at(2.6F, 0, -7, -4, 26, .93F, -5, 4, -3, -20, 62, -35, -8, 55),
            at(5, .6F, 9, 3, -14, 1.05F, 6, -4, 2, 10, 38, 74, -38, 5),
            at(7.4F, 0, 13, 5, -29, .97F, 9, 3, 3, 22, -30, 104, -62, -22),
            at(10.4F, 0, 4, 1, -11, 1.02F, 2, 1, 1, 8, -62, 40, -52, -8), rest(14)};
    private static final float[][] UNDER = {rest(0),
            at(3, 0, 6, 5, -25, .9F, 5, -6, 4, 20, -46, 30, -74, -58),
            at(6, .9F, -2, -3, 14, 1.07F, -5, 2, -3, -10, -52, -12, -6, 84),
            at(8.6F, .3F, -6, -5, 26, 1.03F, -6, 5, -4, -18, -62, -20, 46, 88),
            at(11.6F, 0, 2, -1, 9, .97F, 1, 1, -1, -6, -58, -4, -34, 38), rest(15)};
    private static final float[][] ROUND = {rest(0),
            at(4, 0, 3, -5, 47, .9F, 3, 2, -4, -36, 2, -28, -22, 62),
            at(7, .5F, 5, 4, -20, 1.04F, 3, -2, 3, 14, 8, 66, -20, -8),
            at(9.8F, 0, 6, 8, -52, .96F, 4, 2, 5, 38, -8, 98, -30, -34),
            at(13.6F, 0, 1, 2, -16, 1.02F, 0, 1, 1, 12, -50, 28, -50, -10), rest(18)};
    private static final float[][] ICE = {rest(0),
            at(4.6F, 0, 17, 0, 0, .85F, 13, 8, 0, 0, -58, 78, -58, 78),
            at(6.4F, 0, 14, 1, 0, .87F, 10, 4, 0, 0, -48, 80, -48, 80),
            at(11.4F, .4F, -8, -1, 0, 1.07F, -8, -8, 0, 0, 66, 74, 66, 74),
            at(14, 2.2F, 9, 0, 0, 1.05F, 7, -2, 0, 0, 34, 84, 34, 84),
            at(17, 0, 16, 0, 0, .9F, 11, 5, 0, 0, -34, 86, -34, 86),
            at(21.6F, 0, 3, 1, 0, 1.03F, 0, 0, 0, 0, -62, 36, -62, 36), rest(28)};
    private static final float[][] WAKE = {rest(0),
            at(3, 0, 0, 3, 0, .97F, 0, 6, 3, 0, -60, 6, -54, 6), at(6, 0, 0, -3, 0, .97F, 0, 6, -3, 0, -54, 8, -60, 8),
            at(9, 0, 1, 3, 0, .96F, 0, 7, 3, 0, -60, 10, -54, 10), at(12, 0, 1, -3, 0, .95F, 1, 7, -3, 0, -54, 12, -60, 12),
            at(17, 0, 4, 0, 0, .9F, 4, 10, 0, 0, -66, 24, -66, 24),
            at(25, .3F, -6, 0, 0, 1.09F, -7, -14, 0, 0, 38, 8, 38, 8), at(30, .2F, -5, 1, 0, 1.08F, -6, -12, 2, 0, 34, 4, 36, 4),
            at(37, 0, 1, -2, 4, .98F, 2, 12, -6, 30, -4, 66, -58, 0), at(43, 0, 1, -2, 4, .99F, 2, 13, -4, 33, 6, 60, -58, 2),
            at(50, 0, 1, 2, -4, .98F, 2, 12, 6, -30, -58, 2, -4, 66), at(55, 0, 1, 2, -4, .99F, 2, 13, 4, -33, -58, 0, 6, 60),
            at(60, 0, 5, 0, 0, .88F, 3, 2, 0, 0, -70, -14, -70, -14), at(63.5F, 3, -3, 0, 0, 1.08F, -2, -6, 0, 0, 12, 10, 12, 10),
            at(66.5F, 0, 3, 0, 0, .91F, 2, 3, 0, 0, -40, 6, -40, 6), rest(70)};
    /** Goes round: its last picture is its first. Mouthfuls of patience, a peek at the hands that pat it. */
    private static final float[][] PATTED = {
            at(0, 0, 2, 0, 0, .96F, 2, 6, 0, 0, -64, 14, -64, 14), at(9, 0, 1, -2, 0, .97F, 2, 9, -5, 14, -61, 16, -66, 12),
            at(17, 0, 2, -1, 0, .95F, 3, 9, -4, 16, -63, 15, -65, 13), at(28, 0, 1, 2, 0, .97F, 1, 4, 5, -12, -66, 12, -61, 16),
            at(40, 0, 2, 0, 0, .96F, 2, 6, 0, 0, -64, 14, -64, 14)};
    private static final float[][] MENDED = {rest(0),
            at(3, 0, 2, 7, 10, .97F, 1, 2, 6, -8, -30, 0, -66, 0), at(6, 0, 2, -7, -10, .98F, 1, 2, -6, 8, -66, 0, -30, 0),
            at(9, 0, 2, 5, 8, .98F, 1, 2, 4, -6, -36, 0, -64, 0), at(12, 0, 2, -3, -5, .97F, 1, 2, -3, 4, -62, 0, -42, 0),
            at(16, 0, 6, 0, 0, .86F, 4, 3, 0, 0, -72, -16, -72, -16), at(20, 4.4F, -4, 0, 0, 1.1F, -3, -8, 0, 0, 30, 8, 30, 8),
            at(24, 0, 3, 0, 0, .89F, 3, 3, 0, 0, -30, 6, -30, 6), at(27, 0, 0, 0, 0, 1.03F, 0, 0, 0, 0, -60, 0, -60, 0), rest(30)};

    private SnowGolemPoses() {}

    private static float[][] keys(SnowMove move) {
        return switch (move) {
            case NONE -> null;
            case THROW_OVER -> OVER;
            case THROW_UNDER -> UNDER;
            case THROW_TURN -> ROUND;
            case ICE -> ICE;
            case WAKE -> WAKE;
            case PATTED -> PATTED;
            case MENDED -> MENDED;
        };
    }

    /** What the move adds to its stand at this moment, {@link #SIZE} numbers into {@code out}. */
    public static void add(SnowMove move, float ticks, float[] out) {
        float[][] keys = keys(move);
        if (keys == null) return;
        float last = keys[keys.length - 1][0];
        float t = move == SnowMove.PATTED ? ticks % last : Math.min(Math.max(ticks, 0), last);
        int i = 0;
        while (i < keys.length - 2 && keys[i + 1][0] <= t) i++;
        float[] from = keys[i], to = keys[i + 1];
        float wide = to[0] - from[0], s = (t - from[0]) / wide;
        float h1 = s * s * (3 - 2 * s), h2 = s * (1 - s) * (1 - s), h3 = -s * s * (1 - s);
        for (int v = 0; v < SIZE; v++) {
            float a = from[v + 1], b = to[v + 1];
            float slopeA = slope(keys, i, v + 1, move), slopeB = slope(keys, i + 1, v + 1, move);
            out[v] += a + (b - a) * h1 + (slopeA * h2 + slopeB * h3) * wide - REST[v];
        }
    }

    /** Through every picture without stopping, and never past one that is a turning point. */
    private static float slope(float[][] keys, int i, int v, SnowMove move) {
        int n = keys.length - 1;
        float[] before, after;
        float gapBefore = 0;
        if (i > 0 && i < n) {
            before = keys[i - 1];
            after = keys[i + 1];
        } else if (move == SnowMove.PATTED) {
            before = keys[n - 1];
            after = keys[1];
            gapBefore = keys[n][0];
        } else return 0;
        float here = keys[i][v], tHere = i == 0 || i == n && move == SnowMove.PATTED ? 0 : keys[i][0];
        float in = (here - before[v]) / (tHere - (before[0] - gapBefore)), on = (after[v] - here) / (after[0] - tHere);
        return in * on <= 0 ? 0 : 2 * in * on / (in + on);
    }

    /** How it stands and walks: a small hop per step with the arms after it, a slow breath when it stands. */
    public static void stand(float age, float walked, float walks, float[] out) {
        System.arraycopy(REST, 0, out, 0, SIZE);
        float step = (float) Math.sin(walked * 0.9F), up = Math.abs(step), breath = (float) Math.sin(age * 0.09F);
        float much = Math.min(1, walks * 1.6F);
        out[HOP] = up * 1.3F * much;
        out[LEAN] = 2.5F * much;
        out[SWAY] = 3.2F * step * much;
        out[TALL] = 1 + breath * 0.012F * (1 - much) + (up - 0.6F) * 0.07F * much;
        out[BEND] = 1.5F * much;
        out[TILT] = -2.2F * step * much + (float) Math.sin(age * 0.041F) * 1.2F * (1 - much);
        float late = Math.abs((float) Math.sin(walked * 0.9F - 0.7F));
        out[R_UP] += late * 13 * much + breath * 2.4F * (1 - much);
        out[L_UP] += late * 13 * much + (float) Math.sin(age * 0.09F - 0.5F) * 2.4F * (1 - much);
        out[R_AHEAD] = step * 9 * much;
        out[L_AHEAD] = -step * 9 * much;
    }

    /** Which fist has what it throws at this moment: 0 none, 1 the right, 2 the left, 3 both. */
    public static int holds(SnowMove move, float ticks) {
        if (ticks >= move.does) return 0;
        return switch (move) {
            case THROW_OVER, THROW_TURN -> 1;
            case THROW_UNDER -> 2;
            case ICE -> ticks < 4.6F ? 0 : 3;
            default -> 0;
        };
    }
}
