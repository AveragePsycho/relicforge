package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.backrooms.boss.LeviathanBody;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.Mutant;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Abyss step 6 (rf373): the Leviathan's boon, the small Leviathan a sea Behemoth rises as, and the
 * story's lang (Torn Pages, the reservoir's notice, the advancements).
 */
class AbyssLootTest {
    /** Its boon reads (its entries: BossContractTest), and the story's words and its advancement are there. */
    @Test
    void theBoonAndTheStoryRead() {
        RelicGenome boon = new RelicGenome(1, Rarity.RARE, 1, 1.0, "", "", List.of(), List.of(), List.of(), List.of("water"), List.of(),
                List.of(), "x", List.of("passive"), "", "leviathan");
        TestLang.checkLines(PowerExplainer.explain(boon, DefaultAxisPool.create()), "the Leviathan's boon");
        TestLang.assertHas("relicforge.boon.leviathan", "message.relicforge.behemoth.coil", "item.relicforge.leviathan_jaw",
                "item.relicforge.leviathan_jaw.desc", "guide.relicforge.page.facsimiles.torn_abyss", "guide.relicforge.page.facsimiles.torn_reservoir",
                "advancements.relicforge.recirculated.title", "advancements.relicforge.leviathan.title", "advancements.relicforge.abyss.title");
        for (String line : List.of("abyss_carpet", "abyss_drain", "abyss_bottom", "abyss_lamp", "abyss_exit", "reservoir_header",
                "reservoir_flow", "reservoir_sunken", "reservoir_leviathan", "reservoir_stop")) {
            TestLang.assertHas("guide.relicforge.ui.torn." + line);
        }
        assertTrue(Files.exists(Path.of("src/main/resources/data/relicforge/advancements/main/recirculated.json")));
    }

    /** A sea Behemoth from the Leviathan's relics rises as a small Leviathan: a short body, its tail fluke kept on its last link. */
    @Test
    void theSmallLeviathanIsShortAndWhole() throws IOException {
        BodyPool pool = FacsimileTest.pool();
        for (long seed = 1; seed <= 12; seed++) {
            BodyGenome g = LeviathanBody.small(pool, seed);
            assertEquals(LeviathanBody.SMALL_LINKS, g.segments());
            assertEquals(g.toJson(), Mutant.mountBody(pool, seed, "leviathan").toJson());
            for (BodyGenome.Growth gr : g.growths()) assertTrue(gr.segment() < g.segments(), "a growth off its end");
            for (BodyGenome.Growth f : g.fixtures()) assertTrue(f.segment() < g.segments(), "a fixture off its end");
            assertTrue(g.growths().stream().noneMatch(gr -> gr.socket().equals("fluke")) || g.growths().stream()
                    .anyMatch(gr -> gr.socket().equals("fluke") && gr.segment() == g.segments() - 1), "its fluke left behind");
            BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
            assertFalse(body.bones().isEmpty());
        }
    }
}
