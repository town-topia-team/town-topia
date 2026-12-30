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
import com.alex.test.village.walk.OwnNavigation;
import com.alex.test.village.walk.WalkMind.Habits;
import com.alex.test.village.walk.WalkMind.State;
import com.alex.test.village.walk.WalkRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * A golem's walking (12-28; since 12-30 only what is a golem's own about it, all else is every body's: {@link OwnNavigation}). A small golem walks by the
 * shared walker; a big one has a map of the places its whole body fits on ({@link WideWalk}) behind the same front door. A golem without a village is an
 * ordinary mob. Plan: docs/features/golems/2026-12-27-golem-pathfinding.plan.md
 */
public final class GolemNavigation extends OwnNavigation {

    private static final double SAME_WALK_SQR = 9;
    /** So deep a big one lies in the water: up to its chest, not standing on it. */
    private static final double BIG_FLOATS = 1.4;
    /** This near to somebody a big golem can hit them. */
    private static final double IN_REACH = 2.2;
    private static final int STILL_TICKS = 100, STROLL_TRIES = 6, READS_ON = 100, FAR_ABOVE = 5, BELOW = 3;

    private static final Habits HABITS = new Habits(20, 8, 8, 3, 1.5, 3, 3, 80, 60, 60);

    private final GolemKind kind;
    private final WideWalk wide;
    /** The small golems' walk of 12-28, while {@link WalkFeel#ownWalkGolem} is off. */
    private final CopperMapWalk before;

    /** The exact spot, for a big golem. */
    @Nullable private Vec3 aim;
    /** Whom a big golem walks to. */
    @Nullable private Entity whom;
    /** The map it was last asked about, read on in for a while: "no way" may only mean that it is not read so far. */
    @Nullable private NavGraph asked;
    private long askedUntil;

    // What is counted of the walk it is on.
    @Nullable private BlockPos walkTo;
    private GolemWalkTally.Way way = GolemWalkTally.Way.MINECRAFT;
    @Nullable private Vec3 stoodAt;
    private int stoodFor;

    public GolemNavigation(PathfinderMob golem, Level level, Supplier<VillageManager> village) {
        super(golem, level, village, own -> rules(village, ((GolemNavigation) own)::opensDoors));
        kind = golem instanceof IronGolem ? GolemKind.IRON : golem instanceof CopperGolemEntity ? GolemKind.COPPER : GolemKind.SNOW;
        before = new CopperMapWalk(golem, this::opensDoors);
        wide = new WideWalk(golem);
    }

    /** How a small golem walks: through doors, which it shuts behind it, and gates where it may open them, but no ranch gate and no ladder. */
    public static WalkRules rules(Supplier<VillageManager> village, BooleanSupplier opensDoors) {
        return new WalkRules(HABITS, new WalkRules.Ways() {
            @Override public RouteRules on(NavGraph graph) { return RouteRules.raider(village.get(), graph, opensDoors.getAsBoolean()); }
            @Override public int mood() { return opensDoors.getAsBoolean() ? 1 : 0; }
        });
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
    // What is a golem's own
    // =========================================================================

    /** Whether golems of its kind walk by the village map at all. */
    @Override
    protected boolean walksOurWay() {
        return switch (kind) {
            case COPPER -> WalkFeel.golemNav;
            case SNOW -> WalkFeel.golemSnow;
            default -> WalkFeel.golemWide;
        };
    }

    @Override protected boolean isAtHomeSomewhere() { return village.get() != null; }
    @Override protected boolean helpsItself() { return WalkFeel.golemNoWay; }
    @Override protected boolean goesOutside() { return WalkFeel.golemField; }
    @Override protected boolean staysInside() { return WalkFeel.golemBorder; }
    @Override protected boolean isBig() { return mob instanceof IronGolem; }
    @Override protected double floatsAt() { return isBig() ? BIG_FLOATS : super.floatsAt(); }
    /** Minecraft never taught a snow golem to swim. */
    @Override protected boolean sinks() { return kind == GolemKind.SNOW; }

    /** A big one: where its own map knows it, a ditch it steps over included. */
    @Override
    protected boolean isKnownHere(NavGraph graph) {
        if (!isBig()) return super.isKnownHere(graph);
        WideNet net = net(graph);
        return net == null || WideWalk.standsOn(body, net) != null;
    }

    @Override
    protected boolean startsHere(NavGraph graph) {
        if (!isBig()) return super.startsHere(graph);
        WideNet net = net(graph);
        return net == null || !net.has(body.getBlockX(), body.getBlockZ()) || WideWalk.canStart(body, net);
    }

    @Nullable
    private WideNet net(NavGraph graph) { return WideGround.of(graph, body.getScale()).net(); }

    /** Shut in somewhere it did not mean to be, it may let itself out. */
    private boolean opensDoors() { return mayOpenDoors() || isInARoom(); }

    private boolean isInARoom() {
        VillageManager home = village.get();
        if (home == null) return false;
        BlockPos at = body.blockPosition();
        for (Building building : home.getBuildings()) if (building.isInRoom(at) && !level.canSeeSky(at)) return true;
        return false;
    }

    // =========================================================================
    // Asking for a way: a big golem
    // =========================================================================

    @Override
    protected void asked(@Nullable NavGraph graph) {
        if (graph == null || !isBig()) return;
        asked = graph;
        askedUntil = level.getGameTime() + READS_ON;
    }

    @Override
    @Nullable
    protected Path wayTo(NavGraph graph, Set<BlockPos> targets) {
        if (!isBig()) return super.wayTo(graph, targets);
        for (BlockPos to : targets) if (reaches(graph, Vec3.atBottomCenterOf(to), WalkFeel.golemNoWay ? IN_REACH : WideWalk.GOAL_FAR)) return new MapPath(to.immutable(), Vec3.atBottomCenterOf(to), true, graph);
        // No way right to it: as near as it gets.
        if (WalkFeel.golemNoWay) for (BlockPos to : targets) if (canWalk(graph, Vec3.atBottomCenterOf(to), WideWalk.GOAL_NEAR)) return new MapPath(to.immutable(), Vec3.atBottomCenterOf(to), false, graph);
        return null;
    }

    @Override
    @Nullable
    protected Vec3 stageSpot(NavGraph graph, Vec3 tile) {
        WideNet net = isBig() ? net(graph) : null;
        if (net == null) return tile;
        WideNet.Place place = WideWalk.goalFor(body, net, tile, WideWalk.GOAL_NEAR);
        if (place == null || !isFarEnough(Math.abs(place.middleX() - body.getX()) + Math.abs(place.middleZ() - body.getZ()))) return null;
        return new Vec3(place.middleX(), place.stand(), place.middleZ());
    }

    /** Right there over ground that joins its own; {@link #canWalk} also says yes for a way down out of a small part. */
    private boolean reaches(NavGraph graph, Vec3 to, double far) {
        WideNet net = net(graph);
        return net == null || WideWalk.reaches(body, net, to, far);
    }

    private boolean canWalk(NavGraph graph, Vec3 to, double far) {
        WideNet net = net(graph);
        return net == null || WideWalk.goalFor(body, net, to, far) != null;
    }

    /** Whether a big golem gets right up to that spot; the last bit, less than a block, its goal goes by itself. */
    public boolean canWalkTo(Vec3 spot) {
        NavGraph graph = graph();
        return graph != null && reaches(graph, spot, WideWalk.CLOSE);
    }

    /** Sends a big golem right up to that spot; false: no way there. */
    public boolean walkTo(Vec3 spot, double speed) {
        BlockPos at = BlockPos.containing(spot);
        NavGraph graph = graph(at);
        // From outside the village it lies beyond the small map there: a stretch that way first.
        if (graph != null && !isWithin(graph, at)) return begin(aStage(graph, at), speed, false);
        return graph != null && canWalk(graph, spot, WideWalk.CLOSE) && begin(new MapPath(at, spot, true, graph), speed, false);
    }

    @Override
    public boolean moveTo(Entity entity, double speed) {
        boolean goes = super.moveTo(entity, speed);
        if (goes && aim != null && !isAStage()) {
            whom = entity;
            aim = under(entity);
        }
        return goes;
    }

    /** Somebody high over the ground (a phantom, on a pillar): the ground below them. */
    private Vec3 under(Entity who) {
        BlockPos end = end();
        return end != null && Math.abs(who.getY() - end.getY()) > FAR_ABOVE ? new Vec3(who.getX(), end.getY(), who.getZ()) : who.position();
    }

    /** Right below somebody it cannot get up to: it stays there and does not go round and round. */
    private boolean isBelow(@Nullable Entity who) {
        BlockPos end = end();
        return who != null && end != null && Math.abs(who.getY() - end.getY()) > FAR_ABOVE && who.position().subtract(body.position()).horizontalDistanceSqr() < BELOW * BELOW;
    }

    // =========================================================================
    // Walking
    // =========================================================================

    @Override
    protected void begins(MapPath path, double speed) {
        // Another pace is another walk.
        if (end() != null && speed != speedModifier) before.drop();
        whom = null;
        aim = isBig() ? path.aim : null;
    }

    @Override
    protected void leftTheMap() {
        aim = null;
        whom = null;
    }

    @Override
    protected void dropWalk() {
        super.dropWalk();
        before.drop();
        wide.drop();
    }

    @Override
    protected void forgetWay() { dropWalk(); }

    @Override
    public void tick() {
        GolemWalkTally.tick(level.getGameTime());
        if (isBig()) keepTheMap();
        super.tick();
    }

    @Override
    protected State step(NavGraph on, BlockPos end, double speed, boolean moving) {
        if (aim == null) {
            if (WalkFeel.ownWalkGolem) return super.step(on, end, speed, moving);
            return switch (before.tick(village.get(), on, end, speed, moving)) {
                case GOING -> State.GOING;
                case THERE -> State.THERE;
                case NO_WAY -> State.NO_WAY;
            };
        }
        if (whom != null) {
            if (whom.isAlive() && whom.level() == level) aim = under(whom);
            else whom = null;
        }
        if (isBelow(whom)) return State.THERE;
        if (whom != null && WalkFeel.golemChase && wide.straightAt(on, whom, speed)) return State.GOING;
        return switch (wide.tick(on, aim, speed, moving)) {
            case GOING -> State.GOING;
            case THERE -> State.THERE;
            case NO_WAY -> State.NO_WAY;
        };
    }

    /** Reads on in the map of big golems, while one of them is there to walk by it. */
    private void keepTheMap() {
        if (!(level instanceof ServerLevel server)) return;
        NavGraph graph = on() != null ? on() : graph();
        if (graph != null) WideGround.of(graph, body.getScale()).tick(server, body.blockPosition());
        if (asked != null && level.getGameTime() > askedUntil) asked = null;
        if (asked != null && asked != graph) WideGround.of(asked, body.getScale()).tick(server, body.blockPosition());
    }

    // =========================================================================
    // Counting
    // =========================================================================

    private static GolemWalkTally.Way by(boolean ours) { return ours ? GolemWalkTally.Way.OWN : GolemWalkTally.Way.MINECRAFT; }

    @Override
    protected void answered(boolean ours, boolean found, long nanos) {
        GolemWalkTally.time(kind, by(ours), nanos);
        if (!found) GolemWalkTally.note(kind, by(ours), GolemWalkTally.What.NO_WAY);
    }

    @Override
    protected void walks(BlockPos to, boolean ours) {
        if (walkTo != null && way == by(ours) && (isAfterSomebody() || walkTo.distSqr(to) <= SAME_WALK_SQR)) {
            walkTo = to;
            return;
        }
        walked(true);
        walkTo = to;
        way = by(ours);
        stoodAt = null;
        stoodFor = 0;
        GolemWalkTally.note(kind, way, GolemWalkTally.What.ASKED);
    }

    @Override
    protected void stepped(boolean ours, long nanos) {
        if (walkTo == null) return;
        GolemWalkTally.time(kind, by(ours), nanos);
        if (isDone()) walked(false);
        else if (stoodAt == null || body.position().distanceToSqr(stoodAt) > 1) {
            stoodAt = body.position();
            stoodFor = 0;
        } else if (++stoodFor % STILL_TICKS == 0) GolemWalkTally.note(kind, way, GolemWalkTally.What.STILL);
    }

    @Override
    protected void walked(boolean cut) {
        if (walkTo == null) return;
        double off = Vec3.atBottomCenterOf(walkTo).subtract(body.position()).horizontalDistance();
        boolean there = off <= ARRIVED && Math.abs(body.getY() - walkTo.getY()) < 1.5;
        GolemWalkTally.note(kind, way, there ? GolemWalkTally.What.ARRIVED : cut ? GolemWalkTally.What.CUT : GolemWalkTally.What.GAVE_UP);
        if (there) GolemWalkTally.beside(kind, way, off);
        walkTo = null;
    }

    // =========================================================================
    // For its goals
    // =========================================================================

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

    /** A place under the open sky, or at least in no room, that it can walk to without opening a door; {@code toward}: rather that way. */
    @Nullable
    public BlockPos strollSpot(int far, @Nullable BlockPos toward) {
        NavGraph graph = graph();
        VillageManager home = village.get();
        if (graph == null || home == null) return null;
        var random = body.getRandom();
        WideNet net = isBig() ? net(graph) : null;
        if (isBig() && net == null) return null;
        RouteRules outdoors = RouteRules.raider(home, graph, false);
        BlockPos start = start(graph);
        if (start == null) return null;
        for (int i = 0; i < STROLL_TRIES; i++) {
            double angle = toward == null ? random.nextDouble() * Mth.TWO_PI
                    : Math.atan2(toward.getZ() + 0.5 - body.getZ(), toward.getX() + 0.5 - body.getX()) + (random.nextDouble() - 0.5) * Mth.HALF_PI;
            double blocks = far * (0.35 + 0.65 * random.nextDouble());
            if (net != null) {
                WideNet.Place place = WideWalk.goalFor(body, net, new Vec3(body.getX() + Math.cos(angle) * blocks, body.getY(), body.getZ() + Math.sin(angle) * blocks), 2);
                if (place == null) continue;
                BlockPos spot = BlockPos.containing(place.middleX(), place.stand() + 0.01, place.middleZ());
                if (spot.distManhattan(body.blockPosition()) >= 3 && isOutside(home, spot)) return spot;
                continue;
            }
            NavNode node = graph.nearestRoutable(BlockPos.containing(body.getX() + Math.cos(angle) * blocks, body.getY(), body.getZ() + Math.sin(angle) * blocks), 2, 6, outdoors::mayEnter);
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
