package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.DeliveryRules;
import com.jams.relicforge.core.cast.DeliverySpec;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.explain.DemoRelics;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** rf240: a delivery's settings block (core.cast.DeliverySpec): its shape and numbers as data. */
class DeliverySpecTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private static Map<String, Object> grow(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    @Test
    void settingsSurviveTheDatapackRoundTrip() {
        for (String id : List.of("fan", "forking_chain", "cataclysm", "cleave")) {
            AxisEntry e = pool.require(AxisType.DELIVERY, id);
            assertFalse(e.settings().isEmpty(), id);
            AxisEntry back = AxisJson.read(AxisType.DELIVERY, id, Json.parseObject(Json.write(AxisJson.write(e, 0))));
            assertEquals(e.settings().shape(), back.settings().shape(), id);
            assertEquals(e.settings().look(), back.settings().look(), id);
            for (int tier = 0; tier <= 4; tier++) {
                for (String n : DeliverySpec.NUMBERS) {
                    assertEquals(e.settings().num(n, tier, -1), back.settings().num(n, tier, -1), 1e-9, id + " " + n);
                }
            }
        }
        // A delivery without settings writes no block and reads back as none.
        AxisEntry bolt = pool.require(AxisType.DELIVERY, "bolt");
        assertFalse(AxisJson.write(bolt, 0).containsKey("settings"));
        assertTrue(AxisJson.read(AxisType.DELIVERY, "bolt", Json.parseObject(Json.write(AxisJson.write(bolt, 0)))).settings().isEmpty());
    }

    @Test
    void badSettingsAreRefused() {
        assertNotNull(DeliverySpec.problem(DeliverySpec.read(Map.of("shape", "projectile"))), "a shot is a missile, not a shape");
        assertNotNull(DeliverySpec.problem(DeliverySpec.read(Map.of("shape", "cone", "rnage", 4))), "a typo");
        assertNotNull(DeliverySpec.problem(DeliverySpec.read(Map.of("look", "sparkles"))));
        assertNotNull(DeliverySpec.problem(DeliverySpec.read(Map.of("range", 200))));
        assertNotNull(DeliverySpec.problem(DeliverySpec.read(Map.of("angle", 2))));
        assertNotNull(DeliverySpec.problem(DeliverySpec.read(Map.of("cooldown", "fast"))));
        assertNotNull(DeliverySpec.problem(DeliverySpec.read(Map.of("radius", grow("base", 4, "per_level", 0.1)))), "grows with rarity, not level");
        String p = DeliverySpec.problem(DeliverySpec.read(Map.of("radius", grow("base", 10, "per_tier", 2))));
        assertNotNull(p, "18 blocks at Mythic");
        assertTrue(p.contains("tier"), p);
        assertNull(DeliverySpec.problem(DeliverySpec.read(Map.of("shape", "area", "look", "rain", "radius", grow("base", 4, "per_tier", 1)))));
        assertNull(DeliverySpec.problem(DeliverySpec.NONE));
        // The load check refuses them too.
        AxisEntry bad = pool.require(AxisType.DELIVERY, "fan").withSettings(DeliverySpec.read(Map.of("shape", "spiral")));
        assertNotNull(AxisJson.problem(bad));
        for (AxisEntry e : pool.entries(AxisType.DELIVERY)) assertNull(AxisJson.problem(e), e.id());
    }

    @Test
    void settingsSetTheCastsNumbers() {
        RelicGenome cata = demo("cataclysm");
        AxisPool plain = DefaultAxisPool.create();
        plain.replace(plain.require(AxisType.DELIVERY, "cataclysm").withSettings(DeliverySpec.NONE));
        CastProfile set = CastProfile.of(cata, pool);
        CastProfile without = CastProfile.of(cata, plain);
        int tier = cata.rarity().ordinal();
        assertEquals(24, set.range(), 1e-9);
        assertEquals(4 + 0.75 * tier, set.radius(), 1e-9, "grows with rarity");
        assertEquals(160, set.cooldownTicks(), "8 seconds");
        assertEquals(without.cost() * 1.5, set.cost(), 1e-6);

        RelicGenome fork = demo("forking_chain");
        AxisPool plainChain = DefaultAxisPool.create();
        plainChain.replace(plainChain.require(AxisType.DELIVERY, "forking_chain").withSettings(DeliverySpec.NONE));
        assertEquals(CastProfile.of(fork, plainChain).extraTargets() + 2 + fork.rarity().ordinal(),
                CastProfile.of(fork, pool).extraTargets());
    }

    @Test
    void theExplanationDescribesTheSettings() {
        assertTrue(says(demo("fan"), "explain.relicforge.delivery.shape.cone", "120"));
        assertTrue(says(demo("cleave"), "explain.relicforge.delivery.shape.arc", "220"));
        assertTrue(says(demo("forking_chain"), "explain.relicforge.delivery.chain", "10"), "its own hop");
        assertTrue(says(demo("cataclysm"), "explain.relicforge.delivery.shape.area", "24"));
        // Built-in deliveries read as before.
        RelicGenome chain = new RelicGenome(1L, Rarity.UNCOMMON, 1, 1, "chain", "", List.of("burst_damage"), List.of(), List.of(),
                List.of("lightning"), List.of(), List.of(), "", List.of(), "", "");
        assertTrue(says(chain, "explain.relicforge.delivery.chain", String.valueOf((int) DeliveryRules.CHAIN_HOP)));
    }

    private boolean says(RelicGenome g, String key, String arg) {
        for (PowerExplainer.Line l : PowerExplainer.explain(g, pool)) {
            if (l.key().equals(key) && l.args().stream().map(String::valueOf).anyMatch(a -> a.equals(arg) || a.startsWith(arg + "."))) return true;
        }
        return false;
    }

    private RelicGenome demo(String id) {
        for (DemoRelics.Demo d : DemoRelics.all(pool)) if (d.id().equals(id)) return d.genome();
        throw new AssertionError(id);
    }

}
