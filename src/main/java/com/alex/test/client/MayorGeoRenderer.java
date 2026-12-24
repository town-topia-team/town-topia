package com.alex.test.client;

import com.alex.test.entity.mayor.MayorEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

/** The Mayor: the villager rig and its skin, with the alert outline; GeckoLib's name rule unless looked at. */
public final class MayorGeoRenderer extends VillagerGeoRenderer<MayorEntity> {

    public MayorGeoRenderer(EntityRendererProvider.Context context) {
        super(context);
        VillagerLayers.addAlertOutline(this);
    }

    @Override
    public boolean shouldShowName(MayorEntity animatable, double distToCameraSq) {
        if (animatable.hasCustomName() && animatable == VillagerLabels.lookedAt())
            return VillagerLabels.nameVisibleToPlayer(animatable);
        return super.shouldShowName(animatable, distToCameraSq);
    }
}
