package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ThirdRulesTest {

    @Test
    void aTollComesEveryTwelveSeconds() {
        assertEquals(12 * 20, ThirdRules.BEAT * ThirdRules.ROUND);
        int last = -1;
        for (int beat = 0; beat < 300; beat++) {
            if (!ThirdRules.tollsOn(beat)) continue;
            if (last >= 0) assertEquals(ThirdRules.ROUND, beat - last);
            last = beat;
        }
        assertTrue(last > 0);
    }

    /** Nobody stops one: the tenth has rung within the three minutes, from the start or with the head start. */
    @Test
    void leftAloneHeWinsByHisTollsAndNotByTheClock() {
        for (boolean broken : new boolean[] {true, false}) {
            int rang = ThirdRules.startsWith(broken), beat = 0;
            for (; ThirdRules.state(rang, 80, beat * ThirdRules.BEAT) == ThirdRules.State.GOES_ON; beat++)
                if (beat >= ThirdRules.TOLL && ThirdRules.tollsOn(beat - ThirdRules.TOLL)) rang = ThirdRules.rang(rang);
            assertEquals(ThirdRules.TOLLS_TO_WIN, rang);
            assertTrue(beat * ThirdRules.BEAT < ThirdRules.LASTS);
        }
    }

    @Test
    void waitingActTwoOutCostsTwoTolls() {
        assertEquals(0, ThirdRules.startsWith(true));
        assertEquals(2, ThirdRules.startsWith(false));
    }

    @Test
    void oneOpeningTakesOnlySoMuch() {
        assertEquals(85, ThirdRules.left(100, 500, 0, 100, 100, false), 1e-4);
        assertEquals(80, ThirdRules.left(100, 500, 0, 100, 100, true), 1e-4);
        // What was taken already in this opening counts.
        assertEquals(85, ThirdRules.left(88, 500, 20, 100, 100, false), 1e-4);
        assertEquals(85, ThirdRules.left(85, 500, 20, 100, 100, false), 1e-4);
        assertEquals(0, ThirdRules.left(12, 500, 5, 12, 100, false), 1e-4);
        assertEquals(1, ThirdRules.left(12, 500, ThirdRules.OPEN, 12, 100, false), 1e-4);
        // After a perfect one he reels longer than he is open: the cap holds as long as every blow counts in full.
        assertEquals(80, ThirdRules.left(80, 500, ThirdRules.OPEN, 100, 100, true), 1e-4);
        assertEquals(80, ThirdRules.left(90, 500, TollerRules.STAGGER_PERFECT - 1, 100, 100, true), 1e-4);
        assertEquals(1, ThirdRules.left(80, 500, TollerRules.STAGGER_PERFECT, 100, 100, true), 1e-4);
        assertEquals(3, ThirdRules.left(5, 2, 5, 12, 100, true), 1e-4);
    }

    @Test
    void onlyAfterAClangHeCanBeBroughtDown() {
        assertEquals(1, ThirdRules.left(5, 50, -1));
        assertEquals(1, ThirdRules.left(5, 50, ThirdRules.OPEN));
        assertEquals(0, ThirdRules.left(5, 50, 0));
        assertEquals(0, ThirdRules.left(5, 50, ThirdRules.OPEN - 1));
        assertEquals(3, ThirdRules.left(5, 2, -1));
        assertEquals(5, ThirdRules.left(5, -3, 0));
        // Never more than he had.
        assertEquals(0.5F, ThirdRules.left(0.5F, 1, -1));
    }

    @Test
    void broughtDownAtTheTenthTollHeKneels() {
        assertEquals(ThirdRules.State.KNEELS, ThirdRules.state(10, 0, ThirdRules.LASTS));
        assertEquals(ThirdRules.State.WON, ThirdRules.state(10, 1, 0));
        assertEquals(ThirdRules.State.WON, ThirdRules.state(3, 80, ThirdRules.LASTS));
        assertEquals(ThirdRules.State.GOES_ON, ThirdRules.state(9, 80, ThirdRules.LASTS - 1));
    }

    /** No blow under a toll, none cut short by the next one, and a breath between them. */
    @Test
    void hisBlowsKeepOutOfTheTolls() {
        int busy = 0, blows = 0;
        for (int beat = 0; beat < 10 * ThirdRules.ROUND; beat++) {
            boolean tolls = ThirdRules.tollsOn(beat), strikes = ThirdRules.strikesOn(beat);
            assertFalse(tolls && strikes);
            if (tolls || strikes) assertTrue(beat >= busy, "still busy at " + beat);
            if (tolls) busy = beat + ThirdRules.TOLL;
            if (strikes) {
                blows++;
                busy = beat + TollerChainBlows.BEATS + 1;
            }
        }
        assertTrue(blows > 20);
    }

    @Test
    void theBeatIsTheActs() {
        assertEquals(TollerAct.THREE.beat(), ThirdRules.BEAT);
        assertEquals(TollerAct.THREE.length(), ThirdRules.TOLL * ThirdRules.BEAT);
        assertEquals(2 * ThirdRules.BEAT, TollerChainBlows.falls(TollerAct.THREE));
        assertEquals(TollerChainBlows.FALLS, TollerChainBlows.falls(TollerAct.TWO));
    }
}
