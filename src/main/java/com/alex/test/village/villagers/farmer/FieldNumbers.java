package com.alex.test.village.villagers.farmer;

import java.util.HashMap;
import java.util.Map;

/** One number for each spot in a box around a field (its plot, its crop); 0 where nothing was written. No Minecraft in here. */
final class FieldNumbers {

    /** Holds nothing. */
    static final FieldNumbers NONE = new FieldNumbers(0, 0, 0, -1, -1, -1);

    /** A megabyte of numbers. A field spread wider than that keeps them in a map. */
    private static final long MOST_CELLS = 1L << 18;

    final int minY, maxY;
    private final int minX, minZ, sizeX, sizeZ;
    private final int[] numbers;
    private final Map<Long, Integer> scattered;

    FieldNumbers(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.maxY = maxY;
        this.sizeX = Math.max(0, maxX - minX + 1);
        this.sizeZ = Math.max(0, maxZ - minZ + 1);
        long cells = (long) sizeX * sizeZ * Math.max(0, maxY - minY + 1);
        this.numbers = cells <= MOST_CELLS ? new int[(int) cells] : null;
        this.scattered = numbers == null ? new HashMap<>() : null;
    }

    void put(int x, int y, int z, int number) {
        long cell = cell(x, y, z);
        if (cell < 0) return;
        if (numbers != null) numbers[(int) cell] = number;
        else scattered.put(cell, number);
    }

    int get(int x, int y, int z) {
        long cell = cell(x, y, z);
        if (cell < 0) return 0;
        return numbers != null ? numbers[(int) cell] : scattered.getOrDefault(cell, 0);
    }

    private long cell(int x, int y, int z) {
        int dx = x - minX, dz = z - minZ;
        if (dx < 0 || dz < 0 || dx >= sizeX || dz >= sizeZ || y < minY || y > maxY) return -1L;
        return ((long) dx * sizeZ + dz) * (maxY - minY + 1) + y - minY;
    }
}
