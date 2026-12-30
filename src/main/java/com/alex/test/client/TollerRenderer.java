package com.alex.test.client;

import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.raid.toller.TollerClip;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/** Draws the Toller ({@link TollerModel}); only his eyes stay bright at night ({@code toller_N_glowmask.png}). */
public final class TollerRenderer extends GeoEntityRenderer<Toller> {

    private static final float SHADOW = 0.55F;

    public TollerRenderer(EntityRendererProvider.Context context) {
        super(context, new TollerModel());
        shadowRadius = SHADOW;
        addRenderLayer(new SafeGlowLayer<>(this));
    }

    /** A step up is drawn as a slow one ({@link Toller#climbLeft}). */
    @Override
    public Vec3 getRenderOffset(Toller toller, float partialTick) {
        return new Vec3(0, toller.climbLeft(partialTick), 0);
    }

    /** The chain is drawn last, between the bones as they were just drawn. */
    @Override
    public void render(Toller toller, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        super.render(toller, yaw, partialTick, pose, buffers, light);
        BakedGeoModel model = GeckoLibCache.getBakedModels().get(TollerModel.GEO);
        if (model == null || toller.isInvisible()) return;
        Vec3 feet = new Vec3(Mth.lerp(partialTick, toller.xOld, toller.getX()), Mth.lerp(partialTick, toller.yOld, toller.getY()) + toller.climbLeft(partialTick),
                Mth.lerp(partialTick, toller.zOld, toller.getZ()));
        TollerChainSight.draw(toller, model, partialTick, pose, buffers, light, feet);
    }

    /** No shadow of somebody who is under the ground. */
    @Override
    protected float getShadowRadius(Toller toller) {
        double time = toller.show().clipTime(toller.tickCount);
        return SHADOW * (float) switch (toller.show().clip().kin()) {
            case BEATEN -> 1 - Mth.clamp((time - (toller.show().clip() == TollerClip.CHAIN_BEATEN ? 80 : 70)) / 14, 0, 1);
            case SINK -> toller.show().clip() == TollerClip.THIRD_SINK ? 1 - Mth.clamp((time - 12) / 18, 0, 1) : 1 - Mth.clamp((time - 20) / 25, 0, 1);
            case THIRD_SHATTER -> 1 - Mth.clamp((time - 92) / 16, 0, 1);
            case RISE -> Mth.clamp((time - 10) / 30, 0, 1);
            case CLIMB -> Mth.clamp((time - 60) / 40, 0, 1);
            case CHAIN_BELOW -> 0;
            case CHAIN_BURST -> Mth.clamp((time - 3) / 4, 0, 1);
            default -> 1;
        };
    }
}
