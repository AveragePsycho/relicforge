package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.compose.Conditions;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.data.AxisJson;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.TriggerSpec;
import com.jams.relicforge.core.role.Triggers;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.jams.relicforge.core.RulesFixture.*;
import static org.junit.jupiter.api.Assertions.*;

/** rf241: triggers written as data (core.role.TriggerSpec): a happening, an aim, numbers and rule conditions. */
class TriggerSpecTest {
    private final AxisPool pool = DefaultAxisPool.create();

    @Test
    void settingsDecideHowATriggerPlays() {
        int written = 0;
        for (AxisEntry e : pool.entries(AxisType.TRIGGER)) {
            Triggers.Spec plays = Triggers.of(e.id(), pool);
            TriggerSpec set = e.trigger();
            if (set.isEmpty()) {
                // The built-in ones play as before.
                assertEquals(Triggers.get(e.id()).orElse(Triggers.fallback(e.id())), plays, e.id());
                continue;
            }
            written++;
            String event = set.on().isEmpty() ? e.id() : set.on();
            Triggers.Spec usual = Triggers.get(event).orElse(Triggers.fallback(event));
            assertEquals(event, plays.event(), e.id());
            assertEquals(set.aim().isEmpty() ? usual.aim() : Triggers.Aim.valueOf(set.aim().toUpperCase(java.util.Locale.ROOT)), plays.aim(),
                    e.id() + ": its aim, else the happening's usual one");
            if (set.numbers().containsKey("every")) assertEquals(Math.round(20 * set.num("every", 0)), plays.every(), e.id());
            if (set.numbers().containsKey("fall")) assertEquals(set.num("fall", 0), plays.fall(), 1e-9, e.id());
            if (set.numbers().containsKey("cooldown")) assertEquals(Math.round(20 * set.num("cooldown", 0)), plays.minCooldown(), e.id());
            else assertEquals(usual.minCooldown(), plays.minCooldown(), e.id());
            assertEquals(!set.conditions().isEmpty(), plays.conditional(), e.id());
        }
        assertTrue(written > 0);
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
        assertCases(List.of(
                bad(Map.of("on", "sneeze")), // not a happening
                bad(Map.of("aim", "self")), // a new trigger needs on
                bad(Map.of("on", "struck", "aim", "behind")),
                bad(Map.of("on", "struck", "health", 0.5)), // health is for low_health
                bad(Map.of("on", "interval", "every", 0.5)), // too often
                bad(Map.of("on", "landing", "if", Map.of("target", "undead"))), // nobody to ask about
                bad(Map.of("on", "struck", "if", Map.of("every", 3))), // counts casts
                bad(Map.of("on", "struck", "if", Map.of("wolrd", "night"))),
                bad(Map.of("on", "struck", "wait", 3)),
                ok(Map.of("on", "kill", "aim", "self", "cooldown", 4, "if", Map.of("target", "boss", "chance", 0.5))),
                // A built-in id may narrow itself.
                RulesFixture.ok("struck if rain", problem("struck", Map.of("if", Map.of("world", "rain"))))));
        // A trigger the mod doesn't know, with nothing saying what sets it off, is refused at load.
        AxisEntry bare = new AxisEntry("mystery", AxisType.TRIGGER, 1, Rarity.COMMON, Set.of(), Set.of(), Set.of(), List.of("Odd"));
        assertNotNull(AxisJson.problem(bare));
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

    private static Case ok(Map<String, Object> settings) {
        return RulesFixture.ok(settings, problem("x", settings));
    }

    private static Case bad(Map<String, Object> settings) {
        return RulesFixture.bad(settings, problem("x", settings));
    }

    private static String problem(String id, Map<String, Object> settings) {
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
}
