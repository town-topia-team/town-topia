package com.alex.test.village.brain;

import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LibraryPlanTest {

    @Test
    void neverMoreThanAFifthOfTheVillageButATinyVillageMaySendOne() {
        assertEquals(0, LibraryPlan.villageCap(0));
        assertEquals(1, LibraryPlan.villageCap(3));
        assertEquals(2, LibraryPlan.villageCap(10));
        assertEquals(4, LibraryPlan.villageCap(24));
    }

    @Test
    void theLowestCapWins() {
        // A big village, a small room: the room decides.
        assertEquals(2, LibraryPlan.cap(new LibraryPlan.Limits(100, 2, 50)));
        // A roomy hall with two usable spots: the spots decide.
        assertEquals(2, LibraryPlan.cap(new LibraryPlan.Limits(100, 80, 2)));
        // A small village in a big hall: a fifth of the village.
        assertEquals(2, LibraryPlan.cap(new LibraryPlan.Limits(10, 80, 50)));
        // Somebody else filling the room leaves no place for a reader.
        assertEquals(0, LibraryPlan.cap(new LibraryPlan.Limits(100, -1, 50)));
    }

    @Test
    void mostVisitorsReadButNotAll() {
        Random r = new Random(3);
        Map<LibraryPlan.Action, Integer> counts = new EnumMap<>(LibraryPlan.Action.class);
        for (int i = 0; i < 20_000; i++) {
            counts.merge(LibraryPlan.action(new UUID(r.nextLong(), r.nextLong()), i % 7), 1, Integer::sum);
        }
        assertEquals(0.70, counts.get(LibraryPlan.Action.READ) / 20_000.0, 0.02);
        assertEquals(0.15, counts.get(LibraryPlan.Action.BROWSE) / 20_000.0, 0.02);
        assertEquals(0.15, counts.get(LibraryPlan.Action.SIT_OBSERVE) / 20_000.0, 0.02);
    }

    @Test
    void readersWhoFavourTheLibraryComeOnTopOfTheVillagesShare() {
        // Nine villagers: a fifth is one, and three bookworms come on top.
        assertEquals(4, LibraryPlan.cap(new LibraryPlan.Limits(9, 80, 50, 3)));
        // The room and its spots still hold them back.
        assertEquals(2, LibraryPlan.cap(new LibraryPlan.Limits(9, 80, 2, 3)));
        assertEquals(3, LibraryPlan.cap(new LibraryPlan.Limits(9, 3, 50, 5)));
        // No regulars: the old cap.
        assertEquals(1, LibraryPlan.cap(new LibraryPlan.Limits(9, 80, 50)));
    }
}
