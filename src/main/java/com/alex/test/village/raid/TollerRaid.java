package com.alex.test.village.raid;

import com.alex.test.DynamicVillages;
import com.alex.test.Tr;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.raid.toller.TollerMath;
import com.alex.test.village.raid.toller.TollerRules;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One coming of the Toller, from his rising to his end (docs/features/raids/2026-12-28-toller-piece-2.plan.md, act one). Four
 * wrong notes: he is beaten. Half the way to the bell walked: he has won. The bar at the top and the chat lines are made here.
 * Not saved yet. Server only.
 */
public final class TollerRaid {

    /** The bar's name; the client knows it by this and draws the bell with its cracks (client/TollerBar). */
    public static final String BAR_KEY = "entity.towntopia.toller";
    private static final int LOOK_FOR_PLAYERS = 20;

    private final VillageManager village;
    private final double way, toWin;
    private final long begun;
    private final ServerBossEvent bar = new ServerBossEvent(Component.translatable(BAR_KEY), BossEvent.BossBarColor.GREEN, BossEvent.BossBarOverlay.NOTCHED_6);
    /** Who stands with him, or stood with him when he went on: they would go with him. */
    private final Map<UUID, String> taken = new LinkedHashMap<>();
    private double walked;
    private boolean over;

    private TollerRaid(ServerLevel level, VillageManager village, double way) {
        this.village = village;
        this.way = way;
        this.toWin = TollerRules.toWin(way);
        this.begun = level.getGameTime();
        bar.setProgress(0);
    }

    /** He rises far enough out of the village and sets off; null: there is no way for him to its bell. */
    @Nullable
    public static Toller begin(ServerLevel level, VillageManager village) {
        Toller toller = DynamicVillages.TOLLER.get().create(level);
        if (toller == null) return null;
        TollerWalk walk = new TollerWalk(toller, village);
        TollerWalk.Start start = walk.start(level);
        BlockPos to = walk.goal(level);
        if (start == null || to == null) return null;
        BlockPos at = start.at();
        float yaw = (float) (Mth.atan2(to.getZ() - at.getZ(), to.getX() - at.getX()) * Mth.RAD_TO_DEG) - 90;
        toller.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0);
        toller.setYHeadRot(yaw);
        toller.setYBodyRot(yaw);
        return begin(level, village, toller, start.way(), to) ? toller : null;
    }

    /** The same with one who stands where he is to rise already. */
    public static boolean beginHere(ServerLevel level, VillageManager village, Toller toller) {
        TollerWalk walk = new TollerWalk(toller, village);
        BlockPos to = walk.goal(level);
        if (to == null) return false;
        double way = walk.length(level, toller.blockPosition());
        return begin(level, village, toller, way > 0 ? way : 1.2 * Math.sqrt(toller.blockPosition().distSqr(to)), to);
    }

    private static boolean begin(ServerLevel level, VillageManager village, Toller toller, double way, BlockPos to) {
        TollerRaid raid = new TollerRaid(level, village, way);
        toller.play(village, raid);
        if (!level.addFreshEntity(toller)) return false;
        raid.watch(level);
        RaidMessages.important(village, level, RaidMessages.MARK_ATTACK, ChatFormatting.RED,
                Tr.c("chat.dynamicvillages.toller.comes", "The Toller has risen %s. Strike his bell while it hangs open!",
                        RaidMessages.toward(RaidMessages.compass(to, toller.blockPosition()))), null);
        DynamicVillages.LOGGER.info("[Toller] rises at {}: {} blocks to the bell, wins after {}, {} a step", toller.blockPosition().toShortString(),
                number(way), number(raid.toWin), String.format(Locale.ROOT, "%.2f", raid.step()));
        return true;
    }

    /** Blocks he walks in a beat. */
    public double step() {
        return TollerRules.step(toWin);
    }

    public void tick(ServerLevel level, Toller toller) {
        bar.setProgress((float) toller.cracks() / TollerMath.CLANGS);
        if (level.getGameTime() % LOOK_FOR_PLAYERS == 0) watch(level);
    }

    private void watch(ServerLevel level) {
        List<ServerPlayer> now = RaidMessages.audience(village, level);
        Set<ServerPlayer> gone = new HashSet<>(bar.getPlayers());
        now.forEach(gone::remove);
        gone.forEach(bar::removePlayer);
        now.forEach(bar::addPlayer);
    }

    /** He has got on by so many blocks. */
    public void walked(double blocks) {
        walked += blocks;
    }

    public boolean isHalfway() {
        return walked >= toWin;
    }

    /** He is beaten, has won or gave it up: nothing can change that any more. */
    public boolean isOver() {
        return over;
    }

    /** That one has reached him and stands bowed. */
    public void reached(NpcEntity npc) {
        if (!over) taken.put(npc.getUUID(), npc.getName().getString());
    }

    /** That one was woken. */
    public void freed(NpcEntity npc) {
        if (!over) taken.remove(npc.getUUID());
    }

    /** The fourth wrong note. */
    public void beaten(ServerLevel level) {
        if (over) return;
        over = true;
        RaidMessages.result(village, level, RaidMessages.MARK_WIN, ChatFormatting.GREEN,
                Tr.c("chat.dynamicvillages.toller.beaten", "The Toller is beaten. His bell is cracked and the ground takes him back."));
        log(level, "beaten");
    }

    /** Half the way is his. */
    public void won(ServerLevel level) {
        if (over) return;
        over = true;
        RaidMessages.result(village, level, RaidMessages.MARK_DEATH, ChatFormatting.RED, taken.isEmpty()
                ? Tr.c("chat.dynamicvillages.toller.won.nobody", "The Toller has won, but nobody stood with him. He took no one.")
                : Tr.c("chat.dynamicvillages.toller.won", "The Toller has won. He took %s: %s", taken.size(), String.join(", ", taken.values())));
        log(level, "won, took " + taken.size());
    }

    /** No way to the bell at all. */
    public void givenUp(ServerLevel level) {
        if (over) return;
        over = true;
        RaidMessages.result(village, level, RaidMessages.MARK_WARNING, ChatFormatting.YELLOW,
                Tr.c("chat.dynamicvillages.toller.gave_up", "The Toller found no way into the village and is gone."));
        log(level, "gave up");
    }

    /** He is gone from the world, whichever way. */
    public void close() {
        bar.removeAllPlayers();
    }

    private void log(ServerLevel level, String how) {
        DynamicVillages.LOGGER.info("[Toller] {} after {} s, {} of {} blocks walked", how, (level.getGameTime() - begun) / 20, number(walked), number(toWin));
    }

    /** For the test command. */
    public String tell(ServerLevel level) {
        return (level.getGameTime() - begun) / 20 + " s, " + number(walked) + " of " + number(toWin) + " blocks walked (his way: " + number(way) + "), "
                + (taken.isEmpty() ? "nobody with him" : "with him: " + String.join(", ", taken.values())) + (over ? ", over" : "");
    }

    private static String number(double value) {
        return String.format(Locale.ROOT, "%.0f", value);
    }
}
