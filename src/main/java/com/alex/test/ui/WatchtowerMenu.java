package com.alex.test.ui;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.network.WatchtowerPayloads;
import com.alex.test.village.VillageManager;
import com.alex.test.village.building.WatchtowerBuilding;
import com.alex.test.village.villagers.archer.WatchtowerReport;
import com.alex.test.village.villagers.archer.WatchtowerReport.People;
import com.alex.test.village.villagers.archer.WatchtowerReport.Problem;
import com.alex.test.village.villagers.archer.WatchtowerReport.Tower;
import com.alex.test.village.villagers.archer.TowerTips;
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
 * One Watchtower, looked at from its token or through the Mayor (12-28): its platform, how high it stands, and who keeps
 * watch. Nothing can be changed here.
 *
 * <p>The snapshot is sent when the window opens and again when the server sees it change while the window is open: the
 * archers every second, the tower every {@link #ROOM_REFRESH_TICKS}.
 */
public final class WatchtowerMenu extends AbstractContainerMenu implements NpcUiMenu, WorkRoomMenu {

    private static final int PEOPLE_REFRESH_TICKS = 20, ROOM_REFRESH_TICKS = 100;

    /** Everything the window shows. */
    public record Snapshot(Tower tower, People people, List<Problem> problems, List<TowerTips.Kind> tips) {}

    @Nullable private final VillageManager village;
    @Nullable private final WatchtowerBuilding tower;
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

    public WatchtowerMenu(int id, Inventory inventory, VillageManager village, WatchtowerBuilding tower, Snapshot snapshot,
                            @Nullable MayorEntity mayor) {
        super(DynamicVillages.WATCHTOWER_MENU.get(), id);
        this.village = village;
        this.tower = tower;
        this.viewer = inventory.player;
        this.frameId = tower.getItemFrameId();
        this.doorPos = tower.getDoorPos();
        this.framePos = tower.getItemFramePos();
        this.mayor = mayor;
        this.mayorId = mayor == null ? -1 : mayor.getId();
        this.snapshot = snapshot;
        this.nextRefresh = village.getLevel().getGameTime() + PEOPLE_REFRESH_TICKS;
        // The click itself has the tower looked over again: its result is shown at the first refresh.
        this.nextRoom = nextRefresh;
    }

    public WatchtowerMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        super(DynamicVillages.WATCHTOWER_MENU.get(), id);
        this.village = null;
        this.tower = null;
        this.mayor = null;
        this.viewer = inventory.player;
        this.frameId = buffer.readUUID();
        this.doorPos = buffer.readBlockPos();
        this.framePos = buffer.readBlockPos();
        this.snapshot = readSnapshot(buffer);
        this.mayorId = buffer.readVarInt();
    }

    public static void writeOpeningData(RegistryFriendlyByteBuf buffer, WatchtowerBuilding tower, Snapshot snapshot,
                                        @Nullable MayorEntity mayor) {
        buffer.writeUUID(tower.getItemFrameId());
        buffer.writeBlockPos(tower.getDoorPos());
        buffer.writeBlockPos(tower.getItemFramePos());
        writeSnapshot(buffer, snapshot);
        buffer.writeVarInt(mayor == null ? -1 : mayor.getId());
    }

    // =========================================================================
    // Snapshot
    // =========================================================================

    /** Server: the tower as it is now. */
    public static Snapshot look(VillageManager village, WatchtowerBuilding tower) {
        return look(village, tower, WatchtowerReport.tower(village, village.getLevel(), tower));
    }

    private static Snapshot look(VillageManager village, WatchtowerBuilding building, Tower tower) {
        People people = WatchtowerReport.people(village, village.getLevel(), building);
        return new Snapshot(tower, people, WatchtowerReport.problems(village.getLevel(), building, tower, people), WatchtowerReport.tips(tower));
    }

    public static void writeSnapshot(RegistryFriendlyByteBuf buffer, Snapshot snapshot) {
        Tower tower = snapshot.tower();
        buffer.writeBoolean(tower.loaded());
        writeCells(buffer, tower.floor());
        buffer.writeInt(tower.feetY());
        buffer.writeInt(tower.blocks());
        buffer.writeEnum(tower.height());
        buffer.writeVarInt(tower.farther());
        buffer.writeVarInt(tower.standing());
        writeCells(buffer, tower.open());
        buffer.writeBoolean(tower.bell() != null);
        if (tower.bell() != null) buffer.writeBlockPos(tower.bell());
        People people = snapshot.people();
        ArcherRoster.write(buffer, people.archers());
        buffer.writeVarInt(people.unseen());
        buffer.writeBoolean(people.watchOff());
        buffer.writeCollection(snapshot.problems(), FriendlyByteBuf::writeEnum);
        buffer.writeCollection(snapshot.tips(), FriendlyByteBuf::writeEnum);
    }

    /** Arguments are read in the order they are written: Java evaluates them left to right. */
    public static Snapshot readSnapshot(RegistryFriendlyByteBuf buffer) {
        Tower tower = new Tower(buffer.readBoolean(), readCells(buffer), buffer.readInt(), buffer.readInt(), buffer.readEnum(TowerTips.Height.class),
                buffer.readVarInt(), buffer.readVarInt(), readCells(buffer), buffer.readBoolean() ? buffer.readBlockPos() : null);
        return new Snapshot(tower, new People(ArcherRoster.read(buffer), buffer.readVarInt(), buffer.readBoolean()),
                buffer.readList(buf -> buf.readEnum(Problem.class)), buffer.readList(buf -> buf.readEnum(TowerTips.Kind.class)));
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
    /** A tower has no door: its token's own place. */
    @Override public BlockPos doorPos() { return doorPos; }
    public BlockPos framePos() { return framePos; }
    public Snapshot snapshot() { return snapshot; }
    @Override public int version() { return version; }
    @Override public int mayorId() { return mayorId; }

    @Override public void broadcastChanges() {
        super.broadcastChanges();
        if (!(viewer instanceof ServerPlayer player) || village == null || tower == null || !stillValid(player)) return;
        long now = player.serverLevel().getGameTime();
        if (now < nextRefresh) return;
        nextRefresh = now + PEOPLE_REFRESH_TICKS;
        Snapshot next;
        if (now >= nextRoom) {
            nextRoom = now + ROOM_REFRESH_TICKS;
            next = look(village, tower);
        } else {
            next = look(village, tower, snapshot.tower());
        }
        if (next.equals(snapshot)) return;
        snapshot = next;
        PacketDistributor.sendToPlayer(player, new WatchtowerPayloads.Sync(frameId, next));
    }

    @Override public boolean stillValid(Player player) {
        if (tower == null) return true;
        if (village == null || village.getLevel() != player.level() || !village.getBuildings().contains(tower)) return false;
        // Opened from the Mayor: the player stands at the Mayor, not at the tower.
        if (mayor != null) return mayor.isAlive() && player.distanceToSqr(mayor) < 64.0;
        return player.distanceToSqr(doorPos.getX() + 0.5, doorPos.getY() + 0.5, doorPos.getZ() + 0.5) < 1024.0;
    }

    /** Keeps the Mayor attentive while the player looks at the tower through it. */
    @Override public boolean isForNpc(NpcEntity npc) { return mayor != null && mayor == npc; }

    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
}
