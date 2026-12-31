package com.alex.test.village.brain;

import com.alex.test.village.brain.DiaryRibbons.Found;
import com.alex.test.village.brain.DiaryRibbons.Kind;
import com.alex.test.village.brain.DiaryRibbons.Ribbon;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiaryRibbonsTest {

    private static List<String> tabs(String... lines) {
        List<String> out = new ArrayList<>();
        for (String line : lines) out.add(line.replace('|', '\t'));
        return out;
    }

    @Test
    void anOrdinaryBookHasNone() {
        assertEquals(DiaryRibbons.NOTHING, DiaryRibbons.of(tabs("3|0|DO|WAKE|BED", "3|900|DO|WORK", "3|9000|BANK|minecraft:wheat|12",
                "3|9000|EVENT|MERCHANT|-", "4|9000|EVENT|DEATH|-|\"Kel\"", "broken")));
    }

    @Test
    void theBestHaulIsADaysWholeCount() {
        Found found = DiaryRibbons.of(tabs("3|9000|BANK|minecraft:wheat|20", "3|9100|BANK|minecraft:wheat|20", "4|9000|BANK|minecraft:wheat|39",
                "5|9000|BANK|minecraft:wheat|40"));
        assertEquals(3, found.bestDay());
        assertEquals(40, found.bestCount());
        assertEquals(List.of(new Ribbon(3, Kind.HAUL, List.of("HAUL\tminecraft:wheat\t40"))), found.ribbons());
        // Too little for a ribbon, enough for the cover.
        Found small = DiaryRibbons.of(tabs("3|9000|BANK|minecraft:wheat|20"));
        assertEquals(3, small.bestDay());
        assertTrue(small.ribbons().isEmpty());
    }

    @Test
    void aBookThatLostPagesKnowsNoBestAndNoFirst() {
        List<String> book = new java.util.ArrayList<>(java.util.Arrays.asList(tabs("3|9000|BANK|minecraft:wheat|60").toArray(new String[0])));
        String chat = "4\t5000\tTALKED\t" + "a".repeat(180) + "\t-";
        for (int i = 0; i * (chat.length() + 1) < DiaryPast.WHOLE_BOOK; i++) book.add(chat);
        Found found = DiaryRibbons.of(book);
        assertEquals(DiaryRibbons.PAGES_LOST, found.came());
        assertEquals(-1, found.bestDay());
        assertTrue(found.ribbons().isEmpty());
    }

    @Test
    void whereItCameFrom() {
        Found joined = DiaryRibbons.of(tabs("3|100|EVENT|JOINED|SELF|\"Kel\"", "4|100|EVENT|JOINED|-|\"Mia\""));
        assertEquals(3, joined.came());
        assertEquals(List.of(new Ribbon(3, Kind.CAME, List.of("CAME"))), joined.ribbons());
        Found born = DiaryRibbons.of(tabs("3|100|EVENT|BIRTH|BABY|\"Ann\"|\"Bo\"", "20|0|EVENT|GREW_UP|SELF|\"Kel\""));
        assertTrue(born.born());
        assertEquals(List.of(Kind.BORN, Kind.GREW), born.ribbons().stream().map(Ribbon::kind).toList());
    }

    @Test
    void oneRaidIsOneRibbon() {
        assertEquals(List.of(new Ribbon(4, Kind.RAID, List.of("RAID_WON"))),
                DiaryRibbons.of(tabs("3|13000|EVENT|RAID|-", "4|10|EVENT|RAID_WON|ASLEEP")).ribbons());
        assertEquals(List.of(new Ribbon(3, Kind.RAID, List.of("RAID_LOST"))),
                DiaryRibbons.of(tabs("3|13000|EVENT|RAID|-", "3|14000|EVENT|RAID_LOST|-")).ribbons());
        // Two raids on two days running.
        assertEquals(2, DiaryRibbons.of(tabs("3|13000|EVENT|RAID|-", "3|14000|EVENT|RAID_WON|-", "4|13000|EVENT|RAID|-", "4|14000|EVENT|RAID_WON|-")).ribbons().size());
    }

    @Test
    void onlyWhomItKnewWell() {
        // By name, without the job the news puts before it; of two that fit the whole one.
        assertEquals(List.of("DIED\tKel Miller"),
                DiaryRibbons.of(tabs("2|0|TALKED|Kel Miller|FRIEND", "2|9|TALKED|Miller|FRIEND", "3|0|EVENT|DEATH|-|\"Farmer Kel Miller\"")).ribbons().get(0).what());
        assertEquals(List.of("TAKEN\t\"Mia\""),
                DiaryRibbons.of(tabs("2|0|TALKED|Kel Miller|FRIEND", "3|0|EVENT|TAKEN|HOUSEMATE|\"Mia\"", "3|1|EVENT|DEATH|-|\"Kel Miller\"")).ribbons().get(0).what());
        assertTrue(DiaryRibbons.of(tabs("3|0|EVENT|DEATH|-|\"Kel Miller\"")).ribbons().isEmpty());
        // A friend needs no chats in the book any more (diary polish round 3); somebody of its own still comes first.
        assertEquals(List.of("DIED\t\"Kel Miller\""), DiaryRibbons.of(tabs("3|0|EVENT|DEATH|FRIEND|\"Kel Miller\"")).ribbons().get(0).what());
        for (List<String> book : List.of(tabs("3|0|EVENT|DEATH|FRIEND|\"Kel\"", "3|9|EVENT|TAKEN|PARENT|\"Mia\""),
                tabs("3|0|EVENT|TAKEN|PARENT|\"Mia\"", "3|9|EVENT|DEATH|FRIEND|\"Kel\""))) {
            assertEquals(List.of("TAKEN\t\"Mia\""), DiaryRibbons.of(book).ribbons().get(0).what());
        }
    }

    @Test
    void theStrongestThingGivesTheColour() {
        Ribbon day = DiaryRibbons.of(tabs("3|0|PLAYER|GIFT|Steve|minecraft:iron_axe|GEAR", "3|50|PLAYER|GIFT|Steve|minecraft:bread|FOOD",
                "3|100|EVENT|RAID|-", "3|200|EVENT|RAID_WON|-", "3|300|HOUSE|MOVED", "3|400|PLAYER|FREED|Steve", "3|500|EVENT|FREED|SELF")).ribbons().get(0);
        assertEquals(Kind.FREED, day.kind());
        assertEquals(List.of("FREED\tSteve", "MOVED"), day.what());
    }

    @Test
    void manyRaidsDoNotPushOutTheRest() {
        List<String> book = tabs("1|0|PLAYER|BED|Steve|NEW", "2|0|EVENT|BIRTH|SELF|\"Ann\"|\"Bo\"|\"Tim\"");
        for (int day = 3; day < 60; day++) book.add(day + "\t13000\tEVENT\tRAID_WON\t-");
        List<Ribbon> ribbons = DiaryRibbons.of(book).ribbons();
        assertEquals(DiaryRibbons.MOST, ribbons.size());
        assertEquals(List.of(Kind.HOME, Kind.CHILD), List.of(ribbons.get(0).kind(), ribbons.get(1).kind()));
        assertEquals("CHILD\t\"Tim\"", ribbons.get(1).what().get(0));
        // The newest raids, oldest first.
        assertEquals(50, ribbons.get(2).day());
        assertEquals(59, ribbons.get(11).day());
    }
}
