package com.alex.test.village.villagers.builder.blueprint;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;

/**
 * Which water of a building the Builder pours, a Water Bucket each: a well, a fountain, the holes in a field. A moat or a
 * lake is left dry, as all water was before: nobody brings hundreds of buckets, and the order would never end. Water that
 * comes by itself (between two sources, with a floor under it) needs no bucket.
 *
 * <p>Asked of the file when it is read and of the world when a building is copied. Asking again about what it left to pour
 * gives the same, however the building was turned meanwhile. Knows nothing of Minecraft: cells are numbers, x fastest,
 * then z, then y.
 */
public final class SmallWater {
    /** Most buckets one building asks for; the smallest waters go first. */
    public static final int MOST = 8;

    private final int sizeX, sizeZ, layer, volume;
    private final BitSet water;

    /** {@code pour}: takes a bucket; {@code comes}: fills up by itself then; {@code dry}: left to the player. */
    public record Found(BitSet pour, BitSet comes, BitSet dry) {}

    private SmallWater(int sizeX, int sizeY, int sizeZ, BitSet water) {
        this.sizeX = sizeX;
        this.sizeZ = sizeZ;
        this.layer = sizeX * sizeZ;
        this.volume = layer * sizeY;
        this.water = water;
    }

    /**
     * @param water the still water
     * @param floor what water can stand on (not the water itself)
     * @param open  cells that would let it out: water beside one, or over one that is no floor either, is left dry
     * @param edges the box's four sides let it out too; false: what is there is not known yet
     */
    public static Found find(int sizeX, int sizeY, int sizeZ, BitSet water, BitSet floor, BitSet open, boolean edges) {
        return new SmallWater(sizeX, sizeY, sizeZ, water).find(floor, open, edges);
    }

    private Found find(BitSet floor, BitSet open, boolean edges) {
        Found out = new Found(new BitSet(volume), new BitSet(volume), new BitSet(volume));
        BitSet seen = new BitSet(volume);
        List<BitSet> pools = new ArrayList<>(), buckets = new ArrayList<>();
        for (int cell = water.nextSetBit(0); cell >= 0; cell = water.nextSetBit(cell + 1)) {
            if (seen.get(cell)) continue;
            BitSet pool = pool(cell, seen);
            if (runsOut(pool, floor, open, edges)) {
                out.dry().or(pool);
                continue;
            }
            pools.add(pool);
            buckets.add(buckets(pool, floor));
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < pools.size(); i++) order.add(i);
        order.sort(Comparator.comparingInt(i -> buckets.get(i).cardinality()));
        int used = 0;
        for (int i : order) {
            BitSet pool = pools.get(i), poured = buckets.get(i);
            used += poured.cardinality();
            if (used > MOST) {
                out.dry().or(pool);
                continue;
            }
            out.pour().or(poured);
            pool.andNot(poured);
            out.comes().or(pool);
        }
        return out;
    }

    /** All the water that touches this cell. */
    private BitSet pool(int from, BitSet seen) {
        BitSet pool = new BitSet(volume);
        int[] stack = new int[64];
        int top = 0;
        stack[top++] = from;
        seen.set(from);
        while (top > 0) {
            int cell = stack[--top];
            pool.set(cell);
            for (int side = 0; side < 6; side++) {
                int next = side < 4 ? beside(cell, side) : side == 4 ? cell - layer : cell + layer;
                if (next < 0 || next >= volume || !water.get(next) || seen.get(next)) continue;
                seen.set(next);
                if (top == stack.length) stack = java.util.Arrays.copyOf(stack, top * 2);
                stack[top++] = next;
            }
        }
        return pool;
    }

    /**
     * The cells of a pool that take a bucket. Each cell with two others still on the list beside it is taken off: those two
     * make it a source again. Whatever is taken off later never rests on what went before, so filled in from the end all of it comes.
     */
    private BitSet buckets(BitSet pool, BitSet floor) {
        BitSet left = (BitSet) pool.clone();
        for (int cell = pool.nextSetBit(0); cell >= 0; cell = pool.nextSetBit(cell + 1)) {
            int below = cell - layer, sources = 0;
            // Under the box: the ground, most likely. Without one it only runs there instead of standing.
            if (below >= 0 && !floor.get(below) && !water.get(below)) continue;
            for (int side = 0; side < 4; side++) {
                int next = beside(cell, side);
                if (next >= 0 && left.get(next)) sources++;
            }
            if (sources >= 2) left.clear(cell);
        }
        return left;
    }

    private boolean runsOut(BitSet pool, BitSet floor, BitSet open, boolean edges) {
        for (int cell = pool.nextSetBit(0); cell >= 0; cell = pool.nextSetBit(cell + 1)) {
            if (cell >= layer && open.get(cell - layer) && !floor.get(cell - layer)) return true;
            for (int side = 0; side < 4; side++) {
                int next = beside(cell, side);
                if (next < 0 ? edges : open.get(next)) return true;
            }
        }
        return false;
    }

    /** The cell west, east, north or south of this one; -1 past the edge. */
    private int beside(int cell, int side) {
        int x = cell % sizeX, z = cell / sizeX % sizeZ;
        return switch (side) {
            case 0 -> x > 0 ? cell - 1 : -1;
            case 1 -> x < sizeX - 1 ? cell + 1 : -1;
            case 2 -> z > 0 ? cell - sizeX : -1;
            default -> z < sizeZ - 1 ? cell + sizeX : -1;
        };
    }
}
