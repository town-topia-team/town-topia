package com.alex.test.entity.merchant.stall;

/**
 * The merchant's own frame at his stall: tile {@code (r, f)} is r tiles to his right and f tiles forward of his stand.
 * The stand is (0,0), the barrel (his counter) (0,1), the customer's tile (0,2). The clip tool uses the same frame:
 * tile (r, f) covers model x [16r-8, 16r+8] and z [-16f-8, -16f+8] (forward is -z).
 */
public record StallFrame(Tile stand, Dir forward) {

    /** Whether the model's +x side is his right in the world (checked in game once; the tool keys x by tile r). */
    public static final boolean MODEL_X_IS_RIGHT = true;

    public enum Dir {
        NORTH(0, -1), EAST(1, 0), SOUTH(0, 1), WEST(-1, 0);

        private final int dx, dz;

        Dir(int dx, int dz) { this.dx = dx; this.dz = dz; }

        public int dx() { return dx; }

        public int dz() { return dz; }

        /** A quarter turn clockwise seen from above (north to east). */
        public Dir clockwise() { return values()[(ordinal() + 1) % 4]; }

        public Dir opposite() { return values()[(ordinal() + 2) % 4]; }

        /** The direction of a one-step offset, or null when it is not one. */
        public static Dir of(int dx, int dz) {
            for (Dir d : values()) if (d.dx == dx && d.dz == dz) return d;
            return null;
        }
    }

    /** The world tile of frame tile (r, f): his right is the forward direction turned clockwise. */
    public Tile toWorld(int r, int f) {
        Dir right = forward.clockwise();
        return stand.plus(f * forward.dx + r * right.dx, f * forward.dz + r * right.dz);
    }

    public Tile barrel() { return toWorld(0, 1); }

    public Tile customer() { return toWorld(0, 2); }
}
