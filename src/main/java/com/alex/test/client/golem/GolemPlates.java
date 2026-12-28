package com.alex.test.client.golem;

/**
 * The armor plates of a golem a Blacksmith lent a hand with: over each shoulder and before each shin. Only numbers, so that
 * tools/golem/GolemLooks paints and draws the same ones. Pixels in Minecraft's own golem model: x its left, y down from 24 px
 * above the ground, z back.
 */
public final class GolemPlates {

    /** The parts they hang on: our bone, Minecraft's own part and that part's pivot. */
    public enum On {
        RIGHT_ARM("right_arm", "right_arm", 0, -7, 0), LEFT_ARM("left_arm", "left_arm", 0, -7, 0),
        RIGHT_SHIN("right_shin", "right_leg", -4, 11, 0), LEFT_SHIN("left_shin", "left_leg", 5, 11, 0);

        public final String bone, part;
        public final float x, y, z;

        On(String bone, String part, float x, float y, float z) {
            this.bone = bone;
            this.part = part;
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    /** One box: where in the picture it starts, its least corner, its size, how much it is blown up. */
    public record Box(On on, int u, int v, float x, float y, float z, int w, int h, int d, float more) {}

    public static final int WIDTH = 64, HEIGHT = 32;

    public static final Box[] BOXES = {
            new Box(On.RIGHT_ARM, 0, 0, -13, -9.5F, -3, 4, 5, 6, 0.55F), new Box(On.RIGHT_ARM, 0, 12, -13, -5, -3, 4, 2, 6, 0.3F),
            new Box(On.LEFT_ARM, 0, 0, 9, -9.5F, -3, 4, 5, 6, 0.55F), new Box(On.LEFT_ARM, 0, 12, 9, -5, -3, 4, 2, 6, 0.3F),
            new Box(On.RIGHT_SHIN, 24, 0, -7.5F, 15.5F, -3.7F, 6, 5, 1, 0), new Box(On.RIGHT_SHIN, 24, 8, -6.5F, 14.5F, -4.1F, 4, 2, 1, 0),
            new Box(On.LEFT_SHIN, 24, 0, 1.5F, 15.5F, -3.7F, 6, 5, 1, 0), new Box(On.LEFT_SHIN, 24, 8, 2.5F, 14.5F, -4.1F, 4, 2, 1, 0),
    };

    private GolemPlates() {}
}
