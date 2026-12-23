package com.alex.test.village.cartography;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MapHistoryTest {

    @Test
    void lastThirtyDaysAreAllKept() {
        List<Long> days = LongStream.rangeClosed(1, 30).boxed().toList();
        assertEquals(days, MapHistory.keep(days, 30));
    }

    @Test
    void theFirstMapIsNeverThrownAway() {
        List<Long> days = LongStream.rangeClosed(4, 900).boxed().toList();
        List<Long> kept = MapHistory.keep(days, 900);
        assertEquals(4L, kept.get(0));
        assertEquals(900L, kept.get(kept.size() - 1));
        assertTrue(kept.size() <= MapHistory.MOST);
    }

    @Test
    void keepingTwiceKeepsTheSame() {
        List<Long> kept = MapHistory.keep(LongStream.rangeClosed(1, 200).boxed().toList(), 200);
        assertEquals(kept, MapHistory.keep(kept, 200));
    }

    @Test
    void nothingToKeep() {
        assertEquals(List.of(), MapHistory.keep(List.of(), 5));
    }
}
