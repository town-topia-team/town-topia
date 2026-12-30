package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class TollerMemoryTest {

    private final Random dice = new Random(7);

    @Test
    void noRaidIsLikeTheOneBefore() {
        TollerMemory memory = new TollerMemory();
        double side = Double.NaN;
        int fog = -1;
        TollerClip opened = null;
        boolean rained = false;
        for (int raid = 0; raid < 500; raid++) {
            int step = 1 + Math.min(6, raid);
            double from = memory.side(dice.nextDouble());
            if (raid > 0) assertTrue(TollerMemory.between(from, side) >= 70, "another side");
            TollerClip opens = memory.opens(step, dice.nextDouble());
            if (raid == 0) assertEquals(TollerClip.TOLL, opens);
            else assertNotEquals(opened, opens);
            if (step < TollerOrder.HUSH_FROM) assertNotEquals(TollerClip.HUSH, opens);
            if (step < TollerOrder.GRAVE_FROM) assertNotEquals(TollerClip.GRAVE, opens);
            int now = memory.rises(from, dice.nextDouble());
            assertNotEquals(fog, now);
            boolean rains = memory.brings(step, dice.nextDouble());
            assertFalse(rains && rained);
            assertFalse(rains && step == 1);
            fog = now;
            side = from;
            opened = opens;
            rained = rains;
            memory.ends(raid % 2 == 0);
        }
    }

    @Test
    void hisFirstWordsTellHowItEnded() {
        TollerMemory memory = new TollerMemory();
        assertEquals(TollerMemory.Line.FIRST, memory.line(0));
        memory.stopped(TollerClip.CHAIN_WAVE, "Somebody");
        memory.ends(true);
        assertEquals(TollerMemory.Line.KNOWS_HAND, memory.line(0));
        assertEquals("Somebody", memory.hand());
        memory.stopped(TollerClip.WAVE, null);
        memory.ends(true);
        assertEquals(TollerMemory.Line.BEATEN, memory.line(0));
        memory.ends(false);
        assertEquals(TollerMemory.Line.HAS_ONE, memory.line(2));
        assertEquals(TollerMemory.Line.WON, memory.line(0));
        memory.ends(true);
        memory.ends(true);
        assertEquals(TollerMemory.Line.BEATEN_OFTEN, memory.line(0));
        assertEquals(TollerMemory.TORN_MOST, memory.torn());
    }

    @Test
    void theTollStoppedMostIsTheOneHeFears() {
        TollerMemory memory = new TollerMemory();
        assertNull(memory.feared());
        memory.stopped(TollerClip.CHAIN_WAVE, null);
        memory.stopped(TollerClip.WAVE, null);
        memory.stopped(TollerClip.THIRD_TOLL, null);
        assertNull(memory.feared(), "not before it is over");
        memory.ends(true);
        assertEquals(TollerClip.WAVE, memory.feared());
        memory.stopped(TollerClip.GRAVE, null);
        memory.calledOff();
        assertEquals(TollerClip.WAVE, memory.feared());
    }

    @Test
    void aSavedWorldKnowsItAll() {
        TollerMemory memory = new TollerMemory(), again = new TollerMemory();
        memory.rises(123, 0.6);
        memory.opens(4, 0.9);
        memory.stopped(TollerClip.HUSH, "One");
        memory.ends(true);
        memory.stopped(TollerClip.GRAVE, "Two");
        again.load(memory.save(), memory.saveHands());
        assertArrayEquals(memory.save(), again.save());
        assertEquals(memory.saveHands(), again.saveHands());
        assertEquals(TollerClip.HUSH, again.feared());
        again.load(new int[0], "");
        assertEquals("One", again.hand());
    }

    @Test
    void aSideInTheWestIsKeptToo() {
        TollerMemory memory = new TollerMemory(), again = new TollerMemory();
        memory.rises(-90, 0.6);
        again.load(memory.save(), memory.saveHands());
        assertEquals(270, again.save()[6], 1);
    }
}
