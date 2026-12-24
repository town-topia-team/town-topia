package com.alex.test.network;

import com.alex.test.DynamicVillages;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * What a villager is making at a station (a crafting table, anvil, furnace,
 * smoker...), for the bubble the client floats above that block.
 *
 * <p>While the work goes on the server sends this again every
 * {@link #RESEND_TICKS}, and the client keeps the bubble for
 * {@link #WORK_TICKS} after the last one it heard: when the villager stops for
 * any reason (walked off, died, unloaded, the server stopped) nothing more
 * arrives and the bubble goes by itself. {@code made} marks the finished item,
 * which stays up for {@link #LINGER_TICKS}. {@code item} is a copy for the eye
 * only, never the stack in the villager's pack. {@code workerTop} lifts the
 * bubble over a worker this many blocks tall, so it does not hide them; 0 leaves
 * it right on the station.
 */
public record CraftingBubblePayload(BlockPos pos, ItemStack item, boolean made, float workerTop)
        implements CustomPacketPayload {

    /** How often the server repeats the bubble of work under way. */
    public static final int RESEND_TICKS = 10;
    /** How long the client keeps a bubble of work under way after the last repeat. */
    public static final int WORK_TICKS = 30;
    /** How long the finished item stays up (4 seconds). */
    public static final int LINGER_TICKS = 80;

    public static final Type<CraftingBubblePayload> TYPE = new Type<>(
            Identifier.fromNamespaceAndPath(DynamicVillages.MODID, "crafting_bubble"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CraftingBubblePayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public CraftingBubblePayload decode(RegistryFriendlyByteBuf buffer) {
                    return new CraftingBubblePayload(buffer.readBlockPos(),
                            ItemStack.STREAM_CODEC.decode(buffer), buffer.readBoolean(), buffer.readFloat());
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buffer, CraftingBubblePayload payload) {
                    buffer.writeBlockPos(payload.pos());
                    ItemStack.STREAM_CODEC.encode(buffer, payload.item());
                    buffer.writeBoolean(payload.made());
                    buffer.writeFloat(payload.workerTop());
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
