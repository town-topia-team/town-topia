package com.alex.test.village.walk;

import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.NavReachability;
import com.alex.test.village.VillageManager;
import com.alex.test.village.walk.WalkMind.State;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The front door of a body's walking (12-30, out of the golems' own of 12-28): every goal, Minecraft's too, goes on asking {@code getNavigation()}, and here
 * the walk is given to {@link Walker} on a map of ours: the village's, outside of it a small one of the ground there ({@link FieldMap}). It also knows what
 * no map can: out of the water, back onto the map, off hot ground, and straight on where somebody leads.
 *
 * <p>Every way asked for comes through {@link #createPath} and is answered at once with a {@link MapPath} that knows only its end; the real way is looked for
 * on another thread. So {@code getPath()} is null while it walks: never read nodes from it. "No map yet" is not "no way": it waits a moment for one.
 */
public class OwnNavigation extends GroundPathNavigation {

    /** How far off the map its end and the body may be. */
    private static final int GOAL_SNAP = 3, START_XZ = 1, START_Y = 2, NEAR_SNAP = 8;
    protected static final double ARRIVED = 2, STRAIGHT_THERE_SQR = 0.25;
    private static final double STROKE = 0.02, LAVA_STROKE = 0.06;
    private static final int BACK_ON = 6, BACK_ASHORE = 14, FAR_ASHORE = 40, BACK_ON_TICKS = 300, BACK_ON_LOOKS = 40;
    /** Out on a lake: so much nearer to its goal it must bring it to swim on, so near to a spot in the water is there. */
    private static final double NEARER = 0.5, ONWARD = 3, ONWARD_THERE_SQR = 2;
    private static final int NO_WAY_TICKS = 60, WET_TICKS = 60, AGAINST_A_WALL = 50, WADES = 200, SWIMS_FOR = 120, SWIMS_A_BLOCK = 60, DIRECTIONS = 5;
    private static final int SHORES_TICKS = 1200, SAME_SHORE = 3, NO_SHORE_TICKS = 200, UNDER_ICE = 100, DEAD_END = 1000;
    private static final int COOL_ROUND = 10, COOL_A_BLOCK = 30, COOL_TICKS = 60, COOL_AGAIN = 100;
    private static final int FARTHEST_STEP = 5, LOST_THE_WAY = 4, STAGE_EDGE = 6, STAGE_Y = 24, STAGE_LEAST = 4, DEEP_INSIDE = 24, MAP_AHEAD = 20;
    /** After a stretch in vain the next one ends so far beside it, for so long. */
    private static final int STAGE_ASIDE = 2 * STAGE_EDGE + 1, ASIDE_TICKS = 600, ASIDE_WAYS = 5;

    /** A way on a map of ours: only its end is known here, the rest is the walker's. */
    protected static final class MapPath extends Path {
        public final Vec3 aim;
        /** Goals of Minecraft keep their last path: that must not keep a whole map. */
        final WeakReference<NavGraph> graph;
        /** Only a stretch of the way. */
        final boolean stage;
        public MapPath(BlockPos end, Vec3 aim, boolean whole, NavGraph graph) { this(end, aim, whole, graph, false); }
        public MapPath(BlockPos end, Vec3 aim, boolean whole, NavGraph graph, boolean stage) {
            super(new ArrayList<>(List.of(new Node(end.getX(), end.getY(), end.getZ()))), end, whole);
            this.aim = aim;
            this.graph = new WeakReference<>(graph);
            this.stage = stage;
        }
    }

    protected final PathfinderMob body;
    protected final Supplier<VillageManager> village;
    protected final Walker walker;
    private final Footing footing;
    private boolean opensDoors;

    /** Where its walk on the map goes; null: none. */
    @Nullable private BlockPos end;
    /** The map this walk goes by. */
    @Nullable private NavGraph on;
    /** Only a stretch: whoever sent it asks again from there. */
    private boolean stage;
    /** The last way asked for leads over the border, and the map for that is still being made. */
    private boolean awaitsField;
    private boolean moving, foundNoWay;
    /** The walker stops Minecraft's walk before its own steps: that is not somebody ending this one. */
    private boolean stepping;
    /** Where it has just found no way to (a shut door, a ladder): not looked for again at once. */
    @Nullable private BlockPos noWayTo;
    private long noWayUntil;
    /** Stretches in vain, one after another. */
    private int stagesInVain;
    private long asideUntil;
    @Nullable private Vec3 wasAt;

    /** Straight there: led by somebody where there is no map, or no way home but through the water, {@code wades} ticks more. */
    @Nullable private Vec3 straight;
    private int wades, wadedAt;
    /** The last look for a bank found only more water on the way. */
    private boolean swimsOn;
    private boolean overMagma;
    @Nullable private Vec3 wadedFrom;

    // Beside every tile: back to the map.
    private int offFor, offVain;
    @Nullable private Vec3 offTo;
    private double offLeft;
    /** Tiles it got no nearer to: another one next. */
    private final LongOpenHashSet offTried = new LongOpenHashSet();
    private boolean offWet;

    /** Banks it swam to; for a while no other beside them. */
    private final ArrayList<BlockPos> shores = new ArrayList<>();
    private long shoresUntil, noShoreUntil;
    /** The water it swims through to there, tile by tile. */
    private final ArrayDeque<Vec3> swim = new ArrayDeque<>();
    private int swimsFor, wetFor, wetUntil;
    private double shoreTop;
    /** The bank it swims to, until it stands on it. */
    @Nullable private Vec3 climbsTo;

    /** The nearest safe spot, while it stands on something hot. */
    @Nullable private Vec3 cool;
    private int coolFor, coolLong;
    private long coolAgain;
    private final ArrayDeque<Vec3> coolWay = new ArrayDeque<>();
    private final ArrayList<Vec3> coolTried = new ArrayList<>();

    /**
     * @param village the village whose map it walks by, if it is anybody's; may answer null
     * @param rules   made once from this navigation, which knows whether it may open doors ({@link #mayOpenDoors})
     */
    public OwnNavigation(PathfinderMob body, Level level, Supplier<VillageManager> village, Function<OwnNavigation, WalkRules> rules) {
        super(body, level);
        this.body = body;
        this.village = village;
        footing = new Footing(body, isBig());
        walker = new Walker(body, rules.apply(this));
    }

    // =========================================================================
    // What differs from body to body
    // =========================================================================

    /** Whether it walks by our maps at all; no: Minecraft's own pathfinder, as every mob. */
    protected boolean walksOurWay() { return true; }
    /** Whether it has a home and with it a map to walk by; a golem without a village is an ordinary mob. */
    protected boolean isAtHomeSomewhere() { return true; }
    /** Whether it gets by itself out of the water, off hot ground and back onto the map. */
    protected boolean helpsItself() { return true; }
    /** Whether it walks outside the village's map too. */
    protected boolean goesOutside() { return true; }
    /** Whether its walks end at the border, as villagers' do. */
    protected boolean staysInside() { return false; }
    /** Two blocks wide. Asked before the constructor of a subclass has run. */
    protected boolean isBig() { return false; }
    /** So deep it lies in the water. */
    protected double floatsAt() { return body.getFluidJumpThreshold(); }
    /** Whether its own map knows where it stands, on the ground this map shows. */
    protected boolean isKnownHere(NavGraph graph) { return graph.nearestRoutable(NavGraph.routeStart(graph, body), START_XZ, START_Y) != null; }
    /** Whether a walk of one that does not help itself can begin here. */
    protected boolean startsHere(NavGraph graph) { return isKnownHere(graph); }

    /** One tick of the walk to {@code end} on that map. */
    protected State step(NavGraph on, BlockPos end, double speed, boolean moving) { return walker.tick(on, end, speed, moving); }
    /** The walk is over or another one begins. */
    protected void dropWalk() { walker.drop(); }
    /** It was put somewhere else: a new way from there. */
    protected void forgetWay() { walker.drop(); }
    /** The walk of this path begins; {@code speed}: its pace. */
    protected void begins(MapPath path, double speed) {}
    protected void leftTheMap() {}

    /** Beside every tile it tries for so long in vain to get back to one. */
    protected int triesToGetBack() { return BACK_ON_TICKS; }
    protected final boolean awaitsField() { return awaitsField; }

    // For whoever counts.
    protected void asked(@Nullable NavGraph graph) {}
    protected void answered(boolean ours, boolean found, long nanos) {}
    protected void walks(BlockPos to, boolean ours) {}
    protected void walked(boolean cut) {}
    protected void stepped(boolean ours, long nanos) {}

    // =========================================================================
    // Which map
    // =========================================================================

    /** Minecraft throws a body that says it cannot swim right out of the water with every stroke (0.3 against 0.04). Only in lava, or with its head frozen into the ice, does it need that. */
    @Override
    public boolean canFloat() {
        return body != null && body.isInWater() && !body.isInLava() && helpsItself() && walksOurWay() && !isInABlock() || super.canFloat();
    }

    private boolean isInABlock() { return level.getBlockCollisions(body, body.getBoundingBox().deflate(0.01)).iterator().hasNext(); }

    /** The map its walks from here go by: the village's, outside of it a small one of the ground there; null: none. */
    @Nullable
    protected final NavGraph graph() { return graph(null); }

    /** The same for a walk to somewhere: a way out of the village needs a map that lies across the border. */
    @Nullable
    protected final NavGraph graph(@Nullable BlockPos to) {
        if (!(level instanceof ServerLevel server) || !walksOurWay() || !isAtHomeSomewhere()) return null;
        NavGraph graph = villageGraph();
        awaitsField = false;
        if (graph == null && village.get() != null) return null;
        boolean within = graph != null && isWithin(graph, body.blockPosition());
        // From deep inside by the village's map to its border first: a small one does not know the gate on the other side of the wall (12-30).
        if (goesOutside() && (!within || to != null && !isWithin(graph, to) && !(isDeepInside(graph, to) && aStage(graph, to) != null))) {
            NavGraph field = FieldMap.round(server, body.blockPosition());
            awaitsField = field == null;
            if (field != null) return field;
        }
        if (!within) return null;
        // Beside every tile it goes back to one by itself.
        return helpsItself() || startsHere(graph) ? graph : null;
    }

    /** So far from the border on its way out that a small map round it does not reach well past it. */
    private boolean isDeepInside(NavGraph graph, BlockPos to) {
        double dx = to.getX() + 0.5 - body.getX(), dz = to.getZ() + 0.5 - body.getZ(), share = 1;
        if (dx != 0) share = Math.min(share, ((dx > 0 ? graph.getBoundsMaxX() : graph.getBoundsMinX()) - body.getX()) / dx);
        if (dz != 0) share = Math.min(share, ((dz > 0 ? graph.getBoundsMaxZ() : graph.getBoundsMinZ()) - body.getZ()) / dz);
        return share * Math.sqrt(dx * dx + dz * dz) > DEEP_INSIDE;
    }

    @Nullable
    protected final NavGraph villageGraph() {
        VillageManager home = walksOurWay() ? village.get() : null;
        return home == null ? null : home.getGraph();
    }

    public static boolean isWithin(NavGraph graph, BlockPos at) {
        return at.getX() >= graph.getBoundsMinX() && at.getX() <= graph.getBoundsMaxX() && at.getZ() >= graph.getBoundsMinZ() && at.getZ() <= graph.getBoundsMaxZ();
    }

    /** Has no map where it stands: whether it waits for one instead of taking a way of Minecraft's. */
    private boolean waitsForAMap() {
        if (!walksOurWay() || !isAtHomeSomewhere()) return false;
        NavGraph graph = villageGraph();
        return graph == null ? helpsItself() || goesOutside() : isWithin(graph, body.blockPosition()) ? helpsItself() : goesOutside();
    }

    @Override
    public void setCanOpenDoors(boolean may) {
        super.setCanOpenDoors(may);
        opensDoors = may;
    }

    /** Whether it was told it may open doors. */
    public final boolean mayOpenDoors() { return opensDoors; }

    // =========================================================================
    // Asking for a way
    // =========================================================================

    /** Every way that is asked for comes through here. */
    @Override
    @Nullable
    protected Path createPath(Set<BlockPos> targets, int regionOffset, boolean offsetUpward, int accuracy, float followRange) {
        long began = System.nanoTime();
        BlockPos first = targets.isEmpty() ? null : targets.iterator().next();
        NavGraph graph = level.isClientSide() ? null : graph(first);
        if (graph != null) asked(graph);
        // No map there yet: it waits a moment for one.
        boolean ours = graph != null || !level.isClientSide() && waitsForAMap();
        Path found;
        if (graph == null && ours) found = null;
        else if (graph == null) found = super.createPath(targets, regionOffset, offsetUpward, accuracy, followRange);
        else found = onTheMap(graph, targets);
        answered(ours, found != null, System.nanoTime() - began);
        return found;
    }

    /** Minecraft makes its way anew when a block changes beside it: ours are looked after by their walkers. */
    @Override
    public void recomputePath() {
        if (level.isClientSide() || !walksOurWay() || !isAtHomeSomewhere()) super.recomputePath();
    }

    @Nullable
    private Path onTheMap(NavGraph graph, Set<BlockPos> targets) {
        // Never over the border, as villagers.
        boolean keepsIn = staysInside() && graph == villageGraph();
        for (BlockPos to : targets) if (!isWithin(graph, to)) return keepsIn ? null : aStage(graph, to);
        return wayTo(graph, targets);
    }

    /** The way to the first of these it can get to, else as near as it gets; null: none. */
    @Nullable
    protected Path wayTo(NavGraph graph, Set<BlockPos> targets) {
        BlockPos start = start(graph);
        if (start == null) return null;
        if (noWayTo != null && level.getGameTime() < noWayUntil) for (BlockPos to : targets) if (to.distSqr(noWayTo) <= 4) return null;
        // How near it gets is for the walker to find out.
        if (walker.takesWhatItGets() && !targets.isEmpty()) {
            BlockPos to = targets.iterator().next().immutable();
            return new MapPath(to, Vec3.atBottomCenterOf(to), false, graph);
        }
        Predicate<NavNode> reached = helpsItself() ? NavReachability.reachableFrom(graph, start) : null;
        for (BlockPos to : targets) {
            NavNode near = graph.nearestRoutable(to, GOAL_SNAP, GOAL_SNAP);
            if (near != null && NavReachability.canReach(graph, start, near.feetPos())) return new MapPath(to.immutable(), Vec3.atBottomCenterOf(to), true, graph);
        }
        if (reached != null) for (BlockPos to : targets) {
            NavNode near = graph.nearestRoutable(to, NEAR_SNAP, NEAR_SNAP, reached);
            if (near != null) return new MapPath(near.feetPos(), Vec3.atBottomCenterOf(near.feetPos()), false, graph);
        }
        if (!targets.isEmpty()) hasNoWayTo(targets.iterator().next().immutable());
        return null;
    }

    /** Another look, also there where none led just now. */
    protected final void forgetsNoWay() { noWayTo = null; }

    private void hasNoWayTo(BlockPos to) {
        noWayTo = to;
        noWayUntil = level.getGameTime() + NO_WAY_TICKS;
    }

    /** It lies beyond the map: a stretch that way, to be asked for again from there. */
    @Nullable
    protected final Path aStage(NavGraph graph, BlockPos to) {
        double dx = to.getX() + 0.5 - body.getX(), dz = to.getZ() + 0.5 - body.getZ(), share = 1;
        if (dx != 0) share = Math.min(share, ((dx > 0 ? graph.getBoundsMaxX() - STAGE_EDGE : graph.getBoundsMinX() + STAGE_EDGE) - body.getX()) / dx);
        if (dz != 0) share = Math.min(share, ((dz > 0 ? graph.getBoundsMaxZ() - STAGE_EDGE : graph.getBoundsMinZ() + STAGE_EDGE) - body.getZ()) / dz);
        if (share * Math.sqrt(dx * dx + dz * dz) < STAGE_LEAST) return null;
        BlockPos at = BlockPos.containing(body.getX() + dx * share, body.getY(), body.getZ() + dz * share);
        if (stagesInVain > 0) at = aside(graph, at);
        BlockPos start = start(graph);
        if (start == null) return null;
        Predicate<NavNode> reached = NavReachability.reachableFrom(graph, start);
        NavNode near = reached == null ? null : graph.nearestRoutable(at, STAGE_EDGE, STAGE_Y, reached);
        if (near == null || near.feetPos().distManhattan(start) < STAGE_LEAST) return null;
        Vec3 spot = stageSpot(graph, Vec3.atBottomCenterOf(near.feetPos()));
        return spot == null ? null : new MapPath(near.feetPos(), spot, false, graph, true);
    }

    /** Villagers get to where the last stretch ended (into a pen, up a ladder), this one did not: further along the edge of the map, to one side, then to the other. */
    private BlockPos aside(NavGraph graph, BlockPos at) {
        if (level.getGameTime() >= asideUntil) {
            stagesInVain = 0;
            return at;
        }
        int turn = stagesInVain % ASIDE_WAYS, off = (turn + 1) / 2 * (turn % 2 == 0 ? -STAGE_ASIDE : STAGE_ASIDE);
        int minX = (int) graph.getBoundsMinX() + STAGE_EDGE, maxX = (int) graph.getBoundsMaxX() - STAGE_EDGE, minZ = (int) graph.getBoundsMinZ() + STAGE_EDGE, maxZ = (int) graph.getBoundsMaxZ() - STAGE_EDGE;
        boolean atTheSide = at.getX() <= minX || at.getX() >= maxX;
        return new BlockPos(atTheSide ? at.getX() : Mth.clamp(at.getX() + off, minX, maxX), at.getY(), atTheSide ? Mth.clamp(at.getZ() + off, minZ, maxZ) : at.getZ());
    }

    /** Where exactly a stretch ends; null: it leads nowhere. */
    @Nullable
    protected Vec3 stageSpot(NavGraph graph, Vec3 tile) { return tile; }

    protected static boolean isFarEnough(double off) { return off >= STAGE_LEAST; }

    /** The tile its walk starts from: its own, or the one it goes back to first; null: none near. */
    @Nullable
    protected final BlockPos start(NavGraph graph) {
        BlockPos at = NavGraph.routeStart(graph, body);
        if (graph.nearestRoutable(at, START_XZ, START_Y) != null) return at;
        NavNode back = graph.nearestRoutable(at, backOn(), backOn());
        return back == null ? null : back.feetPos();
    }

    /** The shore may be a good way off. */
    private int backOn() { return body.isInWater() ? BACK_ASHORE : BACK_ON; }

    // =========================================================================
    // Off the map: back to it, out of the water
    // =========================================================================

    /** Beside every tile (in deep water, on a hedge, pushed off the edge): straight to the nearest, jumping where it has to. True while it does. */
    protected final boolean backOnTheMap(NavGraph graph) {
        if (!helpsItself()) return false;
        // In the water the shore beside it is not the ground it stands on.
        boolean wet = isSwimming();
        if (!isBig() && wet ? graph.nearestRoutable(body.blockPosition(), 0, 1) != null : isKnownHere(graph)) {
            offFor = 0;
            return false;
        }
        if (wet && level.getGameTime() < noShoreUntil) {
            stop();
            foundNoWay = true;
            return false;
        }
        if (wet && !offWet) offFor = 0;
        // Over the ice or carried off, and in again somewhere else: from here on, not back to where that swim began.
        if (wet && !swim.isEmpty() && swim.peekFirst().subtract(body.position()).horizontalDistanceSqr() > LOST_THE_WAY * LOST_THE_WAY) {
            if (offTo != null) shores.remove(footing.cellAt(offTo, Mth.floor(offTo.y)));
            offFor = 0;
        }
        offWet = wet;
        if (offFor == 0) {
            offVain = 0;
            offTried.clear();
        }
        if (wet ? offFor++ == 0 || offFor > swimsFor : offFor++ % BACK_ON_LOOKS == 0 && !getsNearer()) {
            if (wet) offFor = 1;
            NavNode tile = wet ? null : graph.nearestRoutable(body.blockPosition(), backOn(), backOn(), node -> !offTried.contains(node.feetPos().asLong()) && !Footing.crossesLava(body, Vec3.atBottomCenterOf(node.feetPos())));
            if (tile != null) offTried.add(tile.feetPos().asLong());
            offTo = wet ? landing(end != null ? Vec3.atBottomCenterOf(end) : body.position(), false) : tile == null ? null : new Vec3(tile.x + 0.5, tile.standY, tile.z + 0.5);
            offLeft = offTo == null ? 0 : offTo.subtract(body.position()).horizontalDistance();
        }
        if (offTo == null || !wet && (offVain > triesToGetBack() || offFor > BACK_ON_TICKS)) {
            offFor = 0;
            stop();
            foundNoWay = true;
            return false;
        }
        paddle();
        steer(offTo);
        climbsTo = wet ? offTo : null;
        return true;
    }

    /** On land: whether it has come nearer to the tile it goes back to since the last look. Slow ones need more than one. */
    private boolean getsNearer() {
        if (offFor == 1 || offTo == null) return false;
        double left = offTo.subtract(body.position()).horizontalDistance();
        boolean nearer = left < offLeft - NEARER;
        offLeft = left;
        if (!nearer) offVain += BACK_ON_LOOKS;
        return nearer;
    }

    /** Half out of the water already: all the way up onto that bank first, and only then on by the map, if this is the ground it knows. True while it does. */
    private boolean climbsAshore() {
        if (climbsTo == null || isSwimming()) return false;
        if (climbsTo.subtract(body.position()).horizontalDistanceSqr() > 0.2 && ++offFor <= swimsFor) {
            if (body.horizontalCollision && body.onGround()) body.getJumpControl().jump();
            steer(climbsTo);
            return true;
        }
        climbsTo = null;
        offFor = 0;
        if (on == null || (isBig() ? isKnownHere(on) : on.nearestRoutable(body.blockPosition(), START_XZ, START_Y) != null)) return false;
        // The map was one of the other bank: whoever sent it asks again from here.
        stop();
        foundNoWay = true;
        return true;
    }

    /** In the water the next bit of the way round its bends, else the end. */
    private Vec3 nextStroke(Vec3 to) {
        if (!isSwimming()) return to;
        while (!swim.isEmpty() && swim.peekFirst().subtract(body.position()).horizontalDistanceSqr() < 0.16) swim.pollFirst();
        // Past one already (a current, a long stroke): on, not back.
        for (Iterator<Vec3> way = swim.iterator(); swim.size() > 1; ) {
            Vec3 first = way.next(), second = way.next();
            if (second.subtract(body.position()).horizontalDistanceSqr() >= second.subtract(first).horizontalDistanceSqr()) break;
            swim.pollFirst();
            way = swim.iterator();
        }
        return swim.isEmpty() ? to : swim.peekFirst();
    }

    /** Straight there. Minecraft turns a body that jumps only once it is on the ground again: one that swims would go on for ever the way it looked. */
    private void steer(Vec3 end) {
        Vec3 to = nextStroke(end);
        body.getMoveControl().setWantedPosition(to.x, to.y, to.z, speedModifier);
        double dx = to.x - body.getX(), dz = to.z - body.getZ();
        if (!isSwimming() || dx * dx + dz * dz <= 0.01) return;
        body.setYRot(Mth.approachDegrees(body.getYRot(), (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90, 30));
        if (body.isInWater()) push(dx, dz, STROKE);
    }

    /** Minecraft gives a body in water or lava next to no speed of its own: a stroke with the arms. */
    private void push(double dx, double dz, double by) {
        double far = Math.sqrt(dx * dx + dz * dz);
        body.setDeltaMovement(body.getDeltaMovement().add(dx / far * by, 0, dz / far * by));
    }

    /** Keeps at the top of the water; up against a bank or a step it jumps. */
    private void paddle() {
        if (body.getFluidHeight(FluidTags.WATER) > floatsAt() || body.horizontalCollision && (body.onGround() || body.isInWater())) body.getJumpControl().jump();
    }

    /** In the water with no bank within reach (far out in a lake that lies inside the border): no other walk of its can begin there. */
    public final boolean isFarOut() {
        return body.isInWater() && walksOurWay() && goesOutside() && level.getGameTime() < noShoreUntil && isSwimming() && !isOnTheMapHere();
    }

    private boolean isOnTheMapHere() {
        NavGraph graph = villageGraph();
        return graph != null && graph.nearestRoutable(body.blockPosition(), START_XZ, START_Y) != null;
    }

    /** In the water, or only just up out of it with a jump: a swimmer bobs right out of it. */
    public final boolean isSwimming() {
        if (!body.isInWater()) return body.tickCount < wetUntil && !body.onGround();
        wetUntil = body.tickCount + 20;
        // Where the water over it ends: out of it a body climbs one block, no cliff.
        BlockPos at = body.blockPosition();
        while (Footing.isStill(level.getFluidState(at.above()))) at = at.above();
        shoreTop = at.getY() + 2.05;
        return true;
    }

    /** In the water: the nearest bank it can climb, rather on the way home, looked up in the blocks themselves (a map of this side does not know the other); null: none. */
    @Nullable
    private Vec3 landing(Vec3 home, boolean across) {
        Vec3 found = landing(home, BACK_ASHORE, across);
        if (found == null) found = landing(home, FAR_ASHORE, across);
        if (found != null) return found;
        // None left, or none at all: from the first one again.
        noShoreUntil = level.getGameTime() + NO_SHORE_TICKS;
        if (shores.isEmpty()) return null;
        shores.clear();
        return landing(home, across);
    }

    @Nullable
    private Vec3 landing(Vec3 home, int round, boolean across) {
        if (level.getGameTime() > shoresUntil) shores.clear();
        shoresUntil = level.getGameTime() + SHORES_TICKS;
        BlockPos best = null;
        double least = Double.MAX_VALUE;
        BlockPos at = footing.cellAt(body.position(), Mth.floor(shoreTop) - 2);
        // Only banks of the water it swims in: not those of a pond behind the hill. Under ice or a bridge right on the water only where nothing else leads on.
        Map<BlockPos, BlockPos> water = new HashMap<>(Map.of(at, at));
        ArrayDeque<BlockPos> open = new ArrayDeque<>(Set.of(at)), roofed = new ArrayDeque<>();
        Map<BlockPos, Boolean> rooms = new HashMap<>();
        BlockPos leaves = at;
        boolean under = false;
        BlockPos onward = across ? at : null;
        while (!open.isEmpty() || !roofed.isEmpty()) {
            under |= open.isEmpty();
            BlockPos from = open.isEmpty() ? roofed.poll() : open.poll();
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos next = from.relative(side);
                if (Math.abs(next.getX() - at.getX()) > round || Math.abs(next.getZ() - at.getZ()) > round || !level.hasChunkAt(next)) continue;
                BlockPos wet = footing.topOfWater(next);
                if (wet != null) {
                    if (water.putIfAbsent(wet, from) == null) {
                        boolean clear = footing.isClear(wet);
                        (clear ? open : roofed).add(wet);
                        // Never under ice.
                        if (onward != null && clear && !under && footing.middleOf(wet).distanceToSqr(home) < footing.middleOf(onward).distanceToSqr(home)) onward = wet;
                    }
                    continue;
                }
                // A big body is on dry ground only two blocks on.
                BlockPos bank = isBig() ? from.relative(side, 2) : next;
                for (int up = 0; up <= 2; up++) {
                    BlockPos feet = bank.above(up);
                    Vec3 spot = footing.middleOf(feet);
                    double far = spot.distanceTo(body.position()) + spot.distanceTo(home) + (under ? UNDER_ICE : 0);
                    if (far >= least || !footing.isDry(feet) || isBig() && !footing.isClear(next.atY(feet.getY())) || !footing.rises(from, feet.getY())
                            || shores.stream().anyMatch(shore -> shore.closerThan(feet, SAME_SHORE))) continue;
                    if (!footing.hasRoom(feet, rooms)) far += DEAD_END;
                    if (far >= least) continue;
                    least = far;
                    best = feet;
                    leaves = from;
                }
            }
        }
        swim.clear();
        double nearest = onward == null ? 0 : footing.middleOf(onward).distanceTo(home) + ONWARD;
        boolean goesOn = onward != null && nearest < footing.middleOf(at).distanceTo(home) && (best == null || nearest < footing.middleOf(best).distanceTo(home));
        swimsOn = goesOn;
        if (goesOn) best = leaves = onward;
        // Only dead ends near by: further round first.
        else if (best == null || least >= DEAD_END && round < FAR_ASHORE) return null;
        else shores.add(best);
        noShoreUntil = 0;
        for (BlockPos each = leaves; !each.equals(at); each = water.get(each)) swim.addFirst(footing.middleOf(each));
        swimsFor = SWIMS_FOR + SWIMS_A_BLOCK * swim.size();
        return footing.middleOf(best);
    }

    /** No way there on any map, a river lies between: straight on through the water for a while. Never into fire or down a cliff. {@code tried}: how often before. */
    public final boolean wadeTo(Vec3 home, double speed, int tried) {
        // A hedge or a wall may stand on the other bank: a little to the right the next time, then to the left, and wider.
        if (!walksOurWay() || !goesOutside()) return false;
        float turn = (tried % DIRECTIONS + 1) / 2 * (tried % 2 == 0 ? -0.7F : 0.7F);
        stop();
        Vec3 landing = isSwimming() ? landing(home, swimsAcross()) : null;
        // Shut in on this bank: back into the water, to try another one.
        boolean shutIn = tried % DIRECTIONS == 1 || shores.stream().anyMatch(shore -> shore.closerToCenterThan(body.position(), SAME_SHORE + 1));
        Vec3 water = !isSwimming() && shutIn ? footing.waterBeside(BACK_ON) : null;
        Vec3 to = landing != null ? landing : water != null ? water : tried % DIRECTIONS == 0 ? home : body.position().add(home.subtract(body.position()).multiply(1, 0, 1).normalize().scale(12).yRot(turn));
        // Every way tried and still here: over hot ground, if that is all there is.
        overMagma = tried >= DIRECTIONS;
        if (landing == null && water == null && footing.isDeadlyAhead(to, overMagma)) return false;
        if (landing == null) swimsOn = false;
        straight = to;
        wades = landing == null ? WADES : swimsFor;
        speedModifier = speed;
        wadedFrom = null;
        return true;
    }

    /** Whether it is on such a way straight on. */
    public final boolean isWading() { return straight != null && wades > 0; }

    /** On land against a wall or a hedge: this way leads nowhere. */
    private boolean getsNoFurther() {
        if (wades <= 0 || isSwimming()) wadedFrom = null;
        else if (wadedFrom == null || body.position().subtract(wadedFrom).horizontalDistanceSqr() > 1) {
            wadedFrom = body.position();
            wadedAt = tick;
        } else return tick - wadedAt > AGAINST_A_WALL;
        return false;
    }

    /** In the water with nothing to do: out of it by itself. */
    private void goesAshore() {
        if (!isSwimming() || !isDone() || body.isLeashed() || !walksOurWay() || !helpsItself() || !isAtHomeSomewhere()) {
            wetFor = 0;
            return;
        }
        if (++wetFor < WET_TICKS || level.getGameTime() < noShoreUntil) return;
        wetFor = 0;
        Vec3 to = landing(body.position(), false);
        if (to == null) return;
        if (speedModifier <= 0) speedModifier = 1;
        straight = to;
        wades = swimsFor;
    }

    /** In the water with nowhere to go: a small body makes for the nearest shore. True while it does. */
    public static boolean wadesAshore(PathfinderMob body, double speed) {
        if (!body.isInWater() || !(body.getNavigation() instanceof OwnNavigation own)) return false;
        NavGraph graph = own.graph();
        if (graph == null) return false;
        own.speedModifier = speed;
        return own.backOnTheMap(graph);
    }

    // =========================================================================
    // Off hot ground
    // =========================================================================

    /** On magma, in a fire or in lava: out of it at once, whatever else it was doing and whether or not there is a map. True while it does. */
    private boolean leavesTheHeat() {
        if (!walksOurWay() || !helpsItself() || !isAtHomeSomewhere() || body.fireImmune()) return false;
        BlockPos feet = body.blockPosition();
        boolean lava = body.isInLava();
        if (!lava && !body.onGround()) return false;
        if (!lava && !NavGraph.isHazard(level.getBlockState(feet)) && !NavGraph.isHazard(body.getBlockStateOn())) {
            cool = null;
            coolTried.clear();
            return false;
        }
        long now = level.getGameTime();
        // Three spots and still in it: its own walk has a turn.
        if (now < coolAgain) return false;
        if (cool == null || ++coolFor > COOL_TICKS + coolLong) {
            if (cool != null) coolTried.add(cool);
            cool = coolTried.size() >= 3 ? null : footing.coolSpot(lava, COOL_ROUND, spot -> coolTried.stream().noneMatch(one -> one.distanceToSqr(spot) < 4), coolWay);
            coolLong = COOL_A_BLOCK * coolWay.size();
            coolFor = 0;
            if (cool == null) {
                coolTried.clear();
                coolAgain = now + COOL_AGAIN;
                return false;
            }
        }
        if (lava || body.horizontalCollision) body.getJumpControl().jump();
        while (coolWay.size() > 1 && coolWay.peekFirst().subtract(body.position()).horizontalDistanceSqr() < 0.1) coolWay.pollFirst();
        Vec3 to = coolWay.isEmpty() ? cool : coolWay.peekFirst();
        body.getMoveControl().setWantedPosition(to.x, to.y, to.z, Math.max(1, speedModifier));
        double dx = to.x - body.getX(), dz = to.z - body.getZ();
        if (lava && dx * dx + dz * dz > 0.01) {
            body.setYRot(Mth.approachDegrees(body.getYRot(), (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90, 30));
            push(dx, dz, LAVA_STROKE);
        }
        return true;
    }

    // =========================================================================
    // Beginning a walk
    // =========================================================================

    @Override
    public boolean moveTo(Entity entity, double speed) {
        // Minecraft goes on by the old path where it finds no new one (in the air it never does).
        if (!walksOurWay() || !isAtHomeSomewhere()) return super.moveTo(entity, speed);
        return begin(createPath(entity, 1), speed, true);
    }

    @Override
    public boolean moveTo(double x, double y, double z, double speed) {
        // Whoever leads it says every tick anew where to.
        boolean led = body.isLeashed();
        NavGraph around = led ? villageGraph() : null;
        if (around != null && (!isWithin(around, body.blockPosition()) || graph() == null)) {
            stop();
            straight = new Vec3(x, y, z);
            speedModifier = speed;
            return true;
        }
        return begin(createPath(x, y, z, 1), speed, led);
    }

    @Override
    public boolean moveTo(@Nullable Path path, double speed) { return begin(path, speed, false); }

    /** Towards somewhere, stretch by stretch, also where the ground over there is not loaded: Minecraft does not even ask then. */
    public final boolean moveTowards(Vec3 to, double speed) {
        return begin(createPath(Set.of(BlockPos.containing(to)), 8, false, 1, (float) body.getAttributeValue(Attributes.FOLLOW_RANGE)), speed, false);
    }

    /** A way to there; also where the ground over there is not loaded. */
    @Nullable
    protected final Path pathTowards(BlockPos to) {
        return level.isLoaded(to) ? createPath(to, 1) : createPath(Set.of(to), 8, false, 1, (float) body.getAttributeValue(Attributes.FOLLOW_RANGE));
    }

    /** To a spot that moves on all the time (a place beside somebody): by the old way until there is a new one. */
    public final boolean moveAfter(Vec3 at, double speed) { return begin(createPath(at.x, at.y, at.z, 1), speed, true); }

    /** The map to walk by at that spot: the village's, outside of it one of the ground there; null: none yet. */
    @Nullable
    public static NavGraph mapAt(ServerLevel level, @Nullable VillageManager village, BlockPos at) {
        NavGraph graph = village == null ? null : village.getGraph();
        return graph != null && isWithin(graph, at) ? graph : FieldMap.round(level, at);
    }

    /** {@code walksAbout}: the goal is somebody, or is told anew all the time. */
    protected final boolean begin(@Nullable Path path, double speed, boolean walksAbout) {
        // On its way out of the water: that first, then the walk.
        boolean first = straight != null && wades > 0 && isSwimming() && !body.isLeashed();
        if (first && path == null) return false;
        if (!first) {
            straight = null;
            wades = 0;
        }
        moving = walksAbout;
        if (!(path instanceof MapPath way)) {
            leaveTheMap();
            boolean goes = super.moveTo(path, speed);
            if (goes) walks(path.getTarget(), false);
            return goes;
        }
        this.path = null;
        // This bank is a good one after all.
        if (!way.stage && !isSwimming()) shores.clear();
        begins(way, speed);
        end = way.getTarget();
        on = way.graph.get();
        stage = way.stage;
        // From stretch to stretch without stopping between them.
        moving |= stage && !isBig();
        speedModifier = speed;
        foundNoWay = false;
        walks(end, true);
        return true;
    }

    private void leaveTheMap() {
        if (end == null) return;
        dropWalk();
        end = null;
        on = null;
        stage = false;
        leftTheMap();
    }

    // =========================================================================
    // Walking
    // =========================================================================

    @Override
    public void tick() {
        // Minecraft never taught some of them to swim: they would sink and drown.
        if (sinks() && helpsItself() && isAtHomeSomewhere() && body.getFluidHeight(FluidTags.WATER) > body.getFluidJumpThreshold()) body.getJumpControl().jump();
        if (body.isPassenger()) {
            if (!isDone()) stop();
            return;
        }
        // Put somewhere else in the middle of a walk: from here on, not back to the old way first.
        if (wasAt != null && body.position().distanceToSqr(wasAt) > FARTHEST_STEP * FARTHEST_STEP) {
            forgetWay();
            swim.clear();
            coolWay.clear();
            cool = null;
            offFor = 0;
            climbsTo = null;
            if (wades > 0) straight = null;
            if (straight == null) wades = 0;
        }
        wasAt = body.position();
        // The next stretch begins where this one ends: its map is made meanwhile, not once it stands there.
        if (stage && end != null && goesOutside() && tick % MAP_AHEAD == 0 && level instanceof ServerLevel server) FieldMap.round(server, end);
        if (leavesTheHeat()) {
            tick++;
            return;
        }
        goesAshore();
        long began = System.nanoTime();
        boolean ours = end != null;
        if (straight != null) {
            tick++;
            goesStraight();
            return;
        }
        if (end != null && climbsAshore()) {
            tick++;
            return;
        }
        if (end != null && on != null && isWithin(on, body.blockPosition()) && (!isBig() || isSwimming() && !isKnownHere(on)) && backOnTheMap(on)) {
            tick++;
            return;
        }
        if (end == null) super.tick();
        else {
            tick++;
            State state = State.NO_WAY;
            stepping = true;
            try {
                if (on != null && isAtHomeSomewhere()) state = step(on, end, speedModifier, moving);
            } finally {
                stepping = false;
            }
            if (state != State.GOING) {
                foundNoWay = state == State.NO_WAY;
                if ((foundNoWay && !isBig() || walker.isPartly()) && end != null) hasNoWayTo(end);
                if (stage) {
                    stagesInVain = foundNoWay ? stagesInVain + 1 : 0;
                    asideUntil = level.getGameTime() + ASIDE_TICKS;
                }
                if (foundNoWay && on != null && level instanceof ServerLevel server) FieldMap.doubt(server, on);
                leaveTheMap();
            }
        }
        stepped(ours, System.nanoTime() - began);
    }

    /** Whether it goes under unless it is made to paddle. */
    protected boolean sinks() { return false; }

    /** Swims a lake to the other side: on towards where it wants to, while the water leads nearer to that than any bank does. */
    protected boolean swimsAcross() { return false; }

    private void goesStraight() {
        boolean over = getsNoFurther();
        if (!over && wades > 0) over = --wades == 0 || (isSwimming() ? Footing.crossesLava(body, nextStroke(straight)) : footing.isDeadlyAhead(straight, overMagma));
        boolean there = swimsOn && isSwimming() ? straight.subtract(body.position()).horizontalDistanceSqr() < ONWARD_THERE_SQR : body.position().distanceToSqr(straight) < STRAIGHT_THERE_SQR;
        if (over || wades == 0 && !body.isLeashed() || there) {
            straight = null;
            wades = 0;
            return;
        }
        if (wades > 0) paddle();
        steer(straight);
    }

    @Override public boolean isDone() { return end == null && straight == null && super.isDone(); }
    @Override public boolean isStuck() { return foundNoWay || super.isStuck(); }
    @Override @Nullable public BlockPos getTargetPos() { return end != null ? end : super.getTargetPos(); }

    @Override
    public void stop() {
        super.stop();
        if (stepping) return;
        climbsTo = null;
        straight = null;
        wades = 0;
        swim.clear();
        leaveTheMap();
        walked(true);
    }

    // =========================================================================
    // For others
    // =========================================================================

    /** Where its walk on the map goes; null: none. */
    @Nullable protected final BlockPos end() { return end; }
    @Nullable protected final NavGraph on() { return on; }
    protected final boolean isAStage() { return stage; }
    /** Its goal is somebody, or told anew all the time. */
    protected final boolean isAfterSomebody() { return moving; }
    /** Whether anything (Minecraft's goals too) may still have a walk of its own going. */
    @Nullable protected final Vec3 straight() { return straight; }

    /** Whether its walks from here go by a map of ours. */
    public final boolean isOnTheMap() { return graph() != null; }

    /** The same of any body. */
    public static boolean isOnTheMap(PathfinderMob body) { return body.getNavigation() instanceof OwnNavigation own && own.isOnTheMap(); }
}
