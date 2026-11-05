package com.jams.relicforge.core.relic;

import com.jams.relicforge.core.axis.AxisType;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Everything that defines one Relic. Immutable; operations such as levelling return a copy.
 * Nothing in here touches Minecraft: the item layer converts this to and from NBT, and the
 * effect runtime reads it to decide what a cast does.
 *
 * @param seed      identity of this relic; drives every roll made for it
 * @param rarity    rank, which sets the slot counts
 * @param level     current level, starting at 1
 * @param potency   small per-relic variation, around 0.85 to 1.15
 * @param delivery  the delivery entry id
 * @param form      the form entry id for conjured deliveries (greataxe, glyph...), empty otherwise
 * @param payloads  payload entry ids
 * @param motifs    motif entry ids
 * @param modifiers modifier entry ids
 * @param elements  element entry ids
 * @param dormant   shifts that unlock at levels 5 and 10
 * @param lineage   seeds of the relics this one was forged from, empty for dropped relics
 * @param name      generated display name
 * @param roles     how it's used: "active" (cast), "reactive" (fires on its trigger), "passive" (always on,
 *                  with a boon); one, or two from Rare up (core.role.Roles). Relics from before the
 *                  role axis are active
 * @param trigger   what sets a reactive relic off (core.role.Triggers), empty otherwise
 * @param boon      what a passive relic does (core.role.Boons), empty otherwise. A relic that is passive
 *                  and nothing else has no delivery (empty), payloads or motifs
 * @param signature its one-of-a-kind named effect (core.signature, rf50). Pass null to compose it from
 *                  the seed; a saved relic passes the one it was saved with, so it never changes
 * @param rank      what its rank adds (core.rank, rf124): a Mythic's calamity and a Fabled or Mythic relic's
 *                  price. Pass null for a relic saved before rf124: a Mythic then composes its calamity from
 *                  the seed and nothing takes on a price
 */
public record RelicGenome(
        long seed,
        Rarity rarity,
        int level,
        double potency,
        String delivery,
        String form,
        List<String> payloads,
        List<String> motifs,
        List<String> modifiers,
        List<String> elements,
        List<Mutation> dormant,
        List<Long> lineage,
        String name,
        List<String> roles,
        String trigger,
        String boon,
        com.jams.relicforge.core.signature.Signature signature,
        com.jams.relicforge.core.rank.RankTraits rank
) {
    public RelicGenome {
        Objects.requireNonNull(rarity);
        Objects.requireNonNull(delivery);
        form = Objects.requireNonNullElse(form, "");
        if (level < 1) throw new IllegalArgumentException("level must be >= 1");
        payloads = List.copyOf(payloads);
        motifs = List.copyOf(motifs);
        modifiers = List.copyOf(modifiers);
        elements = List.copyOf(elements);
        dormant = List.copyOf(dormant);
        lineage = List.copyOf(lineage);
        name = Objects.requireNonNullElse(name, "");
        roles = com.jams.relicforge.core.role.Roles.normalise(roles);
        trigger = Objects.requireNonNullElse(trigger, "");
        boon = Objects.requireNonNullElse(boon, "");
        if (signature == null) {
            List<String> components = new ArrayList<>();
            components.add(delivery);
            components.add(form);
            components.addAll(payloads);
            components.addAll(motifs);
            components.addAll(modifiers);
            components.add(boon);
            components.add(trigger);
            signature = com.jams.relicforge.core.signature.SignatureGenerator.generate(seed, rarity, roles, elements, delivery, components);
        }
        rank = (rank == null ? com.jams.relicforge.core.rank.RankTraits.legacy(seed, rarity, elements) : rank).fitted(rarity);
    }

    /** A relic with a known signature and the rank traits it would have had before rf124 (see {@code rank}). */
    public RelicGenome(long seed, Rarity rarity, int level, double potency, String delivery, String form, List<String> payloads,
                       List<String> motifs, List<String> modifiers, List<String> elements, List<Mutation> dormant,
                       List<Long> lineage, String name, List<String> roles, String trigger, String boon,
                       com.jams.relicforge.core.signature.Signature signature) {
        this(seed, rarity, level, potency, delivery, form, payloads, motifs, modifiers, elements, dormant, lineage, name,
                roles, trigger, boon, signature, null);
    }

    /** A relic whose signature is composed from its seed. */
    public RelicGenome(long seed, Rarity rarity, int level, double potency, String delivery, String form, List<String> payloads,
                       List<String> motifs, List<String> modifiers, List<String> elements, List<Mutation> dormant,
                       List<Long> lineage, String name, List<String> roles, String trigger, String boon) {
        this(seed, rarity, level, potency, delivery, form, payloads, motifs, modifiers, elements, dormant, lineage, name,
                roles, trigger, boon, null, null);
    }

    /** An active relic, as every relic was before the role axis. */
    public RelicGenome(long seed, Rarity rarity, int level, double potency, String delivery, String form, List<String> payloads,
                       List<String> motifs, List<String> modifiers, List<String> elements, List<Mutation> dormant,
                       List<Long> lineage, String name) {
        this(seed, rarity, level, potency, delivery, form, payloads, motifs, modifiers, elements, dormant, lineage, name,
                com.jams.relicforge.core.role.Roles.DEFAULT, "", "");
    }

    /** A relic without a form (every non-conjured delivery). */
    public RelicGenome(long seed, Rarity rarity, int level, double potency, String delivery, List<String> payloads,
                       List<String> motifs, List<String> modifiers, List<String> elements, List<Mutation> dormant,
                       List<Long> lineage, String name) {
        this(seed, rarity, level, potency, delivery, "", payloads, motifs, modifiers, elements, dormant, lineage, name);
    }

    public RelicGenome withLevel(int newLevel) {
        return new RelicGenome(seed, rarity, newLevel, potency, delivery, form, payloads, motifs, modifiers,
                elements, dormant, lineage, name, roles, trigger, boon, signature, rank);
    }

    /** The same relic under another seed (rf255: an element rider's held effects key apart from its boon's). */
    public RelicGenome withSeed(long newSeed) {
        return new RelicGenome(newSeed, rarity, level, potency, delivery, form, payloads, motifs, modifiers,
                elements, dormant, lineage, name, roles, trigger, boon, signature, rank);
    }

    /** The same relic with another potency (the forge workshop's quality and quench set it). */
    public RelicGenome withPotency(double newPotency) {
        return new RelicGenome(seed, rarity, level, newPotency, delivery, form, payloads, motifs, modifiers,
                elements, dormant, lineage, name, roles, trigger, boon, signature, rank);
    }

    /** The same relic with other rank traits (forging and generation set them, rf124). */
    public RelicGenome withRank(com.jams.relicforge.core.rank.RankTraits newRank) {
        return new RelicGenome(seed, rarity, level, potency, delivery, form, payloads, motifs, modifiers,
                elements, dormant, lineage, name, roles, trigger, boon, signature, newRank);
    }

    /** The same relic with other dormant shifts (rf453: a Mythic Fortune relic rerolls one). */
    public RelicGenome withDormant(List<Mutation> newDormant) {
        return new RelicGenome(seed, rarity, level, potency, delivery, form, payloads, motifs, modifiers,
                elements, newDormant, lineage, name, roles, trigger, boon, signature, rank);
    }

    /**
     * The same relic with other payloads and motifs (the Withheld Index: a struck line taken off a relic, or put back on
     * when its suite is filed). Its signature and rank stay as they were.
     */
    public RelicGenome withEntries(List<String> newPayloads, List<String> newMotifs) {
        return new RelicGenome(seed, rarity, level, potency, delivery, form, newPayloads, newMotifs, modifiers,
                elements, dormant, lineage, name, roles, trigger, boon, signature, rank);
    }

    /** Cast by its owner (the radial menu and the cast key work on it). */
    public boolean isActive() {
        return roles.contains(com.jams.relicforge.core.role.Roles.ACTIVE);
    }

    /** Fires by itself when its trigger happens. */
    public boolean isReactive() {
        return roles.contains(com.jams.relicforge.core.role.Roles.REACTIVE);
    }

    /** Always on while equipped, with a boon. */
    public boolean isPassive() {
        return roles.contains(com.jams.relicforge.core.role.Roles.PASSIVE);
    }

    /** Carries two roles. */
    public boolean isHybrid() {
        return roles.size() > 1;
    }

    /** Has something to fire: a pure passive doesn't. */
    public boolean hasDelivery() {
        return !delivery.isEmpty();
    }

    public boolean hasForm() {
        return !form.isEmpty();
    }

    public boolean isForged() {
        return !lineage.isEmpty();
    }

    /** Motifs including any unlocked by mutations at the current level. */
    public List<String> activeMotifs() {
        return withUnlocked(motifs, AxisType.MOTIF);
    }

    /** Modifiers including any unlocked by mutations at the current level. */
    public List<String> activeModifiers() {
        return withUnlocked(modifiers, AxisType.MODIFIER);
    }

    /** Count of unlocked mutations of a simple kind, e.g. how many POTENCY boosts apply now. */
    public int activeCount(Mutation.Kind kind) {
        int n = 0;
        for (Mutation m : dormant) if (m.kind() == kind && m.isActiveAt(level)) n++;
        return n;
    }

    private List<String> withUnlocked(List<String> base, AxisType axis) {
        List<String> out = new ArrayList<>(base);
        for (Mutation m : dormant) {
            if (m.kind() == Mutation.Kind.ADD_ENTRY && m.axis() == axis && m.isActiveAt(level) && !out.contains(m.entryId())) {
                out.add(m.entryId());
            }
        }
        return out;
    }
}
