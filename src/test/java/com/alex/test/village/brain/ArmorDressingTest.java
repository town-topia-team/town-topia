package com.alex.test.village.brain;

import com.alex.test.village.brain.ArmorDressing.Piece;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A guard's armor beside its bed (docs/features/guard/2026-12-30-armor-off-in-bed.md): the order, and when a piece is where. */
class ArmorDressingTest {

    /** Goes through all moves the way the game does. */
    private static List<Piece> round(int worn, int off, boolean takesOff) {
        List<Piece> order = new ArrayList<>();
        for (Piece next; (next = ArmorDressing.next(worn, off, takesOff)) != null; off ^= next.bit()) {
            order.add(next);
            assertTrue(order.size() <= 4, "never ends: " + order);
        }
        return order;
    }

    @Test
    void helmetComesOffFirstAndGoesOnLast() {
        assertEquals(List.of(Piece.HEAD, Piece.CHEST, Piece.FEET, Piece.LEGS), round(ArmorDressing.ALL, 0, true));
        assertEquals(List.of(Piece.LEGS, Piece.FEET, Piece.CHEST, Piece.HEAD), round(ArmorDressing.ALL, ArmorDressing.ALL, false));
    }

    @Test
    void onlyWhatIsWornAndNotDoneYetGetsAMove() {
        for (int worn = 0; worn <= ArmorDressing.ALL; worn++) {
            for (int off = 0; off <= ArmorDressing.ALL; off++) {
                assertEquals(Integer.bitCount(worn & ~off), round(worn, off, true).size(), worn + " worn, " + off + " off");
                assertEquals(Integer.bitCount(worn & off), round(worn, off, false).size(), worn + " worn, " + off + " off");
            }
        }
        assertNull(ArmorDressing.next(0, 0, true), "a guard without armor just goes to bed");
    }

    @Test
    void aPieceIsNeverInTheHandAndOnTheBodyAtOnce() {
        for (Piece piece : Piece.values()) {
            for (boolean takesOff : new boolean[]{true, false}) {
                int changes = ArmorDressing.changesAt(piece, takesOff);
                int held = 0;
                for (int tick = 0; tick <= ArmorDressing.moveTicks(); tick++) {
                    boolean onBody = takesOff ? tick < changes : tick >= changes;
                    boolean inHand = ArmorDressing.inHand(piece, takesOff, tick, onBody ? 0 : piece.bit());
                    assertFalse(onBody && inHand, piece + " twice at tick " + tick);
                    if (inHand) held++;
                }
                assertTrue(held >= 8, piece + " is held for only " + held + " ticks");
                assertFalse(ArmorDressing.inHand(piece, takesOff, takesOff ? ArmorDressing.moveTicks() : 0, piece.bit()),
                        piece + " is laid aside after taking off, and not picked up yet before putting on");
            }
        }
    }

    @Test
    void everyMoveHasTwoWaysOfTheSameLength() {
        for (Piece piece : Piece.values()) {
            for (boolean takesOff : new boolean[]{true, false}) {
                assertEquals(ArmorDressing.TICKS, BedMoves.clipTicks().get(ArmorDressing.clip(piece, takesOff)));
                assertEquals(ArmorDressing.TICKS, BedMoves.clipTicks().get(ArmorDressing.otherClip(piece, takesOff)));
                int other = 0;
                for (int night = 0; night < 400; night++) {
                    if (ArmorDressing.otherWay(new UUID(17L * night, 91L * night + 5), 24000L * night + 13000, piece, takesOff)) other++;
                }
                assertTrue(other > 120 && other < 280, piece + ": the other way " + other + " times in 400");
            }
        }
    }
}
