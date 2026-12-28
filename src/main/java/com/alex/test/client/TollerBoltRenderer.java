package com.alex.test.client;

import com.alex.test.village.raid.toller.TollerBolt;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** The ring from the Toller's bell: three flat rings across its way, the first the widest, only their own pixels bright. */
final class TollerBoltRenderer extends EntityRenderer<TollerBolt> {

    private static final ResourceLocation RING = ResourceLocation.fromNamespaceAndPath("towntopia", "textures/entity/toller_ring.png");

    TollerBoltRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(TollerBolt bolt, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        if (bolt.isOver()) return;
        double age = bolt.tickCount + partialTick;
        VertexConsumer quads = buffers.getBuffer(RenderType.entityCutoutNoCull(RING));
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-bolt.getYRot()));
        pose.mulPose(Axis.XP.rotationDegrees(bolt.getXRot()));
        for (int i = 0; i < 3; i++) {
            // It opens as it leaves the bell, and each ring beats a little after the one before.
            double open = Math.min(1, (age + 1 - i) / 4), half = (0.52 - 0.13 * i) * open * (1 + 0.08 * Math.sin(age * 1.3 - i));
            if (open <= 0) continue;
            pose.pushPose();
            pose.translate(0, 0, -0.32 * i);
            pose.mulPose(Axis.ZP.rotationDegrees((float) (age * (i % 2 == 0 ? 9 : -9))));
            PoseStack.Pose at = pose.last();
            float s = (float) half;
            corner(quads, at, -s, -s, 0, 1);
            corner(quads, at, s, -s, 1, 1);
            corner(quads, at, s, s, 1, 0);
            corner(quads, at, -s, s, 0, 0);
            pose.popPose();
        }
        pose.popPose();
        super.render(bolt, yaw, partialTick, pose, buffers, light);
    }

    /** Lit as if it lay flat, however it turns: else it would flicker between bright and grey. */
    private static void corner(VertexConsumer quads, PoseStack.Pose at, float x, float y, float u, float v) {
        quads.addVertex(at, x, y, 0).setColor(-1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
    }

    @Override
    public ResourceLocation getTextureLocation(TollerBolt bolt) {
        return RING;
    }
}
