package com.alex.test.village.raid.toller;

/**
 * The acts of the fight, each with a beat of its own: everything he does begins on one and lasts whole ones, and so does the music.
 * Another tempo is one number here and a new bake of that act's clips. A clip knows its act ({@link TollerClip#act}), so a player's
 * game hears of both in one word. No Minecraft in here, so it is tested.
 */
public enum TollerAct implements TollerWindow {
    /** The bell hangs from his staff: 60 beats a minute. */
    ONE(20, 20),
    /** It has torn off and he swings it by its chain: 80 beats a minute. */
    TWO(15, 21),
    /** He stands at the village's own bell and tolls that one: 100 beats a minute. */
    THREE(12, 17);

    private final int beat, stopsAt;

    TollerAct(int beat, int stopsAt) {
        this.beat = beat;
        this.stopsAt = stopsAt;
    }

    /** The bell is off his staff and swings on its chain: every act but the first. */
    public boolean isChained() {
        return this != ONE;
    }

    /** Ticks a beat. */
    public int beat() {
        return beat;
    }

    /** So many beats in ticks. */
    public int beats(int count) {
        return count * beat;
    }

    /** A toll is four beats long. */
    public int length() {
        return beats(4);
    }

    /** Clip times: the bell hangs open to a blow from here until {@link #closes}; until {@link #perfectUntil} the blow is perfect. */
    public int opens() {
        return beats(2);
    }

    public double perfectUntil() {
        return opens() + beat / 4.0;
    }

    public int closes() {
        return beats(3);
    }

    @Override
    public int stop() {
        return beat;
    }

    @Override
    public int stopsAt() {
        return stopsAt;
    }

    /** Until here (clip time) a toll struck too early is broken off for the shove, which is over before the opening. */
    double shoveUntil() {
        return opens() - (TollerClip.SHOVE_TICKS - TollerClip.SHOVE_FROM);
    }
}
