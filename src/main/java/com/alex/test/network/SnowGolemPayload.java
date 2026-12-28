package com.alex.test.network;

import com.alex.test.DynamicVillages;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * What a client cannot see of a village's snow golem: whose magic is in it, and the move it is in.
 *
 * @param waker   GolemWaker
 * @param move    SnowMove
 * @param elapsed ticks into the move
 */
public record SnowGolemPayload(int entityId, byte waker, byte move, int elapsed) implements CustomPacketPayload {

    public static final Type<SnowGolemPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "snow_golem"));
    public static final StreamCodec<FriendlyByteBuf, SnowGolemPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeVarInt(p.entityId);
                buf.writeByte(p.waker);
                buf.writeByte(p.move);
                buf.writeVarInt(p.elapsed);
            },
            buf -> new SnowGolemPayload(buf.readVarInt(), buf.readByte(), buf.readByte(), buf.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
