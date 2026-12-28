package com.alex.test.client;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Client: the tick each villager's running move began on here, for what goes by its clip's clock ({@link CookSmoke},
 * {@link TradeDust}). Out of view and back in the same move, a villager is a new copy that counts its ticks from 0 and
 * plays its clip from the start, but equals the old copy (Minecraft compares entities by number): the old copy's start
 * must not be read for it, nor its entry kept under the old copy, with which it would vanish in the middle of the move.
 */
final class MoveStart<K> {

    /** Per villager: the move's number and the tick it began on. */
    private final Map<K, int[]> started = new WeakHashMap<>();

    /** The tick {@code move} began on; now, if it is new or {@code who} is. Asked once in every tick of the move. */
    int of(K who, int move, int now) {
        int[] start = started.get(who);
        if (start != null && start[0] == move && start[1] < now) return start[1];
        started.remove(who);   // put alone would leave the old copy as the key
        started.put(who, new int[] {move, now});
        return now;
    }

    void forget(K who) {
        if (!started.isEmpty()) started.remove(who);
    }
}
