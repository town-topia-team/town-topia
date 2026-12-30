package com.alex.test.client;

/**
 * The picture of one of His Dead, out of Minecraft's own villager pictures laid over each other: hardly any colour left, all of it pale,
 * and thinner towards the feet. No Minecraft classes here, so the picture tool uses the very same sums. Pixels are 0xAARRGGBB, row by row.
 */
final class HisDeadTint {

    /** A villager picture is this many units wide and high; a finer one has several pixels to a unit. */
    static final int GRID = 64;
    /** How much is left of a colour, and how far all goes towards the pale grey. */
    private static final float COLOUR = 0.36F, PALE = 0.5F;
    private static final int GREY = 0xCBDADF;
    /** Where the eyes are; the outer ones become the hollow, the inner ones what looks out of it. */
    private static final int[] HOLLOWS = {9, 14}, PUPILS = {10, 13};
    private static final int EYES = 14, HOLLOW = 0x33393D, PUPIL = 0xEEF6F2;
    /** From so high up (pixels over the ground) they are as thick as anywhere, and at the ground so much is left. */
    private static final float THICK = 13, FEET = 0.2F;

    private HisDeadTint() {}

    static boolean fits(int width, int height) {
        return width == height && width >= GRID && width % GRID == 0;
    }

    /** {@code layers}: skin, clothes, the job's things; {@code widths}: of each. {@code hat}: the job's hat takes the place of what the clothes have on the head. */
    static int[] made(int[][] layers, int[] widths, int width, boolean hat) {
        int[] out = new int[width * width];
        for (int y = 0; y < width; y++) for (int x = 0; x < width; x++) {
            int ux = x * GRID / width, uy = y * GRID / width, p = 0;
            for (int l = 0; l < layers.length; l++) {
                if (layers[l] == null || l == 1 && hat && isHead(ux, uy)) continue;
                int over = layers[l][y * widths[l] / width * widths[l] + x * widths[l] / width];
                if (over >>> 24 >= 26) p = 0xFF000000 | over;
            }
            if (p == 0) continue;
            p = pale(p);
            if (uy == EYES) for (int i = 0; i < 2; i++) {
                if (ux == HOLLOWS[i]) p = 0xFF000000 | HOLLOW;
                if (ux == PUPILS[i]) p = 0xFF000000 | PUPIL;
            }
            out[y * width + x] = Math.round(255 * thick(high(ux, uy))) << 24 | p & 0xFFFFFF;
        }
        return out;
    }

    private static boolean isHead(int x, int y) {
        return y < 18 || x >= 30 && y >= 47;
    }

    static int pale(int p) {
        int r = p >> 16 & 255, g = p >> 8 & 255, b = p & 255;
        float light = 0.299F * r + 0.587F * g + 0.114F * b;
        return p & 0xFF000000 | paler(r, light, GREY >> 16 & 255) << 16 | paler(g, light, GREY >> 8 & 255) << 8 | paler(b, light, GREY & 255);
    }

    private static int paler(int c, float light, int grey) {
        float dull = light + (c - light) * COLOUR;
        return Math.round(dull + (grey - dull) * PALE);
    }

    /** How high over the ground that part of the picture is on the body (pixels): only legs and robe come near it. */
    private static float high(int x, int y) {
        if (x < 16 && y >= 26 && y < 38) return 37.5F - y;
        if (x < 28 && y >= 44) return 67.5F - y;
        return THICK;
    }

    private static float thick(float high) {
        float s = Math.min(1, high / THICK);
        return FEET + (1 - FEET) * s * s * (3 - 2 * s);
    }
}
