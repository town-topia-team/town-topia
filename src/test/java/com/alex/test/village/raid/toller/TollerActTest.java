package com.alex.test.village.raid.toller;

import com.alex.test.village.raid.toller.TollClock.Verdict;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TollerActTest {

    @Test
    void actOneKeepsItsClipsAndGoesToASlowerBeat() {
        TollerAct one = TollerAct.ONE;
        assertEquals(24, one.beat());
        assertEquals(20, one.drawn(1));
        assertEquals(80, one.length());
        assertEquals(40, one.opens());
        assertEquals(45, one.perfectUntil(), 0);
        assertEquals(60, one.closes());
        assertEquals(65, one.rings());
        assertEquals(24, one.shoveUntil(), 0);
        for (double t = 0; t <= 110; t += 0.25) for (boolean first : new boolean[] {false, true}) {
            assertEquals(TollClock.judge(t, first), TollClock.judge(one, t, first ? TollClock.Swing.FIRST : TollClock.Swing.PLAIN));
            assertEquals(TollClock.clipTime(t, first), TollClock.clipTime(one, t, first ? TollClock.Swing.FIRST : TollClock.Swing.PLAIN), 0);
        }
    }

    @Test
    void actTwoHasTheSameTollFaster() {
        TollerAct two = TollerAct.TWO;
        assertEquals(Verdict.EARLY, TollClock.judge(two, 29.99, TollClock.Swing.PLAIN));
        assertEquals(Verdict.PERFECT, TollClock.judge(two, 30, TollClock.Swing.PLAIN));
        assertEquals(Verdict.PERFECT, TollClock.judge(two, 33.7, TollClock.Swing.PLAIN));
        assertEquals(Verdict.IN, TollClock.judge(two, 33.75, TollClock.Swing.PLAIN));
        assertEquals(Verdict.IN, TollClock.judge(two, 44.99, TollClock.Swing.PLAIN));
        assertEquals(Verdict.LATE, TollClock.judge(two, 45, TollClock.Swing.PLAIN));
        assertEquals(-2, TollClock.missedBy(two, 28, TollClock.Swing.PLAIN), 1e-9);
        assertEquals(3, TollClock.missedBy(two, 48, TollClock.Swing.PLAIN), 1e-9);
    }

    @Test
    void theOpeningIsMovedByTheLineAndNeverMadeLonger() {
        for (TollerAct act : TollerAct.values()) for (double delay : new double[] {0, 100, 250}) {
            int open = 0;
            double lastGood = 0;
            for (double seen = 0; seen < act.beats(4); seen += 0.25) {
                double arrives = seen + TollClock.WORD_LEAVES + delay / 50;
                Verdict verdict = TollClock.judge(act, TollClock.settle(seen, TollClock.shownThere(arrives, delay)), TollClock.Swing.PLAIN);
                if (verdict != Verdict.PERFECT && verdict != Verdict.IN) continue;
                open++;
                lastGood = arrives;
            }
            assertEquals(4 * act.drawn(1), open, act + " at " + delay + " ms");
            // The server rings one tick (WORD_LEAVES) after it: every good blow is there before.
            assertTrue(lastGood < act.tempo().real(act.rings()) + TollClock.WORD_LEAVES, act + " at " + delay + " ms");
        }
    }

    @Test
    void theFirstTollRunsOnWithoutAJumpInBothActs() {
        for (TollerAct act : TollerAct.values()) for (double t = 0; t <= act.beats(5); t += 0.25) {
            assertEquals(t, TollClock.elapsedAt(act, TollClock.clipTime(act, t, TollClock.Swing.FIRST), TollClock.Swing.FIRST), 1e-9);
        }
    }

    @Test
    void aShoveIsOverBeforeTheOpeningInBothActs() {
        for (TollerAct act : TollerAct.values()) {
            assertTrue(act.shoveUntil() > 0);
            assertTrue(act.shoveUntil() + TollerClip.SHOVE_TICKS - TollerClip.SHOVE_FROM <= act.opens());
        }
    }

    @Test
    void aDefendersTrueBlowFallsInTheOpeningAndAFalseOneAfterTheToll() {
        for (TollerAct act : TollerAct.values()) {
            TollClock.Swing plain = TollClock.Swing.PLAIN;
            int spread = act.drawn(1) * 11 / 20;
            for (double at : new double[] {act.perfectUntil() + 1, act.perfectUntil() + spread}) {
                assertEquals(Verdict.IN, TollClock.judge(act, Math.round(TollClock.elapsedAt(act, at, plain)), plain));
            }
        }
    }

    @Test
    void eachActWalksToItsOwnBeat() {
        TollerPace pace = new TollerPace(1007, TollerAct.TWO);
        assertTrue(pace.isBeat(1007));
        assertTrue(pace.isBeat(1007 + 7 * 15));
        assertFalse(pace.isBeat(1007 + 20));
    }

    @Test
    void everyMoveOnTheMarchIsWholeBeatsOfItsAct() {
        for (TollerClip clip : TollerClip.values()) {
            // He stands, or reels from a blow that fell between two beats: then he waits for the next one. After the end nothing follows.
            if (clip == TollerClip.IDLE || clip.isStruck() && clip.act() == TollerAct.ONE || clip.isStruck() && clip.kin() != TollerClip.BEATEN || clip == TollerClip.WON) continue;
            // Going under and coming up keep their own speed: only both together are whole beats.
            int lasts = clip == TollerClip.SINK || clip == TollerClip.RISE ? TollerClip.SINK.lasts() + TollerClip.RISE.lasts() : clip.lasts();
            assertEquals(0, lasts % clip.act().beat(), clip.id());
        }
    }
}
