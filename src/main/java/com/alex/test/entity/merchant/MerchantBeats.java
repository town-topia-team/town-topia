package com.alex.test.entity.merchant;

import java.util.List;
import java.util.SplittableRandom;

/** When a walking merchant plays a rare beat: every 20-40 s of walking, standing time not counted. */
public final class MerchantBeats {

    /** Walking ticks between beats: 20 to 40 seconds. */
    static final int MIN_DELAY = 400, MAX_DELAY = 800;

    private final SplittableRandom random;
    private int left;

    public MerchantBeats(long seed) {
        random = new SplittableRandom(seed);
        left = draw();
    }

    private int draw() {
        return random.nextInt(MIN_DELAY, MAX_DELAY + 1);
    }

    /** Call once a tick; true on the tick a beat is due (then the next delay starts). */
    public boolean tickWalking(boolean walking) {
        if (!walking) return false;
        if (--left > 0) return false;
        left = draw();
        return true;
    }

    /** One of the beats, at random. */
    public String pick(List<String> beats) {
        return beats.get(random.nextInt(beats.size()));
    }
}
