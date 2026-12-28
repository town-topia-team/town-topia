package com.alex.test.village.brain;

import com.alex.test.animation.StandStyle;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The different ways one move over the bed's edge ({@link BedEdge}) can look: a child's own way, and for everybody
 * more than one way to get up and to go to bed (docs/features/sleep/2026-12-25-child-and-bed-variations.md).
 *
 * <p>Nothing about it is sent: the server only knows the move and how long it takes, which is the same for every way of
 * a kind (a child's way in is longer, and both sides know a child when they see one). Which way it is, each client
 * reads off the villager's id and the night, so all players see the same one, and never the same twice running.
 * No Minecraft types in here: unit tested.
 */
public final class BedWays {

    private BedWays() {}

    /** One way to do it; {@link #clip} makes the name of its clip. */
    public enum Way {
        /** The one everybody had first. */
        PLAIN(""),
        /** Out: sits on the edge with a hand on its back, gets up in two goes, straightens slowly. */
        STIFF("_stiff"),
        /** Out: elbows on the knees, rubs its face, heaves itself up after all. */
        NOT_YET("_notyet"),
        /** Out: both legs over at once, up in one spring, shakes the arms loose. */
        LIVELY("_lively"),
        /** In: bounces once to try the mattress, strokes the blanket flat, then the legs. */
        SETTLES("_settle"),
        /** In: sits down heavily, hauls the legs up; in the bed it falls back with its arms out ({@link BedMoves#FLOP_CLIP}). */
        DROPS("_drop"),
        /** A child: climbs in on its tummy, sits on the edge kicking its legs and drops down. Under a block: crawls in, slides out on its back. */
        KID("_kid"),
        /** A child, out: backwards on its tummy, the feet feeling for the floor. */
        KID_TUMMY("_kid_tummy");

        private final String tag;

        Way(String tag) {
            this.tag = tag;
        }

        /** Its clip for a move whose plain clip is this one: "bed_off_l" becomes "bed_off_kid_l". */
        public String clip(String plain) {
            int side = plain.length() - 2;
            return plain.substring(0, side) + tag + plain.substring(side);
        }
    }

    private static final long SALT_OUT = 0x5EED_BED0_0300L, SALT_IN = 0x5EED_BED0_0301L;

    private static final List<Way> PLAIN = List.of(Way.PLAIN), KID = List.of(Way.KID);
    private static final List<Way> KID_OUT = List.of(Way.KID, Way.KID_TUMMY);
    private static final List<Way> OUT = List.of(Way.PLAIN, Way.STIFF, Way.NOT_YET);
    private static final List<Way> OUT_BRISK = List.of(Way.PLAIN, Way.LIVELY), OUT_SLOW = List.of(Way.NOT_YET, Way.STIFF);
    private static final List<Way> IN = List.of(Way.PLAIN, Way.SETTLES), IN_TIRED = List.of(Way.PLAIN, Way.DROPS);

    /** The ways a villager may get out of bed over an edge, by how it woke; under a block right above the bed ({@code low}) only one. */
    static List<Way> outWays(boolean child, boolean low, BedMoves.Wake wake) {
        if (child) return low ? KID : KID_OUT;
        if (low) return PLAIN;
        return wake == BedMoves.Wake.BRISK ? OUT_BRISK : wake == BedMoves.Wake.SLOW ? OUT_SLOW : OUT;
    }

    /** The ways it may get into bed over an edge, by how it got ready. */
    static List<Way> inWays(boolean child, boolean low, BedMoves.Ready ready) {
        if (child) return KID;
        if (low) return PLAIN;
        return ready == BedMoves.Ready.TIRED ? IN_TIRED : IN;
    }

    /**
     * How it gets out this morning.
     *
     * @param wake the wake move it has just shown (null: this client did not see it; an ordinary one)
     */
    public static Way out(UUID who, long dayTime, boolean child, boolean low, BedMoves.Wake wake) {
        return pick(outWays(child, low, wake), who, dayTime, SALT_OUT);
    }

    /** How it gets in tonight; {@code ready}: the move beside the bed it has just shown (null: not seen). */
    public static Way in(UUID who, long dayTime, boolean child, boolean low, BedMoves.Ready ready) {
        return pick(inWays(child, low, ready), who, dayTime, SALT_IN);
    }

    private static Way pick(List<Way> ways, UUID who, long dayTime, long salt) {
        return ways.get(StandStyle.turn(who.getMostSignificantBits() ^ who.getLeastSignificantBits(), salt, night(dayTime), ways.size()));
    }

    /**
     * The number of a night: the same from noon to noon, so that going to bed and getting up are of one night and the
     * day number changing at sunrise, in the middle of the getting up, changes nothing.
     */
    static long night(long dayTime) {
        return Math.floorDiv(dayTime - EveningSchedule.DAY_TICKS / 4, EveningSchedule.DAY_TICKS);
    }

    /** Adds every clip of a way other than the plain one, with its ticks. */
    static void clipTicks(Map<String, Integer> to) {
        for (BedEdge edge : BedEdge.values()) {
            for (Way way : new Way[]{Way.STIFF, Way.NOT_YET, Way.LIVELY, Way.KID, Way.KID_TUMMY}) to.put(way.clip(edge.offClip), BedMoves.OFF);
            for (Way way : new Way[]{Way.SETTLES, Way.DROPS}) to.put(way.clip(edge.onClip), BedMoves.ON);
            to.put(Way.KID.clip(edge.onClip), BedMoves.ON_KID);
            if (!edge.low()) continue;
            to.put(Way.KID.clip(edge.offLowClip), BedMoves.OFF_LOW);
            to.put(Way.KID.clip(edge.onLowClip), BedMoves.ON_LOW_KID);
        }
    }
}
