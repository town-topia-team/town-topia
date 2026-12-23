package com.alex.test.client;

/**
 * Where a reader's book, or a piece of it, is at one moment, so that it can go over from one move to the next as the same thing:
 * lying in the body's frame ({@code hand} 0), held in one fist (1), or somewhere on the way from the one to the other. The fist
 * is asked for anew every frame, for the arm moves on by itself meanwhile. {@link PropEase} keeps these for the library only.
 * No Minecraft classes, so the JUnit tests can reach it.
 */
final class BookHold {

    /** Its place in the body's frame, in blocks (on another prop: in that one's frame); of no account while {@code hand} is 1. */
    float x, y, z;
    /** The point of it the fist closes on, in its own px; of no account while {@code hand} is 0. */
    float gripX, gripY, gripZ;
    float turnX, turnY, turnZ, turnW = 1f;
    float size, hand;
    boolean left;

    /**
     * This one, just read off the new move's path, {@code through} (0 to 1) of the way from where {@code from} was: at 0 exactly
     * there, at 1 as the new move has it.
     */
    void comeFrom(BookHold from, float through) {
        float back = 1f - through;
        // What only one of the two has (a place in the body, a grip) is that one's all the way.
        if (hand >= 1f) { x = from.x; y = from.y; z = from.z; }
        else if (from.hand < 1f) { x = mix(x, from.x, back); y = mix(y, from.y, back); z = mix(z, from.z, back); }
        if (hand <= 0f) { gripX = from.gripX; gripY = from.gripY; gripZ = from.gripZ; left = from.left; }
        else if (from.hand > 0f) { gripX = mix(gripX, from.gripX, back); gripY = mix(gripY, from.gripY, back); gripZ = mix(gripZ, from.gripZ, back); }
        hand = mix(hand, from.hand, back);
        size = mix(size, from.size, back);
        turnTowards(from, back);
    }

    /** Whether it can go on as {@code next}: not out of one fist into the other. */
    boolean canBecome(BookHold next) {
        return hand <= 0f || next.hand <= 0f || left == next.left;
    }

    void set(BookHold o) {
        x = o.x; y = o.y; z = o.z;
        gripX = o.gripX; gripY = o.gripY; gripZ = o.gripZ;
        turnX = o.turnX; turnY = o.turnY; turnZ = o.turnZ; turnW = o.turnW;
        size = o.size; hand = o.hand; left = o.left;
    }

    /** Its place now (blocks, into {@code out}), drawn {@code size} big, with the middle of its fist at {@code fistX, fistY, fistZ}. */
    void place(float fistX, float fistY, float fistZ, float size, float[] out) {
        // the grip, turned as the book is: v + 2w(q x v) + 2 q x (q x v)
        float s = size / 16f, vx = gripX * s, vy = gripY * s, vz = gripZ * s;
        float cx = 2f * (turnY * vz - turnZ * vy), cy = 2f * (turnZ * vx - turnX * vz), cz = 2f * (turnX * vy - turnY * vx);
        float rx = vx + turnW * cx + turnY * cz - turnZ * cy, ry = vy + turnW * cy + turnZ * cx - turnX * cz,
                rz = vz + turnW * cz + turnX * cy - turnY * cx;
        out[0] = hand >= 1f ? fistX - rx : mix(x, fistX - rx, hand);
        out[1] = hand >= 1f ? fistY - ry : mix(y, fistY - ry, hand);
        out[2] = hand >= 1f ? fistZ - rz : mix(z, fistZ - rz, hand);
    }

    /** {@code part} of the way over to {@code from}'s turn, the short way round and evenly. */
    private void turnTowards(BookHold from, float part) {
        double dot = turnX * from.turnX + turnY * from.turnY + turnZ * from.turnZ + turnW * from.turnW, sign = dot < 0 ? -1 : 1;
        dot = Math.abs(dot);
        double a = 1 - part, b = part;
        if (dot < 0.9995) {
            double angle = Math.acos(dot), sin = Math.sin(angle);
            a = Math.sin(a * angle) / sin;
            b = Math.sin(b * angle) / sin;
        }
        b *= sign;
        double nx = a * turnX + b * from.turnX, ny = a * turnY + b * from.turnY, nz = a * turnZ + b * from.turnZ, nw = a * turnW + b * from.turnW;
        double length = Math.sqrt(nx * nx + ny * ny + nz * nz + nw * nw);
        turnX = (float) (nx / length);
        turnY = (float) (ny / length);
        turnZ = (float) (nz / length);
        turnW = (float) (nw / length);
    }

    private static float mix(float a, float b, float part) { return a + (b - a) * part; }
}
