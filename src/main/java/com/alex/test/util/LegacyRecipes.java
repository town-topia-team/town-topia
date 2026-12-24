package com.alex.test.util;

import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.neoforged.neoforge.common.crafting.DataComponentIngredient;

/** 1.21.1 recipe, ingredient and fuel reads that 1.21.2+ reshaped, with their old answers. */
public final class LegacyRecipes {
    private LegacyRecipes() {
    }

    /** What a recipe display needs to name its stacks (registries only, as {@code SlotDisplayContext.fromLevel}). */
    public static ContextMap displayContext(HolderLookup.Provider registries) {
        return new ContextMap.Builder().withParameter(SlotDisplayContext.REGISTRIES, registries)
                .create(SlotDisplayContext.CONTEXT);
    }

    /**
     * 1.21.1 {@code recipe.getResultItem(registries)}: the stack it makes, EMPTY for one with no fixed result.
     * 1.21.2+ keeps it only in the recipe's display (crafting, cutting and smelting show their own result there).
     */
    public static ItemStack result(Recipe<?> recipe, ContextMap context) {
        List<RecipeDisplay> displays = recipe.display();
        return displays.isEmpty() ? ItemStack.EMPTY : displays.get(0).result().resolveForFirstStack(context);
    }

    /**
     * 1.21.1 {@code recipe.getIngredients()}, less the blank slots (callers skipped those): what goes in, one entry per
     * filled slot. Empty for a recipe nothing can be placed into (special ones), as 1.21.1's was.
     */
    public static List<Ingredient> ingredients(Recipe<?> recipe) {
        return recipe.placementInfo().ingredients();
    }

    /**
     * 1.21.1 {@code ingredient.getItems()}: one stack per item it takes. A data-component ingredient's stacks carried
     * that data in 1.21.1 (1.21.2+ lists only the items), so they come back with it, and callers that skip data skip them.
     */
    public static List<ItemStack> items(Ingredient ingredient) {
        if (ingredient.getCustomIngredient() instanceof DataComponentIngredient data) {
            return data.items().map(item -> {
                ItemStack stack = new ItemStack(item);
                stack.applyComponents(data.components().asPatch());
                return stack;
            }).toList();
        }
        return ingredient.items().map(ItemStack::new).toList();
    }

    /** 1.21.1 {@code stack.getBurnTime(RecipeType.SMELTING)}: ticks it burns in a furnace, 0 if it is no fuel. */
    public static int furnaceBurnTime(ServerLevel level, ItemStack stack) {
        return Math.max(0, stack.getBurnTime(RecipeType.SMELTING, level.fuelValues()));
    }
}
