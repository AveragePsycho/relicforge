package com.jams.relicforge.core.fusion;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Relic forging rework (Jams 2026-11-07, R15-R19 A): a fusion no longer promotes for sure when two relics share the top
 * rank. It rolls for it (the melt "blooms"), and the odds grow with how many relics go in and how alike they are, so
 * finding similar relics is the only sure way to a Fabled fusion that hangs together.
 *
 * <ul>
 *   <li><b>How many count</b> ({@link #weight}): every relic at the top rank counts one, one a rank below counts half
 *       (R19 A). With less than two the fusion can't promote at all: its ceiling is its top rank ({@link #ceiling}).</li>
 *   <li><b>How alike</b> ({@link #kinship}): the share of parts the inputs have in common, pair by pair, over delivery,
 *       elements, roles, payloads, motifs and form (R16 A); {@link Band#UNLIKE} under 25%, {@link Band#KINDRED} over 60%.</li>
 *   <li><b>The odds</b> ({@link #chance}): the table below, into Rare and lower; three quarters of it into Fabled
 *       (five kindred stay sure), half into Mythic (never sure).</li>
 * </ul>
 *
 * The roll comes from the fusion's own seed ({@link #blooms}), so the same relics always bloom the same way.
 */
public final class FusionOdds {
    private FusionOdds() {}

    public enum Band {
        UNLIKE, AKIN, KINDRED;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static final double AKIN = 0.25, KINDRED = 0.6;

    /** Promotion odds by counted relics (2 to 5) and band, into Rare and lower. */
    private static final double[][] TABLE = {
            {0.05, 0.15, 0.30},
            {0.10, 0.30, 0.60},
            {0.15, 0.45, 0.85},
            {0.20, 0.60, 1.00},
    };

    /** How many relics count towards a promotion: the top rank's count, plus half the count a rank below, rounded down. */
    public static int weight(List<Rarity> ranks) {
        Rarity top = Fusion.topRank(ranks);
        int at = 0, below = 0;
        for (Rarity r : ranks) {
            if (r == top) at++;
            else if (r.ordinal() == top.ordinal() - 1) below++;
        }
        return at + below / 2;
    }

    /** The rank a fusion reaches for: one above its top rank when two or more relics count, else its top rank. */
    public static Rarity ceiling(List<Rarity> ranks) {
        Rarity top = Fusion.topRank(ranks);
        return weight(ranks) >= 2 ? top.promoted() : top;
    }

    public static Rarity ceilingOf(List<RelicGenome> inputs) {
        return ceiling(ranks(inputs));
    }

    public static List<Rarity> ranks(List<RelicGenome> inputs) {
        List<Rarity> out = new ArrayList<>();
        for (RelicGenome g : inputs) out.add(g.rarity());
        return out;
    }

    /** The parts a relic is compared by: delivery, elements, roles, payloads, motifs and form, each as "axis:id". */
    public static Set<String> parts(RelicGenome g) {
        Set<String> out = new LinkedHashSet<>();
        if (g.hasDelivery()) out.add("delivery:" + g.delivery());
        if (g.hasForm()) out.add("form:" + g.form());
        for (String e : g.elements()) out.add("element:" + e);
        for (String r : g.roles()) out.add("role:" + r);
        for (String p : g.payloads()) out.add("payload:" + p);
        for (String m : g.activeMotifs()) out.add("motif:" + m);
        return out;
    }

    /** How alike two part sets are: shared parts over all parts (0 for two empty sets). */
    public static double alike(Set<String> a, Set<String> b) {
        Set<String> union = new LinkedHashSet<>(a);
        union.addAll(b);
        if (union.isEmpty()) return 0;
        int shared = 0;
        for (String s : a) if (b.contains(s)) shared++;
        return shared / (double) union.size();
    }

    /** The inputs' kinship: the average likeness over every pair, 0..1. */
    public static double kinship(List<Set<String>> parts) {
        double sum = 0;
        int pairs = 0;
        for (int i = 0; i < parts.size(); i++) {
            for (int j = i + 1; j < parts.size(); j++) {
                sum += alike(parts.get(i), parts.get(j));
                pairs++;
            }
        }
        return pairs == 0 ? 0 : sum / pairs;
    }

    public static double kinshipOf(List<RelicGenome> inputs) {
        List<Set<String>> parts = new ArrayList<>();
        for (RelicGenome g : inputs) parts.add(parts(g));
        return kinship(parts);
    }

    public static Band band(double kinship) {
        return kinship > KINDRED ? Band.KINDRED : kinship >= AKIN ? Band.AKIN : Band.UNLIKE;
    }

    /** The odds the fusion blooms into {@code into} with {@code counted} relics counting and their {@code band}. */
    public static double chance(int counted, Band band, Rarity into) {
        if (counted < 2) return 0;
        double base = TABLE[Math.min(5, counted) - 2][band.ordinal()];
        if (into == Rarity.MYTHIC) return base * 0.5;
        if (into == Rarity.FABLED) return base >= 1 ? 1 : base * 0.75;
        return base;
    }

    /** The odds for these inputs. */
    public static double chanceOf(List<RelicGenome> inputs) {
        List<Rarity> ranks = ranks(inputs);
        Rarity top = Fusion.topRank(ranks), into = ceiling(ranks);
        if (into == top) return 0;
        return chance(weight(ranks), band(kinshipOf(inputs)), into);
    }

    /** Whether this fusion blooms: a seeded roll against {@link #chanceOf}. */
    public static boolean blooms(List<RelicGenome> inputs, long seed) {
        double p = chanceOf(inputs);
        if (p <= 0) return false;
        if (p >= 1) return true;
        return new SeededRandom(Seeds.combine(seed, Seeds.ofString("bloom"))).nextDouble() < p;
    }

    /** The parts every input shares: a kindred promotion keeps all of them (R17 A). */
    public static Set<String> shared(List<RelicGenome> inputs) {
        Set<String> out = null;
        for (RelicGenome g : inputs) {
            Set<String> p = parts(g);
            if (out == null) out = new LinkedHashSet<>(p);
            else out.retainAll(p);
        }
        return out == null ? Set.of() : out;
    }
}
