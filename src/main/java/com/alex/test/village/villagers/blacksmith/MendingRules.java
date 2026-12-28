package com.alex.test.village.villagers.blacksmith;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

/**
 * What the smith mends and for how much: a quarter of a piece's life for each ingot or diamond, as on a player's
 * anvil. Pure numbers, no Minecraft types, so unit tests can load it.
 */
public final class MendingRules {

    /** Share of its life a piece gets back for one ingot or diamond. */
    public static final float PER_PIECE = 0.25f;
    /** With no more than that left its owner goes with what there is, and the smith makes a new one besides. */
    public static final float LAST_CHANCE = 0.1f;
    private static final int TRIES = 3;
    private static final long GIVEN_UP_TICKS = 24000L;

    private MendingRules() {}

    /** Ingots or diamonds that do (nearly) their full quarter on something this worn: none is wasted. */
    public static int pieces(int damage, int max) {
        return max <= 0 ? 0 : (damage + perPiece(max) / 10) / perPiece(max);
    }

    /** As above, and never more at once than a new one costs ({@code newCost}): an iron sword two, a netherite one one. */
    public static int pieces(int damage, int max, int newCost) {
        return Math.min(pieces(damage, max), newCost);
    }

    /**
     * Whether somebody put more on a piece than the Unbreaking I the smith's own good work may come with: its number of
     * enchantments and its level of Unbreaking.
     */
    public static boolean special(int enchantments, int unbreaking) {
        return enchantments > 1 || enchantments == 1 && unbreaking != 1;
    }

    /** The wear left after {@code pieces} ingots or diamonds. */
    public static int damageAfter(int damage, int max, int pieces) {
        return Math.max(0, damage - pieces * perPiece(max));
    }

    /**
     * Whether a worn piece is mended rather than used until it breaks: anything {@link #special}, and of other gear
     * only diamond that costs more new ({@code newCost}) than the four diamonds that mend its whole life.
     */
    public static boolean worth(boolean special, boolean diamond, int newCost) {
        return special || diamond && newCost > 1f / PER_PIECE;
    }

    /**
     * Of somebody's {@code worn} pieces the one nearest to breaking of every material, the worst first: with no diamonds
     * for the chestplate the iron sword still gets its turn.
     */
    public static <T> List<T> worstFirst(List<T> worn, Function<T, ?> material, ToDoubleFunction<T> left) {
        List<T> sorted = new ArrayList<>(worn);
        sorted.sort(Comparator.comparingDouble(left));
        Set<Object> seen = new HashSet<>();
        sorted.removeIf(piece -> !seen.add(material.apply(piece)));
        return sorted;
    }

    /** How many its owner takes along of {@code free} in storage, or 0: he waits until there is enough. */
    public static int brings(int needed, int free, float left) {
        if (free >= needed) return needed;
        return left <= LAST_CHANCE ? Math.max(0, free) : 0;
    }

    /** What the smith does so that the ingots somebody comes for lie in storage. */
    public enum Ready { YES, SMELT, BANK }

    /**
     * {@code wanted} ingots, {@code stored} there, {@code carried} by the smith, {@code ore} he could still smelt for
     * them. YES also when there is nothing he could do about it.
     */
    public static Ready ready(int wanted, int stored, int carried, int ore) {
        if (stored >= wanted) return Ready.YES;
        if (stored + carried < wanted && ore > 0) return Ready.SMELT;
        return carried > 0 ? Ready.BANK : Ready.YES;
    }

    /**
     * How much of the iron the smith carries is not his to forge: what storage ({@code stored}, ore included) lacks of
     * the player's {@code reserve} and of what is {@code kept} for mending.
     */
    public static int fromHisPack(int kept, int stored, int reserve) {
        return Math.max(0, kept + reserve - stored);
    }

    /** Whether a piece is so near to breaking that its owner goes even while another customer is being served. */
    public static boolean urgent(float left) {
        return left <= LAST_CHANCE;
    }

    /**
     * The walk to the smith, who may walk about himself: the nearest its owner has come and the ticks since he last
     * came a block nearer. However long the way, only no longer getting there counts as waiting.
     */
    public record Chase(double nearest, int waited) {
        public static final Chase START = new Chase(Double.MAX_VALUE, 0);

        public Chase at(double distance) {
            return distance <= nearest - 1 ? new Chase(distance, 0) : new Chase(nearest, waited + 1);
        }

        public boolean lost(int longest) {
            return waited > longest;
        }
    }

    /** Whether the smith counts on mending it, and so makes no new one yet. */
    public static boolean waits(float left, boolean givenUp) {
        return left > LAST_CHANCE && !givenUp;
    }

    /** Whether a piece has waited so long to be mended that nobody counts on it any more. */
    public static boolean tooLong(long since, long now) {
        return now - since >= 2 * GIVEN_UP_TICKS;
    }

    /**
     * Since when somebody has something to be mended, and when the village last looked. A day without a look (the
     * village was not loaded) and it counts anew: nobody could go.
     */
    public record Wait(long since, long seen) {
        public static Wait from(long now) {
            return new Wait(now, now);
        }

        public Wait at(long now) {
            return now < seen || now - seen >= GIVEN_UP_TICKS ? from(now) : new Wait(since, now);
        }
    }

    /** Trips to the smith that came to nothing, one after the other, and when the last one was. */
    public record Trips(int failed, long last) {
        public static final Trips NONE = new Trips(0, 0L);

        public Trips failed(long now) {
            return new Trips(failed >= TRIES ? 1 : failed + 1, now);
        }

        /** After three he leaves it for a day, and the smith makes a new one. */
        public boolean givenUp(long now) {
            return failed >= TRIES && now >= last && now - last < GIVEN_UP_TICKS;
        }
    }

    private static int perPiece(int max) {
        return Math.max(1, (int) Math.ceil(max * PER_PIECE));
    }
}
