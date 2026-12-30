package com.alex.test.village.raid.toller;

/** Which toll comes next. The first is the Calling, or what he remembers to begin with ({@link TollerMemory#opens}); then by turns with some chance, never three alike. No Minecraft in here. */
final class TollerOrder {

    /** From these raids of a village on he knows the Hush and the Grave. */
    static final int HUSH_FROM = 3, GRAVE_FROM = 4;
    /** How often it is the other one's turn. */
    private static final float TURNS = 0.7F;
    /** After so many tolls whatever he knows and has not shown yet has its turn. */
    private static final int SHOWN_BY = 3;
    /** At least so many others between two Hushes, and between two Graves. */
    private static final int HUSH_RESTS = 3, GRAVE_RESTS = 1;

    private TollerClip last, opens = TollerClip.TOLL;
    private int alike;
    /** How many tolls there were, and the number of the last Hush and the last Grave among them (0: none yet). */
    private int tolls, hush, grave;

    /** The last toll (null: none yet) and how many alike running. For a saved world. */
    TollerClip last() {
        return last;
    }

    TollerClip opens() {
        return opens;
    }

    void opens(TollerClip kind) {
        opens = kind;
    }

    int alike() {
        return alike;
    }

    /** What else a saved world must know of it. */
    int[] counts() {
        return new int[] {tolls, hush, grave};
    }

    void goOn(TollerClip last, int alike, int[] counts) {
        this.last = last;
        this.alike = alike;
        if (counts.length < 3) return;
        tolls = counts[0];
        hush = counts[1];
        grave = counts[2];
    }

    /** {@code somebodyWalks}: one he called is on the way to him, so a second Calling would call nobody. {@code luck}: 0 to 1. */
    TollerClip next(int step, boolean somebodyWalks, float luck) {
        TollerClip next = step < HUSH_FROM || last == null ? ofTwo(somebodyWalks, luck) : ofFour(step, somebodyWalks, luck);
        alike = next == last ? alike + 1 : 1;
        last = next;
        tolls++;
        if (next == TollerClip.HUSH) hush = tolls;
        if (next == TollerClip.GRAVE) grave = tolls;
        return next;
    }

    private TollerClip ofTwo(boolean somebodyWalks, float luck) {
        TollerClip other = last == TollerClip.TOLL ? TollerClip.WAVE : TollerClip.TOLL;
        return last == null ? opens : somebodyWalks ? TollerClip.WAVE : alike >= 2 || luck < TURNS ? other : last;
    }

    private TollerClip ofFour(int step, boolean somebodyWalks, float luck) {
        boolean mayHush = hush == 0 || tolls - hush >= HUSH_RESTS, mayGrave = step >= GRAVE_FROM && (grave == 0 || tolls - grave >= GRAVE_RESTS);
        if (tolls >= SHOWN_BY) {
            if (mayHush && hush == 0) return TollerClip.HUSH;
            if (mayGrave && grave == 0) return TollerClip.GRAVE;
        }
        TollerClip[] kinds = {TollerClip.TOLL, TollerClip.WAVE, TollerClip.HUSH, TollerClip.GRAVE};
        float[] weights = {
                somebodyWalks ? 0 : last != TollerClip.TOLL ? 3 : alike >= 2 ? 0 : 1,
                last != TollerClip.WAVE ? 3 : alike >= 2 ? 0 : 1,
                mayHush ? 1.5F : 0,
                mayGrave ? 2 : 0};
        float all = 0;
        for (float one : weights) all += one;
        // Two Waves running and one on the way, with the later two resting: nothing is left but a third.
        if (all == 0) return TollerClip.WAVE;
        float at = luck * all;
        for (int i = 0; i < kinds.length; i++) {
            if (weights[i] > 0 && (at -= weights[i]) < 0) return kinds[i];
        }
        return weights[1] > 0 ? TollerClip.WAVE : TollerClip.TOLL;
    }
}
