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

    /** The channel count in an Ogg Vorbis file's identification header. */
    static int channels(Path ogg) throws IOException {
        byte[] b = Files.readAllBytes(ogg);
        for (int i = 0; i + 11 < b.length; i++) {
            if (b[i] == 1 && b[i + 1] == 'v' && b[i + 2] == 'o' && b[i + 3] == 'r' && b[i + 4] == 'b' && b[i + 5] == 'i' && b[i + 6] == 's') {
                return b[i + 11];
            }
        }
        throw new IOException(ogg + " has no Vorbis header");
    }

    @Test
    void backroomsMusicIsPlayedFromTheLevel() throws IOException {
        // Every Backrooms level's music is placed in the level (client LevelScore): mono files, with a reach to carry.
        JsonObject sounds = json("src/main/resources/assets/relicforge/sounds.json");
        for (String b : new String[] {"backrooms", "pool_rooms", "hotel", "mall", "school", "parkade", "library", "boiler_rooms",
                "research_floor", "off_plan", "abyss"}) {
            JsonObject fx = json("src/main/resources/data/relicforge/worldgen/biome/" + b + ".json").getAsJsonObject("effects");
            String id = fx.getAsJsonObject("music").getAsJsonObject("sound").get("sound_id").getAsString();
            assertTrue(com.jams.relicforge.core.backrooms.LevelMusic.PLACED.contains(id.substring("relicforge:".length())),
                    b + "'s music isn't placed in the level");
            for (JsonElement e : sounds.getAsJsonObject(id.substring("relicforge:".length())).getAsJsonArray("sounds")) {
                JsonObject s = e.getAsJsonObject();
                String file = s.get("name").getAsString().substring("relicforge:".length());
                assertTrue(s.has("attenuation_distance") && s.get("attenuation_distance").getAsInt() >= 48, file + " needs a reach");
                Path ogg = Path.of("src/main/resources/assets/relicforge/sounds/" + file + ".ogg");
                assertTrue(channels(ogg) == 1, file + " must be mono so the game can place it");
            }
        }
    }

    @Test
    void everyLevelHasItsOwnMood() throws IOException {
        // No Backrooms level falls back to vanilla's cave mood; its own takes are mono, so the client can place them.
        JsonObject sounds = json("src/main/resources/assets/relicforge/sounds.json");
        for (String level : com.jams.relicforge.core.backrooms.LevelMusic.MOOD_LEVELS) {
            String biome = level.equals("lobby") ? "backrooms" : level;
            JsonObject mood = json("src/main/resources/data/relicforge/worldgen/biome/" + biome + ".json").getAsJsonObject("effects")
                    .getAsJsonObject("mood_sound");
            String id = mood.getAsJsonObject("sound").get("sound_id").getAsString();
            assertTrue(id.equals("relicforge:mood." + level), biome + " plays " + id);
            assertTrue(com.jams.relicforge.core.backrooms.LevelMusic.mood("mood." + level), level);
            for (JsonElement e : sounds.getAsJsonObject("mood." + level).getAsJsonArray("sounds")) {
                String file = e.getAsJsonObject().get("name").getAsString().substring("relicforge:".length());
                assertTrue(channels(Path.of("src/main/resources/assets/relicforge/sounds/" + file + ".ogg")) == 1, file + " must be mono");
            }
        }
    }

    @Test
    void everyLevelHasItsOwnDoors() throws IOException {
        JsonObject sounds = json("src/main/resources/assets/relicforge/sounds.json");
        JsonObject lang = json("src/main/resources/assets/relicforge/lang/en_us.json");
        for (String level : com.jams.relicforge.core.backrooms.LevelMusic.DOOR_LEVELS) {
            for (String way : new String[] {"open", "close"}) {
                JsonObject ev = sounds.getAsJsonObject("door." + level + "." + way);
                assertTrue(ev != null, level + " has no door " + way);
                assertTrue(lang.has(ev.get("subtitle").getAsString()), level + " door subtitle");
                for (JsonElement e : ev.getAsJsonArray("sounds")) {
                    String file = e.getAsString().substring("relicforge:".length());
                    assertTrue(channels(Path.of("src/main/resources/assets/relicforge/sounds/" + file + ".ogg")) == 1, file + " must be mono");
                }
            }
        }
    }
}
