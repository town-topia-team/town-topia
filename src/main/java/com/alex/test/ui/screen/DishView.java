package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.village.villagers.cook.KitchenMenu;
import com.alex.test.village.villagers.cook.behavior.CookActivity;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * How a dish, its recipe and the kitchen's tips look and what they say, the same in the Cook's Menu
 * tab ({@link CookMenuPage}) and in the Kitchen window ({@link KitchenRoomScreen}). What is missing is
 * red, as in Minecraft's recipe book; a dish that is switched off is dark.
 */
final class DishView {

    // The settings windows' colours (GenericSettingsScreen); slots as in the storage room (StorageUi).
    static final int TEXT = 0xFFFFFFFF;
    private static final int GREEN = 0xFF30D158;
    private static final int RED = 0xFFFF453A;
    private static final int OFF = 0xFF71312E;
    private static final int ROW = 0xFF282828;
    private static final int ROW_HOVER = 0xFF303030;
    /** Minecraft's own two tints for something missing in a recipe: behind the item, and over it. */
    private static final int MISSING = 0x30FF0000;
    private static final int MISSING_VEIL = 0x30FFFFFF;
    /** Over a dish that is switched off. */
    private static final int OFF_VEIL = 0xB8141414;

    static final int SLOT = 18;
    static final int SLOT_STEP = 20;
    static final int DISH_H = 20;

    /** Told where each slot of a recipe is, and what hovering it says. */
    interface Spot {
        void at(int x, int y, String words);
    }

    private DishView() {}

    // ------------------------------------------------------------- drawing

    /** The switch row of the plain tabs, with the dish on it. */
    static void switchRow(GuiGraphics graphics, Font font, int x, int y, int width, Item dish,
                          boolean on, boolean hovered) {
        graphics.fill(x, y, x + width, y + DISH_H, hovered ? ROW_HOVER : ROW);
        graphics.renderFakeItem(new ItemStack(dish), x + 4, y + 2);
        int switchX = x + width - 43;
        graphics.fill(switchX, y + 4, switchX + 34, y + 16, on ? GREEN : OFF);
        int knobX = on ? switchX + 22 : switchX + 2;
        graphics.fill(knobX, y + 5, knobX + 10, y + 15, TEXT);
        graphics.drawString(font, on ? Tr.s("screen.dynamicvillages.settings.on", "ON")
                : Tr.s("screen.dynamicvillages.settings.off", "OFF"), switchX - 24, y + 6, on ? GREEN : RED, false);
        graphics.drawString(font, StorageUi.trim(font, name(dish), switchX - 28 - (x + 24)), x + 24, y + 6, TEXT, false);
    }

    static void slot(GuiGraphics graphics, int x, int y, int border) {
        graphics.fill(x, y, x + SLOT, y + SLOT, border);
        graphics.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, StorageUi.PANEL_DARK);
    }

    static void item(GuiGraphics graphics, Font font, Item item, @Nullable String count, int x, int y,
                             boolean missing) {
        item(graphics, font, new ItemStack(item), count, x, y, missing);
    }

    static void item(GuiGraphics graphics, Font font, ItemStack stack, @Nullable String count, int x, int y,
                             boolean missing) {
        if (missing) graphics.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, MISSING);
        graphics.renderFakeItem(stack, x + 1, y + 1);
        if (missing) {
            graphics.fill(RenderType.guiGhostRecipeOverlay(), x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, MISSING_VEIL);
        }
        if (count != null) graphics.renderItemDecorations(font, stack, x + 1, y + 1, count);
    }

    /** Darkens a slot, item and number with it: items are drawn at 150, their numbers at 200. */
    static void veil(GuiGraphics graphics, int x, int y) {
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 250.0F);
        graphics.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, OFF_VEIL);
        graphics.pose().popPose();
    }

    static String count(int count) {
        return Integer.toString(Math.min(count, 999));
    }

    /** The recipe of {@code dish} in slots, one batch of it, with what it is made on at the right end. */
    static void recipeRow(GuiGraphics graphics, Font font, int x, int y, int width, KitchenMenu kitchen,
                          KitchenMenu.Line dish, CookActivity.Recipe recipe, Spot spot) {
        int slotX = x;
        for (Map.Entry<Item, Integer> part : recipe.inputsPerBatch().entrySet()) {
            boolean missing = dish.missing().contains(part.getKey());
            slot(graphics, slotX, y, StorageUi.PANEL_BORDER);
            item(graphics, font, part.getKey(), part.getValue() > 1 ? count(part.getValue()) : null, slotX, y, missing);
            spot.at(slotX, y, ingredient(kitchen, part.getKey(), missing));
            slotX += SLOT_STEP;
        }
        int stationX = x + width - SLOT;
        boolean heat = recipe.needsFurnace();
        slot(graphics, stationX, y, StorageUi.PANEL_BORDER);
        item(graphics, font, madeOn(recipe), null, stationX, y, dish.needs() != KitchenMenu.Needs.NOTHING);
        String where = heat ? Tr.s("screen.dynamicvillages.cook.menu.cooked_on", "Cooked on")
                : Tr.s("screen.dynamicvillages.cook.menu.made_at", "Made at");
        int whereX = stationX - 5 - font.width(where);
        if (whereX > slotX) graphics.drawString(font, where, whereX, y + 5, StorageUi.MUTED, false);
        spot.at(stationX, y, madeOnWords(recipe));
    }

    /** The picture of what a recipe is made on. */
    static Item madeOn(CookActivity.Recipe recipe) {
        return recipe.needsFurnace() ? Items.SMOKER : Items.CRAFTING_TABLE;
    }

    static String madeOnWords(CookActivity.Recipe recipe) {
        return recipe.needsFurnace() ? Tr.s("screen.dynamicvillages.cook.menu.stoves",
                "A smoker is the fastest, then a furnace.\nA campfire is slow but needs no fuel.")
                : Items.CRAFTING_TABLE.getDescription().getString();
    }

    // ------------------------------------------------------------- words

    @Nullable
    static CookActivity.Recipe recipe(KitchenMenu.Line dish) {
        for (CookActivity.Recipe recipe : CookActivity.recipes()) {
            if (recipe.result() == dish.dish()) return recipe;
        }
        return null;
    }

    /** None on the shelf, and none to be had as things are. */
    static boolean cannotMake(KitchenMenu.Line dish) {
        return dish.ready() <= 0 && (!dish.missing().isEmpty() || dish.needs() != KitchenMenu.Needs.NOTHING);
    }

    /** The short word under a dish's name: how many are ready, else what it waits for. */
    static String state(KitchenMenu.Line dish, boolean on) {
        if (!on) return Tr.s("screen.dynamicvillages.cook.menu.off", "switched off");
        if (dish.ready() > 0) return Tr.s("screen.dynamicvillages.cook.menu.ready", "%s ready", dish.ready());
        if (!dish.missing().isEmpty()) {
            return Tr.s("screen.dynamicvillages.cook.menu.needs", "needs %s", names(dish.missing()));
        }
        return switch (dish.needs()) {
            case TABLE -> Tr.s("screen.dynamicvillages.cook.menu.needs_table", "needs a table");
            case STOVE -> Tr.s("screen.dynamicvillages.cook.menu.needs_stove", "needs a stove");
            case FUEL -> Tr.s("screen.dynamicvillages.cook.menu.needs_fuel", "needs fuel");
            case NOTHING -> Tr.s("screen.dynamicvillages.cook.menu.can_cook", "can be made");
        };
    }

    /** How it stands with the open dish, what matters most first. */
    static List<String> about(KitchenMenu.Line dish, @Nullable CookActivity.Recipe recipe, boolean on) {
        List<String> out = new ArrayList<>();
        if (!on) {
            out.add(dish.possible() > 0 ? Tr.s("screen.dynamicvillages.cook.menu.off_costs",
                    "The cooks never make this. There is enough for %s.", dish.possible())
                    : Tr.s("screen.dynamicvillages.cook.menu.off_never", "The cooks never make this."));
        } else if (dish.ready() > 0) {
            out.add(dish.possible() > 0 ? Tr.s("screen.dynamicvillages.cook.menu.ready_more",
                    "%1$s ready, enough for %2$s more.", dish.ready(), dish.possible())
                    : Tr.s("screen.dynamicvillages.cook.menu.ready_only", "%s ready.", dish.ready()));
        } else if (!cannotMake(dish)) {
            out.add(Tr.s("screen.dynamicvillages.cook.menu.none_ready",
                    "None ready, enough for %s.", dish.possible()));
        }
        if (dish.missing().size() == 1) {
            Item item = dish.missing().get(0);
            out.add(Tr.s("screen.dynamicvillages.cook.menu.missing", "Missing: %1$s. %2$s", name(item), whoBrings(item)));
        } else if (!dish.missing().isEmpty()) {
            out.add(Tr.s("screen.dynamicvillages.cook.menu.missing_all", "Missing: %s.", names(dish.missing())));
        }
        switch (dish.needs()) {
            case TABLE -> out.add(Tr.s("screen.dynamicvillages.cook.menu.missing_table",
                    "Missing: a crafting table in the Kitchen."));
            case STOVE -> out.add(Tr.s("screen.dynamicvillages.cook.menu.missing_stove",
                    "Missing: a campfire, furnace or smoker in the Kitchen."));
            case FUEL -> out.add(Tr.s("screen.dynamicvillages.cook.menu.missing_fuel",
                    "Missing: coal or charcoal. Logs work too with Burn wood on, all but the last 16."));
            case NOTHING -> { }
        }
        if (dish.lovers() > 0) {
            String loved = String.join(", ", dish.lovedBy());
            int more = dish.lovers() - dish.lovedBy().size();
            out.add(more <= 0 ? Tr.s("screen.dynamicvillages.cook.menu.loved", "Loved by %s.", loved)
                    : Tr.s("screen.dynamicvillages.cook.menu.loved_more", "Loved by %1$s and %2$s more.", loved, more));
        }
        if (recipe != null && recipe.outputPerBatch() > 1) {
            out.add(Tr.s("screen.dynamicvillages.cook.menu.at_once", "One batch makes %s.", recipe.outputPerBatch()));
        }
        return out;
    }

    static String ingredient(KitchenMenu kitchen, Item item, boolean missing) {
        String words = name(item) + "\n" + whoBrings(item);
        if (missing && kitchen.yours().contains(item)) {
            words += "\n" + Tr.s("screen.dynamicvillages.cook.menu.missing_yours",
                    "Your own %s in storage is left alone.", name(item));
        }
        return words;
    }

    static String name(Item item) {
        return item.getDescription().getString();
    }

    /** Who puts these into storage; with more than one, each by its name. */
    static String whoBrings(List<Item> items) {
        if (items.size() == 1) return whoBrings(items.get(0));
        List<String> out = new ArrayList<>();
        for (Item item : items) out.add(Tr.s("screen.dynamicvillages.cook.who.of", "%1$s: %2$s", name(item), whoBrings(item)));
        return String.join(" ", out);
    }

    /** Who puts {@code item} into storage. */
    static String whoBrings(Item item) {
        if (item == Items.EGG) return Tr.s("screen.dynamicvillages.cook.who.egg", "A Rancher with chickens brings them.");
        if (item == Items.MILK_BUCKET) {
            return Tr.s("screen.dynamicvillages.cook.who.milk", "A Rancher with cows brings it. The empty buckets come back.");
        }
        if (item == Items.BEEF || item == Items.PORKCHOP || item == Items.CHICKEN || item == Items.MUTTON) {
            return Tr.s("screen.dynamicvillages.cook.who.meat", "A Butcher brings it.");
        }
        if (item == Items.SUGAR) {
            return Tr.s("screen.dynamicvillages.cook.who.sugar", "The cook makes it from sugar cane, which a Farmer grows.");
        }
        if (item == Items.BOWL) return Tr.s("screen.dynamicvillages.cook.who.bowl", "The cook makes it from logs or planks.");
        if (item == Items.APPLE) return Tr.s("screen.dynamicvillages.cook.who.apple", "A Lumberjack finds them in oak leaves.");
        if (item == Items.GOLD_INGOT) {
            return Tr.s("screen.dynamicvillages.cook.who.gold", "Only gold above what you told the cook to leave for you.");
        }
        if (item == Items.WHEAT || item == Items.CARROT || item == Items.POTATO || item == Items.BEETROOT
                || item == Items.PUMPKIN || item == Items.COCOA_BEANS) {
            return Tr.s("screen.dynamicvillages.cook.who.farmer", "A Farmer grows it.");
        }
        return Tr.s("screen.dynamicvillages.cook.who.you", "Only you can bring it.");
    }

    static String tipText(KitchenMenu.Tip tip) {
        return switch (tip.kind()) {
            case NONE -> Tr.s("screen.dynamicvillages.cook.tip.none",
                    "The cooks choose what to make. Switch off a dish you never want.");
            case INGREDIENTS -> Tr.s("screen.dynamicvillages.cook.tip.ingredients",
                    "With %1$s the cooks could also make %2$s. %3$s", names(tip.items()), names(tip.dishes()),
                    // Of more than one it would not fit; pointing at the ingredient says it too.
                    tip.items().size() == 1 ? whoBrings(tip.items()) : "").strip();
            case MORE -> Tr.s("screen.dynamicvillages.cook.tip.more",
                    "Cooked food runs low. More %1$s in storage would mean more %2$s.", names(tip.items()), names(tip.dishes()));
            case FUEL -> Tr.s("screen.dynamicvillages.cook.tip.fuel",
                    "The stove is short of fuel. Coal or charcoal in storage would help. Logs work too with Burn wood on.");
            case CAMPFIRE -> Tr.s("screen.dynamicvillages.cook.tip.campfire",
                    "With a campfire in the Kitchen the cooks could also cook meat and potatoes. It needs no fuel.");
            case SMOKER -> Tr.s("screen.dynamicvillages.cook.tip.smoker",
                    "A smoker in the Kitchen would cook twice as fast as a furnace and three times as fast as a campfire.");
            case TABLE -> Tr.s("screen.dynamicvillages.cook.tip.table",
                    "With a crafting table in the Kitchen the cooks could also make bread, pies and soups.");
            case TABLES -> Tr.s("screen.dynamicvillages.cook.tip.tables",
                    "Cooks often wait for a crafting table. Put one more in the Kitchen, with a free tile beside it.");
            case COOK -> Tr.s("screen.dynamicvillages.cook.tip.cook",
                    "The kitchen cannot keep up with this many villagers. One more Cook would help.");
            case STORAGE -> Tr.s("screen.dynamicvillages.cook.tip.storage",
                    "The cooks spend much of the day walking. A storage room nearer to the Kitchen would help.");
        };
    }

    /** The picture beside the tip. */
    static Item tipItem(KitchenMenu.Tip tip) {
        return switch (tip.kind()) {
            case NONE -> Items.BREAD;
            case INGREDIENTS, MORE -> tip.items().isEmpty() ? Items.BREAD : tip.items().get(0);
            case FUEL -> Items.COAL;
            case CAMPFIRE -> Items.CAMPFIRE;
            case SMOKER, COOK -> Items.SMOKER;
            case TABLE, TABLES -> Items.CRAFTING_TABLE;
            case STORAGE -> Items.CHEST;
        };
    }

    /** "Cake", "Cake and Bread", "Cake, Bread and more". */
    static String names(List<Item> items) {
        if (items.isEmpty()) return "";
        if (items.size() == 1) return name(items.get(0));
        if (items.size() == 2) {
            return Tr.s("screen.dynamicvillages.cook.menu.two", "%1$s and %2$s", name(items.get(0)), name(items.get(1)));
        }
        return Tr.s("screen.dynamicvillages.cook.menu.many", "%1$s, %2$s and more", name(items.get(0)), name(items.get(1)));
    }
}
