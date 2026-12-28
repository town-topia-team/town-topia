package com.alex.test.client.golem;

import com.alex.test.village.golem.SnowMove;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SnowGolemPosesTest {

    private static float[] pose(SnowMove move, float ticks) {
        float[] out = new float[SnowGolemPoses.SIZE];
        SnowGolemPoses.stand(0, 0, 0, out);
        SnowGolemPoses.add(move, ticks, out);
        return out;
    }

    /** Every move begins and ends in its stand, so nothing jumps when it is over; the one that goes round meets itself. */
    @Test
    void movesBeginAndEndInItsStand() {
        float[] stand = pose(SnowMove.NONE, 0);
        for (SnowMove move : SnowMove.values()) {
            if (move == SnowMove.NONE) continue;
            float[] first = pose(move, 0), last = pose(move, move == SnowMove.PATTED ? move.ticks - 0.001F : move.ticks);
            assertArrayEquals(move == SnowMove.PATTED ? first : stand, last, 0.05F, move.name());
            if (move != SnowMove.PATTED) assertArrayEquals(stand, first, 0.001F, move.name());
        }
    }

    /** No snap: an arm swings fast in a throw, but the body never jumps from one tick to the next. */
    @Test
    void nothingSnaps() {
        for (SnowMove move : SnowMove.values()) for (float t = 0; t < move.ticks; t += 0.25F) {
            float[] a = pose(move, t), b = pose(move, t + 0.25F);
            for (int v = 0; v < a.length; v++) {
                float most = v == SnowGolemPoses.TALL ? 0.035F : v == SnowGolemPoses.HOP ? 0.6F : v >= SnowGolemPoses.R_UP ? 24 : 9;
                assertTrue(Math.abs(b[v] - a[v]) <= most, move + " value " + v + " at " + t + ": " + a[v] + " to " + b[v]);
            }
        }
    }

    /** It lets go while the arm that throws points ahead, and holds nothing after. */
    @Test
    void letsGoWithTheArmAhead() {
        for (SnowMove move : SnowMove.values()) {
            if (!move.isThrow() && move != SnowMove.ICE) continue;
            float[] at = pose(move, move.does);
            int holds = SnowGolemPoses.holds(move, move.does - 0.5F);
            assertTrue(holds > 0, move.name());
            float ahead = at[holds == 2 ? SnowGolemPoses.L_AHEAD : SnowGolemPoses.R_AHEAD];
            assertTrue(ahead > 55 && ahead < 100, move + " " + ahead);
            assertEquals(0, SnowGolemPoses.holds(move, move.does));
        }
    }

    @Test
    void theSnowOnlyEverShrinks() {
        for (int shape = 0; shape < SnowPatch.SHAPES; shape++) {
            int before = 257;
            for (int step = SnowPatch.STEPS; step >= 0; step--) {
                boolean[] more = SnowPatch.of(shape, Math.min(SnowPatch.STEPS, step + 1)), now = SnowPatch.of(shape, step);
                int count = 0;
                for (int i = 0; i < 256; i++) {
                    if (now[i]) count++;
                    assertTrue(!now[i] || more[i]);
                }
                assertTrue(count <= before);
                before = count;
            }
            assertEquals(0, before);
            int fresh = 0;
            for (boolean one : SnowPatch.of(shape, SnowPatch.STEPS)) if (one) fresh++;
            assertTrue(fresh > 190, "covers its block when fresh: " + fresh);
        }
    }
}
