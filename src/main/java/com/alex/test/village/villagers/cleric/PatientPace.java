package com.alex.test.village.villagers.cleric;

/**
 * How fast and which way somebody has been going on average over the last
 * {@link BottleThrow#WATCH_TICKS}: what a throw is aimed by. Seen once a tick,
 * by the cleric winding up and then by the bottle.
 *
 * <p>No Minecraft classes, for the tests.
 */
public final class PatientPace {

    /** Further than this in one tick is a door, a boat or a bed, not running. */
    private static final double JUMP = 2.0;

    private final double[] xs = new double[BottleThrow.WATCH_TICKS + 1];
    private final double[] zs = new double[BottleThrow.WATCH_TICKS + 1];
    private int seen;

    /** Where he is this tick. */
    public void see(double x, double z) {
        if (seen > 0 && Math.hypot(x - at(xs, 0), z - at(zs, 0)) > JUMP) seen = 0;
        xs[seen % xs.length] = x;
        zs[seen % zs.length] = z;
        seen++;
    }

    /** Blocks a tick along x, and along z. 0 until he was seen twice. */
    public double x() { return average(xs); }

    public double z() { return average(zs); }

    private double average(double[] places) {
        int back = Math.min(seen, places.length) - 1;
        return back <= 0 ? 0.0 : (at(places, 0) - at(places, back)) / back;
    }

    /** {@code back} looks ago. */
    private double at(double[] places, int back) {
        return places[(seen - 1 - back) % places.length];
    }
}
