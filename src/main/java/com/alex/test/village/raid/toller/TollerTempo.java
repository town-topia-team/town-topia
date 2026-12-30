package com.alex.test.village.raid.toller;

/**
 * How a move that was made for one beat is played to another: which moment of its clip is due so many ticks after it began. Straight
 * between its points, tick for tick behind the last. So act one keeps a slow music's beat, and what must not get longer (the bell's
 * opening, the warning before a blow) does not. No Minecraft in here, so it is tested.
 */
final class TollerTempo {

    /** Tick for tick, as the clip was made. */
    static final TollerTempo PLAIN = new TollerTempo(0, 0);

    private final double[] real, clip;

    /** Pairs: so many ticks after it began, the clip is so far. The first is 0, 0, and both only go up. */
    TollerTempo(double... points) {
        real = new double[points.length / 2];
        clip = new double[real.length];
        for (int i = 0; i < real.length; i++) {
            real[i] = points[2 * i];
            clip[i] = points[2 * i + 1];
        }
    }

    /** How far the clip is, that long after it began. */
    double clip(double elapsed) {
        return along(real, clip, elapsed);
    }

    /** The other way round: how long after it began the clip is that far. */
    double real(double clipTime) {
        return along(clip, real, clipTime);
    }

    private static double along(double[] from, double[] to, double at) {
        int i = from.length - 1;
        while (i > 0 && at < from[i]) i--;
        if (i == from.length - 1) return to[i] + at - from[i];
        return to[i] + (at - from[i]) * ((to[i + 1] - to[i]) / (from[i + 1] - from[i]));
    }
}
