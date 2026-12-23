package com.alex.test.village.villagers.relichunter;

import com.alex.test.ModItems;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Handles assignment into the Relic Hunter profession. */
public final class RelicHunterAssignmentHandler {

    private RelicHunterAssignmentHandler() {}

    public static boolean isRelicHunterToken(ItemStack stack) {
        return stack.is(ModItems.RELIC_HUNTER_TOKEN.get());
    }

    /** Jobless to Relic Hunter, with a starter brush; the Blacksmith makes the next ones. */
    public static boolean assignFirstTime(NpcEntity villager) {
        if (villager.getProfession() != Profession.NONE) return false;
        if (!villager.getInventory().addItem(com.alex.test.village.tokens.VillageItemOwnership.issue(
                new ItemStack(Items.BRUSH), villager))) return false;
        villager.setProfession(Profession.RELIC_HUNTER);
        return villager.getProfession() == Profession.RELIC_HUNTER;
    }
}
