package com.alex.test.village.golem;

import javax.annotation.Nullable;

/**
 * When a Delver's block holds a piece of the old golem that lies in the ground, and which one. A roll of its own beside
 * {@code FindTable}: every other find keeps its chance. No Minecraft types, so it can be tested.
 */
public final class AncientFinds {

    /** Blocks below the rim's ground from where on pieces lie. */
    public static final int FROM_DEPTH = 4;
    /** One block in so many holds one ... */
    public static final int ONE_IN = 240;
    /** ... and the block this many after the last piece surely does. */
    public static final int SURE_AT = 420;

    /** Every piece, a bit for each {@link GolemPart} of an iron golem. */
    public static final int ALL = bits();

    private AncientFinds() {}

    private static int bits() {
        int all = 0;
        for (GolemPart part : GolemKind.IRON.parts) all |= bit(part);
        return all;
    }

    public static int bit(GolemPart part) {
        return 1 << part.ordinal();
    }

    public static boolean isDeepEnough(int depth) {
        return depth >= FROM_DEPTH;
    }

    /**
     * @param dug deep blocks since the last piece, this one with them
     * @param r   in [0, 1)
     */
    public static boolean turnsUp(int dug, double r) {
        return dug >= SURE_AT || r < 1.0 / ONE_IN;
    }

    /** One of those still missing, each as likely, from {@code r} in [0, 1); null when all are there. */
    @Nullable
    public static GolemPart which(int have, double r) {
        int left = GolemKind.IRON.parts.size() - count(have);
        if (left <= 0) return null;
        int nth = Math.min(left - 1, (int) (r * left));
        for (GolemPart part : GolemKind.IRON.parts) if ((have & bit(part)) == 0 && nth-- == 0) return part;
        return null;
    }

    public static int count(int have) {
        return Integer.bitCount(have & ALL);
    }
}
