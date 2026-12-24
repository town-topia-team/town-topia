package com.alex.test.client;

import com.alex.test.village.raid.RaidThief;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.base.BoneSnapshots;
import software.bernie.geckolib.renderer.base.RenderPassInfo;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/** Draws the Raiding Thief ({@link RaidThiefModel}). */
public final class RaidThiefRenderer extends GeoEntityRenderer<RaidThief, LivingEntityRenderState> {

    public RaidThiefRenderer(EntityRendererProvider.Context context) {
        super(context, new RaidThiefModel());
    }

    @Override
    protected float getShadowRadius(LivingEntityRenderState state) {
        return 0.5F;
    }

    /** Blended by the rules of 1.21.1: {@link com.alex.test.animation.TrackPosing}. */
    @Override
    public void applyAnimationControllers(RenderPassInfo<LivingEntityRenderState> renderPassInfo, BoneSnapshots boneSnapshots) {
        if (!com.alex.test.animation.TrackPosing.apply(renderPassInfo, boneSnapshots)) super.applyAnimationControllers(renderPassInfo, boneSnapshots);
    }

    /** The bag on its back and where its head looks are set by the model, as on 1.21.1; GeckoLib 5 asks the renderer. */
    @Override
    public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> renderPassInfo, BoneSnapshots snapshots) {
        ((RaidThiefModel) getGeoModel()).adjustModelBonesForRender(renderPassInfo, snapshots);
    }
}
