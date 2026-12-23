package com.alex.test.village.villagers.teacher;

import com.alex.test.animation.VillagerAnimationState;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The sounds of the Teacher's moves: every move has some, none falls outside its clip, none is lost or heard twice. */
class TeachCuesTest {

    @Test
    void everyMoveIsHeardAndNoSoundIsOutsideIt() {
        for (VillagerAnimationState clip : VillagerAnimationState.values()) {
            List<TeachCues.Cue> cues = TeachCues.of(clip);
            assertEquals(clip.isTeacherWork(), !cues.isEmpty(), clip.name());
            for (TeachCues.Cue cue : cues) {
                String what = clip.name() + " " + cue;
                // the last tick of a clip is the first of the next one
                assertTrue(cue.at() >= 0 && cue.at() * 20 <= VillagerAnimationState.cycleTicks(clip) - 1, what);
                assertTrue(cue.volume() > 0f && cue.volume() <= (cue.noise() == TeachCues.Noise.BELL ? 1.6f : 1f), what);
                assertTrue(cue.pitch() >= 0.55f && cue.pitch() <= 1.95f, what);     // Minecraft stops at 0.5 and 2
            }
        }
    }

    /** At a normal pace, a sad one and a quicker preview; with every blend in there is. */
    @Test
    void eachSoundIsHeardOnceEachRound() {
        for (VillagerAnimationState clip : VillagerAnimationState.values()) {
            if (!clip.isTeacherWork()) continue;
            int rounds = clip.isTeacherLoop() ? 3 : 1;
            for (double pace : new double[]{1, 0.75, 0.8, 1.07, 1.13f, 4 / 3.0, 2, 3}) for (int blend : new int[]{1, 2, 8}) {
                List<TeachCues.Cue> heard = new ArrayList<>();
                for (double shown = pace; shown - blend < rounds * VillagerAnimationState.cycleTicks(clip) - 0.02; shown += pace) {
                    double now = shown - blend;
                    TeachCues.between(clip, now - pace, now, heard::add);     // as TeacherSounds asks
                }
                List<TeachCues.Cue> wanted = new ArrayList<>();
                for (int i = 0; i < rounds; i++) wanted.addAll(TeachCues.of(clip));
                assertEquals(wanted, heard, clip + " at " + pace + ", blend " + blend);
            }
        }
    }

    /** The class is off on the stroke everybody hears. */
    @Test
    void theHomeBellRingsWhenTheClassIsLetGo() {
        List<TeachCues.Cue> home = TeachCues.of(VillagerAnimationState.TEACH_BELL_HOME);
        assertEquals(1, home.size());
        assertEquals(TeachMoves.HOME_BELL_RING, VillagerAnimationState.WORK_BLEND_TICKS + com.alex.test.compat.J21.first(home).at() * 20, 1e-6);
    }
}
