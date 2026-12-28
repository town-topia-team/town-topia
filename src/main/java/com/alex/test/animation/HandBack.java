package com.alex.test.animation;

/**
 * Client: a clip that lay over the walk (a greeting in passing, the arm over the head in the rain) is let go with no easing
 * out, or the walk's legs would stand still for it ({@link OverlayBlend#drop}). The arms are somewhere else in the walk's
 * swing then: for {@value #EASE} ticks the upper body is drawn between where it was last and where the walk has it now.
 * The bones are client/GreetLayer's.
 *
 * <p>No Minecraft types in here: it is unit tested (HandBackTest).
 */
public final class HandBack {

    /** What the walk's upper body is made of, and what is kept of each: turned x y z, moved x y z. */
    public static final String[] BONES = {"hips", "head", "left_arm", "bone", "right_arm", "bone2"};
    public static final int EACH = 6;
    static final int EASE = 8;
    /** A pose drawn longer ago than this is not where anybody saw it last. */
    static final double FRESH = 2.5;

    public final float[] last = new float[BONES.length * EACH], from = new float[BONES.length * EACH];
    private double drawnAt = Double.NEGATIVE_INFINITY, began = Double.NEGATIVE_INFINITY;

    /** {@link #last} has just been filled in, at {@code now} ticks. */
    public void drawn(double now) {
        drawnAt = now;
    }

    /** The clip is let go with this picture. */
    public void begin(double now) {
        if (now - drawnAt > FRESH) return;
        System.arraycopy(last, 0, from, 0, last.length);
        began = now;
    }

    public boolean on(double now) {
        return now - began < EASE;
    }

    /** How much of the walk shows, 0 to 1. */
    public float walk(double now) {
        float t = (float) Math.max(0, Math.min(1, (now - began) / EASE));
        return t * t * (3f - 2f * t);
    }
}
