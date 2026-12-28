package com.alex.test.village.golem.walk;

import com.alex.test.mixin.MobNavigationAccessor;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.NavReachability;
import com.alex.test.village.RouteRules;
import com.alex.test.village.VillageManager;
import com.alex.test.village.WalkFeel;
import com.alex.test.village.building.Building;
import com.alex.test.village.golem.GolemKind;
import com.alex.test.village.golem.copper.CopperGolemEntity;
import com.alex.test.village.golem.copper.errand.CopperMapWalk;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * The front door of a golem's walking: every goal, Minecraft's too, goes on asking {@code getNavigation()}, and here the walk is given to the village's own
 * map ({@link CopperMapWalk}). A big golem has a map of its own ({@link WideWalk}).
 * What is still given to Minecraft (whoever stands off the map) is counted ({@link GolemWalkTally}). Plan: docs/features/golems/2026-12-27-golem-pathfinding.plan.md
 */
public final class GolemNavigation extends GroundPathNavigation {

    /** As {@link CopperMapWalk}: how far off the map golem and end may be. */
    private static final int GOAL_SNAP = 3, START_XZ = 1, START_Y = 2;
    private static final double SAME_WALK_SQR = 9, ARRIVED = 2, STRAIGHT_THERE_SQR = 0.25;
    /** This near to somebody a big golem can hit them. */
    private static final double IN_REACH = 2.2;
    private static final int STILL_TICKS = 100, STROLL_TRIES = 6, NEAR_SNAP = 8, BACK_ON = 6, BACK_ASHORE = 14, BACK_ON_TICKS = 300, READS_ON = 100, NO_WAY_TICKS = 60, WADES = 200, SWIMS_FOR = 120, SWIMS_A_BLOCK = 60, DIRECTIONS = 5, SHORES_TICKS = 1200, SAME_SHORE = 3, STAGE_EDGE = 6, STAGE_Y = 24, STAGE_LEAST = 4;

    /** A way on the village map: only its end is known here, the rest is the walker's. */
    private static final class MapPath extends Path {
        final Vec3 aim;
        final NavGraph graph;
        /** Only a stretch of the way. */
        final boolean stage;
        MapPath(BlockPos end, Vec3 aim, boolean whole, NavGraph graph) { this(end, aim, whole, graph, false); }
        MapPath(BlockPos end, Vec3 aim, boolean whole, NavGraph graph, boolean stage) {
            super(new java.util.ArrayList<>(List.of(new Node(end.getX(), end.getY(), end.getZ()))), end, whole);
            this.aim = aim;
            this.graph = graph;
            this.stage = stage;
        }
    }

    private final PathfinderMob golem;
    private final GolemKind kind;
    private final Supplier<VillageManager> village;
    private final CopperMapWalk map;
    private final WideWalk wide;
    private boolean opensDoors;

    /** Where its walk on the map goes; null: none. */
    @Nullable private BlockPos end;
    /** The exact spot, for a big golem. */
    @Nullable private Vec3 aim;
    /** The map this walk goes by. */
    @Nullable private NavGraph on;
    /** The map it was last asked about, read on in for a while: "no way" may only mean that it is not read so far. */
    @Nullable private NavGraph asked;
    private long askedUntil;
    private boolean stage;
    /** Whom a big golem walks to. */
    @Nullable private Entity whom;
    /** Led by somebody where there is no map: simply towards them. */
    // Or no way home but through the water: {@code wades} ticks more.
    private int wades;
    private boolean overMagma;
    @Nullable private Vec3 straight;
    private boolean moving, foundNoWay;
    /** The walker stops Minecraft's walk before its own steps: that is not somebody ending this one. */
    private boolean stepping;
    private int offFor;
    @Nullable private NavNode offNode;
    @Nullable private Vec3 offTo;
    /** Banks it swam to; for a while no other beside them. */
    private final java.util.ArrayList<BlockPos> shores = new java.util.ArrayList<>();
    private long shoresUntil;
    /** The water it swims through to there, tile by tile. */
    private final java.util.ArrayDeque<Vec3> swim = new java.util.ArrayDeque<>();
    private int swimsFor;
    private boolean offWet;
    private int wetUntil;
    private double shoreTop;

    // What is counted of the walk it is on.
    @Nullable private BlockPos walkTo;
    private GolemWalkTally.Way way = GolemWalkTally.Way.MINECRAFT;
    @Nullable private Vec3 stoodAt;
    /** A small golem has just found no way there (a shut door, a ladder): not looked for again at once. */
    @Nullable private BlockPos noWayTo;
    private long noWayUntil;
    private int stoodFor;

    public GolemNavigation(PathfinderMob golem, Level level, Supplier<VillageManager> village) {
        super(golem, level);
        this.golem = golem;
        this.village = village;
        kind = golem instanceof IronGolem ? GolemKind.IRON : golem instanceof CopperGolemEntity ? GolemKind.COPPER : GolemKind.SNOW;
        map = new CopperMapWalk(golem, () -> opensDoors || isInARoom());
        wide = new WideWalk(golem);
    }

    /** Minecraft's own golems are given it once they have a home; whatever was set on the old one stays. */
    public static void install(PathfinderMob golem, Supplier<VillageManager> village) {
        if (golem.level().isClientSide() || golem.getNavigation() instanceof GolemNavigation || !(golem.getNavigation() instanceof GroundPathNavigation old)) return;
        GolemNavigation own = new GolemNavigation(golem, golem.level(), village);
        own.setCanFloat(old.canFloat());
        own.setCanPassDoors(old.canPassDoors());
        ((MobNavigationAccessor) golem).towntopia$setNavigation(own);
    }

    // =========================================================================
    // Whose walk it is
    // =========================================================================

    /** Whether golems of its kind walk by the village map at all. */
    private boolean walksByMap() {
        return switch (kind) {
            case COPPER -> WalkFeel.golemNav;
            case SNOW -> WalkFeel.golemSnow;
            default -> WalkFeel.golemWide;
        };
    }

    /** The map its walks from here go by: the village's, outside of it a small one of the ground there; null: none. */
    @Nullable
    private NavGraph graph() { return graph(null); }

    /** The same for a walk to somewhere: a way out of the village needs a map that lies across the border. */
    @Nullable
    private NavGraph graph(@Nullable BlockPos to) {
        NavGraph graph = villageGraph();
        if (graph == null || !(level instanceof ServerLevel server)) return null;
        boolean within = isWithin(graph, golem.blockPosition());
        if (WalkFeel.golemField && (!within || to != null && !isWithin(graph, to))) {
            NavGraph field = FieldMap.round(server, golem.blockPosition());
            if (field != null) return field;
        }
        if (!within) return null;
        // Beside every tile it goes back to one by itself (round 6).
        if (WalkFeel.golemNoWay) return graph;
        if (kind == GolemKind.IRON) return isOnTheWideMap(graph) ? graph : null;
        return graph.nearestRoutable(NavGraph.routeStart(graph, golem), START_XZ, START_Y) == null ? null : graph;
    }

    @Nullable
    private NavGraph villageGraph() {
        VillageManager home = walksByMap() ? village.get() : null;
        return home == null ? null : home.getGraph();
    }

    private static boolean isWithin(NavGraph graph, BlockPos at) {
        return at.getX() >= graph.getBoundsMinX() && at.getX() <= graph.getBoundsMaxX() && at.getZ() >= graph.getBoundsMinZ() && at.getZ() <= graph.getBoundsMaxZ();
    }

    private boolean isOnTheWideMap(NavGraph graph) {
        int x = golem.getBlockX(), z = golem.getBlockZ();
        WideNet net = WideGround.of(graph, golem.getScale()).net();
        return net == null || !net.has(x, z) || WideWalk.canStart(golem, net);
    }

    /** Shut in somewhere it did not mean to be, it may let itself out. */
    private boolean isInARoom() {
        VillageManager home = village.get();
        if (home == null) return false;
        BlockPos at = golem.blockPosition();
        for (Building building : home.getBuildings()) if (building.isInRoom(at) && !level.canSeeSky(at)) return true;
        return false;
    }

    @Override
    public void setCanOpenDoors(boolean may) {
        super.setCanOpenDoors(may);
        opensDoors = may;
    }

    /** Every way that is asked for comes through here. */
    @Override
    @Nullable
    protected Path createPath(Set<BlockPos> targets, int regionOffset, boolean offsetUpward, int accuracy, float followRange) {
        long began = System.nanoTime();
        BlockPos first = targets.isEmpty() ? null : targets.iterator().next();
        NavGraph graph = level.isClientSide() ? null : graph(first);
        if (graph != null && kind == GolemKind.IRON) {
            asked = graph;
            askedUntil = level.getGameTime() + READS_ON;
        }
        // No map there yet: it waits a moment for one.
        boolean ours = graph != null || !level.isClientSide() && waitsForAMap();
        Path found;
        if (graph == null && ours) found = null;
        else if (graph == null) found = super.createPath(targets, regionOffset, offsetUpward, accuracy, followRange);
        else found = onTheMap(graph, targets);
        GolemWalkTally.Way by = ours ? GolemWalkTally.Way.OWN : GolemWalkTally.Way.MINECRAFT;
        GolemWalkTally.time(kind, by, System.nanoTime() - began);
        if (found == null) GolemWalkTally.note(kind, by, GolemWalkTally.What.NO_WAY);
        return found;
    }

    /** Lives in a village and has no map where it stands: whether it waits for one instead of taking a way of Minecraft's. */
    private boolean waitsForAMap() {
        if (!walksByMap() || village.get() == null) return false;
        NavGraph graph = villageGraph();
        return graph == null ? WalkFeel.golemNoWay || WalkFeel.golemField : isWithin(graph, golem.blockPosition()) ? WalkFeel.golemNoWay : WalkFeel.golemField;
    }

    /** Minecraft makes its way anew when a block changes beside it: ours are looked after by their walkers. */
    @Override
    public void recomputePath() {
        if (level.isClientSide() || !walksByMap() || village.get() == null) super.recomputePath();
    }

    /** It lies beyond the map: a stretch that way, to be asked for again from there. */
    @Nullable
    private Path aStage(NavGraph graph, BlockPos to) {
        double dx = to.getX() + 0.5 - golem.getX(), dz = to.getZ() + 0.5 - golem.getZ(), share = 1;
        if (dx != 0) share = Math.min(share, ((dx > 0 ? graph.getBoundsMaxX() - STAGE_EDGE : graph.getBoundsMinX() + STAGE_EDGE) - golem.getX()) / dx);
        if (dz != 0) share = Math.min(share, ((dz > 0 ? graph.getBoundsMaxZ() - STAGE_EDGE : graph.getBoundsMinZ() + STAGE_EDGE) - golem.getZ()) / dz);
        if (share * Math.sqrt(dx * dx + dz * dz) < STAGE_LEAST) return null;
        BlockPos at = BlockPos.containing(golem.getX() + dx * share, golem.getY(), golem.getZ() + dz * share);
        BlockPos start = start(graph);
        if (start == null) return null;
        NavNode near = graph.nearestRoutable(at, STAGE_EDGE, STAGE_Y, node -> NavReachability.canReach(graph, start, node.feetPos()));
        if (near == null || near.feetPos().distManhattan(start) < STAGE_LEAST) return null;
        Vec3 spot = Vec3.atBottomCenterOf(near.feetPos());
        WideNet net = kind == GolemKind.IRON ? WideGround.of(graph, golem.getScale()).net() : null;
        if (net != null) {
            WideNet.Place place = WideWalk.goalFor(golem, net, spot, WideWalk.GOAL_NEAR);
            if (place == null || Math.abs(place.middleX() - golem.getX()) + Math.abs(place.middleZ() - golem.getZ()) < STAGE_LEAST) return null;
            spot = new Vec3(place.middleX(), place.stand(), place.middleZ());
        }
        return new MapPath(near.feetPos(), spot, false, graph, true);
    }

    /** The tile its walk starts from: its own, or the one it goes back to first; null: none near. */
    @Nullable
    private BlockPos start(NavGraph graph) {
        BlockPos at = NavGraph.routeStart(graph, golem);
        if (graph.nearestRoutable(at, START_XZ, START_Y) != null) return at;
        NavNode back = graph.nearestRoutable(at, backOn(), backOn());
        return back == null ? null : back.feetPos();
    }

    /** The shore may be a good way off. */
    private int backOn() { return golem.isInWater() ? BACK_ASHORE : BACK_ON; }

    /** Beside every tile (in deep water, on a hedge, pushed off the edge): straight to the nearest, jumping where it has to. True while it does. */
    private boolean backOnTheMap(NavGraph graph) {
        if (!WalkFeel.golemNoWay) return false;
        // In the water the shore beside it is not the ground it stands on.
        boolean wet = isSwimming();
        if ((wet ? graph.nearestRoutable(golem.blockPosition(), 0, 1) : graph.nearestRoutable(NavGraph.routeStart(graph, golem), START_XZ, START_Y)) != null) {
            offFor = 0;
            return false;
        }
        if (wet && !offWet) offFor = 0;
        offWet = wet;
        if (wet ? offFor++ == 0 || offFor > swimsFor : offFor++ % 40 == 0) {
            if (wet) offFor = 1;
            // So long and still not there: another one next.
            NavNode last = offNode;
            offNode = wet ? null : graph.nearestRoutable(golem.blockPosition(), backOn(), backOn(), node -> node != last);
            offTo = wet ? landing(golem.position()) : offNode == null ? null : new Vec3(offNode.x + 0.5, offNode.standY, offNode.z + 0.5);
        }
        if (offTo == null || !wet && offFor > BACK_ON_TICKS) {
            offFor = 0;
            stop();
            foundNoWay = true;
            return true;
        }
        if (golem.isInWater() || golem.horizontalCollision && golem.onGround()) golem.getJumpControl().jump();
        steer(offTo);
        return true;
    }

    /** In the water the next bit of the way round its bends, else the end. */
    private Vec3 nextStroke(Vec3 to) {
        if (!isSwimming()) return to;
        while (!swim.isEmpty() && swim.peekFirst().subtract(golem.position()).horizontalDistanceSqr() < 0.16) swim.pollFirst();
        return swim.isEmpty() ? to : swim.peekFirst();
    }

    /** Straight there. Minecraft turns a body that jumps only once it is on the ground again: one that swims would go on for ever the way it looked. */
    private void steer(Vec3 end) {
        Vec3 to = nextStroke(end);
        golem.getMoveControl().setWantedPosition(to.x, to.y, to.z, speedModifier);
        double dx = to.x - golem.getX(), dz = to.z - golem.getZ();
        if (isSwimming() && dx * dx + dz * dz > 0.01) golem.setYRot(Mth.approachDegrees(golem.getYRot(), (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90, 30));
    }

    /** In the water, or only just up out of it with a jump. */
    private boolean isSwimming() {
        if (!golem.isInWater()) return golem.tickCount < wetUntil && !golem.onGround();
        wetUntil = golem.tickCount + 20;
        // Where the water over it ends: out of it a golem climbs one block, no cliff.
        BlockPos at = golem.blockPosition();
        while (!level.getFluidState(at.above()).isEmpty()) at = at.above();
        shoreTop = at.getY() + 2.05;
        return true;
    }

    @Nullable
    private Path onTheMap(NavGraph graph, Set<BlockPos> targets) {
        for (BlockPos to : targets) if (!isWithin(graph, to)) return aStage(graph, to);
        if (kind == GolemKind.IRON) {
            for (BlockPos to : targets) if (reaches(graph, Vec3.atBottomCenterOf(to), WalkFeel.golemNoWay ? IN_REACH : WideWalk.GOAL_FAR)) return new MapPath(to.immutable(), Vec3.atBottomCenterOf(to), true, graph);
            // No way right to it: as near as it gets.
            if (WalkFeel.golemNoWay) for (BlockPos to : targets) if (canWalk(graph, Vec3.atBottomCenterOf(to), WideWalk.GOAL_NEAR)) return new MapPath(to.immutable(), Vec3.atBottomCenterOf(to), false, graph);
            return null;
        }
        BlockPos start = start(graph);
        if (start == null) return null;
        if (noWayTo != null && level.getGameTime() < noWayUntil) for (BlockPos to : targets) if (to.distSqr(noWayTo) <= 4) return null;
        for (BlockPos to : targets) {
            NavNode near = graph.nearestRoutable(to, GOAL_SNAP, GOAL_SNAP);
            if (near != null && NavReachability.canReach(graph, start, near.feetPos())) return new MapPath(to.immutable(), Vec3.atBottomCenterOf(to), true, graph);
        }
        if (WalkFeel.golemNoWay) for (BlockPos to : targets) {
            NavNode near = graph.nearestRoutable(to, NEAR_SNAP, NEAR_SNAP, node -> NavReachability.canReach(graph, start, node.feetPos()));
            if (near != null) return new MapPath(near.feetPos(), Vec3.atBottomCenterOf(near.feetPos()), false, graph);
        }
        return null;
    }

    /** Right there over ground that joins its own; {@link #canWalk} also says yes for a way down out of a small part. */
    private boolean reaches(NavGraph graph, Vec3 to, double far) {
        WideNet net = WideGround.of(graph, golem.getScale()).net();
        return net == null || WideWalk.reaches(golem, net, to, far);
    }

    private boolean canWalk(NavGraph graph, Vec3 to, double far) {
        WideNet net = WideGround.of(graph, golem.getScale()).net();
        return net == null || WideWalk.goalFor(golem, net, to, far) != null;
    }

    /** Whether a big golem gets right up to that spot; the last bit, less than a block, its goal goes by itself. */
    public boolean canWalkTo(Vec3 spot) {
        NavGraph graph = graph();
        return graph != null && reaches(graph, spot, WideWalk.CLOSE);
    }

    /** Sends a big golem right up to that spot; false: no way there. */
    public boolean walkTo(Vec3 spot, double speed) {
        NavGraph graph = graph();
        return graph != null && canWalk(graph, spot, WideWalk.CLOSE) && begin(new MapPath(BlockPos.containing(spot), spot, true, graph), speed, false);
    }

    @Override
    public boolean moveTo(Entity entity, double speed) {
        boolean goes = begin(createPath(entity, 1), speed, true);
        if (goes && aim != null && !stage) {
            whom = entity;
            aim = entity.position();
        }
        return goes;
    }

    @Override
    public boolean moveTo(double x, double y, double z, double speed) {
        // Whoever leads it says every tick anew where to.
        boolean led = golem.isLeashed();
        NavGraph around = led ? villageGraph() : null;
        if (around != null && (!isWithin(around, golem.blockPosition()) || graph() == null)) {
            stop();
            straight = new Vec3(x, y, z);
            speedModifier = speed;
            return true;
        }
        return begin(createPath(x, y, z, 1), speed, led);
    }

    @Override
    public boolean moveTo(@Nullable Path path, double speed) {
        return begin(path, speed, false);
    }

    /** No way there on any map, a river lies between: straight on through the water for a while. Never into fire or down a cliff. {@code tried}: how often before. */
    public boolean wadeTo(Vec3 home, double speed, int tried) {
        // A hedge or a wall may stand on the other bank: a little to the right the next time, then to the left, and wider.
        if (!walksByMap() || !WalkFeel.golemField) return false;
        float turn = (tried % DIRECTIONS + 1) / 2 * (tried % 2 == 0 ? -0.7F : 0.7F);
        Vec3 landing = kind == GolemKind.IRON || !isSwimming() ? null : landing(home);
        Vec3 to = landing != null ? landing : tried % DIRECTIONS == 0 ? home : golem.position().add(home.subtract(golem.position()).multiply(1, 0, 1).normalize().scale(12).yRot(turn));
        // Every way tried and still here: over hot ground, if that is all there is.
        overMagma = tried >= DIRECTIONS;
        if (landing == null && isDeadlyAhead(to)) return false;
        stop();
        if (landing == null) swim.clear();
        straight = to;
        wades = landing == null ? WADES : swimsFor;
        speedModifier = speed;
        return true;
    }

    /** In the water: the nearest bank it can climb, rather on the way home, looked up in the blocks themselves (a map of this side does not know the other); null: none. */
    @Nullable
    private Vec3 landing(Vec3 home) {
        if (level.getGameTime() > shoresUntil) shores.clear();
        shoresUntil = level.getGameTime() + SHORES_TICKS;
        int over = Mth.floor(shoreTop) - 1;
        BlockPos best = null;
        double least = Double.MAX_VALUE;
        BlockPos at = new BlockPos(golem.getBlockX(), over - 1, golem.getBlockZ());
        // Only banks of the water it swims in: not those of a pond behind the hill.
        java.util.Map<BlockPos, BlockPos> water = new java.util.HashMap<>(java.util.Map.of(at, at));
        java.util.ArrayDeque<BlockPos> open = new java.util.ArrayDeque<>(Set.of(at));
        BlockPos leaves = at;
        while (!open.isEmpty()) {
            BlockPos from = open.poll();
            for (net.minecraft.core.Direction side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                BlockPos next = from.relative(side);
                if (Math.abs(next.getX() - at.getX()) > BACK_ASHORE || Math.abs(next.getZ() - at.getZ()) > BACK_ASHORE || water.containsKey(next) || !level.hasChunkAt(next)) continue;
                if (isOpenWater(next)) {
                    water.put(next, from);
                    open.add(next);
                    continue;
                }
                for (int up = 0; up <= 2; up++) {
                    BlockPos feet = next.above(up);
                    Vec3 spot = Vec3.atBottomCenterOf(feet);
                    double far = spot.distanceTo(golem.position()) + spot.distanceTo(home);
                    if (far >= least || !FieldMap.isFirm(level, feet)
                            || shores.stream().anyMatch(shore -> shore.closerThan(feet, SAME_SHORE))) continue;
                    least = far;
                    best = feet;
                    leaves = from;
                }
            }
        }
        swim.clear();
        if (best == null) {
            shores.clear();
            return null;
        }
        shores.add(best);
        for (BlockPos each = leaves; !each.equals(at); each = water.get(each)) swim.addFirst(Vec3.atBottomCenterOf(each));
        swimsFor = SWIMS_FOR + SWIMS_A_BLOCK * swim.size();
        return Vec3.atBottomCenterOf(best);
    }

    private boolean isOpenWater(BlockPos at) {
        return level.getFluidState(at).is(net.minecraft.tags.FluidTags.WATER) && level.getBlockState(at).getCollisionShape(level, at).isEmpty()
                && level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty();
    }

    private boolean isDeadlyAhead(Vec3 to) {
        Vec3 way = to.subtract(golem.position()).multiply(1, 0, 1).normalize();
        for (double ahead = 1; ahead <= 2; ahead += 0.5) {
            BlockPos at = BlockPos.containing(golem.getX() + way.x * ahead, golem.getY() + 1.01, golem.getZ() + way.z * ahead);
            boolean floor = false;
            for (int down = 0; down <= 5 && !floor; down++) {
                net.minecraft.world.level.block.state.BlockState state = level.getBlockState(at.below(down));
                if (state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA) || NavGraph.isHazard(state) && !(overMagma && state.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK))) return true;
                floor = !state.getFluidState().isEmpty() || !state.getCollisionShape(level, at.below(down)).isEmpty();
            }
            if (!floor) return true;
        }
        return false;
    }

    /** In the water with nowhere to go: a small golem makes for the nearest shore. True while it does. */
    public static boolean wadesAshore(PathfinderMob golem, double speed) {
        if (!golem.isInWater() || !(golem.getNavigation() instanceof GolemNavigation own)) return false;
        NavGraph graph = own.graph();
        if (graph == null) return false;
        own.speedModifier = speed;
        return own.backOnTheMap(graph);
    }

    private boolean begin(@Nullable Path path, double speed, boolean walksAbout) {
        straight = null;
        wades = 0;
        moving = walksAbout;
        whom = null;
        if (!(path instanceof MapPath)) {
            leaveTheMap();
            boolean goes = super.moveTo(path, speed);
            if (goes) count(path.getTarget(), GolemWalkTally.Way.MINECRAFT);
            return goes;
        }
        this.path = null;
        // Another pace is another walk.
        if (end != null && speed != speedModifier) map.drop();
        end = path.getTarget();
        aim = kind == GolemKind.IRON ? ((MapPath) path).aim : null;
        on = ((MapPath) path).graph;
        stage = ((MapPath) path).stage;
        moving |= stage && kind != GolemKind.IRON;
        speedModifier = speed;
        foundNoWay = false;
        count(end, GolemWalkTally.Way.OWN);
        return true;
    }

    private void leaveTheMap() {
        if (end == null) return;
        map.drop();
        wide.drop();
        end = null;
        aim = null;
        on = null;
        stage = false;
        whom = null;
    }

    // =========================================================================
    // Walking
    // =========================================================================

    @Override
    public void tick() {
        GolemWalkTally.tick(level.getGameTime());
        if (level instanceof ServerLevel server) FieldMap.tick(server);
        if (kind == GolemKind.IRON) keepTheMap();
        // Minecraft never taught it to swim: it would sink and drown.
        else if (kind == GolemKind.SNOW && WalkFeel.golemNoWay && village.get() != null && golem.getFluidHeight(net.minecraft.tags.FluidTags.WATER) > golem.getFluidJumpThreshold()) golem.getJumpControl().jump();
        long began = System.nanoTime();
        GolemWalkTally.Way by = end == null ? GolemWalkTally.Way.MINECRAFT : GolemWalkTally.Way.OWN;
        if (straight != null) {
            tick++;
            if (wades > 0 && (--wades == 0 || isDeadlyAhead(nextStroke(straight))) || wades == 0 && !golem.isLeashed() || golem.position().distanceToSqr(straight) < STRAIGHT_THERE_SQR) {
                straight = null;
                wades = 0;
                return;
            }
            if (wades > 0 && (golem.isInWater() || golem.horizontalCollision && golem.onGround())) golem.getJumpControl().jump();
            steer(straight);
            return;
        }
        if (end != null && aim == null && on != null && isWithin(on, golem.blockPosition()) && backOnTheMap(on)) {
            tick++;
            return;
        }
        if (end == null) super.tick();
        else {
            tick++;
            VillageManager home = village.get();
            CopperMapWalk.Status status = CopperMapWalk.Status.NO_WAY;
            NavGraph wideGraph = aim == null || home == null ? null : on;
            if (wideGraph != null && whom != null) {
                if (whom.isAlive() && whom.level() == level) aim = whom.position();
                else whom = null;
            }
            stepping = true;
            try {
                if (wideGraph != null && whom != null && WalkFeel.golemChase && wide.straightAt(wideGraph, whom, speedModifier)) status = CopperMapWalk.Status.GOING;
                else if (wideGraph != null) status = switch (wide.tick(wideGraph, aim, speedModifier, moving)) {
                    case GOING -> CopperMapWalk.Status.GOING;
                    case THERE -> CopperMapWalk.Status.THERE;
                    case NO_WAY -> CopperMapWalk.Status.NO_WAY;
                };
                else if (home != null && aim == null) status = map.tick(home, on, end, speedModifier, moving);
            } finally {
                stepping = false;
            }
            if (status != CopperMapWalk.Status.GOING) {
                foundNoWay = status == CopperMapWalk.Status.NO_WAY;
                if (foundNoWay && aim == null && end != null) {
                    noWayTo = end;
                    noWayUntil = level.getGameTime() + NO_WAY_TICKS;
                }
                if (foundNoWay && on != null && level instanceof ServerLevel server) FieldMap.doubt(server, on);
                leaveTheMap();
            }
        }
        if (walkTo == null) return;
        GolemWalkTally.time(kind, by, System.nanoTime() - began);
        if (isDone()) over(false);
        else if (stoodAt == null || golem.position().distanceToSqr(stoodAt) > 1) {
            stoodAt = golem.position();
            stoodFor = 0;
        } else if (++stoodFor % STILL_TICKS == 0) GolemWalkTally.note(kind, way, GolemWalkTally.What.STILL);
    }

    /** Reads on in the map of big golems, while one of them is there to walk by it. */
    private void keepTheMap() {
        if (!(level instanceof ServerLevel server)) return;
        NavGraph graph = on != null ? on : graph();
        if (graph != null) WideGround.of(graph, golem.getScale()).tick(server, golem.blockPosition());
        if (asked != null && level.getGameTime() > askedUntil) asked = null;
        if (asked != null && asked != graph) WideGround.of(asked, golem.getScale()).tick(server, golem.blockPosition());
    }

    @Override public boolean isDone() { return end == null && straight == null && super.isDone(); }
    @Override public boolean isStuck() { return foundNoWay || super.isStuck(); }
    @Override @Nullable public BlockPos getTargetPos() { return end != null ? end : super.getTargetPos(); }

    @Override
    public void stop() {
        super.stop();
        if (stepping) return;
        straight = null;
        wades = 0;
        leaveTheMap();
        if (walkTo != null) over(true);
    }

    // =========================================================================
    // Counting
    // =========================================================================

    private void count(BlockPos to, GolemWalkTally.Way by) {
        if (walkTo != null && way == by && (moving || walkTo.distSqr(to) <= SAME_WALK_SQR)) {
            walkTo = to;
            return;
        }
        if (walkTo != null) over(true);
        walkTo = to;
        way = by;
        stoodAt = null;
        stoodFor = 0;
        GolemWalkTally.note(kind, by, GolemWalkTally.What.ASKED);
    }

    private void over(boolean cut) {
        double off = Vec3.atBottomCenterOf(walkTo).subtract(golem.position()).horizontalDistance();
        boolean there = off <= ARRIVED && Math.abs(golem.getY() - walkTo.getY()) < 1.5;
        GolemWalkTally.note(kind, way, there ? GolemWalkTally.What.ARRIVED : cut ? GolemWalkTally.What.CUT : GolemWalkTally.What.GAVE_UP);
        if (there) GolemWalkTally.beside(kind, way, off);
        walkTo = null;
    }

    // =========================================================================
    // Strolling
    // =========================================================================

    /** Whether its walks from here go by the village map. */
    public boolean isOnTheMap() { return graph() != null; }

    /** Its navigation, when its walks from here go by the village map; else null. */
    @Nullable
    public static GolemNavigation onTheMap(PathfinderMob golem) { return golem.getNavigation() instanceof GolemNavigation own && own.isOnTheMap() ? own : null; }

    /** Whether a golem that walks by the village map may stand there; true for all others. */
    public static boolean mayStand(PathfinderMob golem, Vec3 at) {
        if (!WalkFeel.golemChase || !(golem.getNavigation() instanceof GolemNavigation own)) return true;
        NavGraph graph = own.graph();
        return graph == null || graph.nearestRoutable(BlockPos.containing(at.x, at.y + 0.01, at.z), 0, 1) != null;
    }

    /** For a test: what a big golem is doing about its walk. */
    public String wideState() { return wide.state(); }

    /** The same of any golem. */
    public static boolean isOnTheMap(PathfinderMob golem) { return golem.getNavigation() instanceof GolemNavigation own && own.isOnTheMap(); }

    /** A place under the open sky, or at least in no room, that it can walk to without opening a door; {@code toward}: rather that way. */
    @Nullable
    public BlockPos strollSpot(int far, @Nullable BlockPos toward) {
        NavGraph graph = graph();
        VillageManager home = village.get();
        if (graph == null || home == null) return null;
        var random = golem.getRandom();
        WideNet net = kind == GolemKind.IRON ? WideGround.of(graph, golem.getScale()).net() : null;
        if (kind == GolemKind.IRON && net == null) return null;
        RouteRules outdoors = RouteRules.raider(home, graph, false);
        BlockPos start = start(graph);
        if (start == null) return null;
        for (int i = 0; i < STROLL_TRIES; i++) {
            double angle = toward == null ? random.nextDouble() * Mth.TWO_PI
                    : Math.atan2(toward.getZ() + 0.5 - golem.getZ(), toward.getX() + 0.5 - golem.getX()) + (random.nextDouble() - 0.5) * Mth.HALF_PI;
            double blocks = far * (0.35 + 0.65 * random.nextDouble());
            if (net != null) {
                WideNet.Place place = WideWalk.goalFor(golem, net, new Vec3(golem.getX() + Math.cos(angle) * blocks, golem.getY(), golem.getZ() + Math.sin(angle) * blocks), 2);
                if (place == null) continue;
                BlockPos spot = BlockPos.containing(place.middleX(), place.stand() + 0.01, place.middleZ());
                if (spot.distManhattan(golem.blockPosition()) >= 3 && isOutside(home, spot)) return spot;
                continue;
            }
            NavNode node = graph.nearestRoutable(BlockPos.containing(golem.getX() + Math.cos(angle) * blocks, golem.getY(), golem.getZ() + Math.sin(angle) * blocks), 2, 6, outdoors::mayEnter);
            if (node == null) continue;
            BlockPos spot = node.feetPos();
            if (spot.distManhattan(start) < 3 || !isOutside(home, spot)) continue;
            if (NavReachability.canReach(graph, start, spot)) return spot;
        }
        return null;
    }

    private boolean isOutside(VillageManager home, BlockPos spot) {
        return home.contains(spot) && home.getBuildings().stream().noneMatch(b -> b.isInRoom(spot) && !level.canSeeSky(spot));
    }
}
