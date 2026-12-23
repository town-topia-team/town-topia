package com.alex.test.entity.merchant;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeadLookTest {

    @Test
    void easesBothWays() {
        assertEquals(1f, HeadLook.lookWeight(false, 99));
        assertEquals(0f, HeadLook.lookWeight(true, 99));
        assertEquals(0.5f, HeadLook.lookWeight(true, 3), 1e-6f);
        assertEquals(0.5f, HeadLook.lookWeight(false, 3), 1e-6f);
        float prev = 1f;
        for (int t = 0; t <= HeadLook.BLEND_TICKS; t++) {
            float w = HeadLook.lookWeight(true, t);
            assertTrue(prev - w <= 0.31f, "no snap at tick " + t);
            assertTrue(w <= prev, "only eases away");
            prev = w;
        }
    }

    @Test
    void startsWhereItWas() {
        assertEquals(1f, HeadLook.lookWeight(true, 0));
        assertEquals(0f, HeadLook.lookWeight(false, 0));
        assertEquals(1f, HeadLook.lookWeight(false, -5), "a clock behind counts as done");
    }
}
