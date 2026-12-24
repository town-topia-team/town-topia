package com.alex.test.village.brain;

import com.alex.test.network.CraftingBubblePayload;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;

/**
 * Tells nearby players what a villager is making at a station, so their game
 * can float it in a bubble above the block (see {@code CraftingBubbles} on the
 * client).
 *
 * <p>Nothing is placed in the world and nothing is saved: the bubble is only a
 * short message to the players who can see the station's chunk. A job calls
 * {@link #working} every tick it works (it sends only every
 * {@link CraftingBubblePayload#RESEND_TICKS}) and {@link #made} once when the
 * item is finished. A villager that stops working simply stops calling, and
 * the bubble runs out on each client.
 */
public final class CraftingBubble {

    /** Stations with a bubble sent lately, and the game time of the last one. Only paces the repeats. */
    private static final Long2LongOpenHashMap LAST_SENT = new Long2LongOpenHashMap();
    /** {@link #LAST_SENT} is emptied past this many stations; the next repeat is then sent a little early. */
    private static final int MAX_TRACKED = 256;

    private CraftingBubble() {}

    /**
     * The villager at {@code station} is making {@code item}. Cheap enough to
     * call every tick of the work: all but one call in
     * {@link CraftingBubblePayload#RESEND_TICKS} only look up a number.
     */
    public static void working(ServerLevel level, @Nullable BlockPos station, @Nullable Item item) {
        working(level, station, item, 0f);
    }

    /** The same, the bubble lifted over the head of a worker {@code workerTop} blocks tall (0: not lifted). */
    public static void working(ServerLevel level, @Nullable BlockPos station, @Nullable Item item, float workerTop) {
        if (item == null || item == Items.AIR || !due(level, station)) return;
        if (LAST_SENT.size() >= MAX_TRACKED) LAST_SENT.clear();
        LAST_SENT.put(station.asLong(), level.getGameTime());
        send(level, station, new ItemStack(item), false, workerTop);
    }

    /**
     * Whether {@link #working} would send for {@code station} this tick. A job
     * that has to look up what it is making asks this first, so it only looks
     * on the ticks that send.
     */
    public static boolean due(ServerLevel level, @Nullable BlockPos station) {
        if (station == null) return false;
        long key = station.asLong();
        if (!LAST_SENT.containsKey(key)) return true;
        long since = level.getGameTime() - LAST_SENT.get(key);
        // A time in the future is left from another world: send, and start counting again.
        return since < 0 || since >= CraftingBubblePayload.RESEND_TICKS;
    }

    /** {@code made} was just finished at {@code station}: shown for a few seconds. The stack itself is not touched. */
    public static void made(ServerLevel level, @Nullable BlockPos station, ItemStack made) {
        made(level, station, made, 0f);
    }

    /** The same, lifted over a worker as in {@link #working(ServerLevel, BlockPos, Item, float)}. */
    public static void made(ServerLevel level, @Nullable BlockPos station, ItemStack made, float workerTop) {
        if (station == null || made.isEmpty()) return;
        send(level, station, made.copyWithCount(1), true, workerTop);
    }

    private static void send(ServerLevel level, BlockPos station, ItemStack shown, boolean made, float workerTop) {
        PacketDistributor.sendToPlayersTrackingChunk(level, ChunkPos.containing(station),
                new CraftingBubblePayload(station.immutable(), shown, made, workerTop));
    }
}
