package com.alex.test.village.golem.walk;

import com.alex.test.village.NavGraph;
import com.alex.test.village.WalkFeel;
import com.alex.test.village.follow.LinePursuit;
import com.alex.test.village.follow.RouteLine;
import com.alex.test.village.follow.RouteTile;
import com.alex.test.village.follow.Step;
import com.alex.test.village.follow.StepKind;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * How an iron golem walks (golem walking, round 4): over the places its whole body fits on ({@link WideNet}), along their middle, corners cut only where
 * there is room, by our own line and steering. The way is planned on a worker; it goes on by the old way until the new one is there.
 */
final class WideWalk {

    enum Status { GOING, THERE, NO_WAY }

    /** The line keeps half a block to every side of its middle inside places that are free: with the line's own margin that is the 2 by 2 places round it. */
    /** How far beside the spot a walk may end; and one that has to get right up to it. */
    static final double GOAL_FAR = 3, CLOSE = 1.1, GOAL_NEAR = 12;
    private static final double LINE_HALF = 0.5 - RouteLine.MARGIN;
    private static final double ON_IT = 1.2, ON_IT_Y = 1.3, GOAL_OFF = 2.5, BACK_ON = 5, BACK_ON_Y = 4, BACK_ASHORE = 14;
    private static final int PLAN_EVERY = 20, PLAN_CLOSE = 8, WAITS_FOR_MAP = 200;
    private static final double MOVED_SQR = 9, MOVED_CLOSE_SQR = 1.5, CLOSE_SQR = 8 * 8;
    private static final double GAIN = 0.3, OFF_LINE = 1.5, NEAR_THE_END = 1.2, AT_THEM = 1.3;
    private static final int STILL = 40, OFF_LINE_TICKS = 10, END_TICKS = 12, LETS_PASS = 30, STUCK_MOST = 4;
    private static final double STRAIGHT_FROM = 10, STRAIGHT_REACH = 1.8;
    private static final int STRAIGHT_LOOKS = 4, STRAIGHT_AGAIN = 60;
    private static final long AVOIDS = 600;
    /** A part of the ground smaller than this may have ways down out of it that do not lead back. */
    private static final int SMALL_PART = 400;

    private record Planned(WideNet.Way way, RouteLine line) {}

    private final PathfinderMob golem;
    @Nullable private Vec3 goal;
    @Nullable private WideNet.Place end;
    @Nullable private CompletableFuture<Planned> pending;
    private long plannedAt = Long.MIN_VALUE / 2;
    /** It could not get there last time: the way it is on ends where it gets nearest. */
    private boolean partly;
    @Nullable private RouteLine line;
    @Nullable private LinePursuit pursuit;
    private List<WideNet.Place> places = List.of();
    private double base;
    private int still, offLine, stuck, waits, letsPass, letPassed;
    /** Places it got stuck before, each until when. */
    private final Long2LongOpenHashMap avoid = new Long2LongOpenHashMap();
    /** Not on any place: straight to the nearest one. */
    @Nullable private Vec3 back;
    private int backFor;
    private boolean elsewhere;
    // Straight at somebody.
    private boolean straight;
    private long straightLook;
    private int straightStill;
    private Vec3 straightFrom = Vec3.ZERO;

    WideWalk(PathfinderMob golem) { this.golem = golem; }

    // ---- what the front door asks ----------------------------------------------------------------------------------

    @Nullable
    static WideNet.Place standsOn(PathfinderMob golem, WideNet net) {
        return net.nearest(golem.getX(), golem.getY(), golem.getZ(), ON_IT, ON_IT_Y, p -> true);
    }

    private static double backOn(PathfinderMob golem) { return golem.isInWater() ? BACK_ASHORE : BACK_ON; }

    /** Whether it stands on a place or gets to one by itself ({@link #backOn}). */
    static boolean canStart(PathfinderMob golem, WideNet net) {
        return standsOn(golem, net) != null || net.nearest(golem.getX(), golem.getY(), golem.getZ(), backOn(golem), golem.isInWater() ? BACK_ASHORE : BACK_ON_Y, p -> true) != null;
    }

    /** Where it would go to for that spot: the nearest place it can get to; null: none. */
    @Nullable
    static WideNet.Place goalFor(PathfinderMob golem, WideNet net, Vec3 to, double far) {
        double off = far > GOAL_FAR ? GOAL_OFF * 3 : GOAL_OFF;
        WideNet.Place from = standsOn(golem, net);
        if (from == null && (from = net.nearest(golem.getX(), golem.getY(), golem.getZ(), backOn(golem), golem.isInWater() ? BACK_ASHORE : BACK_ON_Y, p -> true)) == null) return null;
        int part = net.part(from);
        WideNet.Place near = net.nearest(to.x, to.y, to.z, far, off, p -> net.part(p) == part);
        return near != null || net.sizeOf(part) >= SMALL_PART ? near : net.nearest(to.x, to.y, to.z, far, off, p -> true);
    }

    /** Whether that spot lies on the ground it stands on itself. */
    static boolean reaches(PathfinderMob golem, WideNet net, Vec3 to, double far) {
        WideNet.Place from = standsOn(golem, net);
        if (from == null) from = net.nearest(golem.getX(), golem.getY(), golem.getZ(), backOn(golem), golem.isInWater() ? BACK_ASHORE : BACK_ON_Y, p -> true);
        if (from == null) return false;
        int part = net.part(from);
        return net.nearest(to.x, to.y, to.z, far, GOAL_OFF, p -> net.part(p) == part) != null;
    }

    // ---- walking ----------------------------------------------------------------------------------------------------

    /** One tick towards a spot in the world; {@code moving}: somebody who walks about. */
    Status tick(NavGraph graph, Vec3 to, double speed, boolean moving) {
        ServerLevel level = (ServerLevel) golem.level();
        long now = level.getGameTime();
        WideGround ground = WideGround.of(graph, golem.getScale());
        WideNet net = ground.net();
        if (net == null || !net.has(golem.getBlockX(), golem.getBlockZ())) return ++waits > WAITS_FOR_MAP ? Status.NO_WAY : Status.GOING;
        waits = 0;
        if (goal == null) drop();
        // Somewhere else: it goes on by the old way until the new one is there.
        if (!moving && goal != null && goal.distanceToSqr(to) > 0.01) {
            elsewhere = true;
            stuck = 0;
        }
        goal = to;
        double dx = to.x - golem.getX(), dz = to.z - golem.getZ();
        if (moving && dx * dx + dz * dz < AT_THEM * AT_THEM && Math.abs(to.y - golem.getY()) < 2) return Status.THERE;
        WideNet.Place from = standsOn(golem, net);
        if (from == null) return backOn(net, speed);
        back = null;
        take(now);
        plan(net, from, to, moving, now);
        if (line == null) return pending != null || stuck < STUCK_MOST ? Status.GOING : Status.NO_WAY;
        return go(level, ground, to, speed, moving, now);
    }

    /**
     * Straight at somebody near with open level ground between (round 5): true while it does. The last bit, where they may stand in a corner too
     * narrow for it, is not asked for.
     */
    boolean straightAt(NavGraph graph, Entity who, double speed) {
        long now = golem.level().getGameTime();
        if (now >= straightLook) {
            straightLook = now + STRAIGHT_LOOKS;
            boolean was = straight;
            straight = isOpenTo(WideGround.of(graph, golem.getScale()).net(), who);
            if (straight && !was) {
                straightFrom = golem.position();
                straightStill = 0;
                leave();
                back = null;
            }
        }
        if (!straight) return false;
        if (golem.position().distanceToSqr(straightFrom) > 0.25) {
            straightFrom = golem.position();
            straightStill = 0;
        } else if (++straightStill > STILL && !isNextTo(who)) {
            straight = false;
            straightLook = now + STRAIGHT_AGAIN;
            return false;
        }
        if (isNextTo(who)) golem.getMoveControl().setWantedPosition(golem.getX(), golem.getY(), golem.getZ(), speed);
        else golem.getMoveControl().setWantedPosition(who.getX(), golem.getY(), who.getZ(), speed);
        return true;
    }

    private boolean isNextTo(Entity who) { return sqr(who.getX() - golem.getX(), who.getZ() - golem.getZ()) < AT_THEM * AT_THEM; }

    private boolean isOpenTo(@Nullable WideNet net, Entity who) {
        double dx = who.getX() - golem.getX(), dz = who.getZ() - golem.getZ(), far = Math.sqrt(dx * dx + dz * dz);
        if (net == null || far > STRAIGHT_FROM || Math.abs(who.getY() - golem.getY()) > 1.2) return false;
        WideNet.Place from = standsOn(golem, net);
        if (from == null || Math.abs(from.stand() - golem.getY()) > 0.6) return false;
        double share = far < STRAIGHT_REACH ? 0 : (far - STRAIGHT_REACH) / far;
        return RouteLine.sweepClear(golem.getX() - 0.5, golem.getZ() - 0.5, golem.getX() - 0.5 + dx * share, golem.getZ() - 0.5 + dz * share, 0.45, (x, z) -> net.open(x, z, from.stand()));
    }

    private void take(long now) {
        if (pending == null || !pending.isDone()) return;
        Planned done = pending.isCompletedExceptionally() ? null : pending.getNow(null);
        pending = null;
        if (done == null) {
            stuck++;
            return;
        }
        places = done.way.places();
        partly = !done.way.whole();
        line = done.line;
        pursuit = new LinePursuit(line, (ax, az, bx, bz, corner) -> RouteLine.sweepClear(ax, az, bx, bz, 0.5, (x, z) -> isOpen(x, z, line.tile(corner).stand())));
        base = 0;
        still = offLine = 0;
    }

    @Nullable private WideNet planNet;

    private boolean isOpen(int x, int z, double stand) { return planNet != null && planNet.open(x, z, stand); }

    private void plan(WideNet net, WideNet.Place from, Vec3 to, boolean moving, long now) {
        if (pending != null) return;
        boolean close = golem.position().distanceToSqr(to) < CLOSE_SQR;
        boolean anew = line == null || elsewhere || moving && end != null && now - plannedAt >= (close ? PLAN_CLOSE : PLAN_EVERY)
                && sqr(end.middleX() - to.x, end.middleZ() - to.z) > (close ? MOVED_CLOSE_SQR : MOVED_SQR);
        if (!anew || line == null && !elsewhere && now - plannedAt < PLAN_CLOSE) return;
        plannedAt = now;
        elsewhere = false;
        WideNet.Place target = goalFor(golem, net, to, GOAL_FAR);
        if (target == null && WalkFeel.golemNoWay) target = goalFor(golem, net, to, GOAL_NEAR);
        if (target == null) {
            stuck = STUCK_MOST;
            return;
        }
        end = target;
        planNet = net;
        avoid.values().removeIf((long until) -> until < now);
        LongOpenHashSet closed = new LongOpenHashSet(avoid.keySet());
        WideNet.Place goal = target;
        pending = CompletableFuture.supplyAsync(() -> {
            WideNet.Way way = net.find(from, goal, id -> closed.contains(WideNet.spot(id)));
            return new Planned(way, line(way.places(), net));
        });
    }

    /** The line along the middle of the places, straightened where all round it is level and free. */
    static RouteLine line(List<WideNet.Place> places, WideNet net) {
        List<RouteTile> tiles = new ArrayList<>(places.size());
        for (int i = 0; i < places.size(); i++) {
            WideNet.Place p = places.get(i);
            double rise = i + 1 < places.size() ? places.get(i + 1).stand() - p.stand() : 0, came = i > 0 ? p.stand() - places.get(i - 1).stand() : 0;
            tiles.add(new RouteTile(p.x(), p.z(), p.stand(), p.edge() || Math.abs(rise) > RouteLine.FLAT || Math.abs(came) > RouteLine.FLAT, new Step(StepKind.WALK, rise, 0.5)));
        }
        return RouteLine.build(tiles, net::open, LINE_HALF);
    }

    private Status go(ServerLevel level, WideGround ground, Vec3 to, double speed, boolean moving, long now) {
        // The line's own middle of a tile is half a block short of the middle of 2 by 2.
        pursuit.update(golem.getX() - 0.5, golem.getZ() - 0.5);
        WideNet.Place last = places.get(places.size() - 1);
        boolean level2 = Math.abs(golem.getY() - last.stand()) < 1.1;
        if (pursuit.done() && level2) return arrived(to, moving);
        if (letsPass > 0) {
            letsPass--;
            golem.getMoveControl().setWantedPosition(golem.getX(), golem.getY(), golem.getZ(), speed);
            return Status.GOING;
        }
        if (golem.isInWater() && golem.getY() < line.tile(Math.min(pursuit.segment() + 1, line.points() - 1)).stand() - 0.1) golem.getJumpControl().jump();
        golem.getMoveControl().setWantedPosition(pursuit.aimX() + 0.5, golem.getY(), pursuit.aimZ() + 0.5, speed);

        if (pursuit.progress() >= base + GAIN) {
            base = pursuit.progress();
            still = letPassed = 0;
            if (base > 3) stuck = 0;
        } else still++;
        if (still >= END_TICKS && pursuit.remaining() + pursuit.offLine() < NEAR_THE_END && level2) return arrived(to, moving);
        offLine = pursuit.offLine() > OFF_LINE ? offLine + 1 : 0;
        if (offLine >= OFF_LINE_TICKS) {
            leave();
            plannedAt = Long.MIN_VALUE / 2;
            return Status.GOING;
        }
        if (still < STILL) return Status.GOING;
        still = 0;
        if (WalkFeel.golemNoWay && letPassed < 2 && somebodyAhead(level)) {
            letPassed++;
            letsPass = LETS_PASS;
            return Status.GOING;
        }
        // Whatever stops it there the map does not know: read it again, and round it for a while.
        ground.reread(golem.blockPosition());
        int at = line.tileIndex(pursuit.segment());
        double px = golem.getX() - 1, pz = golem.getZ() - 1;
        int nearest = at;
        for (int i = at; i <= Math.min(places.size() - 1, line.tileIndex(Math.min(pursuit.segment() + 1, line.points() - 1))); i++)
            if (sqr(places.get(i).x() - px, places.get(i).z() - pz) < sqr(places.get(nearest).x() - px, places.get(nearest).z() - pz)) nearest = i;
        for (int i = nearest + 1; i <= Math.min(places.size() - 2, nearest + 2); i++) avoid.put(WideNet.spot(places.get(i).id()), now + AVOIDS);
        leave();
        plannedAt = Long.MIN_VALUE / 2;
        return ++stuck >= STUCK_MOST ? Status.NO_WAY : Status.GOING;
    }

    private Status arrived(Vec3 to, boolean moving) {
        boolean onlyNear = partly;
        leave();
        // As near as it gets, but not there.
        if (onlyNear || !moving && end != null && sqr(end.middleX() - to.x, end.middleZ() - to.z) > (GOAL_FAR + 1) * (GOAL_FAR + 1)) return Status.NO_WAY;
        return moving && end != null && sqr(end.middleX() - to.x, end.middleZ() - to.z) > MOVED_SQR ? Status.GOING : Status.THERE;
    }

    private boolean somebodyAhead(ServerLevel level) {
        double dx = pursuit.aimX() + 0.5 - golem.getX(), dz = pursuit.aimZ() + 0.5 - golem.getZ(), far = Math.max(1e-3, Math.sqrt(dx * dx + dz * dz));
        AABB box = golem.getBoundingBox().move(dx / far * 0.5, 0, dz / far * 0.5);
        return !level.getEntitiesOfClass(LivingEntity.class, box, one -> one != golem && one.isAlive() && !one.isSpectator()).isEmpty();
    }

    /** Pushed into a lane too narrow for it, up on something, in the water: straight to the nearest place it can stand on. */
    private Status backOn(WideNet net, double speed) {
        long now = golem.level().getGameTime();
        avoid.values().removeIf((long until) -> until < now);
        if (back == null || backFor % 40 == 0) {
            WideNet.Place near = net.nearest(golem.getX(), golem.getY(), golem.getZ(), backOn(golem), golem.isInWater() ? BACK_ASHORE : BACK_ON_Y, p -> !avoid.containsKey(WideNet.spot(p.id()))
                    && !com.alex.test.village.walk.Footing.crossesLava(golem, new Vec3(p.middleX(), p.stand(), p.middleZ())));
            if (near == null) return ++backFor > 200 ? Status.NO_WAY : Status.GOING;
            if (back != null && backFor > 0) avoid.put(WideNet.spot(near.id()), golem.level().getGameTime() + 200);
            back = new Vec3(near.middleX(), near.stand(), near.middleZ());
        }
        if (++backFor > 400) {
            backFor = 0;
            back = null;
            return Status.NO_WAY;
        }
        if (golem.isInWater()) golem.getJumpControl().jump();
        golem.getMoveControl().setWantedPosition(back.x, back.y, back.z, speed);
        return Status.GOING;
    }

    private static double sqr(double x, double z) { return x * x + z * z; }

    private void leave() {
        line = null;
        pursuit = null;
        places = List.of();
    }

    /** Stops and forgets where it was going; the places it got stuck at it knows for a while yet. */
    void drop() {
        if (pending != null) pending.cancel(false);
        pending = null;
        leave();
        goal = null;
        end = null;
        back = null;
        planNet = null;
        partly = elsewhere = straight = false;
        stuck = waits = letsPass = letPassed = backFor = 0;
        plannedAt = Long.MIN_VALUE / 2;
    }

    String state() {
        return "stuck " + stuck + " still " + still + (pending != null ? " plans" : "") + (line == null ? " no line" : " at " + Mth.floor(pursuit.progress()) + "/" + Mth.floor(line.length())) + (partly ? " partly" : "") + (back != null ? " back on " + back : "") + " avoids " + avoid.size();
    }
}
