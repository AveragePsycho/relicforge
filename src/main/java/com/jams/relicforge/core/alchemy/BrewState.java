package com.jams.relicforge.core.alchemy;

import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.workshop.WorkshopTier;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Where a brew stands (rf106): what went in, and every stage's score so far. The crucible item the Athanor hands
 * out carries one (the item layer writes it to NBT field by field). Scores are 0..1.
 */
public final class BrewState {
    public long seed;
    public Rarity rarity = Rarity.COMMON;
    public WorkshopTier tier = WorkshopTier.CRUDE;
    public Base base = Base.WATER;
    /** Elements, leading one first: the altar's rings. */
    public List<String> elements = new ArrayList<>();
    /** Aspect weights from the reagents. */
    public Map<String, Double> weights = new LinkedHashMap<>();
    /** Ids of the reagents in the order they bloom in the crucible, with their fineness and bloom. */
    public List<String> reagents = new ArrayList<>();
    public List<Double> fineness = new ArrayList<>();
    public List<Double> blooms = new ArrayList<>();
    public double rawToxicity;
    public double volatility;
    public int flasks = 1;
    public final Map<AlchemyStage, Double> scores = new EnumMap<>(AlchemyStage.class);
    /** The mortar scorched something (ground past its band): the brew carries a drawback. */
    public boolean scorched;
    public Form form = Form.DRAUGHT;
    public String sealWhen = "", sealHow = "";
    /** The player skipped the minigames (accessibility): a fixed Plain result. */
    public boolean skipped;
    /** The stage whose game is open on this brew, or null: leaving the game counts, as at the forge (rf487). */
    public AlchemyStage open;
    /** Stages played again by spending a Phoenix Cinder (rf487): once each, and a retried brew never rises into Fabled. */
    public final java.util.Set<AlchemyStage> retried = java.util.EnumSet.noneOf(AlchemyStage.class);

    public static BrewState of(BrewPlan plan, WorkshopTier tier, long seed) {
        BrewState s = new BrewState();
        s.seed = seed;
        s.rarity = plan.rarity();
        s.tier = tier;
        s.base = plan.base();
        s.elements = new ArrayList<>(plan.elements());
        s.weights = new LinkedHashMap<>(plan.weights());
        for (Reagent r : plan.steepOrder()) {
            s.reagents.add(r.id());
            s.fineness.add(r.fineness());
            s.blooms.add(r.bloom());
        }
        s.rawToxicity = plan.rawToxicity();
        s.volatility = plan.volatility();
        s.flasks = Math.max(1, plan.flasks());
        return s;
    }

    public boolean done(AlchemyStage s) {
        return scores.containsKey(s);
    }

    public double score(AlchemyStage s) {
        return scores.getOrDefault(s, 0.0);
    }

    /** The next stage to run, or null once sealed. */
    public AlchemyStage next() {
        AlchemyStage s = AlchemyStage.GRIND;
        while (s != null && done(s)) s = s.next(elements.size());
        return s;
    }

    public boolean finished() {
        return next() == null;
    }
}
