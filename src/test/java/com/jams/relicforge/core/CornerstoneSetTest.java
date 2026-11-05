package com.jams.relicforge.core;

import com.jams.relicforge.core.rite.Rites;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Polish P10: the cornerstones come from one list (core.rite.Rites.cornerstones), and everything that keys on them keeps up
 * with it: each has its first-use and Mythic advancements (tools/gen_advancements.py RITES), with words, so Polymath and
 * Card Catalogue count every one, and seating any of them earns the root.
 */
class CornerstoneSetTest {
    static final Path ADV = Path.of("src/main/resources/data/relicforge/advancements");

    @Test
    void thereAreThirtySevenAndOnlyBuiltInKindsAreCornerstones() {
        assertEquals(44, Rites.cornerstones().size());   // + Rigging, Confiscation, Pipework, Cradle, Ballast, Ablative, Re-filing (Withheld Index)
        for (String kind : Rites.cornerstones()) assertTrue(Rites.get(kind).isPresent(), kind);
        for (String older : List.of("hourglass", "waygate", "tempest", "domain", "slip_stream")) assertTrue(!Rites.cornerstone(older), older);
        assertEquals("cornerstones/fold", Rites.advancement("pocket_realm"));
        assertEquals("cornerstones/ravenous", Rites.advancement("ravenous"));
    }

    @Test
    void everyCornerstoneHasItsAdvancementsAndTheirWords() {
        List<String> missing = new ArrayList<>();
        for (String kind : Rites.cornerstones()) {
            String adv = Rites.advancement(kind);
            for (String id : List.of(adv, adv + "_mythic")) {
                if (!Files.exists(ADV.resolve(id + ".json"))) missing.add(id + ".json");
                String key = "advancements.relicforge." + id.replace('/', '.');
                if (!TestLang.has(key + ".title")) missing.add(key + ".title");
                if (!TestLang.has(key + ".description")) missing.add(key + ".description");
            }
        }
        assertEquals(List.of(), missing);
    }

    /** The generator's list is the same set (so a regenerate never drops one). */
    @Test
    void theGeneratorListsTheSameCornerstones() throws Exception {
        String gen = Files.readString(Path.of("tools/gen_advancements.py"));
        String rites = gen.substring(gen.indexOf("RITES = {"), gen.indexOf("\n}\n", gen.indexOf("RITES = {")));
        int listed = 0;
        for (String line : rites.split("\n")) if (line.trim().startsWith("'") && line.contains("': (")) listed++;
        assertEquals(Rites.cornerstones().size(), listed);
        for (String kind : Rites.cornerstones()) {
            String name = Rites.advancement(kind).substring("cornerstones/".length());
            assertTrue(rites.contains("'" + name + "': ("), name + " in RITES");
        }
    }
}
