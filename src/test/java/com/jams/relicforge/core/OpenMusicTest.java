package com.jams.relicforge.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Polish P6: every open-licence track in tools/music_sources.json is built, declared and credited, and every one of our
 * biomes that names music or an ambient loop names an event sounds.json has, so no dimension falls back to silence.
 */
class OpenMusicTest {

    static JsonObject json(String path) throws IOException {
        return JsonParser.parseString(Files.readString(Path.of(path))).getAsJsonObject();
    }

    @Test
    void everyTrackIsBuiltDeclaredAndCredited() throws IOException {
        JsonObject sounds = json("src/main/resources/assets/relicforge/sounds.json");
        String credits = Files.readString(Path.of("src/main/resources/assets/relicforge/sounds/music/CREDITS.md"));
        for (JsonElement e : json("tools/music_sources.json").getAsJsonArray("tracks")) {
            JsonObject t = e.getAsJsonObject();
            String name = t.get("name").getAsString();
            assertTrue(Files.exists(Path.of("src/main/resources/assets/relicforge/sounds/music/" + name + ".ogg")), name + ".ogg missing");
            assertTrue(sounds.has(t.get("event").getAsString()), "sounds.json lacks " + t.get("event").getAsString());
            assertTrue(credits.contains(name + ".ogg"), name + " not credited");
        }
    }

    @Test
    void ourBiomesNameSoundsWeHave() throws IOException {
        JsonObject sounds = json("src/main/resources/assets/relicforge/sounds.json");
        try (Stream<Path> files = Files.list(Path.of("src/main/resources/data/relicforge/worldgen/biome"))) {
            for (Path p : files.toList()) {
                JsonObject fx = json(p.toString()).getAsJsonObject("effects");
                for (String key : new String[] {"music", "ambient_sound"}) {
                    if (!fx.has(key)) continue;
                    JsonElement v = key.equals("music") ? fx.getAsJsonObject(key).get("sound") : fx.get(key);
                    String id = v.isJsonObject() ? v.getAsJsonObject().get("sound_id").getAsString() : v.getAsString();
                    if (!id.startsWith("relicforge:")) continue;
                    assertTrue(sounds.has(id.substring("relicforge:".length())), p.getFileName() + " names a missing " + id);
                }
            }
        }
        // The six Backrooms levels and the new places no longer share the Lobby's music.
        for (String b : new String[] {"hotel", "mall", "school", "parkade", "library", "boiler_rooms", "research_floor", "off_plan"}) {
            JsonObject fx = json("src/main/resources/data/relicforge/worldgen/biome/" + b + ".json").getAsJsonObject("effects");
            String id = fx.getAsJsonObject("music").getAsJsonObject("sound").get("sound_id").getAsString();
            assertTrue(!id.equals("relicforge:music.backrooms"), b + " still plays the Lobby's music");
        }
    }
}
