package com.alex.test.village.building;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class OverviewTallyTest {
    @Test
    void splitsVillageAndPlayerItemsInsteadOfSkipping() {
        OverviewTally<String> tally = new OverviewTally<>();
        tally.storage("wheat", 64, true, true);
        tally.storage("wheat", 10, false, true);
        tally.storage("wheat", 5, true, false);
        tally.storage("wheat", 3, false, false);

        int[] wheat = tally.top(10).get(0).getValue();
        assertEquals(69, wheat[OverviewTally.VILLAGE]);
        assertEquals(64, wheat[OverviewTally.ROOM]);
        assertEquals(13, wheat[OverviewTally.PLAYER]);
        assertEquals(10, wheat[OverviewTally.PLAYER_ROOM]);
        assertEquals(0, wheat[OverviewTally.OTHER]);
    }

    @Test
    void otherChestsStayOutOfStorageTotals() {
        OverviewTally<String> tally = new OverviewTally<>();
        tally.storage("bread", 4, true, false);
        tally.other("bread", 20, true);
        tally.other("bread", 7, false);

        assertArrayEquals(new int[] {4, 0, 0, 0, 20, 7}, tally.top(10).get(0).getValue());
    }

    @Test
    void keptItemIsListedWithNothingCounted() {
        OverviewTally<String> tally = new OverviewTally<>();
        tally.keep("cobblestone");
        assertArrayEquals(new int[6], tally.top(10).get(0).getValue());
    }

    @Test
    void villagePilesComeFirstThenTheRestBySize() {
        OverviewTally<String> tally = new OverviewTally<>();
        tally.storage("small", 2, true, false);
        tally.storage("big", 50, true, false);
        tally.storage("players", 500, false, false);
        tally.other("outside", 30, true);
        tally.keep("limited");

        List<Map.Entry<String, int[]>> top = tally.top(10);
        assertEquals(List.of("big", "small", "players", "outside", "limited"),
                top.stream().map(Map.Entry::getKey).toList());
        assertEquals(List.of("big", "small"), tally.top(2).stream().map(Map.Entry::getKey).toList());
    }
}
