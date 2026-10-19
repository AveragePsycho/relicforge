package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.effect.AfflictionState;
import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.core.effect.SecondaryKind;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class EffectProfileTest {
    private final AxisPool pool = DefaultAxisPool.create();
    private final RelicGenerator generator = new RelicGenerator(pool);

    @Test
    void cascadeTriplesPerStackPastThreshold() {
        assertEquals(1.0, AfflictionState.cascadeMultiplier(4, 5), 1e-9);
        assertEquals(1.0, AfflictionState.cascadeMultiplier(5, 5), 1e-9);
        assertEquals(3.0, AfflictionState.cascadeMultiplier(6, 5), 1e-9);
        assertEquals(9.0, AfflictionState.cascadeMultiplier(7, 5), 1e-9);
    }

    @Test
    void stacksCapReportThresholdAndExpire() {
        AfflictionState s = new AfflictionState();
        for (int i = 0; i < 4; i++) assertFalse(s.add(1, 5, 5, 100));
        assertTrue(s.add(1, 5, 5, 100));      // the fifth stack crosses the threshold
        assertFalse(s.add(1, 5, 5, 100));     // capped, no second crossing
        assertEquals(5, s.stacks());
        for (int i = 0; i < 100; i++) s.tick();
        assertTrue(s.expired());
    }

    @Test
    void continuousExposureAddsAStackEveryThreeSeconds() {
        AfflictionState s = new AfflictionState();
        int earned = 0;
        for (int t = 0; t < 12; t++) earned += s.expose(5, 60);   // twelve 5-tick beam pulses = 60 ticks
        assertEquals(1, earned);
        s.expose(55, 60);
        s.resetExposure();                                        // exposure broken: progress lost
        assertEquals(0, s.expose(5, 60));
    }

    @Test
    void payoffOnlyWithMotifAndBiasedByElement() {
        RelicGenome plain = relic(List.of("stacking_affliction"), List.of(), "water", 1);
        assertFalse(EffectProfile.of(plain, pool).hasPayoff());
        assertTrue(EffectProfile.of(plain, pool).stacking());

        Map<String, Integer> iceCounts = new java.util.HashMap<>();
        for (long s = 0; s < 2000; s++) {
            String p = EffectProfile.of(relic(List.of("stacking_affliction"), List.of("stack_threshold_payoff"), "ice", s), pool).payoff();
            iceCounts.merge(p, 1, Integer::sum);
        }
        assertTrue(iceCounts.get("prison") > iceCounts.get("cascade") * 2, iceCounts.toString());
    }

    @Test
    void onlyACascadeStacksPastItsThreshold() {
        Set<String> seen = new java.util.HashSet<>();
        for (String element : List.of("water", "fire", "ice", "earth")) {
            for (long s = 0; s < 100; s++) {
                EffectProfile fx = EffectProfile.of(relic(List.of("stacking_affliction"), List.of("stack_threshold_payoff"), element, s), pool);
                seen.add(fx.payoff());
                boolean cascade = fx.payoff().equals("cascade");
                assertEquals(cascade, fx.cascades(), fx.payoff());
                assertEquals(cascade, fx.maxStacks() > fx.threshold(), fx.payoff());
            }
        }
        assertTrue(seen.contains("cascade") && seen.size() > 1, seen.toString());
    }

    @Test
    void secondaryDetonateNeedsStacks() {
        for (long s = 0; s < 200; s++) {
            EffectProfile p = EffectProfile.of(relic(List.of("burst_damage"), List.of("secondary_activation"), "fire", s), pool);
            assertEquals(SecondaryKind.CONVERT, p.secondary());
        }
    }

    @Test
    void rainAndFlasksLeaveLingeringZones() {
        RelicGenome rain = new RelicGenome(1, Rarity.FABLED, 1, 1.0, "rain_zone", List.of("burst_damage"), List.of(),
                List.of(), List.of("corrosive"), List.of(), List.of(), "Test");
        EffectProfile p = EffectProfile.of(rain, pool);
        assertTrue(p.lingeringZone());
        assertTrue(p.zoneTicks() >= 20 * 10);
        assertFalse(EffectProfile.of(relic(List.of("burst_damage"), List.of(), "fire", 1), pool).lingeringZone());
    }

    @Test
    void everyGeneratedRelicHasAProfile() {
        for (Rarity r : Rarity.values()) {
            for (long s = 0; s < 500; s++) {
                EffectProfile p = EffectProfile.of(generator.generate(r, Seeds.mix(s), Set.of()), pool);
                assertTrue(p.spikeCount() >= 1 && p.spikeCount() <= 10);
                assertTrue(p.maxStacks() >= p.threshold());
            }
        }
    }

    private RelicGenome relic(List<String> payloads, List<String> motifs, String element, long seed) {
        return new RelicGenome(seed, Rarity.RARE, 1, 1.0, "bolt", payloads, motifs, List.of(), List.of(element),
                List.of(), List.of(), "Test");
    }
}
