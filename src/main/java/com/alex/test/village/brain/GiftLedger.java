package com.alex.test.village.brain;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Who put the player-made tools, armour and food in the storage chests (docs/features/village-life/2026-12-28-honest-diary.plan.md
 * round 3). A giver is known only while everything of that thing in the chest came from one player: as soon as that is not
 * certain any more (it was there before, somebody else added to it) the entry goes and nobody is named.
 *
 * <p>In memory only: after a restart a gift is simply not told. No Minecraft types in here: it is unit tested (GiftLedgerTest).
 *
 * @param <P> a chest (both halves of a double one are one place)
 * @param <I> a kind of thing
 */
final class GiftLedger<P, I> {

    /** On a big server: the oldest entries go. */
    static final int KEEPS = 2_000;

    private record Key<P, I>(P place, I item) {}

    /** {@code count}: at most so many of it lie there. */
    private record Entry(UUID giver, String name, int count) {}

    private final Map<Key<P, I>, Entry> entries = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key<P, I>, Entry> eldest) {
            return size() > KEEPS;
        }
    };

    boolean isEmpty() {
        return entries.isEmpty();
    }

    void clear() {
        entries.clear();
    }

    /**
     * A player closed the chest. {@code put}: how many of it they put in (below 0: took out, 0: neither);
     * {@code have}: how many lie there now.
     */
    void closed(P place, I item, UUID player, String name, int put, int have) {
        Key<P, I> key = new Key<>(place, item);
        Entry was = entries.get(key);
        if (put > 0) {
            int known = was != null && was.giver.equals(player) ? was.count : 0;
            keep(key, player, name, known + put, have);
        } else if (was != null) {
            keep(key, was.giver, was.name, was.count + put, have);
        }
    }

    /** Somebody who is no player at a chest (a villager putting a tool back) added some: whose they are is not known. */
    void added(P place, I item) {
        entries.remove(new Key<>(place, item));
    }

    /** A villager took {@code count} of it and {@code left} lie there still: who gave it, or null when that is not certain. */
    @Nullable
    String taken(P place, I item, int count, int left) {
        Key<P, I> key = new Key<>(place, item);
        Entry was = entries.get(key);
        if (was == null) return null;
        if (was.count < count + left) {
            entries.remove(key);
            return null;
        }
        keep(key, was.giver, was.name, left, left);
        return was.name;
    }

    /** {@code known} of the {@code have} are this player's: all of them, or the entry goes. */
    private void keep(Key<P, I> key, UUID giver, String name, int known, int have) {
        if (have <= 0 || known < have) entries.remove(key);
        else entries.put(key, new Entry(giver, name, have));
    }
}
