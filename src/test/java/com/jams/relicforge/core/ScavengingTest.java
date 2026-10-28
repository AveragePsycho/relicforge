package com.jams.relicforge.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jams.relicforge.core.backrooms.FloorStock;
import com.jams.relicforge.core.backrooms.Scavenging;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Backrooms audit D: every floor has its provision, memos and art, and a search's odds hold. */
class ScavengingTest {
    static final Path ASSETS = Path.of("src/main/resources/assets/relicforge");

    @Test
    void everyFloorHasAProvisionAndTwoMemos() throws IOException {
        JsonObject lang = JsonParser.parseString(Files.readString(ASSETS.resolve("lang/en_us.json"))).getAsJsonObject();
        for (FloorStock.Floor f : FloorStock.all()) {
            Scavenging.Provision p = Scavenging.provision(f.level());
            assertNotNull(p, f.level());
            assertTrue(p.minutes() > 0 && p.minutes() <= 3, p.item());
            assertTrue(lang.has("item.relicforge." + p.item()) && lang.has("item.relicforge." + p.item() + ".desc"), p.item());
            // A 3D model since the 2026-10-27 model pass: it and every texture it names are there.
            Path model = ASSETS.resolve("models/item/" + p.item() + ".json");
            assertTrue(Files.exists(model), p.item());
            JsonObject textures = JsonParser.parseString(Files.readString(model)).getAsJsonObject().getAsJsonObject("textures");
            assertNotNull(textures, p.item());
            for (var t : textures.entrySet()) {
                String ref = t.getValue().getAsString().replace("relicforge:", "");
                assertTrue(Files.exists(ASSETS.resolve("textures/" + ref + ".png")), p.item() + " " + ref);
            }
        }
        assertEquals(FloorStock.all().size() * Scavenging.MEMOS, Scavenging.memos().size());
        for (String m : Scavenging.memos()) {
            assertTrue(lang.has("guide.relicforge.page.memos." + m), m);
            for (int l = 1; l <= 5; l++) {
                String key = "guide.relicforge.ui.torn.memo_" + m + "_" + l;
                assertTrue(lang.has(key), key);
                assertTrue(lang.get(key).getAsString().length() <= 40, key + " is too long for the page");
            }
        }
        JsonObject adv = JsonParser.parseString(Files.readString(Path.of("src/main/resources/data/relicforge/advancements/"
                + Scavenging.MEMO_ADVANCEMENT + ".json"))).getAsJsonObject();
        for (String m : Scavenging.memos()) assertTrue(adv.getAsJsonObject("criteria").has(Scavenging.criterion(m)), m);
    }

    @Test
    void searchesMostlyFeedYouAndRarelyGiveAKey() {
        int n = 100000, provision = 0, memo = 0, key = 0;
        for (int i = 0; i < n; i++) {
            switch (Scavenging.roll((i + 0.5) / n, true)) {
                case PROVISION -> provision++;
                case MEMO -> memo++;
                case KEY -> key++;
                default -> {}
            }
        }
        assertEquals(Scavenging.PROVISION_CHANCE, provision / (double) n, 0.01);
        assertEquals(Scavenging.MEMO_CHANCE, memo / (double) n, 0.01);
        assertEquals(Scavenging.KEY_CHANCE, key / (double) n, 0.01);
        // With the floor's memos all read, that share turns up nothing (Jams 2026-10-28: provisions rarer).
        assertEquals(Scavenging.Find.NOTHING, Scavenging.roll(Scavenging.KEY_CHANCE + 0.01, false));
        assertEquals("school_2", Scavenging.nextMemo("school", "school_1"::equals));
        assertNull(Scavenging.nextMemo("abyss", m -> false));
    }
}
