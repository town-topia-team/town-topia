package com.alex.test.network;

import com.alex.test.DynamicVillages;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * The target of a snowball contest. No block and no entity: the client draws it.
 *
 * @param at the middle of its foot
 * @param yaw which way its front looks
 * @param hits how often it was hit so far; one more and it rocks
 * @param over it is taken away
 */
public record SnowTargetPayload(UUID id, Vec3 at, float yaw, int hits, boolean over) implements CustomPacketPayload {

    public static final Type<SnowTargetPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "snow_target"));
    public static final StreamCodec<FriendlyByteBuf, SnowTargetPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeUUID(p.id);
                buf.writeVec3(p.at);
                buf.writeFloat(p.yaw);
                buf.writeVarInt(p.hits);
                buf.writeBoolean(p.over);
            },
            buf -> new SnowTargetPayload(buf.readUUID(), buf.readVec3(), buf.readFloat(), buf.readVarInt(), buf.readBoolean()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
