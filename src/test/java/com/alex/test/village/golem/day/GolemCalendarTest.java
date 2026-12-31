package com.alex.test.village.golem.day;

import com.alex.test.village.golem.day.GolemCalendar.Game;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GolemCalendarTest {

    @Test
    void everyTenDaysAndTheNextGoodOneWhenItCouldNotBe() {
        GolemCalendar days = new GolemCalendar();
        assertFalse(days.isDue(500));
        days.begin(3);
        days.begin(9);                                  // the first golem counts, not the second
        assertFalse(days.isDue(12));
        assertTrue(days.isDue(13));
        assertTrue(days.isDue(20));                     // still waiting for a good one
        days.held(20);
        assertFalse(days.isDue(29));
        assertTrue(days.isDue(30));
    }

    @Test
    void notOnTheDayOfARaidNorAfterIt() {
        GolemCalendar days = new GolemCalendar();
        assertFalse(days.isTiredOfRaiders(0));
        assertTrue(days.sawRaid(5));
        assertFalse(days.sawRaid(5));
        assertTrue(days.isTiredOfRaiders(5));
        assertTrue(days.isTiredOfRaiders(6));
        assertFalse(days.isTiredOfRaiders(7));
    }

    @Test
    void theGamesTakeTurnsWhenBothCanBePlayed() {
        GolemCalendar days = new GolemCalendar();
        days.begin(0);
        assertEquals(Game.TUG, days.choose(10, true, true));
        assertEquals(Game.SNOW, days.choose(10, false, true));
        assertNull(days.choose(10, false, false));
        days.announce(10, Game.TUG);
        assertEquals(Game.TUG, days.choose(10, true, true));        // what was said stays
        assertNull(days.choose(10, false, true));                   // and is not swapped for the other
        days.putOff();
        assertEquals(Game.SNOW, days.choose(11, true, true));       // the one that could not be held does not stand in the other's way
        assertEquals(Game.TUG, days.choose(11, true, false));
        days.announce(11, Game.SNOW);
        days.held(11);
        assertEquals(Game.TUG, days.choose(21, true, true));
        GolemCalendar again = new GolemCalendar(days.next(), days.raid(), days.announced(), days.played(), days.toldNoRoom(), days.last().name());
        assertEquals(Game.TUG, again.choose(21, true, true));
        assertNull(new GolemCalendar(3, -1, -1, 0, false, "").last());
    }

    @Test
    void noRoomIsToldOnceUntilOneWasHeld() {
        GolemCalendar days = new GolemCalendar();
        days.begin(0);
        assertTrue(days.tellNoRoom());
        assertFalse(days.tellNoRoom());
        days.held(12);
        assertTrue(days.tellNoRoom());
    }
}
