package com.alex.test.village.brain;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GreetPaceTest {

    /** A village's own gap, as in NoticePlayers. */
    private static final int GAP = 80;

    /** The ticks at which one player is greeted, somebody always wanting to, from {@code from} to {@code to}. */
    private static List<Long> crowd(GreetPace pace, long from, long to) {
        List<Long> at = new ArrayList<>();
        long next = from;
        for (long now = from; now < to; now += 5) {
            if (now < next || !pace.may(now)) continue;
            pace.greeted(now);
            next = now + GAP;
            at.add(now);
        }
        return at;
    }

    @Test
    void theFirstThreeComeAsBefore() {
        assertEquals(List.of(1000L, 1080L, 1160L), crowd(new GreetPace(), 1000, 1400));
    }

    @Test
    void thenOneEveryFifteenSeconds() {
        List<Long> at = crowd(new GreetPace(), 1000, 1000 + 20 * 60 * 10);
        for (int i = 3; i < at.size(); i++) assertEquals(300, at.get(i) - at.get(i - 1), "greeting " + i);
        assertTrue(at.size() > 40 && at.size() <= 43, "ten minutes in a crowd: " + at.size());
    }

    @Test
    void aQuietMinuteAndItIsAsBefore() {
        GreetPace pace = new GreetPace();
        List<Long> at = crowd(pace, 0, 2000);
        long last = at.get(at.size() - 1), again = last + 1200;
        assertEquals(List.of(again, again + 80, again + 160), crowd(pace, again, again + 400));
    }

    @Test
    void notQuietForAWholeMinuteIsStillACrowd() {
        GreetPace pace = new GreetPace();
        List<Long> at = crowd(pace, 0, 2000);
        long again = at.get(at.size() - 1) + 1195;
        assertEquals(List.of(again), crowd(pace, again, again + 295));
    }

    @Test
    void theNodAfterAWaitOnceInFiveMinutes() {
        GreetPace.Nod nod = new GreetPace.Nod();
        assertTrue(nod.may(50));
        nod.nodded(50);
        assertFalse(nod.may(50 + 240));
        assertFalse(nod.may(50 + 5999));
        assertTrue(nod.may(50 + 6000));
    }

    @Test
    void aNewWorldBeginsAtTickZero() {
        assertTrue(new GreetPace().may(0));
        assertTrue(new GreetPace.Nod().may(0));
    }
}
