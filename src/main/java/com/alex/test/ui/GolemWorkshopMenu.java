package com.alex.test.ui;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.network.GolemWorkshopPayloads;
import com.alex.test.network.GolemWorkshopPayloads.Show;
import com.alex.test.village.VillageManager;
import com.alex.test.village.building.GolemWorkshopAccess;
import com.alex.test.village.building.GolemWorkshopBuilding;
import com.alex.test.village.golem.workshop.GolemWorkshopReport;
import com.alex.test.village.golem.workshop.GolemWorkshopReport.People;
import com.alex.test.village.golem.workshop.GolemWorkshopReport.Room;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * One Golem Workshop, looked at from its token or through the Mayor: the place, its Sculptors and the village's golems.
 * A real menu since 12-29; before, the window was a screen of its own that asked the server every second. What a player
 * asks for in it goes to {@link GolemWorkshopAccess#answer}.
 *
 * <p>The snapshot is sent when the window opens, right after every wish, and once a second when something changed.
 */
public final class GolemWorkshopMenu extends AbstractContainerMenu implements NpcUiMenu, WorkRoomMenu {

    private static final int REFRESH_TICKS = 20;

    /** Everything the window shows. */
    public record Snapshot(Room room, People people, Show golems) {}

    @Nullable private final VillageManager village;
    @Nullable private final GolemWorkshopBuilding shop;
    private final Player viewer;
    private final UUID frameId;
    private final BlockPos doorPos, framePos;
    /** The Mayor that opened this window from its building overview; null when opened from the token. */
    @Nullable private final MayorEntity mayor;
    /** Entity id of that Mayor on both sides, or -1. */
    private final int mayorId;
    /** Whose village it is, for a player who may only look. */
    private final String ownerName;
    private Snapshot snapshot;
    /** Bumped whenever a new snapshot arrives, so the screen knows to redraw its model. */
    private int version;
    private long nextRefresh;

    public GolemWorkshopMenu(int id, Inventory inventory, VillageManager village, GolemWorkshopBuilding shop, Snapshot snapshot, @Nullable MayorEntity mayor) {
        super(DynamicVillages.GOLEM_WORKSHOP_MENU.get(), id);
        this.village = village;
        this.shop = shop;
        this.viewer = inventory.player;
        this.frameId = shop.getItemFrameId();
        this.doorPos = shop.getDoorPos();
        this.framePos = shop.getItemFramePos();
        this.mayor = mayor;
        this.mayorId = mayor == null ? -1 : mayor.getId();
        this.ownerName = village.claim().ownerName();
        this.snapshot = snapshot;
        this.nextRefresh = village.getLevel().getGameTime() + REFRESH_TICKS;
    }

    public GolemWorkshopMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        super(DynamicVillages.GOLEM_WORKSHOP_MENU.get(), id);
        this.village = null;
        this.shop = null;
        this.mayor = null;
        this.viewer = inventory.player;
        this.frameId = buffer.readUUID();
        this.doorPos = buffer.readBlockPos();
        this.framePos = buffer.readBlockPos();
        this.snapshot = readSnapshot(buffer);
        this.mayorId = buffer.readVarInt();
        this.ownerName = buffer.readUtf();
    }

    public static void writeOpeningData(RegistryFriendlyByteBuf buffer, VillageManager village, GolemWorkshopBuilding shop, Snapshot snapshot, @Nullable MayorEntity mayor) {
        buffer.writeUUID(shop.getItemFrameId());
        buffer.writeBlockPos(shop.getDoorPos());
        buffer.writeBlockPos(shop.getItemFramePos());
        writeSnapshot(buffer, snapshot);
        buffer.writeVarInt(mayor == null ? -1 : mayor.getId());
        buffer.writeUtf(village.claim().ownerName());
    }

    /** Server: the workshop as it is now. */
    public static Snapshot look(ServerPlayer player, VillageManager village, GolemWorkshopBuilding shop) {
        return new Snapshot(GolemWorkshopReport.room(village, village.getLevel(), shop), GolemWorkshopReport.people(village, shop), GolemWorkshopAccess.golems(player, village));
    }

    public static void writeSnapshot(RegistryFriendlyByteBuf buffer, Snapshot snapshot) {
        GolemWorkshopReport.write(buffer, snapshot.room());
        GolemWorkshopReport.write(buffer, snapshot.people());
        snapshot.golems().write(buffer);
    }

    public static Snapshot readSnapshot(RegistryFriendlyByteBuf buffer) {
        return new Snapshot(GolemWorkshopReport.readRoom(buffer), GolemWorkshopReport.readPeople(buffer), Show.read(buffer));
    }

    /** Client: a new snapshot from the server. */
    public void applySnapshot(Snapshot next) {
        snapshot = next;
        version++;
    }

    @Override public UUID frameId() { return frameId; }
    /** The door; for a yard the block its token hangs on. */
    @Override public BlockPos doorPos() { return doorPos; }
    public String ownerName() { return ownerName; }
    public BlockPos framePos() { return framePos; }
    public Snapshot snapshot() { return snapshot; }
    @Override public int version() { return version; }
    @Override public int mayorId() { return mayorId; }

    /** Server: the village this workshop is in. */
    @Nullable public VillageManager village() { return village; }

    @Override public void broadcastChanges() {
        super.broadcastChanges();
        if (viewer instanceof ServerPlayer player && village != null && player.serverLevel().getGameTime() >= nextRefresh) refresh(player);
    }

    /** Server: looks again, and sends it when something changed. */
    public void refresh(ServerPlayer player) {
        if (village == null || shop == null || !stillValid(player)) return;
        nextRefresh = player.serverLevel().getGameTime() + REFRESH_TICKS;
        Snapshot next = look(player, village, shop);
        if (next.equals(snapshot)) return;
        snapshot = next;
        PacketDistributor.sendToPlayer(player, new GolemWorkshopPayloads.Sync(frameId, next));
    }

    @Override public boolean stillValid(Player player) {
        if (shop == null) return true;
        if (village == null || village.getLevel() != player.level() || !village.getBuildings().contains(shop)) return false;
        // Opened from the Mayor: the player stands at the Mayor, not at the workshop.
        if (mayor != null) return mayor.isAlive() && player.distanceToSqr(mayor) < 64.0;
        return player.distanceToSqr(doorPos.getX() + 0.5, doorPos.getY() + 0.5, doorPos.getZ() + 0.5) < 1024.0;
    }

    /** Keeps the Mayor attentive while the player looks at the workshop through it. */
    @Override public boolean isForNpc(NpcEntity npc) { return mayor != null && mayor == npc; }

    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
}
