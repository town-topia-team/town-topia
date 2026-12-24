package com.alex.test.village.villagers.blacksmith;

import com.alex.test.animation.VillagerAnimationState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SmithClipsTest {

    /** Every job length a smith can have shows a whole clip, neither hurried nor dragged much. */
    @Test
    void everyJobShowsAWholeClipAtANaturalPace() {
        for (int level = 1; level <= BlacksmithBalance.MAX_LEVEL; level++) {
            int ticks = BlacksmithBalance.craftTicks(level);
            natural(SmithClips.making(false, true, ticks), ticks);
            natural(SmithClips.making(false, false, ticks), ticks);
            natural(SmithClips.melting(ticks), ticks);
            if (level >= BlacksmithBalance.NETHERITE_LEVEL) natural(SmithClips.making(true, true, ticks), ticks);
        }
    }

    /** The server paces him by cycleTicks: a clip baked longer than that would be cut off, a missing one leave him standing. */
    @Test
    void theClipsAreAsLongAsTheGameThinks() throws Exception {
        String file;
        try (var in = SmithClipsTest.class.getResourceAsStream("/assets/towntopia/geckolib/animations/smith.animation.json")) {
            assertNotNull(in);
            file = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!state.isSmithProps()) continue;
            var length = java.util.regex.Pattern.compile("\"" + state.name().toLowerCase(java.util.Locale.ROOT)
                    + "\": \\{\"loop\": [^,]+, \"animation_length\": ([0-9.]+)").matcher(file);
            assertTrue(length.find(), state + " is not in the file");
            assertEquals(VillagerAnimationState.cycleTicks(state), Double.parseDouble(length.group(1)) * 20, 0.01, state.name());
        }
    }

    private static void natural(SmithClips.Play play, int ticks) {
        assertNotNull(play);
        assertTrue(play.speed() > 0.72f && play.speed() < 1.35f, play + " for " + ticks);
        assertEquals(ticks, SmithClips.length(play.clip()) / play.speed(), 0.01);
    }

    @Test
    void theLastMomentsOfAJobShowNoClip() {
        assertNull(SmithClips.making(false, true, 20));
    }

    /** Whatever the load, he does whole clips one after another at a natural pace, the last one taking the ingots out as it is done. */
    @Test
    void theFurnaceVisitEndsWithTheLoad() {
        assertNull(SmithClips.Furnace.of(10));   // one ingot in a master's blast furnace: over before he has moved
        for (int ticks = 60; ticks <= 640; ticks++) {
            SmithClips.Furnace visit = SmithClips.Furnace.of(ticks);
            assertNotNull(visit);
            assertTrue(visit.speed() > 0.65f && visit.speed() < 1.5f, visit + " for " + ticks);
            double ends = 0;
            SmithClips.Play last = null;
            for (int tick = 0; tick < ticks; tick++) {
                SmithClips.Play play = visit.startingOn(tick);
                if (play == null) continue;
                assertEquals(ends, tick, 1.01, visit + " for " + ticks);   // the one before is over
                assertTrue(last == null || last.clip() != play.clip());
                last = play;
                ends = tick + SmithClips.length(play.clip()) / play.speed();
            }
            assertNotNull(last);
            assertEquals(VillagerAnimationState.SMITH_TAKE_OUT, last.clip());
            assertEquals(ticks, ends, 1.01, visit + " for " + ticks);
        }
    }
}
