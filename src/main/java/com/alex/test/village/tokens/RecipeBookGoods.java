package com.alex.test.village.tokens;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * Which stack the recipe book takes from a player's inventory for a crafting slot. Vanilla only
 * takes stacks identical to a plain item, so village goods counted towards a recipe (it showed as
 * craftable) but were never moved into the grid.
 */
public final class RecipeBookGoods {
    private static final int NOT_FOUND = -1;

    private RecipeBookGoods() {}

    /**
     * The inventory slot to take from, or -1 for none.
     *
     * @param plainSlot what vanilla found: a stack of the plain item, or -1
     * @param inSlot    what the crafting slot already holds. Vanilla tops that stack up without
     *                  comparing data, so only an identical stack may join it: otherwise a player's
     *                  own items would become the village's, or the other way round.
     * @param wanted    how many the crafting slot still needs
     */
    public static int findSlot(Inventory inventory, ItemStack item, int plainSlot, ItemStack inSlot, int wanted) {
        if (!inSlot.isEmpty()) {
            if (!VillageTokenBinding.isBound(inSlot)) return plainSlot;
            return firstSlotLike(inventory, inSlot);
        }
        // The player's own items first, as long as they fill the slot.
        int best = plainSlot;
        int bestCount = plainSlot == NOT_FOUND ? 0 : countLike(inventory, inventory.getItem(plainSlot));
        for (int i = 0; i < inventory.getNonEquipmentItems().size() && bestCount < wanted; i++) {
            ItemStack stack = inventory.getNonEquipmentItems().get(i);
            if (!stack.is(item.getItem()) || !VillageTokenBinding.isBound(stack) || !usable(stack)) continue;
            int count = countLike(inventory, stack);
            if (count > bestCount) {
                best = i;
                bestCount = count;
            }
        }
        return best;
    }

    /** The stacks the recipe book counts: see StackedContents.accountSimpleStack. */
    private static boolean usable(ItemStack stack) {
        return !stack.isEmpty() && !stack.isDamaged() && !stack.isEnchanted() && !stack.has(DataComponents.CUSTOM_NAME);
    }

    private static int firstSlotLike(Inventory inventory, ItemStack sample) {
        for (int i = 0; i < inventory.getNonEquipmentItems().size(); i++) {
            ItemStack stack = inventory.getNonEquipmentItems().get(i);
            if (usable(stack) && ItemStack.isSameItemSameComponents(stack, sample)) return i;
        }
        return NOT_FOUND;
    }

    private static int countLike(Inventory inventory, ItemStack sample) {
        int count = 0;
        for (ItemStack stack : inventory.getNonEquipmentItems())
            if (usable(stack) && ItemStack.isSameItemSameComponents(stack, sample)) count += stack.getCount();
        return count;
    }
}
