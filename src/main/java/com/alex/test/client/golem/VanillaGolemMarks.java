package com.alex.test.client.golem;

import com.alex.test.network.GolemStatePayload;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.IronGolemModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.animal.IronGolem;

/** With our moves switched off Minecraft draws the golem itself: its moss, purple lines, plates and gold seams are on it all the same. */
final class VanillaGolemMarks extends RenderLayer<IronGolem, IronGolemModel<IronGolem>> {

    private final GolemPartsLayer parts;

    VanillaGolemMarks(RenderLayerParent<IronGolem, IronGolemModel<IronGolem>> golems, GolemPartsLayer parts) {
        super(golems);
        this.parts = parts;
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffers, int light, IronGolem golem, float swing, float swingAmount,
                       float partialTick, float age, float headYaw, float headPitch) {
        if (golem.isInvisible()) return;
        for (ResourceLocation marks : GolemMarksLayer.of(golem)) draw(marks, poseStack, buffers, light, golem);
        draw(GolemMarksLayer.runes(golem), poseStack, buffers, LightTexture.FULL_BRIGHT, golem);
        draw(GolemSeamsLayer.of(golem), poseStack, buffers, light, golem);
        if (GolemPlatesLayer.has(golem)) plates(golem, poseStack, buffers.getBuffer(GolemPlatesLayer.TYPE), light, LivingEntityRenderer.getOverlayCoords(golem, 0));
        GolemStatePayload state = GolemStates.of(golem);
        if (!GolemPartsLayer.hasAny(state)) return;
        for (GolemParts.On on : GolemParts.On.values()) {
            poseStack.pushPose();
            getParentModel().root().getChild(on.part).translateAndRotate(poseStack);
            poseStack.translate(-on.x / 16, -on.y / 16, -on.z / 16);
            parts.draw(on, state, golem, Math.max(0, -getParentModel().root().getChild("left_leg").xRot), poseStack, buffers, partialTick, light, LivingEntityRenderer.getOverlayCoords(golem, 0));
            poseStack.popPose();
        }
    }

    private void plates(IronGolem golem, PoseStack poseStack, VertexConsumer to, int light, int overlay) {
        GolemPlatesLayer.PLATES.forEach((on, plates) -> {
            if (GolemPlatesLayer.isInTheWay(golem, on)) return;
            poseStack.pushPose();
            getParentModel().root().getChild(on.part).translateAndRotate(poseStack);
            poseStack.translate(-on.x / 16, -on.y / 16, -on.z / 16);
            plates.render(poseStack, to, light, overlay);
            poseStack.popPose();
        });
    }

    private void draw(ResourceLocation marks, PoseStack poseStack, MultiBufferSource buffers, int light, IronGolem golem) {
        if (marks != null) renderColoredCutoutModel(getParentModel(), marks, poseStack, buffers, light, golem, -1);
    }
}
