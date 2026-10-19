package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.jams.relicforge.core.RulesFixture.demo;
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
        RelicGenome plain = new RelicGenome(g.seed(), g.rarity(), g.level(), g.potency(), g.delivery(), g.form(), g.payloads(), g.motifs(),
                List.of(), g.elements(), List.of(), List.of(), g.name(), g.roles(), g.trigger(), g.boon());
        assertTrue(EffectProfile.of(plain, pool).actions("hit", "ignite").isEmpty(), "not without the modifier");
    }

    @Test
    void theirRulesAreExplainedUnderModifiers() {
        assertTrue(PowerExplainer.explain(demo("smouldering"), pool).stream()
                .anyMatch(l -> l.section() == PowerExplainer.Section.MODIFIER && l.key().equals("explain.relicforge.rule")));
    }

    @Test
    void aModifierHearsOnlyWhatHappensToItsCasts() {
        AxisEntry struck = new AxisEntry("spite", AxisType.MODIFIER, 1, Rarity.COMMON, Set.of(), Set.of(), Set.of(), List.of(), List.of(),
                List.of(MotifRule.of("struck", Map.of(), EffectSpec.of("stun", "seconds", 1))), "");
        assertNotNull(AxisJson.problem(struck), "a reactive relic's trigger answers being struck");
    }
}
