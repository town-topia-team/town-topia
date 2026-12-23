package com.alex.test.village.villagers.farmer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * The farm check's notes sorted by chunk, land apart from water. A village
 * beside a lake notes 50,000 water blocks and 1,500 of anything else, and
 * every redo of its fields used to walk them all several times.
 *
 * <p>The plain notes in {@link FarmerManager} stay the truth and the only
 * thing saved. This is a second view of them, in the same order:
 * {@link #replace} follows a chunk scan, {@link #sortAgain} anything else.
 * Game-independent, for plain JUnit tests.
 */
final class FarmNotesByChunk<N extends FarmNotesByChunk.Note> {

    interface Note {
        /** Open water can neither border nor hydrate a field; no redo looks at it. */
        enum Kind { LAND, WATER, OPEN_WATER }

        int x();

        int z();

        Kind kind();
    }

    /** One chunk's notes: all of them, and which are land or water near land. */
    private static final class ChunkNotes<N extends Note> {
        final List<N> all = new ArrayList<>();
        final List<N> land = new ArrayList<>();
        final List<N> water = new ArrayList<>();

        void add(N note) {
            all.add(note);
            Note.Kind kind = note.kind();
            if (kind == Note.Kind.WATER) water.add(note);
            else if (kind == Note.Kind.LAND) land.add(note);
        }
    }

    private final Map<Long, ChunkNotes<N>> chunks = new LinkedHashMap<>();

    static long chunkKey(int blockX, int blockZ) {
        return ((long) (blockX >> 4) << 32) ^ ((blockZ >> 4) & 0xffffffffL);
    }

    /** Sorts the plain notes from scratch. */
    void sortAgain(Collection<N> plainNotes) {
        chunks.clear();
        // The plain notes come chunk after chunk: look a chunk up only when it changes.
        long lastChunk = 0L;
        ChunkNotes<N> last = null;
        for (N note : plainNotes) {
            long chunk = chunkKey(note.x(), note.z());
            if (last == null || chunk != lastChunk) {
                lastChunk = chunk;
                last = chunks.computeIfAbsent(chunk, ignored -> new ChunkNotes<>());
            }
            last.add(note);
        }
    }

    /** A chunk was scanned again; its notes now come last, as they do in the plain notes. */
    void replace(long chunk, Collection<N> notes) {
        chunks.remove(chunk);
        if (notes.isEmpty()) return;
        ChunkNotes<N> sorted = new ChunkNotes<>();
        for (N note : notes) sorted.add(note);
        chunks.put(chunk, sorted);
    }

    /** How many notes there are; another number than the plain notes have means: sort again. */
    int size() {
        int size = 0;
        for (ChunkNotes<N> notes : chunks.values()) size += notes.all.size();
        return size;
    }

    /** Everything noted in the chunk, open water included. */
    List<N> inChunk(long chunk) {
        ChunkNotes<N> notes = chunks.get(chunk);
        return notes == null ? List.of() : notes.all;
    }

    /** Everything that is not water. */
    List<N> land() {
        List<N> land = new ArrayList<>();
        for (ChunkNotes<N> notes : chunks.values()) land.addAll(notes.land);
        return land;
    }

    void forEachWaterChunk(BiConsumer<Long, List<N>> consumer) {
        chunks.forEach((chunk, notes) -> {
            if (!notes.water.isEmpty()) consumer.accept(chunk, notes.water);
        });
    }
}
