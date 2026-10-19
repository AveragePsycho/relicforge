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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ExplainAndDemoTest {
    private final AxisPool pool = DefaultAxisPool.create();

    /** rf253: every shipped entry has a lang name, so no tooltip falls back to a prettified id ("Hunters Sight"). */
    @Test
    void everyShippedEntryHasALangName() {
        List<String> missing = new java.util.ArrayList<>();
        for (AxisType axis : AxisType.values()) {
            for (var e : pool.entries(axis)) {
                String key = "relicforge." + axis.id() + "." + e.id();
                if (!TestLang.has(key)) missing.add(key);
            }
        }
        assertTrue(missing.isEmpty(), "entries without a lang name: " + missing);
    }

    @Test
    void demosAreValidAndExplained() {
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
            TestLang.assertHas("demo.relicforge." + d.id());
            TestLang.checkLines(PowerExplainer.explain(g, pool), d.id());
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
    void everyGeneratedRelicCanBeExplained() {
        RelicGenerator gen = new RelicGenerator(pool);
        for (Rarity r : Rarity.values()) {
            for (long seed = 0; seed < 400; seed++) {
                RelicGenome g = gen.generate(r, seed, Set.of());
                TestLang.checkLines(PowerExplainer.explain(g, pool), g.name());
            }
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
        assertTrue(com.jams.relicforge.core.cast.CastProfile.of(far, pool).range() > com.jams.relicforge.core.cast.CastProfile.of(near, pool).range());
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
