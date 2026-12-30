package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TollerFallTest {

    private static final double[] SPOT = {4, 1, 15};

    private static double[] at(TollerClip clip, double time) {
        return TollerFall.place(clip, time, TollerMath.bell(clip.id(), time, 0), SPOT);
    }

    private static double off(double[] a, double[] b) {
        return Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]));
    }

    @Test
    void itLiesWhereTheShadowWasForAsLongAsItCanBeStruck() {
        for (double t = TollerFall.FALLS; t <= TollerFall.OUT; t += 0.5) assertEquals(0, off(at(TollerClip.CHAIN_FALL, t), SPOT), 1.0e-9);
        assertTrue(at(TollerClip.CHAIN_FALL, TollerFall.FALLS - 3)[1] > 4, "seen in the air just before");
        assertEquals(0, TollerFall.dark(TollerFall.FALLS));
        assertTrue(TollerFall.dark(TollerFall.FALLS - 1) > 0.9);
        assertEquals(40, TollerFall.FALLS - TollerFall.SHADOW, "two seconds of shadow");
        assertEquals(20, TollerFall.FALLS - TollerFall.AIMED, "it falls where they stood a second before");
    }

    @Test
    void itNeverJumps() {
        for (TollerClip clip : new TollerClip[] {TollerClip.CHAIN_FALL, TollerClip.CHAIN_CLANG, TollerClip.CHAIN_CLANG_PERFECT, TollerClip.CHAIN_BEATEN}) {
            double[] before = at(clip, 0);
            for (double t = 0.5; t <= clip.ticks(); t += 0.5) {
                double[] now = at(clip, t);
                assertTrue(off(before, now) < 2.6, clip.id() + " at " + t + ": " + off(before, now));
                before = now;
            }
            assertEquals(0, off(at(clip, clip.ticks()), TollerMath.bell(clip.id(), clip.ticks(), 0)), 1.0e-9);
        }
        assertEquals(0, off(at(TollerClip.CHAIN_CLANG, 0), SPOT), 1.0e-9);
    }

    @Test
    void threeSecondsAndTheFirstQuarterPerfect() {
        TollerWindow window = TollerFall.WINDOW;
        assertEquals(60, window.closes() - window.opens());
        assertEquals(TollClock.Verdict.EARLY, TollClock.judge(window, 44.9, TollClock.Swing.PLAIN));
        assertEquals(TollClock.Verdict.PERFECT, TollClock.judge(window, 45, TollClock.Swing.PLAIN));
        assertEquals(TollClock.Verdict.PERFECT, TollClock.judge(window, 59.9, TollClock.Swing.PLAIN));
        assertEquals(TollClock.Verdict.IN, TollClock.judge(window, 60, TollClock.Swing.PLAIN));
        assertEquals(TollClock.Verdict.LATE, TollClock.judge(window, 105, TollClock.Swing.PLAIN));
        assertTrue(window.rings() + TollClock.WORD_LEAVES < TollerClip.CHAIN_FALL.ticks());
    }

    @Test
    void aSlowLineHasJustAsLong() {
        for (int delay : new int[] {0, 100, 250}) {
            int in = 0;
            for (double t = 0; t < 120; t += 0.25) {
                TollClock.Verdict verdict = TollClock.judge(TollerFall.WINDOW, TollClock.shownThere(t, delay), TollClock.Swing.PLAIN);
                if (verdict == TollClock.Verdict.IN || verdict == TollClock.Verdict.PERFECT) in++;
            }
            assertEquals(240, in, delay + " ms");
        }
    }

    @Test
    void theScreenAndTheServerSeeTheSameBlow() {
        TollerShow show = new TollerShow();
        show.hear(TollerClip.CHAIN_FALL, 7, false, 0, 100);
        assertEquals(TollerShow.Blow.KNOCK, show.strike(130), "still in the air: nothing is spoilt");
        assertEquals(TollerShow.Blow.CLANG_PERFECT, show.strike(150));
        assertEquals(TollerClip.CHAIN_CLANG_PERFECT, show.clip());
        show.takeBack();
        assertEquals(TollerShow.Blow.CLANG, show.strike(170));
    }

    @Test
    void everyThirdRoundIsOneWithItAndTheTollComesRightAfter() {
        TollerPace pace = new TollerPace(0, TollerAct.TWO);
        for (int round = 1; round <= 9; round++) {
            // The first is under way when act two begins.
            if (round > 1) pace.setOff();
            assertEquals(round % 3 == 0, pace.fallsNow(), "round " + round);
        }
        pace.fell();
        assertTrue(pace.isRoundOver());
        assertEquals(TollerAct.TWO.beats(TollerPace.WALK_BEATS), TollerClip.CHAIN_FALL.ticks());
        TollerPace again = new TollerPace(0, TollerAct.TWO);
        again.goOn(pace.state()[0], pace.state()[1], pace.state()[2], pace.state()[3] != 0);
        assertArrayEquals(pace.state(), again.state());
    }
}
