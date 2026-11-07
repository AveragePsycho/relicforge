package com.jams.relicforge.core.artifact;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Rolls artifacts from a pool, deterministically by seed: kind, base, material (by where the piece
 * turned up), element, quality, then affixes (one slot per rarity rank, one more at Masterwork),
 * each from its own forked stream so a pack adding entries to one axis doesn't reshuffle the others.
 */
public final class ArtifactGenerator {
    private final ArtifactPool pool;

    public ArtifactGenerator(ArtifactPool pool) {
        this.pool = pool;
    }

    /** Where a piece turned up, which decides what it can be made of. The forge takes anything. */
    public enum Source {
        BEARER, FACSIMILE, MUTANT, BLIGHT, FORGE;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * What to roll. Null fields are rolled.
     */
    public record Request(Rarity rarity, Source source, ArtifactCategory category, ArtifactKind kind, Quality quality, String material,
                          String element, String base) {
        public static Request of(Rarity rarity, Source source) {
            return new Request(rarity, source, null, null, null, null, null, null);
        }

        /** One base (its kind follows), say a heavy warplate rather than any chestpiece. */
        public Request base(String b) {
            return new Request(rarity, source, category, kind, quality, material, element, b);
        }

        public Request kind(ArtifactKind k) {
            return new Request(rarity, source, category, k, quality, material, element, base);
        }

        public Request category(ArtifactCategory c) {
            return new Request(rarity, source, c, kind, quality, material, element, base);
        }

        public Request quality(Quality q) {
            return new Request(rarity, source, category, kind, q, material, element, base);
        }

        public Request material(String m) {
            return new Request(rarity, source, category, kind, quality, m, element, base);
        }

        /** The piece's element (the quench's essence infuses one), whatever its material. */
        public Request element(String e) {
            return new Request(rarity, source, category, kind, quality, material, e, base);
        }

        public Request rarity(Rarity r) {
            return new Request(r, source, category, kind, quality, material, element, base);
        }
    }

    public Optional<ArtifactGenome> generate(long seed, Request req) {
        SeededRandom root = new SeededRandom(seed);
        Rarity rarity = req.rarity();

        // Kind: one that has a base and a material for this rarity and source.
        List<ArtifactKind> feasible = new ArrayList<>();
        for (ArtifactKind k : ArtifactKind.values()) {
            if (req.kind() != null && k != req.kind()) continue;
            if (req.category() != null && k.category != req.category()) continue;
            if (!bases(k, rarity, req).isEmpty() && !materials(k, rarity, req).isEmpty()) feasible.add(k);
        }
        if (feasible.isEmpty()) return Optional.empty();
        SeededRandom kr = root.fork("kind");
        // rf322: a category with no drop weight (utility) comes only when asked for, by category or kind.
        boolean asked = req.category() != null || req.kind() != null;
        ArtifactCategory cat = kr.pickWeighted(List.of(ArtifactCategory.values()),
                c -> feasible.stream().anyMatch(k -> k.category == c) ? (asked ? Math.max(1, c.weight) : c.weight) : 0);
        if (cat == null) return Optional.empty();
        ArtifactKind kind = kr.pick(feasible.stream().filter(k -> k.category == cat).toList());

        ArtifactBase base = root.fork("base").pickWeighted(bases(kind, rarity, req), ArtifactBase::weight);
        ArtifactMaterial material = root.fork("material").pickWeighted(materials(kind, rarity, req), ArtifactMaterial::weight);
        if (base == null || material == null) return Optional.empty();

        String element = "";
        if (req.element() != null && !req.element().isEmpty()) {
            element = req.element();
        } else if (material.elemental()) {
            SeededRandom er = root.fork("element");
            List<String> options = material.elements().contains("*") ? com.jams.relicforge.core.element.ElementBook.all() : material.elements();
            element = er.pick(options);
        }
        Quality quality = req.quality() != null ? req.quality()
                : root.fork("quality").pickWeighted(List.of(Quality.values()), q -> q.dropWeight);
        if (quality == null) quality = Quality.PLAIN;

        SeededRandom rr = root.fork("rolls");
        List<Double> baseRolls = rolls(rr, base.implicits().size());
        List<Double> matRolls = rolls(rr, material.leanings().size());

        List<ArtifactGenome.Affix> affixes = affixes(root.fork("affixes"), kind, rarity, rarity.ordinal() + 1 + quality.bonusAffixes(), element);
        String name = ArtifactNames.name(root.fork("name"), base, material, element, affixes, pool);
        return Optional.of(new ArtifactGenome(seed, rarity, quality, kind, base.id(), material.id(), element, baseRolls, matRolls, affixes, name));
    }

    /**
     * rf490: a forged piece made from a clutch of materials ({@link Alloying}): its minors, how each melted, and the named
     * alloy they made, whose word takes the base metal's place in the name (picked from the same stream, so nothing else in
     * the name moves). A clutch of one material leaves the piece as it is.
     *
     * @param clutch material id to units, the base metal (the piece's material) included
     * @param melts  material id to how well it melted at the furnace (missing: clean)
     */
    public ArtifactGenome alloyed(ArtifactGenome g, Map<String, Integer> clutch, Map<String, Double> melts) {
        if (clutch.size() < 2 || g.kind().utility()) return g;
        ArtifactGenome.Alloy a = Alloying.alloy(pool, g.seed(), clutch, melts, g.element());
        ArtifactGenome out = g.withAlloy(a);
        ArtifactAlloy named = pool.alloy(a.named()).orElse(null);
        ArtifactBase base = pool.base(g.base()).orElse(null);
        ArtifactMaterial material = pool.material(g.material()).orElse(null);
        if (named != null && base != null && material != null) {
            out = out.withName(ArtifactNames.name(new SeededRandom(g.seed()).fork("name"), base, material, g.element(), g.affixes(), pool, named));
        }
        return out;
    }

    /**
     * A piece risen one rank at the Apotheosis Engine (fabled-mythic/apotheosis-engine, Jams 1B, 7B): it keeps its quality,
     * affixes, rolls, sigils and alloy, and gains the affix slot its new rank holds, rolled fresh from those that fit it
     * there. Null when it can't rise (below Rare, Mythic already, or a utility piece).
     */
    public ArtifactGenome ascended(ArtifactGenome g, long salt) {
        Rarity to = com.jams.relicforge.core.rune.works.GrandRules.ascendsTo(g.rarity());
        if (to == null || g.kind().utility()) return null;
        int slots = to.ordinal() + 1 + g.quality().bonusAffixes();
        Set<String> carried = new HashSet<>();
        for (ArtifactGenome.Affix a : g.affixes()) carried.add(a.id());
        List<ArtifactAffix> open = new ArrayList<>(pool.affixes().stream()
                .filter(a -> !a.flaw() && a.fits(g.kind(), to) && !carried.contains(a.id())).toList());
        List<ArtifactGenome.Affix> out = new ArrayList<>(g.affixes());
        SeededRandom r = new SeededRandom(com.jams.relicforge.core.random.Seeds.combine(g.seed(), salt)).fork("apotheosis");
        while (out.size() < slots && !open.isEmpty()) {
            ArtifactAffix a = r.pickWeighted(open, ArtifactAffix::weight);
            if (a == null) break;
            open.remove(a);
            String e = a.elemental() ? (g.element().isEmpty() ? r.pick(com.jams.relicforge.core.element.ElementBook.all()) : g.element()) : "";
            out.add(new ArtifactGenome.Affix(a.id(), e, rolls(r, a.stats().size())));
        }
        return g.withRarity(to).withAffixes(out);
    }

    private List<ArtifactGenome.Affix> affixes(SeededRandom r, ArtifactKind kind, Rarity rarity, int slots, String element) {
        List<ArtifactAffix> open = new ArrayList<>(pool.affixes().stream().filter(a -> !a.flaw() && a.fits(kind, rarity)).toList());
        List<ArtifactGenome.Affix> out = new ArrayList<>();
        Set<String> taken = new HashSet<>();
        for (int i = 0; i < slots && !open.isEmpty(); i++) {
            ArtifactAffix a = r.pickWeighted(open, ArtifactAffix::weight);
            if (a == null) break;
            open.remove(a);
            if (!taken.add(a.id())) continue;
            String e = a.elemental() ? (element.isEmpty() ? r.pick(com.jams.relicforge.core.element.ElementBook.all()) : element) : "";
            out.add(new ArtifactGenome.Affix(a.id(), e, rolls(r, a.stats().size())));
        }
        return out;
    }

    /**
     * What the inscription table offers for affix slot {@code slot}: the affix the piece rolled
     * there, then up to {@code n - 1} others that fit it and it doesn't already carry, picked from
     * their own stream so the offer is the same every time for the same piece.
     */
    public List<ArtifactGenome.Affix> choices(ArtifactGenome g, int slot, int n) {
        List<ArtifactGenome.Affix> out = new ArrayList<>();
        if (slot < 0 || slot >= g.affixes().size()) return out;
        out.add(g.affixes().get(slot));
        Set<String> carried = new HashSet<>();
        for (ArtifactGenome.Affix a : g.affixes()) carried.add(a.id());
        List<ArtifactAffix> open = new ArrayList<>(pool.affixes().stream()
                .filter(a -> !a.flaw() && a.fits(g.kind(), g.rarity()) && !carried.contains(a.id())).toList());
        SeededRandom r = new SeededRandom(g.seed()).fork("choice:" + slot);
        while (out.size() < n && !open.isEmpty()) {
            ArtifactAffix a = r.pickWeighted(open, ArtifactAffix::weight);
            if (a == null) break;
            open.remove(a);
            String e = a.elemental() ? (g.element().isEmpty() ? r.pick(com.jams.relicforge.core.element.ElementBook.all()) : g.element()) : "";
            out.add(new ArtifactGenome.Affix(a.id(), e, rolls(r, a.stats().size())));
        }
        return out;
    }

    /**
     * A finished forging: the piece with its chosen affixes swapped into their slots (a choice that
     * no longer fits, or the piece already carries, is skipped), every affix roll pulled towards
     * its slot's inscription strength, and {@code flaws} flaw affixes added.
     *
     * @param picks     affix id per slot ("" or a missing entry keeps the rolled one)
     * @param strengths 0..1 per slot; slots past the list take the last entry (none: unchanged)
     */
    public ArtifactGenome forge(ArtifactGenome g, List<String> picks, List<Double> strengths, int flaws) {
        return forge(g, picks, strengths, List.of(), List.of(), flaws);
    }

    /**
     * {@link #forge(ArtifactGenome, List, List, int)} with the Inscription Table's weave and over-inscriptions
     * (rf191): after inscription each slot's rolls move by its weave ({@code Weave.apply}), and for each rune that
     * over-inscribed a slot its rolls are rolled again, keeping the better.
     *
     * @param weaves per slot, -0.16..0.16 (missing: none)
     * @param overs  per slot, over-inscribed runes (missing: none)
     */
    public ArtifactGenome forge(ArtifactGenome g, List<String> picks, List<Double> strengths, List<Double> weaves, List<Integer> overs,
                                int flaws) {
        List<ArtifactGenome.Affix> affixes = new ArrayList<>(g.affixes());
        for (int i = 0; i < Math.min(picks.size(), affixes.size()); i++) {
            String want = picks.get(i);
            if (want == null || want.isEmpty() || want.equals(affixes.get(i).id())) continue;
            if (affixes.stream().anyMatch(a -> a.id().equals(want))) continue;
            ArtifactAffix a = pool.affixes().stream().filter(x -> x.id().equals(want)).findFirst().orElse(null);
            if (a == null || a.flaw() || !a.fits(g.kind(), g.rarity())) continue;
            SeededRandom r = new SeededRandom(g.seed()).fork("pick:" + i);
            String e = a.elemental() ? (g.element().isEmpty() ? r.pick(com.jams.relicforge.core.element.ElementBook.all()) : g.element()) : "";
            affixes.set(i, new ArtifactGenome.Affix(a.id(), e, rolls(r, a.stats().size())));
        }
        if (!strengths.isEmpty()) {
            for (int i = 0; i < affixes.size(); i++) {
                double s = strengths.get(Math.min(i, strengths.size() - 1));
                ArtifactGenome.Affix a = affixes.get(i);
                List<Double> rolls = new ArrayList<>();
                for (double r : a.rolls()) rolls.add(inscribe(r, s));
                affixes.set(i, new ArtifactGenome.Affix(a.id(), a.element(), rolls));
            }
        }
        for (int i = 0; i < affixes.size(); i++) {
            double weave = i < weaves.size() ? weaves.get(i) : 0;
            int over = i < overs.size() ? overs.get(i) : 0;
            if (weave == 0 && over <= 0) continue;
            ArtifactGenome.Affix a = affixes.get(i);
            SeededRandom r = new SeededRandom(g.seed()).fork("over:" + i);
            List<Double> rolls = new ArrayList<>();
            for (double roll : a.rolls()) {
                for (int k = 0; k < over; k++) roll = Math.max(roll, Math.round(r.nextDouble() * 1000) / 1000.0);
                rolls.add(com.jams.relicforge.core.workshop.Weave.apply(roll, weave));
            }
            affixes.set(i, new ArtifactGenome.Affix(a.id(), a.element(), rolls));
        }
        if (flaws > 0) {
            List<ArtifactAffix> open = new ArrayList<>(pool.affixes().stream().filter(a -> a.flaw() && a.categories().contains(g.category())).toList());
            SeededRandom r = new SeededRandom(g.seed()).fork("flaws");
            for (int i = 0; i < flaws && !open.isEmpty(); i++) {
                ArtifactAffix a = r.pick(open);
                open.remove(a);
                affixes.add(new ArtifactGenome.Affix(a.id(), "", rolls(r, a.stats().size())));
            }
        }
        return g.withAffixes(affixes);
    }

    /**
     * A roll after inscription: a clean rune (strength 1) lifts it a third of the way to the top of
     * its range, a sloppy one (0) drops it by a fifth; 0.5 leaves it nearly where it was.
     */
    public static double inscribe(double roll, double strength) {
        double s = Math.max(0, Math.min(1, strength));
        double out = s >= 0.5 ? roll + (1 - roll) * (s - 0.5) * 2 / 3 : roll - roll * (0.5 - s) * 2 / 5;
        return Math.round(Math.max(0, Math.min(1, out)) * 1000) / 1000.0;
    }

    private static List<Double> rolls(SeededRandom r, int n) {
        List<Double> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(Math.round(r.nextDouble() * 1000) / 1000.0);
        return out;
    }

    private List<ArtifactBase> bases(ArtifactKind k, Rarity r, Request req) {
        // rf750: a cast piece's mold names its base and its metal names its material; the rank comes later, from the Soul Font.
        boolean named = req.source() == Source.FORGE && req.base() != null;
        return pool.bases(k).stream().filter(b -> named || r.atLeast(b.minRarity()))
                .filter(b -> req.base() == null || b.id().equals(req.base())).toList();
    }

    private List<ArtifactMaterial> materials(ArtifactKind k, Rarity r, Request req) {
        return pool.materials().stream()
                .filter(m -> m.fits(k) && (req.source() == Source.FORGE && req.material() != null || r.atLeast(m.minRarity())))
                .filter(m -> req.material() == null || m.id().equals(req.material()))
                .filter(m -> req.source() == Source.FORGE || req.material() != null || m.sources().contains(req.source().id()))
                .toList();
    }
}
