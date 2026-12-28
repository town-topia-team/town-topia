package com.alex.test.animation;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HandBackTest {

    @Test
    void goesFromTheLastPictureToTheWalk() {
        HandBack back = new HandBack();
        assertFalse(back.on(0));
        back.last[7] = 1.5f;
        back.drawn(100);
        back.begin(100.3);
        back.last[7] = 9f;
        assertEquals(1.5f, back.from[7]);
        assertEquals(0f, back.walk(100.3));
        float before = 0f;
        for (double t = 100.3; back.on(t); t += 0.25) {
            float now = back.walk(t);
            assertTrue(now >= before && now - before < 0.06f, "no jump at " + t);
            before = now;
        }
        assertEquals(1f, back.walk(100.3 + HandBack.EASE));
        assertFalse(back.on(100.3 + HandBack.EASE));
    }

    @Test
    void anOldPictureIsNotEasedFrom() {
        HandBack back = new HandBack();
        back.begin(5);
        assertFalse(back.on(5));
        back.drawn(5);
        back.begin(60);
        assertFalse(back.on(60));
    }
}
