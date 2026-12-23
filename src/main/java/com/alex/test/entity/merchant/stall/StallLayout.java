package com.alex.test.entity.merchant.stall;

import java.util.List;

/**
 * One way a merchant lays out his goods: the frame tiles ({@link StallFrame}) it covers, his stand (0,0) among them,
 * whether it needs a real barrel (pieces set on it), its variants (the Mid's smallest: rugs hung or leaned), and the
 * pack pieces that stay on his back ({@link #ALL} for every one).
 */
public record StallLayout(String name, List<int[]> tiles, boolean needsBarrel, List<String> variants,
                          List<String> staying) {

    /** In {@link #staying}: every piece stays on him. */
    public static final String ALL = "*";

    public boolean has(int r, int f) {
        for (int[] t : tiles) if (t[0] == r && t[1] == f) return true;
        return false;
    }

    /** Whether this pack piece stays on his back (is not set out) in this layout. */
    public boolean stays(String piece) {
        return staying.contains(ALL) || staying.contains(piece);
    }
}
