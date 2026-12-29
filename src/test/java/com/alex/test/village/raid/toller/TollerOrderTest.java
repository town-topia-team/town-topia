package com.alex.test.village.raid.toller;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class TollerOrderTest {

    /** The rule as it was measured in pieces 2 to 4. */
    private static final class Old {
        TollerClip last;
        int alike;

        TollerClip next(boolean walks, float luck) {
            TollerClip other = last == TollerClip.TOLL ? TollerClip.WAVE : TollerClip.TOLL;
            TollerClip next = last == null ? TollerClip.TOLL : walks ? TollerClip.WAVE : alike >= 2 || luck < 0.7F ? other : last;
            alike = next == last ? alike + 1 : 1;
            last = next;
            return next;
        }
    }

    @Test
    void theFirstTwoRaidsAreAsTheyWere() {
        Random random = new Random(1);
        for (int raid = 0; raid < 2000; raid++) {
            Old old = new Old();
            TollerOrder order = new TollerOrder();
            for (int i = 0; i < 20; i++) {
                boolean walks = random.nextInt(4) == 0;
                float luck = random.nextFloat();
                assertEquals(old.next(walks, luck), order.next(1 + raid % 2, walks, luck));
            }
        }
    }

    @Test
    void laterRaidsShowAllHeKnowsAndNeverTooMuchOfOne() {
        Random random = new Random(2);
        for (int step = 3; step <= 7; step++) {
            for (int raid = 0; raid < 3000; raid++) {
                TollerOrder order = new TollerOrder();
                int hush = -9, grave = -9, hushes = 0, graves = 0;
                TollerClip a = null, b = null;
                for (int i = 0; i < 12; i++) {
                    boolean walks = random.nextInt(4) == 0;
                    TollerClip c = order.next(step, walks, random.nextFloat());
                    if (i == 0) assertEquals(TollerClip.TOLL, c);
                    else if (walks) assertNotEquals(TollerClip.TOLL, c);
                    assertFalse(c == b && b == a && c != TollerClip.WAVE, "three alike");
                    if (c == TollerClip.HUSH) {
                        assertTrue(i - hush > 3, "Hushes too near each other");
                        hush = i;
                        hushes++;
                    }
                    if (c == TollerClip.GRAVE) {
                        assertTrue(step >= 4 && i - grave > 1, "a Grave too soon");
                        grave = i;
                        graves++;
                    }
                    a = b;
                    b = c;
                    if (i == 4) {
                        assertTrue(hushes > 0, "no Hush in five tolls");
                        assertTrue(step < 4 || graves > 0, "no Grave in five tolls");
                    }
                }
            }
        }
    }

    @Test
    void aLoadedOneGoesOnAsTheOtherWould() {
        Random random = new Random(3);
        for (int raid = 0; raid < 500; raid++) {
            TollerOrder one = new TollerOrder(), two = new TollerOrder();
            for (int i = 0; i < 12; i++) {
                if (i > 0) {
                    TollerOrder loaded = new TollerOrder();
                    loaded.goOn(two.last(), two.alike(), two.counts());
                    two = loaded;
                }
                boolean walks = random.nextBoolean();
                float luck = random.nextFloat();
                assertEquals(one.next(5, walks, luck), two.next(5, walks, luck));
            }
        }
    }

    @Test
    void theGraveCanBeWalkedOutOf() {
        // A player walks 0.216 blocks a tick, and has the warning and the hands to see.
        assertTrue(0.216 * (GraveRules.CLOSES - 8) > GraveRules.REACH, "eight ticks to notice are not enough");
        assertTrue(GraveRules.catches(0.2, 0) && !GraveRules.catches(1.2, 0) && !GraveRules.catches(0, 1));
        assertTrue(GraveRules.isNear(16, 0) && !GraveRules.isNear(16.1, 0) && !GraveRules.isNear(3, 9));
        assertTrue(GraveRules.isMoment(GraveRules.CLOSES + 4, 4) && !GraveRules.isMoment(GraveRules.CLOSES, 4));
    }
}
