package com.alex.test.client;

import com.alex.test.village.raid.RaidThief;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/** Draws the Raiding Thief ({@link RaidThiefModel}). */
public final class RaidThiefRenderer extends GeoEntityRenderer<RaidThief> {

    public RaidThiefRenderer(EntityRendererProvider.Context context) {
        super(context, new RaidThiefModel());
        this.shadowRadius = 0.5F;
    }
}
