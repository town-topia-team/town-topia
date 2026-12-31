package com.alex.test.village.villagers.builder.blueprint;

import java.util.BitSet;

/**
 * Which empty cells of a saved box lie in the open. WorldEdit and Litematica save the whole box, so every empty cell in it
 * would tell the Builder to dig there. With "Keep the ground" only the building's own rooms are emptied: what its walls
 * close in, and what has a floor under it and a roof over it (a hall with an open gate). All other air is left alone.
 *
 * <p>Cells go X fastest, then Z, then Y. No Minecraft types.
 */
public final class OpenAir {
    private OpenAir() {
    }

    /**
     * @param air   the empty cells
     * @param walls blocks the open air can't get through
     * @param roofs blocks that make a room of what is under them (not a tree's)
     * @return the cells of {@code air} that lie in the open
     */
    public static BitSet find(int sizeX, int sizeY, int sizeZ, BitSet air, BitSet walls, BitSet roofs) {
        int layer = sizeX * sizeZ, volume = layer * sizeY;
        BitSet reached = new BitSet(volume);
        int[] stack = new int[1024];
        int top = 0;
        for (int i = 0; i < volume; i++) {
            int x = i % sizeX, z = i / sizeX % sizeZ, y = i / layer;
            boolean edge = x == 0 || z == 0 || y == 0 || x == sizeX - 1 || z == sizeZ - 1 || y == sizeY - 1;
            if (!edge || walls.get(i) || reached.get(i)) continue;
            reached.set(i);
            stack[top++] = i;
            while (top > 0) {
                int at = stack[--top];
                int ax = at % sizeX, az = at / sizeX % sizeZ, ay = at / layer;
                if (top + 6 > stack.length) stack = java.util.Arrays.copyOf(stack, stack.length * 2);
                if (ax > 0) top = visit(at - 1, walls, reached, stack, top);
                if (ax < sizeX - 1) top = visit(at + 1, walls, reached, stack, top);
                if (az > 0) top = visit(at - sizeX, walls, reached, stack, top);
                if (az < sizeZ - 1) top = visit(at + sizeX, walls, reached, stack, top);
                if (ay > 0) top = visit(at - layer, walls, reached, stack, top);
                if (ay < sizeY - 1) top = visit(at + layer, walls, reached, stack, top);
            }
        }
        reached.and(air);
        for (int column = 0; column < layer; column++) {
            int floor = -1, roof = -1;
            for (int y = 0; y < sizeY && floor < 0; y++) if (walls.get(y * layer + column)) floor = y;
            for (int y = sizeY - 1; y >= 0 && roof < 0; y--) if (roofs.get(y * layer + column)) roof = y;
            for (int y = floor + 1; floor >= 0 && y < roof; y++) reached.clear(y * layer + column);
        }
        return reached;
    }

    private static int visit(int cell, BitSet walls, BitSet reached, int[] stack, int top) {
        if (walls.get(cell) || reached.get(cell)) return top;
        reached.set(cell);
        stack[top] = cell;
        return top + 1;
    }
}
