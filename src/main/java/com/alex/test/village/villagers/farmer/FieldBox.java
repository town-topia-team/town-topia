package com.alex.test.village.villagers.farmer;

import com.alex.test.village.villagers.farmer.FarmerPlanning.Point;

import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;

/**
 * Spots in a box around a field, one bit each: "is this one of them" and "is one of them near" without making and
 * hashing a position for every question. A field check asks that a hundred times per tile. No Minecraft in here.
 */
final class FieldBox {

    interface Spot {
        void at(int x, int y, int z);
    }

    /** Two megabytes of bits. Beyond it, or for a few spots far apart, the spots are kept in a list by place. */
    private static final long MOST_CELLS = 1L << 24;
    private static final long CELLS_PER_SPOT = 4096L;

    private final int minX, minY, minZ, sizeX, sizeY, sizeZ;
    private final long[] bits;
    private final Set<Long> scattered;

    FieldBox(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        this(minX, minY, minZ, maxX, maxY, maxZ, MOST_CELLS);
    }

    private FieldBox(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, long mostCells) {
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.sizeX = Math.max(0, maxX - minX + 1);
        this.sizeY = Math.max(0, maxY - minY + 1);
        this.sizeZ = Math.max(0, maxZ - minZ + 1);
        long cells = (long) sizeX * sizeZ * sizeY;
        boolean dense = cells <= Math.min(mostCells, MOST_CELLS);
        this.bits = dense ? new long[(int) ((cells + 63) >> 6)] : null;
        this.scattered = dense ? null : new HashSet<>();
    }

    /** A box that holds exactly {@code spots}. */
    static FieldBox around(Collection<Point> spots) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (Point spot : spots) {
            minX = Math.min(minX, spot.x());
            minY = Math.min(minY, spot.y());
            minZ = Math.min(minZ, spot.z());
            maxX = Math.max(maxX, spot.x());
            maxY = Math.max(maxY, spot.y());
            maxZ = Math.max(maxZ, spot.z());
        }
        if (spots.isEmpty()) return new FieldBox(0, 0, 0, -1, -1, -1);
        FieldBox box = new FieldBox(minX, minY, minZ, maxX, maxY, maxZ, 65_536L + CELLS_PER_SPOT * spots.size());
        for (Point spot : spots) box.add(spot.x(), spot.y(), spot.z());
        return box;
    }

    /** An empty box over the same ground. */
    FieldBox emptyCopy() {
        return new FieldBox(minX, minY, minZ, minX + sizeX - 1, minY + sizeY - 1, minZ + sizeZ - 1,
                bits != null ? MOST_CELLS : -1L);
    }

    /** Room for one number on each spot of the box. */
    FieldNumbers numbers() {
        return new FieldNumbers(minX, minY, minZ, minX + sizeX - 1, minY + sizeY - 1, minZ + sizeZ - 1);
    }

    /** Adds a spot; false when it was in already, or lies outside the box and is left out. */
    boolean add(int x, int y, int z) {
        long cell = cell(x, y, z);
        if (cell < 0) return false;
        if (bits == null) return scattered.add(cell);
        long bit = 1L << cell;
        int word = (int) (cell >> 6);
        if ((bits[word] & bit) != 0) return false;
        bits[word] |= bit;
        return true;
    }

    FieldBox addAnd(int x, int y, int z) {
        add(x, y, z);
        return this;
    }

    /** Takes a spot out; false when it was not in. */
    boolean remove(int x, int y, int z) {
        long cell = cell(x, y, z);
        if (cell < 0) return false;
        if (bits == null) return scattered.remove(cell);
        long bit = 1L << cell;
        int word = (int) (cell >> 6);
        if ((bits[word] & bit) == 0) return false;
        bits[word] &= ~bit;
        return true;
    }

    boolean has(int x, int y, int z) {
        long cell = cell(x, y, z);
        if (cell < 0) return false;
        return bits == null ? scattered.contains(cell) : (bits[(int) (cell >> 6)] & 1L << cell) != 0;
    }

    /** Whether a spot lies at most {@code side} blocks off to each side and {@code height} up or down. */
    boolean hasNear(int x, int y, int z, int side, int height) {
        int fromY = Math.max(y - height, minY), toY = Math.min(y + height, minY + sizeY - 1);
        int fromZ = Math.max(z - side, minZ), toZ = Math.min(z + side, minZ + sizeZ - 1);
        int toX = Math.min(x + side, minX + sizeX - 1);
        for (int nx = Math.max(x - side, minX); nx <= toX; nx++) {
            for (int nz = fromZ; nz <= toZ; nz++) {
                for (int ny = fromY; ny <= toY; ny++) if (has(nx, ny, nz)) return true;
            }
        }
        return false;
    }

    /** Every spot, by x, then z, then from the bottom up: the order a field was always read in. */
    void forEach(Spot action) {
        for (Walk walk = walk(); walk.next(); ) action.at(walk.x(), walk.y(), walk.z());
    }

    Walk walk() {
        return new Walk();
    }

    /** Goes through the spots one by one, in the order of {@link #forEach}; it can stop and go on later. */
    final class Walk {
        private final Iterator<Long> list = bits == null ? scattered.stream().sorted().toList().iterator() : null;
        private int word = -1;
        private long left;
        private long cell;

        boolean next() {
            if (list != null) {
                if (!list.hasNext()) return false;
                cell = list.next();
                return true;
            }
            while (left == 0) {
                if (word + 1 >= bits.length) return false;
                left = bits[++word];
            }
            cell = ((long) word << 6) + Long.numberOfTrailingZeros(left);
            left &= left - 1;
            return true;
        }

        int x() {
            return minX + (int) (cell / sizeY / sizeZ);
        }

        int y() {
            return minY + (int) (cell % sizeY);
        }

        int z() {
            return minZ + (int) (cell / sizeY % sizeZ);
        }
    }

    /** The spot's number in the box, or -1 outside it. */
    private long cell(int x, int y, int z) {
        int dx = x - minX, dy = y - minY, dz = z - minZ;
        if (dx < 0 || dy < 0 || dz < 0 || dx >= sizeX || dy >= sizeY || dz >= sizeZ) return -1L;
        return ((long) dx * sizeZ + dz) * sizeY + dy;
    }
}
