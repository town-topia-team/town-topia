package com.alex.test.ui.screen.mayor;

import com.alex.test.ui.screen.mayor.BoardGuests.Knows;
import com.alex.test.ui.screen.mayor.BoardGuests.Who;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BoardGuestsTest {

    private static final List<Who> PEOPLE = List.of(
            new Who(0, false, List.of(new Knows("FARMER", 20))),
            new Who(1, true, List.of(new Knows("COOK", 30))),
            new Who(2, false, List.of(new Knows("MINER", 25), new Knows("COOK", 4))),
            new Who(3, false, List.of()),
            new Who(4, false, List.of(new Knows("GUARD", 28))),
            new Who(5, false, List.of(new Knows("COOK", 9))));

    @Test
    void whoAPosterAsksForComesFirst() {
        assertEquals(List.of(4, 2, 0, 5, 3, 1), BoardGuests.order(PEOPLE, List.of()));
        assertEquals(List.of(5, 2, 4, 0, 3, 1), BoardGuests.order(PEOPLE, List.of("COOK")));
    }

    @Test
    void theWantedJobIsShownFirst() {
        assertEquals("MINER", BoardGuests.jobs(PEOPLE.get(2).knows(), List.of()).get(0).job());
        assertEquals("COOK", BoardGuests.jobs(PEOPLE.get(2).knows(), List.of("COOK")).get(0).job());
        assertEquals(2, BoardGuests.jobs(PEOPLE.get(2).knows(), List.of("COOK")).size());
    }

    @Test
    void countsAndFindsTheBest() {
        assertEquals(3, BoardGuests.count(PEOPLE, "COOK"));
        assertEquals(1, BoardGuests.best(PEOPLE, "COOK"));
        assertEquals(0, BoardGuests.count(PEOPLE, "MAGE"));
        assertEquals(-1, BoardGuests.best(PEOPLE, "MAGE"));
    }

    @Test
    void pages() {
        assertEquals(1, BoardGuests.pages(0));
        assertEquals(1, BoardGuests.pages(5));
        assertEquals(2, BoardGuests.pages(6));
    }
}
