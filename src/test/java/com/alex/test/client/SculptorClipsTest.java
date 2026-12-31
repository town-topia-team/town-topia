package com.alex.test.client;

import com.alex.test.animation.VillagerAnimationState;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Golem Sculptor's moves as they ship (tools/sculptor, run.sh pack) against the states the game plays them by. */
class SculptorClipsTest {

    private static final Path ASSETS = Path.of("src/main/resources/assets/towntopia");
    private static final Pattern ID = Pattern.compile("\"id\"\\s*:\\s*(\\d+)");

    /** A file with another number than its state is refused, and he works without hammer and chisel. */
    @Test
    void everyMoveWithToolsHasItsFileAndItsNumber() throws IOException {
        int checked = 0;
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!"sculptor".equals(state.propJob())) continue;
            String clip = state.name().toLowerCase(Locale.ROOT);
            Matcher id = ID.matcher(Files.readString(ASSETS.resolve("sculptor_props/" + clip + ".json")));
            assertTrue(id.find(), clip + " has no id");
            assertEquals(state.getId(), Integer.parseInt(id.group(1)), clip);
            checked++;
        }
        assertEquals(19, checked);
    }

    /** The mark inside the clip (bone pick_item_r, number x 10): with another one the hammer stands still in the fist at its first picture. */
    @Test
    void everyMoveWithToolsCarriesItsOwnMark() throws IOException {
        String clips = Files.readString(ASSETS.resolve("animations/sculptor.animation.json"));
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!"sculptor".equals(state.propJob())) continue;
            int from = clips.indexOf("\"" + state.name().toLowerCase(Locale.ROOT) + "\"");
            Matcher mark = Pattern.compile("\"pick_item_r\"\\s*:\\s*\\{\"position\"\\s*:\\s*\\{\"0\\.0\"\\s*:\\s*\\[0,\\s*1,\\s*(\\d+)]").matcher(clips);
            assertTrue(from >= 0 && mark.find(from), state + " has no mark");
            assertEquals(state.getId() * 10, Integer.parseInt(mark.group(1)), state.toString());
        }
    }

    @Test
    void everyMoveIsInTheAnimationFileAndHasItsNumberAlone() throws IOException {
        String clips = Files.readString(ASSETS.resolve("animations/sculptor.animation.json"));
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!state.isSculptMove() || state.isRelicProps()) continue;      // the Delver's are in a file of their own (RelicClipsTest)
            assertTrue(clips.contains("\"" + state.name().toLowerCase(Locale.ROOT) + "\""), state + " has no clip");
            assertEquals(state, VillagerAnimationState.byId(state.getId()), state + " shares its number");
        }
    }
}
