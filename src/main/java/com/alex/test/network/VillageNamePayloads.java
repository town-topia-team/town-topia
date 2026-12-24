package com.alex.test.network;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.ui.MayorStatsMenu;
import com.alex.test.village.VillageManager;
import com.alex.test.village.names.VillageNameSync;
import com.alex.test.village.names.VillageNames;
import com.alex.test.village.names.VillageWelcome;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Village names on the wire: the Mayor's rename panel ({@link Rename}, answered with {@link RenameReply}),
 * every village's name for each game ({@link VillageNameSync.Names}) and the entering and leaving lines
 * ({@link VillageWelcome.Shown}).
 */
public final class VillageNamePayloads {

    private static final StreamCodec<RegistryFriendlyByteBuf, Component> TEXT = ComponentSerialization.TRUSTED_STREAM_CODEC;

    private VillageNamePayloads() {}

    public static void register(PayloadRegistrar registrar) {
        registrar.playToServer(Rename.TYPE, Rename.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> handleRename(payload, ctx.player())));
        registrar.playToClient(RenameReply.TYPE, RenameReply.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    // Common code, as the shop's answer: the open menu is where it lands.
                    if (ctx.player() != null && ctx.player().containerMenu instanceof MayorStatsMenu menu
                            && menu.mayorId() == payload.mayorId()) {
                        menu.applyRenameReply(payload.done(), payload.message());
                    }
                }));
        registrar.playToClient(VillageNameSync.Names.TYPE, VillageNameSync.Names.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> com.alex.test.client.ClientVillageNames.receive(
                        payload.entries(), payload.first(), payload.last())));
        registrar.playToClient(VillageWelcome.Shown.TYPE, VillageWelcome.Shown.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> com.alex.test.client.VillageWelcomeClient.show(payload)));
    }

    /** From the Mayor the player has open: rename the village, or give it back its first name. */
    private static void handleRename(Rename payload, Player sender) {
        if (!(sender instanceof ServerPlayer player)) return;
        // Always answered: the panel waits on "Asking the Mayor..." until it hears back.
        MayorEntity mayor = com.alex.test.town.MayorBook.changing(payload.mayorId(), sender);
        if (mayor == null) {
            PacketDistributor.sendToPlayer(player, new RenameReply(payload.mayorId(), false, com.alex.test.Tr.c(
                    "chat.dynamicvillages.name.too_far", "You're too far from the Mayor. Step closer and try again.")));
            return;
        }
        VillageManager village = mayor.resolveManager();
        if (village == null) {
            PacketDistributor.sendToPlayer(player, new RenameReply(payload.mayorId(), false, com.alex.test.Tr.c(
                    "chat.dynamicvillages.name.no_village", "This Mayor has no village to rename.")));
            return;
        }
        Component refused = VillageNames.rename(player.level().getServer(), player, village, payload.reset() ? null : payload.name());
        Component message = refused != null ? refused : payload.reset()
                ? com.alex.test.Tr.c("chat.dynamicvillages.name.reset_done", "The village is called %s again.",
                        VillageNames.get(village, VillageNames.Form.TITLE))
                : com.alex.test.Tr.c("chat.dynamicvillages.name.renamed_done", "The village is now called %s.",
                        VillageNames.get(village, VillageNames.Form.TITLE));
        PacketDistributor.sendToPlayer(player, new RenameReply(payload.mayorId(), refused == null, message));
    }

    /** "Name the village this" ({@code reset}: back to its first name, the name is ignored). */
    public record Rename(int mayorId, String name, boolean reset) implements CustomPacketPayload {
        public static final Type<Rename> TYPE = new Type<>(Identifier.fromNamespaceAndPath(
                DynamicVillages.MODID, "village_rename"));
        public static final StreamCodec<FriendlyByteBuf, Rename> CODEC = new StreamCodec<>() {
            @Override
            public Rename decode(FriendlyByteBuf buffer) {
                // A little over the longest name, so one too long is refused with its reason, not dropped.
                return new Rename(buffer.readVarInt(), buffer.readUtf(VillageNames.MAX_LENGTH * 4), buffer.readBoolean());
            }

            @Override
            public void encode(FriendlyByteBuf buffer, Rename payload) {
                buffer.writeVarInt(payload.mayorId());
                buffer.writeUtf(payload.name(), VillageNames.MAX_LENGTH * 4);
                buffer.writeBoolean(payload.reset());
            }
        };

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** The answer: done, and the line the panel shows (the new name, or why not). */
    public record RenameReply(int mayorId, boolean done, Component message) implements CustomPacketPayload {
        public static final Type<RenameReply> TYPE = new Type<>(Identifier.fromNamespaceAndPath(
                DynamicVillages.MODID, "village_rename_reply"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RenameReply> CODEC = new StreamCodec<>() {
            @Override
            public RenameReply decode(RegistryFriendlyByteBuf buffer) {
                return new RenameReply(buffer.readVarInt(), buffer.readBoolean(), TEXT.decode(buffer));
            }

            @Override
            public void encode(RegistryFriendlyByteBuf buffer, RenameReply payload) {
                buffer.writeVarInt(payload.mayorId());
                buffer.writeBoolean(payload.done());
                TEXT.encode(buffer, payload.message());
            }
        };

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
