package com.jams.relicforge.core.generation;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Leveling;
import com.jams.relicforge.core.relic.Mutation;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.ToIntFunction;

/**
 * Shared building blocks for rolling a relic from scratch and for forging one from inputs.
 * The rule everywhere: an entry may only join a relic if it {@link AxisEntry#fits fits} the
 * tags the relic has accumulated so far, so every relic is internally coherent.
 */
public final class RelicComposer {
    private final AxisPool pool;

    public RelicComposer(AxisPool pool) {
        this.pool = pool;
    }

    public AxisPool pool() {
        return pool;
    }

    /**
     * Adds entries from {@code candidates} to {@code chosen} until it holds {@code slots} entries or
     * nothing more fits. Each pick adds its tags to {@code tags}, so later picks see earlier ones.
     */
    public void fill(List<AxisEntry> candidates, Rarity rarity, Set<String> tags, List<String> chosen,
                     int slots, SeededRandom rng, ToIntFunction<AxisEntry> weight) {
        while (chosen.size() < slots) {
            List<AxisEntry> open = new ArrayList<>();
            for (AxisEntry e : candidates) {
                if (!chosen.contains(e.id()) && e.fits(rarity, tags)) open.add(e);
            }
            AxisEntry pick = rng.pickWeighted(open, weight);
            if (pick == null) return;
            chosen.add(pick.id());
            tags.addAll(pick.provides());
        }
    }

    /**
     * Puts a Fabled lean pick (rf124, core.rank.RankRules) first in its axis's list, if it is of that axis
     * and fits the relic so far, adding its tags.
     */
    public void placeLean(AxisEntry lean, AxisType axis, Rarity rarity, Set<String> tags, List<String> chosen) {
        if (lean == null || lean.axis() != axis || chosen.contains(lean.id()) || !lean.fits(rarity, tags)) return;
        chosen.add(0, lean.id());
        tags.addAll(lean.provides());
    }

    /** Tags contributed by a set of already chosen entries. */
    public Set<String> tagsOf(AxisType axis, Collection<String> ids) {
        Set<String> tags = new LinkedHashSet<>();
        for (String id : ids) pool.get(axis, id).ifPresent(e -> tags.addAll(e.provides()));
        return tags;
    }

    /** Rolls the two dormant shifts, one for level 5 and one for level 10. They never add an origin entry. */
    public List<Mutation> rollMutations(Rarity rarity, Set<String> tags, List<String> motifs,
                                        List<String> modifiers, SeededRandom rng) {
        return rollMutations(rarity, tags, motifs, modifiers, rng, Set.of());
    }

    /** As above; a shift may add an entry of one of {@code origins} (rf279: the origin the relic is being made with). */
    public List<Mutation> rollMutations(Rarity rarity, Set<String> tags, List<String> motifs,
                                        List<String> modifiers, SeededRandom rng, Set<String> origins) {
        ToIntFunction<AxisEntry> weight = com.jams.relicforge.core.axis.Provenance.gate(AxisEntry::weight, origins);
        List<Mutation> out = new ArrayList<>();
        Set<String> runningTags = new LinkedHashSet<>(tags);
        List<String> runningMotifs = new ArrayList<>(motifs);
        List<String> runningModifiers = new ArrayList<>(modifiers);
        boolean multiTargetable = runningTags.contains("projectile") || runningTags.contains("touch")
                || runningTags.contains("channel") || runningTags.contains("multi");

        // A pure passive has no targets to gain, and no motifs but its boon's own (the minimap's): its shifts make the
        // boon stronger or cheaper, or add one of those motifs.
        boolean passiveOnly = runningTags.contains(com.jams.relicforge.core.role.Roles.PASSIVE_ONLY);
        List<AxisEntry> boonMotifs = new ArrayList<>();
        if (passiveOnly) for (AxisEntry e : pool.entries(AxisType.MOTIF)) if (isBoonMotif(e)) boonMotifs.add(e);
        for (int level : new int[]{Leveling.FIRST_SHIFT, Leveling.SECOND_SHIFT}) {
            SeededRandom r = rng.fork("shift" + level);
            List<Mutation.Kind> kinds = List.of(Mutation.Kind.values());
            boolean motifToAdd = false;
            for (AxisEntry e : boonMotifs) if (!runningMotifs.contains(e.id()) && e.fits(rarity, runningTags)) motifToAdd = true;
            boolean canAdd = passiveOnly ? motifToAdd : true;
            Mutation.Kind kind = r.pickWeighted(kinds, k -> switch (k) {
                case ADD_ENTRY -> canAdd ? 4 : 0;
                case POTENCY -> 3;
                case EFFICIENCY -> 2;
                case EXTRA_TARGET -> multiTargetable && !passiveOnly ? 2 : 0;
            });

            Mutation m = null;
            if (kind == Mutation.Kind.ADD_ENTRY && passiveOnly) {
                List<String> picked = new ArrayList<>(runningMotifs);
                fill(boonMotifs, rarity, runningTags, picked, runningMotifs.size() + 1, r, weight);
                if (picked.size() > runningMotifs.size()) {
                    String id = picked.get(picked.size() - 1);
                    runningMotifs.add(id);
                    m = Mutation.addEntry(level, AxisType.MOTIF, id);
                }
            } else if (kind == Mutation.Kind.ADD_ENTRY) {
                boolean tryMotif = rarity.atLeast(Rarity.RARE) && r.chance(0.5);
                AxisType axis = tryMotif ? AxisType.MOTIF : AxisType.MODIFIER;
                List<String> existing = tryMotif ? runningMotifs : runningModifiers;
                List<String> picked = new ArrayList<>(existing);
                fill(pool.entries(axis), rarity, runningTags, picked, existing.size() + 1, r, weight);
                if (picked.size() > existing.size()) {
                    String id = picked.get(picked.size() - 1);
                    existing.add(id);
                    m = Mutation.addEntry(level, axis, id);
                }
            }
            if (m == null) {
                m = Mutation.simple(level, kind == Mutation.Kind.ADD_ENTRY ? Mutation.Kind.POTENCY : kind);
            }
            out.add(m);
        }
        return out;
    }

    /**
     * Rolls a form for a conjured delivery or an orbit: one whose kind tag ({@code wielded}, {@code hurled}, {@code orbiting}...)
     * is among {@code tags}. Adds the form's tags. Returns "" when the delivery takes no form.
     */
    public String rollForm(Rarity rarity, Set<String> tags, SeededRandom rng, ToIntFunction<AxisEntry> weight) {
        if (!tags.contains("conjured") && !tags.contains("orbiting")) return "";
        List<String> chosen = new ArrayList<>();
        fill(pool.entries(AxisType.FORM), rarity, tags, chosen, 1, rng, weight);
        return chosen.isEmpty() ? "" : chosen.get(0);
    }

    // --- roles ---------------------------------------------------------------------------------------

    /**
     * Rolls how a relic is used: one role by weight, and from Rare up perhaps a second one that can
     * share a relic with it (core.role.Roles). Adds the roles' tags to {@code tags}.
     */
    public List<String> rollRoles(Rarity rarity, Set<String> tags, SeededRandom rng, ToIntFunction<AxisEntry> weight) {
        List<AxisEntry> options = new ArrayList<>();
        for (AxisEntry e : pool.entries(AxisType.ROLE)) {
            if (com.jams.relicforge.core.role.Roles.ALL.contains(e.id()) && e.fits(rarity, tags)) options.add(e);
        }
        AxisEntry first = rng.pickWeighted(options, weight);
        if (first == null) return com.jams.relicforge.core.role.Roles.DEFAULT;
        List<String> roles = new ArrayList<>(List.of(first.id()));
        tags.addAll(first.provides());
        if (rng.chance(com.jams.relicforge.core.role.Roles.secondRoleChance(rarity))) {
            List<AxisEntry> second = new ArrayList<>();
            for (AxisEntry e : options) if (com.jams.relicforge.core.role.Roles.compatible(first.id(), e.id())) second.add(e);
            AxisEntry two = rng.pickWeighted(second, weight);
            if (two != null) {
                roles.add(two.id());
                tags.addAll(two.provides());
            }
        }
        return List.copyOf(roles);
    }

    /** Rolls one entry of {@code axis} that fits the relic so far ("" if none does), adding its tags. */
    public String rollOne(AxisType axis, Rarity rarity, Set<String> tags, SeededRandom rng, ToIntFunction<AxisEntry> weight) {
        List<String> chosen = new ArrayList<>();
        fill(pool.entries(axis), rarity, tags, chosen, 1, rng, weight);
        return chosen.isEmpty() ? "" : chosen.get(0);
    }

    /** The deliveries a relic with these roles may roll: a reactive one can't be held, switched on or conjured. */
    public static boolean deliveryFitsRoles(AxisEntry delivery, List<String> roles) {
        if (!roles.contains(com.jams.relicforge.core.role.Roles.REACTIVE)) return true;
        for (String t : delivery.provides()) if (com.jams.relicforge.core.role.Roles.REACTIVE_EXCLUDES.contains(t)) return false;
        return true;
    }

    /**
     * Fills a pure passive's modifiers: only those that change its boon ({@link #relevantToBoon}: reduced cost always;
     * widened and extended range for a boon that reaches; extended duration for one paid as it's used). Their
     * usual delivery requirements don't apply (a boon has no delivery), their exclusions do.
     */
    public void fillPassiveModifiers(List<AxisEntry> candidates, Rarity rarity, Set<String> tags, List<String> chosen, int slots,
                                     String boon, SeededRandom rng, ToIntFunction<AxisEntry> weight) {
        com.jams.relicforge.core.role.Boons.Spec spec = com.jams.relicforge.core.role.Boons.get(boon)
                .orElse(com.jams.relicforge.core.role.Boons.fallback(boon));
        while (chosen.size() < slots) {
            List<AxisEntry> open = new ArrayList<>();
            for (AxisEntry e : candidates) {
                if (chosen.contains(e.id()) || !relevantToBoon(e, spec) || !rarity.atLeast(e.minRarity())) continue;
                boolean excluded = false;
                for (String t : e.excludes()) if (tags.contains(t)) excluded = true;
                if (!excluded) open.add(e);
            }
            AxisEntry pick = rng.pickWeighted(open, weight);
            if (pick == null) return;
            chosen.add(pick.id());
            tags.addAll(pick.provides());
        }
    }

    /**
     * Fills a pure passive's motifs: only those that belong to a boon ({@link com.jams.relicforge.core.role.Roles#BOON_MOTIF},
     * the minimap's map motifs) and need a tag its boon gave, up to {@link com.jams.relicforge.core.role.Roles#boonMotifSlots}.
     * A boon with no motifs of its own rolls none, so other passives roll exactly as before.
     */
    public void fillBoonMotifs(List<AxisEntry> candidates, Rarity rarity, Set<String> tags, List<String> chosen,
                               SeededRandom rng, ToIntFunction<AxisEntry> weight) {
        List<AxisEntry> own = new ArrayList<>();
        for (AxisEntry e : candidates) if (isBoonMotif(e)) own.add(e);
        if (own.isEmpty()) return;
        fill(own, rarity, tags, chosen, com.jams.relicforge.core.role.Roles.boonMotifSlots(rarity), rng, weight);
    }

    /** Whether a motif belongs to a boon: it says so, and it needs something (the boon's tag) to roll at all. */
    public static boolean isBoonMotif(AxisEntry motif) {
        return motif.provides().contains(com.jams.relicforge.core.role.Roles.BOON_MOTIF) && !motif.requiresAny().isEmpty();
    }

    /** Whether a modifier changes this boon at all: by the tags it provides, or tweaks to a stat boons read (rf259). */
    public static boolean relevantToBoon(AxisEntry modifier, com.jams.relicforge.core.role.Boons.Spec spec) {
        java.util.Set<String> p = modifier.provides();
        if (p.contains(com.jams.relicforge.core.role.Roles.BOON_MODIFIER)) return true;
        if (p.contains(com.jams.relicforge.core.role.Roles.RADIAL_BOON_MODIFIER) && spec.radial()) return true;
        if (p.contains(com.jams.relicforge.core.role.Roles.TIMED_BOON_MODIFIER) && spec.usage() != com.jams.relicforge.core.role.Boons.Usage.ALWAYS) return true;
        for (com.jams.relicforge.core.compose.ProfileModifier t : modifier.tweaks()) {
            // A reserve is only held by an always-on boon; a magnitude only grows on a boon that has one to grow.
            if (t.stat().equals("reserve") && spec.usage() == com.jams.relicforge.core.role.Boons.Usage.ALWAYS) return true;
            // rf261: and only a tweak that grows it; one that shrinks it is a price paid for something else (frugal).
            if (t.stat().equals("boon_magnitude") && spec.cap() > spec.base() && (t.add() > 0 || t.multiply() > 1)) return true;
        }
        return false;
    }

    /**
     * Names a relic with roles: a passive one for its boon ("Searing Glide"), a reactive one with its
     * trigger in front ("Vengeful Scalding Bolt"). Active relics are named as ever.
     */
    public String name(String delivery, String form, List<String> elements, List<String> motifs, List<String> roles,
                       String trigger, String boon, SeededRandom rng) {
        if (roles.equals(com.jams.relicforge.core.role.Roles.DEFAULT)) return name(delivery, form, elements, motifs, rng);
        String base;
        if (roles.contains(com.jams.relicforge.core.role.Roles.PASSIVE)) {
            String adjective = elements.isEmpty() ? "Strange" : wordFrom(AxisType.ELEMENT, elements.get(0), rng, elementWord(elements.get(0)));
            base = adjective + " " + wordFrom(AxisType.BOON, boon, rng, "Boon");
        } else {
            base = name(delivery, form, elements, motifs, rng);
        }
        if (!trigger.isEmpty()) {
            String prefix = wordFrom(AxisType.TRIGGER, trigger, rng, "");
            if (!prefix.isEmpty()) base = prefix + " " + base;
        }
        return base;
    }

    /** "Scalding Stream", sometimes followed by a motif phrase: "Scalding Stream of Erosion". */
    public String name(String delivery, List<String> elements, List<String> motifs, SeededRandom rng) {
        return name(delivery, "", elements, motifs, rng);
    }

    /** Conjured relics are named for their form instead: "Frostfang Greataxe". */
    public String name(String delivery, String form, List<String> elements, List<String> motifs, SeededRandom rng) {
        String noun = form.isEmpty() ? wordFrom(AxisType.DELIVERY, delivery, rng, "Relic")
                : wordFrom(AxisType.FORM, form, rng, "Relic");
        String adjective = elements.isEmpty() ? "Strange" : wordFrom(AxisType.ELEMENT, elements.get(0), rng, elementWord(elements.get(0)));
        StringBuilder sb = new StringBuilder(adjective).append(' ').append(noun);
        if (!motifs.isEmpty() && rng.chance(0.6)) {
            String phrase = wordFrom(AxisType.MOTIF, motifs.get(0), rng, "");
            if (!phrase.isEmpty()) sb.append(' ').append(phrase);
        }
        return sb.toString();
    }

    /** A word for an element with none of its own: a datapack element's name ("Wind"), else "Strange". */
    private static String elementWord(String element) {
        return com.jams.relicforge.core.element.ElementBook.known(element) ? com.jams.relicforge.core.element.ElementBook.name(element) : "Strange";
    }

    private String wordFrom(AxisType axis, String id, SeededRandom rng, String fallback) {
        return pool.get(axis, id)
                .filter(e -> !e.words().isEmpty())
                .map(e -> rng.pick(e.words()))
                .orElse(fallback);
    }

    /** Assembles the final genome once every axis is chosen. */
    public RelicGenome build(long seed, Rarity rarity, int level, String delivery, List<String> payloads,
                             List<String> motifs, List<String> modifiers, List<String> elements,
                             Set<String> tags, List<Long> lineage, SeededRandom rng) {
        return build(seed, rarity, level, delivery, "", payloads, motifs, modifiers, elements, tags, lineage, rng);
    }

    public RelicGenome build(long seed, Rarity rarity, int level, String delivery, String form, List<String> payloads,
                             List<String> motifs, List<String> modifiers, List<String> elements,
                             Set<String> tags, List<Long> lineage, SeededRandom rng) {
        return build(seed, rarity, level, delivery, form, payloads, motifs, modifiers, elements, tags, lineage, rng,
                com.jams.relicforge.core.role.Roles.DEFAULT, "", "");
    }

    public RelicGenome build(long seed, Rarity rarity, int level, String delivery, String form, List<String> payloads,
                             List<String> motifs, List<String> modifiers, List<String> elements,
                             Set<String> tags, List<Long> lineage, SeededRandom rng, List<String> roles, String trigger, String boon) {
        return build(seed, rarity, level, delivery, form, payloads, motifs, modifiers, elements, tags, lineage, rng, roles, trigger,
                boon, com.jams.relicforge.core.rank.RankTraits.roll(seed, rarity, elements));
    }

    /** As above with the rank traits already decided (forging inherits them, rf124). */
    public RelicGenome build(long seed, Rarity rarity, int level, String delivery, String form, List<String> payloads,
                             List<String> motifs, List<String> modifiers, List<String> elements,
                             Set<String> tags, List<Long> lineage, SeededRandom rng, List<String> roles, String trigger, String boon,
                             com.jams.relicforge.core.rank.RankTraits rank) {
        return build(seed, rarity, level, delivery, form, payloads, motifs, modifiers, elements, tags, lineage, rng, roles, trigger,
                boon, rank, Set.of());
    }

    /** As above, its dormant shifts free to add entries of {@code origins} (rf279). */
    public RelicGenome build(long seed, Rarity rarity, int level, String delivery, String form, List<String> payloads,
                             List<String> motifs, List<String> modifiers, List<String> elements,
                             Set<String> tags, List<Long> lineage, SeededRandom rng, List<String> roles, String trigger, String boon,
                             com.jams.relicforge.core.rank.RankTraits rank, Set<String> origins) {
        double potency = rng.fork("potency").nextDouble(0.85, 1.15);
        List<Mutation> dormant = rollMutations(rarity, tags, motifs, modifiers, rng.fork("mutations"), origins);
        String name = name(delivery, form, elements, motifs, roles, trigger, boon, rng.fork("name"));
        return new RelicGenome(seed, rarity, level, potency, delivery, form, payloads, motifs, modifiers, elements,
                dormant, lineage, name, roles, trigger, boon, null, rank);
    }
}
