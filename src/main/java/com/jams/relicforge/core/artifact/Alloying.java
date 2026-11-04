package com.jams.relicforge.core.artifact;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Alloying (rf490, Jams's answers 2A..11B): a clutch of two or three different materials in the Hearth makes one piece.
 * <ul>
 *   <li>The material with the most units is the <b>base metal</b>: it needs at least {@link #BASE_MIN} units and strictly the
 *       most. It decides the numbers, the rank (minors never raise it, so the Lattice ruling holds), the kinds on offer,
 *       the set and the repair item.</li>
 *   <li>Every material lends its leanings, by share with a floor ({@link #weights}); a mix spreads a slightly bigger
 *       budget over more, smaller lines.</li>
 *   <li>Properties: a piece of one material carries its material's, a named alloy its own, a plain mix none.</li>
 *   <li>At the furnace each material melts in its own band, lowest melting point first ({@link #meltOrder}); a minor
 *       melted under {@link #INCLUSION} goes in as inclusions (half its weight) and spoils a named alloy.</li>
 * </ul>
 * Pure, shared by the Hearth, the forging, the Vellum and the tests.
 */
public final class Alloying {
    private Alloying() {}

    /** At most this many units go into an alloy. */
    public static final int MAX_UNITS = 8;
    /** At most this many different materials. */
    public static final int MAX_MATERIALS = 3;
    /** The base metal needs at least this many units (as a pure piece does: no cheaper way to a Fabled piece). */
    public static final int BASE_MIN = 3;
    /** A minor melted worse than this goes in as inclusions. */
    public static final double INCLUSION = 0.4;
    /** A mix's leaning budget grows by this much per minor material. */
    public static final double BREADTH = 0.1;

    /** Why a clutch can't be an alloy. */
    public enum Problem { NONE, TOO_MANY_MATERIALS, TOO_MANY_UNITS, NO_BASE, BASE_TIE }

    /** A clutch, in the order the materials were found: material id to units. */
    public static Problem check(Map<String, Integer> clutch) {
        if (clutch.size() > MAX_MATERIALS) return Problem.TOO_MANY_MATERIALS;
        int total = 0, top = 0, second = 0;
        for (int n : clutch.values()) {
            total += n;
            if (n > top) {
                second = top;
                top = n;
            } else if (n > second) {
                second = n;
            }
        }
        if (clutch.size() > 1 && total > MAX_UNITS) return Problem.TOO_MANY_UNITS;
        if (top < BASE_MIN) return Problem.NO_BASE;
        if (top == second) return Problem.BASE_TIE;
        return Problem.NONE;
    }

    /** The base metal's id: the one with the most units. */
    public static String base(Map<String, Integer> clutch) {
        String best = "";
        int n = -1;
        for (Map.Entry<String, Integer> e : clutch.entrySet()) {
            if (e.getValue() > n) {
                n = e.getValue();
                best = e.getKey();
            }
        }
        return best;
    }

    /** Each material's share of the clutch, same order. */
    public static Map<String, Double> shares(Map<String, Integer> clutch) {
        int total = 0;
        for (int n : clutch.values()) total += n;
        Map<String, Double> out = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : clutch.entrySet()) out.put(e.getKey(), round(e.getValue() / (double) Math.max(1, total)));
        return out;
    }

    /**
     * How strongly each material's leanings come in, base metal first, then the parts in order. A pure piece is 1. In a
     * mix each material weighs 0.4 + 0.6 x its share against the base's (inclusions half that), and the weights share
     * a budget of 1 + {@link #BREADTH} per minor.
     */
    public static List<Double> weights(ArtifactGenome.Alloy alloy) {
        if (alloy.isEmpty()) return List.of(1.0);
        double base = Math.max(1e-6, alloy.baseShare());
        List<Double> raw = new ArrayList<>();
        raw.add(1.0);
        for (ArtifactGenome.Part p : alloy.parts()) {
            double w = 0.4 + 0.6 * Math.min(1, p.share() / base);
            raw.add(p.inclusion() ? w / 2 : w);
        }
        double sum = 0;
        for (double w : raw) sum += w;
        double budget = 1 + BREADTH * alloy.parts().size();
        List<Double> out = new ArrayList<>();
        for (double w : raw) out.add(Math.round(w / sum * budget * 1000) / 1000.0);
        return out;
    }

    /** A material's melting point, 0..1: its "melt" number, or one from its mining tier. */
    public static double meltPoint(ArtifactMaterial m) {
        return m.number("melt", Math.min(1, 0.2 + 0.12 * m.tier()));
    }

    /** The clutch's materials in the order they melt, lowest first (then by id). */
    public static List<ArtifactMaterial> meltOrder(List<ArtifactMaterial> materials) {
        List<ArtifactMaterial> out = new ArrayList<>(materials);
        out.sort(Comparator.comparingDouble(Alloying::meltPoint).thenComparing(ArtifactMaterial::id));
        return out;
    }

    /**
     * The finished alloy: each minor's share, element and leaning rolls (from its own stream), how it melted, and the
     * named alloy the mix made if every minor melted clean.
     *
     * @param clutch  material id to units (the base metal's included)
     * @param melts   material id to how well it melted (missing: clean)
     * @param element the piece's element, which an elemental minor takes when it can
     */
    public static ArtifactGenome.Alloy alloy(ArtifactPool pool, long seed, Map<String, Integer> clutch, Map<String, Double> melts,
                                             String element) {
        if (clutch.size() < 2) return ArtifactGenome.Alloy.NONE;
        String base = base(clutch);
        Map<String, Double> shares = shares(clutch);
        List<ArtifactGenome.Part> parts = new ArrayList<>();
        List<ArtifactMaterial> all = new ArrayList<>();
        List<Double> allShares = new ArrayList<>();
        boolean clean = true;
        SeededRandom root = new SeededRandom(seed).fork("alloy");
        for (Map.Entry<String, Double> e : shares.entrySet()) {
            ArtifactMaterial m = pool.material(e.getKey()).orElse(null);
            if (m == null) continue;
            all.add(m);
            allShares.add(e.getValue());
            if (e.getKey().equals(base)) continue;
            SeededRandom r = root.fork(m.id());
            String el = "";
            if (m.elemental()) {
                List<String> options = m.elements().contains("*") ? com.jams.relicforge.core.element.ElementBook.all() : m.elements();
                el = options.contains(element) ? element : r.pick(options);
            }
            List<Double> rolls = new ArrayList<>();
            for (int i = 0; i < m.leanings().size(); i++) rolls.add(Math.round(r.nextDouble() * 1000) / 1000.0);
            double melt = round(Math.max(0, Math.min(1, melts.getOrDefault(m.id(), 1.0))));
            ArtifactGenome.Part part = new ArtifactGenome.Part(m.id(), e.getValue(), el, rolls, melt);
            if (part.inclusion()) clean = false;
            parts.add(part);
        }
        ArtifactAlloy named = clean ? ArtifactAlloy.find(pool.alloys(), all, allShares) : null;
        return new ArtifactGenome.Alloy(named == null ? "" : named.id(), parts);
    }

    /** The named alloy a clutch at these shares would make if it melted clean, or null. */
    public static ArtifactAlloy named(ArtifactPool pool, Map<String, Integer> clutch) {
        if (clutch.size() < 2) return null;
        List<ArtifactMaterial> all = new ArrayList<>();
        List<Double> shares = new ArrayList<>();
        for (Map.Entry<String, Double> e : shares(clutch).entrySet()) {
            ArtifactMaterial m = pool.material(e.getKey()).orElse(null);
            if (m == null) return null;
            all.add(m);
            shares.add(e.getValue());
        }
        return ArtifactAlloy.find(pool.alloys(), all, shares);
    }

    /** {@link #hint}: no named alloy in these materials. */
    public static final int HINT_NONE = 0;
    /** {@link #hint}: the right materials for a named alloy, in the wrong shares. */
    public static final int HINT_NEAR = 1;
    /** {@link #hint}: shares in band, a named alloy if it melts clean. */
    public static final int HINT_NAMED = 2;

    /**
     * The Hearth's wordless alloy tell (audit 2026-10-25 finding 12): whether a loaded clutch makes a named alloy, is a
     * near miss (the materials of one, the shares off), or neither. It never says which alloy.
     */
    public static int hint(ArtifactPool pool, Map<String, Integer> clutch) {
        if (clutch.size() < 2 || check(clutch) != Problem.NONE) return HINT_NONE;
        if (named(pool, clutch) != null) return HINT_NAMED;
        List<ArtifactMaterial> all = new ArrayList<>();
        for (String id : clutch.keySet()) {
            ArtifactMaterial m = pool.material(id).orElse(null);
            if (m == null) return HINT_NONE;
            all.add(m);
        }
        for (ArtifactAlloy a : pool.alloys()) if (a.suits(all)) return HINT_NEAR;
        return HINT_NONE;
    }

    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
