package com.alex.test.ui;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.entity.NpcEntity;
import com.alex.test.network.InfirmaryRoomPayloads;
import com.alex.test.village.VillageManager;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.building.InfirmaryBuilding;
import com.alex.test.village.claims.ClaimLock;
import com.alex.test.village.claims.RoomRights;
import com.alex.test.village.villagers.cleric.behavior.InfirmaryReport;
import com.alex.test.village.villagers.cleric.potions.PotionKind;
import com.alex.test.village.villagers.cleric.potions.PotionOrders;
import com.alex.test.village.villagers.core.Profession;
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
import java.util.UUID;

/**
 * One Infirmary, looked at from its token or through the Mayor (12-26): its room, the village's hurt and the clerics'
 * bottles, and the potions ordered from them. Only the orders can be changed here. The snapshot is sent when the window opens, and once a second while it is
 * open when something changed.
 */
public final class InfirmaryRoomMenu extends AbstractContainerMenu implements NpcUiMenu, WorkRoomMenu {

    private static final int REFRESH_TICKS = 20;

    /** Why the room is not used now: it is gone or open, or there is no way to it. */
    public enum Trouble { NONE, ROOM, WAY }

    /** {@code unseen}: villagers out of sight, whatever their job. */
    public record Snapshot(Trouble trouble, InfirmaryReport.Room room, List<InfirmaryReport.Patient> patients,
                           List<InfirmaryReport.Healer> healers, int unseen, InfirmaryReport.Goods goods, List<InfirmaryReport.Ordered> orders) {}

    @Nullable private final VillageManager village;
    @Nullable private final InfirmaryBuilding infirmary;
    private final Player viewer;
    private final UUID frameId;
    private final BlockPos doorPos;
    /** The Mayor that opened this window from its building overview; null when opened from the token. */
    @Nullable private final MayorEntity mayor;
    /** Entity id of that Mayor on both sides, or -1. */
    private final int mayorId;
    /** Whether this player may order; on the server every change asks again ({@link #changeOrders}). */
    private final RoomRights rights;
    private Snapshot snapshot;
    /** Bumped whenever a new snapshot arrives, so the screen knows to redraw its model. */
    private int version;
    private long nextRefresh;

    public InfirmaryRoomMenu(int id, Inventory inventory, VillageManager village, InfirmaryBuilding infirmary, Snapshot snapshot,
                             @Nullable MayorEntity mayor) {
        super(DynamicVillages.INFIRMARY_ROOM_MENU.get(), id);
        this.village = village;
        this.infirmary = infirmary;
        this.viewer = inventory.player;
        this.frameId = infirmary.getItemFrameId();
        this.doorPos = infirmary.getDoorPos();
        this.mayor = mayor;
        this.mayorId = mayor == null ? -1 : mayor.getId();
        this.rights = RoomRights.ALL;
        this.snapshot = snapshot;
        this.nextRefresh = village.getLevel().getGameTime() + REFRESH_TICKS;
    }

    public InfirmaryRoomMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        super(DynamicVillages.INFIRMARY_ROOM_MENU.get(), id);
        this.village = null;
        this.infirmary = null;
        this.mayor = null;
        this.viewer = inventory.player;
        this.frameId = buffer.readUUID();
        this.doorPos = buffer.readBlockPos();
        this.snapshot = readSnapshot(buffer);
        this.mayorId = buffer.readVarInt();
        this.rights = RoomRights.read(buffer);
    }

    /** A longer name would be refused, and the player thrown out of the game. */
    private static String cut(String name, int most) {
        return name.length() <= most ? name : name.substring(0, most);
    }

    public static void writeOpeningData(RegistryFriendlyByteBuf buffer, InfirmaryBuilding infirmary, Snapshot snapshot,
                                        @Nullable MayorEntity mayor, RoomRights rights) {
        buffer.writeUUID(infirmary.getItemFrameId());
        buffer.writeBlockPos(infirmary.getDoorPos());
        writeSnapshot(buffer, snapshot);
        buffer.writeVarInt(mayor == null ? -1 : mayor.getId());
        rights.write(buffer);
    }

    // =========================================================================
    // Snapshot
    // =========================================================================

    /** Server: the Infirmary and the village's hurt as they are now. */
    public static Snapshot look(VillageManager village, InfirmaryBuilding infirmary) {
        ServerLevel level = village.getLevel();
        Trouble trouble = infirmary.isValid() ? Trouble.NONE : infirmary.isShapeValid() ? Trouble.WAY : Trouble.ROOM;
        InfirmaryReport.Goods goods = InfirmaryReport.goods(village, level);
        return new Snapshot(trouble, InfirmaryReport.room(level, infirmary), InfirmaryReport.patients(village, level),
                InfirmaryReport.healers(village, level), InfirmaryReport.unseen(village), goods, InfirmaryReport.orders(village, level, goods));
    }

    private static void writeCells(FriendlyByteBuf buffer, List<BlockPos> cells) {
        buffer.writeCollection(cells, (buf, pos) -> buf.writeBlockPos(pos));
    }

    private static List<BlockPos> readCells(FriendlyByteBuf buffer) {
        return buffer.readList(buf -> buf.readBlockPos());
    }

    private static void writeMaybe(FriendlyByteBuf buffer, @Nullable BlockPos pos) {
        buffer.writeBoolean(pos != null);
        if (pos != null) buffer.writeBlockPos(pos);
    }

    @Nullable private static BlockPos readMaybe(FriendlyByteBuf buffer) {
        return buffer.readBoolean() ? buffer.readBlockPos() : null;
    }

    public static void writeSnapshot(FriendlyByteBuf buffer, Snapshot snapshot) {
        buffer.writeEnum(snapshot.trouble());
        InfirmaryReport.Room room = snapshot.room();
        buffer.writeBoolean(room.loaded());
        writeCells(buffer, room.floor());
        writeCells(buffer, room.beds());
        writeCells(buffer, room.spareBeds());
        writeCells(buffer, room.stands());
        writeCells(buffer, room.shelves());
        buffer.writeCollection(snapshot.patients(), (buf, p) -> {
            buf.writeVarInt(p.entityId());
            buf.writeUtf(cut(p.name(), 128), 128);
            buf.writeEnum(p.job());
            buf.writeVarInt(p.health());
            buf.writeVarInt(p.maxHealth());
            buf.writeEnum(p.care());
            writeMaybe(buf, p.bed());
            buf.writeBoolean(p.savedToday());
            buf.writeBoolean(p.visited());
            buf.writeVarInt(p.secondsLeft() + 1);
        });
        buffer.writeCollection(snapshot.healers(), (buf, h) -> {
            buf.writeVarInt(h.entityId());
            buf.writeUtf(cut(h.name(), 128), 128);
            buf.writeVarInt(h.level());
            buf.writeEnum(h.doing());
            buf.writeEnum(h.reason());
            buf.writeVarInt(h.herbs());
            buf.writeVarInt(h.potions());
            buf.writeVarInt(h.most());
            buf.writeVarInt(h.potionsWanted());
            buf.writeVarInt(h.batches());
            buf.writeVarInt(h.percent() + 1);
            buf.writeBoolean(h.strong());
            writeMaybe(buf, h.stand());
            buf.writeVarInt(h.order() == null ? 0 : h.order().ordinal() + 1);
            buf.writeBoolean(h.fight());
            buf.writeVarInt(h.strength());
            buf.writeVarInt(h.weakness());
        });
        buffer.writeVarInt(snapshot.unseen());
        buffer.writeVarInt(snapshot.goods().wart());
        for (PotionKind kind : PotionKind.values()) buffer.writeVarInt(snapshot.goods().of(kind));
        buffer.writeCollection(snapshot.orders(), (buf, o) -> {
            buf.writeUUID(o.id());
            buf.writeEnum(o.kind());
            buf.writeVarInt(o.count());
            buf.writeBoolean(o.once());
            buf.writeVarInt(o.made());
            buf.writeVarInt(o.stored());
            buf.writeUtf(cut(o.by(), 64), 64);
            buf.writeEnum(o.state());
            buf.writeVarInt(o.percent() + 1);
        });
    }

    public static Snapshot readSnapshot(FriendlyByteBuf buffer) {
        Trouble trouble = buffer.readEnum(Trouble.class);
        InfirmaryReport.Room room = new InfirmaryReport.Room(buffer.readBoolean(), readCells(buffer), readCells(buffer),
                readCells(buffer), readCells(buffer), readCells(buffer));
        List<InfirmaryReport.Patient> patients = buffer.readList(buf -> new InfirmaryReport.Patient(buf.readVarInt(), buf.readUtf(128),
                buf.readEnum(Profession.class), buf.readVarInt(), buf.readVarInt(), buf.readEnum(InfirmaryReport.Care.class),
                readMaybe(buf), buf.readBoolean(), buf.readBoolean(), buf.readVarInt() - 1));
        List<InfirmaryReport.Healer> healers = buffer.readList(buf -> new InfirmaryReport.Healer(buf.readVarInt(), buf.readUtf(128),
                buf.readVarInt(), buf.readEnum(InfirmaryReport.Doing.class), buf.readEnum(WorkReason.class), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readVarInt() - 1, buf.readBoolean(), readMaybe(buf), readKind(buf.readVarInt()),
                buf.readBoolean(), buf.readVarInt(), buf.readVarInt()));
        int unseen = buffer.readVarInt(), wart = buffer.readVarInt();
        List<Integer> beside = new ArrayList<>();
        for (int i = 0; i < PotionKind.values().length; i++) beside.add(buffer.readVarInt());
        List<InfirmaryReport.Ordered> orders = buffer.readList(buf -> new InfirmaryReport.Ordered(buf.readUUID(), buf.readEnum(PotionKind.class),
                buf.readVarInt(), buf.readBoolean(), buf.readVarInt(), buf.readVarInt(), buf.readUtf(64),
                buf.readEnum(InfirmaryReport.OrderState.class), buf.readVarInt() - 1));
        return new Snapshot(trouble, room, patients, healers, unseen, new InfirmaryReport.Goods(wart, List.copyOf(beside)), orders);
    }

    @Nullable private static PotionKind readKind(int number) {
        return number <= 0 || number > PotionKind.values().length ? null : PotionKind.values()[number - 1];
    }

    // =========================================================================
    // Orders
    // =========================================================================

    /** A change to the village's potion orders. */
    public interface OrderChange {
        void apply(PotionOrders orders, UUID village);
    }

    /** Server: from the player's own open window; the new state goes out with the next look, right after. */
    public void changeOrders(ServerPlayer player, OrderChange change) {
        if (village == null || !stillValid(player)) return;
        if (!ClaimLock.mayIn(player, village, ClaimLock.Act.MANAGE)) {
            ClaimLock.tellManageRefused(player, village);
            return;
        }
        change.apply(PotionOrders.get(village.getLevel().getServer()), village.getVillageId());
        nextRefresh = 0;
    }

    // =========================================================================
    // Access
    // =========================================================================

    /** Client: a new snapshot from the server. */
    public void applySnapshot(Snapshot next) {
        snapshot = next;
        version++;
    }

    public Snapshot snapshot() { return snapshot; }
    @Override public UUID frameId() { return frameId; }
    @Override public BlockPos doorPos() { return doorPos; }
    @Override public int version() { return version; }
    /** The Mayor's entity id when opened from its building overview, else -1. */
    @Override public int mayorId() { return mayorId; }
    public RoomRights rights() { return rights; }

    @Override public void broadcastChanges() {
        super.broadcastChanges();
        if (!(viewer instanceof ServerPlayer player) || village == null || infirmary == null || !stillValid(player)) return;
        long now = village.getLevel().getGameTime();
        if (now < nextRefresh) return;
        nextRefresh = now + REFRESH_TICKS;
        Snapshot next = look(village, infirmary);
        if (next.equals(snapshot)) return;
        snapshot = next;
        PacketDistributor.sendToPlayer(player, new InfirmaryRoomPayloads.Sync(frameId, next));
    }

    @Override public boolean stillValid(Player player) {
        if (infirmary == null) return true;
        if (village == null || village.getLevel() != player.level() || !village.getBuildings().contains(infirmary)) return false;
        // Opened from the Mayor: the player stands at the Mayor, not at the room.
        if (mayor != null) return mayor.isAlive() && player.distanceToSqr(mayor) < 64.0;
        return player.distanceToSqr(doorPos.getX() + 0.5, doorPos.getY() + 0.5, doorPos.getZ() + 0.5) < 1024.0;
    }

    /** The Mayor that opened it keeps facing the player while the window is open. */
    @Override public boolean isForNpc(NpcEntity npc) { return mayor != null && mayor == npc; }

    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
}
