package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.core.explain.DemoRelics;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf243: modifiers written as data carry rules like a motif's. */
class ModifierRulesTest {
    private final AxisPool pool = DefaultAxisPool.create();

    @Test
    void aModifiersRulesJoinItsRelicsRules() {
        RelicGenome g = demo("smouldering");
        EffectProfile fx = EffectProfile.of(g, pool);
        assertFalse(fx.actions("hit", "ignite").isEmpty());
        assertFalse(EffectProfile.of(demo("thrifty"), pool).actions("kill", "refund").isEmpty());
        assertTrue(EffectProfile.of(demo("bolt_plain"), pool).actions("hit", "ignite").isEmpty(), "not without the modifier");
    }

    @Test
    void theyRoundTripAndAreExplainedUnderModifiers() {
        AxisEntry e = pool.require(AxisType.MODIFIER, "staggering");
        AxisEntry back = AxisJson.read(AxisType.MODIFIER, "staggering", Json.parseObject(Json.write(AxisJson.write(e, 0))));
        assertEquals("crit", back.rules().get(0).when());
        assertEquals(1, back.rules().get(0).actions().get(0).num("seconds", 0), 1e-9);
        assertTrue(PowerExplainer.explain(demo("smouldering"), pool).stream()
                .anyMatch(l -> l.section() == PowerExplainer.Section.MODIFIER && l.key().equals("explain.relicforge.rule")));
    }

    @Test
    void aModifierHearsOnlyWhatHappensToItsCasts() {
        AxisEntry struck = new AxisEntry("spite", AxisType.MODIFIER, 1, Rarity.COMMON, Set.of(), Set.of(), Set.of(), List.of(), List.of(),
                List.of(MotifRule.of("struck", Map.of(), EffectSpec.of("stun", "seconds", 1))), "");
        assertNotNull(AxisJson.problem(struck), "a reactive relic's trigger answers being struck");
        for (AxisEntry m : pool.entries(AxisType.MODIFIER)) assertNull(AxisJson.problem(m), m.id());
    }

    private RelicGenome demo(String id) {
        for (DemoRelics.Demo d : DemoRelics.all(pool)) if (d.id().equals(id)) return d.genome();
        if (id.equals("bolt_plain")) {
            RelicGenome s = demo("smouldering");
            return new RelicGenome(s.seed(), s.rarity(), s.level(), s.potency(), s.delivery(), s.form(), s.payloads(), s.motifs(), List.of(),
                    s.elements(), List.of(), List.of(), s.name(), s.roles(), s.trigger(), s.boon());
        }
        throw new AssertionError(id);
    }
}
