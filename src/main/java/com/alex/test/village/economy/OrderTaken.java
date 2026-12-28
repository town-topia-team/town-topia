package com.alex.test.village.economy;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What of one village's ready orders was taken out of storage, told from one look at the storage rooms to the next. Only
 * what really left them counts: a room that is not back yet after loading, or whose door is off, looks empty too, and
 * used to close every ready order. In memory only. No Minecraft types, so {@code OrderTakenTest} plays it.
 */
public final class OrderTaken {
    /** After this long with the same rooms and none broken, what is still missing was taken while one of them was away. */
    static final long CALM_TICKS = 12000;

    /** The rooms of the last look; null when they could not all be seen. */
    @Nullable private Set<UUID> rooms;
    private long since;
    private boolean calm;
    private final Map<Object, Integer> last = new HashMap<>();

    /**
     * Begins a look.
     *
     * @param inSight the storage rooms, or null while one of the village's cannot be looked into
     * @param whole   no other storage room of the village is broken: what is missing may lie in that one
     */
    public void look(@Nullable Set<UUID> inSight, boolean whole, long now) {
        if (inSight == null || inSight.isEmpty()) {
            rooms = null;
            last.clear();
        } else if (!inSight.equals(rooms)) {
            rooms = Set.copyOf(inSight);
            since = now;
            last.clear();
        }
        if (!whole) since = now;
        calm = rooms != null && now - since >= CALM_TICKS;
    }

    /**
     * How many of {@code ready} the player has taken since the last look. Ask once a look for each thing.
     *
     * @param ready  how many of it wait in storage for the player
     * @param stored how many of it lie there, the village's own included
     */
    public int taken(Object what, int ready, int stored) {
        if (rooms == null) return 0;
        Integer before = last.put(what, stored);
        int missing = Math.max(0, ready - stored);
        if (calm) return missing;
        return before == null ? 0 : Math.min(missing, Math.max(0, before - stored));
    }
}
