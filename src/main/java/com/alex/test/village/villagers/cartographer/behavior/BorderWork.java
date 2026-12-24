package com.alex.test.village.villagers.cartographer.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.NavReachability;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.DiaryWork;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.brain.OpenGround;
import com.alex.test.village.cartography.BorderOrder;
import com.alex.test.village.cartography.BorderPosts;
import com.alex.test.village.cartography.RoadGround;
import com.alex.test.village.villagers.cartographer.CartographerBalance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

/**
 * One go at marking the village's edge for a border somebody paid for ({@link BorderOrder}): up to
 * {@value CartographerBalance#BORDER_POSTS_A_GO} posts knocked in, or fetched from the old edge and put up at the new
 * one. A place he can't get to is told off at once, so the village never waits for it.
 */
final class BorderWork {

    /** How far round a spot he looks for a place he can walk to, in blocks. */
    private static final int SEARCH = 24, SEARCH_HEIGHT = 40;
    /** A post this near to a spot is the one that marks it already. */
    private static final int SAME_SPOT = SEARCH + 2;

    /**
     * {@code spot} is null for a post to be pulled out; {@code there} says a post stands there already. Without a
     * {@code foot} he only goes near: the land there is not loaded, and nobody can tell yet where a post fits.
     */
    private record Target(@Nullable BorderOrder.Spot spot, @Nullable BlockPos foot, BlockPos stand, boolean there) {}

    private final BorderOrder order;
    private final BorderOrder.Stage stage;
    /** Walks that went wrong in this go: a second time and he gives the place up. */
    private final Set<Object> failed = new HashSet<>();
    /** Spots he went near to already, and old posts nobody gets to in this go. */
    private final Set<BorderOrder.Spot> neared = new HashSet<>();
    private final Set<Long> leftAlone = new HashSet<>();
    @Nullable private Target target;
    @Nullable private MoveActivity move;
    private boolean carries;
    @Nullable private WorkPose pose;
    private int left = CartographerBalance.BORDER_POSTS_A_GO, done;

    private BorderWork(BorderOrder order) {
        this.order = order;
        stage = order.stage();
    }

    /** The posts of the running order, held for him; null when there is nothing to do for them now. */
    @Nullable
    static BorderWork find(Activity.Context ctx) {
        BorderOrder order = ctx.mgr().mapOrders().border();
        if (order.stage() == BorderOrder.Stage.NONE || ctx.mgr().getGraph() == null) return null;
        BorderWork work = new BorderWork(order);
        return work.hasTask(ctx) && ctx.mgr().getClaims().claim(claim(), ctx.model().npcId) ? work : null;
    }

    /** Held while he marks the edge, so two Cartographers never run after the same posts. */
    private static BlockPos claim() { return new BlockPos(0, -2034, 0); }

    int postsDone() { return done; }
    boolean isWalking() { return move != null; }

    // =========================================================================
    // What to do next
    // =========================================================================

    private boolean hasTask(Activity.Context ctx) {
        return nearestSpot(ctx) != null || stage == BorderOrder.Stage.MOVING && nearestLeaving(ctx) != null;
    }

    /** An old post first, then the open spot nearest to it, and so on round the village. Null when nothing is left. */
    @Nullable
    private Target next(Activity.Context ctx) {
        BorderOrder.Spot spot = nearestSpot(ctx);
        // The new land takes a moment to be known: the old posts come out meanwhile.
        BlockPos old = stage == BorderOrder.Stage.MOVING && (!carries || spot == null) ? nearestLeaving(ctx) : null;
        if (old != null) {
            BlockPos stand = standAt(ctx, old);
            if (stand != null) return new Target(null, old, stand, true);
            // No way to it any more: it goes by itself, now or once its land is loaded.
            leftAlone.add(old.asLong());
            BorderPosts.takeDown(ctx.mgr(), ctx.level(), old);
            return null;
        }
        if (spot == null) return null;
        Target found = placeFor(ctx, spot);
        if (found == null) {
            order.skip(spot);
            ctx.mgr().markPersistentDataDirty();
        }
        return found;
    }

    /** The nearest open spot on land the village knows; the new land comes a moment after it grew. */
    @Nullable
    private BorderOrder.Spot nearestSpot(Activity.Context ctx) {
        int[] land = ctx.mgr().landChunks();
        if (land == null) return null;
        BlockPos feet = ctx.npc().blockPosition();
        BorderOrder.Spot best = null;
        double bestDist = Double.MAX_VALUE;
        for (BorderOrder.Spot spot : order.spots()) {
            if (spot.mark() != BorderOrder.Mark.OPEN) continue;
            if (spot.x >> 4 < land[0] || spot.z >> 4 < land[1] || spot.x >> 4 > land[2] || spot.z >> 4 > land[3]) continue;
            // One that went wrong is tried again last.
            double dist = Math.hypot(spot.x - feet.getX(), spot.z - feet.getZ()) + (failed.contains(spot) ? 10_000 : 0);
            if (dist >= bestDist) continue;
            best = spot;
            bestDist = dist;
        }
        return best;
    }

    @Nullable
    private BlockPos nearestLeaving(Activity.Context ctx) {
        BlockPos feet = ctx.npc().blockPosition(), best = null;
        for (long at : order.leaving()) {
            BlockPos foot = BlockPos.of(at);
            if (!leftAlone.contains(at) && (best == null || foot.distSqr(feet) < best.distSqr(feet))) best = foot;
        }
        return best;
    }

    /** Where the post for a spot goes, as near to it as he can walk; null when there is no such place. */
    @Nullable
    private Target placeFor(Activity.Context ctx, BorderOrder.Spot spot) {
        for (long at : order.posts()) {
            BlockPos foot = BlockPos.of(at);
            if (Math.max(Math.abs(foot.getX() - spot.x), Math.abs(foot.getZ() - spot.z)) > SAME_SPOT
                    || !BorderPosts.stands(ctx.level(), foot)) continue;
            BlockPos stand = standAt(ctx, foot);
            if (stand != null) return new Target(spot, foot, stand, true);
        }
        NavGraph graph = ctx.mgr().getGraph();
        Predicate<NavNode> reached = NavReachability.reachableFrom(graph, NavGraph.feetCell(ctx.npc()));
        if (reached == null) return null;
        Predicate<NavNode> open = OpenGround.openTest(ctx.mgr());
        BlockPos hall = ctx.mgr().getBellPos();
        BlockPos middle = new BlockPos(spot.x, hall == null ? ctx.npc().getBlockY() : hall.getY(), spot.z);
        // The nearest tiles to stand on, each a little further than the last, until a post fits beside one.
        java.util.PriorityQueue<NavNode> near = new java.util.PriorityQueue<>(java.util.Comparator.comparingDouble(node -> away(node, middle)));
        graph.forEachNodeInBox(middle, SEARCH, SEARCH_HEIGHT, node -> {
            if (node.isRoutable() && !node.portal && reached.test(node) && open.test(node)) near.add(node);
        });
        if (!near.isEmpty() && !ctx.level().isLoaded(middle) && neared.add(spot)) return new Target(spot, null, near.poll().feetPos(), false);
        RoadGround ground = new RoadGround(ctx.mgr(), ctx.level());
        for (int tries = 0; tries < 60 && !near.isEmpty(); tries++) {
            BlockPos stand = near.poll().feetPos();
            BlockPos foot = beside(ctx, ground, stand, middle);
            if (foot != null) return new Target(spot, foot, stand, false);
        }
        return null;
    }

    /** Along the ground, and a little for every block up or down: not a cellar, not a tree top. */
    private static double away(NavNode node, BlockPos middle) {
        BlockPos at = node.feetPos();
        double dx = at.getX() - middle.getX(), dz = at.getZ() - middle.getZ();
        return dx * dx + dz * dz - (at.getY() - middle.getY()) * 0.5;
    }

    /** The tile next to him nearest the edge that takes a post. */
    @Nullable
    private static BlockPos beside(Activity.Context ctx, RoadGround ground, BlockPos stand, BlockPos middle) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        // Straight in front of him, never at a corner: that is where the post comes down.
        for (Direction side : Direction.Plane.HORIZONTAL) {
            int x = stand.getX() + side.getStepX(), z = stand.getZ() + side.getStepZ();
            double dist = Math.hypot(x - middle.getX(), z - middle.getZ());
            if (dist >= bestDist) continue;
            BlockPos foot = BorderPosts.footAt(ctx.mgr(), ctx.level(), ground, x, z, stand.getY());
            if (foot == null) continue;
            best = foot;
            bestDist = dist;
        }
        return best;
    }

    /** A tile he can walk to beside a post that stands. */
    @Nullable
    private static BlockPos standAt(Activity.Context ctx, BlockPos foot) {
        NavGraph graph = ctx.mgr().getGraph();
        Predicate<NavNode> reached = NavReachability.reachableFrom(graph, NavGraph.feetCell(ctx.npc()));
        if (reached == null) return null;
        NavNode node = graph.nearestRoutable(foot, 2, 2, one -> {
            BlockPos at = one.feetPos();
            return !(at.getX() == foot.getX() && at.getZ() == foot.getZ()) && !one.portal
                    && Math.hypot(at.getX() - foot.getX(), at.getZ() - foot.getZ()) < 2.3 && reached.test(one);
        });
        return node == null ? null : node.feetPos();
    }

    // =========================================================================
    // Doing it
    // =========================================================================

    Activity.Status tick(Activity.Context ctx) {
        if (move != null) {
            Activity.Status status = move.tickOuter(ctx);
            if (status == Activity.Status.RUNNING) return status;
            move.stop(ctx);
            move = null;
            if (target != null && target.foot() == null) target = null; // near enough to see it now
            else if (target != null && RoadWork.isNear(ctx, target.stand())) pose = new WorkPose(target.stand(), target.foot());
            else if (target != null) giveUp(ctx);
        }
        // Grown, called off or out of time while he was on his way.
        if (left <= 0 || order.stage() != stage || ctx.mgr().getGraph() == null) return Activity.Status.DONE;
        if (target == null) {
            target = next(ctx);
            // One place a tick: looking for it is not free.
            if (target == null) return hasTask(ctx) ? Activity.Status.RUNNING : Activity.Status.DONE;
        }
        if (target.foot() != null && target.stand().equals(NavGraph.feetCell(ctx.npc())) && pose == null) {
            pose = new WorkPose(target.stand(), target.foot());
        }
        if (pose == null) {
            ctx.npc().setActivityLabel("mark border");
            move = new MoveActivity(target.stand(), VillagerModel.WALK_SPEED, true, true);
            return Activity.Status.RUNNING;
        }
        work(ctx);
        return Activity.Status.RUNNING;
    }

    /** The walk ended somewhere else: one more try at the end of the round, then the spot counts as it is. */
    private void giveUp(Activity.Context ctx) {
        Object what = target.spot() != null ? target.spot() : target.foot();
        if (!failed.add(what)) {
            if (target.spot() != null) order.skip(target.spot());
            else BorderPosts.takeDown(ctx.mgr(), ctx.level(), target.foot());
            ctx.mgr().markPersistentDataDirty();
        } else if (target.spot() == null) {
            // Off to the next spot; the old post gets its second try after it.
            carries = nearestSpot(ctx) != null;
        }
        target = null;
    }

    private void work(Activity.Context ctx) {
        if (!pose.settle(ctx)) return;
        if (target.spot() == null) pullOut(ctx);
        else if (target.there()) check(ctx);
        else putUp(ctx);
    }

    /** An old post comes out: dug loose, the hole patted shut. */
    private void pullOut(Activity.Context ctx) {
        BlockPos foot = target.foot();
        if (!pose.plays(VillagerAnimationState.CARTO_SHOVEL)) {
            if (isGone(ctx, foot)) return;
            begin(ctx, VillagerAnimationState.CARTO_SHOVEL, Items.IRON_SHOVEL);
        }
        pose.tick(ctx);
        if (pose.at(VillagerAnimationState.CARTO_SHOVEL_DIG_TICKS)) {
            leftAlone.add(foot.asLong());
            BorderPosts.takeDown(ctx.mgr(), ctx.level(), foot);
        }
        pose.sound(ctx, VillagerAnimationState.CARTO_SHOVEL_PAT_TICKS, SoundEvents.SHOVEL_FLATTEN.value(), 0.8f, 1.0f);
        if (!pose.roundOver()) return;
        carries = true;
        finish(ctx);
    }

    /** A post from last time stands here still: he looks at it and writes it down. */
    private void check(Activity.Context ctx) {
        BlockPos foot = target.foot();
        if (!pose.plays(VillagerAnimationState.CARTO_NOTE)) {
            if (isGone(ctx, foot)) return;
            begin(ctx, VillagerAnimationState.CARTO_NOTE, null);
        }
        pose.tick(ctx);
        pose.sound(ctx, 2, SoundEvents.BOOK_PAGE_TURN, 0.6f, 1.0f);
        if (pose.roundOver()) done(ctx);
    }

    /** A new post: set down, leaned on, knocked in twice, a torch on top. */
    private void putUp(Activity.Context ctx) {
        BlockPos foot = target.foot();
        if (!pose.plays(VillagerAnimationState.CARTO_POST)) begin(ctx, VillagerAnimationState.CARTO_POST, Items.OAK_FENCE);
        pose.tick(ctx);
        if (pose.at(VillagerAnimationState.CARTO_POST_DOWN_TICKS)) {
            if (!BorderPosts.setUp(ctx.mgr(), ctx.level(), foot)) {
                // Somebody built there or stands in the way: looked for anew, and the second time left out.
                if (!failed.add(target.spot())) order.skip(target.spot());
                finish(ctx);
                return;
            }
            order.placed(foot.asLong());
            ctx.mgr().markPersistentDataDirty();
        }
        pose.sound(ctx, VillagerAnimationState.CARTO_POST_KNOCK_TICKS, SoundEvents.WOOD_HIT, 1.0f, 0.7f);
        pose.sound(ctx, VillagerAnimationState.CARTO_POST_KNOCK_2_TICKS, SoundEvents.WOOD_HIT, 1.0f, 0.8f);
        if (pose.roundOver()) done(ctx);
    }

    private void begin(Activity.Context ctx, VillagerAnimationState clip, @Nullable Item shown) {
        ctx.npc().setActivityLabel("mark border");
        if (shown != null) CartographerActivity.hold(ctx, shown);
        pose.play(ctx, clip);
    }

    /** Somebody took the post: nothing to pull out, or a new one to put up. */
    private boolean isGone(Activity.Context ctx, BlockPos foot) {
        if (BorderPosts.stands(ctx.level(), foot)) return false;
        order.gone(foot.asLong());
        finish(ctx);
        return true;
    }

    private void done(Activity.Context ctx) {
        BlockPos foot = target.foot();
        BorderPosts.light(ctx.level(), foot);
        order.set(target.spot(), foot.asLong());
        carries = false;
        left--;
        done++;
        ctx.brain().onCartographerWork(ctx, CartographerBalance.POINTS_POST);
        DiaryWork.count(ctx, "POSTS", 1);
        finish(ctx);
    }

    private void finish(Activity.Context ctx) {
        ctx.mgr().markPersistentDataDirty();
        rest(ctx);
        target = null;
    }

    private void rest(Activity.Context ctx) {
        pose = null;
        ctx.npc().clearDisplayItem();
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
    }

    /** Lets go of everything; the posts that stand, stand. */
    void stop(Activity.Context ctx) {
        if (move != null) { move.stop(ctx); move = null; }
        rest(ctx);
        ctx.mgr().getClaims().release(claim(), ctx.model().npcId);
    }
}
