package com.alex.test.client;

import com.alex.test.entity.NpcEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * GeckoLib renderer for every villager (26.3 port, GeckoLib 5).
 *
 * <p>Uses {@link VillagerGeoModel} for mesh, texture, and animation resources; animation controllers are registered
 * on the entity via {@link NpcEntity#registerControllers}. What all villager-shaped renderers share is in
 * {@link VillagerGeoRenderer}; this adds the villagers' extras and their name rules.
 */
public class NpcGeoRenderer extends VillagerGeoRenderer<NpcEntity> {

    public NpcGeoRenderer(EntityRendererProvider.Context context) {
        super(context);
        VillagerLayers.addVillagerLayers(this, context);
        // The enchanter's white trance eyes: last, after the layers every villager has, as on 1.21.1.
        withRenderLayer(new EnchanterEyesLayer<>(this));
    }

    /**
     * How far away a villager still shows its name: {@link DrawBatching#nameDistance} blocks
     * ({@code /villagerfps names}), instead of GeckoLib's 64. The one under the crosshair keeps the full reach, so a
     * far villager can still be read by looking at it.
     */
    @Override
    public double getNameRenderCutoffDistance(NpcEntity animatable) {
        double full = super.getNameRenderCutoffDistance(animatable);
        if (isLookedAt(animatable)) return full;
        return Math.min(DrawBatching.nameDistance, full);
    }

    /** One on a trip waits below the world: nothing of it is drawn, no bubble, no thing in its hand. */
    @Override
    public boolean shouldRender(NpcEntity entity, net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z,
                                float partialTicks) {
        return !entity.isOnTrip() && super.shouldRender(entity, frustum, x, y, z, partialTicks);
    }

    /**
     * A villager's name shows only while the player looks at it ({@link VillagerLabels}). With
     * {@code /villagerstatus on}, every villager in reach shows its name and what it is doing, as the old labels did.
     * A custom name forced visible (previews, demos) still shows. In a crowd only the nearest 30 of those do, plus the
     * one looked at ({@link NameTagLimit}).
     */
    /**
     * True only while a screen builds a villager portrait (VillagerScreen): no name tag over a villager drawn in the
     * UI (QA 11-29). Vanilla's inventory portrait keeps the name; the render state is built inside that one call.
     */
    public static boolean namesOff;

    @Override
    public boolean shouldShowName(NpcEntity animatable, double distToCameraSq) {
        if (namesOff) return false;
        boolean shown = nameWanted(animatable, distToCameraSq) && VillagerLabels.nameVisibleToPlayer(animatable)
                && NameTagLimit.allows(animatable, distToCameraSq, isLookedAt(animatable));
        if (shown) VillagerFrameStats.named();
        return shown;
    }

    private boolean isLookedAt(NpcEntity npc) {
        return npc == this.entityRenderDispatcher.crosshairPickEntity || npc == VillagerLabels.lookedAt();
    }

    private boolean nameWanted(NpcEntity npc, double distToCameraSq) {
        boolean status = VillagerLabels.statusShown();
        if (!npc.hasCustomName() && !(status && !npc.workStatus().isEmpty())) return false;
        if (isLookedAt(npc)) return true;
        if (!status && !npc.isCustomNameVisible()) return false;
        double cutoff = getNameRenderCutoffDistance(npc);
        return distToCameraSq < cutoff * cutoff;
    }

    /** With {@code /villagerstatus on}, "Bram · work" instead of the name alone. */
    @Override
    protected @Nullable Component getNameTag(NpcEntity entity) {
        Component name = super.getNameTag(entity);
        if (name == null || !VillagerLabels.statusShown()) return name;
        return VillagerLabels.withStatus(entity, name);
    }
}
