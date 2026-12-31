package com.alex.test.client.golem;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.block.state.BlockState;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/** The Lumberjack's trunk in its hands or on its shoulder: two of Minecraft's logs of the tree it comes from. Where it is, its move says. */
final class GolemLogLayer extends GeoRenderLayer<VillageGolemAnimatable> {

    /** Of a whole block; {@code tools/golem/GolemLog} has its hands solved onto this size. */
    private static final float SIZE = 0.75F;

    private final GeoReplacedEntityRenderer<IronGolem, VillageGolemAnimatable> golems;
    private final BlockRenderDispatcher blocks;

    private final GolemPartsLayer parts;

    GolemLogLayer(GeoReplacedEntityRenderer<IronGolem, VillageGolemAnimatable> renderer, BlockRenderDispatcher blocks, GolemPartsLayer parts) {
        super(renderer);
        this.parts = parts;
        golems = renderer;
        this.blocks = blocks;
    }

    @Override
    public void renderForBone(PoseStack poseStack, VillageGolemAnimatable animatable, GeoBone bone, RenderType renderType,
                              MultiBufferSource buffers, VertexConsumer buffer, float partialTick, int light, int overlay) {
        if (!bone.getName().equals("body")) return;
        IronGolem golem = golems.getCurrentEntity();
        if (golem == null) return;
        double[] lies = GolemMotion.of(golem).load(golem.tickCount + partialTick);
        if (lies == null) return;
        if (GolemMotion.of(golem).bears()) {
            GolemBearer.seen(golem, parts.spot(), poseStack.last().pose(), lies, golem.tickCount + partialTick);
            return;
        }
        draw(blocks, GolemStates.log(golem), lies, poseStack, buffers, light);
        buffers.getBuffer(renderType);              // back to the golem's own skin for the bones that follow
    }

    /** In the space of its chest at rest, pixels; {@code lies}: three turns and the middle. */
    static void draw(BlockRenderDispatcher blocks, BlockState log, double[] lies, PoseStack poseStack, MultiBufferSource buffers, int light) {
        poseStack.pushPose();
        poseStack.translate(lies[3] / 16, lies[4] / 16, lies[5] / 16);
        poseStack.mulPose(Axis.ZP.rotation((float) lies[2]));
        poseStack.mulPose(Axis.YP.rotation((float) lies[1]));
        poseStack.mulPose(Axis.XP.rotation((float) lies[0]));
        poseStack.scale(SIZE, SIZE, SIZE);
        poseStack.translate(-1, -0.5F, -0.5F);
        for (int i = 0; i < 2; i++) {
            blocks.renderSingleBlock(log, poseStack, buffers, light, OverlayTexture.NO_OVERLAY);
            poseStack.translate(1, 0, 0);
        }
        poseStack.popPose();
    }
}
