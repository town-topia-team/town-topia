package com.alex.test.client;

import software.bernie.geckolib.cache.model.GeoBone;
import org.jspecify.annotations.Nullable;

/**
 * Faces a skin leaves empty, and closed back faces (1.21.11 port: off).
 *
 * <p>On 1.21.1 this read each skin's pixels to leave out faces with nothing painted on them and the back faces of
 * closed boxes (plans W4, W5), inside the villager renderer's own body pass on GeckoLib 4.8.4. Not ported to
 * GeckoLib 5 yet: every face is drawn. The API stays for {@code BentLimb}, which still asks.
 */
final class SkinFaces {

    static final boolean skipEmpty = false;

    enum BackFaces { ALL, STANDIN, OFF }

    static final BackFaces backFaces = BackFaces.OFF;

    static final int ALL_FACES = 0x3F;
    static final int CULL = 1 << 6;

    private SkinFaces() {}

    /** No masks on 1.21.11: every face shows. */
    static int @Nullable [] masks(GeoBone bone) {
        return null;
    }

    static int mask(int @Nullable [] masks, int i) {
        return ALL_FACES;
    }

    static int limbMask(int @Nullable [] masks, int i, boolean tube) {
        return ALL_FACES;
    }

    /** Never a closed tube: back faces are drawn. */
    static boolean tube(GeoBone upper, GeoBone lower) {
        return false;
    }

    static void forget() {
    }

    static String state() {
        return "empty and back faces: all drawn (the 1.21.1 masks were for GeckoLib 4.8.4)";
    }
}
