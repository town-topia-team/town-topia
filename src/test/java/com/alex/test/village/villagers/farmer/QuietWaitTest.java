package com.alex.test.village.villagers.farmer;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When the farmers go and look at ground a player just hoed or planted. */
class QuietWaitTest {
    private final QuietWait<String> wait = new QuietWait<>(20, 100);

    @Test
    void aLookIsDueOneSecondAfterTheLastBlock() {
        wait.note("field", 1000);

        assertEquals(List.of(), wait.due(1019));
        assertEquals(List.of("field"), wait.due(1020));
    }

    /** A row planted block by block costs one look, not one per block. */
    @Test
    void everyNewBlockStartsTheSecondAgain() {
        for (long now = 1000; now <= 1060; now += 10) {
            wait.note("field", now);
            assertEquals(List.of(), wait.due(now + 9));
        }
        assertEquals(List.of("field"), wait.due(1080));
    }

    @Test
    void aPlayerWhoNeverPausesIsLookedAtAfterFiveSeconds() {
        long looked = -1;
        for (long now = 1000; now <= 1200 && looked < 0; now += 5) {
            wait.note("field", now);
            if (!wait.due(now).isEmpty()) looked = now;
        }
        assertEquals(1100, looked);
    }

    @Test
    void aLookIsHandedOutOnce() {
        wait.note("field", 1000);
        wait.due(1020);

        assertEquals(List.of(), wait.due(1500));
    }

    /** Ice that comes and goes beside a field, a machine that pours and scoops: one look every ten seconds is enough. */
    @Test
    void aPlaceThatKeepsChangingRestsBetweenTwoLooks() {
        QuietWait<String> resting = new QuietWait<>(20, 100, 200);
        resting.note("ice", 1000);
        assertEquals(List.of("ice"), resting.due(1020));
        resting.note("ice", 1030);
        resting.note("field", 1030);

        assertEquals(List.of("field"), resting.due(1050));
        assertEquals(List.of(), resting.due(1219));
        assertEquals(List.of("ice"), resting.due(1220));
    }

    /** Told twice of the same ground (the hoe and the block that changed): one look. */
    @Test
    void itKnowsWhatItIsWaitingFor() {
        assertFalse(wait.holds("field"));
        wait.note("field", 1000);
        assertTrue(wait.holds("field"));
        wait.due(1020);
        assertFalse(wait.holds("field"));
    }

    @Test
    void twoPlacesWaitEachForThemselves() {
        wait.note("north", 1000);
        wait.note("south", 1015);

        assertEquals(List.of("north"), wait.due(1020));
        assertEquals(List.of("south"), wait.due(1035));
    }
}
