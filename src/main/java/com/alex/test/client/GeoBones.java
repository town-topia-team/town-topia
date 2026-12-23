package com.alex.test.client;

import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.core.animation.AnimationProcessor;

import java.util.Collection;

/**
 * GeckoLib's 1.20.1 processor hands bones out as its {@code CoreGeoBone} interface; every bone it holds is a
 * {@link GeoBone} (the baked model's own), as the 1.21 build's type said outright.
 */
public final class GeoBones {

    private GeoBones() {}

    @SuppressWarnings("unchecked")
    public static Collection<GeoBone> all(AnimationProcessor<?> processor) {
        return (Collection<GeoBone>) (Collection<?>) processor.getRegisteredBones();
    }
}
