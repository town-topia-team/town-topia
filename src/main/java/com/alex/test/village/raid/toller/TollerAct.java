package com.alex.test.village.raid.toller;

/**
 * The acts of the fight, each with a beat of its own: everything he does begins on one and lasts whole ones, and so does the music.
 * Another tempo is one number here: the clips are played to it ({@link TollerTempo}). A clip knows its act ({@link TollerClip#act}), so a player's
 * game hears of both in one word. No Minecraft in here, so it is tested.
 */
public enum TollerAct implements TollerWindow {
    /** The bell hangs from his staff: 50 beats a minute, the music's own. Its clips were made for 60 ({@link #drawn}). */
    ONE(24, 20, 20),
    /** It has torn off and he swings it by its chain: 80 beats a minute. */
    TWO(15, 15, 21),
    /** He stands at the village's own bell and tolls that one: 100 beats a minute. */
    THREE(12, 12, 17);

    /** Ticks between the blow of the slowest line still allowed for and the end of the opening. */
    private static final int SPARE = TollClock.MOST_DELAY_MS / 50;

    private final int beat, drawn, stopsAt;
    private final TollerTempo tempo;

    /** {@code beat}: ticks a beat. {@code drawn}: ticks of a clip that are one. */
    TollerAct(int beat, int drawn, int stopsAt) {
        this.beat = beat;
        this.drawn = drawn;
        // A toll: slower up to the opening, which begins on a beat and is as long as ever, and slower again once the bell has rung.
        int opens = 2 * beat, rings = opens + drawn + SPARE;
        this.tempo = beat == drawn ? TollerTempo.PLAIN : new TollerTempo(0, 0, opens, 2 * drawn, rings, 3 * drawn + SPARE, 4 * beat, 4 * drawn);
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

    /** So many beats in ticks of a clip: all that is counted along a clip goes by this one. */
    public int drawn(int count) {
        return count * drawn;
    }

    /** How fast its clips are played, on the whole. */
    public double speed() {
        return (double) drawn / beat;
    }

    /** How a toll's clip is played. */
    @Override
    public TollerTempo tempo() {
        return tempo;
    }

    /** A toll is four beats long (clip time). */
    public int length() {
        return drawn(4);
    }

    /** Clip times: the bell hangs open to a blow from here until {@link #closes}; until {@link #perfectUntil} the blow is perfect. */
    public int opens() {
        return drawn(2);
    }

    public double perfectUntil() {
        return opens() + drawn / 4.0;
    }

    public int closes() {
        return drawn(3);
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
