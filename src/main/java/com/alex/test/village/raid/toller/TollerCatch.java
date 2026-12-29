package com.alex.test.village.raid.toller;

import java.util.ArrayList;
import java.util.List;

/**
 * The two moves of his later raids. The Chain Catch: the bell flies straight at somebody, and whoever it meets is hauled to his feet.
 * Under the Ground: he goes down, and comes up behind somebody. No Minecraft in here, so it is tested.
 */
public final class TollerCatch {

    /** The Chain Catch: two beats whirled over his head; its aim stands; it leaves his hand; so long the whole of it takes. */
    static final int BEATS = 4;
    static final int AIMED = 22;
    public static final int THROWN = TollerAct.TWO.beats(2);
    /** Blocks a tick, how far it reaches, and how far beside its way (blocks) it still meets somebody. */
    static final double FLIES = 3, FAR = 24, WIDE = 0.8;
    /** Half hearts at normal difficulty. */
    static final float CATCH_HURTS = 3;
    /** So far before him the hauling ends; blocks a tick; and how long at most. */
    static final double BEFORE = 3, HAULS = 1.7;
    static final int HAUL_LEAST = 4, HAUL_MOST = 14;
    /** The chain is back at his side by then, whether it caught somebody or not. */
    static final int BACK = 56;
    /** Nobody is hauled nearer than this (blocks) to a place that would harm them: how far they slide on is never known quite. */
    static final double SPARE = 1.6;

    /** Under the Ground: so long under it, from then on he keeps to the place he comes up at and it hums (two beats), and the toll down there. */
    static final int UNDER_BEATS = 6;
    public static final int HUMS = TollerAct.TWO.beats(4), TOLLS = TollerAct.TWO.beats(1);
    /** Out of the ground: when, whom it meets, half hearts at normal difficulty; and how far behind somebody. */
    static final int BURST_BEATS = 4;
    public static final int BURSTS = 6;
    public static final double BURST_WIDE = 3;
    static final float BURST_HURTS = 4;
    static final double BURST_PUSH = 0.7, BURST_LIFT = 0.45, BEHIND = 2;

    private static final double STEP = 0.4, HALF = 0.4, CLIMBS = 1.2, OVER = 0.06;

    private TollerCatch() {}

    /** How far into the clip the bell comes by somebody that far off. */
    static double passes(double far) {
        return THROWN + far / FLIES;
    }

    /** {@code ahead}, {@code aside}: their middle, seen along its way (blocks); {@code reach}: how far it flies; {@code half}: half as wide as they are. */
    static boolean meets(double ahead, double aside, double half, double reach) {
        return ahead > 0 && ahead - half <= reach && Math.abs(aside) - half <= WIDE;
    }

    /** How far out the bell is, 0 (in his hand) to 1 (at the end of its way of {@code reach} blocks), when it catches nobody. */
    static double out(double time, double reach) {
        if (time <= THROWN || time >= BACK) return 0;
        double turns = Math.min(BACK - 6, passes(reach) + 2);
        if (time < turns) return Math.min(1, (time - THROWN) * FLIES / Math.max(0.1, reach));
        double part = (time - turns) / (BACK - turns);
        return 1 - part * part * (3 - 2 * part);
    }

    /** How much of the bell is at whom it caught, {@code since} so many ticks after that was heard of. */
    static double holds(double time, double since) {
        double on = Math.max(0, Math.min(1, since / 2)), off = Math.max(0, Math.min(1, (BACK - time) / 5));
        return on * off * off * (3 - 2 * off);
    }

    /** So far beside the way a player may be when they are hauled, with a slow line or by pulling against it. */
    static final double BESIDE = 1.6;

    /**
     * The way somebody is hauled, a point every so often from where they stand to {@link #BEFORE} blocks before him: over steps, never
     * down an edge, into water or lava, or through a wall. Before such a place it ends. Empty: they are not moved at all.
     */
    static List<double[]> way(TollerWave.Ground ground, double[] from, double[] him) {
        double dx = him[0] - from[0], dz = him[2] - from[2], far = Math.hypot(dx, dz), goes = far - BEFORE;
        List<double[]> way = new ArrayList<>();
        if (goes < 0.5) return way;
        dx /= far;
        dz /= far;
        double floor = ground.floor(from[0], from[2], from[1], 3);
        if (Double.isNaN(floor)) return way;
        int steps = (int) Math.ceil(goes / STEP);
        boolean ends = false;
        for (int i = 0; i <= steps && !ends; i++) {
            double on = goes * i / steps, x = from[0] + dx * on, z = from[2] + dz * on, highest = floor, middle = floor;
            for (int side = -1; side <= 1 && !ends; side++) {
                double there = ground.floor(x - dz * HALF * side, z + dx * HALF * side, floor, CLIMBS);
                if (Double.isNaN(there)) ends = true;
                else {
                    highest = Math.max(highest, there);
                    if (side == 0) middle = there;
                }
            }
            if (ends) break;
            way.add(new double[] {x, highest + OVER, z});
            floor = middle;
        }
        if (ends) cut(way, SPARE);
        lift(way, from[1]);
        return way;
    }

    /** Takes so many blocks off its end. */
    static void cut(List<double[]> way, double blocks) {
        for (int i = (int) Math.ceil(blocks / STEP); i > 0 && !way.isEmpty(); i--) way.remove(way.size() - 1);
        if (way.size() < 2) way.clear();
    }

    /** Over a step they are up before they reach it. */
    private static void lift(List<double[]> way, double from) {
        double[] high = new double[way.size()];
        for (int i = 0; i < high.length; i++) {
            high[i] = way.get(i)[1];
            for (int k = Math.max(0, i - 2); k <= Math.min(high.length - 1, i + 3); k++) high[i] = Math.max(high[i], way.get(k)[1]);
        }
        for (int i = 0; i < high.length; i++) way.get(i)[1] = i == 0 ? Math.max(from, high[0]) : high[i];
    }

    /** How many ticks that way takes. */
    static int takes(List<double[]> way) {
        return way.size() < 2 ? 0 : (int) Math.max(HAUL_LEAST, Math.min(HAUL_MOST, Math.ceil(length(way) / HAULS)));
    }

    static double length(List<double[]> way) {
        double[] a = way.get(0), b = way.get(way.size() - 1);
        return Math.hypot(b[0] - a[0], b[2] - a[2]);
    }

    /** Where on it they are after so many ticks: fast, and slower at its end, so that they do not slide on. */
    static double[] at(List<double[]> way, int tick, int ticks) {
        double part = Math.max(0, Math.min(1, (double) tick / ticks)), on = (1 - Math.pow(1 - part, 1.5)) * (way.size() - 1);
        int i = Math.min(way.size() - 2, (int) on);
        double[] a = way.get(i), b = way.get(i + 1);
        double t = on - i;
        return new double[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
    }

    /** How much of the way under the ground lies behind him. */
    public static double gone(double time) {
        double part = Math.max(0, Math.min(1, (time - TOLLS) / (HUMS - TOLLS)));
        return part * part * (3 - 2 * part);
    }
}
