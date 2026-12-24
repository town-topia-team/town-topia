package com.alex.test;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * toLowerCase() and toUpperCase() without a locale follow the player's system language. On a Turkish
 * machine IRON lowercases to "ıron", which no Identifier accepts, and the server crashed the first
 * time a lumberjack looked for an axe. Every case change in the mod must name Locale.ROOT.
 */
class LocaleSafeCaseTest {
    private static final Pattern NO_LOCALE = Pattern.compile("\\.to(Lower|Upper)Case\\(\\)");

    @Test
    void turkishLowercasesIronWithADotlessI() {
        assertEquals("ıron", "IRON".toLowerCase(Locale.forLanguageTag("tr")));
        assertEquals("iron", "IRON".toLowerCase(Locale.ROOT));
    }

    @Test
    void mainSourcesNeverChangeCaseWithoutALocale() throws IOException {
        Path root = Path.of("src/main/java");
        assertTrue(Files.isDirectory(root), "run from the project directory");
        List<String> hits = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                List<String> lines = Files.readAllLines(file);
                for (int i = 0; i < lines.size(); i++) {
                    if (NO_LOCALE.matcher(lines.get(i)).find()) hits.add(root.relativize(file) + ":" + (i + 1));
                }
            }
        }
        assertTrue(hits.isEmpty(), "use toLowerCase(Locale.ROOT) / toUpperCase(Locale.ROOT) in: " + hits);
    }
}
