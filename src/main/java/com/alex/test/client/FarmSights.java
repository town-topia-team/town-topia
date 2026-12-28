package com.alex.test.client;

import com.alex.test.animation.FarmMove;
import com.alex.test.entity.NpcEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** What a farmer's move throws up and sounds like, at the moment his clip has it ({@link FarmMove.Cue}). The job's own sounds come from the server. */
public final class FarmSights {

    private FarmSights() {}

    public static void show(NpcEntity npc, FarmMove.Kind kind, FarmMove.Cue cue) {
        if (!npc.isAlive() || npc.isInvisible()) return;
        Level level = npc.level();
        double yaw = Math.toRadians(npc.yBodyRot), right = cue.x() / 16, ahead = -cue.z() / 16;
        double x = npc.getX() - Math.sin(yaw) * ahead - Math.cos(yaw) * right, y = npc.getY() + cue.y() / 16,
                z = npc.getZ() + Math.cos(yaw) * ahead - Math.sin(yaw) * right;
        RandomSource random = npc.getRandom();
        boolean axe = kind == FarmMove.Kind.AXE;
        switch (cue.kind()) {
            case 'H' -> {
                if (axe) return;   // the server strikes the melon (MinerHit)
                BlockState soil = soil(level, x, y, z);
                bits(level, random, soil, x, y + 0.04, z, Math.round(10 * cue.power()), 0.12);
                sound(level, x, y, z, soil.getSoundType().getHitSound(), 0.55f * cue.power(), 0.75f + random.nextFloat() * 0.12f);
            }
            case 'd' -> bits(level, random, soil(level, x, y, z), x, y + 0.03, z, 3, 0.04);
            case 'w' -> bits(level, random, axe ? ahead(npc, level) : soil(level, x, y, z), x, y + 0.03, z, 2, 0.03);
            case 'o' -> {
                BlockState from = axe ? ahead(npc, level) : soil(level, x, y, z);
                bits(level, random, from, x, y + 0.04, z, 8, 0.12);
                sound(level, x, y, z, from.getSoundType().getStepSound(), 0.5f, 0.8f + random.nextFloat() * 0.15f);
            }
            case 'k' -> {
                bits(level, random, Blocks.DIRT.defaultBlockState(), x, y, z, 4, 0.02);
                sound(level, x, y, z, SoundEvents.ROOTED_DIRT_HIT, 0.4f, 1.1f);
            }
            case 'p' -> {
                if (npc.getMainHandItem().is(net.minecraft.world.item.Items.LAVA_BUCKET)) {   // a miner's scoop
                    level.addParticle(ParticleTypes.LAVA, x, y, z, 0, 0, 0);
                    return;
                }
                level.addParticle(ParticleTypes.SPLASH, x, y, z, 0, 0, 0);
                level.addParticle(ParticleTypes.SPLASH, x, y, z, 0, 0, 0);
            }
            case 'r' -> {
                double turn = random.nextDouble() * Math.PI * 2;
                level.addParticle(ParticleTypes.FALLING_WATER, npc.getX() + Math.cos(turn) * 0.42, y, npc.getZ() + Math.sin(turn) * 0.42, 0, 0, 0);
            }
            case 't' -> sound(level, x, y, z, SoundEvents.SNOWBALL_THROW, 0.25f, 0.6f + random.nextFloat() * 0.1f);
            case 's' -> {   // seeds or bone meal leaving the hand
                sound(level, x, y, z, SoundEvents.CROP_PLANTED, 0.25f * cue.power(), 1.3f + random.nextFloat() * 0.2f);
            }
            case 'm' -> {
                for (int i = 0; i < 4; i++) level.addParticle(new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.BONE_BLOCK.defaultBlockState()),
                        x + (random.nextDouble() - 0.5) * 0.3, y, z + (random.nextDouble() - 0.5) * 0.3, 0, 0, 0);
            }
            case 'u' -> {   // a pat on the soil
                BlockState soil = soil(level, x, y, z);
                bits(level, random, soil, x, y + 0.03, z, 3, 0.02);
                sound(level, x, y, z, soil.getSoundType().getStepSound(), 0.35f, 0.9f + random.nextFloat() * 0.1f);
            }
            case 'l' -> {   // leaves rustle
                BlockState plant = ahead(npc, level);
                sound(level, x, y, z, SoundEvents.CROP_BREAK, 0.25f, 1.0f + random.nextFloat() * 0.25f);
                if (!plant.isAir()) bits(level, random, plant, x, y, z, 2, 0.03);
            }
            case 'x' -> {   // cane snaps
                bits(level, random, Blocks.SUGAR_CANE.defaultBlockState(), x, y, z, 5, 0.04);
                sound(level, x, y, z, SoundEvents.BAMBOO_BREAK, 0.45f, 1.1f + random.nextFloat() * 0.2f);
            }
            case 'e' -> sound(level, x, y, z, SoundEvents.GENERIC_EAT, 0.3f, 1.1f + random.nextFloat() * 0.15f);
            case 'c' -> sound(level, x, y, z, SoundEvents.SHEEP_SHEAR, 0.3f, 1.5f + random.nextFloat() * 0.15f);
            default -> { }
        }
    }

    /** The ground under that spot. */
    private static BlockState soil(Level level, double x, double y, double z) {
        BlockState soil = level.getBlockState(BlockPos.containing(x, y - 0.5, z));
        return soil.isAir() ? Blocks.DIRT.defaultBlockState() : soil;
    }

    /** What he works on, straight ahead at his feet's height. */
    private static BlockState ahead(NpcEntity npc, Level level) {
        double yaw = Math.toRadians(npc.yBodyRot);
        return level.getBlockState(BlockPos.containing(npc.getX() - Math.sin(yaw), npc.getY() + 0.3, npc.getZ() + Math.cos(yaw)));
    }

    private static void bits(Level level, RandomSource random, BlockState of, double x, double y, double z, int count, double up) {
        if (of.isAir()) return;
        BlockParticleOption dust = new BlockParticleOption(ParticleTypes.BLOCK, of);
        for (int i = 0; i < count; i++) {
            level.addParticle(dust, x + (random.nextDouble() - 0.5) * 0.15, y, z + (random.nextDouble() - 0.5) * 0.15,
                    (random.nextDouble() - 0.5) * 0.08, up + random.nextDouble() * 0.06, (random.nextDouble() - 0.5) * 0.08);
        }
    }

    private static void sound(Level level, double x, double y, double z, SoundEvent sound, float volume, float pitch) {
        level.playLocalSound(x, y, z, sound, SoundSource.NEUTRAL, volume, pitch, false);
    }
}
