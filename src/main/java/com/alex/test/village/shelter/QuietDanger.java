package com.alex.test.village.shelter;

/**
 * How long one monster has stood still without hurting anyone. Counts from the moment it was first
 * feared; moving, hurting somebody or aiming at somebody it can see starts the count again.
 */
final class QuietDanger {

    /** Still and harmless for this long, and villagers go back to their day (30 s). */
    static final int QUIET_TICKS = 600;
    /** Turning on the spot or being nudged is not moving: it has to get this far from where it stood. */
    private static final double MOVED_SQ = 1.5 * 1.5;

    private double x;
    private double y;
    private double z;
    private long since;
    private int lastHit;

    QuietDanger(double x, double y, double z, int lastHit, long now) {
        stand(x, y, z, now);
        this.lastHit = lastHit;
    }

    /**
     * One look at it. {@code lastHit} is any number that changes whenever it hits somebody;
     * {@code aiming} is whether it is after somebody it can see.
     */
    void look(double nx, double ny, double nz, int lastHit, boolean aiming, long now) {
        double dx = nx - x, dy = ny - y, dz = nz - z;
        if (aiming || lastHit != this.lastHit || dx * dx + dy * dy + dz * dz > MOVED_SQ) stand(nx, ny, nz, now);
        this.lastHit = lastHit;
    }

    /** It hurt somebody. */
    void hurtSomeone(long now) {
        since = now;
    }

    boolean isQuiet(long now) {
        return now - since >= QUIET_TICKS;
    }

    private void stand(double nx, double ny, double nz, long now) {
        x = nx;
        y = ny;
        z = nz;
        since = now;
    }
}
