package com.alex.test.village.villagers.builder.project;

import com.alex.test.DynamicVillages;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Set;

/**
 * The world as if some blocks were gone already, for one question: would the thing beside them still hold? The game answers
 * it only for a world to read ({@link BlockState#canSurvive}), and trying it out in the real one would drop things.
 */
final class WithoutBlocks implements LevelReader {
    private final LevelReader level;
    private final Set<BlockPos> gone;

    WithoutBlocks(LevelReader level, Set<BlockPos> gone) {
        this.level = level;
        this.gone = gone;
    }

    /** {@code state} stays where it is. A block of another mod that can't answer for this world counts as falling. */
    boolean holds(BlockState state, BlockPos pos) {
        try {
            return state.canSurvive(this, pos);
        } catch (RuntimeException e) {
            DynamicVillages.LOGGER.debug("[Builder] {} at {} does not say what holds it: {}", state, pos.toShortString(), e.toString());
            return false;
        }
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        return gone.contains(pos) ? Blocks.AIR.defaultBlockState() : level.getBlockState(pos);
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return gone.contains(pos) ? Fluids.EMPTY.defaultFluidState() : level.getFluidState(pos);
    }

    @Nullable
    @Override
    public BlockEntity getBlockEntity(BlockPos pos) {
        return gone.contains(pos) ? null : level.getBlockEntity(pos);
    }

    // The rest as it is.

    @Nullable
    @Override
    public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean load) {
        return level.getChunk(x, z, status, load);
    }

    @SuppressWarnings("deprecation")
    @Override
    public boolean hasChunk(int x, int z) {
        return level.hasChunk(x, z);
    }

    @Override
    public int getHeight(Heightmap.Types type, int x, int z) {
        return level.getHeight(type, x, z);
    }

    @Override
    public int getSkyDarken() {
        return level.getSkyDarken();
    }

    @Override
    public BiomeManager getBiomeManager() {
        return level.getBiomeManager();
    }

    @Override
    public Holder<Biome> getUncachedNoiseBiome(int x, int y, int z) {
        return level.getUncachedNoiseBiome(x, y, z);
    }

    @Override
    public boolean isClientSide() {
        return level.isClientSide();
    }

    @SuppressWarnings("deprecation")
    @Override
    public int getSeaLevel() {
        return level.getSeaLevel();
    }

    @Override
    public DimensionType dimensionType() {
        return level.dimensionType();
    }

    @Override
    public RegistryAccess registryAccess() {
        return level.registryAccess();
    }

    @Override
    public FeatureFlagSet enabledFeatures() {
        return level.enabledFeatures();
    }

    @Override
    public WorldBorder getWorldBorder() {
        return level.getWorldBorder();
    }

    @Nullable
    @Override
    public BlockGetter getChunkForCollisions(int x, int z) {
        return level.getChunkForCollisions(x, z);
    }

    @Override
    public List<VoxelShape> getEntityCollisions(@Nullable Entity entity, AABB box) {
        return level.getEntityCollisions(entity, box);
    }

    @Override
    public float getShade(Direction side, boolean shade) {
        return level.getShade(side, shade);
    }

    @Override
    public LevelLightEngine getLightEngine() {
        return level.getLightEngine();
    }
}
