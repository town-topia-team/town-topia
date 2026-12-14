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
 * <p>One per village, looked at once a second. Server thread only.
 */
public final class QuietDangers {

    private static final int LOOK_TICKS = 20;
    /** Routes keep this many blocks from it... */
    private static final int CLEAR_RADIUS = 4;
    /** ...on its own floor. */
    private static final int CLEAR_HEIGHT = 2;

    private final Map<UUID, QuietDanger> watched = new HashMap<>();
    private final Set<UUID> quiet = new HashSet<>();
    private Set<Long> keepClear = Set.of();

    /**
     * Whether {@code danger} has been still and harmless long enough for villagers to carry on. Asking starts the
     * count for one not seen before.
     */
    public boolean isQuiet(VillageManager village, @Nullable LivingEntity danger) {
        if (danger == null) return false;
        watch(village, danger);
        return quiet.contains(danger.getUUID());
    }

    /** Starts the count for a monster not seen before. */
    public void watch(VillageManager village, LivingEntity danger) {
        if (!Config.ignoreStillMonsters() || !(danger instanceof Mob mob) || village.raids().isRaider(mob)) return;
        watched.computeIfAbsent(mob.getUUID(), id -> new QuietDanger(mob.getX(), mob.getY(), mob.getZ(),
                mob.getLastHurtMobTimestamp(), mob.level().getGameTime()));
    }

    /** As {@link #isQuiet(VillageManager, LivingEntity)} for one already known, by id. */
    public boolean isQuiet(UUID danger) {
        return quiet.contains(danger);
    }

    /** {@code attacker} hurt a villager or a player: it is a danger again. */
    public void hurtSomeone(LivingEntity attacker) {
        QuietDanger danger = watched.get(attacker.getUUID());
        if (danger != null) danger.hurtSomeone(attacker.level().getGameTime());
        if (quiet.remove(attacker.getUUID())) keepClear = Set.of(); // Worked out again on the next look.
    }

    /** The feet cells villagers' routes go round where they can; empty nearly always. */
    public Set<Long> keepClear() {
        return keepClear;
    }

    public void tick(ServerLevel level) {
        if (watched.isEmpty() || level.getGameTime() % LOOK_TICKS != 0) return;
        long now = level.getGameTime();
        quiet.clear();
        Set<Long> clear = new HashSet<>();
        for (Iterator<Map.Entry<UUID, QuietDanger>> all = watched.entrySet().iterator(); all.hasNext(); ) {
            Map.Entry<UUID, QuietDanger> entry = all.next();
            Entity entity = level.getEntity(entry.getKey());
            if (!(entity instanceof Mob mob) || !mob.isAlive() || !Config.ignoreStillMonsters()) {
                all.remove(); // Dead, gone or unloaded, or switched off.
                continue;
            }
            LivingEntity target = mob.getTarget();
            boolean aiming = target != null && target.isAlive() && mob.hasLineOfSight(target);
            entry.getValue().look(mob.getX(), mob.getY(), mob.getZ(), mob.getLastHurtMobTimestamp(), aiming, now);
            if (!entry.getValue().isQuiet(now)) continue;
            quiet.add(entry.getKey());
            BlockPos at = mob.blockPosition();
            for (BlockPos cell : BlockPos.betweenClosed(at.offset(-CLEAR_RADIUS, -CLEAR_HEIGHT, -CLEAR_RADIUS),
                    at.offset(CLEAR_RADIUS, CLEAR_HEIGHT, CLEAR_RADIUS))) {
                clear.add(cell.asLong());
            }
        }
        keepClear = clear.isEmpty() ? Set.of() : clear;
    }
}
