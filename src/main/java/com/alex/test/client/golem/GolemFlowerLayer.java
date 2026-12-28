package com.alex.test.client.golem;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.animal.IronGolem;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/** The flower between its fingers: Minecraft's own model of the kind it likes. */
final class GolemFlowerLayer extends GeoRenderLayer<VillageGolemAnimatable> {

    private final GeoReplacedEntityRenderer<IronGolem, VillageGolemAnimatable> golems;
    private final BlockRenderDispatcher blocks;

    GolemFlowerLayer(GeoReplacedEntityRenderer<IronGolem, VillageGolemAnimatable> renderer, BlockRenderDispatcher blocks) {
        super(renderer);
        golems = renderer;
        this.blocks = blocks;
    }

    @Override
    public void renderForBone(PoseStack poseStack, VillageGolemAnimatable animatable, GeoBone bone, RenderType renderType,
                              MultiBufferSource buffers, VertexConsumer buffer, float partialTick, int light, int overlay) {
        if (!bone.getName().equals("right_fingers")) return;
        IronGolem golem = golems.getCurrentEntity();
        if (golem == null || !GolemMotion.of(golem).showsFlower(golem, golem.tickCount + partialTick)) return;
        poseStack.pushPose();
        // The stem sits in the fingers' tips; the flower stands away from the back of the hand.
        poseStack.translate(11 / 16F, 3.6F / 16F, -1.5F / 16F);
        poseStack.mulPose(Axis.XP.rotationDegrees(-90));
        poseStack.scale(0.6F, 0.6F, 0.6F);
        poseStack.translate(-0.5F, -0.15F, -0.5F);
        blocks.renderSingleBlock(GolemStates.flower(golem), poseStack, buffers, light, OverlayTexture.NO_OVERLAY);
        poseStack.popPose();
        buffers.getBuffer(renderType);              // back to the golem's own skin for the bones that follow
    }
}
