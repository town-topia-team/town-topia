package com.alex.test.village.golem.walk;

/**
 * 16 by 16 blocks of the ground a big golem can stand on (golem walking, round 4). A place is the middle of 2 by 2 blocks, named by the lowest of
 * them: at {@code x, z} the body stands with its middle on {@code x + 1, z + 1}. Several floors may lie above each other there. Never changed once
 * made, so a search on a worker may read it. No Minecraft in here.
 */
public final class WidePatch {

    /** Places of column {@code c} are {@code from[c]} up to {@code from[c + 1]}, lowest first. */
    final int[] from;
    /** How high it stands there, and how much room there is from there up. */
    final float[] stand, room;
    /** Not all four blocks under it are floor: it stands there well, but goes there only along the middle. */
    final boolean[] edge;

    WidePatch(int[] from, float[] stand, float[] room, boolean[] edge) {
        this.from = from;
        this.stand = stand;
        this.room = room;
        this.edge = edge;
    }

    int size() { return stand.length; }

    static int column(int x, int z) { return (x & 15) << 4 | z & 15; }
    static long key(int cx, int cz) { return (long) cx << 32 ^ cz & 0xFFFFFFFFL; }

    /** Collects the places of one patch, column after column. */
    static final class Maker {
        private final int[] from = new int[257];
        private float[] stand = new float[256], room = new float[256];
        private boolean[] edge = new boolean[256];
        private int column, size;

        void add(double stands, double free, boolean atEdge) {
            if (size == stand.length) {
                stand = java.util.Arrays.copyOf(stand, size * 2);
                room = java.util.Arrays.copyOf(room, size * 2);
                edge = java.util.Arrays.copyOf(edge, size * 2);
            }
            stand[size] = (float) stands;
            room[size] = (float) free;
            edge[size++] = atEdge;
        }

        void nextColumn() { from[++column] = size; }
        int column() { return column; }

        WidePatch done() {
            return new WidePatch(from, java.util.Arrays.copyOf(stand, size), java.util.Arrays.copyOf(room, size), java.util.Arrays.copyOf(edge, size));
        }
    }
}
