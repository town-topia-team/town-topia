package com.alex.test.town;

import com.alex.test.Tr;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.network.MayorBookPayloads;
import com.alex.test.ui.HouseRoomMenu;
import com.alex.test.ui.MayorStatsMenu;
import com.alex.test.village.VillageManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The small mark on the Mayor's Book: yellow for a problem of the village the player stands in that they have not seen
 * yet. It goes once they looked at the Overview, solved or not, and the same problem never marks again: a mark that
 * stays on for weeks would teach players to ignore it. Green for a first step ({@link FirstStep}) just finished, gone
 * once they looked at the Guide tab. The third mark hangs above the Mayor's head while it has a gift this player has not
 * collected ({@link MayorBook#gifts}), and chat says so once per player and village. Checked every 5 seconds; each player is told only when their own mark changes.
 */
public final class MayorBookMarks {

    private static final int CHECK_TICKS = 100;

    /** What each player's game was last told ({@link MayorBookPayloads.Mark}); absent = no mark. */
    private static final Map<UUID, MayorBookPayloads.Mark> TOLD = new HashMap<>();

    private MayorBookMarks() {}

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % CHECK_TICKS != 0) return;
        // Worked out once per village, however many players stand in it.
        Map<VillageManager, Set<String>> problems = new IdentityHashMap<>();
        long now = server.overworld().getGameTime();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            VillageManager village = player.isSpectator() ? null : MayorBook.villageAround(player);
            int giver = giver(player, village);
            if (village != null && !showsMark(player)) {
                // Nothing of theirs shows the mark: no problems worked out. Only their first visit is noted, as before.
                noteFirstVisit(player, village);
                village = null;
            }
            tell(player, village == null ? new MayorBookPayloads.Mark(false, false, giver) : markFor(player, village,
                    problems.computeIfAbsent(village, each -> VillageProblems.lasting(each, now)), giver));
        }
    }

    /**
     * Where the mark is drawn: on the Mayor's Book (anywhere in the inventory, the other hand included) and on the tabs
     * of the Mayor's window, which opens at the Mayor without a Book too.
     */
    private static boolean showsMark(ServerPlayer player) {
        return MayorBook.carries(player) || player.containerMenu instanceof MayorStatsMenu;
    }

    /**
     * What {@link #markFor} notes for a player who does not carry the Book: what the village had done when they first
     * came ({@link MayorBookData#newSteps}), so steps finished before they take the Book still mark it. The village's
     * steps are ticked every time, Book or not: one done and undone again stays ticked ({@link FirstStep}).
     */
    private static void noteFirstVisit(ServerPlayer player, VillageManager village) {
        if (village.isAwaitingInitialize() || !MayorBook.hasWorkingHall(village)) return;
        MayorBookData data = MayorBookData.get(player.server);
        int done = data.tickSteps(village);
        if (!data.knowsFirstVisit(player, village.getVillageId())) data.newSteps(player, village, done);
    }

    private static MayorBookPayloads.Mark markFor(ServerPlayer player, VillageManager village, Set<String> problems, int giver) {
        // Still being built after a world load: it has no buildings or villagers yet, so nothing can be told.
        // Without a working Town Hall the window cannot open, so a mark could never be looked at and cleared.
        if (village.isAwaitingInitialize() || !MayorBook.hasWorkingHall(village)) return MayorBookPayloads.Mark.NONE;
        MayorBookData data = MayorBookData.get(player.server);
        // Asked even while the list is hidden: it also notes what the village had done when the player first came.
        boolean step = data.newSteps(player, village, data.tickSteps(village)) != 0;
        return new MayorBookPayloads.Mark(!data.hasSeen(player, village.getVillageId(), problems),
                step && !data.stepsHidden(player), giver);
    }

    /**
     * The Mayor who has something for this player, or -1. Only one whose window opens: not while the hall is broken or
     * the village wakes up. The first time it is also said in chat.
     */
    private static int giver(ServerPlayer player, @Nullable VillageManager village) {
        if (village == null) return -1;
        MayorBook.Gifts gifts = MayorBook.gifts(player, village);
        if (!gifts.any() || village.isAwaitingInitialize() || !MayorBook.hasWorkingHall(village)) return -1;
        MayorEntity mayor = HouseRoomMenu.mayorOf(player.serverLevel(), village);
        if (mayor == null) return -1;
        if (MayorBookData.get(player.server).tellGifts(player, village.getVillageId())) {
            Component what = gifts.book() && gifts.board()
                    ? Tr.c("chat.dynamicvillages.mayor.gifts.both", "the Mayor's Book and the Village Board")
                    : gifts.book() ? Tr.c("chat.dynamicvillages.mayor.gifts.book", "the Mayor's Book")
                    : Tr.c("chat.dynamicvillages.mayor.gifts.board", "the Village Board");
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.mayor.gifts",
                    "[Village] The Mayor has something for you: %s.", what)
                    .withStyle(ChatFormatting.GOLD));
        }
        return mayor.getId();
    }

    /** The player's own mark again, at once, after they looked at something or changed their mind. */
    static void refresh(ServerPlayer player) {
        VillageManager village = player.isSpectator() ? null : MayorBook.villageAround(player);
        tell(player, village == null ? MayorBookPayloads.Mark.NONE : markFor(player, village,
                VillageProblems.lasting(village, player.server.overworld().getGameTime()), giver(player, village)));
    }

    private static void tell(ServerPlayer player, MayorBookPayloads.Mark mark) {
        MayorBookPayloads.Mark before = TOLD.getOrDefault(player.getUUID(), MayorBookPayloads.Mark.NONE);
        if (mark.equals(before)) return;
        TOLD.put(player.getUUID(), mark);
        PacketDistributor.sendToPlayer(player, mark);
    }

    /** The player has the Overview in front of them: what it lists is seen, and the mark goes at once. */
    public static void sawOverview(ServerPlayer player, int mayorId) {
        MayorEntity mayor = MayorBook.looking(mayorId, player);
        VillageManager village = mayor == null ? null : mayor.resolveManager();
        if (!MayorBook.belongs(player, village) || !(player.containerMenu instanceof MayorStatsMenu menu)) return;
        MayorBookData data = MayorBookData.get(player.server);
        Set<String> problems = VillageProblems.lasting(village, player.server.overworld().getGameTime());
        Set<String> unlisted = new java.util.HashSet<>(problems);
        unlisted.removeAll(menu.problemsListed());
        if (!data.hasSeen(player, village.getVillageId(), unlisted)) {
            // It came up while the window stood open on another tab: open it again with the village as it is now.
            MayorBook.reopen(player, mayor);
            return;
        }
        data.markSeen(player, village.getVillageId(), menu.problemsListed());
        data.looked(player, village.getVillageId(), player.serverLevel().getDayTime());
        refresh(player);
    }

    /** The player has the first steps in front of them: the finished ones it lists are seen. */
    public static void sawSteps(ServerPlayer player, int mayorId) {
        MayorEntity mayor = MayorBook.looking(mayorId, player);
        VillageManager village = mayor == null ? null : mayor.resolveManager();
        if (!MayorBook.belongs(player, village) || !(player.containerMenu instanceof MayorStatsMenu menu)
                || !menu.byBook()) return;
        MayorBookData data = MayorBookData.get(player.server);
        int done = data.tickSteps(village);
        if ((done & ~menu.stepsDone()) != 0) {
            // Finished while the window stood open: the page in front of them gets it too.
            menu.applySteps(done, menu.stepsNew() | data.newSteps(player, village, done));
            PacketDistributor.sendToPlayer(player, new MayorBookPayloads.Steps(mayorId, done, menu.stepsNew()));
        }
        data.sawSteps(player, village, done);
        refresh(player);
    }

    /** "Hide" on the first steps, or bringing them back: this player's own choice, no Mayor needed. */
    public static void hideSteps(ServerPlayer player, boolean hidden) {
        MayorBookData.get(player.server).setStepsHidden(player, hidden);
        refresh(player);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        TOLD.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        TOLD.clear();
        VillageProblems.clear();
    }
}
