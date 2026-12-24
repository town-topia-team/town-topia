package com.alex.test.util;

import java.util.List;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CookingFuel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.crafting.DataComponentIngredient;
import net.neoforged.neoforge.common.loot.NeoForgeLootContextParams;

/** 1.21.1 recipe, ingredient and fuel reads that 26.3 reshaped, with their old answers. */
public final class LegacyRecipes {
    private LegacyRecipes() {
    }

    /** What a recipe display needs to name its stacks (registries only, as {@code SlotDisplayContext.fromLevel}). */
    public static ContextMap displayContext(HolderLookup.Provider registries) {
        return ContextMap.builder().set(SlotDisplayContext.REGISTRIES, (net.minecraft.core.RegistryAccess) registries)
                .buildAndValidate(SlotDisplayContext.CONTEXT);
    }

    /**
     * 1.21.1 {@code recipe.getResultItem(registries)}: the stack it makes, EMPTY for one with no fixed result.
     * 26.3 keeps it only in the recipe's display (crafting, cutting and smelting show their own result there).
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
     * that data in 1.21.1 (26.3 lists only the items), so they come back with it, and callers that skip data skip them.
     */
    public static List<ItemStack> items(Ingredient ingredient) {
        if (ingredient.getCustomIngredient() instanceof DataComponentIngredient data) {
            return data.items().map(item -> {
                ItemStack stack = new ItemStack(item);
                stack.applyComponents(data.components());
                return stack;
            }).toList();
        }
        return ingredient.items().map(ItemStack::new).toList();
    }

    /**
     * 1.21.1 {@code stack.getBurnTime(RecipeType.SMELTING)}: ticks it burns in a furnace, 0 if it is no fuel. 26.3
     * keeps burn times as data the furnace resolves with its loot context, so one is made here for a furnace.
     */
    public static int furnaceBurnTime(ServerLevel level, ItemStack stack) {
        CookingFuel fuel = stack.get(DataComponents.COOKING_FUEL);
        if (fuel == null) return 0;
        if (fuel.burnTime() instanceof ResolvableInt.Constant constant) return constant.value();
        FurnaceBlockEntity furnace = new FurnaceBlockEntity(BlockPos.ZERO, Blocks.FURNACE.defaultBlockState());
        LootParams params = new LootParams.Builder(level)
                .withParameter(LootContextParams.BLOCK_STATE, furnace.getBlockState())
                .withParameter(LootContextParams.BLOCK_ENTITY, furnace)
                .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(BlockPos.ZERO))
                .withParameter(LootContextParams.CONTAINER, furnace)
                .withOptionalParameter(NeoForgeLootContextParams.QUERIED_STACK, stack)
                .create(LootContextParamSets.CONTAINER_PROCESS);
        LootContext context = new LootContext.Builder(params).create(Optional.empty());
        return fuel.burnTime().get(context, 0);
    }
}
