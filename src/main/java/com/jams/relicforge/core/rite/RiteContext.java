package com.jams.relicforge.core.rite;

import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.signature.Signature;

import java.util.List;
import java.util.Set;

/**
 * What a {@link RiteKind} may look at when it decides whether it fits a relic and composes itself.
 *
 * @param seed        the relic's seed
 * @param rarity      the relic's rarity
 * @param level       not known at composition (always 1): rites scale with level at run time
 * @param roles       the relic's roles
 * @param elements    its elements, leading one first
 * @param side        the signature's side
 * @param delivery    its delivery id ("" for a pure passive)
 * @param components  every axis entry id on it (delivery, form, payloads, motifs, modifiers, boon)
 * @param bound       rite kinds its entries are bound to (entries tagged {@code rite:<kind>}), see {@link Rites#bindings()}
 * @param castBound   rite kinds its delivery itself is bound to: casting it performs the rite
 * @param stacked     whether the signature has stacks around the rite; false when the rite stands alone
 *                    (rf63), so there is nothing to mark a creature or to consume
 */
public record RiteContext(long seed, Rarity rarity, List<String> roles, List<String> elements, Signature.Side side,
                          String delivery, Set<String> components, Set<String> bound, Set<String> castBound, boolean stacked) {
    public RiteContext {
        roles = List.copyOf(roles);
        elements = List.copyOf(elements);
        components = Set.copyOf(components);
        bound = Set.copyOf(bound);
        castBound = Set.copyOf(castBound);
    }

    public RiteContext(long seed, Rarity rarity, List<String> roles, List<String> elements, Signature.Side side, String delivery,
                       Set<String> components, Set<String> bound, Set<String> castBound) {
        this(seed, rarity, roles, elements, side, delivery, components, bound, castBound, true);
    }

    /** The same relic with the rite standing alone: no stacks around it (rf63). */
    public RiteContext alone() {
        return new RiteContext(seed, rarity, roles, elements, side, delivery, components, bound, castBound, false);
    }

    /** Whether the rite is the whole signature (no stacks around it). */
    public boolean standsAlone() {
        return !stacked;
    }

    /** Whether a creature can die carrying full stacks: an affliction with stacks (trigger {@link Rite#MARKED}). */
    public boolean marks() {
        return stacked && affliction();
    }

    public boolean has(String component) {
        return components.contains(component);
    }

    /** Whether it has {@code element}, or a datapack element like it (rf206). */
    public boolean hasElement(String element) {
        return ElementBook.any(elements, element);
    }

    /** Its leading element as rites lean on it: a datapack element reads as the built-in one it's like. */
    public String leadElement() {
        return elements.isEmpty() ? "" : ElementBook.base(elements.get(0));
    }

    public boolean affliction() {
        return side == Signature.Side.AFFLICTION;
    }

    public boolean hasDelivery() {
        return !delivery.isEmpty();
    }

    /** Casting this relic performs {@code kind}. */
    public boolean castsAs(String kind) {
        return castBound.contains(kind);
    }

    public int tier() {
        return rarity.ordinal();
    }
}
