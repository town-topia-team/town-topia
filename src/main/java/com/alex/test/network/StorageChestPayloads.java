package com.alex.test.network;

import com.alex.test.DynamicVillages;
import com.alex.test.ui.StorageRoomMenu;
import com.alex.test.ui.StorageRoomMenu.ChestLook;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * The storage window's chests while it is open (12-28): how full each one is, its settings as another player may have
 * changed them, and how many of one item lie in it. The window asks; every ask has a number, and the answer carries it.
 */
public final class StorageChestPayloads {
    private StorageChestPayloads() {}

    public record Ask(UUID frameId, int number, @Nullable ResourceLocation item) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "storage_chests_ask"));
        public static final StreamCodec<FriendlyByteBuf, Ask> CODEC = new StreamCodec<>() {
            @Override public Ask decode(FriendlyByteBuf buf) {
                return new Ask(buf.readUUID(), buf.readVarInt(), readItem(buf));
            }
            @Override public void encode(FriendlyByteBuf buf, Ask payload) {
                buf.writeUUID(payload.frameId());
                buf.writeVarInt(payload.number());
                writeItem(buf, payload.item());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Answer(UUID frameId, int number, @Nullable ResourceLocation item, List<ChestLook> chests)
            implements CustomPacketPayload {
        public static final Type<Answer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "storage_chests_answer"));
        public static final StreamCodec<FriendlyByteBuf, Answer> CODEC = new StreamCodec<>() {
            @Override public Answer decode(FriendlyByteBuf buf) {
                return new Answer(buf.readUUID(), buf.readVarInt(), readItem(buf), buf.readList(b -> new ChestLook(b.readBlockPos(),
                        b.readBoolean() ? StorageRoomMenu.readMarker(b) : null, b.readVarInt())));
            }
            @Override public void encode(FriendlyByteBuf buf, Answer payload) {
                buf.writeUUID(payload.frameId());
                buf.writeVarInt(payload.number());
                writeItem(buf, payload.item());
                buf.writeCollection(payload.chests(), (b, look) -> {
                    b.writeBlockPos(look.pos());
                    b.writeBoolean(look.marker() != null);
                    if (look.marker() != null) StorageRoomMenu.writeMarker(b, look.marker());
                    b.writeVarInt(look.holds());
                });
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    @Nullable private static ResourceLocation readItem(FriendlyByteBuf buf) {
        return buf.readBoolean() ? buf.readResourceLocation() : null;
    }

    private static void writeItem(FriendlyByteBuf buf, @Nullable ResourceLocation item) {
        buf.writeBoolean(item != null);
        if (item != null) buf.writeResourceLocation(item);
    }

    @Nullable private static Item itemOf(@Nullable ResourceLocation id) {
        return id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
    }

    public static void register(PayloadRegistrar registrar) {
        registrar.playToServer(Ask.TYPE, Ask.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player) || !(player.containerMenu instanceof StorageRoomMenu menu)
                    || !menu.frameId().equals(payload.frameId()) || !menu.stillValid(player) || menu.serverStorage() == null
                    || !menu.mayLookAgain(player.serverLevel())) return;
            PacketDistributor.sendToPlayer(player, new Answer(payload.frameId(), payload.number(), payload.item(),
                    StorageRoomMenu.look(player.serverLevel(), menu.serverStorage(), itemOf(payload.item()))));
        }));
        registrar.playToClient(Answer.TYPE, Answer.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            // Common code: the open menu is the only place the answer can land.
            if (ctx.player() != null && ctx.player().containerMenu instanceof StorageRoomMenu menu
                    && menu.frameId().equals(payload.frameId())) {
                menu.applyLook(payload.number(), itemOf(payload.item()), payload.chests());
            }
        }));
    }
}
