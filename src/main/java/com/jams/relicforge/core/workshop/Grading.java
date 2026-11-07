package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.relic.Rarity;

/**
 * How a finished forging turns out. The seed stays the inputs' (salted per world); the stage
 * scores decide the rest:
 * <ul>
 *   <li>Quality from the weighted average of the stages run (purity 1, form 1, stability 1,
 *       strength 0.8, the quench 1.2): Perfect from 0.93, Masterwork 0.82, Fine 0.64, Plain 0.42,
 *       Flawed below.</li>
 *   <li>Rarity: the inputs' rarity, one down if a Fabled or Mythic work came off the altar barely
 *       stable (under 0.45: the old "partial formation"), one up for a Perfect forging if the
 *       workshop's tier makes it (never into Fabled for an artifact, nor into Fabled or Mythic for a work with a
 *       retried stage).</li>
 *   <li>Flaws: one for a Flawed forging, one more each for a quench left brittle (0.5, 0.8), and on
 *       Fabled and Mythic work one per rune broken at the Inscription Table (rf191); two at most.</li>
 *   <li>A relic's potency: its rolled potency times quality, hardness (0.96 to 1.04), the medium,
 *       2% per lined-up synergy, less 4% per flaw, and 3% per over-inscribed rune.</li>
 * </ul>
 * Skipping the minigames gives a fixed Plain, unflawed result at the inputs' rarity.
 *
 * <p>rf516, harder Fabled and Mythic relics (works started since; older ones finish under the rules above):
 * <ul>
 *   <li>A fusion's promotion into Fabled only holds for a Fine forging or better, into Mythic for a Masterwork
 *       ({@link #bar}); short of it the work settles at its top input's rank ({@link WorkState#floor()}), the inputs
 *       spent all the same. The altar's partial formation doesn't drop a settled work again.</li>
 *   <li>A Perfect forging never lifts a relic into Mythic: a Mythic takes two Fabled inputs.</li>
 *   <li>Skipping the minigames never promotes into Fabled or Mythic either.</li>
 * </ul>
 */
public final class Grading {
    private Grading() {}

    public static final double PERFECT = 0.93, MASTERWORK = 0.82, FINE = 0.64, PLAIN = 0.42;
    public static final double PARTIAL_FORMATION = 0.45;
    /** A relic's potency per over-inscribed rune (rf191; an artifact's go to its affix rolls instead). */
    public static final double OVER_POTENCY = 0.03;

    public record Outcome(Quality quality, Rarity rarity, int flaws, double potencyScale, double score) {}

    public static double score(WorkState w) {
        if (w.cast()) return castScore(w);
        double sum = 0, weight = 0;
        for (Stage s : Stage.values()) {
            if (!w.done(s)) continue;
            double wt = switch (s) {
                case INSCRIBE -> 0.8;
                case QUENCH -> 1.2;
                default -> 1.0;
            };
            sum += wt * w.score(s);
            weight += wt;
            // Relic forging rework: a relic cast's pour counts its integrity too, as an artifact's does.
            if (s == Stage.CAST && w.relicCast()) {
                sum += 0.8 * w.integrity;
                weight += 0.8;
            }
        }
        // Relic forging rework (R11 A): a relic's fittings count as an artifact's do, 0.5 each; empty slots left out.
        if (w.relicCast()) {
            for (Fitting f : w.fittings) {
                if (!f.slot().relic()) continue;
                sum += 0.5 * f.quality();
                weight += 0.5;
            }
        }
        return weight == 0 ? 0 : sum / weight;
    }

    /**
     * rf750: a cast work's score: purity 1, the pour's integrity 0.8, form 1.2, the quench 1, the binding 1, the
     * inscription 0.8, over the stages done so far (the Soul Font grades the craft before the inscription).
     */
    public static double castScore(WorkState w) {
        double sum = 0, weight = 0;
        for (Stage s : Stage.CAST_ORDER) {
            if (!w.done(s)) continue;
            double wt = switch (s) {
                case SHAPE -> 1.2;
                case INSCRIBE -> 0.8;
                default -> 1.0;
            };
            sum += wt * w.score(s);
            weight += wt;
            if (s == Stage.CAST) {
                sum += 0.8 * w.integrity;
                weight += 0.8;
            }
        }
        // rf753: fittings at 0.5 each, at most 1.5 together; empty slots are left out.
        if (!w.fittings.isEmpty()) {
            double each = Math.min(0.5, 1.5 / w.fittings.size());
            for (Fitting f : w.fittings) {
                sum += each * f.quality();
                weight += each;
            }
        }
        return weight == 0 ? 0 : sum / weight;
    }

    public static Quality quality(double score) {
        if (score >= PERFECT) return Quality.PERFECT;
        if (score >= MASTERWORK) return Quality.MASTERWORK;
        if (score >= FINE) return Quality.FINE;
        if (score >= PLAIN) return Quality.PLAIN;
        return Quality.FLAWED;
    }

    public static Outcome grade(WorkState w) {
        if (w.cast()) return castGrade(w);
        if (w.skipped) return new Outcome(Quality.PLAIN, holds(w, PLAIN) ? w.rarity : w.floor(), 0, Quality.PLAIN.scale(), PLAIN);
        double score = score(w);
        Quality q = quality(score);
        Rarity r = w.rarity;
        if (!holds(w, score)) {
            r = w.floor();
        } else if (w.done(Stage.RESONANCE) && r.atLeast(Rarity.FABLED) && w.score(Stage.RESONANCE) < PARTIAL_FORMATION) {
            r = Rarity.values()[r.ordinal() - 1];
        }
        if (q == Quality.PERFECT && r != Rarity.MYTHIC && makes(w, r.promoted()) && !intoFabled(w, r)) r = r.promoted();
        r = cap(w, r);
        int flaws = (q == Quality.FLAWED ? 1 : 0) + (w.brittleness >= 0.5 ? 1 : 0) + (w.brittleness >= 0.8 ? 1 : 0)
                + (w.rarity.atLeast(Rarity.FABLED) ? w.broken : 0) + (w.relicCast() ? w.cracks : 0);
        flaws = Math.min(2, flaws);
        int overs = 0;
        for (int o : w.overs) overs += o;
        double potency = q.scale() * (0.96 + 0.08 * w.hardness) * w.medium.potency * (1 + 0.02 * w.synergies) * (1 - 0.04 * flaws)
                * (w.kind.relic() ? 1 + OVER_POTENCY * overs : 1);
        return new Outcome(q, r, flaws, potency, score);
    }

    /**
     * rf750: a cast work's outcome. Its rarity was bound at the Soul Font and stands (nothing here promotes or caps it);
     * flaws come from a Flawed result, a brittle quench and cracks at the anvil or in the pour, two at most. Skipping
     * gives a fixed Plain piece.
     */
    static Outcome castGrade(WorkState w) {
        if (w.skipped) return new Outcome(Quality.PLAIN, w.rarity, 0, Quality.PLAIN.scale(), PLAIN);
        double score = castScore(w);
        Quality q = quality(score);
        int flaws = (q == Quality.FLAWED ? 1 : 0) + (w.brittleness >= 0.5 ? 1 : 0) + (w.brittleness >= 0.8 ? 1 : 0) + w.cracks
                + (w.rarity.atLeast(Rarity.FABLED) ? w.broken : 0);
        flaws = Math.min(2, flaws);
        double potency = q.scale() * (0.96 + 0.08 * w.hardness) * w.medium.potency * (1 - 0.04 * flaws);
        return new Outcome(q, w.rarity, flaws, potency, score);
    }

    /** rf516: the overall score a fusion's promotion into {@code r} has to reach to hold: Fine into Fabled, Masterwork into Mythic. */
    public static double bar(Rarity r) {
        return r == Rarity.MYTHIC ? MASTERWORK : r == Rarity.FABLED ? FINE : 0;
    }

    /** rf516: whether the work keeps the rank its inputs promised at {@code score} (always, for old works and anything that doesn't promote). */
    public static boolean holds(WorkState w, double score) {
        if (w.rules < 1 || w.floor() == w.rarity || !w.rarity.atLeast(Rarity.FABLED)) return true;
        return score >= bar(w.rarity);
    }

    /**
     * rf325: a Perfect forging never lifts an artifact into Fabled. Only a Fabled material (a Lattice Ingot) starts
     * one there; a piece already Fabled can still go on to Mythic. rf486: nor does it lift any work that had a stage
     * retried with a Phoenix Cinder into Fabled or Mythic, so cinders buy better work at its own rank, never a rank up there.
     */
    /** Whether the work's station makes {@code r}: a relic cast's kiln cap, else the old tier. */
    static boolean makes(WorkState w, Rarity r) {
        return w.relicCast() && w.cap != null ? w.cap.atLeast(r) : w.tier.makes(r);
    }

    static Rarity cap(WorkState w, Rarity r) {
        return makes(w, r) ? r : w.relicCast() && w.cap != null ? w.cap : w.tier.maxRarity;
    }

    static boolean intoFabled(WorkState w, Rarity r) {
        // Relic forging rework (R18 A): the bloom promotes a fusion, never a Perfect forging; a shard cast's Perfect still
        // lifts it, but only below Fabled.
        if (w.relicCast() && (w.kind == JobKind.FUSION || r.promoted().atLeast(Rarity.FABLED))) return true;
        if (!w.retried.isEmpty() && r.promoted().atLeast(Rarity.FABLED)) return true;
        // rf516: nor a relic into Mythic.
        if (w.rules >= 1 && w.kind.relic() && r.promoted() == Rarity.MYTHIC) return true;
        return !w.kind.relic() && !r.atLeast(Rarity.FABLED) && r.promoted().atLeast(Rarity.FABLED);
    }

    /** A relic's potency after forging, kept within 0.6..1.45. */
    public static double potency(double rolled, Outcome o) {
        return Math.max(0.6, Math.min(1.45, rolled * o.potencyScale()));
    }

    /** Assimilation XP for finishing a forging: 25, doubling per rank, times quality. */
    public static long xp(Rarity r, Quality q) {
        return Math.round(25 * Math.pow(2, r.ordinal()) * q.scale());
    }

    /** Shards a shattered work leaves: half of what went in, at least one, at its rank. */
    public static int shatterShards(int inputs) {
        return Math.max(1, inputs / 2);
    }
}
