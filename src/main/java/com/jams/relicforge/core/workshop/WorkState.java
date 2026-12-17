package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Where a forging stands: what it is, what it will be, and every stage's score so far. The
 * workpiece item carries one (the item layer writes it to NBT field by field). Scores are 0..1.
 */
public final class WorkState {
    public JobKind kind = JobKind.ARTIFACT;
    /** The rarity the inputs make, before the outcome promotes or demotes it. */
    public Rarity rarity = Rarity.COMMON;
    /**
     * rf516: the rank the work settles at if a fusion's promotion doesn't hold (its top input's rank); null when the
     * inputs promote nothing ({@link #floor()}).
     */
    public Rarity floor;
    /**
     * rf516: the forging rules the work started under. Works begun before rf516 read as 0 and finish under the old
     * rules (no rank bar, no twists, the tier's windows); new works start at {@link #RULES}.
     */
    public int rules = RULES;
    public static final int RULES = 1;
    /**
     * rf750 (forging rework): an artifact cast at the Casting Forge. It runs {@link Stage#CAST_ORDER}, its rarity comes
     * from the Soul Font's sacrifice ({@link SoulRules}), never from its material, and a Perfect forging promotes nothing.
     */
    public static final int CAST_RULES = 2;
    /**
     * Relic forging rework: a relic cast at the Casting Forge from shards or relics poured into a matrix. It runs
     * {@link Stage#RELIC_ORDER}; a fusion's rank came from its bloom roll ({@code core.fusion.FusionOdds}), a Perfect
     * forging promotes no fusion, and the kiln's level ({@link #cap}) caps it, not the old tiers.
     */
    public static final int RELIC_CAST_RULES = 3;
    /** Relic forging rework: the highest rank the kiln that cast the work makes ({@link StationLevel#relicCap}); null for none. */
    public Rarity cap;
    /** Relic forging rework: the rank a relic cast reached for (its fusion's ceiling), which sets its twists; null for its rank. */
    public Rarity reach;
    /** Relic forging rework (R4 A): the seed of a fusion's keystone, the first relic dragged into the kiln; 0 for none. */
    public long keystone;
    /** Relic forging rework (R17 A): whether a fusion's relics were kindred, so its promotion keeps what they share. */
    public boolean kindred;
    /**
     * Workshop guidance T4 (Jams 2026-12-17): a cast piece's route ends after the quench and its finishing pass; the Soul
     * Font and the Inlay Bench are a second loop a finished piece comes back for. True once it has come back.
     */
    public boolean loop;
    /** The XP its first finish already paid, so the second only pays what the loop added. */
    public long paid;
    /** Relic forging rework step 2 (R9 A): the part recut at the Jeweller's Bench ({@link Recut#mark}), or "". */
    public String recut = "";
    /** rf750: the pour's integrity, 0..1 (how evenly the mold filled: cold shuts and spills cost it). */
    public double integrity = 1;
    /** rf750: cracks left by striking the work too cold at the anvil, or a cold shut in the pour: flaws on the piece. */
    public int cracks;
    /** rf750: the rarity of the item sacrificed at the Soul Font (its ceiling, before the quality step), or null for none. */
    public Rarity soul;
    /** rf750: the sacrifice's affix this work carries on (the font's echo, at {@link SoulRules#ECHO} of its rolls), or "". */
    public String echo = "";
    public String echoElement = "";
    /** rf753 (forging rework step 3): the fittings joined at the Fitter's Bench, one per slot at most. */
    public final List<Fitting> fittings = new ArrayList<>();
    public List<Double> echoRolls = new ArrayList<>();
    public long seed;
    /** The work's elements, leading one first: these are the altar's rings and the essence's element. */
    public List<String> elements = new ArrayList<>();
    /** The workshop tier the work was started at; it can't be made rarer than this allows. */
    public WorkshopTier tier = WorkshopTier.CRUDE;
    public final Map<Stage, Double> scores = new EnumMap<>(Stage.class);

    /** The anvil's pattern: an artifact kind id, or the delivery family a relic leans to ("" for none). */
    public String lean = "";
    /** The artifact base a blueprint chose at the anvil ("" for one left to chance, {@link Blueprints}). */
    public String base = "";
    /** Per inscribed slot: the chosen affix id (artifacts) or relic variant number as text ("0" for the plain one). */
    public List<String> picks = new ArrayList<>();
    /** Per inscribed slot, the trace's precision. */
    public List<Double> strengths = new ArrayList<>();
    /** Per inscribed slot, how its neighbours on the binding ring move its rolls (rf191, {@link Weave}). */
    public List<Double> weaves = new ArrayList<>();
    /** Per inscribed slot, runes that over-inscribed it (rf191, {@link RuneScript}). */
    public List<Integer> overs = new ArrayList<>();
    /** Runes broken at the Inscription Table: each one a flaw on Fabled and Mythic work (rf191). */
    public int broken;
    public Medium medium = Medium.WATER;
    public double hardness, brittleness;
    /** Synergy pairs lined up at the altar. */
    public int synergies;
    public int reheats;
    /** The player skipped the minigames (accessibility): a fixed Plain result. */
    public boolean skipped;
    /**
     * The stage whose minigame is open on this work, or null. Set when a station opens it and cleared when its result
     * comes back: still set at the next station use means the player walked away from it, which counts (rf486).
     */
    public Stage open;
    /**
     * An alloy's clutch (rf490): material id to units, the base metal first; empty for one material. The furnace melts
     * each in its own band ({@link HeatGame#alloy}).
     */
    public final Map<String, Integer> clutch = new java.util.LinkedHashMap<>();
    /** An alloy's melts: material id to how well it melted at the furnace, 0..1 (rf490). */
    public final Map<String, Double> melts = new java.util.LinkedHashMap<>();

    public boolean alloy() {
        return clutch.size() > 1;
    }

    /** Stages played again by spending a Phoenix Cinder (rf486): once each, and a retried work never rises into Fabled. */
    public final java.util.Set<Stage> retried = java.util.EnumSet.noneOf(Stage.class);

    /** The rank a promotion that doesn't hold settles back to: {@link #floor}, or the work's rank when nothing promotes. */
    public Rarity floor() {
        return floor == null || floor.ordinal() > rarity.ordinal() ? rarity : floor;
    }

    /** rf516: whether this is a relic work forged under the harder Fabled and Mythic rules. */
    public boolean harder() {
        return rules >= 1 && kind.relic() && rarity.atLeast(Rarity.FABLED);
    }

    /** rf516: the twist the work meets at {@code stage} (none for old works, artifacts and anything below Fabled). */
    public Twist twist(Stage stage) {
        if (relicCast()) {
            Rarity r = reach == null ? rarity : reach;
            return r.atLeast(Rarity.FABLED) ? Twist.rollRelicCast(seed, r, elements.size()).getOrDefault(stage, Twist.NONE) : Twist.NONE;
        }
        return harder() ? Twist.at(seed, rarity, elements.size(), stage) : Twist.NONE;
    }

    /** Relic forging rework: whether this is a relic cast at the Casting Forge, running {@link Stage#RELIC_ORDER}. */
    public boolean relicCast() {
        return rules >= RELIC_CAST_RULES && kind.relic();
    }

    /** Relic forging rework (R13 A): a sundry cast in a sundry matrix, running {@link Stage#SUNDRY_ORDER}. */
    public boolean sundryCast() {
        return rules >= RELIC_CAST_RULES && kind == JobKind.SUNDRY;
    }

    public boolean done(Stage s) {
        return scores.containsKey(s);
    }

    /** rf750 step 2: the finishing pass this cast work's kind gets, or null for none. */
    public Finish finish() {
        return Finish.of(com.jams.relicforge.core.artifact.ArtifactKind.byId(lean));
    }

    /** rf753: fits {@code f} in its slot (replacing what was there); returns the fitting it replaced, or null. */
    public Fitting fit(Fitting f) {
        Fitting old = null;
        for (int i = 0; i < fittings.size(); i++) {
            if (fittings.get(i).slot() == f.slot()) {
                old = fittings.set(i, f);
                return old;
            }
        }
        fittings.add(f);
        return null;
    }

    /** rf750: whether this work was cast at the Casting Forge and runs the new order. */
    public boolean cast() {
        return rules >= CAST_RULES && kind == JobKind.ARTIFACT;
    }

    /** The next stage to run, or null once quenched (a cast work: once inscribed). */
    public Stage next() {
        if (cast()) {
            for (Stage c : Stage.CAST_ORDER) {
                if (c == Stage.FINISH && finish() == null) continue;
                if (!loop && looped(c)) continue;
                if (!done(c)) return c;
            }
            return null;
        }
        if (sundryCast()) {
            for (Stage c : Stage.SUNDRY_ORDER) if (!done(c)) return c;
            return null;
        }
        if (relicCast()) {
            for (Stage c : Stage.RELIC_ORDER) if (!done(c) && !(c == Stage.RESONANCE && elements.size() < 2)) return c;
            return null;
        }
        Stage s = Stage.HEAT;
        while (s != null && done(s)) s = s.next(elements.size());
        return s;
    }

    /**
     * Workshop guidance (T3, the Traveller): every stage this work runs, in order, done or not. A cast work's finishing pass
     * shows only when its kind has one, a relic cast's attunement only with two or more elements.
     */
    public java.util.List<Stage> route() {
        java.util.List<Stage> out = new java.util.ArrayList<>();
        if (cast()) {
            for (Stage c : Stage.CAST_ORDER) if (!(c == Stage.FINISH && finish() == null) && (loop || !looped(c))) out.add(c);
        } else if (sundryCast()) {
            out.addAll(Stage.SUNDRY_ORDER);
        } else if (relicCast()) {
            for (Stage c : Stage.RELIC_ORDER) if (!(c == Stage.RESONANCE && elements.size() < 2)) out.add(c);
        } else {
            for (Stage s = Stage.HEAT; s != null; s = s.next(elements.size())) out.add(s);
        }
        return out;
    }

    /** T4: the stages of a cast piece's second loop (binding and runes), run only once it comes back. */
    public static boolean looped(Stage s) {
        return s == Stage.SOUL || s == Stage.INSCRIBE;
    }

    public boolean finished() {
        return next() == null;
    }

    public double score(Stage s) {
        return scores.getOrDefault(s, 0.0);
    }

    /** Average inscription strength, or 0.5 (neutral) with none. */
    public double strength() {
        if (strengths.isEmpty()) return 0.5;
        double sum = 0;
        for (double d : strengths) sum += d;
        return sum / strengths.size();
    }

    /** Reheating costs a twentieth of the purity each time. */
    public void reheat() {
        reheats++;
        if (done(Stage.HEAT)) scores.put(Stage.HEAT, score(Stage.HEAT) * 0.95);
        if (done(Stage.CAST)) scores.put(Stage.CAST, score(Stage.CAST) * 0.95);
    }
}
