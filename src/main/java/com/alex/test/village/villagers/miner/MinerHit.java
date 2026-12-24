package com.alex.test.village.villagers.miner;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;

/** One hit of a miner's pickaxe on a block that has not broken yet: a thud and a crunch, both the block's own, and a few chips off it. */
public final class MinerHit {

    /** Where the point comes down (blocks ahead of him and up from his feet); the chips fly from the spot of the block nearest to it. */
    private static final double AHEAD = 0.5, UP = 1.06;
    private static final int CHIPS = 7;
    /**
     * Minecraft's hit sounds are the footsteps on that block, too soft for a pickaxe on their own; its break sound, quiet
     * and higher, is the crunch in it. The block breaking (full volume, lower) must stay clearly louder than this.
     */
    private static final float THUD = 0.9f, THUD_PITCH = 0.75f, CRUNCH = 0.4f, CRUNCH_PITCH = 1.15f;

    private MinerHit() {}

    public static void strike(ServerLevel level, Entity miner, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return;
        double yaw = Math.toRadians(miner.getYRot());
        double x = Mth.clamp(miner.getX() - Math.sin(yaw) * AHEAD, pos.getX(), pos.getX() + 1.0);
        double y = Mth.clamp(miner.getY() + UP, pos.getY(), pos.getY() + 1.0);
        double z = Mth.clamp(miner.getZ() + Math.cos(yaw) * AHEAD, pos.getZ(), pos.getZ() + 1.0);
        SoundType sound = state.getSoundType(level, pos, miner);
        float pitch = sound.getPitch() * (0.94f + level.getRandom().nextFloat() * 0.12f);   // no two hits quite alike
        level.playSound(null, x, y, z, sound.getHitSound(), SoundSource.BLOCKS, THUD * sound.getVolume(), THUD_PITCH * pitch);
        level.playSound(null, x, y, z, sound.getBreakSound(), SoundSource.BLOCKS, CRUNCH * sound.getVolume(), CRUNCH_PITCH * pitch);
        // A little back towards him, so they start in the open and not inside the rock.
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state),
                Mth.lerp(0.15, x, miner.getX()), Mth.lerp(0.15, y, miner.getY() + UP), Mth.lerp(0.15, z, miner.getZ()),
                CHIPS, 0.1, 0.1, 0.1, 0.05);
    }

    /** How cracked a block looks (0 to 9) with {@code landed} of its {@code hits} in. */
    public static int cracks(int landed, int hits) {
        return Mth.clamp(landed * 10 / hits - 1, 0, 9);
    }
}
