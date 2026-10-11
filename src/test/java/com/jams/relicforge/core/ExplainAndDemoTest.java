package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.core.explain.DemoRelics;
import com.jams.relicforge.core.explain.PowerExplainer;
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

class ExplainAndDemoTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static Map<String, String> lang() throws IOException {
        String json = Files.readString(Path.of("src/main/resources/assets/relicforge/lang/en_us.json"));
        Map<String, String> out = new HashMap<>();
        Matcher m = Pattern.compile("\"([^\"]+)\"\\s*:\\s*\"((?:[^\"\\\\]++|\\\\.)*+)\"").matcher(json);
        while (m.find()) out.put(m.group(1), m.group(2));
        return out;
    }

    private static int placeholders(String template) {
        return template.replace("%%", "").split("%s", -1).length - 1;
    }

    private static void checkLines(RelicGenome g, List<PowerExplainer.Line> lines, Map<String, String> lang) {
        assertFalse(lines.isEmpty(), g.name());
        for (PowerExplainer.Line line : lines) {
            String template = lang.get(line.key());
            assertTrue(template != null, "missing lang " + line.key());
            assertEquals(line.args().size(), placeholders(template), line.key() + " argument count");
            for (Object arg : line.args()) checkArg(arg, lang);
        }
    }

    /** Key arguments must exist with the right argument count, all the way down (vanilla effect names excepted). */
    private static void checkArg(Object arg, Map<String, String> lang) {
        if (!(arg instanceof PowerExplainer.Key k)) return;
        // Vanilla's own names (status effects, and since rf204 creatures, blocks and attributes) come from the game's lang.
        for (String vanilla : List.of("effect.minecraft.", "entity.minecraft.", "block.minecraft.", "attribute.name.", "enchantment.minecraft.", "biome.minecraft.")) {
            if (k.key().startsWith(vanilla)) return;
        }
        String template = lang.get(k.key());
        assertTrue(template != null, "missing lang " + k.key());
        assertEquals(k.args().size(), placeholders(template), k.key() + " argument count");
        for (Object a : k.args()) checkArg(a, lang);
    }

    /** rf253: every shipped entry has a lang name, so no tooltip falls back to a prettified id ("Hunters Sight"). */
    @Test
    void everyShippedEntryHasALangName() throws IOException {
        Map<String, String> lang = lang();
        List<String> missing = new java.util.ArrayList<>();
        for (AxisType axis : AxisType.values()) {
            for (var e : pool.entries(axis)) {
                String key = "relicforge." + axis.id() + "." + e.id();
                if (!lang.containsKey(key)) missing.add(key);
            }
        }
        assertTrue(missing.isEmpty(), "entries without a lang name: " + missing);
    }

    @Test
    void demosAreValidAndExplained() throws IOException {
        Map<String, String> lang = lang();
        List<DemoRelics.Demo> demos = DemoRelics.all(pool);
        assertEquals(DemoRelics.ids().size(), demos.size());
        for (DemoRelics.Demo d : demos) {
            RelicGenome g = d.genome();
            if (g.hasDelivery()) assertTrue(pool.get(AxisType.DELIVERY, g.delivery()).isPresent(), d.id() + " delivery");
            else assertTrue(pool.get(AxisType.BOON, g.boon()).isPresent(), d.id() + " boon");
            if (!g.trigger().isEmpty()) assertTrue(pool.get(AxisType.TRIGGER, g.trigger()).isPresent(), d.id() + " trigger");
            assertNull(CoreTestSupport.firstIncoherence(pool, g), d.id());
            for (String p : g.payloads()) assertTrue(pool.get(AxisType.PAYLOAD, p).isPresent(), d.id() + " " + p);
            for (String m : g.motifs()) assertTrue(pool.get(AxisType.MOTIF, m).isPresent(), d.id() + " " + m);
            for (String m : g.modifiers()) assertTrue(pool.get(AxisType.MODIFIER, m).isPresent(), d.id() + " " + m);
            assertTrue(lang.containsKey("demo.relicforge." + d.id()), "missing demo note " + d.id());
            checkLines(g, PowerExplainer.explain(g, pool), lang);
        }
    }

    @Test
    void payoffDemosGetTheirPayoff() {
        Map<String, String> wanted = Map.of("cascade", "cascade", "prison", "prison", "rupture", "rupture", "sunder", "sunder");
        for (DemoRelics.Demo d : DemoRelics.all(pool)) {
            if (wanted.containsKey(d.id())) assertEquals(wanted.get(d.id()), EffectProfile.of(d.genome(), pool).payoff());
        }
    }

    @Test
    void everyGeneratedRelicCanBeExplained() throws IOException {
        Map<String, String> lang = lang();
        RelicGenerator gen = new RelicGenerator(pool);
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 400; seed++) checkLines(gen.generate(r, seed, Set.of()), PowerExplainer.explain(gen.generate(r, seed, Set.of()), pool), lang);
        }
    }

    @Test
    void extendedRangeLengthensTheDash() {
        RelicGenome near = null, far = null;
        for (DemoRelics.Demo d : DemoRelics.all(pool)) {
            if (d.id().equals("dash")) near = d.genome();
            if (d.id().equals("dash_far")) far = d.genome();
        }
        assertNotNull(near);
        assertNotNull(far);
        assertEquals(9.0, com.jams.relicforge.core.cast.CastProfile.of(near, pool).range(), 1e-9);
        assertEquals(13.5, com.jams.relicforge.core.cast.CastProfile.of(far, pool).range(), 1e-9);
    }

    @Test
    void newDeliveriesCanRollTheirModifiers() {
        RelicGenerator gen = new RelicGenerator(pool);
        Map<String, Boolean> found = new HashMap<>(Map.of("dash_strike:extended_range", false, "wall:widened", false,
                "touch:extended_duration", false, "blink:extended_range", false, "sentinel:extra_target", false));
        for (long seed = 0; seed < 20000; seed++) {
            for (String d : List.of("dash_strike", "wall", "touch", "blink", "sentinel")) {
                RelicGenome g = gen.generate(Rarity.FABLED, seed, Set.of(d));
                for (String m : g.modifiers()) found.computeIfPresent(g.delivery() + ":" + m, (k, v) -> true);
            }
            if (!found.containsValue(false)) break;
        }
        found.forEach((k, v) -> assertTrue(v, k + " never rolled"));
    }
}
