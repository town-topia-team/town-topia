package com.alex.test.village.villagers.farmer;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FarmNotesByChunkTest {

    private record Note(int x, int y, int z, Kind kind) implements FarmNotesByChunk.Note {
        String key() {
            return x + "," + y + "," + z;
        }
    }

    /**
     * Chunk after chunk scanned again, as the farm check does: the sorted
     * notes must list what walking all plain notes lists, in the same order.
     */
    @Test
    void sortedNotesAlwaysListWhatThePlainNotesHold() {
        Random random = new Random(7L);
        Map<String, Note> plain = new LinkedHashMap<>();
        FarmNotesByChunk<Note> sorted = new FarmNotesByChunk<>();
        sorted.sortAgain(plain.values());
        for (int step = 0; step < 4000; step++) {
            int chunkX = random.nextInt(5) - 2;
            int chunkZ = random.nextInt(5) - 2;
            long chunk = FarmNotesByChunk.chunkKey(chunkX * 16 + random.nextInt(16), chunkZ * 16 + random.nextInt(16));

            List<Note> expectedOld = plain.values().stream()
                    .filter(note -> note.x() >> 4 == chunkX && note.z() >> 4 == chunkZ).toList();
            assertEquals(expectedOld, sorted.inChunk(chunk), "step " + step);

            Map<String, Note> scanned = new LinkedHashMap<>();
            for (int i = random.nextInt(12); i > 0; i--) {
                Note note = new Note(chunkX * 16 + random.nextInt(16), random.nextInt(4) - 60,
                        chunkZ * 16 + random.nextInt(16), FarmNotesByChunk.Note.Kind.values()[random.nextInt(3)]);
                scanned.put(note.key(), note);
            }
            for (Note old : expectedOld) plain.remove(old.key());
            plain.putAll(scanned);
            sorted.replace(chunk, scanned.values());

            assertEquals(ofKind(plain, FarmNotesByChunk.Note.Kind.LAND), sorted.land(), "step " + step);
            assertEquals(ofKind(plain, FarmNotesByChunk.Note.Kind.WATER), allWater(sorted), "step " + step);
            assertEquals(plain.size(), sorted.size(), "step " + step);
        }
        List<Note> land = sorted.land(), water = allWater(sorted);
        sorted.sortAgain(plain.values());
        assertEquals(land, sorted.land());
        assertEquals(water, allWater(sorted));
    }

    /** The farm check sorts again when the counts differ, so open water has to be counted too. */
    @Test
    void sortingAgainForgetsWhatWasThereAndCountsEveryNote() {
        Note crop = new Note(1, 64, 1, FarmNotesByChunk.Note.Kind.LAND);
        Note lake = new Note(20, 64, 1, FarmNotesByChunk.Note.Kind.OPEN_WATER);
        FarmNotesByChunk<Note> sorted = new FarmNotesByChunk<>();
        assertEquals(0, sorted.size());
        sorted.sortAgain(List.of(crop, lake));
        assertEquals(2, sorted.size());
        assertEquals(List.of(crop), sorted.land());
        assertEquals(List.of(lake), sorted.inChunk(FarmNotesByChunk.chunkKey(20, 1)));

        sorted.sortAgain(List.of(lake));
        assertEquals(1, sorted.size());
        assertEquals(List.of(), sorted.land());
    }

    private static List<Note> ofKind(Map<String, Note> plain, FarmNotesByChunk.Note.Kind kind) {
        return plain.values().stream().filter(note -> note.kind() == kind).toList();
    }

    private static List<Note> allWater(FarmNotesByChunk<Note> sorted) {
        List<Note> water = new ArrayList<>();
        sorted.forEachWaterChunk((chunk, notes) -> water.addAll(notes));
        return water;
    }
}
