package com.alex.test.client;

/**
 * Where on a thing the fist closes, for every frame of its clip ({@code grips} in a track of {@link CookPropTracks}), in the
 * thing's own px from its origin. For a thing that stands on a palm: as the hand tips, no one point of it stays in the fist.
 * No Minecraft classes, so the JUnit tests can reach it.
 */
record PropGrips(float[] points) {

    /** One row of x, y, z per frame; {@code frames}: how many the prop's path has. */
    static PropGrips of(float[][] rows, int frames, String prop) {
        if (rows.length != frames) throw new IllegalArgumentException(prop + " has " + rows.length + " grips, not " + frames);
        float[] points = new float[frames * 3];
        for (int i = 0; i < frames; i++) {
            if (rows[i].length != 3) throw new IllegalArgumentException(prop + " grips " + i + " has " + rows[i].length + " numbers, not 3");
            System.arraycopy(rows[i], 0, points, i * 3, 3);
        }
        return new PropGrips(points);
    }

    /** Its x, y or z ({@code axis} 0 to 2), {@code frame} frames in: straight between frames, the last one kept. */
    float at(float frame, int axis) {
        int last = points.length / 3 - 1;
        float f = Math.max(0f, Math.min(frame, last));
        int a = (int) f, b = Math.min(a + 1, last);
        return points[a * 3 + axis] + (f - a) * (points[b * 3 + axis] - points[a * 3 + axis]);
    }
}
