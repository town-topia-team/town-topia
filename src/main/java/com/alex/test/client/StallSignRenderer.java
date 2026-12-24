package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.merchant.MerchantKind;
import com.alex.test.entity.merchant.StallSignEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.GeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.GeoRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.jspecify.annotations.Nullable;

/** Draws a merchant's sign ({@code geckolib/models/entity/<model>_sign.geo.json} and its texture), turned to the entity's facing. */
// PORT-CHECK: not a mob, as StallDisplayRenderer: check that GeckoLib 5 makes and fills a LivingEntityRenderState for it.
public final class StallSignRenderer extends GeoEntityRenderer<StallSignEntity, LivingEntityRenderState> {

    /** The sign a render state was made from (GeckoLib 5 draws from the state, with no entity at hand). */
    static final DataTicket<StallSignEntity> SIGN = DataTicket.create("towntopia_stall_sign", StallSignEntity.class);

    public StallSignRenderer(EntityRendererProvider.Context context) {
        super(context, new Model());
    }

    @Override
    protected float getShadowRadius(LivingEntityRenderState state) {
        return 0;
    }

    /** On the wall only from his hand's touch in the hang move to its touch in the take-down move. */
    @Override
    public boolean shouldRender(StallSignEntity s, Frustum frustum, double x, double y, double z, float partialTicks) {
        return s.drawnNow() && super.shouldRender(s, frustum, x, y, z, partialTicks);
    }

    @Override
    public void addRenderData(StallSignEntity animatable, @Nullable Void relatedObject, LivingEntityRenderState renderState,
                              float partialTick) {
        renderState.addGeckolibData(SIGN, animatable);
    }

    /**
     * Turned to the entity's facing, as {@link StallDisplayRenderer#submit} is: the whole draw round the upright it
     * stands on (1.21.1 handed GeckoLib 4 the facing in {@code applyRotations}).
     */
    // PORT-CHECK: rests on GeckoLib 5 giving a plain entity no body turn of its own, as GeckoLib 4 did. Check in game
    // that the sign hangs flat on its wall, for each of the four ways.
    @Override
    public void submit(LivingEntityRenderState renderState, PoseStack poseStack, SubmitNodeCollector renderTasks,
                       CameraRenderState cameraState) {
        StallSignEntity s = renderState.getGeckolibData(SIGN);
        poseStack.pushPose();
        if (s != null) poseStack.rotate(Axis.YP.rotationDegrees(-s.getYRot()));
        super.submit(renderState, poseStack, renderTasks, cameraState);
        poseStack.popPose();
    }

    static final class Model extends GeoModel<StallSignEntity> {
        private static Identifier at(String path) {
            return Identifier.fromNamespaceAndPath(DynamicVillages.MODID, path);
        }

        @Override
        public void addAdditionalStateData(StallSignEntity animatable, @javax.annotation.Nullable Object relatedObject,
                                           GeoRenderState renderState) {
            renderState.addGeckolibData(SIGN, animatable);
        }

        /** Its merchant's kind; the Mini's files for a render state without a sign (GeckoLib wants an answer). */
        private static MerchantKind kind(GeoRenderState renderState) {
            StallSignEntity s = renderState.getGeckolibData(SIGN);
            return s == null ? MerchantKind.MINI : s.kind();
        }

        @Override
        public Identifier getModelResource(GeoRenderState renderState) {
            return at("entity/" + kind(renderState).model() + "_sign");
        }

        @Override
        public Identifier getTextureResource(GeoRenderState renderState) {
            return at("textures/entity/" + kind(renderState).model() + "_sign.png");
        }

        /** It has no clips; GeckoLib still asks for a file, so it gets the merchant's (nothing in it keys "sign"). */
        @Override
        public Identifier getAnimationResource(StallSignEntity s) {
            return at("entity/" + s.kind().model());
        }
    }
}
