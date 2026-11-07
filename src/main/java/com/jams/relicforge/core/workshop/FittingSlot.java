package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.artifact.ArtifactKind;

import java.util.List;
import java.util.Locale;

/**
 * rf753 (forging rework step 3): the fitting slots a cast piece has, by what it is. Each fitting is its own item, made
 * at its own station (the Lathe turns guards, grips, pommels and hafts; the Stitching Frame sews wraps, padding and
 * straps; the Jeweller's Bench cuts gems; the Inlay Bench lays inlay) and joined at the Fitter's Bench. Slots are
 * optional: an empty one gives nothing and is left out of the quality average.
 */
public enum FittingSlot {
    GUARD, GRIP, POMMEL, HAFT, WRAP, PADDING, STRAPS, GEM, INLAY,
    /** Relic fittings (relic forging rework): a bezel turned at the lathe, a lens cut at the jeweller, a coil drawn at the wire bench. */
    BEZEL, LENS, COIL;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static FittingSlot byId(String id) {
        for (FittingSlot s : values()) if (s.id().equals(id)) return s;
        return null;
    }

    /** Where a fitting of this slot is made. */
    public String station() {
        return switch (this) {
            case GUARD, GRIP, POMMEL, HAFT, BEZEL -> "lathe";
            case WRAP, PADDING, STRAPS -> "stitching_frame";
            case GEM, LENS -> "jewellers_bench";
            case INLAY, COIL -> "wire_bench";
        };
    }

    /** Whether this is a relic's fitting (the relic thread's bezel, lens and coil) rather than an artifact's. */
    public boolean relic() {
        return this == BEZEL || this == LENS || this == COIL;
    }

    /** A relic's fitting slots. */
    public static final List<FittingSlot> RELIC = List.of(BEZEL, LENS, COIL);

    /** The slots a kind of piece has (design doc, Fittings table; Q19 A for bows and trinkets). */
    public static List<FittingSlot> of(ArtifactKind kind) {
        if (kind == null) return List.of();
        return switch (kind) {
            case BLADE, DAGGER, GREATSWORD, KATANA, RAPIER, CLAWS -> List.of(GUARD, GRIP, POMMEL, INLAY, GEM);
            case BATTLEAXE, HAMMER, SPEAR, SCYTHE, MACE, POLEARM, STAFF -> List.of(HAFT, WRAP, INLAY, GEM);
            case HELMET, CHESTPLATE, LEGGINGS, BOOTS -> List.of(PADDING, STRAPS, INLAY, GEM);
            case PICKAXE, SHOVEL, HATCHET, HOE, AWL -> List.of(HAFT, WRAP);
            case BOW -> List.of(GRIP, WRAP);
            case RING, AMULET, CHARM -> List.of(GEM, INLAY);
            default -> List.of();
        };
    }
}
