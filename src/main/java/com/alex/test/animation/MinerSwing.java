package com.alex.test.animation;

/**
 * The miner's one swing, played over and over under {@link VillagerAnimationState#MINE} until the block breaks: standing, the
 * pickaxe over his right shoulder and down into the rock ahead, whatever height the block is at (baked by tools/mine).
 *
 * <p>The clip is a loop from the top of the swing to the top of the next. Coming out of the rock takes as long as the
 * blend in, so one block runs into the next without a break: see {@link #speed}.
 */
public final class MinerSwing {

    /**
     * The miner's own animation file, written by tools/mine/pack.sh (geckolib/animations/miner.animation.json; GeckoLib 5
     * names it with no folder and no ending), and the clip in it.
     */
    public static final String FILE = "miner", CLIP = "miner_swing";

    /** Ticks one swing takes at speed 1, and how far into it the pickaxe lands. */
    public static final int TICKS = 16, HIT_TICK = 4;

    /** The fewest hits any block takes, however good the pickaxe. */
    private static final int MIN_HITS = 3;

    /** The pickaxe's turn (degrees) and shift (px) in his fist at the top of the swing: the clip's first axe_hold keys, printed by run.sh OneSwing table. */
    private static final float[] HOLD_ROTATION = {-35.4f, -24.7f, 191.2f}, HOLD_POSITION = {1.00f, 3.56f, 1.21f};
    /** That turn seen from outside, a quaternion (x, y, z, w) in his own frame, and the walking grip's: where the pickaxe heads as it goes up and as it comes down. */
    private static final float[] TOP_TURN = {-0.050f, 0.944f, 0.197f, 0.261f}, CARRY_TURN = {0.12f, 0.2f, -0.08f, 0.97f};

    private MinerSwing() {}

    /** How many hits fill the {@code blockTicks} a block takes, at about {@code pace} times the clip's own speed. */
    public static int hits(int blockTicks, float pace) {
        return Math.max(MIN_HITS, Math.round((blockTicks + 1) * pace / TICKS));
    }

    /**
     * The speed at which exactly {@code hits} swings fit a block and the tick in which he picks the next one. The next
     * block then starts just as he lifts the pickaxe out, and the swing simply goes on.
     */
    public static float speed(int blockTicks, int hits) {
        return hits * TICKS / (float) (blockTicks + 1);
    }

    /**
     * Ticks after a block is started that its {@code hit}-th hit (1-based) counts: the pickaxe goes up, the hits before it, and
     * its own way down; and one more, since the screens run a tick behind and the sound would come before the pickaxe.
     */
    public static int hitTick(int hit, float speed) {
        return 1 + (int) Math.ceil((VillagerAnimationState.WORK_BLEND_TICKS + (hit - 1) * TICKS + HIT_TICK) / (double) speed - 1e-4);
    }

    public static float holdRotation(int axis) { return HOLD_ROTATION[axis]; }
    public static float holdPosition(int axis) { return HOLD_POSITION[axis]; }
    /** One part of the turn the pickaxe is heading for: up over his shoulder, or down into the walking grip again. */
    public static float aim(boolean up, int part) { return (up ? TOP_TURN : CARRY_TURN)[part]; }
}
