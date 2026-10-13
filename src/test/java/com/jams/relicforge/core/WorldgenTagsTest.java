package com.jams.relicforge.core;

import com.jams.relicforge.core.rune.TrapData;
import com.jams.relicforge.core.rune.TrapSite;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** Modpack compatibility (rf295): worldgen names our own tags, and every tag it names ships. */
class WorldgenTagsTest {
    private static final Path DATA = Path.of("src/main/resources/data/relicforge");
    private static final Pattern OWN_TAG = Pattern.compile("\"#relicforge:([a-z0-9_/]+)\"");

    /** Structure mods replace vanilla ids, so rune trap sites go through tags a pack can extend. */
    @Test
    void trapSitesNameStructureTagsThatShip() throws Exception {
        TrapData.Result r = RuneTrapTest.shipped();
        for (TrapSite s : r.data().sites()) {
            for (String n : s.structures()) {
                assertTrue(n.startsWith("#relicforge:"), s.id() + " names a bare structure id " + n);
                Path tag = DATA.resolve("tags/worldgen/structure/" + n.substring("#relicforge:".length()) + ".json");
                assertTrue(Files.exists(tag), s.id() + ": missing " + tag);
            }
        }
    }

    @Test
    void biomeModifiersNameBiomeTagsThatShip() throws Exception {
        try (var list = Files.list(DATA.resolve("forge/biome_modifier"))) {
            for (Path f : list.toList()) {
                Matcher m = OWN_TAG.matcher(Files.readString(f));
                while (m.find()) {
                    Path tag = DATA.resolve("tags/worldgen/biome/" + m.group(1) + ".json");
                    assertTrue(Files.exists(tag), f.getFileName() + ": missing " + tag);
                }
            }
        }
        String no = Files.readString(DATA.resolve("tags/worldgen/biome/no_facsimile_spawns.json"));
        assertTrue(no.contains("minecraft:mushroom_fields"));
    }
}
