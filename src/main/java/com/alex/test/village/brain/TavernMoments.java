package com.alex.test.village.brain;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.TavernBuilding;
import net.minecraft.core.BlockPos;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import static com.alex.test.village.brain.TavernLifeBalance.*;

/**
 * Moments two tavern guests share (plan: docs/features/village-life/2026-12-19-livelier-tavern.plan.md, R4: cheers).
 * Per tavern, every {@link TavernLifeBalance#MOMENT_CHECK_TICKS} a 1 in {@link TavernLifeBalance#MOMENT_CHANCE} look for
 * two free guests placed for a toast ({@link TavernTables}), picked by sociability like the dances, one pair at a time,
 * a 40-80 s pause after. Both start on one shared tick a little ahead; standing guests turn to face each other first.
 *
 * <p>The tavern is looked at from its guests' own ticks ({@link TavernLife#tick}), once per check tick. Each guest's
 * TavernLife asks {@link #due} every tick: the first of the two to ask on the start tick decides for both whether they
 * are still free, so they start together or not at all. Server thread only; nothing is saved.
 *
 * <p>R7: arm wrestling ({@link Bout}): two seated guests across one table block ({@link TavernTables#acrossTable}) start on
 * one tick, and the first of them to ask after the strain's end ({@link #wrestleEnd}) settles the winner for both.
 */
public final class TavernMoments {

    private static final class Tavern {
        long lastCheck = Long.MIN_VALUE;
        long nextAllowedAt = Long.MIN_VALUE;
        /** R5: the last song end handled, the earliest next applause and the earliest next room toast. */
        long lastSongEnd = Long.MIN_VALUE;
        long nextClapAt = Long.MIN_VALUE;
        long nextToastAt = Long.MIN_VALUE;
        /** The last look for players walking in. */
        long lastPlayerCheck = Long.MIN_VALUE;
        /** R7: the earliest next arm-wrestling bout. */
        long nextBoutAt = Long.MIN_VALUE;
        /** R8: the earliest next dice game. */
        long nextDiceAt = Long.MIN_VALUE;
        /** 12-21 plan R4: the earliest next table toast. */
        long nextTableToastAt = Long.MIN_VALUE;
        /** Standing guests plan R4: the earliest next standing clink and standing group toast. */
        long nextGroupClinkAt = Long.MIN_VALUE;
        long nextGroupToastAt = Long.MIN_VALUE;
    }

    /** One toast under way: chosen at {@code chosenAt}, starts at {@code startAt}. */
    private static final class Pair {
        final UUID tavernId;
        final VillagerModel a, b;
        final TavernTables.Match match;
        final long startAt;
        boolean decided, ok;

        Pair(UUID tavernId, VillagerModel a, VillagerModel b, TavernTables.Match match, long startAt) {
            this.tavernId = tavernId; this.a = a; this.b = b; this.match = match; this.startAt = startAt;
        }

        boolean isA(NpcEntity npc) { return a.puppet() == npc; }
        @Nullable NpcEntity other(NpcEntity npc) { return isA(npc) ? b.puppet() : a.puppet(); }
    }

    /** R7: one arm-wrestling bout under way: chosen, starts at {@code startAt}, the winner known from the start. */
    private static final class Bout {
        final UUID tavernId;
        final VillagerModel a, b;
        final long startAt, endAt;
        final boolean aWins;
        boolean decided, ok, written;

        Bout(UUID tavernId, VillagerModel a, VillagerModel b, long startAt, long endAt, boolean aWins) {
            this.tavernId = tavernId; this.a = a; this.b = b; this.startAt = startAt; this.endAt = endAt; this.aWins = aWins;
        }

        boolean isA(NpcEntity npc) { return a.puppet() == npc; }
    }

    private static final Map<ServerLevel, Map<UUID, Tavern>> TAVERNS = new WeakHashMap<>();
    /** Guest id -> its toast, from choosing it until its clip ends (or it is called off). */
    private static final Map<UUID, Pair> PAIRS = new HashMap<>();
    /** R5: song ends heard, tavern (item frame) id -> game time; set from the bard's code ({@link #songEnded}). */
    private static final Map<UUID, Long> SONG_ENDS = new HashMap<>();
    /** R5: /vtest tavern toast|clap: tavern id -> true (toast) or false (clap), handled on the next song end check. */
    private static final Map<UUID, Boolean> FORCED = new HashMap<>();
    /** R5: a guest's part in the room's reaction, started at {@code startAt} (a ripple out from the stage). */
    private record Queued(VillagerAnimationState doing, long startAt, @Nullable UUID face) {}
    private static final Map<UUID, Queued> ROOM = new HashMap<>();
    /** R5: the night each guest last wrote its toast in the diary (once a night). */
    private static final Map<UUID, Long> TOASTED = new HashMap<>();
    /** R7: guest id -> its bout, from choosing it until its win or lose clip ends (or it is called off). */
    private static final Map<UUID, Bout> BOUTS = new HashMap<>();
    /** R7: guest id -> {night, bouts that night} ({@link TavernLifeBalance#BOUTS_PER_NIGHT} a night; 12-21 plan R5). */
    private static final Map<UUID, long[]> WRESTLED = new HashMap<>();
    /** 12-21 plan R5: tavern id -> the rematch the loser asked for, started once both are free again. */
    private record Rematch(VillagerModel loser, VillagerModel winner, long at) {}
    private static final Map<UUID, Rematch> REMATCHES = new HashMap<>();

    /** How many times this guest did it on {@code night} (a {night, count} tally). */
    static int tonight(Map<UUID, long[]> tally, UUID id, long night) {
        long[] t = tally.get(id);
        return t == null || t[0] != night ? 0 : (int) t[1];
    }

    /** One more time tonight. */
    static void countTonight(Map<UUID, long[]> tally, UUID id, long night) {
        tally.put(id, new long[]{night, tonight(tally, id, night) + 1L});
    }
    /** Player id -> when it was last seen inside a tavern, once greeted there. */
    private static final Map<UUID, Long> PLAYERS_IN = new HashMap<>();
    /** A pair still listed this long after its start is gone (its clip lasts 78 ticks). */
    private static final int STALE_TICKS = 200;

    private TavernMoments() {}

    private static Tavern state(ServerLevel level, UUID tavernId) {
        return TAVERNS.computeIfAbsent(level, l -> new HashMap<>()).computeIfAbsent(tavernId, id -> new Tavern());
    }

    /** A guest's tick: once per check tick (per tavern), maybe pick a pair. */
    static void tick(Activity.Context ctx, Building venue) {
        ServerLevel level = ctx.level();
        long now = level.getGameTime();
        UUID tavernId = venue.getItemFrameId();
        heardSong(ctx, venue, tavernId, now);
        welcomePlayers(ctx, venue, tavernId, now);
        if (Math.floorMod(now + tavernId.hashCode(), MOMENT_CHECK_TICKS) != 0) return;
        Tavern t = state(level, tavernId);
        if (t.lastCheck == now) return;
        t.lastCheck = now;
        PAIRS.values().removeIf(p -> now > p.startAt + STALE_TICKS);   // pairs whose guests went away mid-toast
        ROOM.values().removeIf(q -> now > q.startAt + STALE_TICKS);   // guests that never ticked again
        BOUTS.values().removeIf(w -> now > w.startAt + BOUT_STALE_TICKS);
        TavernDice.sweep(now);
        maybeBout(ctx, venue, t, now);
        maybeDice(ctx, venue, t, now);
        maybeTableToast(ctx, venue, t, now);
        maybeGroupToast(ctx, venue, t, now);
        maybeGroupClink(ctx, venue, t, now);
        if (now < t.nextAllowedAt || busy(tavernId)) return;
        if (level.getRandom().nextInt(MOMENT_CHANCE) != 0) return;

        List<VillagerModel> free = freeGuests(ctx, venue, MOMENT_SETTLED_TICKS, LEAVE_QUIET_TICKS);
        free.removeIf(m -> !TavernLife.mayHoldTankard(m.puppet()) || !TavernLife.isTankard(m.puppet().getMainHandItem())
                || !TavernLife.mayStart(m.puppet()) || PAIRS.containsKey(m.npcId) || ROOM.containsKey(m.npcId) || playing(m.npcId));
        if (free.size() < 2) return;
        // A weighted by sociability; then B among those placed for a toast with A, weighted the same way.
        List<VillagerModel> left = new ArrayList<>(free);
        while (!left.isEmpty()) {
            VillagerModel a = pick(left, level);
            left.remove(a);
            List<VillagerModel> partners = new ArrayList<>();
            for (VillagerModel m : free) {
                if (m != a && TavernTables.match(level, a.puppet(), m.puppet()) != null) partners.add(m);
            }
            if (partners.isEmpty()) continue;
            VillagerModel b = pick(partners, level);
            begin(level, tavernId, a, b, TavernTables.match(level, a.puppet(), b.puppet()), now + CHEERS_LEAD_TICKS);
            t.nextAllowedAt = now + CHEERS_LEAD_TICKS + (long) VillagerAnimationState.getDuration(VillagerAnimationState.TAVERN_CHEERS_STAND)
                    + MOMENT_PAUSE_MIN_TICKS + level.getRandom().nextInt(MOMENT_PAUSE_MAX_TICKS - MOMENT_PAUSE_MIN_TICKS + 1);
            return;
        }
    }

    /**
     * 12-21 plan R4: two to four free guests seated round one table raise their tankards together (the room toast's clip,
     * which needs no exact seating), now and then and not only after a song. The starter is picked by sociability and raises
     * first; the others follow a few ticks apart. Played through the room's queue ({@link #roomDue}: the diary line, and
     * nobody busy by then joins).
     */
    private static void maybeTableToast(Activity.Context ctx, Building venue, Tavern t, long now) {
        ServerLevel level = ctx.level();
        if (now < t.nextTableToastAt || level.getRandom().nextInt(TABLE_TOAST_CHANCE) != 0) return;
        List<VillagerModel> free = freeGuests(ctx, venue, MOMENT_SETTLED_TICKS, LEAVE_QUIET_TICKS);
        free.removeIf(m -> !m.puppet().isChairSeated() || !TavernLife.isTankard(m.puppet().getMainHandItem())
                || !TavernLife.mayStart(m.puppet()) || PAIRS.containsKey(m.npcId) || ROOM.containsKey(m.npcId) || playing(m.npcId));
        if (free.size() < 2) return;
        List<NpcEntity> bodies = new ArrayList<>();
        for (VillagerModel m : free) bodies.add(m.puppet());
        VillagerModel starter = pick(free, level);
        List<NpcEntity> table = TavernTables.roundTable(level, starter.puppet(), bodies);
        if (table.size() < 2) return;   // the chosen one sits at no table with a free neighbour: tried again next check
        for (NpcEntity n : table) {
            int delay = n == starter.puppet() ? 0 : TABLE_TOAST_FOLLOW_MIN_TICKS + level.getRandom().nextInt(TABLE_TOAST_FOLLOW_JITTER_TICKS + 1);
            ROOM.put(n.getUUID(), new Queued(VillagerAnimationState.TAVERN_TOAST, now + CHEERS_LEAD_TICKS + delay, null));
        }
        t.nextTableToastAt = now + TABLE_TOAST_GAP_MIN_TICKS + level.getRandom().nextInt(TABLE_TOAST_GAP_MAX_TICKS - TABLE_TOAST_GAP_MIN_TICKS + 1);
    }

    // ---- Standing guests plan R4: standing group life ----------------------------------------------------

    /** Free standers holding a tankard, ready for a moment: not in a pair, not queued, not mid-doing. */
    private static List<VillagerModel> standingFree(Activity.Context ctx, Building venue) {
        List<VillagerModel> free = freeGuests(ctx, venue, MOMENT_SETTLED_TICKS, LEAVE_QUIET_TICKS);
        free.removeIf(m -> m.puppet().isChairSeated() || !TavernLife.mayHoldTankard(m.puppet())
                || !TavernLife.isTankard(m.puppet().getMainHandItem()) || !TavernLife.mayStart(m.puppet())
                || PAIRS.containsKey(m.npcId) || ROOM.containsKey(m.npcId) || playing(m.npcId));
        return free;
    }

    /** Pairs of free standers placed for a face-to-face clink (neighbouring tiles, both on the middle). */
    private static List<VillagerModel[]> standingPairs(ServerLevel level, List<VillagerModel> free) {
        List<VillagerModel[]> out = new ArrayList<>();
        for (int i = 0; i < free.size(); i++) {
            for (int j = i + 1; j < free.size(); j++) {
                TavernTables.Match m = TavernTables.match(level, free.get(i).puppet(), free.get(j).puppet());
                if (m != null && m.standing()) out.add(new VillagerModel[]{free.get(i), free.get(j)});
            }
        }
        return out;
    }

    /**
     * Two neighbours in a standing group clink tankards face to face, on their own schedule on top of the room's cheers
     * (which seldom found standers placed for it). One pair at a time per tavern, as the room's cheers.
     */
    private static void maybeGroupClink(Activity.Context ctx, Building venue, Tavern t, long now) {
        ServerLevel level = ctx.level();
        UUID tavernId = venue.getItemFrameId();
        if (now < t.nextGroupClinkAt || busy(tavernId) || level.getRandom().nextInt(GROUP_CLINK_CHANCE) != 0) return;
        List<VillagerModel[]> pairs = standingPairs(level, standingFree(ctx, venue));
        if (pairs.isEmpty()) return;
        VillagerModel[] p = pairs.get(level.getRandom().nextInt(pairs.size()));
        begin(level, tavernId, p[0], p[1], TavernTables.match(level, p[0].puppet(), p[1].puppet()), now + CHEERS_LEAD_TICKS);
        t.nextGroupClinkAt = now + GROUP_CLINK_GAP_MIN_TICKS
                + level.getRandom().nextInt(GROUP_CLINK_GAP_MAX_TICKS - GROUP_CLINK_GAP_MIN_TICKS + 1);
        long end = now + CHEERS_LEAD_TICKS + (long) VillagerAnimationState.getDuration(VillagerAnimationState.TAVERN_CHEERS_STAND);
        t.nextAllowedAt = Math.max(t.nextAllowedAt, end);
    }

    /**
     * A standing group of three or four raises its tankards together: the table toast for standers. The starter is picked by
     * sociability and raises first; free standers within talking distance of it follow a few ticks apart.
     */
    private static void maybeGroupToast(Activity.Context ctx, Building venue, Tavern t, long now) {
        ServerLevel level = ctx.level();
        if (now < t.nextGroupToastAt || level.getRandom().nextInt(GROUP_TOAST_CHANCE) != 0) return;
        List<VillagerModel> free = standingFree(ctx, venue);
        if (free.size() < GROUP_TOAST_MIN) return;
        NpcEntity starter = pick(free, level).puppet();
        List<NpcEntity> group = new ArrayList<>();
        group.add(starter);
        for (VillagerModel m : free) {
            NpcEntity n = m.puppet();
            if (n == starter || group.size() >= GROUP_MAX || Math.abs(n.getY() - starter.getY()) > 1) continue;
            double dx = n.getX() - starter.getX(), dz = n.getZ() - starter.getZ();
            if (dx * dx + dz * dz <= GROUP_TOAST_RADIUS_SQ) group.add(n);
        }
        if (group.size() < GROUP_TOAST_MIN) return;   // the chosen one stands with too few free: tried again next check
        for (NpcEntity n : group) {
            int delay = n == starter ? 0 : TABLE_TOAST_FOLLOW_MIN_TICKS + level.getRandom().nextInt(TABLE_TOAST_FOLLOW_JITTER_TICKS + 1);
            ROOM.put(n.getUUID(), new Queued(VillagerAnimationState.TAVERN_TOAST, now + CHEERS_LEAD_TICKS + delay, null));
        }
        t.nextGroupToastAt = now + GROUP_TOAST_GAP_MIN_TICKS
                + level.getRandom().nextInt(GROUP_TOAST_GAP_MAX_TICKS - GROUP_TOAST_GAP_MIN_TICKS + 1);
    }

    /** Reserves both guests; also used by {@code /vtest tavern cheers} (with a null tavern id). */
    static void begin(ServerLevel level, @Nullable UUID tavernId, VillagerModel a, VillagerModel b, TavernTables.Match match, long startAt) {
        Pair p = new Pair(tavernId, a, b, match, startAt);
        PAIRS.put(a.npcId, p);
        PAIRS.put(b.npcId, p);
        String kind = match.standing() ? "standing" : match.forA() == VillagerAnimationState.TAVERN_CHEERS_ACROSS ? "across" : "side by side";
        for (VillagerModel m : List.of(a, b)) {
            VillagerModel other = m == a ? b : a;
            if (m.puppet() != null) m.puppet().stopLooking();
            m.brain().diary().log(String.format("%s CHEERS with %s (%s)", VillagerDiary.ts(level), other.npcId.toString().substring(0, 8), kind));
        }
    }

    private static boolean busy(UUID tavernId) {
        for (Pair p : PAIRS.values()) if (tavernId.equals(p.tavernId)) return true;
        return false;
    }

    /** Between being chosen and starting: does nothing else, and a standing guest turns to face its partner. */
    static boolean waiting(NpcEntity npc, long now) {
        if (TavernDice.inGame(npc.getUUID())) return TavernDice.waiting(npc, now);
        Bout w = BOUTS.get(npc.getUUID());
        if (w != null) {
            if (w.decided && w.ok) return false;
            if (now > w.startAt + 2) { dropBout(w); return false; }   // never started (a brain missed its ticks)
            return true;
        }
        Pair p = PAIRS.get(npc.getUUID());
        if (p == null) {   // its part in the room's reaction is a few ticks off; a standing guest turns to a newcomer meanwhile
            Queued q = ROOM.get(npc.getUUID());
            if (q == null) return false;
            if (q.face() != null && npc.level() instanceof ServerLevel sl && sl.getEntity(q.face()) instanceof LivingEntity f) {
                npc.looksTo(f, REACT_LOOK_TICKS);
                if (!npc.isChairSeated())
                    turnToward(npc, (float) Math.toDegrees(Math.atan2(f.getZ() - npc.getZ(), f.getX() - npc.getX())) - 90f, STAND_TURN_PER_TICK);
            }
            return true;
        }
        if (p.decided && p.ok) return false;
        if (now > p.startAt + 2) { drop(p); return false; }   // never started (a brain missed its ticks)
        if (p.match.standing()) turnToward(npc, p.isA(npc) ? p.match.yawA() : p.match.yawB(), STAND_TURN_PER_TICK);
        return true;
    }

    /**
     * The cheers this guest plays now, or null. On the start tick the first of the two to ask checks both are still
     * free guests and either starts both or calls it off; the other gets the same answer the same tick.
     */
    @Nullable
    static VillagerAnimationState due(NpcEntity npc, long now) {
        if (TavernDice.inGame(npc.getUUID())) return TavernDice.due(npc, now);
        Bout w = BOUTS.get(npc.getUUID());
        if (w != null) return boutDue(w, npc, now);
        Pair p = PAIRS.get(npc.getUUID());
        if (p == null) return roomDue(npc, now);
        if (now < p.startAt) return null;
        if (!p.decided) {
            p.decided = true;
            NpcEntity a = p.a.puppet(), b = p.b.puppet();
            p.ok = a != null && b != null && a.isAlive() && b.isAlive() && guestAt(p.a, p.tavernId) && guestAt(p.b, p.tavernId)
                    && TavernLife.mayStart(a) && TavernLife.mayStart(b);
            if (!p.ok) { drop(p); return null; }
            if (p.match.standing()) {   // on the tile middles and facing, so the tankards meet
                settleOnTile(a, p.match.yawA());
                settleOnTile(b, p.match.yawB());
            }
            for (NpcEntity n : List.of(a, b)) DiaryBook.add(n, n.level().getDayTime(), "DO", "CHEERS");
        }
        if (!p.ok || now > p.startAt + 2) return null;
        return p.isA(npc) ? p.match.forA() : p.match.forB();
    }

    /**
     * R5: a song ended at this tavern: the band's play-through, the piano, or a bard alone finishing a piece. Called
     * from the bard's code (any thread the server ticks on; server only); only notes the time. The guests' own ticks act
     * on it ({@link #heardSong}).
     */
    public static void songEnded(UUID tavernId, long now) {
        SONG_ENDS.put(tavernId, now);
    }

    /** /vtest tavern toast|clap: the room at this tavern reacts now, a toast or applause, whatever the gaps and chances. */
    static void forceSongEnd(UUID tavernId, long now, boolean toast) {
        FORCED.put(tavernId, toast);
        SONG_ENDS.put(tavernId, now);
    }

    /** Within a few ticks of a song end heard here (once per end): the room claps, or now and then raises a toast. */
    private static void heardSong(Activity.Context ctx, Building venue, UUID tavernId, long now) {
        Long end = SONG_ENDS.get(tavernId);
        if (end == null) return;
        Tavern t = state(ctx.level(), tavernId);
        if (end == t.lastSongEnd) return;
        t.lastSongEnd = end;
        Boolean forced = FORCED.remove(tavernId);
        if (now - end > SONG_END_LATE_TICKS) return;
        var random = ctx.level().getRandom();
        if (forced == null && now < t.nextClapAt) return;   // a bard alone plays short pieces
        boolean toast = forced != null ? forced : now >= t.nextToastAt && random.nextInt(TOAST_CHANCE) == 0;
        t.nextClapAt = now + CLAP_GAP_TICKS;
        if (toast) t.nextToastAt = now + TOAST_GAP_TICKS;
        BlockPos stage = venue instanceof TavernBuilding tb ? tb.getStagePos() : null;
        for (VillagerModel m : guests(ctx, venue, MOMENT_SETTLED_TICKS, LEAVE_QUIET_TICKS, true)) {
            NpcEntity npc = m.puppet();
            if (PAIRS.containsKey(m.npcId) || playing(m.npcId) || !TavernLife.mayStart(npc)) continue;
            double d = stage == null ? CLAP_NEAR_BLOCKS : Math.sqrt(npc.distanceToSqr(stage.getX() + 0.5, stage.getY(), stage.getZ() + 0.5));
            boolean tankard = TavernLife.mayHoldTankard(npc) && TavernLife.isTankard(npc.getMainHandItem());
            VillagerAnimationState doing;
            if (toast && tankard) doing = VillagerAnimationState.TAVERN_TOAST;
            else if (forced != null || random.nextFloat() < (d <= CLAP_NEAR_BLOCKS ? CLAP_NEAR_CHANCE : CLAP_FAR_CHANCE))
                doing = VillagerAnimationState.TAVERN_CLAP;
            else continue;
            // A ripple out from the stage, a little ragged, never the whole room in step.
            int delay = (int) Math.min(RIPPLE_MAX_TICKS, d * RIPPLE_TICKS_PER_BLOCK) + random.nextInt(RIPPLE_JITTER_TICKS + 1);
            ROOM.put(m.npcId, new Queued(doing, now + 1 + delay, null));
        }
    }

    /**
     * R6: a guest has just walked in and settled for the first time tonight. Up to {@link TavernLifeBalance#WELCOME_MAX}
     * free guests near it, each 1 in 2, raise their tankard to it: seated ones only if it is within their head's turn,
     * standing ones turn to it first.
     */
    static void welcome(Activity.Context ctx, Building venue) {
        raiseTo(ctx, venue, ctx.npc(), WELCOME_CHANCE);
    }

    /** A player walking into the tavern is greeted the same way, by one or two guests, once per visit. */
    private static void welcomePlayers(Activity.Context ctx, Building venue, UUID tavernId, long now) {
        if (Math.floorMod(now + tavernId.hashCode(), PLAYER_CHECK_TICKS) != 0) return;
        Tavern t = state(ctx.level(), tavernId);
        if (t.lastPlayerCheck == now) return;
        t.lastPlayerCheck = now;
        for (ServerPlayer player : ctx.level().players()) {
            if (player.isSpectator() || player.isInvisible() || !venue.getNavMeshBlocks().contains(player.blockPosition())) continue;
            Long seen = PLAYERS_IN.get(player.getUUID());
            // nobody free to raise one yet: looked at again next second
            if (seen != null && now - seen < PLAYER_AWAY_TICKS || raiseTo(ctx, venue, player, 1f) > 0) PLAYERS_IN.put(player.getUUID(), now);
        }
    }

    /** Up to {@link TavernLifeBalance#WELCOME_MAX} free guests near {@code in} raise their tankard to it, each with this chance; returns how many. */
    private static int raiseTo(Activity.Context ctx, Building venue, LivingEntity in, float chance) {
        long now = ctx.level().getGameTime();
        var random = ctx.level().getRandom();
        List<VillagerModel> near = guests(ctx, venue, MOMENT_SETTLED_TICKS, LEAVE_QUIET_TICKS, false);
        near.removeIf(m -> m.puppet() == in || PAIRS.containsKey(m.npcId) || ROOM.containsKey(m.npcId) || playing(m.npcId)
                || !TavernLife.mayStart(m.puppet()) || !TavernLife.isTankard(m.puppet().getMainHandItem())
                || m.puppet().distanceToSqr(in) > WELCOME_RADIUS * WELCOME_RADIUS
                || m.puppet().isChairSeated() && !withinTurn(m.puppet(), in, WELCOME_HEAD_TURN));
        int raised = 0;
        while (!near.isEmpty() && raised < WELCOME_MAX) {
            VillagerModel m = near.remove(random.nextInt(near.size()));
            if (random.nextFloat() >= chance) continue;
            int delay = m.puppet().isChairSeated() ? 2 + random.nextInt(4) : WELCOME_TURN_TICKS + random.nextInt(3);
            ROOM.put(m.npcId, new Queued(VillagerAnimationState.TAVERN_RAISE, now + delay, in.getUUID()));
            raised++;
        }
        return raised;
    }

    private static boolean withinTurn(NpcEntity self, LivingEntity other, float degrees) {
        float yaw = (float) Math.toDegrees(Math.atan2(other.getZ() - self.getZ(), other.getX() - self.getX())) - 90f;
        return Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - self.yBodyRot)) <= degrees;
    }

    /** The guest's part in the room's reaction, on its start tick, if it is still free; else null. */
    @Nullable
    private static VillagerAnimationState roomDue(NpcEntity npc, long now) {
        Queued q = ROOM.get(npc.getUUID());
        if (q == null || now < q.startAt) return null;
        ROOM.remove(npc.getUUID());
        if (now > q.startAt + 2 || !TavernLife.mayStart(npc)) return null;   // busy meanwhile: it sits this one out
        if (q.doing == VillagerAnimationState.TAVERN_TOAST) {
            long night = TavernLife.night(npc.level());
            Long last = TOASTED.put(npc.getUUID(), night);
            if (last == null || last != night) DiaryBook.add(npc, npc.level().getDayTime(), "DO", "TOAST");
        }
        return q.doing;
    }

    /** While the clip plays: a standing guest keeps facing its partner (the body rule would turn it away). */
    static void playing(NpcEntity npc) {
        Pair p = PAIRS.get(npc.getUUID());
        if (p != null && p.ok && p.match.standing()) turnToward(npc, p.isA(npc) ? p.match.yawA() : p.match.yawB(), 180f);
    }

    /** The clink of the standing toast, played once (by the first guest) between the two tankards: a knock and foam drops. */
    static void clink(ServerLevel level, NpcEntity npc, float volume) {
        Pair p = PAIRS.get(npc.getUUID());
        if (p == null || !p.ok || !p.isA(npc)) return;
        NpcEntity other = p.other(npc);
        if (other == null) return;
        double x = (npc.getX() + other.getX()) / 2, z = (npc.getZ() + other.getZ()) / 2;
        double y = Math.min(npc.getY(), other.getY()) + CLINK_HEIGHT;
        level.playSound(null, x, y, z, SoundEvents.WOOD_HIT, SoundSource.NEUTRAL, volume, CLINK_PITCH);
        level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.SNOWBALL)), x, y + 0.15, z,
                FOAM_DROPS, 0.06, 0.04, 0.06, 0.05);
    }

    // ---- R7: arm wrestling ------------------------------------------------------------------------------

    /** At a check tick: maybe two seated guests across one table block start a bout (one per tavern, 1-2 min apart; a rematch first). */
    private static void maybeBout(Activity.Context ctx, Building venue, Tavern t, long now) {
        ServerLevel level = ctx.level();
        UUID tavernId = venue.getItemFrameId();
        Rematch r = REMATCHES.get(tavernId);   // 12-21 plan R5: the loser's rematch goes first, the tavern's wait aside
        if (r != null) {
            if (now > r.at() + REMATCH_STALE_TICKS) {
                REMATCHES.remove(tavernId);
            } else if (now >= r.at() && !boutAt(tavernId)) {
                REMATCHES.remove(tavernId);
                List<VillagerModel> ready = boutReady(ctx, venue);
                if (ready.contains(r.loser()) && ready.contains(r.winner())
                        && TavernTables.acrossTable(level, r.loser().puppet(), r.winner().puppet())) {
                    r.loser().brain().diary().log(String.format("%s REMATCH asked of %s", VillagerDiary.ts(level),
                            r.winner().npcId.toString().substring(0, 8)));
                    beginBout(level, tavernId, r.loser(), r.winner(), now + BOUT_LEAD_TICKS);
                    return;
                }
            }
            if (REMATCHES.containsKey(tavernId)) return;   // waiting for it: no other bout meanwhile
        }
        if (now < t.nextBoutAt || boutAt(tavernId)) return;
        if (level.getRandom().nextInt(BOUT_CHANCE) != 0) return;
        List<VillagerModel> free = boutReady(ctx, venue);
        List<VillagerModel> left = new ArrayList<>(free);
        while (!left.isEmpty()) {
            VillagerModel a = pick(left, level);
            left.remove(a);
            List<VillagerModel> partners = new ArrayList<>();
            for (VillagerModel m : free) {
                if (m != a && TavernTables.acrossTable(level, a.puppet(), m.puppet())) partners.add(m);
            }
            if (partners.isEmpty()) continue;
            beginBout(level, tavernId, a, pick(partners, level), now + BOUT_LEAD_TICKS);
            t.nextBoutAt = now + BOUT_GAP_MIN_TICKS + level.getRandom().nextInt(BOUT_GAP_MAX_TICKS - BOUT_GAP_MIN_TICKS + 1);
            return;
        }
    }

    /** Seated guests free to arm wrestle now, not yet as often as allowed tonight. */
    private static List<VillagerModel> boutReady(Activity.Context ctx, Building venue) {
        Long night = TavernLife.night(ctx.level());
        List<VillagerModel> free = seatedFree(ctx, venue, BOUT_STAY_TICKS);
        free.removeIf(m -> tonight(WRESTLED, m.npcId, night) >= BOUTS_PER_NIGHT);
        return free;
    }

    /** Seated guests free to play dice now, not yet as often as allowed tonight. */
    private static List<VillagerModel> diceReady(Activity.Context ctx, Building venue) {
        long night = TavernLife.night(ctx.level());
        List<VillagerModel> free = seatedFree(ctx, venue, DICE_STAY_TICKS);
        free.removeIf(m -> TavernDice.playedTonight(m.npcId, night));
        return free;
    }

    private static List<VillagerModel> seatedFree(Activity.Context ctx, Building venue, int stayingTicks) {
        List<VillagerModel> free = freeGuests(ctx, venue, MOMENT_SETTLED_TICKS, stayingTicks);
        free.removeIf(m -> !m.puppet().isChairSeated() || !TavernLife.mayHoldTankard(m.puppet())
                || !TavernLife.isTankard(m.puppet().getMainHandItem()) || !TavernLife.mayStart(m.puppet()) || inPair(m.puppet()));
        return free;
    }

    /** Reserves both guests for a bout starting at {@code startAt}: how long they strain and who wins are rolled now. */
    private static void beginBout(ServerLevel level, UUID tavernId, VillagerModel a, VillagerModel b, long startAt) {
        var random = level.getRandom();
        int loops = WRESTLE_LOOPS_MIN + random.nextInt(WRESTLE_LOOPS_MAX - WRESTLE_LOOPS_MIN + 1);
        Bout w = new Bout(tavernId, a, b, startAt, startAt + WRESTLE_LOCK_TICKS + (long) loops * WRESTLE_LOOP_TICKS, random.nextBoolean());
        BOUTS.put(a.npcId, w);
        BOUTS.put(b.npcId, w);
        for (VillagerModel m : List.of(a, b)) {
            VillagerModel other = m == a ? b : a;
            m.brain().diary().log(String.format("%s WRESTLE with %s (%d s straining)", VillagerDiary.ts(level),
                    other.npcId.toString().substring(0, 8), loops * WRESTLE_LOOP_TICKS / 20));
        }
    }

    private static boolean boutAt(UUID tavernId) {
        for (Bout w : BOUTS.values()) if (tavernId.equals(w.tavernId)) return true;
        return false;
    }

    /** On the start tick the first of the two to ask checks both are still free and still across the table, for both. */
    @Nullable
    private static VillagerAnimationState boutDue(Bout w, NpcEntity npc, long now) {
        if (now < w.startAt) return null;
        if (!w.decided) {
            w.decided = true;
            NpcEntity a = w.a.puppet(), b = w.b.puppet();
            w.ok = a != null && b != null && a.isAlive() && b.isAlive() && guestAt(w.a, w.tavernId) && guestAt(w.b, w.tavernId)
                    && TavernLife.mayStart(a) && TavernLife.mayStart(b) && npc.level() instanceof ServerLevel sl
                    && TavernTables.acrossTable(sl, a, b);
            if (!w.ok) { dropBout(w); return null; }
            long night = TavernLife.night(npc.level());
            countTonight(WRESTLED, w.a.npcId, night);
            countTonight(WRESTLED, w.b.npcId, night);
        }
        if (!w.ok || now > w.startAt + 2) return null;
        return VillagerAnimationState.TAVERN_WRESTLE;
    }

    /**
     * While straining: the ending clip once the strain is over (the same tick for both, the winner rolled at the start),
     * else null. The other guest gone (called away, left): {@link #playing(UUID)} is false, and TavernLife sits this one back.
     */
    @Nullable
    static VillagerAnimationState wrestleEnd(NpcEntity npc, long now) {
        Bout w = BOUTS.get(npc.getUUID());
        if (w == null || now < w.endAt) return null;
        if (!w.written) {
            w.written = true;
            NpcEntity a = w.a.puppet(), b = w.b.puppet();
            if (a != null && b != null) {
                long dayTime = npc.level().getDayTime();
                DiaryBook.add(a, dayTime, "DO", "WRESTLE", w.aWins ? "WON" : "LOST", nameJson(b));
                DiaryBook.add(b, dayTime, "DO", "WRESTLE", w.aWins ? "LOST" : "WON", nameJson(a));
                // 12-21 plan R5: the loser asks for a rematch now and then (both still under tonight's limit)
                long night = TavernLife.night(npc.level());
                if (w.tavernId != null && npc.getRandom().nextInt(REMATCH_ONE_IN) == 0
                        && tonight(WRESTLED, w.a.npcId, night) < BOUTS_PER_NIGHT && tonight(WRESTLED, w.b.npcId, night) < BOUTS_PER_NIGHT)
                    REMATCHES.put(w.tavernId, new Rematch(w.aWins ? w.b : w.a, w.aWins ? w.a : w.b,
                            now + (long) VillagerAnimationState.getDuration(VillagerAnimationState.TAVERN_WRESTLE_WIN) + REMATCH_PAUSE_TICKS));
            }
        }
        return w.isA(npc) == w.aWins ? VillagerAnimationState.TAVERN_WRESTLE_WIN : VillagerAnimationState.TAVERN_WRESTLE_LOSE;
    }

    /** The other's name as a JSON text (as DiaryNews keeps names), read back by the diary page. */
    static String nameJson(NpcEntity other) {
        String name = other.givenName();
        if (name == null) name = other.getDisplayName().getString();
        return "\"" + name.replace("\\", "").replace("\"", "'") + "\"";
    }

    private static void dropBout(Bout w) {
        BOUTS.remove(w.a.npcId, w);
        BOUTS.remove(w.b.npcId, w);
    }

    // ---- R8: dice ---------------------------------------------------------------------------------------

    /** At a check tick: maybe two to four seated guests round one table start a dice game (one per tavern, 3-5 min apart). */
    private static void maybeDice(Activity.Context ctx, Building venue, Tavern t, long now) {
        ServerLevel level = ctx.level();
        UUID tavernId = venue.getItemFrameId();
        if (now < t.nextDiceAt || TavernDice.gameAt(tavernId)) return;
        if (level.getRandom().nextInt(DICE_CHANCE) != 0) return;
        List<VillagerModel> free = diceReady(ctx, venue);
        Map<NpcEntity, VillagerModel> byBody = new HashMap<>();
        for (VillagerModel m : free) byBody.put(m.puppet(), m);
        while (free.size() >= 2) {
            VillagerModel a = pick(free, level);
            free.remove(a);
            List<NpcEntity> table = TavernTables.roundTable(level, a.puppet(), byBody.keySet());
            if (table.size() < 2) continue;
            List<VillagerModel> players = new ArrayList<>();
            for (NpcEntity n : table) players.add(byBody.get(n));
            TavernDice.begin(level, tavernId, players, now + DICE_LEAD_TICKS);
            t.nextDiceAt = now + DICE_GAP_MIN_TICKS + level.getRandom().nextInt(DICE_GAP_MAX_TICKS - DICE_GAP_MIN_TICKS + 1);
            return;
        }
    }

    // ---- /vtest tavern info | reset ------------------------------------------------------------------------

    /** What this tavern could do right now and what it still waits for, one line each. */
    static List<String> describe(Activity.Context ctx, Building venue) {
        ServerLevel level = ctx.level();
        long now = level.getGameTime();
        Tavern t = state(level, venue.getItemFrameId());
        List<VillagerModel> here = guests(ctx, venue, 0, 0, true), free = freeGuests(ctx, venue, MOMENT_SETTLED_TICKS, LEAVE_QUIET_TICKS);
        long seated = here.stream().filter(m -> m.puppet().isChairSeated()).count();
        int cheers = 0, across = 0, round = 0;
        for (int i = 0; i < free.size(); i++) for (int j = i + 1; j < free.size(); j++)
            if (TavernTables.match(level, free.get(i).puppet(), free.get(j).puppet()) != null) cheers++;
        List<VillagerModel> bout = boutReady(ctx, venue);
        for (int i = 0; i < bout.size(); i++) for (int j = i + 1; j < bout.size(); j++)
            if (TavernTables.acrossTable(level, bout.get(i).puppet(), bout.get(j).puppet())) across++;
        List<NpcEntity> dice = new ArrayList<>();
        for (VillagerModel m : diceReady(ctx, venue)) dice.add(m.puppet());
        for (NpcEntity n : dice) round = Math.max(round, TavernTables.roundTable(level, n, dice).size());
        List<VillagerModel> standFree = standingFree(ctx, venue);
        int standPairs = standingPairs(level, standFree).size();
        return List.of(
                here.size() + " guests: " + seated + " on chairs, " + (here.size() - seated) + " standing, " + free.size() + " settled and staying",
                "Cheers: " + cheers + (cheers == 1 ? " pair" : " pairs") + " placed for it, " + when(t.nextAllowedAt, now),
                "Arm wrestling: " + across + (across == 1 ? " pair" : " pairs") + " ready across one table block, " + when(t.nextBoutAt, now),
                "Dice: " + (round >= 2 ? round + " ready round one table, " : "no table with 2 ready players, ") + when(t.nextDiceAt, now),
                "Bar: " + TavernTables.counterSpots(level, venue).size() + " tiles to lean from",
                "After a song: applause " + when(t.nextClapAt, now) + ", room toast " + when(t.nextToastAt, now),
                "Table toast (2+ free guests round one table): " + when(t.nextTableToastAt, now),
                "Standing clink: " + standPairs + (standPairs == 1 ? " pair" : " pairs") + " face to face on tile middles, "
                        + when(t.nextGroupClinkAt, now),
                "Standing group toast (" + GROUP_TOAST_MIN + "+ free standers together, " + standFree.size() + " free now): "
                        + when(t.nextGroupToastAt, now));
    }

    /**
     * Standing guests plan R1 (12-21): the guests settled here now, sitting and standing apart: how long each group has been at
     * the tavern tonight on average, what that gave in happiness, tonight's sleep bonus and happiness now. Both groups gain
     * the same rate ({@code AT_TAVERN}); this shows it.
     */
    static List<String> sitStand(Activity.Context ctx, Building venue) {
        long night = TavernLife.night(ctx.level());
        float rate = com.alex.test.village.stats.WellbeingSystem.tavernGainPerTick();
        int[] n = new int[2];
        double[] ticks = new double[2], bonus = new double[2], now = new double[2];
        for (VillagerModel m : guests(ctx, venue, 0, 0, false)) {
            int k = m.puppet().isChairSeated() ? 0 : 1;
            n[k]++;
            ticks[k] += m.brain().tavernTicksTonight(night);
            bonus[k] += m.brain().needs().eveningBonus;
            now[k] += m.brain().needs().wellbeing;
        }
        List<String> out = new ArrayList<>();
        String[] label = {"Sitting", "Standing"};
        for (int k = 0; k < 2; k++) {
            if (n[k] == 0) { out.add(label[k] + ": nobody"); continue; }
            out.add(String.format(java.util.Locale.ROOT,
                    "%s: %d guests; on average %.1f min at the tavern tonight, worth +%.1f happiness (less if already near full), sleep bonus +%.1f, happiness now %.0f",
                    label[k], n[k], ticks[k] / n[k] / 1200.0, ticks[k] / n[k] * rate, bonus[k] / n[k], now[k] / n[k]));
        }
        return out;
    }

    private static String when(long at, long now) {
        return at <= now ? "may start any moment" : "waits " + (at - now + 19) / 20 + " s";
    }

    /** This tavern waits for nothing, and everyone may wrestle and play again tonight. */
    static void resetWaits(ServerLevel level, Building venue) {
        Map<UUID, Tavern> map = TAVERNS.get(level);
        if (map != null) map.remove(venue.getItemFrameId());
        WRESTLED.clear();
        REMATCHES.clear();
        PLAYERS_IN.clear();
        TavernDice.forgetPlayed();
    }

    /** Server stopping: nothing of this world is kept for the next one. */
    static void clear() {
        TAVERNS.clear();
        PAIRS.clear();
        SONG_ENDS.clear();
        FORCED.clear();
        ROOM.clear();
        TOASTED.clear();
        BOUTS.clear();
        WRESTLED.clear();
        REMATCHES.clear();
        PLAYERS_IN.clear();
    }

    /** Chosen for or in an arm-wrestling bout or a dice game: nothing else shared, and no chat, picks it. */
    static boolean playing(UUID npcId) {
        return BOUTS.containsKey(npcId) || TavernDice.inGame(npcId);
    }

    /** The guest's clip ended or was cut, or it left: the pair is over for both. */
    static void done(NpcEntity npc) {
        TavernDice.done(npc);
        ROOM.remove(npc.getUUID());
        Bout w = BOUTS.get(npc.getUUID());
        if (w != null) dropBout(w);
        Pair p = PAIRS.get(npc.getUUID());
        if (p != null) drop(p);
    }

    /** R3 (12-21): the middle of a running arm wrestle within {@code radius} of this guest (head height), not its own; else null. */
    @Nullable
    static net.minecraft.world.phys.Vec3 boutNear(NpcEntity npc, long now, double radius) {
        if (BOUTS.isEmpty()) return null;
        for (Bout w : BOUTS.values()) {
            NpcEntity a = w.a.puppet(), b = w.b.puppet();
            if (now < w.startAt || a == null || b == null || a == npc || b == npc || a.level() != npc.level()) continue;
            net.minecraft.world.phys.Vec3 mid = a.position().add(b.position()).scale(0.5).add(0, 0.9, 0);
            if (mid.distanceToSqr(npc.position()) <= radius * radius) return mid;
        }
        return null;
    }

    /** Whether this guest is chosen for or playing a toast, or waiting for its part in the room's reaction to a song. */
    static boolean inPair(NpcEntity npc) {
        return PAIRS.containsKey(npc.getUUID()) || ROOM.containsKey(npc.getUUID()) || playing(npc.getUUID());
    }

    private static void drop(Pair p) {
        PAIRS.remove(p.a.npcId, p);
        PAIRS.remove(p.b.npcId, p);
    }

    static boolean guestAt(VillagerModel m, @Nullable UUID tavernId) {
        if (tavernId == null) return true;   // the test command: no tavern
        return m.brain().currentActivity() instanceof EveningActivity e && e.mode() == EveningActivity.Mode.TAVERN
                && e.venue() != null && tavernId.equals(e.venue().getItemFrameId());
    }

    /** On its tile middle, facing yaw (standing toasts; also /vtest tavern cheers). */
    static void settleOnTile(NpcEntity npc, float yaw) {
        npc.setPos(npc.blockPosition().getX() + 0.5, npc.getY(), npc.blockPosition().getZ() + 0.5);
        turnToward(npc, yaw, 180f);
    }

    static void turnToward(NpcEntity npc, float yaw, float maxStep) {
        float d = net.minecraft.util.Mth.wrapDegrees(yaw - npc.getYRot());
        float now = npc.getYRot() + Math.max(-maxStep, Math.min(maxStep, d));
        npc.setYRot(now);
        npc.setYBodyRot(now);
        npc.setYHeadRot(now);
    }

    /**
     * Guests settled at this tavern and free for a shared moment: seated or standing, not eating or asleep, not
     * starving, really staying (their own stay, not just the hour) at least {@code stayingTicks} more, not dancing, not the
     * bard, a child or a defender.
     * Shared with {@link TavernDances} (its own rules are these, with its own numbers).
     */
    static List<VillagerModel> freeGuests(Activity.Context ctx, Building tavern, int settledTicks, int stayingTicks) {
        return guests(ctx, tavern, settledTicks, stayingTicks, false);
    }

    /** As {@link #freeGuests}; with {@code children} the tavern's children too (they clap). */
    static List<VillagerModel> guests(Activity.Context ctx, Building tavern, int settledTicks, int stayingTicks, boolean children) {
        List<VillagerModel> out = new ArrayList<>();
        for (VillagerModel m : ctx.mgr().getVillagers()) {
            NpcEntity npc = m.puppet();
            if (npc == null || !npc.isAlive()) continue;
            if (!(m.brain().currentActivity() instanceof EveningActivity e)
                    || e.mode() != EveningActivity.Mode.TAVERN || e.venue() != tavern
                    || !e.isHangingAround() || e.settledTicks() < settledTicks) continue;
            Profession p = npc.getProfession();
            if (p == Profession.BARD || (p == Profession.CHILD && !children) || p.isDefender()) continue;
            if (npc.isEating() || npc.isSleeping()) continue;
            if (m.brain().needs().hungerRules().isCritical(m.brain().needs())) continue;
            if (m.brain().ticksUntilEveningMove(npc, e) < stayingTicks) continue;
            if (PairDance.of(ctx.level(), npc.getUUID()) != null) continue;
            out.add(m);
        }
        return out;
    }

    /** Weighted by sociability (as the dances pick). */
    static VillagerModel pick(List<VillagerModel> from, ServerLevel level) {
        double total = 0;
        for (VillagerModel m : from) total += m.brain().personality().sociability;
        double roll = level.getRandom().nextDouble() * total;
        for (VillagerModel m : from) {
            roll -= m.brain().personality().sociability;
            if (roll <= 0) return m;
        }
        return from.get(from.size() - 1);
    }
}
