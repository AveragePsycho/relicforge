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
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf203: rules that ask about the target, the caster and the world. */
class ConditionsTest {
    private final AxisPool pool = DefaultAxisPool.create();

    /** A creature that is exactly the given words. */
    private record Creature(Set<String> words, Set<String> effects, double health, double distance, int stacks)
            implements Conditions.Subject {
        Creature(String... words) {
            this(Set.of(words), Set.of(), 1, 5, 0);
        }

        public boolean is(String word) {
            return words.contains(word);
        }

        public boolean hasEffect(String id) {
            return effects.contains(id);
        }
    }

    private record Place(Set<String> words, String biome, String dimension, double light, double y) implements Conditions.World {
        Place(String... words) {
            this(Set.of(words), "minecraft:plains", "minecraft:overworld", 15, 70);
        }

        public boolean is(String word) {
            return words.contains(word);
        }

        public boolean inBiome(String idOrTag) {
            return idOrTag.equals(biome) || idOrTag.equals("#minecraft:is_overworld");
        }

        public boolean inDimension(String id) {
            return id.equals(dimension);
        }
    }

    private static MotifRule.Situation at(Conditions.Subject self, Conditions.Subject target, Conditions.World world) {
        return new MotifRule.Situation(0.5, 1, 0.8, 0, 0, self, target, world);
    }

    private static MotifRule rule(String when, Map<String, Object> conditions) {
        return MotifRule.of(when, conditions, EffectSpec.of("hit_power", "multiplier", 2.0));
    }

    @Test
    void wordListsMatchAnyAndExclusionsVeto() {
        Set<String> undeadBoss = Set.of("undead", "boss");
        assertTrue(Conditions.matches("undead", undeadBoss::contains));
        assertTrue(Conditions.matches(List.of("arthropod", "undead"), undeadBoss::contains), "any of the plain words");
        assertFalse(Conditions.matches(List.of("undead", "!boss"), undeadBoss::contains), "an exclusion vetoes");
        assertTrue(Conditions.matches("!player", undeadBoss::contains), "only exclusions: anything else holds");
        assertFalse(Conditions.matches("!undead", undeadBoss::contains));
        assertTrue(Conditions.matches(List.of("UNDEAD "), undeadBoss::contains), "written loosely, read lower case");
    }

    @Test
    void targetConditionsNeedATarget() {
        MotifRule undead = rule("hit", Map.of("target", "undead"));
        assertTrue(undead.asksTarget());
        assertFalse(undead.passes(at(new Creature(), null, new Place())), "no target: never holds");
        assertTrue(undead.passes(at(new Creature(), new Creature("undead"), new Place())));
        assertFalse(undead.passes(at(new Creature(), new Creature("animal"), new Place())));
        // Even an exclusion needs someone to exclude.
        assertFalse(rule("hit", Map.of("target", "!boss")).passes(at(new Creature(), null, new Place())));
        // The old situation (no facts at all) still runs the old conditions.
        assertTrue(rule("cast", Map.of("health_below", 0.9)).passes(new MotifRule.Situation(0.5, 1, 0.8, 0)));
        assertFalse(rule("cast", Map.of("world", "night")).passes(new MotifRule.Situation(0.5, 1, 0.8, 0)));
    }

    @Test
    void targetNumbersAndEffects() {
        Creature wounded = new Creature(Set.of("monster"), Set.of("minecraft:slowness"), 0.25, 20, 3);
        Conditions.Subject me = new Creature();
        Place here = new Place();
        assertTrue(rule("hit", Map.of("target_health_below", 0.3)).passes(at(me, wounded, here)));
        assertFalse(rule("hit", Map.of("target_health_above", 0.3)).passes(at(me, wounded, here)));
        assertTrue(rule("hit", Map.of("target_effect", List.of("relicforge:rooted", "minecraft:slowness"))).passes(at(me, wounded, here)));
        assertFalse(rule("hit", Map.of("target_effect", "!minecraft:slowness")).passes(at(me, wounded, here)));
        assertTrue(rule("hit", Map.of("target_stacks", 3)).passes(at(me, wounded, here)));
        assertFalse(rule("hit", Map.of("target_stacks", 4)).passes(at(me, wounded, here)));
        assertTrue(rule("hit", Map.of("distance_above", 16)).passes(at(me, wounded, here)));
        assertFalse(rule("hit", Map.of("distance_below", 16)).passes(at(me, wounded, here)));
    }

    @Test
    void casterAndWorldConditions() {
        Conditions.Subject swimming = new Creature("in_water", "wet");
        Place night = new Place("night", "rain", "full_moon");
        assertTrue(rule("cast", Map.of("self", "in_water")).passes(at(swimming, null, night)));
        assertFalse(rule("cast", Map.of("self", "airborne")).passes(at(swimming, null, night)));
        assertTrue(rule("cast", Map.of("world", List.of("night", "dusk"))).passes(at(swimming, null, night)));
        assertFalse(rule("cast", Map.of("world", List.of("night", "!rain"))).passes(at(swimming, null, night)));
        assertTrue(rule("cast", Map.of("biome", "#minecraft:is_overworld")).passes(at(swimming, null, night)));
        assertFalse(rule("cast", Map.of("biome", "minecraft:desert")).passes(at(swimming, null, night)));
        assertTrue(rule("cast", Map.of("dimension", "minecraft:overworld")).passes(at(swimming, null, night)));
        assertFalse(rule("cast", Map.of("light_below", 6)).passes(at(swimming, null, night)));
        assertTrue(rule("cast", Map.of("y_above", 64, "y_below", 80)).passes(at(swimming, null, night)));
        assertTrue(rule("cast", Map.of("health_above", 0.5)).passes(at(swimming, null, night)), "health 80%");
        assertFalse(rule("cast", Map.of("health_above", 0.9)).passes(at(swimming, null, night)));
        // Unknown numbers (no world facts) fail both ways rather than passing by accident.
        assertFalse(rule("cast", Map.of("light_below", 16)).passes(at(swimming, null, Conditions.World.UNKNOWN)));
        assertFalse(rule("cast", Map.of("light_above", -1)).passes(at(swimming, null, Conditions.World.UNKNOWN)));
    }

    @Test
    void conditionsAllHoldTogether() {
        MotifRule r = rule("hit", Map.of("target", "undead", "world", "night", "chance", 0.6));
        assertTrue(r.passes(at(new Creature(), new Creature("undead"), new Place("night"))));
        assertFalse(r.passes(at(new Creature(), new Creature("undead"), new Place("day"))));
        assertFalse(r.passes(new MotifRule.Situation(0.7, 1, 1, 0, 0, new Creature(), new Creature("undead"), new Place("night"))),
                "the chance roll still counts");
    }

    @Test
    void typosAreRefused() {
        assertNull(Conditions.problem(Map.of("target", List.of("undead", "!boss", "minecraft:zombie", "#minecraft:skeletons"))));
        assertNull(Conditions.problem(Map.of("world", "night", "biome", "#minecraft:is_forest", "dimension", "minecraft:the_nether")));
        assertNull(Conditions.problem(Map.of("target_effect", "relicforge:rooted", "self", "airborne", "light_below", 6)));
        assertNotNull(Conditions.problem(Map.of("taget", "undead")), "unknown key");
        assertNotNull(Conditions.problem(Map.of("target", "undaed")), "unknown word");
        assertNotNull(Conditions.problem(Map.of("world", "midnight")));
        assertNotNull(Conditions.problem(Map.of("self", "undead")), "a caster is asked states, not kinds");
        assertNotNull(Conditions.problem(Map.of("self", "behind")), "behind is about a target");
        assertNotNull(Conditions.problem(Map.of("light_below", "dark")), "a number goes there");
        assertNotNull(Conditions.problem(Map.of("dimension", "#minecraft:whatever")), "dimensions have no tags");
        assertNotNull(Conditions.problem(Map.of("target", List.of())), "an empty list asks nothing");
        // The loader refuses the whole entry, with the reason.
        MotifRule bad = rule("hit", Map.of("target", "undaed"));
        assertNotNull(AxisJson.problem(bad));
    }

    @Test
    void aDatapackMotifReadsAndRoundTrips() {
        String json = """
                {"weight": 4, "words": ["of Silver"], "rules": [
                  {"when": "hit", "if": {"target": ["undead", "!boss"], "world": "night", "target_health_below": 0.5},
                   "do": [{"type": "hit_power", "multiplier": 2.0}]}]}""";
        AxisEntry e = AxisJson.read(AxisType.MOTIF, "silvered", Json.parseObject(json));
        assertNull(AxisJson.problem(e));
        MotifRule r = e.rules().get(0);
        assertEquals(List.of("undead", "!boss"), r.conditions().get("target"));
        assertEquals(List.of("target", "world", "target_health_below"), List.copyOf(r.conditions().keySet()), "order kept");
        AxisEntry back = AxisJson.read(AxisType.MOTIF, "silvered", Json.parseObject(Json.write(AxisJson.write(e, 0))));
        assertEquals(r.conditions(), back.rules().get(0).conditions());
        Creature ghoul = new Creature(Set.of("undead"), Set.of(), 0.4, 3, 0);
        assertTrue(back.rules().get(0).passes(at(new Creature(), ghoul, new Place("night"))));
        assertFalse(back.rules().get(0).passes(at(new Creature(), new Creature(Set.of("undead", "boss"), Set.of(), 0.4, 3, 0), new Place("night"))));
    }

    @Test
    void conditionsAreExplained() {
        RelicGenome g = new RelicGenome(7, Rarity.RARE, 1, 1.0, "bolt", List.of("burst_damage"), List.of("smiting"), List.of(),
                List.of("fire"), List.of(), List.of(), "x");
        String said = flatten(PowerExplainer.explain(g, pool));
        assertTrue(said.contains("explain.relicforge.when.if"), said);
        assertTrue(said.contains("explain.relicforge.if.target"), said);
        assertTrue(said.contains("explain.relicforge.word.undead"), said);

        // Exclusions read as "isn't", chance stays in the sentence beside other conditions.
        MotifRule mixed = MotifRule.of("hit", new java.util.LinkedHashMap<>(Map.of("chance", 0.5)), EffectSpec.of("ignite", "seconds", 3));
        Map<String, Object> c = new java.util.LinkedHashMap<>();
        c.put("every", 3);
        c.put("chance", 0.5);
        c.put("target", List.of("undead", "!boss"));
        c.put("world", "!day");
        String text = flatten(PowerExplainer.ruleLines(List.of(MotifRule.of("cast", c, EffectSpec.of("power", "multiplier", 1.5))), g, pool));
        assertTrue(text.contains("explain.relicforge.when.cast.every"), text);
        assertTrue(text.contains("explain.relicforge.when.sometimes"), text);
        assertTrue(text.contains("explain.relicforge.if.target_not"), text);
        assertTrue(text.contains("explain.relicforge.world.not.day"), text);
        assertFalse(flatten(PowerExplainer.ruleLines(List.of(mixed), g, pool)).contains("when.if"), "a plain chance needs no clause");
    }

    @Test
    void newMotifsRollAndAreValid() {
        Set<String> wanted = Set.of("smiting", "ambush", "giantsbane", "kindling", "first_blood", "predation", "long_shot",
                "point_blank", "skyfall", "nocturne", "high_noon", "squall", "riptide", "gloom");
        for (String id : wanted) {
            AxisEntry e = pool.get(AxisType.MOTIF, id).orElseThrow(() -> new AssertionError(id));
            assertNull(AxisJson.problem(e), id);
        }
        Set<String> rolled = new HashSet<>();
        RelicGenerator gen = new RelicGenerator(pool);
        for (long seed = 0; seed < 6000 && !rolled.containsAll(wanted); seed++) {
            rolled.addAll(gen.generate(Rarity.RARE, seed, Set.of()).motifs());
        }
        assertTrue(rolled.containsAll(wanted), "never rolled: " + wanted.stream().filter(w -> !rolled.contains(w)).toList());
    }

    /** Every key and literal in the lines, nested ones included, as one string to search. */
    private static String flatten(List<PowerExplainer.Line> lines) {
        StringBuilder b = new StringBuilder();
        for (PowerExplainer.Line l : lines) {
            b.append(l.key()).append(' ');
            for (Object a : l.args()) flatten(a, b);
            b.append('\n');
        }
        return b.toString();
    }

    private static void flatten(Object a, StringBuilder b) {
        if (a instanceof PowerExplainer.Key k) {
            b.append(k.key()).append(' ');
            for (Object x : k.args()) flatten(x, b);
        } else {
            b.append(a).append(' ');
        }
    }
}
