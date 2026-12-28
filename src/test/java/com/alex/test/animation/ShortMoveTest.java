package com.alex.test.animation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ShortMoveTest {

    @Test
    void theNumberSaysWhichAndWhen() {
        for (long time : new long[]{0, 1, 77_777, 33_554_431L, 33_554_432L, 5_000_000_000L})
            for (ShortMove move : ShortMove.values()) {
                int stamp = move.stamp(time);
                assertNotEquals(0, stamp);
                assertEquals(move, ShortMove.fresh(stamp, time));
                assertEquals(move, ShortMove.fresh(stamp, time + 9));
                assertNull(ShortMove.fresh(stamp, time + 40), "came into view late");
            }
        assertNull(ShortMove.fresh(0, 100));
    }

    @Test
    void whoIsInViewBeginsWhateverTheClocksSay() {
        int stamp = ShortMove.WON_ARMS.stamp(1000);
        assertEquals(ShortMove.WON_ARMS, ShortMove.begins(stamp, 1040, 200), "this game's clock runs ahead of a slow server's");
        assertEquals(ShortMove.WON_ARMS, ShortMove.begins(stamp, 960, 200));
        assertNull(ShortMove.begins(stamp, 1040, 1), "came into view late");
        assertEquals(ShortMove.WON_ARMS, ShortMove.begins(stamp, 1002, 1));
        assertNull(ShortMove.begins(0, 1000, 200));
    }

    @Test
    void whoWasWalkingStopsForItAndIsNotTakenToWalkOff() {
        for (int since = 0; since <= 10; since++) assertFalse(ShortMove.walksOff(since, 0), "its legs still swing out");
        assertTrue(ShortMove.walksOff(20, 0), "it walks on");
        assertFalse(ShortMove.walksOff(20, 5));
    }

    @Test
    void theSameMoveAgainIsAnotherNumber() {
        assertNotEquals(ShortMove.NOD.stamp(100), ShortMove.NOD.stamp(180));
    }

    @Test
    void theNumberSaysTheHandToo() {
        for (ShortMove move : ShortMove.values())
            for (boolean right : new boolean[]{false, true}) {
                int stamp = move.stamp(5_000_000_123L, right);
                assertEquals(right, ShortMove.right(stamp));
                assertEquals(move, ShortMove.fresh(stamp, 5_000_000_125L));
            }
        assertEquals("notice_big_r", ShortMove.BIG.clip(false, true));
        assertEquals("notice_big_r_sit", ShortMove.BIG.clip(true, true));
        assertEquals("notice_nod", ShortMove.NOD.clip(false, true), "none for the other hand");
        assertTrue(ShortMove.values().length < 255, "room in the number");
    }

    @Test
    void noTwoQuiteTheSame() {
        float slow = 2, quick = 0, little = 2, big = 0;
        for (long time = 1000; time < 3000; time += 7) {
            int stamp = ShortMove.BIG.stamp(time);
            float pace = ShortMove.BIG.pace(stamp), size = ShortMove.BIG.size(stamp);
            slow = Math.min(slow, pace);
            quick = Math.max(quick, pace);
            little = Math.min(little, size);
            big = Math.max(big, size);
            int lasts = ShortMove.BIG.lasts(stamp, ShortMove.BLEND);
            assertTrue(lasts * pace >= ShortMove.BLEND + ShortMove.BIG.ticks - 0.01 && (lasts - 1) * pace < ShortMove.BLEND + ShortMove.BIG.ticks);
            assertEquals(1f, ShortMove.HAT.size(ShortMove.HAT.stamp(time)), "its hand is at the hat");
            assertEquals(1f, ShortMove.MOURN.pace(ShortMove.MOURN.stamp(time)), "not a greeting");
        }
        assertTrue(slow >= ShortMove.SLOW && slow < 0.93f && quick <= ShortMove.QUICK && quick > 1.09f, slow + " " + quick);
        assertTrue(little >= ShortMove.LITTLE && little < 0.85f && big <= 1f && big > 0.97f, little + " " + big);
    }

    @Test
    void handsAndSeatDecide() {
        assertFalse(ShortMove.WIDE.fits(false, true, false));
        assertTrue(ShortMove.WIDE.fits(false, false, false));
        assertFalse(ShortMove.WIDE.fits(true, false, false));
        assertTrue(ShortMove.BIG.fits(false, false, true), "with the right hand");
        assertFalse(ShortMove.BIG.fits(false, true, true));
        assertTrue(ShortMove.NOD.fits(true, true, true));
        assertFalse(ShortMove.TOOL.fits(false, false, false));
        // The guards are the ones who won: sword and shield keep nobody from being glad, or from mourning.
        for (ShortMove move : new ShortMove[]{ShortMove.WON_ARMS, ShortMove.WON_KNEEL, ShortMove.MOURN}) assertTrue(move.fits(false, true, true), move.name());
        assertEquals("notice_nod_sit", ShortMove.NOD.clip(true));
        assertEquals("notice_nod", ShortMove.NOD.clip(false));
    }
}
