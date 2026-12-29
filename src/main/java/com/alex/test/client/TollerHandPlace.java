package com.alex.test.client;

import org.joml.Matrix4f;

/** One place has two hands, on either side of who stands there, palms towards each other. No Minecraft in here (tools/toller/HandArt.java). */
final class TollerHandPlace {

    /** The second comes so much later (ticks). */
    static final float LATE = 1.6F;
    private static final float OFF = 10.5F, ASIDE = 1.8F;

    private TollerHandPlace() {}

    /** 1/16 block, round the place itself. */
    static Matrix4f of(int hand) {
        return new Matrix4f().rotateY(hand == 0 ? 0 : (float) Math.PI).translate(ASIDE, 0, -OFF);
    }
}
