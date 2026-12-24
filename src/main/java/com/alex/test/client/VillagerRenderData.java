package com.alex.test.client;

import software.bernie.geckolib.constant.dataticket.DataTicket;
import software.bernie.geckolib.renderer.base.GeoRenderState;
import net.minecraft.world.entity.PathfinderMob;
import org.jspecify.annotations.Nullable;

/**
 * What the villager renderers keep in a GeckoLib 5 render state (1.21.11 port).
 *
 * <p>GeckoLib 5 extracts a render state each frame and draws from it later, with no entity at hand. The villager's
 * model and layers were written against the entity (its job, skin, gear, animation), so the entity itself goes in
 * the render state at extraction ({@link #ENTITY}) and is read back while drawing in the same frame, on the render
 * thread. Read-only: nothing drawn changes the entity.
 */
public final class VillagerRenderData {
    /** The villager (or merchant, Mayor, nomad) this render state was extracted from. */
    public static final DataTicket<PathfinderMob> ENTITY = DataTicket.create("towntopia_villager", PathfinderMob.class);

    private VillagerRenderData() {
    }

    @SuppressWarnings("unchecked")
    public static <T extends PathfinderMob> @Nullable T entity(GeoRenderState renderState) {
        return (T) renderState.getGeckolibData(ENTITY);
    }
}
