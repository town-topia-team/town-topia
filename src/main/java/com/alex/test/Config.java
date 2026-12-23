package com.alex.test;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Server-side gameplay configuration for the mod.
 */
public final class Config {

    private static final int MIN_TREE_BLOCKS_PER_TICK = 1;
    private static final int DEFAULT_TREE_BLOCKS_PER_TICK = 12;
    private static final int MAX_TREE_BLOCKS_PER_TICK = 64;

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    private static final ForgeConfigSpec.IntValue LUMBERJACK_TREE_BLOCKS_REMOVED_PER_TICK =
            BUILDER
                    .comment(
                            "Maximum number of logs and leaves each Lumberjack removes per tick",
                            "after its chopping animation has finished.",
                            "Lower values reduce possible lag; higher values clear trees faster.")
                    .defineInRange(
                            "lumberjackTreeBlocksRemovedPerTick",
                            DEFAULT_TREE_BLOCKS_PER_TICK,
                            MIN_TREE_BLOCKS_PER_TICK,
                            MAX_TREE_BLOCKS_PER_TICK);

    private static final ForgeConfigSpec.BooleanValue GENERATED_VILLAGES_BECOME_DYNAMIC =
            BUILDER
                    .comment(
                            "Brand-new villages from world generation become TownTopia villages:",
                            "their villagers are swapped for ours and the village sets itself up",
                            "with a Town Hall, a Storage room and homes when a player comes near.",
                            "Turned off, new villages stay vanilla, and villages still waiting to",
                            "set themselves up get their vanilla villagers back. Villages already",
                            "set up stay TownTopia villages either way.")
                    .define("generatedVillagesBecomeDynamic", true);

    private static final ForgeConfigSpec.BooleanValue RAIDS_ENABLED =
            BUILDER
                    .comment(
                            "Raids come to villages by themselves (illager warbands, night hordes).",
                            "Turned off, no raid starts on its own in any village, whatever each",
                            "village's Mayor says. Raids already going on finish normally.")
                    .define("raidsEnabled", true);

    private static final ForgeConfigSpec.IntValue MAX_RAIDERS_ALIVE =
            BUILDER
                    .comment(
                            "Most raiders of one raid in the world at once. Bigger raids come in",
                            "more waves instead. Lower it if big raids make the server lag.")
                    .defineInRange("maxRaidersAlive", 20, 4, 60);

    private static final ForgeConfigSpec.IntValue FIRST_RAID_DAYS =
            BUILDER
                    .comment(
                            "Village days before a village's first raid, counted from when raids",
                            "first saw it. The village also needs six grown villagers.")
                    .defineInRange("firstRaidDays", 8, 0, 100);

    private static final ForgeConfigSpec.BooleanValue FAR_VILLAGERS_AWAKE =
            BUILDER
                    .comment(
                            "Villagers out past the simulation distance keep living their day while",
                            "a player is in their village. Their ground stays loaded but quiet, and",
                            "the mod moves them itself. Turned off, they stand still out there like before.")
                    .define("farVillagersAwake", true);

    private static final ForgeConfigSpec.BooleanValue VILLAGE_WELCOME =
            BUILDER
                    .comment(
                            "Show a player the village's name when they walk into a village",
                            "(\"Welcome to Oakvale\"). Each player can also turn it off for themselves.")
                    .define("villageWelcome", true);

    private static final ForgeConfigSpec.BooleanValue VILLAGE_LEAVING =
            BUILDER
                    .comment("Show \"Leaving Oakvale\" above the hotbar when a player walks out of a village.")
                    .define("villageLeaving", true);

    private static final ForgeConfigSpec.IntValue VILLAGE_WELCOME_REPEAT_SECONDS =
            BUILDER
                    .comment(
                            "Seconds before the same village shows a player its welcome (or leaving line) again,",
                            "so walking along its border does not repeat it.")
                    .defineInRange("villageWelcomeRepeatSeconds", 30, 0, 600);

    static final ForgeConfigSpec SPEC = BUILDER.build();

    /** Whether players see a village's name when they walk in. */
    public static boolean villageWelcome() {
        return !SPEC.isLoaded() || VILLAGE_WELCOME.get();
    }

    /** Whether players see "Leaving ..." when they walk out. */
    public static boolean villageLeaving() {
        return !SPEC.isLoaded() || VILLAGE_LEAVING.get();
    }

    /** Seconds before the same village welcomes a player again. */
    public static int villageWelcomeRepeatSeconds() {
        return SPEC.isLoaded() ? net.minecraft.util.Mth.clamp(VILLAGE_WELCOME_REPEAT_SECONDS.get(), 0, 600) : 30;
    }

    /** Whether raids may start by themselves anywhere on this server. */
    public static boolean raidsEnabled() {
        return !SPEC.isLoaded() || RAIDS_ENABLED.get();
    }

    /** Most raiders of one raid alive at once. */
    public static int maxRaidersAlive() {
        return SPEC.isLoaded() ? com.alex.test.compat.J21.clamp(MAX_RAIDERS_ALIVE.get(), 4, 60) : 20;
    }

    /** Village days before a village's first raid. */
    public static int firstRaidDays() {
        return SPEC.isLoaded() ? com.alex.test.compat.J21.clamp(FIRST_RAID_DAYS.get(), 0, 100) : 8;
    }

    /** Whether far villagers stay awake (FarAwake); {@code /villager farawake on|off} changes it live. */
    public static boolean farVillagersAwake() {
        return !SPEC.isLoaded() || FAR_VILLAGERS_AWAKE.get();
    }

    private Config() {}

    /** Whether brand-new generated villages turn into Dynamic Villages. */
    public static boolean generatedVillagesBecomeDynamic() {
        // Read before the config has loaded (it loads with the mod, long before
        // any world): the default.
        return !SPEC.isLoaded() || GENERATED_VILLAGES_BECOME_DYNAMIC.get();
    }

    public static int lumberjackTreeBlocksRemovedPerTick() {
        return com.alex.test.compat.J21.clamp(
                LUMBERJACK_TREE_BLOCKS_REMOVED_PER_TICK.get(),
                MIN_TREE_BLOCKS_PER_TICK,
                MAX_TREE_BLOCKS_PER_TICK);
    }
}
