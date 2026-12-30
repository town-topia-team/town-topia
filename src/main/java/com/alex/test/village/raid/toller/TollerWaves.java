package com.alex.test.village.raid.toller;

import com.alex.test.ModSounds;
import com.alex.test.village.villagers.mage.behavior.MageSpells;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The rings that are running from one Toller, and whom they catch. Server only; what is seen of them: client/TollerWaveSight. */
final class TollerWaves {

    private static final class One {
        final Vec3 from;
        final long began;
        /** Fixed at the start: a line that is measured anew must not move the ring to and fro. */
        final Map<UUID, Integer> late = new HashMap<>();
        final Map<UUID, TollerWave.Meeting> met = new HashMap<>();

        One(Vec3 from, long began) {
            this.from = from;
            this.began = began;
        }
    }

    private final Toller toller;
    private final List<One> running = new ArrayList<>();

    TollerWaves(Toller toller) {
        this.toller = toller;
    }

    void start(ServerLevel level) {
        running.add(new One(toller.position(), level.getGameTime()));
    }

    void tick(ServerLevel level) {
        if (running.isEmpty()) return;
        long now = level.getGameTime();
        // Whoever stands there, not only who stands against him; a warded one is spared.
        List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, toller.getBoundingBox().inflate(TollerWave.FAR + 6),
                foe -> toller.isCaughtByWaves(foe) && !MageSpells.isWarded(foe));
        for (One one : running) {
            for (LivingEntity foe : near) meet(level, one, foe, now);
        }
        running.removeIf(one -> now - one.began > TollerWave.TICKS + TollerBlows.judgedAfter(TollClock.MOST_DELAY_MS) + 1);
    }

    private void meet(ServerLevel level, One one, LivingEntity player, long now) {
        double off = Math.hypot(player.getX() - one.from.x, player.getZ() - one.from.z);
        if (off > TollerWave.FAR + 4 || Math.abs(player.getY() - one.from.y) > TollerWave.FAR + 2) return;
        double delay = Toller.delayOf(player);
        int ticks = (int) (now - one.began) - one.late.computeIfAbsent(player.getUUID(), id -> TollerBlows.judgedAfter(delay));
        if (ticks < 0) return;
        double radius = TollerWave.radius(ticks);
        // Only worth feeling out the ground when it is about to come by.
        if (off - radius > 3 * TollerWave.SPEED) return;
        TollerWave.Meeting meeting = one.met.computeIfAbsent(player.getUUID(), id -> new TollerWave.Meeting());
        double ground = TollerWave.groundAt(new TollerGround(level), one.from.x, one.from.y, one.from.z, player.getX(), player.getZ());
        double feet = player.getY() - ground;
        boolean sheltered = Double.isNaN(ground), over = meeting.isOver(sheltered ? 0 : feet);
        if (off > TollerWave.FAR || !meeting.passes(off, radius) || sheltered || feet < -1) return;
        if (player instanceof ServerPlayer jumper) TollerScore.jumped(jumper, over, feet, delay);
        if (over) return;
        Vec3 away = player.position().subtract(one.from).multiply(1, 0, 1);
        away = away.lengthSqr() < 1.0e-4 ? Vec3.directionFromRotation(0, toller.getYRot()) : away.normalize();
        level.playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.TOLLER_EARTH.get(), SoundSource.HOSTILE, 1.3F, 0.8F);
        toller.hits(player, TollerHarder.hurts(TollerWave.HURTS, 6, toller.step()), Toller.WAVE, toller, away, TollerWave.PUSH, TollerWave.LIFT);
    }
}
