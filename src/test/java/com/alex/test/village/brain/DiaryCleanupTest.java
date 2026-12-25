package com.alex.test.village.brain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiaryCleanupTest {

    private static final Instant NOW = Instant.parse("2026-12-25T12:00:00Z");
    private static final FileTime CUTOFF = FileTime.from(NOW.minus(Duration.ofDays(14)));

    @TempDir
    Path dir;

    private Path file(String name, int daysOld) throws IOException {
        Path path = dir.resolve(name);
        Files.writeString(path, "x");
        Files.setLastModifiedTime(path, FileTime.from(NOW.minus(Duration.ofDays(daysOld))));
        return path;
    }

    private int clean(Set<String> living) {
        List<String> problems = new ArrayList<>();
        int deleted = DiaryCleanup.deleteUnused(dir, CUTOFF, living, problems);
        assertTrue(problems.isEmpty(), problems.toString());
        return deleted;
    }

    @Test
    void oldBooksOfVillagersNoLongerOnARosterGo() throws IOException {
        Path oldBook = file("aaaaaaaa.book", 20);
        Path newBook = file("bbbbbbbb.book", 3);
        assertEquals(1, clean(Set.of()));
        assertFalse(Files.exists(oldBook));
        assertTrue(Files.exists(newBook));
    }

    @Test
    void aBookOfAVillagerOnARosterStaysHoweverOld() throws IOException {
        UUID living = UUID.fromString("cccccccc-1111-2222-3333-444444444444");
        Path book = file(DiaryCleanup.bookName(living), 400);
        assertEquals(0, clean(Set.of(DiaryCleanup.bookName(living))));
        assertTrue(Files.exists(book));
    }

    @Test
    void villagersOfPausedAndNotYetLoadedVillagesKeepTheirBooks() throws IOException {
        // At world start the running villages list is still empty: the saved lists must count.
        UUID inPending = UUID.fromString("11111111-1111-2222-3333-444444444444");
        UUID inPaused = UUID.fromString("22222222-1111-2222-3333-444444444444");
        Path pendingBook = file(DiaryCleanup.bookName(inPending), 400);
        Path pausedBook = file(DiaryCleanup.bookName(inPaused), 400);
        Path goneBook = file("33333333.book", 400);
        Set<String> living = DiaryCleanup.livingBooks(List.of(Set.of(), Set.of(inPaused), Set.of(inPending)));
        assertEquals(1, clean(living));
        assertTrue(Files.exists(pendingBook));
        assertTrue(Files.exists(pausedBook));
        assertFalse(Files.exists(goneBook));
    }

    @Test
    void withoutTheRostersNoBookGoes() throws IOException {
        Path book = file("dddddddd.book", 400);
        Path log = file("dddddddd.log", 400);
        assertEquals(1, DiaryCleanup.deleteUnused(dir, CUTOFF, null, new ArrayList<>()));
        assertTrue(Files.exists(book));
        assertFalse(Files.exists(log));
    }

    @Test
    void logsKeepTheirRule() throws IOException {
        // The roster does not keep a log: only its age counts, as before.
        Path oldLog = file("eeeeeeee.log", 15);
        Path newLog = file("ffffffff.log", 13);
        assertEquals(1, clean(Set.of("eeeeeeee.book")));
        assertFalse(Files.exists(oldLog));
        assertTrue(Files.exists(newLog));
    }

    @Test
    void crashLeftoversGoAndOtherFilesStay() throws IOException {
        Path bookTmp = file("aaaaaaaa.book.tmp", 0);
        Path logTmp = file("aaaaaaaa.log.tmp", 0);
        Path other = file("notes.txt", 400);
        assertEquals(2, clean(Set.of()));
        assertFalse(Files.exists(bookTmp));
        assertFalse(Files.exists(logTmp));
        assertTrue(Files.exists(other));
    }

    @Test
    void theBookNameMatchesTheOneTheBookIsWrittenTo() {
        UUID id = UUID.fromString("0123abcd-1111-2222-3333-444444444444");
        assertEquals("0123abcd.book", DiaryCleanup.bookName(id));
    }

    @Test
    void aMissingFolderIsNothingToDo() {
        assertEquals(0, DiaryCleanup.deleteUnused(dir.resolve("none"), CUTOFF, Set.of(), new ArrayList<>()));
    }
}
