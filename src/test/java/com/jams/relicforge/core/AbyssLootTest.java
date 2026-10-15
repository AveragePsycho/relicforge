package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.axis.Provenance;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.backrooms.boss.LeviathanBody;
import com.jams.relicforge.core.cast.DeliverySpec;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.Mutant;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Abyss step 6 (rf373): the Leviathan's relic entries and boon, the small Leviathan a sea Behemoth rises as, and the
 * story's lang (Torn Pages, the reservoir's notice, the advancements).
 */
class AbyssLootTest {
    private static final List<String> ENTRIES = List.of("swallow", "the_lure", "the_coil", "crushing_depth", "sounding", "recirculated");
    private final AxisPool axes = DefaultAxisPool.create();
    private final RelicGenerator gen = new RelicGenerator(axes);

    private AxisEntry entry(String id) {
        for (AxisType t : AxisType.values()) {
            var e = axes.get(t, id);
            if (e.isPresent() && Provenance.ABYSS.equals(e.get().origin())) return e.get();
        }
        throw new AssertionError("no abyss entry " + id);
    }

    @Test
    void theEntriesCarryTheAbyssOrigin() {
        int n = 0;
        for (AxisType axis : AxisType.values())
            for (AxisEntry e : axes.entries(axis)) if (Provenance.ABYSS.equals(e.origin())) n++;
        assertEquals(ENTRIES.size() + 1, n, "six entries and the boon");
        for (String id : ENTRIES) {
            AxisEntry e = entry(id);
            assertEquals(Rarity.RARE, e.minRarity(), id);
            assertFalse(e.words().isEmpty(), id);
            assertNull(AxisJson.problem(e), id);
            int same = 0;
            for (AxisEntry o : axes.entries(e.axis())) if (o.id().equals(id)) same++;
            assertEquals(1, same, id + " clashes");
        }
        assertEquals(AxisType.DELIVERY, entry("swallow").axis());
        for (String p : List.of("the_lure", "the_coil", "crushing_depth", "sounding")) assertEquals(AxisType.PAYLOAD, entry(p).axis());
        assertEquals(AxisType.MOTIF, entry("recirculated").axis());
        assertEquals(AxisType.BOON, entry("leviathan").axis());
        assertNull(AxisJson.problem(entry("leviathan")));
        assertTrue(DeliverySpec.LOOKS.contains("maw"));
    }

    @Test
    void aLeviathansRelicCarriesOneOfThem() {
        int[] seen = new int[ENTRIES.size()];
        Rarity r = BossSheet.ABYSS.relic();
        for (long seed = 0; seed < 1500; seed++) {
            RelicGenome g = gen.generate(r, seed, Set.of(), BossSheet.ABYSS.origin());
            assertTrue(Provenance.originsOf(g, axes).contains(Provenance.ABYSS), "no abyss entry: " + g);
            for (int i = 0; i < ENTRIES.size(); i++) {
                String id = ENTRIES.get(i);
                if (g.delivery().equals(id) || g.payloads().contains(id) || g.motifs().contains(id)) seen[i]++;
            }
        }
        for (int i = 0; i < ENTRIES.size(); i++) assertTrue(seen[i] > 0, ENTRIES.get(i) + " never came up");
        for (long seed = 0; seed < 2000; seed++) {
            RelicGenome g = gen.generate(Rarity.RARE, seed * 7919, Set.of());
            assertFalse(Provenance.originsOf(g, axes).contains(Provenance.ABYSS), "an abyss entry on an ordinary relic");
        }
    }

    @Test
    void theyReadWell() throws IOException {
        Map<String, String> lang = lang();
        for (String id : ENTRIES) assertTrue(lang.containsKey("relicforge." + entry(id).axis().id() + "." + id), id + " has no name");
        assertTrue(lang.containsKey("relicforge.boon.leviathan"));
        for (long seed = 0; seed < 300; seed++) {
            RelicGenome g = gen.generate(BossSheet.ABYSS.relic(), seed, Set.of(), BossSheet.ABYSS.origin());
            for (PowerExplainer.Line l : PowerExplainer.explain(g, axes)) check(l.key(), l.args(), lang);
        }
        RelicGenome boon = new RelicGenome(1, Rarity.RARE, 1, 1.0, "", "", List.of(), List.of(), List.of(), List.of("water"), List.of(),
                List.of(), "x", List.of("passive"), "", "leviathan");
        List<PowerExplainer.Line> lines = PowerExplainer.explain(boon, axes);
        assertFalse(lines.isEmpty());
        for (PowerExplainer.Line l : lines) check(l.key(), l.args(), lang);
        for (String k : List.of("message.relicforge.behemoth.coil", "item.relicforge.leviathan_jaw", "item.relicforge.leviathan_jaw.desc",
                "item.relicforge.leviathan_baleen", "guide.relicforge.ui.head.leviathan", "guide.relicforge.ui.hint.leviathan",
                "guide.relicforge.page.facsimiles.torn_abyss", "guide.relicforge.page.facsimiles.torn_reservoir",
                "guide.relicforge.ui.drops.abyss", "advancements.relicforge.recirculated.title", "advancements.relicforge.leviathan.title",
                "advancements.relicforge.abyss.title")) {
            assertTrue(lang.containsKey(k), k);
        }
        for (String line : List.of("abyss_carpet", "abyss_drain", "abyss_bottom", "abyss_lamp", "abyss_exit", "reservoir_header",
                "reservoir_flow", "reservoir_sunken", "reservoir_leviathan", "reservoir_stop")) {
            assertTrue(lang.containsKey("guide.relicforge.ui.torn." + line), line);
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

    private static void check(String key, List<Object> args, Map<String, String> lang) {
        for (String vanilla : List.of("effect.minecraft.", "entity.minecraft.", "block.minecraft.", "attribute.name.", "biome.minecraft.", "item.minecraft.", "enchantment.minecraft.")) {
            if (key.startsWith(vanilla)) return;
        }
        String template = lang.get(key);
        assertNotNull(template, "missing lang " + key);
        assertEquals(args.size(), template.replace("%%", "").split("%s", -1).length - 1, key + " argument count");
        for (Object a : args) if (a instanceof PowerExplainer.Key k) check(k.key(), k.args(), lang);
    }

    private static Map<String, String> lang() throws IOException {
        String json = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Map<String, String> out = new HashMap<>();
        Matcher m = Pattern.compile("\"([^\"]+)\"\\s*:\\s*\"((?:[^\"\\\\]++|\\\\.)*+)\"").matcher(json);
        while (m.find()) out.put(m.group(1), m.group(2));
        return out;
    }
}
