package com.alex.test.client;

import com.alex.test.village.raid.toller.Toller;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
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

    /** No shadow of somebody who is under the ground. */
    @Override
    protected float getShadowRadius(Toller toller) {
        double time = toller.show().clipTime(toller.tickCount);
        return SHADOW * (float) switch (toller.show().clip()) {
            case BEATEN -> 1 - Mth.clamp((time - 70) / 14, 0, 1);
            case SINK -> 1 - Mth.clamp((time - 20) / 25, 0, 1);
            case RISE -> Mth.clamp((time - 10) / 30, 0, 1);
            case CLIMB -> Mth.clamp((time - 60) / 40, 0, 1);
            default -> 1;
        };
    }
}
