package com.alex.test.village.golem;

import com.alex.test.village.VillageManager;
import com.alex.test.village.brain.StandClaims;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import com.alex.test.village.raid.WideMapWalk;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * A badly hurt snow golem or copper golem (or one gone green) goes to the Golem Workshop and holds still there until
 * the Sculptor has seen to it. Like the iron one it only sets out when the village has somebody who mends, and leaves when nobody comes.
 */
final class SmallGolemMendGoal extends Goal {

    private static final int LOOKS_EVERY = 20, RETRY = 600, WALK_TICKS = 1200, PATIENCE = 4800, GAVE_UP = 6000, STILL_AT_IT = 400;
    private static final double PACE = 1.15, THERE = 0.25, NEAR = 8;
    private static final float TURN = 12F, FIT_FOR_A_RAID = 0.5F;

    private final AbstractGolem golem;
    private final SmallGolem own;
    @Nullable private MendPlace place;
    private int ticks, nextAt;
    private final WideMapWalk wide;
    private float before;
    private boolean there, over, called;

    SmallGolemMendGoal(AbstractGolem golem, SmallGolem own) {
        this.golem = golem;
        this.own = own;
        this.wide = new WideMapWalk(golem, own::village);
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        called = own.isCalled();
        if (golem.tickCount < nextAt && !called || (golem.tickCount + golem.getId()) % LOOKS_EVERY != 0 || golem.isPassenger() || golem.isLeashed()
                || !(golem.level() instanceof ServerLevel level)) return false;
        if (own.isWhole()) {
            own.callHome(false);
            return false;
        }
        if (!called && !own.needsCare() || isCornered()) return false;
        VillageManager village = own.village();
        if (village == null) return false;
        place = MendPlace.find(level, village, golem);
        if (place == null) {
            nextAt = golem.tickCount + RETRY;
            own.callHome(false);
        }
        return place != null;
    }

    private boolean isCornered() {
        LivingEntity target = golem.getTarget();
        return target != null && target.isAlive() && golem.distanceToSqr(target) < 3.5 * 3.5 && golem.tickCount - golem.getLastHurtByMobTimestamp() < 60;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        own.callHome(false);
        own.setMendPlace(place, false);
        SmallGolemOutdoorsGoal.openDoors(golem, true);
        wide.drop();
        ticks = 0;
        there = over = false;
    }

    @Override
    public boolean canContinueToUse() {
        return !over && golem.isAlive() && !golem.isLeashed() && !golem.isPassenger() && !isCornered();
    }

    @Override
    public void tick() {
        ServerLevel level = (ServerLevel) golem.level();
        ticks++;
        StandClaims.claim(level, place.seat(), golem.getUUID());
        if (!there) {
            walk(level);
            return;
        }
        hold();
        float health = golem.getHealth(), most = golem.getMaxHealth(), now = own.condition();
        if (now > before) ticks = 0;
        before = now;
        VillageManager village = own.village();
        boolean fit = own.isWhole() || !called && own.isFitAgain() && ticks > STILL_AT_IT;
        boolean needed = health >= most * FIT_FOR_A_RAID && village != null && GuardAlertSystem.isVillageAlarmed(village, level);
        if (fit) own.playMended();
        else if (!needed && ticks > PATIENCE) nextAt = golem.tickCount + GAVE_UP;
        over = fit || needed || ticks > PATIENCE;
    }

    private void walk(ServerLevel level) {
        Vec3 to = place.middle();
        double far = to.subtract(golem.position()).horizontalDistance();
        VillageManager village = own.village();
        if (ticks > WALK_TICKS || ticks % 40 == 0 && village != null && place.isBuiltOver(level, village)) {
            nextAt = golem.tickCount + RETRY;
            over = true;
            return;
        }
        if (far < THERE && Math.abs(golem.getY() - to.y) < 0.6) {
            golem.getNavigation().stop();
            there = true;
            ticks = 0;
            before = own.condition();
            own.setMendPlace(place, true);
            own.playSettled();
        } else if (far < 1.2) golem.getMoveControl().setWantedPosition(to.x, to.y, to.z, 0.7);
        else if (far > NEAR && !com.alex.test.village.golem.walk.GolemNavigation.isOnTheMap(golem) && wide.tick(place.seat(), PACE, WideMapWalk.Goal.PLACE)) return;     // Minecraft's own path sees 16 blocks far
        else if (ticks % 20 == 1) {
            // Onto the very tile: by itself Minecraft is content with the one beside it.
            golem.getNavigation().moveTo(golem.getNavigation().createPath(place.seat(), 0), PACE);
        }
    }

    private void hold() {
        golem.getNavigation().stop();
        float yaw = Mth.approachDegrees(golem.getYRot(), place.front().toYRot(), TURN);
        golem.setYRot(yaw);
        golem.setYBodyRot(yaw);
        golem.setYHeadRot(yaw);
    }

    @Override
    public void stop() {
        own.stopSettled();
        if (golem.level() instanceof ServerLevel level && place != null) StandClaims.release(level, place.seat(), golem.getUUID());
        own.setMendPlace(null, false);
        SmallGolemOutdoorsGoal.openDoors(golem, false);
        wide.drop();
        golem.getNavigation().stop();
        place = null;
        // Cut short by a fight: not at once again.
        nextAt = Math.max(nextAt, golem.tickCount + 100);
    }
}
