package com.alex.test.village.follow;

/**
 * How fast somebody goes, from where they were in the last ticks: the server learns a player's places from their game,
 * never their pace. No Minecraft types.
 */
public final class PlayerPace {

    /** A pace is taken over so many ticks. */
    private static final int OVER = 4;
    /** Further than this in a tick is a teleport, not a step. */
    private static final double JUMPED = 1.5;
    /** Not moved so much in so many ticks: they stand. */
    private static final int STANDS = 2;
    private static final double STOOD = 0.01;
    /** So many ticks without a pause and they do not come in jerks any more. */
    private static final int SMOOTH = 6;

    private final double[] xs = new double[OVER + 1], zs = new double[OVER + 1];
    private int count;
    /** Ticks they have stood; the length of their last pause; ticks gone since. */
    private int still, pause, moved;
    private double vx, vz;

    /** Nobody looked for a while: where they were then says nothing. */
    public void forget() {
        count = 0;
    }

    /** One tick later they are here. */
    public void at(double nx, double nz) {
        if (count > 0 && Math.hypot(nx - xs[0], nz - zs[0]) > JUMPED) count = 0;
        System.arraycopy(xs, 0, xs, 1, OVER);
        System.arraycopy(zs, 0, zs, 1, OVER);
        xs[0] = nx;
        zs[0] = nz;
        if (count <= OVER) count++;
        int back = count - 1;
        if (back == 0) {
            still = pause = moved = 0;
            vx = vz = 0.0;
            return;
        }
        vx = (nx - xs[back]) / back;
        vz = (nz - zs[back]) / back;
        // Stopped just now: the ticks before say they still come, and the villager would wait for them to be past.
        // Over a bad connection they come in jerks: a pause no longer than the one before is none.
        if (Math.hypot(nx - xs[1], nz - zs[1]) < STOOD) {
            if (++still >= Math.max(STANDS, pause + 1)) vx = vz = 0.0;
            return;
        }
        if (still > 0) {
            pause = Math.min(still, OVER);
            moved = 0;
        } else if (++moved >= SMOOTH) {
            pause = 0;
        }
        still = 0;
    }

    public double vx() { return vx; }

    public double vz() { return vz; }
}
