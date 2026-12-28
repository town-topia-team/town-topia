package com.alex.test.ui;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.network.ForgeRoomPayloads;
import com.alex.test.village.VillageManager;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.building.ForgeBuilding;
import com.alex.test.village.villagers.blacksmith.ForgeOrder.Thing;
import com.alex.test.village.villagers.blacksmith.ForgeRoomReport;
import com.alex.test.village.villagers.blacksmith.ForgeRoomReport.Outlook;
import com.alex.test.village.villagers.blacksmith.ForgeRoomReport.Problem;
import com.alex.test.village.villagers.blacksmith.ForgeTips;
import com.alex.test.village.villagers.blacksmith.behavior.BlacksmithActivity.Making;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/**
 * One Forge, looked at from its token or through the Mayor (12-27): its room, its smiths, what would help them and
 * what gear everybody has. Nothing can be changed here.
 *
 * <p>The snapshot is sent when the window opens and again when the server sees it change while the window is open: the
 * smiths every second, the room, the gear and the tips every {@link #ROOM_REFRESH_TICKS}, as those read the storage.
 */
public final class ForgeRoomMenu extends AbstractContainerMenu implements NpcUiMenu, WorkRoomMenu {

    private static final int SMITHS_REFRESH_TICKS = 20;
    private static final int ROOM_REFRESH_TICKS = 100;

    /** Everything the window shows. */
    public record Snapshot(ForgeRoomReport.Room room, List<ForgeRoomReport.Use> uses, ForgeRoomReport.Staff staff,
                           List<Problem> problems, Outlook outlook) {}

    @Nullable private final VillageManager village;
    @Nullable private final ForgeBuilding forge;
    private final Player viewer;
    private final UUID frameId;
    private final BlockPos doorPos;
    /** The Mayor that opened this window from its building overview; null when opened from the token. */
    @Nullable private final MayorEntity mayor;
    /** Entity id of that Mayor on both sides, or -1. */
    private final int mayorId;
    private Snapshot snapshot;
    /** Bumped whenever a new snapshot arrives, so the screen knows to redraw its model. */
    private int version;
    private long nextRefresh, nextRoom;

    public ForgeRoomMenu(int id, Inventory inventory, VillageManager village, ForgeBuilding forge, Snapshot snapshot,
                         @Nullable MayorEntity mayor) {
        super(DynamicVillages.FORGE_ROOM_MENU.get(), id);
        this.village = village;
        this.forge = forge;
        this.viewer = inventory.player;
        this.frameId = forge.getItemFrameId();
        this.doorPos = forge.getDoorPos();
        this.mayor = mayor;
        this.mayorId = mayor == null ? -1 : mayor.getId();
        this.snapshot = snapshot;
        this.nextRefresh = village.getLevel().getGameTime() + SMITHS_REFRESH_TICKS;
        // The click itself has the room looked over again: its result is shown at the first refresh.
        this.nextRoom = nextRefresh;
    }

    public ForgeRoomMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        super(DynamicVillages.FORGE_ROOM_MENU.get(), id);
        this.village = null;
        this.forge = null;
        this.mayor = null;
        this.viewer = inventory.player;
        this.frameId = buffer.readUUID();
        this.doorPos = buffer.readBlockPos();
        this.snapshot = readSnapshot(buffer);
        this.mayorId = buffer.readVarInt();
    }

    public static void writeOpeningData(RegistryFriendlyByteBuf buffer, ForgeBuilding forge, Snapshot snapshot,
                                        @Nullable MayorEntity mayor) {
        buffer.writeUUID(forge.getItemFrameId());
        buffer.writeBlockPos(forge.getDoorPos());
        writeSnapshot(buffer, snapshot);
        buffer.writeVarInt(mayor == null ? -1 : mayor.getId());
    }

    // =========================================================================
    // Snapshot
    // =========================================================================

    /** Server: the forge as it is now, room, gear and all. */
    public static Snapshot look(VillageManager village, ForgeBuilding forge) {
        ServerLevel level = village.getLevel();
        return look(village, forge, ForgeRoomReport.room(village, level, forge), ForgeRoomReport.outlook(village, level));
    }

    private static Snapshot look(VillageManager village, ForgeBuilding forge, ForgeRoomReport.Room room, Outlook outlook) {
        ForgeRoomReport.Staff staff = ForgeRoomReport.staff(village, forge);
        return new Snapshot(room, ForgeRoomReport.uses(village, room), staff,
                ForgeRoomReport.problems(village, forge, room, staff), outlook);
    }

    public static void writeSnapshot(FriendlyByteBuf buffer, Snapshot snapshot) {
        ForgeRoomReport.Room room = snapshot.room();
        buffer.writeBoolean(room.loaded());
        writeCells(buffer, room.floor());
        buffer.writeCollection(room.stations(), (buf, station) -> {
            buf.writeBlockPos(station.pos());
            buf.writeEnum(station.kind());
            buf.writeBoolean(station.stand() != null);
            if (station.stand() != null) buf.writeBlockPos(station.stand());
        });
        writeCells(buffer, room.blocked());
        buffer.writeCollection(snapshot.uses(), (buf, use) -> {
            buf.writeBlockPos(use.station());
            buf.writeUtf(use.name());
            buf.writeVarInt(use.entityId());
        });
        ForgeRoomReport.Staff staff = snapshot.staff();
        buffer.writeCollection(staff.smiths(), (buf, smith) -> {
            buf.writeVarInt(smith.entityId());
            buf.writeUtf(smith.name());
            buf.writeVarInt(smith.level());
            buf.writeBoolean(smith.inside());
            buf.writeEnum(smith.doing());
            buf.writeEnum(smith.reason());
            writeOptional(buf, smith.needed());
            writeList(buf, smith.list());
        });
        buffer.writeVarInt(staff.unseen());
        buffer.writeVarInt(staff.forges());
        buffer.writeCollection(snapshot.problems(), FriendlyByteBuf::writeEnum);
        writeOutlook(buffer, snapshot.outlook());
    }

    private static void writeOutlook(FriendlyByteBuf buffer, Outlook outlook) {
        buffer.writeBoolean(outlook.counted());
        writeList(buffer, outlook.next());
        writeOptional(buffer, outlook.saving());
        buffer.writeVarInt(outlook.iron());
        buffer.writeVarInt(outlook.needed());
        buffer.writeCollection(outlook.tips(), (buf, tip) -> {
            buf.writeEnum(tip.kind());
            buf.writeVarInt(tip.pieces());
        });
        buffer.writeCollection(outlook.people(), (buf, person) -> {
            buf.writeUtf(person.name());
            buf.writeEnum(person.job());
            buf.writeCollection(person.gear(), (pieces, piece) -> {
                pieces.writeEnum(piece.thing());
                writeOptional(pieces, piece.has());
                pieces.writeVarInt(piece.left());
                pieces.writeBoolean(piece.enchanted());
                pieces.writeEnum(piece.state());
                pieces.writeBoolean(piece.mended());
            });
        });
        buffer.writeCollection(outlook.jobs(), FriendlyByteBuf::writeEnum);
    }

    public static Snapshot readSnapshot(FriendlyByteBuf buffer) {
        // Arguments are read in the order they are written: Java evaluates them left to right.
        ForgeRoomReport.Room room = new ForgeRoomReport.Room(buffer.readBoolean(), readCells(buffer),
                buffer.readList(buf -> new ForgeRoomReport.Station(buf.readBlockPos(),
                        buf.readEnum(ForgeRoomReport.Kind.class), buf.readBoolean() ? buf.readBlockPos() : null)),
                readCells(buffer));
        List<ForgeRoomReport.Use> uses = buffer.readList(buf ->
                new ForgeRoomReport.Use(buf.readBlockPos(), buf.readUtf(), buf.readVarInt()));
        List<ForgeRoomReport.Smith> smiths = buffer.readList(buf -> new ForgeRoomReport.Smith(buf.readVarInt(),
                buf.readUtf(), buf.readVarInt(), buf.readBoolean(), buf.readEnum(ForgeRoomReport.Doing.class),
                buf.readEnum(WorkReason.class), readOptional(buf), readList(buf)));
        ForgeRoomReport.Staff staff = new ForgeRoomReport.Staff(smiths, buffer.readVarInt(), buffer.readVarInt());
        return new Snapshot(room, uses, staff, buffer.readList(buf -> buf.readEnum(Problem.class)), readOutlook(buffer));
    }

    private static Outlook readOutlook(FriendlyByteBuf buffer) {
        return new Outlook(buffer.readBoolean(), readList(buffer), readOptional(buffer), buffer.readVarInt(), buffer.readVarInt(),
                buffer.readList(buf -> new ForgeTips.Tip(buf.readEnum(ForgeTips.Kind.class), buf.readVarInt())),
                buffer.readList(buf -> new ForgeRoomReport.Person(buf.readUtf(), buf.readEnum(Profession.class),
                        buf.readList(pieces -> new ForgeRoomReport.Piece(pieces.readEnum(Thing.class), readOptional(pieces),
                                pieces.readVarInt(), pieces.readBoolean(), pieces.readEnum(ForgeRoomReport.State.class), pieces.readBoolean())))),
                buffer.readCollection(HashSet::new, buf -> buf.readEnum(Profession.class)));
    }

    private static void writeList(FriendlyByteBuf buffer, List<Making> list) {
        buffer.writeCollection(list, (buf, making) -> {
            buf.writeVarInt(Item.getId(making.item()));
            buf.writeVarInt(making.count());
            buf.writeBoolean(making.ordered());
            buf.writeBoolean(making.melting());
        });
    }

    private static List<Making> readList(FriendlyByteBuf buffer) {
        return buffer.readList(buf -> new Making(Item.byId(buf.readVarInt()), buf.readVarInt(), buf.readBoolean(), buf.readBoolean()));
    }

    private static void writeOptional(FriendlyByteBuf buffer, @Nullable Item item) {
        buffer.writeBoolean(item != null);
        if (item != null) buffer.writeVarInt(Item.getId(item));
    }

    @Nullable private static Item readOptional(FriendlyByteBuf buffer) {
        return buffer.readBoolean() ? Item.byId(buffer.readVarInt()) : null;
    }

    private static void writeCells(FriendlyByteBuf buffer, List<BlockPos> cells) {
        buffer.writeCollection(cells, (buf, pos) -> buf.writeBlockPos(pos));
    }

    private static List<BlockPos> readCells(FriendlyByteBuf buffer) {
        return buffer.readList(buf -> buf.readBlockPos());
    }

    /** Client: a new snapshot from the server. */
    public void applySnapshot(Snapshot next) {
        snapshot = next;
        version++;
    }

    @Override public UUID frameId() { return frameId; }
    @Override public BlockPos doorPos() { return doorPos; }
    public Snapshot snapshot() { return snapshot; }
    @Override public int version() { return version; }
    @Override public int mayorId() { return mayorId; }

    @Override public void broadcastChanges() {
        super.broadcastChanges();
        if (!(viewer instanceof ServerPlayer player) || village == null || forge == null || !stillValid(player)) return;
        long now = player.serverLevel().getGameTime();
        if (now < nextRefresh) return;
        nextRefresh = now + SMITHS_REFRESH_TICKS;
        Snapshot next;
        if (now >= nextRoom) {
            nextRoom = now + ROOM_REFRESH_TICKS;
            next = look(village, forge);
        } else {
            next = look(village, forge, snapshot.room(), snapshot.outlook());
        }
        if (next.equals(snapshot)) return;
        snapshot = next;
        PacketDistributor.sendToPlayer(player, new ForgeRoomPayloads.Sync(frameId, next));
    }

    @Override public boolean stillValid(Player player) {
        if (forge == null) return true;
        if (village == null || village.getLevel() != player.level() || !village.getBuildings().contains(forge)) return false;
        // Opened from the Mayor: the player stands at the Mayor, not at the Forge.
        if (mayor != null) return mayor.isAlive() && player.distanceToSqr(mayor) < 64.0;
        return player.distanceToSqr(doorPos.getX() + 0.5, doorPos.getY() + 0.5, doorPos.getZ() + 0.5) < 1024.0;
    }

    /** Keeps the Mayor attentive while the player looks at the Forge through it. */
    @Override public boolean isForNpc(NpcEntity npc) { return mayor != null && mayor == npc; }

    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
}
