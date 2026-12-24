package com.alex.test.village.villagers.miner;

import com.alex.test.Config;
import com.alex.test.LegacyModId;
import com.alex.test.village.villagers.miner.behavior.MinerActivity;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;
import com.alex.test.util.LegacySavedData;

/**
 * Ore a player placed, one saved set per dimension. Silk-touched ore put into a mine came back as
 * the village's own diamonds, emeralds and iron: the Miner dug it like any ore and its yield was
 * produced for the village. A Miner still digs placed ore out (so a tunnel never stalls on it), but
 * it gives nothing and is never sought out (see {@link #givesNothing}); {@code placedOreGivesNothing}
 * in the server config turns this off.
 *
 * <p>Only ore placed after this shipped is known. A player breaking it, a Miner digging it and a
 * Druid regrowing rock there forget it. Ore moved by a piston or gone another way (explosions) leaves
 * a stale spot, harmless while it holds no ore. Registered in {@code DynamicVillages}.
 */
public final class PlacedOre extends SavedData {

    private static final String DATA_NAME = LegacyModId.SAVE_PREFIX + "_placed_ore";
    private static final String TAG_POSITIONS = "positions";

    private static final SavedDataType<PlacedOre> FACTORY =
            LegacySavedData.type(DATA_NAME, PlacedOre::new, PlacedOre::load, PlacedOre::save);

    private final LongOpenHashSet positions = new LongOpenHashSet();

    public static PlacedOre get(ServerLevel level) {
        return LegacySavedData.get(level, FACTORY);
    }

    private static PlacedOre load(CompoundTag tag, HolderLookup.Provider registries) {
        PlacedOre memory = new PlacedOre();
        for (long pos : tag.getLongArray(TAG_POSITIONS).orElse(new long[0])) memory.positions.add(pos);
        return memory;
    }

    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLongArray(TAG_POSITIONS, positions.toLongArray());
        return tag;
    }

    /** Whether a player placed the ore at {@code pos} (whatever the setting says). */
    public static boolean isPlaced(ServerLevel level, BlockPos pos) {
        return get(level).positions.contains(pos.asLong());
    }

    /**
     * Whether a Miner gets nothing from the block at {@code pos}: ore a player placed, while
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

    /** Last, so a placement another mod cancels is never remembered. Players only. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.isCanceled() || !(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof Player)) return;
        notePlaced(level, event.getPos(), event.getPlacedBlock());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreak(BreakBlockEvent event) {
        if (!event.isCanceled() && event.getLevel() instanceof ServerLevel level) noteRemoved(level, event.getPos());
    }
}
