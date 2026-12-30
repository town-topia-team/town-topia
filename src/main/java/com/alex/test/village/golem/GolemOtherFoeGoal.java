package com.alex.test.village.golem;

import com.alex.test.village.WalkFeel;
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
 * if there is any (golem walking, round 6). It only looks on and sets the target; the fighting is done elsewhere.
 */
final class GolemOtherFoeGoal extends Goal {

    private static final int LOOKS_EVERY = 20, PATIENCE = 5, MOST_TRIED = 4, LEAVES_FOR = 300;
    /** Less than the 16 blocks past which Minecraft forgets a target. */
    private static final double LOOKS_FOR = 15, SHUFFLES = 2.5;

    private final AbstractGolem golem;
    private Vec3 stoodAt = Vec3.ZERO;
    private int looks;
    /** Turned away from, for a while: nearer than the other one it may be, but not to be got at. */
    @Nullable private LivingEntity leaves;
    private int leavesUntil;

    GolemOtherFoeGoal(AbstractGolem golem) { this.golem = golem; }

    @Override
    public boolean canUse() {
        if ((golem.tickCount + golem.getId()) % LOOKS_EVERY != 0) return false;
        LivingEntity target = golem.getTarget();
        if (!WalkFeel.golemNoWay || target == null || !target.isAlive() || golem.isLeashed() || hasIt(target) || golem.position().distanceToSqr(stoodAt) > SHUFFLES * SHUFFLES) {
            stoodAt = golem.position();
            looks = 0;
            return false;
        }
        if (++looks < PATIENCE) return false;
        looks = 0;
        golem.level().getEntitiesOfClass(LivingEntity.class, golem.getBoundingBox().inflate(LOOKS_FOR, 6, LOOKS_FOR), one -> one != target && golem.distanceToSqr(one) < LOOKS_FOR * LOOKS_FOR && GolemFightGoal.isFoe(golem, null, one)).stream()
                .sorted(Comparator.comparingDouble(golem::distanceToSqr)).limit(MOST_TRIED).filter(this::canGet).findFirst().ifPresent(other -> {
                    leaves = target;
                    leavesUntil = golem.tickCount + LEAVES_FOR;
                    golem.setTarget(other);
                });
        return false;
    }

    /** Not to be looked for as a target now. */
    boolean leaves(LivingEntity one) { return one == leaves && golem.tickCount < leavesUntil && !hasIt(one); }

    private boolean hasIt(LivingEntity target) {
        return golem instanceof IronGolem ? golem.isWithinMeleeAttackRange(target) : golem.getSensing().hasLineOfSight(target);
    }

    private boolean canGet(LivingEntity one) {
        if (hasIt(one)) return true;
        if (!GolemNavigation.isOnTheMap(golem)) return false;
        Path way = golem.getNavigation().createPath(one, 1);
        return way != null && way.canReach();
    }
}
