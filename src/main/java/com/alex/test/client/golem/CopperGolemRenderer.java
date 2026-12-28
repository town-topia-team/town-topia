package com.alex.test.client.golem;

import com.alex.test.village.golem.copper.CopperGolemEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/** Draws the village's copper golem. Its model, skins and clips are all written by tools/copper. */
public final class CopperGolemRenderer extends GeoEntityRenderer<CopperGolemEntity> {

    public CopperGolemRenderer(EntityRendererProvider.Context context) {
        super(context, new CopperGolemModel());
        shadowRadius = 0.3F;
        addRenderLayer(new CopperGolemEyesLayer(this));
        addRenderLayer(new CopperGolemItemLayer(this));
    }
}
