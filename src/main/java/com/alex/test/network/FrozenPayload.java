package com.alex.test.network;

import com.alex.test.DynamicVillages;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Somebody is frozen in ice, or out of it again.
 *
 * @param ticks how much longer; 0 for thawed now
 * @param clear the clear blue ice of a Mage's golem
 */
public record FrozenPayload(int entityId, int ticks, boolean clear) implements CustomPacketPayload {

    public static final Type<FrozenPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "frozen"));
    public static final StreamCodec<FriendlyByteBuf, FrozenPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeVarInt(p.entityId);
                buf.writeVarInt(p.ticks);
                buf.writeBoolean(p.clear);
            },
            buf -> new FrozenPayload(buf.readVarInt(), buf.readVarInt(), buf.readBoolean()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
