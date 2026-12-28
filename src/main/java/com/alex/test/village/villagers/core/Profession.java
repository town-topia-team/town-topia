package com.alex.test.village.villagers.core;

import com.alex.test.village.villagers.cartographer.CartographerSwitch;

import java.util.Arrays;
import java.util.List;

/**
 * A villager's job. Determines what {@link com.alex.test.village.brain.WorkActivity}
 * actually does. Add new professions here together with a work-dispatch branch in
 * {@link com.alex.test.village.villagers.registry.VillagerRegistry}.
 */
public enum Profession {
    NONE("Jobless"),
    LUMBERJACK("Lumberjack"),
    GUARD("Guard"),
    // Appended in release order — PROFESSION_DATA syncs by ordinal, so new
    // values must go at the end, never in the middle.
    FARMER("Farmer"),
    RANCHER("Rancher"),
    COOK("Cook"),
    BLACKSMITH("Blacksmith"),
    BUTCHER("Butcher"),
    MINER("Miner"),
    BUILDER("Builder"),
    BARD("Bard"),
    CLERIC("Cleric"),
    DRUID("Druid"),
    ENCHANTER("Enchanter"),
    TEACHER("Teacher"),
    TRADESMAN("Tradesman"),
    ARCHER("Archer"),
    // Not a job: an age. Children attend school instead of working and grow
    // into jobless adults. Lives in this enum because everything that routes
    // behaviour (work dispatch, textures, dumps) already keys off it.
    CHILD("Child"),
    // The barracks' elite guard: one per Barracks. Works the guard's own loop
    // (see isGuardLike) with its own, stronger skill track.
    CAPTAIN("Captain"),
    // A spell-casting defender hired at a Barracks: fights groups from behind
    // the guards (see MageActivity).
    MAGE("Mage"),
    // Brushes soil away at a Dig Site for its blocks and old finds, and makes
    // bricks and pots (villagers/relichunter). Appended: synced by ordinal.
    RELIC_HUNTER("Delver"),
    // Surveys the village on foot and draws its map at a Map Room
    // (villagers/cartographer). Appended: synced by ordinal.
    CARTOGRAPHER("Cartographer"),
    // Carves iron golems at a Golem Workshop and mends them there
    // (villagers/sculptor). Appended: synced by ordinal.
    SCULPTOR("Golem Sculptor");

    private final String displayName;

    Profession(String displayName) { this.displayName = displayName; }

    public String displayName() { return displayName; }

    /**
     * The job's name in the player's language, for screens and tooltips
     * ({@code profession.dynamicvillages.<job>} in the lang files). Keep using
     * {@link #displayName()} anywhere the name is matched or saved.
     */
    public String shownName() {
        return com.alex.test.Tr.sOr("profession.dynamicvillages." + name().toLowerCase(java.util.Locale.ROOT),
                displayName);
    }

    /** Guards and captains: the sword-and-patrol defenders that run GuardActivity. */
    public boolean isGuardLike() {
        return this == GUARD || this == CAPTAIN;
    }

    /** Everyone who defends the village: guards, captains, archers and mages. */
    public boolean isDefender() {
        return this == GUARD || this == CAPTAIN || this == ARCHER || this == MAGE;
    }

    /** Defenders that fight from range and never melee: archers and mages. */
    public boolean isRangedDefender() {
        return this == ARCHER || this == MAGE;
    }

    public String translationKey() {
        return "profession.dynamicvillages." + name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Whether there is such a job in the game: the Cartographer is built, but may still be switched off. */
    public boolean isOpen() {
        return this != CARTOGRAPHER || CartographerSwitch.ON;
    }

    /** Every value that {@link #isOpen}, in order: for lists that players and commands pick from. */
    public static List<Profession> open() {
        return Arrays.stream(values()).filter(Profession::isOpen).toList();
    }

    /** A saved job that is switched off now counts as none, like one nobody knows. */
    public static Profession byName(String name) {
        for (Profession p : values()) if (p.name().equals(name)) return p.isOpen() ? p : NONE;
        // Saved as ARCHITECT until the job was renamed on 2026-10-17.
        if ("ARCHITECT".equals(name)) return BUILDER;
        // The Professions Expanded add-on's Quarryman, folded into the Relic
        // Hunter on 2026-12-21. Only reached once the add-on no longer adds it.
        if ("QUARRYMAN".equals(name)) return RELIC_HUNTER;
        return NONE;
    }

    /**
     * The list, kept once: values() makes a new copy at every call, and this is asked many times per villager per
     * frame. Made at the first question, so jobs an add-on puts in the list are in it.
     */
    private static final class Kept {
        static final Profession[] ALL = values();
    }

    public static Profession fromNetworkId(int id) {
        return id >= 0 && id < Kept.ALL.length ? Kept.ALL[id] : NONE;
    }
}
