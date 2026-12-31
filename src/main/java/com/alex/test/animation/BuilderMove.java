package com.alex.test.animation;

import javax.annotation.Nullable;

/**
 * The Builder's moves for putting one block (or small thing) in its place, and which one fits where (tools/builder).
 * {@link #right}, {@link #up}, {@link #forward} are the place each clip was made for, in px from the middle of the tile
 * he stands on; the client carries the drawn block from there over to the real cell as his hands let go
 * (client BuilderProps). Plain numbers only, no Minecraft classes: unit tested.
 */
public enum BuilderMove {
    SET_LEFT(VillagerAnimationState.BUILDER_SET_LEFT, -16, 8, 16),
    SET_AHEAD(VillagerAnimationState.BUILDER_SET_AHEAD, 0, 8, 16),
    SET_RIGHT(VillagerAnimationState.BUILDER_SET_RIGHT, 16, 8, 16),
    SET_BELOW(VillagerAnimationState.BUILDER_SET_BELOW, 0, -8, 16),
    PRESS_R(VillagerAnimationState.BUILDER_PRESS_R, 0, 24, 16),
    PRESS_L(VillagerAnimationState.BUILDER_PRESS_L, 0, 24, 16),
    PUSH_AHEAD(VillagerAnimationState.BUILDER_PUSH_AHEAD, 0, 40, 16),
    PUSH_ABOVE(VillagerAnimationState.BUILDER_PUSH_ABOVE, 0, 40, 0),
    HEAVE_R(VillagerAnimationState.BUILDER_HEAVE_R, 0, 72, 16),
    HEAVE_L(VillagerAnimationState.BUILDER_HEAVE_L, 0, 72, 16),
    TOSS_R(VillagerAnimationState.BUILDER_TOSS_R, 0, 8, 56),
    TOSS_L(VillagerAnimationState.BUILDER_TOSS_L, 0, 8, 56),
    FIX_LOW(VillagerAnimationState.BUILDER_FIX_LOW, 0, 5, 16),
    FIX_MID(VillagerAnimationState.BUILDER_FIX_MID, 0, 25, 13),
    FIX_HIGH(VillagerAnimationState.BUILDER_FIX_HIGH, 0, 40, 10);

    public final VillagerAnimationState state;
    public final float right, up, forward;

    BuilderMove(VillagerAnimationState state, float right, float up, float forward) {
        this.state = state;
        this.right = right;
        this.up = up;
        this.forward = forward;
    }

    /** A move and the way he faces for it, in Minecraft's yaw (0 south, 90 west). */
    public record Pick(BuilderMove move, float yaw) {}

    /** The move a state plays, or null for any other state. */
    @Nullable
    public static BuilderMove of(VillagerAnimationState state) {
        if (!state.isBuilderPlacing()) return null;
        for (BuilderMove move : values()) if (move.state == state) return move;
        return null;
    }

    /** Down on his knee for it. */
    public boolean kneels() {
        return state.isBuilderKneeling();
    }

    /** One hand on a small thing. */
    public boolean oneHand() {
        return this == FIX_LOW || this == FIX_MID || this == FIX_HIGH;
    }

    /** Out of his hands and through the air: up high, or far off. The only moves for what he cannot get near. */
    public boolean isThrow() {
        return this == HEAVE_R || this == HEAVE_L || this == TOSS_R || this == TOSS_L;
    }

    /** Most ticks a throw flies longer than its clip shows; the clip's time limit (VillagerAnimationState.getDuration) allows for it. */
    public static final int MOST_EXTRA = 28;

    /**
     * Ticks a throw to a cell this far from his feet flies longer than its clip shows: about one a block past 5, so 16 blocks
     * take a second and not the clip's 0.4, and 32 up to the top of a tower two. Server (when the block is set) and client (the
     * drawn flight) both ask here.
     */
    public static int flightExtra(int dx, int dy, int dz) {
        double d = Math.sqrt(dx * dx + (dy - 1) * (dy - 1) + dz * dz);
        return (int) Math.max(0, Math.min(MOST_EXTRA, Math.round(d - 5)));
    }

    /** Ticks a thrown tool takes back to his hand. */
    public static int backTicks(int extra) {
        return 6 + extra * 5 / 12;
    }

    /**
     * The move that fits a cell {@code dx, dy, dz} blocks from the cell his feet are in.
     *
     * @param small     a torch, a lantern, a flower: one hand is enough
     * @param tall      two blocks high (a door): never from the knee
     * @param otherSide the mirrored twin, so the same move is not seen twice in a row
     * @param yaw       the way he faces now: kept where the cell leaves a choice
     */
    public static Pick pick(int dx, int dy, int dz, boolean small, boolean tall, boolean otherSide, float yaw) {
        int far = Math.max(Math.abs(dx), Math.abs(dz));
        float at = far == 0 ? yaw : yawTo(dx, dz);
        // Deep below: over the edge with it. Lowered from his knee it would drop out of his hands for blocks on end.
        if (dy < -2) return new Pick(otherSide ? TOSS_L : TOSS_R, at);
        if (far >= 2) {
            // Up high a lob would come in too flat, unless it goes much further than up; a small thing is light enough for one.
            if (dy >= 2 && !small && (far <= 5 || far <= 2 * dy)) return new Pick(otherSide ? HEAVE_L : HEAVE_R, at);
            return new Pick(otherSide ? TOSS_L : TOSS_R, at);
        }
        if (small && dy < 3) return new Pick(dy <= 0 ? FIX_LOW : dy == 1 ? FIX_MID : FIX_HIGH, at);
        if (small) return new Pick(otherSide ? TOSS_L : TOSS_R, at);
        if (dy >= 3) return new Pick(otherSide ? HEAVE_L : HEAVE_R, at);
        if (dy == 2) return new Pick(far == 0 ? PUSH_ABOVE : PUSH_AHEAD, at);
        if (dy == 1 || tall && dy == 0) return new Pick(otherSide ? PRESS_L : PRESS_R, at);
        if (dy < 0 || far == 0) return new Pick(SET_BELOW, at);
        if (dx == 0 || dz == 0) return new Pick(SET_AHEAD, at);
        // A corner: he kneels square to the row, so the block goes in at his left or his right.
        float alongX = yawTo(dx, 0), alongZ = yawTo(0, dz);
        float square = turn(yaw, alongX) <= turn(yaw, alongZ) ? alongX : alongZ;
        return new Pick(rightOf(square, dx, dz) > 0 ? SET_RIGHT : SET_LEFT, square);
    }

    /** The same for someone who stays on his feet (the Miner at a hole in the rock): a low cell gets the block from before his chest. */
    public static Pick pickStanding(int dx, int dy, int dz, boolean otherSide, float yaw) {
        Pick pick = pick(dx, dy, dz, false, false, otherSide, yaw);
        if (!pick.move().kneels()) return pick;
        return new Pick(otherSide ? PRESS_L : PRESS_R, dx == 0 && dz == 0 ? yaw : yawTo(dx, dz));
    }

    /**
     * Whether he can do a cell this far away by hand (or, over his head, with one good heave) from where he stands. Else he
     * takes a step first if there is a spot for it (WalkFeel.buildClose).
     */
    public static boolean handy(int dx, int dy, int dz) {
        int far = Math.max(Math.abs(dx), Math.abs(dz));
        if (dy < -2) return false;
        if (far == 0) return dy >= 2;                 // not the cell he stands in, nor the floor under him
        return far == 1 || far == 2 && dy >= 3;       // out of his reach anyway: heaved up, as well from two away
    }

    /** The same for breaking a block: a tool's length away, and not the floor he stands on. */
    public static boolean handyToDig(int dx, int dy, int dz) {
        int far = Math.max(Math.abs(dx), Math.abs(dz));
        return far <= 2 && !(far == 0 && dy == -1);
    }

    /**
     * Whether the cell is done with his hands (or the tool in them) on it, nothing thrown. Handy but not this, he looks for a
     * better spot first and throws only when there is none (WalkFeel.buildFar).
     */
    public static boolean byHand(int dx, int dy, int dz) {
        return handy(dx, dy, dz) && Math.max(Math.abs(dx), Math.abs(dz)) <= 1 && dy <= 2;
    }

    /** The same for breaking a block: further off his tool would swing at the air, so he throws it. */
    public static boolean byHandToDig(int dx, int dy, int dz) {
        return handyToDig(dx, dy, dz) && Math.abs(dy) <= 3;
    }

    /** Minecraft's yaw toward {@code dx, dz}. */
    public static float yawTo(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    /** How far {@code dx, dz} lies to the right of someone facing {@code yaw}. */
    static double rightOf(float yaw, double dx, double dz) {
        double a = Math.toRadians(yaw);
        return -dx * Math.cos(a) - dz * Math.sin(a);
    }

    private static float turn(float from, float to) {
        float d = Math.abs(to - from) % 360f;
        return d > 180f ? 360f - d : d;
    }
}
