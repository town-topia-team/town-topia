package com.alex.test.ui;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.network.StallRoomPayloads;
import com.alex.test.village.VillageManager;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.building.MerchantStallBuilding;
import com.alex.test.village.villagers.tradesman.StallRoomReport;
import com.alex.test.village.villagers.tradesman.StallRoomReport.Box;
import com.alex.test.village.villagers.tradesman.StallRoomReport.Doing;
import com.alex.test.village.villagers.tradesman.StallRoomReport.Good;
import com.alex.test.village.villagers.tradesman.StallRoomReport.Leaves;
import com.alex.test.village.villagers.tradesman.StallRoomReport.Load;
import com.alex.test.village.villagers.tradesman.StallRoomReport.Merchant;
import com.alex.test.village.villagers.tradesman.StallRoomReport.Outlook;
import com.alex.test.village.villagers.tradesman.StallRoomReport.People;
import com.alex.test.village.villagers.tradesman.StallRoomReport.Problem;
import com.alex.test.village.villagers.tradesman.StallRoomReport.Room;
import com.alex.test.village.villagers.tradesman.StallRoomReport.Sale;
import com.alex.test.village.villagers.tradesman.StallRoomReport.Tradesman;
import com.alex.test.village.villagers.tradesman.StallRoomReport.Visit;
import com.alex.test.village.villagers.tradesman.StallTips;
import com.alex.test.village.villagers.tradesman.TradesmanLedger;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * One Merchant Stall, looked at from its token or through the Mayor (12-28): its ground, its barrels, the merchant, the
 * tradesmen and what they sold. Nothing can be changed here.
 *
 * <p>The snapshot is sent when the window opens and again when the server sees it change while the window is open: the
 * people every second, the stall, its barrels and the storage every {@link #ROOM_REFRESH_TICKS}.
 */
public final class StallRoomMenu extends AbstractContainerMenu implements NpcUiMenu, WorkRoomMenu {

    private static final int PEOPLE_REFRESH_TICKS = 20;
    /** Oftener than other rooms: goods and emeralds go in and out of the barrels while one looks. */
    private static final int ROOM_REFRESH_TICKS = 60;

    /** Everything the window shows. {@code today}: the day it is, as the sales are dated. */
    public record Snapshot(Room room, People people, List<Problem> problems, Outlook outlook, TradesmanLedger.Snapshot sales, long today) {}

    @Nullable private final VillageManager village;
    @Nullable private final MerchantStallBuilding stall;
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

    public StallRoomMenu(int id, Inventory inventory, VillageManager village, MerchantStallBuilding stall, Snapshot snapshot,
                         @Nullable MayorEntity mayor) {
        super(DynamicVillages.STALL_ROOM_MENU.get(), id);
        this.village = village;
        this.stall = stall;
        this.viewer = inventory.player;
        this.frameId = stall.getItemFrameId();
        this.doorPos = stall.getDoorPos();
        this.framePos = stall.getItemFramePos();
        this.mayor = mayor;
        this.mayorId = mayor == null ? -1 : mayor.getId();
        this.snapshot = snapshot;
        this.nextRefresh = village.getLevel().getGameTime() + PEOPLE_REFRESH_TICKS;
        // The click itself has the stall looked over again: its result is shown at the first refresh.
        this.nextRoom = nextRefresh;
    }

    public StallRoomMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        super(DynamicVillages.STALL_ROOM_MENU.get(), id);
        this.village = null;
        this.stall = null;
        this.mayor = null;
        this.viewer = inventory.player;
        this.frameId = buffer.readUUID();
        this.doorPos = buffer.readBlockPos();
        this.framePos = buffer.readBlockPos();
        this.snapshot = readSnapshot(buffer);
        this.mayorId = buffer.readVarInt();
    }

    public static void writeOpeningData(RegistryFriendlyByteBuf buffer, MerchantStallBuilding stall, Snapshot snapshot,
                                        @Nullable MayorEntity mayor) {
        buffer.writeUUID(stall.getItemFrameId());
        buffer.writeBlockPos(stall.getDoorPos());
        buffer.writeBlockPos(stall.getItemFramePos());
        writeSnapshot(buffer, snapshot);
        buffer.writeVarInt(mayor == null ? -1 : mayor.getId());
    }

    // =========================================================================
    // Snapshot
    // =========================================================================

    /** Server: the stall as it is now. */
    public static Snapshot look(VillageManager village, MerchantStallBuilding stall) {
        Room room = StallRoomReport.room(village, village.getLevel(), stall);
        return look(village, stall, room, StallRoomReport.outlook(village, village.getLevel(), stall, room));
    }

    private static Snapshot look(VillageManager village, MerchantStallBuilding stall, Room room, Outlook outlook) {
        People people = StallRoomReport.people(village, village.getLevel(), stall);
        return new Snapshot(room, people, StallRoomReport.problems(village, stall, room, people), outlook,
                StallRoomReport.sales(village), StallRoomReport.today(village.getLevel()));
    }

    public static void writeSnapshot(RegistryFriendlyByteBuf buffer, Snapshot snapshot) {
        Room room = snapshot.room();
        buffer.writeBoolean(room.loaded());
        buffer.writeBoolean(room.openAir());
        writeCells(buffer, room.floor());
        writeCells(buffer, room.ground());
        writeCells(buffer, room.gaps());
        writeCells(buffer, room.barrels());
        writeCells(buffer, room.blocked());
        writePeople(buffer, snapshot.people());
        buffer.writeCollection(snapshot.problems(), FriendlyByteBuf::writeEnum);
        writeOutlook(buffer, snapshot.outlook());
        snapshot.sales().write(buffer);
        buffer.writeVarLong(snapshot.today());
    }

    private static void writePeople(FriendlyByteBuf buffer, People people) {
        Merchant merchant = people.merchant();
        buffer.writeInt(merchant.entityId());
        buffer.writeUtf(merchant.name());
        buffer.writeEnum(merchant.visit());
        buffer.writeEnum(merchant.leaves());
        buffer.writeBoolean(merchant.inside());
        buffer.writeCollection(people.tradesmen(), (buf, one) -> {
            buf.writeInt(one.entityId());
            buf.writeUtf(one.name());
            buf.writeBoolean(one.inside());
            buf.writeEnum(one.doing());
            buf.writeEnum(one.reason());
            buf.writeBoolean(one.selling() != null);
            if (one.selling() != null) writeItem(buf, one.selling());
            buf.writeCollection(one.pack(), (b, load) -> {
                writeItem(b, load.item());
                b.writeVarInt(load.count());
            });
            buf.writeBoolean(one.place() != null);
            if (one.place() != null) buf.writeBlockPos(one.place());
        });
        buffer.writeVarInt(people.unseen());
    }

    private static void writeOutlook(FriendlyByteBuf buffer, Outlook outlook) {
        buffer.writeBoolean(outlook.counted());
        Box box = outlook.box();
        buffer.writeCollection(box.contents(), (buf, good) -> {
            writeItem(buf, good.item());
            buf.writeVarInt(good.count());
            buf.writeBoolean(good.foreign());
        });
        buffer.writeVarInt(box.used());
        buffer.writeVarInt(box.slots());
        buffer.writeVarInt(box.goods());
        buffer.writeVarInt(box.emeralds());
        buffer.writeVarInt(box.foreign());
        buffer.writeCollection(outlook.sales(), (buf, sale) -> {
            writeItem(buf, sale.item());
            buf.writeVarInt(sale.units());
            buf.writeVarInt(sale.box());
        });
        buffer.writeCollection(outlook.tips(), (buf, tip) -> {
            buf.writeEnum(tip.kind());
            buf.writeVarInt(tip.count());
        });
    }

    public static Snapshot readSnapshot(RegistryFriendlyByteBuf buffer) {
        // Arguments are read in the order they are written: Java evaluates them left to right.
        Room room = new Room(buffer.readBoolean(), buffer.readBoolean(), readCells(buffer), readCells(buffer), readCells(buffer),
                readCells(buffer), readCells(buffer));
        return new Snapshot(room, readPeople(buffer), buffer.readList(buf -> buf.readEnum(Problem.class)), readOutlook(buffer),
                TradesmanLedger.Snapshot.read(buffer), buffer.readVarLong());
    }

    private static People readPeople(FriendlyByteBuf buffer) {
        return new People(new Merchant(buffer.readInt(), buffer.readUtf(), buffer.readEnum(Visit.class), buffer.readEnum(Leaves.class), buffer.readBoolean()),
                buffer.readList(buf -> new Tradesman(buf.readInt(), buf.readUtf(), buf.readBoolean(), buf.readEnum(Doing.class),
                        buf.readEnum(WorkReason.class), buf.readBoolean() ? readItem(buf) : null,
                        buf.readList(b -> new Load(readItem(b), b.readVarInt())), buf.readBoolean() ? buf.readBlockPos() : null)),
                buffer.readVarInt());
    }

    private static Outlook readOutlook(FriendlyByteBuf buffer) {
        return new Outlook(buffer.readBoolean(),
                new Box(buffer.readList(buf -> new Good(readItem(buf), buf.readVarInt(), buf.readBoolean())),
                        buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt()),
                buffer.readList(buf -> new Sale(readItem(buf), buf.readVarInt(), buf.readVarInt())),
                buffer.readList(buf -> new StallTips.Tip(buf.readEnum(StallTips.Kind.class), buf.readVarInt())));
    }

    private static void writeItem(FriendlyByteBuf buffer, Item item) { buffer.writeVarInt(Item.getId(item)); }

    private static Item readItem(FriendlyByteBuf buffer) { return Item.byId(buffer.readVarInt()); }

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
    /** The door; for a stall in the open the block its token hangs on. */
    @Override public BlockPos doorPos() { return doorPos; }
    public BlockPos framePos() { return framePos; }
    public Snapshot snapshot() { return snapshot; }
    @Override public int version() { return version; }
    @Override public int mayorId() { return mayorId; }

    @Override public void broadcastChanges() {
        super.broadcastChanges();
        if (!(viewer instanceof ServerPlayer player) || village == null || stall == null || !stillValid(player)) return;
        long now = player.serverLevel().getGameTime();
        if (now < nextRefresh) return;
        nextRefresh = now + PEOPLE_REFRESH_TICKS;
        Snapshot next;
        if (now >= nextRoom) {
            nextRoom = now + ROOM_REFRESH_TICKS;
            next = look(village, stall);
        } else {
            next = look(village, stall, snapshot.room(), snapshot.outlook());
        }
        if (next.equals(snapshot)) return;
        snapshot = next;
        PacketDistributor.sendToPlayer(player, new StallRoomPayloads.Sync(frameId, next));
    }

    @Override public boolean stillValid(Player player) {
        if (stall == null) return true;
        if (village == null || village.getLevel() != player.level() || !village.getBuildings().contains(stall)) return false;
        // Opened from the Mayor: the player stands at the Mayor, not at the stall.
        if (mayor != null) return mayor.isAlive() && player.distanceToSqr(mayor) < 64.0;
        return player.distanceToSqr(doorPos.getX() + 0.5, doorPos.getY() + 0.5, doorPos.getZ() + 0.5) < 1024.0;
    }

    /** Keeps the Mayor attentive while the player looks at the stall through it. */
    @Override public boolean isForNpc(NpcEntity npc) { return mayor != null && mayor == npc; }

    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
}
