package com.alex.test.village.brain;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** Honest diary round 4: news heard on waking, the housemates, and a week after a loss. */
class DiaryNewsRulesTest {

    // --- News that waits for the morning ---

    @Test
    void theEndOfAKidnappingReplacesItsBeginning() {
        List<String> held = DiaryHeard.with(List.of(), "CAUGHT\t-\t\"Kel\"");
        held = DiaryHeard.with(held, "BIRTH\t-\t\"Ann\"\t\"Bo\"");
        assertEquals(List.of("BIRTH\t-\t\"Ann\"\t\"Bo\"", "FREED\t-\t\"Kel\"\t\"Steve\""), DiaryHeard.with(held, "FREED\t-\t\"Kel\"\t\"Steve\""));
        assertEquals(List.of("CAUGHT\t-\t\"Kel\"", "BIRTH\t-\t\"Ann\"\t\"Bo\"", "TAKEN\t-\t\"Mia\""), DiaryHeard.with(held, "TAKEN\t-\t\"Mia\""));
        assertEquals(List.of("BIRTH\t-\t\"Ann\"\t\"Bo\"", "DEATH\t-\t\"Kel\""), DiaryHeard.with(held, "DEATH\t-\t\"Kel\""));
    }

    @Test
    void theSameNewsOnceAndTheOldestGoFirst() {
        List<String> held = new ArrayList<>();
        for (int i = 0; i < 20; i++) held = DiaryHeard.with(held, "BUILDING\t-\t\"House " + i / 2 + "\"");
        assertEquals(DiaryHeard.MOST, held.size());
        assertEquals("BUILDING\t-\t\"House 9\"", held.get(held.size() - 1));
    }

    // --- Housemates ---

    private static Map<String, String> here(String... names) {
        Map<String, String> here = new LinkedHashMap<>();
        for (String name : names) here.put("id-" + name, name);
        return here;
    }

    @Test
    void aNewHouseIsToldOnce() {
        DiaryHousemates.Look first = DiaryHousemates.look(false, Set.of(), here("Kel", "Mia", "Bo"), Set.of(), Long.MAX_VALUE);
        assertEquals(List.of("SHARE", "3", "Kel", "Mia"), first.line());
        DiaryHousemates.Look next = DiaryHousemates.look(true, first.known(), here("Kel", "Mia", "Bo"), Set.of(), 1);
        assertEquals(List.of(), next.line());
    }

    @Test
    void whoMovesInIsNamedOnce() {
        Set<String> known = Set.of("id-Kel");
        DiaryHousemates.Look joined = DiaryHousemates.look(true, known, here("Kel", "Mia"), Set.of(), 1);
        assertEquals(List.of("JOINED", "1", "Mia"), joined.line());
        // Gone and back again: known already.
        DiaryHousemates.Look gone = DiaryHousemates.look(true, joined.known(), here("Kel"), Set.of(), 2);
        assertEquals(List.of(), DiaryHousemates.look(true, gone.known(), here("Kel", "Mia"), Set.of(), 3).line());
    }

    @Test
    void itsOwnChildIsNoLodger() {
        DiaryHousemates.Look born = DiaryHousemates.look(true, Set.of(), here("Baby"), Set.of("id-Baby"), 9);
        assertEquals(List.of(), born.line());
        assertTrue(born.known().contains("id-Baby"));
        assertEquals(List.of("SHARE", "1", "Baby"), DiaryHousemates.look(false, Set.of(), here("Baby"), Set.of("id-Baby"), 9).line());
    }

    @Test
    void movingBackAndForthIsNotToldEveryNight() {
        DiaryHousemates.Look moved = DiaryHousemates.look(false, Set.of("id-Kel"), here("Mia"), Set.of(), 1);
        assertEquals(List.of(), moved.line());
        assertEquals(Set.of("id-Mia"), moved.known());
        assertEquals(List.of("SHARE", "1", "Mia"), DiaryHousemates.look(false, Set.of(), here("Mia"), Set.of(), 3).line());
    }

    @Test
    void aloneInTheHouse() {
        assertEquals(List.of(), DiaryHousemates.look(false, Set.of(), here(), Set.of(), Long.MAX_VALUE).line());
    }

    // --- A week after a loss ---

    private static List<String> book(int from, int to, String... more) {
        List<String> lines = new ArrayList<>();
        for (int day = from; day <= to; day++) lines.add(day + "\t0\tDO\tWAKE\tBED");
        lines.addAll(List.of(more));
        return lines;
    }

    @Test
    void aFriendIsRememberedAWeekLater() {
        String chat = "8\t5000\tTALKED\tKel Miller\tFRIEND";
        String died = "10\t7000\tEVENT\tDEATH\t-\t{\"translate\":\"x\",\"with\":[\"Farmer\",\"Kel Miller\"]}";
        assertEquals("0\tPAST\tGRIEF\t\"Kel Miller\"\t7", DiaryPast.of(book(5, 17, chat, died), 17));
        assertNull(DiaryPast.of(book(5, 16, chat, died), 16));
        assertNull(DiaryPast.of(book(5, 18, chat, died), 18));
    }

    @Test
    void aStrangerIsNot() {
        String chat = "8\t5000\tTALKED\tKel Miller\t-";
        String died = "10\t7000\tEVENT\tDEATH\t-\t\"Kel Miller\"";
        assertNull(DiaryPast.of(book(5, 17, chat, died), 17));
        assertNull(DiaryPast.of(book(5, 17, "8\t5000\tTALKED\tKel Mill\tFRIEND", died), 17));
    }

    @Test
    void somebodyOfItsHouseAlwaysIs() {
        String chat = "8\t5000\tTALKED\tAnn Reed\tFRIEND", other = "10\t6000\tEVENT\tDEATH\t-\t\"Ann Reed\"";
        String taken = "10\t7000\tEVENT\tTAKEN\tCHILD\t\"Bo Miller\"";
        assertEquals("0\tPAST\tGONE\t\"Bo Miller\"\t7", DiaryPast.of(book(5, 17, chat, other, taken), 17));
    }

    @Test
    void whoWasAwayDoesNotCountTheDays() {
        List<String> lines = book(5, 10, "10\t7000\tEVENT\tDEATH\tPARENT\t\"Kel\"");
        lines.add("17\t0\tDO\tWAKE\tBED");
        assertNull(DiaryPast.of(lines, 17));
    }

    @Test
    void wholeWordsOnly() {
        assertTrue(DiaryPast.names("{\"with\":[\"Al\"]}", "Al"));
        assertTrue(DiaryPast.names("Alder and Al", "Al"));
        assertFalse(DiaryPast.names("Farmer Alder", "Al"));
        assertFalse(DiaryPast.names("Farmer Al Reed", "Al"));
    }

    @Test
    void newsIsAboutTheWholeName() {
        List<String> everybody = List.of("Kel", "Kel Ashford", "Ashford", "Farmer");
        assertTrue(DiaryPast.isAbout("Farmer Kel", "Kel", everybody));
        assertTrue(DiaryPast.isAbout("Farmer Kel Ashford", "Kel Ashford", everybody));
        for (String other : List.of("Kel", "Ashford", "Farmer")) assertFalse(DiaryPast.isAbout("Farmer Kel Ashford", other, everybody));
        assertFalse(DiaryPast.isAbout("Farmer Kel", null, everybody));
        assertFalse(DiaryPast.isAbout("Farmer Kel", " ", everybody));
    }
}
