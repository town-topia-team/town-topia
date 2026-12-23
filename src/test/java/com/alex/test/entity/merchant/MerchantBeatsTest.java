package com.alex.test.entity.merchant;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MerchantBeatsTest {

    @Test
    void beatsComeEvery20To40SecondsOfWalking() {
        MerchantBeats b = new MerchantBeats(7);
        int n = 0, last = 0;
        for (int t = 1; t <= 200_000; t++) {
            if (b.tickWalking(true)) {
                int gap = t - last;
                assertTrue(gap >= 400 && gap <= 800, "gap " + gap);
                last = t;
                n++;
            }
        }
        assertTrue(n > 240, "beats " + n);
    }

    @Test
    void noBeatWhileStanding() {
        MerchantBeats b = new MerchantBeats(7);
        for (int t = 0; t < 5000; t++) assertFalse(b.tickWalking(false));
    }

    @Test
    void standingPausesTheCountdown() {
        MerchantBeats a = new MerchantBeats(11), b = new MerchantBeats(11);
        int firstA = 0, firstB = 0;
        for (int t = 1; firstA == 0; t++) if (a.tickWalking(true)) firstA = t;
        int walked = 0;
        for (int t = 1; firstB == 0; t++) {
            boolean walking = (t / 50) % 2 == 0;       // walk 50 ticks, stand 50 ticks
            if (walking) walked++;
            if (b.tickWalking(walking)) firstB = walked;
        }
        assertEquals(firstA, firstB, "only walking ticks count");
    }

    @Test
    void bothBeatsGetPicked() {
        MerchantBeats b = new MerchantBeats(3);
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 200; i++) seen.add(b.pick(MerchantKind.MID.walkBeats()));
        assertEquals(new HashSet<>(MerchantKind.MID.walkBeats()), seen);
    }
}
