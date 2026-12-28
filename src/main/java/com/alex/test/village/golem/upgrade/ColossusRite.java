package com.alex.test.village.golem.upgrade;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.golem.waking.WakingClock;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * The ceremony of a Colossus, beat by beat, besides everybody's own moves: a ring closes on the ground, a thread runs from each of the
 * eight to the golem, the magic of the Druid or Mage climbs it and lands ({@link WakingClock#SWAP}); then it grows, stamps and beats its chest.
 */
final class ColossusRite {

    /** The golem's own moments in its move "grow" (tools/golem/GolemFittings.java), ticks. */
    static final int STAMPS_RIGHT = 60, STAMPS_LEFT = 70;
    static final int[] BEATS = {81, 86, 91, 96};
    private static final int RING_FROM = 10, RING_CLOSED = 80, THREADS_FROM = 40;
    private static final double RING_OUT = 2.35;

    private static final DustParticleOptions IRON = dust(0.86F, 0.84F, 0.80F, 0.9F), GOLD = dust(1.0F, 0.80F, 0.32F, 0.8F);
    private static final DustParticleOptions LEAF = dust(0.36F, 0.78F, 0.30F, 1.0F), ARCANE = dust(0.62F, 0.32F, 1.0F, 1.0F);

    private ColossusRite() {}

    private static DustParticleOptions dust(float r, float g, float b, float size) {
        return new DustParticleOptions(new Vector3f(r, g, b), size);
    }

    private static boolean isDruids(GolemFitting fitting) {
        for (GolemFitting.Role role : fitting.roles()) if (role.magic) return role.job == Profession.DRUID;
        return false;
    }

    /** From the moment the clips begin until the magic lands. */
    static void tick(GolemFitting fitting, int clock) {
        if (clock < 0) return;
        ServerLevel level = fitting.level();
        Vec3 middle = Vec3.atBottomCenterOf(fitting.place().seat());
        ParticleOptions magic = isDruids(fitting) ? LEAF : ARCANE;
        if (clock == 0) sound(level, middle, SoundEvents.BEACON_ACTIVATE, 0.6F, 0.6F);
        if (clock >= RING_FROM && clock % 2 == 0) {
            // Drawn round from the one with the magic to both sides, then it stays and turns.
            double closed = Mth.clamp((clock - RING_FROM) / (double) (RING_CLOSED - RING_FROM), 0, 1) * Math.PI, front = Math.atan2(fitting.place().front().getStepZ(), fitting.place().front().getStepX());
            if (closed < Math.PI) for (int side = -1; side <= 1; side += 2) for (int i = 0; i < 2; i++) dot(level, middle, front + side * (closed - i * 0.05), magic);
            for (int i = 0; i < 10; i++) {
                double at = (level.random.nextDouble() * 2 - 1) * closed;
                dot(level, middle, front + at, i % 3 == 0 ? magic : GOLD);
            }
        }
        if (clock >= THREADS_FROM) for (GolemFitting.Role role : fitting.roles()) {
            NpcEntity who = role.who;
            // Each thread begins a little later than its neighbour's.
            if (who == null || role.magic || clock < THREADS_FROM + role.at * 5) continue;
            Vec3 from = hands(who), to = middle.add(0, 0.7 + 1.5 * Mth.clamp((clock - THREADS_FROM) / 110.0, 0, 1), 0);
            for (int i = 0; i < 2; i++) {
                double along = (clock * 0.045 + role.at * 0.13 + i * 0.5) % 1;
                Vec3 at = from.lerp(to, along * 0.86).add(0, Math.sin(along * Math.PI) * 0.35, 0);
                level.sendParticles(i == 0 ? IRON : GOLD, at.x, at.y, at.z, 1, 0.015, 0.015, 0.015, 0);
            }
        }
        if (clock > WakingClock.REACHES_FEET) {
            // The magic winds up round it, closer the higher it gets.
            double up = WakingClock.climbed(clock) * 2.9, wide = 1.5 - 0.3 * WakingClock.climbed(clock);
            for (int arm = 0; arm < 3; arm++) {
                double turn = clock * 0.16 + arm * Math.PI * 2 / 3;
                level.sendParticles(magic, middle.x + Math.cos(turn) * wide, middle.y + up, middle.z + Math.sin(turn) * wide, 1, 0.02, 0.02, 0.02, 0);
            }
        }
        if (clock >= 20 && clock % 20 == 0) sound(level, middle.add(0, 1, 0), SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 0.5F + clock / 160F);
        if (clock >= THREADS_FROM && clock % 40 == 10) sound(level, middle, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.8F, 0.5F + clock / 320F);
        // Iron begins to work in it before anything is to be seen.
        if (clock == 110 || clock == 135 || clock == 150) sound(level, middle.add(0, 1.4, 0), SoundEvents.IRON_GOLEM_DAMAGE, 0.5F, 0.5F);
    }

    private static void dot(ServerLevel level, Vec3 middle, double turn, ParticleOptions what) {
        level.sendParticles(what, middle.x + Math.cos(turn) * RING_OUT, middle.y + 0.08, middle.z + Math.sin(turn) * RING_OUT, 1, 0.03, 0.01, 0.03, 0);
    }

    private static Vec3 hands(NpcEntity who) {
        return who.position().add(Vec3.directionFromRotation(0, who.yBodyRot).scale(0.5)).add(0, 1.25, 0);
    }

    /** From the moment the magic has landed: {@code clock} ticks into its move. */
    static void grows(GolemFitting fitting, int clock) {
        ServerLevel level = fitting.level();
        IronGolem golem = fitting.golem();
        Vec3 at = golem.position();
        ParticleOptions magic = isDruids(fitting) ? LEAF : ARCANE;
        if (clock == 1) {
            sound(level, at, SoundEvents.TRIDENT_THUNDER.value(), 0.35F, 1.4F);
            sound(level, at, SoundEvents.AMETHYST_CLUSTER_BREAK, 1.0F, 0.6F);
            level.sendParticles(magic, at.x, at.y + 1.4, at.z, 60, 0.8, 0.9, 0.8, 0);
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + 1.4, at.z, 24, 0.6, 0.9, 0.6, 0.3);
        }
        if (clock > 10 && clock < 50) {
            // Iron groans, deeper as it gets bigger, and shakes the dust off.
            if (clock % 9 == 0) sound(level, at, SoundEvents.IRON_GOLEM_REPAIR, 0.8F, 1.0F - clock / 90F);
            if (clock % 3 == 0) level.sendParticles(IRON, at.x, at.y + 1.2, at.z, 4, 0.9, 1.0, 0.9, 0);
            if (clock % 6 == 0) level.sendParticles(ParticleTypes.CRIT, at.x, at.y + 1.6, at.z, 5, 0.7, 0.7, 0.7, 0.1);
        }
        if (clock == STAMPS_RIGHT || clock == STAMPS_LEFT) {
            Vec3 foot = at.add(Vec3.directionFromRotation(0, golem.yBodyRot + 90).scale(clock == STAMPS_RIGHT ? 0.4 : -0.4));
            var ground = level.getBlockState(golem.blockPosition().below());
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground.isAir() ? Blocks.DIRT.defaultBlockState() : ground), foot.x, foot.y + 0.1, foot.z, 45, 0.9, 0.05, 0.9, 0.2);
            sound(level, foot, SoundEvents.MACE_SMASH_GROUND_HEAVY, 0.7F, clock == STAMPS_RIGHT ? 0.7F : 0.6F);
        }
        for (int beat : BEATS) if (clock == beat) {
            sound(level, at.add(0, 2.4, 0), SoundEvents.IRON_GOLEM_ATTACK, 0.8F, 0.55F);
            sound(level, at.add(0, 2.4, 0), SoundEvents.BELL_BLOCK, 0.35F, 0.5F);
        }
        if (clock == BEATS[0]) {
            sound(level, at, SoundEvents.PLAYER_LEVELUP, 0.7F, 0.6F);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, at.x, at.y + 2, at.z, 24, 1.2, 1.2, 1.2, 0);
        }
    }

    private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.NEUTRAL, volume, pitch);
    }
}
