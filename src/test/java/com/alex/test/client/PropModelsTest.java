package com.alex.test.client;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The things villagers work with, by name: clip files, the list in {@link CookProps} and the model files belong together. */
class PropModelsTest {

    private static final Path ASSETS = Path.of("src/main/resources/assets/towntopia");
    private static final Path LIST = Path.of("src/main/java/com/alex/test/client/CookProps.java");
    private static final Pattern MODEL = Pattern.compile("\"model\"\\s*:\\s*\"([^\"]+)\"");

    /** One name that is not in the list, and the game draws the whole clip without any of its things. */
    @Test
    void everyThingInAClipIsInTheList() throws IOException {
        String source = Files.readString(LIST);
        Set<String> models = quoted(source, "MODELS = List.of(", "\\);");
        Set<String> special = new HashSet<>();
        Matcher own = Pattern.compile("case ((?:\"[a-z0-9_]+\"(?:, )?)+) ->").matcher(source.substring(source.indexOf("static int model(")));
        while (own.find()) for (String name : own.group(1).split(", ")) special.add(name.substring(1, name.length() - 1));
        Set<String> unknown = new TreeSet<>();
        int things = 0;
        for (String job : quoted(source, "JOBS = List.of(", "\\);")) {
            try (DirectoryStream<Path> clips = Files.newDirectoryStream(ASSETS.resolve(job + "_props"), "*.json")) {
                for (Path clip : clips) {
                    Matcher model = MODEL.matcher(Files.readString(clip));
                    while (model.find()) {
                        things++;
                        String name = model.group(1);
                        if (!special.contains(name) && !models.contains(job + "_prop/" + name)) unknown.add(job + "/" + clip.getFileName() + ": " + name);
                    }
                }
            }
        }
        assertTrue(things > 100, "only " + things + " things found");
        assertEquals(Set.of(), unknown);
    }

    @Test
    void everyNameInTheListHasItsModelFile() throws IOException {
        Set<String> missing = new TreeSet<>();
        for (String model : quoted(Files.readString(LIST), "MODELS = List.of(", "\\);"))
            if (!Files.isRegularFile(ASSETS.resolve("models/" + model + ".json"))) missing.add(model);
        assertEquals(Set.of(), missing);
    }

    /** The quoted words of a list in the source, without its comments (the class itself needs the game to load). */
    private static Set<String> quoted(String source, String from, String to) {
        int start = source.indexOf(from);
        assertTrue(start >= 0, from);
        String list = source.substring(start + from.length()).replaceAll("(?m)//.*$", "").split(to, 2)[0];
        Set<String> words = new HashSet<>();
        Matcher word = Pattern.compile("\"([^\"]+)\"").matcher(list);
        while (word.find()) words.add(word.group(1));
        assertTrue(!words.isEmpty(), from);
        return words;
    }
}
