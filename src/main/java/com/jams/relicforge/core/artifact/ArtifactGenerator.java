package com.jams.relicforge.core.artifact;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.stats.Stats;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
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
        BEARER, FACSIMILE, MUTANT, FORGE;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * What to roll. Null fields are rolled.
     */
    public record Request(Rarity rarity, Source source, ArtifactCategory category, ArtifactKind kind, Quality quality, String material) {
        public static Request of(Rarity rarity, Source source) {
            return new Request(rarity, source, null, null, null, null);
        }

        public Request kind(ArtifactKind k) {
            return new Request(rarity, source, category, k, quality, material);
        }

        public Request category(ArtifactCategory c) {
            return new Request(rarity, source, c, kind, quality, material);
        }

        public Request quality(Quality q) {
            return new Request(rarity, source, category, kind, q, material);
        }

        public Request material(String m) {
            return new Request(rarity, source, category, kind, quality, m);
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
            if (!bases(k, rarity).isEmpty() && !materials(k, rarity, req).isEmpty()) feasible.add(k);
        }
        if (feasible.isEmpty()) return Optional.empty();
        SeededRandom kr = root.fork("kind");
        ArtifactCategory cat = kr.pickWeighted(List.of(ArtifactCategory.values()),
                c -> feasible.stream().anyMatch(k -> k.category == c) ? c.weight : 0);
        ArtifactKind kind = kr.pick(feasible.stream().filter(k -> k.category == cat).toList());

        ArtifactBase base = root.fork("base").pickWeighted(bases(kind, rarity), ArtifactBase::weight);
        ArtifactMaterial material = root.fork("material").pickWeighted(materials(kind, rarity, req), ArtifactMaterial::weight);
        if (base == null || material == null) return Optional.empty();

        String element = "";
        if (material.elemental()) {
            SeededRandom er = root.fork("element");
            List<String> options = material.elements().contains("*") ? Stats.ELEMENTS : material.elements();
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

    private List<ArtifactGenome.Affix> affixes(SeededRandom r, ArtifactKind kind, Rarity rarity, int slots, String element) {
        List<ArtifactAffix> open = new ArrayList<>(pool.affixes().stream().filter(a -> a.fits(kind, rarity)).toList());
        List<ArtifactGenome.Affix> out = new ArrayList<>();
        Set<String> taken = new HashSet<>();
        for (int i = 0; i < slots && !open.isEmpty(); i++) {
            ArtifactAffix a = r.pickWeighted(open, ArtifactAffix::weight);
            if (a == null) break;
            open.remove(a);
            if (!taken.add(a.id())) continue;
            String e = a.elemental() ? (element.isEmpty() ? r.pick(Stats.ELEMENTS) : element) : "";
            out.add(new ArtifactGenome.Affix(a.id(), e, rolls(r, a.stats().size())));
        }
        return out;
    }

    private static List<Double> rolls(SeededRandom r, int n) {
        List<Double> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(Math.round(r.nextDouble() * 1000) / 1000.0);
        return out;
    }

    private List<ArtifactBase> bases(ArtifactKind k, Rarity r) {
        return pool.bases(k).stream().filter(b -> r.atLeast(b.minRarity())).toList();
    }

    private List<ArtifactMaterial> materials(ArtifactKind k, Rarity r, Request req) {
        return pool.materials().stream()
                .filter(m -> m.fits(k) && r.atLeast(m.minRarity()))
                .filter(m -> req.material() == null || m.id().equals(req.material()))
                .filter(m -> req.source() == Source.FORGE || req.material() != null || m.sources().contains(req.source().id()))
                .toList();
    }
}
