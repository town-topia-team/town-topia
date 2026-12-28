package com.alex.test.village.raid.toller;

/**
 * The Wave: a ring that runs out from him over the ground. It goes a step up or down and stops at walls, holes and water. How far
 * it is and whom it catches. No Minecraft in here, so it is tested.
 */
public final class TollerWave {

    /** Blocks a tick, and how far it runs. */
    public static final double SPEED = 0.5, FAR = 24, STARTS = 0.6;
    /** Feet this far over the ground (blocks) are over it. */
    public static final double HIGH = 0.6;
    /** Its way is felt out in steps so long, and no step may be higher or deeper than this. */
    private static final double FEELS = 0.5, STEP = 1.05;
    static final float HURTS = 4;
    static final double PUSH = 0.8, LIFT = 0.35;
    /** It has run out by then (ticks). */
    public static final int TICKS = (int) Math.ceil((FAR - STARTS) / SPEED);

    private TollerWave() {}

    /** The ground under a column. */
    public interface Ground {
        /** Where one stands there (height), within {@code reach} of {@code from}; NaN: a wall, a hole or water. */
        double floor(double x, double z, double from, double reach);
    }

    /** Told each step of the way: so far out, there, that high; NaN high: here it stops. */
    public interface Steps {
        void at(double far, double x, double z, double high);
    }

    public static double radius(double ticks) {
        return Math.min(FAR, STARTS + SPEED * Math.max(0, ticks));
    }

    /** Runs out one way ({@code dx dz}: one block long) as far as {@code far} at most, until something stops it. */
    public static void run(Ground ground, double x, double y, double z, double dx, double dz, double far, Steps steps) {
        double high = y;
        for (double at = FEELS; at <= far + 1.0e-6; at += FEELS) {
            double sx = x + dx * at, sz = z + dz * at;
            high = ground.floor(sx, sz, high, STEP);
            steps.at(at, sx, sz, high);
            if (Double.isNaN(high)) return;
        }
    }

    /** How high the ground is where the ring passes that spot; NaN: it never gets there. */
    static double groundAt(Ground ground, double x, double y, double z, double toX, double toZ) {
        double far = Math.hypot(toX - x, toZ - z);
        if (far > FAR) return Double.NaN;
        if (far < FEELS) return ground.floor(toX, toZ, y, STEP);
        double[] high = {y};
        run(ground, x, y, z, (toX - x) / far, (toZ - z) / far, far, (at, sx, sz, there) -> high[0] = there);
        return Double.isNaN(high[0]) ? Double.NaN : ground.floor(toX, toZ, high[0], STEP);
    }

    /** One player and one ring: asked once a tick, with the ring as far as their own screen showed it. */
    static final class Meeting {

        private boolean before, over, passed;

        /** The ring goes by somebody {@code off} blocks away in this tick, for the first and only time. */
        boolean passes(double off, double radius) {
            boolean now = off <= radius;
            if (passed || !now) return false;
            passed = true;
            return true;
        }

        /** {@code feet}: how high over the ground. True: over it. One tick to spare each way, so that a plain jump has half a second. */
        boolean isOver(double feet) {
            before = over;
            over = feet >= HIGH;
            return over || before;
        }
    }
}
