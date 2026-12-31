package com.alex.test.client.golem;

/**
 * What holds the parts of an upgraded golem ({@code GolemUpgrade}): straps, brackets, boards. The parts themselves are Minecraft's own
 * models where it has one ({@link GolemPartsLayer}). Only numbers, so that tools/golem/GolemLooks paints the same ones. Pixels in
 * Minecraft's own golem model: x its left, y down from 24 px above the ground, z back.
 */
public final class GolemParts {

    /** The bone a thing hangs on, Minecraft's own part and that part's pivot. */
    public enum On {
        BODY("body", "body", 0, -7, 0), HIPS("hips", "body", 0, -7, 0), HEAD("head", "head", 0, -7, -2),
        RIGHT_ARM("right_arm", "right_arm", 0, -7, 0), LEFT_ARM("left_arm", "left_arm", 0, -7, 0),
        RIGHT_FOREARM("right_forearm", "right_arm", 0, -7, 0), LEFT_FOREARM("left_forearm", "left_arm", 0, -7, 0),
        RIGHT_LEG("right_leg", "right_leg", -4, 11, 0), LEFT_LEG("left_leg", "left_leg", 5, 11, 0),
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

    public enum Stuff { LEATHER, WOOD, IRON, GOLD, LAPIS, MOSS, DARK_WOOD, FEATHER, MOSS_CAP, VINE }

    /**
     * One box.
     *
     * @param of   the upgrade's name
     * @param from the day's work after which it is on, 1 to 3
     * @param u    where in the picture it starts
     * @param more how much it is blown up
     */
    public record Box(String of, int from, On on, Stuff stuff, int u, int v, float x, float y, float z, int w, int h, int d, float more) {}

    public static final int WIDTH = 128, HEIGHT = 128;

    public static final Box[] BOXES = {
            // the belt, its buckle, and the bar the bell hangs from
            new Box("BELL", 1, On.HIPS, Stuff.LEATHER, 0, 0, -4.5F, 5, -3, 9, 2, 6, 0.4F),
            new Box("BELL", 1, On.HIPS, Stuff.GOLD, 0, 8, -2.5F, 4.5F, -4, 2, 3, 1, 0),
            new Box("BELL", 2, On.HIPS, Stuff.WOOD, 8, 8, 1.5F, 5, -7.5F, 6, 2, 4, 0),
            // two straps round the forearm and the board between them and the shield
            new Box("SHIELD", 1, On.LEFT_FOREARM, Stuff.LEATHER, 32, 0, 9, 5, -3, 4, 2, 6, 0.35F),
            new Box("SHIELD", 1, On.LEFT_FOREARM, Stuff.LEATHER, 32, 0, 9, 12, -3, 4, 2, 6, 0.35F),
            new Box("SHIELD", 2, On.LEFT_FOREARM, Stuff.WOOD, 56, 0, 13.4F, 1, -3, 1, 16, 6, 0),
            // cuffs round both wrists; the signs themselves are painted on the iron (golem_runes_*.png)
            new Box("RUNES", 1, On.RIGHT_FOREARM, Stuff.IRON, 32, 16, -13, 13.5F, -3, 4, 3, 6, 0.45F),
            new Box("RUNES", 1, On.LEFT_FOREARM, Stuff.IRON, 32, 16, 9, 13.5F, -3, 4, 3, 6, 0.45F),
            // the Archer's chair. First day: a strap with a buckle, two iron hooks over the shoulder, a beam, and the floor his feet stand on, clear of the arm
            new Box("SEAT", 1, On.BODY, Stuff.LEATHER, 72, 0, -8.6F, -9, -6, 2, 12, 11, 0.3F),
            new Box("SEAT", 1, On.BODY, Stuff.IRON, 24, 83, -9.1F, -3, -7, 3, 3, 1, 0),
            new Box("SEAT", 1, On.BODY, Stuff.IRON, 18, 80, -8.6F, -11, -6.9F, 2, 4, 1, 0.1F),
            new Box("SEAT", 1, On.BODY, Stuff.IRON, 18, 80, -8.6F, -11, 5.2F, 2, 4, 1, 0.1F),
            new Box("SEAT", 1, On.BODY, Stuff.DARK_WOOD, 50, 74, -9, -11, -5, 3, 2, 10, 0),
            new Box("SEAT", 1, On.BODY, Stuff.DARK_WOOD, 0, 64, -18, -12, -8, 11, 1, 14, 0),
            new Box("SEAT", 1, On.BODY, Stuff.IRON, 24, 80, -18, -12, -8, 2, 1, 2, 0.12F),
            new Box("SEAT", 1, On.BODY, Stuff.IRON, 24, 80, -9, -12, -8, 2, 1, 2, 0.12F),
            // second day: the box he sits on and the frame of the back
            new Box("SEAT", 2, On.BODY, Stuff.WOOD, 50, 64, -16.5F, -15, -3, 8, 3, 7, 0),
            new Box("SEAT", 2, On.BODY, Stuff.DARK_WOOD, 112, 64, -17.5F, -22, 5, 1, 10, 1, 0),
            new Box("SEAT", 2, On.BODY, Stuff.DARK_WOOD, 112, 64, -8.5F, -22, 5, 1, 10, 1, 0),
            new Box("SEAT", 2, On.BODY, Stuff.DARK_WOOD, 80, 73, -16.5F, -22, 5, 8, 2, 1, 0),
            // third day: cushion, leather back, armrests, iron caps, and a quiver behind him
            new Box("SEAT", 3, On.BODY, Stuff.LEATHER, 80, 64, -16.5F, -16, -3.3F, 8, 1, 8, 0.15F),
            new Box("SEAT", 3, On.BODY, Stuff.LEATHER, 80, 82, -16.5F, -17.9F, 2.7F, 8, 2, 2, 0),
            new Box("SEAT", 3, On.BODY, Stuff.LEATHER, 80, 76, -16.5F, -20, 5, 8, 4, 1, 0.1F),
            new Box("SEAT", 3, On.BODY, Stuff.DARK_WOOD, 98, 73, -18.5F, -21, 0, 2, 1, 5, 0),
            new Box("SEAT", 3, On.BODY, Stuff.DARK_WOOD, 98, 73, -8.5F, -21, 0, 2, 1, 5, 0),
            new Box("SEAT", 3, On.BODY, Stuff.DARK_WOOD, 116, 64, -17.9F, -20, 1, 1, 8, 1, 0),
            new Box("SEAT", 3, On.BODY, Stuff.DARK_WOOD, 116, 64, -8.1F, -20, 1, 1, 8, 1, 0),
            new Box("SEAT", 3, On.BODY, Stuff.IRON, 36, 83, -17.5F, -22.9F, 5, 1, 1, 1, 0.25F),
            new Box("SEAT", 3, On.BODY, Stuff.IRON, 36, 83, -8.5F, -22.9F, 5, 1, 1, 1, 0.25F),
            new Box("SEAT", 3, On.BODY, Stuff.LEATHER, 0, 80, -15.5F, -21, 6.1F, 3, 7, 3, 0),
            new Box("SEAT", 3, On.BODY, Stuff.FEATHER, 12, 80, -15.3F, -24, 6.4F, 1, 3, 1, 0),
            new Box("SEAT", 3, On.BODY, Stuff.FEATHER, 12, 80, -13.8F, -23.5F, 7, 1, 3, 1, 0),
            new Box("SEAT", 3, On.BODY, Stuff.FEATHER, 12, 80, -14.9F, -23.2F, 7.9F, 1, 3, 1, 0),
            // an iron rail down the outside of each leg with a joint at the knee, straps that hold it, a stone in the joint, a plate over the foot
            new Box("STRIDERS", 1, On.RIGHT_LEG, Stuff.LEATHER, 96, 16, -7.5F, 10, -3, 6, 2, 5, 0.3F),
            new Box("STRIDERS", 1, On.LEFT_LEG, Stuff.LEATHER, 96, 16, 1.5F, 10, -3, 6, 2, 5, 0.3F),
            new Box("STRIDERS", 1, On.RIGHT_LEG, Stuff.IRON, 56, 28, -8.9F, 8.5F, -2, 1, 7, 3, 0),
            new Box("STRIDERS", 1, On.LEFT_LEG, Stuff.IRON, 56, 28, 7.9F, 8.5F, -2, 1, 7, 3, 0),
            new Box("STRIDERS", 2, On.RIGHT_SHIN, Stuff.LEATHER, 96, 16, -7.5F, 18.5F, -3, 6, 2, 5, 0.3F),
            new Box("STRIDERS", 2, On.LEFT_SHIN, Stuff.LEATHER, 96, 16, 1.5F, 18.5F, -3, 6, 2, 5, 0.3F),
            new Box("STRIDERS", 2, On.RIGHT_SHIN, Stuff.IRON, 56, 28, -8.9F, 16.5F, -2, 1, 7, 3, 0),
            new Box("STRIDERS", 2, On.LEFT_SHIN, Stuff.IRON, 56, 28, 7.9F, 16.5F, -2, 1, 7, 3, 0),
            new Box("STRIDERS", 2, On.RIGHT_SHIN, Stuff.IRON, 68, 28, -7.5F, 21.5F, -4, 6, 2, 1, 0.2F),
            new Box("STRIDERS", 2, On.LEFT_SHIN, Stuff.IRON, 68, 28, 1.5F, 21.5F, -4, 6, 2, 1, 0.2F),
            new Box("STRIDERS", 3, On.RIGHT_LEG, Stuff.IRON, 84, 28, -9.6F, 14, -2.5F, 1, 4, 4, 0),
            new Box("STRIDERS", 3, On.LEFT_LEG, Stuff.IRON, 84, 28, 8.6F, 14, -2.5F, 1, 4, 4, 0),
            new Box("STRIDERS", 3, On.RIGHT_LEG, Stuff.LAPIS, 96, 28, -10, 15, -1.5F, 1, 2, 2, 0),
            new Box("STRIDERS", 3, On.LEFT_LEG, Stuff.LAPIS, 96, 28, 9, 15, -1.5F, 1, 2, 2, 0),
            new Box("STRIDERS", 3, On.RIGHT_LEG, Stuff.IRON, 104, 28, -6.5F, 12.8F, -3.9F, 4, 3, 1, 0),
            new Box("STRIDERS", 3, On.LEFT_LEG, Stuff.IRON, 104, 28, 2.5F, 12.8F, -3.9F, 4, 3, 1, 0),
            new Box("STRIDERS", 3, On.RIGHT_LEG, Stuff.LAPIS, 116, 28, -5.5F, 13.3F, -4.3F, 2, 2, 1, 0),
            new Box("STRIDERS", 3, On.LEFT_LEG, Stuff.LAPIS, 116, 28, 3.5F, 13.3F, -4.3F, 2, 2, 1, 0),
            // a Colossus: an iron belt over the waist, a band round each upper arm, and a buckle with a stone in it
            new Box("COLOSSUS", 1, On.HIPS, Stuff.IRON, 44, 40, -4.5F, 2.7F, -3, 9, 2, 6, 0.8F),
            new Box("COLOSSUS", 2, On.RIGHT_ARM, Stuff.IRON, 76, 40, -13, -2.5F, -3, 4, 3, 6, 0.6F),
            new Box("COLOSSUS", 2, On.LEFT_ARM, Stuff.IRON, 76, 40, 9, -2.5F, -3, 4, 3, 6, 0.6F),
            new Box("COLOSSUS", 3, On.HIPS, Stuff.IRON, 98, 40, -2, 3, -5, 4, 4, 1, 0.3F),
            new Box("COLOSSUS", 3, On.HIPS, Stuff.LAPIS, 114, 40, -1, 4, -5.8F, 2, 2, 1, 0),
            // moss over its back and what grows in it (GolemPartsLayer)
            new Box("GARDEN", 1, On.BODY, Stuff.MOSS, 0, 40, -8, -9, 5, 16, 9, 1, 0),
            new Box("GARDEN", 2, On.BODY, Stuff.MOSS, 0, 52, -8, -10, 2.8F, 16, 1, 3, 0),
    };

    /**
     * What the old golem from the ground wears ({@code AncientGolem}): moss and vines. {@code of} is the upgrade that takes its place, "" for none;
     * {@code from} 0 stays for good, 1 and 2 are the thick lumps that fall off while it wakes for the first time ({@link #FALLS}).
     */
    public static final Box[] OLD = {
            new Box("SEAT", 0, On.RIGHT_ARM, Stuff.MOSS_CAP, 0, 92, -13, -9.5F, -3, 4, 5, 6, 0.8F),
            new Box("", 0, On.HEAD, Stuff.MOSS_CAP, 20, 92, -0.4F, -19.2F, -4.4F, 4, 4, 5, 0.45F),
            new Box("SHIELD", 0, On.LEFT_FOREARM, Stuff.VINE, 40, 92, 12.4F, 4, -2, 1, 8, 5, 0),
            new Box("", 0, On.BODY, Stuff.VINE, 54, 92, 2.5F, -9.2F, -6.4F, 5, 9, 1, 0),
            new Box("GARDEN", 0, On.BODY, Stuff.VINE, 68, 92, -7.5F, -9.2F, 4.4F, 6, 11, 1, 0),
            new Box("", 1, On.HEAD, Stuff.MOSS_CAP, 0, 106, -4, -19, -7.5F, 8, 5, 8, 0.8F),
            new Box("", 1, On.LEFT_ARM, Stuff.MOSS_CAP, 34, 106, 9, -9.5F, -3, 4, 7, 6, 1.1F),
            new Box("", 2, On.BODY, Stuff.MOSS_CAP, 56, 106, -9, -9, -7, 13, 8, 2, 0.3F),
            new Box("", 2, On.RIGHT_FOREARM, Stuff.MOSS_CAP, 34, 106, -13, 5, -3, 4, 7, 6, 0.7F),
    };

    /** When those lumps come off, ticks into its first waking. */
    public static final int[] FALLS = {0, 34, 66};

    /** What grows on its back: a block of Minecraft's, from which day, where its foot is, how far it leans back, degrees, and its size. */
    public record Plant(String block, int from, float x, float y, float z, float lean, float size) {}

    public static final Plant[] PLANTS = {
            new Plant("poppy", 2, 5.5F, -10, 4.4F, 12, 0.5F), new Plant("dandelion", 2, -5, -10, 4.2F, 8, 0.45F),
            new Plant("cornflower", 3, 0.5F, -10, 4.6F, 18, 0.45F), new Plant("azure_bluet", 3, -4.6F, -3.5F, 5.8F, 62, 0.45F),
            new Plant("oxeye_daisy", 3, 4.4F, -4.5F, 5.8F, 62, 0.42F), new Plant("dandelion", 3, 0.2F, -1.2F, 5.8F, 66, 0.4F),
    };

    /** Where he sits: the top of the cushion under the middle of his hips. */
    public static final float SEAT_X = -12.5F, SEAT_TOP = -16, SEAT_MIDDLE = 0.5F;

    /** Minecraft's own shield before the board: its size, the face of the board, and its middle. The plate stands 1 px off its own middle. */
    public static final float SHIELD_SIZE = 1.1F, SHIELD_X = 13.35F, SHIELD_Y = 9.4F;

    private GolemParts() {}
}
