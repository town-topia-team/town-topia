package com.alex.test.entity.merchant;

/**
 * How long a talk with a seller keeps a merchant from closing up for the evening or setting off home. Only a talk that
 * was on when he first wanted to go counts (talks following each other without a gap are one), and never longer than
 * {@link #LIMIT_TICKS}, so nothing can keep him for good. No Minecraft here, so it is unit-tested.
 *
 * <p>The limit is part of a bigger clock: {@code TravelerLifecycleRules.LEAVE_HOLD_TICKS} after his leave time he goes
 * whatever he is at, and his goods and his sign go with him in one frame. Packing up has to fit in after the wait.
 */
public final class LeaveWait {

    /** 15 s. */
    public static final int LIMIT_TICKS = 300;
    /** He wants to go every tick; after a longer gap than this it is another evening, or another leave time. */
    static final int GAP_TICKS = 20;

    private static final long NEVER = -1;

    private long since = NEVER, lastAsked = NEVER;
    private boolean over;

    /** Asked every tick he wants to go: whether the talk still keeps him. {@code talking}: a seller has him now. */
    public boolean holds(long now, boolean talking) {
        if (!asked(now)) {
            since = now;
            over = false;
        }
        lastAsked = now;
        if (!talking || now - since >= LIMIT_TICKS) over = true;
        return !over;
    }

    /** He wants to go and no talk keeps him any more: a seller still at it does not hold up his closing either. */
    public boolean over(long now) { return asked(now) && over; }

    private boolean asked(long now) { return lastAsked != NEVER && now - lastAsked <= GAP_TICKS; }
}
