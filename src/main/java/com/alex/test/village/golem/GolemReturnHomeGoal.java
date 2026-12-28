package com.alex.test.village.golem;

import com.alex.test.village.VillageManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.PathfinderMob;

import java.util.EnumSet;

/**
 * A golem outside its home village's border walks back to the last spot it
 * stood inside. Never while it is fighting, on a lead or riding something.
 */
final class GolemReturnHomeGoal extends Goal {

    /** Ticks to wait before trying again: when no path back was found, when it got no nearer, and when everything has been tried. */
    private static final int RETRY_TICKS = 100, NO_NEARER_TICKS = 20, TIRED_TICKS = 1200;
    /** So often no nearer, and it wades: every second time, the others it looks for a path from where it is by then. */
    private static final int WADES_AFTER = 3, TIRED_AFTER = 24;
    private static final double NEARER = 2;

    private final PathfinderMob golem;
    private final GolemHome home;
    private int retryAt;
    private int failed;
    private double farAtFirst;

    GolemReturnHomeGoal(PathfinderMob golem, GolemHome home) {
        this.golem = golem;
        this.home = home;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        VillageManager village = home.current();
        if (village == null || golem.tickCount < retryAt || golem.getTarget() != null
                || golem.isLeashed() || golem.isPassenger()) return false;
        BlockPos back = home.lastInside();
        // The border is being redrawn (its old inside spot no longer counts): wait for it.
        return back != null && !village.contains(golem.blockPosition()) && village.contains(back);
    }

    @Override
    public void start() {
        BlockPos back = home.lastInside();
        farAtFirst = back == null ? 0 : Math.sqrt(golem.blockPosition().distSqr(back));
        if (back == null) return;
        int tried = failed - WADES_AFTER;
        // Again and again no nearer: a river lies between, and it wades.
        if (tried >= 0 && tried % 2 == 0 && golem.getNavigation() instanceof com.alex.test.village.golem.walk.GolemNavigation own
                && own.wadeTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(back), home.pace(), tried / 2)) return;
        if (!golem.getNavigation().moveTo(back.getX() + 0.5, back.getY(), back.getZ() + 0.5, home.pace())) retryAt = golem.tickCount + (golem.isInWater() ? NO_NEARER_TICKS : RETRY_TICKS);
    }

    @Override
    public boolean canContinueToUse() {
        return !golem.getNavigation().isDone() && golem.getTarget() == null && !golem.isLeashed();
    }

    @Override
    public void stop() {
        golem.getNavigation().stop();
        BlockPos back = home.lastInside();
        if (back == null || golem.getTarget() != null || Math.sqrt(golem.blockPosition().distSqr(back)) < farAtFirst - NEARER) {
            failed = 0;
            return;
        }
        failed++;
        retryAt = Math.max(retryAt, golem.tickCount + (failed > TIRED_AFTER ? TIRED_TICKS : NO_NEARER_TICKS));
    }
}
