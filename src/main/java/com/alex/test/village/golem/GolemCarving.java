package com.alex.test.village.golem;

/**
 * How far a statue is, counted in thousandths of its carving. Every block is an equal share: the Sculptor sets one down,
 * carves it, and only then fetches the next. A golem the player built has its rough shape already, only the face is left
 * to carve. No Minecraft types, so it can be tested.
 */
public final class GolemCarving {

    public static final int WHOLE = 1000;

    public enum Next { SET_BLOCK, CARVE, READY }

    private GolemCarving() {}

    /** @param blocks how many of its blocks stand, counted up to the first one missing */
    public static Next next(GolemKind kind, int blocks, int shaped) {
        if (shaped < most(kind, blocks)) return Next.CARVE;
        return blocks < kind.parts.size() ? Next.SET_BLOCK : Next.READY;
    }

    /** As far as the blocks that stand can be carved. */
    public static int most(GolemKind kind, int blocks) {
        return Math.min(WHOLE, blocks * WHOLE / kind.parts.size());
    }

    public static int builtByHand(GolemKind kind) {
        return most(kind, kind.parts.size() - 1);
    }

    /** The block being carved at this point. */
    public static GolemPart at(GolemKind kind, int shaped) {
        int block = 0;
        while (block < kind.parts.size() - 1 && most(kind, block + 1) <= shaped) block++;
        return kind.parts.get(block);
    }

    /** What is left of the carving when this block is put down anew: a fresh block has nothing carved in it. */
    public static int afterSetting(GolemKind kind, GolemPart part, int shaped) {
        return Math.min(shaped, most(kind, kind.index(part)));
    }

    public static float perTick(GolemKind kind, int level) {
        return (float) WHOLE / SculptorBalance.makeTicks(kind, level);
    }
}
