package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.merchant.StallSignEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/** Draws a merchant's sign ({@code geo/entity/<model>_sign.geo.json} and its texture), turned to the entity's facing. */
public final class StallSignRenderer extends GeoEntityRenderer<StallSignEntity> {

    public StallSignRenderer(EntityRendererProvider.Context context) {
        super(context, new Model());
        this.shadowRadius = 0;
    }

    /** On the wall only from his hand's touch in the hang move to its touch in the take-down move. */
    @Override
    public boolean shouldRender(StallSignEntity s, Frustum frustum, double x, double y, double z) {
        return s.drawnNow() && super.shouldRender(s, frustum, x, y, z);
    }

    @Override
    protected void applyRotations(StallSignEntity s, PoseStack pose, float ageInTicks, float rotationYaw,
                                  float partialTick) {
        super.applyRotations(s, pose, ageInTicks, s.getYRot(), partialTick);
    }

    static final class Model extends GeoModel<StallSignEntity> {
        private static ResourceLocation at(String path) {
            return new ResourceLocation(DynamicVillages.MODID, path);
        }

        @Override
        public ResourceLocation getModelResource(StallSignEntity s) {
            return at("geo/entity/" + s.kind().model() + "_sign.geo.json");
        }

        @Override
        public ResourceLocation getTextureResource(StallSignEntity s) {
            return at("textures/entity/" + s.kind().model() + "_sign.png");
        }

        /** It has no clips; GeckoLib still asks for a file, so it gets the merchant's (nothing in it keys "sign"). */
        @Override
        public ResourceLocation getAnimationResource(StallSignEntity s) {
            return at("animations/entity/" + s.kind().model() + ".animation.json");
        }
    }
}
