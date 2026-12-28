package com.alex.test.network;

import com.alex.test.DynamicVillages;
import com.alex.test.ui.KitchenRoomMenu;
import com.alex.test.village.villagers.cook.KitchenMenu;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.UUID;

/** The Kitchen window's packets: a dish switched on or off, and the server's fresh snapshot. */
public final class KitchenRoomPayloads {
    private KitchenRoomPayloads() {}

    /** The player switched {@code dish} on or off for every cook of the village. */
    public record SwitchDish(UUID frameId, Item dish, boolean on) implements CustomPacketPayload {
        public static final Type<SwitchDish> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "kitchen_switch_dish"));
        public static final StreamCodec<FriendlyByteBuf, SwitchDish> CODEC = new StreamCodec<>() {
            @Override public SwitchDish decode(FriendlyByteBuf buf) {
                return new SwitchDish(buf.readUUID(), KitchenMenu.readItem(buf), buf.readBoolean());
            }
            @Override public void encode(FriendlyByteBuf buf, SwitchDish payload) {
                buf.writeUUID(payload.frameId());
                KitchenMenu.writeItem(buf, payload.dish());
                buf.writeBoolean(payload.on());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Sync(UUID frameId, KitchenRoomMenu.Snapshot snapshot) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "kitchen_sync"));
        public static final StreamCodec<FriendlyByteBuf, Sync> CODEC = new StreamCodec<>() {
            @Override public Sync decode(FriendlyByteBuf buf) {
                return new Sync(buf.readUUID(), KitchenRoomMenu.readSnapshot(buf));
            }
            @Override public void encode(FriendlyByteBuf buf, Sync payload) {
                buf.writeUUID(payload.frameId());
                KitchenRoomMenu.writeSnapshot(buf, payload.snapshot());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(PayloadRegistrar registrar) {
        registrar.playToServer(SwitchDish.TYPE, SwitchDish.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            // Only from the sender's own open window on that Kitchen.
            if (!(ctx.player() instanceof ServerPlayer player)
                    || !(player.containerMenu instanceof KitchenRoomMenu menu)
                    || !menu.frameId().equals(payload.frameId()) || !menu.stillValid(player)) return;
            if (!menu.serverMayChange(player)) return;
            menu.switchDish(player, payload.dish(), payload.on());
        }));
        registrar.playToClient(Sync.TYPE, Sync.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            // Runs on the client; the open menu is common code, so no client class is needed.
            if (ctx.player() != null && ctx.player().containerMenu instanceof KitchenRoomMenu menu
                    && menu.frameId().equals(payload.frameId())) {
                menu.applySnapshot(payload.snapshot());
            }
        }));
    }
}
