package com.alex.test.village.brain;

import com.alex.test.DynamicVillages;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillagerModel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.event.TickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static com.alex.test.village.brain.TavernLifeBalance.*;

/**
 * R8: a dice game round one tavern table (plan: docs/features/village-life/2026-12-19-livelier-tavern.plan.md).
 * Two to four seated guests ({@link TavernTables#roundTable}) lean in, throw one after the other, and the round's highest
 * number cheers while the others groan; one to three rounds.
 *
 * <p>The whole game is rolled when it is made: every number and so its length. What a player does is a pure function
 * of the time since the start ({@link Game#stateAt}), so all of them switch on the same ticks without talking to each
 * other, and the last round's winner is always the game's winner. {@link TavernLife} plays it on real guests;
 * {@code /vtest tavern dice} runs a game on any seated villagers from the server tick ({@link #TESTS}).
 *
 * <p>One player gone (called away, stood up, hit) ends the game for all. Server thread only; nothing is saved.
 */
@Mod.EventBusSubscriber(modid = DynamicVillages.MODID)
public final class TavernDice {

    /** One round: lean in, a turn each, then the cheer and the groans. */
    static final class Game {
        @Nullable final UUID tavernId;
        /** Clockwise round the table; {@code models} is empty for a test game. */
        final List<NpcEntity> players;
        final List<VillagerModel> models;
        final long startAt;
        /** [round][player]: 1-6, one highest in each round. */
        final int[][] rolls;
        boolean decided, ok, over, written;

        Game(@Nullable UUID tavernId, List<NpcEntity> players, List<VillagerModel> models, long startAt, int[][] rolls) {
            this.tavernId = tavernId; this.players = players; this.models = models; this.startAt = startAt; this.rolls = rolls;
        }

        int roundTicks() { return DICE_IN_TICKS + players.size() * DICE_TURN_TICKS + DICE_REACT_TICKS; }
        long endAt() { return startAt + (long) rolls.length * roundTicks(); }

        int winner(int round) {
            int best = 0;
            for (int i = 1; i < players.size(); i++) if (rolls[round][i] > rolls[round][best]) best = i;
            return best;
        }

        int roundAt(long now) { return (int) ((now - startAt) / roundTicks()); }

        /** What this player does now; null before the start and after the last round. A new player opens each round. */
        @Nullable
        VillagerAnimationState stateAt(int player, long now) {
            if (now < startAt || now >= endAt()) return null;
            int round = roundAt(now), n = players.size();
            int t = (int) ((now - startAt) % roundTicks()) - DICE_IN_TICKS;
            if (t < 0) return VillagerAnimationState.TAVERN_DICE_IN;
            int turn = t / DICE_TURN_TICKS;
            if (turn >= n)
                return winner(round) == player ? VillagerAnimationState.TAVERN_DICE_WIN : VillagerAnimationState.TAVERN_DICE_GROAN;
            int mine = Math.floorMod(player - round, n);
            if (mine == turn && t % DICE_TURN_TICKS < DICE_THROW_TICKS) return VillagerAnimationState.TAVERN_DICE_THROW;
            return mine <= turn ? VillagerAnimationState.TAVERN_DICE_WATCH : VillagerAnimationState.TAVERN_DICE_IN;
        }

        /** Everyone still there, on their chairs and not doing something else. */
        boolean allThere(long now) {
            for (int i = 0; i < players.size(); i++) {
                NpcEntity n = players.get(i);
                if (!n.isAlive() || n.isRemoved() || !n.isChairSeated() || n.isSleeping() || n.isEating()) return false;
                if (!models.isEmpty() && (models.get(i).puppet() != n || !TavernMoments.guestAt(models.get(i), tavernId))) return false;
            }
            return true;
        }
    }

    /** Guest id -> its game, from choosing it until it ends (or is called off). */
    private static final Map<UUID, Game> GAMES = new HashMap<>();
    /** Guest id -> {night, games that night} ({@link TavernLifeBalance#DICE_PER_NIGHT} a night; 12-21 plan R5). */
    private static final Map<UUID, long[]> PLAYED = new HashMap<>();

    private TavernDice() {}

    static boolean inGame(UUID npcId) { return GAMES.containsKey(npcId); }

    /** Played as often tonight as a guest may ({@link TavernLifeBalance#DICE_PER_NIGHT}). */
    static boolean playedTonight(UUID npcId, long night) { return TavernMoments.tonight(PLAYED, npcId, night) >= DICE_PER_NIGHT; }

    static boolean gameAt(UUID tavernId) {
        for (Game g : GAMES.values()) if (tavernId.equals(g.tavernId)) return true;
        return false;
    }

    /** One of the dice clips. */
    static boolean isDice(VillagerAnimationState s) {
        return switch (s) {
            case TAVERN_DICE_IN, TAVERN_DICE_WATCH, TAVERN_DICE_THROW, TAVERN_DICE_WIN, TAVERN_DICE_GROAN -> true;
            default -> false;
        };
    }

    /** Reserves these guests (in order round the table) for a game starting at {@code startAt}. */
    static void begin(ServerLevel level, UUID tavernId, List<VillagerModel> models, long startAt) {
        List<NpcEntity> players = new ArrayList<>();
        for (VillagerModel m : models) players.add(m.puppet());
        Game g = new Game(tavernId, players, List.copyOf(models), startAt, rollGame(level.getRandom(), players.size()));
        for (VillagerModel m : models) {
            GAMES.put(m.npcId, g);
            m.brain().diary().log(String.format("%s DICE with %d others (%d rounds, %d s)", VillagerDiary.ts(level),
                    models.size() - 1, g.rolls.length, (g.endAt() - g.startAt) / 20));
        }
    }

    /**
     * All numbers of a game. Two play to one or two won rounds (1-3 rounds), more play one or two rounds. Either way the
     * last round's winner has won as many rounds as anyone, so the last cheer on the screen is the game's winner.
     */
    static int[][] rollGame(RandomSource random, int players) {
        List<int[]> rounds = new ArrayList<>();
        int[] won = new int[players];
        int target = 1 + random.nextInt(2);
        while (true) {
            int[] r = new int[players];
            int best, ties;
            do {   // one highest number a round: nobody shares a win
                best = 0;
                ties = 0;
                for (int i = 0; i < players; i++) r[i] = 1 + random.nextInt(6);
                for (int i = 1; i < players; i++) if (r[i] > r[best]) best = i;
                for (int i = 0; i < players; i++) if (r[i] == r[best]) ties++;
            } while (ties > 1);
            rounds.add(r);
            if (++won[best] >= target || players > 2 && rounds.size() >= target) return rounds.toArray(new int[0][]);
        }
    }

    /** Chosen and not started yet: nothing else starts. Never started (a brain missed its ticks): called off. */
    static boolean waiting(NpcEntity npc, long now) {
        Game g = GAMES.get(npc.getUUID());
        if (g == null || g.decided && g.ok) return false;
        if (now > g.startAt + 2) { drop(g); return false; }
        return true;
    }

    /** On the start tick the first player to ask checks all are still free and still round the table, for all. */
    @Nullable
    static VillagerAnimationState due(NpcEntity npc, long now) {
        Game g = GAMES.get(npc.getUUID());
        if (g == null || now < g.startAt) return null;
        if (!g.decided) {
            g.decided = true;
            g.ok = g.allThere(now) && npc.level() instanceof ServerLevel sl
                    && TavernTables.roundTable(sl, g.players.get(0), g.players).size() == g.players.size();
            for (NpcEntity n : g.players) g.ok &= TavernLife.mayStart(n);
            if (!g.ok) { drop(g); return null; }
            long night = TavernLife.night(npc.level());
            for (NpcEntity n : g.players) TavernMoments.countTonight(PLAYED, n.getUUID(), night);
        }
        if (!g.ok || now > g.startAt + 2) return null;
        prepare(g, g.players.indexOf(npc), now);
        return g.stateAt(g.players.indexOf(npc), now);
    }

    /** While playing: what this guest does now, or null when the game is over or was broken off. */
    @Nullable
    static VillagerAnimationState stateNow(NpcEntity npc, long now) {
        Game g = GAMES.get(npc.getUUID());
        if (g == null || !g.ok) return null;
        if (now >= g.endAt() || !g.allThere(now)) { drop(g); return null; }
        int me = g.players.indexOf(npc);
        VillagerAnimationState s = g.stateAt(me, now);
        if (s != npc.getAnimation()) prepare(g, me, now);
        if (!g.written && g.roundAt(now) == g.rolls.length - 1
                && (s == VillagerAnimationState.TAVERN_DICE_WIN || s == VillagerAnimationState.TAVERN_DICE_GROAN)) {
            g.written = true;
            writeDiaries(g);
        }
        return s;
    }

    /** The number its throw of this round shows, and its seat (which of the two watch loops it plays). */
    private static void prepare(Game g, int player, long now) {
        g.players.get(player).setTavernDie(g.rolls[g.roundAt(now)][player], player);
    }

    private static void writeDiaries(Game g) {
        int w = g.winner(g.rolls.length - 1);
        NpcEntity winner = g.players.get(w);
        long dayTime = winner.level().getDayTime();
        for (int i = 0; i < g.players.size(); i++) {
            NpcEntity n = g.players.get(i);
            NpcEntity other = i == w ? g.players.get((w + 1) % g.players.size()) : winner;
            DiaryBook.add(n, dayTime, "DO", "DICE", i == w ? "WON" : "LOST", TavernMoments.nameJson(other));
        }
    }

    /** The sounds of a dice clip, {@code t} ticks after it started: the rattle, the bounces, the winner, one groan; softer near a sleeper (asked only when one plays). */
    static void sounds(ServerLevel level, NpcEntity npc, VillagerAnimationState playing, long t, BooleanSupplier quiet) {
        RandomSource random = npc.getRandom();
        switch (playing) {
            case TAVERN_DICE_THROW -> {
                for (int k : DICE_RATTLE_TICKS) if (t == k) play(level, npc, quiet, SoundEvents.BONE_BLOCK_HIT, DICE_RATTLE_VOLUME, 1.6f + random.nextFloat() * 0.3f);
                for (int i = 0; i < DICE_BOUNCE_TICKS.length; i++) if (t == DICE_BOUNCE_TICKS[i])
                    play(level, npc, quiet, SoundEvents.BONE_BLOCK_HIT, DICE_BOUNCE_VOLUME / (i + 1), 1.3f + 0.15f * i);
            }
            case TAVERN_DICE_WIN -> {
                if (t == DICE_CHEER_TICK) play(level, npc, quiet, SoundEvents.VILLAGER_CELEBRATE, DICE_CHEER_VOLUME, 1.0f + random.nextFloat() * 0.15f);
            }
            case TAVERN_DICE_GROAN -> {
                if (t == DICE_GROAN_TICK && random.nextInt(2) == 0)
                    play(level, npc, quiet, SoundEvents.VILLAGER_NO, DICE_GROAN_VOLUME, 0.8f + random.nextFloat() * 0.1f);
            }
            default -> { }
        }
    }

    private static void play(ServerLevel level, NpcEntity npc, BooleanSupplier quiet, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, npc.getX(), npc.getY(), npc.getZ(), sound, SoundSource.NEUTRAL,
                volume * (quiet.getAsBoolean() ? NEAR_SLEEPER_VOLUME : 1f), pitch);
    }

    /** A player's clip was cut, or it left: the game is over for all (the others sit back on their next tick). */
    static void done(NpcEntity npc) {
        Game g = GAMES.get(npc.getUUID());
        if (g != null) drop(g);
    }

    private static void drop(Game g) {
        for (NpcEntity n : g.players) GAMES.remove(n.getUUID(), g);
    }

    /** Games whose players never ticked again (the tavern unloaded). */
    static void sweep(long now) {
        GAMES.values().removeIf(g -> now > g.endAt() + 100 || now < g.startAt - 100);
    }

    // ---- /vtest tavern dice: a game on any seated villagers, run from the server tick ---------------------------

    private static final class Test {
        final Game game;
        final VillagerAnimationState[] shown;
        final long[] since;

        Test(Game game) {
            this.game = game;
            shown = new VillagerAnimationState[game.players.size()];
            since = new long[game.players.size()];
        }
    }

    private static final List<Test> TESTS = new ArrayList<>();

    /** Starts a test game now; returns its length in ticks. */
    static long startTest(ServerLevel level, List<NpcEntity> players) {
        for (NpcEntity n : players) endTest(n);
        long now = level.getGameTime();
        Game g = new Game(null, List.copyOf(players), List.of(), now + 1, rollGame(level.getRandom(), players.size()));
        for (NpcEntity n : players) TavernLife.holdTankard(n, g.endAt() + 40);
        TESTS.add(new Test(g));
        return g.endAt() - now;
    }

    /** Ends the test game this villager plays in; false when it plays none. */
    static boolean endTest(NpcEntity npc) {
        for (Test t : TESTS) if (t.game.players.contains(npc)) {
            t.game.over = true;
            return true;
        }
        return false;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (TESTS.isEmpty()) return;
        for (Iterator<Test> it = TESTS.iterator(); it.hasNext(); ) if (!tickTest(it.next())) it.remove();
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        TESTS.clear();
        GAMES.clear();
        PLAYED.clear();
        TavernMoments.clear();
        TavernLife.clear();
        TavernReactions.clear();
        TavernTables.clear();
    }

    /** {@code /vtest tavern reset}: everyone may play again tonight. */
    static void forgetPlayed() { PLAYED.clear(); }

    private static boolean tickTest(Test test) {
        Game g = test.game;
        if (!(g.players.get(0).level() instanceof ServerLevel level)) return false;
        long now = level.getGameTime();
        if (now < g.startAt) return !g.over;
        boolean on = !g.over && now < g.endAt() && g.allThere(now);
        for (int i = 0; on && i < g.players.size(); i++)   // something else took a player over: stop there
            on = test.shown[i] == null || g.players.get(i).getAnimation() == test.shown[i];
        for (int i = 0; i < g.players.size(); i++) {
            NpcEntity npc = g.players.get(i);
            if (!on) {
                if (npc.isAlive() && isDice(npc.getAnimation()))
                    npc.setAnimation(npc.isChairSeated() ? VillagerAnimationState.CHAIR_SIT : VillagerAnimationState.IDLE);
                continue;
            }
            VillagerAnimationState s = g.stateAt(i, now);
            if (s != test.shown[i]) {
                prepare(g, i, now);
                npc.setAnimation(s);
                test.shown[i] = s;
                test.since[i] = now;
            }
            sounds(level, npc, s, now - test.since[i], () -> false);
        }
        return on;
    }
}
