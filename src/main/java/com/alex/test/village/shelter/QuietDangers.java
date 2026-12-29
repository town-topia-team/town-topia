package com.alex.test.village.shelter;

import com.alex.test.Config;
import com.alex.test.village.VillageManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The monsters a village is afraid of that do nothing: one stuck in a hole, behind a wall or under a floor.
 *
 * <p>Villagers used to hide from such a monster for as long as it stood there, and the bell kept everyone in. Now a
 * monster that has neither moved nor hurt anyone for {@link QuietDanger#QUIET_TICKS} no longer sends anybody running,
 * keeps them hidden or keeps the alarm on. They go back to their day and their routes keep clear of the spot
 * ({@link #keepClear}) where there is another way. Defenders are still told of it and still fight it. It counts as a
 * danger again the moment it moves, hits somebody, or is after somebody it can see. Raiders always count.
 *
 * <p>Standing still only counts while it could have walked off: with no player within 32 blocks Minecraft lets every
 * monster stand about, and a healthy one at the door is no safer for it ({@link QuietDanger.Body}).
 *
 * <p>One per village, looked at once a second. Server thread only.
 */
public final class QuietDangers {

    private static final int LOOK_TICKS = 20;

    private final Map<UUID, QuietDanger> watched = new HashMap<>();
    /** The ones that count as harmless now, and the tile each stands on. */
    private final Map<UUID, BlockPos> quiet = new HashMap<>();

    /**
     * Whether {@code danger} has been still and harmless long enough for villagers to carry on. Asking starts the
     * count for one not seen before.
     */
    public boolean isQuiet(VillageManager village, @Nullable LivingEntity danger) {
        if (danger == null) return false;
        watch(village, danger);
        return quiet.containsKey(danger.getUUID());
    }

    /** Starts the count for a monster not seen before. */
    public void watch(VillageManager village, LivingEntity danger) {
        if (!Config.ignoreStillMonsters() || !(danger instanceof Mob mob) || com.alex.test.village.raid.RaidFoe.is(village, mob)) return;
        watched.computeIfAbsent(mob.getUUID(), id -> new QuietDanger(mob.getX(), mob.getY(), mob.getZ(),
                mob.getLastHurtMobTimestamp(), mob.level().getGameTime()));
    }

    /** As {@link #isQuiet(VillageManager, LivingEntity)} for one already known, by id. */
    public boolean isQuiet(UUID danger) {
        return quiet.containsKey(danger);
    }

    /** {@code attacker} hurt a villager or a player: it is a danger again. */
    public void hurtSomeone(LivingEntity attacker) {
        QuietDanger danger = watched.get(attacker.getUUID());
        if (danger != null) danger.hurtSomeone(attacker.level().getGameTime());
        quiet.remove(attacker.getUUID());
    }

    /** Whether there is any for routes to go round; false nearly always. */
    public boolean any() {
        return !quiet.isEmpty();
    }

    /**
     * The feet cells a route between these two tiles goes round where it can: those near every one of them, except
     * one that {@code from} or {@code to} is itself near. The route search moves a goal it is told to avoid to the
     * nearest other tile, up to three blocks off and maybe behind a wall: a villager whose bed was beside a stuck
     * monster would stop short of it, and try again all night.
     */
    public Set<Long> keepClear(BlockPos from, BlockPos to) {
        Set<Long> clear = new HashSet<>();
        for (BlockPos at : quiet.values()) {
            if (isNear(at, from) || isNear(at, to)) continue;
            for (BlockPos cell : BlockPos.betweenClosed(
                    at.offset(-QuietDanger.CLEAR_RADIUS, -QuietDanger.CLEAR_HEIGHT, -QuietDanger.CLEAR_RADIUS),
                    at.offset(QuietDanger.CLEAR_RADIUS, QuietDanger.CLEAR_HEIGHT, QuietDanger.CLEAR_RADIUS))) {
                clear.add(cell.asLong());
            }
        }
        return clear;
    }

    private static boolean isNear(BlockPos monster, BlockPos tile) {
        return QuietDanger.inClearArea(tile.getX() - monster.getX(), tile.getY() - monster.getY(),
                tile.getZ() - monster.getZ());
    }

    public void tick(ServerLevel level) {
        if (watched.isEmpty() || level.getGameTime() % LOOK_TICKS != 0) return;
        long now = level.getGameTime();
        quiet.clear();
        for (Iterator<Map.Entry<UUID, QuietDanger>> all = watched.entrySet().iterator(); all.hasNext(); ) {
            Map.Entry<UUID, QuietDanger> entry = all.next();
            Entity entity = level.getEntity(entry.getKey());
            if (!(entity instanceof Mob mob) || !mob.isAlive() || !Config.ignoreStillMonsters()) {
                all.remove(); // Dead, gone or unloaded, or switched off.
                continue;
            }
            LivingEntity target = mob.getTarget();
            boolean aiming = target != null && target.isAlive() && mob.hasLineOfSight(target);
            QuietDanger.Body body = QuietDanger.Body.of(!mob.isNoAi(),
                    level.isPositionEntityTicking(mob.blockPosition()), mob.getNoActionTime());
            entry.getValue().look(mob.getX(), mob.getY(), mob.getZ(), mob.getLastHurtMobTimestamp(), aiming, body, now);
            if (entry.getValue().isQuiet(now)) quiet.put(entry.getKey(), mob.blockPosition());
        }
    }
}
