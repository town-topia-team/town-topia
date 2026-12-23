package com.alex.test.entity.merchant.stall;

/** A floor column of a stall, by block x and z (the floor level is the stall's, see {@link StallSpace}). */
public record Tile(int x, int z) {

    public Tile plus(int dx, int dz) { return new Tile(x + dx, z + dz); }

    /** Steps apart counting diagonals as one (the "within 3 blocks" of a stroll). */
    public int chebyshev(Tile o) { return Math.max(Math.abs(x - o.x), Math.abs(z - o.z)); }
}
