package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MendRules;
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

/** rf226: mend, undying and revive. */
class MendRulesTest {
    private final AxisPool pool = DefaultAxisPool.create();

    @Test
    void aMendHealsItsWholeAmountAcrossItsPulses() {
        assertEquals(10, MendRules.pulses(10));
        assertEquals(1, MendRules.pulses(0.2), "at least once");
        double total = 0;
        int n = MendRules.pulses(8);
        for (int i = 0; i < n; i++) total += MendRules.perSecond(24, n);
        assertEquals(24, total, 1e-9);
    }

    @Test
    void undyingLeavesAtLeastAPointAndNeverMoreThanAll() {
        assertEquals(6, MendRules.leftOn(20, 0.3), 1e-6);
        assertEquals(1, MendRules.leftOn(20, 0.01), 1e-6);
        assertEquals(20, MendRules.leftOn(20, 1), 1e-6);
    }

    @Test
    void theFallenWaitOnlyAsLongAsTheWindow() {
        assertTrue(MendRules.withinWindow(0, 60));
        assertTrue(MendRules.withinWindow(1200, 60));
        assertFalse(MendRules.withinWindow(1201, 60));
        assertFalse(MendRules.withinWindow(-5, 60));
    }

    @Test
    void typosAndMisplacedTargetsAreRefused() {
        assertNull(problem(EffectSpec.of("mend", "share", 0.5, "seconds", 6, "target", "allies")));
        assertNull(problem(EffectSpec.of("mend")));
        assertNotNull(problem(EffectSpec.of("mend", "target", "point")));
        assertNotNull(problem(EffectSpec.of("mend", "seconds", 90)));
        assertNotNull(problem(EffectSpec.of("mend", "share", 0)));
        assertNull(problem(EffectSpec.of("undying", "target", "self")));
        assertNotNull(problem(EffectSpec.of("undying", "health", 1.5, "target", "self")));
        assertNotNull(problem(EffectSpec.of("undying", "seconds", 600, "target", "self")));
        assertNull(problem(EffectSpec.of("revive", "target", "point")));
        assertNull(problem(EffectSpec.of("revive", "target", "self", "radius", 6)));
        assertNotNull(problem(EffectSpec.of("revive")), "the fallen are found where it lands, not on what it hits");
        assertNotNull(problem(EffectSpec.of("revive", "target", "point", "window", 900)));
        assertNotNull(problem(EffectSpec.of("revive", "target", "point", "radius", 30)));
        assertTrue(Primitives.known("mend") && Primitives.known("undying") && Primitives.known("revive"));
    }

    private static String problem(EffectSpec fx) {
        AxisEntry e = new AxisEntry("x", AxisType.PAYLOAD, 1, Rarity.COMMON, Set.of(), Set.of(), Set.of(), List.of(), List.of(fx), List.of(), "");
        return AxisJson.problem(e);
    }

    @Test
    void aDatapackPayloadReadsAndRoundTrips() {
        String json = """
                {"effects": [{"type": "mend", "share": 0.8, "seconds": 6, "interrupt": true, "target": "self"},
                             {"type": "undying", "seconds": 5, "health": 0.1, "target": "self"}]}""";
        AxisEntry e = AxisJson.read(AxisType.PAYLOAD, "last_gasp", Json.parseObject(json));
        assertNull(AxisJson.problem(e));
        AxisEntry back = AxisJson.read(AxisType.PAYLOAD, "last_gasp", Json.parseObject(Json.write(AxisJson.write(e, 0))));
        assertEquals(e.effects(), back.effects());
    }

    @Test
    void theNewPayloadsAreValidAndRoll() {
        Set<String> wanted = Set.of("renewal", "respite", "deathless", "guardian_angel", "resurrection");
        for (String id : wanted) assertNull(AxisJson.problem(pool.require(AxisType.PAYLOAD, id)), id);
        Set<String> rolled = new HashSet<>();
        RelicGenerator gen = new RelicGenerator(pool);
        for (long seed = 0; seed < 30000 && !rolled.containsAll(wanted); seed++) {
            for (Rarity r : List.of(Rarity.UNCOMMON, Rarity.RARE, Rarity.FABLED)) {
                RelicGenome g = gen.generate(r, seed, Set.of());
                rolled.addAll(g.payloads());
            }
        }
        assertTrue(rolled.containsAll(wanted), "never rolled: " + wanted.stream().filter(w -> !rolled.contains(w)).toList());
    }
}
