package com.alex.test.village.raid;

import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.RouteRules;
import com.alex.test.village.VillageManager;
import com.alex.test.village.WalkFeel;
import com.alex.test.village.walk.LedWalk;
import com.alex.test.village.walk.WalkMind.Habits;
import com.alex.test.village.walk.WalkMind.State;
import com.alex.test.village.walk.WalkRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;

/**
 * How the Raiding Thief gets about: by the walk all bodies share ({@link LedWalk}), on the village's map and outside of it on one of the ground there; to a
 * container it goes to the tile beside it in its room, and on the way in from far outside from stretch to stretch along the walk-in map ({@link WayIn}),
 * round rivers and cliffs. While {@link WalkFeel#ownWalkThief} is off: {@link RaiderMapWalk}, else Minecraft's path in legs ({@link RaidLegs}), as before 12-30.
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
    private static final double STRETCH_NEAR_SQ = 4.0 * 4.0;
    private static final int WAY_NEAR = 12;
    /** A foe this near and in sight is run at straight, asked this often. */
    private static final double STRAIGHT_SQ = 10.0 * 10.0;
    private static final int CHASE_TICKS = 8;

    /** At the end of its way and yet not at the container for so long (ticks): there is no way to it. */
    private static final int BESIDE_IT = 40;
    /** Looks for a way every 8 ticks at most when somebody runs before it, else once a second. */
    private static final Habits HABITS = new Habits(20, 8, 8, 3, 1.5, 3, 3, 80, 60, 60);

    private final LedWalk own;
    /** The container it walks to and the tile beside it. */
    @Nullable private BlockPos container, beside;
    private int ended, wades;
    private boolean goes;
    /** Which of the two walks it was on last. */
    private boolean shared = WalkFeel.ownWalkThief;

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
        VillageManager village = raid == null ? null : raid.village();
        this.own = new LedWalk(thief, () -> village, walk -> new WalkRules(HABITS, graph -> village == null ? RouteRules.OPENS_DOORS : RouteRules.raider(village, graph, true))
                .endingAt(WalkRules.NEAREST_TO_THEM).hurryingToTheEnd(), true);
    }

    /** One tick there by the shared walk. False: there is no way to the container. */
    private boolean walksThere(BlockPos to, double speed, To what) {
        BlockPos end = to;
        if (what == To.CONTAINER) {
            end = besideIt(to);
            BlockPos along = stretch();
            if (along != null) end = along;
        } else container = null;
        State state = own.tick(end, speed, true);
        goes = own.isOnAWay();
        ended = state == State.GOING ? 0 : ended + 1;
        if (what == To.CONTAINER) return state != State.NO_WAY && ended < BESIDE_IT;
        // No way home on any map, or one that ends short of it, a river lies between: through it, a little further to the side each time,
        // also when that side is deadly.
        if ((state == State.NO_WAY || ended >= BESIDE_IT) && !own.isWading()) own.wadeTo(Vec3.atBottomCenterOf(to), speed, wades++);
        return true;
    }

    private BlockPos besideIt(BlockPos chest) {
        NavGraph graph = raid == null ? null : raid.village().getGraph();
        if (graph == null) return chest;
        // The last one had no way: that says nothing of this one, even when it stands right beside.
        if (!chest.equals(container)) own.planNow();
        if (!chest.equals(container) || beside == null || graph.nearestRoutable(beside, 0, 0) == null) {
            container = chest.immutable();
            beside = RaiderMapWalk.besideContainer(raid.village(), graph, own.mayWalkOn(graph), thief.blockPosition(), chest);
        }
        return beside == null ? chest : beside;
    }

    /** Far outside: the end of the next stretch of the way in, kept until it is nearly there. */
    @Nullable
    private BlockPos stretch() {
        if (raid == null || raid.village().contains(thief.blockPosition())) return legGoal = null;
        if (legGoal != null && thief.tickCount - legSince < LEG_MOST_TICKS && legGoal.distToCenterSqr(thief.position()) > STRETCH_NEAR_SQ) return legGoal;
        Vec3 along = alongTheWayIn();
        legSince = thief.tickCount;
        return legGoal = along == null ? null : BlockPos.containing(along);
    }

    /** One tick toward {@code to}. False: there is no way to it (never said of the way home). */
    boolean toward(BlockPos to, double speed, To what) {
        endsTheOther();
        if (WalkFeel.ownWalkThief) return walksThere(to, speed, what);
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
        endsTheOther();
        if (WalkFeel.ownWalkThief) {
            container = null;
            own.tick(foe.blockPosition(), speed, true);
            goes = own.isOnAWay();
            return;
        }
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

    /** The switch was turned in the middle of a walk: that one ends, its doors shut. */
    private void endsTheOther() {
        if (shared == WalkFeel.ownWalkThief) return;
        stop();
        shared = WalkFeel.ownWalkThief;
    }

    /** It follows a way known to lead there, so getting no nearer for a while only means a long way round. */
    boolean onARoute() {
        return goes || mapped || alongWay;
    }

    /** The next way is looked for at once, not a second after the last one: it runs for its life. */
    void hurry() {
        own.planNow();
        if (map != null) map.planNow();
    }

    /** Stands still and forgets the way (doors and gates it opened are seen to by the map walk). */
    void stop() {
        if (map != null) map.drop();
        own.stop();
        container = beside = null;
        ended = wades = 0;
        goes = false;
        thief.getNavigation().stop();
        legGoal = null;
        misses = 0;
        mapped = false;
        alongWay = false;
        chasedAt = Integer.MIN_VALUE / 2;
    }

    private boolean canAsk() {
        return thief.onGround() || thief.isInLiquid();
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
