package com.alex.test.village.villagers.rancher;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.RanchBuilding;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.Animal;

/**
 * A pen's animal killed by a Butcher: a "culled" line in that pen's recent happenings (Ranch window
 * round 7). The butcher says so once the kill is sure ({@code ButcherActivity}). The pen is the one the
 * animal was seen in within the last 5 minutes ({@link RanchBuilding#isMember}), which still holds
 * on its walk to the Butchery.
 */
public final class RanchButcherKills {

    /** How far from the dead animal its village's bell may be. */
    private static final int VILLAGE_REACH = 160;

    private RanchButcherKills() {}

    public static void note(ServerLevel level, NpcEntity butcher, Animal animal) {
        VillageManager village = VillageManagerRegistry.get(level.getServer())
                .findNearestVillage(level, animal.blockPosition(), VILLAGE_REACH);
        if (village == null) return;
        long now = level.getGameTime();
        for (Building building : village.getBuildings()) {
            if (!(building instanceof RanchBuilding ranch) || !ranch.isValid() || !ranch.isMember(animal.getUUID(), now)) continue;
            VillagerModel model = village.getModel(butcher.getNpcId());
            String who = model != null ? VillageManager.displayName(model) : butcher.getName().getString();
            RanchHappenings.note(ranch, RanchHappenings.Kind.BUTCHER_TOOK, who, animal.getType(), 0, now);
            return;
        }
    }
}
