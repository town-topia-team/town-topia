package com.alex.test.network;

import com.alex.test.Tr;
import com.alex.test.DynamicVillages;
import com.alex.test.client.BuildingLocateHighlight;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.ui.ButcheryRoomMenu;
import com.alex.test.ui.DigSiteRoomMenu;
import com.alex.test.ui.HouseRoomMenu;
import com.alex.test.ui.MayorStatsMenu;
import com.alex.test.ui.MineRoomMenu;
import com.alex.test.ui.RanchRoomMenu;
import com.alex.test.ui.StorageRoomMenu;
import com.alex.test.ui.ForgeRoomMenu;
import com.alex.test.ui.KitchenRoomMenu;
import com.alex.test.ui.LibraryRoomMenu;
import com.alex.test.ui.ArcheryRangeMenu;
import com.alex.test.ui.StallRoomMenu;
import com.alex.test.ui.TownHallMenu;
import com.alex.test.ui.WatchtowerMenu;
import com.alex.test.ui.SchoolRoomMenu;
import com.alex.test.ui.TavernRoomMenu;
import com.alex.test.ui.VillageMapMenu;
import com.alex.test.village.VillageManager;
import com.alex.test.village.villagers.builder.project.BuildingNames;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.HouseBuilding;
import com.alex.test.village.building.BarracksBuilding;
import com.alex.test.village.building.ButcheryBuilding;
import com.alex.test.village.building.ButcheryRoomAccess;
import com.alex.test.village.building.DigSiteBuilding;
import com.alex.test.village.building.DigSiteRoomAccess;
import com.alex.test.village.building.MineBuilding;
import com.alex.test.village.building.MineRoomAccess;
import com.alex.test.village.building.RanchBuilding;
import com.alex.test.village.building.RanchRoomAccess;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.building.MapRoomAccess;
import com.alex.test.village.building.MapRoomBuilding;
import com.alex.test.village.building.ForgeBuilding;
import com.alex.test.village.building.ForgeRoomAccess;
import com.alex.test.village.building.GolemWorkshopAccess;
import com.alex.test.village.building.GolemWorkshopBuilding;
import com.alex.test.village.building.LibraryBuilding;
import com.alex.test.village.building.LibraryRoomAccess;
import com.alex.test.village.building.ArcheryRangeAccess;
import com.alex.test.village.building.ArcheryRangeBuilding;
import com.alex.test.village.building.TownHallAccess;
import com.alex.test.village.building.TownHallBuilding;
import com.alex.test.village.building.WatchtowerAccess;
import com.alex.test.village.building.WatchtowerBuilding;
import com.alex.test.village.building.MerchantStallBuilding;
import com.alex.test.village.building.StallRoomAccess;
import com.alex.test.village.building.SchoolBuilding;
import com.alex.test.village.building.SchoolRoomAccess;
import com.alex.test.village.building.KitchenBuilding;
import com.alex.test.village.building.KitchenRoomAccess;
import com.alex.test.village.building.TavernBuilding;
import com.alex.test.village.building.TavernRoomAccess;
import com.alex.test.village.villagers.guard.behavior.GuardPostRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import javax.annotation.Nullable;
import java.util.UUID;

/** Messages of the Mayor's building overview: locating a building, opening a house, storage room, mine, Butchery, Ranch, Dig Site, Tavern, Kitchen, Forge, Golem Workshop, School or Library. */
public final class MayorBuildingPayloads {
    private MayorBuildingPayloads() {}

    private static final int HIGHLIGHT_TICKS = 20 * 30;

    /** Outline one building of the overview; {@code pos} names a guard post, which has no id. */
    public record Locate(int mayorId, UUID buildingId, BlockPos pos) implements CustomPacketPayload {
        public static final Type<Locate> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_locate_building"));
        public static final StreamCodec<FriendlyByteBuf, Locate> CODEC = new StreamCodec<>() {
            @Override public Locate decode(FriendlyByteBuf buf) {
                return new Locate(buf.readVarInt(), buf.readUUID(), buf.readBlockPos());
            }
            @Override public void encode(FriendlyByteBuf buf, Locate payload) {
                buf.writeVarInt(payload.mayorId());
                buf.writeUUID(payload.buildingId());
                buf.writeBlockPos(payload.pos());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client: draw a box around {@code min}..{@code max} and a beam over {@code door}. */
    public record Highlight(BlockPos min, BlockPos max, BlockPos door, int ticks) implements CustomPacketPayload {
        public static final Type<Highlight> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_building_highlight"));
        public static final StreamCodec<FriendlyByteBuf, Highlight> CODEC = new StreamCodec<>() {
            @Override public Highlight decode(FriendlyByteBuf buf) {
                return new Highlight(buf.readBlockPos(), buf.readBlockPos(), buf.readBlockPos(), buf.readVarInt());
            }
            @Override public void encode(FriendlyByteBuf buf, Highlight payload) {
                buf.writeBlockPos(payload.min());
                buf.writeBlockPos(payload.max());
                buf.writeBlockPos(payload.door());
                buf.writeVarInt(payload.ticks());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Open a house's bed screen from the Mayor, wherever the house is. */
    public record OpenHouse(int mayorId, UUID houseId) implements CustomPacketPayload {
        public static final Type<OpenHouse> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_open_house"));
        public static final StreamCodec<FriendlyByteBuf, OpenHouse> CODEC = new StreamCodec<>() {
            @Override public OpenHouse decode(FriendlyByteBuf buf) {
                return new OpenHouse(buf.readVarInt(), buf.readUUID());
            }
            @Override public void encode(FriendlyByteBuf buf, OpenHouse payload) {
                buf.writeVarInt(payload.mayorId());
                buf.writeUUID(payload.houseId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Open a storage room's screen from the Mayor, wherever the room is. */
    public record OpenStorage(int mayorId, UUID storageId) implements CustomPacketPayload {
        public static final Type<OpenStorage> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_open_storage"));
        public static final StreamCodec<FriendlyByteBuf, OpenStorage> CODEC = new StreamCodec<>() {
            @Override public OpenStorage decode(FriendlyByteBuf buf) {
                return new OpenStorage(buf.readVarInt(), buf.readUUID());
            }
            @Override public void encode(FriendlyByteBuf buf, OpenStorage payload) {
                buf.writeVarInt(payload.mayorId());
                buf.writeUUID(payload.storageId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Open a mine's Mine screen from the Mayor, wherever the mine is. */
    public record OpenMine(int mayorId, UUID mineId) implements CustomPacketPayload {
        public static final Type<OpenMine> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_open_mine"));
        public static final StreamCodec<FriendlyByteBuf, OpenMine> CODEC = new StreamCodec<>() {
            @Override public OpenMine decode(FriendlyByteBuf buf) {
                return new OpenMine(buf.readVarInt(), buf.readUUID());
            }
            @Override public void encode(FriendlyByteBuf buf, OpenMine payload) {
                buf.writeVarInt(payload.mayorId());
                buf.writeUUID(payload.mineId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Open a Butchery's window from the Mayor, wherever the Butchery is (10-24). */
    public record OpenButchery(int mayorId, UUID butcheryId) implements CustomPacketPayload {
        public static final Type<OpenButchery> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_open_butchery"));
        public static final StreamCodec<FriendlyByteBuf, OpenButchery> CODEC = new StreamCodec<>() {
            @Override public OpenButchery decode(FriendlyByteBuf buf) {
                return new OpenButchery(buf.readVarInt(), buf.readUUID());
            }
            @Override public void encode(FriendlyByteBuf buf, OpenButchery payload) {
                buf.writeVarInt(payload.mayorId());
                buf.writeUUID(payload.butcheryId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Open a Ranch's window from the Mayor, wherever the pen is (10-24). */
    public record OpenRanch(int mayorId, UUID ranchId) implements CustomPacketPayload {
        public static final Type<OpenRanch> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_open_ranch"));
        public static final StreamCodec<FriendlyByteBuf, OpenRanch> CODEC = new StreamCodec<>() {
            @Override public OpenRanch decode(FriendlyByteBuf buf) {
                return new OpenRanch(buf.readVarInt(), buf.readUUID());
            }
            @Override public void encode(FriendlyByteBuf buf, OpenRanch payload) {
                buf.writeVarInt(payload.mayorId());
                buf.writeUUID(payload.ranchId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Open a Dig Site's window from the Mayor, wherever the pit is (12-21). */
    public record OpenDigSite(int mayorId, UUID siteId) implements CustomPacketPayload {
        public static final Type<OpenDigSite> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_open_dig_site"));
        public static final StreamCodec<FriendlyByteBuf, OpenDigSite> CODEC = new StreamCodec<>() {
            @Override public OpenDigSite decode(FriendlyByteBuf buf) {
                return new OpenDigSite(buf.readVarInt(), buf.readUUID());
            }
            @Override public void encode(FriendlyByteBuf buf, OpenDigSite payload) {
                buf.writeVarInt(payload.mayorId());
                buf.writeUUID(payload.siteId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Open a Tavern's window from the Mayor, wherever the Tavern is (12-21). */
    public record OpenTavern(int mayorId, UUID tavernId) implements CustomPacketPayload {
        public static final Type<OpenTavern> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_open_tavern"));
        public static final StreamCodec<FriendlyByteBuf, OpenTavern> CODEC = new StreamCodec<>() {
            @Override public OpenTavern decode(FriendlyByteBuf buf) {
                return new OpenTavern(buf.readVarInt(), buf.readUUID());
            }
            @Override public void encode(FriendlyByteBuf buf, OpenTavern payload) {
                buf.writeVarInt(payload.mayorId());
                buf.writeUUID(payload.tavernId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Open an Infirmary's window from the Mayor, wherever it is (12-26). */
    public record OpenInfirmary(int mayorId, UUID infirmaryId) implements CustomPacketPayload {
        public static final Type<OpenInfirmary> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_open_infirmary"));
        public static final StreamCodec<FriendlyByteBuf, OpenInfirmary> CODEC = new StreamCodec<>() {
            @Override public OpenInfirmary decode(FriendlyByteBuf buf) {
                return new OpenInfirmary(buf.readVarInt(), buf.readUUID());
            }
            @Override public void encode(FriendlyByteBuf buf, OpenInfirmary payload) {
                buf.writeVarInt(payload.mayorId());
                buf.writeUUID(payload.infirmaryId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Open a Kitchen's window from the Mayor, wherever the Kitchen is (12-26). */
    public record OpenKitchen(int mayorId, UUID kitchenId) implements CustomPacketPayload {
        public static final Type<OpenKitchen> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_open_kitchen"));
        public static final StreamCodec<FriendlyByteBuf, OpenKitchen> CODEC = new StreamCodec<>() {
            @Override public OpenKitchen decode(FriendlyByteBuf buf) {
                return new OpenKitchen(buf.readVarInt(), buf.readUUID());
            }
            @Override public void encode(FriendlyByteBuf buf, OpenKitchen payload) {
                buf.writeVarInt(payload.mayorId());
                buf.writeUUID(payload.kitchenId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Open a Forge's window from the Mayor, wherever the Forge is (12-27). */
    public record OpenForge(int mayorId, UUID forgeId) implements CustomPacketPayload {
        public static final Type<OpenForge> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_open_forge"));
        public static final StreamCodec<FriendlyByteBuf, OpenForge> CODEC = new StreamCodec<>() {
            @Override public OpenForge decode(FriendlyByteBuf buf) {
                return new OpenForge(buf.readVarInt(), buf.readUUID());
            }
            @Override public void encode(FriendlyByteBuf buf, OpenForge payload) {
                buf.writeVarInt(payload.mayorId());
                buf.writeUUID(payload.forgeId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Open a Golem Workshop's window from the Mayor, wherever the workshop is (12-28). */
    public record OpenGolemWorkshop(int mayorId, UUID workshopId) implements CustomPacketPayload {
        public static final Type<OpenGolemWorkshop> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_open_golem_workshop"));
        public static final StreamCodec<FriendlyByteBuf, OpenGolemWorkshop> CODEC = new StreamCodec<>() {
            @Override public OpenGolemWorkshop decode(FriendlyByteBuf buf) {
                return new OpenGolemWorkshop(buf.readVarInt(), buf.readUUID());
            }
            @Override public void encode(FriendlyByteBuf buf, OpenGolemWorkshop payload) {
                buf.writeVarInt(payload.mayorId());
                buf.writeUUID(payload.workshopId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Open a School's window from the Mayor, wherever the School is (12-28). */
    public record OpenSchool(int mayorId, UUID schoolId) implements CustomPacketPayload {
        public static final Type<OpenSchool> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_open_school"));
        public static final StreamCodec<FriendlyByteBuf, OpenSchool> CODEC = new StreamCodec<>() {
            @Override public OpenSchool decode(FriendlyByteBuf buf) {
                return new OpenSchool(buf.readVarInt(), buf.readUUID());
            }
            @Override public void encode(FriendlyByteBuf buf, OpenSchool payload) {
                buf.writeVarInt(payload.mayorId());
                buf.writeUUID(payload.schoolId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Open a Library's window from the Mayor, wherever the Library is (12-28). */
    public record OpenLibrary(int mayorId, UUID libraryId) implements CustomPacketPayload {
        public static final Type<OpenLibrary> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_open_library"));
        public static final StreamCodec<FriendlyByteBuf, OpenLibrary> CODEC = new StreamCodec<>() {
            @Override public OpenLibrary decode(FriendlyByteBuf buf) {
                return new OpenLibrary(buf.readVarInt(), buf.readUUID());
            }
            @Override public void encode(FriendlyByteBuf buf, OpenLibrary payload) {
                buf.writeVarInt(payload.mayorId());
                buf.writeUUID(payload.libraryId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Open a Merchant Stall's window from the Mayor, wherever the stall is (12-28). */
    public record OpenStall(int mayorId, UUID stallId) implements CustomPacketPayload {
        public static final Type<OpenStall> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_open_stall"));
        public static final StreamCodec<FriendlyByteBuf, OpenStall> CODEC = new StreamCodec<>() {
            @Override public OpenStall decode(FriendlyByteBuf buf) {
                return new OpenStall(buf.readVarInt(), buf.readUUID());
            }
            @Override public void encode(FriendlyByteBuf buf, OpenStall payload) {
                buf.writeVarInt(payload.mayorId());
                buf.writeUUID(payload.stallId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Open an Archery Range's window from the Mayor, wherever the range is (12-28). */
    public record OpenRange(int mayorId, UUID rangeId) implements CustomPacketPayload {
        public static final Type<OpenRange> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_open_archery_range"));
        public static final StreamCodec<FriendlyByteBuf, OpenRange> CODEC = new StreamCodec<>() {
            @Override public OpenRange decode(FriendlyByteBuf buf) {
                return new OpenRange(buf.readVarInt(), buf.readUUID());
            }
            @Override public void encode(FriendlyByteBuf buf, OpenRange payload) {
                buf.writeVarInt(payload.mayorId());
                buf.writeUUID(payload.rangeId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Open a Watchtower's window from the Mayor, wherever the tower is (12-28). */
    public record OpenTower(int mayorId, UUID towerId) implements CustomPacketPayload {
        public static final Type<OpenTower> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_open_watchtower"));
        public static final StreamCodec<FriendlyByteBuf, OpenTower> CODEC = new StreamCodec<>() {
            @Override public OpenTower decode(FriendlyByteBuf buf) {
                return new OpenTower(buf.readVarInt(), buf.readUUID());
            }
            @Override public void encode(FriendlyByteBuf buf, OpenTower payload) {
                buf.writeVarInt(payload.mayorId());
                buf.writeUUID(payload.towerId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Open the village's map from the Mayor: for a Map Room of the Buildings list, or from the Land tab (no room). */
    public record OpenMap(int mayorId, java.util.Optional<UUID> roomId) implements CustomPacketPayload {
        public static final Type<OpenMap> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_open_map"));
        public static final StreamCodec<FriendlyByteBuf, OpenMap> CODEC = new StreamCodec<>() {
            @Override public OpenMap decode(FriendlyByteBuf buf) {
                return new OpenMap(buf.readVarInt(), buf.readOptional(b -> b.readUUID()));
            }
            @Override public void encode(FriendlyByteBuf buf, OpenMap payload) {
                buf.writeVarInt(payload.mayorId());
                buf.writeOptional(payload.roomId(), (b, id) -> b.writeUUID(id));
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** From a house, storage, mine, Butchery, Ranch, Dig Site, Tavern, Kitchen, Forge, Golem Workshop, School, Library or map screen the Mayor opened: go back to the Mayor's screen. */
    public record BackToMayor(int mayorId) implements CustomPacketPayload {
        public static final Type<BackToMayor> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "mayor_back_from_house"));
        public static final StreamCodec<FriendlyByteBuf, BackToMayor> CODEC = new StreamCodec<>() {
            @Override public BackToMayor decode(FriendlyByteBuf buf) {
                return new BackToMayor(buf.readVarInt());
            }
            @Override public void encode(FriendlyByteBuf buf, BackToMayor payload) {
                buf.writeVarInt(payload.mayorId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(PayloadRegistrar registrar) {
        registrar.playToServer(Locate.TYPE, Locate.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            // Looking also works by the Mayor's Book; the rooms below open only at the Mayor.
            MayorEntity mayor = com.alex.test.town.MayorBook.looking(payload.mayorId(), player);
            VillageManager village = mayor == null ? null : mayor.resolveManager();
            if (village == null) return;
            locate(player, village, payload);
        }));
        registrar.playToClient(Highlight.TYPE, Highlight.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> BuildingLocateHighlight.track(payload)));
        registrar.playToServer(OpenHouse.TYPE, OpenHouse.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            MayorEntity mayor = mayorMenuOf(player, payload.mayorId());
            VillageManager village = mayor == null ? null : mayor.resolveManager();
            if (village == null || !(player.level() instanceof ServerLevel level)) return;
            if (village.getBuilding(payload.houseId()) instanceof TownHallBuilding hall) {
                TownHallAccess.open(player, village, hall, mayor);
                mayor.markUiOpened(player);
                return;
            }
            for (Building building : village.getBuildings()) {
                if (HouseRoomMenu.isBedRoom(building)
                        && building.getItemFrameId().equals(payload.houseId())) {
                    player.openMenu(new SimpleMenuProvider(
                            (id, inventory, ignored) -> new HouseRoomMenu(id, inventory, village, building, level, mayor),
                            BuildingNames.of(building)),
                            buffer -> new HouseRoomMenu(0, player.getInventory(), village, building, level, mayor)
                                    .writeOpeningData(buffer));
                    mayor.markUiOpened(player);
                    return;
                }
            }
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.mayor.that_bed_room_is_no_longer", "That bed room is no longer registered."));
        }));
        registrar.playToServer(OpenStorage.TYPE, OpenStorage.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            MayorEntity mayor = mayorMenuOf(player, payload.mayorId());
            VillageManager village = mayor == null ? null : mayor.resolveManager();
            if (village == null || !(player.level() instanceof ServerLevel level)) return;
            for (Building building : village.getBuildings()) {
                if (building instanceof StorageBuilding storage && storage.getItemFrameId().equals(payload.storageId())) {
                    if (!storage.isValid()) {
                        player.sendSystemMessage(Tr.c("chat.dynamicvillages.mayor.this_storage_room_is_not_working", "This storage room is not working right now."));
                        return;
                    }
                    // Village claims round 6: the storage room is the village's chests.
                    if (!com.alex.test.village.claims.ClaimLock.mayIn(player, village,
                            com.alex.test.village.claims.ClaimLock.Act.USE)) {
                        com.alex.test.village.claims.ClaimLock.tellWindowRefused(player, village);
                        return;
                    }
                    player.openMenu(new SimpleMenuProvider(
                            (id, inventory, ignored) -> new StorageRoomMenu(id, inventory, storage, level, null, mayor),
                            Tr.c("building.dynamicvillages.storage_room", "Storage Room")),
                            buffer -> new StorageRoomMenu(0, player.getInventory(), storage, level, null, mayor)
                                    .writeOpeningData(buffer));
                    mayor.markUiOpened(player);
                    return;
                }
            }
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.mayor.that_storage_room_is_no_longer", "That storage room is no longer registered."));
        }));
        registrar.playToServer(OpenMine.TYPE, OpenMine.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            MayorEntity mayor = mayorMenuOf(player, payload.mayorId());
            VillageManager village = mayor == null ? null : mayor.resolveManager();
            if (village == null) return;
            for (Building building : village.getBuildings()) {
                if (building instanceof MineBuilding mine && mine.getItemFrameId().equals(payload.mineId())) {
                    MineRoomAccess.open(player, village, mine, mayor);
                    mayor.markUiOpened(player);
                    return;
                }
            }
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.mayor.that_mine_is_no_longer", "That mine is no longer registered."));
        }));
        registrar.playToServer(OpenButchery.TYPE, OpenButchery.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            MayorEntity mayor = mayorMenuOf(player, payload.mayorId());
            VillageManager village = mayor == null ? null : mayor.resolveManager();
            if (village == null) return;
            for (Building building : village.getBuildings()) {
                if (building instanceof ButcheryBuilding butchery && butchery.getItemFrameId().equals(payload.butcheryId())) {
                    ButcheryRoomAccess.open(player, village, butchery, mayor);
                    mayor.markUiOpened(player);
                    return;
                }
            }
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.mayor.that_butchery_is_no_longer", "That Butchery is no longer registered."));
        }));
        registrar.playToServer(OpenRanch.TYPE, OpenRanch.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            MayorEntity mayor = mayorMenuOf(player, payload.mayorId());
            VillageManager village = mayor == null ? null : mayor.resolveManager();
            if (village == null) return;
            for (Building building : village.getBuildings()) {
                if (building instanceof RanchBuilding ranch && ranch.getItemFrameId().equals(payload.ranchId())) {
                    RanchRoomAccess.open(player, village, ranch, mayor);
                    mayor.markUiOpened(player);
                    return;
                }
            }
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.mayor.that_ranch_is_no_longer", "That Ranch is no longer registered."));
        }));
        registrar.playToServer(OpenDigSite.TYPE, OpenDigSite.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            MayorEntity mayor = mayorMenuOf(player, payload.mayorId());
            VillageManager village = mayor == null ? null : mayor.resolveManager();
            if (village == null) return;
            for (Building building : village.getBuildings()) {
                if (building instanceof DigSiteBuilding site && site.getItemFrameId().equals(payload.siteId())) {
                    DigSiteRoomAccess.open(player, village, site, mayor);
                    mayor.markUiOpened(player);
                    return;
                }
            }
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.mayor.that_dig_site_is_no_longer", "That Dig Site is no longer registered."));
        }));
        registrar.playToServer(OpenTavern.TYPE, OpenTavern.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            MayorEntity mayor = mayorMenuOf(player, payload.mayorId());
            VillageManager village = mayor == null ? null : mayor.resolveManager();
            if (village == null) return;
            for (Building building : village.getBuildings()) {
                if (building instanceof TavernBuilding tavern && tavern.getItemFrameId().equals(payload.tavernId())) {
                    TavernRoomAccess.open(player, village, tavern, mayor);
                    mayor.markUiOpened(player);
                    return;
                }
            }
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.mayor.that_tavern_is_no_longer", "That Tavern is no longer registered."));
        }));
        registrar.playToServer(OpenInfirmary.TYPE, OpenInfirmary.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            MayorEntity mayor = mayorMenuOf(player, payload.mayorId());
            VillageManager village = mayor == null ? null : mayor.resolveManager();
            if (village == null) return;
            for (Building building : village.getBuildings()) {
                if (building instanceof com.alex.test.village.building.InfirmaryBuilding infirmary && infirmary.getItemFrameId().equals(payload.infirmaryId())) {
                    com.alex.test.village.building.InfirmaryRoomAccess.open(player, village, infirmary, mayor);
                    mayor.markUiOpened(player);
                    return;
                }
            }
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.mayor.that_infirmary_is_no_longer", "That Infirmary is no longer registered."));
        }));
        registrar.playToServer(OpenKitchen.TYPE, OpenKitchen.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            MayorEntity mayor = mayorMenuOf(player, payload.mayorId());
            VillageManager village = mayor == null ? null : mayor.resolveManager();
            if (village == null) return;
            for (Building building : village.getBuildings()) {
                if (building instanceof KitchenBuilding kitchen && kitchen.getItemFrameId().equals(payload.kitchenId())) {
                    KitchenRoomAccess.open(player, village, kitchen, mayor);
                    mayor.markUiOpened(player);
                    return;
                }
            }
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.mayor.that_kitchen_is_no_longer", "That Kitchen is no longer registered."));
        }));
        registrar.playToServer(OpenForge.TYPE, OpenForge.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            MayorEntity mayor = mayorMenuOf(player, payload.mayorId());
            VillageManager village = mayor == null ? null : mayor.resolveManager();
            if (village == null) return;
            for (Building building : village.getBuildings()) {
                if (building instanceof ForgeBuilding forge && forge.getItemFrameId().equals(payload.forgeId())) {
                    ForgeRoomAccess.open(player, village, forge, mayor);
                    mayor.markUiOpened(player);
                    return;
                }
            }
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.mayor.that_forge_is_no_longer", "That Forge is no longer registered."));
        }));
        registrar.playToServer(OpenGolemWorkshop.TYPE, OpenGolemWorkshop.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            MayorEntity mayor = mayorMenuOf(player, payload.mayorId());
            VillageManager village = mayor == null ? null : mayor.resolveManager();
            if (village == null) return;
            if (village.getBuilding(payload.workshopId()) instanceof GolemWorkshopBuilding workshop) {
                GolemWorkshopAccess.open(player, village, workshop, mayor);
                mayor.markUiOpened(player);
                return;
            }
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.mayor.that_golem_workshop_is_no_longer", "That Golem Workshop is no longer registered."));
        }));
        registrar.playToServer(OpenSchool.TYPE, OpenSchool.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            MayorEntity mayor = mayorMenuOf(player, payload.mayorId());
            VillageManager village = mayor == null ? null : mayor.resolveManager();
            if (village == null) return;
            if (village.getBuilding(payload.schoolId()) instanceof SchoolBuilding school) {
                SchoolRoomAccess.open(player, village, school, mayor);
                mayor.markUiOpened(player);
                return;
            }
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.mayor.that_school_is_no_longer", "That School is no longer registered."));
        }));
        registrar.playToServer(OpenLibrary.TYPE, OpenLibrary.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            MayorEntity mayor = mayorMenuOf(player, payload.mayorId());
            VillageManager village = mayor == null ? null : mayor.resolveManager();
            if (village == null) return;
            if (village.getBuilding(payload.libraryId()) instanceof LibraryBuilding library) {
                LibraryRoomAccess.open(player, village, library, mayor);
                mayor.markUiOpened(player);
                return;
            }
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.mayor.that_library_is_no_longer", "That Library is no longer registered."));
        }));
        registrar.playToServer(OpenStall.TYPE, OpenStall.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            MayorEntity mayor = mayorMenuOf(player, payload.mayorId());
            VillageManager village = mayor == null ? null : mayor.resolveManager();
            if (village == null) return;
            if (village.getBuilding(payload.stallId()) instanceof MerchantStallBuilding stall) {
                StallRoomAccess.open(player, village, stall, mayor);
                mayor.markUiOpened(player);
                return;
            }
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.mayor.that_stall_is_no_longer", "That Merchant Stall is no longer registered."));
        }));
        registrar.playToServer(OpenRange.TYPE, OpenRange.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            MayorEntity mayor = mayorMenuOf(player, payload.mayorId());
            VillageManager village = mayor == null ? null : mayor.resolveManager();
            if (village == null) return;
            if (village.getBuilding(payload.rangeId()) instanceof ArcheryRangeBuilding range) {
                ArcheryRangeAccess.open(player, village, range, mayor);
                mayor.markUiOpened(player);
                return;
            }
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.mayor.that_range_is_no_longer", "That Archery Range is no longer registered."));
        }));
        registrar.playToServer(OpenTower.TYPE, OpenTower.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            MayorEntity mayor = mayorMenuOf(player, payload.mayorId());
            VillageManager village = mayor == null ? null : mayor.resolveManager();
            if (village == null) return;
            if (village.getBuilding(payload.towerId()) instanceof WatchtowerBuilding tower) {
                WatchtowerAccess.open(player, village, tower, mayor);
                mayor.markUiOpened(player);
                return;
            }
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.mayor.that_tower_is_no_longer", "That Watchtower is no longer registered."));
        }));
        registrar.playToServer(OpenMap.TYPE, OpenMap.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!com.alex.test.village.villagers.cartographer.CartographerSwitch.ON
                    || !(ctx.player() instanceof ServerPlayer player)) return;
            MayorEntity mayor = mayorMenuOf(player, payload.mayorId());
            VillageManager village = mayor == null ? null : mayor.resolveManager();
            if (village == null) return;
            MapRoomBuilding room = null;
            for (Building building : village.getBuildings()) {
                if (building instanceof MapRoomBuilding one
                        && payload.roomId().isPresent() && one.getItemFrameId().equals(payload.roomId().get())) room = one;
            }
            if (payload.roomId().isPresent() && room == null) {
                player.sendSystemMessage(Tr.c("chat.dynamicvillages.mayor.that_map_room_is_no_longer", "That Map Room is no longer registered."));
                return;
            }
            // From the Land tab: whenever the village has a map, even with its Map Room gone, so nothing drawn on it is out of reach.
            if (room == null && com.alex.test.village.cartography.VillageMaps.find(village) == null) return;
            MapRoomAccess.open(player, village, room, mayor);
            mayor.markUiOpened(player);
        }));
        registrar.playToServer(BackToMayor.TYPE, BackToMayor.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            int openedBy = player.containerMenu instanceof HouseRoomMenu house ? house.mayorId()
                    : player.containerMenu instanceof TownHallMenu hall ? hall.mayorId()
                    : player.containerMenu instanceof StorageRoomMenu storage ? storage.mayorId()
                    : player.containerMenu instanceof MineRoomMenu mine ? mine.mayorId()
                    : player.containerMenu instanceof ButcheryRoomMenu butchery ? butchery.mayorId()
                    : player.containerMenu instanceof RanchRoomMenu ranch ? ranch.mayorId()
                    : player.containerMenu instanceof DigSiteRoomMenu dig ? dig.mayorId()
                    : player.containerMenu instanceof TavernRoomMenu tavern ? tavern.mayorId()
                    : player.containerMenu instanceof KitchenRoomMenu kitchen ? kitchen.mayorId()
                    : player.containerMenu instanceof ForgeRoomMenu forge ? forge.mayorId()
                    : player.containerMenu instanceof com.alex.test.ui.InfirmaryRoomMenu infirmary ? infirmary.mayorId()
                    : player.containerMenu instanceof SchoolRoomMenu school ? school.mayorId()
                    : player.containerMenu instanceof LibraryRoomMenu library ? library.mayorId()
                    : player.containerMenu instanceof StallRoomMenu stall ? stall.mayorId()
                    : player.containerMenu instanceof ArcheryRangeMenu range ? range.mayorId()
                    : player.containerMenu instanceof WatchtowerMenu tower ? tower.mayorId()
                    : player.containerMenu instanceof VillageMapMenu map ? map.mayorId()
                    : player.containerMenu instanceof com.alex.test.ui.GolemWorkshopMenu golems ? golems.mayorId() : -1;
            if (openedBy < 0 || openedBy != payload.mayorId()) return;
            MayorEntity mayor = nearMayor(player, payload.mayorId());
            if (mayor == null) {
                player.closeContainer();
                return;
            }
            player.openMenu(mayor);
            mayor.markUiOpened(player);
        }));
    }

    /** Box around the building's room, or one block for a guard post. */
    private static void locate(ServerPlayer player, VillageManager village, Locate payload) {
        for (Building building : village.getBuildings()) {
            if (!building.getItemFrameId().equals(payload.buildingId())) continue;
            BlockPos door = building.getDoorPos();
            int minX = door.getX(), minY = door.getY(), minZ = door.getZ();
            int maxX = minX, maxY = minY + 1, maxZ = minZ;
            for (BlockPos tile : building.getNavMeshBlocks()) {
                minX = Math.min(minX, tile.getX());
                minY = Math.min(minY, tile.getY());
                minZ = Math.min(minZ, tile.getZ());
                maxX = Math.max(maxX, tile.getX());
                // Tiles are the cells villagers stand in; the room reaches a block above them.
                maxY = Math.max(maxY, tile.getY() + 1);
                maxZ = Math.max(maxZ, tile.getZ());
            }
            send(player, new BlockPos(minX, minY, minZ), new BlockPos(maxX, maxY, maxZ), door,
                    building.getDisplayName());
            return;
        }
        if (player.level() instanceof ServerLevel level
                && GuardPostRegistry.get(level).validPostPositions(level, village).contains(payload.pos())) {
            send(player, payload.pos(), payload.pos(), payload.pos(), "Guard post");
            return;
        }
        player.sendSystemMessage(Tr.c("chat.dynamicvillages.mayor.that_building_is_no_longer_registered", "That building is no longer registered."));
    }

    private static void send(ServerPlayer player, BlockPos min, BlockPos max, BlockPos door, String name) {
        PacketDistributor.sendToPlayer(player, new Highlight(min, max, door, HIGHLIGHT_TICKS));
        player.sendSystemMessage(Tr.c("chat.dynamicvillages.mayor.located_building",
                "%1$s at %2$s, %3$s, %4$s is outlined in green for 30 seconds.",
                name, door.getX(), door.getY(), door.getZ()));
    }

    /** The Mayor whose screen the player has open, within reach. */
    @Nullable
    private static MayorEntity mayorMenuOf(ServerPlayer player, int mayorId) {
        if (!(player.containerMenu instanceof MayorStatsMenu menu) || menu.mayorId() != mayorId) return null;
        return nearMayor(player, mayorId);
    }

    @Nullable
    private static MayorEntity nearMayor(Player player, int mayorId) {
        if (!(player.level().getEntity(mayorId) instanceof MayorEntity mayor)
                || !mayor.isAlive() || player.distanceToSqr(mayor) >= 64.0) return null;
        return mayor;
    }
}
