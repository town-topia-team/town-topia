package com.alex.test.ui.screen;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DiaryEndTest {

    private static final String WHY = "\tWHY\tWORK_UNREACHABLE\t1\tHELD", SORTED = "\tSORTED\tWORK_UNREACHABLE";

    @Test
    void overForGood() {
        assertEquals(1, DiaryEnd.of(List.of("2000" + WHY, "3500" + SORTED), "WORK_UNREACHABLE"));
        assertEquals(-1, DiaryEnd.of(List.of("2000" + WHY), "WORK_UNREACHABLE"));
        assertEquals(-1, DiaryEnd.of(List.of("2000" + WHY, "3500\tSORTED\tNEEDS_HOE"), "WORK_UNREACHABLE"));
    }

    @Test
    void theLastEndCountsWhenItCameBack() {
        List<String> day = List.of("2000" + WHY, "3500" + SORTED, "8000" + WHY, "10000" + SORTED);
        assertEquals(3, DiaryEnd.of(day, "WORK_UNREACHABLE"));
        assertEquals(-1, DiaryEnd.of(day.subList(0, 3), "WORK_UNREACHABLE"));
    }

    @Test
    void aBedAfterANightOutsideNeedsNoTroubleOnThePage() {
        assertEquals(1, DiaryEnd.of(List.of("10\tDO\tWAKE\tOUTSIDE", "14000\tSORTED\tNO_BED"), "NO_BED"));
    }

    @Test
    void whoIsStillWithTheKidnappers() {
        List<String> day = List.of("5000\tEVENT\tCAUGHT\t-\tFarmer Kel", "5200\tEVENT\tCAUGHT\tCHILD\tMia", "6000\tEVENT\tFREED\t-\tKel\tSteve");
        assertEquals(List.of("Farmer Kel"), DiaryEnd.held(day.subList(0, 1), name -> name));
        assertEquals(List.of("Mia"), DiaryEnd.held(day, name -> name));
        assertEquals(List.of(), DiaryEnd.held(List.of("1\tEVENT\tCAUGHT\t-\tKel", "2\tEVENT\tTAKEN\t-\tFarmer Kel"), name -> name));
        // Somebody else with the end of that name.
        assertEquals(List.of("Mikel"), DiaryEnd.held(List.of("1\tEVENT\tCAUGHT\t-\tMikel", "2\tEVENT\tFREED\t-\tKel"), name -> name));
    }

    @Test
    void howItEndedForWhoWasHeldBefore() {
        List<String> day = List.of("0\tPAST\tHELD\tKel\t1\tFRIEND", "20\tDO\tWAKE\tBED", "3000\tEVENT\tFREED\tFRIEND\tFarmer Kel\tSteve");
        assertEquals(true, DiaryEnd.isOver(day, "Kel", name -> name));
        assertEquals(false, DiaryEnd.isOver(day.subList(0, 2), "Kel", name -> name));
        assertEquals(false, DiaryEnd.isOver(day, "Mikel", name -> name));
    }

    @Test
    void itHasABedFromWhereItWentToSleep() {
        List<String> day = List.of("10\tDO\tWAKE\tOUTSIDE", "11000\tCHOSE\tHOME\tMOOD\t-\tTHERE", "13000\tWHY\tNO_BED\t2\tHELD",
                "14000\tDO\tSLEEP", "14400\tSORTED\tNO_BED");
        assertEquals(3, DiaryEnd.bedFrom(day));
        assertEquals(-1, DiaryEnd.bedFrom(day.subList(0, 4)));
    }
}
