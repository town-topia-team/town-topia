package com.alex.test.network;

import com.alex.test.DynamicVillages;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** Snow a village's snow golem left on the ground, which melts by itself. No blocks: the client draws it. */
public record SnowTrailPayload(List<Spot> spots) implements CustomPacketPayload {

    /** @param left ticks until it has melted; @param whole how long it lies in all */
    public record Spot(BlockPos pos, int left, int whole) {}

    public static final Type<SnowTrailPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "snow_trail"));
    public static final StreamCodec<FriendlyByteBuf, SnowTrailPayload> CODEC = StreamCodec.of(
            (buf, p) -> buf.writeCollection(p.spots, (b, spot) -> {
                b.writeBlockPos(spot.pos);
                b.writeVarInt(spot.left);
                b.writeVarInt(spot.whole);
            }),
            buf -> new SnowTrailPayload(buf.readList(b -> new Spot(b.readBlockPos(), b.readVarInt(), b.readVarInt()))));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
