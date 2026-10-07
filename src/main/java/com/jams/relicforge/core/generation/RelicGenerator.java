package com.jams.relicforge.core.generation;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;

/** Rolls brand-new relics: from a raw seed, or from a stack of ten shards. */
public final class RelicGenerator {
    public static final int SHARDS_PER_RELIC = 10;
    /** How much an affinity match multiplies an entry's weight. */
    public static final int AFFINITY_MULTIPLIER = 3;

    private final RelicComposer composer;

    public RelicGenerator(AxisPool pool) {
        this.composer = new RelicComposer(pool);
    }

    /**
     * A shard as the generator sees it.
     *
     * @param seed     rolled when the shard dropped
     * @param rarity   rank of relic this shard contributes to
     * @param affinity tags inherited from the creature that dropped it, e.g. "element:fire", "projectile"
     */
    public record Shard(long seed, Rarity rarity, Set<String> affinity) {
        public Shard {
            affinity = Set.copyOf(affinity);
        }
    }

    /**
     * Rolls a level 1 relic. Entries whose id or tags match {@code affinity} are
     * {@link #AFFINITY_MULTIPLIER}x more likely.
     */
    public RelicGenome generate(Rarity rarity, long seed, Set<String> affinity) {
        AxisPool pool = composer.pool();
        SeededRandom rng = new SeededRandom(seed);
        ToIntFunction<AxisEntry> weight = e -> e.weight() * (matches(e, affinity) ? AFFINITY_MULTIPLIER : 1);

        // How it's used comes first (core.role.Roles): most relics are cast; some fire by themselves, some are always on.
        Set<String> roleTags = new LinkedHashSet<>();
        List<String> roles = composer.rollRoles(rarity, roleTags, rng.fork("role"), weight);
        boolean delivered = com.jams.relicforge.core.role.Roles.needsDelivery(roles);

        Set<String> tags = new LinkedHashSet<>();
        String deliveryId = "";
        String form = "";
        AxisEntry lean = null;
        if (delivered) {
            List<AxisEntry> deliveries = new ArrayList<>();
            for (AxisEntry e : pool.entries(AxisType.DELIVERY)) {
                if (e.fits(rarity, Set.of()) && RelicComposer.deliveryFitsRoles(e, roles)) deliveries.add(e);
            }
            // rf118: a Fabled relic may be built around a Fabled set piece (core.rank.RankRules).
            lean = com.jams.relicforge.core.rank.RankRules.fabledEntry(pool, rarity, deliveries, rng.fork("rank_lean"));
            AxisEntry delivery = lean != null && lean.axis() == AxisType.DELIVERY ? lean
                    : rng.fork("delivery").pickWeighted(deliveries, weight);
            if (delivery == null) throw new IllegalStateException("no delivery available for " + rarity.id());
            deliveryId = delivery.id();
            tags.addAll(delivery.provides());
            form = composer.rollForm(rarity, tags, rng.fork("form"), weight);
        }
        tags.addAll(roleTags);
        String trigger = roles.contains(com.jams.relicforge.core.role.Roles.REACTIVE)
                ? composer.rollOne(AxisType.TRIGGER, rarity, tags, rng.fork("trigger"), weight) : "";
        String boon = roles.contains(com.jams.relicforge.core.role.Roles.PASSIVE)
                ? composer.rollOne(AxisType.BOON, rarity, tags, rng.fork("boon"), weight) : "";
        List<String> payloads = new ArrayList<>();
        List<String> motifs = new ArrayList<>();
        List<String> modifiers = new ArrayList<>();
        List<String> elements = new ArrayList<>();
        if (delivered) {
            composer.placeLean(lean, AxisType.PAYLOAD, rarity, tags, payloads);
            composer.fill(pool.entries(AxisType.PAYLOAD), rarity, tags, payloads, rarity.payloadSlots, rng.fork("payload"), weight);
            composer.placeLean(lean, AxisType.MOTIF, rarity, tags, motifs);
            composer.fill(pool.entries(AxisType.MOTIF), rarity, tags, motifs, rarity.motifSlots, rng.fork("motif"), weight);
            composer.fill(pool.entries(AxisType.MODIFIER), rarity, tags, modifiers, rarity.modifierSlots, rng.fork("modifier"), weight);
        } else {
            // A pure passive: no payloads or motifs, and only the modifiers that change a boon.
            tags.add(com.jams.relicforge.core.role.Roles.PASSIVE_ONLY);
            composer.fillPassiveModifiers(pool.entries(AxisType.MODIFIER), rarity, tags, modifiers, rarity.modifierSlots, boon,
                    rng.fork("modifier"), weight);
        }
        composer.fill(pool.entries(AxisType.ELEMENT), rarity, tags, elements, rarity.elementSlots, rng.fork("element"), weight);

        return composer.build(seed, rarity, 1, deliveryId, form, payloads, motifs, modifiers, elements, tags, List.of(), rng,
                roles, trigger, boon);
    }

    /**
     * Combines exactly {@link #SHARDS_PER_RELIC} shards of one rarity into a relic of that rarity.
     * The seed comes from all shard seeds (order-independent) and the affinity is the three tags
     * most common across the shards, so farming one creature type steers the result.
     */
    public RelicGenome fromShards(Collection<Shard> shards) {
        return fromShards(shards, null, 0);
    }

    /**
     * As {@link #fromShards(Collection)}, for the forge workshop: {@code rarity} replaces the shards'
     * (a Perfect forging promotes it, the tier caps it; null keeps it), and {@code variant} (0 for
     * the plain result) salts the seed, so the inscription table can offer a few candidates.
     */
    public RelicGenome fromShards(Collection<Shard> shards, Rarity rarityOverride, int variant) {
        if (shards.size() != SHARDS_PER_RELIC) {
            throw new IllegalArgumentException("need exactly " + SHARDS_PER_RELIC + " shards, got " + shards.size());
        }
        Rarity rarity = null;
        List<Long> seeds = new ArrayList<>();
        Map<String, Integer> tagCounts = new HashMap<>();
        for (Shard s : shards) {
            if (rarity == null) rarity = s.rarity();
            else if (rarity != s.rarity()) throw new IllegalArgumentException("shards must share a rarity");
            seeds.add(s.seed());
            for (String t : s.affinity()) tagCounts.merge(t, 1, Integer::sum);
        }
        List<Map.Entry<String, Integer>> ranked = new ArrayList<>(tagCounts.entrySet());
        ranked.sort(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()));
        Set<String> affinity = new LinkedHashSet<>();
        for (int i = 0; i < Math.min(3, ranked.size()); i++) affinity.add(ranked.get(i).getKey());

        long seed = Seeds.combineUnordered(seeds);
        if (variant != 0) seed = Seeds.combine(seed, variant);
        return generate(rarityOverride != null ? rarityOverride : rarity, seed, affinity);
    }

    private static boolean matches(AxisEntry e, Set<String> affinity) {
        if (affinity.isEmpty()) return false;
        if (affinity.contains(e.id())) return true;
        for (String t : e.provides()) if (affinity.contains(t)) return true;
        return false;
    }
}
