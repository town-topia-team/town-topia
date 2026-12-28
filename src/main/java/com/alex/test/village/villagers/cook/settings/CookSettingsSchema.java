package com.alex.test.village.villagers.cook.settings;

import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.settings.SettingsSchema;

import java.util.ArrayList;
import java.util.List;

/**
 * The cook's settings: four things, and the rest he decides himself
 * ({@code KitchenBrain}). "Working" is this cook's own; the others are shared by
 * all the village's cooks and kept with the village ({@link KitchenRules}).
 *
 * <p>Up to 12-25 there were 25 more: which dish first, 18 numbers of dishes to
 * keep, fuel and logs. In test villages none of them changed the meals. A player
 * who wants a fixed number of a dish asks for it on the storage room's Stock tab.
 */
public final class CookSettingsSchema {

    public static final String WORK_ENABLED = "work_enabled";
    public static final String ALLOWED_RECIPES = "allowed_recipes";
    public static final String GOLD_RESERVE = "gold_reserve";
    public static final String BURN_WOOD = "burn_wood";

    /** Gold ingots he leaves in storage for the player, unless told otherwise. */
    public static final int GOLD_RESERVE_DEFAULT = 8;

    /**
     * One entry per dish, in {@code CookActivity.RECIPES} order: registry id, label, whether
     * it is on from the start, and what it needs.
     */
    private record Dish(String id, String label, boolean on, String needs) {}

    private static final String HEAT = " Cooked on a smoker (fastest), furnace or campfire.";
    private static final String TABLE = " Made at a crafting table.";
    private static final String BOWL = " The bowl is used up; the cook crafts bowls from planks"
            + " (or cuts a log into planks) if storage has none.";
    private static final String SUGAR = " The cook makes the sugar from sugar cane, and leaves"
            + " some cane for the enchanter's paper.";

    private static final List<Dish> DISHES = List.of(
            new Dish("minecraft:cake", "Cake", true,
                    "Needs 3 wheat, 2 sugar, 1 egg and 3 milk buckets (the empty buckets come back)."
                            + SUGAR + TABLE),
            new Dish("minecraft:rabbit_stew", "Rabbit Stew", true,
                    "Needs raw rabbit, a carrot, a potato, a brown mushroom and a bowl." + BOWL + HEAT),
            new Dish("minecraft:pumpkin_pie", "Pumpkin Pie", true,
                    "Needs 1 pumpkin, 1 sugar and 1 egg." + SUGAR + TABLE),
            new Dish("minecraft:golden_carrot", "Golden Carrot", true,
                    "Needs 1 carrot and 1 gold ingot. Never dips into the gold set aside under"
                            + " \"Gold to leave for me\"." + TABLE),
            new Dish("minecraft:golden_apple", "Golden Apple", false,
                    "Needs 1 apple and 8 gold ingots. Never dips into the gold set aside under"
                            + " \"Gold to leave for me\"." + TABLE),
            new Dish("minecraft:cooked_beef", "Cooked Beef", true,
                    "Needs 1 raw beef." + HEAT),
            new Dish("minecraft:cooked_porkchop", "Cooked Porkchop", true,
                    "Needs 1 raw porkchop." + HEAT),
            new Dish("minecraft:cooked_chicken", "Cooked Chicken", true,
                    "Needs 1 raw chicken." + HEAT),
            new Dish("minecraft:cooked_mutton", "Cooked Mutton", true,
                    "Needs 1 raw mutton." + HEAT),
            new Dish("minecraft:cooked_rabbit", "Cooked Rabbit", true,
                    "Needs 1 raw rabbit." + HEAT),
            new Dish("minecraft:mushroom_stew", "Mushroom Stew", true,
                    "Needs 1 red mushroom, 1 brown mushroom and a bowl." + BOWL + TABLE),
            new Dish("minecraft:beetroot_soup", "Beetroot Soup", true,
                    "Needs 6 beetroot and a bowl." + BOWL + TABLE),
            new Dish("towntopia:pork_stew", "Pork Stew", true,
                    "Needs 1 raw porkchop, 3 carrots and 2 bowls, and makes 2 stews." + BOWL + HEAT),
            new Dish("towntopia:glazed_carrots", "Glazed Carrots", true,
                    "Needs 3 carrots and 1 sugar." + SUGAR + HEAT),
            new Dish("towntopia:carrot_soup", "Carrot Soup", true,
                    "Needs 3 carrots and a bowl." + BOWL + TABLE),
            new Dish("minecraft:cooked_salmon", "Cooked Salmon", true,
                    "Needs 1 raw salmon." + HEAT),
            new Dish("minecraft:cooked_cod", "Cooked Cod", true,
                    "Needs 1 raw cod." + HEAT),
            new Dish("minecraft:bread", "Bread", true,
                    "Needs 3 wheat, which make 2 loaves." + TABLE),
            new Dish("minecraft:baked_potato", "Baked Potato", true,
                    "Needs 1 potato." + HEAT),
            new Dish("minecraft:cookie", "Cookie", true,
                    "Needs 2 wheat and 1 cocoa bean, and makes 8 cookies at once." + TABLE),
            new Dish("minecraft:dried_kelp", "Dried Kelp", true,
                    "Needs 1 kelp. Fills little, so only a few are made." + HEAT));

    public static final SettingsSchema SCHEMA = new SettingsSchema(
            Profession.COOK,
            "CookSettings",
            List.of(
                    new SettingsSchema.Section("Behaviour", List.of(
                            SettingsSchema.Row.masterToggle(
                                    WORK_ENABLED, "Working", true)
                                    .describedAs("ON: cooks meals for the village.\n"
                                            + "OFF: this cook stops. Food already\nin storage stays."),
                            SettingsSchema.Row.header("For every cook here"),
                            SettingsSchema.Row.behaviorToggle(
                                    BURN_WOOD, "Burn wood", true)
                                    .describedAs("ON: burns logs too, and turns spare\nones into charcoal.\n"
                                            + "OFF: never touches your logs for\nthe fire. Coal or a campfire only."),
                            SettingsSchema.Row.numericStepper(
                                    GOLD_RESERVE, "Gold to leave for me", GOLD_RESERVE_DEFAULT, 0, 64, 1)
                                    .describedAs("Gold ingots that stay in storage\nfor you. Golden food only uses\n"
                                            + "gold above this."))),
                    new SettingsSchema.Section("Menu", List.of(
                            SettingsSchema.Row.allowList(ALLOWED_RECIPES, "Menu", menu())
                                    .describedAs("ON: the cooks may make this dish.\nOFF: they never make it.\n"
                                            + "They choose what and how much\nthemselves.")))));

    private CookSettingsSchema() {}

    /** Every dish on the Menu, by registry id. */
    public static List<String> dishIds() {
        return DISHES.stream().map(Dish::id).toList();
    }

    /** Identified by the result item's registry id (what {@code CookPlanner} filters by). */
    private static List<SettingsSchema.AllowListEntry> menu() {
        List<SettingsSchema.AllowListEntry> entries = new ArrayList<>();
        for (Dish dish : DISHES) {
            entries.add(new SettingsSchema.AllowListEntry(dish.id(), dish.label(), dish.on(),
                    dish.needs().trim() + "\nOFF: never makes it."));
        }
        return entries;
    }
}
