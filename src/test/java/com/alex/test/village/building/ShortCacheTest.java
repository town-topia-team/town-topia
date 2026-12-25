package com.alex.test.village.building;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ShortCacheTest {

    @Test
    void keptUntilTooOld() {
        ShortCache<String, Integer> cache = new ShortCache<>(30);
        cache.put("room", null, 7, 100);
        assertEquals(7, cache.get("room", 100));
        assertEquals(7, cache.get("room", 129));
        assertNull(cache.get("room", 130));
    }

    @Test
    void forgettingAVillageDropsOnlyItsRooms() {
        ShortCache<String, Integer> cache = new ShortCache<>(30);
        UUID one = UUID.randomUUID(), two = UUID.randomUUID();
        cache.put("a", one, 1, 100);
        cache.put("b", one, 2, 100);
        cache.put("c", two, 3, 100);
        cache.forgetGroup(one);
        assertNull(cache.get("a", 101));
        assertNull(cache.get("b", 101));
        assertEquals(3, cache.get("c", 101));
    }

    @Test
    void oldEntriesAreSweptOnPut() {
        ShortCache<String, Integer> cache = new ShortCache<>(30);
        cache.put("a", null, 1, 100);
        cache.put("b", null, 2, 100);
        cache.put("c", null, 3, 200);
        assertEquals(1, cache.size());
    }

    @Test
    void aClockThatWentBackIsNotTrusted() {
        ShortCache<String, Integer> cache = new ShortCache<>(30);
        cache.put("a", null, 1, 100);
        assertNull(cache.get("a", 50));
    }
}
