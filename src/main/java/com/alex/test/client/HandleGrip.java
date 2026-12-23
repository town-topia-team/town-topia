package com.alex.test.client;

/**
 * A tool for sale is held by its handle. Every flat good stands on the palm as a square picture, but a tool only fills
 * the picture's diagonal, the handle's end in the corner at the bottom left: it is turned in its plane until the handle
 * points at the fist, and moved until the fist is round it. Mostly that is upright. Where a clip has the good beside the
 * fist (polish, knock, sniff) the head comes to lie where the good lay, under the other hand or the nose.
 * In the good's own pixels (its picture is 16 wide). No Minecraft classes, so the JUnit tests can reach it.
 */
final class HandleGrip {

    /** From the middle of the picture to its corner, and from there up to the middle of the fist: a sword's guard then rests on the fist. */
    static final float CORNER = (float) (8 * Math.sqrt(2)), FROM_END = 2.6f;

    private HandleGrip() {}

    /** Whether a good is held so: a flat one that is a tool or weapon with a handle, or whose model the game itself holds so in a hand. */
    static boolean of(boolean flat, boolean tool, boolean noHandle, float handX, float handY, float handZ) {
        return flat && !noHandle && (tool || handX == 0f && Math.abs(handY) == 90f && handZ == 55f);     // models/item/handheld, handheld_rod
    }

    /**
     * {@code grip}: where on the standing good the middle of the fist is. Into {@code hold}: how far to move the good's
     * middle along its own x, y and z, and then how far to turn it about its own z (radians).
     */
    static void hold(float gripX, float gripY, float gripZ, float[] hold) {
        float off = (float) Math.sqrt(gripX * gripX + gripY * gripY);
        float x = off < 1f ? 0f : -gripX / off, y = off < 1f ? 1f : -gripY / off;      // where the good lies from the fist
        hold[0] = gripX + x * (CORNER - FROM_END);
        hold[1] = gripY + y * (CORNER - FROM_END);
        hold[2] = gripZ;
        hold[3] = (float) (Math.atan2(y, x) - Math.PI / 4);
    }
}
