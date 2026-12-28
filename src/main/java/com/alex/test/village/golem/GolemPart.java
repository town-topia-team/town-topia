package com.alex.test.village.golem;

import javax.annotation.Nullable;

/**
 * The blocks of a golem statue: legs, body, the two arms, the head last (as in Minecraft, the pumpkin finishes it). Which of
 * them a golem has says its {@link GolemKind}. Saved by name and by number: never change the order. Counted from the legs block; a front is the way the statue looks, as steps in x
 * and z. No Minecraft types, so it can be tested.
 */
public enum GolemPart {
    LEGS(0, 0), BODY(1, 0), RIGHT_ARM(1, 1), LEFT_ARM(1, -1), HEAD(2, 0), LOW_HEAD(1, 0);

    /** Blocks above the legs, and blocks toward the statue's own right hand. */
    public final int up, right;

    GolemPart(int up, int right) {
        this.up = up;
        this.right = right;
    }

    public int x(int frontX, int frontZ) {
        return -frontZ * right;
    }

    public int z(int frontX, int frontZ) {
        return frontX * right;
    }

    /** What stands in one spot of the world, as far as a statue cares. */
    public enum Cell { IRON, SNOW, COPPER, PUMPKIN, AIR, OTHER }

    /** Looks at the spot this far from the legs block. */
    @FunctionalInterface
    public interface Cells {
        Cell at(int x, int y, int z);
    }

    public boolean fits(GolemKind kind, Cell cell) {
        return cell == (isHead() ? Cell.PUMPKIN : kind.body);
    }

    /** The pumpkin, whichever height it sits at. */
    public boolean isHead() {
        return this == HEAD || this == LOW_HEAD;
    }

    /** The first block still to be put down, or null when the statue is whole. */
    @Nullable
    public static GolemPart missing(GolemKind kind, int frontX, int frontZ, Cells cells) {
        for (GolemPart part : kind.parts) {
            if (!part.fits(kind, cells.at(part.x(frontX, frontZ), part.up, part.z(frontX, frontZ)))) return part;
        }
        return null;
    }

    /**
     * The way a statue on these legs looks, as {x, z}, or null when no upright golem stands here by Minecraft's own
     * rule: all its blocks, and for an iron one air beside the head and beside the legs. The pumpkin's face decides the front. When it
     * looks along the arms, the statue looks to the pumpkin's right; with arms both ways, the pair across the face counts.
     */
    @Nullable
    public static int[] frontOf(GolemKind kind, int faceX, int faceZ, Cells cells) {
        if (stands(kind, faceX, faceZ, cells)) return new int[]{faceX, faceZ};
        return stands(kind, -faceZ, faceX, cells) ? new int[]{-faceZ, faceX} : null;
    }

    private static boolean stands(GolemKind kind, int frontX, int frontZ, Cells cells) {
        if (missing(kind, frontX, frontZ, cells) != null) return false;
        if (kind != GolemKind.IRON) return true;
        for (GolemPart arm : new GolemPart[]{RIGHT_ARM, LEFT_ARM}) {
            int x = arm.x(frontX, frontZ), z = arm.z(frontX, frontZ);
            if (cells.at(x, LEGS.up, z) != Cell.AIR || cells.at(x, HEAD.up, z) != Cell.AIR) return false;
        }
        return true;
    }
}
