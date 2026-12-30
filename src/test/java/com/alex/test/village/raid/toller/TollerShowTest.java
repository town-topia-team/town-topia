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
        assertEquals(TollerShow.Blow.CLANG, show.strike(60));
        assertEquals("clang", show.drawn(60));
        assertTrue(show.isForetold());
        show.hear(TollerClip.CLANG, 1055, false, 0, 68);
        assertFalse(show.isForetold());
        assertEquals(8, show.drawnTime(68), 1e-9);
    }

    @Test
    void theServersOtherKindOfClangGoesOnFromWhereItIs() {
        TollerShow show = tolling();
        assertEquals(TollerShow.Blow.CLANG_PERFECT, show.strike(51));
        show.hear(TollerClip.CLANG, 1055, false, 0, 56);
        assertEquals("clang", show.drawn(56));
        assertEquals(5, show.drawnTime(56), 1e-9);
    }

    @Test
    void aBlowTheServerFindsTooEarlyIsAShoveAfterAll() {
        TollerShow show = tolling();
        assertEquals(TollerShow.Blow.CLANG_PERFECT, show.strike(51));
        show.notSo(53);
        assertEquals(TollerClip.TOLL, show.clip());
        assertEquals(TollerShow.Blow.KNOCK, show.strike(60));
    }

    @Test
    void aTollThatWentOnBehindAClangIsMadeUpForOnce() {
        TollerShow show = tolling();
        assertEquals(TollerShow.Blow.CLANG, show.strike(68));
        show.takeBack();
        assertEquals(TollerClip.TOLL, show.clip());
        assertEquals(new TollerShow.CutOff(TollerClip.TOLL, 58, 70), show.takeCutOff(80));
        assertEquals(null, show.takeCutOff(81));
    }

    @Test
    void aTollReplacedWhileAClangWasShownStillRings() {
        TollerShow show = tolling();
        show.strike(68);
        show.hear(TollerClip.IDLE, 1080, false, 0, 91);
        assertEquals(new TollerShow.CutOff(TollerClip.TOLL, 58, TollerClip.TOLL.ticks()), show.takeCutOff(91));
        assertEquals(TollerClip.IDLE, show.clip());
    }

    @Test
    void aSecondBlowBehindAnUnconfirmedClangSaysTheTollsOwnTime() {
        TollerShow show = tolling();
        show.strike(60);
        assertTrue(show.isForetold());
        assertEquals(52, show.sinceBegan(62), 1e-9);
    }

    @Test
    void aConfirmedClangLeavesNothingToMakeUpFor() {
        TollerShow show = tolling();
        show.strike(60);
        show.hear(TollerClip.CLANG, 1055, false, 0, 68);
        assertEquals(null, show.takeCutOff(69));
    }

    @Test
    void anOwnClangNobodyConfirmsIsTakenBack() {
        TollerShow show = tolling();
        show.strike(60);
        show.tick(60 + TollerShow.UNCONFIRMED + 1);
        assertEquals(TollerClip.TOLL, show.clip());
    }

    @Test
    void tooEarlyShovesOnceAndLocksOutUntilTheNextToll() {
        TollerShow show = tolling();
        assertEquals(TollerShow.Blow.SHOVE, show.strike(20));
        assertEquals("shove", show.drawn(25));
        assertEquals("toll", show.drawn(41));
        assertEquals(31, show.drawnTime(41), 1e-9);
        assertEquals(TollerShow.Blow.KNOCK, show.strike(55));
        show.hear(TollerClip.IDLE, 1080, false, 0, 90);
        show.hear(TollerClip.TOLL, 1240, false, 0, 250);
        assertEquals(TollerShow.Blow.CLANG_PERFECT, show.strike(291));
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
        assertEquals(40, show.drawnTime(3), 1e-9);
    }

    @Test
    void theSameWordTwiceChangesNothing() {
        TollerShow show = tolling();
        show.hear(TollerClip.TOLL, 1000, false, 20, 30);
        assertEquals(20, show.drawnTime(30), 1e-9);
    }
}
