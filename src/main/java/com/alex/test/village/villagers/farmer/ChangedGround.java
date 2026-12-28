package com.alex.test.village.villagers.farmer;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The places the game changed a block, written down the moment it happens and worked off by the farmers' next tick.
 * Writing it down is all that happens inside the game's own block change: it may come in the middle of anything, also
 * of a farmer's own work. Past {@code most} places only the chunk is remembered (a hill pasted in by an editor, a
 * village asleep for days). Game-independent, for plain JUnit tests.
 */
final class ChangedGround {
    /** @param pos packed like the game's own {@code BlockPos.asLong} */
    record Place(long pos, GroundChange change) {}

    private final int most;
    private final Map<Long, GroundChange> places = new LinkedHashMap<>();
    private final Set<Long> chunks = new LinkedHashSet<>();

    ChangedGround(int most) {
        this.most = most;
    }

    void note(int x, int y, int z, GroundChange change) {
        long place = FarmSoilMemory.key(x, y, z);
        GroundChange known = places.get(place);
        if (known == null && places.size() >= most) chunks.add(FarmNotesByChunk.chunkKey(x, z));
        else if (known == null || known.compareTo(change) < 0) places.put(place, change);
    }

    boolean isEmpty() {
        return places.isEmpty() && chunks.isEmpty();
    }

    /** The oldest places, at most this many; each is handed out once. */
    List<Place> take(int most) {
        if (places.isEmpty()) return List.of();
        List<Place> taken = new ArrayList<>(Math.min(most, places.size()));
        for (Iterator<Map.Entry<Long, GroundChange>> all = places.entrySet().iterator(); all.hasNext() && taken.size() < most; ) {
            Map.Entry<Long, GroundChange> place = all.next();
            taken.add(new Place(place.getKey(), place.getValue()));
            all.remove();
        }
        return taken;
    }

    /** The chunks with more changes than fit on the list ({@link FarmNotesByChunk#chunkKey}); each is handed out once. */
    List<Long> takeChunks() {
        if (chunks.isEmpty()) return List.of();
        List<Long> taken = List.copyOf(chunks);
        chunks.clear();
        return taken;
    }

    void clear() {
        places.clear();
        chunks.clear();
    }
}
