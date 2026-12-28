package com.alex.test.network;

import com.alex.test.DynamicVillages;
import com.alex.test.ui.StallRoomMenu;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.UUID;

/** The Merchant Stall window's packet: the server's fresh snapshot. The window changes nothing, so nothing goes the other way. */
public final class StallRoomPayloads {
    private StallRoomPayloads() {}

    public record Sync(UUID frameId, StallRoomMenu.Snapshot snapshot) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "stall_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = new StreamCodec<>() {
            @Override public Sync decode(RegistryFriendlyByteBuf buf) {
                return new Sync(buf.readUUID(), StallRoomMenu.readSnapshot(buf));
            }
            @Override public void encode(RegistryFriendlyByteBuf buf, Sync payload) {
                buf.writeUUID(payload.frameId());
                StallRoomMenu.writeSnapshot(buf, payload.snapshot());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(PayloadRegistrar registrar) {
        registrar.playToClient(Sync.TYPE, Sync.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            // Runs on the client; the open menu is common code, so no client class is needed.
            if (ctx.player() != null && ctx.player().containerMenu instanceof StallRoomMenu menu
                    && menu.frameId().equals(payload.frameId())) {
                menu.applySnapshot(payload.snapshot());
            }
        }));
    }
}
