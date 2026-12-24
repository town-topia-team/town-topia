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
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.resources.Identifier;
import software.bernie.geckolib.cache.model.GeoBone;
import software.bernie.geckolib.constant.dataticket.DataTicket;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.base.BoneSnapshots;
import software.bernie.geckolib.renderer.base.GeoRenderState;
import software.bernie.geckolib.renderer.base.RenderPassInfo;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.jspecify.annotations.Nullable;

/**
 * Draws a {@link StallDisplayEntity}: the merchant's own files ({@code <model>.geo.json}, texture, clips) holding his
 * layout's last unpack frame, every bone but the stall pieces hidden (their children still drawn, so pieces hung under
 * his body draw), and his stock at the spots. Turned to the entity's facing (it has no body turn of its own).
 */
// Not a mob: GeckoLib 5 makes a plain EntityRenderState for it and casts a mob state's entity to LivingEntity
// (GeoEntityRenderer.createRenderState / extractRenderState, read in 5.5.7), so this renderer is typed for the plain one.
public final class StallDisplayRenderer extends GeoEntityRenderer<StallDisplayEntity, EntityRenderState> {

    /** The display a render state was made from (GeckoLib 5 draws from the state, with no entity at hand). */
    static final DataTicket<StallDisplayEntity> DISPLAY = DataTicket.create("towntopia_stall_display", StallDisplayEntity.class);

    public StallDisplayRenderer(EntityRendererProvider.Context context) {
        super(context, new Model());
        withRenderLayer(new MerchantStockLayer<>(this, StallDisplayEntity::kind, StallDisplayRenderer::waresOf));
    }

    @Override
    protected float getShadowRadius(EntityRenderState state) {
        return 0;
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
    public void addRenderData(StallDisplayEntity animatable, @Nullable Void relatedObject, EntityRenderState renderState,
                              float partialTick) {
        renderState.addGeckolibData(DISPLAY, animatable);
    }

    // Turned to the entity's facing by GeckoLib itself: 5.5.7 gives a plain render state the entity's yaw as its body
    // turn (captureDefaultRenderState, calculateYRot) and turns the draw by 180 - that (applyRotations), which is what
    // 1.21.1 handed GeckoLib 4 by hand.
    // The goods lie where his unpack clip leaves them, whichever way the stall faces (seen 12-24).

    /** Blended by the rules of 1.21.1: {@link com.alex.test.animation.TrackPosing}. */
    @Override
    public void applyAnimationControllers(RenderPassInfo<EntityRenderState> renderPassInfo, BoneSnapshots boneSnapshots) {
        if (!com.alex.test.animation.TrackPosing.apply(renderPassInfo, boneSnapshots)) super.applyAnimationControllers(renderPassInfo, boneSnapshots);
    }

    /**
     * Every bone but the stall pieces hidden, set per draw (on 1.21.1 the model's {@code setCustomAnimations}). Only a
     * bone's own cubes are left out: a hidden body bone still carries the pieces hung under it.
     */
    @Override
    public void adjustModelBonesForRender(RenderPassInfo<EntityRenderState> renderPassInfo, BoneSnapshots snapshots) {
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
