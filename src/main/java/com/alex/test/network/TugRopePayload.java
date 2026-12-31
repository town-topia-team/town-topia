package com.alex.test.network;

import com.alex.test.DynamicVillages;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * The rope of a tug of war against a golem. No block and no entity: the client draws it.
 *
 * @param from where the golem stood at the start, on the ground
 * @param yaw which way the rope goes from there
 * @param length from there to the last one who pulls
 * @param clock ticks since the hands went down for it; less than 0 before that
 * @param dropped ticks since it was let go, or -1
 * @param over nothing more will be said about it
 */
public record TugRopePayload(UUID id, int golem, Vec3 from, float yaw, float length, int clock, int dropped, boolean over) implements CustomPacketPayload {

    public static final Type<TugRopePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "tug_rope"));
    public static final StreamCodec<FriendlyByteBuf, TugRopePayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeUUID(p.id);
                buf.writeVarInt(p.golem);
                buf.writeVec3(p.from);
                buf.writeFloat(p.yaw);
                buf.writeFloat(p.length);
                buf.writeInt(p.clock);
                buf.writeInt(p.dropped);
                buf.writeBoolean(p.over);
            },
            buf -> new TugRopePayload(buf.readUUID(), buf.readVarInt(), buf.readVec3(), buf.readFloat(), buf.readFloat(), buf.readInt(), buf.readInt(), buf.readBoolean()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
