package com.jams.relicforge.core;

import com.jams.relicforge.core.axis.DefaultAxisPool;
import com.jams.relicforge.core.fusion.ForgeEvaluator;
import com.jams.relicforge.core.fusion.ForgeHint;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ForgeHintTest {
    private final ForgeEvaluator evaluator = new ForgeEvaluator(DefaultAxisPool.synergies());

    private static RelicGenome relic(Rarity r, long seed, String element) {
        return new RelicGenome(seed, r, 1, 1.0, "bolt", List.of("burst_damage"), List.of(), List.of(),
                List.of(element), List.of(), List.of(), "Test");
    }

    @Test
    void bandsWalkUpAsInfusionRises() {
        List<RelicGenome> inputs = List.of(relic(Rarity.UNCOMMON, 1, "water"), relic(Rarity.UNCOMMON, 2, "ice"));
        double target = evaluator.targetMana(inputs);
        assertEquals(ForgeHint.FAR_UNDER, ForgeHint.of(evaluator.evaluate(inputs, 0)));
        assertEquals(ForgeHint.READY, ForgeHint.of(evaluator.evaluate(inputs, target)));
        assertEquals(ForgeHint.FAR_OVER, ForgeHint.of(evaluator.evaluate(inputs, target * 3)));

        // Walking infusion upward never skips READY: the sweet spot is always reachable at the slowest flow.
        double step = ForgeHint.flowPerSecond(0) / 20.0;
        boolean sawReady = false;
        ForgeHint prev = ForgeHint.FAR_UNDER;
        for (double m = 0; m < target * 2; m += step) {
            ForgeHint h = ForgeHint.of(evaluator.evaluate(inputs, m));
            assertTrue(h.ordinal() >= prev.ordinal(), "hints never go backwards as infusion rises");
            sawReady |= h == ForgeHint.READY;
            prev = h;
        }
        assertTrue(sawReady);
    }

    @Test
    void structuralProblemsCantBeInfused() {
        List<RelicGenome> fireIce = List.of(relic(Rarity.COMMON, 1, "fire"), relic(Rarity.COMMON, 2, "ice"));
        assertFalse(ForgeHint.of(evaluator.evaluate(fireIce, 0)).infusable);
    }

    @Test
    void dialSpansTrickleToFlood() {
        assertTrue(ForgeHint.flowPerSecond(0) > 0);
        assertEquals(ForgeHint.flowPerSecond(0), ForgeHint.flowPerSecond(-5), 1e-9);
        double last = 0;
        for (int dial = 0; dial <= ForgeHint.DIAL_MAX; dial++) {
            assertTrue(ForgeHint.flowPerSecond(dial) > last, "dial " + dial);
            last = ForgeHint.flowPerSecond(dial);
        }
    }

    @Test
    void tightestWindowStillWiderThanOneFastTick() {
        // A Mythic-bound forge has the narrowest window; even at full flood one tick shouldn't jump it.
        List<RelicGenome> inputs = List.of(relic(Rarity.FABLED, 1, "water"), relic(Rarity.FABLED, 2, "ice"),
                relic(Rarity.FABLED, 3, "lightning"), relic(Rarity.FABLED, 4, "blood"), relic(Rarity.FABLED, 5, "water"));
        double target = evaluator.targetMana(inputs);
        double windowWidth = 2 * target * evaluator.tolerance(inputs);
        assertTrue(windowWidth > ForgeHint.flowPerSecond(ForgeHint.DIAL_MAX) / 20.0 * 4,
                "window " + windowWidth + " should span several full-flow ticks");
    }
}
