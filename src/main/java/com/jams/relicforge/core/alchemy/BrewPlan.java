package com.jams.relicforge.core.alchemy;

import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.workshop.WorkshopTier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What the Athanor's contents would brew (rf106), worked out the same way on both sides so its panel can
 * preview it before anything is spent:
 * <ul>
 *   <li>one base (water, honey or spirit) and at least one reagent that lends an effect;</li>
 *   <li>at most {@link #PER_STACK} of each stack count (the rest stays in the slot);</li>
 *   <li>the brew's rank is its highest reagent's (an essence's shard rank), Common with none; the lab's tier
 *       must make it;</li>
 *   <li>its elements, heaviest first, up to the rank's element slots; two or more call for the Resonance Altar;</li>
 *   <li>glass bottles set how many flasks it fills, up to {@link #maxFlasks}.</li>
 * </ul>
 */
public record BrewPlan(Problem problem, Rarity rarity, Base base, List<String> elements, Map<String, Double> weights,
                       double rawToxicity, double volatility, int flasks, List<Use> uses) {

    /** Most of one stack a brew takes. */
    public static final int PER_STACK = 4;
    /** Most flasks one brew fills, by lab tier. */
    public static final int[] MAX_FLASKS = {3, 4, 6};

    public enum Problem {
        NONE, EMPTY, NO_BASE, TWO_BASES, NO_ASPECTS, NO_BOTTLES, UNKNOWN_ITEM, TIER;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Problem byIndex(int i) {
            return i >= 0 && i < values().length ? values()[i] : NONE;
        }
    }

    /** One slot's reagent and how much of it the brew takes. */
    public record Use(Reagent reagent, int count) {}

    /** A slot's contents: a reagent (or null for an item that isn't one) and its count. */
    public record Input(Reagent reagent, int count) {}

    public boolean ok() {
        return problem == Problem.NONE;
    }

    /** Needs the Resonance Altar (two or more elements). */
    public boolean resonant() {
        return elements.size() >= 2;
    }

    public double weight(String aspect) {
        return weights.getOrDefault(aspect, 0.0);
    }

    public static int maxFlasks(WorkshopTier tier) {
        return MAX_FLASKS[tier.ordinal()];
    }

    private static BrewPlan bad(Problem p) {
        return new BrewPlan(p, Rarity.COMMON, Base.WATER, List.of(), Map.of(), 0, 0, 0, List.of());
    }

    /**
     * @param inputs  the slots (empty ones left out); a null reagent is an item that is no reagent
     * @param bottles glass bottles offered
     * @param tier    the lab's tier
     */
    public static BrewPlan of(List<Input> inputs, int bottles, WorkshopTier tier) {
        if (inputs.isEmpty()) return bad(Problem.EMPTY);
        Base base = null;
        List<Use> uses = new ArrayList<>();
        for (Input in : inputs) {
            if (in.count() <= 0) continue;
            if (in.reagent() == null) return bad(Problem.UNKNOWN_ITEM);
            if (in.reagent().isBase()) {
                if (base != null) return bad(Problem.TWO_BASES);
                base = in.reagent().base();
                uses.add(new Use(in.reagent(), 1));
                continue;
            }
            uses.add(new Use(in.reagent(), Math.min(PER_STACK, in.count())));
        }
        if (uses.isEmpty()) return bad(Problem.EMPTY);

        Map<String, Double> weights = new LinkedHashMap<>();
        Map<String, Double> elementWeight = new LinkedHashMap<>();
        Rarity rarity = Rarity.COMMON;
        double tox = 0, vol = 0;
        int items = 0;
        for (Use u : uses) {
            Reagent r = u.reagent();
            if (r.isBase()) continue;
            for (Map.Entry<String, Double> a : r.aspects().entrySet()) weights.merge(a.getKey(), a.getValue() * u.count(), Double::sum);
            if (!r.element().isEmpty()) elementWeight.merge(r.element(), (double) u.count(), Double::sum);
            if (r.rarity() != null && r.rarity().atLeast(rarity)) rarity = r.rarity();
            tox += r.toxicity() * u.count();
            vol += r.volatility() * u.count();
            items += u.count();
        }
        List<String> elements = new ArrayList<>(elementWeight.keySet());
        elements.sort(Comparator.comparingDouble((String e) -> -elementWeight.get(e)));
        if (elements.size() > rarity.elementSlots) elements = new ArrayList<>(elements.subList(0, rarity.elementSlots));

        Problem problem = Problem.NONE;
        boolean anyEffect = weights.keySet().stream().anyMatch(a -> Aspects.kind(a) != Aspects.Kind.SPECIAL
                && weights.get(a) >= Brewing.MIN_WEIGHT);
        if (base == null) problem = Problem.NO_BASE;
        else if (!anyEffect) problem = Problem.NO_ASPECTS;
        else if (bottles <= 0) problem = Problem.NO_BOTTLES;
        else if (!tier.makes(rarity)) problem = Problem.TIER;
        Base b = base == null ? Base.WATER : base;
        double volatility = Math.min(1, (items == 0 ? 0 : vol / items) + b.volatility + 0.1 * Math.max(0, elements.size() - 1));
        int flasks = Math.max(0, Math.min(bottles, maxFlasks(tier)));
        return new BrewPlan(problem, rarity, b, List.copyOf(elements), Map.copyOf(weights), tox, volatility, flasks, List.copyOf(uses));
    }

    /** The reagent the crucible blooms for, in the order they go in (by bloom hue). */
    public List<Reagent> steepOrder() {
        List<Reagent> out = new ArrayList<>();
        for (Use u : uses) if (!u.reagent().isBase()) out.add(u.reagent());
        out.sort(Comparator.comparingDouble(Reagent::bloom).thenComparing(Reagent::id));
        return out;
    }
}
