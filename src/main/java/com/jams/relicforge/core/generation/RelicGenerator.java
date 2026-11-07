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

    public AxisPool pool() {
        return composer.pool();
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
        return roll(rarity, seed, affinity, Set.of(), null);
    }

    /**
     * The Withheld Index (Q2 A): a level 1 relic that may roll the entries of {@code origins} at their own weight, as if
     * they were ordinary (a filed suite's, in its dimension). Nothing is built round them; with no origins this is
     * {@link #generate(Rarity, long, Set)}.
     */
    public RelicGenome generateAmong(Rarity rarity, long seed, Set<String> affinity, Set<String> origins) {
        return roll(rarity, seed, affinity, origins == null ? Set.of() : origins, null);
    }

    /** How often a cast relic that strikes something rolls its first payload from the damage payloads (Jams, 1A). */
    public static final double DAMAGE_LEAN = 2.0 / 3.0;

    /** A cast relic aimed at something (not one that only works on its caster). */
    static boolean strikes(List<String> roles, Set<String> tags) {
        return roles.contains(com.jams.relicforge.core.role.Roles.ACTIVE) && !tags.contains("self_only");
    }

    /** The payloads that hit: they provide "damage". */
    public static List<AxisEntry> damaging(List<AxisEntry> payloads) {
        List<AxisEntry> out = new ArrayList<>();
        for (AxisEntry e : payloads) if (e.provides().contains("damage")) out.add(e);
        return out;
    }

    /** How many reseeded tries {@link #generate(Rarity, long, Set, String)} makes to fit its origin entry in. */
    static final int ORIGIN_TRIES = 32;

    /**
     * Rolls a level 1 relic of {@code origin} (rf279, core.axis.Provenance), e.g. "relicforge:lobby" for a relic the
     * Custodian of the Lobby gives: it has at least one entry of that origin (a delivery, payload or motif, picked by
     * weight and built around like a Fabled lean), and the rest may roll that origin's entries too. Origin "" is
     * {@link #generate(Rarity, long, Set)}. If the rank is too low for every entry of the origin, none can join.
     */
    public RelicGenome generate(Rarity rarity, long seed, Set<String> affinity, String origin) {
        if (origin == null || origin.isEmpty()) return generate(rarity, seed, affinity);
        // rf281 (Jams, 94A): around its own entry, a level's relic may also roll the level's floor stock.
        String floor = com.jams.relicforge.core.axis.Provenance.floorOf(origin);
        Set<String> origins = floor.equals(origin) ? Set.of(origin) : Set.of(origin, floor);
        RelicGenome last = null;
        for (int k = 0; k < ORIGIN_TRIES; k++) {
            long s = k == 0 ? seed : Seeds.combine(seed, Seeds.ofString(origin + "#" + k));
            ToIntFunction<AxisEntry> weight = affinityWeight(affinity);
            List<AxisEntry> options = new ArrayList<>();
            for (AxisType axis : new AxisType[]{AxisType.DELIVERY, AxisType.PAYLOAD, AxisType.MOTIF}) {
                for (AxisEntry e : composer.pool().entries(axis)) {
                    if (origin.equals(e.origin()) && rarity.atLeast(e.minRarity())) options.add(e);
                }
            }
            AxisEntry lean = new SeededRandom(s).fork("provenance").pickWeighted(options, weight);
            if (lean == null) return roll(rarity, s, affinity, origins, null);
            last = roll(rarity, s, affinity, origins, lean);
            if (com.jams.relicforge.core.axis.Provenance.originsOf(last, composer.pool()).contains(origin)) return last;
        }
        return last;
    }

    /** How much likelier the one entry {@link #generateWith} is placing is than anything else on its axis. */
    static final int FAVOURED = 10_000;
    /** How much likelier a delivery {@link #generateWith}'s entry fits on is. */
    static final int FITTING = 100;

    /**
     * rf281: a level 1 relic built with exactly one origin entry, {@code entry}, on whatever axis it's on (a form, a boon,
     * a trigger and a modifier as well as a delivery, payload or motif), and no other: a Backrooms floor's Facsimiles carry
     * these (Jams, 90A), and Lost Property holds them. Reseeded until the entry fits (a boon needs a passive relic, a form
     * a conjured one); after {@link #ORIGIN_TRIES} tries the last roll is returned with or without it.
     */
    public RelicGenome generateWith(Rarity rarity, long seed, Set<String> affinity, AxisEntry entry) {
        ToIntFunction<AxisEntry> base = com.jams.relicforge.core.axis.Provenance.gate(affinityWeight(affinity), Set.of());
        // The relic is used the way the entry needs: a boon makes it passive, a trigger reactive, anything else cast.
        String role = entry.axis() == AxisType.BOON ? com.jams.relicforge.core.role.Roles.PASSIVE
                : entry.axis() == AxisType.TRIGGER ? com.jams.relicforge.core.role.Roles.REACTIVE : com.jams.relicforge.core.role.Roles.ACTIVE;
        // Deliveries it fits on are much likelier, and those it can't sit with all but gone (a conjured form's needs a
        // delivery it can ride, a landing payload one that lands).
        Set<String> needs = entry.axis() == AxisType.DELIVERY ? Set.of() : entry.requiresAny();
        Set<String> shuns = entry.axis() == AxisType.DELIVERY ? Set.of() : entry.excludes();
        // A motif or modifier that needs a tag a payload gives (report_card's stacks) leans on those payloads the same way.
        boolean viaPayload = entry.axis() == AxisType.MOTIF || entry.axis() == AxisType.MODIFIER;
        ToIntFunction<AxisEntry> fitted = e -> {
            int w = base.applyAsInt(e);
            if (w <= 0) return w;
            if (e.axis() == AxisType.PAYLOAD && viaPayload) {
                return !needs.isEmpty() && !java.util.Collections.disjoint(e.provides(), needs) ? w * FITTING : w;
            }
            if (e.axis() != AxisType.DELIVERY) return w;
            if (!java.util.Collections.disjoint(e.provides(), shuns)) return 1;
            return !needs.isEmpty() && !java.util.Collections.disjoint(e.provides(), needs) ? w * FITTING : w;
        };
        ToIntFunction<AxisEntry> weight = e -> e.axis() == entry.axis() && e.id().equals(entry.id())
                || e.axis() == AxisType.ROLE && e.id().equals(role) ? Math.max(1, e.weight()) * FAVOURED : fitted.applyAsInt(e);
        boolean leans = entry.axis() == AxisType.DELIVERY || entry.axis() == AxisType.PAYLOAD || entry.axis() == AxisType.MOTIF;
        RelicGenome last = null;
        for (int k = 0; k < ORIGIN_TRIES; k++) {
            long s = k == 0 ? seed : Seeds.combine(seed, Seeds.ofString(entry.id() + "#" + k));
            last = roll(rarity, s, affinity, Set.of(), leans ? entry : null, weight);
            if (com.jams.relicforge.core.axis.Provenance.originsOf(last, composer.pool()).contains(entry.origin())) return last;
        }
        return last;
    }

    private static ToIntFunction<AxisEntry> affinityWeight(Set<String> affinity) {
        return e -> e.weight() * (matches(e, affinity) ? AFFINITY_MULTIPLIER : 1);
    }

    /**
     * One roll. Origin entries weigh 0 unless their origin is in {@code origins} (so with none, the draws are exactly those
     * of a pool without them); {@code provenance}, if set, is placed first on its axis.
     */
    private RelicGenome roll(Rarity rarity, long seed, Set<String> affinity, Set<String> origins, AxisEntry provenance) {
        return roll(rarity, seed, affinity, origins, provenance,
                com.jams.relicforge.core.axis.Provenance.gate(affinityWeight(affinity), origins));
    }

    private RelicGenome roll(Rarity rarity, long seed, Set<String> affinity, Set<String> origins, AxisEntry provenance,
                             ToIntFunction<AxisEntry> weight) {
        AxisPool pool = composer.pool();
        SeededRandom rng = new SeededRandom(seed);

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
            // rf124: a Fabled relic may be built around a Fabled set piece (core.rank.RankRules).
            lean = com.jams.relicforge.core.rank.RankRules.fabledEntry(pool, rarity, deliveries, rng.fork("rank_lean"), origins);
            if (provenance != null) lean = null; // an origin's entry is what the relic is built around
            AxisEntry delivery = provenance != null && provenance.axis() == AxisType.DELIVERY && deliveries.contains(provenance) ? provenance
                    : lean != null && lean.axis() == AxisType.DELIVERY ? lean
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
            composer.placeLean(provenance, AxisType.PAYLOAD, rarity, tags, payloads);
            composer.placeLean(lean, AxisType.PAYLOAD, rarity, tags, payloads);
            // 2026-10-23 (damage payloads, Jams 1A): a cast relic that strikes something rolls its first payload from the
            // damage payloads two times in three, so most hit; a pure control or support relic is still there a third of the time.
            if (payloads.isEmpty() && strikes(roles, tags) && rng.fork("damage_lean").chance(DAMAGE_LEAN)) {
                composer.fill(damaging(pool.entries(AxisType.PAYLOAD)), rarity, tags, payloads, 1, rng.fork("damage_payload"), weight);
            }
            composer.fill(pool.entries(AxisType.PAYLOAD), rarity, tags, payloads, rarity.payloadSlots, rng.fork("payload"), weight);
            composer.placeLean(provenance, AxisType.MOTIF, rarity, tags, motifs);
            composer.placeLean(lean, AxisType.MOTIF, rarity, tags, motifs);
            composer.fill(pool.entries(AxisType.MOTIF), rarity, tags, motifs, rarity.motifSlots, rng.fork("motif"), weight);
            composer.fill(pool.entries(AxisType.MODIFIER), rarity, tags, modifiers, rarity.modifierSlots, rng.fork("modifier"), weight);
        } else {
            // A pure passive: no payloads, no motifs but its boon's own (the minimap's), and only the modifiers that change a boon.
            tags.add(com.jams.relicforge.core.role.Roles.PASSIVE_ONLY);
            composer.fillBoonMotifs(pool.entries(AxisType.MOTIF), rarity, tags, motifs, rng.fork("boon_motif"), weight);
            composer.fillPassiveModifiers(pool.entries(AxisType.MODIFIER), rarity, tags, modifiers, rarity.modifierSlots, boon,
                    rng.fork("modifier"), weight);
        }
        composer.fill(pool.entries(AxisType.ELEMENT), rarity, tags, elements, rarity.elementSlots, rng.fork("element"), weight);

        return composer.build(seed, rarity, 1, deliveryId, form, payloads, motifs, modifiers, elements, tags, List.of(), rng,
                roles, trigger, boon, com.jams.relicforge.core.rank.RankTraits.roll(seed, rarity, elements), origins);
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
        return fromShards(shards, rarityOverride, variant, "");
    }

    /**
     * Relic forging rework: as above, poured into a matrix that leans to {@code lean} (a delivery family, "" for none):
     * the lean joins the shards' affinity, so deliveries and parts that provide it are likelier.
     */
    public RelicGenome fromShards(Collection<Shard> shards, Rarity rarityOverride, int variant, String lean) {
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
        if (lean != null && !lean.isEmpty()) affinity.add(lean);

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
