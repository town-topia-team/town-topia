package com.alex.test.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link LimbStrips}: never fewer strips than the eye needs, never more than before. */
class LimbStripsTest {

    /** The bend worked out anew, 4800 steps fine; a point of the skin {@code side} model pixels off the middle, at {@code u} of the bend. */
    private static final int FINE = 4800;
    private static double angle;
    private static final double[] X = new double[FINE + 1], Y = new double[FINE + 1];

    private static double turned(double u) {
        return angle * u * u * u * (u * (6 * u - 15) + 10);
    }

    private static void bend(double radians) {
        angle = radians;
        double step = 2 * Math.max(1, 1.2 * radians) / FINE;
        for (int i = 1; i <= FINE; i++) {
            double middle = turned((i - 0.5) / FINE);
            X[i] = X[i - 1] + Math.sin(middle) * step;
            Y[i] = Y[i - 1] - Math.cos(middle) * step;
        }
    }

    private static double[] skin(double u, double side) {
        int i = (int) Math.round(u * FINE);
        return new double[]{X[i] + side * Math.cos(turned(u)), Y[i] + side * Math.sin(turned(u))};
    }

    /** How far the skin on the side of a limb in {@code n} strips per half is from where it belongs, at worst. */
    private static double slide(int n) {
        double worst = 0;
        for (int strip = 0; strip < 2 * n; strip++) {
            double from = strip / (2.0 * n), to = (strip + 1) / (2.0 * n);
            double[] a = skin(from, -2), b = skin(from, 2), c = skin(to, 2), d = skin(to, -2);
            for (int i = 0; i <= 12; i++)
                for (int j = 0; j <= 8; j++) {
                    double s = i / 12.0, w = j / 8.0;
                    double[] is = skin(from + (to - from) * s, 4 * w - 2);
                    double[] at = new double[2];
                    for (int k = 0; k < 2; k++)
                        at[k] = w >= s ? a[k] + w * (b[k] - a[k]) + s * (c[k] - b[k]) : a[k] + s * (d[k] - a[k]) + w * (c[k] - d[k]);
                    worst = Math.max(worst, Math.hypot(at[0] - is[0], at[1] - is[1]));
                }
        }
        return worst;
    }

    @Test
    void theSkinStaysWithinHalfAPixelOfWhereItBelongs() {
        for (int degrees = 4; degrees <= 176; degrees += 4) {
            bend(Math.toRadians(degrees));
            double[] slide = new double[LimbStrips.MOST];
            for (int n = 1; n < slide.length; n++) slide[n] = slide(n);
            for (float pixels : new float[]{0.3f, 1f, 2f, 4f, 7f, 12f, 24f, 60f}) {
                int n = LimbStrips.needed((float) Math.toRadians(degrees), 2f, pixels, LimbStrips.MOST);
                if (n < LimbStrips.MOST) assertTrue(slide[n] * pixels <= LimbStrips.SKIN_PX * 1.1,
                        degrees + " degrees at " + pixels + " pixels in " + n + " strips: " + slide[n] * pixels);
            }
        }
    }

    @Test
    void shadingStaysWithinItsStep() {
        for (int degrees = 2; degrees <= 180; degrees += 2)
            for (float pixels : new float[]{0.3f, 1f, 1.9f, 2f, 4f, 10f, 24f, 60f}) {
                float bend = (float) Math.toRadians(degrees);
                int n = LimbStrips.needed(bend, 2f, pixels, LimbStrips.MOST);
                if (n == LimbStrips.MOST) continue;                 // as many as there ever were

                double step = 1.875 * bend / 2 / n;
                assertTrue(step <= (pixels < LimbStrips.FAR_PX ? LimbStrips.SHADE_FAR : LimbStrips.SHADE) + 1e-6);
            }
    }

    @Test
    void neverMoreThanAskedAndNeverNone() {
        for (int most : new int[]{3, 6, 12})
            for (int degrees = 0; degrees <= 400; degrees += 5)
                for (float pixels : new float[]{0f, 0.1f, 3f, 500f, Float.NaN, Float.POSITIVE_INFINITY}) {
                    int n = LimbStrips.needed((float) Math.toRadians(degrees), 2f, pixels, most);
                    assertTrue(n >= 1 && n <= most, degrees + " degrees, " + pixels + " pixels, at most " + most + ": " + n);
                }
    }

    @Test
    void aPortraitAndAStrangeBendKeepEveryStrip() {
        assertEquals(12, LimbStrips.needed(0.3f, 2f, 0f, 12));
        assertEquals(12, LimbStrips.needed(Float.NaN, 2f, 4f, 12));
        assertEquals(12, LimbStrips.needed(5f, 2f, 4f, 12));
    }

    @Test
    void morePixelsOrAWiderLimbNeverMeanFewerStrips() {
        for (int degrees = 5; degrees <= 180; degrees += 5) {
            float bend = (float) Math.toRadians(degrees);
            int before = 0;
            for (float pixels = 0.25f; pixels < 100f; pixels *= 1.3f) {
                int n = LimbStrips.needed(bend, 2f, pixels, 12);
                assertTrue(n >= before);
                assertTrue(LimbStrips.needed(bend, 3f, pixels, 12) >= n);
                before = n;
            }
        }
    }
}
