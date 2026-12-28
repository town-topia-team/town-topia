package com.alex.test.village.golem.copper.errand;

import com.alex.test.village.AStarPathfinder;
import com.alex.test.village.FollowWalk;
import com.alex.test.village.MoveToCommand;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.RouteRules;
import com.alex.test.village.VillageManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

/**
 * A copper golem's (and since golem walking round 3 a snow golem's) way across the village, on the villagers' own map and by their walker ({@link FollowWalk}): through doors, which it shuts behind it, and gates,
 * but no ranch gate and no ladder. The pattern is the raiders' ({@code RaiderMapWalk}), without Minecraft's pathfinder to fall back on: no way is an answer too.
 */
public final class CopperMapWalk {

    public enum Status { GOING, THERE, NO_WAY }

    private static final int SNAP = 3, NEAR_XZ = 1, NEAR_Y = 2, PLAN_EVERY = 20, PLAN_CLOSE = 8, TRIES = 3, RULES_FOR = 600, STANDS = 80;
    /** Somebody who walks about: planned anew once they are so far from where the way ends; close behind them sooner. */
    private static final double MOVED_SQR = 9, MOVED_CLOSE_SQR = 2.25, CLOSE_SQR = 8 * 8;

    private final PathfinderMob golem;
    @Nullable private RouteRules rules;
    @Nullable private NavGraph rulesOf;
    private long rulesAt;
    private boolean rulesOpen;
    private final BooleanSupplier opensDoors;
    @Nullable private BlockPos goal, end;
    @Nullable private CompletableFuture<AStarPathfinder.Route> pending;
    @Nullable private NavGraph plannedOn;
    private long plannedVersion, plannedAt = Long.MIN_VALUE / 2;
    @Nullable private MoveToCommand walk;
    private int failed;
    /** Where it was when it last got on by a block, and when: every new route starts the walker's own watch over again. */
    @Nullable private Vec3 gotTo;
    private long gotAt;

    public CopperMapWalk(PathfinderMob golem) {
        this(golem, () -> true);
    }

    /** @param opensDoors asked each time a way is planned: closed doors and gates are walls when it says no */
    public CopperMapWalk(PathfinderMob golem, BooleanSupplier opensDoors) {
        this.golem = golem;
        this.opensDoors = opensDoors;
    }

    /** One tick towards a tile; {@code moving}: somebody who walks about, planned anew as they go. It walks on by the old way until the new one is there. */
    public Status tick(VillageManager village, BlockPos to, double speed, boolean moving) {
        return tick(village, village.getGraph(), to, speed, moving);
    }

    /** The same on another map than the village's (outside of it). */
    public Status tick(VillageManager village, @Nullable NavGraph graph, BlockPos to, double speed, boolean moving) {
        if (graph == null) return Status.NO_WAY;
        long now = golem.level().getGameTime();
        boolean anew = false;
        if (goal == null || !moving && !goal.equals(to)) {
            drop();
            failed = 0;
            goal = to.immutable();
        } else if (moving && pending == null && !goal.equals(to)) {
            boolean close = golem.blockPosition().distSqr(to) < CLOSE_SQR;
            if (walk == null || end == null || end.distSqr(to) > (close ? MOVED_CLOSE_SQR : MOVED_SQR) && now - plannedAt >= (close ? PLAN_CLOSE : PLAN_EVERY)) {
                goal = to.immutable();
                anew = true;
            }
        }
        if (pending != null && pending.isDone()) {
            CompletableFuture<AStarPathfinder.Route> done = pending;
            pending = null;
            AStarPathfinder.Route route = done.isCompletedExceptionally() ? null : done.getNow(null);
            boolean found = route != null && !route.tiles().isEmpty();
            // Not when a wall went up meanwhile.
            boolean stale = found && (graph != plannedOn || graph.changedSince(plannedVersion, route.cells()));
            MoveToCommand next = found && !stale ? FollowWalk.forRoute(graph, golem, route, (float) speed, failed == 0, failed, Set.of()) : null;
            if (next != null) {
                close();
                walk = next;
            } else if (walk == null) return stale ? Status.GOING : fail();
        }
        if (pending == null && (walk == null || anew)) {
            if (walk == null && now - plannedAt < (moving ? PLAN_CLOSE : PLAN_EVERY)) return Status.GOING;
            plannedAt = now;
            RouteRules mine = rules(village, graph, now);
            BlockPos start = NavGraph.routeStart(graph, golem);
            NavNode near = graph.nearestRoutable(goal, SNAP, SNAP, mine::mayEnter);
            if (near == null || graph.nearestRoutable(start, NEAR_XZ, NEAR_Y, mine::mayEnter) == null) return walk == null ? fail() : go(to, moving);
            BlockPos target = end = near.feetPos();
            plannedOn = graph;
            plannedVersion = graph.version();
            pending = CompletableFuture.supplyAsync(() -> AStarPathfinder.findRoute(graph, start, target, true, Set.of(), Set.of(), mine));
        }
        return walk == null ? Status.GOING : go(to, moving);
    }

    private Status go(BlockPos to, boolean moving) {
        switch (walk.tick(golem)) {
            case RUNNING -> {
                long now = golem.level().getGameTime();
                if (gotTo == null || golem.position().distanceToSqr(gotTo) > 1) {
                    gotTo = golem.position();
                    gotAt = now;
                } else if (moving && now - gotAt > STANDS) {
                    gotAt = now;
                    close();
                    return fail();
                }
                return Status.GOING;
            }
            case DONE -> {
                close();
                // At the end of the old way, but they have walked on.
                return moving && (pending != null || end != null && end.distSqr(to) > MOVED_SQR) ? Status.GOING : Status.THERE;
            }
            case REPLAN -> {
                close();
                plannedAt = Long.MIN_VALUE / 2;
                return Status.GOING;
            }
            default -> {
                close();
                return fail();
            }
        }
    }

    private Status fail() {
        return ++failed >= TRIES ? Status.NO_WAY : Status.GOING;
    }

    private RouteRules rules(VillageManager village, NavGraph graph, long now) {
        boolean open = opensDoors.getAsBoolean();
        if (rules == null || rulesOf != graph || rulesOpen != open || now - rulesAt > RULES_FOR) {
            rules = RouteRules.raider(village, graph, open);
            rulesOpen = open;
            rulesOf = graph;
            rulesAt = now;
        }
        return rules;
    }

    private void close() {
        if (walk != null) walk.closeAllOpenedDoors(golem);
        walk = null;
    }

    /** Stops, shuts the doors it opened and forgets where it was going. */
    public void drop() {
        if (pending != null) pending.cancel(false);
        pending = null;
        close();
        goal = end = null;
        gotTo = null;
    }
}
