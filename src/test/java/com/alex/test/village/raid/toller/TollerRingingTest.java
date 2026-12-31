package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TollerRingingTest {

    private static final UUID ANNA = new UUID(0, 1), BEN = new UUID(0, 2);

    @Test
    void aBlowCostsTheNextTollAndOnlyThatOne() {
        TollerRinging ears = new TollerRinging();
        assertEquals(TollerRinging.Costs.NEXT, ears.hit(ANNA, false));
        assertTrue(ears.rings(ANNA));
        assertFalse(ears.loses(ANNA), "no toll is on yet");
        ears.begins();
        assertTrue(ears.loses(ANNA));
        assertFalse(ears.loses(BEN), "the other one can still strike");
        assertEquals(Set.of(ANNA), ears.ends());
        assertFalse(ears.rings(ANNA));
        ears.begins();
        assertFalse(ears.loses(ANNA));
    }

    @Test
    void neverTwoTollsRunning() {
        TollerRinging ears = new TollerRinging();
        ears.hit(ANNA, false);
        assertEquals(TollerRinging.Costs.NOTHING, ears.hit(ANNA, false), "hit twice before it");
        ears.begins();
        assertEquals(TollerRinging.Costs.NOTHING, ears.hit(ANNA, true), "hit while it is on");
        ears.ends();
        assertEquals(TollerRinging.Costs.NOTHING, ears.hit(ANNA, false), "hit right after it");
        ears.begins();
        assertFalse(ears.loses(ANNA));
        assertEquals(TollerRinging.Costs.THIS, ears.hit(ANNA, true), "that one was free, so this one may cost again");
    }

    @Test
    void aBlowWhileATollIsOnCostsThatOne() {
        TollerRinging ears = new TollerRinging();
        ears.begins();
        assertEquals(TollerRinging.Costs.THIS, ears.hit(ANNA, true));
        assertTrue(ears.loses(ANNA));
        ears.ends();
        assertFalse(ears.rings(ANNA));
        ears.begins();
        assertFalse(ears.loses(ANNA));
    }

    @Test
    void theFallingBellCostsTheOneAfterIt() {
        TollerRinging ears = new TollerRinging();
        ears.begins();
        // The bell that struck them down sticks in the ground now: that one they may still strike.
        assertEquals(TollerRinging.Costs.NEXT, ears.hit(ANNA, false));
        assertFalse(ears.loses(ANNA));
        ears.ends();
        assertTrue(ears.rings(ANNA));
        ears.begins();
        assertTrue(ears.loses(ANNA));
    }

    @Test
    void theEndIsSaidOnce() {
        TollerRinging ears = new TollerRinging();
        assertEquals(Set.of(), ears.ends());
        ears.hit(ANNA, false);
        ears.begins();
        assertEquals(Set.of(ANNA), ears.ends());
        assertEquals(Set.of(), ears.ends());
        assertEquals(Set.of(), ears.all());
    }

    @Test
    void theDeadAndAnotherActHearWell() {
        TollerRinging ears = new TollerRinging();
        ears.hit(ANNA, false);
        ears.hit(BEN, false);
        ears.forget(ANNA);
        assertEquals(Set.of(BEN), ears.all());
        ears.clear();
        ears.begins();
        assertFalse(ears.loses(BEN));
    }

    @Test
    void theSaveKeepsAllOfIt() {
        TollerRinging ears = new TollerRinging(), again = new TollerRinging();
        ears.hit(ANNA, false);
        ears.begins();
        ears.hit(BEN, false);
        again.goOn(ears.next(), ears.last(), ears.isOver());
        assertTrue(again.loses(ANNA));
        assertFalse(again.loses(BEN));
        assertTrue(again.rings(BEN));
        ears.ends();
        again.goOn(ears.next(), ears.last(), ears.isOver());
        assertFalse(again.rings(ANNA));
        assertEquals(TollerRinging.Costs.NOTHING, again.hit(ANNA, false), "still not two running");
    }

    @Test
    void notAtHisFirstVisit() {
        assertFalse(TollerHarder.rings(1));
        for (int step = 2; step <= TollerSteps.LAST; step++) assertTrue(TollerHarder.rings(step));
    }
}
