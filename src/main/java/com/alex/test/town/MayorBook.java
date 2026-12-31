package com.alex.test.town;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.network.MayorBookPayloads;
import com.alex.test.ui.HouseRoomMenu;
import com.alex.test.ui.MayorBookInfo;
import com.alex.test.ui.MayorStatsMenu;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.TownHallBuilding;
import com.alex.test.village.claims.ClaimRank;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;

/**
 * The Mayor's Book on the server: who may open it where, and the one place that says whether a message from the
 * Mayor's window still counts ({@link #looking}, {@link #changing}). Buying and opening rooms never ask here: they keep
 * their own rule of standing within 8 blocks of the Mayor.
 */
public final class MayorBook {

    /** Standing at the Mayor: within 8 blocks. */
    private static final double AT_MAYOR_SQR = 64.0;
    /** Still at a Town Hall: within 32 blocks of its door, as every window opened from a token. */
    private static final double AT_HALL_SQR = 1024.0;

    /** Whether the Town Hall's button opens the Mayor's window for this player, and if not, why. */
    public enum HallWay {
        /** The Mayor stands near this player: the button is as good as a click on it. */
        HERE,
        /** Farther off, for people of the village: the same window, limited as by book. */
        FAR,
        MAYOR_AWAY, NOT_YOURS, NO_OWNER,
        /** The hall does not count now (its room or door is broken) or the village is still waking up. */
        NOT_NOW;

        public boolean opens() { return this == HERE || this == FAR; }
    }

    private MayorBook() {}

    /** Anywhere in the inventory, the other hand included. */
    public static boolean carries(Player player) {
        return player.getInventory().contains(stack -> stack.is(ModItems.MAYORS_BOOK.get()));
    }

    /**
     * A village the book opens for this player: its owner, Officers and Friends, or anyone while claims are off. Not a
     * village nobody owns yet (that is claimed at the Mayor).
     */
    public static boolean belongs(ServerPlayer player, @Nullable VillageManager village) {
        if (village == null) return false;
        if (!VillageManagerRegistry.get(player.server).claimsEnabled()) return true;
        if (!village.claim().hasOwner()) return false;
        ClaimRank rank = village.claim().rankOf(player.getUUID());
        return rank == ClaimRank.OWNER || rank == ClaimRank.OFFICER || rank == ClaimRank.FRIEND;
    }

    /** The running village this player stands in and belongs to, or null. */
    @Nullable
    public static VillageManager villageAround(ServerPlayer player) {
        VillageManager village = VillageManagerRegistry.get(player.server)
                .findVillageAt(player.serverLevel(), player.blockPosition());
        return belongs(player, village) ? village : null;
    }

    /** Right click with the book: the village's window here, else the guide's pages with the reason on top. */
    public static void open(ServerPlayer player) {
        // Only from the open world: a button held down on a slow server must not build one window after another.
        if (player.isSpectator() || !carries(player) || player.containerMenu != player.inventoryMenu) return;
        ServerLevel level = player.serverLevel();
        VillageManager village = villageAround(player);
        if (village == null) {
            VillageManager paused = VillageManagerRegistry.get(player.server)
                    .findPausedVillageAt(level, player.blockPosition());
            openGuide(player, belongs(player, paused) ? MayorBookPayloads.PAUSED : MayorBookPayloads.OUTSIDE);
            return;
        }
        boolean hall = hasWorkingHall(village);
        if (village.isAwaitingInitialize() || !hall && village.isRestoringBuildings()) {
            openGuide(player, MayorBookPayloads.WAKING);
            return;
        }
        if (!hall) {
            // Its room or door is broken: the village runs on, but its Mayor speaks for nobody until it is mended.
            openGuide(player, MayorBookPayloads.HALL_BROKEN);
            return;
        }
        MayorEntity mayor = HouseRoomMenu.mayorOf(level, village);
        if (mayor == null || mayor.resolveManager() != village) {
            openGuide(player, MayorBookPayloads.MAYOR_AWAY);
            return;
        }
        openWindow(player, mayor, false);
    }

    /**
     * The way from this Town Hall to its Mayor's window ({@code mayor}: null while it is not loaded). Near the Mayor
     * anybody may, as with a click on it; farther off the rules of the book, without needing one.
     */
    public static HallWay wayFromHall(ServerPlayer player, VillageManager village, TownHallBuilding hall, @Nullable MayorEntity mayor) {
        if (mayor == null || !mayor.isAlive()) return HallWay.MAYOR_AWAY;
        if (player.distanceToSqr(mayor) < AT_MAYOR_SQR) return HallWay.HERE;
        if (VillageManagerRegistry.get(player.server).claimsEnabled() && !village.claim().hasOwner()) return HallWay.NO_OWNER;
        if (!belongs(player, village)) return HallWay.NOT_YOURS;
        if (village.isAwaitingInitialize() || !hall.isValid() || mayor.resolveManager() != village) return HallWay.NOT_NOW;
        return HallWay.FAR;
    }

    /** "Open the Mayor's window" in the Town Hall; false when it does not open now. */
    public static boolean openFromHall(ServerPlayer player, VillageManager village, TownHallBuilding hall) {
        if (player.isSpectator()) return false;
        MayorEntity mayor = HouseRoomMenu.mayorOf(player.serverLevel(), village);
        switch (wayFromHall(player, village, hall, mayor)) {
            case HERE -> {
                player.openMenu(mayor);
                mayor.markUiOpened(player);
                return true;
            }
            case FAR -> {
                openWindow(player, mayor, true);
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    /** Whether this player is still at that hall. */
    public static boolean atHall(Player player, TownHallBuilding hall) {
        return player.distanceToSqr(hall.getDoorPos().getX() + 0.5, hall.getDoorPos().getY() + 0.5, hall.getDoorPos().getZ() + 0.5) < AT_HALL_SQR;
    }

    /** The Mayor's window needs a Town Hall that counts: without one it opens neither by book nor at the Mayor. */
    static boolean hasWorkingHall(VillageManager village) {
        for (Building building : village.getBuildings()) {
            if (building instanceof TownHallBuilding && building.isValid()) return true;
        }
        return false;
    }

    private static void openGuide(ServerPlayer player, int reason) {
        PacketDistributor.sendToPlayer(player, new MayorBookPayloads.OpenGuide(reason));
    }

    /** The Mayor's window by book, or {@code byHall}. The Mayor is not told ({@code markUiOpened}): it walks on and keeps its head. */
    private static void openWindow(ServerPlayer player, MayorEntity mayor, boolean byHall) {
        player.openMenu(new MenuProvider() {
            @Override
            public Component getDisplayName() {
                return mayor.getDisplayName();
            }

            @Override
            public AbstractContainerMenu createMenu(int id, Inventory inventory, Player opener) {
                return mayor.menuFor(id, inventory, opener, !byHall, byHall);
            }

            @Override
            public void writeClientSideData(AbstractContainerMenu menu, RegistryFriendlyByteBuf buffer) {
                mayor.writeClientSideData(menu, buffer);
            }
        });
    }

    /** What the window is told about this player and the book. */
    public static MayorBookInfo infoFor(Player player, @Nullable VillageManager village, boolean byBook, boolean byHall) {
        if (!(player instanceof ServerPlayer serverPlayer)) return MayorBookInfo.none(byBook, byHall);
        MayorBookData data = MayorBookData.get(serverPlayer.server);
        boolean steps = byBook && village != null;
        int done = steps ? data.tickSteps(village) : 0;
        return new MayorBookInfo(byBook, byHall, data.hasTaken(serverPlayer),
                village == null ? -1L : data.lastLook(serverPlayer, village.getVillageId()),
                done, steps ? data.newSteps(serverPlayer, village, done) : 0, steps ? FirstStep.offIn(village) : 0,
                data.stepsHidden(serverPlayer), village != null && !com.alex.test.village.letters.VillageBoards.taken(village),
                village != null && com.alex.test.village.letters.VillageBoards.stands(village),
                village == null || com.alex.test.village.letters.VillageBoards.everybodySeen(village));
    }

    /** Whether this player stands at that Mayor. */
    public static boolean atMayor(Player player, MayorEntity mayor) {
        return mayor.isAlive() && player.distanceToSqr(mayor) < AT_MAYOR_SQR;
    }

    /**
     * Whether this player's window of that Mayor may stay open: at the Mayor, by book inside its village, or opened in
     * its Town Hall while the player is still there.
     */
    public static boolean reaches(Player player, MayorEntity mayor, MayorBookInfo how) {
        if (!how.remote()) return atMayor(player, mayor);
        if (!mayor.isAlive() || !(player instanceof ServerPlayer serverPlayer) || mayor.level() != player.level()) return false;
        VillageManager village = mayor.resolveManager();
        if (village == null || !belongs(serverPlayer, village)) return false;
        if (how.byBook()) return carries(player) && village.contains(player.blockPosition());
        return mayor.getTownHallLink() != null
                && village.getBuilding(mayor.getTownHallLink().townHallId()) instanceof TownHallBuilding hall && atHall(player, hall);
    }

    /**
     * The shared check for LOOKING: the Mayor whose window the sender has open and still reaches, at the Mayor, by
     * book or from the Town Hall; null otherwise. For answers that change nothing in a village.
     */
    @Nullable
    public static MayorEntity looking(int mayorId, Player sender) {
        if (!(sender instanceof ServerPlayer player)
                || !(player.containerMenu instanceof MayorStatsMenu menu)
                || menu.mayorId() != mayorId
                || !(player.level().getEntity(mayorId) instanceof MayorEntity mayor)
                || !reaches(player, mayor, menu.book())) {
            return null;
        }
        return mayor;
    }

    /**
     * The shared check for CHANGING how the village runs, at the Mayor or by book. It only says the window is really
     * open and in reach: EVERY caller must still ask the player's rank itself ({@code ModPayloads.mayManage},
     * {@code VillageClaims.managesPeople}, {@code VillageNames.mayRename}, {@code PerformanceSettings.mayChange}), or a
     * Friend with a book could change the village.
     */
    @Nullable
    public static MayorEntity changing(int mayorId, Player sender) {
        return looking(mayorId, sender);
    }

    /** The whole window again after a change that redraws all of it, opened the same way as before. */
    public static void reopen(ServerPlayer player, MayorEntity mayor) {
        if (!(player.containerMenu instanceof MayorStatsMenu menu) || !menu.remote()) {
            player.openMenu(mayor);
            mayor.markUiOpened(player);
        } else if (reaches(player, mayor, menu.book())) {
            openWindow(player, mayor, menu.book().byHall());
        } else {
            // The village was just given up: neither the book nor the hall opens it any more.
            player.closeContainer();
        }
    }

    /** What this village's Mayor has for this player and they have not collected: their first book, the first board. */
    record Gifts(boolean book, boolean board) {
        boolean any() {
            return book || board;
        }
    }
    
    /** A lost book can be asked for again, but only the first one is worth a mark and a word. */
    static Gifts gifts(ServerPlayer player, VillageManager village) {
        return new Gifts(!MayorBookData.get(player.server).hasTaken(player) && !carries(player),
                !com.alex.test.village.letters.VillageBoards.taken(village));
    }
    
    /** "Take the Mayor's Book" on the Overview: free, one at a time, for people of the village. */
    public static void take(ServerPlayer player, int mayorId) {
        MayorEntity mayor = looking(mayorId, player);
        // A gift is handed over by the Mayor itself, however its window was opened.
        if (mayor == null || !atMayor(player, mayor) || carries(player) || !belongs(player, mayor.resolveManager())) return;
        if (player.getInventory().getFreeSlot() < 0) {
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.mayors_book.full",
                    "Your inventory is full. Make room for the Mayor's Book first."));
            return;
        }
        if (!player.getInventory().add(new ItemStack(ModItems.MAYORS_BOOK.get()))) return;
        // The Mayor's menu has no slots, so the inventory must be sent by hand while it is open.
        player.inventoryMenu.broadcastFullState();
        player.level().playSound(null, player.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.4F, 1.0F);
        MayorBookData.get(player.server).markTaken(player);
        MayorBookMarks.refresh(player);
    }

    /** "Take the Village Board" on the Overview: the village's first one is free, once. More are crafted. */
    public static void takeBoard(ServerPlayer player, int mayorId) {
        MayorEntity mayor = looking(mayorId, player);
        VillageManager village = mayor == null || !atMayor(player, mayor) ? null : mayor.resolveManager();
        if (village == null || !belongs(player, village) || com.alex.test.village.letters.VillageBoards.taken(village)) return;
        if (!player.getInventory().add(new ItemStack(ModItems.VILLAGE_BOARD.get()))) {
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.board.full",
                    "Your inventory is full. Make room for the Village Board first."));
            return;
        }
        com.alex.test.village.letters.VillageBoards.markTaken(village);
        MayorBookMarks.refresh(player);
        player.inventoryMenu.broadcastFullState();
        player.level().playSound(null, player.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.4F, 1.0F);
        player.sendSystemMessage(Tr.c("chat.dynamicvillages.board.taken",
                "Put the Village Board up in your village and right click it."));
    }
}
