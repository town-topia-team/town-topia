package com.alex.test.network;

import com.alex.test.DynamicVillages;
import com.alex.test.Tr;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.town.MayorBook;
import com.alex.test.ui.HouseRoomMenu;
import com.alex.test.ui.TownHallMenu;
import com.alex.test.village.VillageManager;
import com.alex.test.village.brain.DiaryPlayer;
import com.alex.test.village.building.TownHallReport;
import com.alex.test.village.claims.ClaimLock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import javax.annotation.Nullable;
import java.util.UUID;

/** Messages of the Town Hall's window (12-29): give the Mayor a bed, open the Mayor's window, and the server's fresh look. */
public final class TownHallPayloads {
    private TownHallPayloads() {}

    /** Give {@code bed} to this hall's Mayor. */
    public record GiveBed(UUID frameId, BlockPos bed) implements CustomPacketPayload {
        public static final Type<GiveBed> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "town_hall_give_bed"));
        public static final StreamCodec<FriendlyByteBuf, GiveBed> CODEC = new StreamCodec<>() {
            @Override public GiveBed decode(FriendlyByteBuf buf) { return new GiveBed(buf.readUUID(), buf.readBlockPos()); }
            @Override public void encode(FriendlyByteBuf buf, GiveBed payload) {
                buf.writeUUID(payload.frameId());
                buf.writeBlockPos(payload.bed());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** "Open the Mayor's window". */
    public record OpenMayor(UUID frameId) implements CustomPacketPayload {
        public static final Type<OpenMayor> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "town_hall_open_mayor"));
        public static final StreamCodec<FriendlyByteBuf, OpenMayor> CODEC = new StreamCodec<>() {
            @Override public OpenMayor decode(FriendlyByteBuf buf) { return new OpenMayor(buf.readUUID()); }
            @Override public void encode(FriendlyByteBuf buf, OpenMayor payload) { buf.writeUUID(payload.frameId()); }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** {@code answer}: it follows a change this player asked for, refused for {@code refusal} unless that is null. */
    public record Sync(UUID frameId, TownHallReport.Snapshot snapshot, boolean answer, @Nullable Component refusal) implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "town_hall_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = new StreamCodec<>() {
            @Override public Sync decode(RegistryFriendlyByteBuf buf) {
                return new Sync(buf.readUUID(), TownHallMenu.readSnapshot(buf), buf.readBoolean(),
                        buf.readBoolean() ? ComponentSerialization.STREAM_CODEC.decode(buf) : null);
            }
            @Override public void encode(RegistryFriendlyByteBuf buf, Sync payload) {
                buf.writeUUID(payload.frameId());
                TownHallMenu.writeSnapshot(buf, payload.snapshot());
                buf.writeBoolean(payload.answer());
                buf.writeBoolean(payload.refusal() != null);
                if (payload.refusal() != null) ComponentSerialization.STREAM_CODEC.encode(buf, payload.refusal());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(PayloadRegistrar registrar) {
        registrar.playToServer(GiveBed.TYPE, GiveBed.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            TownHallMenu menu = openMenu(ctx, payload.frameId());
            if (menu != null) menu.answer((ServerPlayer) ctx.player(), give((ServerPlayer) ctx.player(), menu, payload.bed()));
        }));
        registrar.playToServer(OpenMayor.TYPE, OpenMayor.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            TownHallMenu menu = openMenu(ctx, payload.frameId());
            // From the Mayor's own window the way back is Back to Mayor.
            if (menu == null || menu.mayorId() >= 0) return;
            ServerPlayer player = (ServerPlayer) ctx.player();
            // Not possible any more since the last look: the fresh one says why on the button.
            if (!MayorBook.openFromHall(player, menu.serverVillage(), menu.serverHall())) menu.answer(player, null);
        }));
        registrar.playToClient(Sync.TYPE, Sync.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            // Runs on the client; the open menu is common code, so no client class is needed.
            if (ctx.player() != null && ctx.player().containerMenu instanceof TownHallMenu menu
                    && menu.frameId().equals(payload.frameId())) {
                menu.applySnapshot(payload.snapshot(), payload.answer(), payload.refusal());
            }
        }));
    }

    /** Null when the Mayor got the bed, else why not. */
    @Nullable
    private static Component give(ServerPlayer player, TownHallMenu menu, BlockPos bed) {
        VillageManager village = menu.serverVillage();
        if (!ClaimLock.mayIn(player, village, ClaimLock.Act.MANAGE)) {
            return Tr.c("chat.dynamicvillages.claim.beds_locked", "%s has not let you change beds here.", village.claim().ownerName());
        }
        MayorEntity mayor = HouseRoomMenu.mayorOf(player.serverLevel(), village);
        if (mayor == null) return Tr.c("screen.dynamicvillages.hall.refused.away", "The Mayor is not nearby, so its bed cannot be changed now.");
        VillageManager.SavedBedAssignment had = village.bedClaimOf(mayor.getNpcId());
        Component refusal = village.assignHallBedByPlayer(mayor.getNpcId(), menu.serverHall(), bed);
        if (refusal == null) DiaryPlayer.bedGiven(village, mayor.getNpcId(), player, had);
        return refusal;
    }

    /** The hall window a message is about, when the sender really has it open and stands near enough. */
    @Nullable
    private static TownHallMenu openMenu(IPayloadContext ctx, UUID frameId) {
        return ctx.player() instanceof ServerPlayer player && player.containerMenu instanceof TownHallMenu menu
                && menu.frameId().equals(frameId) && menu.serverVillage() != null && menu.serverHall() != null
                && menu.stillValid(player) ? menu : null;
    }
}
