package com.jams.relicforge.core;

import com.jams.relicforge.core.secret.Incidents;
import com.jams.relicforge.core.secret.SealKind;
import com.jams.relicforge.core.secret.Script;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Secrets step 9: every kind of seal has its Incidents page and its redaction line. */
class IncidentsTest {
    @Test
    void everySealHasAPage() {
        for (SealKind k : SealKind.values()) {
            String name = k.name().toLowerCase(Locale.ROOT);
            assertTrue(Incidents.WORDS.containsKey(name), name);
            assertTrue(Files.exists(Path.of("src/main/resources/data/relicforge/advancements/incidents/" + name + ".json")), name);
        }
        assertTrue(Files.exists(Path.of("src/main/resources/data/relicforge/advancements/incidents/release.json")));
    }

    @Test
    void redactionsAreThisWorldsGlyphs() {
        Script s = Script.roll(3);
        var g = Incidents.glyphs(s);
        assertEquals(Incidents.WORDS.size(), g.size());
        for (var e : Incidents.WORDS.entrySet())
            for (int i = 0; i < e.getValue().length; i++) assertEquals(s.glyph(e.getValue()[i]), g.get(e.getKey())[i]);
    }
}
