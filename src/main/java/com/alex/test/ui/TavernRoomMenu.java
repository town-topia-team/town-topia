package com.alex.test.ui;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.network.TavernRoomPayloads;
import com.alex.test.village.VillageManager;
import com.alex.test.village.brain.TavernRoomReport;
import com.alex.test.village.building.TavernBuilding;
import com.alex.test.village.claims.ClaimLock;
import com.alex.test.village.claims.RoomRights;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * One Tavern, looked at from its token or through the Mayor (12-21): its room, what is in it for the evening, who comes
 * tonight and who is there. Only the stage can be changed here: which note block or jukebox the band plays round.
 *
 * <p>The snapshot is sent when the window opens and again when the server sees it change while the window is open: who is
 * there every second, the room itself every {@link #ROOM_REFRESH_TICKS}, as counting it reads its blocks.
 */
public final class TavernRoomMenu extends AbstractContainerMenu implements NpcUiMenu, WorkRoomMenu {

    private static final int PEOPLE_REFRESH_TICKS = 20;
    private static final int ROOM_REFRESH_TICKS = 100;

    /** Why the tavern is not used now: its room is gone or open, or there is no way to it. */
    public enum Trouble { NONE, ROOM, WAY }

    /** Everything the window shows; {@code bards} is -1 when they are too far away to count; {@code beds}: the taken ones. */
    public record Snapshot(Trouble trouble, TavernRoomReport.Room room, int bards, List<TavernRoomReport.Person> people,
                           TavernRoomReport.Tonight tonight, List<TavernRoomReport.BedGuest> beds) {}

    @Nullable private final VillageManager village;
    @Nullable private final TavernBuilding tavern;
    private final Player viewer;
    private final UUID frameId;
    private final BlockPos doorPos;
    /** The Mayor that opened this window from its building overview; null when opened from the token. */
    @Nullable private final MayorEntity mayor;
    /** Entity id of that Mayor on both sides, or -1. */
    private final int mayorId;
    /** Whether this player may pick the stage; on the server every pick asks again ({@link #serverMayChange}). */
    private final RoomRights rights;
    private Snapshot snapshot;
    /** Bumped whenever a new snapshot arrives, so the screen knows to redraw its model. */
    private int version;
    private long nextRefresh, nextRoom;

    public TavernRoomMenu(int id, Inventory inventory, VillageManager village, TavernBuilding tavern, Snapshot snapshot,
                          @Nullable MayorEntity mayor) {
        super(DynamicVillages.TAVERN_ROOM_MENU.get(), id);
        this.village = village;
        this.tavern = tavern;
        this.viewer = inventory.player;
        this.frameId = tavern.getItemFrameId();
        this.doorPos = tavern.getDoorPos();
        this.mayor = mayor;
        this.mayorId = mayor == null ? -1 : mayor.getId();
        this.rights = RoomRights.ALL;
        this.snapshot = snapshot;
        long now = village.getLevel().getGameTime();
        this.nextRefresh = now + PEOPLE_REFRESH_TICKS;
        // The click itself has the room looked over again: its result is shown at the first refresh.
        this.nextRoom = nextRefresh;
    }

    public TavernRoomMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        super(DynamicVillages.TAVERN_ROOM_MENU.get(), id);
        this.village = null;
        this.tavern = null;
        this.mayor = null;
        this.viewer = inventory.player;
        this.frameId = buffer.readUUID();
        this.doorPos = buffer.readBlockPos();
        this.snapshot = readSnapshot(buffer);
        this.mayorId = buffer.readVarInt();
        this.rights = RoomRights.read(buffer);
    }

    public static void writeOpeningData(RegistryFriendlyByteBuf buffer, TavernBuilding tavern, Snapshot snapshot,
                                        @Nullable MayorEntity mayor, RoomRights rights) {
        buffer.writeUUID(tavern.getItemFrameId());
        buffer.writeBlockPos(tavern.getDoorPos());
        writeSnapshot(buffer, snapshot);
        buffer.writeVarInt(mayor == null ? -1 : mayor.getId());
        rights.write(buffer);
    }

    // =========================================================================
    // Snapshot
    // =========================================================================

    /** Server: the tavern as it is now, room and all. */
    public static Snapshot look(VillageManager village, TavernBuilding tavern) {
        return look(village, tavern, TavernRoomReport.room(village, village.getLevel(), tavern));
    }

    private static Snapshot look(VillageManager village, TavernBuilding tavern, TavernRoomReport.Room room) {
        List<TavernRoomReport.Person> people = TavernRoomReport.people(village, village.getLevel(), tavern);
        return new Snapshot(troubleOf(tavern), room, TavernRoomReport.bards(village), people,
                TavernRoomReport.tonight(village, village.getLevel(), tavern, people),
                TavernRoomReport.bedGuests(village, village.getLevel(), tavern));
    }

    private static Trouble troubleOf(TavernBuilding tavern) {
        if (tavern.isValid()) return Trouble.NONE;
        return tavern.isShapeValid() ? Trouble.WAY : Trouble.ROOM;
    }

    public static void writeSnapshot(FriendlyByteBuf buffer, Snapshot snapshot) {
        buffer.writeEnum(snapshot.trouble());
        TavernRoomReport.Room room = snapshot.room();
        buffer.writeBoolean(room.loaded());
        writeCells(buffer, room.floor());
        writeCells(buffer, room.stages());
        writeCell(buffer, room.stage());
        writeCell(buffer, room.picked());
        writeCells(buffer, room.band());
        writeCells(buffer, room.chairs());
        writeCells(buffer, room.stuckChairs());
        buffer.writeVarInt(room.outsideChairs());
        writeCells(buffer, room.barTiles());
        buffer.writeVarInt(room.standing());
        writeCells(buffer, room.toastChairs());
        buffer.writeVarInt(room.toastPairs());
        writeCells(buffer, room.wrestleTables());
        buffer.writeVarInt(room.wrestleSpots());
        writeCells(buffer, room.diceBlocks());
        buffer.writeVarInt(room.diceTables());
        writeCells(buffer, room.beds());
        buffer.writeVarInt(room.villagerBeds());
        writeCell(buffer, room.chest());
        buffer.writeVarInt(snapshot.bards() + 1);
        buffer.writeCollection(snapshot.people(), (buf, person) -> {
            buf.writeVarInt(person.entityId());
            buf.writeUtf(person.name());
            buf.writeVarInt(person.job().ordinal());
            buf.writeBoolean(person.villager());
            buf.writeBoolean(person.seated());
        });
        buffer.writeEnum(snapshot.tonight().state());
        writeGuests(buffer, snapshot.tonight().coming());
        writeGuests(buffer, snapshot.tonight().away());
        buffer.writeCollection(snapshot.beds(), (buf, guest) -> {
            buf.writeBlockPos(guest.bed());
            buf.writeBoolean(guest.merchant());
            buf.writeUtf(guest.name());
        });
    }

    public static Snapshot readSnapshot(FriendlyByteBuf buffer) {
        // Arguments are read in the order they are written: Java evaluates them left to right.
        Trouble trouble = buffer.readEnum(Trouble.class);
        TavernRoomReport.Room room = new TavernRoomReport.Room(buffer.readBoolean(), readCells(buffer), readCells(buffer),
                readCell(buffer), readCell(buffer),
                readCells(buffer), readCells(buffer), readCells(buffer), buffer.readVarInt(), readCells(buffer),
                buffer.readVarInt(), readCells(buffer), buffer.readVarInt(), readCells(buffer), buffer.readVarInt(),
                readCells(buffer), buffer.readVarInt(), readCells(buffer), buffer.readVarInt(),
                readCell(buffer));
        int bards = buffer.readVarInt() - 1;
        List<TavernRoomReport.Person> people = buffer.readList(buf -> new TavernRoomReport.Person(buf.readVarInt(),
                buf.readUtf(), Profession.fromNetworkId(buf.readVarInt()), buf.readBoolean(), buf.readBoolean()));
        TavernRoomReport.Tonight tonight = new TavernRoomReport.Tonight(buffer.readEnum(TavernRoomReport.ListState.class),
                readGuests(buffer), readGuests(buffer));
        List<TavernRoomReport.BedGuest> beds = buffer.readList(buf ->
                new TavernRoomReport.BedGuest(buf.readBlockPos(), buf.readBoolean(), buf.readUtf()));
        return new Snapshot(trouble, room, bards, people, tonight, beds);
    }

    private static void writeGuests(FriendlyByteBuf buffer, List<TavernRoomReport.Guest> guests) {
        buffer.writeCollection(guests, (buf, guest) -> {
            buf.writeInt(guest.entityId());
            buf.writeUtf(guest.name());
            buf.writeVarInt(guest.job() == null ? 0 : guest.job().ordinal() + 1);
            buf.writeBoolean(guest.here());
            buf.writeEnum(guest.instead());
        });
    }

    private static List<TavernRoomReport.Guest> readGuests(FriendlyByteBuf buffer) {
        return buffer.readList(buf -> {
            int entityId = buf.readInt();
            String name = buf.readUtf();
            int job = buf.readVarInt();
            return new TavernRoomReport.Guest(entityId, name, job == 0 ? null : Profession.fromNetworkId(job - 1), buf.readBoolean(),
                    buf.readEnum(TavernRoomReport.Instead.class));
        });
    }

    private static void writeCell(FriendlyByteBuf buffer, @Nullable BlockPos cell) {
        buffer.writeBoolean(cell != null);
        if (cell != null) buffer.writeBlockPos(cell);
    }

    @Nullable private static BlockPos readCell(FriendlyByteBuf buffer) {
        return buffer.readBoolean() ? buffer.readBlockPos() : null;
    }

    private static void writeCells(FriendlyByteBuf buffer, List<BlockPos> cells) {
        buffer.writeCollection(cells, (buf, pos) -> buf.writeBlockPos(pos));
    }

    private static List<BlockPos> readCells(FriendlyByteBuf buffer) {
        return buffer.readList(buf -> buf.readBlockPos());
    }

    // =========================================================================
    // Access
    // =========================================================================

    /** Client: a new snapshot from the server. */
    public void applySnapshot(Snapshot next) {
        snapshot = next;
        version++;
    }

    public UUID frameId() { return frameId; }
    public BlockPos doorPos() { return doorPos; }
    public Snapshot snapshot() { return snapshot; }
    public int version() { return version; }
    /** The Mayor to go back to, or -1 when the Tavern's token opened this window. */
    public int mayorId() { return mayorId; }
    /** Village claims: false = this player may only look (the owner's name is in it). */
    public RoomRights rights() { return rights; }

    // =========================================================================
    // The stage
    // =========================================================================

    /** Server: may this player pick the stage? Tells them why not. */
    public boolean serverMayChange(ServerPlayer player) {
        if (village == null || ClaimLock.mayIn(player, village, ClaimLock.Act.MANAGE)) return true;
        ClaimLock.tellManageRefused(player, village);
        return false;
    }

    /** Server: the band plays round this note block or jukebox from its next set on; null = automatic again. */
    public void chooseStage(ServerPlayer player, @Nullable BlockPos instrument) {
        if (village == null || tavern == null) return;
        if (instrument != null && !tavern.getFunctionalBlocks().contains(instrument)) return;
        tavern.chooseStage(instrument);
        village.markPersistentDataDirty();
        DynamicVillages.LOGGER.info("[Tavern] {} at {}: stage {}", player.getName().getString(), doorPos.toShortString(),
                instrument == null ? "automatic" : "picked at " + instrument.toShortString());
        snapshot = look(village, tavern);
        PacketDistributor.sendToPlayer(player, new TavernRoomPayloads.Sync(frameId, snapshot));
    }

    @Override public void broadcastChanges() {
        super.broadcastChanges();
        if (!(viewer instanceof ServerPlayer player) || village == null || tavern == null || !stillValid(player)) return;
        long now = player.serverLevel().getGameTime();
        if (now < nextRefresh) return;
        nextRefresh = now + PEOPLE_REFRESH_TICKS;
        Snapshot next;
        if (now >= nextRoom) {
            nextRoom = now + ROOM_REFRESH_TICKS;
            next = look(village, tavern);
        } else {
            next = look(village, tavern, snapshot.room());
        }
        if (next.equals(snapshot)) return;
        snapshot = next;
        PacketDistributor.sendToPlayer(player, new TavernRoomPayloads.Sync(frameId, next));
    }

    @Override public boolean stillValid(Player player) {
        if (tavern == null) return true;
        if (village == null || village.getLevel() != player.level() || !village.getBuildings().contains(tavern)) return false;
        // Opened from the Mayor: the player stands at the Mayor, not at the Tavern.
        if (mayor != null) return mayor.isAlive() && player.distanceToSqr(mayor) < 64.0;
        return player.distanceToSqr(doorPos.getX() + 0.5, doorPos.getY() + 0.5, doorPos.getZ() + 0.5) < 1024.0;
    }

    /** Keeps the Mayor attentive while the player looks at the Tavern through it. */
    @Override public boolean isForNpc(NpcEntity npc) { return mayor != null && mayor == npc; }

    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
}
