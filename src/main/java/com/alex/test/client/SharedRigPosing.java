package com.alex.test.client;

import software.bernie.geckolib.model.GeoModel;

/**
 * For models that share one geo file's bones with another model (a merchant and his stall display both draw
 * {@code <model>.geo.json}). On 1.21.1, GeckoLib 4.8.4's {@code handleAnimations} skipped posing AND
 * {@code setCustomAnimations} when the same mob was drawn again at the same frame time by the model that drew it last.
 * With the game paused the frame time stands still, so every frame skipped: each drew with whatever pose and hidden
 * parts the other model had left on the shared bones (the merchant vanished: his display hides every part but the
 * goods). {@link #alwaysPose} cleared GeckoLib's "drew it last" note before each draw, through a mixin.
 *
 * <p>1.21.11: nothing is left to do. GeckoLib 5's bones never change; the pose and the hidden parts of one draw are that
 * draw's own (its bone snapshots), so one model can leave nothing behind for another, and that note and its mixin are
 * gone. The call stays for whoever still makes it.
 */
public final class SharedRigPosing {

    private SharedRigPosing() {}

    public static void alwaysPose(GeoModel<?> model) {
    }
}
