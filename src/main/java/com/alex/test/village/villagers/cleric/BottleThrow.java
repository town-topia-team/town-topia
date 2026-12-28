package com.alex.test.village.villagers.cleric;

/**
 * How the cleric's healing bottle flies: a lobbed arc that comes down on
 * somebody who may be running. Plain numbers, no game classes, so the tests
 * and {@code tools/cleric/sim} can throw it thousands of times.
 *
 * <p>Two things make it land. It is aimed at where the patient will be when it
 * comes down, and on the way it may bend a little after a patient that turned,
 * never by more than {@link #MAX_BEND} a tick: less than the pull of its own
 * fall, so it still reads as a thrown bottle and not as the old homing orb.
 *
 * <p>Without that a throw at a running guard never landed: 0 in 100 from 8 to 14
 * blocks, against 95 and more like this (12-26, {@code tools/cleric/sim/ThrowSim}).
 * The numbers below were chosen there, so throw it again after changing one.
 */
public final class BottleThrow {

    /** What its fall adds to its speed downwards every tick, as for Minecraft's own thrown potions. */
    public static final double GRAVITY = 0.05;
    /** Ticks in the air per block of distance, and the shortest flight there is. */
    public static final double TICKS_PER_BLOCK = 2.1;
    public static final int MIN_FLIGHT_TICKS = 8;
    /**
     * The usual lob, then what it tries when a roof or a tree is in the way of that: flat, under
     * the leaves and eaves, or high, over the house (times the ticks in the air).
     */
    private static final double[] ARCS = {1.0, 0.62, 1.55};
    /** The most its speed may change sideways in one tick, in blocks per tick. */
    public static final double MAX_BEND = 0.035;
    /** The patient's pace is its average over this long: the last look during the wind-up, zig-zags and shoves evened out. */
    public static final int WATCH_TICKS = 20;
    /** How much of that pace the aim believes: people in a fight turn round more often than they run on. */
    public static final double LEAD_SHARE = 0.7;
    /** A patient is never led by more than this: nobody keeps a straight line for longer. */
    public static final double MAX_LEAD = 5.0;

    private BottleThrow() {}

    /** A throw's first velocity and how many ticks it is in the air. */
    public record Launch(double vx, double vy, double vz, int ticks) {}

    /** A velocity in blocks per tick. */
    public record Velocity(double x, double y, double z) {}

    public static double[] arcs() {
        return ARCS.clone();
    }

    public static int flightTicks(double horizontalDistance) {
        return flightTicks(horizontalDistance, 1.0);
    }

    private static int flightTicks(double horizontalDistance, double arc) {
        return Math.max(MIN_FLIGHT_TICKS, (int) Math.round(horizontalDistance * TICKS_PER_BLOCK * arc));
    }

    /** The throw from {@code p} that comes down on a patient at {@code t} moving at {@code (tvx, tvz)}, its average over {@link #WATCH_TICKS}. */
    public static Launch aim(double px, double py, double pz, double tx, double ty, double tz,
                             double tvx, double tvz) {
        return aim(px, py, pz, tx, ty, tz, tvx, tvz, 1.0);
    }

    /** @param arc one of {@link #arcs()} */
    public static Launch aim(double px, double py, double pz, double tx, double ty, double tz,
                             double tvx, double tvz, double arc) {
        int ticks = flightTicks(Math.hypot(tx - px, tz - pz), arc);
        double ax = tx, az = tz;
        // The lead changes the distance and that the time in the air: three rounds settle it.
        for (int i = 0; i < 3; i++) {
            double[] lead = lead(tvx, tvz, ticks);
            ax = tx + lead[0];
            az = tz + lead[1];
            ticks = flightTicks(Math.hypot(ax - px, az - pz), arc);
        }
        return new Launch((ax - px) / ticks, riseFor(ty - py, ticks), (az - pz) / ticks, ticks);
    }

    /**
     * The velocity for the next tick of a bottle at {@code p} with {@code left}
     * ticks still to fly: its fall as it is, its course bent toward the patient
     * by at most {@link #MAX_BEND}.
     */
    public static Velocity steer(double px, double py, double pz, double vx, double vy, double vz, int left,
                                 double tx, double ty, double tz, double tvx, double tvz) {
        if (left <= 0) return new Velocity(vx, vy, vz);
        double[] lead = lead(tvx, tvz, left);
        double dx = (tx + lead[0] - px) / left - vx;
        double dy = riseFor(ty - py, left) - vy;
        double dz = (tz + lead[1] - pz) / left - vz;
        double size = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double share = size <= MAX_BEND ? 1.0 : MAX_BEND / size;
        return new Velocity(vx + dx * share, vy + dy * share, vz + dz * share);
    }

    private static double[] lead(double tvx, double tvz, int ticks) {
        double x = tvx * ticks * LEAD_SHARE, z = tvz * ticks * LEAD_SHARE;
        double far = Math.hypot(x, z);
        double share = far <= MAX_LEAD ? 1.0 : MAX_LEAD / far;
        return new double[]{x * share, z * share};
    }

    /** The upward speed that gains {@code height} in {@code ticks} ticks, the fall taken off after each one. */
    private static double riseFor(double height, int ticks) {
        return height / ticks + GRAVITY * (ticks - 1) / 2.0;
    }
}
