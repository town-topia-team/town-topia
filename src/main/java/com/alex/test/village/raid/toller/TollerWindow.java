package com.alex.test.village.raid.toller;

/** When a bell of his hangs open to a blow, in ticks of its clip: a toll's opening ({@link TollerAct}) or the fallen bell's ({@link TollerFall}). */
public interface TollerWindow {
    int opens();

    /** A blow until here is a perfect one. */
    double perfectUntil();

    int closes();

    /** How its clip is played. */
    default TollerTempo tempo() {
        return TollerTempo.PLAIN;
    }

    /** How long a false swing stops (ticks): a beat of its act. 0: it has none. */
    default int stop() {
        return 0;
    }

    /** Where in the clip it stops: the bell is at its highest there, well short of where it hangs open. */
    default int stopsAt() {
        return opens();
    }

    /** From here on nobody can stop it any more: as long after {@link #closes} as the slowest line allowed for needs. */
    default int rings() {
        return closes() + TollClock.MOST_DELAY_MS / 50;
    }
}
