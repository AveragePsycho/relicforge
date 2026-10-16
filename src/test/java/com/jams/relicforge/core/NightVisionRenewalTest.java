package com.jams.relicforge.core;

import com.jams.relicforge.core.data.Json;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * rf387: night vision flickers once it has 10 s or less left, so an interval rule that keeps it up must give it at
 * least its interval plus 10 s, or the wearer's sight pulses between renewals.
 */
class NightVisionRenewalTest {
    private static final double FLICKER_SECONDS = 10;

    @Test
    void intervalNightVisionNeverRunsLowEnoughToFlicker() throws IOException {
        List<String> bad = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/resources/data"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".json")).toList()) {
                visit(Json.parse(Files.readString(p)), p.toString(), bad);
            }
        }
        assertTrue(bad.isEmpty(), "night vision runs under 10 s before it's renewed: " + bad);
    }

    private static void visit(Object node, String where, List<String> bad) {
        if (node instanceof List<?> list) {
            for (Object o : list) visit(o, where, bad);
        } else if (node instanceof Map<?, ?> map) {
            if ("interval".equals(map.get("when")) && map.get("if") instanceof Map<?, ?> cond
                    && cond.get("seconds") instanceof Number every && map.get("do") instanceof List<?> effects) {
                for (Object fx : effects) {
                    if (fx instanceof Map<?, ?> f && "minecraft:night_vision".equals(f.get("effect"))
                            && f.get("seconds") instanceof Number s && s.doubleValue() < every.doubleValue() + FLICKER_SECONDS) {
                        bad.add(where + " (" + s + " s every " + every + " s)");
                    }
                }
            }
            for (Object o : map.values()) visit(o, where, bad);
        }
    }
}
