package com.alex.test.village.villagers.miner;

import com.alex.test.Config;
import com.alex.test.LegacyModId;
import com.alex.test.village.villagers.miner.behavior.MinerActivity;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonMovingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.PistonEvent;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Ore somebody placed (a player, or a machine), one saved set per dimension. Silk-touched ore put into a mine came back as
 * the village's own diamonds, emeralds and iron: the Miner dug it like any ore and its yield was
 * produced for the village. A Miner still digs placed ore out (so a tunnel never stalls on it), but
 * it gives nothing and is never sought out (see {@link #givesNothing}); {@code placedOreGivesNothing}
 * in the server config turns this off.
 *
 * <p>Only ore placed after this shipped is known. Whatever places it counts (a player, a mod's
 * machine), never a TownTopia villager. A player breaking it, a Miner digging it and a Druid
 * regrowing rock there forget it. A piston carries the mark along with the ore ({@link #onPiston}),
 * so ore pushed into a mine from one block off is still known. Ore gone another way (explosions)
 * leaves a stale spot, harmless while it holds no ore. Registered in {@code DynamicVillages}.
 */
public final class PlacedOre extends SavedData {

    private static final String DATA_NAME = LegacyModId.SAVE_PREFIX + "_placed_ore";
    private static final String TAG_POSITIONS = "positions";

    private static final SavedData.Factory<PlacedOre> FACTORY =
            new SavedData.Factory<>(PlacedOre::new, PlacedOre::load, null);

    private final LongOpenHashSet positions = new LongOpenHashSet();

    public static PlacedOre get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    private static PlacedOre load(CompoundTag tag, HolderLookup.Provider registries) {
        PlacedOre memory = new PlacedOre();
        for (long pos : tag.getLongArray(TAG_POSITIONS)) memory.positions.add(pos);
        return memory;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLongArray(TAG_POSITIONS, positions.toLongArray());
        return tag;
    }

    /** Whether the ore at {@code pos} was placed there (whatever the setting says). */
    public static boolean isPlaced(ServerLevel level, BlockPos pos) {
        return get(level).positions.contains(pos.asLong());
    }

    /**
     * Whether a Miner gets nothing from the block at {@code pos}: ore that was placed there, while
     * {@code placedOreGivesNothing} is on. Such ore is dug like rock and never sought out.
     */
    public static boolean givesNothing(ServerLevel level, BlockPos pos) {
        return Config.placedOreGivesNothing() && isPlaced(level, pos);
    }

    /** The block here is gone or is no longer the player's ore. */
    public static void noteRemoved(ServerLevel level, BlockPos pos) {
        PlacedOre memory = get(level);
        if (memory.positions.remove(pos.asLong())) memory.setDirty();
    }

    private static void notePlaced(ServerLevel level, BlockPos pos, BlockState state) {
        if (!MinerActivity.isOre(state)) return;
        PlacedOre memory = get(level);
        if (memory.positions.add(pos.asLong())) memory.setDirty();
    }

    /**
     * Last, so a placement another mod cancels is never remembered. Whatever placed it: a player, a
     * mod's machine (a fake player), an enderman, or nobody named. Never a TownTopia villager: their
     * work sets blocks without this event, and a block of theirs is not a player's.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.isCanceled() || !(event.getLevel() instanceof ServerLevel level)
                || event.getEntity() instanceof com.alex.test.entity.NpcEntity) return;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            for (BlockSnapshot snapshot : multi.getReplacedBlockSnapshots()) {
                notePlaced(level, snapshot.getPos(), level.getBlockState(snapshot.getPos()));
            }
            return;
        }
        notePlaced(level, event.getPos(), event.getPlacedBlock());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!event.isCanceled() && event.getLevel() instanceof ServerLevel level) noteRemoved(level, event.getPos());
    }

    // ---- pistons --------------------------------------------------------------

    /** One block a piston is moving: where it stood, where it lands, and the block. */
    public record Move(BlockPos from, BlockPos to, BlockState state) {}

    /** More than one piston ever moves (12), with room for a neighbour's blocks met on the way. */
    private static final int MOST_MOVED = 64;

    /** Moving blocks already handled this tick, so two pistons side by side never move a mark twice. */
    private static final LongOpenHashSet HANDLED = new LongOpenHashSet();
    /** Weak, so a singleplayer world closed since is not kept in memory. */
    private static WeakReference<ServerLevel> handledLevel = new WeakReference<>(null);
    private static long handledTick = Long.MIN_VALUE;

    /**
     * After a piston moved: the mark goes from each moved block's old spot to its new one, and a mark
     * left where a moved block now lands (a block the push destroyed, or a stale spot) is dropped.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPiston(PistonEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        List<Move> moves = pistonMoves(level, event.getPos(), event.getDirection(), event.getPistonMoveType().isExtend);
        if (moves.isEmpty()) return;
        PlacedOre memory = get(level);
        List<BlockPos> carried = new ArrayList<>();
        for (Move move : moves) {
            if (memory.positions.contains(move.from().asLong())) carried.add(move.to());
        }
        boolean changed = false;
        for (Move move : moves) {
            changed |= memory.positions.remove(move.from().asLong());
            changed |= memory.positions.remove(move.to().asLong());
        }
        for (BlockPos to : carried) changed |= memory.positions.add(to.asLong());
        if (changed) memory.setDirty();
    }

    /**
     * The blocks this piston just moved. Each is a moving piston block at its new spot by now, holding
     * the block and its direction: found from the piston's face (pushed blocks start two out, a pulled
     * one lands one out) and through the moving blocks touching them that go the same way (slime and
     * honey). The piston's own head is not one of them.
     */
    static List<Move> pistonMoves(ServerLevel level, BlockPos piston, Direction facing, boolean extending) {
        long tick = level.getGameTime();
        if (handledLevel.get() != level || handledTick != tick) {
            HANDLED.clear();
            handledLevel = new WeakReference<>(level);
            handledTick = tick;
        }
        List<Move> moves = new ArrayList<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        LongOpenHashSet looked = new LongOpenHashSet();
        for (BlockPos start : new BlockPos[] {piston.relative(facing), piston.relative(facing, 2)}) {
            if (looked.add(start.asLong())) queue.add(start);
        }
        while (!queue.isEmpty() && moves.size() < MOST_MOVED) {
            BlockPos at = queue.poll();
            if (!level.isLoaded(at) || !level.getBlockState(at).is(Blocks.MOVING_PISTON)) continue;
            if (!(level.getBlockEntity(at) instanceof PistonMovingBlockEntity moving) || moving.isSourcePiston()
                    || moving.getDirection() != facing || moving.isExtending() != extending) continue;
            // Already on its way: a neighbour's push of a tick ago, whose mark has moved.
            if (moving.getProgress(1.0F) > 0.0F) continue;
            if (!HANDLED.add(at.asLong())) continue;
            moves.add(new Move(at.relative(moving.getMovementDirection().getOpposite()), at, moving.getMovedState()));
            for (Direction side : Direction.values()) {
                BlockPos next = at.relative(side);
                if (looked.add(next.asLong())) queue.add(next);
            }
        }
        return moves;
    }
}
