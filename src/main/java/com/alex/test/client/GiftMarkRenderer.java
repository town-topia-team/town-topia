package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.mayor.MayorEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * The yellow "!" above a Mayor who has a gift this player has not collected yet: the Mayor's Book or the village's first
 * Village Board ({@link MayorBookClient#hasGift}). Only that player sees it. It makes way for the Mayor's own bubbles and
 * hides with the names (F1). Drawn like the bubbles: flat, facing the camera, no glow around it.
 */
final class GiftMarkRenderer {

    /** 7 x 16 pixels, its dark edge included. */
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "textures/thought/gift_mark.png");
    private static final float WIDTH = 0.21F;
    private static final float HEIGHT = 0.48F;
    /** Above the head: just over the name, which shows when the player looks at the Mayor. */
    private static final float CLEARANCE = 0.60F;
    private static final float BOB = 0.03F;
    private static final float BOB_TICKS = 50F;
    private static final double MAX_DISTANCE_SQR = 48.0 * 48.0;

    private GiftMarkRenderer() {}

    static void render(MayorEntity mayor, PoseStack pose, MultiBufferSource buffers, float partialTick) {
        if (ThoughtBubbleRenderer.off || !MayorBookClient.hasGift(mayor) || mayor.isSleeping() || mayor.isInvisible()
                || mayor.bubbleShowing() || !Minecraft.renderNames()) return;
        var camera = Minecraft.getInstance().getEntityRenderDispatcher();
        if (camera.distanceToSqr(mayor) > MAX_DISTANCE_SQR) return;
        float bob = BOB * Mth.sin((mayor.tickCount + partialTick) / BOB_TICKS * Mth.TWO_PI);
        pose.pushPose();
        pose.translate(0F, mayor.getBbHeight() + CLEARANCE + bob, 0F);
        pose.mulPose(camera.cameraOrientation());
        ThoughtBubbleRenderer.quad(pose, buffers, TEXTURE, -WIDTH / 2, 0F, WIDTH / 2, HEIGHT, 0F, 255);
        pose.popPose();
    }
}
