package com.alex.test.village.raid.toller;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The numbers and sums of the Risen. No Minecraft in here, so it is tested. */
public final class RisenRules {

    public static final double HEALTH = 24;
    /**
     * What a blow or shot of a golem or a defender takes from one at most: these keep them busy, the player clears them away. (With all of an
     * iron golem's strength the last of three was gone after 37 s of a raid of four minutes, before the player had met it. At 2 a village with one guard lost.)
     */
    public static final float FROM_VILLAGE = 3;

    /** What gets through of {@code hurts}. */
    static float taken(float hurts, boolean byVillage) {
        return byVillage ? Math.min(hurts, FROM_VILLAGE) : hurts;
    }
    /** What a blow and a bolt cost at Normal. */
    public static final float AXE = 4, BOLT = 3;
    /** Blocks a tick: after somebody (a player walks 0.216), and at most to catch up with the Toller. */
    public static final double CHASES = 0.15, CATCHES_UP = 0.18;
    /** The walk clips tread this far (blocks) in one round of so many ticks. */
    static final double STRIDE = 30 / 16.0;
    static final int STRIDE_TICKS = 16;

    /** Bad Omen brings so many more. */
    static final int OMEN = 3;
    /** Grown villagers of a medium and a large village. */
    static final int MEDIUM = 15, LARGE = 30;

    /** So many go for the same one at most: a defender, and a player or a golem. */
    static final int ON_DEFENDER = 2, ON_OTHERS = 3;
    /** They leave the Toller's side only for somebody this near him, and this near themselves. */
    static final double LEASH = 24, SEES = 18;

    /** Clip time: a blow falls, the arc it takes is settled; a bolt leaves, and where it goes is settled. */
    static final int HITS_AT = 20, BLOW_SET = 13, SHOT_AT = 24, SHOT_SET = 18;
    /** The string is drawn from here on, and the bolt lies in it. */
    static final int DRAWS_AT = 10, LOADED_AT = 36;
    static final double BEGINS_FROM = 1.9, REACH = 2.4, UP = 1.6, SHOOTS_FROM = 14;
    /** Half the arc a blow takes (degrees). */
    static final double CHOP_ARC = 35, SWEEP_ARC = 80;
    /** Out of the ground so far (clip time) one can be hit. */
    static final int OPEN_AT = 26;

    private RisenRules() {}

    /** How many come: by the village's grown people; each cursed villager who marches with the Toller takes the place of one. */
    public static int count(int grown, boolean omen, int marching) {
        int all = (grown >= LARGE ? 8 : grown >= MEDIUM ? 5 : 3) + (omen ? OMEN : 0);
        return Math.max(0, all - Math.max(0, marching));
    }

    /** On a village's first raid: one for every two defenders who are not at him themselves, so that none of them stands about. None in a small village. */
    static final int FIRST_MOST = 3;

    public static int onFirstVisit(int defenders) {
        return Math.min(FIRST_MOST, Math.max(0, defenders - TollerTurns.MOST) / 2);
    }

    /** Which of {@code of} hold a crossbow: about a third, never the first. */
    static boolean isBow(int number) {
        return number % 3 == 1;
    }

    /** The place of one beside the Toller: degrees from where he goes, and blocks from him. Nobody walks before him: his bell opens there. */
    static double[] beside(int number) {
        double[][] ways = {{75, -75, 125, -125, 165, -160}, {98, -98, 145, -145, 180, -118}};
        int row = number / 6;
        return new double[] {ways[row % 2][number % 6], 3.6 + 1.7 * row + (number % 2) * 0.5};
    }

    /** How fast (blocks a tick) one goes that is so far from its place beside him, who goes {@code his}. */
    static double follows(double off, double his) {
        return Math.min(CATCHES_UP, Math.max(0.055, his + 0.035 * (off - 0.7)));
    }

    /** What Minecraft wants to hear for that speed: it walks with the square of modifier times attribute. */
    static double modifier(double speed, double attribute) {
        return Math.sqrt(speed / 2.16) / attribute;
    }

    /** Whether a blow struck towards {@code yaw} meets one standing (dx, dy, dz) off, {@code wide} across. */
    static boolean meets(double dx, double dy, double dz, double wide, double yaw, double arc) {
        double off = Math.sqrt(dx * dx + dz * dz);
        if (Math.abs(dy) > UP || off - wide / 2 > REACH - 0.3) return false;
        if (off < 0.6) return true;
        double turn = Math.toRadians(yaw), ahead = (-Math.sin(turn) * dx + Math.cos(turn) * dz) / off;
        // As wide as the one is, seen from here.
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, ahead)))) <= arc + Math.toDegrees(Math.atan2(wide / 2, off));
    }

    /** With the Risen about, so many of {@code near} defenders fit to fight are at the Toller or hold a called one at most: the others are for them. */
    static int staysOnHim(int near, int ringMost) {
        return Math.min(ringMost, (near + 1) / 2);
    }

    // -------------------------------------------------------------------------
    // Who goes for whom
    // -------------------------------------------------------------------------

    /** One of them, and the number of whom it is after now (-1: nobody). */
    record One(double x, double y, double z, int foe) {}

    /** Somebody to fight: at most {@code most} on it; {@code dear}: blocks added to the way there. */
    record Foe(int id, double x, double y, double z, int most, double dear) {}

    interface Refuses {
        boolean test(int one, int foe);
    }

    /** For each of {@code all} the id of its foe, or -1. Who has one keeps it as long as it may; the others take the nearest free one. */
    static int[] assign(List<One> all, List<Foe> foes, Refuses refuses) {
        int[] taken = new int[all.size()];
        Arrays.fill(taken, -1);
        Map<Integer, Integer> on = new HashMap<>();
        for (boolean keeps : new boolean[] {true, false}) {
            List<double[]> pairs = new ArrayList<>();
            for (int i = 0; i < all.size(); i++) {
                One one = all.get(i);
                for (int f = 0; f < foes.size(); f++) {
                    Foe foe = foes.get(f);
                    double way = Math.sqrt(sq(one.x - foe.x) + sq(2 * (one.y - foe.y)) + sq(one.z - foe.z));
                    if (way > SEES + (keeps ? 4 : 0) || keeps && one.foe != foe.id || refuses.test(i, foe.id)) continue;
                    pairs.add(new double[] {way + foe.dear, i, f});
                }
            }
            pairs.sort((a, b) -> Double.compare(a[0], b[0]));
            for (double[] pair : pairs) {
                Foe foe = foes.get((int) pair[2]);
                if (taken[(int) pair[1]] != -1 || on.getOrDefault(foe.id, 0) >= foe.most) continue;
                taken[(int) pair[1]] = foe.id;
                on.merge(foe.id, 1, Integer::sum);
            }
        }
        return taken;
    }

    private static double sq(double value) {
        return value * value;
    }
}
