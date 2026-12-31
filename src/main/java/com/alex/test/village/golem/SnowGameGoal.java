package com.alex.test.village.golem;

import com.alex.test.village.VillageManager;
import com.alex.test.village.golem.day.SnowballContest;
import com.alex.test.village.golem.walk.GolemNavigation;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;

/** A snow golem at a snowball contest: walks to the line, stands there and looks where its next ball goes. The {@link SnowballContest} itself makes it throw. */
public final class SnowGameGoal extends Goal {

    private static final int NO_WAY_FOR = 400;
    private static final double THERE = 0.1, NEAR = 1.2, SHUFFLE = 0.07;

    private final SnowGolem golem;
    private final VillageSnowGolem own;
    @Nullable private SnowballContest game;
    private boolean there;
    private int noWay;

    SnowGameGoal(SnowGolem golem, VillageSnowGolem own) {
        this.golem = golem;
        this.own = own;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    /** One that can be asked: well, at peace, not being mended or on its way to be, not shut in. */
    public static boolean isFit(SnowGolem golem, VillageSnowGolem own) {
        return golem.level() instanceof ServerLevel && VillageSnowGolem.isOurs(golem) && isCalm(golem, own) && !own.needsCare() && own.move() != SnowMove.WAKE && own.move() != SnowMove.MENDED
                && GolemNavigation.onTheMap(golem) != null && golem.level().canSeeSky(golem.blockPosition());
    }

    private static boolean isCalm(SnowGolem golem, VillageSnowGolem own) {
        return golem.isAlive() && golem.getTarget() == null && golem.hurtTime == 0 && !golem.isLeashed() && !golem.isPassenger() && !golem.isInWater()
                && own.mendPlace() == null && !own.isCalled();
    }

    @Override
    public boolean canUse() {
        game = SnowballContest.of(golem);
        return game != null && !game.isOver() && isFit(golem, own);
    }

    @Override
    public boolean canContinueToUse() {
        if (game == null || game.isOver() || !isCalm(golem, own)) return false;
        VillageManager village = own.village();
        return village != null && !((golem.tickCount + golem.getId()) % 10 == 0 && GuardAlertSystem.isVillageAlarmed(village, (ServerLevel) golem.level()));
    }

    @Override
    public void start() {
        there = false;
        noWay = 0;
    }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void tick() {
        BlockPos tile = game.golemTile();
        Vec3 spot = Vec3.atBottomCenterOf(tile);
        double far = Math.hypot(spot.x - golem.getX(), spot.z - golem.getZ());
        if (!there) {
            game.golemIsThere(false);
            // The last block it glides: steered so close to a spot it goes round and round it.
            if (far < NEAR && Math.abs(golem.getY() - spot.y) < 0.1 && golem.onGround()) there = true;
            else if (!golem.getNavigation().isDone()) noWay = 0;
            // One closed way is no reason: its walk shuts a goal for a while when somebody only stood in the way.
            else if (++noWay % 20 == 1 && !golem.getNavigation().moveTo(golem.getNavigation().createPath(tile, 0), SculptorBalance.TOWN_PACE) && noWay > NO_WAY_FOR) game.golemLeaves("has no way there");
            return;
        }
        golem.getNavigation().stop();
        Vec3 to = game.golemLooksAt();
        float want = (float) (Mth.atan2(to.z - golem.getZ(), to.x - golem.getX()) * Mth.RAD_TO_DEG) - 90, yaw = Mth.approachDegrees(golem.getYRot(), want, 12);
        golem.setYRot(yaw);
        golem.setYBodyRot(yaw);
        golem.setYHeadRot(yaw);
        game.golemIsThere(far < THERE && Math.abs(Mth.wrapDegrees(want - yaw)) < 2);
        // Pushed off by somebody: back to its place.
        golem.setDeltaMovement(0, golem.getDeltaMovement().y, 0);
        if (far > 1.5) there = false;
        else if (far > 0.02 && golem.onGround()) {
            double share = Math.min(1, SHUFFLE / far);
            golem.move(MoverType.SELF, new Vec3((spot.x - golem.getX()) * share, 0, (spot.z - golem.getZ()) * share));
        }
    }

    @Override
    public void stop() {
        golem.getNavigation().stop();
        if (game != null) game.golemLeaves("was called away");
        game = null;
    }
}
