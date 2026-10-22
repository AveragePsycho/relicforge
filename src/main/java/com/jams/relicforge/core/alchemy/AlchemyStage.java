package com.jams.relicforge.core.alchemy;

import java.util.Locale;

/**
 * The steps of a brew, in order (rf106): grind at the mortar, steep in the crucible, resonance at the forge's
 * altar (only with two or more elements), distil in the alembic, seal at the sealing bench.
 */
public enum AlchemyStage {
    /** The mortar: yield. */
    GRIND(0.8),
    /** The crucible: potency. */
    STEEP(1.2),
    /** The Resonance Altar: stability (only for two or more elements). */
    RESONANCE(1.0),
    /** The alembic: clarity (less toxic, no drawback). */
    DISTIL(1.0),
    /** The sealing bench: how long it keeps; the form and the rune seal are chosen here. */
    SEAL(0.6);

    /** Weight in the brew's quality. */
    public final double weight;

    AlchemyStage(double weight) {
        this.weight = weight;
    }

    /** The stage after this one for a brew with {@code elements} elements, or null after the seal. */
    public AlchemyStage next(int elements) {
        return switch (this) {
            case GRIND -> STEEP;
            case STEEP -> elements >= 2 ? RESONANCE : DISTIL;
            case RESONANCE -> DISTIL;
            case DISTIL -> SEAL;
            case SEAL -> null;
        };
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static AlchemyStage byId(String id) {
        for (AlchemyStage s : values()) if (s.id().equals(id)) return s;
        return null;
    }

    public static AlchemyStage byIndex(int i) {
        return values()[Math.max(0, Math.min(values().length - 1, i))];
    }
}
