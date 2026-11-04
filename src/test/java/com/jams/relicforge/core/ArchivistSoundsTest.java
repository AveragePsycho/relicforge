package com.jams.relicforge.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Polish P6: the Archivist finale speaks with its own cues (archivist.ArchivistSounds, tools/gen_archivist_sounds.py):
 * each is built, subtitled and mono, and the fight no longer reaches for the vanilla sounds they replaced.
 */
class ArchivistSoundsTest {
    static final List<String> REPLACED = List.of("WARDEN_HEARTBEAT", "BOOK_PAGE_TURN", "GENERIC_EXPLODE", "BEACON_ACTIVATE",
            "BEACON_POWER_SELECT", "BOOK_PUT", "WARDEN_ATTACK_IMPACT", "ANVIL_LAND", "RAVAGER_ROAR", "BEACON_DEACTIVATE",
            "WARDEN_TENDRIL_CLICKS", "WARDEN_SONIC_CHARGE", "WARDEN_ROAR", "WARDEN_HURT", "SHIELD_BLOCK", "SLIME_SQUISH");

    @Test
    void everyCueIsBuiltAndSubtitled() throws IOException {
        JsonObject sounds = OpenMusicTest.json("src/main/resources/assets/relicforge/sounds.json");
        JsonObject lang = OpenMusicTest.json("src/main/resources/assets/relicforge/lang/en_us.json");
        String src = Files.readString(Path.of("src/main/java/com/jams/relicforge/archivist/ArchivistSounds.java"));
        int cues = 0;
        for (String key : sounds.keySet()) {
            if (!key.startsWith("archivist.")) continue;
            cues++;
            JsonObject ev = sounds.getAsJsonObject(key);
            assertTrue(lang.has(ev.get("subtitle").getAsString()), key + " subtitle");
            assertTrue(src.contains("of(\"" + key.substring("archivist.".length()) + "\")"), key + " has no constant");
            for (JsonElement e : ev.getAsJsonArray("sounds")) {
                Path ogg = Path.of("src/main/resources/assets/relicforge/sounds/" + e.getAsString().substring("relicforge:".length()) + ".ogg");
                assertTrue(OpenMusicTest.channels(ogg) == 1, ogg + " must be mono");
            }
        }
        assertTrue(cues == REPLACED.size(), "one cue per replaced vanilla sound, got " + cues);
    }

    @Test
    void theFightNoLongerBorrowsThem() throws IOException {
        try (Stream<Path> files = Stream.concat(Files.walk(Path.of("src/main/java/com/jams/relicforge/archivist")),
                Files.walk(Path.of("src/main/java/com/jams/relicforge/client/archivist")))) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String s = Files.readString(f);
                for (String v : REPLACED) {
                    assertTrue(!s.matches("(?s).*SoundEvents\\." + v + "\\b(?!\\.).*"), f + " still plays vanilla " + v);
                }
            }
        }
    }
}
