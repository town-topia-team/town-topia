package com.alex.test.village.golem.workshop;

import com.alex.test.village.VillageManager;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.GolemWorkshopBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;

/** Finds a village's golem workshops. */
public final class GolemWorkshops {

    private GolemWorkshops() {}

    /** Whether this block stands on the floor of a finished workshop of the village: only there golems are built. */
    public static boolean isInOne(VillageManager village, BlockPos base) {
        for (Building building : village.getBuildings()) if (building instanceof GolemWorkshopBuilding one && one.isValid() && one.holds(base)) return true;
        return false;
    }

    /** The village's finished workshops, whose chunks are loaded; empty when it has none. */
    public static List<GolemWorkshop> of(VillageManager village) {
        List<GolemWorkshop> found = new ArrayList<>();
        ServerLevel level = village.getLevel();
        if (level == null) return found;
        for (Building building : village.getBuildings()) {
            if (!(building instanceof GolemWorkshopBuilding one)) continue;
            GolemWorkshop workshop = one.workshop();
            if (workshop != null && level.isLoaded(workshop.plinth()) && level.isLoaded(workshop.frame())) found.add(workshop);
        }
        return found;
    }
}
