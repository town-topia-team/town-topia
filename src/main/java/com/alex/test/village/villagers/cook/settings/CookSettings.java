package com.alex.test.village.villagers.cook.settings;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;

/** Typed access to what a cook goes by: its own "Working", and what the village's cooks share ({@link KitchenRules}). */
public final class CookSettings {
    private final ProfessionSettings values;

    private CookSettings(ProfessionSettings values) {
        this.values = values;
    }

    public static CookSettings of(NpcEntity npc) {
        return new CookSettings(ProfessionSettings.of(npc, CookSettingsSchema.SCHEMA));
    }

    /** What all cooks of {@code village} share, whether it has a cook or not; {@link #works} says nothing here. */
    public static CookSettings shared(VillageManager village) {
        return new CookSettings(ProfessionSettings.of(KitchenRules.read(village), CookSettingsSchema.SCHEMA));
    }

    public boolean works() {
        return values.getBool(CookSettingsSchema.WORK_ENABLED);
    }

    /** Whether {@code result} is ON on the Menu. */
    public boolean allowsRecipe(Item result) {
        return values.isAllowed(CookSettingsSchema.ALLOWED_RECIPES,
                BuiltInRegistries.ITEM.getKey(result).toString());
    }

    public int goldReserve() {
        return values.getInt(CookSettingsSchema.GOLD_RESERVE);
    }

    /** Whether logs and planks may feed the fire and become charcoal. */
    public boolean burnsWood() {
        return values.getBool(CookSettingsSchema.BURN_WOOD);
    }
}
