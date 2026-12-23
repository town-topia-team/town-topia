package com.alex.test.village.villagers.relichunter;

/**
 * A pit column (x, z) packed into one long, so the Dig Site's rules can hold
 * sets of columns without any Minecraft type. Kept Minecraft-free: JUnit runs
 * without the game on the classpath.
 */
public final class Columns {

    private Columns() {}

    public static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }

    public static int x(long key) {
        return (int) (key >> 32);
    }

    public static int z(long key) {
        return (int) key;
    }
}
