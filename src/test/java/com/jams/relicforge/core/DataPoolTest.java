package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DataPoolTest {
    private static List<PoolLoader.RawFile> raw(Map<String, String> files) {
        List<PoolLoader.RawFile> out = new ArrayList<>();
        files.forEach((path, text) -> out.add(new PoolLoader.RawFile("relicforge", path, text)));
        return out;
    }

    @Test
    void jsonRoundTrips() {
        String text = "{\"a\": [1, 2.5, \"x\\\"y\"], \"b\": {\"c\": true, \"d\": null}}";
        Object v = Json.parse(text);
        assertEquals(v, Json.parse(Json.write(v)));
    }

    @Test
    void exportedPoolLoadsBackIdentically() {
        Map<String, String> files = PoolLoader.export(DefaultAxisPool.create(), DefaultAxisPool.synergies());
        PoolLoader.Result r = PoolLoader.load(raw(files));
        assertTrue(r.errors().isEmpty(), r.errors().toString());
        assertEquals(files, PoolLoader.export(r.pool(), r.synergies()));
        assertEquals(DefaultAxisPool.create().size(), r.pool().size());
    }

    @Test
    void loadedPoolRollsTheSameRelics() {
        PoolLoader.Result r = PoolLoader.load(raw(PoolLoader.export(DefaultAxisPool.create(), DefaultAxisPool.synergies())));
        RelicGenerator a = new RelicGenerator(DefaultAxisPool.create()), b = new RelicGenerator(r.pool());
        for (long seed = 0; seed < 300; seed++) assertEquals(a.generate(Rarity.FABLED, seed, Set.of()), b.generate(Rarity.FABLED, seed, Set.of()));
    }

    /** The mod ships the defaults as its own datapack; it must match the code (run ExportShippedData). */
    @Test
    void shippedDataMatchesTheDefaults() throws IOException {
        Path root = Path.of(ExportShippedData.DIR);
        Map<String, String> expected = ExportShippedData.shipped();
        for (Map.Entry<String, String> f : expected.entrySet()) {
            Path p = root.resolve(f.getKey());
            assertTrue(Files.exists(p), "missing shipped file " + f.getKey());
            assertEquals(f.getValue(), Files.readString(p), f.getKey() + " is out of date: run ExportShippedData");
        }
        try (var walk = Files.walk(root)) {
            long count = walk.filter(Files::isRegularFile).filter(f -> !f.startsWith(root.resolve("facsimile")))
                    // Runes are written by tools/gen_runes.py (rf85) and checked by RuneTest.
                    .filter(f -> !f.startsWith(root.resolve("rune")))
                    // Reagents are written by tools/gen_reagents.py (rf106) and checked by AlchemyTest.
                    .filter(f -> !f.startsWith(root.resolve("reagent")))
                    // Wild rune traps and their sites (rf148) are checked by RuneTrapTest.
                    .filter(f -> !f.startsWith(root.resolve("rune_trap")) && !f.startsWith(root.resolve("rune_trap_site")))
                    // Runeworks processing data (rf350) is checked by WorksTest.
                    .filter(f -> !f.startsWith(root.resolve("process")) && !f.startsWith(root.resolve("byproduct")) && !f.startsWith(root.resolve("burn"))
                            && !f.startsWith(root.resolve("works_focus")))
                    // Emblem purposes are checked by EmblemTest.
                    .filter(f -> !f.startsWith(root.resolve("purpose")))
                    // rf398: title themes come from tools/gen_titles.py
                    .filter(f -> !f.startsWith(root.resolve("title")))
                    // rf401: advancement deeds too
                    .filter(f -> !f.startsWith(root.resolve("deed"))).count();
            assertEquals(expected.size(), (int) count, "stray shipped files");
        }
    }

    @Test
    void packsAddRemoveAndOverride() {
        Map<String, String> base = PoolLoader.export(DefaultAxisPool.create(), DefaultAxisPool.synergies());
        List<PoolLoader.RawFile> files = raw(base);
        files.add(new PoolLoader.RawFile("relicforge", "payload/freeze.json", "{\"disabled\": true}"));
        files.add(new PoolLoader.RawFile("relicforge", "payload/slow.json", "{\"weight\": 99, \"provides\": [\"control\"]}"));
        files.add(new PoolLoader.RawFile("mypack", "payload/hex.json",
                "{\"weight\": 3, \"provides\": [\"debuff\"], \"effects\": [{\"type\": \"vulnerable\", \"seconds\": 4}, {\"type\": \"damage\", \"share\": 0.5}]}"));
        files.add(new PoolLoader.RawFile("mypack", "motif/harvest.json",
                "{\"words\": [\"of Harvest\"], \"rules\": [{\"when\": \"kill\", \"if\": {\"chance\": 0.5}, \"do\": [{\"type\": \"refund\", \"share\": 1}]}]}"));
        files.add(new PoolLoader.RawFile("mypack", "payload/broken.json", "{not json"));
        files.add(new PoolLoader.RawFile("mypack", "payload/typo.json",
                "{\"effects\": [{\"type\": \"mob_effect\", \"effect\": \"Minecraft:Slowness\"}]}"));
        PoolLoader.Result r = PoolLoader.load(files);
        AxisPool pool = r.pool();
        assertEquals(2, r.errors().size(), r.errors().toString());
        assertTrue(pool.get(AxisType.PAYLOAD, "mypack:typo").isEmpty(), "entries with bad effect ids are refused at load");
        assertTrue(pool.get(AxisType.PAYLOAD, "freeze").isEmpty());
        assertEquals(99, pool.require(AxisType.PAYLOAD, "slow").weight());
        AxisEntry hex = pool.require(AxisType.PAYLOAD, "mypack:hex");
        assertTrue(hex.composed());
        assertEquals(0.5, Primitives.hitShare(hex.effects()), 1e-9);
        assertEquals(0.5, EffectProfile.hitShare(List.of("mypack:hex"), pool), 1e-9);
        MotifRule rule = pool.require(AxisType.MOTIF, "mypack:harvest").rules().get(0);
        assertEquals("kill", rule.when());
        // Pack entries without an order roll after the built-ins.
        List<AxisEntry> payloads = pool.entries(AxisType.PAYLOAD);
        assertEquals("mypack:hex", payloads.get(payloads.size() - 1).id());
    }

    @Test
    void ruleConditions() {
        MotifRule every3 = MotifRule.of("cast", Map.of("every", 3), EffectSpec.of("power", "multiplier", 2.0));
        assertFalse(every3.passes(new MotifRule.Situation(0, 2, 1, 0)));
        assertTrue(every3.passes(new MotifRule.Situation(0, 3, 1, 0)));
        MotifRule low = MotifRule.of("cast", Map.of("health_below", 0.35));
        assertTrue(low.passes(new MotifRule.Situation(0, 1, 0.2, 0)));
        assertFalse(low.passes(new MotifRule.Situation(0, 1, 0.5, 0)));
        MotifRule still = MotifRule.of("cast", Map.of("still_for", 40));
        assertFalse(still.passes(new MotifRule.Situation(0, 1, 1, 39)));
        assertTrue(still.passes(new MotifRule.Situation(0, 1, 1, 40)));
        MotifRule chance = MotifRule.of("hit", Map.of("chance", 0.15));
        assertTrue(chance.passes(new MotifRule.Situation(0.1, 1, 1, 0)));
        assertFalse(chance.passes(new MotifRule.Situation(0.2, 1, 1, 0)));
        assertTrue(MotifRule.of("cast", Map.of("still_for", 40), EffectSpec.of("power", "multiplier", 1.4)).appliesToPulses());
        assertFalse(every3.appliesToPulses());
    }

    @Test
    void composedEntriesRollAndCarryTheirRules() {
        AxisPool pool = DefaultAxisPool.create();
        RelicGenerator gen = new RelicGenerator(pool);
        boolean sawPayload = false, sawMotif = false;
        for (long seed = 0; seed < 4000 && !(sawPayload && sawMotif); seed++) {
            RelicGenome g = gen.generate(Rarity.FABLED, seed, Set.of());
            for (String p : g.payloads()) if (pool.require(AxisType.PAYLOAD, p).composed()) sawPayload = true;
            for (String m : g.activeMotifs()) {
                if (pool.require(AxisType.MOTIF, m).composed()) {
                    sawMotif = true;
                    assertFalse(EffectProfile.of(g, pool).rules().isEmpty());
                }
            }
        }
        assertTrue(sawPayload);
        assertTrue(sawMotif);
    }
}
