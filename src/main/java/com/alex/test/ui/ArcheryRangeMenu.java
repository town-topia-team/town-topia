package com.alex.test.ui;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.network.ArcheryRangePayloads;
import com.alex.test.village.VillageManager;
import com.alex.test.village.building.ArcheryRangeBuilding;
import com.alex.test.village.villagers.archer.ArcheryRangeReport;
import com.alex.test.village.villagers.archer.ArcheryRangeReport.People;
import com.alex.test.village.villagers.archer.ArcheryRangeReport.Problem;
import com.alex.test.village.villagers.archer.ArcheryRangeReport.Room;
import com.alex.test.village.villagers.archer.ArcheryRangeReport.Target;
import com.alex.test.village.villagers.archer.RangeTips;
import com.alex.test.village.villagers.archer.behavior.ArcherRoster;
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
 * One Archery Range, looked at from its token or through the Mayor (12-28): its targets with the places to shoot from,
 * and the archers. Nothing can be changed here.
 *
 * <p>The snapshot is sent when the window opens and again when the server sees it change while the window is open: the
 * archers every second, the range every {@link #ROOM_REFRESH_TICKS}.
 */
public final class ArcheryRangeMenu extends AbstractContainerMenu implements NpcUiMenu, WorkRoomMenu {

    private static final int PEOPLE_REFRESH_TICKS = 20, ROOM_REFRESH_TICKS = 100;

    /** Everything the window shows. */
    public record Snapshot(Room room, People people, List<Problem> problems, List<RangeTips.Kind> tips) {}

    @Nullable private final VillageManager village;
    @Nullable private final ArcheryRangeBuilding range;
    private final Player viewer;
    private final UUID frameId;
    private final BlockPos doorPos, framePos;
    /** The Mayor that opened this window from its building overview; null when opened from the token. */
    @Nullable private final MayorEntity mayor;
    /** Entity id of that Mayor on both sides, or -1. */
    private final int mayorId;
    private Snapshot snapshot;
    /** Bumped whenever a new snapshot arrives, so the screen knows to redraw its model. */
    private int version;
    private long nextRefresh, nextRoom;

    public ArcheryRangeMenu(int id, Inventory inventory, VillageManager village, ArcheryRangeBuilding range, Snapshot snapshot,
                            @Nullable MayorEntity mayor) {
        super(DynamicVillages.ARCHERY_RANGE_MENU.get(), id);
        this.village = village;
        this.range = range;
        this.viewer = inventory.player;
        this.frameId = range.getItemFrameId();
        this.doorPos = range.getDoorPos();
        this.framePos = range.getItemFramePos();
        this.mayor = mayor;
        this.mayorId = mayor == null ? -1 : mayor.getId();
        this.snapshot = snapshot;
        this.nextRefresh = village.getLevel().getGameTime() + PEOPLE_REFRESH_TICKS;
        // The click itself has the range looked over again: its result is shown at the first refresh.
        this.nextRoom = nextRefresh;
    }

    public ArcheryRangeMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        super(DynamicVillages.ARCHERY_RANGE_MENU.get(), id);
        this.village = null;
        this.range = null;
        this.mayor = null;
        this.viewer = inventory.player;
        this.frameId = buffer.readUUID();
        this.doorPos = buffer.readBlockPos();
        this.framePos = buffer.readBlockPos();
        this.snapshot = readSnapshot(buffer);
        this.mayorId = buffer.readVarInt();
    }

    public static void writeOpeningData(RegistryFriendlyByteBuf buffer, ArcheryRangeBuilding range, Snapshot snapshot,
                                        @Nullable MayorEntity mayor) {
        buffer.writeUUID(range.getItemFrameId());
        buffer.writeBlockPos(range.getDoorPos());
        buffer.writeBlockPos(range.getItemFramePos());
        writeSnapshot(buffer, snapshot);
        buffer.writeVarInt(mayor == null ? -1 : mayor.getId());
    }

    // =========================================================================
    // Snapshot
    // =========================================================================

    /** Server: the range as it is now. */
    public static Snapshot look(VillageManager village, ArcheryRangeBuilding range) {
        return look(village, range, ArcheryRangeReport.room(village, village.getLevel(), range));
    }

    private static Snapshot look(VillageManager village, ArcheryRangeBuilding range, Room room) {
        People people = ArcheryRangeReport.people(village, village.getLevel(), range);
        return new Snapshot(room, people, ArcheryRangeReport.problems(range, room, people), ArcheryRangeReport.tips(room, people));
    }

    public static void writeSnapshot(RegistryFriendlyByteBuf buffer, Snapshot snapshot) {
        Room room = snapshot.room();
        buffer.writeBoolean(room.loaded());
        buffer.writeBoolean(room.indoor());
        writeCells(buffer, room.floor());
        buffer.writeCollection(room.targets(), (buf, target) -> {
            buf.writeBlockPos(target.pos());
            buf.writeBoolean(target.stand() != null);
            if (target.stand() != null) buf.writeBlockPos(target.stand());
        });
        writeCells(buffer, room.tables());
        writeCells(buffer, room.hay());
        People people = snapshot.people();
        ArcherRoster.write(buffer, people.archers());
        buffer.writeVarInt(people.unseen());
        buffer.writeBoolean(people.dark());
        buffer.writeCollection(snapshot.problems(), FriendlyByteBuf::writeEnum);
        buffer.writeCollection(snapshot.tips(), FriendlyByteBuf::writeEnum);
    }

    /** Arguments are read in the order they are written: Java evaluates them left to right. */
    public static Snapshot readSnapshot(RegistryFriendlyByteBuf buffer) {
        Room room = new Room(buffer.readBoolean(), buffer.readBoolean(), readCells(buffer),
                buffer.readList(buf -> new Target(buf.readBlockPos(), buf.readBoolean() ? buf.readBlockPos() : null)), readCells(buffer), readCells(buffer));
        return new Snapshot(room, new People(ArcherRoster.read(buffer), buffer.readVarInt(), buffer.readBoolean()),
                buffer.readList(buf -> buf.readEnum(Problem.class)), buffer.readList(buf -> buf.readEnum(RangeTips.Kind.class)));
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
    /** The door; for a yard its gate. */
    @Override public BlockPos doorPos() { return doorPos; }
    public BlockPos framePos() { return framePos; }
    public Snapshot snapshot() { return snapshot; }
    @Override public int version() { return version; }
    @Override public int mayorId() { return mayorId; }

    @Override public void broadcastChanges() {
        super.broadcastChanges();
        if (!(viewer instanceof ServerPlayer player) || village == null || range == null || !stillValid(player)) return;
        long now = player.serverLevel().getGameTime();
        if (now < nextRefresh) return;
        nextRefresh = now + PEOPLE_REFRESH_TICKS;
        Snapshot next;
        if (now >= nextRoom) {
            nextRoom = now + ROOM_REFRESH_TICKS;
            next = look(village, range);
        } else {
            next = look(village, range, snapshot.room());
        }
        if (next.equals(snapshot)) return;
        snapshot = next;
        PacketDistributor.sendToPlayer(player, new ArcheryRangePayloads.Sync(frameId, next));
    }

    @Override public boolean stillValid(Player player) {
        if (range == null) return true;
        if (village == null || village.getLevel() != player.level() || !village.getBuildings().contains(range)) return false;
        // Opened from the Mayor: the player stands at the Mayor, not at the range.
        if (mayor != null) return mayor.isAlive() && player.distanceToSqr(mayor) < 64.0;
        return player.distanceToSqr(doorPos.getX() + 0.5, doorPos.getY() + 0.5, doorPos.getZ() + 0.5) < 1024.0;
    }

    /** Keeps the Mayor attentive while the player looks at the range through it. */
    @Override public boolean isForNpc(NpcEntity npc) { return mayor != null && mayor == npc; }

    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
}
