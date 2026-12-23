package com.alex.test.village.villagers.guard.behavior.patrol;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity.Context;
import com.alex.test.village.brain.Activity.Status;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.brain.OpenGround;
import com.alex.test.village.cartography.MapGround;
import com.alex.test.village.cartography.PatrolRoutes;
import com.alex.test.village.villagers.guard.behavior.GuardActivity;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import com.alex.test.village.villagers.guard.behavior.GuardPostRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A guard walking a patrol drawn on the village map: from stop to stop, a short breather at each, a longer look round
 * at a guard post.
 *
 * <p>The guards of one patrol go in pairs, the second beside the first; several pairs keep apart by waiting at a stop
 * while the next pair ahead is too close. A stop nobody gets to is left out. After a fight the guard goes on from the
 * nearest stop. With no stop to be reached the patrol rests for a while and the guard does what it did without one.
 */
public final class GuardRoutePatrol {

    private static final int PAUSE_TICKS = 20;
    private static final int PAUSE_JITTER_TICKS = 40;
    /** A stop this close to a guard post is watched this long. */
    private static final double POST_NEAR_SQ = 5 * 5;
    private static final int POST_WATCH_TICKS = 20 * 8;
    private static final int BLOCKED_STOP_TICKS = 20 * 60;
    private static final int REST_TICKS = 20 * 20;
    /** Longest wait at one stop for the pair ahead to get away. */
    private static final int MOST_WAIT_TICKS = 20 * 8;
    /** The second of a pair walks this close beside the first, and hurries to it from further off. */
    private static final int BESIDE = 2;
    private static final double APART_SQ = 12 * 12;
    private static final float BRISK = 0.72f;

    private final GuardLookAround lookAround = new GuardLookAround();
    @Nullable private PatrolRoutes.Route route;
    /** The step of the round he walks to or stands at; -1 before he has one. */
    private int at = -1;
    /** The step he was at before a fight. */
    private int before = -1;
    private boolean following;
    @Nullable private MoveActivity move;
    private int pause, waited;
    private long restUntil;
    /** Stops a walk to has failed, until when they are left out. */
    private final Map<Integer, Long> blocked = new HashMap<>();

    /** Whether this guard has a patrol to walk right now. */
    public boolean isWanted(Context ctx) {
        PatrolRoutes.Route given = ctx.mgr().mapOrders().patrols().routeOf(ctx.npc().getNpcId());
        if (given == null) return false;
        if (given != route || at >= 0) return true;
        long now = ctx.level().getGameTime();
        if (now < restUntil) return false;
        // The rest is over: only a stop he can get to is worth leaving a guard post for.
        if (restUntil == 0 || nearest(ctx, new MapGround(ctx.mgr(), ctx.npc().blockPosition())) >= 0) return true;
        restUntil = now + REST_TICKS;
        return false;
    }

    /** One tick of it; FAILED when no stop can be reached. */
    public Status tick(Context ctx, int combatCooldown) {
        if (combatCooldown > 0) return Status.RUNNING;
        PatrolRoutes.Route given = ctx.mgr().mapOrders().patrols().routeOf(ctx.npc().getNpcId());
        if (given == null) return Status.FAILED;
        if (given != route) {
            cancel(ctx);
            route = given;
            before = -1;
            restUntil = 0;
            blocked.clear();
        }
        if (move != null) return walk(ctx);
        if (lookAround.isActive() && lookAround.tick(ctx.npc())) return Status.RUNNING;
        if (pause > 0) {
            pause--;
            return Status.RUNNING;
        }
        GuardRoutePatrol first = first(ctx);
        following = first != null;
        if (first != null) return follow(ctx, first);
        if (at >= 0 && isTooCloseBehind(ctx)) return Status.RUNNING;
        return goOn(ctx);
    }

    /** Stops walking: a fight, a chore, the end of the shift. The way round goes on from the nearest stop. */
    public void cancel(Context ctx) {
        lookAround.stop(ctx.npc());
        if (move != null) move.stop(ctx);
        move = null;
        if (at >= 0) before = at;
        at = -1;
        following = false;
        pause = 0;
        waited = 0;
    }

    private Status walk(Context ctx) {
        Status status = move.tickOuter(ctx);
        if (status == Status.RUNNING) return Status.RUNNING;
        move.stop(ctx);
        move = null;
        RandomSource random = ctx.npc().getRandom();
        if (status == Status.DONE) {
            pause = following ? 5 + random.nextInt(10) : PAUSE_TICKS + random.nextInt(PAUSE_JITTER_TICKS + 1);
            boolean watch = !following && isAtPost(ctx);
            if (watch) pause = POST_WATCH_TICKS;
            if (watch || !following && random.nextFloat() < GuardLookAround.CHANCE) lookAround.start(ctx.npc());
        } else {
            if (!following) blocked.put(route.stopAt(at), ctx.level().getGameTime() + BLOCKED_STOP_TICKS);
            pause = 20 + random.nextInt(20);
        }
        return Status.RUNNING;
    }

    private static boolean isAtPost(Context ctx) {
        BlockPos feet = ctx.npc().blockPosition();
        for (BlockPos post : GuardPostRegistry.get(ctx.level()).validPostPositions(ctx.level(), ctx.mgr())) {
            if (post.distSqr(feet) <= POST_NEAR_SQ) return true;
        }
        return false;
    }

    // =========================================================================
    // The first of a pair, or a guard alone
    // =========================================================================

    private Status goOn(Context ctx) {
        MapGround ground = new MapGround(ctx.mgr(), ctx.npc().blockPosition());
        int cycle = route.cycle();
        int here = at < 0 ? -1 : route.stopAt(at);
        if (at < 0) {
            int nearest = nearest(ctx, ground);
            if (nearest >= 0) {
                setOut(ctx, nearest, ground.stand(route.stopX(route.stopAt(nearest)), route.stopZ(route.stopAt(nearest))));
                return Status.RUNNING;
            }
        }
        for (int step = 1; at >= 0 && step < cycle; step++) {
            int next = Math.floorMod(at + step, cycle), stop = route.stopAt(next);
            if (stop == here || isBlocked(ctx, stop)) continue;
            BlockPos stand = ground.stand(route.stopX(stop), route.stopZ(stop));
            if (stand == null) continue;
            setOut(ctx, next, stand);
            return Status.RUNNING;
        }
        // The only stop there is a way to: he keeps watch there.
        if (here >= 0 && !isBlocked(ctx, here) && ground.stand(route.stopX(here), route.stopZ(here)) != null) {
            pause = POST_WATCH_TICKS;
            lookAround.start(ctx.npc());
            return Status.RUNNING;
        }
        cancel(ctx);
        restUntil = ctx.level().getGameTime() + REST_TICKS;
        return Status.FAILED;
    }

    private void setOut(Context ctx, int step, BlockPos stand) {
        at = step;
        waited = 0;
        move = new MoveActivity(stand, GuardAlertSystem.isOnAlert(ctx.npc()) ? BRISK : VillagerModel.WALK_SPEED);
    }

    /** The step whose stop is nearest; of a stop that comes by twice, the one that comes next on his way round. */
    private int nearest(Context ctx, MapGround ground) {
        BlockPos feet = ctx.npc().blockPosition();
        List<Integer> stops = new ArrayList<>();
        for (int stop = 0; stop < route.stops(); stop++) if (!isBlocked(ctx, stop)) stops.add(stop);
        stops.sort(java.util.Comparator.comparingDouble(stop -> {
            double dx = route.stopX(stop) - feet.getX(), dz = route.stopZ(stop) - feet.getZ();
            return dx * dx + dz * dz;
        }));
        for (int stop : stops) {
            if (ground.stand(route.stopX(stop), route.stopZ(stop)) == null) continue;
            int cycle = route.cycle(), best = stop;
            int back = route.loop() ? stop : Math.floorMod(cycle - stop, cycle);
            if (before >= 0 && Math.floorMod(back - before, cycle) < Math.floorMod(best - before, cycle)) best = back;
            return best;
        }
        return -1;
    }

    private boolean isBlocked(Context ctx, int stop) {
        Long until = blocked.get(stop);
        if (until == null) return false;
        if (ctx.level().getGameTime() < until) return true;
        blocked.remove(stop);
        return false;
    }

    /** Whether another pair on this patrol is so little ahead that he waits a moment. */
    private boolean isTooCloseBehind(Context ctx) {
        int cycle = route.cycle(), pairs = 1, gap = cycle;
        UUID self = ctx.npc().getNpcId();
        for (UUID other : ctx.mgr().mapOrders().patrols().walkersOf(route.id())) {
            GuardRoutePatrol patrol = other.equals(self) ? null : of(ctx, other);
            if (patrol == null || patrol.following) continue;
            pairs++;
            int ahead = Math.floorMod(patrol.at - at, cycle);
            // Both at one stop: one of them goes first.
            if (ahead == 0) ahead = self.toString().compareTo(other.toString()) < 0 ? cycle : 0;
            gap = Math.min(gap, ahead);
        }
        if (pairs < 2 || gap * 2 * pairs >= cycle || waited >= MOST_WAIT_TICKS) return false;
        waited++;
        return true;
    }

    // =========================================================================
    // The second of a pair
    // =========================================================================

    /** The patrol of the guard he walks beside: the one before him on the list, while it is on its way round. */
    @Nullable
    private GuardRoutePatrol first(Context ctx) {
        List<UUID> walkers = new ArrayList<>();
        for (UUID id : ctx.mgr().mapOrders().patrols().walkersOf(route.id())) {
            NpcEntity guard = puppet(ctx, id);
            if (guard == null || !guard.isAlive() || !guard.getProfession().isGuardLike()) continue;
            // Only those on watch now: a night guard gets no sleeping day guard for company.
            if (id.equals(ctx.npc().getNpcId()) || onWatch(ctx, id) != null) walkers.add(id);
        }
        int place = walkers.indexOf(ctx.npc().getNpcId());
        if (place < 0 || place % 2 == 0) return null;
        GuardRoutePatrol first = of(ctx, walkers.get(place - 1));
        return first == null || first.following ? null : first;
    }

    private Status follow(Context ctx, GuardRoutePatrol first) {
        int stop = route.stopAt(first.at);
        boolean there = at >= 0 && at == first.at;
        at = first.at;
        if (there) {
            pause = 5;
            return Status.RUNNING;
        }
        MapGround ground = new MapGround(ctx.mgr(), ctx.npc().blockPosition());
        BlockPos stand = ground.stand(route.stopX(stop), route.stopZ(stop));
        if (stand == null) {
            pause = 20;
            return Status.RUNNING;
        }
        // At the same height: beside the walkway on a wall is the ground below it. Never through the wall into a house.
        BlockPos beside = OpenGround.randomSpot(ctx.mgr(), ctx.mgr().getGraph(), stand, BESIDE, 1, new java.util.Random(),
                ground::isOutside);
        boolean apart = ctx.npc().blockPosition().distSqr(stand) > APART_SQ;
        move = new MoveActivity(beside != null ? beside : stand,
                apart || GuardAlertSystem.isOnAlert(ctx.npc()) ? BRISK : VillagerModel.WALK_SPEED);
        return Status.RUNNING;
    }

    /** What another guard is doing on this same patrol; null while it fights, eats or sleeps. */
    @Nullable
    private GuardRoutePatrol of(Context ctx, UUID guard) {
        GuardActivity watch = onWatch(ctx, guard);
        if (watch == null) return null;
        GuardRoutePatrol patrol = watch.routePatrol();
        return patrol.route == route && patrol.at >= 0 ? patrol : null;
    }

    /** The watch a guard keeps now, or null while it sleeps, eats or does something else. */
    @Nullable
    private static GuardActivity onWatch(Context ctx, UUID guard) {
        VillagerModel model = ctx.mgr().getModel(guard);
        return model != null && model.brain().currentActivity() instanceof GuardActivity watch ? watch : null;
    }

    @Nullable
    private static NpcEntity puppet(Context ctx, UUID id) {
        VillagerModel model = ctx.mgr().getModel(id);
        return model == null ? null : model.puppet();
    }
}
