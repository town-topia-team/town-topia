package com.alex.test.network;

import com.alex.test.DynamicVillages;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * A golem statue near this player, for the lines carved into it. Sent again every two seconds while somebody is near
 * and every second of a waking, so nothing has to be sent when it is gone: the client forgets what it no longer hears of.
 *
 * @param base   the statue's legs block
 * @param front  the way it looks, as Direction's 2D number
 * @param shaped how far it is carved (GolemCarving)
 * @param waker  whose magic runs through it now (GolemWaker), NONE while it only stands there
 * @param clock  ticks into the waking
 * @param kind   GolemKind
 */
public record GolemStatuePayload(BlockPos base, byte front, int shaped, byte waker, int clock, byte kind) implements CustomPacketPayload {

    public static final Type<GolemStatuePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "golem_statue"));
    public static final StreamCodec<FriendlyByteBuf, GolemStatuePayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeBlockPos(p.base);
                buf.writeByte(p.front);
                buf.writeVarInt(p.shaped);
                buf.writeByte(p.waker);
                buf.writeVarInt(p.clock);
                buf.writeByte(p.kind);
            },
            buf -> new GolemStatuePayload(buf.readBlockPos(), buf.readByte(), buf.readVarInt(), buf.readByte(), buf.readVarInt(), buf.readByte()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
