package com.jams.relicforge.core.fusion;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.Provenance;
import com.jams.relicforge.core.generation.RelicComposer;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.Roles;
import com.jams.relicforge.core.rune.works.GrandRules;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.ToIntFunction;

/**
 * A relic rising one rank at the Apotheosis Engine (design fabled-mythic/apotheosis-engine, Jams 2A): it keeps everything
 * it has (its delivery, roles, every entry, its level, name and signature), and only the slots its new rank opens are
 * rolled, fresh, leaning towards the entries the relics poured into the crucible carried. So the rank is certain and the
 * roll is still a gamble. Its rank traits (a Fabled relic's price, a Mythic's calamity) come as forging gives them.
 */
public final class Ascension {
    private Ascension() {}

    /**
     * {@code g} one rank up, or null when it can't rise (below Rare, or Mythic already).
     *
     * @param lean what the fed relics carried ("axis:id" and "origin:x" to how many carried it; GrandRules.readLean)
     * @param salt this rising's own roll (the same relic and lean rising twice needn't come out the same)
     */
    public static RelicGenome ascend(RelicGenome g, Map<String, Integer> lean, long salt, AxisPool pool) {
        Rarity to = GrandRules.ascendsTo(g.rarity());
        if (to == null) return null;
        return rise(g, to, to.payloadSlots, to.motifSlots, to.modifierSlots, to.elementSlots, lean, salt, pool, false);
    }

    /**
     * A Mythic made Transcendent (core.rank.Transcendence): the same rising, at Mythic, into Transcendent's slot counts,
     * and its rank traits kept and marked. Null when {@code g} isn't a plain Mythic.
     */
    public static RelicGenome transcend(RelicGenome g, Map<String, Integer> lean, long salt, AxisPool pool) {
        if (g.rarity() != Rarity.MYTHIC || g.rank().transcendent()) return null;
        return rise(g, Rarity.MYTHIC, com.jams.relicforge.core.rank.Transcendence.slots(AxisType.PAYLOAD),
                com.jams.relicforge.core.rank.Transcendence.slots(AxisType.MOTIF), com.jams.relicforge.core.rank.Transcendence.slots(AxisType.MODIFIER),
                com.jams.relicforge.core.rank.Transcendence.slots(AxisType.ELEMENT), lean, salt, pool, true);
    }

    private static RelicGenome rise(RelicGenome g, Rarity to, int payloadSlots, int motifSlots, int modifierSlots, int elementSlots,
                                    Map<String, Integer> lean, long salt, AxisPool pool, boolean transcend) {
        RelicComposer composer = new RelicComposer(pool);
        SeededRandom rng = new SeededRandom(Seeds.combine(g.seed(), salt)).fork(transcend ? "transcendence" : "apotheosis");
        Set<String> origins = new TreeSet<>(Provenance.originsOf(g, pool));
        for (String k : lean.keySet()) if (k.startsWith("origin:")) origins.add(k.substring("origin:".length()));

        // What the relic already is, built up in the order its entries are checked (core.relic.Coherence), so each new pick
        // fits what comes before it; and nothing new may shut out a shift it will gain at level 5 or 10.
        Set<String> tags = new LinkedHashSet<>();
        pool.get(AxisType.DELIVERY, g.delivery()).ifPresent(e -> tags.addAll(e.provides()));
        if (g.hasForm()) pool.get(AxisType.FORM, g.form()).ifPresent(e -> tags.addAll(e.provides()));
        for (String r : g.roles()) pool.get(AxisType.ROLE, r).ifPresent(e -> tags.addAll(e.provides()));
        if (!g.trigger().isEmpty()) pool.get(AxisType.TRIGGER, g.trigger()).ifPresent(e -> tags.addAll(e.provides()));
        if (!g.boon().isEmpty()) pool.get(AxisType.BOON, g.boon()).ifPresent(e -> tags.addAll(e.provides()));
        Set<String> shut = new java.util.HashSet<>();
        for (com.jams.relicforge.core.relic.Mutation m : g.dormant()) {
            if (m.kind() == com.jams.relicforge.core.relic.Mutation.Kind.ADD_ENTRY && m.axis() != null) {
                pool.get(m.axis(), m.entryId()).ifPresent(e -> shut.addAll(e.excludes()));
            }
        }

        // Nor may a new payload or motif shut out a motif or modifier the relic already has (they're checked after it).
        for (String id : g.motifs()) pool.get(AxisType.MOTIF, id).ifPresent(e -> shut.addAll(e.excludes()));
        for (String id : g.modifiers()) pool.get(AxisType.MODIFIER, id).ifPresent(e -> shut.addAll(e.excludes()));

        List<String> payloads = new ArrayList<>(g.payloads()), motifs = new ArrayList<>(g.motifs()),
                modifiers = new ArrayList<>(g.modifiers()), elements = new ArrayList<>(g.elements());
        // Nor may a new pick provide what an entry checked after it already excludes (a payload against a kept motif).
        Set<String> shutByModifiers = new java.util.HashSet<>(shut), shutByLater = new java.util.HashSet<>(shut);
        for (String id : modifiers) pool.get(AxisType.MODIFIER, id).ifPresent(e -> shutByModifiers.addAll(e.excludes()));
        shutByLater.addAll(shutByModifiers);
        for (String id : motifs) pool.get(AxisType.MOTIF, id).ifPresent(e -> shutByLater.addAll(e.excludes()));
        tags.addAll(composer.tagsOf(AxisType.PAYLOAD, payloads));
        if (Roles.needsDelivery(g.roles())) {
            composer.fill(pool.entries(AxisType.PAYLOAD), to, tags, payloads, payloadSlots, rng.fork("payload"),
                    weight(AxisType.PAYLOAD, lean, origins, shutByLater));
            tags.addAll(composer.tagsOf(AxisType.MOTIF, motifs));
            composer.fill(pool.entries(AxisType.MOTIF), to, tags, motifs, motifSlots, rng.fork("motif"),
                    weight(AxisType.MOTIF, lean, origins, shutByModifiers));
            tags.addAll(composer.tagsOf(AxisType.MODIFIER, modifiers));
            composer.fill(pool.entries(AxisType.MODIFIER), to, tags, modifiers, modifierSlots, rng.fork("modifier"),
                    weight(AxisType.MODIFIER, lean, origins, shut));
        } else {
            // A pure passive gains only what changes its boon, as forging gives it.
            tags.add(Roles.PASSIVE_ONLY);
            tags.addAll(composer.tagsOf(AxisType.MOTIF, motifs));
            composer.fillBoonMotifs(pool.entries(AxisType.MOTIF), to, tags, motifs, rng.fork("boon_motif"),
                    weight(AxisType.MOTIF, lean, origins, shut));
            tags.addAll(composer.tagsOf(AxisType.MODIFIER, modifiers));
            composer.fillPassiveModifiers(pool.entries(AxisType.MODIFIER), to, tags, modifiers, modifierSlots, g.boon(),
                    rng.fork("modifier"), weight(AxisType.MODIFIER, lean, origins, shut));
        }
        tags.addAll(composer.tagsOf(AxisType.ELEMENT, elements));
        // Elements are never rolled fresh (as at the forge): a new element slot takes one the fed relics brought, or stays empty.
        List<AxisEntry> brought = new ArrayList<>();
        for (String k : lean.keySet()) {
            if (k.startsWith("element:")) pool.get(AxisType.ELEMENT, k.substring("element:".length())).ifPresent(brought::add);
        }
        composer.fill(brought, to, tags, elements, elementSlots, rng.fork("element"), weight(AxisType.ELEMENT, lean, origins, shut));

        com.jams.relicforge.core.rank.RankTraits rank = transcend ? g.rank().transcended()
                : com.jams.relicforge.core.rank.RankRules.inherit(List.of(g), Seeds.combine(g.seed(), salt), to, elements)
                        .withEvolution(g.rank().evolution()); // a boss evolution survives the Engine (Nether/End step 8)
        return new RelicGenome(g.seed(), to, g.level(), g.potency(), g.delivery(), g.form(), payloads, motifs, modifiers, elements,
                g.dormant(), g.lineage(), g.name(), g.roles(), g.trigger(), g.boon(), g.signature(), rank);
    }

    /**
     * An entry's pool weight, leaned by how many fed relics carried it; origin entries only where an origin was brought,
     * and none that gives a tag a dormant shift is shut out by ({@code shut}).
     */
    private static ToIntFunction<AxisEntry> weight(AxisType axis, Map<String, Integer> lean, Set<String> origins, Set<String> shut) {
        String prefix = axis.name().toLowerCase(java.util.Locale.ROOT) + ":";
        return Provenance.gate(e -> {
            for (String t : e.provides()) if (shut.contains(t)) return 0;
            return e.weight() * GrandRules.lean(lean.getOrDefault(prefix + e.id(), 0));
        }, origins);
    }

    /** The keys a fed relic adds to the lean: each of its entries ("axis:id") and origins ("origin:x"), once each. */
    public static Set<String> leanKeys(RelicGenome g, AxisPool pool) {
        Set<String> out = new TreeSet<>();
        for (String id : g.payloads()) out.add("payload:" + id);
        for (String id : g.activeMotifs()) out.add("motif:" + id);
        for (String id : g.activeModifiers()) out.add("modifier:" + id);
        for (String id : g.elements()) out.add("element:" + id);
        for (String o : Provenance.originsOf(g, pool)) out.add("origin:" + o);
        return out;
    }
}
