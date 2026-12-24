package com.alex.test.client;

import com.alex.test.entity.visitor.NomadEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

/** Nomads: their own rigs ({@code nomad}, {@code nomad_hood_off}) through {@link VillagerGeoModel}, with the alert outline. */
public final class NomadGeoRenderer extends VillagerGeoRenderer<NomadEntity> {

    public NomadGeoRenderer(EntityRendererProvider.Context context) {
        super(context);
        VillagerLayers.addAlertOutline(this);
    }
}
