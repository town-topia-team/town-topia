package com.alex.test.village.raid;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageContainers;
import com.alex.test.village.shelter.ShelterWatch;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything the Raiding Thief does (docs/features/raids/2026-12-22-raiding-thief.plan.md), its only goal:
 * <ol>
 * <li>waits by the camp's fire, sets off at a random moment of the raid, and near the houses goes on tiptoe;</li>
 * <li>somebody too close, or a hit: hands up, then the knife, until nobody is about any more;</li>
 * <li>in a storage room it fills its bag, and from there on it only ever runs: at the sight of anybody, at any hit,
 *     or with the bag full, back to the camp, and out again after a breather.</li>
 * </ol>
 * Once the raid breaks it runs home with the rest. In no raid (a summoned one) it stands about and fights.
 */
final class ThiefGoal extends Goal {

    static final int PRIORITY = 1;
    /** Looks about this often. */
    private static final int LOOK_TICKS = 5;
    private static final int RAID_TICKS = 20;
    /** This near the camp's fire it is home (as the looters). */
    private static final double HOME_SQ = 3.5 * 3.5;
    /** Nothing to rob, or no way to it: looked for again after this. */
    private static final int LOOK_AGAIN_TICKS = 10 * 20;
    /** On its way back with nothing to rob: looked for again this often. */
    private static final int REPICK_TICKS = 5 * 20;
    /** A room it could not get into is left alone this long; a container it could not reach or empty, longer. */
    private static final int SKIP_ROOM_TICKS = 60 * 20;
    private static final int SKIP_CHEST_TICKS = 5 * 60 * 20;
    /**
     * Not {@link #NEARER} blocks nearer the container in this long: it cannot get there. Three minutes on a known way (it
     * may lead all along a wall to a gate on the far side); off one a tick counts for {@link #OFF_ROUTE}, so 45 seconds.
     */
    private static final int NO_NEARER_TICKS = 3 * 60 * 20;
    private static final int OFF_ROUTE = 4;
    private static final double NEARER = 2.0;
    /** From one container of a room to the next. */
    private static final int NEXT_CHEST_TICKS = 20 * 20;
    private static final int SPARKLE_TICKS = 10;
    /** A foe gone this far off is gone. */
    private static final double LOST_SQ = 24.0 * 24.0;
    /** Out of its reach this long, it runs after its foe again. */
    private static final int STEP_IN_TICKS = 8;
    /** Standing still this long, it no longer walks its walking clip. */
    private static final int STILL_TICKS = 4;
    private static final double MOVED_SQ = 0.01 * 0.01;
    private static final float TURN_MOST = 25.0F;

    private final RaidThief thief;
    /** Whose it is; null for a summoned one. */
    @Nullable private ThiefMaster raid;
    private int raidAskedAt = Integer.MIN_VALUE / 2;
    private ThiefWalk walk;

    /** The container it is after. */
    @Nullable private ThiefMaster.Aim aim;
    /** Containers, and rooms by their door, left alone until this game time. */
    private final Map<BlockPos, Long> skipped = new HashMap<>();
    @Nullable private BlockPos nearestTo;
    private double nearest;
    private int noNearer;
    /** With nothing to rob in mind it looks again at this tick. */
    private int pickAt;

    /** At a container: ticks spent on this one, and the one whose lid it holds open. */
    private int stuffed;
    @Nullable private BlockPos openLid;
    private int nextChestTicks;

    @Nullable private LivingEntity foe;
    private int foundTicks;
    private int calm;
    private int noReach;
    private int outOfReach;
    private boolean stands;

    private Vec3 lastAt = Vec3.ZERO;
    private int still;

    ThiefGoal(RaidThief thief) {
        this.thief = thief;
        this.walk = new ThiefWalk(thief, null);
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        return true;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    /** The container it is after; null when it is after none. */
    @Nullable
    BlockPos aimedAt() {
        return aim == null ? null : aim.chest();
    }

    // -------------------------------------------------------------------------
    // Every tick
    // -------------------------------------------------------------------------

    @Override
    public void tick() {
        if (!(thief.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        findRaid();
        noteStill();
        if (raid != null && raid.isRetreating() && thief.mood() != ThiefMood.FLEEING) {
            if (thief.mood() == ThiefMood.WAITING && raid.leaveCamp(thief)) return;
            go(level, ThiefMood.FLEEING);
        }
        if (thief.tickCount % LOOK_TICKS == 0) lookAbout(level);
        switch (thief.mood()) {
            case WAITING -> waiting(level, now);
            case JOGGING, SNEAKING -> onItsWay(level, now);
            case STUFFING -> stuffing(level, now);
            case FLEEING -> fleeing(level);
            case FOUND -> found(level);
            case FIGHTING -> fighting(level);
        }
        if (thief.isAlive() && !thief.isRemoved()) thief.setClip(clip());
    }

    private void findRaid() {
        if (thief.tickCount - raidAskedAt < RAID_TICKS) return;
        raidAskedAt = thief.tickCount;
        ThiefMaster found = thief.master();
        if (found == raid) return;
        walk.stop();
        raid = found;
        walk = new ThiefWalk(thief, raid == null ? null : raid.village().raids());
        aim = null;
    }

    private void noteStill() {
        Vec3 at = thief.position();
        double dx = at.x - lastAt.x, dz = at.z - lastAt.z;
        still = dx * dx + dz * dz > MOVED_SQ ? 0 : still + 1;
        lastAt = at;
    }

    private void go(ServerLevel level, ThiefMood next) {
        closeLid(level);
        walk.stop();
        thief.setMood(next);
        stuffed = 0;
        nextChestTicks = 0;
        nearestTo = null;
        if (next == ThiefMood.FLEEING) walk.hurry();
        // Homeward: that container is free for another thief.
        if (next == ThiefMood.FLEEING || next == ThiefMood.WAITING) aim = null;
        if (next != ThiefMood.FIGHTING && next != ThiefMood.FOUND) {
            foe = null;
            thief.setTarget(null);
        }
    }

    private ThiefClip clip() {
        boolean moves = still < STILL_TICKS;
        return switch (thief.mood()) {
            case WAITING -> ThiefClip.IDLE;
            case JOGGING, FLEEING -> moves ? ThiefClip.RUN : ThiefClip.IDLE;
            case SNEAKING -> moves ? ThiefClip.SNEAK : ThiefClip.IDLE;
            case STUFFING -> stuffed > 0 ? ThiefClip.STUFF : moves ? ThiefClip.SNEAK : ThiefClip.IDLE;
            case FOUND -> ThiefClip.FOUND;
            case FIGHTING -> stands ? ThiefClip.KNIFE_STAND : moves ? ThiefClip.KNIFE_RUN : ThiefClip.IDLE;
        };
    }

    // -------------------------------------------------------------------------
    // The trip
    // -------------------------------------------------------------------------

    private void waiting(ServerLevel level, long now) {
        if (raid == null) return;
        BlockPos fire = raid.homeOf(thief);
        if (fire != null && fire.distToCenterSqr(thief.position()) < 10.0 * 10.0) face(Vec3.atCenterOf(fire));
        if (now < thief.setOffAt() || thief.tickCount % RAID_TICKS != 0 || raid.isDone(thief)) return;
        aim = pick(level, now);
        if (aim == null) {
            // Nothing left for it. A Bad Omen raid has no camp to wait at: it is gone, and looks again later.
            if (raid.hasNoCamp() && raid.home(level, thief)) return;
            thief.setOffAt(now + LOOK_AGAIN_TICKS);
            return;
        }
        raid.setsOff(thief);
        go(level, raid.sneaks(thief, toHouses(), false) ? ThiefMood.SNEAKING : ThiefMood.JOGGING);
    }

    /** To the container it is after; with none left to rob, back to the camp the way it came. */
    private void onItsWay(ServerLevel level, long now) {
        if (raid == null) {
            go(level, ThiefMood.WAITING);
            return;
        }
        if (thief.tickCount % RAID_TICKS == 0) {
            boolean sneaking = thief.mood() == ThiefMood.SNEAKING;
            if (raid.sneaks(thief, toHouses(), sneaking) != sneaking) {
                go(level, sneaking ? ThiefMood.JOGGING : ThiefMood.SNEAKING);
            }
            if (aim != null && !raid.worthRobbing(level, aim.chest())) aim = pick(level, now);
        }
        if (aim == null && thief.tickCount >= pickAt) {
            pickAt = thief.tickCount + REPICK_TICKS;
            aim = pick(level, now);
        }
        double speed = thief.mood() == ThiefMood.SNEAKING ? ThiefMath.SNEAK : ThiefMath.RUN;
        if (aim == null) {
            BlockPos camp = raid.homeOf(thief);
            if (camp == null || isHome(camp)) {
                if (raid.home(level, thief)) return;
                go(level, ThiefMood.WAITING);
                thief.setOffAt(now + LOOK_AGAIN_TICKS);
                return;
            }
            walk.toward(camp, speed, ThiefWalk.To.HOME);
            return;
        }
        if (ShelterWatch.isOnFloor(aim.room(), thief.blockPosition())) {
            // It made it into the loot room: from here on it no longer fights, it only ever runs.
            aim = raid.pickIn(level, thief, aim.room(), skips(now));
            if (aim == null) aim = pick(level, now);
            else go(level, ThiefMood.STUFFING);
            return;
        }
        if (!walk.toward(aim.chest(), speed, ThiefWalk.To.CONTAINER) || getsNoNearer(aim.chest())) {
            skip(aim.room().getDoorPos(), now, raid.leavesAlone(SKIP_ROOM_TICKS));
            walk.stop();
            aim = pick(level, now);
        }
    }

    /** Fills its bag from this container, then from the others of the room, until it is full or there is nothing more. */
    private void stuffing(ServerLevel level, long now) {
        if (raid == null || aim == null) {
            leave(level);
            return;
        }
        if (!canReach(level, aim)) {
            closeLid(level);
            stuffed = 0;
            if (++nextChestTicks > NEXT_CHEST_TICKS || !walk.toward(aim.chest(), ThiefMath.SNEAK, ThiefWalk.To.CONTAINER)) {
                skip(aim.chest(), now, SKIP_CHEST_TICKS);
                nextChest(level, now);
            }
            return;
        }
        if (stuffed == 0) {
            walk.stop();
            openLid(level, aim.chest());
        }
        face(Vec3.atCenterOf(aim.chest()));
        if (++stuffed % ThiefMath.STACK_TICKS != 0) return;
        boolean took = raid.pocket(level, thief, aim.chest());
        if (took) {
            thief.setFullBag(true);
            level.playSound(null, thief, SoundEvents.BUNDLE_INSERT, SoundSource.HOSTILE, 0.8F, 0.9F);
        } else {
            // Emptied by somebody else, or it does not give its things up: not tried again and again.
            skip(aim.chest(), now, SKIP_CHEST_TICKS);
        }
        if (raid.isFull(thief)) {
            leave(level);
        } else if (!took || !raid.worthRobbing(level, aim.chest())) {
            nextChest(level, now);
        }
    }

    private void nextChest(ServerLevel level, long now) {
        closeLid(level);
        stuffed = 0;
        nextChestTicks = 0;
        Building room = aim.room();
        aim = raid.pickIn(level, thief, room, skips(now));
        if (aim == null) leave(level);
    }

    /** Done in this room: home at a run with what it has; empty-handed it sneaks on to another. */
    private void leave(ServerLevel level) {
        aim = null;
        go(level, isCarrying() ? ThiefMood.FLEEING : ThiefMood.SNEAKING);
    }

    private void fleeing(ServerLevel level) {
        if (raid == null) {
            go(level, ThiefMood.WAITING);
            return;
        }
        if (thief.getTarget() != null) thief.setTarget(null);
        if (isCarrying() && thief.tickCount % SPARKLE_TICKS == 0) RaidLoot.sparkle(level, thief);
        if (raid.givesUp(level, thief, walk.onARoute())) return;
        BlockPos camp = raid.homeOf(thief);
        if (camp == null) return;
        if (isHome(camp)) {
            aim = null;
            if (!raid.home(level, thief)) go(level, ThiefMood.WAITING);
            return;
        }
        walk.toward(camp, ThiefMath.RUN, ThiefWalk.To.HOME);
    }

    private boolean isCarrying() {
        return raid == null ? RaidLoot.isCarrying(thief) : raid.isCarrying(thief);
    }

    private boolean isHome(BlockPos camp) {
        return thief.distanceToSqr(Vec3.atBottomCenterOf(camp)) <= HOME_SQ;
    }

    @Nullable
    private ThiefMaster.Aim pick(ServerLevel level, long now) {
        nearestTo = null;
        return raid.pick(level, thief, skips(now));
    }

    private java.util.function.Predicate<BlockPos> skips(long now) {
        skipped.values().removeIf(until -> now >= until);
        return skipped::containsKey;
    }

    private void skip(BlockPos what, long now, int ticks) {
        skipped.put(what.immutable(), now + ticks);
    }

    /** Within arm's length of the container and in its room, not on the other side of the wall. */
    private boolean canReach(ServerLevel level, ThiefMaster.Aim at) {
        Vec3 chest = Vec3.atCenterOf(at.chest());
        return ThiefMath.reaches(chest.x - thief.getX(), chest.y - thief.getY(), chest.z - thief.getZ())
                && ShelterWatch.isOnFloor(at.room(), thief.blockPosition());
    }

    /** It has been walking toward {@code to} for a while and got no nearer. */
    private boolean getsNoNearer(BlockPos to) {
        double distance = Math.sqrt(to.distToCenterSqr(thief.position()));
        if (!to.equals(nearestTo) || distance <= nearest - NEARER) {
            nearestTo = to;
            nearest = distance;
            noNearer = 0;
        }
        noNearer += walk.onARoute() ? 1 : OFF_ROUTE;
        return noNearer > NO_NEARER_TICKS;
    }

    /** Blocks to the nearest building's door. */
    private double toHouses() {
        double best = Double.MAX_VALUE;
        for (Building building : raid.village().getBuildings()) {
            BlockPos door = building.getDoorPos();
            if (door != null) best = Math.min(best, door.distToCenterSqr(thief.position()));
        }
        return Math.sqrt(best);
    }

    private void openLid(ServerLevel level, BlockPos chest) {
        closeLid(level);
        openLid = chest;
        StorageContainers.setOpen(level, chest, true);
    }

    /** The container whose lid it holds open; null for none. */
    @Nullable
    BlockPos openLid() {
        return openLid;
    }

    /** Loaded in the middle of a theft: that lid is still open, and shut with the next thing it does. */
    void leftOpen(BlockPos lid) {
        openLid = lid;
    }

    void closeLid(ServerLevel level) {
        if (openLid == null) return;
        StorageContainers.setOpen(level, openLid, false);
        openLid = null;
    }

    // -------------------------------------------------------------------------
    // Eyes
    // -------------------------------------------------------------------------

    /** Somebody who would raise the alarm: a player (not in creative), a villager or guard, a villager of Minecraft's, a golem. */
    static boolean couldNotice(LivingEntity who) {
        return (who instanceof Player || who instanceof NpcEntity && !(who instanceof MayorEntity)
                        || who instanceof AbstractVillager || who instanceof IronGolem || who instanceof SnowGolem)
                && who.isAlive() && !who.isSleeping() && !who.isInvisible() && who.canBeSeenAsEnemy()
                && !RaidKidnap.isCaptive(who);
    }

    private void lookAbout(ServerLevel level) {
        ThiefMood mood = thief.mood();
        if (mood.fightsWhenSpotted()) {
            LivingEntity who = nearest(level, ThiefMath.SPOT_RANGE);
            if (who != null) foundOut(level, who);
        } else if (mood == ThiefMood.STUFFING && nearest(level, ThiefMath.DANGER_RANGE) != null) {
            runOff(level);
        }
    }

    private boolean isIgnored(LivingEntity who) {
        return raid != null && raid.ignores(who);
    }

    /** The nearest one within {@code range} it has in clear sight. */
    @Nullable
    private LivingEntity nearest(ServerLevel level, double range) {
        List<LivingEntity> near = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class,
                thief.getBoundingBox().inflate(range), who -> couldNotice(who) && !isIgnored(who) && thief.canAttack(who)
                        && thief.distanceToSqr(who) <= range * range));
        near.sort(Comparator.comparingDouble(thief::distanceToSqr));
        for (LivingEntity who : near) {
            if (thief.getSensing().hasLineOfSight(who)) return who;
        }
        return null;
    }

    /** It was hurt by {@code by} (null: a fall, a fire). */
    void onHurt(ServerLevel level, @Nullable Entity by) {
        ThiefMood mood = thief.mood();
        if (mood == ThiefMood.STUFFING) {
            runOff(level);
            return;
        }
        // Its own side's stray arrows are no reason to turn on them.
        if (mood == ThiefMood.FLEEING || !(by instanceof LivingEntity who) || who instanceof Enemy || !thief.canAttack(who) || isIgnored(who)) return;
        if (mood == ThiefMood.FOUND || mood == ThiefMood.FIGHTING) {
            if (foe == null || !foe.isAlive() || thief.distanceToSqr(who) < thief.distanceToSqr(foe)) foe = who;
            calm = 0;
            return;
        }
        foundOut(level, who);
    }

    private void foundOut(ServerLevel level, LivingEntity who) {
        boolean onTheWay = thief.mood().unseen();
        go(level, ThiefMood.FOUND);
        foe = who;
        foundTicks = 0;
        level.playSound(null, thief, SoundEvents.PILLAGER_AMBIENT, SoundSource.HOSTILE, 1.0F, 1.6F);
        if (raid != null && onTheWay) raid.noteSpotted(level, thief);
    }

    /** Disturbed in the storage room: home, at once. */
    private void runOff(ServerLevel level) {
        aim = null;
        go(level, ThiefMood.FLEEING);
        if (raid == null) return;
        if (isCarrying()) raid.noteRuns(level, thief);
        else raid.noteSpotted(level, thief);
    }

    // -------------------------------------------------------------------------
    // The knife
    // -------------------------------------------------------------------------

    /** Hands up, then the knife comes out. */
    private void found(ServerLevel level) {
        if (foe != null) face(foe.getEyePosition());
        if (++foundTicks < ThiefMath.FOUND_TICKS) return;
        go(level, ThiefMood.FIGHTING);
        calm = 0;
        noReach = 0;
        outOfReach = 0;
        stands = false;
    }

    private void fighting(ServerLevel level) {
        if (foe == null || !foe.isAlive() || foe.isRemoved() || foe.level() != level || !thief.canAttack(foe) || isIgnored(foe)
                || thief.distanceToSqr(foe) > LOST_SQ) {
            foe = nearest(level, ThiefMath.FIGHT_RANGE);
            stands = false;
        }
        boolean near = foe != null && thief.distanceToSqr(foe) <= ThiefMath.FIGHT_RANGE * ThiefMath.FIGHT_RANGE;
        calm = near ? 0 : calm + 1;
        if (calm >= ThiefMath.CALM_TICKS) {
            // Out of trips: it only came out after somebody near the camp.
            if (raid != null && raid.isDone(thief)) go(level, ThiefMood.FLEEING);
            else if (raid == null || level.getGameTime() < thief.setOffAt() && isHomeNear()) go(level, ThiefMood.WAITING);
            else {
                raid.setsOff(thief);
                go(level, ThiefMood.SNEAKING);
            }
            return;
        }
        if (thief.getTarget() != foe) thief.setTarget(foe);
        if (foe == null) {
            walk.stop();
            return;
        }
        boolean reach = thief.isWithinMeleeAttackRange(foe) && thief.getSensing().hasLineOfSight(foe);
        noReach = reach || !near ? 0 : noReach + 1;
        if (noReach >= ThiefMath.NO_REACH_TICKS) {
            // Up on a roof, or always a step ahead: not worth the wait out here.
            go(level, raid == null ? ThiefMood.WAITING : ThiefMood.FLEEING);
            return;
        }
        outOfReach = reach ? 0 : outOfReach + 1;
        if (reach && !stands) {
            stands = true;
            walk.stop();
        } else if (stands && outOfReach > STEP_IN_TICKS) {
            stands = false;
        }
        if (!stands) {
            thief.getLookControl().setLookAt(foe, 30.0F, 30.0F);
            walk.after(foe, ThiefMath.RUN);
            return;
        }
        face(foe.getEyePosition());
        if (reach && thief.clip() == ThiefClip.KNIFE_STAND && ThiefMath.cuts(thief.clipTicks())) {
            level.playSound(null, thief, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 0.5F, 1.4F);
            thief.doHurtTarget(foe);
        }
    }

    private boolean isHomeNear() {
        BlockPos camp = raid.homeOf(thief);
        return camp != null && camp.distToCenterSqr(thief.position()) < 16.0 * 16.0;
    }

    /** Turns body and head to {@code at}, standing. */
    private void face(Vec3 at) {
        double dx = at.x - thief.getX(), dz = at.z - thief.getZ();
        if (dx * dx + dz * dz < 1.0e-4) return;
        float yaw = Mth.approachDegrees(thief.getYRot(), (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F, TURN_MOST);
        thief.setYRot(yaw);
        thief.setYBodyRot(yaw);
        thief.getLookControl().setLookAt(at);
    }
}
