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
 * The enchanter's eyes while the book has it: white all over, over the pupils too, and bright in the dark (the eyes
 * themselves, no shine round them). Only for the player who draws it into the trance ({@link EnchanterTranceLook}). The
 * same two eyes of 2 by 1 pixels on every enchanter look.
 */
final class EnchanterEyesLayer<T extends NpcEntity> extends GeoRenderLayer<T> implements NpcGeoRenderer.PerBone {

    private static final RenderType WHITE = RenderType.eyes(new ResourceLocation("textures/misc/white.png"));
    /** Model pixels: the eyes' inner and outer edge, their height, and just before the pupils (z -4.1). */
    private static final float IN = 1f, OUT = 3f, LOW = 27f, HIGH = 28f, FRONT = -4.13f;

    /** Where the head is, noted while the body was drawn ({@link DrawBatching}); null when no eyes are waiting. */
    @Nullable private PoseStack.Pose headPose;
    @Nullable private T headOf;

    EnchanterEyesLayer(GeoRenderer<T> renderer) {
        super(renderer);
    }

    @Override
    public boolean usesBone(GeoBone bone) {
        return "head".equals(bone.getName());
    }

    @Override
    public void renderForBone(PoseStack poseStack, T entity, GeoBone bone, RenderType renderType,
                              MultiBufferSource bufferSource, VertexConsumer buffer, float partialTick,
                              int packedLight, int packedOverlay) {
        if (entity.tranceEyes <= 0f && entity.tranceEyesBefore <= 0f || !usesBone(bone)) return;
        if (entity.isInvisible() || IrisShadowPass.active()) return;
        headPose = DrawBatching.keep(poseStack);
        headOf = entity;
    }

    @Override
    public void render(PoseStack poseStack, T entity, BakedGeoModel bakedModel, @Nullable RenderType renderType,
                       MultiBufferSource bufferSource, @Nullable VertexConsumer buffer, float partialTick,
                       int packedLight, int packedOverlay) {
        if (headPose == null) return;
        float white = Mth.lerp(partialTick, entity.tranceEyesBefore, entity.tranceEyes);
        if (headOf == entity && white > 0f) {
            VertexConsumer eyes = bufferSource.getBuffer(WHITE);
            eye(eyes, headPose, IN, OUT, white);
            eye(eyes, headPose, -OUT, -IN, white);
        }
        headPose = null;
        headOf = null;
    }

    /** Added onto what is there: at full strength plain white, whatever the colour under it. */
    private static void eye(VertexConsumer out, PoseStack.Pose head, float from, float to, float white) {
        corner(out, head, to, LOW, white);
        corner(out, head, from, LOW, white);
        corner(out, head, from, HIGH, white);
        corner(out, head, to, HIGH, white);
    }

    private static void corner(VertexConsumer out, PoseStack.Pose head, float x, float y, float white) {
        out.vertex(head.pose(), x / 16f, y / 16f, FRONT / 16f).color(white, white, white, 1f).uv(0.5f, 0.5f)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(head.normal(), 0f, 0f, -1f).endVertex();
    }
}
