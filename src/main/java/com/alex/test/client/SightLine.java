package com.alex.test.client;

/**
 * A straight line through the block grid: is anything solid in its way? Plain numbers only (no Minecraft
 * classes), for {@link BehindBlocks} and its test.
 */
final class SightLine {

    /** Whether the block at these coordinates fills its whole cell and cannot be seen through. */
    @FunctionalInterface
    interface Solid {
        boolean at(int x, int y, int z);
    }

    /** Blocks looked at since the caller last set it to 0. */
    static int steps;

    private SightLine() {}

    /**
     * Whether the line from a point to the eye meets no solid block. It starts at the point, not at the eye: whoever
     * is hidden mostly has the wall right beside him, so the walk ends after a few blocks. The point's own block
     * counts, the eye's does not.
     */
    static boolean free(double x, double y, double z, double eyeX, double eyeY, double eyeZ, Solid solid) {
        int bx = floor(x), by = floor(y), bz = floor(z);
        double dx = eyeX - x, dy = eyeY - y, dz = eyeZ - z;
        int left = Math.abs(floor(eyeX) - bx) + Math.abs(floor(eyeY) - by) + Math.abs(floor(eyeZ) - bz);
        int stepX = dx > 0 ? 1 : -1, stepY = dy > 0 ? 1 : -1, stepZ = dz > 0 ? 1 : -1;
        // How far along the line (0 = the point, 1 = the eye) the next block border lies, and how far apart they are.
        double perX = dx == 0 ? Double.POSITIVE_INFINITY : 1 / Math.abs(dx);
        double perY = dy == 0 ? Double.POSITIVE_INFINITY : 1 / Math.abs(dy);
        double perZ = dz == 0 ? Double.POSITIVE_INFINITY : 1 / Math.abs(dz);
        double nextX = dx == 0 ? Double.POSITIVE_INFINITY : (dx > 0 ? bx + 1 - x : x - bx) * perX;
        double nextY = dy == 0 ? Double.POSITIVE_INFINITY : (dy > 0 ? by + 1 - y : y - by) * perY;
        double nextZ = dz == 0 ? Double.POSITIVE_INFINITY : (dz > 0 ? bz + 1 - z : z - bz) * perZ;
        for (; left > 0; left--) {
            steps++;
            if (solid.at(bx, by, bz)) return false;
            if (nextX <= nextY && nextX <= nextZ) {
                bx += stepX;
                nextX += perX;
            } else if (nextY <= nextZ) {
                by += stepY;
                nextY += perY;
            } else {
                bz += stepZ;
                nextZ += perZ;
            }
        }
        return true;
    }

    static int floor(double v) {
        int i = (int) v;
        return v < i ? i - 1 : i;
    }
}
