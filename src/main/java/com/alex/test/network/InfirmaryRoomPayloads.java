package com.alex.test.network;

import com.alex.test.DynamicVillages;
import com.alex.test.ui.InfirmaryRoomMenu;
import com.alex.test.village.villagers.cleric.potions.PotionKind;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.UUID;

/** The Infirmary window's packets: potions ordered, orders changed or taken off, and the server's fresh snapshot. */
public final class InfirmaryRoomPayloads {
    private InfirmaryRoomPayloads() {}

    public record Sync(UUID frameId, InfirmaryRoomMenu.Snapshot snapshot) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "infirmary_sync"));
        public static final StreamCodec<FriendlyByteBuf, Sync> CODEC = new StreamCodec<>() {
            @Override public Sync decode(FriendlyByteBuf buf) {
                return new Sync(buf.readUUID(), InfirmaryRoomMenu.readSnapshot(buf));
            }
            @Override public void encode(FriendlyByteBuf buf, Sync payload) {
                buf.writeUUID(payload.frameId());
                InfirmaryRoomMenu.writeSnapshot(buf, payload.snapshot());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** The player orders {@code count} more bottles of {@code kind}. */
    public record Order(UUID frameId, PotionKind kind, int count) implements CustomPacketPayload {
        public static final Type<Order> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "infirmary_order"));
        public static final StreamCodec<FriendlyByteBuf, Order> CODEC = new StreamCodec<>() {
            @Override public Order decode(FriendlyByteBuf buf) {
                return new Order(buf.readUUID(), buf.readEnum(PotionKind.class), buf.readVarInt());
            }
            @Override public void encode(FriendlyByteBuf buf, Order payload) {
                buf.writeUUID(payload.frameId());
                buf.writeEnum(payload.kind());
                buf.writeVarInt(payload.count());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** An order's count, Once or Always; {@code count} 0 takes it off the list. */
    public record Change(UUID frameId, UUID order, int count, boolean once) implements CustomPacketPayload {
        public static final Type<Change> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "infirmary_order_change"));
        public static final StreamCodec<FriendlyByteBuf, Change> CODEC = new StreamCodec<>() {
            @Override public Change decode(FriendlyByteBuf buf) {
                return new Change(buf.readUUID(), buf.readUUID(), buf.readVarInt(), buf.readBoolean());
            }
            @Override public void encode(FriendlyByteBuf buf, Change payload) {
                buf.writeUUID(payload.frameId());
                buf.writeUUID(payload.order());
                buf.writeVarInt(payload.count());
                buf.writeBoolean(payload.once());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Only from the sender's own open window on that Infirmary. */
    private static void change(IPayloadContext ctx, UUID frameId, InfirmaryRoomMenu.OrderChange change) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player && player.containerMenu instanceof InfirmaryRoomMenu menu
                    && menu.frameId().equals(frameId)) menu.changeOrders(player, change);
        });
    }

    public static void register(PayloadRegistrar registrar) {
        registrar.playToServer(Order.TYPE, Order.CODEC, (payload, ctx) -> change(ctx, payload.frameId(), (orders, village) ->
                orders.add(village, payload.kind(), true, payload.count(), (ServerPlayer) ctx.player())));
        registrar.playToServer(Change.TYPE, Change.CODEC, (payload, ctx) -> change(ctx, payload.frameId(), (orders, village) -> {
            if (payload.count() <= 0) orders.remove(village, payload.order());
            else orders.edit(village, payload.order(), payload.count(), payload.once());
        }));
        registrar.playToClient(Sync.TYPE, Sync.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            // Runs on the client; the open menu is common code, so no client class is needed.
            if (ctx.player() != null && ctx.player().containerMenu instanceof InfirmaryRoomMenu menu
                    && menu.frameId().equals(payload.frameId())) {
                menu.applySnapshot(payload.snapshot());
            }
        }));
    }
}
