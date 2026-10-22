package com.jams.relicforge.core.rune.works;

import com.jams.relicforge.core.artifact.ArtifactAffix;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactNames;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.generation.RelicComposer;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Coherence;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.ToIntFunction;

/**
 * What an Etcher does to gear (Runeworks step 4, rf353): rune work on a finished piece, never a rank-up.
 *
 * <ul>
 *   <li><b>Temper</b> rerolls one line: an artifact's weakest stat roll, or a relic's potency (0.85 to 1.15).</li>
 *   <li><b>Recast</b> swaps one entry: an artifact's weakest affix for another that fits it, or one of a relic's
 *       payloads, motifs, modifiers or elements for another that keeps it coherent. Never a relic's delivery, rarity,
 *       level or its level 5 and 10 shifts.</li>
 *   <li><b>Scour</b> takes one flaw off an artifact, once per piece.</li>
 * </ul>
 *
 * Each etching on the same piece costs {@link #ESCALATION} times the last, and etching N is fixed by the piece's seed,
 * N and the operation (the catalyst only weighs the rolls), so nothing can be rerolled by trying again. A catalyst steers: a temper keeps the
 * best of {@code strength} rolls, a recast weighs entries of its element {@code strength} times as likely.
 */
public final class Etching {
    private Etching() {}

    public enum Op {
        TEMPER, RECAST, SCOUR;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public static Op byId(String id) {
            for (Op o : values()) if (o.id().equals(id)) return o;
            return TEMPER;
        }
    }

    /** What a catalyst lends: its element and how hard it leans (1 for none, 2 a shard, 3 a brew, 4 a twice-stilled brew). */
    public record Steer(String element, int strength) {
        public static final Steer NONE = new Steer("", 1);

        public Steer {
            strength = Math.max(1, Math.min(4, strength));
            if (element == null) element = "";
        }
    }

    /** Each etching on the same piece costs this many times the last. */
    public static final double ESCALATION = 1.5;
    /** Mana for a first etching, Common to Mythic. */
    public static final int[] MANA = {40, 80, 160, 320, 640};
    /** Shards of the piece's rank a first etching takes (Fabled and Mythic take Rare shards, {@link #HIGH_SHARDS}). */
    public static final int SHARDS = 2, HIGH_SHARDS = 8;
    /** Relic potency's natural range, which a temper rerolls within. */
    public static final double POTENCY_MIN = 0.85, POTENCY_MAX = 1.15;
    /** How many tries a relic recast gets at an entry that keeps the relic coherent. */
    static final int RECAST_TRIES = 16;

    /**
     * What etching number {@code n} (from 0) costs.
     *
     * @param shardRank the rank of shard it takes
     * @param lattice   Lattice Ingots it takes besides (Fabled and Mythic pieces)
     */
    public record Cost(double mana, Rarity shardRank, int shards, int lattice) {}

    public static Cost cost(Rarity rank, int n) {
        double esc = Math.pow(ESCALATION, Math.max(0, n));
        boolean high = rank.atLeast(Rarity.FABLED);
        int shards = (int) Math.ceil((high ? HIGH_SHARDS : SHARDS) * esc - 1e-9);
        return new Cost(MANA[rank.ordinal()] * esc, high ? Rarity.RARE : rank, shards, high ? 1 : 0);
    }

    /** Candidates a hand etching offers: 2, or 3 at a Resonant Etcher. */
    public static int handChoices(int tier) {
        return tier >= 2 ? 3 : 2;
    }

    /**
     * What changed, for the panel and the tests.
     *
     * @param what   "temper", "recast" or "scour"
     * @param line   the line or entry it touched (an affix id, "base:i", "material:i", "potency", or an axis entry id)
     * @param before its roll before (0..1), or -1 where there's no roll
     * @param after  its roll after, or -1
     * @param into   what a recast put in its place ("" otherwise)
     */
    public record Change(String what, String line, double before, double after, String into) {}

    public record Artifact(ArtifactGenome genome, Change change) {}

    public record Relic(RelicGenome genome, Change change) {}

    private static SeededRandom rng(long seed, Op op, int n, int candidate) {
        // The catalyst weighs the rolls but isn't in the seed, so swapping flasks can't shop for a fresh set of candidates.
        return new SeededRandom(seed).fork("etch:" + op.id() + ":" + n + ":" + candidate);
    }

    // --- artifacts ---------------------------------------------------------------------------------

    /**
     * An artifact etched, or null when {@code op} has nothing to do to it (no flaw to scour, or already scoured; no
     * affix to recast or nothing else that fits).
     *
     * @param scoured   the piece has had a flaw scoured already
     * @param candidate which of a hand etching's candidates (0 is what a machine gets)
     */
    public static Artifact etch(ArtifactGenome g, ArtifactPool pool, Op op, int n, Steer steer, boolean scoured, int candidate) {
        SeededRandom r = rng(g.seed(), op, n, candidate);
        return switch (op) {
            case TEMPER -> temper(g, r, steer);
            case RECAST -> recast(g, pool, r, steer);
            case SCOUR -> scoured ? null : scour(g);
        };
    }

    private static Artifact temper(ArtifactGenome g, SeededRandom r, Steer steer) {
        // The weakest line: base implicits, material leanings, then each affix's stats (flaws aside).
        String line = null;
        int at = -1, affix = -1;
        double low = 2;
        for (int i = 0; i < g.baseRolls().size(); i++) {
            if (g.baseRolls().get(i) < low) {
                low = g.baseRolls().get(i);
                line = "base:" + i;
                at = i;
                affix = -2;
            }
        }
        for (int i = 0; i < g.materialRolls().size(); i++) {
            if (g.materialRolls().get(i) < low) {
                low = g.materialRolls().get(i);
                line = "material:" + i;
                at = i;
                affix = -3;
            }
        }
        for (int a = 0; a < g.affixes().size(); a++) {
            ArtifactGenome.Affix x = g.affixes().get(a);
            if (x.id().startsWith(ArtifactAffix.FLAW_PREFIX)) continue;
            for (int i = 0; i < x.rolls().size(); i++) {
                if (x.rolls().get(i) < low) {
                    low = x.rolls().get(i);
                    line = x.id() + ":" + i;
                    at = i;
                    affix = a;
                }
            }
        }
        if (line == null) return null;
        double roll = best(r, steer.strength());
        List<Double> base = new ArrayList<>(g.baseRolls()), mat = new ArrayList<>(g.materialRolls());
        List<ArtifactGenome.Affix> affixes = new ArrayList<>(g.affixes());
        if (affix == -2) base.set(at, roll);
        else if (affix == -3) mat.set(at, roll);
        else {
            ArtifactGenome.Affix x = affixes.get(affix);
            List<Double> rolls = new ArrayList<>(x.rolls());
            rolls.set(at, roll);
            affixes.set(affix, new ArtifactGenome.Affix(x.id(), x.element(), rolls));
        }
        ArtifactGenome out = new ArtifactGenome(g.seed(), g.rarity(), g.quality(), g.kind(), g.base(), g.material(), g.element(), base, mat,
                affixes, g.name(), g.sigils(), g.alloy());
        return new Artifact(out, new Change("temper", line, low, roll, ""));
    }

    private static Artifact recast(ArtifactGenome g, ArtifactPool pool, SeededRandom r, Steer steer) {
        int weakest = -1;
        double low = 2;
        Set<String> carried = new HashSet<>();
        for (int a = 0; a < g.affixes().size(); a++) {
            ArtifactGenome.Affix x = g.affixes().get(a);
            carried.add(x.id());
            if (x.id().startsWith(ArtifactAffix.FLAW_PREFIX)) continue;
            double mean = mean(x.rolls());
            if (mean < low) {
                low = mean;
                weakest = a;
            }
        }
        if (weakest < 0) return null;
        List<ArtifactAffix> open = new ArrayList<>();
        for (ArtifactAffix a : pool.affixes()) if (!a.flaw() && a.fits(g.kind(), g.rarity()) && !carried.contains(a.id())) open.add(a);
        boolean steered = !steer.element().isEmpty() && steer.strength() > 1;
        ArtifactAffix pick = r.pickWeighted(open, a -> a.weight() * (steered && a.elemental() ? steer.strength() : 1));
        if (pick == null) return null;
        String element = !pick.elemental() ? "" : steered ? steer.element()
                : !g.element().isEmpty() ? g.element() : r.pick(com.jams.relicforge.core.element.ElementBook.all());
        List<Double> rolls = new ArrayList<>();
        for (int i = 0; i < pick.stats().size(); i++) rolls.add(best(r, 1));
        ArtifactGenome.Affix old = g.affixes().get(weakest);
        List<ArtifactGenome.Affix> affixes = new ArrayList<>(g.affixes());
        affixes.set(weakest, new ArtifactGenome.Affix(pick.id(), element, rolls));
        ArtifactGenome out = renamed(new ArtifactGenome(g.seed(), g.rarity(), g.quality(), g.kind(), g.base(), g.material(), g.element(),
                g.baseRolls(), g.materialRolls(), affixes, g.name(), g.sigils(), g.alloy()), pool);
        return new Artifact(out, new Change("recast", old.id(), low, mean(rolls), pick.id()));
    }

    private static Artifact scour(ArtifactGenome g) {
        for (int a = 0; a < g.affixes().size(); a++) {
            ArtifactGenome.Affix x = g.affixes().get(a);
            if (!x.id().startsWith(ArtifactAffix.FLAW_PREFIX)) continue;
            List<ArtifactGenome.Affix> affixes = new ArrayList<>(g.affixes());
            affixes.remove(a);
            return new Artifact(new ArtifactGenome(g.seed(), g.rarity(), g.quality(), g.kind(), g.base(), g.material(), g.element(),
                    g.baseRolls(), g.materialRolls(), affixes, g.name(), g.sigils(), g.alloy()), new Change("scour", x.id(), -1, -1, ""));
        }
        return null;
    }

    /** The piece named for its affixes as they are now (the generator's own naming stream, so an unchanged piece keeps its name). */
    private static ArtifactGenome renamed(ArtifactGenome g, ArtifactPool pool) {
        var base = pool.base(g.base());
        var material = pool.material(g.material());
        if (base.isEmpty() || material.isEmpty()) return g;
        String name = ArtifactNames.name(new SeededRandom(g.seed()).fork("name"), base.get(), material.get(), g.element(), g.affixes(), pool,
                pool.alloy(g.alloy().named()).orElse(null));
        return new ArtifactGenome(g.seed(), g.rarity(), g.quality(), g.kind(), g.base(), g.material(), g.element(), g.baseRolls(),
                g.materialRolls(), g.affixes(), name, g.sigils(), g.alloy());
    }

    // --- relics ------------------------------------------------------------------------------------

    /** A relic etched, or null when {@code op} has nothing to do to it (a scour, or no recast that keeps it coherent). */
    public static Relic etch(RelicGenome g, RelicComposer composer, Op op, int n, Steer steer, int candidate) {
        SeededRandom r = rng(g.seed(), op, n, candidate);
        return switch (op) {
            case TEMPER -> {
                double share = best(r, steer.strength());
                double potency = Math.round((POTENCY_MIN + (POTENCY_MAX - POTENCY_MIN) * share) * 1000) / 1000.0;
                yield new Relic(g.withPotency(potency), new Change("temper", "potency", potencyShare(g.potency()), share, ""));
            }
            case RECAST -> recast(g, composer, r, steer);
            case SCOUR -> null;
        };
    }

    /** Where a potency sits in the natural range, 0..1 (a forged relic may sit past either end). */
    public static double potencyShare(double potency) {
        return Math.max(0, Math.min(1, (potency - POTENCY_MIN) / (POTENCY_MAX - POTENCY_MIN)));
    }

    private static Relic recast(RelicGenome g, RelicComposer composer, SeededRandom r, Steer steer) {
        AxisPool pool = composer.pool();
        List<AxisType> axes = new ArrayList<>();
        List<Integer> slots = new ArrayList<>();
        for (AxisType axis : List.of(AxisType.PAYLOAD, AxisType.MOTIF, AxisType.MODIFIER, AxisType.ELEMENT)) {
            List<String> list = entries(g, axis);
            for (int i = 0; i < list.size(); i++) {
                axes.add(axis);
                slots.add(i);
            }
        }
        if (axes.isEmpty()) return null;
        boolean steered = !steer.element().isEmpty() && steer.strength() > 1;
        for (int t = 0; t < RECAST_TRIES; t++) {
            SeededRandom tr = r.fork("try:" + t);
            int k = tr.nextInt(axes.size());
            AxisType axis = axes.get(k);
            int slot = slots.get(k);
            List<String> list = new ArrayList<>(entries(g, axis));
            String old = list.get(slot);
            Set<String> held = new HashSet<>(list);
            Set<String> tags = tagsWithout(g, composer, axis, old);
            ToIntFunction<AxisEntry> weight = e -> held.contains(e.id()) || !e.origin().isEmpty() ? 0
                    : e.weight() * (steered && leans(e, steer.element()) ? steer.strength() : 1);
            String pick = composer.rollOne(axis, g.rarity(), tags, tr, weight);
            if (pick.isEmpty() || pick.equals(old)) continue;
            list.set(slot, pick);
            RelicGenome out = with(g, axis, list);
            if (Coherence.firstIncoherence(pool, out) != null) continue;
            return new Relic(out, new Change("recast", old, -1, -1, pick));
        }
        return null;
    }

    /** Whether an entry belongs to an element: it is that element, or provides it. */
    private static boolean leans(AxisEntry e, String element) {
        return e.id().equals(element) || e.provides().contains(element);
    }

    private static List<String> entries(RelicGenome g, AxisType axis) {
        return switch (axis) {
            case PAYLOAD -> g.payloads();
            case MOTIF -> g.motifs();
            case MODIFIER -> g.modifiers();
            case ELEMENT -> g.elements();
            default -> List.of();
        };
    }

    /** The tags every other entry of the relic gives (what a fresh pick for the slot must fit). */
    private static Set<String> tagsWithout(RelicGenome g, RelicComposer composer, AxisType axis, String old) {
        Set<String> tags = new LinkedHashSet<>();
        if (!g.delivery().isEmpty()) tags.addAll(composer.tagsOf(AxisType.DELIVERY, List.of(g.delivery())));
        if (!g.form().isEmpty()) tags.addAll(composer.tagsOf(AxisType.FORM, List.of(g.form())));
        tags.addAll(composer.tagsOf(AxisType.ROLE, g.roles()));
        if (!g.trigger().isEmpty()) tags.addAll(composer.tagsOf(AxisType.TRIGGER, List.of(g.trigger())));
        if (!g.boon().isEmpty()) tags.addAll(composer.tagsOf(AxisType.BOON, List.of(g.boon())));
        if (g.isPassive() && !g.hasDelivery()) tags.add(com.jams.relicforge.core.role.Roles.PASSIVE_ONLY);
        for (AxisType a : List.of(AxisType.PAYLOAD, AxisType.MOTIF, AxisType.MODIFIER, AxisType.ELEMENT)) {
            List<String> rest = new ArrayList<>(entries(g, a));
            if (a == axis) rest.remove(old);
            tags.addAll(composer.tagsOf(a, rest));
        }
        return tags;
    }

    private static RelicGenome with(RelicGenome g, AxisType axis, List<String> list) {
        return new RelicGenome(g.seed(), g.rarity(), g.level(), g.potency(), g.delivery(), g.form(),
                axis == AxisType.PAYLOAD ? list : g.payloads(), axis == AxisType.MOTIF ? list : g.motifs(),
                axis == AxisType.MODIFIER ? list : g.modifiers(), axis == AxisType.ELEMENT ? list : g.elements(),
                g.dormant(), g.lineage(), g.name(), g.roles(), g.trigger(), g.boon(), g.signature(), g.rank());
    }

    // --- shared ------------------------------------------------------------------------------------

    /** The best of {@code k} rolls, to the thousandth as artifacts store them. */
    static double best(SeededRandom r, int k) {
        double best = 0;
        for (int i = 0; i < Math.max(1, k); i++) best = Math.max(best, Math.round(r.nextDouble() * 1000) / 1000.0);
        return best;
    }

    public static double mean(List<Double> rolls) {
        if (rolls.isEmpty()) return 0.5;
        double s = 0;
        for (double d : rolls) s += d;
        return s / rolls.size();
    }
}
