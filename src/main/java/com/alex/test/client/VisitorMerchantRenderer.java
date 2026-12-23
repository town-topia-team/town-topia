package com.alex.test.client;

import com.alex.test.entity.visitor.VisitorEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/**
 * The real visiting merchant drawn as his kind (Mini, Mid or Large; project 2 R3,
 * docs/features/visitors/2026-12-19-real-merchant-on-stall.plan.md): {@link MerchantGeoModel} with his clips, his
 * wares at the item spots while they show ({@link MerchantStockLayer}), a good from the Tradesman in his free hand
 * ({@link MerchantHeldGoodLayer}), the village's alert outline and his thought bubbles as before.
 */
public final class VisitorMerchantRenderer extends GeoEntityRenderer<VisitorEntity> {

    public VisitorMerchantRenderer(EntityRendererProvider.Context context) {
        super(context, new MerchantGeoModel<>());
        this.shadowRadius = 0.5F;
        addRenderLayer(new MerchantStockLayer<>(this, VisitorEntity::kind, VisitorEntity::wareIds));
        addRenderLayer(new MerchantHeldGoodLayer<>(this));
        addRenderLayer(new VillageAlertOutlineLayer<>(this));
    }

    /** Thought and talk bubbles from the entity's own origin, after the model (as {@code VisitorGeoRenderer} did). */
    @Override
    public void render(VisitorEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight) {
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
        ThoughtBubbleRenderer.render(entity, poseStack, bufferSource, partialTick);
        MerchantPets.render(entity, partialTick, poseStack, bufferSource, packedLight);
        MerchantAuctionBoard.render(entity, partialTick, poseStack, bufferSource);
    }
}
