package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.merchant.MerchantKind;
import com.alex.test.entity.merchant.MerchantShow;
import com.alex.test.entity.merchant.StallDisplayEntity;
import com.alex.test.entity.merchant.stall.StallLayout;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.GeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.RenderPassInfo;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.jspecify.annotations.Nullable;

/**
 * Draws a {@link StallDisplayEntity}: the merchant's own files ({@code <model>.geo.json}, texture, clips) holding his
 * layout's last unpack frame, every bone but the stall pieces hidden (their children still drawn, so pieces hung under
 * his body draw), and his stock at the spots. Turned to the entity's facing (it has no body turn of its own).
 */
// PORT-CHECK: the first GeckoLib entity on 26.3 that is not a mob. The render state type is the mob renderers'
// (LivingEntityRenderState); check that GeckoLib 5 makes and fills that state for a plain entity too.
public final class StallDisplayRenderer extends GeoEntityRenderer<StallDisplayEntity, LivingEntityRenderState> {

    /** The display a render state was made from (GeckoLib 5 draws from the state, with no entity at hand). */
    static final DataTicket<StallDisplayEntity> DISPLAY = DataTicket.create("towntopia_stall_display", StallDisplayEntity.class);

    public StallDisplayRenderer(EntityRendererProvider.Context context) {
        super(context, new Model());
        withRenderLayer(new MerchantStockLayer<>(this, StallDisplayEntity::kind, StallDisplayRenderer::waresOf));
    }

    @Override
    protected float getShadowRadius(LivingEntityRenderState state) {
        return 0;
    }

    /** The goods on the display: its merchant's wares, or a figure's sample stock when he is not loaded here. */
    private static java.util.List<String> waresOf(StallDisplayEntity d) {
        com.alex.test.entity.merchant.StallMerchant m = d.ownerHere();
        return m != null ? m.wareIds() : com.alex.test.entity.merchant.MerchantStock.sample(d.kind());
    }

    /** Hidden until his client-side phase has his goods out, and again once it no longer does (no double draw, no gap). */
    @Override
    public boolean shouldRender(StallDisplayEntity d, Frustum frustum, double x, double y, double z, float partialTicks) {
        return d.drawnNow() && super.shouldRender(d, frustum, x, y, z, partialTicks);
    }

    @Override
    public void addRenderData(StallDisplayEntity animatable, @Nullable Void relatedObject, LivingEntityRenderState renderState,
                              float partialTick) {
        renderState.addGeckolibData(DISPLAY, animatable);
    }

    /**
     * Turned to the entity's facing. 1.21.1 handed GeckoLib 4 the facing in place of a body turn
     * ({@code applyRotations}); GeckoLib 5 has no such place seen, so the whole draw is turned here, round the upright
     * it stands on: the same turn, as GeckoLib's own half turn is round that upright too.
     */
    // PORT-CHECK: rests on GeckoLib 5 giving a plain entity no body turn of its own, as GeckoLib 4 did (else it is
    // turned twice). Check in game that the goods lie exactly where his unpack clip leaves them, for a stall facing each
    // of the four ways.
    @Override
    public void submit(LivingEntityRenderState renderState, PoseStack poseStack, SubmitNodeCollector renderTasks,
                       CameraRenderState cameraState) {
        StallDisplayEntity d = renderState.getGeckolibData(DISPLAY);
        poseStack.pushPose();
        if (d != null) poseStack.rotate(Axis.YP.rotationDegrees(-d.getYRot()));
        super.submit(renderState, poseStack, renderTasks, cameraState);
        poseStack.popPose();
    }

    /**
     * Every bone but the stall pieces hidden, set per draw (on 1.21.1 the model's {@code setCustomAnimations}). Only a
     * bone's own cubes are left out: a hidden body bone still carries the pieces hung under it.
     */
    @Override
    public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> renderPassInfo, BoneSnapshots snapshots) {
        StallDisplayEntity d = renderPassInfo.renderState().getGeckolibData(DISPLAY);
        if (d == null) return;
        StallLayout layout = d.layout();
        for (GeoBone bone : renderPassInfo.model().boneLookup().get().values()) {
            if (!MerchantShow.onDisplay(bone.name(), d.kind(), layout)) snapshots.get(bone).skipRender(true);
        }
    }

    static final class Model extends GeoModel<StallDisplayEntity> {
        private static Identifier at(String path) {
            return Identifier.fromNamespaceAndPath(DynamicVillages.MODID, path);
        }

        @Override
        public void addAdditionalStateData(StallDisplayEntity animatable, @javax.annotation.Nullable Object relatedObject,
                                           GeoRenderState renderState) {
            renderState.addGeckolibData(DISPLAY, animatable);
        }

        /** Its merchant's kind; the Mini's files for a render state without a display (GeckoLib wants an answer). */
        private static MerchantKind kind(GeoRenderState renderState) {
            StallDisplayEntity d = renderState.getGeckolibData(DISPLAY);
            return d == null ? MerchantKind.MINI : d.kind();
        }

        @Override
        public Identifier getModelResource(GeoRenderState renderState) {
            return at("entity/" + kind(renderState).model());
        }

        @Override
        public Identifier getTextureResource(GeoRenderState renderState) {
            return at("textures/entity/" + kind(renderState).model() + ".png");
        }

        @Override
        public Identifier getAnimationResource(StallDisplayEntity d) {
            return at("entity/" + d.kind().model());
        }
    }
}
