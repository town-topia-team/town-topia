package com.alex.test.village.villagers.rancher;

import com.alex.test.animation.VillagerAnimationState;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RancherClipsTest {

    /**
     * The shared animation file is written by many hands. A clip lost there gives no word in the log: he only stands
     * at the animal with nothing in his hands, and then the wool comes.
     */
    @Test
    void everyJobHasItsClipAndItsProps() throws Exception {
        String clips = read("geckolib/animations/base_villager.animation.json");
        int jobs = 0;
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!state.isRanchWork()) continue;
            jobs++;
            String name = state.name().toLowerCase(Locale.ROOT);
            var clip = Pattern.compile("\"" + name + "\":\\s*\\{\\s*\"loop\":\\s*[^,]+,\\s*\"animation_length\":\\s*([0-9.]+)").matcher(clips);
            assertTrue(clip.find(), name + " is not in the file");
            assertEquals(VillagerAnimationState.RANCH_TICKS, Double.parseDouble(clip.group(1)) * 20, 0.01, name);
            assertFalse(clip.find(), name + " is in the file twice");
            assertTrue(state.ranchMoment() > 0 && state.ranchMoment() < VillagerAnimationState.RANCH_TICKS, name);

            String props = read("rancher_props/" + name + ".json");
            assertTrue(props.contains("\"id\": " + state.getId() + ","), name);
            assertFalse(props.contains("NaN") || props.contains("Infinity"), name + ": the game drops the whole file");
            // What he holds is one of Minecraft's own models, never a home-made one; "item" is the thing he works on.
            var model = Pattern.compile("\"model\":\\s*\"([^\"]+)\"").matcher(props);
            int things = 0;
            while (model.find()) {
                things++;
                if (model.group(1).equals("item")) continue;
                String thing = read("models/rancher_prop/" + model.group(1) + ".json");
                assertTrue(thing.matches("(?s)\\s*\\{\\s*\"parent\":\\s*\"minecraft:[a-z_/]+\"\\s*}\\s*"), name + ": " + model.group(1));
            }
            assertTrue(things > 0, name + " has nothing in his hands");
        }
        assertEquals(7, jobs);
    }

    private static String read(String file) throws Exception {
        try (var in = RancherClipsTest.class.getResourceAsStream("/assets/towntopia/" + file)) {
            assertNotNull(in, file);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
