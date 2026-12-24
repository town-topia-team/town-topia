package com.alex.test.client;

import com.alex.test.entity.visitor.VisitorEntity;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.base.BoneSnapshots;
import software.bernie.geckolib.renderer.base.RenderPassInfo;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/**
 * The real visiting merchant drawn as his kind (Mini, Mid or Large; project 2 R3,
 * docs/features/visitors/2026-12-19-real-merchant-on-stall.plan.md): {@link MerchantGeoModel} with his clips, his
 * wares at the item spots while they show ({@link MerchantStockLayer}), a good from the Tradesman in his free hand
 * ({@link MerchantHeldGoodLayer}), the village's alert outline and his thought bubbles as before.
 */
public final class VisitorMerchantRenderer extends GeoEntityRenderer<VisitorEntity, LivingEntityRenderState> {

    public VisitorMerchantRenderer(EntityRendererProvider.Context context) {
        super(context, new MerchantGeoModel<>());
        withRenderLayer(new MerchantStockLayer<>(this, VisitorEntity::kind, VisitorEntity::wareIds));
        withRenderLayer(new MerchantHeldGoodLayer<>(this));
        withRenderLayer(new VillageAlertOutlineLayer<>(this));
    }

    @Override
    protected float getShadowRadius(LivingEntityRenderState state) {
        return 0.5F;
    }

    /**
     * What has to be on screen for him to be drawn. 1.21.1 asked the merchant himself; 1.21.11 asks here, so the answer
     * is handed on: his box also covers his notice board, which is drawn from this renderer and else vanished whenever
     * his own body went out of view.
     */
    @Override
    protected net.minecraft.world.phys.AABB getBoundingBoxForCulling(VisitorEntity entity) {
        return entity.getBoundingBoxForCulling();
    }

    @SuppressWarnings("unchecked")
    private MerchantGeoModel<VisitorEntity> merchantModel() {
        return (MerchantGeoModel<VisitorEntity>) getGeoModel();
    }

    /** Blended by the rules of 1.21.1: {@link com.alex.test.animation.TrackPosing}. */
    @Override
    public void applyAnimationControllers(RenderPassInfo<LivingEntityRenderState> renderPassInfo, BoneSnapshots boneSnapshots) {
        if (!com.alex.test.animation.TrackPosing.apply(renderPassInfo, boneSnapshots)) super.applyAnimationControllers(renderPassInfo, boneSnapshots);
    }

    /**
     * The head's look and the unpacked pieces, set per draw by the merchant model (on 1.21.1 its
     * {@code setCustomAnimations}, which GeckoLib ran itself; GeckoLib 5 asks the renderer).
     */
    @Override
    public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> renderPassInfo, BoneSnapshots snapshots) {
        merchantModel().adjustModelBonesForRender(renderPassInfo, snapshots);
    }

    /**
     * After the model: his thought and talk bubbles, his pet and his notice board, from the entity's own origin in
     * world axes (as {@code VisitorGeoRenderer} did; on 1.21.1 these followed {@code super.render}).
     */
    @Override
    public void postRenderPass(RenderPassInfo<LivingEntityRenderState> renderPassInfo, SubmitNodeCollector renderTasks) {
        super.postRenderPass(renderPassInfo, renderTasks);
        LivingEntityRenderState state = renderPassInfo.renderState();
        VisitorEntity entity = MerchantGeoModel.figure(state);
        if (entity == null) return;
        PoseStack poseStack = renderPassInfo.poseStack();
        ThoughtBubbleRenderer.submit(entity, poseStack, renderTasks, renderPassInfo.cameraState(), state.partialTick);
        MerchantPets.render(entity, state.partialTick, poseStack, renderTasks, renderPassInfo.cameraState(),
                renderPassInfo.packedLight(), state.outlineColor);
        MerchantAuctionBoard.render(entity, state.partialTick, poseStack, renderTasks, state.outlineColor);
    }
}
