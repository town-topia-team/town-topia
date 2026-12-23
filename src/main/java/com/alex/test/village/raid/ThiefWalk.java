package com.alex.test.village.raid;

import com.alex.test.village.NavNode;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;

/**
 * How the Raiding Thief gets about: along the village map wherever it leads ({@link RaiderMapWalk}, as the other
 * villager-sized raiders), else on Minecraft's path in legs ({@link RaidLegs}), which on the way in follow the
 * walk-in map ({@link WayIn}) round rivers and cliffs. Its own class, so the other raiders' walking is untouched.
 */
final class ThiefWalk {

    /** Where it is going. */
    enum To { CONTAINER, HOME }

    /** Walked to straight from this near; further off in legs. */
    private static final double DIRECT_SQ = 20.0 * 20.0;
    /** A leg is walked until done, or this long at most. */
    private static final int LEG_MOST_TICKS = 200;
    /** A leg over this soon went nowhere. */
    private static final int NO_LEG_TICKS = 3;
    /** No path: asked again after this. */
    private static final int ASK_TICKS = 20;
    /** This many legs in a row without a path: there is no way. */
    private static final int MISSES_MOST = 8;
    /** A leg this many tiles along the way in; this few tiles from a door, the goal itself. */
    private static final int WAY_LEG = 14;
    private static final int WAY_NEAR = 12;
    /** A foe this near and in sight is run at straight, asked this often. */
    private static final double STRAIGHT_SQ = 10.0 * 10.0;
    private static final int CHASE_TICKS = 8;

    private final RaidThief thief;
    @Nullable private final RaidManager raid;
    @Nullable private final RaiderMapWalk map;
    @Nullable private BlockPos legGoal;
    private int legSince;
    private boolean noPath;
    private int misses;
    private int chasedAt = Integer.MIN_VALUE / 2;
    /** On a route of the village map, or on a leg along the walk-in map. */
    private boolean mapped;
    private boolean alongWay;

    /** {@code raid}: null for a thief in no raid, which has no village map to walk by. */
    ThiefWalk(RaidThief thief, @Nullable RaidManager raid) {
        this.thief = thief;
        this.raid = raid;
        this.map = raid == null ? null : new RaiderMapWalk(thief, raid);
    }

    /** One tick toward {@code to}. False: there is no way to it (never said of the way home). */
    boolean toward(BlockPos to, double speed, To what) {
        if (map != null) {
            mapped = map.tick(to, speed, what == To.CONTAINER ? RaiderMapWalk.Goal.CONTAINER : RaiderMapWalk.Goal.PLACE);
            if (mapped) return true;
            if (what == To.CONTAINER && map.gaveUpOn(to)) return false;
            map.countHandover();
        }
        leg(to, speed, what);
        return what == To.HOME || misses < MISSES_MOST;
    }

    /** One tick after {@code foe}. */
    void after(LivingEntity foe, double speed) {
        boolean straight = thief.distanceToSqr(foe) <= STRAIGHT_SQ && thief.getSensing().hasLineOfSight(foe);
        if (!straight && map != null && map.tick(foe.blockPosition(), speed, RaiderMapWalk.Goal.MOVING)) return;
        if (straight && map != null) map.drop();
        legGoal = null;
        // In the air Minecraft finds no path, and the one it is on would be lost with the asking.
        if (thief.tickCount - chasedAt < CHASE_TICKS || !canAsk()) return;
        chasedAt = thief.tickCount;
        Path path = RaidLegs.far(thief, nav -> nav.createPath(foe, 0));
        if (RaidLegs.isHalf(path)) path = null;
        note(thief.getNavigation().moveTo(path, speed));
    }

    /** It follows a way known to lead there, so getting no nearer for a while only means a long way round. */
    boolean onARoute() {
        return mapped || alongWay;
    }

    /** The next way is looked for at once, not a second after the last one: it runs for its life. */
    void hurry() {
        if (map != null) map.planNow();
    }

    /** Stands still and forgets the way (doors and gates it opened are seen to by the map walk). */
    void stop() {
        if (map != null) map.drop();
        thief.getNavigation().stop();
        legGoal = null;
        misses = 0;
        mapped = false;
        alongWay = false;
        chasedAt = Integer.MIN_VALUE / 2;
    }

    private boolean canAsk() {
        return thief.onGround() || thief.isInWater() || thief.isInLava();
    }

    private void leg(BlockPos to, double speed, To what) {
        PathNavigation nav = thief.getNavigation();
        int age = thief.tickCount - legSince;
        boolean same = to.equals(legGoal);
        if (!same) {
            misses = 0;
        } else if (noPath) {
            if (age < ASK_TICKS) return;
        } else if (!nav.isDone()) {
            if (age < LEG_MOST_TICKS) return;
        } else if (age < NO_LEG_TICKS) {
            // Over as soon as it began, to where it stands: as good as no path.
            missed();
            return;
        }
        if (!canAsk()) return;
        boolean side = same && noPath;
        Vec3 dest = Vec3.atBottomCenterOf(to);
        Vec3 along = what == To.CONTAINER && !side ? alongTheWayIn() : null;
        alongWay = along != null;
        if (along != null) {
            dest = along;
        } else if (side || thief.distanceToSqr(dest) > DIRECT_SQ) {
            Vec3 leg = RaidLegs.pickLeg(thief, dest, side);
            if (leg == null && !side) leg = RaidLegs.pickLeg(thief, dest, true);
            if (leg != null) dest = leg;
        }
        double x = dest.x, y = dest.y, z = dest.z;
        Path path = RaidLegs.far(thief, n -> n.createPath(x, y, z, 1));
        if (RaidLegs.isHalf(path)) path = null;
        // As in RaidMarchGoal: a leg along the way that ends across the fence from its tile is no leg.
        if (along != null && path != null && !path.canReach()) path = null;
        legGoal = to.immutable();
        if (note(nav.moveTo(path, speed))) {
            legSince = thief.tickCount;
            noPath = false;
            misses = 0;
        } else {
            missed();
        }
    }

    private void missed() {
        noPath = true;
        misses++;
        legSince = thief.tickCount;
    }

    /** The end of the next leg along the walk-in map; null when it is nearly at a door, or the map knows no way from here. */
    @Nullable
    private Vec3 alongTheWayIn() {
        WayIn way = raid == null ? null : raid.wayOf(thief);
        if (way == null) return null;
        List<NavNode> ahead = way.ahead(thief.blockPosition(), WAY_LEG);
        if (ahead.isEmpty() || way.distance(ahead.get(0)) <= WAY_NEAR) return null;
        NavNode end = ahead.get(ahead.size() - 1);
        return new Vec3(end.x + 0.5, end.standY, end.z + 0.5);
    }

    private boolean note(boolean found) {
        RaidNavCount.note(RaidNavCount.Site.THIEF, thief, found);
        return found;
    }
}
