package com.alex.test.client;

import java.util.Arrays;

/**
 * The colours of a Cursed villager's skin and of a cured one's hair, worked out from the villager's own picture (no
 * Minecraft classes here, so a test and the picture tool use the very same sums). Pixels are 0xAARRGGBB, row by row.
 *
 * <p>No picture says which of its pixels are skin, but every villager picture has the same body parts at the same places
 * (all rigs share base_villager's), each person's skin is a handful of flat shades, and the nose is always bare. So the
 * nose and the face give the person's shades, and a pixel elsewhere on the body is skin when it is one of those. Hats,
 * tools and other loose pieces are painted outside the body parts and are never touched.
 */
final class CursedTint {

    /** Every villager picture is this many units wide and high; a finer picture has several pixels to a unit. */
    static final int GRID = 64;

    /** Minecraft's own zombie villager, darkest first. */
    private static final int[] GREENS = {0x202B18, 0x2A3921, 0x313D25, 0x384D23, 0x3F5828, 0x4E682D, 0x557335, 0x5F7F37,
            0x668A3F, 0x6C9243, 0x77A047, 0x88AA5B};
    /** How bright the green is next to the skin it takes the place of, as the zombie villager is next to the villager. */
    private static final float DULL = 0.8f;
    /** How dark a shadow on the skin can be next to its main shade; darker is hair, leather or a nostril. */
    private static final float DARKEST = 0.6f;
    /** The hollows round the eyes, and what is left of the white of the eye. */
    private static final int HOLLOW = 0x313D25, SOCKET = 0x202B18;
    /** The Toller's own eyes. */
    static final int PUPIL = 0xB6F58A;
    /** The cured one's streak: in dark hair, and in hair so light that white would not show. */
    private static final int[] PALE = {0xC9C3B4, 0xE6E1D3}, PALE_IN_LIGHT = {0x9DB184, 0xB3C79A};
    private static final int LIGHT_HAIR = 150;

    /** Where the body parts are painted (x, y, width, height), in units. */
    private static final int[] FACE = {16, 0, 8, 10}, TOP = {30, 0, 8, 8}, BACK = {16, 20, 8, 10};
    private static final int[] SIDE_EAST = {16, 10, 8, 10}, SIDE_WEST = {0, 24, 8, 10}, CHIN = {30, 8, 8, 8};
    private static final int[][] NOSE = {{14, 24, 2, 4}, {22, 30, 2, 4}, {28, 36, 2, 4}, {28, 40, 2, 4}, {14, 28, 2, 2}, {22, 34, 2, 2}};
    private static final int[][] SHORT_NOSE = {{50, 40, 2, 3}, {48, 40, 2, 3}, {54, 40, 2, 3}, {52, 40, 2, 3}, {50, 38, 2, 2}, {52, 38, 2, 2}};
    private static final int[] EYES = {22, 48, 6, 1}, BROW = {46, 28, 6, 1};
    private static final int[][] PUPILS = {{28, 44, 1, 1}, {28, 45, 1, 1}};
    private static final int[][] NECKLINE = {{0, 12, 8, 4}, {24, 12, 6, 4}, {8, 12, 8, 4}, {24, 24, 6, 4}, {30, 22, 8, 6}};
    private static final int[][] CHEST = {{0, 12, 8, 12}, {24, 12, 6, 12}, {8, 12, 8, 12}, {24, 24, 6, 12}};
    private static final int[][] UPPER_ARMS = {
            {24, 36, 4, 6}, {42, 18, 4, 6}, {38, 6, 4, 6}, {38, 12, 4, 6}, {38, 42, 4, 4},
            {42, 0, 4, 6}, {42, 6, 4, 6}, {42, 12, 4, 6}, {4, 46, 4, 4}};
    private static final int[][] FOREARMS = {
            {38, 18, 4, 6}, {42, 24, 4, 6}, {38, 30, 4, 6}, {38, 36, 4, 6}, {24, 42, 4, 6}, {42, 30, 4, 6}, {42, 36, 4, 6}};
    /** The undersides of the hands. */
    private static final int[][] PALMS = {{46, 0, 4, 4}, {46, 12, 4, 4}};
    private static final int[][] LEGS = {
            {0, 34, 4, 6}, {4, 34, 4, 6}, {30, 34, 4, 6}, {34, 34, 4, 6}, {0, 40, 4, 6}, {4, 40, 4, 6}, {30, 40, 4, 6}, {34, 40, 4, 6},
            {8, 36, 4, 6}, {12, 36, 4, 6}, {16, 36, 4, 6}, {20, 36, 4, 6}, {8, 42, 4, 6}, {12, 42, 4, 6}, {16, 42, 4, 6}, {20, 42, 4, 6}};

    private CursedTint() {}

    /** Whether a picture of this size is laid out as a villager's. */
    static boolean fits(int width, int height) {
        return width == height && width >= GRID && width % GRID == 0;
    }

    /** The same person Cursed: green skin, dark round the eyes, pale pupils; everything else as it was. */
    static int[] cursed(int[] pixels, int width) {
        boolean[] skin = skin(pixels, width);
        int[] out = pixels.clone();
        for (int i = 0; i < out.length; i++)
            if (skin[i]) out[i] = green(pixels[i]);
        // The lids (seen when the eyes are shut) and the row under the eyes.
        for (int x : new int[]{1, 5})
            for (int i : inside(new int[]{FACE[0] + x, FACE[1] + 6, 2, 2}, width))
                if (skin[i]) out[i] = 0xFF000000 | HOLLOW;
        // The eyes lie before the face: the white and the iris go dark, glasses and what is between the eyes stay.
        for (int x : new int[]{0, 1, 4, 5}) fill(out, width, new int[]{EYES[0] + x, EYES[1], 1, 1}, SOCKET);
        for (int[] pupil : PUPILS) fill(out, width, pupil, PUPIL);
        return out;
    }

    /** The same person cured: its own skin, and one pale streak in the hair, down through one eyebrow. */
    static int[] cured(int[] pixels, int width) {
        boolean[] skin = skin(pixels, width);
        int[] out = pixels.clone();
        streak(out, skin, width, new int[]{TOP[0] + 6, TOP[1], 1, TOP[3]});
        int hair = streak(out, skin, width, new int[]{FACE[0] + 6, FACE[1], 1, 6});
        streak(out, skin, width, new int[]{BACK[0] + 1, BACK[1], 1, BACK[3]});
        // Bald, or a hat over the hair: then the brow has to show it alone.
        boolean little = hair < 2 * width / GRID;
        streak(out, skin, width, new int[]{BROW[0] + (little ? 4 : 5), BROW[1], little ? 2 : 1, 1});
        return out;
    }

    /** Which pixels are this person's bare skin. */
    static boolean[] skin(int[] pixels, int width) {
        boolean[] skin = new boolean[pixels.length];
        int base = base(pixels, width);
        int[] shades = shades(pixels, width, base);
        for (int[][] nose : new int[][][]{NOSE, SHORT_NOSE})
            for (int[] part : nose)
                for (int i : inside(part, width)) skin[i] = seen(pixels[i]);
        for (int[] part : new int[][]{FACE, SIDE_EAST, SIDE_WEST, BACK, TOP, BROW})
            for (int i : inside(part, width)) skin[i] |= seen(pixels[i]) && flesh(pixels[i], base, shades);
        for (int[] part : new int[][]{CHIN, EYES})
            for (int i : inside(part, width)) skin[i] = seen(pixels[i]) && couldBeSkin(pixels[i]) && near(pixels[i], base, 0.35f);
        for (int i : inside(new int[]{FACE[0], FACE[1] + 6, FACE[2], 4}, width)) skin[i] |= seen(pixels[i]) && blush(pixels[i], base);
        // The mouth: lips of any red, and the dark line between them.
        for (int i : inside(new int[]{FACE[0] + 2, FACE[1] + 8, 4, 1}, width)) skin[i] |= seen(pixels[i]) && lips(pixels[i], base);
        for (int[] part : NECKLINE) mark(skin, pixels, width, part, shades, new int[0], 0f);
        belly(skin, pixels, width, shades);
        legs(skin, pixels, width, shades, base);
        arms(skin, pixels, width, shades, base);
        return skin;
    }

    /** A bare belly goes all the way round; single pixels of a skin's shade lower on the chest are cloth or a buckle. */
    private static void belly(boolean[] skin, int[] pixels, int width, int[] shades) {
        for (int y = 4; y < 12; y++) {
            int bare = 0, all = 0;
            for (int[] part : CHEST)
                for (int i : inside(new int[]{part[0], part[1] + y, part[2], 1}, width)) {
                    all++;
                    if (seen(pixels[i]) && known(pixels[i], shades)) bare++;
                }
            if (bare * 4 >= all * 3)
                for (int[] part : CHEST) mark(skin, pixels, width, new int[]{part[0], part[1] + y, part[2], 1}, shades, new int[0], 0f);
        }
    }

    /** Legs with a good deal of this person's shades on them are bare: then paler and darker ones count too. */
    private static void legs(boolean[] skin, int[] pixels, int width, int[] shades, int base) {
        int bare = 0, all = 0;
        for (int[] part : LEGS)
            for (int i : inside(part, width)) {
                all++;
                if (seen(pixels[i]) && known(pixels[i], shades)) bare++;
            }
        for (int[] part : LEGS) mark(skin, pixels, width, part, shades, new int[]{base}, bare * 12 > all ? 0.24f : 0.08f);
    }

    /** Some have arms of another brown than the face, from the sun or the forge: the undersides of the hands tell which. */
    private static void arms(boolean[] skin, int[] pixels, int width, int[] shades, int base) {
        int[] palm = palm(pixels, width, base);
        for (int[] part : PALMS) mark(skin, pixels, width, part, shades, palm, 0.14f);
        int bare = 0, seen = 0;
        for (int[] part : FOREARMS) {
            mark(skin, pixels, width, part, shades, palm, 0.14f);
            if (palm.length > 0)
                for (int i : inside(new int[]{part[0], part[1] + 5, part[2], 1}, width)) skin[i] |= seen(pixels[i]) && fingers(pixels[i], base);
            for (int i : inside(new int[]{part[0], part[1], part[2], 1}, width)) {
                seen++;
                if (skin[i]) bare++;
            }
        }
        // Above the elbow only when no sleeve begins below it.
        boolean noSleeve = bare * 2 > seen;
        for (int[] part : UPPER_ARMS) mark(skin, pixels, width, part, shades, noSleeve ? palm : new int[0], 0.14f);
        if (noSleeve) for (int[] part : FOREARMS) mark(skin, pixels, width, part, shades, new int[]{base}, 0.24f);
    }

    /** Marks what is skin in one part: this person's shades, and whatever is as near as {@code by} to one of {@code like}. */
    private static void mark(boolean[] skin, int[] pixels, int width, int[] part, int[] shades, int[] like, float by) {
        for (int i : inside(part, width)) {
            int p = pixels[i];
            if (!seen(p)) continue;
            if (known(p, shades)) skin[i] = true;
            for (int shade : like) {
                float share = light(p) / light(shade);
                if (share > 0.75f && share < 1.35f && near(p, shade, by)) skin[i] = true;
            }
        }
    }

    /** The shades of the undersides of the hands; none when they are gloved. */
    private static int[] palm(int[] pixels, int width, int base) {
        int[] found = new int[256];
        int count = 0;
        for (int[] part : PALMS)
            for (int i : inside(part, width)) {
                int p = pixels[i];
                if (seen(p) && couldBeSkin(p) && near(p, base, 0.25f) && light(p) > DARKEST * light(base)) count = add(found, count, p);
            }
        return Arrays.copyOf(found, count);
    }

    /** The shades of this person's skin: the nose's but for the nostrils, and those of the face that are like them. */
    private static int[] shades(int[] pixels, int width, int base) {
        int[] found = new int[256];
        int count = 0;
        for (int[] part : NOSE)
            for (int i : inside(part, width))
                if (seen(pixels[i]) && light(pixels[i]) > DARKEST * light(base)) count = add(found, count, pixels[i]);
        int[] nose = Arrays.copyOf(found, count);
        for (int i : inside(FACE, width))
            if (seen(pixels[i]) && flesh(pixels[i], base, nose)) count = add(found, count, pixels[i]);
        return Arrays.copyOf(found, count);
    }

    private static int add(int[] found, int count, int p) {
        for (int i = 0; i < count; i++) if (found[i] == p) return count;
        if (count == found.length) return count;
        found[count] = p;
        return count + 1;
    }

    /**
     * This person's main shade: what there is most of on the lower face that is of the nose's colour and about as light.
     * With a nose red from the cold or the bottle, what there is most of that could be skin at all.
     */
    private static int base(int[] pixels, int width) {
        int best = 0, most = 0;
        float lightest = 0f;
        for (int[] part : NOSE)
            for (int i : inside(part, width)) if (seen(pixels[i])) lightest = Math.max(lightest, light(pixels[i]));
        int[] face = inside(new int[]{FACE[0], FACE[1] + 5, FACE[2], 5}, width);
        for (int pass = 0; pass < 2 && best == 0; pass++)
            for (int i : face) {
                int p = pixels[i];
                if (!seen(p) || !couldBeSkin(p) || light(p) < 0.85f * lightest || pass == 0 && !likeNose(p, pixels, width)) continue;
                int same = 0;
                for (int j : face) if (pixels[j] == p) same++;
                if (same > most || same == most && light(p) > light(best)) {
                    most = same;
                    best = p;
                }
            }
        return best == 0 ? 0xFFBE886C : best;
    }

    private static boolean likeNose(int p, int[] pixels, int width) {
        for (int[] part : NOSE)
            for (int i : inside(part, width)) if (seen(pixels[i]) && near(p, pixels[i], 0.22f)) return true;
        return false;
    }

    private static boolean couldBeSkin(int p) {
        float rg = redToGreen(p), gb = greenToBlue(p);
        return light(p) > 55 && rg > 1.12f && rg < 2f && gb > 1f && gb < 1.85f;
    }

    /**
     * Like {@code base} in colour, and not so dark that it is hair: a shadow must be one the nose has too. Lit skin may
     * be a good deal paler in colour, but not as pale as fair or grey hair.
     */
    private static boolean flesh(int p, int base, int[] nose) {
        float share = light(p) / light(base);
        return couldBeSkin(p) && near(p, base, share < 0.98f ? 0.2f : redToGreen(p) > 1.25f ? 0.33f : 0.24f) && (share > 0.74f || share > DARKEST && known(p, nose));
    }

    /** Red cheeks. */
    private static boolean blush(int p, int base) {
        return redToGreen(p) > 1.35f && greenToBlue(p) < 1.35f && light(p) > DARKEST * light(base);
    }

    private static boolean lips(int p, int base) {
        return redToGreen(p) > 1.2f && greenToBlue(p) < 1.55f && light(p) > 0.4f * light(base);
    }

    /** The fingers of a bare hand, chapped or stained. */
    private static boolean fingers(int p, int base) {
        return redToGreen(p) > 1.35f && greenToBlue(p) < 1.7f && light(p) > 0.5f * light(base);
    }

    /** The same colour, however light or dark: red to green and green to blue in about the same shares. */
    private static boolean near(int p, int q, float by) {
        return Math.abs(redToGreen(p) - redToGreen(q)) < by && Math.abs(greenToBlue(p) - greenToBlue(q)) < by;
    }

    private static boolean known(int p, int[] shades) {
        for (int shade : shades)
            if (Math.abs(red(p) - red(shade)) <= 3 && Math.abs(green8(p) - green8(shade)) <= 3 && Math.abs(blue(p) - blue(shade)) <= 3) return true;
        return false;
    }

    /** The zombie villager's shade nearest to how bright this skin would be if dulled. */
    private static int green(int p) {
        float want = light(p) * DULL;
        int best = GREENS[0];
        for (int shade : GREENS)
            if (Math.abs(light(shade) - want) < Math.abs(light(best) - want)) best = shade;
        return p & 0xFF000000 | best;
    }

    private static void fill(int[] out, int width, int[] part, int colour) {
        for (int i : inside(part, width)) if (seen(out[i])) out[i] = 0xFF000000 | colour;
    }

    /** What of a part is hair goes pale, a shade darker every fourth row; how many pixels that were. */
    private static int streak(int[] out, boolean[] skin, int width, int[] part) {
        int count = 0;
        for (int i : inside(part, width)) {
            if (skin[i] || !seen(out[i])) continue;
            count++;
            int[] pale = light(out[i]) > LIGHT_HAIR ? PALE_IN_LIGHT : PALE;
            out[i] = 0xFF000000 | pale[(i / width * GRID / width & 3) == 3 ? 0 : 1];
        }
        return count;
    }

    /** The places in the picture of one part. */
    private static int[] inside(int[] part, int width) {
        int k = width / GRID, n = 0;
        int[] out = new int[part[2] * part[3] * k * k];
        for (int y = part[1] * k; y < (part[1] + part[3]) * k; y++)
            for (int x = part[0] * k; x < (part[0] + part[2]) * k; x++) out[n++] = y * width + x;
        return out;
    }

    private static boolean seen(int p) {
        return p >>> 24 != 0;
    }

    private static float redToGreen(int p) {
        return red(p) / (float) Math.max(1, green8(p));
    }

    private static float greenToBlue(int p) {
        return green8(p) / (float) Math.max(1, blue(p));
    }

    private static int red(int p) {
        return p >> 16 & 255;
    }

    private static int green8(int p) {
        return p >> 8 & 255;
    }

    private static int blue(int p) {
        return p & 255;
    }

    private static float light(int p) {
        return 0.299f * red(p) + 0.587f * green8(p) + 0.114f * blue(p);
    }
}
