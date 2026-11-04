package com.jams.relicforge.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Polish P6: the Blight bosses', Metamorph's and Behemoth's own lead layers and the seven cornerstone signatures
 * (tools/gen_blight_boss_sounds.py, gen_flesh_sounds.py, gen_cornerstone_sounds.py) are built and mono, the signatures
 * are subtitled, and those cornerstones no longer reach for the shared amethyst and beacon sounds.
 */
class BossAndCornerstoneSoundsTest {
    static final List<String> PREFIXES = List.of("blight.", "shape.", "behemoth.", "cornerstone.");
    static final List<String> SERVICES = List.of("prism/PrismService", "mind/MindlinkService", "glass/GlassService",
            "dream/DreamService", "barrier/BarrierService", "nullspace/NullspaceService", "covenant/CovenantService");

    @Test
    void ownSoundsAreBuilt() throws IOException {
        JsonObject sounds = OpenMusicTest.json("src/main/resources/assets/relicforge/sounds.json");
        JsonObject lang = OpenMusicTest.json("src/main/resources/assets/relicforge/lang/en_us.json");
        int corner = 0;
        for (String key : sounds.keySet()) {
            if (PREFIXES.stream().noneMatch(key::startsWith)) continue;
            JsonObject ev = sounds.getAsJsonObject(key);
            if (key.startsWith("cornerstone.")) {
                corner++;
                assertTrue(lang.has(ev.get("subtitle").getAsString()), key + " subtitle");
            }
            for (JsonElement e : ev.getAsJsonArray("sounds")) {
                String name = e.isJsonObject() ? e.getAsJsonObject().get("name").getAsString() : e.getAsString();
                Path ogg = Path.of("src/main/resources/assets/relicforge/sounds/" + name.substring("relicforge:".length()) + ".ogg");
                assertTrue(OpenMusicTest.channels(ogg) == 1, ogg + " must be mono");
            }
        }
        assertTrue(corner == SERVICES.size() * 3, "three moments per cornerstone, got " + corner);
    }

    @Test
    void theSevenCornerstonesNoLongerSoundAlike() throws IOException {
        for (String f : SERVICES) {
            String s = Files.readString(Path.of("src/main/java/com/jams/relicforge/" + f + ".java"));
            assertTrue(!s.matches("(?s).*SoundEvents\\.(AMETHYST_|BEACON_|ILLUSIONER_CAST_SPELL|ILLUSIONER_MIRROR_MOVE).*"), f + " still chimes amethyst");
        }
    }
}
