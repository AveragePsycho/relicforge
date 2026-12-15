package com.jams.relicforge.core;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Outbreak thread G's geometry budget (G7 A): every Bloom growth model is at most 24 boxes, and its "simple" twin in the
 * built-in pack at most 6. Growth fills whole cities, so a model that creeps past the cap costs everywhere at once.
 */
class BloomModelsTest {
    private static final Path FULL = Path.of("src/main/resources/assets/relicforge/models/block/bloom");
    private static final Path SIMPLE = Path.of("src/main/resources/resourcepacks/bloom_simple/assets/relicforge/models/block/bloom");
    private static final Pattern FROM = Pattern.compile("\"from\"\\s*:");

    @Test
    void growthModelsStayInBudget() throws IOException {
        check(FULL, 24, 20);
        check(SIMPLE, 6, 10);
    }

    private static void check(Path dir, int cap, int atLeast) throws IOException {
        List<Path> files;
        try (Stream<Path> s = Files.list(dir)) {
            files = s.filter(p -> p.toString().endsWith(".json")).toList();
        }
        assertTrue(files.size() >= atLeast, dir + ": only " + files.size() + " models");
        for (Path p : files) {
            Matcher m = FROM.matcher(Files.readString(p));
            int n = 0;
            while (m.find()) n++;
            assertTrue(n <= cap, p.getFileName() + ": " + n + " boxes > " + cap);
        }
    }
}
