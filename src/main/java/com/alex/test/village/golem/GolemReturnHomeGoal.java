package com.alex.test.village.golem;

import com.alex.test.village.VillageManager;
import com.alex.test.village.golem.walk.GolemNavigation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.PathfinderMob;

import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * A golem outside its home village's border walks back to the last spot it
 * stood inside. Never while it is fighting, on a lead or riding something.
 */
final class GolemReturnHomeGoal extends Goal {

    /** Ticks to wait before trying again: when no path back was found, when it got no nearer or has no map yet, and when everything has been tried. */
    private static final int RETRY_TICKS = 100, NO_NEARER_TICKS = 20, TIRED_TICKS = 1200;
    /** So often no nearer, and it wades: every second time, the others it looks for a path from where it is by then. */
    private static final int WADES_AFTER = 3, TIRED_AFTER = 24;
    /** So many looks (25 seconds) it waits for a map of the ground there; after that having none counts as no way. */
    private static final int WAITS_FOR_MAP = 25;
    /** How often it looks whether it is lost in a lake. */
    private static final int LOOKS_EVERY = 60;
    private static final double NEARER = 2;

    private final PathfinderMob golem;
    private final GolemHome home;
    /** Where this walk goes: the last spot inside, or the bell. */
    @Nullable private BlockPos to;
    private int retryAt, failed, waited, lookAt;
    private double farAtFirst;
    private boolean lost, noMap;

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
        boolean inside = village.contains(golem.blockPosition());
        lost = inside && isLostInALake();
        if (inside && !lost) {
            failed = waited = 0;
            return false;
        }
        // In open water, or the border was drawn anew and that spot lies outside: to the bell.
        BlockPos bell = village.getBellPos();
        to = back == null || (lost || !village.contains(back)) && bell != null && village.contains(bell) ? bell : back;
        return to != null;
    }

    /** Inside the border, but so far out in the water that no walk can begin there. */
    private boolean isLostInALake() {
        if (!golem.isInWater()) return false;
        if (golem.tickCount < lookAt) return lost;
        lookAt = golem.tickCount + LOOKS_EVERY;
        return golem.getNavigation() instanceof GolemNavigation own && own.isFarOut();
    }

    @Override
    public void start() {
        farAtFirst = far();
        noMap = false;
        GolemNavigation own = golem.getNavigation() instanceof GolemNavigation it ? it : null;
        int tried = failed - WADES_AFTER;
        // Again and again no nearer: a river lies between, and it wades.
        if (own != null && (lost || tried >= 0 && tried % 2 == 0) && own.wadeTo(Vec3.atBottomCenterOf(to), home.pace(), Math.max(0, tried) / 2)) return;
        if (golem.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, home.pace())) return;
        noMap = own != null && !own.isOnTheMap() && waited < WAITS_FOR_MAP;
        if (noMap) waited++;
        retryAt = golem.tickCount + (noMap || golem.isInWater() ? NO_NEARER_TICKS : RETRY_TICKS);
    }

    @Override
    public boolean canContinueToUse() {
        if (golem.getNavigation().isDone() || golem.getTarget() != null || golem.isLeashed() || golem.isPassenger()) return false;
        VillageManager village = home.current();
        // The bell is only the direction: over the border and on dry ground it is home.
        return village != null && (golem.isInWater() || to.equals(home.lastInside()) || !village.contains(golem.blockPosition()));
    }

    @Override
    public void stop() {
        golem.getNavigation().stop();
        if (golem.getTarget() != null || far() < farAtFirst - NEARER) {
            failed = 0;
            return;
        }
        // The map there is still being made: that is no way not found.
        if (noMap) return;
        failed++;
        retryAt = Math.max(retryAt, golem.tickCount + (failed > TIRED_AFTER ? TIRED_TICKS : NO_NEARER_TICKS));
    }

    private double far() { return Math.sqrt(golem.blockPosition().distSqr(to)); }
}
