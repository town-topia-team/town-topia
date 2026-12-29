package com.alex.test.village.raid.toller;

/** Which toll comes next. The first is always the Calling; then by turns with some chance, never three alike. No Minecraft in here. */
final class TollerOrder {

    /** How often it is the other one's turn. */
    private static final float TURNS = 0.7F;

    private TollerClip last;
    private int alike;

    /** The last toll (null: none yet) and how many alike running. For a saved world. */
    TollerClip last() {
        return last;
    }

    int alike() {
        return alike;
    }

    void goOn(TollerClip last, int alike) {
        this.last = last;
        this.alike = alike;
    }

    /** {@code somebodyWalks}: one he called is on the way to him, so a second Calling would call nobody. {@code luck}: 0 to 1. */
    TollerClip next(boolean somebodyWalks, float luck) {
        TollerClip other = last == TollerClip.TOLL ? TollerClip.WAVE : TollerClip.TOLL;
        TollerClip next = last == null ? TollerClip.TOLL : somebodyWalks ? TollerClip.WAVE : alike >= 2 || luck < TURNS ? other : last;
        alike = next == last ? alike + 1 : 1;
        last = next;
        return next;
    }
}
