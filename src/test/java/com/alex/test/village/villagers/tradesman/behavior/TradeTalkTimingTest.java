package com.alex.test.village.villagers.tradesman.behavior;

import com.alex.test.entity.merchant.MerchantTalk;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TradeTalkTimingTest {

    /** One good with both hellos: hello, hello, shows it, "hm?", price, deal, thanks. */
    private static final List<Integer> ONE_GOOD = List.of(54, 46, 58, 54, 46, 82, 54);

    private static List<Integer> none(int lines) {
        return Collections.nCopies(lines, 0);
    }

    @Test
    void aMoveWantsTheLongerClipAndTheJoin() {
        assertEquals(0, TradeTalkTiming.wants(0, 0), "both only listen");
        assertEquals(54, TradeTalkTiming.wants(48, 0));
        assertEquals(46, TradeTalkTiming.wants(0, 40));
        assertEquals(82, TradeTalkTiming.wants(76, 76));
        assertEquals(82, TradeTalkTiming.wants(48, 76));
    }

    @Test
    void theRestIsWhatTheLineDoesNotCover() {
        assertEquals(42, TradeTalkTiming.rest(40, 82));
        assertEquals(6, TradeTalkTiming.rest(40, 46));
        assertEquals(0, TradeTalkTiming.rest(40, 38));
        assertEquals(0, TradeTalkTiming.rest(40, 40));
        assertEquals(22, TradeTalkTiming.rest(28, 50));
        assertEquals(0, TradeTalkTiming.rest(28, 0));
    }

    @Test
    void theNextLineWaitsForTheMoveBeforeIt() {
        List<Integer> pauses = TradeTalkTiming.pauses(40, ONE_GOOD, none(7));
        assertEquals(List.of(0, 14, 6, 18, 14, 6, 42, 14), pauses);
        assertEquals(394, TradeTalkTiming.total(40, pauses));
    }

    @Test
    void aLongerAskedPauseWinsAndAShorterOneIsNotAddedOnTop() {
        List<Integer> pauses = TradeTalkTiming.pauses(40, ONE_GOOD, List.of(0, 9, 18, 0, 0, 0, 0));
        assertEquals(List.of(0, 14, 18, 18, 14, 6, 42, 14), pauses);
        assertEquals(406, TradeTalkTiming.total(40, pauses));
    }

    @Test
    void aQuickLineNeedsMoreRest() {
        List<Integer> pauses = TradeTalkTiming.pauses(28, List.of(54, 0, 50, 54), none(4));
        assertEquals(List.of(0, 26, 0, 22, 26), pauses);
        assertEquals(186, TradeTalkTiming.total(28, pauses));
    }

    @Test
    void theFirstPauseIsTheAskedOne() {
        List<Integer> pauses = TradeTalkTiming.pauses(40, List.of(54), List.of(5));
        assertEquals(List.of(5, 14), pauses, "one line: its own pause, then its rest");
        assertEquals(59, TradeTalkTiming.total(40, pauses));
    }

    @Test
    void aMerchantHasTimeUntilHeLeavesOrTheEveningComes() {
        assertEquals(700, TradeTalkTiming.left(700, 11_000, 12_000));
        assertEquals(1_000, TradeTalkTiming.left(5_000, 11_000, 12_000));
        assertEquals(1_000, TradeTalkTiming.left(Long.MAX_VALUE, 11_000, 12_000), "no leave time set");
        assertEquals(0, TradeTalkTiming.left(5_000, 12_000, 12_000));
        assertEquals(0, TradeTalkTiming.left(5_000, 18_000, 12_000), "at his camp");
        assertEquals(0, TradeTalkTiming.left(-20, 11_000, 12_000), "he should have left by now");
    }

    @Test
    void aTalkHeHasNoTimeForIsNotActedOut() {
        assertTrue(TradeTalkTiming.fits(394, 494));
        assertFalse(TradeTalkTiming.fits(394, 493), "some to spare");
        assertFalse(TradeTalkTiming.fits(0, 0));
    }

    @Test
    void theTwoJoinInStep() {
        assertEquals(6, TradeTalkTiming.JOIN);
        assertEquals(MerchantTalk.JOIN_TICKS, TradeTalkTiming.JOIN);
    }

    @Test
    void anEmptyTalkTakesNoTime() {
        List<Integer> pauses = TradeTalkTiming.pauses(40, List.of(), List.of());
        assertEquals(List.of(0), pauses);
        assertEquals(0, TradeTalkTiming.total(40, pauses));
    }
}
