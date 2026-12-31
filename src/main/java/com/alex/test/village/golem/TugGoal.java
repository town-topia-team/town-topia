package com.alex.test.village.golem;

import com.alex.test.village.VillageManager;
import com.alex.test.village.golem.day.TugOfWar;
import com.alex.test.village.golem.walk.GolemNavigation;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;

/** An iron golem on its end of the rope: walks there, turns round, and goes where the rope goes. Its moves are begun by the {@link TugOfWar} itself. */
public final class TugGoal extends Goal {

    private static final double SHUFFLE = 0.07;

    private final IronGolem golem;
    private final VillageGolem own;
    @Nullable private TugOfWar game;
    private boolean there;
    private int ticks;

    TugGoal(IronGolem golem, VillageGolem own) {
        this.golem = golem;
        this.own = own;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    /** One that can be asked: well, at peace, not indoors, nobody on its shoulder. A flower it is picking it may finish first, a trunk it carries not. */
    public static boolean isFit(IronGolem golem, VillageGolem own) {
        return golem.level() instanceof ServerLevel level && isCalm(golem) && own.move() != GolemMove.LOG_CARRY && !own.staysPut() && golem.getScale() == 1
                && !own.isStillIndoors(level) && GolemNavigation.onTheMap(golem) != null;
    }

    private static boolean isCalm(IronGolem golem) {
        return golem.isAlive() && golem.getTarget() == null && golem.hurtTime == 0 && !golem.isLeashed() && !golem.isPassenger() && !golem.isVehicle()
                && !golem.isInWater() && !SculptorBalance.shouldGoHome(golem.getHealth(), golem.getMaxHealth(), false);
    }

    @Override
    public boolean canUse() {
        game = TugOfWar.of(golem);
        return game != null && !game.isOver() && own.move() == null && isFit(golem, own);
    }

    @Override
    public boolean canContinueToUse() {
        if (game == null || game.isOver() || !isCalm(golem)) return false;
        VillageManager village = own.village();
        return village != null && !((golem.tickCount + golem.getId()) % 10 == 0 && GuardAlertSystem.isVillageAlarmed(village, (ServerLevel) golem.level()));
    }

    @Override
    public void start() {
        there = false;
        ticks = 0;
        walk();
    }

    private void walk() {
        GolemNavigation map = GolemNavigation.onTheMap(golem);
        if (map == null || !map.walkTo(game.golemSpot(), own.pace())) game.golemLeaves("has no way there");
    }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void tick() {
        ticks++;
        Vec3 spot = game.golemSpot();
        double dx = spot.x - golem.getX(), dz = spot.z - golem.getZ(), off = Math.sqrt(dx * dx + dz * dz);
        if (!there) {
            game.golemIsThere(false);
            if (off < 0.15 && Math.abs(golem.getY() - spot.y) < 0.6 && golem.onGround()) there = true;
            else {
                if (!GolemVisitGoal.lastSteps(golem, spot, own.pace()) && golem.getNavigation().isDone() && ticks % 20 == 0) walk();
                return;
            }
        }
        golem.getNavigation().stop();
        golem.setDeltaMovement(0, golem.getDeltaMovement().y, 0);
        golem.setYRot(Mth.approachDegrees(golem.getYRot(), game.golemYaw(), 10));
        golem.yBodyRot = golem.yHeadRot = golem.getYRot();
        if (off > 0.005 && golem.onGround()) {
            double share = Math.min(1, SHUFFLE / off);
            golem.move(MoverType.SELF, new Vec3(dx * share, 0, dz * share));
        }
        game.golemIsThere(Math.abs(Mth.wrapDegrees(golem.getYRot() - game.golemYaw())) < 1);
    }

    @Override
    public void stop() {
        if (!there) golem.getNavigation().stop();
        if (game != null) game.golemLeaves("was called away");
        game = null;
    }
}
