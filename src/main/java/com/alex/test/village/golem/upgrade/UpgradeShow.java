package com.alex.test.village.golem.upgrade;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.village.golem.GolemHelpActivity;
import com.alex.test.village.golem.GolemUpgrade;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** What there is to hear and see while a golem gets a new part. */
final class UpgradeShow {

    private UpgradeShow() {}

    /** Each one's own work, on the moments of the clip. */
    static void work(ServerLevel level, VillagerAnimationState moves, @Nullable Profession job, Vec3 iron, int clock) {
        if (job == null) {
            if (clock % 16 == 8) {
                level.playSound(null, iron.x, iron.y, iron.z, SoundEvents.ANVIL_PLACE, SoundSource.NEUTRAL, 0.08f, 1.8f + level.random.nextFloat() * 0.2f);
                level.sendParticles(ParticleTypes.CRIT, iron.x, iron.y, iron.z, 2, 0.05, 0.05, 0.05, 0.1);
            }
            return;
        }
        GolemHelpActivity.show(level, moves, iron, clock);
    }

    /** The day's piece sits. */
    static void pieceOn(ServerLevel level, IronGolem golem, GolemUpgrade upgrade) {
        var bits = switch (upgrade) {
            case BELL -> Blocks.GOLD_BLOCK;
            case SEAT -> Blocks.OAK_PLANKS;
            case GARDEN -> Blocks.MOSS_BLOCK;
            case RUNES -> Blocks.AMETHYST_BLOCK;
            default -> Blocks.IRON_BLOCK;
        };
        level.playSound(null, golem.blockPosition(), switch (upgrade) {
            case SEAT -> SoundEvents.WOOD_PLACE;
            case GARDEN -> SoundEvents.MOSS_PLACE;
            case RUNES -> SoundEvents.AMETHYST_BLOCK_RESONATE;
            default -> SoundEvents.NETHERITE_BLOCK_PLACE;
        }, SoundSource.NEUTRAL, 1.0f, 1.0f);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, bits.defaultBlockState()), golem.getX(), golem.getY() + 1.5, golem.getZ(), 24, 0.5, 0.4, 0.5, 0.05);
    }

    static void tryOut(ServerLevel level, IronGolem golem, GolemUpgrade upgrade) {
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, golem.getX(), golem.getY() + 1.6, golem.getZ(), 16, 0.8, 0.8, 0.8, 0);
        if (upgrade == GolemUpgrade.BELL) com.alex.test.village.golem.VillageGolem.of(golem).strikes(0.8f);
        if (upgrade == GolemUpgrade.SEAT) level.playSound(null, golem.blockPosition(), SoundEvents.WOOD_HIT, SoundSource.NEUTRAL, 1.0f, 0.8f);
        level.playSound(null, golem.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.NEUTRAL, 0.5f, 0.8f);
    }
}
