package com.alex.test.village.raid;

import com.alex.test.client.cinema.CameraView;
import com.alex.test.village.AStarPathfinder;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.NavReachability;
import com.alex.test.village.RouteRules;
import com.alex.test.village.VillageManager;
import com.alex.test.village.WalkFeel;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.TownHallBuilding;
import com.alex.test.village.raid.toller.ArrivalPath;
import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.raid.toller.TollerMemory;
import com.alex.test.village.raid.toller.TollerRules;
import com.alex.test.village.walk.LedWalk;
import com.alex.test.village.walk.WalkMind.Habits;
import com.alex.test.village.walk.WalkMind.State;
import com.alex.test.village.walk.WalkRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/**
 * How the Toller gets to the village bell: along the village map, under {@link RouteRules#toller}, by the walk all bodies share ({@link LedWalk}; before
 * 12-30 {@link RaiderMapWalk} and Minecraft's path in legs, still there while {@link WalkFeel#ownWalkToller} is off). He walks only while {@link Toller}
 * asks for it, tick by tick, so he may stop for a toll anywhere. When he gets nowhere, {@link #nearer} says where he may come up out of the ground.
 */
public final class TollerWalk {

    /** Speed asked for: 0.65 blocks a beat (measured in the game; Minecraft's speed goes with its square). */
    private static final double PACE = 0.49;
    /** He is there this near the tile he walks to. */
    private static final double THERE_SQ = 1.6 * 1.6;
    /** He stops this far before the bell itself. */
    private static final double BEFORE_BELL_SQ = 3.2 * 3.2;
    /** A bell this far from open ground still has him stand before it. */
    private static final int BELL_SNAP = 12;
    private static final int BELL_REACH = 160, BELL_NEAR = 48;
    /** So many bells are tried, and so many tiles before each, before he makes do with the Town Hall's door. */
    private static final int BELLS = 4, GOAL_CHECKS = 4;
    /** The goal is looked up again this often (a bell broken or placed). */
    private static final long GOAL_TICKS = 200;
    private static final double DIRECT_SQ = 20.0 * 20.0;
    private static final int LEG_MOST_TICKS = 400, ASK_TICKS = 20;
    /** Where he comes up: this much nearer at least, away from players, with room over his head. */
    private static final double NEARER_BY = 5;
    private static final int[] RISE_REACH = {16, 32, 56};
    private static final double PLAYERS_SQ = 5.0 * 5.0;
    /** A raid begins no nearer the bell than this; so many spots, so far from one another, are tried. */
    private static final double START_LEAST = 25, START_APART = 10;
    /** So far to either side of the one he is wanted from (degrees). */
    private static final double SIDE_WIDE = 40;
    private static final int START_CHECKS = 12;
    /** For a spot where his arrival can be filmed: so many are looked at, so far from one another (blocks). */
    private static final int VIEW_CHECKS = 60, VIEW_APART = 5;
    /** So much farther from the right length of way (blocks) for being seen. */
    private static final double SEEN_WORTH = 12;
    private static final int RISE_ROOM = 3, RISE_CHECKS = 6, RISE_TILES = 6000;

    private final Toller toller;
    private final VillageManager village;
    private static final Habits HABITS = new Habits(20, 20, 8, 3, 1.5, 3, 2, 0, 60, 60);

    private final LedWalk own;
    private final RaiderMapWalk map;
    @Nullable private BlockPos goal, bell;
    private long goalAt = Long.MIN_VALUE / 2;
    private int askedAt = Integer.MIN_VALUE / 2;
    private boolean leg;
    private double pace = PACE;

    public TollerWalk(Toller toller, VillageManager village) {
        this.toller = toller;
        this.village = village;
        this.map = new RaiderMapWalk(toller, village.raids());
        ServerLevel level = (ServerLevel) toller.level();
        this.own = new LedWalk(toller, () -> village, walk -> new WalkRules(HABITS, graph -> RouteRules.toller(level, village, graph)), true);
        // Else Minecraft would throw him out of the water with every stroke.
        if (WalkFeel.ownWalkToller) toller.getNavigation().setCanFloat(true);
    }

    /** Where he may walk; null: there is no map. */
    @Nullable
    private RouteRules rules(ServerLevel level) {
        NavGraph graph = village.getGraph();
        return !WalkFeel.ownWalkToller ? map.rulesNow(level) : graph == null ? null : own.mayWalkOn(graph);
    }

    /** What he walks as he was made. */
    public static final double STEP = 0.65;

    /** Blocks a beat of 20 ticks; asked for as Minecraft counts speed, which goes with its square. */
    public void setStep(double blocks) {
        pace = PACE * Math.sqrt(blocks / STEP);
    }

    /** The open tile he walks to, before the village bell nearest the Town Hall, else before the Town Hall's door; null: nothing to walk to. */
    @Nullable
    public BlockPos goal(ServerLevel level) {
        long now = level.getGameTime();
        if (now - goalAt < GOAL_TICKS && (bell == null || isBell(level, bell))) return goal;
        goalAt = now;
        BlockPos hall = village.getBellPos();
        BlockPos door = null;
        for (Building building : village.getBuildings()) {
            if (building instanceof TownHallBuilding && building.isValid()) {
                door = building.getDoorPos().relative(building.getInteriorDirection().getOpposite(), 2);
                break;
            }
        }
        BlockPos middle = door != null ? door : hall;
        // Near the hall first: the wide look reads every chunk of it from the disk once.
        List<BlockPos> bells = bells(level, middle, BELL_NEAR);
        if (bells.isEmpty()) bells = bells(level, middle, BELL_REACH);
        // The way to the goal he has is not looked for again while the bell and the tile are still there.
        if (goal != null && (bell == null ? bells.isEmpty() : bells.contains(bell)) && isStillOpen(level)) return goal;
        BlockPos found = null;
        bell = null;
        for (BlockPos at : bells) {
            found = open(level, at, middle);
            if (found == null) continue;
            bell = at;
            break;
        }
        if (found == null) found = open(level, middle, middle);
        if (found == null) found = anyOpen(level, middle);
        if (found == null) goal = null;
        else if (!found.equals(goal)) {
            goal = found.immutable();
            stop();
        }
        return goal;
    }

    private List<BlockPos> bells(ServerLevel level, BlockPos middle, int reach) {
        return level.getPoiManager().findAll(kind -> kind.is(PoiTypes.MEETING), village::contains, middle, reach, PoiManager.Occupancy.ANY)
                .filter(at -> isBell(level, at)).map(BlockPos::immutable)
                .sorted(Comparator.comparingDouble(at -> at.distSqr(middle))).limit(BELLS).toList();
    }

    /** The village's bell nearest the Town Hall, wherever in the village; null: it has none. */
    @Nullable
    static BlockPos bellOf(ServerLevel level, VillageManager village) {
        // Near the hall first, as in goal: the wide look reads every chunk of it from the disk once.
        BlockPos near = bellOf(level, village, BELL_NEAR);
        return near != null ? near : bellOf(level, village, BELL_REACH);
    }

    @Nullable
    private static BlockPos bellOf(ServerLevel level, VillageManager village, int reach) {
        BlockPos hall = village.getBellPos();
        return level.getPoiManager().findAll(kind -> kind.is(PoiTypes.MEETING), village::contains, hall, reach, PoiManager.Occupancy.ANY)
                .filter(at -> isBell(level, at)).map(BlockPos::immutable).min(Comparator.comparingDouble(at -> at.distSqr(hall))).orElse(null);
    }

    /** Where nothing is loaded the village's list is believed: looking would load it. */
    private static boolean isBell(ServerLevel level, BlockPos at) {
        return !level.isLoaded(at) || level.getBlockState(at).getBlock() instanceof BellBlock;
    }

    private boolean isStillOpen(ServerLevel level) {
        NavGraph graph = village.getGraph();
        RouteRules rules = rules(level);
        if (graph == null || rules == null) return true;
        NavNode node = graph.nearestRoutable(goal, 0, 0);
        return node != null && rules.mayEnter(node);
    }

    /**
     * The nearest tile before {@code near} he can walk to, from the Town Hall's door or from where he is: under the open sky if
     * there is one. A roof or a tower top beside the bell has open sky too, but no way up.
     */
    @Nullable
    private BlockPos open(ServerLevel level, BlockPos near, BlockPos middle) {
        NavGraph graph = village.getGraph();
        RouteRules rules = rules(level);
        if (graph == null || rules == null) return near;
        List<NavNode> tiles = new ArrayList<>(graph.nodesInBox(near, BELL_SNAP, BELL_SNAP));
        tiles.removeIf(node -> !node.isRoutable() || node.portal || node.climb || !rules.mayEnter(node));
        tiles.sort(Comparator.comparingDouble(node -> node.feetPos().distSqr(near)));
        for (boolean sky : new boolean[] {true, false}) {
            for (BlockPos from : new BlockPos[] {middle, toller.blockPosition()}) {
                NavNode start = graph.nearestRoutable(from, BELL_SNAP, BELL_SNAP, n -> !n.portal && rules.mayEnter(n));
                Predicate<NavNode> joined = start == null ? null : NavReachability.reachableFrom(graph, start.feetPos());
                if (joined == null) continue;
                int checks = GOAL_CHECKS;
                BlockPos last = null;
                for (NavNode node : tiles) {
                    BlockPos feet = node.feetPos();
                    // Tried a few apart: neighbours of one that is walled in are walled in too.
                    if (last != null && last.distSqr(feet) < 9 || !joined.test(node) || sky && !level.canSeeSky(feet)) continue;
                    if (checks-- <= 0) break;
                    last = feet;
                    if (RaiderMapWalk.raiderReaches(graph, rules, start.feetPos(), feet, RISE_TILES)) return feet;
                }
            }
        }
        return null;
    }

    /** With no way to anything: any open tile there; he comes up out of the ground beside it. */
    @Nullable
    private BlockPos anyOpen(ServerLevel level, BlockPos near) {
        NavGraph graph = village.getGraph();
        RouteRules rules = rules(level);
        if (graph == null || rules == null) return near;
        NavNode node = graph.nearestRoutable(near, BELL_SNAP, BELL_SNAP, n -> !n.portal && rules.mayEnter(n) && level.canSeeSky(n.feetPos()));
        return node == null ? null : node.feetPos();
    }

    /** Where he stands in act three, which way he looks there, and the bell he tolls (null: there is none, he tolls his own). */
    public record Stand(Vec3 at, float yaw, @Nullable BlockPos bell) {}

    /** The village's bell is this far ahead of him and to his left when he tolls it (blocks; tools/toller TollerThird.VZ, VX). */
    private static final double BELL_AHEAD = 18.0 / 16, BELL_LEFT = 6.0 / 16;

    /** No bell: the Mayor holds one at the Town Hall's door. He stands a few steps before them, or nobody could get at his bell past the Mayor. */
    private BlockPos beforeTheMayor(ServerLevel level, BlockPos near) {
        for (Building building : village.getBuildings()) {
            if (!(building instanceof TownHallBuilding) || !building.isValid()) continue;
            net.minecraft.core.Direction out = building.getInteriorDirection().getOpposite();
            BlockPos door = building.getDoorPos();
            for (int far = MAYOR_FAR; far >= MAYOR_FAR - 1; far--) {
                BlockPos want = door.relative(out, far), found = open(level, want, near);
                if (found != null && found.distSqr(want) <= 5) return found;
            }
            break;
        }
        return near;
    }

    private static final int MAYOR_FAR = 5;

    /** Beside the village's bell, on the side with the most even ground and the shortest way to it; without a bell before the Town Hall's door. Null: nowhere. */
    @Nullable
    public Stand stand(ServerLevel level) {
        BlockPos to = goal(level);
        if (to == null) return null;
        if (bell == null) to = beforeTheMayor(level, to);
        Vec3 open = Vec3.atBottomCenterOf(to);
        if (bell != null && level.isLoaded(bell)) {
            com.alex.test.village.raid.toller.TollerGround ground = new com.alex.test.village.raid.toller.TollerGround(level);
            Vec3 middle = Vec3.atBottomCenterOf(bell);
            Stand best = null;
            double least = Double.MAX_VALUE;
            for (int turn = 0; turn < 4; turn++) {
                float yaw = turn * 90;
                double rad = Math.toRadians(yaw), sin = Math.sin(rad), cos = Math.cos(rad);
                double x = middle.x + sin * BELL_AHEAD - cos * BELL_LEFT, z = middle.z - cos * BELL_AHEAD - sin * BELL_LEFT;
                double y = ground.floor(x, z, bell.getY(), 3);
                if (Double.isNaN(y) || !level.noBlockCollision(null, toller.getDimensions(toller.getPose()).makeBoundingBox(x, y, z).setMaxY(y + RISE_ROOM).deflate(0.01))) continue;
                Vec3 at = new Vec3(x, y, z);
                double worth = 6 * Math.abs(y - bell.getY()) + at.distanceTo(open);
                if (worth >= least || !isRoomToFight(level, at, to)) continue;
                least = worth;
                best = new Stand(at, yaw, bell);
            }
            if (best != null) return best;
        }
        // No room right beside it: from the open ground he walks to he turns to it, or with none stands with his back to the hall.
        Vec3 look = Vec3.atBottomCenterOf(bell != null ? bell : village.getBellPos() != null ? village.getBellPos() : to).subtract(open);
        float yaw = look.horizontalDistanceSqr() < 0.01 ? toller.getYRot() : (float) Math.toDegrees(Math.atan2(look.z, look.x)) - 90;
        return new Stand(open, yaw, bell);
    }

    /** People can walk up to him there and stand round him. A bell tower with only a ladder has floor beside its bell, but nobody would ever get at him. */
    private boolean isRoomToFight(ServerLevel level, Vec3 at, BlockPos from) {
        NavGraph graph = village.getGraph();
        RouteRules rules = rules(level);
        if (graph == null || rules == null) return true;
        BlockPos feet = BlockPos.containing(at.x, at.y + 0.1, at.z);
        List<NavNode> round = new ArrayList<>(graph.nodesInBox(feet, FIGHT_WIDE, 1));
        round.removeIf(node -> !node.isRoutable() || node.portal || node.climb || !rules.mayEnter(node));
        if (round.size() < FIGHT_TILES) return false;
        Predicate<NavNode> joined = NavReachability.reachableFrom(graph, from);
        if (joined == null) return true;
        round.removeIf(joined.negate());
        if (round.size() < FIGHT_TILES) return false;
        round.sort(Comparator.comparingDouble(node -> node.feetPos().distSqr(feet)));
        return RaiderMapWalk.raiderReaches(graph, rules, from, round.get(0).feetPos(), RISE_TILES);
    }

    /** So far round his place at the bell is looked at, and so many tiles there people must be able to stand on. */
    private static final int FIGHT_WIDE = 3, FIGHT_TILES = 10;

    /** Whether that bell still hangs there. */
    public static boolean isThere(ServerLevel level, BlockPos bell) {
        return isBell(level, bell);
    }

    public boolean isThere() {
        if (goal == null) return false;
        if (bell != null && Math.abs(bell.getY() - toller.getY()) <= 4) {
            double dx = bell.getX() + 0.5 - toller.getX(), dz = bell.getZ() + 0.5 - toller.getZ();
            if (dx * dx + dz * dz <= BEFORE_BELL_SQ) return true;
        }
        return toller.distanceToSqr(Vec3.atBottomCenterOf(goal)) <= THERE_SQ;
    }

    /** One tick on towards the bell. False: there is no way on from here. */
    public boolean on(ServerLevel level) {
        BlockPos to = goal(level);
        if (to == null) return true;
        // At the end of a way and yet not there: that was as near as the ground goes.
        if (WalkFeel.ownWalkToller) return own.tick(to, pace, true) == State.GOING;
        if (map.tick(to, pace, RaiderMapWalk.Goal.PLACE)) leg = false;
        else leg(to);
        return true;
    }

    private void leg(BlockPos to) {
        PathNavigation nav = toller.getNavigation();
        int age = toller.tickCount - askedAt;
        if (leg && !nav.isDone() && age < LEG_MOST_TICKS) return;
        // Asked at most once a second, also when no way was found.
        if (age < ASK_TICKS || !toller.onGround() && !toller.isInLiquid()) return;
        askedAt = toller.tickCount;
        Vec3 dest = Vec3.atBottomCenterOf(to);
        if (toller.distanceToSqr(dest) > DIRECT_SQ) {
            Vec3 part = RaidLegs.pickLeg(toller, dest, false);
            if (part == null) part = RaidLegs.pickLeg(toller, dest, true);
            if (part != null) dest = part;
        }
        double x = dest.x, y = dest.y, z = dest.z;
        Path path = RaidLegs.far(toller, n -> n.createPath(x, y, z, 1));
        if (RaidLegs.isHalf(path)) path = null;
        leg = nav.moveTo(path, pace);
        RaidNavCount.note(RaidNavCount.Site.TOLLER, toller, leg);
    }

    /** He stands still for a toll; the way he is on is kept. */
    public void rest() {
        toller.getNavigation().stop();
        leg = false;
    }

    /** Another way, looked for at once. */
    public void otherWay() {
        if (WalkFeel.ownWalkToller) {
            own.goesRound();
            return;
        }
        stop();
        map.planNow();
    }

    /** Forgets the way; gates he opened are shut behind him. */
    public void stop() {
        map.drop();
        own.stop();
        toller.getNavigation().stop();
        leg = false;
        askedAt = Integer.MIN_VALUE / 2;
    }

    /**
     * Where he comes up again: open ground nearer the bell from which there is a way to it, the nearest such to where he sinks.
     * Without any, open ground at the bell itself; null when there is nothing at all.
     */
    @Nullable
    public BlockPos nearer(ServerLevel level) {
        BlockPos to = goal(level);
        NavGraph graph = village.getGraph();
        RouteRules rules = rules(level);
        if (to == null || graph == null || rules == null) return null;
        BlockPos at = toller.blockPosition();
        double mine = Math.sqrt(at.distSqr(to));
        int checks = RISE_CHECKS;
        for (int reach : RISE_REACH) {
            List<BlockPos> spots = new ArrayList<>();
            for (NavNode node : graph.nodesInBox(at, reach, 24)) {
                if (Math.sqrt(node.feetPos().distSqr(to)) <= mine - NEARER_BY && isRoomToRise(level, node, rules)) spots.add(node.feetPos());
            }
            spots.sort(Comparator.comparingDouble(spot -> spot.distSqr(at)));
            // Tried a few apart: neighbours of one that is walled in are walled in too.
            BlockPos last = null;
            for (BlockPos spot : spots) {
                if (last != null && last.distSqr(spot) < 25) continue;
                if (checks-- <= 0) break;
                last = spot;
                if (goesOnFrom(graph, rules, spot, to)) return spot;
            }
        }
        List<NavNode> beside = new ArrayList<>(graph.nodesInBox(to, BELL_SNAP, BELL_SNAP));
        beside.removeIf(node -> !isRoomToRise(level, node, rules));
        beside.sort(Comparator.comparingDouble(node -> node.feetPos().distSqr(to)));
        BlockPos last = null;
        checks = RISE_CHECKS;
        for (NavNode node : beside) {
            if (last != null && last.distSqr(node.feetPos()) < 25) continue;
            if (checks-- <= 0) break;
            last = node.feetPos();
            if (goesOnFrom(graph, rules, last, to)) return last;
        }
        return beside.isEmpty() ? null : beside.get(0).feetPos();
    }

    /** Asked from there, not from the bell: out of a pen or off a roof the search ends after a few tiles, from the bell it only got lost in the wide village. */
    private static boolean goesOnFrom(NavGraph graph, RouteRules rules, BlockPos spot, BlockPos to) {
        return RaiderMapWalk.raiderReaches(graph, rules, to, spot, RISE_TILES);
    }

    /** Where a raid begins, and how long the way from there to the bell is (blocks). */
    public record Start(BlockPos at, double way) {}

    /**
     * Where he rises for a raid: open ground whose way to the bell is as long as {@link TollerRules} wants it, on any side; where the
     * village has none that far out, the one that comes nearest to it. Only where the world is running. Null: nowhere.
     */
    @Nullable
    public Start start(ServerLevel level) {
        return start(level, Double.NaN);
    }

    /** {@code side}: from there if there is ground for it (degrees, x = sin, z = cos); NaN: from anywhere. */
    @Nullable
    public Start start(ServerLevel level, double side) {
        // The goal is looked for from where he stands too: from the hall, as long as he stands nowhere.
        if (village.getBellPos() != null) toller.setPos(Vec3.atBottomCenterOf(village.getBellPos()));
        BlockPos to = goal(level);
        NavGraph graph = village.getGraph();
        RouteRules rules = rules(level);
        if (to == null || graph == null || rules == null) return null;
        Predicate<NavNode> joined = NavReachability.reachableFrom(graph, to);
        if (joined == null) return null;
        // As the crow flies it is always less than on foot.
        double spread = spread(to), wayLeast = TollerRules.wayLeast(spread), wayMost = TollerRules.wayMost(spread);
        double least = 0.8 * wayLeast, most = 0.85 * wayMost;
        record Spot(BlockPos at, double off, boolean aside) {}
        List<Spot> spots = new ArrayList<>();
        for (NavNode node : graph.nodesInBox(to, (int) wayMost, 40)) {
            double far = Math.sqrt(node.feetPos().distSqr(to));
            if (far < START_LEAST || far > wayMost || !joined.test(node)) continue;
            // By chance among those equally good, the wanted side before the others.
            boolean aside = !Double.isNaN(side) && TollerMemory.between(Math.toDegrees(Math.atan2(node.feetPos().getX() - to.getX(), node.feetPos().getZ() - to.getZ())), side) > SIDE_WIDE;
            spots.add(new Spot(node.feetPos(), Math.floor(Math.max(0, Math.max(least - far, far - most)) / 4) + (aside ? 1 : 0) + 0.9 * level.random.nextDouble(), aside));
        }
        spots.sort(Comparator.comparingDouble(Spot::off));
        // First where his arrival can be filmed, on the side he was heard from.
        List<BlockPos> looked = new ArrayList<>();
        int ways = 0;
        double wanted = (wayLeast + wayMost) / 2;
        Start seen = null;
        for (Spot spot : spots) {
            if (looked.size() >= VIEW_CHECKS || ways >= START_CHECKS) break;
            if (spot.aside || looked.stream().anyMatch(other -> other.distSqr(spot.at) < VIEW_APART * VIEW_APART)) continue;
            NavNode node = graph.nodeAt(spot.at.getX(), spot.at.getY(), spot.at.getZ());
            if (node == null || !level.isPositionEntityTicking(spot.at) || !isRoomToRise(level, node, rules)) continue;
            looked.add(spot.at);
            if (!isWorthFilming(level, spot.at, to)) continue;
            ways++;
            double way = length(level, spot.at);
            if (way >= wayLeast && way <= wayMost) return new Start(spot.at, way);
            if (way >= 0 && (seen == null || Math.abs(way - wanted) < Math.abs(seen.way - wanted))) seen = new Start(spot.at, way);
        }
        List<BlockPos> tried = new ArrayList<>();
        Start best = null;
        for (Spot spot : spots) {
            if (tried.size() >= START_CHECKS) break;
            if (tried.stream().anyMatch(other -> other.distSqr(spot.at) < START_APART * START_APART)) continue;
            NavNode node = graph.nodeAt(spot.at.getX(), spot.at.getY(), spot.at.getZ());
            if (node == null || !level.isPositionEntityTicking(spot.at) || !isRoomToRise(level, node, rules)) continue;
            tried.add(spot.at);
            double way = length(level, spot.at);
            if (way < 0) continue;
            if (way >= wayLeast && way <= wayMost) return new Start(spot.at, way);
            if (best == null || Math.abs(way - wanted) < Math.abs(best.way - wanted)) best = new Start(spot.at, way);
        }
        // None is as long as it should be: then hardly worse, but seen.
        return best == null || seen != null && Math.abs(seen.way - wanted) <= Math.abs(best.way - wanted) + SEEN_WORTH ? seen : best;
    }

    /** Which way he looks when he rises there. */
    public static float facing(BlockPos at, BlockPos to) {
        return (float) (Mth.atan2(to.getZ() - at.getZ(), to.getX() - at.getX()) * Mth.RAD_TO_DEG) - 90;
    }

    /** From before him, that is: his face is seen. */
    private static boolean isWorthFilming(ServerLevel level, BlockPos at, BlockPos to) {
        for (double side : ArrivalPath.SIDES) if (CameraView.isClear(level, ArrivalPath.from(side), Vec3.atBottomCenterOf(at), facing(at, to))) return true;
        return false;
    }

    /** How far from the bell the houses reach: three of four doors are nearer than this (blocks). */
    private double spread(BlockPos bell) {
        double[] doors = village.getBuildings().stream().filter(one -> one.isValid() && one.getDoorPos() != null)
                .mapToDouble(one -> Math.sqrt(one.getDoorPos().distSqr(bell))).sorted().toArray();
        return doors.length == 0 ? 0 : doors[Math.min(doors.length - 1, doors.length * 3 / 4)];
    }

    /** How long his way from there to the bell is (blocks), less than 0: none. */
    public double length(ServerLevel level, BlockPos from) {
        BlockPos to = goal(level);
        NavGraph graph = village.getGraph();
        RouteRules rules = rules(level);
        if (to == null || graph == null || rules == null) return -1;
        AStarPathfinder.Route route = AStarPathfinder.findRoute(graph, from, to, true, java.util.Set.of(), java.util.Set.of(), rules);
        if (route == null) return -1;
        double blocks = 0;
        BlockPos last = from;
        for (BlockPos step : route.waypoints()) {
            blocks += Math.sqrt(last.distSqr(step));
            last = step;
        }
        return blocks;
    }

    /** Whether a raider's way to his goal goes on from there: he came up at that place behind somebody. */
    public boolean isOnWay(ServerLevel level, BlockPos feet) {
        BlockPos to = goal(level);
        NavGraph graph = village.getGraph();
        RouteRules rules = rules(level);
        if (to == null || graph == null || rules == null) return false;
        for (NavNode node : graph.nodesInBox(feet, 0, 1)) {
            if (node.isRoutable() && !node.portal && !node.climb && rules.mayEnter(node) && goesOnFrom(graph, rules, node.feetPos(), to)) return true;
        }
        return false;
    }

    private static boolean isRoomToRise(ServerLevel level, NavNode node, RouteRules rules) {
        if (!node.isRoutable() || node.portal || node.climb || !rules.mayEnter(node)) return false;
        BlockPos feet = node.feetPos();
        if (!level.canSeeSky(feet) || !NavGraph.isDryWalkable(level, feet)) return false;
        for (int up = 1; up < RISE_ROOM; up++) if (!level.getBlockState(feet.above(up)).getCollisionShape(level, feet.above(up)).isEmpty()) return false;
        for (Player player : level.players()) if (!player.isSpectator() && player.distanceToSqr(Vec3.atBottomCenterOf(feet)) < PLAYERS_SQ) return false;
        return true;
    }

    /** For the test command: where he goes and how far it still is. */
    public String tell(ServerLevel level) {
        BlockPos to = goal(level);
        return to == null ? "nowhere to walk to" : String.format(java.util.Locale.ROOT, "%s at %d %d %d, %.0f blocks off", bell != null ? "the bell" : "the Town Hall",
                to.getX(), to.getY(), to.getZ(), Math.sqrt(toller.blockPosition().distSqr(to)));
    }
}
