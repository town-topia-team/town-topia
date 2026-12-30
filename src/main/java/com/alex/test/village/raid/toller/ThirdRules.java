package com.alex.test.village.raid.toller;

/**
 * Act three in numbers: he stands at the village's bell and tolls it. Ten tolls that ring and the village is his; each one stopped does not
 * count. A CLANG opens him for three seconds, and only then his health can go to its end. No Minecraft in here, so it is tested.
 */
public final class ThirdRules {

    /** Ticks a beat, beats from one toll to the next, and beats of a toll itself. */
    static final int BEAT = 12, ROUND = 20, TOLL = 4;
    /** So many tolls that rang and he has won. */
    public static final int TOLLS_TO_WIN = 10;
    /** He starts with so many when the village only waited act two out instead of breaking it. */
    static final int HEAD_START = 2;
    /** It is over after so long (ticks) at the latest, however many tolls were stopped. */
    public static final int LASTS = 3 * 60 * 20;
    /** He is open for so long (ticks) after a CLANG, perfect or not. */
    public static final int OPEN = 60;

    /** One CLANG lets no more of his whole health be taken than this, a perfect one more: no sword ends him in a single opening. */
    static final float TAKES = 0.15F, TAKES_PERFECT = 0.20F;
    /** Knelt for so long (ticks) with no player ringing the village's bell, somebody of the village does it. */
    public static final int HELP_AFTER = 20 * 20;
    /** And with nobody ringing for so long his own bursts by itself. */
    public static final int BURSTS_AFTER = 40 * 20;

    /** How it stands. */
    public enum State { GOES_ON, WON, KNEELS }

    private ThirdRules() {}

    /** Tolls that count already as act three begins. */
    public static int startsWith(boolean secondWasBroken) {
        return secondWasBroken ? 0 : HEAD_START;
    }

    /** One more toll has rung. */
    public static int rang(int before) {
        return Math.min(TOLLS_TO_WIN, before + 1);
    }

    /** At no health he kneels, also in the very tick of his tenth toll: who has brought him down is not cheated of it. */
    public static State state(int rang, float health, int since) {
        if (health <= 0) return State.KNEELS;
        return rang >= TOLLS_TO_WIN || since >= LASTS ? State.WON : State.GOES_ON;
    }

    /** What is left of his health after a blow, down to nothing; {@code sinceClang}: ticks, below 0 when there was none. */
    static float left(float health, float hurt, double sinceClang) {
        boolean open = sinceClang >= 0 && sinceClang < OPEN;
        float after = health - Math.max(0, hurt);
        // Closed he can be worn down, but not to the end: the last blow needs a CLANG.
        return Math.max(open ? 0 : Math.min(health, 1), after);
    }

    /** The same for a blow in the opening of a CLANG at which he had {@code then} of {@code most}. */
    static float left(float health, float hurt, double sinceClang, float then, float most, boolean perfect) {
        float after = left(health, hurt, sinceClang);
        // As long as he reels and every blow counts in full: after a perfect one that is longer than he is open.
        if (sinceClang < 0 || sinceClang >= (perfect ? TollerRules.STAGGER_PERFECT : TollerRules.STAGGER)) return after;
        return Math.min(health, Math.max(after, then - most * (perfect ? TAKES_PERFECT : TAKES)));
    }

    /** So late that the village despairs: three tolls or fewer are left. */
    public static boolean isLate(int rang) {
        return rang >= TOLLS_TO_WIN - 3;
    }

    /** Beats after a toll begins on which he strikes; none so late that it would still go on when the next toll begins. */
    private static final int[] STRIKES = {5, 10, 15};

    /** Whether the beat so many beats into the act begins a toll. The first comes after a short rest, so that everybody can get there. */
    static boolean tollsOn(int beat) {
        return beat >= ROUND / 2 && (beat - ROUND / 2) % ROUND == 0;
    }

    /** Whether he strikes on that beat of the act: every five beats (3 s), never under a toll. The short rest at the start is a rest. */
    static boolean strikesOn(int beat) {
        int since = beat - ROUND / 2;
        if (since < 0) return false;
        for (int at : STRIKES) if (since % ROUND == at) return true;
        return false;
    }
}
