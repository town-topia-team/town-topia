package com.alex.test.network.compat;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;

/** NeoForge 1.21's static send methods, for 1.20.1: each wraps the payload(s) and sends them on {@link Net}'s channel. */
public final class PacketDistributor {

    private PacketDistributor() {}

    public static void sendToServer(CustomPacketPayload payload, CustomPacketPayload... payloads) {
        Net.channel().sendToServer(Net.wrap(payload));
        for (CustomPacketPayload p : payloads) Net.channel().sendToServer(Net.wrap(p));
    }

    public static void sendToPlayer(ServerPlayer player, CustomPacketPayload payload, CustomPacketPayload... payloads) {
        send(net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> player), payload, payloads);
    }

    public static void sendToPlayersInDimension(ServerLevel level, CustomPacketPayload payload,
            CustomPacketPayload... payloads) {
        send(net.minecraftforge.network.PacketDistributor.DIMENSION.with(level::dimension), payload, payloads);
    }

    public static void sendToPlayersNear(ServerLevel level, @Nullable ServerPlayer excluded, double x, double y,
            double z, double radius, CustomPacketPayload payload, CustomPacketPayload... payloads) {
        net.minecraftforge.network.PacketDistributor.TargetPoint point =
                new net.minecraftforge.network.PacketDistributor.TargetPoint(excluded, x, y, z, radius, level.dimension());
        send(net.minecraftforge.network.PacketDistributor.NEAR.with(() -> point), payload, payloads);
    }

    public static void sendToAllPlayers(CustomPacketPayload payload, CustomPacketPayload... payloads) {
        if (ServerLifecycleHooks.getCurrentServer() == null) return;
        send(net.minecraftforge.network.PacketDistributor.ALL.noArg(), payload, payloads);
    }

    public static void sendToPlayersTrackingEntity(Entity entity, CustomPacketPayload payload,
            CustomPacketPayload... payloads) {
        send(net.minecraftforge.network.PacketDistributor.TRACKING_ENTITY.with(() -> entity), payload, payloads);
    }

    public static void sendToPlayersTrackingEntityAndSelf(Entity entity, CustomPacketPayload payload,
            CustomPacketPayload... payloads) {
        send(net.minecraftforge.network.PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> entity), payload,
                payloads);
    }

    /** Players that have the chunk loaded; none when it is not loaded (Forge's own target would load it). */
    public static void sendToPlayersTrackingChunk(ServerLevel level, ChunkPos chunkPos, CustomPacketPayload payload,
            CustomPacketPayload... payloads) {
        for (ServerPlayer player : level.getChunkSource().chunkMap.getPlayers(chunkPos, false)) {
            sendToPlayer(player, payload, payloads);
        }
    }

    private static void send(net.minecraftforge.network.PacketDistributor.PacketTarget target,
            CustomPacketPayload payload, CustomPacketPayload... payloads) {
        Net.channel().send(target, Net.wrap(payload));
        for (CustomPacketPayload p : payloads) Net.channel().send(target, Net.wrap(p));
    }
}
