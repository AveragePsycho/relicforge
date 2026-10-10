package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.compose.DamageRules;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf209: resist, guard and link. */
class DamageRulesTest {
    private final AxisPool pool = DefaultAxisPool.create();

    @Test
    void resistancesMultiplyWeaknessesAddImmunityWins() {
        assertEquals(1.0, DamageRules.multiplier(List.of()), 1e-9);
        assertEquals(0.4, DamageRules.multiplier(List.of(0.6)), 1e-9);
        assertEquals(0.2, DamageRules.multiplier(List.of(0.6, 0.5)), 1e-9, "two resistances never make immunity");
        assertEquals(1.5, DamageRules.multiplier(List.of(-0.3, -0.2)), 1e-9);
        assertEquals(0.0, DamageRules.multiplier(List.of(-1.0, 1.0)), 1e-9, "immunity beats any weakness");
        assertEquals(DamageRules.MAX_WEAKNESS, DamageRules.multiplier(List.of(-1.0, -1.0, -1.0)), 1e-9);
        assertEquals(0.6, DamageRules.multiplier(List.of(0.6, -0.5)), 1e-9);
    }

    @Test
    void guardsNeverDieOfIt() {
        double[] c = DamageRules.carry(10, 0.5, 20, false);
        assertArrayEquals(new double[]{5, 5}, c, 1e-9);
        c = DamageRules.carry(10, 0.5, 3, false);
        assertArrayEquals(new double[]{8, 2}, c, 1e-9, "a guard on 3 health carries 2 and keeps 1");
        c = DamageRules.carry(10, 0.5, 3, true);
        assertEquals(5, c[1], 1e-9, "a foe linked to you may die of your pain");
        assertEquals(0, DamageRules.carry(10, 0.5, 0.5, false)[1], 1e-9);
    }

    @Test
    void splitLinksMoveAtMostNineTenths() {
        List<Double> s = DamageRules.splitShares(List.of(0.4, 0.4, 0.4));
        assertEquals(DamageRules.MAX_SPLIT, s.stream().mapToDouble(Double::doubleValue).sum(), 1e-9);
        assertEquals(List.of(0.4), DamageRules.splitShares(List.of(0.4)));
    }

    @Test
    void typosAreRefused() {
        assertNull(problem(EffectSpec.of("resist", "damage", List.of("fire", "#minecraft:is_projectile", "minecraft:cactus", "shock"))));
        assertNotNull(problem(EffectSpec.of("resist")), "resist names its damage");
        assertNotNull(problem(EffectSpec.of("resist", "damage", List.of("flames"))));
        assertNotNull(problem(EffectSpec.of("resist", "damage", List.of("minecraft:in fire"))));
        assertNotNull(problem(EffectSpec.of("resist", "damage", "fire", "share", 1.5)));
        assertNull(problem(EffectSpec.of("resist", "damage", "fire", "share", -0.5)), "a weakness");
        assertNotNull(problem(EffectSpec.of("guard", "target", "self")));
        assertNull(problem(EffectSpec.of("guard", "target", "allies")));
        assertNotNull(problem(EffectSpec.of("link", "mode", "mirror")));
        assertNotNull(problem(EffectSpec.of("link", "share", 0)));
        assertTrue(Primitives.known("resist") && Primitives.known("guard") && Primitives.known("link"));
    }

    private static String problem(EffectSpec fx) {
        AxisEntry e = new AxisEntry("x", AxisType.PAYLOAD, 1, Rarity.COMMON, Set.of(), Set.of(), Set.of(), List.of(), List.of(fx), List.of(), "");
        return AxisJson.problem(e);
    }

    @Test
    void aDatapackPayloadReadsAndRoundTrips() {
        String json = """
                {"effects": [{"type": "resist", "damage": ["fall", "#minecraft:is_fire"], "share": 1, "seconds": 6, "target": "allies"},
                             {"type": "link", "mode": "echo", "share": 0.3}]}""";
        AxisEntry e = AxisJson.read(AxisType.PAYLOAD, "featherfall", Json.parseObject(json));
        assertNull(AxisJson.problem(e));
        AxisEntry back = AxisJson.read(AxisType.PAYLOAD, "featherfall", Json.parseObject(Json.write(AxisJson.write(e, 0))));
        assertEquals(e.effects(), back.effects());
    }

    @Test
    void theNewPayloadsAreValidAndRoll() {
        Set<String> wanted = Set.of("emberskin", "stormproof", "brittle", "bodyguard", "pain_split", "soul_chain");
        for (String id : wanted) assertNull(AxisJson.problem(pool.get(AxisType.PAYLOAD, id).orElseThrow(() -> new AssertionError(id))), id);
        Set<String> rolled = new HashSet<>();
        RelicGenerator gen = new RelicGenerator(pool);
        for (long seed = 0; seed < 8000 && !rolled.containsAll(wanted); seed++) {
            for (Rarity r : List.of(Rarity.UNCOMMON, Rarity.RARE)) rolled.addAll(gen.generate(r, seed, Set.of()).payloads());
        }
        assertTrue(rolled.containsAll(wanted), "never rolled: " + wanted.stream().filter(w -> !rolled.contains(w)).toList());
    }
}
