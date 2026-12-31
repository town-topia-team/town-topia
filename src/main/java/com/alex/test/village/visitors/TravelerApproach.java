package com.alex.test.village.visitors;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.visitor.AbstractTravelerEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.VillageManager;
import com.alex.test.village.WalkFeel;
import com.alex.test.village.walk.WalkMind;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.WeakHashMap;

/**
 * Walks a nomad or merchant to a spot inside a village by the village's map, with the walk everybody shares
 * ({@code village/walk/Walker}), which the traveller keeps ({@link AbstractTravelerEntity#walksOnMap}). Outside the
 * village ({@link Result#OFF_THE_MAP}) the callers send them on with {@link AbstractTravelerEntity#walksOutside}.
 *
 * <p>A walk that got stuck for good gives up ({@code WalkFeel.travelGiveUp}): from then on it reads as
 * {@link Result#NO_ROUTE} until the goal changes or the route is cleared, instead of being planned again and again
 * from the same spot.
 */
final class TravelerApproach {

    enum Result {
        /** A graph route is being walked; the caller should do nothing else this tick. */
        WALKING,
        /** Outside the village, or the village has no map: the caller's {@link AbstractTravelerEntity#walksOutside}. */
        OFF_THE_MAP,
        /**
         * Inside the village, but the map has no route to the goal (the walker asks again after a rest), or the walk
         * there gave up (until the goal changes).
         */
        NO_ROUTE,
        /** The route finished; the caller handles the last step to its exact tile. */
        FINISHED
    }

    /** So far from where a walk ended it counts no longer: farther than any caller's last step. */
    private static final double ELSEWHERE_SQR = 10.0 * 10.0;

    private static final class Route {
        final BlockPos goal;
        boolean finished;
        /** Where they stood then: taken elsewhere since (the camp for the night), they set off anew. */
        @Nullable Vec3 finishedAt;
        /** Stuck for good: no route until the goal changes. */
        boolean gaveUp;
        /** The last answer was no way. */
        boolean noWay;

        Route(BlockPos goal) { this.goal = goal; }
    }

    private final String label;
    private final WeakHashMap<AbstractTravelerEntity, Route> routes = new WeakHashMap<>();

    TravelerApproach(String label) { this.label = label; }

    Result tick(AbstractTravelerEntity traveler, VillageManager village, BlockPos goal, float speed) {
        if (!village.contains(traveler.blockPosition()) || village.getGraph() == null) {
            clear(traveler);
            return Result.OFF_THE_MAP;
        }

        Route route = routes.get(traveler);
        if (route == null || !route.goal.equals(goal)) {
            clear(traveler);
            route = new Route(goal);
            routes.put(traveler, route);
        }
        if (route.finished && route.finishedAt == null) route.finishedAt = traveler.position();
        if (route.finished && route.finishedAt.distanceToSqr(traveler.position()) > ELSEWHERE_SQR) {
            clear(traveler);
            route = new Route(goal);
            routes.put(traveler, route);
        }
        if (route.finished) return Result.FINISHED;
        if (route.gaveUp) return Result.NO_ROUTE;
        return walk(traveler, village.getGraph(), route, speed);
    }

    private Result walk(AbstractTravelerEntity visitor, NavGraph graph, Route route, float speed) {
        switch (visitor.walksOnMap(this, graph, route.goal, speed)) {
            case GOING -> {
                // It looks again after a rest: the answer stays no until there is a way.
                if (route.noWay && !visitor.isWalkingOnMap()) return Result.NO_ROUTE;
                route.noWay = false;
                return Result.WALKING;
            }
            case THERE -> {
                // From here on the caller's: it must not walk back when that takes the last step beside the map.
                route.finished = true;
                visitor.endsMapWalk(this);
                visitor.setLadderClimbTarget(null);
                return Result.FINISHED;
            }
            default -> {
                route.noWay = true;
                if (WalkFeel.travelGiveUp && visitor.mapWalk().why() == WalkMind.Why.STUCK) {
                    DynamicVillages.LOGGER.info("[{} {}] Stuck walking to {} for good; no map route until the goal changes.",
                            label, shortId(visitor), route.goal.toShortString());
                    route.gaveUp = true;
                    visitor.endsMapWalk(this);
                    visitor.setLadderClimbTarget(null);
                }
                return Result.NO_ROUTE;
            }
        }
    }

    /** Drops the traveller's route and closes any doors it opened. */
    void clear(AbstractTravelerEntity traveler) {
        if (routes.remove(traveler) != null) traveler.endsMapWalk(this);
        traveler.setLadderClimbTarget(null);
    }

    static String shortId(NpcEntity traveler) {
        return traveler.getUUID().toString().substring(0, 8);
    }
}
