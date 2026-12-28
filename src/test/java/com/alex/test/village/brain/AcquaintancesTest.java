package com.alex.test.village.brain;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AcquaintancesTest {

    @Test
    void onABigServerItForgetsWhoWasAwayLongest() {
        Acquaintances days = new Acquaintances();
        for (int i = 0; i < 300; i++) days.near(new java.util.UUID(7, i), i);
        assertEquals(Acquaintances.KEEPS, days.all().size());
        org.junit.jupiter.api.Assertions.assertTrue(days.all().containsKey(new java.util.UUID(7, 299)));
        org.junit.jupiter.api.Assertions.assertFalse(days.all().containsKey(new java.util.UUID(7, 0)));
    }

    private static final UUID PLAYER = new UUID(1, 2);

    @Test
    void afterAWeekOfDaysTheyAreFriends() {
        Acquaintances all = new Acquaintances();
        for (int day = 10; day < 10 + Acquaintances.FRIEND - 1; day++) {
            assertFalse(all.near(PLAYER, day));
            assertFalse(all.near(PLAYER, day), "the same day again");
        }
        assertFalse(all.friend(PLAYER));
        all.near(PLAYER, 10 + Acquaintances.FRIEND);
        assertTrue(all.friend(PLAYER));
        assertFalse(all.friend(new UUID(3, 4)));
    }

    @Test
    void whoStayedAwayIsMissed() {
        Acquaintances all = new Acquaintances();
        assertFalse(all.near(PLAYER, 5), "never seen before");
        assertFalse(all.near(PLAYER, 5 + Acquaintances.LONG - 1));
        assertTrue(all.near(PLAYER, 4 + 2 * Acquaintances.LONG));
        assertFalse(all.near(PLAYER, 4 + 2 * Acquaintances.LONG));
    }
}
