package com.alex.test.ui;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.network.TownHallPayloads;
import com.alex.test.town.MayorBook;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.building.TownHallBuilding;
import com.alex.test.village.building.TownHallReport;
import com.alex.test.village.building.TownHallReport.Bed;
import com.alex.test.village.building.TownHallReport.BedState;
import com.alex.test.village.building.TownHallReport.Mayor;
import com.alex.test.village.building.TownHallReport.Night;
import com.alex.test.village.building.TownHallReport.Room;
import com.alex.test.village.building.TownHallReport.Snapshot;
import com.alex.test.village.building.TownHallReport.Where;
import com.alex.test.village.building.TownHallTips;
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
import java.util.UUID;

/**
 * A Town Hall, opened from its token or through the Mayor (12-29): the Mayor, its beds and what is wrong with the room.
 * The snapshot is made anew every second and sent only when it changed; what costs more every {@link #ROOM_REFRESH_TICKS}.
 */
public final class TownHallMenu extends AbstractContainerMenu implements NpcUiMenu, WorkRoomMenu {

    private static final int REFRESH_TICKS = 20, ROOM_REFRESH_TICKS = 100;

    @Nullable private final VillageManager village;
    @Nullable private final TownHallBuilding hall;
    private final Player viewer;
    private final UUID frameId, villageId;
    private final BlockPos doorPos;
    /** The Mayor that opened this window from its building overview; null when opened from the token. */
    @Nullable private final MayorEntity mayor;
    /** Entity id of that Mayor on both sides, or -1. */
    private final int mayorId;
    private Snapshot snapshot;
    /** Client: why the last change was refused, or null; and how many answers came. */
    @Nullable private Component refusal;
    private int answers;
    /** Bumped whenever a new snapshot arrives, so the screen knows to redraw its model. */
    private int version;
    private long nextRefresh, nextRoom;

    public TownHallMenu(int id, Inventory inventory, VillageManager village, TownHallBuilding hall, Snapshot snapshot,
                        @Nullable MayorEntity mayor) {
        super(DynamicVillages.TOWN_HALL_MENU.get(), id);
        this.village = village;
        this.hall = hall;
        this.viewer = inventory.player;
        this.frameId = hall.getItemFrameId();
        this.villageId = village.getVillageId();
        this.doorPos = hall.getDoorPos();
        this.mayor = mayor;
        this.mayorId = mayor == null ? -1 : mayor.getId();
        this.snapshot = snapshot;
        this.nextRefresh = village.getLevel().getGameTime() + REFRESH_TICKS;
        // The click itself has the hall looked over again: its result is shown at the first refresh.
        this.nextRoom = nextRefresh;
    }

    public TownHallMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        super(DynamicVillages.TOWN_HALL_MENU.get(), id);
        this.village = null;
        this.hall = null;
        this.mayor = null;
        this.viewer = inventory.player;
        this.frameId = buffer.readUUID();
        this.villageId = buffer.readUUID();
        this.doorPos = buffer.readBlockPos();
        this.snapshot = readSnapshot(buffer);
        this.mayorId = buffer.readVarInt();
    }

    public static void writeOpeningData(RegistryFriendlyByteBuf buffer, VillageManager village, TownHallBuilding hall,
                                        Snapshot snapshot, @Nullable MayorEntity mayor) {
        buffer.writeUUID(hall.getItemFrameId());
        buffer.writeUUID(village.getVillageId());
        buffer.writeBlockPos(hall.getDoorPos());
        writeSnapshot(buffer, snapshot);
        buffer.writeVarInt(mayor == null ? -1 : mayor.getId());
    }

    public static void writeSnapshot(RegistryFriendlyByteBuf buffer, Snapshot snapshot) {
        buffer.writeBoolean(snapshot.valid());
        buffer.writeBoolean(snapshot.loaded());
        buffer.writeCollection(snapshot.floor(), (buf, pos) -> buf.writeBlockPos(pos));
        buffer.writeCollection(snapshot.beds(), (buf, bed) -> {
            buf.writeBlockPos(bed.head());
            buf.writeNullable(bed.foot(), (b, pos) -> b.writeBlockPos(pos));
            buf.writeEnum(bed.state());
            buf.writeUtf(bed.owner());
        });
        Mayor mayor = snapshot.mayor();
        buffer.writeUtf(mayor.name());
        buffer.writeVarInt(mayor.entityId());
        buffer.writeNullable(mayor.npcId(), (b, id) -> b.writeUUID(id));
        buffer.writeEnum(mayor.where());
        buffer.writeEnum(mayor.night());
        buffer.writeUtf(snapshot.owner());
        buffer.writeBoolean(snapshot.claims());
        buffer.writeBoolean(snapshot.mayGive());
        buffer.writeVarInt(snapshot.villagers());
        buffer.writeVarInt(snapshot.room().fits());
        buffer.writeVarInt(snapshot.room().crowded());
        buffer.writeCollection(snapshot.tips(), FriendlyByteBuf::writeEnum);
        buffer.writeEnum(snapshot.way());
    }

    /** Arguments are read in the order they are written: Java evaluates them left to right. */
    public static Snapshot readSnapshot(RegistryFriendlyByteBuf buffer) {
        return new Snapshot(buffer.readBoolean(), buffer.readBoolean(), buffer.readList(buf -> buf.readBlockPos()),
                buffer.readList(buf -> new Bed(buf.readBlockPos(), buf.readNullable(b -> b.readBlockPos()),
                        buf.readEnum(BedState.class), buf.readUtf())),
                new Mayor(buffer.readUtf(), buffer.readVarInt(), buffer.readNullable(b -> b.readUUID()),
                        buffer.readEnum(Where.class), buffer.readEnum(Night.class)),
                buffer.readUtf(), buffer.readBoolean(), buffer.readBoolean(), buffer.readVarInt(),
                new Room(buffer.readVarInt(), buffer.readVarInt()),
                buffer.readList(buf -> buf.readEnum(TownHallTips.Kind.class)), buffer.readEnum(MayorBook.HallWay.class));
    }

    /** Client: a new snapshot from the server; {@code answer}: it follows a change this player asked for. */
    public void applySnapshot(Snapshot next, boolean answer, @Nullable Component refusal) {
        snapshot = next;
        version++;
        if (!answer) return;
        this.refusal = refusal;
        answers++;
    }

    /** Server: looks at everything again and sends it, with why the player's change was refused (null when it went through). */
    public void answer(ServerPlayer player, @Nullable Component refusal) {
        if (village == null || hall == null) return;
        snapshot = TownHallReport.look(player, village, hall);
        PacketDistributor.sendToPlayer(player, new TownHallPayloads.Sync(frameId, snapshot, true, refusal));
    }

    @Override public UUID frameId() { return frameId; }
    @Override public BlockPos doorPos() { return doorPos; }
    @Override public int version() { return version; }
    @Override public int mayorId() { return mayorId; }
    public UUID villageId() { return villageId; }
    public Snapshot snapshot() { return snapshot; }
    @Nullable public Component refusal() { return refusal; }
    public int answers() { return answers; }
    @Nullable public VillageManager serverVillage() { return village; }
    @Nullable public TownHallBuilding serverHall() { return hall; }

    @Override public void broadcastChanges() {
        super.broadcastChanges();
        if (!(viewer instanceof ServerPlayer player) || village == null || hall == null || !stillValid(player)) return;
        long now = player.serverLevel().getGameTime();
        if (now < nextRefresh) return;
        nextRefresh = now + REFRESH_TICKS;
        boolean again = now >= nextRoom;
        if (again) nextRoom = now + ROOM_REFRESH_TICKS;
        Snapshot next = TownHallReport.look(player, village, hall, again ? null : snapshot.room());
        if (next.equals(snapshot)) return;
        snapshot = next;
        PacketDistributor.sendToPlayer(player, new TownHallPayloads.Sync(frameId, next, false, null));
    }

    @Override public boolean stillValid(Player player) {
        if (hall == null) return true;
        if (village == null || village.getLevel() != player.level() || village.getBuilding(frameId) != hall) return false;
        // Its token taken out while the window stood open: the village is paused, and nothing here may change.
        if (player.getServer() != null && VillageManagerRegistry.get(player.getServer()).isVillageInactive(villageId)) return false;
        // Opened from the Mayor: the player stands at the Mayor, not at the hall.
        if (mayor != null) return mayor.isAlive() && player.distanceToSqr(mayor) < 64.0;
        return MayorBook.atHall(player, hall);
    }

    /** Keeps the Mayor attentive while the player looks at the hall through it. */
    @Override public boolean isForNpc(NpcEntity npc) { return mayor != null && mayor == npc; }

    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
}
