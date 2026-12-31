package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TollerShowTest {

    private static TollerShow tolling() {
        TollerShow show = new TollerShow();
        show.hear(TollerClip.TOLL, 1000, false, 1, 10);
        return show;
    }

    @Test
    void anOwnClangShowsAtOnceAndRunsOnWhenConfirmed() {
        TollerShow show = tolling();
        assertEquals(TollerShow.Blow.CLANG, show.strike(68));
        assertEquals("clang", show.drawn(68));
        assertTrue(show.isForetold());
        show.hear(TollerClip.CLANG, 1063, false, 0, 76);
        assertFalse(show.isForetold());
        assertEquals(8, show.drawnTime(76), 1e-9);
    }

    @Test
    void withRingingEarsNoBlowCountsAndNothingIsSpoiltForTheNext() {
        TollerShow show = tolling();
        show.rings(true);
        assertEquals(TollerShow.Blow.KNOCK, show.strike(20), "too early: no shove either, it is lost anyway");
        assertEquals(TollerShow.Blow.KNOCK, show.strike(59));
        assertEquals(TollerClip.TOLL, show.clip(), "the toll is shown on");
        show.rings(false);
        show.hear(TollerClip.IDLE, 1096, false, 0, 107);
        show.hear(TollerClip.TOLL, 1300, false, 0, 310);
        assertEquals(TollerShow.Blow.CLANG_PERFECT, show.strike(360));
    }

    @Test
    void theServersOtherKindOfClangGoesOnFromWhereItIs() {
        TollerShow show = tolling();
        assertEquals(TollerShow.Blow.CLANG_PERFECT, show.strike(59));
        show.hear(TollerClip.CLANG, 1063, false, 0, 64);
        assertEquals("clang", show.drawn(64));
        assertEquals(5, show.drawnTime(64), 1e-9);
    }

    @Test
    void aBlowTheServerFindsTooEarlyIsAShoveAfterAll() {
        TollerShow show = tolling();
        assertEquals(TollerShow.Blow.CLANG_PERFECT, show.strike(59));
        show.notSo(61);
        assertEquals(TollerClip.TOLL, show.clip());
        assertEquals(TollerShow.Blow.KNOCK, show.strike(68));
    }

    @Test
    void aTollThatWentOnBehindAClangIsMadeUpForOnce() {
        TollerShow show = tolling();
        assertEquals(TollerShow.Blow.CLANG, show.strike(76));
        show.takeBack();
        assertEquals(TollerClip.TOLL, show.clip());
        assertEquals(new TollerShow.CutOff(TollerClip.TOLL, 58, TollClock.RINGS), show.takeCutOff(83));
        assertEquals(null, show.takeCutOff(84));
    }

    @Test
    void aTollReplacedWhileAClangWasShownStillRings() {
        TollerShow show = tolling();
        show.strike(76);
        show.hear(TollerClip.IDLE, 1096, false, 0, 107);
        assertEquals(new TollerShow.CutOff(TollerClip.TOLL, 58, TollerClip.TOLL.ticks()), show.takeCutOff(107));
        assertEquals(TollerClip.IDLE, show.clip());
    }

    @Test
    void aSecondBlowBehindAnUnconfirmedClangSaysTheTollsOwnTime() {
        TollerShow show = tolling();
        show.strike(68);
        assertTrue(show.isForetold());
        assertEquals(60, show.sinceBegan(70), 1e-9);
    }

    @Test
    void aConfirmedClangLeavesNothingToMakeUpFor() {
        TollerShow show = tolling();
        show.strike(68);
        show.hear(TollerClip.CLANG, 1063, false, 0, 76);
        assertEquals(null, show.takeCutOff(77));
    }

    @Test
    void anOwnClangNobodyConfirmsIsTakenBack() {
        TollerShow show = tolling();
        show.strike(68);
        assertTrue(show.isForetold());
        show.tick(68 + TollerShow.UNCONFIRMED + 1);
        assertEquals(TollerClip.TOLL, show.clip());
    }

    @Test
    void tooEarlyShovesOnceAndLocksOutUntilTheNextToll() {
        TollerShow show = tolling();
        assertEquals(TollerShow.Blow.SHOVE, show.strike(20));
        assertEquals("shove", show.drawn(25));
        assertEquals("toll", show.drawn(41));
        assertEquals(TollerAct.ONE.tempo().clip(31), show.drawnTime(41), 1e-9);
        assertEquals(TollerShow.Blow.KNOCK, show.strike(55));
        show.hear(TollerClip.IDLE, 1080, false, 0, 90);
        show.hear(TollerClip.TOLL, 1240, false, 0, 250);
        assertEquals(TollerShow.Blow.CLANG_PERFECT, show.strike(299));
    }

    @Test
    void aShoveIsOverBeforeTheOpening() {
        assertTrue(TollerMath.SHOVE_UNTIL + TollerClip.SHOVE_TICKS - TollerClip.SHOVE_FROM <= TollClock.OPENS);
        TollerShow show = tolling();
        assertEquals(TollerShow.Blow.SHOVE, show.strike(45));
        assertEquals("toll", show.drawn(46));
    }

    @Test
    void whoComesByLaterJoinsInTheMiddle() {
        TollerShow show = new TollerShow();
        show.hear(TollerClip.CLANG_PERFECT, 1000, false, 40, 3);
        assertEquals(TollerClip.CLANG_PERFECT.at(40), show.drawnTime(3), 1e-9);
    }

    @Test
    void theSameWordTwiceChangesNothing() {
        TollerShow show = tolling();
        show.hear(TollerClip.TOLL, 1000, false, 20, 30);
        assertEquals(TollerAct.ONE.tempo().clip(20), show.drawnTime(30), 1e-9);
    }
}
