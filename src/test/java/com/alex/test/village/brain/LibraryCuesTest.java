package com.alex.test.village.brain;

import com.alex.test.animation.VillagerAnimationState;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.alex.test.animation.VillagerAnimationState.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The sounds of the readers: soft, inside their clip, none lost and none heard twice. */
class LibraryCuesTest {

    @Test
    void everyMoveButTheWalkIsHeardAndNoSoundIsOutsideIt() {
        for (VillagerAnimationState move : VillagerAnimationState.values()) for (boolean seated : new boolean[]{false, true}) {
            List<LibraryCues.Cue> cues = LibraryCues.of(move, seated);
            assertEquals((move.isLibraryMove() || move == READ) && move != LIB_CARRY, !cues.isEmpty(), move.name());
            for (LibraryCues.Cue cue : cues) {
                String what = LibraryMoves.clip(move, seated) + " " + cue;
                assertTrue(cue.at() >= 0 && cue.at() * 20 <= LibraryMoves.ticks(move, seated) - 1, what);
                assertTrue(cue.volume() > 0f && cue.volume() <= 0.45f, what + ": a library is quiet");
                assertTrue(cue.pitch() >= 0.55f && cue.pitch() <= 1.95f, what);     // Minecraft stops at 0.5 and 2
            }
        }
    }

    /** With every blend in there is, and frames that do not fall on ticks. */
    @Test
    void eachSoundIsHeardOnceEachRound() {
        for (VillagerAnimationState move : VillagerAnimationState.values()) for (boolean seated : new boolean[]{false, true}) {
            if (!move.isLibraryMove()) continue;
            int rounds = move.isLibraryLoop() ? 3 : 1, length = LibraryMoves.ticks(move, seated);
            for (int blend : new int[]{LibraryMoves.JOIN, 4, LibraryMoves.BLEND}) for (double off : new double[]{0, 0.3, 0.9}) {
                List<LibraryCues.Cue> heard = new ArrayList<>(), wanted = new ArrayList<>();
                double before = -blend - 1;
                for (double now = off - blend; now < rounds * length - 0.5; now++) {
                    LibraryCues.between(move, seated, before, now, heard::add);
                    before = now;
                }
                for (int i = 0; i < rounds; i++) wanted.addAll(LibraryCues.of(move, seated));
                assertEquals(wanted, heard, LibraryMoves.clip(move, seated) + " blend " + blend + " off " + off);
            }
        }
    }

    /** What a neighbour says "shh!" to is a sound, and a loud one, on that very tick. */
    @Test
    void whatIsShushedIsHeard() {
        int causes = 0;
        for (VillagerAnimationState move : VillagerAnimationState.values()) for (boolean seated : new boolean[]{false, true}) {
            int at = LibraryCues.loudAt(move, seated);
            if (at < 0) continue;
            causes++;
            assertTrue(LibraryCues.of(move, seated).stream().anyMatch(c -> c.volume() >= 0.35f && c.noise().reach >= 12 && Math.abs(c.at() * 20 - at) <= 0.5),
                    LibraryMoves.clip(move, seated));
        }
        assertEquals(7, causes);
    }

    /** The moments the makers of the clips gave, where the book is taken, put back, shut or dropped. */
    @Test
    void theBookIsHeardWhereItIsSeen() {
        assertEquals(1.34, at(LIB_PULL_HIGH, false, LibraryCues.Noise.TAKE), 1e-6);
        assertEquals(1.40, at(LIB_PUT_HIGH, false, LibraryCues.Noise.PUT), 1e-6);
        assertEquals(1.40, at(LIB_PUT_LOW, false, LibraryCues.Noise.PUT), 1e-6);
        assertEquals(2.68, at(LIB_WRONG, false, LibraryCues.Noise.SHUT), 1e-6);
        assertEquals(3.70, at(LIB_SCARY, false, LibraryCues.Noise.PAT), 1e-6);
        assertEquals(3.75, at(LIB_SCARY, true, LibraryCues.Noise.PAT), 1e-6);
        assertTrue(LibraryCues.of(LIB_DULL, true).stream().noneMatch(c -> c.noise() == LibraryCues.Noise.SHUT), "on a chair the dull book is never shut");
        assertTrue(LibraryCues.of(LIB_PULL_HIGH, false).stream().noneMatch(c -> c.noise() == LibraryCues.Noise.DUST));
    }

    private static double at(VillagerAnimationState move, boolean seated, LibraryCues.Noise noise) {
        return LibraryCues.of(move, seated).stream().filter(c -> c.noise() == noise).findFirst().orElseThrow().at();
    }

    /** Twenty readers round one player, each somewhere in its own move: never a racket, and the laugh is not lost in it. */
    @Test
    void aFullLibraryIsStillQuiet() {
        java.util.Random random = new java.util.Random(5);
        LibraryCues.Ear ear = new LibraryCues.Ear();
        VillagerAnimationState[] moves = {LIB_CALM, LIB_DEEP, LIB_LOST, LIB_THINK, LIB_FUNNY, LIB_SAD, LIB_WRONG, LIB_ADVENTURE};
        int[] off = random.ints(20, 0, 320).toArray();
        double[] far = random.doubles(20, 2, 9).toArray();
        List<Double> second = new ArrayList<>();
        for (int tick = 0; tick < 2_400; tick++) {
            double[] now = {0};
            for (int i = 0; i < off.length; i++) {
                VillagerAnimationState move = moves[i % moves.length];
                double at = (tick + off[i]) % LibraryMoves.ticks(move, true), away = far[i];
                int on = tick;
                LibraryCues.between(move, true, at - 1, at, cue -> {
                    double heard = LibraryCues.heard(cue, away);
                    if (ear.takes(on, heard)) now[0] += heard;
                    else assertTrue(heard < 0.25, "a loud one is always heard");
                });
            }
            second.add(now[0]);
            if (second.size() > 20) second.remove(0);
            double sum = second.stream().mapToDouble(d -> d).sum();
            assertTrue(sum < 1.8, "one second of it: " + sum);
        }
        LibraryCues.Cue page = LibraryCues.of(LIB_CALM, true).get(0);
        assertEquals(0, LibraryCues.heard(page, 8), 1e-9);
        assertEquals(page.volume(), LibraryCues.heard(page, 0), 1e-9);
    }

    @Test
    void theShushAnswersTheLaugh() {
        for (boolean seated : new boolean[]{false, true}) {
            double first = LibraryCues.of(LIB_FUNNY, seated).stream().filter(c -> c.noise() == LibraryCues.Noise.LAUGH).findFirst().orElseThrow().at() * 20;
            assertEquals(first, LibraryCues.LAUGH_AT, 0.01);
            assertFalse(LibraryCues.of(LIB_SHH_L, seated).stream().noneMatch(c -> c.noise() == LibraryCues.Noise.SHH));
        }
    }
}
