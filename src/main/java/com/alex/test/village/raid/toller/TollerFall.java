package com.alex.test.village.raid.toller;

/**
 * The Falling Bell: he throws the bell up on its chain, its shadow grows for two seconds where somebody stood, it comes down there
 * and sticks for three, open to a blow. Where the bell is follows from the clip and that spot; both sides ask the same sums here.
 * No Minecraft in here, so it is tested.
 */
public final class TollerFall {

    /** Eight beats: a whole round's walk. */
    static final int BEATS = 8;
    /** It leaves his hand; its aim stands (one second before it falls); it hits the ground; he tears it out again. */
    public static final int THROWN = 18, AIMED = 25, FALLS = 45, OUT = 105;
    /** The shadow is seen from here on. */
    public static final int SHADOW = 5;
    /** From here on it drops, out of so many blocks. */
    static final double DROPS = 34, HIGH = 14;
    /** It is with him again so many ticks after he tore it out, or after the blow that sent it round him. */
    static final double BACK = 11, STRUCK_BACK = 9;
    /** Whom it meets, and half hearts at normal difficulty. */
    public static final double WIDE = 4;
    static final float HURTS = 7;
    static final double PUSH = 0.8, LIFT = 0.4;
    /** How near and how far (blocks) from him it may come down, and how much higher or lower. */
    static final double NEAREST = 3, FARTHEST = 20, STEEPEST = 6;
    /** One round in so many is his with it. */
    static final int EVERY = 3;

    /** Stuck in the ground: three seconds, a blow in the first quarter is a perfect one. */
    static final TollerWindow WINDOW = new TollerWindow() {
        @Override
        public int opens() {
            return FALLS;
        }

        @Override
        public double perfectUntil() {
            return FALLS + (OUT - FALLS) / 4.0;
        }

        @Override
        public int closes() {
            return OUT;
        }
    };

    private TollerFall() {}

    private static double ease(double part) {
        double p = Math.max(0, Math.min(1, part));
        return p * p * (3 - 2 * p);
    }

    /** How much the bell is at the spot (1) and not where his own move has it (0). */
    static double share(TollerClip clip, double time) {
        if (clip == TollerClip.CHAIN_FALL) return time < DROPS ? ease((time - THROWN) / (DROPS - THROWN)) : 1 - ease((time - OUT) / BACK);
        return clip.isStruck() && clip.act() == TollerAct.TWO && !clip.isTear() ? 1 - ease(time / STRUCK_BACK) : 0;
    }

    /** How high over the spot it is while it belongs there. */
    static double height(TollerClip clip, double time) {
        if (clip != TollerClip.CHAIN_FALL) return 1.6 * Math.sin(Math.PI * Math.max(0, Math.min(1, time / STRUCK_BACK)));
        if (time < DROPS) return HIGH;
        if (time < FALLS) {
            double part = (time - DROPS) / (FALLS - DROPS);
            return HIGH * (1 - part * part);
        }
        return time <= OUT ? 0 : 2.2 * Math.sin(Math.PI * Math.min(1, (time - OUT) / BACK));
    }

    /** Where the bell is: {@code own}: where his move alone has it, {@code spot}: where it falls (blocks, the world's). */
    static double[] place(TollerClip clip, double time, double[] own, double[] spot) {
        double share = share(clip, time);
        if (share <= 0) return own;
        // Thrown, it goes up faster than it goes over there.
        double up = clip == TollerClip.CHAIN_FALL && time < DROPS ? 1 - (1 - share) * (1 - share) : share;
        double high = spot[1] + height(clip, time);
        return new double[] {own[0] + (spot[0] - own[0]) * share, own[1] + (high - own[1]) * up, own[2] + (spot[2] - own[2]) * share};
    }

    /** How dark the shadow is and how wide (blocks) its core: 0 to 1, growing until it falls. */
    public static double dark(double time) {
        if (time < SHADOW || time >= FALLS) return 0;
        double part = (time - SHADOW) / (FALLS - SHADOW);
        return 0.25 + 0.75 * part * part;
    }

    /** {@code far}: from the middle of the bell to the near side of them (blocks), {@code up}: how much higher their feet are. */
    static boolean meets(double far, double up) {
        return far <= WIDE && up > -2.5 && up < 2.5;
    }

    /** Whether the so-and-so-many-th round of act two (from 1) is one with it. */
    static boolean isDue(int round) {
        return round > 0 && round % EVERY == 0;
    }
}
