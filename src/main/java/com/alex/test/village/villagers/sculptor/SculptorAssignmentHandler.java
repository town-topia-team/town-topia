package com.alex.test.village.villagers.sculptor;

import com.alex.test.ModItems;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.GolemWorkshopBuilding;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.world.item.ItemStack;

/** Handles assignment into the Golem Sculptor profession. */
public final class SculptorAssignmentHandler {

    private SculptorAssignmentHandler() {}

    public static boolean isSculptorToken(ItemStack stack) {
        return stack.is(ModItems.SCULPTOR_TOKEN.get());
    }

    /** Whether the village has a finished workshop. Asked before the token is used, so it is never spent for nothing. */
    public static boolean hasWorkshop(VillageManager village) {
        for (Building building : village.getBuildings()) {
            if (building instanceof GolemWorkshopBuilding && building.isValid()) return true;
        }
        return false;
    }

    /** Jobless to Golem Sculptor. No starter tool: hammer and chisel are only drawn. */
    public static boolean assignFirstTime(NpcEntity villager) {
        if (villager.getProfession() != Profession.NONE) return false;
        villager.setProfession(Profession.SCULPTOR);
        return villager.getProfession() == Profession.SCULPTOR;
    }
}
