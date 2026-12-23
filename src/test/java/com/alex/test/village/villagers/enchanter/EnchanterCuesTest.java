package com.alex.test.village.villagers.enchanter;

import com.alex.test.animation.VillagerAnimationState;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The sounds of the enchanter's moves: every move has some, none falls outside its clip, none is lost or heard twice. */
class EnchanterCuesTest {

    @Test
    void everyMoveIsHeardAndNoSoundIsOutsideIt() {
        for (VillagerAnimationState clip : VillagerAnimationState.values()) {
            List<EnchanterCues.Cue> cues = EnchanterCues.of(clip);
            assertEquals(clip.isEnchanterWork(), !cues.isEmpty(), clip.name());
            for (EnchanterCues.Cue cue : cues) {
                String what = clip.name() + " " + cue;
                // the last tick of a clip is the first of the next one
                assertTrue(cue.at() >= 0 && cue.at() * 20 <= VillagerAnimationState.cycleTicks(clip) - 1, what);
                assertTrue(cue.volume() > 0f && cue.volume() <= 2f, what);
                assertTrue(cue.pitch() >= 0.55f && cue.pitch() <= 2f, what);     // Minecraft stops at 0.5 and 2
            }
        }
    }

    /** At a normal pace, a sad one, and for a job played a little faster; with every blend in there is. */
    @Test
    void eachSoundIsHeardOnceEachRound() {
        for (VillagerAnimationState clip : VillagerAnimationState.values()) {
            if (!clip.isEnchanterWork()) continue;
            int rounds = clip.isEnchanterLoop() ? 3 : 1;
            for (double pace : new double[]{1, 0.75, 0.8, 1.07, 1.1f, 1.13f, 4 / 3.0, 1.9f, 2}) for (int blend : new int[]{2, 3, 8}) {
                List<EnchanterCues.Cue> heard = new ArrayList<>();
                for (double shown = pace; shown - blend < rounds * VillagerAnimationState.cycleTicks(clip) - 0.02; shown += pace) {
                    double now = shown - blend;
                    EnchanterCues.between(clip, now - pace, now, heard::add);     // as EnchanterSounds asks
                }
                List<EnchanterCues.Cue> wanted = new ArrayList<>();
                for (int i = 0; i < rounds; i++) wanted.addAll(EnchanterCues.of(clip));
                assertEquals(wanted, heard, clip + " at " + pace + ", blend " + blend);
            }
        }
    }

    @Test
    void nothingIsHeardWhileItEasesIn() {
        List<EnchanterCues.Cue> heard = new ArrayList<>();
        EnchanterCues.between(VillagerAnimationState.ENCH_TAKEN, -1, -0.5, heard::add);
        assertTrue(heard.isEmpty());
        EnchanterCues.between(VillagerAnimationState.ENCH_TAKEN, -1, 0, heard::add);
        assertFalse(heard.isEmpty());
    }
}
