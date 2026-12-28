package com.alex.test.village.brain;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The players one villager has had around: on how many days, and when last. Who is about every day gets quieter greetings,
 * who was away for days a big one ({@link NoticeChoice}). Saved with the villager.
 *
 * <p>No Minecraft types in here: it is unit tested (AcquaintancesTest).
 */
public final class Acquaintances {

    /** From the so manyth day on they are old friends; and away for so many days is long. */
    public static final int FRIEND = 7, LONG = 3;
    /** On a big server: more than so many it does not keep, who was away longest goes. */
    static final int KEEPS = 100;

    public record Days(int count, long last) {}

    private final Map<UUID, Days> days = new HashMap<>();

    /** {@code player} is near on {@code day}; returns whether they were away for long. */
    public boolean near(UUID player, long day) {
        Days was = days.get(player);
        if (was != null && was.last == day) return false;
        days.put(player, new Days(was == null ? 1 : was.count + 1, day));
        if (days.size() > KEEPS) days.entrySet().stream().min(java.util.Comparator.comparingLong(e -> e.getValue().last)).map(Map.Entry::getKey).ifPresent(days::remove);
        return was != null && day - was.last >= LONG;
    }

    public boolean friend(UUID player) {
        Days was = days.get(player);
        return was != null && was.count >= FRIEND;
    }

    public Map<UUID, Days> all() {
        return days;
    }

    public void put(UUID player, int count, long last) {
        days.put(player, new Days(Math.max(1, count), last));
    }

    public void clear() {
        days.clear();
    }
}
