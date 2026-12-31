package com.alex.test.village.villagers.guard.behavior.combat;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.AStarPathfinder;
import com.alex.test.village.FollowWalk;
import com.alex.test.village.MoveToCommand;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.RouteRules;
import com.alex.test.village.VillageManager;
import com.alex.test.village.WalkFeel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.walk.LedWalk;
import com.alex.test.village.walk.WalkMind;
import com.alex.test.village.walk.WalkRules;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Close-range footwork for a fighting guard or captain: walking straight at a
 * mob it can see instead of planning a village-graph route to it, standing at
 * sword's length on a side no other defender has taken, zig-zagging in on a
 * shooter, lunging into a counter-swing, and stepping out of an axe's reach.
 *
 * <p>The village graph is the right tool for crossing a village but far too
 * slow for a fight: every step was "pick a graph spot, wait for an async A*,
 * walk, arrive, pick again", while a zombie re-aims at its target every tick.
 * Within {@link #DIRECT_RANGE} blocks, level and in sight, this leads the guard
 * to the mob's predicted position, looked at anew every few ticks, by the walk
 * everybody shares ({@link LedWalk}); straight at the spot where the ground
 * carries all the way, while the first way is looked for and for the last bit.
 * It gives up -- and the caller falls back on the village route -- when there is
 * no short way or the guard stops gaining ground, and stays inside the village
 * graph's bounds, which the villager model enforces.
 *
 * <p>The step back from an axe and the run clear of a lit creeper are walked on
 * routes of the village map planned on the spot.
 */
public final class GuardFootwork {

    private static final double DIRECT_RANGE = 10.0D;
    /** Shooters are chased directly from farther out: they back off and keep shooting. */
    private static final double DIRECT_RANGE_RANGED = 18.0D;
    private static final double MAX_DIRECT_Y_DIFF = 1.5D;
    /** With {@link WalkFeel#chaseMargin}, a direct chase already running holds this much farther out... */
    private static final double HOLD_EXTRA_RANGE = 2.0D;
    /** ...this much more height apart... */
    private static final double HOLD_EXTRA_Y_DIFF = 0.75D;
    /** ...and this long out of sight. */
    private static final int HOLD_SIGHT_GRACE_TICKS = 10;
    private static final int REPATH_TICKS = 5;
    /** The mob's position is led by this many ticks of its current motion... */
    private static final int LEAD_TICKS = 6;
    /** ...but never by more than this many blocks. */
    private static final double MAX_LEAD = 1.5D;
    /** Ticks without getting closer before the direct chase is given up. */
    private static final int NO_PROGRESS_TICKS = 30;
    /** After giving up, the graph route is used for this long. */
    private static final int BLOCKED_TICKS = 60;
    private static final double PROGRESS_STEP = 0.3D;
    /** Spacing of the doorway checks along the line to the mob, in blocks. */
    private static final double DOORWAY_SAMPLE_STEP = 0.25D;

    /** A shooter farther than this is closed on in a zig-zag. */
    private static final double ZIGZAG_MIN_DIST = 6.0D;
    private static final double ZIGZAG_OFFSET = 1.6D;
    private static final double ZIGZAG_STEP = 4.0D;
    private static final int ZIGZAG_MIN_TICKS = 14;
    private static final int ZIGZAG_JITTER_TICKS = 10;

    /** Stand spots this close to another defender are taken. */
    private static final double TAKEN_SPOT_DIST_SQ = 1.3D * 1.3D;
    /** Sides tried around the mob, in degrees off the guard's own line of approach. */
    private static final double[] FLANK_ANGLES = {0.0D, 45.0D, -45.0D, 90.0D, -90.0D};

    /** Speed of a lunge step during a swing's wind-up (blocks per tick). */
    private static final double LUNGE_SPEED = 0.18D;
    private static final double DODGE_DIST = 1.6D;

    /** Steps back: a route longer than this many tiles per block of step is a detour, not a step. */
    private static final double MAP_STEP_TILES_PER_BLOCK = 2.0D;
    private static final int MAP_STEP_EXTRA_TILES = 3;
    /** Routes planned at most per look (each one a search of the map, on the spot). */
    private static final int MAP_STEP_MAX_PLANS = 3;
    /** After a look found no map step, or a step got stuck, the map is not searched again for this long. */
    private static final int MAP_STEP_LOOK_AGAIN_TICKS = 10;
    /** Sides tried for a creeper when no step back on {@link #FLANK_ANGLES} is free; the farthest tile from it wins. */
    private static final double[] WIDE_ANGLES = {0.0D, 35.0D, -35.0D, 70.0D, -70.0D, 105.0D, -105.0D, 140.0D, -140.0D};

    /** A chase route longer than this many tiles per block to the mob, plus the extra, goes round: left to the village route. */
    private static final double CHASE_TILES_PER_BLOCK = 2.0D;
    private static final int CHASE_EXTRA_TILES = 6;
    /**
     * The shared walk: a new way every five ticks at most, once the spot has moved 1.5 blocks. Stuck once, or no way twice: the village route takes over.
     * Through no door or gate: those are the village route's, which opens them and shuts them behind the guard. Only so many tiles are looked at:
     * a foe behind a fence would have every guard search the whole village, again and again.
     */
    private static final int CLOSE_BY = 800;
    private static final WalkRules CLOSES_IN = new WalkRules(new WalkMind.Habits(REPATH_TICKS, REPATH_TICKS, 8, 1.5, 1.5, 1, 2, 0, 0, 0),
            graph -> RouteRules.OPENS_NOTHING).hurryingToTheEnd().asNearAsItGets(CLOSE_BY);

    /** So near its spot it stands. */
    private static final double AT_IT = 0.2D;

    private boolean active;
    /** Game time the guard last saw its mob from here; see {@link #HOLD_SIGHT_GRACE_TICKS}. */
    private long lastSightAt = Long.MIN_VALUE / 2;
    private int repathTimer;
    private long blockedUntil;
    private int noProgressTicks;
    private double bestDist = Double.MAX_VALUE;
    private int zigzagSide = 1;
    private int zigzagTimer;
    /** A step back walked on the village map, planned on the spot; see {@link #backOff}. */
    @Nullable private MoveToCommand mapStep;
    private long mapStepLookAt = Long.MIN_VALUE;
    /** The close chase on the shared walk, the tile and the spot it goes for, and the way whose length was looked at already; see {@link #closeIn}. */
    @Nullable private LedWalk closing;
    @Nullable private BlockPos chaseTile;
    @Nullable private VillageManager closingIn;
    @Nullable private Vec3 closingTo;
    @Nullable private Object closingWay;

    public boolean isActive() {
        return active;
    }

    /** Whether the direct chase may run against {@code foe} now. */
    public boolean canChase(Activity.Context ctx, LivingEntity foe, boolean ranged) {
        if (ctx.level().getGameTime() < blockedUntil) return false;
        NavGraph graph = ctx.mgr().getGraph();
        if (graph == null) return false;
        NpcEntity npc = ctx.npc();
        if (npc.isInWaterOrBubble() || npc.onClimbable()) return false;
        // Already running straight at it, a little more room before giving that
        // up for the village route (WalkFeel.chaseMargin). With one line for both,
        // a mob hopping across the height limit, or stepping back and forth
        // across the range, flipped the guard between the two every few ticks,
        // and every flip braked it and planned again.
        boolean holding = WalkFeel.chaseMargin && active;
        double maxY = MAX_DIRECT_Y_DIFF + (holding ? HOLD_EXTRA_Y_DIFF : 0.0D);
        if (Math.abs(npc.getY() - foe.getY()) > maxY) return false;
        double range = (ranged ? DIRECT_RANGE_RANGED : DIRECT_RANGE) + (holding ? HOLD_EXTRA_RANGE : 0.0D);
        if (npc.distanceToSqr(foe) > range * range) return false;
        if (!graph.isInsideBounds(npc.blockPosition()) || !graph.isInsideBounds(foe.blockPosition())) {
            return false;
        }
        // A door or gate between the guard and its mob is walked through on
        // the village route, which opens it and shuts it behind the guard.
        // Switching to footwork there shut the door the route had just opened,
        // took away the line of sight, and the guard flicked the door open and
        // shut.
        if (doorwayInTheWay(ctx.level(), npc, foe)) return false;
        long now = ctx.level().getGameTime();
        if (npc.hasLineOfSight(foe)) {
            lastSightAt = now;
            return true;
        }
        // A fence post or a leaf between them for a moment is no reason to
        // drop the chase for a route.
        return holding && now - lastSightAt <= HOLD_SIGHT_GRACE_TICKS;
    }

    private static boolean isDoorway(BlockState state) {
        return state.getBlock() instanceof DoorBlock || state.getBlock() instanceof FenceGateBlock;
    }

    /**
     * True when the guard stands in a doorway, or a door or fence gate lies on
     * the straight line from the guard to {@code foe}.
     */
    private static boolean doorwayInTheWay(Level level, NpcEntity npc, LivingEntity foe) {
        AABB box = npc.getBoundingBox();
        int feetY = Mth.floor(npc.getY() + 0.01D);
        for (int x = Mth.floor(box.minX); x <= Mth.floor(box.maxX - 1.0E-7D); x++) {
            for (int z = Mth.floor(box.minZ); z <= Mth.floor(box.maxZ - 1.0E-7D); z++) {
                if (isDoorway(level.getBlockState(new BlockPos(x, feetY, z)))
                        || isDoorway(level.getBlockState(new BlockPos(x, feetY + 1, z)))) {
                    return true;
                }
            }
        }
        Vec3 from = npc.position();
        Vec3 to = foe.position();
        int samples = Mth.ceil(from.distanceTo(to) / DOORWAY_SAMPLE_STEP);
        for (int i = 1; i <= samples; i++) {
            Vec3 p = from.lerp(to, (double) i / samples);
            BlockPos cell = BlockPos.containing(p.x, p.y + 0.1D, p.z);
            if (isDoorway(level.getBlockState(cell)) || isDoorway(level.getBlockState(cell.above()))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Steers at {@code foe}: to a free spot at sword's length on the guard's
     * side of it, or, for a shooter still far off, in a zig-zag towards it.
     *
     * @return false when the chase has failed and the graph route should take over
     */
    public boolean chase(Activity.Context ctx, LivingEntity foe, float speed, boolean ranged,
                         List<NpcEntity> otherDefenders, double swingReach) {
        NpcEntity npc = ctx.npc();
        dropMapStep(npc);
        NavGraph graph = ctx.mgr().getGraph();
        if (graph == null) return fail(ctx);
        if (!active) {
            active = true;
            repathTimer = 0;
            noProgressTicks = 0;
            bestDist = Double.MAX_VALUE;
        }

        double dist = GuardCombatRules.edgeDistance(npc, foe);
        if (dist < bestDist - PROGRESS_STEP) {
            bestDist = dist;
            noProgressTicks = 0;
        } else if (++noProgressTicks > NO_PROGRESS_TICKS) {
            return fail(ctx);
        }

        return closeIn(ctx, npc, graph, foe, speed, ranged, otherDefenders, swingReach, dist);
    }

    /** The close chase on the shared walk; false: the village route takes over. */
    private boolean closeIn(Activity.Context ctx, NpcEntity npc, NavGraph graph, LivingEntity foe, float speed,
                            boolean ranged, List<NpcEntity> otherDefenders, double swingReach, double dist) {
        // In deep water the villagers' own swim-out has it: the village route waits for that.
        if (ctx.model().isEscapingWater()) return fail(ctx);
        closingIn = ctx.mgr();
        if (closing == null) closing = new LedWalk(npc, () -> closingIn, walk -> CLOSES_IN, false);
        if (chaseTile == null || --repathTimer <= 0) {
            if (chaseTile == null) npc.getNavigation().stop();
            repathTimer = REPATH_TICKS;
            Vec3 lead = leadPosition(foe);
            Vec3 goal = ranged && dist > ZIGZAG_MIN_DIST
                    ? zigzagPoint(ctx, npc, lead, dist)
                    : standPoint(ctx, npc, foe, lead, otherDefenders, swingReach);
            if (goal == null || !graph.isInsideBounds(BlockPos.containing(goal))) goal = lead;
            BlockPos tile = chaseTileNear(graph, goal, foe);
            // The spot may be in a wall or over a gap; the mob's own tile still closes in.
            if (tile == null && goal != lead) tile = chaseTileNear(graph, goal = lead, foe);
            if (tile == null) return fail(ctx);
            chaseTile = tile;
            closingTo = goal;
        }
        WalkMind.State state = closing.tick(chaseTile, speed, true);
        if (state == WalkMind.State.NO_WAY) return fail(ctx);
        Object way = closing.way();
        if (way != null) {
            if (way == closingWay) return true;
            closingWay = way;
            // A long way round, or one through a door, is walked by the village route.
            return !closing.endsShort() && closing.left() <= dist * CHASE_TILES_PER_BLOCK + CHASE_EXTRA_TILES || fail(ctx);
        }
        BlockPos spot = BlockPos.containing(closingTo.x, chaseTile.getY(), closingTo.z);
        // At the spot already it stands: a step on the spot would turn it to and fro.
        if (npc.position().subtract(closingTo).horizontalDistanceSqr() > AT_IT * AT_IT && AStarPathfinder.isStraight(graph, NavGraph.feetCell(npc), spot)) {
            npc.getMoveControl().setWantedPosition(closingTo.x, chaseTile.getY(), closingTo.z, speed);
        }
        return true;
    }

    /** Lets go of the close chase on the shared walk. */
    private void dropClosing() {
        if (closing == null || closingTo == null) return;
        closing.stop();
        chaseTile = null;
        closingTo = null;
        closingWay = null;
    }

    /** The routable map tile at {@code spot} (at the mob's height), inside the border; null if none. */
    @Nullable
    private static BlockPos chaseTileNear(NavGraph graph, Vec3 spot, LivingEntity foe) {
        NavNode node = graph.nearestRoutable(BlockPos.containing(spot.x, foe.getY(), spot.z), 1, 2);
        if (node == null || !graph.isInsideBounds(node.feetPos())) return null;
        return node.feetPos();
    }

    /** Re-plans on the next tick: after being shoved, or when the stance changes pace. */
    public void repathNow() {
        repathTimer = 0;
    }

    /** Stops steering; the caller holds the guard still or hands over to another move. */
    public void stop(Activity.Context ctx) {
        if (active) ctx.npc().getNavigation().stop();
        dropMapStep(ctx.npc());
        dropClosing();
        active = false;
        repathTimer = 0;
        noProgressTicks = 0;
        bestDist = Double.MAX_VALUE;
    }

    private boolean fail(Activity.Context ctx) {
        stop(ctx);
        blockedUntil = ctx.level().getGameTime() + BLOCKED_TICKS;
        return false;
    }

    /** Where the mob will be in a few ticks, going by its motion now. */
    private static Vec3 leadPosition(LivingEntity foe) {
        Vec3 motion = foe.getDeltaMovement();
        Vec3 flat = new Vec3(motion.x, 0.0D, motion.z).scale(LEAD_TICKS);
        if (flat.lengthSqr() > MAX_LEAD * MAX_LEAD) flat = flat.normalize().scale(MAX_LEAD);
        return foe.position().add(flat);
    }

    /**
     * A spot {@link GuardCombatRules#standReach} of the swing reach from the mob's hitbox, on the
     * guard's side of it if that is free, otherwise swung round to a side no
     * other defender stands on, so two guards do not shoulder each other out of
     * reach of the same zombie.
     */
    private static Vec3 standPoint(Activity.Context ctx, NpcEntity npc, LivingEntity foe, Vec3 lead,
                                   List<NpcEntity> otherDefenders, double swingReach) {
        Vec3 away = new Vec3(npc.getX() - lead.x, 0.0D, npc.getZ() - lead.z);
        if (away.lengthSqr() < 1.0e-4) {
            Vec3 look = npc.getViewVector(1.0F);
            away = new Vec3(-look.x, 0.0D, -look.z);
        }
        away = away.normalize();
        double radius = GuardCombatRules.standReach(swingReach) + foe.getBbWidth() * 0.5D;
        Vec3 fallback = null;
        for (double angle : FLANK_ANGLES) {
            Vec3 dir = away.yRot((float) Math.toRadians(angle));
            Vec3 spot = new Vec3(lead.x + dir.x * radius, foe.getY(), lead.z + dir.z * radius);
            if (!hasRoom(ctx, npc, spot)) continue;
            if (fallback == null) fallback = spot;
            if (!isTaken(spot, otherDefenders)) return spot;
        }
        return fallback;
    }

    /** A point a few blocks towards the shooter and off to one side, the side flipping now and then. */
    private Vec3 zigzagPoint(Activity.Context ctx, NpcEntity npc, Vec3 lead, double dist) {
        if (--zigzagTimer <= 0) {
            zigzagSide = -zigzagSide;
            zigzagTimer = ZIGZAG_MIN_TICKS + npc.getRandom().nextInt(ZIGZAG_JITTER_TICKS + 1);
        }
        Vec3 toward = new Vec3(lead.x - npc.getX(), 0.0D, lead.z - npc.getZ());
        if (toward.lengthSqr() < 1.0e-4) return null;
        toward = toward.normalize();
        Vec3 side = new Vec3(-toward.z, 0.0D, toward.x).scale(zigzagSide * ZIGZAG_OFFSET);
        double step = Math.min(ZIGZAG_STEP, Math.max(1.0D, dist - 2.0D));
        Vec3 spot = new Vec3(npc.getX() + toward.x * step + side.x, npc.getY(),
                npc.getZ() + toward.z * step + side.z);
        if (hasRoom(ctx, npc, spot)) return spot;
        // Blocked on this side: try the other one before going straight in.
        zigzagSide = -zigzagSide;
        spot = new Vec3(npc.getX() + toward.x * step - side.x, npc.getY(),
                npc.getZ() + toward.z * step - side.z);
        return hasRoom(ctx, npc, spot) ? spot : null;
    }

    private static boolean isTaken(Vec3 spot, List<NpcEntity> otherDefenders) {
        for (NpcEntity other : otherDefenders) {
            double dx = other.getX() - spot.x;
            double dz = other.getZ() - spot.z;
            if (dx * dx + dz * dz <= TAKEN_SPOT_DIST_SQ) return true;
        }
        return false;
    }

    /** Room for the guard's body at {@code spot}, with ground under it. */
    private static boolean hasRoom(Activity.Context ctx, NpcEntity npc, Vec3 spot) {
        if (!ctx.level().noCollision(npc, npc.getBoundingBox().move(spot.subtract(npc.position())))) {
            return false;
        }
        BlockPos below = BlockPos.containing(spot.x, spot.y - 0.5D, spot.z);
        return !ctx.level().getBlockState(below).getCollisionShape(ctx.level(), below).isEmpty();
    }

    // =========================================================================
    // Lunge and dodge
    // =========================================================================

    /**
     * One step of a lunge during a counter-swing's wind-up: started from where
     * a shove left the guard, the swing closes the gap so the blade still meets
     * the mob. Stops once the mob is within ordinary swing reach, and short of
     * any drop. Ordinary swings plant their feet and never lunge.
     */
    public static void lungeStep(Activity.Context ctx, LivingEntity foe, double swingReach) {
        NpcEntity npc = ctx.npc();
        npc.getNavigation().stop();
        npc.setSpeed(0f);
        npc.xxa = 0f;
        npc.zza = 0f;
        Vec3 toward = new Vec3(foe.getX() - npc.getX(), 0.0D, foe.getZ() - npc.getZ());
        Vec3 motion = npc.getDeltaMovement();
        if (toward.lengthSqr() < 1.0e-4
                || GuardCombatRules.edgeDistance(npc, foe) <= swingReach
                || !npc.onGround()) {
            npc.setDeltaMovement(0.0D, motion.y, 0.0D);
            return;
        }
        toward = toward.normalize();
        BlockPos ahead = BlockPos.containing(npc.getX() + toward.x * 0.6D, npc.getY() - 0.5D,
                npc.getZ() + toward.z * 0.6D);
        if (ctx.level().getBlockState(ahead).getCollisionShape(ctx.level(), ahead).isEmpty()) {
            npc.setDeltaMovement(0.0D, motion.y, 0.0D);
            return;
        }
        npc.setDeltaMovement(toward.x * LUNGE_SPEED, motion.y, toward.z * LUNGE_SPEED);
    }

    /**
     * Steps back out of {@code foe}'s reach -- used against an axe, which a
     * shield cannot stop. Returns true while the step is still going.
     */
    public boolean dodge(Activity.Context ctx, LivingEntity foe, float speed) {
        return backOff(ctx, foe, DODGE_DIST, speed, false);
    }

    /**
     * Gets well clear of {@code foe} -- a creeper whose fuse is burning -- to at
     * least {@code dist} blocks from it. Returns true while still backing off.
     */
    public boolean evade(Activity.Context ctx, LivingEntity foe, double dist, float speed) {
        NpcEntity npc = ctx.npc();
        double gap = Math.sqrt(npc.distanceToSqr(foe));
        if (gap >= dist) {
            dropMapStep(npc);
            dropClosing();
            npc.getNavigation().stop();
            return true;
        }
        return backOff(ctx, foe, dist - gap + 1.0D, speed, true);
    }

    // =========================================================================
    // Stepping back on the village map
    // =========================================================================

    /**
     * The step back is a map tile straight away from the foe or to a side
     * ({@link #FLANK_ANGLES}), walked by the route follower on
     * a route planned on the spot, so it starts this tick, opens no gap it cannot cross
     * and never steps off a ledge the map does not link. A tile the map only reaches the
     * long way round is no step back and is passed over. Against a creeper with no free
     * step on those sides, the farthest map tile from it on any side ({@link #WIDE_ANGLES}).
     * Each new step is chosen when the last one ends; true while one is under way.
     */
    private boolean backOff(Activity.Context ctx, LivingEntity foe, double stepDist, float speed, boolean creeper) {
        NpcEntity npc = ctx.npc();
        dropClosing();
        if (tickMapStep(ctx, npc)) return true;
        long now = ctx.level().getGameTime();
        if (now < mapStepLookAt) return false;
        if (pickMapStep(ctx, npc, foe, stepDist, speed, FLANK_ANGLES, 1, false)) return true;
        if (creeper && pickMapStep(ctx, npc, foe, stepDist, speed, WIDE_ANGLES, 2, true)) return true;
        mapStepLookAt = now + MAP_STEP_LOOK_AGAIN_TICKS;
        return false;
    }

    /** Ticks the map step under way; true while it goes on. */
    private boolean tickMapStep(Activity.Context ctx, NpcEntity npc) {
        if (mapStep == null) return false;
        MoveToCommand.Status status = mapStep.tick(npc);
        if (status == MoveToCommand.Status.RUNNING) {
            // A quick step: no slowing into its end.
            npc.setWalkEndEase(1.0F);
            return true;
        }
        if (status == MoveToCommand.Status.STUCK) {
            mapStepLookAt = ctx.level().getGameTime() + MAP_STEP_LOOK_AGAIN_TICKS;
        }
        dropMapStep(npc);
        return false;
    }

    private boolean pickMapStep(Activity.Context ctx, NpcEntity npc, LivingEntity foe, double stepDist,
                                float speed, double[] angles, int xzRadius, boolean farthestFirst) {
        NavGraph graph = ctx.mgr().getGraph();
        if (graph == null || graph.isEmpty()) return false;
        Vec3 away = new Vec3(npc.getX() - foe.getX(), 0.0D, npc.getZ() - foe.getZ());
        if (away.lengthSqr() < 1.0e-4) return false;
        away = away.normalize();
        BlockPos feet = NavGraph.feetCell(npc);
        double gapSq = flatDistSq(npc.getX(), npc.getZ(), foe);
        List<BlockPos> tiles = new ArrayList<>();
        for (double angle : angles) {
            Vec3 dir = away.yRot((float) Math.toRadians(angle));
            BlockPos aim = BlockPos.containing(npc.getX() + dir.x * stepDist, feet.getY(),
                    npc.getZ() + dir.z * stepDist);
            NavNode node = graph.nearestRoutable(aim, xzRadius, 2);
            if (node == null) continue;
            BlockPos tile = node.feetPos();
            if (tile.equals(feet) || tiles.contains(tile) || !graph.isInsideBounds(tile)) continue;
            // Never nearer to it than where the guard stands now.
            if (flatDistSq(tile.getX() + 0.5D, tile.getZ() + 0.5D, foe) <= gapSq) continue;
            if (!ctx.model().canReach(graph, tile)) continue;
            tiles.add(tile);
        }
        if (farthestFirst) {
            tiles.sort(Comparator.comparingDouble(
                    (BlockPos t) -> flatDistSq(t.getX() + 0.5D, t.getZ() + 0.5D, foe)).reversed());
        }
        int maxTiles = (int) Math.ceil(stepDist * MAP_STEP_TILES_PER_BLOCK) + MAP_STEP_EXTRA_TILES;
        int plans = 0;
        for (BlockPos tile : tiles) {
            if (++plans > MAP_STEP_MAX_PLANS) break;
            AStarPathfinder.Route route = AStarPathfinder.findRoute(
                    graph, npc.blockPosition(), tile, true, Set.of(), Set.of());
            if (route == null || route.tiles().size() > maxTiles) continue;
            MoveToCommand walk = FollowWalk.forRoute(graph, npc, route, speed, true, 0, Set.of());
            if (walk == null) continue;
            npc.getNavigation().stop();
            mapStep = walk;
            // The chase that follows starts fresh: a progress mark left from before the step back would count it as getting nowhere.
            active = true;
            repathTimer = 0;
            noProgressTicks = 0;
            bestDist = Double.MAX_VALUE;
            tickMapStep(ctx, npc);
            return true;
        }
        return false;
    }

    /** Lets go of the map step, closing any door or gate it opened. */
    private void dropMapStep(NpcEntity npc) {
        if (mapStep == null) return;
        mapStep.closeAllOpenedDoors(npc);
        mapStep = null;
        npc.setLadderClimbTarget(null);
    }

    private static double flatDistSq(double x, double z, LivingEntity foe) {
        double dx = x - foe.getX();
        double dz = z - foe.getZ();
        return dx * dx + dz * dz;
    }
}
