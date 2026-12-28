package com.alex.test.client.golem;

import com.alex.test.village.golem.copper.CopperGolemEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtil;

/**
 * What the copper golem holds, between its two hands (bone {@code item}, which the clips move). As big as in a player's hand: the
 * item's own third person size. A long tool lies across its hands, everything else stands upright with its picture to the front.
 */
final class CopperGolemItemLayer extends GeoRenderLayer<CopperGolemEntity> {

    /** Flat things a player holds bigger than this are the long ones: tools, swords, bows. Their picture runs corner to corner. */
    private static final float LONG = 0.7F, ACROSS = 35;

    CopperGolemItemLayer(GeoRenderer<CopperGolemEntity> renderer) {
        super(renderer);
    }

    @Override
    public void renderForBone(PoseStack poses, CopperGolemEntity golem, GeoBone bone, RenderType renderType, MultiBufferSource buffers,
                              VertexConsumer buffer, float partialTick, int light, int overlay) {
        if (!bone.getName().equals("item")) return;
        ItemStack held = golem.getMainHandItem();
        if (held.isEmpty()) return;
        ItemRenderer items = Minecraft.getInstance().getItemRenderer();
        BakedModel model = items.getModel(held, golem.level(), golem, golem.getId());
        Vector3f size = model.getTransforms().thirdPersonRightHand.scale;
        poses.pushPose();
        // The bone's own turn is in the pose already.
        RenderUtil.translateToPivotPoint(poses, bone);
        if (!model.isGui3d() && size.y() > LONG) poses.mulPose(Axis.ZP.rotationDegrees(ACROSS));
        poses.mulPose(Axis.YP.rotationDegrees(180));
        poses.scale(size.x(), size.y(), size.z());
        items.render(held, ItemDisplayContext.NONE, false, poses, buffers, light, OverlayTexture.NO_OVERLAY, model);
        poses.popPose();
    }
}
