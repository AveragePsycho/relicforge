package com.jams.relicforge.core.rite;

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
 */
public record RiteContext(long seed, Rarity rarity, List<String> roles, List<String> elements, Signature.Side side,
                          String delivery, Set<String> components, Set<String> bound, Set<String> castBound) {
    public RiteContext {
        roles = List.copyOf(roles);
        elements = List.copyOf(elements);
        components = Set.copyOf(components);
        bound = Set.copyOf(bound);
        castBound = Set.copyOf(castBound);
    }

    public boolean has(String component) {
        return components.contains(component);
    }

    public boolean hasElement(String element) {
        return elements.contains(element);
    }

    public String leadElement() {
        return elements.isEmpty() ? "" : elements.get(0);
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
