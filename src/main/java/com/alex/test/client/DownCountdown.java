package com.alex.test.client;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;

/**
 * The seconds left above somebody who was knocked down
 * ({@code village.villagers.cleric.behavior.KnockedDown}): white, yellow for
 * the last ten, red for the last five.
 */
final class DownCountdown {

    private static final double MAX_DIST_SQ = 48.0 * 48.0;
    /** Above the name of whoever is looked at, which ends 1.1 blocks over somebody lying there. */
    private static final float HEIGHT = 1.4f, BORNE = 3.1f, SCALE = 0.045f;
    private static final int WHITE = 0xFFFFFF, YELLOW = 0xFFFF55, RED = 0xFF5555, EDGE = 0x202020;

    private DownCountdown() {}

    static void render(NpcEntity entity, PoseStack poseStack, MultiBufferSource source, float partialTick) {
        // The 3D picture in a room's window: no numbers in it, as no thought bubbles.
        if (ThoughtBubbleRenderer.off) return;
        // F1: a clean picture.
        if (Minecraft.getInstance().options.hideGui) return;
        int seconds = entity.downSeconds();
        // While a cleric works on him the clock stands still, and the number would hang before its face.
        if (seconds <= 0 || entity.getAnimation() == VillagerAnimationState.DOWN_TENDED) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.getEntityRenderDispatcher().distanceToSqr(entity) > MAX_DIST_SQ) return;
        String text = Integer.toString(seconds);
        Font font = mc.font;
        poseStack.pushPose();
        // Carried in a golem's arms: over the golem's head.
        poseStack.translate(0f, entity.borneBy() != 0 ? BORNE : HEIGHT, 0f);
        poseStack.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
        poseStack.scale(SCALE, -SCALE, SCALE);
        font.drawInBatch8xOutline(net.minecraft.network.chat.Component.literal(text).getVisualOrderText(),
                -font.width(text) / 2f, -font.lineHeight / 2f, seconds <= 5 ? RED : seconds <= 10 ? YELLOW : WHITE, EDGE,
                poseStack.last().pose(), source, LightTexture.FULL_BRIGHT);
        poseStack.popPose();
    }
}
