package com.alex.test.network;

import com.alex.test.DynamicVillages;
import com.alex.test.Tr;
import com.alex.test.ui.HouseRoomMenu;
import com.alex.test.village.VillageManager;
import com.alex.test.village.brain.DiaryPlayer;
import com.alex.test.village.building.HouseBuilding;
import com.alex.test.village.building.MageTowerBuilding;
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
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import javax.annotation.Nullable;
import java.util.UUID;

/** Messages of the house screen: moving villagers between beds, and the server's answer. */
public final class HouseRoomPayloads {
    private HouseRoomPayloads() {}

    /** Give {@code bed} to this villager. */
    public record Assign(UUID frameId, BlockPos bed, UUID villagerId) implements CustomPacketPayload {
        public static final Type<Assign> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "house_assign_bed"));
        public static final StreamCodec<FriendlyByteBuf, Assign> CODEC = new StreamCodec<>() {
            @Override public Assign decode(FriendlyByteBuf buf) {
                return new Assign(buf.readUUID(), buf.readBlockPos(), buf.readUUID());
            }
            @Override public void encode(FriendlyByteBuf buf, Assign payload) {
                buf.writeUUID(payload.frameId());
                buf.writeBlockPos(payload.bed());
                buf.writeUUID(payload.villagerId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Take this villager's bed in the house away; it picks a free bed at bedtime. */
    public record Unassign(UUID frameId, UUID villagerId) implements CustomPacketPayload {
        public static final Type<Unassign> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "house_unassign_bed"));
        public static final StreamCodec<FriendlyByteBuf, Unassign> CODEC = new StreamCodec<>() {
            @Override public Unassign decode(FriendlyByteBuf buf) {
                return new Unassign(buf.readUUID(), buf.readUUID());
            }
            @Override public void encode(FriendlyByteBuf buf, Unassign payload) {
                buf.writeUUID(payload.frameId());
                buf.writeUUID(payload.villagerId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** The room as the server sees it now. {@code answer}: it follows a change this player asked for, refused for {@code refusal} unless that is null. */
    public record Sync(UUID frameId, HouseRoomMenu.Snapshot snapshot, boolean answer, @Nullable Component refusal)
            implements CustomPacketPayload {
        public static final Type<Sync> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "house_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = new StreamCodec<>() {
            @Override public Sync decode(RegistryFriendlyByteBuf buf) {
                return new Sync(buf.readUUID(), HouseRoomMenu.readSnapshot(buf), buf.readBoolean(),
                        buf.readBoolean() ? ComponentSerialization.STREAM_CODEC.decode(buf) : null);
            }
            @Override public void encode(RegistryFriendlyByteBuf buf, Sync payload) {
                buf.writeUUID(payload.frameId());
                HouseRoomMenu.writeSnapshot(buf, payload.snapshot());
                buf.writeBoolean(payload.answer());
                buf.writeBoolean(payload.refusal() != null);
                if (payload.refusal() != null) ComponentSerialization.STREAM_CODEC.encode(buf, payload.refusal());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(PayloadRegistrar registrar) {
        registrar.playToServer(Assign.TYPE, Assign.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            HouseRoomMenu menu = openMenu(ctx, payload.frameId());
            if (menu == null) return;
            ServerPlayer player = (ServerPlayer) ctx.player();
            VillageManager village = menu.serverVillage();
            VillageManager.SavedBedAssignment had = village.bedClaimOf(payload.villagerId());
            Component refusal = give(player, menu, payload);
            if (refusal == null) DiaryPlayer.bedGiven(village, payload.villagerId(), player, had);
            menu.answer(player, refusal);
        }));
        registrar.playToServer(Unassign.TYPE, Unassign.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            HouseRoomMenu menu = openMenu(ctx, payload.frameId());
            if (menu == null) return;
            ServerPlayer player = (ServerPlayer) ctx.player();
            VillageManager village = menu.serverVillage();
            Component refusal = mayManageBeds(player, village) ? null : manageRefusal(village);
            var claim = village.bedClaimOf(payload.villagerId());
            if (refusal == null && claim != null && claim.buildingId().equals(payload.frameId())) {
                village.releaseBedFor(payload.villagerId());
                DiaryPlayer.bedTaken(village, payload.villagerId());
            }
            menu.answer(player, refusal);
        }));
        registrar.playToClient(Sync.TYPE, Sync.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            // Runs on the client; the open menu is common code, so no client class is needed.
            if (ctx.player() != null && ctx.player().containerMenu instanceof HouseRoomMenu menu
                    && menu.frameId().equals(payload.frameId())) {
                menu.applySnapshot(payload.snapshot(), payload.answer(), payload.refusal());
            }
        }));
    }

    /** Null when the villager got the bed, else why not. */
    @Nullable
    private static Component give(ServerPlayer player, HouseRoomMenu menu, Assign payload) {
        VillageManager village = menu.serverVillage();
        if (!mayManageBeds(player, village)) return manageRefusal(village);
        if (village.getModel(payload.villagerId()) == null) {
            return Tr.c("screen.dynamicvillages.beds.refused.villager_gone", "That villager is no longer in the village.");
        }
        if (menu.serverBuilding() instanceof MageTowerBuilding tower) {
            return village.assignTowerBedByPlayer(payload.villagerId(), tower, payload.bed());
        }
        HouseBuilding house = menu.serverHouse();
        if (house == null) return null;
        if (!house.getAllBeds().contains(payload.bed())) {
            return Tr.c("screen.dynamicvillages.beds.refused.no_part", "That bed is no longer part of the house.");
        }
        return village.assignBedByPlayer(payload.villagerId(), house, payload.bed()) ? null
                : Tr.c("screen.dynamicvillages.beds.refused.house_full", "The house is full: %1$s of %1$s beds are taken. Move one of its villagers instead.", house.getCapacity());
    }

    /** Village claims round 7a: who sleeps where is the Owner's and Officers' to change. */
    private static boolean mayManageBeds(ServerPlayer player, VillageManager village) {
        return ClaimLock.mayIn(player, village, ClaimLock.Act.MANAGE);
    }

    private static Component manageRefusal(VillageManager village) {
        return Tr.c("chat.dynamicvillages.claim.beds_locked", "%s has not let you change beds here.", village.claim().ownerName());
    }

    /**
     * The house screen a payload edits, when the sender really has that house open.
     */
    @Nullable
    private static HouseRoomMenu openMenu(IPayloadContext ctx, UUID frameId) {
        if (!(ctx.player() instanceof ServerPlayer player)
                || !(player.containerMenu instanceof HouseRoomMenu menu)
                || !menu.frameId().equals(frameId)
                || !menu.stillValid(player)
                || menu.serverVillage() == null || menu.serverBuilding() == null
                // A Barracks is only inspected: its beds are handed out by its own rules.
                || menu.isBarracks()) return null;
        return menu;
    }
}
