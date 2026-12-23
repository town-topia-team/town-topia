package com.alex.test.mixin;

import com.alex.test.village.tokens.RecipeBookGoods;
import net.minecraft.recipebook.ServerPlaceRecipe;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(ServerPlaceRecipe.class)
public abstract class ServerPlaceRecipeMixin {

    @Shadow protected Inventory inventory;

    /**
     * Clicking a recipe in the recipe book also moves village goods into the grid, not only plain items. Changes the
     * slot Minecraft has just looked up; 1.20.1 moves one piece at a time (1.21 as many as the slot still needs).
     */
    @ModifyVariable(method = "moveItemToGrid", at = @At("STORE"), ordinal = 0)
    private int dynamicvillages$takeVillageGoods(int plainSlot, Slot slot, ItemStack item) {
        return RecipeBookGoods.findSlot(inventory, item, plainSlot, slot.getItem(), 1);
    }
}
