package com.alex.test.village.golem;

import com.alex.test.village.VillageManager;
import com.alex.test.village.VanillaNavCount;
import com.alex.test.village.brain.StandClaims;
import com.alex.test.village.golem.upgrade.GolemFitting;
import com.alex.test.village.golem.walk.GolemNavigation;
import com.alex.test.village.raid.WideMapWalk;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * A badly hurt golem goes home to be mended: it limps to the Golem Workshop, sits down there ({@link MendPlace}) and
 * stays until it is fit again. The Sculptor does the mending. It only sets out when the village has one, gets up when
 * nobody has mended it for a while, and fights when an enemy catches up with it: it never waits for something that
 * does not come.
 *
 * <p>For an upgrade ({@link GolemFitting}) it goes the same way, only it stands there instead of sitting down.
 */
final class GolemMendGoal extends Goal {

    private enum Step { WALK, DOOR, SEAT, SETTLE, SIT, STAND, RISE }

    private static final int LOOKS_EVERY = 20, RETRY = 600, ASKED_RETRY = 200, AFTER_A_FIGHT = 200;
    private static final int WALK_TICKS = 2400, SETTLE_TICKS = 60;
    /** Nobody mended it for this long: it gets up and tries again much later. */
    private static final int PATIENCE = 4800, GAVE_UP = 6000;
    /** Being mended it stays for the rest, not only until it is just fit. */
    private static final int STILL_AT_IT = 400;
    /** In a raid it gets up from this share of its health. */
    private static final float FIT_FOR_A_RAID = 0.5F;
    private static final double FLEES_AT = 1.1, SHUFFLE = 0.04;
    private static final float TURN = 6F;

    private final IronGolem golem;
    private final VillageGolem own;
    private final WideMapWalk wide;
    private Step step = Step.WALK;
    @Nullable private MendPlace place;
    @Nullable private GolemDoorCrossing crossing;
    private int ticks, nextAt, askedAgainAt, nearerAt;
    private double nearest;
    private float healthBefore;
    /** The player called it: then it waits for all of its health. */
    private boolean asked;
    /** It comes for new parts, not to be mended. */
    @Nullable private GolemFitting fitting;
    private boolean over;
    /** Its friend has been asked over; once is enough for one sitting. */
    private boolean friendCame;

    GolemMendGoal(IronGolem golem, VillageGolem own) {
        this.golem = golem;
        this.own = own;
        this.wide = new WideMapWalk(golem, own::village);
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        GolemFitting wanted = own.wantedAt();
        if (wanted != null && wanted.stage() == GolemFitting.Stage.PREPARE && !golem.isPassenger() && !golem.isLeashed() && golem.getTarget() == null) {
            fitting = wanted;
            place = wanted.place();
            asked = false;
            return true;
        }
        fitting = null;
        asked = own.wishes(VillageGolem.Wish.MEND);
        if (asked && golem.getHealth() >= golem.getMaxHealth()) {
            own.wish(VillageGolem.Wish.NONE);
            asked = false;
        }
        if (golem.tickCount < (asked ? askedAgainAt : nextAt) || golem.isPassenger() || golem.isLeashed() || !(golem.level() instanceof ServerLevel level)) return false;
        nextAt = golem.tickCount + LOOKS_EVERY;
        if (!asked && !SculptorBalance.shouldGoHome(golem.getHealth(), golem.getMaxHealth(), golem.getTarget() != null)) return false;
        if (isCornered()) return false;
        VillageManager village = own.village();
        if (village == null) return false;
        own.isStillIndoors(level);                                    // forgets a room it is not in any more
        place = MendPlace.find(level, village, golem);
        if (place == null) {
            nextAt = golem.tickCount + RETRY;
            askedAgainAt = golem.tickCount + ASKED_RETRY;
        }
        return place != null;
    }

    /** Somebody is on it: turning its back now would only get it killed. */
    private boolean isCornered() {
        LivingEntity target = golem.getTarget();
        return target != null && target.isAlive() && golem.distanceToSqr(target) < 3.5 * 3.5 && golem.tickCount - golem.getLastHurtByMobTimestamp() < 60;
    }

    @Override
    public void start() {
        if (fitting == null) own.wish(VillageGolem.Wish.NONE);
        own.setMendPlace(place);
        crossing = null;
        over = false;
        friendCame = false;
        next(Step.WALK);
    }

    private void next(Step now) {
        step = now;
        ticks = 0;
        nearest = Double.MAX_VALUE;
        nearerAt = 0;
        wide.drop();
        golem.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public boolean isInterruptable() {
        return crossing == null || !crossing.underWay();
    }

    @Override
    public boolean canContinueToUse() {
        if (!golem.isAlive()) return false;
        if (crossing != null && crossing.underWay()) return true;
        if (fitting != null && golem.getTarget() != null) return false;
        if (over || golem.isLeashed() || golem.isPassenger()) return false;
        if (!isCornered()) return true;
        nextAt = golem.tickCount + AFTER_A_FIGHT;
        return false;
    }

    @Override
    public void tick() {
        ServerLevel level = (ServerLevel) golem.level();
        ticks++;
        StandClaims.claim(level, place.seat(), golem.getUUID());
        if (fitting != null && !fitting.holdsGolem() && (crossing == null || !crossing.underWay()) && step != Step.RISE) {
            // Called off, or done: nothing holds it any more.
            if (own.move() == GolemMove.FITTED) own.release();
            next(Step.RISE);
        }
        // A player put a statue where it was going to sit: it looks for another seat.
        if ((step == Step.WALK || step == Step.SEAT) && ticks % 40 == 0 && own.village() != null && place.isBuiltOver(level, own.village())) {
            giveUp(LOOKS_EVERY);
            return;
        }
        switch (step) {
            case WALK -> {
                GolemDoorWay way = place.way();
                if (way == null) next(Step.SEAT);
                else if (walk(way.outside())) {
                    crossing = new GolemDoorCrossing(golem, own, way, true, false);
                    next(Step.DOOR);
                }
            }
            case DOOR -> {
                switch (crossing.tick()) {
                    case DONE -> {
                        crossing = null;
                        next(Step.SEAT);
                    }
                    case FAILED -> giveUp(RETRY);
                    default -> { }
                }
            }
            case SEAT -> {
                if (walk(place.middle())) next(Step.SETTLE);
            }
            case SETTLE -> {
                boolean there = hold(SHUFFLE);
                if ((there || ticks > SETTLE_TICKS) && fitting != null) {
                    own.play(GolemMove.FITTED);
                    next(Step.STAND);
                } else if (there || ticks > SETTLE_TICKS) {
                    own.play(GolemMove.SIT);
                    next(Step.SIT);
                    healthBefore = golem.getHealth();
                }
            }
            case SIT -> sit(level);
            case STAND -> {
                // Four villagers lean against it: their pushes add up faster than it slides back.
                golem.setDeltaMovement(0, golem.getDeltaMovement().y, 0);
                hold(SHUFFLE);
            }
            case RISE -> {
                hold(0);
                if (ticks >= (fitting != null ? GolemMove.FITTED : GolemMove.SIT).back()) {
                    nextAt = golem.tickCount + LOOKS_EVERY;
                    over = true;
                }
            }
        }
    }

    private void sit(ServerLevel level) {
        hold(SHUFFLE);
        if (!friendCame && golem.tickCount % 100 == 0) friendCame = GolemFriendSitActivity.ask(level, golem, place);
        float health = golem.getHealth(), max = golem.getMaxHealth();
        if (health > healthBefore) ticks = 0;                          // mended again
        healthBefore = health;
        boolean fit = health >= max || !asked && health >= max * SculptorBalance.FIT_AGAIN_FROM && ticks > STILL_AT_IT;
        VillageManager village = own.village();
        boolean called = health >= max * FIT_FOR_A_RAID && village != null && GuardAlertSystem.isVillageAlarmed(village, level);
        if (!fit && !called && ticks <= PATIENCE) return;
        int gaveUp = fit || called ? 0 : GAVE_UP;
        own.release();
        next(Step.RISE);
        if (gaveUp > 0) nextAt = golem.tickCount + gaveUp;
    }

    private void giveUp(int wait) {
        nextAt = golem.tickCount + wait;
        over = true;
    }

    /** Walks there: far off on the village's own map for wide bodies, the last stretch on Minecraft's path. True once it is there. */
    private boolean walk(Vec3 to) {
        double dx = to.x - golem.getX(), dz = to.z - golem.getZ(), off = dx * dx + dz * dz;
        if (off < 1.0 && Math.abs(golem.getY() - to.y) < 0.8) return true;
        // It limps: only when it has got no nearer for that long, or one from the far side of the village never arrives.
        if (off < nearest - 1) {
            nearest = off;
            nearerAt = ticks;
        }
        if (ticks - nearerAt > WALK_TICKS) {
            giveUp(RETRY);
            return false;
        }
        double pace = golem.getTarget() != null ? FLEES_AT : own.pace();
        GolemNavigation map = GolemNavigation.onTheMap(golem);
        if (map == null && off > 9 * 9 && wide.tick(BlockPos.containing(to), pace, WideMapWalk.Goal.PLACE)) return false;
        if (map != null || off <= 9 * 9) wide.drop();
        if (GolemVisitGoal.lastSteps(golem, to, pace)) return false;
        if (map != null) {
            if (golem.getNavigation().isDone() && ticks % 20 == 1) map.walkTo(to, pace);
        } else if (golem.getNavigation().isDone() && ticks % 20 == 1) {
            golem.getNavigation().moveTo(golem.getNavigation().createPath(GolemVisitGoal.before(to), 0), pace);
            VanillaNavCount.note(VanillaNavCount.Site.GOLEM, golem);
        }
        return false;
    }

    /** On its seat and turned to the front; pushed off a little, it slides back. */
    private boolean hold(double slide) {
        golem.getNavigation().stop();
        float want = place.front().toYRot(), yaw = Mth.approachDegrees(golem.getYRot(), want, TURN);
        golem.setYRot(yaw);
        golem.setYBodyRot(yaw);
        golem.setYHeadRot(yaw);
        Vec3 seat = place.middle();
        double dx = seat.x - golem.getX(), dz = seat.z - golem.getZ(), off = Math.sqrt(dx * dx + dz * dz);
        if (off > 0.03 && slide > 0 && golem.onGround()) {
            double share = Math.min(1, slide / off);
            golem.move(MoverType.SELF, new Vec3(dx * share, 0, dz * share));
        }
        return off <= 0.08 && Math.abs(Mth.wrapDegrees(yaw - want)) < 1;
    }

    @Override
    public void stop() {
        if (crossing != null) crossing.breakOff();
        crossing = null;
        if (own.move() == GolemMove.SIT || own.move() == GolemMove.FITTED) own.stop();
        fitting = null;
        wide.drop();
        golem.getNavigation().stop();
        if (place != null && golem.level() instanceof ServerLevel level) StandClaims.release(level, place.seat(), golem.getUUID());
        place = null;
        own.setMendPlace(null);
    }
}
