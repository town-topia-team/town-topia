package com.alex.test.village.villagers.farmer;

import java.util.HashMap;
import java.util.Map;

/**
 * Where players are busy in the fields right now. Within about eight blocks of the last touch no farmer hoes or sows
 * until {@link PlayerVisits#QUIET_TICKS} later, so nobody fills the row a player is just about to plant; in the rest of
 * a big field he goes on. Also tells one visit from the next: touches near each other without a pause that long.
 *
 * <p>Kept in squares of four by four blocks. Game-independent, for plain JUnit tests.
 */
final class PlayersAtWork {
    /** Eight blocks. */
    private static final int REACH = 2;

    /** @param began the first tick of the visit, {@code last} its latest touch near here */
    private record Visit(long began, long last) {}

    private final Map<Long, Visit> squares = new HashMap<>();
    /** The latest touch of each visit, by its first tick. */
    private final Map<Long, Long> latest = new HashMap<>();

    private static long square(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    /**
     * A player did something at this spot.
     *
     * @return the first tick of the visit it belongs to
     */
    long touched(long spot, long now) {
        int x = FarmSoilMemory.x(spot) >> 2, z = FarmSoilMemory.z(spot) >> 2;
        Visit here = squares.get(square(x, z));
        long began = here != null && now - here.last() < PlayerVisits.QUIET_TICKS ? here.began() : now;
        for (int dx = -REACH; dx <= REACH; dx++) for (int dz = -REACH; dz <= REACH; dz++) {
            squares.put(square(x + dx, z + dz), new Visit(began, now));
        }
        latest.keySet().removeIf(visit -> now - visit > CropNotes.REMEMBERED_TICKS);
        latest.put(began, now);
        return began;
    }

    /** The last touch of the visit that began at this tick; its beginning when the world was closed since. */
    long lastTouch(long visit) {
        return latest.getOrDefault(visit, visit);
    }

    boolean isBusy(long spot) {
        return !squares.isEmpty() && squares.containsKey(square(FarmSoilMemory.x(spot) >> 2, FarmSoilMemory.z(spot) >> 2));
    }

    /** Frees the places nobody has touched long enough; whether there were any. */
    boolean letGo(long now) {
        return !squares.isEmpty() && squares.values().removeIf(visit -> now - visit.last() >= PlayerVisits.QUIET_TICKS);
    }

    void clear() {
        squares.clear();
        latest.clear();
    }
}
