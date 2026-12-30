package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Act one's clips, made for 60 beats a minute, played to 50. */
class TollerTempoTest {

    @Test
    void theOpeningAndTheRingKeepTheirOwnSpeed() {
        for (TollerAct act : TollerAct.values()) {
            TollerTempo tempo = act.tempo();
            assertEquals(act.beats(2), tempo.real(act.opens()), 1e-9, "it opens on a beat");
            assertEquals(act.closes() - act.opens(), tempo.real(act.closes()) - tempo.real(act.opens()), 1e-9, "as long as ever");
            assertEquals(act.rings() - act.closes(), tempo.real(act.rings()) - tempo.real(act.closes()), 1e-9, "the slowest line still gets there");
            assertEquals(act.beats(4), tempo.real(act.length()), 1e-9);
        }
        assertEquals(20, TollerAct.ONE.closes() - TollerAct.ONE.opens(), "a whole second");
    }

    @Test
    void whatHasToBeSeenComingIsNotSlowed() {
        assertEquals(TollerBlows.FALLS, TollerClip.STRIKE.after(TollerBlows.FALLS), 1e-9);
        assertEquals(TollerBlows.FALLS, TollerClip.BOLT.after(TollerBlows.FALLS), 1e-9);
        for (double t = 0; t <= 12; t++) for (TollerClip clip : new TollerClip[] {TollerClip.CLANG, TollerClip.CLANG_PERFECT}) assertEquals(t, clip.at(t), 1e-9);
    }

    @Test
    void noMoveJumpsOrStandsStill() {
        for (TollerClip clip : TollerClip.values()) {
            double before = 0;
            for (double t = 0.25; t < clip.lasts() - 0.01; t += 0.25) {
                double at = clip.at(t);
                assertTrue(at > before && at - before < 0.2501, clip.id() + " at " + t);
                assertEquals(t, clip.after(at), 1e-9, clip.id());
                before = at;
            }
            assertEquals(clip.loops() ? 0 : clip.ticks(), clip.at(clip.lasts()), 1e-9, clip.id());
            if (clip.act() != TollerAct.ONE) assertEquals(clip.ticks(), clip.lasts(), clip.id());
        }
    }

    @Test
    void hisStepsFallOnTheBeat() {
        assertEquals(2 * TollerAct.ONE.beat(), TollerClip.WALK.lasts());
        assertEquals(TollerAct.ONE.drawn(1), TollerClip.WALK.at(TollerAct.ONE.beat()), 1e-9);
        assertEquals(TollerAct.ONE.drawn(1), TollerClip.WALK.at(7 * TollerAct.ONE.beat()), 1e-9);
        assertEquals(1, TollerAct.TWO.speed(), 0);
    }

    @Test
    void hisLastTollRingsOnABeat() {
        for (TollerClip won : new TollerClip[] {TollerClip.WON, TollerClip.CHAIN_WON, TollerClip.THIRD_WON}) assertEquals(0, won.after(won.wonRings()) % won.act().beat(), 1e-9, won.id());
    }
}
