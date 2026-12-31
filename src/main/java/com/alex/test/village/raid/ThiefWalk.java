package com.alex.test.village.raid;

import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.RouteRules;
import com.alex.test.village.VillageManager;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.walk.LedWalk;
import com.alex.test.village.walk.WalkMind.Habits;
import com.alex.test.village.walk.WalkMind.State;
import com.alex.test.village.walk.WalkRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;

/**
 * How the Raiding Thief gets about: by the walk all bodies share ({@link LedWalk}), on the village's map and outside of it on one of the ground there; to a
 * container it goes to the tile beside it in its room, and on the way in from far outside from stretch to stretch along the walk-in map ({@link WayIn}),
 * round rivers and cliffs.
 */
final class ThiefWalk {

    /** Where it is going. */
    enum To { CONTAINER, HOME }

    /** A stretch along the way in is kept so long at most (ticks), and so many tiles long; this few tiles from a door, the goal itself. */
    private static final int LEG_MOST_TICKS = 200, WAY_LEG = 14;
    private static final double STRETCH_NEAR_SQ = 4.0 * 4.0;
    private static final int WAY_NEAR = 12;
    /** At the end of its way and yet not at the container for so long (ticks): there is no way to it. */
    private static final int BESIDE_IT = 40;
    /** Looks for a way every 8 ticks at most when somebody runs before it, else once a second. */
    private static final Habits HABITS = new Habits(20, 8, 8, 3, 1.5, 3, 3, 80, 60, 60);

    private final LedWalk own;
    /** The container it walks to and the tile beside it. */
    @Nullable private BlockPos container, beside;
    private int ended, wades;
    private boolean goes;

    private final RaidThief thief;
    @Nullable private final RaidManager raid;
    @Nullable private BlockPos legGoal;
    private int legSince;

    /** {@code raid}: null for a thief in no raid, which has no village map to walk by. */
    ThiefWalk(RaidThief thief, @Nullable RaidManager raid) {
        this.thief = thief;
        this.raid = raid;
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
            beside = besideContainer(raid.village(), graph, own.mayWalkOn(graph), thief.blockPosition(), chest);
        }
        return beside == null ? chest : beside;
    }

    /** The floor tile in the container's own room beside it, as a villager would stand to use it. */
    @Nullable
    static BlockPos besideContainer(VillageManager village, NavGraph graph, RouteRules r, BlockPos from, BlockPos container) {
        for (Building building : village.getBuildings()) {
            if (!building.getFunctionalBlocks().contains(container)) continue;
            BlockPos tile = building instanceof StorageBuilding storage
                    ? storage.getWalkTargetForContainer(container, graph, from)
                    : building.getWalkTargetBeside(container, graph, from);
            if (tile == null) continue;
            NavNode node = graph.nodeAt(tile.getX(), tile.getY(), tile.getZ());
            if (node != null && r.mayEnter(node)) return tile;
        }
        return null;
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
        return walksThere(to, speed, what);
    }

    /** One tick after {@code foe}. */
    void after(LivingEntity foe, double speed) {
        container = null;
        own.tick(foe.blockPosition(), speed, true);
        goes = own.isOnAWay();
    }

    /** It follows a way known to lead there, so getting no nearer for a while only means a long way round. */
    boolean onARoute() {
        return goes;
    }

    /** The next way is looked for at once, not a second after the last one: it runs for its life. */
    void hurry() {
        own.planNow();
    }

    /** Stands still and forgets the way; doors and gates it opened are shut behind it. */
    void stop() {
        own.stop();
        container = beside = null;
        ended = wades = 0;
        goes = false;
        thief.getNavigation().stop();
        legGoal = null;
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

}
