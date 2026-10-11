package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.cast.PressRules;
import com.jams.relicforge.core.cast.PressRules.Press;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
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

/** rf236: tap and hold, sneak moves, kits of steps, aim then confirm. */
class PressRulesTest {
    private final AxisPool pool = DefaultAxisPool.create();

    @Test
    void gatedEffectsFireOnlyOnTheirPress() {
        EffectSpec any = EffectSpec.of("root");
        EffectSpec hold = EffectSpec.of("root", "input", "hold");
        EffectSpec second = EffectSpec.of("root", "step", 2);
        Press tap = new Press(PressRules.TAP, 1), held = new Press(PressRules.HOLD, 1), two = new Press(PressRules.TAP, 2);
        assertTrue(PressRules.fires(any, tap) && PressRules.fires(any, held) && PressRules.fires(any, two));
        assertFalse(PressRules.fires(hold, tap));
        assertTrue(PressRules.fires(hold, held));
        assertFalse(PressRules.fires(second, tap));
        assertTrue(PressRules.fires(second, two));
        assertTrue(PressRules.fires(EffectSpec.of("root", "input", "tap"), Press.PLAIN), "a mob's cast is a tap");
    }

    @Test
    void aPressHeldLongEnoughIsAHold() {
        assertEquals(PressRules.TAP, PressRules.timed(PressRules.HOLD_TICKS - 1));
        assertEquals(PressRules.HOLD, PressRules.timed(PressRules.HOLD_TICKS));
        assertTrue(PressRules.HOLD_MAX_TICKS > PressRules.HOLD_TICKS);
    }

    @Test
    void aKitStepsOnWithinItsWindowAndStartsOverAfter() {
        assertEquals(1, PressRules.nextStep(0, 3, 0));
        assertEquals(2, PressRules.nextStep(1, 3, 10));
        assertEquals(3, PressRules.nextStep(2, 3, 10));
        assertEquals(1, PressRules.nextStep(3, 3, 10), "after the last, the first");
        assertEquals(1, PressRules.nextStep(1, 3, PressRules.COMBO_WINDOW_TICKS + 1), "too late: the first again");
        assertEquals(1, PressRules.nextStep(1, 1, 5), "not a kit");
        List<EffectSpec> cadence = pool.require(AxisType.PAYLOAD, "cadence").effects();
        assertEquals(3, PressRules.steps(cadence));
        assertTrue(PressRules.holds(pool.require(AxisType.PAYLOAD, "heavy_hand").effects()));
        assertTrue(PressRules.sneaks(pool.require(AxisType.PAYLOAD, "feint").effects()));
        assertNotNull(PressRules.aim(pool.require(AxisType.PAYLOAD, "heavens_mark").effects()));
    }

    @Test
    void aSneakMoveGivesWayToTheSecondaryButIsReachableWithoutOne() {
        var sneak = CastBindings.Action.of(PressRules.SNEAK_ACTION, PressRules.SNEAK_PRIORITY, CastBindings.Input.SNEAK_CAST);
        var secondary = CastBindings.Action.of(CastBindings.SECONDARY, 1, CastBindings.Input.SNEAK_CAST);
        assertTrue(CastBindings.assign(List.of(sneak)).reachable(PressRules.SNEAK_ACTION));
        assertFalse(CastBindings.assign(List.of(sneak, secondary)).reachable(PressRules.SNEAK_ACTION));
    }

    @Test
    void typosAndMisplacedGatesAreRefused() {
        assertNull(payload(EffectSpec.of("root", "input", "hold")));
        assertNull(payload(EffectSpec.of("root", "step", 3)));
        assertNotNull(payload(EffectSpec.of("root", "input", "double_tap")));
        assertNotNull(payload(EffectSpec.of("root", "step", 4)));
        assertNotNull(payload(EffectSpec.of("damage", "share", 1, "input", "hold")), "the hit's damage isn't gated");
        assertNotNull(payload(EffectSpec.of("area", "radius", 3, "effects", List.of(EffectSpec.of("root", "input", "hold")))),
                "gates are on the payload's own effects");
        assertNull(payload(EffectSpec.of("aim", "range", 40, "window", 4)));
        assertNotNull(payload(EffectSpec.of("aim", "range", 200)));
        assertNotNull(payload(EffectSpec.of("aim", "window", 30)));
        AxisEntry motif = new AxisEntry("m", AxisType.MOTIF, 1, Rarity.COMMON, Set.of(), Set.of(), Set.of(),
                List.of(), List.of(), List.of(MotifRule.of("cast", java.util.Map.of(), EffectSpec.of("root", "input", "hold"))), "");
        assertNotNull(AxisJson.problem(motif), "a motif's rules have no press of their own");
        assertTrue(Primitives.known("aim"));
    }

    private static String payload(EffectSpec fx) {
        AxisEntry e = new AxisEntry("x", AxisType.PAYLOAD, 1, Rarity.COMMON, Set.of(), Set.of(), Set.of(), List.of(), List.of(fx), List.of(), "");
        return AxisJson.problem(e);
    }

    @Test
    void aDatapackKitReadsAndRoundTrips() {
        String json = """
                {"effects": [{"type": "root", "seconds": 2, "step": 1},
                             {"type": "launch", "strength": 1, "step": 2, "input": "hold"},
                             {"type": "aim", "range": 30, "window": 4}]}""";
        AxisEntry e = AxisJson.read(AxisType.PAYLOAD, "uppercut_kit", Json.parseObject(json));
        assertNull(AxisJson.problem(e));
        AxisEntry back = AxisJson.read(AxisType.PAYLOAD, "uppercut_kit", Json.parseObject(Json.write(AxisJson.write(e, 0))));
        assertEquals(e.effects(), back.effects());
    }

    @Test
    void theNewPayloadsAreValidAndRoll() {
        Set<String> wanted = Set.of("cadence", "heavy_hand", "feint", "heavens_mark");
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

    // --- rf251 ------------------------------------------------------------------------------

    @Test
    void aKitsLaterStepsPayOnlyTheSpendsWrittenForThem() {
        EffectSpec every = EffectSpec.of("spend", "resource", "rage", "amount", 10);
        EffectSpec third = EffectSpec.of("spend", "resource", "rage", "amount", 10, "step", 3);
        assertTrue(PressRules.paysOn(every, new Press(PressRules.TAP, 1)));
        assertFalse(PressRules.paysOn(every, new Press(PressRules.TAP, 2)));
        assertTrue(PressRules.paysOn(third, new Press(PressRules.TAP, 3)));
    }

    @Test
    void whatTakesSneakCastFirstIsKnownFromTheRelic() {
        assertEquals(PressRules.SneakClash.NONE, PressRules.sneakClash("bolt", null));
        assertEquals(PressRules.SneakClash.ALWAYS, PressRules.sneakClash("bolt", com.jams.relicforge.core.effect.SecondaryKind.CONVERT));
        assertEquals(PressRules.SneakClash.ALWAYS, PressRules.sneakClash("waymark", null));
        assertEquals(PressRules.SneakClash.SOMETIMES, PressRules.sneakClash("bolt", com.jams.relicforge.core.effect.SecondaryKind.DETONATE));
    }

    @Test
    void pressedPayloadsSayWhatTheyCantJoin() {
        AxisEntry feint = pool.require(AxisType.PAYLOAD, "feint");
        assertTrue(feint.provides().contains(PressRules.SNEAK_MOVE_TAG));
        assertTrue(feint.excludes().containsAll(Set.of(PressRules.SNEAK_BOUND_TAG, "toggle", "channel")));
        assertTrue(pool.require(AxisType.PAYLOAD, "heavens_mark").provides().contains(PressRules.SNEAK_MOVE_TAG));
        assertFalse(pool.require(AxisType.PAYLOAD, "cadence").provides().contains(PressRules.SNEAK_MOVE_TAG));
        // Written as data, without saying so.
        AxisEntry kit = AxisJson.read(AxisType.PAYLOAD, "pack_kit", Json.parseObject(
                "{\"effects\": [{\"type\": \"knockback\", \"step\": 2}, {\"type\": \"root\", \"input\": \"sneak\"}]}"));
        assertTrue(kit.excludes().containsAll(Set.of("toggle", "channel", PressRules.SNEAK_BOUND_TAG)));
        assertTrue(kit.provides().contains(PressRules.SNEAK_MOVE_TAG));
        // A tap-only move still goes off on a pulse.
        AxisEntry tap = AxisJson.read(AxisType.PAYLOAD, "pack_tap", Json.parseObject(
                "{\"effects\": [{\"type\": \"root\", \"input\": \"tap\"}]}"));
        assertFalse(tap.excludes().contains("toggle"));
    }

    @Test
    void sneakMovesNeverRollBesideWhatAlwaysTakesSneakCast() {
        RelicGenerator gen = new RelicGenerator(pool);
        Set<String> sneaky = Set.of("feint", "heavens_mark");
        int seen = 0;
        for (long seed = 0; seed < 20000; seed++) {
            for (Rarity r : List.of(Rarity.UNCOMMON, Rarity.RARE, Rarity.FABLED, Rarity.MYTHIC)) {
                RelicGenome g = gen.generate(r, seed, Set.of());
                if (g.payloads().stream().noneMatch(sneaky::contains)) continue;
                seen++;
                List<String> motifs = new java.util.ArrayList<>(g.motifs());
                for (var m : g.dormant()) if (m.entryId() != null) motifs.add(m.entryId());
                assertFalse(motifs.contains("secondary_activation"), "secondary beside a sneak move: " + g);
                assertFalse(Set.of("waymark", "world_shaper").contains(g.delivery()), "sneak-bound delivery: " + g);
            }
        }
        assertTrue(seen > 0);
    }
}
