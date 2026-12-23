package com.alex.test.village.villagers.cartographer;

import com.alex.test.animation.VillagerAnimationState;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The files with what he holds in his clips say which clip they are for: renumbering the clips must renumber them too. */
class CartographerClipsTest {

    private static final Path PROPS = Path.of("src/main/resources/assets/towntopia/cartographer_props");
    private static final Pattern ID = Pattern.compile("\"id\"\\s*:\\s*(\\d+)");

    @Test
    void everyClipHasItsThingsUnderItsOwnNumber() throws Exception {
        int clips = 0;
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!state.isCartoWork()) continue;
            Path file = PROPS.resolve(state.name().toLowerCase(Locale.ROOT) + ".json");
            assertTrue(Files.exists(file), file.toString());
            Matcher id = ID.matcher(Files.readString(file));
            assertTrue(id.find(), file.toString());
            assertEquals(state.getId(), Integer.parseInt(id.group(1)), file.toString());
            clips++;
        }
        assertEquals(7, clips);
    }
}
