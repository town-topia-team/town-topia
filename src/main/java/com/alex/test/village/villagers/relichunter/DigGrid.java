package com.alex.test.village.villagers.relichunter;

/**
 * The blocks around a Dig Site as the digging and refill rules see them. The
 * Minecraft side answers from the world; tests answer from a few sets.
 */
public interface DigGrid {

    /**
     * A block the tools at hand dig: with a brush dirt (any kind), mud, sand, red sand, gravel
     * or clay; with a pickaxe natural stone and ore.
     */
    boolean soil(int x, int y, int z);

    /** Ground some tool digs, whether or not it is at hand now. */
    default boolean ground(int x, int y, int z) {
        return soil(x, y, z);
    }

    /** Air or anything a villager walks through, with no water or lava in it. */
    boolean open(int x, int y, int z);

    /** Water or lava. */
    boolean hazard(int x, int y, int z);

    /** Sand, gravel or a hanging dripstone: it drops when a block beside or over it goes and nothing is under it. */
    default boolean falls(int x, int y, int z) {
        return false;
    }

    /** A block a villager can step onto from one lower: not water, not a fence or a wall. */
    default boolean floor(int x, int y, int z) {
        return true;
    }

    /**
     * How many blocks below this block's own layer the floor beside it may lie for a Relic Hunter there
     * to dig it: a brush reaches a ledge up to its chest, a pickaxe one over its head.
     */
    default int standBelow(int x, int y, int z) {
        return 2;
    }
}
