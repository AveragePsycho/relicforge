package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.compose.Conditions;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.explain.DemoRelics;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.TriggerSpec;
import com.jams.relicforge.core.role.Triggers;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** rf241: triggers written as data (core.role.TriggerSpec): a happening, an aim, numbers and rule conditions. */
class TriggerSpecTest {
    private final AxisPool pool = DefaultAxisPool.create();

    @Test
    void settingsSurviveTheDatapackRoundTrip() {
        for (String id : List.of("pulsing", "opportune", "nocturnal", "cratering")) {
            AxisEntry e = pool.require(AxisType.TRIGGER, id);
            assertFalse(e.trigger().isEmpty(), id);
            AxisEntry back = AxisJson.read(AxisType.TRIGGER, id, Json.parseObject(Json.write(AxisJson.write(e, 0))));
            assertEquals(Triggers.of(id, pool), Triggers.of(id, poolWith(back)), id);
            assertNull(AxisJson.problem(back), id);
        }
        AxisEntry struck = pool.require(AxisType.TRIGGER, "struck");
        assertFalse(AxisJson.write(struck, 0).containsKey("settings"), "a built-in trigger needs none");
    }

    @Test
    void settingsDecideHowATriggerPlays() {
        Triggers.Spec pulse = Triggers.of("pulsing", pool);
        assertEquals("interval", pulse.event());
        assertEquals(160, pulse.every());
        assertEquals(Triggers.Aim.SELF, pulse.aim());
        Triggers.Spec crater = Triggers.of("cratering", pool);
        assertEquals("landing", crater.event());
        assertEquals(10, crater.fall(), 1e-9);
        assertEquals(40, crater.minCooldown());
        Triggers.Spec night = Triggers.of("nocturnal", pool);
        assertEquals("struck", night.event());
        assertEquals(Triggers.Aim.SOURCE, night.aim(), "the happening's usual aim");
        assertTrue(night.conditional());
        // The built-in ones play as before.
        assertEquals(Triggers.get("struck").orElseThrow(), Triggers.of("struck", pool));
        assertEquals(600, Triggers.of("low_health", pool).minCooldown());
    }

    @Test
    void conditionsAreCheckedLikeARulesAndChanceRolls() {
        Triggers.Spec night = Triggers.of("nocturnal", pool);
        assertTrue(night.rule().passes(situation(0.5, Set.of("night"))));
        assertFalse(night.rule().passes(situation(0.5, Set.of("day"))));
        Triggers.Spec opportune = Triggers.of("opportune", pool);
        assertTrue(opportune.rule().passes(situation(0.1, Set.of())));
        assertFalse(opportune.rule().passes(situation(0.9, Set.of())));
    }

    @Test
    void badSettingsAreRefused() {
        assertNotNull(problem("x", Map.of("on", "sneeze")), "not a happening");
        assertNotNull(problem("x", Map.of("aim", "self")), "a new trigger needs on");
        assertNotNull(problem("x", Map.of("on", "struck", "aim", "behind")));
        assertNotNull(problem("x", Map.of("on", "struck", "health", 0.5)), "health is for low_health");
        assertNotNull(problem("x", Map.of("on", "interval", "every", 0.5)), "too often");
        assertNotNull(problem("x", Map.of("on", "landing", "if", Map.of("target", "undead"))), "nobody to ask about");
        assertNotNull(problem("x", Map.of("on", "struck", "if", Map.of("every", 3))), "counts casts");
        assertNotNull(problem("x", Map.of("on", "struck", "if", Map.of("wolrd", "night"))), "a typo");
        assertNotNull(problem("x", Map.of("on", "struck", "wait", 3)), "unknown field");
        assertNull(problem("x", Map.of("on", "kill", "aim", "self", "cooldown", 4, "if", Map.of("target", "boss", "chance", 0.5))));
        assertNull(problem("struck", Map.of("if", Map.of("world", "rain"))), "a built-in id may narrow itself");
        // A trigger the mod doesn't know, with nothing saying what sets it off, is refused at load.
        AxisEntry bare = new AxisEntry("mystery", AxisType.TRIGGER, 1, Rarity.COMMON, Set.of(), Set.of(), Set.of(), List.of("Odd"));
        assertNotNull(AxisJson.problem(bare));
        for (AxisEntry e : pool.entries(AxisType.TRIGGER)) assertNull(AxisJson.problem(e), e.id());
    }

    @Test
    void theExplanationSaysWhatSetsItOff() {
        assertTrue(says(demo("pulsing"), "explain.relicforge.trigger.interval"));
        assertTrue(says(demo("nocturnal"), "explain.relicforge.when.if"), "its condition");
        assertTrue(says(demo("opportune"), "explain.relicforge.when.sometimes"), "its chance");
        assertTrue(says(demo("cratering"), "explain.relicforge.trigger.landing"));
        // Aimed somewhere its happening doesn't usually aim: the happening and the aim apart.
        AxisPool p = DefaultAxisPool.create();
        p.replace(p.require(AxisType.TRIGGER, "nocturnal").withTrigger(TriggerSpec.of("struck", "ahead", Map.of())));
        RelicGenome g = demo("nocturnal");
        assertTrue(PowerExplainer.explain(g, p).stream().anyMatch(l -> mentions(l.args(), "explain.relicforge.trigger.aimed")));
        // The reactive line waits the trigger's own least cooldown at least.
        assertTrue(com.jams.relicforge.core.role.RoleProfile.of(demo("cratering"), pool).triggerCooldownTicks() >= 40);
    }

    @Test
    void aDataTriggerOnSprintingIsKeptOffMobsLikeTheBuiltInOne() {
        RelicGenome g = demo("opportune");
        assertTrue(com.jams.relicforge.core.bearer.BearerRules.rolesSuitMob(g, pool));
        AxisEntry dash = pool.require(AxisType.TRIGGER, "opportune").withTrigger(TriggerSpec.of("sprint_start", "", Map.of()));
        assertFalse(com.jams.relicforge.core.bearer.BearerRules.rolesSuitMob(g, poolWith(dash)));
    }

    private String problem(String id, Map<String, Object> settings) {
        return TriggerSpec.problem(id, TriggerSpec.read(settings));
    }

    private AxisPool poolWith(AxisEntry trigger) {
        AxisPool p = DefaultAxisPool.create();
        p.replace(trigger);
        return p;
    }

    private static MotifRule.Situation situation(double roll, Set<String> world) {
        Conditions.World w = new Conditions.World() {
            @Override
            public boolean is(String word) {
                return world.contains(word);
            }

            @Override
            public boolean inBiome(String idOrTag) {
                return false;
            }

            @Override
            public boolean inDimension(String id) {
                return false;
            }

            @Override
            public double light() {
                return Double.NaN;
            }

            @Override
            public double y() {
                return Double.NaN;
            }
        };
        return new MotifRule.Situation(roll, 0, 1, 0, 0, null, null, w);
    }

    private boolean says(RelicGenome g, String key) {
        return PowerExplainer.explain(g, pool).stream().anyMatch(l -> mentions(l.args(), key));
    }

    private static boolean mentions(List<Object> args, String key) {
        for (Object a : args) {
            if (a instanceof PowerExplainer.Key k && (k.key().equals(key) || mentions(k.args(), key))) return true;
        }
        return false;
    }

    private RelicGenome demo(String id) {
        for (DemoRelics.Demo d : DemoRelics.all(pool)) if (d.id().equals(id)) return d.genome();
        throw new AssertionError(id);
    }
}
