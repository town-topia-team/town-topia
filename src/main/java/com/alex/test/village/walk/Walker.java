package com.alex.test.village.walk;

import com.alex.test.village.AStarPathfinder;
import com.alex.test.village.FollowWalk;
import com.alex.test.village.MoveToCommand;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.RouteDoorHandler;
import com.alex.test.village.RouteRules;
import com.alex.test.village.WalkBody;
import com.alex.test.village.walk.WalkMind.State;
import com.alex.test.village.walk.WalkMind.Why;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.lang.ref.WeakReference;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * The one walk of a body of ours on a map of ours (12-30): it has the way looked for on another thread ({@link AStarPathfinder}), walks it
 * ({@link FollowWalk}), looks for another one when the goal has moved on or something was built on it, and says when there is none.
 * What differs from body to body is in {@link WalkRules}, every decision in {@link WalkMind}. It never asks Minecraft for a way.
 *
 * <p>Whoever uses it ticks it once a tick with the same goal and does what it says: {@link State#GOING}: nothing else;
 * {@link State#THERE}: the last bit by itself; {@link State#NO_WAY}: something else ({@link #why}). Asking on is cheap, it looks again after a rest.
 * Not ticked for a while it simply waits (a toll, a screen): the way is kept.
 *
 * <p>Outside a village, in deep water, beside every tile: that is {@link OwnNavigation}'s, which hands this one the right map. Server thread only.
 */
public final class Walker {

    private static final Logger LOGGER = LogUtils.getLogger();
    /** So far across, up or down it may stand beside a tile. */
    private static final int BESIDE = 1, ABOVE = 2;
    /** The doors and pens of a village change: what it may walk on is worked out anew this often. */
    private static final long RULES_FOR = 600;
    /** Stuck: it looks at the tiles this far round it, for what has been built there and is not on the map yet (that takes up to 10 s), and goes round them so long. */
    private static final int LOOKS_ROUND = 5, LOOKS_UP = 3;
    private static final long REMEMBERS = 400;
    /** A door it has open is never farther from it. */
    private static final int DOORS_ROUND = 5;
    /** Ways begun in one tick by all bodies together: whoever is one too many begins in the next. */
    private static final int MOST_A_TICK = 12;

    private static int begunIn, begun;
    /** Walks with a door or gate open, or one left open because somebody stands in it: looked after even when nobody ticks them any more (it fights, it is dead). */
    private static final Set<Walker> WITH_DOORS = new LinkedHashSet<>();

    private final PathfinderMob body;
    private final WalkRules rules;
    private final WalkMind mind;

    @Nullable private RouteRules routeRules;
    /** Not held on to: a body that stands about must not keep an old map alive. */
    private WeakReference<NavGraph> rulesOf = new WeakReference<>(null);
    private long rulesAt;
    private int rulesMood;

    @Nullable private BlockPos goal;
    private boolean moving;
    /** Tiles it would rather go round, where there is another way: the ones it was told to, and those it found blocked itself, until when. */
    private Set<Long> avoided = Set.of();
    private final Long2LongOpenHashMap blocked = new Long2LongOpenHashMap();

    // The way being looked for.
    @Nullable private CompletableFuture<AStarPathfinder.Route> pending;
    @Nullable private Plan next;

    // The way it walks on.
    @Nullable private MoveToCommand walk;
    /** The last one it walked, also after its end. */
    @Nullable private Plan on;
    /** That one ends only as near as it gets ({@link WalkRules#tiles}). */
    private boolean partly;

    private final RouteDoorHandler doorsLeftOpen = new RouteDoorHandler();

    /** One way: to which tile, for which goal, on which map, how fast. */
    private record Plan(NavGraph graph, long version, BlockPos end, BlockPos goal, double speed, boolean exact) {}

    public Walker(PathfinderMob body, WalkRules rules) {
        this.body = body;
        this.rules = rules;
        mind = new WalkMind(rules.habits());
    }

    /**
     * One tick towards a tile.
     *
     * @param graph  the map to walk by: the village's, or a small one outside
     * @param moving the goal is somebody who walks about: while they do it goes on by the old way until the new one is there.
     *               Another goal that stays put ends the old way at once
     */
    public State tick(NavGraph graph, BlockPos to, double speed, boolean moving) {
        if (!(body.level() instanceof ServerLevel level)) return State.NO_WAY;
        long now = level.getGameTime();
        if (goal == null || !moving && !goal.equals(to)) {
            drop();
            goal = to.immutable();
        } else if (!goal.equals(to)) goal = to.immutable();
        this.moving = moving;

        if (pending != null && pending.isDone()) take(graph, now);
        if (walk == null && on != null) mind.wasPushedOff(distance(on.end));
        if (pending == null) {
            if (walk instanceof FollowWalk same && on.speed != speed) {
                same.goesAt((float) speed);
                on = new Plan(on.graph, on.version, on.end, on.goal, speed, on.exact);
            }
            boolean other = walk != null && (on.graph != graph || on.speed != speed);
            double off = on == null ? 0 : Math.sqrt(on.goal.distSqr(goal));
            if (mind.wantsAWay(now, walk != null, moving, off, Math.sqrt(body.blockPosition().distSqr(goal)), other)) look(level, graph, speed, now);
        }
        return walk == null ? mind.state() : step(now);
    }

    /** Has a way looked for from here. */
    private void look(ServerLevel level, NavGraph graph, double speed, long now) {
        if (!hasATurn(level.getServer())) {
            mind.waitsForItsTurn();
            return;
        }
        RouteRules mine = routeRules(graph, now);
        BlockPos start = NavGraph.routeStart(graph, body);
        // The search looks for the first tile without asking what this body may walk on. Villagers may on everything, and it knows how they get off a chest.
        BlockPos from = mine.allowsEverything() ? start : WalkRules.nearest(graph, mine, start, BESIDE, ABOVE);
        if (from == null) {
            // In the middle of a jump it walks on and asks again.
            if (walk != null) return;
            mind.planned(now);
            mind.inVain(now, Why.OFF_THE_MAP);
            return;
        }
        mind.planned(now);
        BlockPos end = rules.ends().of(graph, mine, goal, moving);
        if (end == null) {
            if (walk == null) mind.inVain(now, Why.NO_END);
            return;
        }
        boolean exact = mind.isExact();
        Set<Long> round = avoidedNow(now);
        next = new Plan(graph, graph.version(), end, goal, speed, exact);
        int most = rules.tiles();
        pending = CompletableFuture.supplyAsync(() -> most > 0 ? AStarPathfinder.findRouteOrNear(graph, from, end, !exact, round, mine, most)
                : AStarPathfinder.findRoute(graph, from, end, !exact, round, Set.of(), mine));
    }

    /** The search is done. */
    private void take(NavGraph graph, long now) {
        CompletableFuture<AStarPathfinder.Route> done = pending;
        Plan plan = next;
        // Let go of first: reading a search that broke throws.
        pending = null;
        next = null;
        AStarPathfinder.Route route;
        try {
            route = done.join();
        } catch (CompletionException broken) {
            LOGGER.error("[Walker] The search of {} to {} broke.", body.getName().getString(), plan.end, broken);
            if (walk == null) mind.inVain(now, Why.CRASHED);
            return;
        }
        if (route == null || route.tiles().isEmpty()) {
            // Still on its way behind somebody: on by the old one, it looks again.
            if (walk == null) mind.inVain(now, Why.NO_ROUTE);
            return;
        }
        // A wall went up on it meanwhile.
        if (graph != plan.graph || graph.changedSince(plan.version, route.cells())) {
            mind.stale();
            return;
        }
        MoveToCommand found = FollowWalk.forRoute(graph, body, route, (float) plan.speed, !plan.exact, mind.stucks(), Set.of());
        if (found == null) {
            if (walk == null) mind.inVain(now, Why.NO_ROUTE);
            return;
        }
        found.keepOccupiedDoorsWith(doorsLeftOpen);
        // The new way shuts the doors of the old one once it is through: shut now, one could hit it in the frame.
        if (walk != null) found.inheritOpenedDoors(walk);
        walk = found;
        BlockPos last = route.tiles().get(route.tiles().size() - 1).feetPos();
        partly = rules.tiles() > 0 && last.distSqr(plan.end) > 2;
        on = partly ? new Plan(plan.graph, plan.version, last, plan.goal, plan.speed, plan.exact) : plan;
        mind.found();
        WITH_DOORS.add(this);
    }

    private State step(long now) {
        switch (walk.tick(body)) {
            case RUNNING -> {
                if (!rules.endEases()) WalkBody.walkEndEase(body, 1);
                Vec3 at = body.position();
                if (!moving || !mind.standsStill(at.x, at.y, at.z)) return State.GOING;
                endWalk();
                return stuck(now, at);
            }
            case DONE -> {
                endWalk();
                // They have walked on, and the way there is being looked for.
                if (pending != null) return State.GOING;
                mind.arrived(distance(on.end));
                return moving && Math.sqrt(on.goal.distSqr(goal)) > WalkMind.NEXT_TILE ? State.GOING : State.THERE;
            }
            case REPLAN -> {
                endWalk();
                mind.goesOn();
                return State.GOING;
            }
            default -> {
                looksWhatIsInTheWay(now);
                endWalk();
                return stuck(now, body.position());
            }
        }
    }

    private State stuck(long now, Vec3 at) {
        State state = mind.stuck(now, at.x, at.y, at.z);
        if (state == State.NO_WAY) cancel();
        return state;
    }

    /** Stuck: the tiles round it nobody can stand on any more, and the one it did not get onto. */
    private void looksWhatIsInTheWay(long now) {
        Level level = body.level();
        BlockPos at = body.blockPosition();
        for (BlockPos each : BlockPos.betweenClosed(at.offset(-LOOKS_ROUND, -LOOKS_UP, -LOOKS_ROUND), at.offset(LOOKS_ROUND, LOOKS_UP, LOOKS_ROUND))) {
            NavNode tile = on.graph.nodeAt(each.getX(), each.getY(), each.getZ());
            if (tile == null || tile.portal || tile.climb || tile.openTrapdoor || !tile.isRoutable() || !level.hasChunkAt(each)) continue;
            NavGraph.StandingCandidate stands = NavGraph.standingCandidate(level, tile.feetPos());
            if (!stands.surface() || !stands.headroom()) blocked.put(tile.feetPos().asLong(), now + REMEMBERS);
        }
        if (!walk.stuckOffRoute() && walk.currentWaypoint() != null) blocked.put(walk.currentWaypoint().asLong(), now + REMEMBERS);
    }

    private Set<Long> avoidedNow(long now) {
        if (blocked.isEmpty()) return avoided;
        blocked.values().removeIf(until -> until < now);
        Set<Long> all = new HashSet<>(avoided);
        all.addAll(blocked.keySet());
        return Set.copyOf(all);
    }

    private RouteRules routeRules(NavGraph graph, long now) {
        int mood = rules.ways().mood();
        if (routeRules == null || rulesOf.get() != graph || rulesMood != mood || now - rulesAt > RULES_FOR || now < rulesAt) {
            routeRules = rules.ways().on(graph);
            rulesOf = new WeakReference<>(graph);
            rulesMood = mood;
            rulesAt = now;
        }
        return routeRules;
    }

    /** What this body may walk on there now. */
    public RouteRules mayWalkOn(NavGraph graph) { return routeRules(graph, body.level().getGameTime()); }

    private double distance(BlockPos end) {
        double x = end.getX() + 0.5 - body.getX(), z = end.getZ() + 0.5 - body.getZ();
        return Math.sqrt(x * x + z * z);
    }

    private static boolean hasATurn(MinecraftServer server) {
        int now = server.getTickCount();
        if (now != begunIn) {
            begunIn = now;
            begun = 0;
        }
        return begun++ < MOST_A_TICK;
    }

    private void cancel() {
        // This does not stop a search under way, it only lets go of what it finds.
        if (pending != null) pending.cancel(false);
        pending = null;
        next = null;
    }

    /** Ends the way it walks on: the doors behind it shut, but one somebody stands in. */
    private void endWalk() {
        if (walk == null) return;
        walk.closeAllOpenedDoors(body);
        walk = null;
    }

    /** Stops, shuts its doors and forgets where it was going. */
    public void drop() {
        cancel();
        endWalk();
        goal = null;
        on = null;
        partly = false;
        mind.fresh();
    }

    /** The next way is looked for at once, however lately the last one was (it runs for its life, it was put elsewhere). */
    public void planNow() { mind.planNow(); }

    /** Another way than this one: round whatever stands in it, and round its next step with all beside that. */
    public void goesRound() {
        mind.planNow();
        if (walk == null) return;
        long now = body.level().getGameTime();
        looksWhatIsInTheWay(now);
        BlockPos next = walk.currentWaypoint(), at = body.blockPosition();
        if (next != null) for (BlockPos each : BlockPos.betweenClosed(next.offset(-1, -1, -1), next.offset(1, 1, 1))) if (!each.equals(at)) blocked.put(each.asLong(), now + REMEMBERS);
        endWalk();
    }

    /** From here on it looks for a way that goes round these tiles ({@link BlockPos#asLong}), where there is one. */
    public void avoid(Set<Long> tiles) { avoided = Set.copyOf(tiles); }

    /** Whether it takes the way that gets it nearest where none leads there. */
    public boolean takesWhatItGets() { return rules.tiles() > 0; }
    /** Whether the way it walks or has just walked ends only as near as it gets. */
    public boolean isPartly() { return partly; }

    public Why why() { return mind.why(); }
    public boolean isWalking() { return walk != null; }
    public boolean isLooking() { return pending != null; }
    /** The tile the way it walks or has walked ends on. */
    @Nullable public BlockPos end() { return on == null ? null : on.end; }
    /** The walk itself, to look at. */
    @Nullable public MoveToCommand walk() { return walk; }

    /** In a line, for a log or a test. */
    @Override
    public String toString() {
        return mind.state() + (mind.why() == Why.NONE ? "" : " " + mind.why()) + (pending == null ? "" : " looks") + (walk == null ? "" : " walks to " + on.end.toShortString() + " " + walk.debugState(body));
    }

    // =========================================================================
    // Doors nobody shuts
    // =========================================================================

    /** Every tick of the server: shuts doors and gates left open for somebody who stood in them, and those of a body that died or went on its way. */
    static void tickDoors() {
        WITH_DOORS.removeIf(Walker::isDoneWithDoors);
    }

    private boolean isDoneWithDoors() {
        if (body.isRemoved() || !body.isAlive()) {
            cancel();
            // Gone with its land: shutting a door there now would load it again.
            BlockPos at = body.blockPosition();
            if (!body.level().hasChunksAt(at.offset(-DOORS_ROUND, 0, -DOORS_ROUND), at.offset(DOORS_ROUND, 0, DOORS_ROUND))) return true;
            if (walk != null) walk.closeAllOpenedDoors(body);
            walk = null;
            doorsLeftOpen.closeAllOpenedDoors(body);
            return true;
        }
        if (doorsLeftOpen.hasDoors()) doorsLeftOpen.closeVacatedDoors(body);
        return walk == null && !doorsLeftOpen.hasDoors();
    }

    static void forgetAll() {
        WITH_DOORS.clear();
        begunIn = begun = 0;
    }
}
