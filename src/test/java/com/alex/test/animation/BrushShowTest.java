package com.alex.test.animation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The Delver's brush: every clip there and as long as the game thinks, its first hold as typed here, all four in turn, the sound on the strokes. */
class BrushShowTest {

    private static final List<VillagerAnimationState> STATES = List.of(VillagerAnimationState.RELIC_BRUSH_LOW,
            VillagerAnimationState.RELIC_BRUSH_MID, VillagerAnimationState.RELIC_BRUSH_HIGH);

    @Test
    void everyClipIsInTheFileWithTheHoldItStartsFrom() throws Exception {
        String file = Files.readString(Path.of("src/main/resources/assets/towntopia").resolve(BrushShow.FILE));
        assertEquals(12, file.split("\"" + BrushShow.PREFIX, -1).length - 1);
        for (VillagerAnimationState state : STATES) {
            for (int v = 0; v < BrushShow.variants(); v++) {
                String clip = file.substring(file.indexOf("\"" + BrushShow.clip(state, v) + "\""));
                assertTrue(clip.substring(0, 120).contains("\"loop\": true, \"animation_length\": " + BrushShow.TICKS / 20 + ","), clip.substring(0, 120));
                String hold = clip.substring(clip.indexOf("\"axe_hold\""));
                for (int axis = 0; axis < 3; axis++) {
                    assertEquals(first(hold, "rotation", axis), BrushShow.holdRotation(state, v, axis), 0.01, BrushShow.clip(state, v));
                    assertEquals(first(hold, "position", axis), BrushShow.holdPosition(state, v, axis), 0.01, BrushShow.clip(state, v));
                }
            }
        }
    }

    private static double first(String hold, String channel, int axis) {
        String keys = hold.substring(hold.indexOf("\"" + channel + "\""));
        String key = keys.substring(keys.indexOf("\"0.0\":[") + 7);
        return Double.parseDouble(key.substring(0, key.indexOf(']')).split(",")[axis]);
    }

    @Test
    void allFourComeByBeforeOneComesAgainAndNeverTwiceRunning() {
        for (int own = 0; own < 200; own++) {
            for (int round = -5; round < 60; round++) {
                Set<Integer> seen = new HashSet<>();
                for (int i = 0; i < 4; i++) seen.add(BrushShow.variant(round * 4 + i, own));
                assertEquals(4, seen.size());
                assertNotEquals(BrushShow.variant(round * 4 - 1, own), BrushShow.variant(round * 4, own), own + " round " + round);
            }
        }
    }

    @Test
    void theSoundFallsInTheMiddleOfTheStrokesOnly() {
        assertEquals(BrushShow.Cue.NONE, BrushShow.cue(0, 5));                     // still going down
        assertEquals(BrushShow.Cue.STROKE, BrushShow.cue(0, 8 + 5));               // W
        assertEquals(BrushShow.Cue.NONE, BrushShow.cue(0, 8 + 55));                // L: he only looks
        assertEquals(BrushShow.Cue.PUFF, BrushShow.cue(1, 8 + 45));                // B
        assertEquals(BrushShow.cue(2, 8 + 5), BrushShow.cue(2, 8 + 160 + 5));      // round again
        for (int v = 0; v < 4; v++) {
            int strokes = 0;
            // the longest block (skill 1) and the shortest both have strokes to hear
            for (int t = 1; t <= 60; t++) if (BrushShow.cue(v, t) == BrushShow.Cue.STROKE) strokes++;
            assertTrue(strokes >= 3, "variant " + v + ": " + strokes);
        }
    }

    @Test
    void theHeightOfTheBlockSaysHowHeStands() {
        assertEquals(VillagerAnimationState.RELIC_BRUSH_LOW, BrushShow.state(-2));
        assertEquals(VillagerAnimationState.RELIC_BRUSH_LOW, BrushShow.state(-1));
        assertEquals(VillagerAnimationState.RELIC_BRUSH_MID, BrushShow.state(0));
        assertEquals(VillagerAnimationState.RELIC_BRUSH_HIGH, BrushShow.state(1));
        for (VillagerAnimationState state : STATES) assertTrue(state.isRelicBrush() && state.isAimedWork());
        assertTrue(!VillagerAnimationState.SCULPTOR_WAKING_LOW.isRelicBrush() && !VillagerAnimationState.PLANT.isRelicBrush());
    }
}
