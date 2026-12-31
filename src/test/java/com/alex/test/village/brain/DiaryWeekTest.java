package com.alex.test.village.brain;

import com.alex.test.village.brain.DiaryRibbons.Kind;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The look back on every seventh page, and the newer kinds of days to remember (diary polish round 7). */
class DiaryWeekTest {

    /** Days {@code from} to {@code to}, each with these lines ({@code |} for tabs, without the day). */
    private static List<String> days(int from, int to, String... lines) {
        List<String> out = new ArrayList<>();
        for (int day = from; day <= to; day++) for (String line : lines) out.add((day + "|" + line).replace('|', '\t'));
        return out;
    }

    private static List<String> tabs(String... lines) {
        List<String> out = new ArrayList<>();
        for (String line : lines) out.add(line.replace('|', '\t'));
        return out;
    }

    private static String week(List<String> book, long day) {
        String past = DiaryPast.of(book, day);
        return past == null || !past.startsWith("0\tPAST\tWEEK\t") ? null : past.substring(12).replace('\t', '|');
    }

    @Test
    void everySeventhPageAndNoOther() {
        List<String> book = days(1, 40, "900|DO|WORK");
        for (int day = 1; day <= 40; day++) {
            if (day > 7 && day % 7 == 1) assertEquals("PAGES", week(book, day));
            else assertNull(week(book, day), "day " + day);
        }
    }

    @Test
    void aWeekWithADayMissingIsNoWeek() {
        List<String> book = days(1, 4, "900|DO|WORK");
        book.addAll(days(6, 9, "900|DO|WORK"));
        assertNull(week(book, 9));
    }

    @Test
    void whatTheWeekHeldTakesTurns() {
        List<String> book = days(1, 60, "900|DO|WORK", "5000|BANK|minecraft:wheat|20", "6000|TALKED|Kel Ashford|FRIEND", "13000|THERE|TAVERN");
        List<String> said = new ArrayList<>();
        for (int day = 8; day <= 36; day += 7) said.add(week(book, day));
        // Page 8 is the first of them; four things are worth a word, the look at the pages among them.
        assertEquals(List.of("HAUL|minecraft:wheat|140", "EVENING|TAVERN|7", "PAGES", "FRIEND|Kel Ashford|7", "HAUL|minecraft:wheat|140"), said);
    }

    @Test
    void onlyTheSevenPagesBeforeCount() {
        List<String> book = days(1, 15, "900|DO|WORK");
        book.addAll(tabs("7|6000|TALKED|Ann|NEW", "8|6000|TALKED|Bo|NEW", "9|6000|TALKED|Cy|NEW", "14|6000|TALKED|Di|NEW", "15|6000|TALKED|Ed|NEW"));
        // Day 15 looks at 8 to 14: Bo, Cy and Di. Two things are worth a word there, and it is the turn of the first.
        assertEquals("MET|3", week(book, 15));
    }

    @Test
    void nobodyWhoDiedOrWasTaken() {
        List<String> book = days(1, 60, "900|DO|WORK", "6000|TALKED|Kel Ashford|-");
        List<String> lost = new ArrayList<>(book);
        // A stranger to the writer: no days of mourning, but no cheerful look back at the chats either.
        lost.addAll(tabs("26|7000|EVENT|DEATH|-|\"Farmer Kel Ashford\""));
        assertEquals("FRIEND|Kel Ashford|7", week(book, 29));
        assertEquals("PAGES", week(lost, 29));
    }

    @Test
    void whatWasHandedBackIsNoHaul() {
        List<String> book = days(1, 8, "0|TRADE|BARD", "900|DO|WORK", "5000|BANK|minecraft:torch|20");
        assertEquals("PAGES", week(book, 8));
    }

    private static List<String> ribbons(List<String> book) {
        List<String> out = new ArrayList<>();
        for (DiaryRibbons.Ribbon ribbon : DiaryRibbons.of(book).ribbons()) out.add(ribbon.day() + " " + ribbon.kind() + " " + String.join(" + ", ribbon.what()).replace('\t', '|'));
        return out;
    }

    @Test
    void aNewJobIsOneTheBookSawBegin() {
        // Every page names its job; taken away and given back is no change.
        assertEquals(List.of("6 JOB JOB|MINER"), ribbons(tabs("3|0|TRADE|FARMER", "4|0|TRADE|FARMER", "4|100|TRADE|NONE", "5|0|TRADE|FARMER", "6|0|TRADE|MINER", "7|0|TRADE|MINER")));
        // Its first job, for somebody who came while the book was there; not for one the book knows nothing about.
        assertEquals(List.of("3 CAME CAME", "4 JOB JOB|COOK"), ribbons(tabs("3|0|EVENT|JOINED|SELF|\"Kel\"", "3|5|TRADE|NONE", "4|0|TRADE|COOK")));
        assertTrue(ribbons(tabs("3|5|TRADE|NONE", "4|0|TRADE|COOK")).isEmpty());
        assertTrue(ribbons(tabs("3|0|TRADE|CHILD", "4|0|TRADE|NONE")).isEmpty());
    }

    @Test
    void savedFreeAgainAndAFriend() {
        assertEquals(List.of("2 FRIEND FRIEND|Kel Ashford", "5 BACK BACK|Kel Ashford"),
                ribbons(tabs("1|0|TALKED|Kel Ashford|NEW", "1|9|TALKED|Mia|FRIEND", "2|0|TALKED|Kel Ashford|FRIEND", "3|0|TALKED|Mia|FRIEND",
                        "5|0|EVENT|FREED|-|\"Farmer Kel Ashford\"", "6|0|EVENT|FREED|-|\"Somebody Else\"")));
        // Somebody of its own before a friend, whichever came first; the day it was saved itself comes after that.
        assertEquals(List.of("5 BACK BACK|\"Ann\" + SAVED|Tim"),
                ribbons(tabs("5|0|EVENT|FREED|CHILD|\"Ann\"", "5|1|EVENT|FREED|FRIEND|\"Bo\"", "5|2|MOMENT|SAVED|Tim")));
        assertEquals(List.of("5 FREED FREED|Steve + BACK|\"Ann\""), ribbons(tabs("5|0|PLAYER|FREED|Steve", "5|0|EVENT|FREED|SELF", "5|9|EVENT|FREED|HOUSEMATE|\"Ann\"")));
    }

    @Test
    void theHundredthPage() {
        assertTrue(ribbons(days(1, 99, "0|DO|WAKE|BED")).isEmpty());
        assertEquals(List.of("100 PAGES PAGES|100"), ribbons(days(1, 199, "0|DO|WAKE|BED", "5|DO|WORK")));
        assertEquals(Kind.PAGES, DiaryRibbons.of(days(1, 250, "0|DO|WAKE|BED")).ribbons().get(0).kind());
        assertEquals(200, DiaryRibbons.of(days(1, 250, "0|DO|WAKE|BED")).ribbons().get(0).day());
    }

    /** What stands at waking must not vanish when it begins to rain, or when a record haul is put away. */
    @Test
    void theLookBackStaysAllDay() {
        List<String> book = days(1, 14, "900|DO|WORK", "5000|BANK|minecraft:cobblestone|40");
        List<String> page = tabs("15|10|DO|WAKE|BED", "15|900|DO|WORK", "15|3000|FELT|RAIN", "15|5000|BANK|minecraft:cobblestone|90", "15|5200|ATE|minecraft:bread");
        String first = null;
        for (String line : page) {
            book.add(line);
            String said = week(book, 15);
            if (first == null) first = said;
            assertEquals(first, said, line);
        }
        assertEquals("HAUL|minecraft:cobblestone|280", first);
    }

    /** Pages from before books said the job: the one the book names first counts, as on the page itself. */
    @Test
    void oldPagesKnowTheJobFromLaterOnes() {
        List<String> book = days(1, 15, "900|DO|WORK", "5000|BANK|minecraft:wheat|60");
        assertEquals("HAUL|minecraft:wheat|420", week(book, 15));
        List<String> cook = new ArrayList<>(book);
        cook.addAll(tabs("16|0|TRADE|COOK", "16|900|DO|WORK"));
        assertEquals("PAGES", week(cook, 15));
    }

    /** A new raid this afternoon must not change what stands under this morning. */
    @Test
    void aNewRaidLeavesTheOldOnesWeek() {
        List<String> book = days(1, 8, "900|DO|WORK");
        book.addAll(tabs("1|13000|EVENT|RAID|-", "1|14000|EVENT|RAID_WON|-"));
        assertEquals("0|PAST|RAID|7", DiaryPast.of(book, 8).replace('\t', '|'));
        book.addAll(tabs("8|9000|EVENT|RAID|-"));
        assertEquals("0|PAST|RAID|7", DiaryPast.of(book, 8).replace('\t', '|'));
    }

    /** One of two who are close comes home, the other is dead: the page must know both. */
    @Test
    void oneHeldAndOneLost() {
        List<String> book = days(1, 3, "900|DO|WORK");
        book.addAll(tabs("2|6000|EVENT|DEATH|PARENT|\"Anna Reed\"", "2|7000|EVENT|CAUGHT|CHILD|\"Tim Reed\"", "3|9000|EVENT|FREED|CHILD|\"Tim Reed\""));
        assertEquals("0|PAST|HELD|\"Tim Reed\"|1|CHILD|LOST", DiaryPast.of(book, 3).replace('\t', '|'));
        List<String> alone = days(1, 3, "900|DO|WORK");
        alone.addAll(tabs("2|7000|EVENT|CAUGHT|CHILD|\"Tim Reed\"", "3|9000|EVENT|FREED|CHILD|\"Tim Reed\""));
        assertEquals("0|PAST|HELD|\"Tim Reed\"|1|CHILD", DiaryPast.of(alone, 3).replace('\t', '|'));
    }
}
