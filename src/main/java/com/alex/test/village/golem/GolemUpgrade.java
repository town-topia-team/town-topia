package com.alex.test.village.golem;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;

/**
 * What several villagers together can add to an iron golem that is already awake. No Minecraft types. Saved by name, sent as
 * bits: only ever add at the end.
 */
public enum GolemUpgrade {
    /** Sees monsters from afar and rings. */
    BELL,
    /** Stops arrows and gives a bash. */
    SHIELD,
    /** Its slam sends out a ring. */
    RUNES,
    /** An Archer rides on its shoulder in an alarm. */
    SEAT,
    /** Walks and charges faster. */
    STRIDERS,
    /** Crops it passes grow, and it bears something for the Farmer. */
    GARDEN,
    /** Not a part but the golem itself, grown: needs two of the others. */
    COLOSSUS;

    /** The parts one golem can wear. */
    public static final int MOST = 2;

    public static GolemUpgrade byName(String name) {
        for (GolemUpgrade one : values()) if (one.name().equals(name)) return one;
        return null;
    }

    public static GolemUpgrade byNumber(int number) {
        return number >= 0 && number < values().length ? values()[number] : null;
    }

    public int bit() {
        return 1 << ordinal();
    }

    public static int bits(Collection<GolemUpgrade> of) {
        int bits = 0;
        for (GolemUpgrade one : of) bits |= one.bit();
        return bits;
    }

    public static Set<GolemUpgrade> of(int bits) {
        Set<GolemUpgrade> out = EnumSet.noneOf(GolemUpgrade.class);
        for (GolemUpgrade one : values()) if ((bits & one.bit()) != 0) out.add(one);
        return out;
    }

    /** How many parts it wears; being a Colossus is none. */
    public static int parts(int bits) {
        return Integer.bitCount(bits & ~COLOSSUS.bit());
    }

    /** Days of work. */
    public int sittings() {
        return this == COLOSSUS ? 5 : 3;
    }

    /** Those and, for a Colossus, the ceremony at the end. */
    public int steps() {
        return this == COLOSSUS ? sittings() + 1 : sittings();
    }

    /** The Sculptor's level for this one on a golem that has those {@code bits}. */
    public int levelFor(int bits) {
        return this == COLOSSUS ? SculptorBalance.LEVEL_COLOSSUS : parts(bits) == 0 ? SculptorBalance.LEVEL_UPGRADE : SculptorBalance.LEVEL_SECOND_UPGRADE;
    }

    /** Whether a golem with those {@code bits} has room for it, whatever the Sculptor's level is. */
    public boolean fits(int bits) {
        return (bits & bit()) == 0 && (bits & COLOSSUS.bit()) == 0 && (this == COLOSSUS ? parts(bits) >= MOST : parts(bits) < MOST);
    }
}
