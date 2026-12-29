package com.alex.test.village.raid.toller;

/** When a bell of his hangs open to a blow, in ticks of its clip: a toll's opening ({@link TollerAct}) or the fallen bell's ({@link TollerFall}). */
public interface TollerWindow {
    int opens();

    /** A blow until here is a perfect one. */
    double perfectUntil();

    int closes();

    /** From here on nobody can stop it any more: as long after {@link #closes} as the slowest line allowed for needs. */
    default int rings() {
        return closes() + TollClock.MOST_DELAY_MS / 50;
    }
}
