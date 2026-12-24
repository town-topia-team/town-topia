package com.alex.test.network;

import com.alex.test.DynamicVillages;
import com.alex.test.ui.DigSiteRoomMenu;
import com.alex.test.village.VillageManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import javax.annotation.Nullable;
import java.util.UUID;

/** Messages of the Dig Site screen (12-19): the depth the hunters brush to, and the server's answer. */
public final class DigSiteRoomPayloads {
    private DigSiteRoomPayloads() {}

    /** Let the Relic Hunters brush down to this depth (blocks below the rim's ground). */
    public record SetDepth(UUID frameId, int depth) implements CustomPacketPayload {
        public static final Type<SetDepth> TYPE = new Type<>(Identifier.fromNamespaceAndPath(
                DynamicVillages.MODID, "dig_site_set_depth"));
        public static final StreamCodec<FriendlyByteBuf, SetDepth> CODEC = new StreamCodec<>() {
            @Override public SetDepth decode(FriendlyByteBuf buf) {
                return new SetDepth(buf.readUUID(), buf.readVarInt());
            }
            @Override public void encode(FriendlyByteBuf buf, SetDepth payload) {
                buf.writeUUID(payload.frameId());
                buf.writeVarInt(payload.depth());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** The site as the server sees it after a change; {@code refusal} is empty when it went through. */
    public record Sync(UUID frameId, DigSiteRoomMenu.Snapshot snapshot, String refusal)
            implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(Identifier.fromNamespaceAndPath(
                DynamicVillages.MODID, "dig_site_sync"));
        public static final StreamCodec<FriendlyByteBuf, Sync> CODEC = new StreamCodec<>() {
            @Override public Sync decode(FriendlyByteBuf buf) {
                return new Sync(buf.readUUID(), DigSiteRoomMenu.readSnapshot(buf), buf.readUtf(256));
            }
            @Override public void encode(FriendlyByteBuf buf, Sync payload) {
                buf.writeUUID(payload.frameId());
                DigSiteRoomMenu.writeSnapshot(buf, payload.snapshot());
                buf.writeUtf(payload.refusal(), 256);
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(PayloadRegistrar registrar) {
        registrar.playToServer(SetDepth.TYPE, SetDepth.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            DigSiteRoomMenu menu = openMenu(ctx, payload.frameId());
            if (menu == null) return;
            VillageManager village = menu.serverVillage();
            // Only the owner and their Officers change a site (as a mine).
            if (!com.alex.test.village.claims.ClaimLock.mayIn((ServerPlayer) ctx.player(), village,
                    com.alex.test.village.claims.ClaimLock.Act.MANAGE)) {
                sync((ServerPlayer) ctx.player(), menu, com.alex.test.village.claims.ClaimLock.manageRefusal(village));
                return;
            }
            if (village.digSiteBook().setDepth(payload.frameId(), payload.depth())) {
                village.markPersistentDataDirty();
            }
            sync((ServerPlayer) ctx.player(), menu, "");
        }));
        registrar.playToClient(Sync.TYPE, Sync.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() != null && ctx.player().containerMenu instanceof DigSiteRoomMenu menu
                    && menu.frameId().equals(payload.frameId())) {
                menu.applySnapshot(payload.snapshot(), payload.refusal());
            }
        }));
    }

    private static void sync(ServerPlayer player, DigSiteRoomMenu menu, String refusal) {
        DigSiteRoomMenu.Snapshot snapshot = DigSiteRoomMenu.snapshot(player.level(),
                menu.serverVillage(), menu.serverSite());
        menu.applySnapshot(snapshot, refusal);
        PacketDistributor.sendToPlayer(player, new Sync(menu.frameId(), snapshot, refusal));
    }

    /** The Dig Site screen a payload edits, when the sender really has that site open. */
    @Nullable
    private static DigSiteRoomMenu openMenu(IPayloadContext ctx, UUID frameId) {
        if (!(ctx.player() instanceof ServerPlayer player)
                || !(player.containerMenu instanceof DigSiteRoomMenu menu)
                || !menu.frameId().equals(frameId)
                || !menu.stillValid(player)
                || menu.serverVillage() == null || menu.serverSite() == null) return null;
        return menu;
    }
}
