package com.alex.test.client;

import software.bernie.geckolib.animation.state.BoneSnapshot;
import software.bernie.geckolib.cache.object.GeoBone;

/**
 * Eyes that close under a lid coming down, instead of shrinking away (docs/features/sleep, 2026-12-30).
 *
 * <p>The eyes are a flat sticker one model pixel high in front of the head ({@code eyes_bg}, the pupils hang on it), and a
 * clip shuts them by scaling it to nothing. That squashes it about its middle, so the lower edge came up as the upper one
 * came down; and shut is written as size 0 all round, so the width went too and both eyes slid to the nose. Here, once the
 * clips have posed the bones, the sticker is moved down so that its lower edge stays where it is, and gets its full width
 * back. Every eye is one flat colour from top to bottom, so this looks the same as a lid of skin coming down over it.
 *
 * <p>Holds for every clip and every blend between two of them, so no clip has to know. Wide open eyes (over 1) stay as the
 * clip has them. No clip keys the place of {@code eyes_bg}; one that does would be overruled here.
 */
final class Eyelids {

    /** The eye sticker, on the villagers', the nomads' and the merchants' rigs alike. */
    static final String EYES = "eyes_bg";

    private Eyelids() {}

    /**
     * How far the sticker moves, in model pixels (up is more), for its lower edge to stay put at this height (1 = open,
     * 0 = shut): it is one pixel high and squashed about its middle.
     */
    static float drop(float height) {
        if (height >= 1f) return 0f;
        return (Math.max(height, 0f) - 1f) / 2f;
    }

    /**
     * Once a frame, last of all that touches the eyes. Open eyes are put back in their place too: the bones are shared, and
     * the villager drawn before may have had its eyes half shut. Null for a rig without the sticker.
     */
    static void apply(GeoBone eyes) {
        if (eyes == null) return;
        float height = eyes.getScaleY(), drop = drop(height);
        if (eyes.getPosY() != drop) eyes.setPosY(drop);
        if (height > 0f) {
            BoneSnapshot rest = eyes.getInitialSnapshot();
            if (eyes.getScaleX() != rest.getScaleX()) eyes.setScaleX(rest.getScaleX());
            if (eyes.getScaleZ() != rest.getScaleZ()) eyes.setScaleZ(rest.getScaleZ());
        } else {
            // Shut: nothing all round, which CubeWriter.squashed leaves out of the drawing.
            eyes.updateScale(0f, 0f, 0f);
        }
        // The setters mark the bone "animated this frame", and only GeckoLib's posing clears that. Left on, the next one
        // posed on these shared bones would skip easing its own eyes (see CampEyes).
        eyes.resetStateChanges();
    }
}
