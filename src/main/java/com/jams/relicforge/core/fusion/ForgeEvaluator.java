package com.jams.relicforge.core.fusion;

import com.jams.relicforge.core.axis.SynergyTable;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Decides whether a forging attempt succeeds, and produces the live reading the forge station
 * shows while the player turns the dial. The station's feedback and the final result both come
 * from {@link #evaluate}, so what the player sees can never disagree with what happens.
 */
public final class ForgeEvaluator {
    /** Mana each input rarity asks for at level 1. */
    private static final double[] RARITY_MANA = {10, 20, 40, 80, 160};
    /** Tier spread at which inputs refuse to bind (e.g. Common with Fabled). */
    public static final int MAX_TIER_SPREAD = 2;

    private final SynergyTable synergies;

    public ForgeEvaluator(SynergyTable synergies) {
        this.synergies = synergies;
    }

    /**
     * @param outcome        what would happen if the player committed now
     * @param targetMana     centre of the sweet spot
     * @param tolerance      half-width of the sweet spot as a fraction of target (0.1 = within 10%)
     * @param deviation      (dial - target) / (target * tolerance): 0 is perfect, beyond +/-1 fails
     * @param synergy        summed positive element pair scores across all inputs
     * @param conflict       summed negative element pair scores across all inputs
     * @param resultRarity   rank the forged relic would have
     */
    public record Report(ForgeOutcome outcome, double targetMana, double tolerance, double deviation,
                         int synergy, int conflict, Rarity resultRarity) {}

    public double targetMana(List<RelicGenome> inputs) {
        double total = 0;
        for (RelicGenome g : inputs) {
            total += RARITY_MANA[g.rarity().ordinal()] * (1 + 0.15 * (g.level() - 1));
        }
        Rarity top = Rarity.COMMON;
        for (RelicGenome g : inputs) if (g.rarity().atLeast(top)) top = g.rarity();
        if (Fusion.resultRarity(inputs) != top) total *= 1.5; // promotion costs extra
        return total;
    }

    /** Sweet spot narrows with more inputs and higher result rarity. Never below 5%. */
    public double tolerance(List<RelicGenome> inputs) {
        Rarity result = Fusion.resultRarity(inputs);
        double t = (0.25 - 0.03 * (inputs.size() - 2)) * (1 - 0.12 * result.ordinal());
        return Math.max(0.05, t);
    }

    public static int requiredSynergy(Rarity result) {
        return switch (result) {
            case FABLED -> 2;
            case MYTHIC -> 4;
            default -> 0;
        };
    }

    public Report evaluate(List<RelicGenome> inputs, double dialMana) {
        Rarity result = Fusion.resultRarity(inputs);
        double target = targetMana(inputs);
        double tol = tolerance(inputs);
        double deviation = (dialMana - target) / (target * tol);

        Set<String> elementSet = new LinkedHashSet<>();
        int minTier = Integer.MAX_VALUE, maxTier = Integer.MIN_VALUE;
        for (RelicGenome g : inputs) {
            elementSet.addAll(g.elements());
            minTier = Math.min(minTier, g.rarity().ordinal());
            maxTier = Math.max(maxTier, g.rarity().ordinal());
        }
        List<String> elements = new ArrayList<>(elementSet);
        int synergy = synergies.synergy(elements);
        int conflict = synergies.conflict(elements);

        ForgeOutcome outcome;
        if (maxTier - minTier > MAX_TIER_SPREAD) outcome = ForgeOutcome.DESTABILIZED;
        else if (conflict > synergy) outcome = ForgeOutcome.UNSTABLE;
        else if (synergy < requiredSynergy(result)) outcome = ForgeOutcome.PARTIAL_FORMATION;
        else if (deviation > 1) outcome = ForgeOutcome.OVER_INFUSED;
        else if (deviation < -1) outcome = ForgeOutcome.UNDER_INFUSED;
        else outcome = ForgeOutcome.SUCCESS;

        return new Report(outcome, target, tol, deviation, synergy, conflict, result);
    }
}
