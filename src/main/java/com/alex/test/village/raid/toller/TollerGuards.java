package com.alex.test.village.raid.toller;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.villagers.archer.ArcherBowUtils;
import com.alex.test.village.villagers.cleric.behavior.KnockedDown;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The village's defenders against one Toller: whose turn it is to attack him ({@link TollerTurns}, two at a time), who holds back whom
 * he has called, and which one tries for the bell at this toll and whether it will strike true ({@link TollerDefence}). Whoever has
 * none of that to do is not wanted here and goes about the village's defence as always: the Risen first. What each of them does
 * about it: {@code TollerGuardActivity}. Server only.
 */
public final class TollerGuards {

    /** What a blow of his costs a defender, whichever: one heart. */
    static final float HURTS = 2;
    /** Beside its place there may be a wall: looked for so far to either side of it (degrees), then further in. */
    private static final float[] ASIDE = {0, 18, -18, 36, -36};
    /** Archers and mages stand further out: over the heads of the others. */
    private static final double SHOOTS_FROM = 8.5;
    private static final float TURNS = 2;
    private static final int LOOKS_EVERY = 10;
    /** From so far off (blocks) one is called to him; so near they count as being about; and so near a player is beside him. */
    private static final double COMES_FROM = 96, ABOUT = 32, OTHERS_NEAR = 12, BESIDE = 7;
    private static final int STRUCK_LATELY = 80;
    /** With so much of its health a defender comes; once it has been at him it stays until {@link TollerDefence#isFit} says no. */
    private static final float COMES_WITH = 0.6F;
    /** Mages who stay by him for their wards: with the Risen about, and else. */
    private static final int WARDERS_WITH_RISEN = 1, WARDERS = 2;
    /** One at him is asked to hold a called one only when nobody else is about so many blocks nearer. */
    private static final double RATHER_ANOTHER = 8;
    /** He reels: from so near they rush him. */
    private static final double RUSHES_FROM = 16;
    /** Who runs for the bell comes from so near rather than from further off (blocks). */
    private static final double RUNS_FROM = 8;

    /** One defender's try: when its blow falls (game time), and whether it is a true one or comes too late. */
    public record Try(long at, boolean isTrue) {}

    private static final class Turn {
        final NpcEntity npc;
        final long asked;
        int runs;
        /** On its way to take over from this one, who goes on until it is there; null: it has its own place at him. */
        @Nullable UUID after;

        Turn(NpcEntity npc, long asked, @Nullable UUID after) {
            this.npc = npc;
            this.asked = asked;
            this.after = after;
        }
    }

    private final Toller toller;
    /** Whose turn it is, called or there already; the first one chooses its side first. */
    private final Map<UUID, Turn> turns = new LinkedHashMap<>();
    /** Who is about him now, whatever for ({@code TollerGuardActivity} runs). */
    private final Map<UUID, NpcEntity> here = new LinkedHashMap<>();
    /** Lying on the ground after a blow of his, or just thrown there. */
    private final Set<UUID> down = new HashSet<>(), thrown = new HashSet<>();
    /** No turn before that game time; and not to be asked for anything before that. */
    private final Map<UUID, Long> rests = new HashMap<>(), away = new HashMap<>();
    /** Who has been at him, hurt or not since; and who left because it was hurt. */
    private final Set<UUID> knowsHim = new HashSet<>(), hurt = new HashSet<>();
    private final Set<UUID> warders = new HashSet<>(), rushers = new HashSet<>();
    /** Every defender who could come, looked for twice a second. */
    private List<NpcEntity> able = List.of();
    /** Where he walks to; it turns slowly, or they would all run when he turns for a blow. */
    private float heading = Float.NaN;
    /** Defender -> the called one it is to hold back at this toll, or holds. */
    private final Map<UUID, NpcEntity> holds = new HashMap<>();
    /** A world loaded again: whose turn it was, and who was to hold whom (defender -> called one). */
    private final Set<UUID> stoodRound = new HashSet<>();
    private final Map<UUID, UUID> held = new HashMap<>();
    @Nullable private NpcEntity tries;
    @Nullable private Try blow;
    /** The Risen are about ({@link RisenBand}). */
    private boolean withRisen;

    TollerGuards(Toller toller) {
        this.toller = toller;
    }

    void withRisen(boolean about) {
        withRisen = about;
    }

    // -------------------------------------------------------------------------
    // Whose turn it is
    // -------------------------------------------------------------------------

    void tick(ServerLevel level) {
        if (Float.isNaN(heading) || toller.clip().isToll()) heading = toller.getYRot();
        else if (toller.clip().kin() == TollerClip.WALK) heading = Mth.approachDegrees(heading, toller.getYRot(), TURNS);
        here.values().removeIf(npc -> !isStillGood(npc));
        turns.values().removeIf(one -> !isStillGood(one.npc));
        down.retainAll(here.keySet());
        thrown.retainAll(down);
        if (toller.staggersFor() == 0) rushers.clear();
        if (toller.tickCount % LOOKS_EVERY != 0) return;
        looksRound(level);
        if (toller.raid() == null || toller.raid().isOver() || toller.clip().isInGround()) return;
        goBack(level);
        long now = level.getGameTime();
        // Called and not come: busy, asleep, or no way to him.
        for (Turn one : List.copyOf(turns.values())) {
            if (here.containsKey(one.npc.getUUID()) || now - one.asked < TollerTurns.COMES_WITHIN) continue;
            turns.remove(one.npc.getUUID());
            rests.put(one.npc.getUUID(), now + TollerTurns.NOT_AGAIN);
        }
        // Whoever takes over is there, or the other one has gone meanwhile.
        for (Turn one : List.copyOf(turns.values())) {
            if (one.after == null) continue;
            boolean isThere = here.containsKey(one.npc.getUUID()) && one.npc.distanceTo(toller) <= TollerTurns.IS_THERE;
            if (isThere && turns.remove(one.after) != null) rests.put(one.after, now + TollerTurns.REST);
            if (!turns.containsKey(one.after)) one.after = null;
        }
        int most = TollerTurns.most(count(ABOUT, true), withRisen);
        while (turns.values().stream().filter(one -> one.after == null).count() < most) {
            NpcEntity next = next(null);
            if (next == null) break;
            turns.put(next.getUUID(), new Turn(next, now, null));
        }
        chooseWarders();
        if (toller.staggersFor() > 0 && rushers.isEmpty()) {
            able.stream().filter(npc -> npc.getProfession() != Profession.MAGE && npc.distanceToSqr(toller) <= RUSHES_FROM * RUSHES_FROM)
                    .sorted(java.util.Comparator.comparingDouble(npc -> npc.distanceToSqr(toller))).limit(mostHere()).forEach(npc -> rushers.add(npc.getUUID()));
        }
    }

    private static boolean isStillGood(NpcEntity npc) {
        return npc.isAlive() && !npc.isRemoved() && Toller.mayHurt(npc);
    }

    private void looksRound(ServerLevel level) {
        List<NpcEntity> all = new ArrayList<>();
        if (toller.raid() != null) {
            for (VillagerModel model : toller.raid().village().getVillagers()) {
                NpcEntity npc = model.puppet();
                if (npc != null && npc.level() == level && npc.getProfession().isDefender() && isStillGood(npc) && isFit(npc) && npc.distanceToSqr(toller) <= COMES_FROM * COMES_FROM) all.add(npc);
            }
        }
        able = all;
    }

    /** Well enough to come, or to stay. */
    private boolean isFit(NpcEntity npc) {
        UUID who = npc.getUUID();
        if (npc.getHealth() >= npc.getMaxHealth() * COMES_WITH) hurt.remove(who);
        else if (hurt.contains(who) || !knowsHim.contains(who) && !stoodRound.contains(who)) return false;
        return TollerDefence.isFit(npc.getHealth(), npc.getMaxHealth());
    }

    /** How many defenders are about; {@code swords}: only who can attack him. */
    private int count(double within, boolean swords) {
        int count = 0;
        for (NpcEntity npc : able) if (npc.distanceToSqr(toller) <= within * within && (!swords || npc.getProfession() != Profession.MAGE)) count++;
        return swords ? Math.max(count, able.stream().anyMatch(npc -> npc.getProfession() != Profession.MAGE) ? 1 : 0) : count;
    }

    /** At him or holding somebody at most so many: as many as ever stood round him. */
    private int mostHere() {
        return withRisen ? RisenRules.staysOnHim(count(ABOUT, false), TollerDefence.MOST) : TollerDefence.MOST;
    }

    /** Whose turn it is after {@code last}'s; null: nobody else could come. */
    @Nullable
    private NpcEntity next(@Nullable NpcEntity last) {
        long now = toller.level().getGameTime();
        List<TollerTurns.One<NpcEntity>> all = new ArrayList<>();
        for (NpcEntity npc : able) {
            UUID who = npc.getUUID();
            if (npc == last || npc == tries || turns.containsKey(who) || holds.containsKey(who) || down.contains(who) || npc.isHushed() || npc.getProfession() == Profession.MAGE
                    || now < rests.getOrDefault(who, 0L) || now < away.getOrDefault(who, 0L) || shoots(npc) && ArcherBowUtils.findPlainArrowSlot(npc.getInventory()) < 0) continue;
            // Whose turn it was when the world was saved comes first.
            all.add(new TollerTurns.One<>(npc, stoodRound.contains(who) ? -1 : npc.distanceTo(toller), isAtRisen(npc), shoots(npc)));
        }
        return TollerTurns.next(all);
    }

    private static boolean isAtRisen(NpcEntity npc) {
        return npc.getTarget() instanceof Risen || npc.getLastHurtByMob() instanceof Risen && npc.tickCount - npc.getLastHurtByMobTimestamp() < STRUCK_LATELY;
    }

    private void chooseWarders() {
        long now = toller.level().getGameTime();
        warders.clear();
        able.stream().filter(npc -> npc.getProfession() == Profession.MAGE && !isShotAtByRisen(npc) && now >= away.getOrDefault(npc.getUUID(), 0L))
                .sorted(java.util.Comparator.comparingDouble(npc -> npc.distanceToSqr(toller))).limit(withRisen ? WARDERS_WITH_RISEN : WARDERS).forEach(npc -> warders.add(npc.getUUID()));
    }

    /** One run at him is over. After a few of them somebody else takes over, if there is anybody. */
    public void ranAt(NpcEntity npc) {
        Turn mine = turns.get(npc.getUUID());
        if (mine != null && ++mine.runs >= TollerTurns.RUNS) handsOver(npc);
    }

    private void handsOver(NpcEntity npc) {
        UUID who = npc.getUUID();
        Turn mine = turns.get(who);
        if (mine == null || turns.values().stream().anyMatch(one -> who.equals(one.after))) return;
        NpcEntity next = next(npc);
        if (next == null) {
            mine.runs = 0;
            return;
        }
        long now = npc.level().getGameTime();
        // From far off it takes a while: until then this one goes on, or he would walk on with nobody at him.
        boolean isThere = next.distanceTo(toller) <= TollerTurns.IS_THERE;
        if (isThere) {
            turns.remove(who);
            rests.put(who, now + TollerTurns.REST);
        }
        turns.put(next.getUUID(), new Turn(next, now, isThere ? null : who));
    }

    /** Whether it has its turn at him. */
    public boolean attacks(NpcEntity npc) {
        return turns.containsKey(npc.getUUID());
    }

    /** Whether this one has something to do about him now. Else it is free for the Risen, and for everything a defender does. */
    public boolean wants(NpcEntity npc) {
        UUID who = npc.getUUID();
        if (npc.level() != toller.level() || !isStillGood(npc) || npc.level().getGameTime() < away.getOrDefault(who, 0L)) return false;
        if (tries == npc || holds.containsKey(who) || down.contains(who)) return true;
        return !isShotAtByRisen(npc) && (turns.containsKey(who) || warders.contains(who) || rushers.contains(who));
    }

    /** Whether it has no time to wait until it is asked again: a toll is on, or he reels. */
    public boolean isUrgent(NpcEntity npc) {
        return tries == npc || holds.containsKey(npc.getUUID()) || rushers.contains(npc.getUUID());
    }

    /** Whether this one leaves the Risen to the others. */
    public boolean staysOnHim(NpcEntity npc) {
        return wants(npc);
    }

    /** An archer or a mage has no blow for whoever hacks at it: it goes, and another one takes the place. */
    private static boolean isShotAtByRisen(NpcEntity npc) {
        return (npc.getProfession() == Profession.ARCHER || npc.getProfession() == Profession.MAGE) && npc.getLastHurtByMob() instanceof Risen
                && npc.tickCount - npc.getLastHurtByMobTimestamp() < STRUCK_LATELY;
    }

    /** Only the Risen are left to the others: any other monster near one who is at him comes first, as always. */
    public static boolean hasOtherMonster(NpcEntity npc) {
        return !npc.level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, npc.getBoundingBox().inflate(OTHERS_NEAR), one -> one.isAlive() && !(one instanceof Risen) && !(one instanceof Toller)
                && com.alex.test.village.villagers.guard.settings.GuardMobPolicy.isHostileCreature(one) && npc.hasLineOfSight(one)).isEmpty();
    }

    /** Whoever is at him now and on its feet. */
    public Collection<NpcEntity> all() {
        List<NpcEntity> all = new ArrayList<>();
        for (NpcEntity one : here.values()) if (!down.contains(one.getUUID())) all.add(one);
        return all;
    }

    /** It comes. False: it is not wanted. */
    public boolean join(NpcEntity npc) {
        if (!wants(npc)) return false;
        here.put(npc.getUUID(), npc);
        knowsHim.add(npc.getUUID());
        stoodRound.remove(npc.getUUID());
        return true;
    }

    /** What it came for is done, or it has something else to do: it does not come back for {@code rest} ticks. */
    public void leave(NpcEntity npc, int rest) {
        UUID who = npc.getUUID();
        here.remove(who);
        holds.remove(who);
        turns.remove(who);
        down.remove(who);
        thrown.remove(who);
        rushers.remove(who);
        if (rest > 0) away.put(who, npc.level().getGameTime() + rest);
        if (tries == npc) done(npc);
    }

    /** It leaves because it is hurt: not back before it is well again. */
    public void leaveHurt(NpcEntity npc, int rest) {
        hurt.add(npc.getUUID());
        leave(npc, rest);
    }

    // -------------------------------------------------------------------------
    // Off its feet
    // -------------------------------------------------------------------------

    /** A blow of his has thrown it back. */
    void thrown(NpcEntity npc) {
        if (!here.containsKey(npc.getUUID()) || isHolding(npc)) return;
        thrown.add(npc.getUUID());
        down.add(npc.getUUID());
        if (tries == npc) done(npc);
        handsOver(npc);
    }

    /** Asked once after each such blow: from now on it lies there until {@link #isUp}. */
    public boolean wasThrown(NpcEntity npc) {
        return thrown.remove(npc.getUUID());
    }

    public void isUp(NpcEntity npc) {
        down.remove(npc.getUUID());
    }

    // -------------------------------------------------------------------------
    // Saving
    // -------------------------------------------------------------------------

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag all = new ListTag(), pairs = new ListTag();
        Set<UUID> whose = new HashSet<>(stoodRound);
        whose.addAll(turns.keySet());
        for (UUID id : whose) all.add(NbtUtils.createUUID(id));
        Map<UUID, UUID> whom = new HashMap<>(held);
        holds.forEach((by, one) -> whom.put(by, one.getUUID()));
        whom.forEach((by, one) -> {
            CompoundTag pair = new CompoundTag();
            pair.putUUID("by", by);
            pair.putUUID("one", one);
            pairs.add(pair);
        });
        tag.put("round", all);
        tag.put("holds", pairs);
        return tag;
    }

    void goOn(CompoundTag tag) {
        for (Tag id : tag.getList("round", Tag.TAG_INT_ARRAY)) stoodRound.add(NbtUtils.loadUUID(id));
        for (Tag one : tag.getList("holds", Tag.TAG_COMPOUND)) held.put(((CompoundTag) one).getUUID("by"), ((CompoundTag) one).getUUID("one"));
    }

    /** A world loaded again: once both are there, the one goes back to holding the other. */
    private void goBack(ServerLevel level) {
        for (UUID by : List.copyOf(held.keySet())) {
            Entity npc = level.getEntity(by), one = level.getEntity(held.get(by));
            if (!(npc instanceof NpcEntity) || !(one instanceof NpcEntity whom)) continue;
            held.remove(by);
            stoodRound.add(by);
            holds.put(by, whom);
        }
    }

    // -------------------------------------------------------------------------
    // Its place
    // -------------------------------------------------------------------------

    private double out(NpcEntity npc) {
        return shoots(npc) || npc.getProfession() == Profession.MAGE ? SHOOTS_FROM : TollerDefence.ring(toller.act());
    }

    private static boolean shoots(NpcEntity npc) {
        return npc.getProfession() == Profession.ARCHER;
    }

    /** Degrees (as yaw) from him to there. */
    private double wayTo(Vec3 at) {
        return Mth.atan2(at.z - toller.getZ(), at.x - toller.getX()) * Mth.RAD_TO_DEG - 90;
    }

    /** Which side of him (degrees, as yaw) each one goes for who is at him. */
    private final Map<UUID, Double> sides = new HashMap<>();
    /** Going round him: so far off him (blocks), so many degrees ahead at once; and so near its side it goes straight in. */
    private static final double ROUND = 3.1, ROUND_AT_ONCE = 35, STRAIGHT_IN = 20;

    private List<Double> playersBeside(ServerLevel level) {
        List<Double> players = new ArrayList<>();
        for (ServerPlayer player : level.players()) if (!player.isSpectator() && player.isAlive() && player.distanceToSqr(toller) < BESIDE * BESIDE) players.add(wayTo(player.position()));
        return players;
    }

    /** Whether it could run in from where it is without coming between him and a player. */
    public boolean isClearOfPlayers(ServerLevel level, NpcEntity npc) {
        return TollerTurns.stillGood(wayTo(npc.position()), playersBeside(level), List.of(), 0);
    }

    /**
     * The next step on its way to his body, {@code near} blocks from his middle: never between him and a player, and not where another one
     * stands. On the wrong side it goes round him first.
     */
    public Vec3 wayIn(ServerLevel level, NpcEntity npc, double near) {
        List<Double> players = playersBeside(level), others = new ArrayList<>();
        sides.keySet().retainAll(here.keySet());
        sides.forEach((who, side) -> { if (!who.equals(npc.getUUID())) others.add(side); });
        boolean reels = toller.staggersFor() > 0;
        double each = reels ? TollerTurns.RUSHING : TollerTurns.OFF_THE_OTHER, own = wayTo(npc.position());
        Double side = sides.get(npc.getUUID());
        if (side == null || !TollerTurns.stillGood(side, players, others, each)) {
            side = TollerTurns.side(own, reels ? Double.NaN : heading, players, others, each);
            sides.put(npc.getUUID(), side);
        }
        boolean isRound = TollerTurns.apart(own, side) > STRAIGHT_IN;
        double at = isRound ? TollerTurns.towards(own, side, ROUND_AT_ONCE) : side;
        Vec3 to = toller.position().add(Vec3.directionFromRotation(0, (float) at).scale(isRound ? Math.max(near, ROUND) : near));
        return new Vec3(to.x, npc.getY(), to.z);
    }

    /** Its run is over: the side is free again. */
    public void leavesSide(NpcEntity npc) {
        sides.remove(npc.getUUID());
    }

    /**
     * Where it draws back to between two runs, and at a toll: on the side it is on, but clear of his way, of the players beside him and
     * of whoever attacks him too. Open ground with nothing between it and him; null: nowhere there.
     */
    @Nullable
    public Vec3 placeOf(ServerLevel level, NpcEntity npc) {
        List<Double> players = playersBeside(level), others = new ArrayList<>();
        for (NpcEntity one : here.values()) {
            if (one == npc) break;
            others.add(wayTo(one.position()));
        }
        double side = TollerTurns.side(wayTo(npc.position()), heading, players, others);
        for (double out : new double[] {out(npc), TollerDefence.ring(toller.act()) - 1.1}) {
            for (float aside : ASIDE) {
                Vec3 at = toller.position().add(Vec3.directionFromRotation(0, (float) side + aside).scale(out));
                for (int up : new int[] {0, 1, -1, 2, -2}) {
                    Vec3 on = new Vec3(at.x, Math.floor(at.y + 0.01) + up, at.z);
                    if (KnockedDown.canStandAt(level, npc, on, toller.position())) return on;
                }
            }
        }
        return null;
    }

    // -------------------------------------------------------------------------
    // Holding back whom he has called
    // -------------------------------------------------------------------------

    /** He has called these: to each goes the nearest defender whose hands are free, rather one who is not at him. */
    void called(List<NpcEntity> called) {
        for (NpcEntity one : called) {
            NpcEntity best = null;
            double near = Double.MAX_VALUE;
            boolean full = holds.size() + turns.size() >= mostHere();
            for (NpcEntity npc : able) {
                UUID who = npc.getUUID();
                boolean attacks = turns.containsKey(who);
                // One called itself still has its place until its next tick.
                if (npc == tries || called.contains(npc) || holds.containsKey(who) || down.contains(who) || !isStillGood(npc) || !isFit(npc) || full && !attacks
                        || npc.level().getGameTime() < away.getOrDefault(who, 0L) || npc.distanceToSqr(one) > TollerDefence.HOLD_REACH * TollerDefence.HOLD_REACH) continue;
                double far = npc.distanceTo(one) + (attacks || isAtRisen(npc) ? RATHER_ANOTHER : 0);
                if (far < near) {
                    near = far;
                    best = npc;
                }
            }
            if (best == null) continue;
            holds.put(best.getUUID(), one);
            turns.remove(best.getUUID());
        }
    }

    /** Whom it is to hold back or holds; null: nobody. */
    @Nullable
    public NpcEntity toHold(NpcEntity npc) {
        return holds.get(npc.getUUID());
    }

    public void letsGo(NpcEntity npc) {
        holds.remove(npc.getUUID());
    }

    /** Whether it has its arms round somebody now, or is on the way to: no blow of his is meant for it. */
    boolean isHolding(NpcEntity npc) {
        return holds.containsKey(npc.getUUID());
    }

    // -------------------------------------------------------------------------
    // The one chance at a toll
    // -------------------------------------------------------------------------

    /** A toll has begun: the village's one chance at it is drawn, and one of those near enough goes for the bell. */
    void tolled(ServerLevel level, TollClock.Swing swing) {
        tries = null;
        blow = null;
        List<NpcEntity> near = new ArrayList<>();
        for (NpcEntity one : able) if (isInReach(one)) near.add(one);
        if (near.isEmpty()) return;
        boolean isTrue = TollerDefence.strikesTrue(chances(), level.random.nextFloat());
        // A true one falls after the best moment, which is left to the players, also to one whose word is long on its way; the other after the bell has rung.
        TollerAct act = toller.clip().act();
        double at = isTrue ? Math.min(act.closes() - 1, act.perfectUntil() + 1 + TollClock.MOST_DELAY_MS / 50 + level.random.nextInt(act.drawn(1) * 11 / 20)) : act.rings() + 2 + level.random.nextInt(4);
        tries = oneOf(level, near, toller.position());
        blow = new Try(level.getGameTime() + Math.round(TollClock.elapsedAt(act, at, swing)), isTrue);
    }

    /** The bell he has thrown will come down there: one chance at it as at a toll, once it sticks. */
    void fallen(ServerLevel level, Vec3 spot) {
        tries = null;
        blow = null;
        List<NpcEntity> near = new ArrayList<>();
        for (NpcEntity one : able) {
            if (isAble(one) && !shoots(one) && one.position().distanceToSqr(spot) <= TollerDefence.GUARD_REACH * TollerDefence.GUARD_REACH) near.add(one);
        }
        if (near.isEmpty()) return;
        boolean isTrue = TollerDefence.strikesTrue(chances(), level.random.nextFloat());
        double from = TollerFall.WINDOW.perfectUntil() + 10, at = isTrue ? from + level.random.nextInt(25) : TollerFall.OUT + 1 + level.random.nextInt(2);
        tries = oneOf(level, near, spot);
        blow = new Try(level.getGameTime() + Math.round(at - TollerFall.AIMED), isTrue);
    }

    /**
     * How many the village's one chance is counted for: every one who could come, also who is at the Risen or on its round further off, as many
     * as ever stood round him. Counted by who is near, a village of eight had the chance of three (12-31).
     */
    private int chances() {
        int could = 0;
        for (NpcEntity npc : able) if (isAble(npc)) could++;
        return Math.min(could, mostHere());
    }

    /** Any of those close by; is nobody that close, any of them all. */
    private static NpcEntity oneOf(ServerLevel level, List<NpcEntity> near, Vec3 at) {
        List<NpcEntity> close = near.stream().filter(npc -> npc.position().distanceToSqr(at) <= RUNS_FROM * RUNS_FROM || shoots(npc)).toList();
        List<NpcEntity> from = close.isEmpty() ? near : close;
        return from.get(level.random.nextInt(from.size()));
    }

    private boolean isAble(NpcEntity npc) {
        return isStillGood(npc) && !isHolding(npc) && !down.contains(npc.getUUID()) && !npc.isHushed() && isFit(npc) && npc.getProfession() != Profession.MAGE && !npc.isSleeping()
                && npc.level().getGameTime() >= away.getOrDefault(npc.getUUID(), 0L);
    }

    private boolean isInReach(NpcEntity npc) {
        if (!isAble(npc)) return false;
        double reach = shoots(npc) ? TollerDefence.ARCHER_REACH : TollerDefence.GUARD_REACH;
        return npc.distanceToSqr(toller) <= reach * reach && toller.hasLineOfSight(npc)
                && (!shoots(npc) || ArcherBowUtils.findPlainArrowSlot(npc.getInventory()) >= 0);
    }

    /** Its try at the bell, or null when it is not the one. */
    @Nullable
    public Try tryOf(NpcEntity npc) {
        return tries == npc ? blow : null;
    }

    public void done(NpcEntity npc) {
        if (tries != npc) return;
        tries = null;
        blow = null;
    }
}
