package com.alex.test.village.golem;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * Now and then the golem walks a stretch beside somebody who is on their way: its friend first, or a guard on patrol.
 * It keeps a little behind and to the side, so it is never in the way, and stops where they go indoors.
 */
final class GolemCompanyGoal extends Goal {

    private static final double LOOKS_FOR = 16, BESIDE = 2.6, TOO_FAR = 20;
    private static final int LASTS = 700, WAIT = 1800, STANDS_ABOUT = 100;

    private final IronGolem golem;
    private final VillageGolem own;
    @Nullable private NpcEntity with;
    private int ticks, stood, nextAt;

    GolemCompanyGoal(IronGolem golem, VillageGolem own) {
        this.golem = golem;
        this.own = own;
        nextAt = golem.tickCount + 200 + golem.getRandom().nextInt(WAIT);
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (golem.tickCount < nextAt || !free()) return false;
        nextAt = golem.tickCount + 100;
        VillageManager village = own.village();
        if (village == null) return false;
        double nearest = Double.MAX_VALUE;
        with = null;
        for (NpcEntity npc : golem.level().getEntitiesOfClass(NpcEntity.class, golem.getBoundingBox().inflate(LOOKS_FOR, 4, LOOKS_FOR))) {
            boolean friend = npc.getUUID().equals(own.friend());
            if (!friend && npc.getProfession() != Profession.GUARD || !walks(npc) || !village.contains(npc.blockPosition())) continue;
            double far = golem.distanceToSqr(npc) * (friend ? 0.1 : 1);
            if (far < nearest) {
                nearest = far;
                with = npc;
            }
        }
        return with != null;
    }

    private boolean free() {
        return golem.getTarget() == null && !golem.isLeashed() && !golem.isPassenger() && !golem.isVehicle()
                && !SculptorBalance.shouldGoHome(golem.getHealth(), golem.getMaxHealth(), false);
    }

    private static boolean walks(NpcEntity npc) {
        return npc.isAlive() && !npc.isSleeping() && npc.getDeltaMovement().horizontalDistanceSqr() > 0.0009
                && npc.level().canSeeSky(npc.blockPosition());
    }

    @Override
    public void start() {
        ticks = stood = 0;
    }

    @Override
    public boolean canContinueToUse() {
        VillageManager village = own.village();
        return with != null && with.isAlive() && ticks < LASTS && stood < STANDS_ABOUT && free() && village != null
                && village.contains(with.blockPosition()) && with.level().canSeeSky(with.blockPosition())
                && golem.distanceToSqr(with) < TOO_FAR * TOO_FAR;
    }

    @Override
    public void tick() {
        ticks++;
        golem.getLookControl().setLookAt(with, 20, 20);
        stood = walks(with) ? 0 : stood + 1;
        if (ticks % adjustedTickDelay(10) != 0) return;
        double yaw = Math.toRadians(with.getYRot());
        double side = (golem.getId() & 1) == 0 ? 1 : -1;
        // Beside and half a step behind them, seen the way they walk.
        Vec3 ahead = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw)), right = new Vec3(-ahead.z, 0, ahead.x);
        Vec3 spot = with.position().add(right.scale(side * BESIDE)).add(ahead.scale(-1));
        if (golem.position().distanceToSqr(spot) < 1.2) return;
        if (!com.alex.test.village.golem.walk.GolemNavigation.isOnTheMap(golem)) com.alex.test.village.VanillaNavCount.note(com.alex.test.village.VanillaNavCount.Site.GOLEM, golem);
        if (!golem.getNavigation().moveTo(spot.x, spot.y, spot.z, own.pace())
                && golem.distanceToSqr(with) > 16) golem.getNavigation().moveTo(with, own.pace());
    }

    @Override
    public void stop() {
        with = null;
        nextAt = golem.tickCount + WAIT + golem.getRandom().nextInt(WAIT);
        golem.getNavigation().stop();
    }
}
