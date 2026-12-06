package com.jams.relicforge.core;

import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.core.visual.SceneSprite;
import com.jams.relicforge.core.visual.SceneTheme;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Plan 04: no two places share a look, and every look is drawn with particles that exist. */
class SceneLookTest {
    /**
     * Pairs of looks allowed close body colours on purpose ("A/B", in declaration order): pale things whose sprite and
     * motion already tell them apart. Tube light is a glowing arc that dies in two frames; chalk a matte cloud that
     * hangs; paper flat spinning flakes; steam a fast jet; thread a taut glowing line.
     */
    private static final Set<String> SHARED = Set.of("TUBE_LIGHT/CHALK", "TUBE_LIGHT/PAPER", "BOILER_STEAM/CHALK",
            "BOILER_STEAM/THREAD", "CHALK/PAPER", "CHALK/THREAD", "POOL_WATER/SPECIMEN");

    @Test
    void noTwoLooksHaveTheSameBodyColour() {
        SceneLook[] all = SceneLook.values();
        for (int i = 0; i < all.length; i++)
            for (int j = i + 1; j < all.length; j++) {
                if (SHARED.contains(all[i].name() + "/" + all[j].name())) continue;
                double d = SceneTheme.distance(all[i].bodyFrom, all[j].bodyFrom);
                assertTrue(d >= 40, all[i] + " and " + all[j] + " bodies are only " + Math.round(d) + " apart");
            }
    }

    @Test
    void everyLookNamesParticlesThatExist() {
        for (SceneLook l : SceneLook.values())
            for (SceneSprite s : new SceneSprite[] {l.body, l.accent}) {
                if (s.particle == null) continue;
                Path json = Path.of("src/main/resources/assets/relicforge/particles", s.particle + ".json");
                assertTrue(Files.exists(json), l + " uses " + s + " but " + json + " is missing");
            }
    }

    @Test
    void looksStayInReason() {
        for (SceneLook l : SceneLook.values()) {
            assertTrue(l.scale > 0.02f && l.scale < 1f, l + " scale");
            assertTrue(l.life >= 2 && l.life <= 60, l + " life");
            for (int c : new int[] {l.bodyFrom, l.bodyTo, l.accentFrom, l.accentTo})
                assertTrue(c != 0 && c != 0xFFFFFF && (c & ~0xFFFFFF) == 0, l + " colour " + Integer.toHexString(c) + " (no pure black or white)");
            assertEquals(l, SceneLook.byId(l.id()));
        }
    }
}
