package com.alex.test.village.letters;

import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * The four coloured paths of the Village Board. Only an order to show things in: no job waits for the one before it.
 * No Minecraft in here ({@code BoardPathTest}).
 */
public enum BoardPath {
    LAND(0xFF4F7F3A, List.of("FARMER", "COOK"), Newcomer.RANCHER, Newcomer.BUTCHER, Newcomer.DRUID),
    CRAFT(0xFFA8622C, List.of("MINER", "LUMBERJACK", "BUILDER"), Newcomer.BLACKSMITH, Newcomer.RELIC_HUNTER, Newcomer.SCULPTOR),
    LIFE(0xFF9A3A3A, List.of("TRADESMAN"), Newcomer.BARD, Newcomer.CLERIC, Newcomer.TEACHER, Newcomer.ENCHANTER),
    SAFETY(0xFF6A4A9A, List.of("GUARD"), Newcomer.ARCHER, Newcomer.CAPTAIN, Newcomer.MAGE);

    private final int color;
    private final List<String> starts;
    private final List<Newcomer> people;

    BoardPath(int color, List<String> starts, Newcomer... people) {
        this.color = color;
        this.starts = starts;
        this.people = List.of(people);
    }

    public int color() { return color; }

    /** The jobs open from the start that this path begins with, by {@code Profession} name. */
    public List<String> starts() { return starts; }

    /** Who stands on it, in order. */
    public List<Newcomer> people() { return people; }

    /** Every job on it is open. */
    public boolean isComplete(Set<Newcomer> open) { return open.containsAll(people); }

    public static BoardPath of(Newcomer who) {
        for (BoardPath path : values()) if (path.people.contains(who)) return path;
        throw new IllegalArgumentException(who + " stands on no path");
    }

    /** By {@code Profession} name; null for a job on no path (an add-on's). */
    @Nullable
    public static BoardPath ofJob(String job) {
        for (BoardPath path : values()) if (path.starts.contains(job)) return path;
        Newcomer who = Newcomer.forJob(job);
        return who == null ? null : of(who);
    }

    @Nullable
    public static BoardPath byName(String name) {
        for (BoardPath path : values()) if (path.name().equals(name)) return path;
        return null;
    }
}
