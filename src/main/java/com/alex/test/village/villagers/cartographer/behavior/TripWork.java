package com.alex.test.village.villagers.cartographer.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.NavReachability;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.FetchFromStorageActivity;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.brain.OpenGround;
import com.alex.test.village.cartography.MapTrip;
import com.alex.test.village.cartography.VillageTrips;
import com.alex.test.village.villagers.cartographer.CartographerBalance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.function.Predicate;

/**
 * Setting out on a trip somebody asked for ({@link MapTrip}): he fetches bread, paper and a compass, walks to the edge
 * of the village and looks out over the land. Then {@link VillageTrips} takes him away. Without a way to any edge he
 * goes from where he stands, so a walled village sends its Cartographer out too.
 */
final class TripWork {

    /** Places round the edge he looks at, and how far round each for a tile he can walk to. */
    private static final int EDGE_PLACES = 8, EDGE_SEARCH = 24, EDGE_SEARCH_HEIGHT = 40;
    /** Walks that may go wrong before he leaves from where he is. */
    private static final int WALKS = 3;
    /** So long he stands there at most, waiting to be off. */
    private static final int WAIT_TICKS = 100;

    private final MapTrip trip;
    @Nullable private Activity sub;
    @Nullable private Item fetching;
    private int fetchedBefore;
    @Nullable private MoveActivity move;
    @Nullable private BlockPos goal;
    @Nullable private WorkPose pose;
    private int place, placesLooked, walks, waited;
    private boolean atEdge, ready;

    private TripWork(MapTrip trip) {
        this.trip = trip;
    }

    /** The trip that was asked for, when this Cartographer can go now; null when there is none. */
    @Nullable
    static TripWork find(Activity.Context ctx) {
        MapTrip trip = ctx.mgr().mapOrders().trip();
        if (trip.stage() != MapTrip.Stage.ORDERED || trip.goal() == null || ctx.mgr().getGraph() == null) return null;
        long now = ctx.level().getGameTime();
        if (trip.restsUntil() > now && trip.restsUntil() - now <= CartographerBalance.TRIP_RETRY_TICKS) return null;
        if (ctx.brain().cartographerSkillLevel() < VillageTrips.levelFor(trip.goal())) return null;
        if (ctx.level().getOverworldClockTime() % 24_000L > CartographerBalance.TRIP_LEAVE_UNTIL || ctx.mgr().raids().inProgress()) return null;
        if (VillageTrips.missing(ctx.mgr(), ctx.level(), ctx.npc()) != null) return null;
        TripWork work = new TripWork(trip);
        work.place = ctx.npc().getRandom().nextInt(EDGE_PLACES);
        return ctx.mgr().getClaims().claim(claim(), ctx.model().npcId) ? work : null;
    }

    /** Held while he packs, so two Cartographers never both go. */
    private static BlockPos claim() { return new BlockPos(0, -2035, 0); }

    boolean isWalking() { return move != null; }

    Activity.Status tick(Activity.Context ctx) {
        if (trip.stage() != MapTrip.Stage.ORDERED) return Activity.Status.DONE; // called off
        if (sub != null) {
            Activity.Status status = sub.tickOuter(ctx);
            if (status == Activity.Status.RUNNING) return status;
            sub.stop(ctx);
            sub = null;
            if (VillageTrips.carried(ctx.npc(), fetching) <= fetchedBefore) return later(ctx);
        }
        if (move != null) {
            Activity.Status status = move.tickOuter(ctx);
            if (status == Activity.Status.RUNNING) return status;
            move.stop(ctx);
            move = null;
            atEdge = RoadWork.isNear(ctx, goal) || ++walks >= WALKS;
            goal = null;
        }
        if (!atEdge) {
            if (pack(ctx)) return Activity.Status.RUNNING;
            if (sub == null && !setOut(ctx)) atEdge = true;
            return Activity.Status.RUNNING;
        }
        return lookOut(ctx);
    }

    /** Fetches the next thing he has too little of; false when everything is in his pack. */
    private boolean pack(Activity.Context ctx) {
        for (VillageTrips.Supply supply : VillageTrips.SUPPLIES) {
            int has = VillageTrips.carried(ctx.npc(), supply.item());
            if (has >= supply.count()) continue;
            fetching = supply.item();
            fetchedBefore = has;
            sub = FetchFromStorageActivity.forItem(new ItemStack(fetching), supply.count() - has, "fetch_trip");
            ctx.npc().setActivityLabel("pack for a trip");
            return true;
        }
        return false;
    }

    /** Somebody took it from the chest first: the trip waits a while. */
    private Activity.Status later(Activity.Context ctx) {
        trip.restUntil(ctx.level().getGameTime() + CartographerBalance.TRIP_RETRY_TICKS);
        return Activity.Status.DONE;
    }

    /** Off to a place at the edge, one place looked at each tick; false when there is no way to any of them. */
    private boolean setOut(Activity.Context ctx) {
        if (placesLooked++ >= EDGE_PLACES) return false;
        BlockPos stand = edgeAt(ctx, place++ % EDGE_PLACES);
        if (stand == null) return true;
        goal = stand;
        ctx.npc().setActivityLabel("leave for a trip");
        move = new MoveActivity(stand, VillagerModel.WALK_SPEED, true, true);
        return true;
    }

    /** The open tile he can walk to nearest to one of the four corners or the four sides' middles; null for none. */
    @Nullable
    private static BlockPos edgeAt(Activity.Context ctx, int place) {
        int[] land = ctx.mgr().landChunks();
        NavGraph graph = ctx.mgr().getGraph();
        if (land == null || graph == null) return null;
        Predicate<NavNode> reached = NavReachability.reachableFrom(graph, NavGraph.feetCell(ctx.npc()));
        if (reached == null) return null;
        int minX = (land[0] << 4) + 2, minZ = (land[1] << 4) + 2, maxX = (land[2] << 4) + 13, maxZ = (land[3] << 4) + 13;
        int midX = (minX + maxX) / 2, midZ = (minZ + maxZ) / 2;
        int[] xs = {midX, maxX, maxX, maxX, midX, minX, minX, minX}, zs = {minZ, minZ, midZ, maxZ, maxZ, maxZ, midZ, minZ};
        BlockPos hall = ctx.mgr().getBellPos();
        BlockPos at = new BlockPos(xs[place], hall == null ? ctx.npc().getBlockY() : hall.getY(), zs[place]);
        if (!ctx.level().isLoaded(at)) return null;
        Predicate<NavNode> open = OpenGround.openTest(ctx.mgr());
        NavNode node = graph.nearestRoutable(at, EDGE_SEARCH, EDGE_SEARCH_HEIGHT,
                one -> !one.portal && reached.test(one) && open.test(one));
        return node == null ? null : node.feetPos();
    }

    /** One long look at the land before him, and he is ready to go. */
    private Activity.Status lookOut(Activity.Context ctx) {
        if (ready) {
            ctx.npc().holdStillForAnimation();
            // The village sends him off within a tick; a raid that starts just now keeps him.
            return ++waited > WAIT_TICKS ? later(ctx) : Activity.Status.RUNNING;
        }
        if (pose == null) {
            ctx.model().stopMoving();
            pose = new WorkPose(ctx.npc().blockPosition(), outward(ctx));
        }
        if (!pose.settle(ctx)) return Activity.Status.RUNNING;
        if (!pose.plays(VillagerAnimationState.CARTO_LOOK)) pose.play(ctx, VillagerAnimationState.CARTO_LOOK);
        pose.tick(ctx);
        pose.sound(ctx, CartographerActivity.SPYGLASS_UP_TICK, SoundEvents.SPYGLASS_USE, 0.6f, 1.0f);
        pose.sound(ctx, CartographerActivity.SPYGLASS_DOWN_TICK, SoundEvents.SPYGLASS_STOP_USING, 0.6f, 1.0f);
        if (!pose.roundOver()) return Activity.Status.RUNNING;
        ready = true;
        trip.readyToLeave(ctx.model().npcId);
        return Activity.Status.RUNNING;
    }

    private static BlockPos outward(Activity.Context ctx) {
        BlockPos feet = ctx.npc().blockPosition(), hall = ctx.mgr().getBellPos();
        double angle = hall == null ? 0 : Math.atan2(feet.getZ() - hall.getZ(), feet.getX() - hall.getX());
        return feet.offset((int) Math.round(Math.cos(angle) * 16), 1, (int) Math.round(Math.sin(angle) * 16));
    }

    void stop(Activity.Context ctx) {
        if (sub != null) { sub.stop(ctx); sub = null; }
        if (move != null) { move.stop(ctx); move = null; }
        pose = null;
        if (ctx.model().npcId.equals(trip.ready())) trip.readyToLeave(null);
        ctx.mgr().getClaims().release(claim(), ctx.model().npcId);
    }
}
