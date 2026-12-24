package com.alex.test.village.raid;

import com.alex.test.village.WalkFeel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.entity.monster.illager.SpellcasterIllager;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Raiders reach the village, round 2 (12-21, switch {@code raidletgo}): one raider and a foe it cannot
 * get at. Minecraft's raiders only march while they have nobody to fight, and keep whoever they saw: a
 * raider that saw an archer up on a wall, or a villager behind a window, stood below it for good.
 *
 * <p>Looked at once a second. The raider is getting at its foe while it hits or could shoot it, casts, comes
 * nearer it, or is still on its way (moving). Six seconds of none of that, or 25 of walking about without
 * coming any nearer: that foe is left alone for 20 seconds (a minute the next time running), and with no
 * target the raider's march goes on. In reach meanwhile, the foe counts again at once. With one foe left
 * alone the next out of reach is given up after 3 seconds, so a wall full of archers holds nobody long.
 */
final class RaidStandoff {

    private static final long STOOD_TICKS = 6 * 20;
    private static final long STOOD_AGAIN_TICKS = 2 * 20;
    private static final long NO_NEARER_TICKS = 25 * 20;
    /** Every foe is given this long, however long the raider has stood before the last one. */
    private static final long FOE_TICKS = 3 * 20;
    private static final long LEAVE_TICKS = 20 * 20;
    private static final long LEAVE_AGAIN_TICKS = 60 * 20;
    /** This much nearer the foe, or this far from where it stood (squared), is getting somewhere. */
    private static final double NEARER = 1.0;
    private static final double MOVED_SQ = 3.0 * 3.0;
    /** How far Minecraft's own attack goals shoot: crossbow, bow, a witch's potion or a trident, an evoker's fangs. */
    private static final double CROSSBOW = 8.0;
    private static final double BOW = 15.0;
    private static final double THROW = 10.0;
    private static final double FANGS = 16.0;

    /** Somebody left alone who hits it from this near (squared) on its own floor counts again: it fights back. */
    private static final double HITS_SQ = 4.0 * 4.0;
    private static final double HITS_Y = 1.5;

    /** A foe taken this lately is the one it is fighting (target goals set theirs again every other tick). */
    private static final long KEPT_TICKS = 4;

    /** Raiders leaving somebody alone now: read by every mob's change of target, so it holds only those. Server thread. */
    private static final Map<Mob, RaidStandoff> LEAVING = new IdentityHashMap<>();

    private final PathfinderMob raider;
    @Nullable private LivingEntity foe;
    /** The least distance to the foe so far and since when; where the raider stood and since when. */
    private double nearest;
    private long nearerAt;
    private Vec3 stoodAt = Vec3.ZERO;
    private long stoodSince;
    /** Foes left alone, until when; and those given up once already, so the next time is for longer. */
    private final Map<UUID, Long> left = new HashMap<>();
    private final Map<UUID, Long> before = new HashMap<>();
    /** While somebody is left alone: the foe it took last, and when. */
    @Nullable private LivingEntity kept;
    private long keptAt;

    RaidStandoff(PathfinderMob raider) {
        this.raider = raider;
    }

    /** Once a second. {@code free}: it is marching or fighting, under no other orders (a retreat, goods, a captive). */
    void check(long now, boolean free) {
        if (!WalkFeel.raidLetGo || !free) {
            forget();
            return;
        }
        left.values().removeIf(until -> now >= until || until - now > LEAVE_AGAIN_TICKS);
        before.values().removeIf(until -> now >= until);
        if (left.isEmpty()) LEAVING.remove(raider);
        LivingEntity target = raider.getTarget();
        if (target == null || !target.isAlive()) {
            foe = null;
            stand(now);
            return;
        }
        double distance = Math.sqrt(raider.distanceToSqr(target));
        if (target != foe) {
            // How long it has stood is not started over: archers taking turns would hold it there for good.
            foe = target;
            nearest = distance;
            nearerAt = now;
        }
        if (distance <= nearest - NEARER || getsAt(target)) {
            nearest = Math.min(nearest, distance);
            nearerAt = now;
            stand(now);
            return;
        }
        if (raider.position().distanceToSqr(stoodAt) > MOVED_SQ) stand(now);
        long patience = left.isEmpty() ? STOOD_TICKS : STOOD_AGAIN_TICKS;
        long tried = now - nearerAt;
        if (tried >= FOE_TICKS && now - stoodSince >= patience || tried >= NO_NEARER_TICKS) leave(target, now);
    }

    /** It has a foe and gets at it now ({@code raidlost}: that is no lost raider). */
    boolean getsAtFoe() {
        LivingEntity target = raider.getTarget();
        return target != null && target.isAlive() && getsAt(target);
    }

    private void stand(long now) {
        stoodAt = raider.position();
        stoodSince = now;
    }

    private void leave(LivingEntity target, long now) {
        UUID id = target.getUUID();
        boolean again = before.containsKey(id);
        long until = now + (again ? LEAVE_AGAIN_TICKS : LEAVE_TICKS);
        left.put(id, until);
        before.put(id, until + LEAVE_AGAIN_TICKS);
        LEAVING.put(raider, this);
        foe = null;
        kept = null;
        RaidNavCount.noteFight(RaidNavCount.FightEvent.LET_GO, raider);
        // A running target goal sets its foe again every tick.
        for (WrappedGoal goal : raider.targetSelector.getAvailableGoals()) goal.stop();
        raider.setTarget(null);
    }

    /** It is hitting, shooting or casting at {@code target}, or could from where it stands. */
    private boolean getsAt(LivingEntity target) {
        if (raider.getLastHurtMob() == target && raider.tickCount - raider.getLastHurtMobTimestamp() < STOOD_TICKS) return true;
        if (!raider.getSensing().hasLineOfSight(target)) return false;
        // Casting, drawing a bow or winding a crossbow at somebody it sees.
        if (raider instanceof SpellcasterIllager caster && caster.isCastingSpell() || raider.isUsingItem()) return true;
        return inReach(target);
    }

    private boolean inReach(LivingEntity target) {
        if (!raider.getSensing().hasLineOfSight(target)) return false;
        double shoots = shootsFrom();
        if (shoots > 0 && raider.distanceToSqr(target) <= shoots * shoots) return true;
        return raider.isWithinMeleeAttackRange(target);
    }

    private double shootsFrom() {
        if (raider.isHolding(stack -> stack.getItem() instanceof CrossbowItem)) return CROSSBOW;
        if (raider.isHolding(stack -> stack.getItem() instanceof BowItem)) return BOW;
        if (raider instanceof Witch || raider instanceof Drowned && raider.isHolding(Items.TRIDENT)) return THROW;
        return raider instanceof SpellcasterIllager ? FANGS : 0;
    }

    /**
     * From every mob's change of target: who {@code mob} goes for instead of {@code target}. Usually
     * {@code target} itself; for somebody it leaves alone the foe it was fighting (an archer's arrow or a
     * player seen on a roof must not break off that fight), or nobody.
     */
    @Nullable
    static LivingEntity onTarget(Mob mob, @Nullable LivingEntity target) {
        if (target == null || LEAVING.isEmpty()) return target;
        RaidStandoff standoff = LEAVING.get(mob);
        if (standoff == null) return target;
        long now = mob.level().getGameTime();
        if (!standoff.leaves(target, now)) {
            standoff.kept = target;
            standoff.keptAt = now;
            return target;
        }
        LivingEntity fighting = standoff.kept;
        return fighting != null && fighting.isAlive() && !fighting.isRemoved() && now >= standoff.keptAt
                && now - standoff.keptAt <= KEPT_TICKS && !standoff.leaves(fighting, now) ? fighting : null;
    }

    /**
     * From every look for a foe: {@code mob} passes over {@code target} for now. Else the nearest one, left alone
     * up on its wall, would hide everybody behind it.
     */
    static boolean overlooks(@Nullable Entity mob, LivingEntity target) {
        if (LEAVING.isEmpty() || !(mob instanceof Mob) || mob.level().isClientSide()) return false;
        RaidStandoff standoff = LEAVING.get(mob);
        return standoff != null && standoff.leaves(target, mob.level().getGameTime());
    }

    private boolean leaves(LivingEntity target, long now) {
        Long until = left.get(target.getUUID());
        if (until == null || now >= until) return false;
        if (!WalkFeel.raidLetGo || inReach(target) || hitBy(target)) {
            left.remove(target.getUUID());
            return false;
        }
        return true;
    }

    /** {@code target} hit it just now, by hand and from close by: with a sword, from further than the raider itself reaches. */
    private boolean hitBy(LivingEntity target) {
        // Vanilla forgets it after two seconds. An arrow is no hit by hand: archers behind a fence stay left alone.
        DamageSource by = raider.getLastDamageSource();
        return by != null && by.isDirect() && by.getEntity() == target
                && raider.distanceToSqr(target) <= HITS_SQ && Math.abs(raider.getY() - target.getY()) < HITS_Y;
    }

    /** Leaving nobody alone any more: other orders, the raider is gone, or the switch went off. */
    void forget() {
        foe = null;
        kept = null;
        left.clear();
        LEAVING.remove(raider);
    }

    /** Once a second: raiders dead or gone from the world. */
    static void forgetGone() {
        if (!LEAVING.isEmpty()) LEAVING.keySet().removeIf(mob -> mob.isRemoved() || !mob.isAlive());
    }

    static void clearAll() {
        LEAVING.clear();
    }
}
