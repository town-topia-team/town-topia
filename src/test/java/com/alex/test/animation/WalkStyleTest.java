package com.alex.test.animation;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class WalkStyleTest {

    private static final String FILE = read(WalkStyle.FILE);

    private static String read(String name) {
        try {
            return Files.readString(Path.of("src/main/resources/assets/towntopia", name));
        } catch (IOException e) {
            throw new AssertionError(name, e);
        }
    }

    @Test
    void everyWalkIsThereAndKeepsTheBeatOfTheOldOne() {
        assertTrue(Pattern.compile("\"mixamo_walk\": *\\{\\s*\"loop\": *true,\\s*\"animation_length\": *1\\.0333").matcher(read("animations/base_villager.animation.json")).find(),
                "the plain walk is no longer 1.0333 s long");
        for (WalkStyle style : WalkStyle.values()) {
            if (style == WalkStyle.PLAIN) continue;
            Matcher m = Pattern.compile("\"" + style.clip + "\": \\{\"loop\": true, \"animation_length\": ([0-9.]+)").matcher(FILE);
            assertTrue(m.find(), "no clip " + style.clip);
            assertEquals(WalkStyle.ROUND * style.rounds, Double.parseDouble(m.group(1)), 0.002, style.clip);
        }
        assertFalse(Pattern.compile("\"\\d+\": \\[").matcher(FILE).find(), "a key without a point: JavaScript would sort it first");
    }

    @Test
    void theRoundIsTheSameWhicheverTheClip() {
        assertEquals(0.5, WalkStyle.PLAIN.round(0.5), 1e-9);
        assertEquals(0.5, WalkStyle.JOKER.round(0.375), 1e-9);
        assertTrue(Double.isNaN(WalkStyle.JOKER.round(Double.NaN)));
    }

    @Test
    void whoWalksHow() {
        assertEquals(WalkStyle.GRUMBLER, WalkStyle.of("GRUMBLER", false, false, 5));
        assertEquals(WalkStyle.PLAIN, WalkStyle.of("NATURE", false, false, 5));
        assertEquals(WalkStyle.PLAIN, WalkStyle.of("", false, false, 5));
        // no diary character of those names, and none may become one by accident
        assertEquals(WalkStyle.PLAIN, WalkStyle.of("MARCH", false, false, 5));
        assertEquals(WalkStyle.MARCH, WalkStyle.of("GRUMBLER", true, false, 5));
        Map<WalkStyle, Integer> children = new EnumMap<>(WalkStyle.class);
        for (int i = 0; i < 3000; i++) children.merge(WalkStyle.of("", false, true, i * 7919), 1, Integer::sum);
        assertEquals(2, children.size());
        assertEquals(1000, children.get(WalkStyle.SKIP), 120);
        for (int i = 0; i < 50; i++) assertEquals(WalkStyle.of("", false, true, i), WalkStyle.of("", false, true, i));
    }

    @Test
    void aWorrierWorriesOnlyWithAReason() {
        assertEquals(WalkStyle.PLAIN, WalkStyle.WORRIER.now(false));
        assertEquals(WalkStyle.WORRIER, WalkStyle.WORRIER.now(true));
        for (WalkStyle style : WalkStyle.values()) if (style != WalkStyle.WORRIER) assertEquals(style, style.now(false));
        assertFalse(WalkStyle.worries(false, 75f, false, false));
        assertTrue(WalkStyle.worries(false, 75f, true, false));
        assertTrue(WalkStyle.worries(false, 75f, false, true));
        assertTrue(WalkStyle.worries(false, 44f, false, false));
        // no flicker about the edge
        assertFalse(WalkStyle.worries(false, 48f, false, false));
        assertTrue(WalkStyle.worries(true, 48f, false, false));
        assertFalse(WalkStyle.worries(true, 53f, false, false));
    }

    @Test
    void theNumberSentComesBack() {
        for (WalkStyle style : WalkStyle.values()) assertEquals(style, WalkStyle.byNumber(style.ordinal()));
        assertEquals(WalkStyle.PLAIN, WalkStyle.byNumber(-1));
        assertEquals(WalkStyle.PLAIN, WalkStyle.byNumber(99));
    }

    @Test
    void noTwoAlikeAndNobodyQuicker() {
        double least = 9, most = 0;
        for (int i = 0; i < 2000; i++) {
            double steps = WalkStyle.stepsOf(i * 104729);
            float swing = WalkStyle.swingOf(i * 104729);
            assertTrue(steps >= 0.95 && steps <= 1, "steps " + steps);
            assertTrue(swing >= 0.88f && swing <= 1.121f, "swing " + swing);
            least = Math.min(least, steps);
            most = Math.max(most, steps);
        }
        assertTrue(most - least > 0.045);
    }
}
