package com.alex.test.village.villagers.cartographer.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.NavReachability;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.DiaryWork;
import com.alex.test.village.brain.EveningSchedule;
import com.alex.test.village.brain.FetchFromStorageActivity;
import com.alex.test.village.brain.ItemLossLog;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.brain.OpenGround;
import com.alex.test.village.cartography.MapRoads;
import com.alex.test.village.cartography.RoadGround;
import com.alex.test.village.economy.StockReserves;
import com.alex.test.village.tokens.VillageItemOwnership;
import com.alex.test.village.villagers.builder.copy.PlacedLand;
import com.alex.test.village.villagers.cartographer.CartographerBalance;
import com.alex.test.village.villagers.cartographer.settings.CartographerSettingsSchema;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.tools.GetToolActivity;
import com.alex.test.village.villagers.tools.ToolSelectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * One go at one of the village's roads: up to {@value CartographerBalance#ROAD_TILES_A_GO} blocks laid, mended or
 * taken up again, a block a second, walking along as he goes. Blocks come from storage, a path is dug with a shovel.
 *
 * <p>The ground that goes is kept in the road's own record, not in storage, and comes back out of it when the road is
 * taken up: laying a road and taking it up again makes nothing and loses nothing.
 */
final class RoadWork {

    /** How far he reaches from the tile he stands on, in blocks over the ground: the shovel comes down one or two off. */
    private static final double REACH = 2.1, BESIDE = 1.5;
    private static final int REACH_HEIGHT = 2;
    private static final int BLOCKS_A_TRIP = 64;
    /** A road nothing could be done on is left alone this long, so the next one gets its turn. */
    private static final int REST_TICKS = 2_400;
    /** Somebody who can walk to fewer tiles than this near him is cut off, and so he can't tell what else is. */
    private static final int CUT_OFF_TILES = 40;

    private enum Deed { LAY, FILL, TAKE_UP }

    /** What is to be done with one block; {@code needs} is null when a shovel does it. */
    private record Task(MapRoads.Tile tile, BlockPos pos, Deed deed, @Nullable Item needs) {}

    private final MapRoads roads;
    private final MapRoads.Road road;
    private final RoadGround ground;
    /** Whether a shovel is to be had, asked once for all roads: it means looking through the whole storage. */
    private final Boolean[] shovel;
    /** Blocks he can't do in this go: nowhere to stand, somebody on them, nothing to fill them with. */
    private final Set<MapRoads.Tile> skipped = new HashSet<>();
    @Nullable private Task task;
    @Nullable private MoveActivity move;
    @Nullable private Activity sub;
    @Nullable private Item fetching;
    /** The tile he works from, and the one he is on his way to; and how he stands there. */
    @Nullable private BlockPos tile, goal;
    @Nullable private WorkPose pose;
    private int at, left = CartographerBalance.ROAD_TILES_A_GO, done;

    private RoadWork(MapRoads roads, MapRoads.Road road, RoadGround ground, Boolean[] shovel) {
        this.roads = roads;
        this.road = road;
        this.ground = ground;
        this.shovel = shovel;
    }

    /** The first road there is something to do on now, held for him; null when there is none. */
    @Nullable
    static RoadWork find(Activity.Context ctx) {
        MapRoads roads = ctx.mgr().mapOrders().roads();
        if (roads.isEmpty() || !CartographerActivity.settings(ctx).getBool(CartographerSettingsSchema.ROADS)) return null;
        roads.newDay(EveningSchedule.dayIndex(ctx.level().getOverworldClockTime()));
        RoadGround ground = new RoadGround(ctx.mgr(), ctx.level());
        Boolean[] shovel = new Boolean[1];
        for (MapRoads.Road road : List.copyOf(roads.all())) {
            if (road.rests(ctx.level().getGameTime())) continue;
            RoadWork work = new RoadWork(roads, road, ground, shovel);
            if (ctx.mgr().getClaims().isClaimedByOther(claim(road), ctx.model().npcId)) continue;
            work.task = work.next(ctx);
            if (work.task != null && ctx.mgr().getClaims().claim(claim(road), ctx.model().npcId)) return work;
        }
        return null;
    }

    /** Whether the map has a road he digs with a shovel. */
    static boolean wantsShovel(Activity.Context ctx) {
        if (!CartographerActivity.settings(ctx).getBool(CartographerSettingsSchema.ROADS)) return false;
        for (MapRoads.Road road : ctx.mgr().mapOrders().roads().all()) if (road.kind().dug() && !road.leaving()) return true;
        return false;
    }

    /** Held while he works on a road, so two Cartographers never lay the same one. */
    private static BlockPos claim(MapRoads.Road road) {
        return new BlockPos(road.id(), -2033, 0);
    }

    int blocksDone() { return done; }
    MapRoads.Road road() { return road; }
    boolean isWalking() { return move != null || sub != null; }

    // =========================================================================
    // What to do next
    // =========================================================================

    /** The next block along the road from where he is, once round; blocks nothing can be done with are told off. */
    @Nullable
    private Task next(Activity.Context ctx) {
        List<MapRoads.Tile> tiles = List.copyOf(road.tiles());
        for (int i = 0; i < tiles.size(); i++) {
            int index = (at + i) % tiles.size();
            MapRoads.Tile tile = tiles.get(index);
            if (skipped.contains(tile)) continue;
            Task found = look(ctx, tile);
            if (found == null) continue;
            if (!canGet(ctx, found)) {
                skipped.add(tile);
                continue;
            }
            at = index;
            return found;
        }
        return null;
    }

    @Nullable
    private Task look(Activity.Context ctx, MapRoads.Tile tile) {
        return switch (tile.state()) {
            case LEFT -> null;
            case OPEN -> {
                RoadGround.Look look = ground.look(road.kind(), tile.x, tile.z, heightBeside(tile), tile.lies() != null);
                yield switch (look.verdict()) {
                    case FREE -> new Task(tile, look.pos(), Deed.LAY, item());
                    case THERE -> {
                        roads.laid(tile, look.pos().getY(), "");
                        ctx.mgr().markPersistentDataDirty();
                        yield null;
                    }
                    case NO -> {
                        roads.left(tile);
                        ctx.mgr().markPersistentDataDirty();
                        yield null;
                    }
                    case UNKNOWN -> null;
                };
            }
            case LAID -> lookAtLaid(ctx, tile);
        };
    }

    /** A block that was laid: still good, broken and to be mended, to be taken up, or no road any more. */
    @Nullable
    private Task lookAtLaid(Activity.Context ctx, MapRoads.Tile tile) {
        ServerLevel level = ctx.level();
        BlockPos pos = new BlockPos(tile.x, tile.y(), tile.z);
        if (!level.isLoaded(pos)) return null;
        BlockState state = level.getBlockState(pos);
        MapRoads.Kind lies = roads.lying(tile);
        boolean there = lies != null && state.is(RoadGround.block(lies));
        if (there && !road.leaving()) return null;
        if (ground.inRoom(pos.above())) {
            // A house or a pen came over it: it is their floor now, not to be mended and not to be dug up.
            if (road.leaving()) forget(ctx, tile);
            return null;
        }
        if (there) return new Task(tile, pos, Deed.TAKE_UP, null);
        // Blown up or dug out before he came to take it up: the old ground closes the hole.
        if (road.leaving() && state.isAir() && ground.isFree(pos.above())
                && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) return new Task(tile, pos, Deed.TAKE_UP, null);
        if (!road.leaving() && ground.isFree(pos.above())) {
            // Grass grew back or it was trodden in: laid again. Dug out: filled again, unless the hole goes deeper.
            if (RoadGround.canDig(state)) return new Task(tile, pos, Deed.LAY, item());
            if (state.isAir() && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
                return new Task(tile, pos, Deed.FILL, road.kind().dug() ? Items.DIRT : item());
            }
        }
        // Somebody put something else there: it is theirs now.
        forget(ctx, tile);
        return null;
    }

    private void forget(Activity.Context ctx, MapRoads.Tile tile) {
        roads.forget(tile);
        ctx.mgr().markPersistentDataDirty();
    }

    /** What one block of this road takes from storage; null for a path. */
    @Nullable
    private Item item() { return road.kind().dug() ? null : RoadGround.block(road.kind()).asItem(); }

    /** The height of a road block next to this one, so the road goes under a roof and through a gate, not over it. */
    private int heightBeside(MapRoads.Tile tile) {
        if (tile.lies() != null) return tile.y();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                MapRoads.Tile beside = roads.tile(tile.x + dx, tile.z + dz);
                if (beside != null && beside != tile && beside.state() == MapRoads.State.LAID) return beside.y();
            }
        }
        return RoadGround.ANYWHERE;
    }

    private boolean canGet(Activity.Context ctx, Task task) {
        if (task.deed() == Deed.TAKE_UP) return true;
        if (road.kind().dug() && GetShovelActivity.slot(ctx) < 0) {
            if (shovel[0] == null) shovel[0] = GetToolActivity.canAcquire(ctx, GetShovelActivity.REQUIREMENT);
            if (!shovel[0]) return false;
        }
        return task.needs() == null || carried(ctx, task.needs()) > 0 || stored(ctx, task.needs()) > 0;
    }

    static int stored(Activity.Context ctx, Item item) {
        StockReserves reserves = StockReserves.get(ctx.level().getServer());
        return Math.max(0, Math.min(reserves.villageTotal(ctx.mgr(), ctx.level(), item),
                reserves.free(ctx.mgr(), ctx.level(), item, Profession.CARTOGRAPHER)));
    }

    // =========================================================================
    // Doing it
    // =========================================================================

    Activity.Status tick(Activity.Context ctx) {
        Activity.Status status = go(ctx);
        // Not one block: no way there, or nothing to fetch after all. The roads after it are not to wait for that.
        if (status != Activity.Status.RUNNING && done == 0) road.restUntil(ctx.level().getGameTime() + REST_TICKS);
        return status;
    }

    private Activity.Status go(Activity.Context ctx) {
        if (sub != null) {
            Activity.Status status = sub.tickOuter(ctx);
            if (status == Activity.Status.RUNNING) return status;
            sub.stop(ctx);
            sub = null;
            // Came back without it: this road waits, another go tries again.
            if (fetching == null ? GetShovelActivity.slot(ctx) < 0 : carried(ctx, fetching) <= 0) return Activity.Status.DONE;
            fetching = null;
        }
        if (move != null) {
            Activity.Status status = move.tickOuter(ctx);
            if (status == Activity.Status.RUNNING) return status;
            move.stop(ctx);
            move = null;
            if (isNear(ctx, goal)) {
                tile = goal;
            } else if (task != null) {
                skipped.add(task.tile());
                task = null;
            }
        }
        if (left <= 0) return Activity.Status.DONE;
        // Taken off the map while he was at it, or the road is done.
        if (roads.byId(road.id()) != road) return Activity.Status.DONE;
        if (task == null) task = next(ctx);
        if (task == null) return Activity.Status.DONE;
        if (fetch(ctx) || walk(ctx)) return Activity.Status.RUNNING;
        if (task == null) return Activity.Status.RUNNING;
        work(ctx);
        return Activity.Status.RUNNING;
    }

    /** Gets the shovel or the blocks for the road, enough for this go. */
    private boolean fetch(Activity.Context ctx) {
        if (task.deed() == Deed.TAKE_UP) return false;
        if (road.kind().dug() && GetShovelActivity.slot(ctx) < 0) {
            fetching = null;
            sub = new GetShovelActivity();
        } else if (task.needs() != null && carried(ctx, task.needs()) <= 0) {
            int wanted = task.deed() == Deed.FILL ? 1 : Math.min(Math.min(BLOCKS_A_TRIP, left), Math.max(1, road.count(MapRoads.State.OPEN)));
            int amount = Math.min(wanted, stored(ctx, task.needs()));
            if (amount <= 0) {
                skipped.add(task.tile());
                task = null;
                return true;
            }
            fetching = task.needs();
            sub = FetchFromStorageActivity.forItem(new ItemStack(fetching), amount, "fetch_road");
        } else {
            return false;
        }
        rest(ctx);
        ctx.npc().setActivityLabel("fetch road");
        return true;
    }

    /** Off to a place from where he reaches the block; false when he stands at one. */
    private boolean walk(Activity.Context ctx) {
        BlockPos from = tile != null ? tile : NavGraph.feetCell(ctx.npc());
        if (reaches(from, task.pos())) {
            tile = from;
            return false;
        }
        BlockPos stand = stand(ctx, task.pos());
        if (stand == null || stand.equals(from)) {
            if (isCutOff(ctx)) {
                // On an islet of his own nothing has a way to it: that says nothing about the road.
                left = 0;
            } else if (task.tile().state() == MapRoads.State.OPEN) {
                // No way to it: an open block waits for another day, one that lies there already is left as it is.
                roads.left(task.tile());
            } else {
                skipped.add(task.tile());
                if (road.leaving()) roads.noWay(task.tile(), EveningSchedule.dayIndex(ctx.level().getOverworldClockTime()));
            }
            ctx.mgr().markPersistentDataDirty();
            task = null;
            return true;
        }
        rest(ctx);
        ctx.npc().setActivityLabel("lay road");
        goal = stand;
        move = new MoveActivity(stand, VillagerModel.WALK_SPEED, true, true);
        return true;
    }

    /** From beside the block, never from on top of it. */
    private static boolean reaches(BlockPos from, BlockPos pos) {
        double away = Math.hypot(from.getX() - pos.getX(), from.getZ() - pos.getZ());
        return away > 0 && away <= REACH && Math.abs(from.getY() - pos.getY() - 1) <= REACH_HEIGHT;
    }

    /** A walk may end a step short: the last bit is taken when he gets into place ({@link WorkPose#settle}). */
    static boolean isNear(Activity.Context ctx, BlockPos stand) {
        NpcEntity npc = ctx.npc();
        return Math.hypot(npc.getX() - stand.getX() - 0.5, npc.getZ() - stand.getZ() - 0.5) <= 1.5 && Math.abs(npc.getY() - stand.getY()) <= 1.5;
    }

    /** Whether he can hardly walk anywhere from where he is. */
    private static boolean isCutOff(Activity.Context ctx) {
        NavGraph graph = ctx.mgr().getGraph();
        BlockPos feet = NavGraph.feetCell(ctx.npc());
        Predicate<NavNode> reached = NavReachability.reachableFrom(graph, feet);
        if (reached == null) return true;
        int[] tiles = {0};
        graph.forEachNodeInBox(feet, 12, 6, node -> {
            if (tiles[0] < CUT_OFF_TILES && node.isRoutable() && reached.test(node)) tiles[0]++;
        });
        return tiles[0] < CUT_OFF_TILES;
    }

    @Nullable
    private static BlockPos stand(Activity.Context ctx, BlockPos pos) {
        NavGraph graph = ctx.mgr().getGraph();
        Predicate<NavNode> reached = NavReachability.reachableFrom(graph, NavGraph.feetCell(ctx.npc()));
        if (reached == null) return null;
        Predicate<NavNode> open = OpenGround.openTest(ctx.mgr());
        BlockPos feet = pos.above();
        NavNode node = graph.nearestRoutable(feet, 2, REACH_HEIGHT, one -> {
            BlockPos at = one.feetPos();
            // Beside the block, not on it: he can't dig where he stands.
            return !(at.getX() == feet.getX() && at.getZ() == feet.getZ()) && !one.portal
                    && Math.hypot(at.getX() - feet.getX(), at.getZ() - feet.getZ()) < BESIDE
                    && reached.test(one) && open.test(one);
        });
        return node == null ? null : node.feetPos();
    }

    private void work(Activity.Context ctx) {
        if (pose == null) pose = new WorkPose(tile, task.pos());
        else pose.turn(ctx, task.pos());
        if (!pose.settle(ctx)) return;
        if (!pose.plays(VillagerAnimationState.CARTO_SHOVEL)) {
            CartographerActivity.hold(ctx, Items.IRON_SHOVEL);
            pose.play(ctx, VillagerAnimationState.CARTO_SHOVEL);
            ctx.npc().setActivityLabel(road.leaving() ? "take up road" : "lay road");
        }
        pose.tick(ctx);
        if (pose.roundOver()) CartographerActivity.hold(ctx, Items.IRON_SHOVEL);
        // Two blocks to one swing of the shovel: at the dig and at the pat.
        if (!pose.at(VillagerAnimationState.CARTO_SHOVEL_DIG_TICKS) && !pose.at(VillagerAnimationState.CARTO_SHOVEL_PAT_TICKS)) return;
        // The world may have changed while he swung: look once more.
        Task fresh = look(ctx, task.tile());
        boolean same = fresh != null && fresh.pos().equals(task.pos()) && fresh.deed() == task.deed();
        if (!same || !act(ctx, fresh)) {
            if (fresh != null) skipped.add(fresh.tile());
        } else {
            left--;
            done++;
            ctx.brain().onCartographerWork(ctx, CartographerBalance.POINTS_ROAD_TILE);
            DiaryWork.count(ctx, "PAVED", 1);
        }
        ctx.mgr().markPersistentDataDirty();
        // A block taken up leaves the road: the next one has its place already.
        if (task.deed() != Deed.TAKE_UP) at++;
        task = left > 0 ? next(ctx) : null;
    }

    /** Changes the one block; false when it can't be done after all. */
    private boolean act(Activity.Context ctx, Task task) {
        ServerLevel level = ctx.level();
        BlockPos pos = task.pos();
        BlockState was = level.getBlockState(pos);
        if (task.deed() == Deed.TAKE_UP) return takeUp(ctx, task.tile(), pos, was);
        // A block pushed into somebody's feet would throw them about.
        if (task.deed() == Deed.FILL && !level.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty()) return false;
        if (task.needs() != null && !take(ctx, task.needs())) return false;
        clearPlant(ctx, pos.above());
        MapRoads.Kind under = kindUnder(was, task);
        boolean placed = under == null && PlacedLand.isPlaced(level, pos);
        BlockState laid = RoadGround.block(road.kind()).defaultBlockState();
        level.levelEvent(2001, pos, Block.getId(was.isAir() ? laid : was));
        level.setBlock(pos, laid, Block.UPDATE_ALL);
        PlacedLand.notePlaced(level, pos, laid);
        ctx.mgr().noteBlockChanged(pos);
        if (road.kind().dug()) {
            level.playSound(null, pos, SoundEvents.SHOVEL_FLATTEN.value(), SoundSource.BLOCKS, 1.0f, 1.0f);
            ToolSelectionHelper.wearTool(level, ctx.npc().getInventory(), GetShovelActivity.slot(ctx));
        } else {
            placeSound(level, pos, laid);
        }
        // Another road's block went: it was the village's and goes back to it.
        if (under != null && !under.dug()) give(ctx, new ItemStack(RoadGround.block(under)), pos);
        roads.laid(task.tile(), pos.getY(), task.deed() == Deed.FILL ? "minecraft:dirt" : RoadGround.nameOf(was), placed);
        return true;
    }

    /** The road that lay here before this one, when its block is the one taken out now. */
    @Nullable
    private static MapRoads.Kind kindUnder(BlockState was, Task task) {
        MapRoads.Kind lies = task.tile().lies();
        return lies != null && was.is(RoadGround.block(lies)) && !task.tile().before().equals(MapRoads.blockName(lies)) ? lies : null;
    }

    private boolean takeUp(Activity.Context ctx, MapRoads.Tile tile, BlockPos pos, BlockState was) {
        ServerLevel level = ctx.level();
        // Somebody stands in the hole: later.
        if (was.isAir() && !level.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty()) return false;
        MapRoads.Kind lies = roads.lying(tile);
        Block before = RoadGround.byName(tile.before());
        boolean falls = before instanceof FallingBlock && FallingBlock.isFree(level.getBlockState(pos.below()));
        if (before != Blocks.AIR && !falls) {
            BlockState back = before.defaultBlockState();
            level.levelEvent(2001, pos, Block.getId(was.isAir() ? back : was));
            level.setBlock(pos, back, Block.UPDATE_ALL);
            PlacedLand.noteRemoved(level, pos);
            if (tile.placed()) PlacedLand.notePlaced(level, pos, back);
            placeSound(level, pos, back);
            ctx.mgr().noteBlockChanged(pos);
            if (lies != null && !lies.dug() && !was.isAir()) give(ctx, new ItemStack(RoadGround.block(lies)), pos);
        }
        roads.forget(tile);
        return true;
    }

    private static void placeSound(ServerLevel level, BlockPos pos, BlockState state) {
        SoundType sound = state.getSoundType();
        level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0f) / 2.0f, sound.getPitch() * 0.8f);
    }

    /** Grass, flowers and snow over the block; what they drop is the village's. */
    private static void clearPlant(Activity.Context ctx, BlockPos pos) {
        ServerLevel level = ctx.level();
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || !RoadGround.clears(state)) return;
        for (ItemStack drop : Block.getDrops(state, level, pos, null, ctx.npc(), ItemStack.EMPTY)) give(ctx, drop, pos);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        ctx.mgr().noteBlockChanged(pos);
    }

    private static void give(Activity.Context ctx, ItemStack stack, BlockPos pos) {
        ItemStack owned = stack.isEmpty() ? stack : VillageItemOwnership.produce(stack, ctx.mgr());
        if (!owned.isEmpty() && !ctx.npc().getInventory().addItem(owned)) ItemLossLog.pop(ctx, pos, owned, "road");
    }

    static int carried(Activity.Context ctx, Item item) {
        InventoryManager pack = ctx.npc().getInventory();
        int count = 0;
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            ItemStack stack = pack.getSlot(i);
            if (stack.is(item) && pack.mayUseAsMaterial(stack)) count += stack.getCount();
        }
        return count;
    }

    private static boolean take(Activity.Context ctx, Item item) {
        InventoryManager pack = ctx.npc().getInventory();
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            ItemStack stack = pack.getSlot(i);
            if (stack.is(item) && pack.mayUseAsMaterial(stack)) return pack.reduceSlot(i, 1);
        }
        return false;
    }

    private void rest(Activity.Context ctx) {
        pose = null;
        tile = null;
        ctx.npc().clearDisplayItem();
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
    }

    /** Lets go of everything; what is laid is laid. */
    void stop(Activity.Context ctx) {
        if (sub != null) { sub.stop(ctx); sub = null; }
        if (move != null) { move.stop(ctx); move = null; }
        rest(ctx);
        ctx.mgr().getClaims().release(claim(road), ctx.model().npcId);
    }
}
