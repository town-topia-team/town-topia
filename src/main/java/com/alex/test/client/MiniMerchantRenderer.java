package com.alex.test.client;

import com.alex.test.entity.MiniMerchantPreview;
import com.alex.test.entity.merchant.MerchantStock;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/**
 * Draws the test figures ({@link MiniMerchantPreview}: Mini, Mid, Large, one entity type each) through
 * {@link MerchantGeoModel} (his kind's files, clips, the head's look, the unpacked pieces). His stock is drawn at each
 * item spot ({@code x_spot_N}) while it shows ({@link MerchantStockLayer}): the sample stock ({@link MerchantStock#sample}).
 */
public final class MiniMerchantRenderer extends GeoEntityRenderer<MiniMerchantPreview> {

    public MiniMerchantRenderer(EntityRendererProvider.Context context) {
        super(context, new MerchantGeoModel<>());
        this.shadowRadius = 0.5F;
        addRenderLayer(new MerchantStockLayer<>(this, MiniMerchantPreview::kind, MiniMerchantPreview::wareIds));
        addRenderLayer(new MerchantHeldGoodLayer<>(this));
    }
}
