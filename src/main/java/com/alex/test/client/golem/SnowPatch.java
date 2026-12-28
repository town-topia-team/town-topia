package com.alex.test.client.golem;

/** The shape of melting snow on one block, 16 x 16 pixels: ragged at the edge, smaller with every step. No Minecraft types. */
public final class SnowPatch {

    public static final int STEPS = 12, SHAPES = 8;
    private static final boolean[][][] KEPT = new boolean[SHAPES][STEPS + 1][];

    private SnowPatch() {}

    /** @param step 0 = gone, {@link #STEPS} = as fresh; the picture is x + z * 16 and must not be changed */
    public static boolean[] of(int shape, int step) {
        int kind = Math.floorMod(shape, SHAPES), left = Math.max(0, Math.min(STEPS, step));
        boolean[] kept = KEPT[kind][left];
        return kept != null ? kept : (KEPT[kind][left] = draw(kind, left));
    }

    private static boolean[] draw(int shape, int step) {
        boolean[] out = new boolean[256];
        if (step == 0) return out;
        double reach = 9.4 * Math.sqrt(step / (double) STEPS);
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            double dx = x - 7.5, dz = z - 7.5, way = Math.atan2(dz, dx);
            double ragged = Math.sin(way * 3 + shape * 1.7) * 0.9 + Math.sin(way * 7 + shape * 2.9) * 0.6 + (Math.floorMod(x * 31 + z * 17 + shape * 7, 5) - 2) * 0.22;
            // Between round and square: it should fill its block when fresh.
            double far = Math.pow(Math.pow(Math.abs(dx), 3) + Math.pow(Math.abs(dz), 3), 1 / 3.0);
            out[x + z * 16] = far + ragged < reach;
        }
        return out;
    }
}
