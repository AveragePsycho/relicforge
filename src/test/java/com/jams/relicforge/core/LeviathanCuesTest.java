package com.jams.relicforge.core;

import com.jams.relicforge.core.backrooms.boss.BossCues;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** Polish (Leviathan to the Department Head bar): every cue the Leviathan plays is a real one, and its own sounds exist. */
class LeviathanCuesTest {

    @Test
    void everyCueItPlaysIsInTheTable() throws IOException {
        String src = Files.readString(Path.of("src/main/java/com/jams/relicforge/entity/Leviathan.java"));
        Matcher m = Pattern.compile("\"(abyss\\.[a-z_]+)\"").matcher(src);
        int n = 0;
        while (m.find()) {
            String id = m.group(1);
            assertDoesNotThrow(() -> BossCues.get(id), "Leviathan plays " + id + ", which BossCues lacks");
            n++;
        }
        assertTrue(n >= 15, "found only " + n + " cues");
        assertFalse(src.contains("SoundEvents.WARDEN_ROAR") || src.contains("SoundEvents.ELDER_GUARDIAN_CURSE"),
                "the Leviathan plays raw vanilla sounds again (their subtitles name the wrong creature)");
    }

    @Test
    void itsCallAndMusicHaveTheirFiles() throws IOException {
        String sounds = Files.readString(Path.of("src/main/resources/assets/relicforge/sounds.json"));
        assertTrue(sounds.contains("\"leviathan.call\":"));
        assertTrue(sounds.contains("\"music.abyss\":"));
        for (String f : new String[] {"backrooms/leviathan_call_1", "backrooms/leviathan_call_2", "music/abyss_reservoir", "music/abyss_sounding"}) {
            assertTrue(Files.exists(Path.of("src/main/resources/assets/relicforge/sounds/" + f + ".ogg")), f);
        }
        String biome = Files.readString(Path.of("src/main/resources/data/relicforge/worldgen/biome/abyss.json"));
        assertTrue(biome.contains("relicforge:music.abyss"), "the Abyss borrows another level's music");
    }
}
