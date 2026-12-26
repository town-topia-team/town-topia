package com.alex.test.animation;

import java.util.Map;

/**
 * Client: when a walker's footstep is heard: as a drawn foot comes down. Minecraft goes by the distance alone (a step
 * every 1.67 blocks), so its steps fell anywhere in the stride. That count is still the fallback, for a walk that is
 * blending in, a clip nobody measured, and a body nobody draws (behind the player its clip stands still).
 *
 * <p>No Minecraft types in here: it is unit tested (FootStepsTest).
 */
public final class FootSteps {

    /** Minecraft's own: a step sounds every so many blocks. */
    static final double EVERY = 1 / 0.6;
    /** With a clip that tells: no sound sooner than this after the last, and one by the distance if no foot came down for this long. */
    static final double NEAREST = 0.5, LONGEST = 2 * EVERY;
    /** The clip stands still for so many ticks: nobody draws it. Two ticks in one slow picture are no standstill. */
    private static final int UNDRAWN = 5;

    /** Where in one round of the clip a foot lands, 0 to 1. Measured with {@code tools/gaits/run.sh facts}. */
    private static final float[] WALK = {0.338f, 0.8f};
    private static final Map<String, float[]> LANDS = Map.of(
            "mixamo_walk", WALK,
            "mixamo_sad_walk", new float[] {0.308f, 0.779f},
            "builder_carry", new float[] {0.083f, 0.209f, 0.332f, 0.457f, 0.584f, 0.703f, 0.839f, 0.957f},
            "mixamo_run", new float[] {0.1f, 0.571f},
            "mixamo_run_sword", new float[] {0.138f, 0.625f},
            "guard_run_sword", new float[] {0.138f, 0.625f},
            "mixamo_jog", new float[] {0.035f, 0.208f, 0.377f, 0.544f, 0.696f, 0.875f});

    private double last = Double.NaN;
    private double since;
    private int still;
    /** A step is due, but the feet were off the ground: heard as they touch it, as in Minecraft (down a stair they mostly are). */
    private boolean due;

    /** Null: nobody measured that clip. */
    public static float[] lands(String clip) {
        return LANDS.get(clip);
    }

    /**
     * One client tick of somebody on its feet.
     *
     * @param phase where the clip drawn last is in its round, 0 to 1; NaN when there is none
     * @param lands where in it a foot comes down, null when not known
     * @param moved blocks covered this tick
     * @param stands its feet touch something
     * @return whether a step is heard now
     */
    public boolean tick(double phase, float[] lands, double moved, boolean stands) {
        since += moved;
        still = phase == last ? still + 1 : 0;
        boolean tells = lands != null && !Double.isNaN(phase) && !Double.isNaN(last) && still < UNDRAWN;
        boolean down = tells && still == 0 && passes(last, phase, lands);
        last = phase;
        due |= since >= (down ? NEAREST : tells ? LONGEST : EVERY);
        if (!due || !stands) return false;
        due = false;
        since = 0;
        return true;
    }

    /** Standing, in a seat, swimming: the next step is a new one, half a stride away. */
    public void rest() {
        last = Double.NaN;
        since = EVERY / 2;
        still = 0;
        due = false;
    }

    static boolean passes(double from, double to, float[] lands) {
        double went = to - from;
        if (went < 0) went += 1;
        // Half a round in one tick: the clip was put somewhere else, no step.
        if (went > 0.5) return false;
        for (float at : lands) {
            double ahead = at - from;
            if (ahead <= 0) ahead += 1;
            if (ahead <= went) return true;
        }
        return false;
    }
}
