package com.alex.test.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MoveStartTest {

    /** As Minecraft's entities: two copies with one number are equal. */
    private static final class Copy {
        private final int number;
        Copy(int number) { this.number = number; }
        @Override public boolean equals(Object other) { return other instanceof Copy copy && copy.number == number; }
        @Override public int hashCode() { return number; }
    }

    private final MoveStart<Copy> starts = new MoveStart<>();

    @Test
    void aMoveKeepsItsStartUntilTheNextOne() {
        Copy cook = new Copy(7);
        assertEquals(100, starts.of(cook, 1, 100));
        assertEquals(100, starts.of(cook, 1, 101));
        assertEquals(100, starts.of(cook, 1, 140));
        assertEquals(141, starts.of(cook, 2, 141));
        assertEquals(141, starts.of(cook, 2, 150));
        starts.forget(cook);
        assertEquals(160, starts.of(cook, 2, 160));
    }

    @Test
    void aNewCopyInTheSameMoveBeginsAfresh() {
        starts.of(new Copy(7), 1, 5000);
        Copy again = new Copy(7);
        assertEquals(1, starts.of(again, 1, 1));
        assertEquals(1, starts.of(again, 1, 40));
    }

    @Test
    void theOldCopyMayGoInTheMiddleOfTheMove() throws InterruptedException {
        for (int start : new int[] {5000, 1}) {   // 1: the old copy itself came into view in this move
            Copy old = new Copy(7);
            starts.of(old, 1, start);
            var gone = new java.lang.ref.WeakReference<>(old);
            Copy again = new Copy(7);
            assertEquals(1, starts.of(again, 1, 1));
            old = null;
            for (int i = 0; i < 50 && gone.get() != null; i++) {
                System.gc();
                Thread.sleep(10);
            }
            assumeTrue(gone.get() == null, "the old copy is still held");
            assertEquals(1, starts.of(again, 1, 20));
            java.lang.ref.Reference.reachabilityFence(again);
            starts.forget(again);
        }
    }

    @Test
    void villagersDoNotMix() {
        Copy one = new Copy(1), two = new Copy(2);
        starts.of(one, 1, 10);
        assertEquals(20, starts.of(two, 1, 20));
        starts.forget(two);
        assertEquals(10, starts.of(one, 1, 21));
    }
}
