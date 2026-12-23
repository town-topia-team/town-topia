package com.alex.test.client;

import com.alex.test.mixin.GeoModelAccessor;
import software.bernie.geckolib.model.GeoModel;

/**
 * For models that share one geo file's bones with another model (a merchant and his stall display both draw
 * {@code <model>.geo.json}): GeckoLib 4.8.4's {@code handleAnimations} skips posing AND {@code setCustomAnimations}
 * when the same mob is drawn again at the same frame time by the model that drew it last. With the game paused the
 * frame time stands still, so every frame skipped: each drew with whatever pose and hidden parts the other model left
 * on the shared bones (the merchant vanished: his display hides every part but the goods). Clearing GeckoLib's "drew
 * it last" note before each draw makes it pose every time; a repeat at the same time gives the same pose. Merchants are
 * few, so the extra posing costs nothing worth counting. Needs the optional {@link GeoModelAccessor} mixin; without it
 * nothing changes.
 */
public final class SharedRigPosing {

    private SharedRigPosing() {}

    public static void alwaysPose(GeoModel<?> model) {
        if ((Object) model instanceof GeoModelAccessor accessor) accessor.setLastRenderedInstance(-1);
    }
}
