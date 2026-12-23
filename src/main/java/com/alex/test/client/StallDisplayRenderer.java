package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.merchant.MerchantShow;
import com.alex.test.entity.merchant.StallDisplayEntity;
import com.alex.test.entity.merchant.stall.StallLayout;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/**
 * Draws a {@link StallDisplayEntity}: the merchant's own files ({@code <model>.geo.json}, texture, clips) holding his
 * layout's last unpack frame, every bone but the stall pieces hidden (their children still drawn, so pieces hung under
 * his body draw), and his stock at the spots. Turned to the entity's facing (it has no body turn of its own).
 */
public final class StallDisplayRenderer extends GeoEntityRenderer<StallDisplayEntity> {

    public StallDisplayRenderer(EntityRendererProvider.Context context) {
        super(context, new Model());
        this.shadowRadius = 0;
        addRenderLayer(new MerchantStockLayer<>(this, StallDisplayEntity::kind, StallDisplayRenderer::waresOf));
    }

    /** The goods on the display: its merchant's wares, or a figure's sample stock when he is not loaded here. */
    private static java.util.List<String> waresOf(StallDisplayEntity d) {
        com.alex.test.entity.merchant.StallMerchant m = d.ownerHere();
        return m != null ? m.wareIds() : com.alex.test.entity.merchant.MerchantStock.sample(d.kind());
    }

    /** Hidden until his client-side phase has his goods out, and again once it no longer does (no double draw, no gap). */
    @Override
    public boolean shouldRender(StallDisplayEntity d, Frustum frustum, double x, double y, double z) {
        return d.drawnNow() && super.shouldRender(d, frustum, x, y, z);
    }

    @Override
    protected void applyRotations(StallDisplayEntity d, PoseStack pose, float ageInTicks, float rotationYaw,
                                  float partialTick) {
        super.applyRotations(d, pose, ageInTicks, d.getYRot(), partialTick);
    }

    static final class Model extends GeoModel<StallDisplayEntity> {
        private static ResourceLocation at(String path) {
            return new ResourceLocation(DynamicVillages.MODID, path);
        }

        @Override
        public ResourceLocation getModelResource(StallDisplayEntity d) {
            return at("geo/entity/" + d.kind().model() + ".geo.json");
        }

        @Override
        public ResourceLocation getTextureResource(StallDisplayEntity d) {
            return at("textures/entity/" + d.kind().model() + ".png");
        }

        @Override
        public ResourceLocation getAnimationResource(StallDisplayEntity d) {
            return at("animations/entity/" + d.kind().model() + ".animation.json");
        }

        /** Posed on every draw: its merchant shares these bones ({@link SharedRigPosing}). */
        @Override
        public void handleAnimations(StallDisplayEntity d, long instanceId, AnimationState<StallDisplayEntity> state) {
            SharedRigPosing.alwaysPose(this);
            super.handleAnimations(d, instanceId, state);
        }

        @Override
        public void setCustomAnimations(StallDisplayEntity d, long instanceId, AnimationState<StallDisplayEntity> state) {
            StallLayout layout = d.layout();
            for (GeoBone bone : GeoBones.all(getAnimationProcessor())) {
                bone.setHidden(!MerchantShow.onDisplay(bone.getName(), d.kind(), layout));
                bone.setChildrenHidden(false);          // a hidden body bone still carries the pieces hung under it
            }
        }
    }
}
