package com.jams.relicforge.core.fusion;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.generation.RelicComposer;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Leveling;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Forges several relics into one. The result depends only on the multiset of inputs and the
 * world salt, never on input order or on the dial: the dial decides whether forging succeeds
 * (see {@link ForgeEvaluator}), not what comes out.
 *
 * Rules:
 *  - Rarity: the highest input rarity, promoted one rank if two or more inputs share that highest
 *    rarity. This matches the book: Uncommon + Uncommon gave a Rare (Bleach Blaze), and
 *    Common + Uncommon + Rare + Rare gave a Fabled (Hydrokinesis).
 *  - Level: average of the inputs, rounded down.
 *  - Each axis inherits entries from the inputs, favouring ones several inputs share, and only
 *    keeping entries that fit together. Slots left empty after promotion are rolled fresh.
 *  - Conjured results keep an input's form when it suits the delivery (a greataxe stays a greataxe).
 *  - Mutations already unlocked on an input count as inherited entries, so levelling pays off.
 */
public final class Fusion {
    public static final int MIN_INPUTS = 2;
    public static final int MAX_INPUTS = 5;

    private final RelicComposer composer;
    /** The fusion running now's bias, per thread (the client's guide bench fuses too). */
    private static final ThreadLocal<Bias> BIAS = new ThreadLocal<>();

    public Fusion(AxisPool pool) {
        this.composer = new RelicComposer(pool);
    }

    /** The highest input rarity (rf516: where a promotion that doesn't hold settles). */
    public static Rarity topRarity(List<RelicGenome> inputs) {
        Rarity top = Rarity.COMMON;
        for (RelicGenome g : inputs) if (g.rarity().atLeast(top)) top = g.rarity();
        return top;
    }

    /** The guide's fusion bench: the same rules on bare ranks. The highest of them. */
    public static Rarity topRank(List<Rarity> ranks) {
        Rarity top = Rarity.COMMON;
        for (Rarity r : ranks) if (r.atLeast(top)) top = r;
        return top;
    }

    /** What {@link #resultRarity} makes of relics of these ranks: the highest, one higher if two share it. */
    public static Rarity resultRank(List<Rarity> ranks) {
        Rarity top = topRank(ranks);
        int atTop = 0;
        for (Rarity r : ranks) if (r == top) atTop++;
        return atTop >= 2 ? top.promoted() : top;
    }

    /** Whether relics of these ranks are near enough to fuse (the Hearth's spread rule). */
    public static boolean closeEnough(List<Rarity> ranks) {
        int lo = 9, hi = -1;
        for (Rarity r : ranks) {
            lo = Math.min(lo, r.ordinal());
            hi = Math.max(hi, r.ordinal());
        }
        return hi - lo <= ForgeEvaluator.MAX_TIER_SPREAD;
    }

    public static Rarity resultRarity(List<RelicGenome> inputs) {
        Rarity top = Rarity.COMMON;
        for (RelicGenome g : inputs) if (g.rarity().atLeast(top)) top = g.rarity();
        int atTop = 0;
        for (RelicGenome g : inputs) if (g.rarity() == top) atTop++;
        return atTop >= 2 ? top.promoted() : top;
    }

    public static long resultSeed(List<RelicGenome> inputs, long worldSalt) {
        List<Long> seeds = new ArrayList<>();
        for (RelicGenome g : inputs) seeds.add(g.seed());
        return Seeds.combine(Seeds.combineUnordered(seeds), worldSalt);
    }

    /**
     * What the forge workshop changes about a fusion: the rarity (a Perfect forging promotes it, the
     * workshop's tier caps it; null keeps {@link #resultRarity}) and the delivery family the anvil
     * leaned it towards (a tag such as "projectile"; deliveries the inputs bring that provide it
     * are eight times likelier; "" for no lean).
     */
    public record Options(Rarity rarity, String deliveryLean, long keystone, boolean kindred) {
        public static final Options NONE = new Options(null, "");

        public Options {
            deliveryLean = deliveryLean == null ? "" : deliveryLean;
        }

        public Options(Rarity rarity, String deliveryLean) {
            this(rarity, deliveryLean, 0L, false);
        }
    }

    /**
     * Relic forging rework (R4 A, R17 A): how much more an inherited entry weighs. The keystone (the first relic dragged
     * into the kiln, by seed) doubles its own entries; a kindred fusion keeps every entry all its inputs share (a hundred
     * times the weight, so it is all but sure).
     */
    private static final class Bias {
        final List<RelicGenome> inputs;
        final RelicGenome keystone;
        final boolean kindred;

        Bias(List<RelicGenome> inputs, Options o) {
            this.inputs = inputs;
            RelicGenome k = null;
            if (o.keystone() != 0) for (RelicGenome g : inputs) if (g.seed() == o.keystone()) k = g;
            this.keystone = k;
            this.kindred = o.kindred();
        }

        int times(String id, int count, Function<RelicGenome, List<String>> getter) {
            int m = 1;
            if (keystone != null && getter.apply(keystone).contains(id)) m *= 2;
            if (kindred && count >= inputs.size()) m *= 100;
            return m;
        }
    }

    public RelicGenome fuse(List<RelicGenome> unsortedInputs, long worldSalt) {
        return fuse(unsortedInputs, worldSalt, Options.NONE);
    }

    public RelicGenome fuse(List<RelicGenome> unsortedInputs, long worldSalt, Options options) {
        try {
            return fuseBiased(unsortedInputs, worldSalt, options);
        } finally {
            BIAS.remove();
        }
    }

    private RelicGenome fuseBiased(List<RelicGenome> unsortedInputs, long worldSalt, Options options) {
        if (unsortedInputs.size() < MIN_INPUTS || unsortedInputs.size() > MAX_INPUTS) {
            throw new IllegalArgumentException("forging takes " + MIN_INPUTS + " to " + MAX_INPUTS + " relics");
        }
        // Canonical order so the result never depends on slot order.
        List<RelicGenome> inputs = new ArrayList<>(unsortedInputs);
        inputs.sort(Comparator.comparingLong(RelicGenome::seed));

        AxisPool pool = composer.pool();
        long seed = resultSeed(inputs, worldSalt);
        SeededRandom rng = new SeededRandom(seed);
        Rarity rarity = options.rarity() != null ? options.rarity() : resultRarity(inputs);
        Bias bias = new Bias(inputs, options);
        BIAS.set(bias);
        List<Integer> levels = new ArrayList<>();
        for (RelicGenome g : inputs) levels.add(g.level());
        int level = Leveling.fusedLevel(levels);
        // rf279: fresh picks may take an origin's entries only if an input carries that origin (Jams, 84C);
        // inherited entries come as they are.
        Set<String> origins = new java.util.TreeSet<>();
        for (RelicGenome g : inputs) origins.addAll(com.jams.relicforge.core.axis.Provenance.originsOf(g, pool));
        java.util.function.ToIntFunction<AxisEntry> freshWeight = com.jams.relicforge.core.axis.Provenance.gate(AxisEntry::weight, origins);

        // Roles: the inputs' most common role leads; from Rare up, a second role among the inputs that can
        // share a relic with it comes along too (mixing roles is how forging makes hybrids).
        List<String> roles = inheritRoles(inputs, rarity);
        boolean delivered = com.jams.relicforge.core.role.Roles.needsDelivery(roles);
        Set<String> roleTags = new LinkedHashSet<>();
        for (String r : roles) pool.get(AxisType.ROLE, r).ifPresent(e -> roleTags.addAll(e.provides()));

        Set<String> tags = new LinkedHashSet<>();
        String deliveryId = "";
        String form = "";
        AxisEntry lean = null;
        if (delivered) {
            // Delivery: one of the inputs', weighted by how many inputs share it (and fit for the roles).
            Map<String, Integer> deliveryCounts = count(inputs, g -> g.hasDelivery() ? List.of(g.delivery()) : List.of());
            List<AxisEntry> deliveryCandidates = new ArrayList<>();
            for (String id : deliveryCounts.keySet()) {
                pool.get(AxisType.DELIVERY, id).filter(e -> RelicComposer.deliveryFitsRoles(e, roles)).ifPresent(deliveryCandidates::add);
            }
            String leanTag = options.deliveryLean();
            AxisEntry delivery = rng.fork("delivery").pickWeighted(deliveryCandidates,
                    e -> deliveryCounts.get(e.id()) * (!leanTag.isEmpty() && e.provides().contains(leanTag) ? 8 : 1)
                            * bias.times(e.id(), deliveryCounts.get(e.id()), g -> g.hasDelivery() ? List.of(g.delivery()) : List.of()));
            if (delivery == null) {
                // No input brings one the roles allow (passives forged into something reactive): roll one.
                List<AxisEntry> fresh = new ArrayList<>();
                for (AxisEntry e : pool.entries(AxisType.DELIVERY)) {
                    if (e.fits(rarity, Set.of()) && RelicComposer.deliveryFitsRoles(e, roles)) fresh.add(e);
                }
                delivery = rng.fork("fresh_delivery").pickWeighted(fresh, freshWeight);
            }
            if (delivery == null) throw new IllegalStateException("inputs have no known delivery");
            // rf124: a Fabled result none of whose inputs brings a Fabled entry may rise to one (core.rank.RankRules).
            if (!inputsBringFabled(inputs)) {
                List<AxisEntry> fitting = new ArrayList<>();
                for (AxisEntry e : pool.entries(AxisType.DELIVERY)) {
                    if (e.fits(rarity, Set.of()) && RelicComposer.deliveryFitsRoles(e, roles)
                            && com.jams.relicforge.core.axis.Provenance.allowed(e, origins)) fitting.add(e);
                }
                lean = com.jams.relicforge.core.rank.RankRules.fabledEntry(pool, rarity, fitting, rng.fork("rank_lean"), origins);
                if (lean != null && lean.axis() == AxisType.DELIVERY) delivery = lean;
            }
            deliveryId = delivery.id();
            tags.addAll(delivery.provides());
            // Form: an input's form if it suits the delivery (shared forms favoured), otherwise a fresh one.
            if (tags.contains("conjured") || tags.contains("orbiting")) {
                List<String> forms = inherit(AxisType.FORM, count(inputs, g -> g.hasForm() ? List.of(g.form()) : List.of()),
                        rarity, tags, 1, rng.fork("form"), true, origins);
                form = forms.isEmpty() ? "" : forms.get(0);
            }
        }
        tags.addAll(roleTags);
        String trigger = "", boon = "";
        if (roles.contains(com.jams.relicforge.core.role.Roles.REACTIVE)) {
            List<String> t = inherit(AxisType.TRIGGER, count(inputs, g -> g.trigger().isEmpty() ? List.of() : List.of(g.trigger())),
                    rarity, tags, 1, rng.fork("trigger"), true, origins);
            trigger = t.isEmpty() ? "" : t.get(0);
        }
        if (roles.contains(com.jams.relicforge.core.role.Roles.PASSIVE)) {
            List<String> b = inherit(AxisType.BOON, count(inputs, g -> g.boon().isEmpty() ? List.of() : List.of(g.boon())),
                    rarity, tags, 1, rng.fork("boon"), true, origins);
            boon = b.isEmpty() ? "" : b.get(0);
        }
        List<String> payloads = List.of(), motifs = List.of(), modifiers;
        if (delivered) {
            // rf124: the Fabled lean's payload or motif takes its slot first, so what's inherited around it fits it.
            List<String> leanPayload = leanFirst(lean, AxisType.PAYLOAD, rarity, tags);
            payloads = withRest(leanPayload, inherit(AxisType.PAYLOAD, count(inputs, RelicGenome::payloads), rarity, tags,
                    rarity.payloadSlots - leanPayload.size(), rng.fork("payload"), true, origins));
            List<String> leanMotif = leanFirst(lean, AxisType.MOTIF, rarity, tags);
            motifs = withRest(leanMotif, inherit(AxisType.MOTIF, count(inputs, RelicGenome::activeMotifs), rarity, tags,
                    rarity.motifSlots - leanMotif.size(), rng.fork("motif"), true, origins));
            modifiers = inherit(AxisType.MODIFIER, count(inputs, RelicGenome::activeModifiers), rarity, tags, rarity.modifierSlots, rng.fork("modifier"), true, origins);
        } else {
            // A pure passive keeps only the modifiers that change its boon: the inputs' first, then fresh ones.
            tags.add(com.jams.relicforge.core.role.Roles.PASSIVE_ONLY);
            Map<String, Integer> counts = count(inputs, RelicGenome::activeModifiers);
            List<AxisEntry> inherited = new ArrayList<>();
            for (String id : counts.keySet()) pool.get(AxisType.MODIFIER, id).ifPresent(inherited::add);
            // ...and only its boon's own motifs (the minimap's): the inputs' first, then fresh ones.
            Map<String, Integer> motifCounts = count(inputs, RelicGenome::activeMotifs);
            List<AxisEntry> inheritedMotifs = new ArrayList<>();
            for (String id : motifCounts.keySet()) pool.get(AxisType.MOTIF, id).ifPresent(inheritedMotifs::add);
            List<String> boonMotifs = new ArrayList<>();
            composer.fillBoonMotifs(inheritedMotifs, rarity, tags, boonMotifs, rng.fork("boon_motif"),
                    e -> motifCounts.get(e.id()) * motifCounts.get(e.id()) * 10 * bias.times(e.id(), motifCounts.get(e.id()), RelicGenome::activeMotifs));
            composer.fillBoonMotifs(pool.entries(AxisType.MOTIF), rarity, tags, boonMotifs, rng.fork("boon_motif_fresh"), freshWeight);
            motifs = boonMotifs;
            modifiers = new ArrayList<>();
            composer.fillPassiveModifiers(inherited, rarity, tags, modifiers, rarity.modifierSlots, boon, rng.fork("modifier"),
                    e -> counts.get(e.id()) * counts.get(e.id()) * 10 * bias.times(e.id(), counts.get(e.id()), RelicGenome::activeModifiers));
            composer.fillPassiveModifiers(pool.entries(AxisType.MODIFIER), rarity, tags, modifiers, rarity.modifierSlots, boon,
                    rng.fork("modifier_fresh"), freshWeight);
        }
        List<String> elements = inherit(AxisType.ELEMENT, count(inputs, RelicGenome::elements), rarity, tags, rarity.elementSlots, rng.fork("element"), false, origins);

        List<Long> lineage = new ArrayList<>();
        for (RelicGenome g : inputs) lineage.add(g.seed());
        return composer.build(seed, rarity, level, deliveryId, form, payloads, motifs, modifiers, elements, tags, lineage, rng,
                roles, trigger, boon, com.jams.relicforge.core.rank.RankRules.inherit(inputs, seed, rarity, elements), origins);
    }

    /** Whether any input already carries a Fabled-pool delivery, payload or motif (rf124). */
    private boolean inputsBringFabled(List<RelicGenome> inputs) {
        AxisPool pool = composer.pool();
        for (RelicGenome g : inputs) {
            if (com.jams.relicforge.core.rank.RankRules.anyFabled(pool, AxisType.DELIVERY, List.of(g.delivery()))
                    || com.jams.relicforge.core.rank.RankRules.anyFabled(pool, AxisType.PAYLOAD, g.payloads())
                    || com.jams.relicforge.core.rank.RankRules.anyFabled(pool, AxisType.MOTIF, g.activeMotifs())) return true;
        }
        return false;
    }

    /** The Fabled lean, if it is of this axis and fits: it goes first (rf124). */
    private static List<String> leanFirst(AxisEntry lean, AxisType axis, Rarity rarity, Set<String> tags) {
        if (lean == null || lean.axis() != axis || !lean.fits(rarity, tags)) return List.of();
        tags.addAll(lean.provides());
        return List.of(lean.id());
    }

    private static List<String> withRest(List<String> first, List<String> rest) {
        if (first.isEmpty()) return rest;
        List<String> out = new ArrayList<>(first);
        for (String id : rest) if (!out.contains(id)) out.add(id);
        return out;
    }

    /**
     * The roles a forged relic takes: the most common among the inputs (ties to the earliest in the
     * canonical order) and, from Rare up, the most common other one that can share a relic with it.
     */
    static List<String> inheritRoles(List<RelicGenome> inputs, Rarity rarity) {
        Map<String, Integer> counts = count(inputs, RelicGenome::roles);
        String first = null;
        for (Map.Entry<String, Integer> e : counts.entrySet()) if (first == null || e.getValue() > counts.get(first)) first = e.getKey();
        if (first == null) return com.jams.relicforge.core.role.Roles.DEFAULT;
        List<String> out = new ArrayList<>(List.of(first));
        if (rarity.atLeast(Rarity.RARE)) {
            String second = null;
            for (Map.Entry<String, Integer> e : counts.entrySet()) {
                if (!com.jams.relicforge.core.role.Roles.compatible(first, e.getKey())) continue;
                if (second == null || e.getValue() > counts.get(second)) second = e.getKey();
            }
            if (second != null) out.add(second);
        }
        return List.copyOf(out);
    }

    private List<String> inherit(AxisType axis, Map<String, Integer> counts, Rarity rarity, Set<String> tags,
                                 int slots, SeededRandom rng, boolean fillFresh, Set<String> origins) {
        AxisPool pool = composer.pool();
        List<AxisEntry> inherited = new ArrayList<>();
        for (String id : counts.keySet()) pool.get(axis, id).ifPresent(inherited::add);

        List<String> chosen = new ArrayList<>();
        // Shared entries dominate: weight grows with the square of how many inputs carry it.
        Function<RelicGenome, List<String>> getter = getter(axis);
        composer.fill(inherited, rarity, tags, chosen, slots, rng.fork("inherit"),
                e -> counts.get(e.id()) * counts.get(e.id()) * 10 * (BIAS.get() == null ? 1 : BIAS.get().times(e.id(), counts.get(e.id()), getter)));
        if (fillFresh) {
            composer.fill(pool.entries(axis), rarity, tags, chosen, slots, rng.fork("fresh"),
                    com.jams.relicforge.core.axis.Provenance.gate(AxisEntry::weight, origins));
        }
        return chosen;
    }

    /** What an axis reads off an input relic, for the keystone's bias. */
    private static Function<RelicGenome, List<String>> getter(AxisType axis) {
        return switch (axis) {
            case FORM -> g -> g.hasForm() ? List.of(g.form()) : List.of();
            case TRIGGER -> g -> g.trigger().isEmpty() ? List.of() : List.of(g.trigger());
            case BOON -> g -> g.boon().isEmpty() ? List.of() : List.of(g.boon());
            case PAYLOAD -> RelicGenome::payloads;
            case MOTIF -> RelicGenome::activeMotifs;
            case MODIFIER -> RelicGenome::activeModifiers;
            case ELEMENT -> RelicGenome::elements;
            default -> g -> List.of();
        };
    }

    /** Occurrence counts in a stable order: first appearance across the canonically sorted inputs. */
    private static Map<String, Integer> count(List<RelicGenome> inputs, Function<RelicGenome, List<String>> getter) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (RelicGenome g : inputs) for (String id : getter.apply(g)) counts.merge(id, 1, Integer::sum);
        return counts;
    }
}
