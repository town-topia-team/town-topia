package com.alex.test.village.cartography;

import com.alex.test.village.cartography.MapTrip.Goal;
import com.alex.test.village.cartography.MapTrip.Stage;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MapTripTest {

    private static final UUID PLAYER = new UUID(1, 1), WHO = new UUID(2, 2), BODY = new UUID(3, 3);

    private static MapTrip away(long now, long due) {
        MapTrip trip = new MapTrip();
        trip.order(Goal.VILLAGE, PLAYER);
        trip.leave(WHO, BODY, "Aldo", 7L, 8L, now, due);
        return trip;
    }

    @Test void aTripIsOrderedThenGoneThenHome() {
        MapTrip trip = new MapTrip();
        assertEquals(Stage.HOME, trip.stage());
        trip.order(Goal.VILLAGE, PLAYER);
        assertEquals(Stage.ORDERED, trip.stage());
        trip.leave(WHO, BODY, "Aldo", 7L, 8L, 1_000L, 50_000L);
        assertTrue(trip.isAway(WHO));
        assertFalse(trip.isAway(PLAYER));
        trip.searched(new int[] {300, -900});
        MapTrip.Find find = trip.comeBack(5);
        assertNotNull(find);
        assertEquals(300, find.x());
        assertEquals("Aldo", find.finder());
        assertEquals(Stage.HOME, trip.stage());
        assertFalse(trip.isAway(WHO));
        assertEquals(find.id(), trip.last().find());
    }

    @Test void nothingFoundLeavesNoMark() {
        MapTrip trip = away(0, 10);
        trip.searched(null);
        assertNull(trip.comeBack(3));
        assertTrue(trip.finds().isEmpty());
        assertEquals(0, trip.last().find());
    }

    @Test void onlyAnOrderCanBeCalledOff() {
        MapTrip trip = away(0, 10);
        trip.callOff();
        assertEquals(Stage.AWAY, trip.stage());
        MapTrip early = new MapTrip();
        early.order(Goal.PORTAL, PLAYER);
        early.callOff();
        assertEquals(Stage.HOME, early.stage());
    }

    @Test void heComesBackByDaylight() {
        long due = MapTrip.dueAt(9_000L, 2, 4_000);
        assertEquals(2 * MapTrip.DAY + 4_000, due);
        MapTrip trip = away(9_000L, due);
        assertFalse(trip.isBack(due - 1));
        assertTrue(trip.isBack(due));
        // Held up until the evening: next morning, or a day later under a clock that stands still.
        assertFalse(trip.isBack(2 * MapTrip.DAY + 14_000));
        assertTrue(trip.isBack(3 * MapTrip.DAY + 600));
        assertTrue(trip.isBack(due + MapTrip.DAY));
    }

    @Test void restingMakesTheTripLonger() {
        MapTrip trip = away(0, 1_000);
        trip.rested(5_000);
        assertFalse(trip.isBack(1_000));
        assertTrue(trip.isBack(6_000));
    }

    @Test void theOneWhoIsGoneEndsIt() {
        MapTrip trip = away(0, 10);
        assertFalse(trip.forget(PLAYER));
        assertTrue(trip.forget(WHO));
        assertEquals(Stage.HOME, trip.stage());
    }

    @Test void aPlaceIsKnownOnce() {
        MapTrip trip = away(0, 10);
        trip.searched(new int[] {1_000, 1_000});
        MapTrip.Find find = trip.comeBack(1);
        assertTrue(trip.knows(Goal.VILLAGE, 1_050, 960, 64));
        assertFalse(trip.knows(Goal.OUTPOST, 1_050, 960, 64));
        assertFalse(trip.knows(Goal.VILLAGE, 1_100, 1_000, 64));
        assertTrue(trip.mapTaken(find.id()));
        assertTrue(trip.find(find.id()).mapTaken());
        assertFalse(trip.mapTaken(99));
    }

    @Test void aBrokenSaveIsHome() {
        MapTrip trip = new MapTrip();
        trip.restore(Stage.AWAY, Goal.VILLAGE, PLAYER, null, null, "", 0, 0, 0, 0, false, null, List.of(), null);
        assertEquals(Stage.HOME, trip.stage());
        trip.restore(Stage.AWAY, Goal.VILLAGE, PLAYER, WHO, BODY, "Aldo", 1, 2, 3, 4, true, new int[] {5, 6}, List.of(), null);
        assertTrue(trip.isAway(WHO));
        assertTrue(trip.found());
        assertEquals(5, trip.foundX());
    }
}
