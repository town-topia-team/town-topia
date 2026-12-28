package com.alex.test.ui;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.network.SchoolRoomPayloads;
import com.alex.test.village.VillageManager;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.building.SchoolBuilding;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.teacher.SchoolClasses;
import com.alex.test.village.villagers.teacher.SchoolRoomReport;
import com.alex.test.village.villagers.teacher.SchoolRoomReport.ClassNow;
import com.alex.test.village.villagers.teacher.SchoolRoomReport.Learning;
import com.alex.test.village.villagers.teacher.SchoolRoomReport.Lectern;
import com.alex.test.village.villagers.teacher.SchoolRoomReport.People;
import com.alex.test.village.villagers.teacher.SchoolRoomReport.Problem;
import com.alex.test.village.villagers.teacher.SchoolRoomReport.Pupil;
import com.alex.test.village.villagers.teacher.SchoolRoomReport.Room;
import com.alex.test.village.villagers.teacher.SchoolRoomReport.Teacher;
import com.alex.test.village.villagers.teacher.SchoolRoomReport.Teaching;
import com.alex.test.village.villagers.teacher.SchoolTips;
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
 * One School, looked at from its token or through the Mayor (12-28): its room, its teachers and children, what is
 * taught, and what would help. Nothing can be changed here.
 *
 * <p>The snapshot is sent when the window opens and again when the server sees it change while the window is open: the
 * people every second, the room every {@link #ROOM_REFRESH_TICKS}. The clock is the player's own game's.
 */
public final class SchoolRoomMenu extends AbstractContainerMenu implements NpcUiMenu, WorkRoomMenu {

    private static final int PEOPLE_REFRESH_TICKS = 20;
    private static final int ROOM_REFRESH_TICKS = 100;

    /** Everything the window shows. */
    public record Snapshot(Room room, People people, List<Problem> problems, List<SchoolTips.Tip> ideas) {}

    @Nullable private final VillageManager village;
    @Nullable private final SchoolBuilding school;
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

    public SchoolRoomMenu(int id, Inventory inventory, VillageManager village, SchoolBuilding school, Snapshot snapshot,
                          @Nullable MayorEntity mayor) {
        super(DynamicVillages.SCHOOL_ROOM_MENU.get(), id);
        this.village = village;
        this.school = school;
        this.viewer = inventory.player;
        this.frameId = school.getItemFrameId();
        this.doorPos = school.getDoorPos();
        this.mayor = mayor;
        this.mayorId = mayor == null ? -1 : mayor.getId();
        this.snapshot = snapshot;
        this.nextRefresh = village.getLevel().getGameTime() + PEOPLE_REFRESH_TICKS;
        // The click itself has the room looked over again: its result is shown at the first refresh.
        this.nextRoom = nextRefresh;
    }

    public SchoolRoomMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        super(DynamicVillages.SCHOOL_ROOM_MENU.get(), id);
        this.village = null;
        this.school = null;
        this.mayor = null;
        this.viewer = inventory.player;
        this.frameId = buffer.readUUID();
        this.doorPos = buffer.readBlockPos();
        this.snapshot = readSnapshot(buffer);
        this.mayorId = buffer.readVarInt();
    }

    public static void writeOpeningData(RegistryFriendlyByteBuf buffer, SchoolBuilding school, Snapshot snapshot,
                                        @Nullable MayorEntity mayor) {
        buffer.writeUUID(school.getItemFrameId());
        buffer.writeBlockPos(school.getDoorPos());
        writeSnapshot(buffer, snapshot);
        buffer.writeVarInt(mayor == null ? -1 : mayor.getId());
    }

    // =========================================================================
    // Snapshot
    // =========================================================================

    /** Server: the school as it is now. */
    public static Snapshot look(VillageManager village, SchoolBuilding school) {
        return look(village, school, SchoolRoomReport.room(village, village.getLevel(), school));
    }

    private static Snapshot look(VillageManager village, SchoolBuilding school, Room room) {
        People people = SchoolRoomReport.people(village, village.getLevel(), school, room);
        return new Snapshot(room, people, SchoolRoomReport.problems(village, school, room, people), SchoolRoomReport.ideas(room, people));
    }

    public static void writeSnapshot(FriendlyByteBuf buffer, Snapshot snapshot) {
        Room room = snapshot.room();
        buffer.writeBoolean(room.loaded());
        writeCells(buffer, room.floor());
        buffer.writeCollection(room.lecterns(), (buf, lectern) -> {
            buf.writeBlockPos(lectern.pos());
            writeCell(buf, lectern.stand());
        });
        writeCells(buffer, room.desks());
        writeCells(buffer, room.standing());
        writeCells(buffer, room.strays());
        writeCells(buffer, room.blocked());
        buffer.writeVarInt(room.shelves());
        writePeople(buffer, snapshot.people());
        buffer.writeCollection(snapshot.problems(), FriendlyByteBuf::writeEnum);
        buffer.writeCollection(snapshot.ideas(), (buf, tip) -> {
            buf.writeEnum(tip.kind());
            buf.writeVarInt(tip.count());
        });
    }

    private static void writePeople(FriendlyByteBuf buffer, People people) {
        buffer.writeCollection(people.classes(), (buf, one) -> {
            buf.writeBlockPos(one.lectern());
            buf.writeEnum(one.mode());
            writeJob(buf, one.subject());
        });
        buffer.writeCollection(people.teachers(), (buf, teacher) -> {
            buf.writeInt(teacher.entityId());
            buf.writeUtf(teacher.name());
            buf.writeVarInt(teacher.level());
            buf.writeBoolean(teacher.inside());
            buf.writeBoolean(teacher.atLectern());
            buf.writeEnum(teacher.doing());
            buf.writeEnum(teacher.reason());
            buf.writeBlockPos(teacher.lectern());
        });
        buffer.writeCollection(people.pupils(), (buf, pupil) -> {
            buf.writeInt(pupil.entityId());
            buf.writeUtf(pupil.name());
            buf.writeBoolean(pupil.inside());
            buf.writeEnum(pupil.doing());
            buf.writeEnum(pupil.likes());
            writeJob(buf, pupil.most());
            buf.writeBlockPos(pupil.lectern());
            writeCell(buf, pupil.seat());
        });
        buffer.writeVarInt(people.unseen());
        buffer.writeBoolean(people.recess());
        buffer.writeBoolean(people.needs());
        buffer.writeCollection(people.workers(), FriendlyByteBuf::writeVarInt);
    }

    public static Snapshot readSnapshot(FriendlyByteBuf buffer) {
        // Arguments are read in the order they are written: Java evaluates them left to right.
        Room room = new Room(buffer.readBoolean(), readCells(buffer),
                buffer.readList(buf -> new Lectern(buf.readBlockPos(), readCell(buf))),
                readCells(buffer), readCells(buffer), readCells(buffer), readCells(buffer), buffer.readVarInt());
        return new Snapshot(room, readPeople(buffer), buffer.readList(buf -> buf.readEnum(Problem.class)),
                buffer.readList(buf -> new SchoolTips.Tip(buf.readEnum(SchoolTips.Kind.class), buf.readVarInt())));
    }

    private static People readPeople(FriendlyByteBuf buffer) {
        return new People(
                buffer.readList(buf -> new ClassNow(buf.readBlockPos(), buf.readEnum(SchoolClasses.Mode.class), readJob(buf))),
                buffer.readList(buf -> new Teacher(buf.readInt(), buf.readUtf(), buf.readVarInt(), buf.readBoolean(),
                        buf.readBoolean(), buf.readEnum(Teaching.class), buf.readEnum(WorkReason.class), buf.readBlockPos())),
                buffer.readList(buf -> new Pupil(buf.readInt(), buf.readUtf(), buf.readBoolean(), buf.readEnum(Learning.class),
                        buf.readEnum(Profession.class), readJob(buf), buf.readBlockPos(), readCell(buf))),
                buffer.readVarInt(), buffer.readBoolean(), buffer.readBoolean(), buffer.readList(FriendlyByteBuf::readVarInt));
    }

    private static void writeJob(FriendlyByteBuf buffer, @Nullable Profession job) {
        buffer.writeEnum(job == null ? Profession.NONE : job);
    }

    @Nullable private static Profession readJob(FriendlyByteBuf buffer) {
        Profession job = buffer.readEnum(Profession.class);
        return job == Profession.NONE ? null : job;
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
        if (!(viewer instanceof ServerPlayer player) || village == null || school == null || !stillValid(player)) return;
        long now = player.serverLevel().getGameTime();
        if (now < nextRefresh) return;
        nextRefresh = now + PEOPLE_REFRESH_TICKS;
        Snapshot next;
        if (now >= nextRoom) {
            nextRoom = now + ROOM_REFRESH_TICKS;
            next = look(village, school);
        } else {
            next = look(village, school, snapshot.room());
        }
        if (next.equals(snapshot)) return;
        snapshot = next;
        PacketDistributor.sendToPlayer(player, new SchoolRoomPayloads.Sync(frameId, next));
    }

    @Override public boolean stillValid(Player player) {
        if (school == null) return true;
        if (village == null || village.getLevel() != player.level() || !village.getBuildings().contains(school)) return false;
        // Opened from the Mayor: the player stands at the Mayor, not at the School.
        if (mayor != null) return mayor.isAlive() && player.distanceToSqr(mayor) < 64.0;
        return player.distanceToSqr(doorPos.getX() + 0.5, doorPos.getY() + 0.5, doorPos.getZ() + 0.5) < 1024.0;
    }

    /** Keeps the Mayor attentive while the player looks at the School through it. */
    @Override public boolean isForNpc(NpcEntity npc) { return mayor != null && mayor == npc; }

    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
}
