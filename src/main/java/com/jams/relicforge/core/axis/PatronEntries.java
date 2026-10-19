package com.jams.relicforge.core.axis;

import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.relic.Rarity;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Patron's entries (cornerstone idea 16, core.rite.PatronRite), all from Rare up, where a patron can first bind:
 * the {@code beseech} delivery (casting asks the relic's patron for a boon; sneak-cast petitions it for a deed or, at
 * Mythic, calls it), the {@code offering} payload (what it hits and then dies is offered to your patrons, worth three
 * times a liked kill), the {@code invocation} motif (the patron, while content, strikes what the relic hits for a
 * little favour) and the {@code faithful} modifier (favour fades half as fast and everything it's given is worth a
 * quarter more). Each of the first three binds the relic to the patron rite ({@code rite:patron}).
 */
final class PatronEntries {
    private PatronEntries() {}

    /** Every patron entry provides this; the faithful modifier needs it. */
    static final String TAG = "patron";

    static void add(AxisPool pool) {
        pool.add(new AxisEntry("beseech", AxisType.DELIVERY, 3, Rarity.RARE, Set.of("rite_cast", TAG, "self_only", "rite:patron"),
                Set.of(), Set.of(), List.of("Prayer", "Supplication", "Entreaty")));
        pool.add(new AxisEntry("offering", AxisType.PAYLOAD, 4, Rarity.RARE, Set.of(TAG, "exotic", "rite:patron"), Set.of(), Set.of("self_only"),
                List.of(), List.of(EffectSpec.of("offering_mark", "seconds", 8)), List.of(), ""));
        pool.add(new AxisEntry("invocation", AxisType.MOTIF, 4, Rarity.RARE, Set.of(TAG, "rite:patron"), Set.of("damage"), Set.of(),
                List.of("of Invocation", "of the Patron"), List.of(),
                List.of(MotifRule.of("hit", Map.of("chance", 0.2), EffectSpec.of("invoke_patron", "share", 0.6))), ""));
        pool.add(new AxisEntry("faithful", AxisType.MODIFIER, 5, Rarity.RARE, Set.of(), Set.of(TAG), Set.of(), List.of()));
    }
}
