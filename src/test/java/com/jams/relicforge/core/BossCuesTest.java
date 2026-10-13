package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.boss.BossCues;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Polish 11: every Department Head cue's events are in sounds.json, and every named cue has its subtitle. */
class BossCuesTest {

    private static String read(String file) throws IOException {
        return Files.readString(Path.of("src/main/resources/assets/relicforge/" + file));
    }

    @Test
    void everyEventIsInSoundsJson() throws IOException {
        String sounds = read("sounds.json");
        for (String e : BossCues.events()) assertTrue(sounds.contains("\"" + e + "\":"), "sounds.json lacks " + e);
    }

    @Test
    void everyNamedCueHasASubtitle() throws IOException {
        String sounds = read("sounds.json"), lang = read("lang/en_us.json");
        for (BossCues.Cue c : BossCues.all().values()) {
            assertFalse(c.layers().isEmpty(), c.id() + " has no layers");
            if (!c.subtitled()) continue;
            assertTrue(sounds.contains("\"subtitle\": \"" + c.subtitleKey() + "\""), "sounds.json gives " + c.id() + " no subtitle");
            assertTrue(lang.contains("\"" + c.subtitleKey() + "\":"), "en_us.json lacks " + c.subtitleKey());
        }
    }

    @Test
    void layersAreSane() {
        for (BossCues.Cue c : BossCues.all().values()) {
            for (BossCues.Layer l : c.layers()) {
                assertTrue(l.volume() > 0 && l.volume() <= 1.5f, c.id() + " volume " + l.volume());
                assertTrue(l.pitch() >= 0.5f && l.pitch() <= 2f, c.id() + " pitch " + l.pitch());
                assertTrue(l.delay() >= 0 && l.delay() <= 40, c.id() + " delay " + l.delay());
                assertTrue(l.sound().matches("[a-z0-9_.]+"), c.id() + " sound " + l.sound());
            }
        }
    }
}
