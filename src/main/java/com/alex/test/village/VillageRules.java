package com.alex.test.village;

import com.alex.test.village.log.VillageLog;
import com.alex.test.village.raid.RaidFrequency;
import net.minecraft.nbt.CompoundTag;

import javax.annotation.Nullable;

/**
 * Village-wide rules the player sets at the Mayor, under Settings > Village
 * rules. Saved with the village: whether births are allowed, the
 * watchtower bell's two rules, how often raids come (with the raid
 * manager's own saved state riding along), and how the defenders split up
 * to fight ({@link DefenderTeamRules}). The village's log of what happened
 * ({@link VillageLog}) rides along too.
 */
public final class VillageRules {

    /** When a player hurt by a monster inside the village makes a watchtower lookout ring its bell. */
    public enum PlayerHurtBell {
        /** Only villagers who are not defenders count. */
        NEVER("Never"),
        /** Also a player left at or below {@link #BADLY_HURT_HEALTH} of full health. */
        BADLY_HURT("Badly hurt"),
        /** Also every hit on a player. */
        ALWAYS("Always");

        private final String label;

        PlayerHurtBell(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        /**
         * Badly hurt: a player the village's monsters have badly hurt gets the
         * village's help, so the village feels like it looks after them, but
         * one who trades a few blows on purpose does not set the bell off.
         */
        public static final PlayerHurtBell DEFAULT = BADLY_HURT;

        public PlayerHurtBell next() {
            return values()[(ordinal() + 1) % values().length];
        }

        public static PlayerHurtBell byIndex(int index) {
            PlayerHurtBell[] values = values();
            return index >= 0 && index < values.length ? values[index] : DEFAULT;
        }
    }

    /** "Badly hurt": the hit left the player at or below this share of full health (8 of 20). */
    public static final float BADLY_HURT_HEALTH = 0.4f;

    private static final String TAG_PLAYER_HURT_BELL = "playerHurtBell";
    private static final String TAG_TOWER_ALARM_ENDS_WHEN_CLEAR = "towerAlarmEndsWhenClear";
    private static final String TAG_BIRTHS_ENABLED = "birthsEnabled";
    private static final String TAG_RAID_FREQUENCY = "raidFrequency";
    private static final String TAG_RAID_STATE = "raidState";
    private static final String TAG_DEFENDER_TEAMS = "defenderTeams";
    private static final String TAG_VILLAGE_LOG = "villageLog";
    private static final String TAG_MAP_ORDERS = "mapOrders";
    private static final String TAG_KITCHEN = "kitchen";
    private static final String TAG_NAME = "name";
    private static final String TAG_GENERATED_NAME = "generatedName";
    private static final String TAG_FOUNDED_AT = "foundedAt";
    private static final String TAG_FOUNDED_DATE_ONLY = "foundedDateOnly";

    private PlayerHurtBell playerHurtBell = PlayerHurtBell.DEFAULT;
    private boolean towerAlarmEndsWhenClear = true;
    private boolean birthsEnabled = true;
    private RaidFrequency raidFrequency = RaidFrequency.DEFAULT;
    private DefenderTeamRules defenderTeams = DefenderTeamRules.DEFAULT;
    /**
     * The raid in progress and the raid schedule, as {@link
     * com.alex.test.village.raid.RaidManager} saved them. Kept here so it
     * travels with the rules in the village save; only the raid manager reads
     * or writes it.
     */
    private CompoundTag raidState = new CompoundTag();
    /** What happened in the village (Mayor > Village Log). */
    private final VillageLog log = new VillageLog();
    /** What the players drew on the village's map (the Cartographer's areas). */
    private final com.alex.test.village.cartography.MapOrders mapOrders = new com.alex.test.village.cartography.MapOrders();

    /** What all the village's cooks share: burning wood, gold left alone, the Menu. */
    private final com.alex.test.village.villagers.cook.settings.KitchenRules kitchen =
            new com.alex.test.village.villagers.cook.settings.KitchenRules();

    public com.alex.test.village.villagers.cook.settings.KitchenRules kitchen() {
        return kitchen;
    }

    /**
     * The name the owner gave the village, "" for none ({@link com.alex.test.village.names.VillageNames}). Kept
     * here so it stays with the village when it changes hands, loses its owner or pauses.
     */
    private String name = "";

    public String name() {
        return name;
    }

    /** Only through {@link com.alex.test.village.names.VillageNames#rename}, which checks the name first. */
    public void setName(@Nullable String value) {
        name = value == null ? "" : value;
    }

    /**
     * The name the village was given when it was founded ("Evergreen", shown as "Village of Evergreen") and
     * goes by until the owner names it; a reset goes back to it. "" until one is made (older saves get theirs
     * the first time the name is needed).
     */
    private String generatedName = "";

    public String generatedName() {
        return generatedName;
    }

    /** Only through {@link com.alex.test.village.names.VillageNames}, which makes sure no other village has it. */
    public void setGeneratedName(@Nullable String value) {
        generatedName = value == null ? "" : value;
    }

    /**
     * When a player first claimed the village or founded it with a Town Hall token, as real-life time (ms since
     * 1970); 0 until then. Not when the world made it, and never reset, so a village given up and claimed again
     * keeps its first date ({@link com.alex.test.village.names.VillageNames#noteFounded}).
     */
    private long foundedAt;

    public long foundedAt() {
        return foundedAt;
    }

    public void setFoundedAt(long value) {
        setFoundedAt(value, false);
    }

    /**
     * True when an operator set the date ({@code /village founded <date>}): a calendar day kept as midnight UTC,
     * shown as that day to every player ({@link com.alex.test.village.names.FoundedDate}).
     */
    private boolean foundedDateOnly;

    public boolean foundedDateOnly() {
        return foundedDateOnly;
    }

    public void setFoundedAt(long value, boolean dateOnly) {
        foundedAt = Math.max(0L, value);
        foundedDateOnly = dateOnly && foundedAt > 0;
    }

    public com.alex.test.village.cartography.MapOrders mapOrders() {
        return mapOrders;
    }

    public VillageLog log() {
        return log;
    }

    /** How often raids come by themselves; Off stops them. */
    public RaidFrequency raidFrequency() {
        return raidFrequency;
    }

    public void setRaidFrequency(RaidFrequency value) {
        raidFrequency = value != null ? value : RaidFrequency.DEFAULT;
    }

    public CompoundTag raidState() {
        return raidState;
    }

    public void setRaidState(@Nullable CompoundTag value) {
        raidState = value != null ? value : new CompoundTag();
    }

    /** How the defenders split up to fight monsters (Village rules and Professions at the Mayor). */
    public DefenderTeamRules defenderTeams() {
        return defenderTeams;
    }

    public void setDefenderTeams(DefenderTeamRules value) {
        defenderTeams = value != null ? value : DefenderTeamRules.DEFAULT;
    }

    /** Whether the player has left "Allow births" on at the Mayor. */
    public boolean birthsEnabled() {
        return birthsEnabled;
    }

    public void setBirthsEnabled(boolean value) {
        birthsEnabled = value;
    }

    public PlayerHurtBell playerHurtBell() {
        return playerHurtBell;
    }

    public void setPlayerHurtBell(PlayerHurtBell value) {
        playerHurtBell = value != null ? value : PlayerHurtBell.DEFAULT;
    }

    /**
     * Whether an alarm a lookout started ends 30 seconds after the last
     * monster inside the village is gone, rather than lasting while any
     * monster is near any villager (which can be all night).
     */
    public boolean towerAlarmEndsWhenClear() {
        return towerAlarmEndsWhenClear;
    }

    public void setTowerAlarmEndsWhenClear(boolean value) {
        towerAlarmEndsWhenClear = value;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString(TAG_PLAYER_HURT_BELL, playerHurtBell.name());
        tag.putBoolean(TAG_TOWER_ALARM_ENDS_WHEN_CLEAR, towerAlarmEndsWhenClear);
        tag.putBoolean(TAG_BIRTHS_ENABLED, birthsEnabled);
        tag.putString(TAG_RAID_FREQUENCY, raidFrequency.name());
        if (!raidState.isEmpty()) tag.put(TAG_RAID_STATE, raidState.copy());
        tag.put(TAG_DEFENDER_TEAMS, defenderTeams.save());
        if (!log.isEmpty()) tag.put(TAG_VILLAGE_LOG, log.save());
        if (!mapOrders.isEmpty()) tag.put(TAG_MAP_ORDERS, mapOrders.save());
        CompoundTag kitchenTag = kitchen.save();
        if (!kitchenTag.isEmpty()) tag.put(TAG_KITCHEN, kitchenTag);
        if (!name.isEmpty()) tag.putString(TAG_NAME, name);
        if (!generatedName.isEmpty()) tag.putString(TAG_GENERATED_NAME, generatedName);
        if (foundedAt > 0) tag.putLong(TAG_FOUNDED_AT, foundedAt);
        if (foundedDateOnly) tag.putBoolean(TAG_FOUNDED_DATE_ONLY, true);
        return tag;
    }

    /** Reads saved rules; missing ones (an older save) keep their defaults. */
    public void load(@Nullable CompoundTag tag) {
        if (tag == null) return;
        if (tag.contains(TAG_PLAYER_HURT_BELL)) {
            try {
                playerHurtBell = PlayerHurtBell.valueOf(tag.getString(TAG_PLAYER_HURT_BELL));
            } catch (IllegalArgumentException ignored) {
                playerHurtBell = PlayerHurtBell.DEFAULT;
            }
        }
        if (tag.contains(TAG_TOWER_ALARM_ENDS_WHEN_CLEAR)) {
            towerAlarmEndsWhenClear = tag.getBoolean(TAG_TOWER_ALARM_ENDS_WHEN_CLEAR);
        }
        if (tag.contains(TAG_BIRTHS_ENABLED)) {
            birthsEnabled = tag.getBoolean(TAG_BIRTHS_ENABLED);
        }
        if (tag.contains(TAG_RAID_FREQUENCY)) {
            raidFrequency = RaidFrequency.byName(tag.getString(TAG_RAID_FREQUENCY));
        }
        defenderTeams = tag.contains(TAG_DEFENDER_TEAMS, net.minecraft.nbt.Tag.TAG_COMPOUND)
                ? DefenderTeamRules.load(tag.getCompound(TAG_DEFENDER_TEAMS)) : DefenderTeamRules.DEFAULT;
        raidState = tag.contains(TAG_RAID_STATE, net.minecraft.nbt.Tag.TAG_COMPOUND)
                ? tag.getCompound(TAG_RAID_STATE).copy() : new CompoundTag();
        log.load(tag.contains(TAG_VILLAGE_LOG, net.minecraft.nbt.Tag.TAG_COMPOUND) ? tag.getCompound(TAG_VILLAGE_LOG) : null);
        mapOrders.load(tag.getCompound(TAG_MAP_ORDERS));
        kitchen.load(tag.getCompound(TAG_KITCHEN));
        // Older saves have none: the village goes by its owner's name.
        name = tag.getString(TAG_NAME);
        generatedName = tag.getString(TAG_GENERATED_NAME);
        foundedAt = Math.max(0L, tag.getLong(TAG_FOUNDED_AT));
        foundedDateOnly = foundedAt > 0 && tag.getBoolean(TAG_FOUNDED_DATE_ONLY);
    }

    /** The name in saved rules, for a village whose dimension has not loaded yet; "" for none. */
    public static String savedName(@Nullable CompoundTag tag) {
        return tag == null ? "" : tag.getString(TAG_NAME);
    }

    /** The generated name in saved rules, as {@link #savedName}. */
    public static String savedGeneratedName(@Nullable CompoundTag tag) {
        return tag == null ? "" : tag.getString(TAG_GENERATED_NAME);
    }
}
