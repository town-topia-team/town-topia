package com.alex.test.village.golem.day;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.brain.DiaryMoments;
import com.alex.test.village.brain.StandClaims;
import com.alex.test.village.brain.VillagerPause;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A game of a golem day while it lasts: what the ones who play and the ones who look on share. It goes by the server's clock
 * ({@link GolemDay#tick}), not by anybody's part in it, so whoever drops out just drops out.
 *
 * <p>In memory only: after a reload there is no game, and the day is still due.
 */
public abstract class GolemGame {

    /** How much better everybody feels who was there. */
    static final float JOY = 6;

    /** By village. */
    private static final Map<UUID, GolemGame> ACTIVE = new HashMap<>();

    final UUID id = UUID.randomUUID();
    final ServerLevel level;
    final UUID village;
    final GameStrip strip;
    final long since;
    /** The villagers who look on, and where. */
    private final Map<UUID, BlockPos> watching = new HashMap<>();
    /** Goes up whenever there is something to cheer at. */
    private int cheers;
    private boolean over, held;
    private long tickedAt = Long.MIN_VALUE;
    /** Game time at which nobody is waited for any more; one begun by hand has no such time. */
    private long startsBy = Long.MAX_VALUE;
    private String why = "";
    /** A Bard has said yes; how often one was asked. */
    private boolean music;
    private int asked;
    private final Set<UUID> thanked = new HashSet<>();

    GolemGame(ServerLevel level, UUID village, GameStrip strip) {
        this.level = level;
        this.village = village;
        this.strip = strip;
        since = level.getGameTime();
    }

    // ---- all of them ----------------------------------------------------------------------------------------------

    @Nullable
    static GolemGame in(UUID village) { return ACTIVE.get(village); }

    /** Whether that is a golem with a part in a game: the ones who stand round it do not hold it up. */
    public static boolean goesThrough(Entity golem) {
        if (ACTIVE.isEmpty()) return false;
        for (GolemGame game : ACTIVE.values()) if (game.golem() == golem) return true;
        return false;
    }

    static List<GolemGame> all() { return List.copyOf(ACTIVE.values()); }

    void open() { ACTIVE.put(village, this); }

    static void forgetAll() {
        for (GolemGame game : all()) game.end("the server stopped");
        ACTIVE.clear();
    }

    // ---- what a game says -----------------------------------------------------------------------------------------

    /** Never twice at the same time: with the world frozen ({@code /tick freeze}) the server goes on, its clock does not. */
    final void tickOnce() {
        long now = level.getGameTime();
        if (now == tickedAt) return;
        tickedAt = now;
        tick();
    }

    /** Whether somebody with a part in it, last at it then, has left. While they gather it waits for one a player talks to. */
    final boolean hasLeft(NpcEntity npc, long seen, boolean gathering) {
        long now = level.getGameTime();
        return !npc.isAlive() || npc.isRemoved() || isAway(seen) && !(gathering && VillagerPause.covers(npc.getUUID(), now));
    }

    void startsBy(long gameTime) { startsBy = gameTime; }

    /** Whether they have waited long enough for the ones who are not there. */
    final boolean isLate(int gathers) { return level.getGameTime() - since > gathers || level.getGameTime() > startsBy; }

    final boolean isAway(long seen) { return level.getGameTime() - seen > 60; }

    boolean isWatchedFrom(BlockPos at) { return watching.containsValue(at); }

    /** Once a tick, from the server. */
    abstract void tick();

    /** Its people and golems are told, and everything of it is put away. */
    abstract void closed();

    /** Whether it is being played, not only gathered for. */
    abstract boolean isOn();

    /** What the ones who look on look at now. */
    abstract Vec3 lookAt();

    abstract PathfinderMob golem();

    /** Everybody with a part in the game itself. */
    abstract List<NpcEntity> players();

    public boolean isOver() { return over; }

    /** Played to its end. */
    boolean isHeld() { return held; }

    public String why() { return why; }

    int cheers() { return cheers; }

    void cheer() { cheers++; }

    void end(String reason) {
        if (over) return;
        over = true;
        why = reason;
        ACTIVE.remove(village, this);
        watching.values().forEach(at -> StandClaims.release(level, at, id));
        closed();
        if (!held) GolemDay.calledOff(this);
    }

    /** It was played to its end: the calendar goes on, and it did everybody good. */
    void finish(String how) {
        if (over) return;
        held = true;
        GolemDay.held(this);
        end(how);
    }

    // ---- those who look on ----------------------------------------------------------------------------------------

    void watches(NpcEntity npc, BlockPos at) { watching.put(npc.getUUID(), at); }

    void leaves(NpcEntity npc) {
        BlockPos at = watching.remove(npc.getUUID());
        if (at != null) StandClaims.release(level, at, id);
    }

    /** Nobody else settles down on the strip, or where somebody looks on. */
    void holdStrip() {
        watching.values().forEach(at -> StandClaims.claim(level, at, id));
        for (int ahead = 0; ahead < GameStrip.LONG; ahead++) for (int left = -1; left <= 1; left++) StandClaims.claim(level, strip.tile(ahead, left), id);
    }

    void freeStrip() {
        for (int ahead = 0; ahead < GameStrip.LONG; ahead++) for (int left = -1; left <= 1; left++) StandClaims.release(level, strip.tile(ahead, left), id);
    }

    // ---- the Bard -------------------------------------------------------------------------------------------------

    /** Nobody plays yet, and one that could not get there has not been asked again and again. */
    boolean wantsMusic() { return !over && !music && asked < 3; }

    void withMusic() {
        music = true;
        asked++;
    }

    void withoutMusic() { music = false; }

    boolean hasMusic() { return music; }

    int watchers() { return watching.size(); }

    /** Once a game for each: a little happiness, and a line for the diary. */
    void thank(NpcEntity npc, DiaryMoments.What line) {
        VillageManager home = VillageManagerRegistry.get(level.getServer()).get(village);
        if (home == null || !thanked.add(npc.getUUID())) return;
        var model = home.getModel(npc.getNpcId());
        if (model != null && model.puppet() == npc) model.brain().needs().addWellbeing(JOY);
        DiaryMoments.did(npc, line, null);
    }
}
