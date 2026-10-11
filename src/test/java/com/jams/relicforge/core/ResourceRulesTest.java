package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.compose.Conditions;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.explain.DemoRelics;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.resource.ResourceRules;
import com.jams.relicforge.core.resource.ResourceSpec;
import com.jams.relicforge.core.resource.ResourceStore;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf238: resources beside Mana and Stamina (rage, heat, souls, charges), spend and gain. */
class ResourceRulesTest {
    private final AxisPool pool = DefaultAxisPool.create();

    private ResourceSpec spec(String id) {
        return pool.require(AxisType.RESOURCE, id).resource();
    }

    @Test
    void theShippedResourcesAreSound() {
        List<AxisEntry> all = pool.entries(AxisType.RESOURCE);
        assertEquals(Set.of("rage", "heat", "souls", "charges", "combo", "arcane"), Set.copyOf(all.stream().map(AxisEntry::id).toList()));
        for (AxisEntry e : all) assertNull(AxisJson.problem(e), e.id());
        assertTrue(spec("charges").perRelic() && spec("charges").keep() && spec("charges").pips());
        assertFalse(spec("rage").pips());
        assertTrue(spec("combo").pips() && spec("arcane").pips(), "combo points and arcane charge show as pips");
    }

    @Test
    void theResourceBlockReadsAndWritesBack() {
        ResourceSpec heat = spec("heat");
        Map<String, Object> written = heat.write();
        assertEquals(heat, ResourceSpec.read(Json.parseObject(Json.write(written))));
        assertEquals(100, written.get("max"), "whole numbers stay whole");
        ResourceSpec typo = ResourceSpec.read(Map.of("max", 10, "regenn", 1, "gain", Map.of("swim", 1)));
        assertTrue(typo.unknown().contains("regenn") && typo.unknown().contains("gain.swim"));
        assertNotNull(ResourceRules.problem(typo));
        assertNotNull(ResourceRules.problem(ResourceSpec.read(Map.of("max", 0))));
        assertNotNull(ResourceRules.problem(ResourceSpec.read(Map.of("max", 10, "start", 11))));
        assertNotNull(ResourceRules.problem(ResourceSpec.read(Map.of("max", 10, "overheat", 99))));
        assertNotNull(ResourceRules.problem(ResourceSpec.NONE), "a resource needs its block");
        assertEquals("Blood ink", ResourceSpec.read(Map.of("max", 5)).displayName("mypack:blood_ink"));
    }

    @Test
    void spendAndGainAreCheckedWhereTheyStand() {
        EffectSpec spend = EffectSpec.of("spend", "resource", "rage", "amount", 40, "all", true, "power_per", 0.01);
        assertNull(ResourceRules.problem(spend, true));
        assertNotNull(ResourceRules.problem(spend, false), "spend is a payload's own effect");
        assertNotNull(ResourceRules.problem(EffectSpec.of("spend", "amount", 1), true), "spend names its resource");
        assertNotNull(ResourceRules.problem(EffectSpec.of("spend", "resource", "rage", "power_per", 0.1), true), "power_per needs all");
        assertNull(ResourceRules.problem(EffectSpec.of("gain", "resource", "souls", "amount", 1), false), "gain works in a rule");
        assertNotNull(ResourceRules.problem(EffectSpec.of("gain", "resource", "souls", "target", "allies"), false));
        assertNotNull(ResourceRules.problem(EffectSpec.of("gain", "resource", "souls", "amount", 0), false));
        // Through the loader: a motif can't spend, a payload can.
        AxisEntry motif = new AxisEntry("m", AxisType.MOTIF, 1, Rarity.COMMON, Set.of(), Set.of(), Set.of(), List.of(), List.of(),
                List.of(MotifRule.of("kill", Map.of(), spend)), "");
        assertNotNull(AxisJson.problem(motif));
        for (String id : List.of("fury_unleashed", "soulfire", "quickdraw", "overdrive")) {
            assertNull(AxisJson.problem(pool.require(AxisType.PAYLOAD, id)), id);
        }
        assertNull(AxisJson.problem(pool.require(AxisType.MOTIF, "wrathful")));
    }

    @Test
    void spendingAllTakesEverythingAndScalesThePower() {
        EffectSpec all = EffectSpec.of("spend", "resource", "rage", "amount", 40, "all", true, "power_per", 0.012);
        assertEquals(-1, ResourceRules.cost(all, 39), "below the least it won't go");
        assertEquals(90, ResourceRules.cost(all, 90));
        assertEquals(1 + 90 * 0.012, ResourceRules.power(90, 0.012), 1e-9);
        assertEquals(ResourceRules.MAX_POWER, ResourceRules.power(10_000, 0.012), "capped");
        EffectSpec three = EffectSpec.of("spend", "resource", "souls", "amount", 3);
        assertEquals(3, ResourceRules.cost(three, 7));
        assertEquals(-1, ResourceRules.cost(three, 2));
    }

    @Test
    void rageFadesAfterItsDelayAndChargesComeBackOneAtATime() {
        ResourceStore store = new ResourceStore();
        ResourceSpec rage = spec("rage");
        assertEquals(0, store.get("rage", rage));
        store.gain("rage", rage, 50);
        for (int t = 0; t < rage.delay() * 20 - 1; t++) store.tick("rage", rage);
        assertEquals(50, store.get("rage", rage), 1e-9, "nothing fades inside the delay");
        for (int t = 0; t < 40; t++) store.tick("rage", rage);
        assertTrue(store.get("rage", rage) < 50 && store.get("rage", rage) > 40);
        store.gain("rage", rage, 500);
        assertEquals(100, store.get("rage", rage), 1e-9, "capped at its most");

        ResourceSpec charges = spec("charges");
        String key = ResourceRules.key("charges", charges, 42L);
        assertNotEquals(key, ResourceRules.key("charges", charges, 43L), "each relic its own");
        assertEquals("charges", ResourceRules.idOf(key));
        assertEquals(3, store.get(key, charges), "starts full");
        assertTrue(store.spend(key, charges, 1) && store.spend(key, charges, 1) && store.spend(key, charges, 1));
        assertFalse(store.spend(key, charges, 1), "out of charges");
        for (int t = 0; t < 100; t++) store.tick(key, charges);
        assertEquals(1, store.get(key, charges), 1e-6, "one back after five seconds");
    }

    @Test
    void heatOverheatsLocksAndVents() {
        ResourceStore store = new ResourceStore();
        ResourceSpec heat = spec("heat");
        assertFalse(store.gain("heat", heat, 75));
        assertTrue(store.gain("heat", heat, 25), "full: it overheats");
        int lock = (int) Math.round(heat.overheat() * 20);
        assertEquals(lock, store.locked("heat"));
        assertFalse(store.gain("heat", heat, 10), "nothing goes in while it vents");
        assertFalse(store.spend("heat", heat, 1), "nor out");
        for (int t = 0; t < lock / 2; t++) store.tick("heat", heat);
        assertEquals(50, store.get("heat", heat), 1.0, "vents evenly");
        for (int t = 0; t < lock; t++) store.tick("heat", heat);
        assertEquals(0, store.locked("heat"));
        assertEquals(0, store.get("heat", heat), 1e-9);
        assertTrue(store.lockedKeys().isEmpty());
    }

    @Test
    void savingAndDeathKeepWhatShouldBeKept() {
        ResourceStore store = new ResourceStore();
        store.gain("souls", spec("souls"), 4);
        store.spend(ResourceRules.key("charges", spec("charges"), 1L), spec("charges"), 2);
        ResourceStore loaded = new ResourceStore();
        loaded.restore(store.snapshot());
        assertEquals(4, loaded.get("souls", spec("souls")));
        ResourceStore respawned = new ResourceStore();
        respawned.copyFrom(store, k -> pool.require(AxisType.RESOURCE, ResourceRules.idOf(k)).resource().keep());
        assertEquals(0, respawned.get("souls", spec("souls")), "souls are lost on death");
        assertEquals(1, respawned.get(ResourceRules.key("charges", spec("charges"), 1L), spec("charges")), "charges are kept");
        ResourceStore loose = new ResourceStore();
        for (int i = 0; i < 40; i++) loose.set("charges#" + i, spec("charges"), 1);
        loose.trim(k -> k.contains("#"), ResourceRules.MAX_LOOSE_POOLS);
        assertEquals(ResourceRules.MAX_LOOSE_POOLS, loose.keys().size());
        assertTrue(loose.keys().contains("charges#39"), "the newest are kept");
    }

    @Test
    void relicsUseTheResourcesTheyNameAndTheHudShowsTheRightOnes() {
        Map<String, RelicGenome> demos = new java.util.HashMap<>();
        for (DemoRelics.Demo d : DemoRelics.all(pool)) demos.put(d.id(), d.genome());
        assertEquals(Set.of("rage"), ResourceRules.uses(demos.get("fury_unleashed"), pool));
        assertEquals(Set.of("souls"), ResourceRules.uses(demos.get("soulfire"), pool));
        assertEquals(Set.of("heat"), ResourceRules.uses(demos.get("overdrive"), pool));
        assertEquals(Set.of("rage"), ResourceRules.uses(demos.get("wrathful"), pool), "a condition counts");
        assertTrue(ResourceRules.uses(demos.get("cadence"), pool).isEmpty());
        assertTrue(ResourceRules.shown("rage", 5, false));
        assertTrue(ResourceRules.shown("charges#" + Long.toHexString(5), 5, true));
        assertFalse(ResourceRules.shown("charges#" + Long.toHexString(6), 5, true), "another relic's charges hide");
    }

    @Test
    void theRageConditionReadsWhatTheCasterHolds() {
        Map<String, Object> past = Map.of("resource_above", Map.of("rage", 50));
        assertNull(Conditions.problem(past));
        assertNotNull(Conditions.problem(Map.of("resource_above", 50)), "resources and amounts");
        assertNotNull(Conditions.problem(Map.of("resource_below", Map.of("rage", "lots"))));
        MotifRule rule = MotifRule.of("hit", past, EffectSpec.of("hit_power", "multiplier", 1.4));
        assertTrue(rule.passes(situation(70)));
        assertFalse(rule.passes(situation(30)));
        assertFalse(rule.passes(situation(Double.NaN)), "no rage at all (a creature): it doesn't hold");
        assertTrue(MotifRule.of("hit", Map.of("resource_below", Map.of("rage", 50))).passes(situation(30)));
    }

    private static MotifRule.Situation situation(double rage) {
        Conditions.Subject self = new Conditions.Subject() {
            public boolean is(String word) { return false; }
            public boolean hasEffect(String id) { return false; }
            public double health() { return 1; }
            public double distance() { return 0; }
            public int stacks() { return 0; }
            public double resource(String id) { return id.equals("rage") ? rage : Double.NaN; }
        };
        return new MotifRule.Situation(0.5, 1, 1, 0, 0, self, null, null);
    }

    @Test
    void theExplanationSaysWhatItCostsAndHowTheResourceFills() {
        Map<String, RelicGenome> demos = new java.util.HashMap<>();
        for (DemoRelics.Demo d : DemoRelics.all(pool)) demos.put(d.id(), d.genome());
        List<String> fury = keys(PowerExplainer.explain(demos.get("fury_unleashed"), pool));
        assertTrue(fury.contains("explain.relicforge.resource.line"), fury.toString());
        assertTrue(fury.stream().anyMatch(k -> k.contains("effect.spend.all.power")), fury.toString());
        assertTrue(keys(PowerExplainer.explain(demos.get("overdrive"), pool)).stream().anyMatch(k -> k.contains("effect.gain.self")));
        assertTrue(keys(PowerExplainer.explain(demos.get("wrathful"), pool)).stream().anyMatch(k -> k.contains("if.resource_above")));
    }

    /** Every translation key in the lines, nested ones too. */
    private static List<String> keys(List<PowerExplainer.Line> lines) {
        List<String> out = new java.util.ArrayList<>();
        for (PowerExplainer.Line l : lines) {
            out.add(l.key());
            for (Object a : l.args()) collect(a, out);
        }
        return out;
    }

    private static void collect(Object a, List<String> out) {
        if (a instanceof PowerExplainer.Key k) {
            out.add(k.key());
            for (Object b : k.args()) collect(b, out);
        }
    }
}
