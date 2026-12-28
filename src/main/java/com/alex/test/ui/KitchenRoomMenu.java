package com.alex.test.ui;

import com.alex.test.DynamicVillages;
import com.alex.test.Tr;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.network.KitchenRoomPayloads;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.building.KitchenBuilding;
import com.alex.test.village.building.KitchenBuilding.HeatSource;
import com.alex.test.village.building.RoomStations;
import com.alex.test.village.claims.ClaimLock;
import com.alex.test.village.claims.RoomRights;
import com.alex.test.village.villagers.cook.KitchenMenu;
import com.alex.test.village.villagers.cook.KitchenRoomReport;
import com.alex.test.village.villagers.cook.KitchenRoomReport.Problem;
import com.alex.test.village.villagers.cook.settings.CookSettingsSchema;
import com.alex.test.village.villagers.cook.settings.KitchenRules;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import com.alex.test.village.villagers.settings.ProfessionSettingsChangeHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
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
import java.util.List;
import java.util.UUID;

/**
 * One Kitchen, looked at from its token or through the Mayor (12-26): its room, what it lacks, what the cooks do and
 * the dishes they may make. Only a dish's switch can be changed here, for every cook of the village at once.
 *
 * <p>The snapshot is sent when the window opens and again when the server sees it change while the window is open: the
 * cooks every second, the room, the dishes and the tips every {@link #ROOM_REFRESH_TICKS}, as those read the storage.
 */
public final class KitchenRoomMenu extends AbstractContainerMenu implements NpcUiMenu, WorkRoomMenu {

    private static final int COOKS_REFRESH_TICKS = 20;
    private static final int ROOM_REFRESH_TICKS = 100;

    /**
     * Everything the window shows. {@code counted}: the storage could be looked into, else {@code menu} is empty;
     * {@code off}: the dishes switched off; {@code maySwitch}: whether one can be switched now, see
     * {@link KitchenRules#mayWrite}.
     */
    public record Snapshot(KitchenRoomReport.Room room, List<KitchenRoomReport.Use> uses, KitchenRoomReport.Staff staff,
                           List<Problem> problems, boolean counted, KitchenMenu menu, List<Item> off, boolean maySwitch) {}

    @Nullable private final VillageManager village;
    @Nullable private final KitchenBuilding kitchen;
    private final Player viewer;
    private final UUID frameId;
    private final BlockPos doorPos;
    /** The Mayor that opened this window from its building overview; null when opened from the token. */
    @Nullable private final MayorEntity mayor;
    /** Entity id of that Mayor on both sides, or -1. */
    private final int mayorId;
    /** Whether this player may switch dishes; on the server every switch asks again ({@link #serverMayChange}). */
    private final RoomRights rights;
    private Snapshot snapshot;
    /** Bumped whenever a new snapshot arrives, so the screen knows to redraw its model. */
    private int version;
    private long nextRefresh, nextRoom;

    public KitchenRoomMenu(int id, Inventory inventory, VillageManager village, KitchenBuilding kitchen, Snapshot snapshot,
                           @Nullable MayorEntity mayor) {
        super(DynamicVillages.KITCHEN_ROOM_MENU.get(), id);
        this.village = village;
        this.kitchen = kitchen;
        this.viewer = inventory.player;
        this.frameId = kitchen.getItemFrameId();
        this.doorPos = kitchen.getDoorPos();
        this.mayor = mayor;
        this.mayorId = mayor == null ? -1 : mayor.getId();
        this.rights = RoomRights.ALL;
        this.snapshot = snapshot;
        long now = village.getLevel().getGameTime();
        this.nextRefresh = now + COOKS_REFRESH_TICKS;
        // The click itself has the room looked over again: its result is shown at the first refresh.
        this.nextRoom = nextRefresh;
    }

    public KitchenRoomMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        super(DynamicVillages.KITCHEN_ROOM_MENU.get(), id);
        this.village = null;
        this.kitchen = null;
        this.mayor = null;
        this.viewer = inventory.player;
        this.frameId = buffer.readUUID();
        this.doorPos = buffer.readBlockPos();
        this.snapshot = readSnapshot(buffer);
        this.mayorId = buffer.readVarInt();
        this.rights = RoomRights.read(buffer);
    }

    public static void writeOpeningData(RegistryFriendlyByteBuf buffer, KitchenBuilding kitchen, Snapshot snapshot,
                                        @Nullable MayorEntity mayor, RoomRights rights) {
        buffer.writeUUID(kitchen.getItemFrameId());
        buffer.writeBlockPos(kitchen.getDoorPos());
        writeSnapshot(buffer, snapshot);
        buffer.writeVarInt(mayor == null ? -1 : mayor.getId());
        rights.write(buffer);
    }

    // =========================================================================
    // Snapshot
    // =========================================================================

    /** Server: the kitchen as it is now, room, dishes and all. */
    public static Snapshot look(VillageManager village, KitchenBuilding kitchen) {
        ServerLevel level = village.getLevel();
        boolean counted = RoomStations.storageLoaded(village, level);
        return look(village, kitchen, KitchenRoomReport.room(village, level, kitchen), counted,
                counted ? KitchenMenu.of(village, level) : KitchenMenu.EMPTY);
    }

    private static Snapshot look(VillageManager village, KitchenBuilding kitchen, KitchenRoomReport.Room room,
                                 boolean counted, KitchenMenu menu) {
        KitchenRoomReport.Staff staff = KitchenRoomReport.staff(village, village.getLevel(), kitchen);
        return new Snapshot(room, KitchenRoomReport.uses(village, room), staff,
                KitchenRoomReport.problems(village, kitchen, room, staff), counted, menu,
                KitchenRoomReport.dishesOff(village), KitchenRules.mayWrite(village));
    }

    public static void writeSnapshot(FriendlyByteBuf buffer, Snapshot snapshot) {
        KitchenRoomReport.Room room = snapshot.room();
        buffer.writeBoolean(room.loaded());
        writeCells(buffer, room.floor());
        buffer.writeCollection(room.stations(), (buf, station) -> {
            buf.writeBlockPos(station.pos());
            buf.writeVarInt(station.heat() == null ? 0 : station.heat().ordinal() + 1);
            buf.writeBoolean(station.stand() != null);
            if (station.stand() != null) buf.writeBlockPos(station.stand());
        });
        writeCells(buffer, room.blocked());
        buffer.writeCollection(snapshot.uses(), (buf, use) -> {
            buf.writeBlockPos(use.station());
            buf.writeUtf(use.name());
            buf.writeVarInt(use.entityId());
        });
        KitchenRoomReport.Staff staff = snapshot.staff();
        buffer.writeCollection(staff.cooks(), (buf, cook) -> {
            buf.writeVarInt(cook.entityId());
            buf.writeUtf(cook.name());
            buf.writeVarInt(cook.level());
            buf.writeBoolean(cook.inside());
            buf.writeEnum(cook.doing());
            buf.writeEnum(cook.reason());
            buf.writeBoolean(cook.needed() != null);
            if (cook.needed() != null) KitchenMenu.writeItem(buf, cook.needed());
            buf.writeCollection(cook.list(), (steps, step) -> {
                KitchenMenu.writeItem(steps, step.dish());
                steps.writeVarInt(step.count());
                steps.writeBoolean(step.ordered());
            });
        });
        buffer.writeVarInt(staff.villagers());
        buffer.writeVarInt(staff.unseen());
        buffer.writeVarInt(staff.kitchens());
        buffer.writeCollection(snapshot.problems(), FriendlyByteBuf::writeEnum);
        buffer.writeBoolean(snapshot.counted());
        snapshot.menu().write(buffer);
        buffer.writeCollection(snapshot.off(), KitchenMenu::writeItem);
        buffer.writeBoolean(snapshot.maySwitch());
    }

    public static Snapshot readSnapshot(FriendlyByteBuf buffer) {
        // Arguments are read in the order they are written: Java evaluates them left to right.
        KitchenRoomReport.Room room = new KitchenRoomReport.Room(buffer.readBoolean(), readCells(buffer),
                buffer.readList(buf -> new KitchenRoomReport.Station(buf.readBlockPos(), heatOf(buf.readVarInt()),
                        buf.readBoolean() ? buf.readBlockPos() : null)),
                readCells(buffer));
        List<KitchenRoomReport.Use> uses = buffer.readList(buf ->
                new KitchenRoomReport.Use(buf.readBlockPos(), buf.readUtf(), buf.readVarInt()));
        List<KitchenRoomReport.Cook> cooks = buffer.readList(buf -> new KitchenRoomReport.Cook(buf.readVarInt(),
                buf.readUtf(), buf.readVarInt(), buf.readBoolean(), buf.readEnum(KitchenRoomReport.Doing.class),
                buf.readEnum(WorkReason.class), buf.readBoolean() ? KitchenMenu.readItem(buf) : null,
                buf.readList(steps -> new KitchenRoomReport.Step(KitchenMenu.readItem(steps), steps.readVarInt(),
                        steps.readBoolean()))));
        KitchenRoomReport.Staff staff = new KitchenRoomReport.Staff(cooks, buffer.readVarInt(), buffer.readVarInt(),
                buffer.readVarInt());
        return new Snapshot(room, uses, staff, buffer.readList(buf -> buf.readEnum(Problem.class)), buffer.readBoolean(),
                KitchenMenu.read(buffer), buffer.readList(KitchenMenu::readItem), buffer.readBoolean());
    }

    /** 0 is a crafting table, the rest the kinds of heat in order. */
    @Nullable private static HeatSource heatOf(int id) {
        return id <= 0 || id > HeatSource.values().length ? null : HeatSource.values()[id - 1];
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
    /** Village claims: false = this player may only look (the owner's name is in it). */
    public RoomRights rights() { return rights; }

    // =========================================================================
    // The dishes
    // =========================================================================

    /** Server: may this player switch dishes? Tells them why not. */
    public boolean serverMayChange(ServerPlayer player) {
        if (village == null || ClaimLock.mayIn(player, village, ClaimLock.Act.MANAGE)) return true;
        ClaimLock.tellManageRefused(player, village);
        return false;
    }

    /** Server: from now on the village's cooks may ({@code on}) or may never make {@code dish}. */
    public void switchDish(ServerPlayer player, Item dish, boolean on) {
        if (village == null || kitchen == null || !KitchenRoomReport.dishes().contains(dish)) return;
        ServerLevel level = village.getLevel();
        if (!KitchenRules.mayWrite(village)) {
            player.displayClientMessage(Tr.c("chat.dynamicvillages.kitchen.dish_later",
                    "Not every villager is close enough to be asked. Try again when you are in the village."), true);
            return;
        }
        ProfessionSettings.of(KitchenRules.write(village, level.getGameTime()), CookSettingsSchema.SCHEMA)
                .setAllowed(CookSettingsSchema.ALLOWED_RECIPES, BuiltInRegistries.ITEM.getKey(dish).toString(), on);
        // As a switch on a cook's own page: an idle cook sees at once whether there is work now.
        for (VillagerModel model : List.copyOf(village.getVillagers())) {
            NpcEntity body = model.puppet();
            if (body != null && body.getProfession() == Profession.COOK) ProfessionSettingsChangeHandler.onSettingsChanged(body);
        }
        // The switch shows at once; what it does to the tips follows within a second, as they count the storage.
        nextRoom = Math.min(nextRoom, level.getGameTime() + COOKS_REFRESH_TICKS);
        send(player, look(village, kitchen, snapshot.room(), snapshot.counted(), snapshot.menu()));
    }

    private void send(ServerPlayer player, Snapshot next) {
        snapshot = next;
        PacketDistributor.sendToPlayer(player, new KitchenRoomPayloads.Sync(frameId, next));
    }

    @Override public void broadcastChanges() {
        super.broadcastChanges();
        if (!(viewer instanceof ServerPlayer player) || village == null || kitchen == null || !stillValid(player)) return;
        long now = player.serverLevel().getGameTime();
        if (now < nextRefresh) return;
        nextRefresh = now + COOKS_REFRESH_TICKS;
        Snapshot next;
        if (now >= nextRoom) {
            nextRoom = now + ROOM_REFRESH_TICKS;
            next = look(village, kitchen);
        } else {
            next = look(village, kitchen, snapshot.room(), snapshot.counted(), snapshot.menu());
        }
        if (!next.equals(snapshot)) send(player, next);
    }

    @Override public boolean stillValid(Player player) {
        if (kitchen == null) return true;
        if (village == null || village.getLevel() != player.level() || !village.getBuildings().contains(kitchen)) return false;
        // Opened from the Mayor: the player stands at the Mayor, not at the Kitchen.
        if (mayor != null) return mayor.isAlive() && player.distanceToSqr(mayor) < 64.0;
        return player.distanceToSqr(doorPos.getX() + 0.5, doorPos.getY() + 0.5, doorPos.getZ() + 0.5) < 1024.0;
    }

    /** Keeps the Mayor attentive while the player looks at the Kitchen through it. */
    @Override public boolean isForNpc(NpcEntity npc) { return mayor != null && mayor == npc; }

    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
}
