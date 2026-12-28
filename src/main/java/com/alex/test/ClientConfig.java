package com.alex.test;

import com.alex.test.client.VillagerTheme;
import net.neoforged.neoforge.common.ModConfigSpec;

import javax.annotation.Nullable;
import java.util.List;

/**
 * The player's own display choices, saved on their computer
 * ({@code config/towntopia-client.toml}), never in a world or village.
 */
public final class ClientConfig {

    /** How villagers' arms and legs are drawn. */
    public enum LimbStyle {
        /** One curved surface per limb, bending at the elbow and knee (BentLimb). */
        SMOOTH("Smooth"),
        /** Two straight boxes per limb, hinged at the elbow and knee. */
        BLOCKY("Blocky");

        private final String label;

        LimbStyle(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        public LimbStyle next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    private static final ModConfigSpec.EnumValue<LimbStyle> LIMB_STYLE =
            BUILDER
                    .comment(
                            "How villagers' arms and legs look.",
                            "SMOOTH: they bend in a curve at the elbow and knee.",
                            "BLOCKY: straight boxes, like classic Minecraft.",
                            "Only changes what you see.")
                    .defineEnum("limbStyle", LimbStyle.SMOOTH);

    private static final ModConfigSpec.EnumValue<VillagerTheme> VILLAGER_THEME =
            BUILDER
                    .comment(
                            "Which set of villager skins you see.",
                            "CLASSIC: \"Victorian English\" on Mayor > Settings > Theme. Farmers, guards, archers,",
                            "lumberjacks, Delvers, the Mayor and nomads in Victorian English clothes; other jobs keep their first look.",
                            "LONDON: \"Victorian London\": every job in sooty, foggy London dress, with its own 3D pieces.",
                            "MODERN: bright skins in today's clothes, by @Mello, the default.",
                            "RUSTIC: warm, worn, earthy skins, by @Neth, every job but the bard with its own 3D pieces.",
                            "A skin not painted yet keeps its CLASSIC look.",
                            "Only changes what you see.")
                    .defineEnum("villagerTheme", VillagerTheme.MODERN);

    /** Key of {@link #MODERN_DEFAULT_APPLIED}, left off the config screen ({@link #shownOnScreen}). */
    private static final String MODERN_DEFAULT_KEY = "modernDefaultApplied";

    private static final ModConfigSpec.BooleanValue MODERN_DEFAULT_APPLIED =
            BUILDER
                    .comment(
                            "Set by the game, leave it as it is. True once a skin set saved while CLASSIC was the",
                            "default has been moved to MODERN (once per file).")
                    .define(MODERN_DEFAULT_KEY, false);

    private static final ModConfigSpec.ConfigValue<List<? extends String>> SKIN_CHANGES =
            BUILDER
                    .comment(
                            "Your own changes to the skin sets. Each set keeps its own: they are used while that set is in use.",
                            "One line per skin: \"<set in use>: <skin> = <set its picture comes from>\".",
                            "\"rustic: guard_2 = classic\" leaves Rustic's guard 2 out (those guards look Classic while Rustic is in use).",
                            "\"classic: cook = rustic\" brings Rustic's cook into Classic.",
                            "A skin is its file name without \"dynamic_villagers_\" (guard_2, farmer_female_1, architect, nitwit).",
                            "guard_armor and captain_armor work the same way: \"modern: guard_armor = rustic\" puts Rustic's armor on every guard.",
                            "Without such a line armor goes with the clothes each guard wears.",
                            "A line with an unknown set or skin is skipped. A set with no picture for a skin shows its Classic look.",
                            "Only changes what you see.")
                    .defineListAllowEmpty("skinChanges", List.of(), () -> "", line -> line instanceof String);

    private static final ModConfigSpec.BooleanValue SHOW_WORK_STATUS =
            BUILDER
                    .comment(
                            "Testing aid: show every nearby villager's name and what it is doing.",
                            "Set with /villagerstatus on|off. Only works for ops or with cheats on.")
                    .define("showWorkStatus", false);

    private static final ModConfigSpec.BooleanValue SHOW_TIPS =
            BUILDER
                    .comment(
                            "Show a tip about TownTopia under the first steps in the Mayor's Book.")
                    .define("showTips", true);

    private static final ModConfigSpec.BooleanValue SHOW_VILLAGE_WELCOME =
            BUILDER
                    .comment(
                            "Show a village's name when you walk into it, and \"Leaving ...\" when you walk out.",
                            "Only you see it.")
                    .define("showVillageWelcome", true);

    private static final ModConfigSpec.BooleanValue SHOW_VILLAGE_BORDER =
            BUILDER
                    .comment(
                            "Show the see-through blue wall at a village's edge when you walk near it.",
                            "Only you see it. Also set in the Mayor window: Settings > Performance > This computer.")
                    .define("showVillageBorder", true);

    private static final ModConfigSpec.BooleanValue SHOW_BUILD_GHOSTS =
            BUILDER
                    .comment(
                            "Show buildings ordered from a Builder see-through where they will stand, until they are built.",
                            "Only you see it. Also set in the Builder's window, on the Projects tab.")
                    .define("showBuildGhosts", true);

    private static final ModConfigSpec.BooleanValue SHOW_CRAFTING_BUBBLES =
            BUILDER
                    .comment(
                            "Show what a villager is making in a bubble above the crafting table, anvil, furnace",
                            "or other station it works at, and for a few seconds after it is made.",
                            "Only you see it.")
                    .define("showCraftingBubbles", true);

    private static final ModConfigSpec.IntValue CAMERA_SHAKE =
            BUILDER
                    .comment(
                            "How much your view shakes when the Toller rings his bell or the bell is struck, in percent.",
                            "0 turns it off.",
                            "Only you see it.")
                    .defineInRange("cameraShake", 100, 0, 100);

    private static final ModConfigSpec.BooleanValue CAMERA_SHOTS =
            BUILDER
                    .comment(
                            "Show the Toller's arrival as a short film shot. Sneak skips it.",
                            "Off: you see it with your own eyes.",
                            "Only you see it.")
                    .define("cameraShots", true);

    private static final ModConfigSpec.BooleanValue SLEEP_SNORING =
            BUILDER
                    .comment(
                            "Some villagers snore softly while they are asleep in bed.",
                            "You hear it when you stand close to the bed. Only changes what you hear.")
                    .define("sleepSnoring", true);

    private static final ModConfigSpec.BooleanValue VILLAGERS_NOTICE =
            BUILDER
                    .comment(
                            "Villagers look up, nod or wave when you come by.",
                            "Off: they leave you alone. Everybody on a server chooses this for themselves.")
                    .define("villagersNotice", true);

    private static final ModConfigSpec.BooleanValue ENCHANTER_DARKNESS =
            BUILDER
                    .comment(
                            "Your screen goes dark (Darkness) while you stand close to an Enchanter writing a book.",
                            "Turned off, you still see its trance, without the Darkness.",
                            "The server can turn it off for everyone (enchanterDarkness in towntopia-common.toml).")
                    .define("darknessFromEnchanter", true);

    private static final ModConfigSpec.BooleanValue NEW_GOLEM_LOOK =
            BUILDER
                    .comment(
                            "Iron golems get TownTopia's moves. Off: they move as in Minecraft.",
                            "Only you see it.")
                    .define("newGolemLook", true);

    /**
     * Each line the look-at tooltips (Jade, WTHIT, The One Probe) can show for a villager, a nomad or a building token,
     * with its key in the [lookAtTooltips] section, whether it is on at first, and its comment.
     */
    public enum LookAtLine {
        VILLAGERS("villagers", true, "Anything at all for TownTopia villagers and nomads."),
        JOB("job", true, "The villager's job (\"Nomad\" for nomads)."),
        JOB_LEVEL("jobLevel", true, "The level of that job, beside it."),
        HEALTH("health", true, "Health, beside the job (\"18/20\")."),
        INTELLIGENCE("intelligence", false, "Intelligence."),
        VILLAGE("village", false, "Which village they belong to."),
        HOME("home", false, "Their home (\"Home: House 3\")."),
        NO_BED_WARNING("noBedWarning", true, "A warning when they have no bed, and why."),
        FOOD("food", false, "Food (\"Fed 82%\")."),
        MOOD("mood", false, "Mood (\"90%, sad\")."),
        ACTIVITY("activity", true, "What they are doing right now."),
        STUCK_WARNING("stuckWarning", true, "A warning when they can't get where they are going."),
        BUILDING_TOKENS("buildingTokens", true, "Building tokens in item frames: the building, whether it counts and why not."),
        TOWN_HALL_VILLAGERS("townHallVillagers", true, "On the Town Hall's token: how many villagers live in the village.");

        private final String key;
        private final boolean onAtFirst;
        private final String comment;

        LookAtLine(String key, boolean onAtFirst, String comment) {
            this.key = key;
            this.onAtFirst = onAtFirst;
            this.comment = comment;
        }

        public boolean onAtFirst() {
            return onAtFirst;
        }
    }

    /** Whose trained jobs the look-at tooltips list. */
    public enum TrainedJobs { OFF, NOMADS, EVERYONE }

    private static final java.util.Map<LookAtLine, ModConfigSpec.BooleanValue> LOOK_AT = new java.util.EnumMap<>(LookAtLine.class);
    private static final ModConfigSpec.EnumValue<TrainedJobs> LOOK_AT_TRAINED;
    private static final ModConfigSpec.IntValue LOOK_AT_TRAINED_SHOWN;

    static {
        BUILDER.comment("Jade, WTHIT and The One Probe: what looking at a villager, a nomad or a building token shows.",
                "Only changes what you see. With The One Probe on a server, the server's own choices are used.")
                .push("lookAtTooltips");
        for (LookAtLine line : LookAtLine.values()) {
            LOOK_AT.put(line, BUILDER.comment(line.comment).define(line.key, line.onAtFirst));
        }
        LOOK_AT_TRAINED = BUILDER
                .comment("Every job they have trained in, with its level: for NOMADS (to pick who to hire), EVERYONE, or OFF.")
                .defineEnum("trainedJobs", TrainedJobs.NOMADS);
        // a villager trains in four jobs at most
        LOOK_AT_TRAINED_SHOWN = BUILDER
                .comment("Trained jobs shown at most, highest first.")
                .defineInRange("trainedJobsShown", 3, 1, 4);
        BUILDER.pop();
    }

    private static final ModConfigSpec.BooleanValue MAP_DIORAMA, MAP_XAERO, MAP_JOURNEYMAP, MAP_VILLAGE_ICONS, MAP_NAMED_WAYPOINTS,
            MAP_VILLAGE_BORDERS, MAP_BUILDING_ICONS, MAP_SERVER_MARKERS, MAP_RAID_PINS, MAP_LOCATE_PINS,
            MAP_HOVER_INFO, MAP_JOURNEYMAP_JOB_ICONS;
    private static final ModConfigSpec.IntValue MAP_PIN_SECONDS;

    static {
        BUILDER.comment("Villages on your map mods. Each one is only used when that map mod is installed.").push("maps");
        MAP_DIORAMA = BUILDER.comment("Show villages on Diorama's map and minimap.").define("diorama", true);
        MAP_XAERO = BUILDER.comment("Show villages on Xaero's Minimap and Xaero's World Map.").define("xaero", true);
        MAP_JOURNEYMAP = BUILDER.comment("Show villages on JourneyMap.").define("journeyMap", true);
        MAP_VILLAGE_ICONS = BUILDER
                .comment("A bell on the map at each village (your villages always, others once you have walked into them).",
                        "Hover it for the owner and how the village is doing. On Xaero's it is a waypoint on the World Map only.")
                .define("villageIcons", true);
        MAP_NAMED_WAYPOINTS = BUILDER
                .comment("Also add named waypoints for villages (Diorama's \"TownTopia Villages\" folder, a JourneyMap group,",
                        "on screen in the world on Xaero's), coloured by your rank: green owner, aqua officer, blue friend, yellow visitor, red hostile.")
                .define("namedVillageWaypoints", false);
        MAP_VILLAGE_BORDERS = BUILDER
                .comment("Each village's land drawn as an outline; hover inside it for the village's stats.",
                        "Also shown on the Diorama Claims add-on's claim map.")
                .define("villageBorders", true);
        MAP_BUILDING_ICONS = BUILDER
                .comment("An icon for each building of villages you belong to. Hover it to see who lives and works there.")
                .define("buildingIcons", true);
        MAP_SERVER_MARKERS = BUILDER.comment("Map markers the server adds (its hub, shops or plots), with hover text.")
                .define("serverMarkers", true);
        MAP_RAID_PINS = BUILDER.comment("A pin for a while on a village being raided.").define("showRaidPins", true);
        MAP_LOCATE_PINS = BUILDER.comment("A pin for a while on a villager found with the Mayor's \"Locate villager\" button.")
                .define("showLocatePins", true);
        MAP_HOVER_INFO = BUILDER
                .comment("A villager's name, job and what they are doing when you hover their map icon (Diorama, JourneyMap).")
                .define("villagerHoverInfo", true);
        MAP_JOURNEYMAP_JOB_ICONS = BUILDER
                .comment("Job icons for villagers on JourneyMap. Diorama and Xaero's take theirs from icon files a resource pack can change.")
                .define("journeyMapJobIcons", true);
        MAP_PIN_SECONDS = BUILDER.comment("How long raid and locate pins stay, in seconds.").defineInRange("pinSeconds", 120, 10, 3600);
        BUILDER.pop();
    }

    static final ModConfigSpec SPEC = BUILDER.build();

    /** A map setting; its default until the config has loaded. */
    private static boolean map(ModConfigSpec.BooleanValue value) {
        return SPEC.isLoaded() ? value.get() : value.getDefault();
    }

    public static boolean mapDiorama() { return map(MAP_DIORAMA); }
    public static boolean mapXaero() { return map(MAP_XAERO); }
    public static boolean mapJourneyMap() { return map(MAP_JOURNEYMAP); }
    public static boolean mapVillageIcons() { return map(MAP_VILLAGE_ICONS); }
    public static boolean mapNamedWaypoints() { return map(MAP_NAMED_WAYPOINTS); }
    public static boolean mapVillageBorders() { return map(MAP_VILLAGE_BORDERS); }
    public static boolean mapBuildingIcons() { return map(MAP_BUILDING_ICONS); }
    public static boolean mapServerMarkers() { return map(MAP_SERVER_MARKERS); }
    public static boolean mapRaidPins() { return map(MAP_RAID_PINS); }
    public static boolean mapLocatePins() { return map(MAP_LOCATE_PINS); }
    public static boolean mapHoverInfo() { return map(MAP_HOVER_INFO); }
    public static boolean mapJourneyMapJobIcons() { return map(MAP_JOURNEYMAP_JOB_ICONS); }

    /** How long raid and locate pins stay, in seconds. */
    public static int mapPinSeconds() {
        return SPEC.isLoaded() ? Math.clamp(MAP_PIN_SECONDS.getAsInt(), 10, 3600) : 120;
    }

    /** Whether this player sees village welcome and leaving lines; on until the config has loaded. */
    public static boolean showVillageWelcome() {
        return !SPEC.isLoaded() || SHOW_VILLAGE_WELCOME.get();
    }

    /** Whether the blue wall at village edges is drawn for this player; on until the config has loaded. */
    public static boolean showVillageBorder() {
        return !SPEC.isLoaded() || SHOW_VILLAGE_BORDER.get();
    }

    /** Shows or hides the blue wall at village edges and writes it to the config file. */
    public static void setShowVillageBorder(boolean show) {
        if (!SPEC.isLoaded() || SHOW_VILLAGE_BORDER.get() == show) return;
        SHOW_VILLAGE_BORDER.set(show);
        SHOW_VILLAGE_BORDER.save();
    }

    /** Whether this player wants short film shots, as at the Toller's arrival; on until the config has loaded. */
    public static boolean cameraShots() {
        return !SPEC.isLoaded() || CAMERA_SHOTS.get();
    }

    /** How much of the view shaking this player wants, 0 to 1. */
    public static double cameraShake() {
        return SPEC.isLoaded() ? CAMERA_SHAKE.get() / 100.0 : 1;
    }

    /** Whether ordered buildings are drawn see-through for this player; on until the config has loaded. */
    public static boolean showBuildGhosts() {
        return !SPEC.isLoaded() || SHOW_BUILD_GHOSTS.get();
    }

    /** Shows or hides ordered buildings in the world and writes it to the config file. */
    public static void setShowBuildGhosts(boolean show) {
        if (!SPEC.isLoaded() || SHOW_BUILD_GHOSTS.get() == show) return;
        SHOW_BUILD_GHOSTS.set(show);
        SHOW_BUILD_GHOSTS.save();
    }

    /** Whether this player sees what villagers are making above their stations; on until the config has loaded. */
    public static boolean showCraftingBubbles() {
        return !SPEC.isLoaded() || SHOW_CRAFTING_BUBBLES.get();
    }

    /** Whether this player hears villagers snore in bed (client.SleepSounds); on until the config has loaded. */
    public static boolean sleepSnoring() {
        return !SPEC.isLoaded() || SLEEP_SNORING.get();
    }

    /** Whether villagers look up, nod or wave as this player comes by (the server is told: client.PlayerGlance); on until the config has loaded. */
    public static boolean villagersNotice() {
        return !SPEC.isLoaded() || VILLAGERS_NOTICE.get();
    }

    /** Whether this player takes the Enchanter's Darkness (the server is told: EnchanterDarknessSync); on until the config has loaded. */
    public static boolean enchanterDarkness() {
        return !SPEC.isLoaded() || ENCHANTER_DARKNESS.get();
    }

    /** Whether iron golems are drawn with TownTopia's body and moves; on until the config has loaded. */
    public static boolean newGolemLook() {
        return !SPEC.isLoaded() || NEW_GOLEM_LOOK.get();
    }

    private ClientConfig() {}

    /** The chosen limb style; Smooth until the config has loaded. */
    public static LimbStyle limbStyle() {
        return SPEC.isLoaded() ? LIMB_STYLE.get() : LimbStyle.SMOOTH;
    }

    public static boolean blockyLimbs() {
        return limbStyle() == LimbStyle.BLOCKY;
    }

    /** Switches the limb style and writes it to the config file. */
    public static void setLimbStyle(LimbStyle style) {
        if (!SPEC.isLoaded() || LIMB_STYLE.get() == style) return;
        LIMB_STYLE.set(style);
        LIMB_STYLE.save();
    }

    /** The villager skin set chosen on this computer; Modern (the default) until the config has loaded. */
    public static VillagerTheme villagerTheme() {
        return SPEC.isLoaded() ? VILLAGER_THEME.get() : VillagerTheme.MODERN;
    }

    /**
     * Once per config file (10-25): a file saved while Victorian English (CLASSIC) was the default, by a build from
     * 10-22 to 10-25, switches to Modern, the default now. The file can't tell that from Victorian English picked on
     * purpose, so that pick moves too, this once. Then the flag is on and every pick is kept. Called when the config
     * loads, before {@link VillagerTheme#refresh}.
     */
    public static void applyModernDefaultOnce() {
        if (!SPEC.isLoaded() || MODERN_DEFAULT_APPLIED.get()) return;
        if (VILLAGER_THEME.get() == VillagerTheme.CLASSIC) VILLAGER_THEME.set(VillagerTheme.MODERN);
        MODERN_DEFAULT_APPLIED.set(true);
        SPEC.save();
    }

    /** False for settings the game keeps for itself (the one-time Modern switch): Mods > TownTopia > Config leaves them out. */
    public static boolean shownOnScreen(String key) {
        return !MODERN_DEFAULT_KEY.equals(key);
    }

    /** Switches the villager skin set, writes it to the config file and changes every villager at once. */
    public static void setVillagerTheme(VillagerTheme theme) {
        if (!SPEC.isLoaded() || VILLAGER_THEME.get() == theme) return;
        VILLAGER_THEME.set(theme);
        VILLAGER_THEME.save();
        VillagerTheme.refresh();
    }

    /** The player's own skin changes as written ({@link VillagerTheme#refresh} reads them); none until the config has loaded. */
    public static List<? extends String> skinChanges() {
        return SPEC.isLoaded() ? SKIN_CHANGES.get() : List.of();
    }

    /**
     * While {@code inUse} is in use, draws {@code skin} from {@code from} (null or {@code inUse} itself: its own picture
     * again). Writes it to the config file and changes every villager at once.
     */
    public static void setSkinChange(VillagerTheme inUse, String skin, @Nullable VillagerTheme from) {
        if (!SPEC.isLoaded()) return;
        setSkinChanges(VillagerTheme.withChange(SKIN_CHANGES.get(), inUse, skin, from));
    }

    /** Undoes every change to {@code inUse}: each of its skins wears its own picture again. */
    public static void clearSkinChanges(VillagerTheme inUse) {
        if (!SPEC.isLoaded()) return;
        setSkinChanges(VillagerTheme.withoutChanges(SKIN_CHANGES.get(), inUse));
    }

    private static void setSkinChanges(List<String> lines) {
        if (lines.equals(SKIN_CHANGES.get())) return;
        SKIN_CHANGES.set(lines);
        SKIN_CHANGES.save();
        VillagerTheme.refresh();
    }

    /** Whether the Mayor's Book shows a tip under the first steps; on until the config has loaded. */
    public static boolean showTips() {
        return !SPEC.isLoaded() || SHOW_TIPS.get();
    }

    /** Whether {@code /villagerstatus} is on; off until the config has loaded. */
    public static boolean showWorkStatus() {
        return SPEC.isLoaded() && SHOW_WORK_STATUS.get();
    }

    /** Turns {@code /villagerstatus} on or off and writes it to the config file. */
    public static void setShowWorkStatus(boolean show) {
        if (!SPEC.isLoaded() || SHOW_WORK_STATUS.get() == show) return;
        SHOW_WORK_STATUS.set(show);
        SHOW_WORK_STATUS.save();
    }

    /** Whether the look-at tooltips show this line; its first setting until the config has loaded. */
    public static boolean lookAt(LookAtLine line) {
        return SPEC.isLoaded() ? LOOK_AT.get(line).get() : line.onAtFirst();
    }

    /** Whose trained jobs the look-at tooltips list; nomads' until the config has loaded. */
    public static TrainedJobs lookAtTrainedJobs() {
        return SPEC.isLoaded() ? LOOK_AT_TRAINED.get() : TrainedJobs.NOMADS;
    }

    /** How many trained jobs the look-at tooltips list at most; three until the config has loaded. */
    public static int lookAtTrainedJobsShown() {
        return SPEC.isLoaded() ? LOOK_AT_TRAINED_SHOWN.get() : 3;
    }
}
