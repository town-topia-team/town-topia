package com.alex.test.village;

import com.alex.test.village.stats.CrowdingBalance;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.Comparator;
import java.util.UUID;

/**
 * The rules of moving out of a crowded house (user, 2026-12-29): once a day, only when too many live in it and another
 * house has a free bed and is still not crowded with one more. No child is left or sent where no grown-up lives, and the
 * last two grown-ups under one roof stay together: a birth needs two in the same house ({@code BreedingManager}). Where
 * that keeps somebody, and for a family, everybody in the house moves at once to one with room for them all.
 * Plain numbers, no Minecraft types, so it has a unit test; {@link VillageBeds#tickCrowdedHouses} looks at the houses.
 */
final class HouseMoves {
    private HouseMoves() {}

    /** Play since the day began before the first look: the village is out of bed. */
    static final long FIRST_LOOK = 2_000L;
    /** And after the last one: the evening's plans are made with the homes as they are. */
    static final long LAST_LOOK = 10_000L;
    /** The night watch sleeps through all of that, so it is asked on its shift. */
    static final long FIRST_NIGHT_LOOK = 12_600L;
    static final long LAST_NIGHT_LOOK = 22_000L;
    /** Ticks between two looks of one village, each at one house: one villager's new bed, or those of all who live there. */
    static final int LOOK_EVERY = 20;
    /** Before a house whose villagers were asleep or away is looked at again. */
    static final int LOOK_AGAIN = 1_200;
    /** At night sooner: the watch gets up at its own moment, and a player's sleep may end the night. */
    static final int LOOK_AGAIN_AT_NIGHT = 200;

    static boolean isTime(long ticksIntoDay) {
        return ticksIntoDay >= FIRST_LOOK && ticksIntoDay < LAST_LOOK;
    }

    /** Only who works at night changes house now. */
    static boolean isNightTime(long ticksIntoDay) {
        return ticksIntoDay >= FIRST_NIGHT_LOOK && ticksIntoDay < LAST_NIGHT_LOOK;
    }

    /** How many have to leave before the others are no longer crowded; 0 while the room was not measured. */
    static int tooMany(float space, int living) {
        int fits = CrowdingBalance.fits(space);
        return fits == 0 ? 0 : Math.max(0, living - fits);
    }

    /** One more may live there and nobody feels crowded by it. A room that was not measured says no. */
    static boolean hasSpaceForOneMore(float space, int living, int capacity) {
        return hasSpaceFor(1, space, living, capacity);
    }

    static boolean hasSpaceFor(int more, float space, int living, int capacity) {
        return living + more <= Math.min(capacity, CrowdingBalance.fits(space));
    }

    /** The space each has there once one more moved in: the most goes first. */
    static float spaceEach(float space, int living) {
        return space / (living + 1);
    }

    /** Who lives in a house. {@code all} counts everybody with a bed there, also who is far away and may be either. */
    record Living(int all, int grownUps, int children) {
        static final Living NOBODY = new Living(0, 0, 0);

        Living plus(boolean grownUp, boolean child) {
            return new Living(all + 1, grownUps + (grownUp ? 1 : 0), children + (child ? 1 : 0));
        }

        /** Two who are, or may be, grown up. */
        boolean pair() {
            return all - children >= 2;
        }
    }

    /**
     * Whether this villager may go from {@code here} (still counted there) to {@code there}.
     *
     * @param lastPair no other house has two grown-ups, and the village wants births
     */
    static boolean mayGo(boolean child, Living here, Living there, boolean lastPair) {
        if (child) return there.grownUps() > 0;
        if (here.grownUps() <= 1 && here.all() > here.grownUps()) return false;
        return !lastPair || here.grownUps() > 2 || there.grownUps() > 0;
    }

    /**
     * Which houses somebody without a bed tries first (lowest first): one that does not get crowded, and of those one
     * where a grown-up lives. A child would rather crowd a house than live without a grown-up. While no two grown-ups
     * share a house ({@code needsPair}) one with room for two comes next, and one joins another before living alone.
     */
    static int rank(boolean child, boolean getsCrowded, boolean grownUpThere, boolean roomForTwo, boolean needsPair) {
        if (!getsCrowded && grownUpThere) return 0;
        if (child) return grownUpThere ? 1 : getsCrowded ? 3 : 2;
        if (!needsPair) return getsCrowded ? 2 : 1;
        if (!getsCrowded) return roomForTwo ? 1 : 3;
        return grownUpThere ? 2 : 4;
    }

    /** Somebody who may leave. {@code family}: a parent or child of theirs lives in the same house. */
    record Mover(UUID id, boolean child, boolean family) {}

    private static final Comparator<Mover> ORDER = Comparator.comparing(Mover::child)
            .thenComparing(Mover::family).thenComparing(Mover::id);

    /** Who goes first: grown-ups without family in the house, then the other grown-ups, children last. */
    @Nullable
    static Mover first(Collection<Mover> movers) {
        return movers.stream().min(ORDER).orElse(null);
    }
}
