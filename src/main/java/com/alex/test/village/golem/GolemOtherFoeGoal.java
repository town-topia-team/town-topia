package com.alex.test.village.golem;

import com.alex.test.village.golem.walk.GolemNavigation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Comparator;

/**
 * The one it is after cannot be got at (on a roof, over the water, behind a fence): five seconds round one spot, and it turns to another one it can get at,
 * if there is any (golem walking, round 6). One it has come no nearer to for half a minute it lets go of all the same: others may be waiting further off, and
 * a flower or a rope. That is counted for each foe by itself, wherever the golem runs meanwhile: between two archers on two roofs it never stands still.
 * When the same one shoots again later it gets a short try only, unless it has left its place.
 * It only looks on and sets the target; the fighting is done elsewhere.
 */
final class GolemOtherFoeGoal extends Goal {

    private static final int LOOKS_EVERY = 20, PATIENCE = 5, GIVES_UP = 30, MOST_TRIED = 4, LEAVES_FOR = 300, GIVEN_UP_FOR = 1200, SHORT_TRY = 10, FORGETS = 2400;
    /** Less than the 16 blocks past which Minecraft forgets a target. */
    private static final double LOOKS_FOR = 15, SHUFFLES = 2.5;

    private final AbstractGolem golem;
    private Vec3 stoodAt = Vec3.ZERO;
    private int looks;
    private final java.util.Map<LivingEntity, Tried> tried = new java.util.WeakHashMap<>();

    /**
     * Looks since it last came nearer to one, how many of them stay when it does, how near that was, when it last was after it, and where that one was
     * at the first look. What was used up in earlier tries stays: between two that can't be got at it would go to and fro for ever.
     */
    private record Tried(int looks, int stay, double nearest, int at, Vec3 where) {}
    private final GolemHome home;

    GolemOtherFoeGoal(AbstractGolem golem, GolemHome home) {
        this.golem = golem;
        this.home = home;
    }

    @Override
    public boolean canUse() {
        if ((golem.tickCount + golem.getId()) % LOOKS_EVERY != 0) return false;
        LivingEntity target = golem.getTarget();
        boolean after = target != null && target.isAlive() && !golem.isLeashed() && MendPlace.of(golem) == null;
        if (!after || hasIt(target)) {
            if (after) tried.remove(target);
            stoodAt = golem.position();
            looks = 0;
            return false;
        }
        if (isGivenUp(target)) {
            tried.computeIfPresent(target, (one, now) -> new Tried(GIVES_UP - SHORT_TRY, GIVES_UP - SHORT_TRY, now.nearest, now.at, now.where));
            looks = 0;
            home.leave(target, GIVEN_UP_FOR);
            golem.setTarget(null);
            return false;
        }
        if (golem.position().distanceToSqr(stoodAt) > SHUFFLES * SHUFFLES) {
            stoodAt = golem.position();
            looks = 0;
            return false;
        }
        if (++looks % PATIENCE != 0) return false;
        golem.level().getEntitiesOfClass(LivingEntity.class, golem.getBoundingBox().inflate(LOOKS_FOR, 6, LOOKS_FOR), one -> one != target && golem.distanceToSqr(one) < LOOKS_FOR * LOOKS_FOR && GolemFightGoal.isFoe(golem, null, one) && home.mayChase(one)).stream()
                .sorted(Comparator.comparingDouble(golem::distanceToSqr)).limit(MOST_TRIED).filter(this::canGet).findFirst().ifPresent(other -> {
                    home.leave(target, LEAVES_FOR);
                    golem.setTarget(other);
                    looks = 0;
                });
        return false;
    }

    private boolean isGivenUp(LivingEntity target) {
        Tried before = tried.get(target);
        double far = golem.distanceTo(target);
        int time = golem.tickCount;
        Tried now;
        if (before == null || time - before.at > FORGETS || GolemHome.hasComeDown(golem, target, before.where)) now = new Tried(0, 0, far, time, target.position());
        else if (time - before.at > 2 * LOOKS_EVERY) {
            // After it once more: the way there counts from here, with what is left of its patience.
            int used = Math.min(before.looks, GIVES_UP - SHORT_TRY);
            now = new Tried(used, used, far, time, target.position());
        } else if (far < before.nearest - 1) now = new Tried(before.stay, before.stay, far, time, before.where);
        else now = new Tried(before.looks + 1, before.stay, before.nearest, time, before.where);
        tried.put(target, now);
        return now.looks >= GIVES_UP;
    }

    private boolean hasIt(LivingEntity target) {
        return golem instanceof IronGolem ? GolemHome.isInReach(golem, target) : golem.getSensing().hasLineOfSight(target);
    }

    private boolean canGet(LivingEntity one) {
        if (hasIt(one)) return true;
        if (!GolemNavigation.isOnTheMap(golem)) return false;
        Path way = golem.getNavigation().createPath(one, 1);
        return way != null && way.canReach();
    }
}
