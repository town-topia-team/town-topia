package com.alex.test.village.raid.toller;

/**
 * The chain between his hand and the torn-off bell as a string of heavy beads: it sags, drags over the ground, whips after a swing
 * and goes taut. Both ends are given (by the clip); only looks depend on it. No Minecraft in here: tools/toller draws its pictures
 * with the very same sums. Used on clients only. All in blocks, y up.
 */
public final class TollerChain {

    /** Pieces between the two ends. */
    public static final int PIECES = 20;
    /** It is paid out and taken in through his hand: so much longer than the straight way between the ends, and never shorter than that. */
    private static final double SLACK = 1.12, SPARE = 0.25, LEAST = 0.9;
    /** The bell dragged or swung this fast (blocks a step) has it taut. */
    private static final double TAUT_AT = 0.12;
    /** It is taken in no faster than this (blocks a step), by a bell that lies still. */
    private static final double TAKES_IN = 0.12;
    /** The bell is that high (blocks, its loop over its rim). Further off the ground than {@link #HANGS} its whole weight hangs from the chain. */
    private static final double BELL = 12.5 / 16, HANGS = 0.12, NO_GROUND = -1.0e5;
    private static final int STEPS = 2, PULLS = 14;
    private static final double FALLS = 0.03, KEEPS = 0.93, RUBS = 0.55, THICK = 0.06;
    /** An end that is this far from where it was did not move there: laid out anew. */
    private static final double JUMPED = 6;

    /** How high the ground is at a place near this height. */
    public interface Ground {
        double at(double x, double y, double z);
    }

    private final double[][] now = new double[PIECES + 1][3], before = new double[PIECES + 1][3], shown = new double[PIECES + 1][3];
    private double length;
    private boolean laid;

    /** Forgotten: the next step lays it out anew. */
    public void drop() {
        laid = false;
    }

    /** One tick on, with its ends there now. */
    public void step(double[] hand, double[] bell, Ground ground) {
        double way = distance(hand, bell);
        if (!laid || distance(hand, now[0]) > JUMPED || distance(bell, now[PIECES]) > JUMPED) lay(hand, bell, ground);
        double under = ground.at(bell[0], bell[1], bell[2]);
        boolean hangs = under > NO_GROUND && bell[1] - BELL - under > HANGS;
        double taut = hangs ? 1 : Math.min(1, distance(bell, now[PIECES]) / TAUT_AT), loose = 1 - 0.9 * taut;
        double wanted = Math.max(LEAST * loose, way * (1 + (SLACK - 1) * loose) + SPARE * loose);
        length = wanted > length ? wanted : Math.max(wanted, length - TAKES_IN * (1 + 3 * taut));
        for (int i = 0; i <= PIECES; i++) System.arraycopy(now[i], 0, shown[i], 0, 3);
        double[] fromHand = now[0].clone(), fromBell = now[PIECES].clone();
        double piece = length / PIECES;
        for (int s = 1; s <= STEPS; s++) {
            double part = (double) s / STEPS;
            for (int i = 1; i < PIECES; i++) {
                double[] p = now[i], o = before[i];
                double low = ground.at(p[0], p[1], p[2]) + THICK;
                double keep = p[1] <= low + 0.01 ? KEEPS * RUBS : KEEPS;
                for (int k = 0; k < 3; k++) {
                    double v = (p[k] - o[k]) * keep;
                    o[k] = p[k];
                    p[k] += Math.max(-0.8, Math.min(0.8, v)) - (k == 1 ? FALLS : 0);
                }
            }
            for (int k = 0; k < 3; k++) {
                now[0][k] = fromHand[k] + (hand[k] - fromHand[k]) * part;
                now[PIECES][k] = fromBell[k] + (bell[k] - fromBell[k]) * part;
            }
            for (int pull = 0; pull < PULLS; pull++) {
                for (int i = 0; i < PIECES; i++) pull(i, piece);
                for (int i = PIECES - 1; i >= 0; i--) pull(i, piece);
            }
            for (int i = 1; i < PIECES; i++) {
                double low = ground.at(now[i][0], now[i][1], now[i][2]) + THICK;
                if (now[i][1] < low) now[i][1] = low;
            }
        }
    }

    /** Two neighbours further apart than one piece come together; a chain cannot push, so nearer ones are left alone. */
    private void pull(int i, double piece) {
        double[] a = now[i], b = now[i + 1];
        double d = distance(a, b);
        if (d <= piece || d < 1.0e-9) return;
        double off = (d - piece) / d, first = i == 0 ? 0 : i + 1 == PIECES ? 1 : 0.5;
        for (int k = 0; k < 3; k++) {
            double way = (b[k] - a[k]) * off;
            a[k] += way * first;
            b[k] -= way * (1 - first);
        }
    }

    private void lay(double[] hand, double[] bell, Ground ground) {
        length = Math.max(LEAST, distance(hand, bell) * SLACK + SPARE);
        for (int i = 0; i <= PIECES; i++) {
            double part = (double) i / PIECES;
            for (int k = 0; k < 3; k++) now[i][k] = hand[k] + (bell[k] - hand[k]) * part;
            if (i > 0 && i < PIECES) now[i][1] = Math.max(ground.at(now[i][0], now[i][1], now[i][2]) + THICK, now[i][1]);
            System.arraycopy(now[i], 0, before[i], 0, 3);
            System.arraycopy(now[i], 0, shown[i], 0, 3);
        }
        laid = true;
    }

    /** Where its beads are that far between the last two steps, hung between the ends as they are drawn right now. */
    public double[][] drawn(double part, double[] hand, double[] bell) {
        double[][] all = new double[PIECES + 1][3];
        for (int i = 0; i <= PIECES; i++) for (int k = 0; k < 3; k++) all[i][k] = shown[i][k] + (now[i][k] - shown[i][k]) * part;
        double[] atHand = new double[3], atBell = new double[3];
        for (int k = 0; k < 3; k++) {
            atHand[k] = hand[k] - all[0][k];
            atBell[k] = bell[k] - all[PIECES][k];
        }
        for (int i = 0; i <= PIECES; i++) {
            double far = (double) i / PIECES;
            for (int k = 0; k < 3; k++) all[i][k] += atHand[k] * (1 - far) + atBell[k] * far;
        }
        return all;
    }

    public boolean isLaid() {
        return laid;
    }

    private static double distance(double[] a, double[] b) {
        double x = a[0] - b[0], y = a[1] - b[1], z = a[2] - b[2];
        return Math.sqrt(x * x + y * y + z * z);
    }
}
