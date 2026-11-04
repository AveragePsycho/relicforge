package com.jams.relicforge.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * No flat item sprites (rf316, and again in the 2026-10-25 audit, where six had slipped back in): every item model
 * is a cuboid model, not vanilla's {@code item/generated} or {@code item/handheld}. Spawn eggs use their own
 * template. Paper-thin things are still cuboids (a 0.4-px card), see tools/gen_rune_items.py.
 */
class NoFlatItemTest {
    static final Path ITEMS = Path.of("src/main/resources/assets/relicforge/models/item");

    @Test
    void noItemModelIsAFlatSprite() throws IOException {
        List<String> flat = new ArrayList<>();
        try (Stream<Path> files = Files.list(ITEMS)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                JsonObject m = JsonParser.parseString(Files.readString(p)).getAsJsonObject();
                if (!m.has("parent")) continue;
                String parent = m.get("parent").getAsString().replace("minecraft:", "");
                if (parent.equals("item/generated") || parent.equals("item/handheld")) flat.add(p.getFileName().toString());
            }
        }
        assertTrue(flat.isEmpty(), "flat item sprites (make them cuboid models): " + flat);
    }
}
