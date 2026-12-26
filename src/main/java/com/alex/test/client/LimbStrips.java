package com.alex.test.client;

/**
 * How many strips the bend of an arm or leg needs before nobody can see them (12-25, docs/features/performance/
 * 2026-12-25-cheaper-themes-and-limbs.plan.md, step 3). Before, a limb near by was cut into 24 strips across the bend
 * whether it bent by 5 degrees or by 130. Here the fewest are taken whose straight edges stay within
 * {@link #EDGE_PX} screen pixels of the true curve, whose skin stays within {@link #SKIN_PX} of where it belongs, and
 * whose shading turns by at most {@link #SHADE} from one strip to the next. No Minecraft classes: the unit test works
 * the curve out on its own.
 */
final class LimbStrips {

    /** Farthest a drawn edge may be from the true curve, in screen pixels. */
    static final float EDGE_PX = 0.25f;
    /**
     * Farthest a point of the skin may be drawn from where it belongs, in screen pixels. The outline alone is not enough:
     * a strip's side is a trapezoid drawn as two triangles, and the skin on it kinks where they meet.
     */
    static final float SKIN_PX = 0.5f;
    /** Most a strip may turn, in radians (15 degrees): light is worked out per corner and blended between them. */
    static final float SHADE = (float) Math.toRadians(15);
    /** ... and on a limb so small that a strip is a pixel or two tall (30 degrees). */
    static final float SHADE_FAR = (float) Math.toRadians(30);
    /** Screen pixels per model pixel under which {@link #SHADE_FAR} does (a limb 24 pixels tall). */
    static final float FAR_PX = 2f;

    /** Most strips per half there are: as many as every bend had before; taken without judging them. */
    static final int MOST = 12;
    /** How far to the side of the limb's middle the edges run that are judged, in model pixels: a 4 pixel limb's corner. */
    private static final double SIDE = 2 * Math.sqrt(2);
    private static final int STEP_DEGREES = 5;
    /** Small steps per strip when the true curve is walked. */
    private static final int STEPS = 6;
    /**
     * Per bend (rounded up to 5 degrees) and strips per half: how far off the curve the edges of that bend or any gentler
     * one are, in model pixels (a gentler bend can be the harder one: around 40 degrees its inside is the tightest).
     */
    private static final float[][] OFF = new float[180 / STEP_DEGREES + 1][MOST + 1];
    /** The same for the skin ({@link #slide}). */
    private static final float[][] SLIDE = new float[OFF.length][MOST + 1];

    static {
        for (int a = 1; a < OFF.length; a++)
            for (int n = 1; n < MOST; n++) {
                OFF[a][n] = OFF[a - 1][n];
                SLIDE[a][n] = SLIDE[a - 1][n];
                for (int degrees = (a - 1) * STEP_DEGREES + 1; degrees <= a * STEP_DEGREES; degrees++) {
                    Curve curve = new Curve(Math.toRadians(degrees), n);
                    OFF[a][n] = Math.max(OFF[a][n], (float) curve.off());
                    SLIDE[a][n] = Math.max(SLIDE[a][n], (float) curve.slide());
                }
            }
    }

    /** Works the table out now (some 30 ms, once), while the game loads and not at the first villager seen. */
    static void prepare() {}

    private LimbStrips() {}

    /**
     * Strips per half for a limb bent by {@code angle} radians, at most {@code most}.
     *
     * @param halfWidth half the limb's width, in model pixels
     * @param pixels    screen pixels per model pixel where the limb is nearest; 0: not known, {@code most}
     */
    static int needed(float angle, float halfWidth, float pixels, int most) {
        double bend = Math.abs(angle);
        if (!(pixels > 0f) || !(bend <= Math.PI)) return most;
        int row = Math.min(OFF.length - 1, (int) Math.ceil(Math.toDegrees(bend) / STEP_DEGREES));
        float[] off = OFF[row], slide = SLIDE[row];
        float size = pixels * Math.max(1f, halfWidth / 2f), allowed = EDGE_PX / size, slip = SKIN_PX / size;
        // The middle of the bend turns fastest: 30 / 16 of the average (Sweep.bendFraction).
        double turn = 1.875 * bend / 2, shade = pixels < FAR_PX ? SHADE_FAR : SHADE;
        for (int n = 1; n < most; n++)
            if (n < MOST && off[n] <= allowed && slide[n] <= slip && turn / n <= shade) return n;
        return most;
    }

    /** A limb 4 model pixels wide, bent by an angle: the bend of {@code BentLimb.Sweep}, walked in small steps, and {@code n} strips per half on it. */
    private static final class Curve {
        private final int strips;
        private final double[] x, y, cos, sin;

        Curve(double angle, int n) {
            strips = 2 * n;
            int points = strips * STEPS;
            double step = 2 * Math.max(1, 2 * angle * 0.5 * 1.2) / points;
            x = new double[points + 1];
            y = new double[points + 1];
            cos = new double[points + 1];
            sin = new double[points + 1];
            cos[0] = 1;
            for (int i = 1; i <= points; i++) {
                double middle = angle * eased((i - 0.5) / points), turned = angle * eased((double) i / points);
                x[i] = x[i - 1] + Math.sin(middle) * step;
                y[i] = y[i - 1] - Math.cos(middle) * step;
                cos[i] = Math.cos(turned);
                sin[i] = Math.sin(turned);
            }
        }

        private double x(int i, double out) {
            return x[i] + out * cos[i];
        }

        private double y(int i, double out) {
            return y[i] + out * sin[i];
        }

        /** How far the straight edges lie from the true curve at worst, in model pixels. */
        double off() {
            double worst = 0;
            for (double out = -SIDE; out <= SIDE; out += 2 * SIDE)
                for (int strip = 0; strip < strips; strip++) {
                    int p = strip * STEPS, q = p + STEPS;
                    double x0 = x(p, out), y0 = y(p, out), dx = x(q, out) - x0, dy = y(q, out) - y0;
                    double long2 = dx * dx + dy * dy;
                    for (int i = p + 1; i < q; i++) {
                        double ex = x(i, out) - x0, ey = y(i, out) - y0;
                        double t = long2 < 1e-18 ? 0 : Math.max(0, Math.min(1, (ex * dx + ey * dy) / long2));
                        double fx = ex - t * dx, fy = ey - t * dy;
                        worst = Math.max(worst, fx * fx + fy * fy);
                    }
                }
            return Math.sqrt(worst);
        }

        /**
         * How far a point of the skin on the side of the limb is drawn from where it belongs at worst, in model pixels,
         * whichever way the strip's four corners are cut into two triangles.
         */
        double slide() {
            double worst = 0;
            for (int strip = 0; strip < strips; strip++) {
                int p = strip * STEPS, q = p + STEPS;
                double ax = x(p, -2), ay = y(p, -2), bx = x(p, 2), by = y(p, 2), cx = x(q, 2), cy = y(q, 2), dx = x(q, -2), dy = y(q, -2);
                for (int i = p; i <= q; i++) {
                    double s = (double) (i - p) / STEPS;
                    for (int j = 0; j <= 4; j++) {
                        double w = j / 4.0, tx = x(i, 4 * w - 2), ty = y(i, 4 * w - 2);
                        // a to c is the cut, then b to d
                        double ex = w >= s ? ax + w * (bx - ax) + s * (cx - bx) : ax + s * (dx - ax) + w * (cx - dx);
                        double ey = w >= s ? ay + w * (by - ay) + s * (cy - by) : ay + s * (dy - ay) + w * (cy - dy);
                        double fx = w + s <= 1 ? ax + w * (bx - ax) + s * (dx - ax) : cx + (1 - w) * (dx - cx) + (1 - s) * (bx - cx);
                        double fy = w + s <= 1 ? ay + w * (by - ay) + s * (dy - ay) : cy + (1 - w) * (dy - cy) + (1 - s) * (by - cy);
                        worst = Math.max(worst, Math.max((ex - tx) * (ex - tx) + (ey - ty) * (ey - ty), (fx - tx) * (fx - tx) + (fy - ty) * (fy - ty)));
                    }
                }
            }
            return Math.sqrt(worst);
        }
    }

    private static double eased(double u) {
        return u <= 0 ? 0 : u >= 1 ? 1 : u * u * u * (u * (6 * u - 15) + 10);
    }
}
