package com.alex.test.client.golem;

import com.alex.test.client.IrisShadowPass;
import com.alex.test.network.FrozenPayload;
import com.alex.test.village.golem.Frost;
import com.alex.test.village.golem.Frozen;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/** Draws Minecraft's ice round whoever a snow golem froze. After all mobs, since not every one of them is drawn Minecraft's way. */
public final class FrozenView {

    /** Ticks in which the ice closes, and before the end in which it trembles. */
    private static final float CLOSES = 3, TREMBLES = 12;
    private static final Set<LivingEntity> IN_ICE = Collections.newSetFromMap(new WeakHashMap<>());
    private static final RandomSource RANDOM = RandomSource.create();

    private FrozenView() {}

    public static void apply(FrozenPayload said) {
        if (Minecraft.getInstance().level == null || !(Minecraft.getInstance().level.getEntity(said.entityId()) instanceof LivingEntity one)) return;
        if (said.ticks() > 0) {
            Frost.of(one).freeze(one.tickCount, said.ticks(), said.clear());
            IN_ICE.add(one);
        } else {
            Frost.of(one).thaw(one.tickCount);
            IN_ICE.remove(one);
        }
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || IN_ICE.isEmpty() || IrisShadowPass.active()) return;
        Minecraft minecraft = Minecraft.getInstance();
        IN_ICE.removeIf(one -> one.isRemoved() || one.level() != minecraft.level || !Frost.isFrozen(one));
        if (IN_ICE.isEmpty()) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        RenderType type = RenderType.entityTranslucentCull(TextureAtlas.LOCATION_BLOCKS);
        for (LivingEntity one : IN_ICE) {
            if (one.isInvisible() || !event.getFrustum().isVisible(one.getBoundingBoxForCulling())) continue;
            draw(minecraft, one, event.getPoseStack(), buffers.getBuffer(type), one.getPosition(partial).subtract(camera), partial);
        }
        buffers.endBatch(type);
    }

    private static void draw(Minecraft minecraft, LivingEntity one, PoseStack poses, VertexConsumer out, Vec3 at, float partial) {
        BlockState ice = Blocks.ICE.defaultBlockState();
        BakedModel model = minecraft.getBlockRenderer().getBlockModel(ice);
        Frozen frozen = Frost.of(one);
        float in = Mth.clamp((frozen.since(one.tickCount) + partial) / CLOSES, 0, 1), left = frozen.left(one.tickCount) - partial;
        float wide = (one.getBbWidth() + 0.3F) * (0.7F + 0.3F * in), high = (one.getBbHeight() + 0.12F) * (0.5F + 0.5F * in);
        int blocks = Math.max(1, Math.round(high / wide));
        float shake = left < TREMBLES ? Mth.sin((one.tickCount + partial) * 2.6F) * 0.018F * (1 - left / TREMBLES) : 0;
        int light = LevelRenderer.getLightColor(one.level(), BlockPos.containing(one.getX(), one.getY(0.6), one.getZ()));
        float r = frozen.isClear() ? 0.72F : 1, g = frozen.isClear() ? 0.88F : 1;
        poses.pushPose();
        poses.translate(at.x + shake, at.y - 0.01, at.z - shake);
        poses.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-one.yBodyRot));
        poses.scale(wide, high / blocks, wide);
        for (int i = 0; i < blocks; i++) {
            poses.pushPose();
            poses.translate(-0.5F, i, -0.5F);
            for (Direction side : Direction.values()) {
                // One tall block, not a pile: nothing between two pieces.
                if (side == Direction.UP && i < blocks - 1 || side == Direction.DOWN && i > 0) continue;
                for (BakedQuad quad : model.getQuads(ice, side, RANDOM, net.neoforged.neoforge.client.model.data.ModelData.EMPTY, null)) {
                    float shade = one.level().getShade(side, true);
                    out.putBulkData(poses.last(), quad, r * shade, g * shade, shade, 1, light, OverlayTexture.NO_OVERLAY);
                }
            }
            poses.popPose();
        }
        poses.popPose();
    }
}
