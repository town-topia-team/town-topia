package com.alex.test.animation;

/**
 * The Delver brushing a block of earth away: twelve loops of 8 s (made by tools/everyday/clips/b1), four for each height the
 * block can be at, every one the same small things in another order. A block takes one of them, all four before any comes
 * again. Server and screens ask here which one it is and what he does when, so the sound falls on the strokes.
 * Plain numbers only, no Minecraft classes: unit tested.
 */
public final class BrushShow {

    public static final String FILE = "animations/relic_hunter.animation.json", PREFIX = "relic_brush_";

    /** Ticks of one loop at speed 1, and of one thing in it: a stroke, a look, a breath. */
    public static final int TICKS = 160, STEP = 10;

    /** What he does, step by step: W a wide stroke, F one away from him, S a small one in a corner; L a close look, B blows, T taps the brush clean, N fans the dust off with his left hand, M wipes his face. */
    private static final String[] ORDERS = {"WWWWWLLLSSSTTTFF", "FFFFBBBWWWNNNSSS", "SSSTTTWWWWLLBBBS", "WWWNNNFFFMMMMSSW"};
    private static final String[] HEIGHTS = {"low", "mid", "high"};

    /** Where the brush sits: this far (px) up from his fingertips, turned and shifted from there by the clip's axe_hold; and its size, a player's (0.9 in its model, 15/16 of that on a body). */
    public static final float GRIP_UP = 2f, SIZE = 0.9f * 0.9375f;

    /** Each clip's first axe_hold keys, turn (degrees) then shift (px), a to d for each height: where the brush heads while the clip blends in. */
    private static final float[][] HOLDS = {
            {26.052f, -61.4521f, 131.7722f, 0.1874f, -5.1383f, 3.17f,
             -15.7192f, -51.1678f, -175.5048f, -2.313f, -3.6472f, 4.2229f,
             -6.1013f, -48.6472f, 175.475f, -2.3744f, -4.1434f, 3.6986f,
             -10.2024f, -51.9017f, 177.1991f, -2.0651f, -4.0086f, 4.019f},
            {91.5621f, -56.4352f, 55.9391f, 3.1713f, -4.8839f, 1.6048f,
             -141.5672f, -72.2839f, -62.6815f, 2.3186f, -2.28f, 5.0903f,
             -141.0069f, -60.5524f, -63.957f, 2.7987f, -1.2929f, 5.1944f,
             -149.303f, -74.2302f, -56.579f, 2.4551f, -2.4707f, 4.9349f},
            {50.2367f, 2.9588f, 165.8027f, -3.6366f, -3.5364f, -3.2795f,
             53.825f, 12.8269f, -177.6416f, -3.825f, -2.1852f, -4.1328f,
             102.7798f, 6.922f, -175.8837f, -3.9835f, 1.1662f, -4.3883f,
             81.2167f, 1.2296f, 177.0542f, -4.4341f, -0.8345f, -4.016f},
    };

    private BrushShow() {}

    /** The state for a block so many blocks above his feet's height: -1 the floor beside him, 0 up to his waist, 1 before his chest. */
    public static VillagerAnimationState state(int up) {
        return up < 0 ? VillagerAnimationState.RELIC_BRUSH_LOW : up == 0 ? VillagerAnimationState.RELIC_BRUSH_MID : VillagerAnimationState.RELIC_BRUSH_HIGH;
    }

    private static int height(VillagerAnimationState state) {
        return state.getId() - VillagerAnimationState.RELIC_BRUSH_LOW.getId();
    }

    public static String clip(VillagerAnimationState state, int variant) {
        return PREFIX + HEIGHTS[height(state)] + "_" + (char) ('a' + variant);
    }

    public static int variants() { return ORDERS.length; }

    /** Which of the four the {@code sequence}-th piece of work is: every four in a row are all of them, and never the same one twice running. */
    public static int variant(int sequence, int own) {
        int round = Math.floorDiv(sequence, ORDERS.length), place = Math.floorMod(sequence, ORDERS.length);
        int[] order = shuffled(round, own);
        // the last round ended on the one this round would begin with: those two change places
        if (place < 2 && shuffled(round - 1, own)[ORDERS.length - 1] == order[0]) place = 1 - place;
        return order[place];
    }

    private static int[] shuffled(int round, int own) {
        int[] order = {0, 1, 2, 3};
        int h = round * 0x9E3779B1 + own * 0x85EBCA6B;
        for (int i = order.length - 1; i > 0; i--) {
            h ^= h >>> 15;
            h *= 0x2C1B3C6D;
            h ^= h >>> 13;
            int j = Math.floorMod(h >>> 3, i + 1), was = order[i];
            order[i] = order[j];
            order[j] = was;
        }
        return order;
    }

    /** What happens in a tick of it. */
    public enum Cue { NONE, STROKE, PUFF }

    /** What to hear and see {@code ticks} after it began, the blend in counted: the brush in the middle of a stroke, dust blown or fanned off. */
    public static Cue cue(int variant, int ticks) {
        int at = ticks - VillagerAnimationState.WORK_BLEND_TICKS;
        if (at < 0 || at % STEP != STEP / 2) return Cue.NONE;
        char what = ORDERS[variant].charAt(at % TICKS / STEP);
        return what == 'W' || what == 'F' || what == 'S' ? Cue.STROKE : what == 'B' || what == 'N' ? Cue.PUFF : Cue.NONE;
    }

    public static float holdRotation(VillagerAnimationState state, int variant, int axis) { return HOLDS[height(state)][variant * 6 + axis]; }
    public static float holdPosition(VillagerAnimationState state, int variant, int axis) { return HOLDS[height(state)][variant * 6 + 3 + axis]; }
}
