package com.alex.test.village.raid.toller;

import java.util.Arrays;

/** What he remembers of one village, so that no raid of his is like the one before. Saved with the village. No Minecraft in here, so it is tested. */
public final class TollerMemory {

    /** What he says as he rises. */
    public enum Line { FIRST, KNOWS_HAND, BEATEN, BEATEN_OFTEN, HAS_ONE, WON }

    /** The tolls that count here, in the order they are saved in. */
    static final TollerClip[] KINDS = {TollerClip.TOLL, TollerClip.WAVE, TollerClip.HUSH, TollerClip.GRAVE};
    /** His fogs: as ever, a pale low one, a dusty brown one. */
    public static final int FOGS = 3;
    /** His robe is torn a little more by each defeat, up to here. */
    public static final int TORN_MOST = 3;
    /** Rain comes with so many of his raids, never with two running; never with one of the first step. */
    private static final double RAIN = 0.4;
    /** So far (degrees) at least from the side he came from last. */
    private static final double APART = 75;

    private int meetings, beaten;
    private boolean wonLast, rainLast;
    private int fog, opening = -1;
    /** Degrees, the way a compass of x = sin, z = cos goes; NaN: never here. */
    private double side = Double.NaN;
    private int[] stopped = new int[KINDS.length], stoppedNow = new int[KINDS.length];
    /** Who struck the last wrong note of a raid he lost; empty: nobody known. */
    private String hand = "", handNow = "";

    /** The side he comes from this time. {@code luck}: 0 to 1. */
    public double side(double luck) {
        return Double.isNaN(side) ? 360 * luck : (side + APART + (360 - 2 * APART) * luck) % 360;
    }

    /** How far (degrees) two sides are from each other. */
    public static double between(double one, double other) {
        return Math.abs(((one - other) % 360 + 540) % 360 - 180);
    }

    /** He rises on that side: which fog he brings (0: the one as ever), never the last one again. */
    public int rises(double side, double luck) {
        this.side = (side % 360 + 360) % 360;
        fog = meetings == 0 ? 0 : (fog + 1 + (int) (luck * (FOGS - 1))) % FOGS;
        return fog;
    }

    /** Whether rain comes with him. */
    public boolean brings(int step, double luck) {
        rainLast = step > 1 && !rainLast && luck < RAIN;
        return rainLast;
    }

    /** The first toll of this raid: the very first ever is the Calling, later never the same as the time before. */
    public TollerClip opens(int step, double luck) {
        int known = step >= TollerOrder.GRAVE_FROM ? 4 : step >= TollerOrder.HUSH_FROM ? 3 : 2;
        if (meetings == 0 || opening < 0) opening = 0;
        else {
            // One of the others he knows by now.
            int before = Math.min(opening, known - 1);
            opening = (before + 1 + (int) (luck * (known - 1))) % known;
        }
        return KINDS[opening];
    }

    /** That toll was stopped; {@code by}: the player's name, null when it was one of the village. */
    public void stopped(TollerClip kind, String by) {
        for (int i = 0; i < KINDS.length; i++) if (KINDS[i] == kind.kin()) stoppedNow[i]++;
        handNow = by == null ? "" : by;
    }

    /** The toll that was stopped most in his last raid here; null: none was. */
    public TollerClip feared() {
        int most = 0;
        for (int i = 1; i < KINDS.length; i++) if (stopped[i] > stopped[most]) most = i;
        return stopped[most] == 0 ? null : KINDS[most];
    }

    /** {@code won}: by the village. */
    public void ends(boolean won) {
        meetings++;
        wonLast = !won;
        if (won) beaten++;
        hand = won ? handNow : "";
        forgets();
    }

    /** Over without an end, or a new one begins: what was stopped counts only when it was fought out. */
    public void calledOff() {
        Arrays.fill(stoppedNow, 0);
        handNow = "";
    }

    private void forgets() {
        stopped = stoppedNow;
        stoppedNow = new int[KINDS.length];
        handNow = "";
    }

    public int torn() {
        return Math.min(TORN_MOST, beaten);
    }

    /** {@code held}: how many of the village walk with him. */
    public Line line(int held) {
        if (meetings == 0) return Line.FIRST;
        if (wonLast) return held > 0 ? Line.HAS_ONE : Line.WON;
        if (beaten > TORN_MOST) return Line.BEATEN_OFTEN;
        return hand.isEmpty() ? Line.BEATEN : Line.KNOWS_HAND;
    }

    public String hand() {
        return hand;
    }

    /** Numbers of it for a saved world; the name goes beside them. */
    public int[] save() {
        int[] all = new int[7 + 2 * KINDS.length];
        all[0] = meetings;
        all[1] = beaten;
        all[2] = wonLast ? 1 : 0;
        all[3] = rainLast ? 1 : 0;
        all[4] = fog;
        all[5] = opening;
        all[6] = Double.isNaN(side) ? -1 : (int) Math.round(side);
        System.arraycopy(stopped, 0, all, 7, KINDS.length);
        System.arraycopy(stoppedNow, 0, all, 7 + KINDS.length, KINDS.length);
        return all;
    }

    public String saveHands() {
        return hand + "/" + handNow;
    }

    public void load(int[] was, String hands) {
        if (was.length < 7 + 2 * KINDS.length) return;
        meetings = was[0];
        beaten = was[1];
        wonLast = was[2] != 0;
        rainLast = was[3] != 0;
        fog = Math.floorMod(was[4], FOGS);
        opening = Math.min(KINDS.length - 1, was[5]);
        side = was[6] < 0 ? Double.NaN : was[6];
        stopped = Arrays.copyOfRange(was, 7, 7 + KINDS.length);
        stoppedNow = Arrays.copyOfRange(was, 7 + KINDS.length, 7 + 2 * KINDS.length);
        int cut = hands.indexOf('/');
        hand = cut < 0 ? "" : hands.substring(0, cut);
        handNow = cut < 0 ? "" : hands.substring(cut + 1);
    }
}
