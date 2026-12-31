package com.alex.test.client;

import com.alex.test.animation.DelverShow;
import com.alex.test.animation.VillagerAnimationState;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Delver's moves at his workshop as they ship (tools/delver, run.sh) against the states the game plays them by. */
class RelicClipsTest {

    private static final Path ASSETS = Path.of("src/main/resources/assets/towntopia");
    private static final Pattern ID = Pattern.compile("\"id\"\\s*:\\s*(\\d+)");
    private static final Pattern MARK = Pattern.compile("\"pick_item_r\"\\s*:\\s*\\{\\s*\"position\"\\s*:\\s*\\{\\s*\"0\\.0\"\\s*:\\s*\\[\\s*0,\\s*1,\\s*(\\d+)");
    private static final Pattern LENGTH = Pattern.compile("\"animation_length\"\\s*:\\s*([\\d.]+)");

    /** Another number in the file of its things, or no mark in the clip, and they stand still in the air; another length, and the next move cuts it off. */
    @Test
    void everyMoveHasItsClipItsThingsItsNumberAndItsLength() throws IOException {
        String clips = Files.readString(ASSETS.resolve(DelverShow.FILE));
        int checked = 0;
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            assertEquals(state.isRelicProps(), "relic".equals(state.propJob()), state.toString());
            if (!state.isRelicProps()) continue;
            String name = state.name().toLowerCase(Locale.ROOT);
            assertTrue(DelverShow.isClip(name), name + " is looked for in another file");
            assertTrue(state.isSculptMove(), name);
            assertEquals(state, VillagerAnimationState.byId(state.getId()), state + " shares its number");
            Matcher id = ID.matcher(Files.readString(ASSETS.resolve("relic_props/" + name + ".json")));
            assertTrue(id.find(), name + " has no id");
            assertEquals(state.getId(), Integer.parseInt(id.group(1)), name);
            int from = clips.indexOf("\"" + name + "\"");
            assertTrue(from >= 0, name + " has no clip");
            Matcher mark = MARK.matcher(clips);
            assertTrue(mark.find(from), name + " has no mark");
            assertEquals(state.getId() * 10, Integer.parseInt(mark.group(1)), name);
            Matcher length = LENGTH.matcher(clips);
            assertTrue(length.find(from), name);
            assertEquals(VillagerAnimationState.cycleTicks(state) / 20.0, Double.parseDouble(length.group(1)), 1e-6, name);
            checked++;
        }
        assertEquals(checked, clips.split("\"animation_length\"", -1).length - 1, "clips nobody plays");
        assertTrue(checked > 0);
    }

    /** What he does in half a second each is typed twice, in the clip's own code and here; tools/ is on this PC only. */
    @Test
    void theOrderOfTheStepsIsTheClipsOwn() throws IOException {
        Path tools = Path.of("tools/delver/clips");
        if (!Files.isDirectory(tools)) return;
        String show = Files.readString(Path.of("src/main/java/com/alex/test/animation/DelverShow.java"));
        for (String version : new String[]{"A", "B", "C"}) {
            Matcher steps = Pattern.compile("\"([PTLBW]{16})\"").matcher(Files.readString(tools.resolve("Grind" + version + ".java")));
            assertTrue(steps.find(), version);
            assertTrue(show.contains("\"" + steps.group(1) + "\""), version + ": " + steps.group(1));
        }
    }

    /** The sound of a side going onto the pot, and of the last push that makes the ladder: as it goes from his hand onto it, or as the thing is there. */
    @Test
    void theSoundsAreWhenThePiecesGoOn() throws IOException {
        for (int v = 0; v < 2; v++) {
            String pot = props(DelverShow.pot(v)), craft = props(DelverShow.craft(v));
            for (int side = 1; side <= 4; side++) {
                int gone = 0;
                List<double[]> frames = named(pot, "piece_" + side);
                while (frames.get(gone)[7] > 0) gone++;
                near(DelverShow.Cue.PRESS, v, gone, true, "side " + side);
            }
            int there = 0;
            List<double[]> frames = named(craft, "item");
            while (frames.get(there)[7] <= 0) there++;
            near(DelverShow.Cue.PRESS, v, there, false, "made");
        }
    }

    /** That cue comes in the tick of this picture (40 a second) or the one next to it. */
    private static void near(DelverShow.Cue cue, int version, int frame, boolean pot, String what) {
        int tick = VillagerAnimationState.WORK_BLEND_TICKS + frame / 2;
        for (int t = tick - 1; t <= tick + 1; t++) if ((pot ? DelverShow.potCue(version, t) : DelverShow.craftCue(version, t)) == cue) return;
        throw new AssertionError(what + " of version " + version + " at tick " + (tick - VillagerAnimationState.WORK_BLEND_TICKS) + " without its sound");
    }

    private static String props(VillagerAnimationState state) throws IOException {
        return Files.readString(ASSETS.resolve("relic_props/" + state.name().toLowerCase(Locale.ROOT) + ".json"));
    }

    /** The pictures of the first thing of that name, 8 or 9 numbers each; the eighth is its size. By hand: the tests have no JSON library. */
    private static List<double[]> named(String props, String name) {
        int at = props.indexOf("\"model\": \"" + name + "\"");
        assertTrue(at >= 0, "no " + name);
        int from = props.indexOf("[[", at), to = props.indexOf("]]", from);
        List<double[]> frames = new ArrayList<>();
        for (String frame : props.substring(from + 2, to).split("\\]\\s*,\\s*\\[")) {
            String[] parts = frame.split(",");
            double[] numbers = new double[parts.length];
            for (int i = 0; i < parts.length; i++) numbers[i] = Double.parseDouble(parts[i].trim());
            frames.add(numbers);
        }
        return frames;
    }
}
