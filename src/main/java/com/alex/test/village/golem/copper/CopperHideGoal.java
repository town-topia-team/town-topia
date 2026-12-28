package com.alex.test.village.golem.copper;

import com.alex.test.village.VillageManager;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.golem.SmallGolemOutdoorsGoal;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;

import javax.annotation.Nullable;
import java.util.EnumSet;

/** It never fights. In an alarm it runs into the nearest storage room and makes itself small there until all is quiet. */
public final class CopperHideGoal extends Goal {

    private static final int LOOKS_EVERY = 10, RUNS_AT_MOST = 600, PATH_EVERY = 20, STAYS_ON = 60;
    private static final double RUN = 1.4;

    private final CopperGolemEntity golem;
    @Nullable private BlockPos refuge;
    private int ticks, quiet;
    private boolean cowers;

    public CopperHideGoal(CopperGolemEntity golem) {
        this.golem = golem;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    private boolean isAlarm() {
        VillageManager village = golem.village();
        return village != null && golem.level() instanceof ServerLevel level && GuardAlertSystem.isVillageAlarmed(village, level);
    }

    @Override
    public boolean canUse() {
        return (golem.tickCount + golem.getId()) % LOOKS_EVERY == 0 && !golem.isLeashed() && !golem.isPassenger() && isAlarm();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        ticks = quiet = 0;
        cowers = false;
        refuge = nearestRoom();
        if (golem.move() != CopperMove.NONE) golem.play(CopperMove.NONE);
        SmallGolemOutdoorsGoal.openDoors(golem, true);
    }

    /** Two tiles in from the door of the nearest storage. */
    @Nullable
    private BlockPos nearestRoom() {
        BlockPos best = null;
        for (Building building : golem.village().getBuildings()) {
            if (!(building instanceof StorageBuilding) || !building.isValid()) continue;
            BlockPos in = building.getDoorPos().relative(building.getInteriorDirection(), 2);
            if (!building.isInRoom(in)) in = building.getDoorPos().relative(building.getInteriorDirection());
            if (golem.level().isLoaded(in) && (best == null || in.distSqr(golem.blockPosition()) < best.distSqr(golem.blockPosition()))) best = in;
        }
        return best;
    }

    @Override
    public boolean canContinueToUse() {
        return quiet < STAYS_ON && !golem.isLeashed() && !golem.isPassenger();
    }

    @Override
    public void tick() {
        ticks++;
        if (ticks % LOOKS_EVERY == 0) quiet = isAlarm() ? 0 : quiet + LOOKS_EVERY;
        if (cowers) {
            golem.getNavigation().stop();
            return;
        }
        boolean there = refuge == null || golem.blockPosition().distManhattan(refuge) <= 1;
        // No way there: small and still on the spot is better than running against a wall.
        if (there || ticks > RUNS_AT_MOST) {
            golem.getNavigation().stop();
            golem.play(CopperMove.COWER);
            cowers = true;
        } else if (ticks % PATH_EVERY == 1) golem.getNavigation().moveTo(golem.getNavigation().createPath(refuge, 0), RUN);
    }

    @Override
    public void stop() {
        if (golem.move() == CopperMove.COWER) golem.play(CopperMove.NONE);
        golem.getNavigation().stop();
        SmallGolemOutdoorsGoal.openDoors(golem, false);
    }
}
