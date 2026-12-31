package com.alex.test.ui;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.network.DigSiteRoomPayloads;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.building.DigSiteBuilding;
import com.alex.test.village.claims.ClaimLock;
import com.alex.test.village.claims.RoomRights;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.relichunter.Columns;
import com.alex.test.village.villagers.relichunter.DigOrder;
import com.alex.test.village.villagers.relichunter.DigSiteBook;
import com.alex.test.village.villagers.relichunter.DigSites;
import com.alex.test.village.villagers.relichunter.DigWorld;
import com.alex.test.village.villagers.relichunter.RelicFinds;
import com.alex.test.village.villagers.relichunter.behavior.RelicHunterActivity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Dig Site screen's data (12-19): each column of the pit with its depth,
 * the ladder, who works there, how many places are taken, the depth the hunters
 * may brush to (the one setting), and the finds of today, yesterday and the rare ones.
 *
 * <p>Sent when the screen opens, after a change, and once a second while it is open
 * when anything changed. With the site's chunk unloaded only the numbers and finds are sent.
 */
public final class DigSiteRoomMenu extends AbstractContainerMenu implements NpcUiMenu, WorkRoomMenu {

    /** A column: its x, z and depth below the rim's ground (0 = rim ground). */
    public record Cell(int x, int z, int depth) {}

    /** A Relic Hunter or druid at the site: the cell of its feet and its entity, which the screen draws live. */
    public record Worker(int x, int y, int z, String name, boolean druid, int entityId) {}

    /** So many of an item (its id). */
    public record Count(String item, int count) {}

    /**
     * Everything the screen shows.
     *
     * @param loaded      the site's chunks are loaded (entrance and whole pit); when not, the map lists are empty
     * @param rimY        feet height on the rim; its ground is one below, a column's top block {@code depth} under that
     * @param pit         the pit's columns, depth as it is now
     * @param rim         the rim ground inside the ring
     * @param otherHoles  holes inside the ring that are not the pit (not worked)
     * @param grindstone  a grindstone beside the rim (optional)
     * @param depthLimit  the deepest the hunters brush, set in this screen
     * @param fullLimit   the most the depth limit can be
     * @param digLine     the dig line's depth: druids grow earth back up to here
     * @param day         today's village day number (for the rare finds' "N days ago")
     * @param collection  what the whole village ever found of the collection's items
     * @param golemPieces which pieces of the old golem the village has, a bit for each ({@code AncientFinds.bit})
     */
    public record Snapshot(boolean valid, boolean loaded, int gateX, int gateZ, int rimY,
                           int ladderX, int ladderZ, List<Cell> pit, List<Cell> rim, List<Cell> otherHoles, List<Worker> workers,
                           int hunters, int places, boolean druidHere, boolean dugOut, boolean workshop,
                           boolean grindstone, int depthLimit, int fullLimit, int digLine, long day,
                           List<Count> today, List<Count> yesterday, List<DigSiteBook.Rare> rare,
                           List<DigSiteBook.First> collection, int golemPieces) {
        public int deepest() {
            int deepest = 0;
            for (Cell cell : pit) deepest = Math.max(deepest, cell.depth());
            return deepest;
        }

        /** No flat rim ground beside the ladder's column, as {@link DigSiteBuilding#ladderBlocked}: the pit is out of reach, not dug out. */
        public boolean ladderBlocked() {
            for (Cell cell : rim) if (Math.abs(cell.x() - ladderX) + Math.abs(cell.z() - ladderZ) == 1) return false;
            return true;
        }

        public Snapshot withDepthLimit(int next) {
            return new Snapshot(valid, loaded, gateX, gateZ, rimY, ladderX, ladderZ, pit, rim, otherHoles, workers,
                    hunters, places, druidHere, dugOut, workshop, grindstone, next, fullLimit, digLine, day,
                    today, yesterday, rare, collection, golemPieces);
        }
    }

    @Nullable private final VillageManager village;
    @Nullable private final DigSiteBuilding site;
    private final Player viewer;
    private final UUID frameId;
    private final BlockPos framePos;
    /** The Mayor that opened this screen from its Buildings list; null when opened from the token. */
    @Nullable private final MayorEntity mayor;
    /** Entity id of that Mayor on both sides, or -1. */
    private final int mayorId;
    private Snapshot snapshot;
    private String message = "";
    private final RoomRights rights;
    private int version;
    private long nextRefresh;

    public DigSiteRoomMenu(int id, Inventory inventory, VillageManager village, DigSiteBuilding site, ServerLevel level,
                           @Nullable MayorEntity mayor) {
        super(DynamicVillages.DIG_SITE_ROOM_MENU.get(), id);
        this.village = village;
        this.site = site;
        this.viewer = inventory.player;
        this.frameId = site.getItemFrameId();
        this.framePos = site.getItemFramePos();
        this.mayor = mayor;
        this.mayorId = mayor == null ? -1 : mayor.getId();
        this.snapshot = snapshot(level, village, site);
        this.rights = RoomRights.of(viewer, village, ClaimLock.Act.MANAGE);
    }

    public DigSiteRoomMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        super(DynamicVillages.DIG_SITE_ROOM_MENU.get(), id);
        this.village = null;
        this.site = null;
        this.mayor = null;
        this.viewer = inventory.player;
        this.frameId = buffer.readUUID();
        this.framePos = buffer.readBlockPos();
        this.snapshot = readSnapshot(buffer);
        this.rights = RoomRights.read(buffer);
        this.mayorId = buffer.readVarInt();
    }

    public void writeOpeningData(RegistryFriendlyByteBuf buffer) {
        buffer.writeUUID(frameId);
        buffer.writeBlockPos(framePos);
        writeSnapshot(buffer, snapshot);
        rights.write(buffer);
        buffer.writeVarInt(mayorId);
    }

    // =========================================================================
    // Snapshot
    // =========================================================================

    /** The site as the server sees it now. */
    public static Snapshot snapshot(ServerLevel level, VillageManager village, DigSiteBuilding site) {
        long now = level.getGameTime();
        long day = DigSites.today(level);
        DigSiteBook book = village.digSiteBook();
        UUID id = site.getItemFrameId();
        int rimGround = site.rimY() - 1;
        BlockPos gate = site.getDoorPos();
        // A pit over a chunk border can be half loaded when the Mayor is far away: its depths would be wrong.
        boolean loaded = level.isLoaded(gate);
        for (long column : site.pitCells()) {
            loaded = loaded && level.isLoaded(gate.offset(Columns.x(column) - gate.getX(), 0, Columns.z(column) - gate.getZ()));
        }

        List<Cell> pit = new ArrayList<>();
        List<Cell> rim = new ArrayList<>();
        List<Cell> other = new ArrayList<>();
        List<Worker> workers = new ArrayList<>();
        boolean dugOut = false;
        if (loaded) {
            DigWorld grid = new DigWorld(level);
            for (long column : site.pitCells()) {
                int x = Columns.x(column), z = Columns.z(column);
                int top = DigOrder.topBlock(grid, x, z, rimGround, site.digLimitY() - 1);
                int depth = top == Integer.MIN_VALUE ? site.rimY() - site.digLimitY() : rimGround - top;
                pit.add(new Cell(x, z, Math.max(1, depth)));
            }
            for (long column : site.rimColumns()) rim.add(new Cell(Columns.x(column), Columns.z(column), 0));
            for (Map.Entry<Long, Integer> entry : ringHoles(site).entrySet()) {
                other.add(new Cell(Columns.x(entry.getKey()), Columns.z(entry.getKey()), entry.getValue()));
            }
            for (VillagerModel model : village.getVillagers()) {
                NpcEntity npc = model.puppet();
                if (npc == null || !npc.isAlive() || npc.isRemoved()) continue;
                Profession profession = npc.getProfession();
                if (profession != Profession.RELIC_HUNTER && profession != Profession.DRUID) continue;
                long column = Columns.key(npc.getBlockX(), npc.getBlockZ());
                if (site.groundY(column) == null || npc.getY() > site.rimY() + 2) continue;
                workers.add(new Worker(npc.getBlockX(), npc.getBlockY(), npc.getBlockZ(),
                        VillageManager.displayName(model), profession == Profession.DRUID, npc.getId()));
            }
            dugOut = RelicHunterActivity.dugOut(level, village, site);
        }

        return new Snapshot(site.isValid(), loaded, gate.getX(), gate.getZ(), site.rimY(), site.ladderX(), site.ladderZ(),
                List.copyOf(pit), List.copyOf(rim), List.copyOf(other), List.copyOf(workers),
                DigSites.huntersAt(site, now), site.hunterSlots(), DigSites.druidHere(site, now), dugOut,
                site.hasWorkshop(), site.hasGrindstone(), book.depth(id), com.alex.test.village.villagers.relichunter.RelicHunterBalance.DIG_LIMIT,
                rimGround - site.digLineY(), day,
                counts(book.today(id, day)), counts(book.yesterday(id, day)), book.rare(id),
                List.copyOf(RelicFinds.collected(book)),
                com.alex.test.village.golem.GolemBook.get(level.getServer()).ancientPieces(village.getVillageId()));
    }

    /** Holes in the ring that are not the pit, with their depth as of the last scan. */
    private static Map<Long, Integer> ringHoles(DigSiteBuilding site) {
        Map<Long, Integer> holes = new java.util.LinkedHashMap<>();
        int rimGround = site.rimY() - 1;
        for (long column : site.holeCells()) {
            if (site.pitCells().contains(column)) continue;
            Integer ground = site.groundY(column);
            if (ground != null) holes.put(column, Math.max(1, rimGround - ground));
        }
        return holes;
    }

    private static List<Count> counts(Map<String, Integer> counts) {
        List<Count> list = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : DigSiteBook.mostFirst(counts)) {
            list.add(new Count(entry.getKey(), entry.getValue()));
        }
        return List.copyOf(list);
    }

    private static void writeCells(FriendlyByteBuf buffer, List<Cell> cells) {
        buffer.writeCollection(cells, (buf, cell) -> {
            buf.writeVarInt(cell.x());
            buf.writeVarInt(cell.z());
            buf.writeVarInt(cell.depth());
        });
    }

    private static List<Cell> readCells(FriendlyByteBuf buffer) {
        return buffer.readList(buf -> new Cell(buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));
    }

    private static void writeCounts(FriendlyByteBuf buffer, List<Count> counts) {
        buffer.writeCollection(counts, (buf, count) -> {
            buf.writeUtf(count.item(), 128);
            buf.writeVarInt(count.count());
        });
    }

    private static List<Count> readCounts(FriendlyByteBuf buffer) {
        return buffer.readList(buf -> new Count(buf.readUtf(128), buf.readVarInt()));
    }

    public static void writeSnapshot(FriendlyByteBuf buffer, Snapshot snapshot) {
        buffer.writeBoolean(snapshot.valid());
        buffer.writeBoolean(snapshot.loaded());
        buffer.writeVarInt(snapshot.gateX());
        buffer.writeVarInt(snapshot.gateZ());
        buffer.writeVarInt(snapshot.rimY());
        buffer.writeVarInt(snapshot.ladderX());
        buffer.writeVarInt(snapshot.ladderZ());
        writeCells(buffer, snapshot.pit());
        writeCells(buffer, snapshot.rim());
        writeCells(buffer, snapshot.otherHoles());
        buffer.writeCollection(snapshot.workers(), (buf, worker) -> {
            buf.writeVarInt(worker.x());
            buf.writeVarInt(worker.y());
            buf.writeVarInt(worker.z());
            buf.writeUtf(worker.name(), 64);
            buf.writeBoolean(worker.druid());
            buf.writeVarInt(worker.entityId());
        });
        buffer.writeVarInt(snapshot.hunters());
        buffer.writeVarInt(snapshot.places());
        buffer.writeBoolean(snapshot.druidHere());
        buffer.writeBoolean(snapshot.dugOut());
        buffer.writeBoolean(snapshot.workshop());
        buffer.writeBoolean(snapshot.grindstone());
        buffer.writeVarInt(snapshot.depthLimit());
        buffer.writeVarInt(snapshot.fullLimit());
        buffer.writeVarInt(snapshot.digLine());
        buffer.writeVarLong(snapshot.day());
        writeCounts(buffer, snapshot.today());
        writeCounts(buffer, snapshot.yesterday());
        buffer.writeCollection(snapshot.rare(), (buf, rare) -> {
            buf.writeVarLong(rare.day());
            buf.writeUtf(rare.item(), 128);
            buf.writeUtf(rare.who(), 64);
        });
        buffer.writeCollection(snapshot.collection(), (buf, first) -> {
            buf.writeUtf(first.item(), 128);
            buf.writeVarLong(first.day());
            buf.writeUtf(first.who(), 64);
            buf.writeVarInt(first.count());
        });
        buffer.writeVarInt(snapshot.golemPieces());
    }

    public static Snapshot readSnapshot(FriendlyByteBuf buffer) {
        boolean valid = buffer.readBoolean();
        boolean loaded = buffer.readBoolean();
        int gateX = buffer.readVarInt(), gateZ = buffer.readVarInt();
        int rimY = buffer.readVarInt();
        int ladderX = buffer.readVarInt(), ladderZ = buffer.readVarInt();
        List<Cell> pit = readCells(buffer);
        List<Cell> rim = readCells(buffer);
        List<Cell> other = readCells(buffer);
        List<Worker> workers = buffer.readList(buf -> new Worker(buf.readVarInt(), buf.readVarInt(),
                buf.readVarInt(), buf.readUtf(64), buf.readBoolean(), buf.readVarInt()));
        int hunters = buffer.readVarInt();
        int places = buffer.readVarInt();
        boolean druidHere = buffer.readBoolean();
        boolean dugOut = buffer.readBoolean();
        boolean workshop = buffer.readBoolean();
        boolean grindstone = buffer.readBoolean();
        int depthLimit = buffer.readVarInt();
        int fullLimit = buffer.readVarInt();
        int digLine = buffer.readVarInt();
        long day = buffer.readVarLong();
        List<Count> today = readCounts(buffer);
        List<Count> yesterday = readCounts(buffer);
        List<DigSiteBook.Rare> rare = buffer.readList(buf -> new DigSiteBook.Rare(buf.readVarLong(),
                buf.readUtf(128), buf.readUtf(64)));
        List<DigSiteBook.First> collection = buffer.readList(buf -> new DigSiteBook.First(buf.readUtf(128),
                buf.readVarLong(), buf.readUtf(64), buf.readVarInt()));
        return new Snapshot(valid, loaded, gateX, gateZ, rimY, ladderX, ladderZ, pit, rim, other, workers,
                hunters, places, druidHere, dugOut, workshop, grindstone, depthLimit, fullLimit, digLine, day,
                today, yesterday, rare, collection, buffer.readVarInt());
    }

    // =========================================================================
    // Access
    // =========================================================================

    /** Client: a new snapshot from the server, with an optional refusal to show. */
    public void applySnapshot(Snapshot next, String refusal) {
        snapshot = next;
        message = refusal;
        version++;
    }

    /** Client: the depth just clicked, shown at once; the server's snapshot follows. */
    public void showDepthLimit(int depth) {
        snapshot = snapshot.withDepthLimit(depth);
        message = "";
    }

    public Snapshot snapshot() { return snapshot; }
    @Override public UUID frameId() { return frameId; }
    /** The entrance, at the height of feet on the rim. */
    @Override public BlockPos doorPos() { return new BlockPos(snapshot.gateX(), snapshot.rimY(), snapshot.gateZ()); }
    public BlockPos framePos() { return framePos; }
    public String message() { return message; }
    public RoomRights rights() { return rights; }
    @Override public int version() { return version; }
    /** The Mayor's entity id when opened from its Buildings list, else -1. */
    @Override public int mayorId() { return mayorId; }
    @Nullable public VillageManager serverVillage() { return village; }
    @Nullable public DigSiteBuilding serverSite() { return site; }

    @Override public void broadcastChanges() {
        super.broadcastChanges();
        if (!(viewer instanceof ServerPlayer player) || village == null || site == null
                || !stillValid(player) || player.serverLevel().getGameTime() < nextRefresh) return;
        nextRefresh = player.serverLevel().getGameTime() + 20;
        Snapshot next = snapshot(player.serverLevel(), village, site);
        if (next.equals(snapshot)) return;
        snapshot = next;
        PacketDistributor.sendToPlayer(player, new DigSiteRoomPayloads.Sync(frameId, next, message));
    }

    @Override public boolean stillValid(Player player) {
        if (site == null) return true;
        if (village == null || village.getLevel() != player.level() || !village.getBuildings().contains(site)) return false;
        // Opened from the Mayor: the player stands at the Mayor, not at the pit.
        if (mayor != null) return mayor.isAlive() && player.distanceToSqr(mayor) < 64.0;
        return player.distanceToSqr(framePos.getX() + 0.5, framePos.getY() + 0.5, framePos.getZ() + 0.5) < 1024.0;
    }

    /** The Mayor that opened it keeps facing the player while the window is open. */
    @Override public boolean isForNpc(NpcEntity npc) {
        return mayor != null && mayor == npc;
    }

    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
}
