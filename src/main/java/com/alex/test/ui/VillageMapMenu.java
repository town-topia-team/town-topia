package com.alex.test.ui;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.network.VillageMapPayloads;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.building.MapRoomBuilding;
import com.alex.test.village.cartography.BorderView;
import com.alex.test.village.cartography.MapAreas;
import com.alex.test.village.cartography.MapLayers;
import com.alex.test.village.cartography.MapPack;
import com.alex.test.village.cartography.MapPage;
import com.alex.test.village.cartography.MapPatrols;
import com.alex.test.village.cartography.MapRaids;
import com.alex.test.village.cartography.MapRoadView;
import com.alex.test.village.cartography.MapStatus;
import com.alex.test.village.cartography.VillageMap;
import com.alex.test.village.cartography.VillageMaps;
import com.alex.test.village.cartography.WorldView;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * One village's map, opened from a Map Room's token, from the Mayor's Buildings list or from the Mayor's Land tab.
 *
 * <p>The ground is sent once after the window opens and again chunk by chunk as the Cartographer draws; buildings,
 * fields and trees every {@value #LAYER_TICKS} ticks when they changed; the villagers once a second.
 */
public final class VillageMapMenu extends AbstractContainerMenu implements NpcUiMenu {

    private static final int LIVE_TICKS = 20;
    private static final int LAYER_TICKS = 100;
    private static final int TRAIL_TICKS = 20 * 60;
    /** Most chunks in one message; the largest village's whole map is a few of them. */
    private static final int SHEETS_A_MESSAGE = 200;

    /** A villager on the map. */
    public record Dot(int entityId, String name, Profession job, int x, int z) {}

    /** A drawn chunk on the client. */
    public record Ground(byte[] ink, long day) {}

    @Nullable private final VillageManager village;
    @Nullable private final MapRoomBuilding room;
    private final Player viewer;
    private final UUID villageId;
    private final BlockPos doorPos;
    /** The Mayor the window was opened through, or null when a Map Room's token opened it. */
    @Nullable private final MayorEntity mayor;
    private final int mayorId;
    /** The Map Room it was opened for, or null from the Land tab. */
    @Nullable private final UUID roomId;

    private MapStatus status;
    private int version;

    // Server: what this window was sent.
    private int sentGround;
    private int sentOrders = -1;
    @Nullable private MapRaids sentRaids;
    @Nullable private byte[] sentPatrols;
    @Nullable private byte[] sentRoads;
    @Nullable private byte[] sentBorder;
    private int sentBorderVersion = -1;
    @Nullable private byte[] sentWorld;
    private int sentWorldVersion = -1;
    @Nullable private List<Long> sentDays;
    /** An old map is being read for this window: one at a time. */
    private boolean reading;
    @Nullable private byte[] sentLayers;
    private List<Dot> sentDots = List.of();
    private long nextLive, nextLayers, nextTrails, nextRoadLook;

    // Client: what it shows.
    private final Map<Long, Ground> ground = new HashMap<>();
    private int groundVersion;
    private MapLayers layers = MapLayers.EMPTY;
    private Map<Long, byte[]> trails = Map.of();
    private List<MapAreas.Area> areas = List.of();
    private MapRaids raids = MapRaids.NOTHING;
    private MapPatrols patrols = MapPatrols.NONE;
    private MapRoadView roads = MapRoadView.NONE;
    private BorderView border = BorderView.NONE;
    private WorldView world = WorldView.NONE;
    private List<Long> days = List.of();
    /** Old maps already here; the ones that can't be read are null in it. */
    private final Map<Long, MapPage> pages = new HashMap<>();
    @Nullable private Component answer;
    private boolean answerGood;
    private long answerAt;
    private List<Dot> dots = List.of();
    private Map<Integer, Dot> dotsBefore = Map.of();
    private long dotsAt;

    public VillageMapMenu(int id, Inventory inventory, VillageManager village, @Nullable MapRoomBuilding room,
                          MapStatus status, @Nullable MayorEntity mayor) {
        super(DynamicVillages.VILLAGE_MAP_MENU.get(), id);
        this.village = village;
        this.room = room;
        this.viewer = inventory.player;
        this.villageId = village.getVillageId();
        this.roomId = room == null ? null : room.getItemFrameId();
        this.doorPos = room == null ? status.townHall() : room.getDoorPos();
        this.mayor = mayor;
        this.mayorId = mayor == null ? -1 : mayor.getId();
        this.status = status;
    }

    public VillageMapMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        super(DynamicVillages.VILLAGE_MAP_MENU.get(), id);
        this.village = null;
        this.room = null;
        this.mayor = null;
        this.viewer = inventory.player;
        this.villageId = buffer.readUUID();
        this.roomId = buffer.readBoolean() ? buffer.readUUID() : null;
        this.doorPos = buffer.readBlockPos();
        this.mayorId = buffer.readVarInt();
        this.status = MapStatus.read(buffer);
    }

    public static void writeOpeningData(RegistryFriendlyByteBuf buffer, VillageManager village, @Nullable MapRoomBuilding room,
                                        MapStatus status, @Nullable MayorEntity mayor) {
        buffer.writeUUID(village.getVillageId());
        buffer.writeBoolean(room != null);
        if (room != null) buffer.writeUUID(room.getItemFrameId());
        buffer.writeBlockPos(room == null ? status.townHall() : room.getDoorPos());
        buffer.writeVarInt(mayor == null ? -1 : mayor.getId());
        status.write(buffer);
    }

    // =========================================================================
    // Server: keeping the window up to date
    // =========================================================================

    @Override public void broadcastChanges() {
        super.broadcastChanges();
        if (!(viewer instanceof ServerPlayer player) || village == null || !stillValid(player)) return;
        long now = player.level().getGameTime();
        if (now >= nextLive) {
            nextLive = now + LIVE_TICKS;
            MapStatus next = MapStatus.of(player, village);
            if (!next.equals(status)) {
                if (!next.sameLand(status)) sentGround = 0;
                if (next.friend() != status.friend()) sentLayers = null;
                status = next;
                PacketDistributor.sendToPlayer(player, new VillageMapPayloads.Status(villageId, next));
            }
            sendDots(player);
        }
        sendGround(player);
        if (sentOrders != village.mapOrders().version()) {
            sentOrders = village.mapOrders().version();
            PacketDistributor.sendToPlayer(player, new VillageMapPayloads.Orders(villageId, village.mapOrders().areas().all()));
            nextLayers = now; // a field's main farmer is in there, and the roads come along
        }
        if (sentBorderVersion != village.mapOrders().border().version()) {
            sentBorderVersion = village.mapOrders().border().version();
            sendBorder(player);
        }
        if (sentWorldVersion != village.mapOrders().trip().version()) {
            sentWorldVersion = village.mapOrders().trip().version();
            sendWorld(player);
        }
        if (now >= nextLayers || sentLayers == null) {
            nextLayers = now + LAYER_TICKS;
            sendLayers(player);
            sendPatrols(player);
            sendRoads(player);
            sendBorder(player);
            sendWorld(player);
            sendRaidsAndDays(player);
        }
        if (now >= nextTrails) {
            nextTrails = now + TRAIL_TICKS;
            VillageMap map = VillageMaps.find(village);
            if (map != null && status.friend()) {
                PacketDistributor.sendToPlayer(player, new VillageMapPayloads.Trails(villageId, MapLayers.packTrails(map, status.land())));
            }
        }
    }

    private void sendGround(ServerPlayer player) {
        VillageMap map = VillageMaps.find(village);
        if (map == null || map.version() == sentGround) return;
        List<VillageMap.Placed> fresh = map.drawnSince(sentGround, status.land());
        int upTo = map.version();
        boolean all = sentGround == 0;
        sentGround = upTo;
        for (int from = 0; from < fresh.size() || from == 0 && all; from += SHEETS_A_MESSAGE) {
            List<VillageMap.Placed> part = fresh.subList(from, Math.min(fresh.size(), from + SHEETS_A_MESSAGE));
            boolean first = all && from == 0;
            byte[] packed = MapPack.pack(buf -> {
                buf.writeBoolean(first);
                buf.writeVarInt(part.size());
                for (VillageMap.Placed placed : part) {
                    buf.writeInt(placed.x());
                    buf.writeInt(placed.z());
                    buf.writeLong(placed.sheet().day());
                    buf.writeBytes(placed.sheet().ink());
                }
            });
            PacketDistributor.sendToPlayer(player, new VillageMapPayloads.GroundPart(villageId, packed));
        }
    }

    private void sendLayers(ServerPlayer player) {
        MapLayers look = MapLayers.look(village);
        // Who may not use the village sees what stands there, but not what it is or who works where.
        if (!status.friend()) look = look.forStrangers();
        byte[] packed = MapPack.pack(look::write);
        if (Arrays.equals(packed, sentLayers)) return;
        sentLayers = packed;
        PacketDistributor.sendToPlayer(player, new VillageMapPayloads.Layers(villageId, packed));
    }

    private void sendPatrols(ServerPlayer player) {
        // The ways the guards walk are not for visitors either.
        byte[] packed = MapPack.pack((status.friend() ? MapPatrols.look(village) : MapPatrols.NONE)::write);
        if (Arrays.equals(packed, sentPatrols)) return;
        sentPatrols = packed;
        PacketDistributor.sendToPlayer(player, new VillageMapPayloads.Patrols(villageId, packed));
    }

    private void sendRoads(ServerPlayer player) {
        byte[] packed = MapPack.pack(MapRoadView.look(village, player.level(), status.draws())::write);
        if (Arrays.equals(packed, sentRoads)) return;
        sentRoads = packed;
        PacketDistributor.sendToPlayer(player, new VillageMapPayloads.Roads(villageId, packed));
    }

    private void sendBorder(ServerPlayer player) {
        byte[] packed = MapPack.pack((status.friend() ? BorderView.of(player, village, player.level()) : BorderView.NONE)::write);
        if (Arrays.equals(packed, sentBorder)) return;
        sentBorder = packed;
        PacketDistributor.sendToPlayer(player, new VillageMapPayloads.Border(villageId, packed));
    }

    private void sendWorld(ServerPlayer player) {
        byte[] packed = MapPack.pack((status.friend() ? WorldView.of(village, player.level(), status.draws()) : WorldView.NONE)::write);
        if (Arrays.equals(packed, sentWorld)) return;
        sentWorld = packed;
        PacketDistributor.sendToPlayer(player, new VillageMapPayloads.World(villageId, packed));
    }

    private void sendRaidsAndDays(ServerPlayer player) {
        // Where the raiders come in and where the guards stand is not for visitors.
        MapRaids raids = status.friend() ? MapRaids.look(player.level(), village) : MapRaids.NOTHING;
        if (!raids.equals(sentRaids)) {
            sentRaids = raids;
            PacketDistributor.sendToPlayer(player, new VillageMapPayloads.Raids(villageId, raids));
        }
        List<Long> days = VillageMaps.pages(village);
        if (!days.equals(sentDays)) {
            sentDays = days;
            PacketDistributor.sendToPlayer(player, new VillageMapPayloads.Days(villageId, days));
        }
    }

    /** Reads an old map away from the server's own thread and sends it. */
    public void sendPage(ServerPlayer player, long day) {
        if (reading || village == null) return;
        reading = true;
        boolean friend = status.friend();
        VillageMaps.readPage(village, day).thenApply(page -> page == null ? new byte[0] : (friend ? page : page.forStrangers()).pack())
                .exceptionally(broken -> new byte[0])
                .thenAcceptAsync(packed -> {
                    reading = false;
                    if (player.containerMenu == this) PacketDistributor.sendToPlayer(player, new VillageMapPayloads.Page(villageId, day, packed));
                }, player.level().getServer());
    }

    private void sendDots(ServerPlayer player) {
        List<Dot> next = new ArrayList<>();
        if (status.friend()) {
            for (VillagerModel model : village.getVillagers()) {
                NpcEntity npc = model.puppet();
                if (npc == null || !npc.isAlive() || npc.level() != player.level()) continue;
                next.add(new Dot(npc.getId(), model.name() == null ? "" : model.name(), npc.getProfession(),
                        npc.getBlockX(), npc.getBlockZ()));
            }
        }
        if (next.equals(sentDots)) return;
        sentDots = List.copyOf(next);
        PacketDistributor.sendToPlayer(player, new VillageMapPayloads.Dots(villageId, sentDots));
    }

    /** Drawing a road or taking over a path means looking at a lot of ground: once in a few ticks is all a player can click. */
    public boolean mayLookForRoad(long gameTime) {
        if (gameTime < nextRoadLook) return false;
        nextRoadLook = gameTime + 5;
        return true;
    }

    /** The village a drawing on this window is for, on the server; null when the window is no longer good. */
    @Nullable
    public VillageManager villageFor(ServerPlayer player) {
        return village != null && stillValid(player) ? village : null;
    }

    // =========================================================================
    // Client: what arrived
    // =========================================================================

    public void applyStatus(MapStatus next) {
        if (!next.sameLand(status)) groundVersion++;
        status = next;
        version++;
    }

    public void applyGround(byte[] packed) {
        FriendlyByteBuf buf = MapPack.unpack(packed);
        if (buf.readBoolean()) ground.clear();
        int count = buf.readVarInt();
        for (int i = 0; i < count; i++) {
            long key = VillageMap.key(buf.readInt(), buf.readInt());
            long day = buf.readLong();
            byte[] ink = new byte[VillageMap.CELLS];
            buf.readBytes(ink);
            ground.put(key, new Ground(ink, day));
        }
        groundVersion++;
    }

    public void applyLayers(byte[] packed) {
        layers = MapLayers.read(MapPack.unpack(packed));
        version++;
    }

    public void applyTrails(byte[] packed) {
        trails = MapLayers.unpackTrails(packed);
        version++;
    }

    public void applyOrders(List<MapAreas.Area> next) {
        areas = next;
        version++;
    }

    public void applyRaids(MapRaids next) {
        raids = next;
        version++;
    }

    public void applyPatrols(byte[] packed) {
        patrols = MapPatrols.read(MapPack.unpack(packed));
        version++;
    }

    public void applyRoads(byte[] packed) {
        roads = MapRoadView.read(MapPack.unpack(packed));
        version++;
    }

    public void applyBorder(byte[] packed) {
        border = BorderView.read(MapPack.unpack(packed));
        version++;
    }

    public void applyWorld(byte[] packed) {
        world = WorldView.read(MapPack.unpack(packed));
        version++;
    }

    public void applyDays(List<Long> next) { days = List.copyOf(next); }

    public void applyPage(long day, byte[] packed) {
        MapPage page = null;
        try {
            if (packed.length > 0) page = MapPage.unpack(packed);
        } catch (RuntimeException broken) {
            // shown as a day that can't be read
        }
        pages.put(day, page);
    }

    public void applyAnswer(boolean good, Component text) {
        answer = text;
        answerGood = good;
        answerAt = System.currentTimeMillis();
    }

    public void applyDots(List<Dot> next) {
        Map<Integer, Dot> before = new HashMap<>();
        for (Dot dot : dots) before.put(dot.entityId(), dot);
        dotsBefore = before;
        dots = next;
        dotsAt = System.currentTimeMillis();
    }

    public UUID villageId() { return villageId; }
    @Nullable public UUID roomId() { return roomId; }
    public BlockPos doorPos() { return doorPos; }
    public int mayorId() { return mayorId; }
    public MapStatus status() { return status; }
    public MapLayers layers() { return layers; }
    public List<MapAreas.Area> areas() { return areas; }
    public MapRaids raids() { return raids; }
    public MapPatrols patrols() { return patrols; }
    public MapRoadView roads() { return roads; }
    public BorderView border() { return border; }
    public WorldView world() { return world; }
    /** The days there are old maps of, oldest first. */
    public List<Long> days() { return days; }
    public boolean hasPage(long day) { return pages.containsKey(day); }
    /** The old map of a day; null while it is not here or can't be read ({@link #hasPage}). */
    @Nullable public MapPage page(long day) { return pages.get(day); }
    /** What the village said to the last drawing, for a few seconds. */
    @Nullable public Component answer() { return System.currentTimeMillis() - answerAt < 7_000 ? answer : null; }
    public boolean answerGood() { return answerGood; }
    /** Crossings a day by chunk key; a chunk nobody walks is not in it. */
    public Map<Long, byte[]> trails() { return trails; }
    @Nullable public Ground ground(int chunkX, int chunkZ) { return ground.get(VillageMap.key(chunkX, chunkZ)); }
    /** Moves when the ground has to be drawn again. */
    public int groundVersion() { return groundVersion; }
    /** Moves when anything else on the map changed. */
    public int version() { return version; }
    public List<Dot> dots() { return dots; }

    /** Where a dot is now, on its way from where it was a second ago: {x, z}. */
    public double[] dotSpot(Dot dot) {
        Dot before = dotsBefore.get(dot.entityId());
        double x = dot.x() + 0.5, z = dot.z() + 0.5;
        if (before == null || Math.abs(before.x() - dot.x()) + Math.abs(before.z() - dot.z()) > 16) return new double[] {x, z};
        double part = Math.min(1, (System.currentTimeMillis() - dotsAt) / 1000.0);
        return new double[] {before.x() + 0.5 + (dot.x() - before.x()) * part, before.z() + 0.5 + (dot.z() - before.z()) * part};
    }

    // =========================================================================
    // Menu
    // =========================================================================

    @Override public boolean stillValid(Player player) {
        if (village == null) return true;
        if (village.getLevel() != player.level()) return false;
        if (mayor != null) return mayor.isAlive() && player.distanceToSqr(mayor) < 64.0;
        return room != null && village.getBuildings().contains(room)
                && player.distanceToSqr(doorPos.getX() + 0.5, doorPos.getY() + 0.5, doorPos.getZ() + 0.5) < 1024.0;
    }

    /** Keeps the Mayor attentive while the player looks at the map through it. */
    @Override public boolean isForNpc(NpcEntity npc) { return mayor != null && mayor == npc; }

    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
}
