package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.DeliveryRules;
import com.jams.relicforge.core.cast.DeliverySpec;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.jams.relicforge.core.RulesFixture.*;
import static org.junit.jupiter.api.Assertions.*;

/** rf240: a delivery's settings block (core.cast.DeliverySpec): its shape and numbers as data. */
class DeliverySpecTest {
    private final AxisPool pool = DefaultAxisPool.create();

    @Test
    void badSettingsAreRefused() {
        List<Map<String, Object>> good = List.of(Map.of("shape", "area", "look", "rain", "radius", grow("base", 4, "per_tier", 1)));
        List<Map<String, Object>> bad = List.of(
                Map.of("shape", "projectile"), // a shot is a missile, not a shape
                Map.of("shape", "cone", "rnage", 4),
                Map.of("look", "sparkles"),
                Map.of("range", 200),
                Map.of("angle", 2),
                Map.of("cooldown", "fast"),
                Map.of("radius", grow("base", 4, "per_level", 0.1)), // grows with rarity, not level
                Map.of("radius", grow("base", 10, "per_tier", 2))); // 18 blocks at Mythic
        List<Case> cases = new java.util.ArrayList<>();
        for (Map<String, Object> m : good) cases.add(ok(m, DeliverySpec.problem(DeliverySpec.read(m))));
        for (Map<String, Object> m : bad) cases.add(bad(m, DeliverySpec.problem(DeliverySpec.read(m))));
        cases.add(ok(DeliverySpec.NONE, DeliverySpec.problem(DeliverySpec.NONE)));
        assertCases(cases);
        String p = DeliverySpec.problem(DeliverySpec.read(Map.of("radius", grow("base", 10, "per_tier", 2))));
        assertTrue(p.contains("tier"), p);
        // The load check refuses them too.
        AxisEntry wrong = pool.require(AxisType.DELIVERY, "fan").withSettings(DeliverySpec.read(Map.of("shape", "spiral")));
        assertNotNull(AxisJson.problem(wrong));
    }

    @Test
    void settingsSetTheCastsNumbers() {
        RelicGenome cata = demo("cataclysm");
        DeliverySpec s = pool.require(AxisType.DELIVERY, "cataclysm").settings();
        AxisPool plain = DefaultAxisPool.create();
        plain.replace(plain.require(AxisType.DELIVERY, "cataclysm").withSettings(DeliverySpec.NONE));
        CastProfile set = CastProfile.of(cata, pool);
        CastProfile without = CastProfile.of(cata, plain);
        int tier = cata.rarity().ordinal();
        assertEquals(s.num("range", tier, -1), set.range(), 1e-9);
        assertEquals(s.num("radius", tier, -1), set.radius(), 1e-9);
        assertTrue(s.num("radius", tier, -1) > s.num("radius", 0, -1), "grows with rarity");
        assertEquals(com.jams.relicforge.core.cast.CooldownRules.fromSettings(s.num("cooldown", tier, -1)), set.cooldownTicks());
        assertEquals(without.cost() * s.num("cost", tier, -1), set.cost(), 1e-6);

        RelicGenome fork = demo("forking_chain");
        AxisPool plainChain = DefaultAxisPool.create();
        plainChain.replace(plainChain.require(AxisType.DELIVERY, "forking_chain").withSettings(DeliverySpec.NONE));
        int extra = (int) pool.require(AxisType.DELIVERY, "forking_chain").settings().num("targets", fork.rarity().ordinal(), -1);
        assertEquals(CastProfile.of(fork, plainChain).extraTargets() + extra, CastProfile.of(fork, pool).extraTargets());
    }

    @Test
    void theExplanationDescribesTheSettings() {
        assertTrue(says(demo("fan"), "explain.relicforge.delivery.shape.cone", setting("fan", "angle")));
        assertTrue(says(demo("cleave"), "explain.relicforge.delivery.shape.arc", setting("cleave", "angle")));
        assertTrue(says(demo("forking_chain"), "explain.relicforge.delivery.chain", setting("forking_chain", "hop")), "its own hop");
        assertTrue(says(demo("cataclysm"), "explain.relicforge.delivery.shape.area", setting("cataclysm", "range")));
        // Built-in deliveries read as before.
        RelicGenome chain = new RelicGenome(1L, Rarity.UNCOMMON, 1, 1, "chain", "", List.of("burst_damage"), List.of(), List.of(),
                List.of("lightning"), List.of(), List.of(), "", List.of(), "", "");
        assertTrue(says(chain, "explain.relicforge.delivery.chain", String.valueOf((int) DeliveryRules.CHAIN_HOP)));
    }

    /** A delivery's own setting, as a whole number (the explanation may add decimals). */
    private String setting(String delivery, String number) {
        return String.valueOf((int) pool.require(AxisType.DELIVERY, delivery).settings().num(number, 0, -1));
    }

    private boolean says(RelicGenome g, String key, String arg) {
        for (PowerExplainer.Line l : PowerExplainer.explain(g, pool)) {
            if (l.key().equals(key) && l.args().stream().map(String::valueOf).anyMatch(a -> a.equals(arg) || a.startsWith(arg + "."))) return true;
        }
        return false;
    }
}
