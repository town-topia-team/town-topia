package com.alex.test.client;

import com.alex.test.entity.NpcEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

/** Which extras each villager-shaped renderer draws (1.21.11 port: one place, in the 1.21.1 order). */
final class VillagerLayers {
    private VillagerLayers() {
    }

    /** Every villager: outline, held item, guard armor, shield, captain's cape, the bard's instruments. */
    static void addVillagerLayers(VillagerGeoRenderer<NpcEntity> renderer, EntityRendererProvider.Context context) {
        addAlertOutline(renderer);
        addHeldItems(renderer, context);
        renderer.withRenderLayer(new GuardArmorGeoLayer<>(renderer));
        renderer.withRenderLayer(new ShieldGeoLayer<>(renderer));
        renderer.withRenderLayer(new CapeGeoLayer<>(renderer));
        renderer.withRenderLayer(new BardBassGeoLayer<>(renderer));
        renderer.withRenderLayer(new BardBongosGeoLayer<>(renderer));
        renderer.withRenderLayer(new BardViolinGeoLayer<>(renderer));
        renderer.withRenderLayer(new BardFluteGeoLayer<>(renderer));
        renderer.withRenderLayer(new BardGuitarGeoLayer<>(renderer));
    }

    static <T extends NpcEntity> void addAlertOutline(VillagerGeoRenderer<T> renderer) {
        renderer.withRenderLayer(new VillageAlertOutlineLayer<>(renderer));
    }

    static <T extends NpcEntity> void addHeldItems(VillagerGeoRenderer<T> renderer, EntityRendererProvider.Context context) {
        renderer.withRenderLayer(new HeldItemGeoLayer<>(renderer));
    }
}
