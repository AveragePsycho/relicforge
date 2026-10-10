package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MobRules;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf223: taunt, pacify, tame and shapes. */
class MobRulesTest {
    private final AxisPool pool = DefaultAxisPool.create();

    @Test
    void aShapeIsLeftBeByItsKindOrWhoItNames() {
        EffectSpec wolf = EffectSpec.of("shape", "entity", "wolf");
        assertEquals(List.of("minecraft:wolf"), MobRules.ignoredBy(wolf));
        assertTrue(MobRules.ignores(MobRules.ignoredBy(wolf), "minecraft:wolf", List.of()));
        assertFalse(MobRules.ignores(MobRules.ignoredBy(wolf), "minecraft:zombie", List.of()));
        EffectSpec undead = EffectSpec.of("shape", "entity", "zombie", "ignored_by", List.of("#minecraft:skeletons", "husk"));
        assertTrue(MobRules.ignores(MobRules.ignoredBy(undead), "minecraft:stray", List.of("minecraft:skeletons")));
        assertTrue(MobRules.ignores(MobRules.ignoredBy(undead), "minecraft:husk", List.of()));
        assertFalse(MobRules.ignores(MobRules.ignoredBy(undead), "minecraft:zombie", List.of()), "the list replaces the kind");
    }

    @Test
    void typosAndMisplacedTargetsAreRefused() {
        assertNull(problem(EffectSpec.of("taunt", "seconds", 8)));
        assertNotNull(problem(EffectSpec.of("taunt", "seconds", 80)));
        assertNotNull(problem(EffectSpec.of("taunt", "target", "self")));
        assertNull(problem(EffectSpec.of("pacify")));
        assertNotNull(problem(EffectSpec.of("pacify", "seconds", 0)));
        assertNull(problem(EffectSpec.of("tame", "chance", 0.25)));
        assertNotNull(problem(EffectSpec.of("tame", "chance", 2)));
        assertNull(problem(EffectSpec.of("shape", "entity", "minecraft:spider", "target", "self")));
        assertNotNull(problem(EffectSpec.of("shape", "entity", "minecraft:spider")), "shapes are yours");
        assertNotNull(problem(EffectSpec.of("shape", "target", "self")), "names its creature");
        assertNotNull(problem(EffectSpec.of("shape", "entity", "ender_dragon", "target", "self")));
        assertNotNull(problem(EffectSpec.of("shape", "entity", "minecraft:spider", "seconds", 9000, "target", "self")));
        assertNotNull(problem(EffectSpec.of("shape", "entity", "minecraft:spider", "ignored_by", List.of("Big Spiders"), "target", "self")));
        assertTrue(Primitives.known("taunt") && Primitives.known("pacify") && Primitives.known("tame") && Primitives.known("shape"));
    }

    private static String problem(EffectSpec fx) {
        AxisEntry e = new AxisEntry("x", AxisType.PAYLOAD, 1, Rarity.COMMON, Set.of(), Set.of(), Set.of(), List.of(), List.of(fx), List.of(), "");
        return AxisJson.problem(e);
    }

    @Test
    void aDatapackPayloadReadsAndRoundTrips() {
        String json = """
                {"effects": [{"type": "shape", "entity": "minecraft:skeleton", "seconds": 45, "target": "self",
                              "ignored_by": ["#minecraft:skeletons"]}, {"type": "taunt", "seconds": 4}]}""";
        AxisEntry e = AxisJson.read(AxisType.PAYLOAD, "bone_mask", Json.parseObject(json));
        assertNull(AxisJson.problem(e));
        AxisEntry back = AxisJson.read(AxisType.PAYLOAD, "bone_mask", Json.parseObject(Json.write(AxisJson.write(e, 0))));
        assertEquals(e.effects(), back.effects());
    }

    @Test
    void theNewPayloadsAreValidAndRoll() {
        Set<String> wanted = Set.of("challenge", "war_cry", "lull", "beast_bond", "wolfskin", "horde_mask");
        for (String id : wanted) assertNull(AxisJson.problem(pool.require(AxisType.PAYLOAD, id)), id);
        Set<String> rolled = new HashSet<>();
        RelicGenerator gen = new RelicGenerator(pool);
        for (long seed = 0; seed < 20000 && !rolled.containsAll(wanted); seed++) {
            for (Rarity r : List.of(Rarity.UNCOMMON, Rarity.RARE, Rarity.FABLED)) {
                RelicGenome g = gen.generate(r, seed, Set.of());
                rolled.addAll(g.payloads());
            }
        }
        assertTrue(rolled.containsAll(wanted), "never rolled: " + wanted.stream().filter(w -> !rolled.contains(w)).toList());
    }
}
