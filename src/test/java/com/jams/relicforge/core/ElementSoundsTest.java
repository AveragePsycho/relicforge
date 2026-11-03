package com.jams.relicforge.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Polish P6: every element casts and lands with its own subtitled sounds (tools/gen_element_sounds.py), never vanilla. */
class ElementSoundsTest {

    @Test
    void everyElementHasItsOwnSubtitledSounds() throws IOException {
        try (Stream<Path> files = Files.list(Path.of("src/main/resources/data/relicforge/relicforge/element"))) {
            for (Path p : files.toList()) {
                String id = p.getFileName().toString().replace(".json", "");
                for (String kind : new String[] {"cast", "impact"}) {
                    String event = "element." + id + "." + kind;
                    BossFixture.assertSubtitled(event);
                    for (JsonElement s : BossFixture.sounds().getAsJsonObject(event).getAsJsonArray("sounds")) {
                        String name = s.getAsJsonObject().get("name").getAsString();
                        assertTrue(name.startsWith("relicforge:"), event + " plays " + name);
                        assertTrue(Files.exists(Path.of("src/main/resources/assets/relicforge/sounds", name.substring(11) + ".ogg")), event + " file missing");
                    }
                }
                JsonObject spec = OpenMusicTest.json(p.toString());
                for (String key : new String[] {"cast_sound", "impact_sound"}) {
                    if (spec.has(key)) assertFalse(spec.get(key).getAsString().startsWith("minecraft:"), id + " " + key + " is vanilla");
                }
            }
        }
    }
}
