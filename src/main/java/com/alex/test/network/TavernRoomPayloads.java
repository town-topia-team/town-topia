package com.alex.test.network;

import com.alex.test.DynamicVillages;
import com.alex.test.ui.TavernRoomMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import javax.annotation.Nullable;
import java.util.UUID;

/** The Tavern window's packets: the stage the player picks, and the server's fresh snapshot. */
public final class TavernRoomPayloads {
    private TavernRoomPayloads() {}

    /** The player picked the note block or jukebox the band plays round; {@code instrument} null = automatic again. */
    public record ChooseStage(UUID frameId, @Nullable BlockPos instrument) implements CustomPacketPayload {
        public static final Type<ChooseStage> TYPE = new Type<>(Identifier.fromNamespaceAndPath(
                DynamicVillages.MODID, "tavern_choose_stage"));
        public static final StreamCodec<FriendlyByteBuf, ChooseStage> CODEC = new StreamCodec<>() {
            @Override public ChooseStage decode(FriendlyByteBuf buf) {
                return new ChooseStage(buf.readUUID(), buf.readBoolean() ? buf.readBlockPos() : null);
            }
            @Override public void encode(FriendlyByteBuf buf, ChooseStage payload) {
                buf.writeUUID(payload.frameId());
                buf.writeBoolean(payload.instrument() != null);
                if (payload.instrument() != null) buf.writeBlockPos(payload.instrument());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Sync(UUID frameId, TavernRoomMenu.Snapshot snapshot) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(Identifier.fromNamespaceAndPath(
                DynamicVillages.MODID, "tavern_sync"));
        public static final StreamCodec<FriendlyByteBuf, Sync> CODEC = new StreamCodec<>() {
            @Override public Sync decode(FriendlyByteBuf buf) {
                return new Sync(buf.readUUID(), TavernRoomMenu.readSnapshot(buf));
            }
            @Override public void encode(FriendlyByteBuf buf, Sync payload) {
                buf.writeUUID(payload.frameId());
                TavernRoomMenu.writeSnapshot(buf, payload.snapshot());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(PayloadRegistrar registrar) {
        registrar.playToServer(ChooseStage.TYPE, ChooseStage.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            // Only from the sender's own open window on that Tavern.
            if (!(ctx.player() instanceof ServerPlayer player)
                    || !(player.containerMenu instanceof TavernRoomMenu menu)
                    || !menu.frameId().equals(payload.frameId()) || !menu.stillValid(player)) return;
            if (!menu.serverMayChange(player)) return;
            menu.chooseStage(player, payload.instrument());
        }));
        registrar.playToClient(Sync.TYPE, Sync.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            // Runs on the client; the open menu is common code, so no client class is needed.
            if (ctx.player() != null && ctx.player().containerMenu instanceof TavernRoomMenu menu
                    && menu.frameId().equals(payload.frameId())) {
                menu.applySnapshot(payload.snapshot());
            }
        }));
    }
}
