package com.alex.test.ui.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

import java.util.function.Function;

/**
 * Blocks, block entities and entities for the 3D views, on 26.3's APIs (1.21.1's BlockRenderDispatcher and
 * MultiBufferSource are gone): the world's tesselator writes each quad to the buffer of its own chunk layer, and
 * block entities and entities are extracted to a render state and submitted as features.
 */
public final class ViewBlocks {
    private static final BlockDisplayContext DISPLAY = BlockDisplayContext.create();
    private static BlockModelResolver resolver;

    private ViewBlocks() {
    }

    /** The world's tesselator, with the player's smooth-lighting choice; faces against full neighbours are culled. */
    public static ModelBlockRenderer tesselator() {
        Minecraft minecraft = Minecraft.getInstance();
        return new ModelBlockRenderer(minecraft.options.ambientOcclusion().get(), true, minecraft.getBlockColors());
    }

    public static BlockStateModel model(BlockState state) {
        return Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state);
    }

    /**
     * Runs {@code state}'s model at {@code pos} (neighbours, AO and tint from {@code level}) through the tesselator,
     * its corner at (x, y, z), each quad into {@code out} of its own layer (leaves solid under fast graphics).
     */
    public static void tesselate(ModelBlockRenderer tesselator, BlockAndTintGetter level, BlockPos pos, BlockState state,
                                 float x, float y, float z, Function<ChunkSectionLayer, ? extends VertexConsumer> out) {
        boolean solid = ModelBlockRenderer.forceOpaque(Minecraft.getInstance().options.cutoutLeaves().get(), state);
        tesselator.tesselateBlock((qx, qy, qz, quad, instance) ->
                        out.apply(solid ? ChunkSectionLayer.SOLID : quad.materialInfo().layer())
                                .putBlockBakedQuad(qx, qy, qz, quad, instance),
                x, y, z, level, pos, state, model(state), state.getSeed(pos));
    }

    /** The liquid in a block; positions inside its chunk section, as the world's liquid renderer writes them. */
    public static void tesselateFluid(BlockAndTintGetter level, BlockPos pos, BlockState state, FluidState fluid,
                                      Function<ChunkSectionLayer, ? extends VertexConsumer> out) {
        new FluidRenderer(Minecraft.getInstance().getModelManager().getFluidStateModelSet())
                .tesselate(level, pos, out::apply, state, fluid);
    }

    /**
     * A block entity drawn by its own renderer (chests, signs, banners, bells). On 1.21.1 such blocks said so by
     * their render shape (ENTITYBLOCK_ANIMATED); on 26.3 that shape is gone and their block model is empty instead.
     */
    public static boolean hasRenderer(@org.jspecify.annotations.Nullable BlockEntity entity) {
        return entity != null && Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(entity) != null;
    }

    /**
     * Submits a block entity through its own renderer, where {@code pose} stands (its block's corner), full bright.
     * False when it has no renderer (1.21.1's {@code renderItem} returning true): draw its block model instead.
     */
    public static boolean submitBlockEntity(BlockEntity entity, PoseStack pose, SubmitNodeCollector out, float partialTick) {
        BlockEntityRenderDispatcher dispatcher = Minecraft.getInstance().getBlockEntityRenderDispatcher();
        BlockEntityRenderer<BlockEntity, BlockEntityRenderState> renderer = dispatcher.getRenderer(entity);
        if (renderer == null) return false;
        BlockEntityRenderState state = renderer.createRenderState();
        // Seen from right beside it: renderers that leave detail out with distance (sign text) keep it.
        renderer.extractRenderState(entity, state, partialTick, Vec3.atCenterOf(entity.getBlockPos()), null);
        state.lightCoords = LightCoordsUtil.FULL_BRIGHT;
        renderer.submit(state, pose, out, new CameraRenderState());
        return true;
    }

    /** A block's own model as one piece where {@code pose} stands: 1.21.1's {@code renderSingleBlock}. */
    public static void submitBlock(BlockState state, PoseStack pose, SubmitNodeCollector out) {
        if (resolver == null) resolver = new BlockModelResolver(Minecraft.getInstance().getModelManager());
        BlockModelRenderState model = new BlockModelRenderState();
        resolver.update(model, state, DISPLAY);
        model.submit(pose, out, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
    }

    /**
     * The client's entity as it is this frame, at (x, y, z) in {@code pose}: full bright, no shadow, no name tag, no
     * outline (hit boxes are not part of an entity's drawing on 26.3).
     */
    public static void submitEntity(Entity entity, double x, double y, double z, float partialTick, PoseStack pose,
                                    SubmitNodeCollector out) {
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        EntityRenderState state = dispatcher.extractEntity(entity, partialTick);
        state.shadowPieces.clear();
        state.nameTag = null;
        state.outlineColor = 0;
        state.lightCoords = LightCoordsUtil.FULL_BRIGHT;
        dispatcher.submit(state, new CameraRenderState(), x, y, z, pose, out);
    }

    /** The frame's part of a tick, as 1.21.1's {@code getTimer().getGameTimeDeltaPartialTick(true)}. */
    public static float partialTick() {
        return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
    }
}
