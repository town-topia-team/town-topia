package com.alex.test.entity.merchant;

import com.alex.test.entity.merchant.stall.StallDisplayLife;

/**
 * Client side: when this client saw a merchant's stall step begin, for his sign's timing. His client starts a sign clip
 * when it sees the step, after a blend in, so his hand reaches the wall that blend plus {@link StallVisit#SIGN_TOUCH}
 * after the client saw the step begin (the server's own count runs ahead). One per merchant, noted every client tick.
 */
public final class StallSignClock {

    private StallRoutine.Phase seen = StallRoutine.Phase.NONE;
    private int since;

    /** Once a client tick, with his synced step and his tick count. */
    public void note(StallRoutine.Phase phase, int tick) {
        if (phase != seen) {
            seen = phase;
            since = tick;
        }
    }

    /** Whether his sign shows on the wall: from his hand's touch in the hang clip to its touch in the take-down clip. */
    public boolean signOnWall(StallRoutine.Phase phase, int tick) {
        int into = phase == seen ? tick - since : 0;
        return StallDisplayLife.signOnWall(phase, into, MerchantAnimator.BLEND_TICKS + StallVisit.SIGN_TOUCH);
    }
}
