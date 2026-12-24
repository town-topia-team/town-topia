package com.alex.test.mixin;

import com.alex.test.village.tokens.RecipeBookGoods;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.Holder;
import net.minecraft.recipebook.ServerPlaceRecipe;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerPlaceRecipe.class)
public abstract class ServerPlaceRecipeMixin {

    /**
     * Clicking a recipe in the recipe book also moves village goods into the grid, not only plain items.
     *
     * <p>1.21.11: the search is {@code findSlotMatchingCraftingIngredient(item, inSlot)} and takes the first stack of
     * the item whatever data it carries (1.21.1's {@code findSlotMatchingUnusedItem} only took plain stacks). The
     * order {@link RecipeBookGoods} keeps, the player's own items first, is built on the plain answer, so the
     * search is asked for a stack like a plain one, which is what 1.21.1 looked for. Only when that finds neither
     * plain items nor village goods does 1.21.11's own answer count: it also takes stacks that carry other data, such
     * as a filled shulker box for the dyeing recipes, which 1.21.1's recipe book did not have.
     */
    // Tried in game on 12-24 (but the shulker box): with plain and village items of one ingredient in the inventory, the recipe book takes
    // the plain ones first, a grid slot begun with village goods is only topped up with the same goods, and a
    // filled shulker box still goes into the grid for a dyeing recipe.
    @WrapOperation(method = "moveItemToGrid", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Inventory;findSlotMatchingCraftingIngredient(Lnet/minecraft/core/Holder;Lnet/minecraft/world/item/ItemStack;)I"))
    private int dynamicvillages$takeVillageGoods(Inventory inventory, Holder<Item> item, ItemStack inSlot,
                                                 Operation<Integer> original, @Local(argsOnly = true) int wanted) {
        ItemStack plain = new ItemStack(item);
        int slot = RecipeBookGoods.findSlot(inventory, plain, original.call(inventory, item, plain), inSlot, wanted);
        return slot != -1 ? slot : original.call(inventory, item, inSlot);
    }
}
