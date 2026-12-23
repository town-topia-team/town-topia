package com.alex.test.animation;

/**
 * Client: how far a clip is that moves only an arm over the walk and bounces with it (a reader's shut book: {@code lib_carry}
 * is as long as {@link #WALKS} rounds of the walk). It has no clock of its own but reads the walk's, so it stays in step
 * whatever the pace. Without a walk it stands on its first frame; it sets off when the walk begins a round, there too at 0.
 * One per villager. No Minecraft classes, so the JUnit tests can reach it.
 */
public final class CarryStep {

    public static final int WALKS = 3;
    /** A walk that began this part of a round ago is still joined; the ticks missed are caught up, this many for each one walked. */
    private static final double JOIN = 0.2, CATCH_UP = 0.3;

    /** Where in its round the walk was last, 0 to 1; NaN: there was none. */
    private double last = Double.NaN;
    private boolean walking;
    private int round;
    private double behind, shown;

    /** Ticks into the clip of {@code length} ticks, with the walk at {@code phase} of its round (NaN: no walk). The same again for the same phase. */
    public double follow(double phase, double length) {
        boolean first = Double.isNaN(last), wrapped = phase < last - 0.5;
        double walk = length / WALKS, moved = phase - last + (wrapped ? 1 : 0);
        last = phase;
        if (Double.isNaN(phase)) return shown;      // the walk has just ended: here until it is eased back (hasStopped)
        if (!walking) {
            if (!wrapped && !(first && phase < JOIN)) return shown = 0;
            walking = true;
            round = 0;
            behind = phase * walk;
        } else if (!first) {
            if (wrapped) round = (round + 1) % WALKS;
            if (moved > 0) behind = Math.max(0, behind - moved * walk * CATCH_UP);
        }
        return shown = Math.max(0, Math.min((round + phase) * walk - behind, length - 1e-3));
    }

    /** It was moving with a walk that is over now ({@code phase} NaN): time to blend back to the first frame. */
    public boolean hasStopped(double phase) {
        return walking && Double.isNaN(phase);
    }

    /** Back on the first frame, waiting for a walk. */
    public void reset() {
        last = Double.NaN;
        walking = false;
        shown = 0;
    }
}
