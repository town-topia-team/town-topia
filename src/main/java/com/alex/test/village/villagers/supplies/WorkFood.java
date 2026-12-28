package com.alex.test.village.villagers.supplies;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.tokens.VillageItemOwnership;
import com.alex.test.village.villagers.cook.behavior.CookActivity;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.rancher.RancherFeedReserve;
import net.minecraft.world.item.ItemStack;

/**
 * Food a villager carries for its work and not as its lunch: a rancher's carrots for the pigs
 * ({@link RancherFeedReserve}), a cook's ingredients for the dishes on its list
 * ({@link CookActivity#heldForCooking}). Not counted toward the food reserve, and not eaten while
 * the pack holds other food.
 */
public final class WorkFood {

    private WorkFood() {}

    /** Units of each pack slot that are for the work, slot by slot in pack order. */
    public static int[] heldBack(NpcEntity npc) {
        return npc.getProfession() == Profession.COOK ? CookActivity.heldForCooking(npc) : RancherFeedReserve.heldBack(npc);
    }

    /**
     * {@link #heldBack} for a meal: while the pack holds other food the villager may eat. With
     * nothing else to hand it eats it after all; going hungry with food in the pocket helps nobody.
     */
    public static int[] heldBackAtMeals(NpcEntity npc) {
        int[] aside = heldBack(npc);
        InventoryManager inv = npc.getInventory();
        for (int slot = 0; slot < aside.length; slot++) {
            ItemStack stack = inv.getSlot(slot);
            if (stack.getCount() > aside[slot] && inv.mayUse(stack)
                    && VillageItemOwnership.villagerFood(stack, npc) != null) return aside;
        }
        return new int[aside.length];
    }
}
