package com.alex.test.village.golem;

import com.alex.test.village.VillageManager;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.GolemWorkshopBuilding;
import com.alex.test.village.building.StorageBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * Out of the Golem Workshop by its door, after waking or being mended in there, and out of the storage after an alarm. Only then and on its way in does it open
 * doors: on its strolls every closed door stays closed to it, or it would stand about in people's bedrooms.
 */
public final class SmallGolemOutdoorsGoal extends Goal {

    private static final int LOOKS_EVERY = 40, GIVES_UP = 600;

    private final PathfinderMob golem;
    private final SmallGolem own;
    @Nullable private BlockPos outside;
    private int ticks;

    SmallGolemOutdoorsGoal(PathfinderMob golem, SmallGolem own) {
        this.golem = golem;
        this.own = own;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    public static void openDoors(PathfinderMob golem, boolean may) {
        if (golem.getNavigation() instanceof GroundPathNavigation walk) walk.setCanOpenDoors(may);
    }

    @Override
    public boolean canUse() {
        if ((golem.tickCount + golem.getId()) % LOOKS_EVERY != 0 || own.mendPlace() != null || own.isWaking() || own.isOnAnErrand() || golem.isLeashed()) return false;
        VillageManager village = own.village();
        if (village == null) return false;
        outside = null;
        for (Building building : village.getBuildings()) {
            if ((building instanceof GolemWorkshopBuilding workshop && !workshop.isYard() || building instanceof StorageBuilding) && building.isInRoom(golem.blockPosition()))
                outside = building.getDoorPos().relative(building.getInteriorDirection(), -2);
        }
        return outside != null;
    }

    @Override
    public void start() {
        ticks = 0;
        openDoors(golem, true);
    }

    @Override
    public boolean canContinueToUse() {
        return ticks < GIVES_UP && own.mendPlace() == null && !own.isOnAnErrand() && !golem.isLeashed() && golem.blockPosition().distManhattan(outside) > 1;
    }

    @Override
    public void tick() {
        if (ticks++ % 10 == 0) golem.getNavigation().moveTo(outside.getX() + 0.5, outside.getY(), outside.getZ() + 0.5, SculptorBalance.TOWN_PACE);
    }

    @Override
    public void stop() {
        golem.getNavigation().stop();
        openDoors(golem, false);
    }
}
