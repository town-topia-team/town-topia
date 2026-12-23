package com.alex.test.village.villagers.relichunter;

/**
 * Which soil a druid grows back into a Dig Site, by the land around it and
 * the depth. Clay gets commoner deeper down everywhere: clay is the main thing
 * the player who suggested the job wanted. Minecraft-free.
 *
 * <pre>
 *   land       depth 1-3                      4-7                          8 and deeper
 *   PLAIN      dirt 80  gravel 10  clay 10    dirt 40  gravel 30  clay 30  dirt 10  gravel 40  clay 50
 *   DESERT     sand 85  gravel 5   clay 10    sand 60  gravel 20  clay 20  sand 40  gravel 30  clay 30
 *   BADLANDS   red sand as DESERT's sand
 *   SWAMP      mud 50   dirt 20    clay 30    mud 40   clay 50    gravel 10  clay 60 mud 30    gravel 10
 *   WET        sand 40  dirt 20    clay 40    clay 50  sand 30    gravel 20  clay 60 gravel 30 sand 10
 * </pre>
 * WET is land by a river or a beach.
 */
public final class SoilMix {

    private SoilMix() {}

    public enum Land { PLAIN, DESERT, BADLANDS, SWAMP, WET }

    /** The last four are stone: only {@link #stone} gives them. */
    public enum Soil { DIRT, GRAVEL, CLAY, SAND, RED_SAND, MUD, STONE, DEEPSLATE, SANDSTONE, RED_SANDSTONE }

    /**
     * From this depth down (the pit's five lowest layers) druids put stone back instead of earth, at a
     * site whose Relic Hunters cut stone (2026-12-21).
     */
    public static final int STONE_DEPTH = 12;

    /** The land's own stone; {@code deep} is below the world's y 0, where stone is deepslate. */
    public static Soil stone(Land land, boolean deep) {
        if (deep) return Soil.DEEPSLATE;
        return switch (land) {
            case DESERT -> Soil.SANDSTONE;
            case BADLANDS -> Soil.RED_SANDSTONE;
            default -> Soil.STONE;
        };
    }

    private record Share(Soil soil, int percent) {}

    private static Share s(Soil soil, int percent) {
        return new Share(soil, percent);
    }

    /** [land][depth band] -> shares adding up to 100. */
    private static final Share[][][] TABLE = {
            { // PLAIN
                    {s(Soil.DIRT, 80), s(Soil.GRAVEL, 10), s(Soil.CLAY, 10)},
                    {s(Soil.DIRT, 40), s(Soil.GRAVEL, 30), s(Soil.CLAY, 30)},
                    {s(Soil.DIRT, 10), s(Soil.GRAVEL, 40), s(Soil.CLAY, 50)}},
            { // DESERT
                    {s(Soil.SAND, 85), s(Soil.GRAVEL, 5), s(Soil.CLAY, 10)},
                    {s(Soil.SAND, 60), s(Soil.GRAVEL, 20), s(Soil.CLAY, 20)},
                    {s(Soil.SAND, 40), s(Soil.GRAVEL, 30), s(Soil.CLAY, 30)}},
            { // BADLANDS
                    {s(Soil.RED_SAND, 85), s(Soil.GRAVEL, 5), s(Soil.CLAY, 10)},
                    {s(Soil.RED_SAND, 60), s(Soil.GRAVEL, 20), s(Soil.CLAY, 20)},
                    {s(Soil.RED_SAND, 40), s(Soil.GRAVEL, 30), s(Soil.CLAY, 30)}},
            { // SWAMP
                    {s(Soil.MUD, 50), s(Soil.DIRT, 20), s(Soil.CLAY, 30)},
                    {s(Soil.MUD, 40), s(Soil.CLAY, 50), s(Soil.GRAVEL, 10)},
                    {s(Soil.CLAY, 60), s(Soil.MUD, 30), s(Soil.GRAVEL, 10)}},
            { // WET
                    {s(Soil.SAND, 40), s(Soil.DIRT, 20), s(Soil.CLAY, 40)},
                    {s(Soil.CLAY, 50), s(Soil.SAND, 30), s(Soil.GRAVEL, 20)},
                    {s(Soil.CLAY, 60), s(Soil.GRAVEL, 30), s(Soil.SAND, 10)}},
    };

    /** The soil for one block {@code depth} below the rim, from {@code r} in [0, 1). */
    public static Soil pick(Land land, int depth, double r) {
        Share[] shares = TABLE[land.ordinal()][depth <= 3 ? 0 : depth <= 7 ? 1 : 2];
        double upTo = 0.0;
        for (Share share : shares) {
            upTo += share.percent() / 100.0;
            if (r < upTo) return share.soil();
        }
        return shares[shares.length - 1].soil();
    }
}
