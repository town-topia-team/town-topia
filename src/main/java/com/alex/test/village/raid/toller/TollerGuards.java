package com.alex.test.village.raid.toller;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.archer.ArcherBowUtils;
import com.alex.test.village.villagers.cleric.behavior.KnockedDown;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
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
 * The defenders round one Toller: who has which place, and which one of them tries for the bell at this toll and whether it will
 * strike true ({@link TollerDefence}). What each of them does about it: {@code TollerGuardActivity}. Server only.
 */
public final class TollerGuards {

    /** What a blow of his costs a defender, whichever: one heart. */
    static final float HURTS = 2;
    /** Beside its place there may be a wall: looked for so far to either side of it (degrees), then further in. */
    private static final float[] ASIDE = {0, 18, -18, 36, -36};
    /** Archers and mages stand further out: over the heads of the others. */
    private static final double SHOOTS_FROM = 8.5;
    private static final float TURNS = 2;
    private static final double STAYS_NEAR = 32, OTHERS_NEAR = 12;
    private static final int STRUCK_LATELY = 80;

    /** One defender's try: when its blow falls (game time), and whether it is a true one or comes too late. */
    public record Try(long at, boolean isTrue) {}

    private static final class Place {
        final NpcEntity npc;
        final int number;

        Place(NpcEntity npc, int number) {
            this.npc = npc;
            this.number = number;
        }
    }

    private final Toller toller;
    private final Map<UUID, Place> round = new LinkedHashMap<>();
    private final Map<UUID, Long> rests = new HashMap<>();
    /** Where he walks to; it turns slowly, or the whole ring would run when he turns for a blow. */
    private float heading = Float.NaN;
    /** Defender -> the called one it is to hold back at this toll, or holds. */
    private final Map<UUID, NpcEntity> holds = new HashMap<>();
    /** A world loaded again: who stood round him, and who was to hold whom (defender -> called one). */
    private final Set<UUID> stoodRound = new HashSet<>();
    private final Map<UUID, UUID> held = new HashMap<>();
    @Nullable private NpcEntity tries;
    /** The Risen are about ({@link RisenBand}): how many of the defenders near him stay on him then, counted once a second. */
    private boolean withRisen;
    private int stays;
    @Nullable private Try blow;

    TollerGuards(Toller toller) {
        this.toller = toller;
    }

    void tick() {
        round.values().removeIf(one -> !one.npc.isAlive() || one.npc.isRemoved() || one.npc.knockedDown() != null);
        if (Float.isNaN(heading)) heading = toller.getYRot();
        else if (toller.clip().kin() == TollerClip.WALK) heading = Mth.approachDegrees(heading, toller.getYRot(), TURNS);
        if (withRisen && toller.tickCount % 20 == 0) {
            int near = toller.level().getEntitiesOfClass(NpcEntity.class, toller.getBoundingBox().inflate(STAYS_NEAR), this::mayStay).size();
            stays = RisenRules.staysOnHim(near, TollerDefence.RING_MOST);
        }
    }

    void withRisen(boolean about) {
        withRisen = about;
    }

    private boolean mayStay(NpcEntity npc) {
        return npc.getProfession().isDefender() && Toller.mayHurt(npc) && TollerDefence.isFit(npc.getHealth(), npc.getMaxHealth());
    }

    /** Whether this one leaves the Risen to the others: at least half of the defenders near him are to be round him. */
    public boolean staysOnHim(NpcEntity npc) {
        if (!withRisen || npc.level() != toller.level() || !mayStay(npc) || isShotAtByRisen(npc)) return false;
        if (round.containsKey(npc.getUUID())) return round.size() <= stays;
        return round.size() < stays && hasRoomFor(npc) && npc.distanceToSqr(toller) <= STAYS_NEAR * STAYS_NEAR;
    }

    /** An archer or a mage has no blow for whoever hacks at it: it goes, and another one takes the place. */
    private static boolean isShotAtByRisen(NpcEntity npc) {
        return (npc.getProfession() == Profession.ARCHER || npc.getProfession() == Profession.MAGE) && npc.getLastHurtByMob() instanceof Risen
                && npc.tickCount - npc.getLastHurtByMobTimestamp() < STRUCK_LATELY;
    }

    /** Only the Risen are left to the others: any other monster near one who stays on him comes first, as always. */
    public static boolean hasOtherMonster(NpcEntity npc) {
        return !npc.level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, npc.getBoundingBox().inflate(OTHERS_NEAR), one -> one.isAlive() && !(one instanceof Risen) && !(one instanceof Toller)
                && com.alex.test.village.villagers.guard.settings.GuardMobPolicy.isHostileCreature(one) && npc.hasLineOfSight(one)).isEmpty();
    }

    public Collection<NpcEntity> all() {
        List<NpcEntity> all = new ArrayList<>();
        for (Place one : round.values()) all.add(one.npc);
        return all;
    }

    public boolean hasRoomFor(NpcEntity npc) {
        return (round.size() < TollerDefence.RING_MOST || round.containsKey(npc.getUUID()))
                && npc.level().getGameTime() >= rests.getOrDefault(npc.getUUID(), 0L);
    }

    /** It takes the free place nearest to it. False: there are enough of them. */
    public boolean join(NpcEntity npc) {
        if (!hasRoomFor(npc)) return false;
        if (round.containsKey(npc.getUUID())) return true;
        int best = -1;
        double near = Double.MAX_VALUE;
        for (int number = 0; number < TollerDefence.RING_MOST; number++) {
            int wanted = number;
            if (round.values().stream().anyMatch(one -> one.number == wanted)) continue;
            double far = spot(npc, TollerDefence.placeInRing(number), out(npc)).distanceToSqr(npc.position());
            if (far < near) {
                near = far;
                best = number;
            }
        }
        if (best < 0) return false;
        round.put(npc.getUUID(), new Place(npc, best));
        stoodRound.remove(npc.getUUID());
        UUID whom = held.remove(npc.getUUID());
        if (whom != null && toller.level() instanceof ServerLevel level && level.getEntity(whom) instanceof NpcEntity one) holds.put(npc.getUUID(), one);
        return true;
    }

    /** It has something else to do, and does not come back for {@code rest} ticks. */
    public void leave(NpcEntity npc, int rest) {
        round.remove(npc.getUUID());
        holds.remove(npc.getUUID());
        if (rest > 0) rests.put(npc.getUUID(), npc.level().getGameTime() + rest);
        if (tries == npc) done(npc);
    }

    /** It stood round him when the world was saved: it goes back to him, hurt or not. */
    public boolean stoodRound(NpcEntity npc) {
        return stoodRound.contains(npc.getUUID());
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag all = new ListTag(), pairs = new ListTag();
        Set<UUID> here = new HashSet<>(stoodRound);
        here.addAll(round.keySet());
        for (UUID id : here) all.add(NbtUtils.createUUID(id));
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

    private double out(NpcEntity npc) {
        return shoots(npc) || npc.getProfession() == Profession.MAGE ? SHOOTS_FROM : TollerDefence.ring(toller.act());
    }

    private static boolean shoots(NpcEntity npc) {
        return npc.getProfession() == Profession.ARCHER;
    }

    private Vec3 spot(NpcEntity npc, float way, double out) {
        return toller.position().add(Vec3.directionFromRotation(0, heading + way).scale(out));
    }

    /** Where it stands now: open ground with nothing between it and him; null: nowhere there. */
    @Nullable
    public Vec3 placeOf(ServerLevel level, NpcEntity npc) {
        Place mine = round.get(npc.getUUID());
        if (mine == null) return null;
        float way = TollerDefence.placeInRing(mine.number);
        for (double out : new double[] {out(npc), TollerDefence.ring(toller.act()) - 1.1}) {
            for (float aside : ASIDE) {
                Vec3 at = spot(npc, way + aside, out);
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

    /** He has called these: to each goes the nearest defender whose hands are free. */
    void called(List<NpcEntity> called) {
        for (NpcEntity one : called) {
            NpcEntity best = null;
            for (Place place : round.values()) {
                NpcEntity npc = place.npc;
                // One called itself still has its place until its next tick.
                if (npc == tries || called.contains(npc) || holds.containsKey(npc.getUUID()) || !TollerDefence.isFit(npc.getHealth(), npc.getMaxHealth())
                        || npc.distanceToSqr(one) > TollerDefence.HOLD_REACH * TollerDefence.HOLD_REACH) continue;
                if (best == null || npc.distanceToSqr(one) < best.distanceToSqr(one)) best = npc;
            }
            if (best != null) holds.put(best.getUUID(), one);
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
        for (Place one : round.values()) if (isInReach(one.npc)) near.add(one.npc);
        if (near.isEmpty()) return;
        boolean isTrue = TollerDefence.strikesTrue(near.size(), level.random.nextFloat());
        // A true one falls after the best moment, which is left to the players, also to one whose word is long on its way; the other after the bell has rung.
        TollerAct act = toller.clip().act();
        double at = isTrue ? Math.min(act.closes() - 1, act.perfectUntil() + 1 + TollClock.MOST_DELAY_MS / 50 + level.random.nextInt(act.drawn(1) * 11 / 20)) : act.rings() + 2 + level.random.nextInt(4);
        tries = near.get(level.random.nextInt(near.size()));
        blow = new Try(level.getGameTime() + Math.round(TollClock.elapsedAt(act, at, swing)), isTrue);
    }

    /** The bell he has thrown will come down there: one chance at it as at a toll, once it sticks. */
    void fallen(ServerLevel level, Vec3 spot) {
        tries = null;
        blow = null;
        List<NpcEntity> near = new ArrayList<>();
        for (Place one : round.values()) {
            if (isAble(one.npc) && !shoots(one.npc) && one.npc.position().distanceToSqr(spot) <= TollerDefence.GUARD_REACH * TollerDefence.GUARD_REACH) near.add(one.npc);
        }
        if (near.isEmpty()) return;
        boolean isTrue = TollerDefence.strikesTrue(near.size(), level.random.nextFloat());
        double from = TollerFall.WINDOW.perfectUntil() + 10, at = isTrue ? from + level.random.nextInt(25) : TollerFall.OUT + 1 + level.random.nextInt(2);
        tries = near.get(level.random.nextInt(near.size()));
        blow = new Try(level.getGameTime() + Math.round(at - TollerFall.AIMED), isTrue);
    }

    private boolean isAble(NpcEntity npc) {
        return !isHolding(npc) && !npc.isHushed() && TollerDefence.isFit(npc.getHealth(), npc.getMaxHealth()) && npc.getProfession() != Profession.MAGE;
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
