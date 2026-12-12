package com.alex.test.mixin;

import com.alex.test.village.tokens.RecipeBookGoods;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.recipebook.ServerPlaceRecipe;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerPlaceRecipe.class)
public abstract class ServerPlaceRecipeMixin {

    /** Clicking a recipe in the recipe book also moves village goods into the grid, not only plain items. */
    @WrapOperation(method = "moveItemToGrid", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Inventory;findSlotMatchingUnusedItem(Lnet/minecraft/world/item/ItemStack;)I"))
    private int dynamicvillages$takeVillageGoods(Inventory inventory, ItemStack item, Operation<Integer> original,
                                                 @Local(argsOnly = true) Slot slot, @Local(argsOnly = true) int wanted) {
        return RecipeBookGoods.findSlot(inventory, item, original.call(inventory, item), slot.getItem(), wanted);
    }
}
