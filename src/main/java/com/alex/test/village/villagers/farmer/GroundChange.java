package com.alex.test.village.villagers.farmer;

import javax.annotation.Nullable;

/**
 * What a changed block can mean to a farmer. The game changes thousands of blocks a minute (water finding its level, a
 * crop growing, a door); the few that can matter are told apart here, by kind alone, before anybody asks where it was.
 * Game-independent, for plain JUnit tests; {@link FarmGroundWatch} sorts the real blocks.
 *
 * <p>In order: where one place changed twice, the later one here is what is remembered.
 */
public enum GroundChange {
    /** A crop or hoed soil came or went: news for the field that has this very spot. */
    PLANTS,
    /** Something was built, dug or cleared: soil beside a field may be blocked by it, or come free. */
    BUILT,
    /** A water source came or went: fields up to {@link FarmSoilMemory#REACH} blocks from it get wet or fall dry. */
    WATER;

    enum Ground {
        /** A source, also inside a fence or slab. Flowing water wets nothing. */
        WATER,
        HOED,
        PLANT,
        /** Dirt or grass: what a hoe can turn into a field. */
        SOIL,
        /** Air, or what he pulls out himself: grass, ferns, snow. */
        CLEAR,
        OTHER
    }

    /**
     * What it means that {@code after} stands where {@code before} was, or null when a farmer need not know.
     *
     * @param samePlant whether both are the same crop; only asked where both are plants
     */
    @Nullable
    static GroundChange between(Ground before, Ground after, boolean samePlant) {
        if (before == after) return before == Ground.PLANT && !samePlant ? PLANTS : null;
        if (before == Ground.WATER || after == Ground.WATER) return WATER;
        if (either(before, after, Ground.PLANT, Ground.CLEAR) || either(before, after, Ground.HOED, Ground.SOIL)) return PLANTS;
        return BUILT;
    }

    private static boolean either(Ground before, Ground after, Ground one, Ground other) {
        return before == one && after == other || before == other && after == one;
    }
}
