package com.alex.test.ui.screen;

import com.alex.test.ui.screen.DiaryEvening.State;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DiaryEveningTest {

    private static State of(String choice, String... later) {
        List<String> entries = new java.util.ArrayList<>(List.of("500\tDO\tWORK", "11000\tCHOSE\t" + choice));
        entries.addAll(List.of(later));
        return DiaryEvening.of(entries, 1);
    }

    @Test
    void onlyAPlanUntilItIsThere() {
        assertEquals(State.GOING, of("TAVERN\tMOOD\t-\tTHERE"));
        // Setting out is not being there.
        assertEquals(State.GOING, of("TAVERN\tMOOD\t-\tTHERE", "11100\tDO\tEVENING_TAVERN"));
        assertEquals(State.THERE, of("TAVERN\tMOOD\t-\tTHERE", "11100\tDO\tEVENING_TAVERN", "11600\tTHERE\tTAVERN"));
        assertEquals(State.GOING, of("BARD\tMOOD\t-\tTHERE"));
        assertEquals(State.THERE, of("BARD\tMOOD\t-\tTHERE", "12100\tTHERE\tBARD"));
    }

    @Test
    void neverGotThere() {
        assertEquals(State.MISSED, of("LIBRARY\tMOOD\t-\tTHERE", "14000\tNOT_THERE\tLIBRARY"));
        // It never writes both for one evening; were it so, the evening's last word counts.
        assertEquals(State.MISSED, of("LIBRARY\tMOOD\t-\tTHERE", "11600\tTHERE\tLIBRARY", "14000\tNOT_THERE\tLIBRARY"));
        assertEquals(State.GOING, of("LIBRARY\tMOOD\t-\tTHERE", "11600\tTHERE\tTAVERN"));
    }

    @Test
    void oldPagesKnowOnlyThatItSetOut() {
        assertEquals(State.THERE, of("TAVERN\tMOOD\t-", "11100\tDO\tEVENING_TAVERN"));
        assertEquals(State.THERE, of("LIBRARY\tMOOD\t-", "11100\tDO\tLIBRARY"));
        assertEquals(State.THERE, of("BARD\tMOOD\t-"));
        // Straight to bed: it played nothing.
        assertEquals(State.MISSED, of("BARD\tMOOD\t-", "11100\tDO\tSLEEP\tBED"));
        assertEquals(State.GOING, of("VISIT\tMOOD\t-"));
    }

    @Test
    void whatCameBeforeTheChoiceDoesNotCount() {
        List<String> entries = List.of("4000\tDO\tLIBRARY", "11000\tCHOSE\tLIBRARY\tMOOD\t-");
        assertEquals(State.GOING, DiaryEvening.of(entries, 1));
    }

    @Test
    void homeAndAnEarlyNight() {
        assertEquals(State.GOING, of("HOME\tMOOD\t-\tTHERE"));
        assertEquals(State.THERE, of("HOME\tMOOD\t-\tTHERE", "11400\tDO\tEVENING_HOME"));
        assertEquals(State.THERE, of("HOME\tMOOD\t-\tTHERE", "13000\tDO\tSLEEP\tBED"));
        assertEquals(State.THERE, of("EARLY_NIGHT\tEARLY\t-\tTHERE"));
    }
}
