package com.alex.test.client;

import com.alex.test.entity.NpcEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import javax.annotation.Nullable;

/**
 * The green eyes of a villager the Toller has called: the two pixels of each eye in his green, bright in the dark, no shine
 * round them. Laid over the eyes, not added to them as {@link EnchanterEyesLayer}'s: on the white of an eye green would stay white.
 */
final class CalledEyesLayer<T extends NpcEntity> extends GeoRenderLayer<T> implements NpcGeoRenderer.PerBone {

    private static final RenderType GREEN = RenderType.entityTranslucentEmissive(ResourceLocation.withDefaultNamespace("textures/misc/white.png"), false);
    /** Model pixels, as {@link EnchanterEyesLayer}'s; a hair before them. */
    private static final float IN = 1f, OUT = 3f, LOW = 27f, HIGH = 28f, FRONT = -4.14f;
    private static final float RED = 0.32f, LEAF = 0.96f, BLUE = 0.42f;

    @Nullable private PoseStack.Pose headPose;
    @Nullable private T headOf;

    CalledEyesLayer(GeoRenderer<T> renderer) {
        super(renderer);
    }

    @Override
    public boolean usesBone(GeoBone bone) {
        return "head".equals(bone.getName());
    }

    @Override
    public void renderForBone(PoseStack poseStack, T entity, GeoBone bone, RenderType renderType, MultiBufferSource bufferSource,
                              VertexConsumer buffer, float partialTick, int packedLight, int packedOverlay) {
        if (entity.calledEyes <= 0f && entity.calledEyesBefore <= 0f || !usesBone(bone)) return;
        if (entity.isInvisible() || IrisShadowPass.active()) return;
        headPose = DrawBatching.keep(poseStack);
        headOf = entity;
    }

    @Override
    public void render(PoseStack poseStack, T entity, BakedGeoModel bakedModel, @Nullable RenderType renderType, MultiBufferSource bufferSource,
                       @Nullable VertexConsumer buffer, float partialTick, int packedLight, int packedOverlay) {
        if (headPose == null) return;
        float share = Mth.lerp(partialTick, entity.calledEyesBefore, entity.calledEyes);
        if (headOf == entity && share > 0f) {
            VertexConsumer eyes = bufferSource.getBuffer(GREEN);
            eye(eyes, headPose, IN, OUT, share);
            eye(eyes, headPose, -OUT, -IN, share);
        }
        headPose = null;
        headOf = null;
    }

    private static void eye(VertexConsumer out, PoseStack.Pose head, float from, float to, float share) {
        corner(out, head, to, LOW, share);
        corner(out, head, from, LOW, share);
        corner(out, head, from, HIGH, share);
        corner(out, head, to, HIGH, share);
    }

    private static void corner(VertexConsumer out, PoseStack.Pose head, float x, float y, float share) {
        out.addVertex(head, x / 16f, y / 16f, FRONT / 16f).setColor(RED, LEAF, BLUE, share).setUv(0.5f, 0.5f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(head, 0f, 0f, -1f);
    }
}
