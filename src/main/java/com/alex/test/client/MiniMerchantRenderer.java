package com.alex.test.client;

import com.alex.test.entity.MiniMerchantPreview;
import com.alex.test.entity.merchant.MerchantStock;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.base.BoneSnapshots;
import software.bernie.geckolib.renderer.base.RenderPassInfo;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/**
 * Draws the test figures ({@link MiniMerchantPreview}: Mini, Mid, Large, one entity type each) through
 * {@link MerchantGeoModel} (his kind's files, clips, the head's look, the unpacked pieces). His stock is drawn at each
 * item spot ({@code x_spot_N}) while it shows ({@link MerchantStockLayer}): the sample stock ({@link MerchantStock#sample}).
 */
public final class MiniMerchantRenderer extends GeoEntityRenderer<MiniMerchantPreview, LivingEntityRenderState> {

    public MiniMerchantRenderer(EntityRendererProvider.Context context) {
        super(context, new MerchantGeoModel<>());
        withRenderLayer(new MerchantStockLayer<>(this, MiniMerchantPreview::kind, MiniMerchantPreview::wareIds));
        withRenderLayer(new MerchantHeldGoodLayer<>(this));
    }

    @Override
    protected float getShadowRadius(LivingEntityRenderState state) {
        return 0.5F;
    }

    @SuppressWarnings("unchecked")
    private MerchantGeoModel<MiniMerchantPreview> merchantModel() {
        return (MerchantGeoModel<MiniMerchantPreview>) getGeoModel();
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
}
