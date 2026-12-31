package com.alex.test.network;

import com.alex.test.DynamicVillages;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;

/**
 * What a player has to know of one village golem to draw it: the move it is in and since when, whose magic woke it, who helped, how
 * often it was put together again, and the flower it gives.
 *
 * @param clip     the move, empty for none
 * @param elapsed  ticks since the move began
 * @param released ticks since it was let go, or -1 while it is held
 * @param flower   the flower between its fingers; empty when the hand is empty
 * @param upgrades what was added to it, {@link com.alex.test.village.golem.GolemUpgrade#bits}
 * @param fitting  the upgrade being fitted now, by number, or -1
 * @param stage    how much of that one is on, 1 to 3
 * @param door     where its walk through a door began, or null when it is in none
 * @param ancient  the old one a Delver dug up, with its moss on
 * @param log      the wood of the trunk it carries; empty for none
 */
public record GolemStatePayload(int entityId, String clip, int elapsed, int released, byte waker, byte helper, byte seams, String flower, int upgrades, byte fitting, byte stage,
                                @Nullable Door door, boolean ancient, String log)
        implements CustomPacketPayload {

    /** @param pace how many times as fast as the move file it goes */
    public record Door(double x, double z, float yaw, float pace) {}

    public static final Type<GolemStatePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "golem_state"));
    public static final StreamCodec<FriendlyByteBuf, GolemStatePayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeVarInt(p.entityId);
                buf.writeUtf(p.clip, 64);
                buf.writeVarInt(p.elapsed);
                buf.writeVarInt(p.released + 1);
                buf.writeByte(p.waker);
                buf.writeByte(p.helper);
                buf.writeByte(p.seams);
                buf.writeUtf(p.flower, 256);
                buf.writeVarInt(p.upgrades);
                buf.writeByte(p.fitting);
                buf.writeByte(p.stage);
                buf.writeBoolean(p.door != null);
                if (p.door != null) {
                    buf.writeDouble(p.door.x);
                    buf.writeDouble(p.door.z);
                    buf.writeFloat(p.door.yaw);
                    buf.writeFloat(p.door.pace);
                }
                buf.writeBoolean(p.ancient);
                buf.writeUtf(p.log, 256);
            },
            buf -> new GolemStatePayload(buf.readVarInt(), buf.readUtf(64), buf.readVarInt(), buf.readVarInt() - 1,
                    buf.readByte(), buf.readByte(), buf.readByte(), buf.readUtf(256), buf.readVarInt(), buf.readByte(), buf.readByte(),
                    buf.readBoolean() ? new Door(buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat()) : null, buf.readBoolean(), buf.readUtf(256)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
