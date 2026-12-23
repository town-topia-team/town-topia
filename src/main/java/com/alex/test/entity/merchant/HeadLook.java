package com.alex.test.entity.merchant;

/**
 * How much the head follows the player (1) or the clip's own keys (0). While a clip acts (a beat, unpack,
 * pack up) the look eases out; afterwards it eases back in, never snapping.
 */
public final class HeadLook {

    /** Ticks the head takes to go from the look to the clip, or back. */
    public static final int BLEND_TICKS = 6;

    private HeadLook() {}

    /** Look weight {@code ticksSinceChange} ticks after acting began ({@code acting}) or ended (negative = long ago). */
    public static float lookWeight(boolean acting, int ticksSinceChange) {
        float x = ticksSinceChange < 0 ? 1f : Math.min(1f, ticksSinceChange / (float) BLEND_TICKS);
        float s = x * x * (3f - 2f * x);
        return acting ? 1f - s : s;
    }
}
