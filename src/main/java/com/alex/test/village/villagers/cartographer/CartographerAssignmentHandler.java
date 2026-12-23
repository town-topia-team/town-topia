package com.alex.test.village.villagers.cartographer;

import com.alex.test.ModItems;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.world.item.ItemStack;

/** Handles assignment into the Cartographer profession. */
public final class CartographerAssignmentHandler {

    private CartographerAssignmentHandler() {}

    public static boolean isCartographerToken(ItemStack stack) {
        return CartographerSwitch.ON && stack.is(ModItems.CARTOGRAPHER_TOKEN.get());
    }

    /** Jobless to Cartographer. No starter tool: his pen and spyglass are only drawn. */
    public static boolean assignFirstTime(NpcEntity villager) {
        if (!CartographerSwitch.ON || villager.getProfession() != Profession.NONE) return false;
        villager.setProfession(Profession.CARTOGRAPHER);
        return villager.getProfession() == Profession.CARTOGRAPHER;
    }
}
