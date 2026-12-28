package com.alex.test.village.villagers.cleric.potions;

import javax.annotation.Nullable;

/**
 * The potions a cleric brews: one nether wart and one thing the village makes itself give three. The potion is
 * Minecraft's own, with Minecraft's strength and time. No Minecraft classes here, so the JUnit tests can reach it.
 */
public enum PotionKind {
    HEALING("healing", "melon_slice", 1),
    SPEED("swiftness", "sugar_cane", 10),
    NIGHT_VISION("night_vision", "carrot", 20),
    FIRE_RESISTANCE("fire_resistance", "coal", 35),
    STRENGTH("strength", "beef", 45),
    WEAKNESS("weakness", "spider_eye", 60);

    /** Minecraft's name of the potion; also what is written into saves, never rename. */
    public final String potion;
    /** Minecraft's name of what goes in beside the nether wart. */
    public final String ingredient;
    /** From this cleric level on. */
    public final int level;

    PotionKind(String potion, String ingredient, int level) {
        this.potion = potion;
        this.ingredient = ingredient;
        this.level = level;
    }

    @Nullable
    public static PotionKind byId(String potion) {
        for (PotionKind kind : values()) if (kind.potion.equals(potion)) return kind;
        return null;
    }
}
