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
                            "The Toller comes to villages by himself, every 10 to 15 days.",
                            "Turned off, he comes to no village, not for a Bad Omen either. A raid",
                            "already going on finishes normally. In the game: /villager raids on or off.")
                    .define("raidsEnabled", true);

    private static final ModConfigSpec.BooleanValue BAD_OMEN_NEEDS_RIGHT =
            BUILDER
                    .comment(
                            "In a village someone owns, only players its \"Bring Bad Omen raids\" row allows",
                            "(Mayor > Land > Rights: Owner, Officers and Friends to start with) can start a",
                            "Bad Omen raid there, Minecraft's own raid included. Turned off, anyone's Bad Omen",
                            "starts one. Villages nobody owns, or with village claims off, take anyone's omen.")
                    .define("badOmenNeedsRight", true);

    private static final ModConfigSpec.BooleanValue IGNORE_STILL_MONSTERS =
            BUILDER
                    .comment(
                            "Villagers stop hiding from a monster that has not moved or hurt anyone for 30",
                            "seconds, such as one stuck under a floor, and walk around it. Guards still fight",
                            "it. Turned off, they hide for as long as it is near.")
                    .define("ignoreStillMonsters", true);

    private static final ModConfigSpec.BooleanValue ENCHANTER_DARKNESS =
            BUILDER
                    .comment(
                            "While an Enchanter writes a book, players who stand close and watch it",
                            "get a short Darkness. Each player can turn it off for themselves in",
                            "their own client settings.",
                            "Turned off, nobody gets it; the trance still plays.")
                    .define("enchanterDarkness", true);

    private static final ModConfigSpec.BooleanValue VILLAGE_DELETE =
            BUILDER
                    .comment(
                            "Operators (permission level 3) can delete the village they stand in with",
                            "/village delete. It asks for a code, counts down, and writes a backup to",
                            "deleted-villages in the world's folder first; /village delete restore puts",
                            "a village back. Turned off, the command is gone.")
                    .define("villageDelete", true);

    private static final ModConfigSpec.IntValue DELETED_VILLAGE_BACKUPS =
            BUILDER
                    .comment(
                            "How many backups of deleted villages stay in deleted-villages in the world's",
                            "folder. 0 keeps them all. With a number, the oldest go for good after each new one",
                            "until that many are left. Each holds copies of the region files of the village's",
                            "land, so they can be large.")
                    .defineInRange("deletedVillageBackups", 0, 0, 1000);

    private static final ModConfigSpec.BooleanValue GOLEMS_NEED_SCULPTOR =
            BUILDER
                    .comment(
                            "Inside a village's border golems are built in the Golem Workshop, and a Druid or a Mage",
                            "wakes them. Anywhere else in the village the blocks stay blocks. Turned off, golems come",
                            "to life at once in villages too, as in Minecraft. Outside villages nothing changes.")
                    .define("golemsNeedSculptor", true);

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

    private static final ModConfigSpec.IntValue MAX_REALM_TOWNS =
            BUILDER
                    .comment(
                            "Most towns one realm may have, the first town included. A village's owner buys a Charter",
                            "at its Mayor and founds a new town with it; the towns of a realm share emeralds, tokens",
                            "and goods. 1 turns Charters off.")
                    .defineInRange("maxRealmTowns", 3, 1, 16);

    private static final ModConfigSpec.IntValue VILLAGE_SIZE_MIN =
            BUILDER
                    .comment(
                            "Smallest border a village's owner can pick with /village size, in chunks each way",
                            "from the Town Hall. A smaller village still keeps the standard 9 chunks each way",
                            "free of other villages, so it can always grow back.")
                    .defineInRange("villageSizeMin", 5, 2, 9);

    private static final ModConfigSpec.IntValue VILLAGE_SIZE_MAX =
            BUILDER
                    .comment(
                            "Biggest border a village's owner can pick with /village size, in chunks each way",
                            "from the Town Hall (the standard is 9). A bigger border never reaches into another",
                            "village's. Villagers find their way over the whole border, so a big one costs more",
                            "server time: 12 is about 1.7 times the standard, 24 about 6.7 times. An owner's",
                            "claim protects at most the standard 9, and never more than the border it had when",
                            "claimed: the land past it is worked, not locked (the village's own buildings stay locked).")
                    .defineInRange("villageSizeMax", 12, 9, 24);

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
                            "Ore a player or a machine placed (silk-touched ore put into a mine) gives a Miner nothing:",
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

    private static final ModConfigSpec.BooleanValue NIGHT_PEDDLER =
            BUILDER
                    .comment(
                            "Some nights a hooded Night Peddler sits at the edge of a village selling odd goods.",
                            "Dealing with him can bring the next raid sooner.")
                    .define("nightPeddler", true);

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

    /** The Night Peddler visits villages some nights (docs/features/visitors/2026-12-19-night-peddler.plan.md). */
    public static boolean nightPeddler() {
        return !SPEC.isLoaded() || NIGHT_PEDDLER.getAsBoolean();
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

    /** Written to the config file at once. */
    public static void setRaidsEnabled(boolean on) {
        RAIDS_ENABLED.set(on);
        RAIDS_ENABLED.save();
    }

    /** Whether raids may start by themselves anywhere on this server. */
    public static boolean raidsEnabled() {
        return !SPEC.isLoaded() || RAIDS_ENABLED.getAsBoolean();
    }

    /** Whether a Bad Omen raid on an owned village needs the village's "Bring Bad Omen raids" right. */
    public static boolean badOmenNeedsRight() {
        return !SPEC.isLoaded() || BAD_OMEN_NEEDS_RIGHT.getAsBoolean();
    }

    /** Whether villagers carry on when a monster has stood still and hurt nobody for a while. */
    public static boolean ignoreStillMonsters() {
        return !SPEC.isLoaded() || IGNORE_STILL_MONSTERS.getAsBoolean();
    }

    /** Whether a writing Enchanter's trance may give players Darkness at all. */
    public static boolean enchanterDarkness() {
        return !SPEC.isLoaded() || ENCHANTER_DARKNESS.getAsBoolean();
    }

    /** Whether an iron golem built in a village stays a statue until the Golem Sculptor has it woken (GolemRule). */
    public static boolean golemsNeedSculptor() {
        return !SPEC.isLoaded() || GOLEMS_NEED_SCULPTOR.getAsBoolean();
    }

    /** Whether operators have {@code /village delete}. */
    public static boolean villageDelete() {
        return !SPEC.isLoaded() || VILLAGE_DELETE.getAsBoolean();
    }

    /** How many backups of deleted villages are kept, newest first; 0 keeps them all. */
    public static int deletedVillageBackups() {
        return SPEC.isLoaded() ? Math.clamp(DELETED_VILLAGE_BACKUPS.getAsInt(), 0, 1000) : 0;
    }

    /** Most raiders of one raid alive at once. */
    public static int maxRaidersAlive() {
        return SPEC.isLoaded() ? Math.clamp(MAX_RAIDERS_ALIVE.getAsInt(), 4, 60) : 20;
    }

    /** Most towns in one realm (realms, docs/features/economy/2026-12-19-linked-villages.plan.md); 1 = no Charters. */
    public static int maxRealmTowns() {
        return SPEC.isLoaded() ? Math.clamp(MAX_REALM_TOWNS.getAsInt(), 1, 16) : 3;
    }

    /** Village days before a village's first raid. */
    public static int firstRaidDays() {
        return SPEC.isLoaded() ? Math.clamp(FIRST_RAID_DAYS.getAsInt(), 0, 100) : 8;
    }

    /** Smallest border /village size allows, in chunks each way. */
    public static int villageSizeMin() {
        return SPEC.isLoaded() ? Math.clamp(VILLAGE_SIZE_MIN.getAsInt(), 2, 9) : 5;
    }

    /** Biggest border /village size allows, in chunks each way. */
    public static int villageSizeMax() {
        return SPEC.isLoaded() ? Math.clamp(VILLAGE_SIZE_MAX.getAsInt(), 9, 24) : 12;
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
