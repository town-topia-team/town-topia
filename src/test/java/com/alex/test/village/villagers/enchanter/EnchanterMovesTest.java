package com.alex.test.village.villagers.enchanter;

import com.alex.test.animation.VillagerAnimationState;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The enchanter's moves as they ship (tools/enchanter) against what the code counts on, and the order they are played in. */
class EnchanterMovesTest {

    private static final Path ASSETS = Path.of("src/main/resources/assets/towntopia");
    /** The tool a book is fitted to: the worker's own, not a model (CookProps). */
    private static final String ITEM = "item";

    /** The server paces it by cycleTicks: a clip baked longer would be cut off, a missing one leave it standing. */
    @Test
    void theClipsAndTheirPropsAreAsLongAsTheGameThinks() throws IOException {
        String clips = Files.readString(ASSETS.resolve("geckolib/animations/enchanter.animation.json"));
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!state.isEnchanterWork()) continue;
            String name = state.name().toLowerCase(Locale.ROOT);
            int ticks = VillagerAnimationState.cycleTicks(state);
            Matcher clip = find("\"" + name + "\": \\{\"loop\": ([^,]+), \"animation_length\": ([0-9.]+)", clips, name);
            assertEquals(state.isEnchanterLoop(), clip.group(1).equals("true"), name + " loop " + clip.group(1));
            assertEquals(ticks, Double.parseDouble(clip.group(2)) * 20, 0.01, name);

            String track = Files.readString(ASSETS.resolve("enchanter_props/" + name + ".json"));
            Matcher head = find("\"clip\": \"(\\w+)\", \"id\": (\\d+), \"length\": ([0-9.]+), \"fps\": 20", track, name);
            assertEquals(name, head.group(1));
            assertEquals(state.getId(), Integer.parseInt(head.group(2)), name);
            assertEquals(ticks, Double.parseDouble(head.group(3)) * 20, 0.01, name);
            Matcher prop = Pattern.compile("\"model\": \"(\\w+)\"").matcher(track);
            while (prop.find()) {
                assertTrue(prop.group(1).equals(ITEM) || prop.group(1).startsWith("lying")
                        || Files.exists(ASSETS.resolve("models/enchanter_prop/" + prop.group(1) + ".json")), name + ": " + prop.group(1));
            }
        }
    }

    /** Whatever the book and the time: no move is cut off before its end, but the loops. */
    @Test
    void noMoveIsCutOff() {
        Random random = new Random(5);
        for (int run = 0; run < 4000; run++) {
            boolean reads = random.nextInt(4) == 0;
            int time = reads ? 200 + random.nextInt(201) : 320 + random.nextInt(480);
            EnchanterMoves moves = reads ? EnchanterMoves.reading() : EnchanterMoves.writing(1 + random.nextInt(5));
            VillagerAnimationState last = null;
            for (int left = time - 1; left >= 0; left--) {
                int before = moves.shownClipTicks() + 1;
                boolean fresh = moves.tick(left, random);
                if (fresh && last != null && !last.isEnchanterLoop()) {
                    assertTrue(before >= VillagerAnimationState.cycleTicks(last), last + " cut off at " + before + " by " + moves.now());
                }
                last = moves.now();
            }
            // Read up: the book is back on the shelf as the time is up. Written: it is at the page, for the seal.
            if (!reads) assertEquals(VillagerAnimationState.ENCH_WRITE, last, "a book of " + time);
            else if (last == VillagerAnimationState.ENCH_AHA) {
                assertEquals(0, moves.shownClipTicks() - VillagerAnimationState.cycleTicks(last), 8, "read for " + time);
            }
        }
    }

    private static Matcher find(String pattern, String in, String name) {
        Matcher found = Pattern.compile(pattern).matcher(in);
        assertTrue(found.find(), name + ": nothing like " + pattern);
        return found;
    }
}
