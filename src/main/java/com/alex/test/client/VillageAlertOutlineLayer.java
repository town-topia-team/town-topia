package com.alex.test.client;

import com.alex.test.entity.NpcEntity;
import software.bernie.geckolib.cache.model.BakedGeoModel;
import software.bernie.geckolib.constant.dataticket.DataTicket;
import software.bernie.geckolib.renderer.base.GeoRenderer;
import software.bernie.geckolib.renderer.base.RenderPassInfo;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.ARGB;
import net.minecraft.client.renderer.LightTexture;
import org.jspecify.annotations.Nullable;

/**
 * Draws an alerting villager's posed model in the outline colour of its alert (1.21.11 port).
 *
 * <p>1.21.11 has no outline buffer to colour: an outline is the model submitted once more with the outline variant of
 * its render type and the colour in its vertices, which the world's outline pass picks up. The colour is worked out
 * at extraction, the model drawn posed as the body is.
 */
public final class VillageAlertOutlineLayer<T extends NpcEntity> extends GeoRenderLayer<T, Void, LivingEntityRenderState> {

    /** The outline colour of this draw, 0 for none; other layers ask {@link #outlineColor}, which also knows when not to draw. */
    static final DataTicket<Integer> COLOR = DataTicket.create("towntopia_alert_outline", Integer.class);

    public VillageAlertOutlineLayer(GeoRenderer<T, Void, LivingEntityRenderState> renderer) {
        super(renderer);
    }

    /**
     * The colour a villager's outline has at this draw (ARGB); 0 when it has none now. {@link GuardArmorGeoLayer} draws
     * the armor in it too (12-22), or the line runs across the helmet instead of round it: on 1.21.11 that means its cubes
     * submitted once more with the outline variant of their render type and this colour, as the body is below.
     */
    static int outlineColor(RenderPassInfo<LivingEntityRenderState> renderPassInfo) {
        int color = renderPassInfo.getOrDefaultGeckolibData(COLOR, 0);
        // Iris shaders draw each mob once from the sun too; that copy would glow off to one side.
        if (color == 0 || !renderPassInfo.willRender() || IrisShadowPass.active()) return 0;
        // Only in the world: a menu picture has no outline step, the shape would cover the villager in solid colour.
        Minecraft minecraft = Minecraft.getInstance();
        if (renderPassInfo.cameraState() != minecraft.gameRenderer.getLevelRenderState().cameraRenderState) return 0;
        return minecraft.levelRenderer.shouldShowEntityOutlines() ? color : 0;
    }

    @Override
    public void addRenderData(T villager, @Nullable Void relatedObject, LivingEntityRenderState renderState, float partialTick) {
        renderState.addGeckolibData(COLOR, alertColor(villager, partialTick));
    }

    /** The outline colour, ARGB; 0 when the villager is not alerting. */
    private static int alertColor(NpcEntity villager, float partialTick) {
        if (!VillageAlertOutline.isActive(villager)) return 0;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return 0;
        double time = minecraft.level.getGameTime() + partialTick;
        if (VillageAlertOutline.isRedAlertActive(villager)) {
            double brightness = (Math.sin(time * Math.PI / 10.0) + 1.0) / 2.0;
            return ARGB.color(255, (int) (120 + 135 * brightness), (int) (12 + 33 * brightness), (int) (8 + 17 * brightness));
        }
        if (VillageAlertOutline.isGuardAlertActive(villager)) {
            // A guard in a fight: steady blue, flashing twice a second when low on health.
            if (VillageAlertOutline.isLowOnHealth(villager)) {
                double brightness = (Math.sin(time * Math.PI / 5.0) + 1.0) / 2.0;
                return ARGB.color(255, (int) (15 + 55 * brightness), (int) (40 + 110 * brightness), (int) (90 + 165 * brightness));
            }
            return ARGB.color(255, 70, 150, 255);
        }
        if (VillageAlertOutline.isYellowAlertActive(villager)) {
            double brightness = (Math.sin(time * Math.PI / 10.0) + 1.0) / 2.0;
            return ARGB.color(255, (int) (120 + 135 * brightness), (int) (95 + 160 * brightness), (int) (8 + 32 * brightness));
        }
        return ARGB.color(255, 45, 255, 80);
    }

    @Override
    public void submitRenderTask(RenderPassInfo<LivingEntityRenderState> renderPassInfo, SubmitNodeCollector renderTasks) {
        int color = outlineColor(renderPassInfo);
        if (color == 0) return;
        RenderType outline = RenderTypes.outline(getTextureResource(renderPassInfo.renderState()));
        BakedGeoModel model = renderPassInfo.model();
        renderTasks.submitCustomGeometry(renderPassInfo.poseStack(), outline, (pose, buffer) -> {
            PoseStack poseStack = renderPassInfo.poseStack();
            poseStack.pushPose();
            poseStack.last().set(pose);
            renderPassInfo.renderPosed(() -> model.render(renderPassInfo, buffer, LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, color));
            poseStack.popPose();
        });
    }
}
