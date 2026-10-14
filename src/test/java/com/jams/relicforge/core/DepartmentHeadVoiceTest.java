package com.jams.relicforge.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Polish package 10: every Department Head speaks with its own subtitled voice, and a defeat has its sting. */
class DepartmentHeadVoiceTest {
    static final Path ASSETS = Path.of("src/main/resources/assets/relicforge");

    @Test
    void everyHeadHasItsOwnSubtitledVoice() throws IOException {
        JsonObject sounds = JsonParser.parseString(Files.readString(ASSETS.resolve("sounds.json"))).getAsJsonObject();
        JsonObject lang = JsonParser.parseString(Files.readString(ASSETS.resolve("lang/en_us.json"))).getAsJsonObject();
        for (BossSheet sheet : BossSheet.ALL.values()) {
            if (sheet == BossSheet.ABYSS) continue;   // (the Leviathan isn't a Department Head's body: its sounds are the sea's)
            for (String kind : new String[] {"ambient", "hurt", "death"}) {
                String id = "department_head." + sheet.role() + "." + kind;
                assertTrue(sounds.has(id), "voice " + id);
                assertTrue(sounds.has(id + "_layer"), "layer " + id);
                JsonObject e = sounds.getAsJsonObject(id);
                assertTrue(e.has("subtitle") && lang.has(e.get("subtitle").getAsString()), "subtitled " + id);
                assertFalse(sounds.getAsJsonObject(id + "_layer").has("subtitle"), "one subtitle per cue: " + id);
            }
        }
        for (String id : new String[] {"department_head.defeat", "mutant.far"}) {
            assertTrue(sounds.has(id) && lang.has(sounds.getAsJsonObject(id).get("subtitle").getAsString()), id);
        }
        assertTrue(lang.has("message.relicforge.backrooms.boss.defeated"));
        assertTrue(lang.has("message.relicforge.backrooms.boss.out_of_room"));
    }
}
