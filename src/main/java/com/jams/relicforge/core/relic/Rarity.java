package com.jams.relicforge.core.relic;

import java.util.Locale;

/**
 * The five Relic ranks. Slot counts decide how many entries of each axis a relic can hold,
 * which is what makes higher tiers more complex rather than just bigger numbers.
 */
public enum Rarity {
    //          payloads motifs modifiers elements naturallyOccurring
    COMMON     (1,       0,     0,        1,       true),
    UNCOMMON   (1,       0,     1,        2,       true),
    RARE       (1,       1,     1,        2,       true),
    FABLED     (2,       2,     2,        3,       false),
    MYTHIC     (3,       2,     3,        3,       false);

    public final int payloadSlots;
    public final int motifSlots;
    public final int modifierSlots;
    public final int elementSlots;
    /** Fabled and Mythic never drop; they can only be forged. */
    public final boolean naturallyOccurring;

    Rarity(int payloadSlots, int motifSlots, int modifierSlots, int elementSlots, boolean naturallyOccurring) {
        this.payloadSlots = payloadSlots;
        this.motifSlots = motifSlots;
        this.modifierSlots = modifierSlots;
        this.elementSlots = elementSlots;
        this.naturallyOccurring = naturallyOccurring;
    }

    public Rarity promoted() {
        return this == MYTHIC ? MYTHIC : values()[ordinal() + 1];
    }

    public boolean atLeast(Rarity other) {
        return ordinal() >= other.ordinal();
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Rarity byId(String id) {
        return valueOf(id.toUpperCase(Locale.ROOT));
    }
}
