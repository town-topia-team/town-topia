package com.alex.test.village.golem.copper.errand;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CollectRulesTest {

    @Test
    void comesBeforeHeWouldGoHimself() {
        for (int limit : new int[]{16, 32, 48, 64}) {
            assertFalse(CollectRules.isFullEnough(limit / 2, limit));
            assertTrue(CollectRules.isFullEnough(limit * 6 / 10 + 1, limit));
        }
        assertFalse(CollectRules.isFullEnough(100, 0), "nobody collects from this job");
    }

    @Test
    void aStackAtMostAndNoTripForAFew() {
        assertEquals(64, CollectRules.goes(200, 64));
        assertEquals(10, CollectRules.goes(10, 64));
        assertEquals(0, CollectRules.goes(7, 64));
        assertEquals(1, CollectRules.goes(3, 1), "things that do not stack go one by one");
    }
}
