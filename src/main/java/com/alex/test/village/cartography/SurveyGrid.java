package com.alex.test.village.cartography;

import java.util.ArrayList;
import java.util.List;

/** Cuts a village's land into the parts a Cartographer looks at from one spot each. Minecraft-free. */
public final class SurveyGrid {

    private SurveyGrid() {}

    /** A part of the land in chunks, both ends included. */
    public record Part(int minX, int minZ, int maxX, int maxZ) {
        /** The part's middle, in blocks. */
        public int middleX() { return (minX + maxX + 1) * 8; }
        public int middleZ() { return (minZ + maxZ + 1) * 8; }
        public int chunks() { return (maxX - minX + 1) * (maxZ - minZ + 1); }
        /** Half its longer side, in blocks. */
        public int reach() { return Math.max(maxX - minX, maxZ - minZ) * 8 + 8; }
    }

    /**
     * The land {minX, minZ, maxX, maxZ} in parts of at most {@code size} chunks a side, all about
     * the same size: 19 chunks in fives are 5, 5, 5 and 4, never three fives and a sliver.
     */
    public static List<Part> parts(int[] land, int size) {
        int[] xs = cuts(land[0], land[2], size);
        int[] zs = cuts(land[1], land[3], size);
        List<Part> parts = new ArrayList<>((xs.length - 1) * (zs.length - 1));
        for (int z = 0; z + 1 < zs.length; z++) {
            for (int x = 0; x + 1 < xs.length; x++) {
                parts.add(new Part(xs[x], zs[z], xs[x + 1] - 1, zs[z + 1] - 1));
            }
        }
        return parts;
    }

    /** First chunk of each piece, and one past the last. */
    private static int[] cuts(int min, int max, int size) {
        int length = Math.max(1, max - min + 1);
        int pieces = (length + size - 1) / size;
        int[] cuts = new int[pieces + 1];
        for (int i = 0; i <= pieces; i++) cuts[i] = min + (int) ((long) i * length / pieces);
        return cuts;
    }
}
