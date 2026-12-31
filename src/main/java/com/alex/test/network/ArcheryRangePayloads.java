package com.alex.test.network;

import com.alex.test.DynamicVillages;
import com.alex.test.ui.ArcheryRangeMenu;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.UUID;

/** The Archery Range window's packet: the server's fresh snapshot. The window changes nothing, so nothing goes the other way. */
public final class ArcheryRangePayloads {
    private ArcheryRangePayloads() {}

    public record Sync(UUID frameId, ArcheryRangeMenu.Snapshot snapshot) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "archery_range_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = new StreamCodec<>() {
            @Override public Sync decode(RegistryFriendlyByteBuf buf) {
                return new Sync(buf.readUUID(), ArcheryRangeMenu.readSnapshot(buf));
            }
            @Override public void encode(RegistryFriendlyByteBuf buf, Sync payload) {
                buf.writeUUID(payload.frameId());
                ArcheryRangeMenu.writeSnapshot(buf, payload.snapshot());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(PayloadRegistrar registrar) {
        registrar.playToClient(Sync.TYPE, Sync.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            // Runs on the client; the open menu is common code, so no client class is needed.
            if (ctx.player() != null && ctx.player().containerMenu instanceof ArcheryRangeMenu menu
                    && menu.frameId().equals(payload.frameId())) {
                menu.applySnapshot(payload.snapshot());
            }
        }));
    }
}
