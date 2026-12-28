package com.alex.test.ui;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.network.LibraryRoomPayloads;
import com.alex.test.village.VillageManager;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.building.LibraryBuilding;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport.Book;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport.Doing;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport.Enchanter;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport.Outlook;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport.People;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport.Problem;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport.Purpose;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport.Reader;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport.Room;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport.Table;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport.Waiting;
import com.alex.test.village.villagers.enchanter.LibraryRoomReport.Why;
import com.alex.test.village.villagers.enchanter.LibraryTips;
import com.alex.test.village.villagers.enchanter.behavior.EnchanterActivity.Supplies;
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
import java.util.Objects;
import java.util.UUID;

/**
 * One Library, looked at from its token or through the Mayor (12-28): its room, its enchanters and readers, the books
 * being written and to come, and what would help. Nothing can be changed here.
 *
 * <p>The snapshot is sent when the window opens and again when the server sees it change while the window is open: the
 * people every second, the room and the storage every {@link #ROOM_REFRESH_TICKS}.
 */
public final class LibraryRoomMenu extends AbstractContainerMenu implements NpcUiMenu, WorkRoomMenu {

    private static final int PEOPLE_REFRESH_TICKS = 20;
    private static final int ROOM_REFRESH_TICKS = 100;

    /** Everything the window shows. */
    public record Snapshot(Room room, People people, List<Problem> problems, Outlook outlook) {}

    @Nullable private final VillageManager village;
    @Nullable private final LibraryBuilding library;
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

    public LibraryRoomMenu(int id, Inventory inventory, VillageManager village, LibraryBuilding library, Snapshot snapshot,
                           @Nullable MayorEntity mayor) {
        super(DynamicVillages.LIBRARY_ROOM_MENU.get(), id);
        this.village = village;
        this.library = library;
        this.viewer = inventory.player;
        this.frameId = library.getItemFrameId();
        this.doorPos = library.getDoorPos();
        this.mayor = mayor;
        this.mayorId = mayor == null ? -1 : mayor.getId();
        this.snapshot = snapshot;
        this.nextRefresh = village.getLevel().getGameTime() + PEOPLE_REFRESH_TICKS;
        // The click itself has the room looked over again: its result is shown at the first refresh.
        this.nextRoom = nextRefresh;
    }

    public LibraryRoomMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        super(DynamicVillages.LIBRARY_ROOM_MENU.get(), id);
        this.village = null;
        this.library = null;
        this.mayor = null;
        this.viewer = inventory.player;
        this.frameId = buffer.readUUID();
        this.doorPos = buffer.readBlockPos();
        this.snapshot = readSnapshot(buffer);
        this.mayorId = buffer.readVarInt();
    }

    public static void writeOpeningData(RegistryFriendlyByteBuf buffer, LibraryBuilding library, Snapshot snapshot,
                                        @Nullable MayorEntity mayor) {
        buffer.writeUUID(library.getItemFrameId());
        buffer.writeBlockPos(library.getDoorPos());
        writeSnapshot(buffer, snapshot);
        buffer.writeVarInt(mayor == null ? -1 : mayor.getId());
    }

    // =========================================================================
    // Snapshot
    // =========================================================================

    /** Server: the library as it is now. */
    public static Snapshot look(VillageManager village, LibraryBuilding library) {
        Room room = LibraryRoomReport.room(village, village.getLevel(), library);
        return look(village, library, room, LibraryRoomReport.outlook(village, village.getLevel(), library, room));
    }

    private static Snapshot look(VillageManager village, LibraryBuilding library, Room room, Outlook outlook) {
        People people = LibraryRoomReport.people(village, village.getLevel(), library);
        return new Snapshot(room, people, LibraryRoomReport.problems(village, library, room, people, village.getLevel()), outlook);
    }

    public static void writeSnapshot(FriendlyByteBuf buffer, Snapshot snapshot) {
        Room room = snapshot.room();
        buffer.writeBoolean(room.loaded());
        writeCells(buffer, room.floor());
        buffer.writeCollection(room.tables(), (buf, table) -> {
            buf.writeBlockPos(table.pos());
            writeCell(buf, table.stand());
        });
        writeCells(buffer, room.shelves());
        writeCells(buffer, room.others());
        writeCells(buffer, room.chairs());
        writeCells(buffer, room.spots());
        writeCells(buffer, room.blocked());
        writePeople(buffer, snapshot.people());
        buffer.writeCollection(snapshot.problems(), FriendlyByteBuf::writeEnum);
        writeOutlook(buffer, snapshot.outlook());
    }

    private static void writePeople(FriendlyByteBuf buffer, People people) {
        buffer.writeCollection(people.enchanters(), (buf, one) -> {
            buf.writeInt(one.entityId());
            buf.writeUtf(one.name());
            buf.writeVarInt(one.level());
            buf.writeBoolean(one.inside());
            buf.writeBoolean(one.elsewhere());
            buf.writeEnum(one.doing());
            buf.writeEnum(one.reason());
            buf.writeBoolean(one.book() != null);
            if (one.book() != null) writeBook(buf, one.book());
            buf.writeVarInt(one.written());
            buf.writeVarInt(one.left());
            buf.writeVarInt(one.day());
            writeCell(buf, one.table());
            writeCell(buf, one.place());
        });
        buffer.writeCollection(people.readers(), (buf, reader) -> {
            buf.writeInt(reader.entityId());
            buf.writeUtf(reader.name());
            buf.writeBoolean(reader.inside());
            buf.writeBoolean(reader.mage());
            writeCell(buf, reader.place());
        });
        buffer.writeVarInt(people.unseen());
    }

    private static void writeOutlook(FriendlyByteBuf buffer, Outlook outlook) {
        buffer.writeBoolean(outlook.counted());
        buffer.writeInt(outlook.planner());
        buffer.writeCollection(outlook.next(), LibraryRoomMenu::writeBook);
        buffer.writeCollection(outlook.waiting(), (buf, waiting) -> {
            writeBook(buf, waiting.book());
            buf.writeEnum(waiting.why());
            buf.writeVarInt(waiting.need());
        });
        Supplies has = outlook.supplies();
        buffer.writeBoolean(has != null);
        if (has != null) {
            buffer.writeVarInt(has.stored());
            buffer.writeVarInt(has.lapis());
            buffer.writeVarInt(has.reserve());
            buffer.writeVarInt(has.books());
            buffer.writeBoolean(has.binds());
        }
        buffer.writeCollection(outlook.tips(), (buf, tip) -> {
            buf.writeEnum(tip.kind());
            buf.writeVarInt(tip.count());
            buf.writeVarInt(tip.level());
        });
    }

    private static void writeBook(FriendlyByteBuf buffer, Book book) {
        buffer.writeUtf(book.kind());
        buffer.writeVarInt(book.level());
        buffer.writeVarInt(book.count());
        buffer.writeEnum(book.purpose());
        buffer.writeUtf(book.who());
        buffer.writeUtf(book.tool());
    }

    public static Snapshot readSnapshot(FriendlyByteBuf buffer) {
        // Arguments are read in the order they are written: Java evaluates them left to right.
        Room room = new Room(buffer.readBoolean(), readCells(buffer),
                buffer.readList(buf -> new Table(buf.readBlockPos(), readCell(buf))),
                readCells(buffer), readCells(buffer), readCells(buffer), readCells(buffer), readCells(buffer));
        return new Snapshot(room, readPeople(buffer), buffer.readList(buf -> buf.readEnum(Problem.class)), readOutlook(buffer));
    }

    private static People readPeople(FriendlyByteBuf buffer) {
        return new People(
                buffer.readList(buf -> new Enchanter(buf.readInt(), buf.readUtf(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(),
                        buf.readEnum(Doing.class), buf.readEnum(WorkReason.class), buf.readBoolean() ? readBook(buf) : null,
                        buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), readCell(buf), readCell(buf))),
                buffer.readList(buf -> new Reader(buf.readInt(), buf.readUtf(), buf.readBoolean(), buf.readBoolean(), readCell(buf))),
                buffer.readVarInt());
    }

    private static Outlook readOutlook(FriendlyByteBuf buffer) {
        return new Outlook(buffer.readBoolean(), buffer.readInt(), buffer.readList(LibraryRoomMenu::readBook),
                buffer.readList(buf -> new Waiting(readBook(buf), buf.readEnum(Why.class), buf.readVarInt())),
                buffer.readBoolean() ? new Supplies(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
                        buffer.readVarInt(), buffer.readBoolean()) : null,
                buffer.readList(buf -> new LibraryTips.Tip(buf.readEnum(LibraryTips.Kind.class), buf.readVarInt(), buf.readVarInt())));
    }

    private static Book readBook(FriendlyByteBuf buffer) {
        return new Book(buffer.readUtf(), buffer.readVarInt(), buffer.readVarInt(), buffer.readEnum(Purpose.class),
                buffer.readUtf(), buffer.readUtf());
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
        if (!(viewer instanceof ServerPlayer player) || village == null || library == null || !stillValid(player)) return;
        long now = player.serverLevel().getGameTime();
        if (now < nextRefresh) return;
        nextRefresh = now + PEOPLE_REFRESH_TICKS;
        Snapshot next;
        if (now >= nextRoom) {
            nextRoom = now + ROOM_REFRESH_TICKS;
            next = look(village, library);
        } else {
            next = look(village, library, snapshot.room(), snapshot.outlook());
            // It began or finished a book: that one would hang there twice, or not at all, until the next count.
            if (!Objects.equals(LibraryRoomReport.bookNow(next.people(), next.outlook()),
                    LibraryRoomReport.bookNow(snapshot.people(), snapshot.outlook()))) {
                next = look(village, library, snapshot.room(),
                        LibraryRoomReport.outlook(village, village.getLevel(), library, snapshot.room()));
            }
        }
        if (next.equals(snapshot)) return;
        snapshot = next;
        PacketDistributor.sendToPlayer(player, new LibraryRoomPayloads.Sync(frameId, next));
    }

    @Override public boolean stillValid(Player player) {
        if (library == null) return true;
        if (village == null || village.getLevel() != player.level() || !village.getBuildings().contains(library)) return false;
        // Opened from the Mayor: the player stands at the Mayor, not at the Library.
        if (mayor != null) return mayor.isAlive() && player.distanceToSqr(mayor) < 64.0;
        return player.distanceToSqr(doorPos.getX() + 0.5, doorPos.getY() + 0.5, doorPos.getZ() + 0.5) < 1024.0;
    }

    /** Keeps the Mayor attentive while the player looks at the Library through it. */
    @Override public boolean isForNpc(NpcEntity npc) { return mayor != null && mayor == npc; }

    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
}
