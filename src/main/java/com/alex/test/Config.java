package com.alex.test;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Server-side gameplay configuration for the mod.
 */
public final class Config {

    private static final int MIN_TREE_BLOCKS_PER_TICK = 1;
    private static final int DEFAULT_TREE_BLOCKS_PER_TICK = 12;
    private static final int MAX_TREE_BLOCKS_PER_TICK = 64;

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    private static final ModConfigSpec.IntValue LUMBERJACK_TREE_BLOCKS_REMOVED_PER_TICK =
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

    private static final ModConfigSpec.BooleanValue GENERATED_VILLAGES_BECOME_DYNAMIC =
            BUILDER
                    .comment(
                            "Brand-new villages from world generation become TownTopia villages:",
                            "their villagers are swapped for ours and the village sets itself up",
                            "with a Town Hall, a Storage room and homes when a player comes near.",
                            "Turned off, new villages stay vanilla, and villages still waiting to",
                            "set themselves up get their vanilla villagers back. Villages already",
                            "set up stay TownTopia villages either way.")
                    .define("generatedVillagesBecomeDynamic", true);

    private static final ModConfigSpec.BooleanValue RAIDS_ENABLED =
            BUILDER
                    .comment(
                            "Raids come to villages by themselves (illager warbands, night hordes).",
                            "Turned off, no raid starts on its own in any village, whatever each",
                            "village's Mayor says. Raids already going on finish normally.")
                    .define("raidsEnabled", true);

    private static final ModConfigSpec.BooleanValue BAD_OMEN_NEEDS_RIGHT =
            BUILDER
                    .comment(
                            "In a village someone owns, only players its \"Bring Bad Omen raids\" row allows",
                            "(Mayor > Land > Rights: Owner, Officers and Friends to start with) can start a",
                            "Bad Omen raid there, Minecraft's own raid included. Turned off, anyone's Bad Omen",
                            "starts one. Villages nobody owns, or with village claims off, take anyone's omen.")
                    .define("badOmenNeedsRight", true);

    private static final ModConfigSpec.IntValue MAX_RAIDERS_ALIVE =
            BUILDER
                    .comment(
                            "Most raiders of one raid in the world at once. Bigger raids come in",
                            "more waves instead. Lower it if big raids make the server lag.")
                    .defineInRange("maxRaidersAlive", 20, 4, 60);

    private static final ModConfigSpec.IntValue FIRST_RAID_DAYS =
            BUILDER
                    .comment(
                            "Village days before a village's first raid, counted from when raids",
                            "first saw it. The village also needs six grown villagers.")
                    .defineInRange("firstRaidDays", 8, 0, 100);

    private static final ModConfigSpec.BooleanValue HARD_RAIDS_ALLOWED =
            BUILDER
                    .comment(
                            "Village owners and officers may set their raids to Hard (half as big again) or Very hard",
                            "(twice as big) at the Mayor (Settings > Village rules > Raids).",
                            "Turned off, every village has normal raids.")
                    .define("hardRaidsAllowed", true);

    private static final ModConfigSpec.IntValue HARD_RAID_MAX_POINTS =
            BUILDER
                    .comment(
                            "Hard and Very hard never make a raid bigger than this many points (a pillager costs 2,",
                            "a vindicator 3, a ravager 8). A raid already bigger than this stays as it was.")
                    .defineInRange("hardRaidMaxPoints", 60, 10, 500);

    private static final ModConfigSpec.IntValue HORDE_MAX_ZOMBIES =
            BUILDER
                    .comment(
                            "Most of the dead a night horde brings. A horde grows with the village's raid size and its",
                            "defenders, levelling off: a handful for a young village, this many for an established one or",
                            "a strong military. It comes in up to six waves, the next once the last is mostly beaten (or",
                            "after 2 minutes), never more alive than maxRaidersAlive.")
                    .defineInRange("hordeMaxZombies", 60, 5, 300);

    private static final ModConfigSpec.IntValue HARD_HORDE_MAX_ZOMBIES =
            BUILDER
                    .comment(
                            "Most of the dead a night horde brings to a village on Hard raids (its horde is 1.5 times",
                            "the Normal one).")
                    .defineInRange("hardHordeMaxZombies", 120, 5, 400);

    private static final ModConfigSpec.IntValue VERY_HARD_HORDE_MAX_ZOMBIES =
            BUILDER
                    .comment(
                            "Most of the dead a night horde brings to a village on Very hard raids (its horde is twice",
                            "the Normal one).")
                    .defineInRange("veryHardHordeMaxZombies", 150, 5, 400);

    private static final ModConfigSpec.BooleanValue FAR_VILLAGERS_AWAKE =
            BUILDER
                    .comment(
                            "Villagers out past the simulation distance keep living their day while",
                            "a player is in their village. Their ground stays loaded but quiet, and",
                            "the mod moves them itself. Turned off, they stand still out there like before.")
                    .define("farVillagersAwake", true);

    private static final ModConfigSpec.BooleanValue PLACED_ORE_GIVES_NOTHING =
            BUILDER
                    .comment(
                            "Ore a player placed (silk-touched ore put into a mine) gives a Miner nothing:",
                            "it is dug out like rock so the tunnel goes on, but no ore, no experience,",
                            "and Miners don't go out of their way for it. Without this, a player's ore",
                            "came back as the village's own diamonds, emeralds and iron. Turned off,",
                            "placed ore gives its usual yield again.")
                    .define("placedOreGivesNothing", true);

    private static final ModConfigSpec.BooleanValue VILLAGE_WELCOME =
            BUILDER
                    .comment(
                            "Show a player the village's name when they walk into a village",
                            "(\"Welcome to Oakvale\"). Each player can also turn it off for themselves.")
                    .define("villageWelcome", true);

    private static final ModConfigSpec.BooleanValue VILLAGE_LEAVING =
            BUILDER
                    .comment("Show \"Leaving Oakvale\" above the hotbar when a player walks out of a village.")
                    .define("villageLeaving", true);

    private static final ModConfigSpec.IntValue VILLAGE_WELCOME_REPEAT_SECONDS =
            BUILDER
                    .comment(
                            "Seconds before the same village shows a player its welcome (or leaving line) again,",
                            "so walking along its border does not repeat it.")
                    .defineInRange("villageWelcomeRepeatSeconds", 30, 0, 600);

    private static final ModConfigSpec.BooleanValue VILLAGE_WAYSTONES =
            BUILDER
                    .comment(
                            "Only with the Waystones mod installed. Once a village's Town Hall is built, a waystone",
                            "named after the village is placed next to its bell and unlocked for the owner, officers",
                            "and friends. A broken one is not put back: the next waystone the owner, an officer or a",
                            "friend places on the village's land becomes the village's instead (anyone else's is never",
                            "touched). Its placer is told, and can give it back (sneak-right-click it, or /village waystone).")
                    .define("villageWaystones", true);

    private static final ModConfigSpec.BooleanValue WAYSTONES_FOR_EVERYONE =
            BUILDER
                    .comment(
                            "Only with the Waystones mod installed. Anyone a village has not marked Hostile may open,",
                            "unlock and teleport to the waystones on its land, whatever the village's own rights say.",
                            "Turned off, each village's \"Use waystones\" row on the Mayor's Land > Rights page decides",
                            "(Owner and Officer always, Friend yes and Visitor no to start with). Breaking them stays protected.")
                    .define("waystonesForEveryone", true);

    private static final ModConfigSpec.BooleanValue WAYSTONE_SHOWS_OWNER =
            BUILDER
                    .comment(
                            "Only with the Waystones mod installed. A village's waystone shows the village owner's",
                            "name after the village's name: \"Village of Everton (Alex)\". Nothing is added for a",
                            "village nobody owns.")
                    .define("waystoneShowsOwner", true);

    private static final ModConfigSpec.BooleanValue MAP_VILLAGES, MAP_SHOW_ALL, MAP_TELL_NEW, MAP_RAID_PINS,
            MAP_LOCATE_PINS, MAP_BUILDING_PINS;

    static {
        BUILDER.comment(
                        "Map mods on the players' computers (Diorama, Xaero's Minimap and World Map, JourneyMap):",
                        "the server tells each player's map about villages (name, bell, land, their rank there).",
                        "Players without a map mod are not affected.")
                .push("maps");
        MAP_VILLAGES = BUILDER.comment("Send villages to players' maps at all.").define("mapVillages", true);
        MAP_SHOW_ALL = BUILDER
                .comment("Show every village on everyone's map. Off: only villages a player belongs to",
                        "and villages they have walked into.")
                .define("showAllVillages", false);
        MAP_TELL_NEW = BUILDER.comment("A short line above the hotbar when a village is added to a player's map.")
                .define("tellNewVillages", true);
        MAP_RAID_PINS = BUILDER.comment("A pin on a village for a while when a raid starts, for its owner, officers and friends.")
                .define("raidPins", true);
        MAP_LOCATE_PINS = BUILDER.comment("A pin for a while on a villager found with the Mayor's \"Locate villager\" button.")
                .define("locatePins", true);
        MAP_BUILDING_PINS = BUILDER
                .comment("An icon for each finished building (Tavern, Mine, ...) in villages a player belongs to,",
                        "with who lives and works there.")
                .define("buildingPins", true);
        BUILDER.pop();
    }

    static final ModConfigSpec SPEC = BUILDER.build();

    /** Whether villages get a waystone (Waystones installed). */
    public static boolean villageWaystones() {
        return !SPEC.isLoaded() || VILLAGE_WAYSTONES.getAsBoolean();
    }

    /** Whether everyone but a village's Hostile players may use the waystones on its land. */
    public static boolean waystonesForEveryone() {
        return !SPEC.isLoaded() || WAYSTONES_FOR_EVERYONE.getAsBoolean();
    }

    /** Whether a village's waystone shows its owner's name after the village's name. */
    public static boolean waystoneShowsOwner() {
        return !SPEC.isLoaded() || WAYSTONE_SHOWS_OWNER.getAsBoolean();
    }

    /** Whether villages are sent to players' map mods. */
    public static boolean mapVillages() {
        return !SPEC.isLoaded() || MAP_VILLAGES.getAsBoolean();
    }

    /** Whether every village shows on everyone's map. */
    public static boolean mapShowAllVillages() {
        return SPEC.isLoaded() && MAP_SHOW_ALL.getAsBoolean();
    }

    /** Whether players are told when a village is added to their map. */
    public static boolean mapTellNewVillages() {
        return !SPEC.isLoaded() || MAP_TELL_NEW.getAsBoolean();
    }

    /** Whether a starting raid pins its village on its people's maps. */
    public static boolean mapRaidPins() {
        return !SPEC.isLoaded() || MAP_RAID_PINS.getAsBoolean();
    }

    /** Whether "Locate villager" also pins the villager on the map. */
    public static boolean mapLocatePins() {
        return !SPEC.isLoaded() || MAP_LOCATE_PINS.getAsBoolean();
    }

    /** Whether buildings are sent to the maps of the village's people. */
    public static boolean mapBuildingPins() {
        return !SPEC.isLoaded() || MAP_BUILDING_PINS.getAsBoolean();
    }

    /** Whether ore a player placed gives a Miner nothing (PlacedOre). */
    public static boolean placedOreGivesNothing() {
        return !SPEC.isLoaded() || PLACED_ORE_GIVES_NOTHING.getAsBoolean();
    }

    /** Whether players see a village's name when they walk in. */
    public static boolean villageWelcome() {
        return !SPEC.isLoaded() || VILLAGE_WELCOME.getAsBoolean();
    }

    /** Whether players see "Leaving ..." when they walk out. */
    public static boolean villageLeaving() {
        return !SPEC.isLoaded() || VILLAGE_LEAVING.getAsBoolean();
    }

    /** Seconds before the same village welcomes a player again. */
    public static int villageWelcomeRepeatSeconds() {
        return SPEC.isLoaded() ? Math.clamp(VILLAGE_WELCOME_REPEAT_SECONDS.getAsInt(), 0, 600) : 30;
    }

    /** Whether raids may start by themselves anywhere on this server. */
    public static boolean raidsEnabled() {
        return !SPEC.isLoaded() || RAIDS_ENABLED.getAsBoolean();
    }

    /** Whether a Bad Omen raid on an owned village needs the village's "Bring Bad Omen raids" right. */
    public static boolean badOmenNeedsRight() {
        return !SPEC.isLoaded() || BAD_OMEN_NEEDS_RIGHT.getAsBoolean();
    }

    /** Most raiders of one raid alive at once. */
    public static int maxRaidersAlive() {
        return SPEC.isLoaded() ? Math.clamp(MAX_RAIDERS_ALIVE.getAsInt(), 4, 60) : 20;
    }

    /** Village days before a village's first raid. */
    public static int firstRaidDays() {
        return SPEC.isLoaded() ? Math.clamp(FIRST_RAID_DAYS.getAsInt(), 0, 100) : 8;
    }

    /** Whether villages may pick Hard or Very hard raids. */
    public static boolean hardRaidsAllowed() {
        return !SPEC.isLoaded() || HARD_RAIDS_ALLOWED.getAsBoolean();
    }

    /** The most of the dead a night horde brings. */
    public static int hordeMaxZombies() {
        return SPEC.isLoaded() ? Math.clamp(HORDE_MAX_ZOMBIES.getAsInt(), 5, 300) : 60;
    }

    /** The most of the dead a Hard horde grows to. */
    public static int hardHordeMaxZombies() {
        return SPEC.isLoaded() ? Math.clamp(HARD_HORDE_MAX_ZOMBIES.getAsInt(), 5, 400) : 120;
    }

    /** The most of the dead a Very hard horde grows to. */
    public static int veryHardHordeMaxZombies() {
        return SPEC.isLoaded() ? Math.clamp(VERY_HARD_HORDE_MAX_ZOMBIES.getAsInt(), 5, 400) : 150;
    }

    /** The most points a Hard or Very hard raid grows to. */
    public static int hardRaidMaxPoints() {
        return SPEC.isLoaded() ? Math.clamp(HARD_RAID_MAX_POINTS.getAsInt(), 10, 500) : 60;
    }

    /** Whether far villagers stay awake (FarAwake); {@code /villager farawake on|off} changes it live. */
    public static boolean farVillagersAwake() {
        return !SPEC.isLoaded() || FAR_VILLAGERS_AWAKE.getAsBoolean();
    }

    private Config() {}

    /** Whether brand-new generated villages turn into Dynamic Villages. */
    public static boolean generatedVillagesBecomeDynamic() {
        // Read before the config has loaded (it loads with the mod, long before
        // any world): the default.
        return !SPEC.isLoaded() || GENERATED_VILLAGES_BECOME_DYNAMIC.getAsBoolean();
    }

    public static int lumberjackTreeBlocksRemovedPerTick() {
        return Math.clamp(
                LUMBERJACK_TREE_BLOCKS_REMOVED_PER_TICK.getAsInt(),
                MIN_TREE_BLOCKS_PER_TICK,
                MAX_TREE_BLOCKS_PER_TICK);
    }
}
