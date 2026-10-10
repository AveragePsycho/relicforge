package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.compose.SkyRules;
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

/** rf218: weather and time of day. */
class SkyRulesTest {
    private final AxisPool pool = DefaultAxisPool.create();

    @Test
    void theNearestAndNextMomentsOfADay() {
        long day = 5 * SkyRules.DAY;
        assertEquals(day + 18000, SkyRules.nearest(day + 6000, 18000), "noon to midnight: a tie goes forward");
        assertEquals(day - 1000, SkyRules.nearest(day + 1000, 23000), "an hour after sunrise, dawn is just behind");
        assertEquals(day + 23000, SkyRules.next(day + 1000, 23000), "a lasting shift only runs on");
        assertEquals(day + 6000, SkyRules.next(day + 6000, 6000));
        assertEquals(day + 3000, SkyRules.target(day + 1000, EffectSpec.of("time", "hours", 2), true));
        assertEquals(day - 1000, SkyRules.target(day + 1000, EffectSpec.of("time", "hours", -2), true));
    }

    @Test
    void sweepsEaseFromOneToTheOther() {
        assertEquals(100, SkyRules.sweep(100, 6100, 0, 60));
        assertEquals(3100, SkyRules.sweep(100, 6100, 30, 60), "halfway at half time");
        assertEquals(6100, SkyRules.sweep(100, 6100, 60, 60));
        assertTrue(SkyRules.sweep(100, 6100, 6, 60) - 100 < 6000 * 6 / 60, "eases in");
        long last = 6100;
        for (int t = 1; t <= 60; t++) {
            long now = SkyRules.sweep(6100, 100, t, 60);
            assertTrue(now <= last, "backwards too");
            last = now;
        }
    }

    @Test
    void typosAreRefused() {
        assertNull(problem(EffectSpec.of("weather", "to", "thunder", "seconds", 60)));
        assertNotNull(problem(EffectSpec.of("weather", "to", "snow")));
        assertNotNull(problem(EffectSpec.of("weather")), "weather names its weather");
        assertNotNull(problem(EffectSpec.of("weather", "to", "rain", "seconds", 6000)));
        assertNull(problem(EffectSpec.of("time", "to", "dusk")));
        assertNull(problem(EffectSpec.of("time", "hours", -6, "seconds", 20)));
        assertNotNull(problem(EffectSpec.of("time", "to", "evening")));
        assertNotNull(problem(EffectSpec.of("time")), "a time or some hours");
        assertNotNull(problem(EffectSpec.of("time", "to", "noon", "hours", 2)), "not both");
        assertNotNull(problem(EffectSpec.of("time", "hours", 48)));
        assertNotNull(problem(EffectSpec.of("time", "to", "noon", "seconds", 9999)));
        assertTrue(Primitives.known("weather") && Primitives.known("time"));
    }

    private static String problem(EffectSpec fx) {
        AxisEntry e = new AxisEntry("x", AxisType.PAYLOAD, 1, Rarity.COMMON, Set.of(), Set.of(), Set.of(), List.of(), List.of(fx), List.of(), "");
        return AxisJson.problem(e);
    }

    @Test
    void aDatapackPayloadReadsAndRoundTrips() {
        String json = """
                {"effects": [{"type": "time", "to": "midnight", "seconds": 45}, {"type": "weather", "to": "thunder", "seconds": 45}]}""";
        AxisEntry e = AxisJson.read(AxisType.PAYLOAD, "black_storm", Json.parseObject(json));
        assertNull(AxisJson.problem(e));
        AxisEntry back = AxisJson.read(AxisType.PAYLOAD, "black_storm", Json.parseObject(Json.write(AxisJson.write(e, 0))));
        assertEquals(e.effects(), back.effects());
    }

    @Test
    void theSkyPayloadsAreValidRollAndNeverPulse() {
        Set<String> wanted = Set.of("rain_call", "clear_skies", "stormcall", "eclipse", "dawnbreak");
        for (String id : wanted) assertNull(AxisJson.problem(pool.require(AxisType.PAYLOAD, id)), id);
        Set<String> rolled = new HashSet<>();
        RelicGenerator gen = new RelicGenerator(pool);
        for (long seed = 0; seed < 20000 && !rolled.containsAll(wanted); seed++) {
            for (Rarity r : List.of(Rarity.UNCOMMON, Rarity.RARE, Rarity.FABLED)) {
                RelicGenome g = gen.generate(r, seed, Set.of());
                for (String p : g.payloads()) {
                    if (!wanted.contains(p)) continue;
                    rolled.add(p);
                    Set<String> tags = pool.require(AxisType.DELIVERY, g.delivery()).provides();
                    assertFalse(tags.contains("toggle") || tags.contains("channel"), p + " on " + g.delivery());
                }
            }
        }
        assertTrue(rolled.containsAll(wanted), "never rolled: " + wanted.stream().filter(w -> !rolled.contains(w)).toList());
    }
}
