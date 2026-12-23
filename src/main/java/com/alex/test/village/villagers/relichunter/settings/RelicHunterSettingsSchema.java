package com.alex.test.village.villagers.relichunter.settings;

import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.settings.SettingsSchema;

import java.util.ArrayList;
import java.util.List;

/**
 * Relic Hunter's settings (see {@code DruidSettingsSchema} for the shape).
 * The finds it always keeps (clay, sherds, seeds, ore, discs, gems) are not
 * listed: only the plain blocks can be left in the pit's spoil.
 */
public final class RelicHunterSettingsSchema {

    public static final String WORK_ENABLED = "work_enabled";
    public static final String KEEP_FINDS = "keep_finds";
    public static final String MAKE_POTS = "make_pots";
    public static final String BAKE_BRICKS = "bake_bricks";
    public static final String MAKE_FLOWER_POTS = "make_flower_pots";
    public static final String MAKE_BRICK_BLOCKS = "make_brick_blocks";
    public static final String KEEP_SHERDS = "keep_sherds";
    public static final String ANNOUNCE_RARE = "announce_rare";
    /** Cuts the stone under the earth with a pickaxe (2026-12-21); off, only the brush digs. */
    public static final String CUT_STONE = "cut_stone";

    public static final String DIRT = "minecraft:dirt";
    public static final String SAND = "minecraft:sand";
    public static final String RED_SAND = "minecraft:red_sand";
    public static final String GRAVEL = "minecraft:gravel";
    public static final String MUD = "minecraft:mud";
    /** Every plain stone it cuts, whatever its kind; ore is always kept. */
    public static final String STONE = "minecraft:stone";

    // Grindstone (2026-12-21, the Quarryman's settings; the add-on's defaults).
    /** How many of each product it makes up to: 0 makes none. */
    public static final String GRIND_GRAVEL = "grind_gravel";
    public static final String GRIND_SAND = "grind_sand";
    public static final String GRIND_RED_SAND = "grind_red_sand";
    public static final String GRIND_FLINT = "grind_flint";
    /** Which stones it may grind (entries are item ids). */
    public static final String GRIND_STONES = "grind_stones";
    /** Per stone, how many it leaves in storage: {@link #stoneLeftId}. */
    private static final String STONE_LEFT_PREFIX = "stone_left_";

    public static final String COBBLESTONE = "minecraft:cobblestone";
    public static final String COBBLED_DEEPSLATE = "minecraft:cobbled_deepslate";
    public static final String TUFF = "minecraft:tuff";
    public static final String ANDESITE = "minecraft:andesite";
    public static final String DIORITE = "minecraft:diorite";
    public static final String GRANITE = "minecraft:granite";
    public static final String SANDSTONE = "minecraft:sandstone";
    public static final String RED_SANDSTONE = "minecraft:red_sandstone";

    /** A stone it may grind: item id, label, on at first, kept at first, what it gives. */
    private record Stone(String id, String label, boolean on, int left, String gives) {}

    private static final List<Stone> STONES = List.of(
            new Stone(COBBLESTONE, "Cobblestone", true, 128, "gravel"),
            new Stone(COBBLED_DEEPSLATE, "Cobbled deepslate", true, 64, "gravel"),
            new Stone(TUFF, "Tuff", false, 64, "gravel"),
            new Stone(ANDESITE, "Andesite", false, 64, "gravel"),
            new Stone(DIORITE, "Diorite", false, 64, "gravel"),
            new Stone(GRANITE, "Granite", false, 64, "gravel"),
            new Stone(SANDSTONE, "Sandstone", false, 64, "4 sand each"),
            new Stone(RED_SANDSTONE, "Red sandstone", false, 64, "4 red sand each"));

    /** The setting for how many of {@code itemId} (a stone above) stay in storage. */
    public static String stoneLeftId(String itemId) {
        return STONE_LEFT_PREFIX + itemId.substring(itemId.indexOf(':') + 1);
    }

    public static final SettingsSchema SCHEMA = new SettingsSchema(
            Profession.RELIC_HUNTER,
            "RelicHunterSettings",
            List.of(
                    new SettingsSchema.Section("Behaviour", List.of(
                            SettingsSchema.Row.masterToggle(
                                    WORK_ENABLED, "Working", true)
                                    .describedAs("ON: digs at the Dig Site for\nold things.\n"
                                            + "OFF: stays out of the pit."),
                            SettingsSchema.Row.behaviorToggle(
                                    MAKE_POTS, "Making Pots", true)
                                    .describedAs("ON: makes decorated pots at\nthe Dig Site's crafting table.\n"
                                            + "OFF: makes no pots. Ladders\nare always made."),
                            SettingsSchema.Row.behaviorToggle(
                                    BAKE_BRICKS, "Baking Bricks", true)
                                    .describedAs("ON: bakes clay into bricks in\nthe Dig Site's furnace.\n"
                                            + "OFF: leaves the clay as it is."),
                            SettingsSchema.Row.behaviorToggle(
                                    MAKE_FLOWER_POTS, "Making Flower Pots", true)
                                    .describedAs("ON: makes a few flower pots\nfrom spare bricks.\n"
                                            + "OFF: makes none."),
                            SettingsSchema.Row.behaviorToggle(
                                    MAKE_BRICK_BLOCKS, "Making Brick Blocks", true)
                                    .describedAs("ON: turns spare bricks into\nbrick blocks for building.\n"
                                            + "OFF: keeps the bricks loose."),
                            SettingsSchema.Row.behaviorToggle(
                                    KEEP_SHERDS, "Keeping Sherds", false)
                                    .describedAs("ON: never puts sherds on pots,\nso you can collect them.\n"
                                            + "OFF: uses them to decorate pots."),
                            SettingsSchema.Row.behaviorToggle(
                                    ANNOUNCE_RARE, "Telling Rare Finds", true)
                                    .describedAs("ON: says in chat when it finds a\ndisc, an emerald, a diamond or a new\n"
                                            + "piece for the village's collection.\nOFF: keeps quiet about them."),
                            SettingsSchema.Row.behaviorToggle(
                                    CUT_STONE, "Cutting Stone", true)
                                    .describedAs("ON: cuts the stone under the earth\nwith a pickaxe and digs deeper.\n"
                                            + "OFF: stops where the earth ends."))),
                    new SettingsSchema.Section("Finds", List.of(
                            SettingsSchema.Row.allowList(KEEP_FINDS, "Blocks it keeps", List.of(
                                    new SettingsSchema.AllowListEntry(DIRT, "Dirt", true),
                                    new SettingsSchema.AllowListEntry(SAND, "Sand", true),
                                    new SettingsSchema.AllowListEntry(RED_SAND, "Red sand", true),
                                    new SettingsSchema.AllowListEntry(GRAVEL, "Gravel", true),
                                    new SettingsSchema.AllowListEntry(MUD, "Mud", true),
                                    new SettingsSchema.AllowListEntry(STONE, "Stone", true)))
                                    .describedAs("ON: brings this block home\nfor storage.\n"
                                            + "OFF: leaves nothing of it."))),
                    // Last, so the rows before it keep their places in the settings packet.
                    new SettingsSchema.Section("Grindstone", grindRows())));

    private RelicHunterSettingsSchema() {}

    /**
     * The Grindstone tab: how much of each product to keep, which stones it may
     * grind, and how many of each stone it leaves in storage for builders.
     * Rows are found by id, never by position.
     */
    private static List<SettingsSchema.Row> grindRows() {
        List<SettingsSchema.Row> rows = new ArrayList<>();
        rows.add(SettingsSchema.Row.header("Making"));
        rows.add(SettingsSchema.Row.numericStepper(GRIND_GRAVEL, "Gravel to keep", 128, 0, 256, 8)
                .describedAs("Grinds stone into gravel at the\nDig Site's grindstone until storage\n"
                        + "holds this many. 0 makes none."));
        rows.add(SettingsSchema.Row.numericStepper(GRIND_SAND, "Sand to keep", 128, 0, 256, 8)
                .describedAs("Grinds gravel, or sandstone when it\nis on below, into sand until storage\n"
                        + "holds this many. 0 makes none."));
        rows.add(SettingsSchema.Row.numericStepper(GRIND_RED_SAND, "Red sand to keep", 64, 0, 256, 8)
                .describedAs("Grinds red sandstone into red sand.\nOnly when red sandstone is on below.\n"
                        + "0 makes none."));
        rows.add(SettingsSchema.Row.numericStepper(GRIND_FLINT, "Flint to keep", 64, 0, 256, 8)
                .describedAs("Knocks flint out of gravel, two\ngravel for one flint, until storage\n"
                        + "holds this many. 0 makes none."));
        List<SettingsSchema.AllowListEntry> stones = new ArrayList<>();
        for (Stone stone : STONES) {
            stones.add(new SettingsSchema.AllowListEntry(stone.id(), stone.label(), stone.on(),
                    "ON: grinds it into " + stone.gives() + ".\nOFF: leaves it for building."));
        }
        rows.add(SettingsSchema.Row.allowList(GRIND_STONES, "Stone it grinds", stones)
                .describedAs("ON: grinds this stone.\nOFF: leaves it for building."));
        rows.add(SettingsSchema.Row.header("Stone left for building"));
        for (Stone stone : STONES) {
            rows.add(SettingsSchema.Row.numericStepper(stoneLeftId(stone.id()), stone.label() + " to leave",
                    stone.left(), 0, 512, 16)
                    .describedAs("How many it leaves in storage for\nthe Builder. It only grinds what\n"
                            + "is past this. 0 grinds them all."));
        }
        return rows;
    }
}
