package com.alex.test.village.golem;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The server's timing of a golem's move is the move file's. */
class GolemMoveTest {

    @Test
    void everyMoveHasItsFileWithTheSameTimes() throws IOException {
        for (GolemMove move : GolemMove.values()) {
            String file = Files.readString(Path.of("src/main/resources/assets/towntopia/golem_clips", move.clip + ".json"));
            double length = number(file, "\"length\"\\s*:\\s*([0-9.]+)", 1);
            Matcher hold = Pattern.compile("\"hold\"\\s*:\\s*\\[\\s*([0-9.]+)\\s*,\\s*([0-9.]+)").matcher(file);
            boolean holds = hold.find();
            assertEquals(Math.round((holds ? Double.parseDouble(hold.group(1)) : length) * 20), move.reached(), move + " reached");
            assertEquals(holds ? Math.round((length - Double.parseDouble(hold.group(2))) * 20) : 0, move.back(), move + " back");
        }
    }

    private static double number(String file, String pattern, int group) {
        Matcher m = Pattern.compile(pattern).matcher(file);
        assertTrue(m.find(), pattern);
        return Double.parseDouble(m.group(group));
    }

    /** The dance goes round in whole rounds between where it is reached and where it lets go: the visit ends it only there. */
    @Test
    void theDancesRoundIsItsClips() throws IOException {
        String file = Files.readString(Path.of("src/main/resources/assets/towntopia/golem_clips/dance.json"));
        double from = number(file, "\"hold\"\\s*:\\s*\\[\\s*([0-9.]+)", 1), to = number(file, "\"hold\"\\s*:\\s*\\[\\s*[0-9.]+\\s*,\\s*([0-9.]+)", 1);
        assertEquals(Math.round((to - from) * 20), GolemMove.DANCE_ROUND);
        assertTrue(GolemMove.isDanceRoundOver(GolemMove.DANCE.reached() + GolemMove.DANCE_ROUND));
        assertFalse(GolemMove.isDanceRoundOver(GolemMove.DANCE.reached() + GolemMove.DANCE_ROUND / 2));
    }
}
