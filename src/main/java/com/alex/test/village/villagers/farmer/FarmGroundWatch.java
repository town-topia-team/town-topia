package com.alex.test.village.villagers.farmer;

import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.villagers.farmer.GroundChange.Ground;
import com.alex.test.village.villagers.farmer.crops.CropDefinition;
import com.alex.test.village.villagers.farmer.crops.CropDefinitionRegistry;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;

import javax.annotation.Nullable;

/**
 * Hears of every block the game changes, whoever did it: a bucket, a hoof, a blast, a piston, a command, another mod.
 * Break and place events only tell of a player's (and a planting farmer's) hand. Called by
 * {@code ServerLevelGroundWatchMixin} for each change on the server, so nearly all of them must be let go here for
 * next to nothing; the rest is only written down ({@link FarmerManager#noteChangedGround}). It never says who did it.
 */
public final class FarmGroundWatch {
    private static boolean failed;

    private FarmGroundWatch() {}

    public static void changed(ServerLevel level, BlockPos pos, BlockState before, BlockState after) {
        MinecraftServer server = level.getServer();
        // World generation comes through here too, on its own threads.
        if (server == null || !server.isSameThread() || failed) return;
        try {
            GroundChange change = between(before, after);
            if (change == null || server.overworld() == null) return; // the villages are kept with the overworld
            VillageManagerRegistry.get(server).routeGroundChange(level, pos, change);
        } catch (RuntimeException e) {
            // A block must go on changing whatever goes wrong here; the farmers' slow round still finds everything.
            failed = true;
            LogUtils.getLogger().error("[FarmerManager] could not follow a changed block at {}, farmers no longer hear of changes"
                    + " until the game is started again", pos, e);
        }
    }

    /** What this change means to a farmer, or null: nothing. */
    @Nullable
    static GroundChange between(BlockState before, BlockState after) {
        Block block = after.getBlock();
        if (before.getBlock() == block) {
            // The same block with other settings: growth, a door, water running lower.
            if (isWater(before) != isWater(after)) return GroundChange.WATER;
            return wasPicked(block, before, after) ? GroundChange.PLANTS : null;
        }
        Ground was = ground(before), is = ground(after);
        return GroundChange.between(was, is, was == Ground.PLANT && is == Ground.PLANT && samePlant(before.getBlock(), block));
    }

    /** A stem and the same stem holding its fruit, a glow berry vine's tip and its middle. */
    private static boolean samePlant(Block one, Block other) {
        CropDefinition crop = CropDefinitionRegistry.byCropBlock(one);
        return crop != null && crop == CropDefinitionRegistry.byCropBlock(other);
    }

    static Ground ground(BlockState state) {
        if (state.isAir()) return Ground.CLEAR;
        if (state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK)) return Ground.SOIL;
        if (state.is(Blocks.FARMLAND)) return Ground.HOED;
        Block block = state.getBlock();
        if (CropDefinitionRegistry.byCropBlock(block) != null || FarmSiteSurvey.isAnyFruitBlock(block)) return Ground.PLANT;
        if (isWater(state)) return Ground.WATER;
        return FarmSiteSurvey.isClearableCover(state) ? Ground.CLEAR : Ground.OTHER;
    }

    private static boolean isWater(BlockState state) {
        return state.getFluidState().isSource() && state.getFluidState().is(FluidTags.WATER);
    }

    /** Picked without breaking it (berries; with many mods any crop), or nibbled by a rabbit. Growing is told by its own event. */
    private static boolean wasPicked(Block block, BlockState before, BlockState after) {
        if (!(block instanceof BushBlock) && !(block instanceof BonemealableBlock)) return false;
        CropDefinition crop = CropDefinitionRegistry.byCropBlock(block);
        if (crop == null) return false;
        if (CropDefinitionRegistry.isMature(before, crop) && !CropDefinitionRegistry.isMature(after, crop)) return true;
        for (Property<?> property : before.getProperties()) {
            if (property instanceof IntegerProperty age && age.getName().equals("age")) return after.getValue(age) < before.getValue(age);
        }
        return false;
    }
}
