package com.jams.relicforge.core.workshop;

import java.util.Locale;

/**
 * The five stages every forging runs through, in order, each at its own station. Resonance only
 * runs when the work carries two or more elements (one ring has nothing to align with).
 */
public enum Stage {
    /** Bellows Furnace: hold the temperature in the band. Gives purity. */
    HEAT,
    /** Anvil: strike on the beat; also picks the pattern. Gives form. */
    SHAPE,
    /** Resonance Altar: align one ring per element. Gives stability. */
    RESONANCE,
    /** Inscription Table: trace the runes. Gives strength, and earns choices. */
    INSCRIBE,
    /** Quench Trough: pick a medium and the moment. Gives hardness against brittleness. */
    QUENCH;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Stage byId(String id) {
        for (Stage s : values()) if (s.id().equals(id)) return s;
        return null;
    }

    /** The stage after this one for a work with {@code elements} elements, or null after quenching. */
    public Stage next(int elements) {
        Stage n = this == QUENCH ? null : values()[ordinal() + 1];
        if (n == RESONANCE && elements < 2) n = INSCRIBE;
        return n;
    }

    /** Whether the work has to be hot for this stage. */
    public boolean needsHeat() {
        return this == SHAPE || this == QUENCH;
    }
}
