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
    QUENCH,
    /**
     * rf750 (forging rework): the Casting Forge. Load the kiln from its shelves, melt it at the bellows, skim the dross
     * and pour it into the mold. Gives purity and integrity, and makes the workpiece (a cast work has no Hearth step).
     */
    CAST,
    /**
     * rf750: the Soul Font. A similar item laid on the font is sacrificed: its rarity is the ceiling, the craft so far
     * decides how much of it the piece keeps, and the rings are lined up to bind it. Gives the work its rarity.
     */
    SOUL,
    /**
     * rf750 step 2: the finishing pass after the quench ({@link Finish}): the Grindstone Mill for an edge, the
     * Armourer's Stand for armour, the Balance Beam for a blunt head. Gives edge or finish.
     */
    FINISH,
    /**
     * rf753 (forging rework step 3): a fitting turned at the Lathe or sewn at the Stitching Frame. Not a stage of any work:
     * it makes a fitting item from a blank, and no order runs it.
     */
    FIT,
    /**
     * Relic forging rework step 2: the Jeweller's Bench. The rough crystal is cleaved along its grain and its faces
     * ground ({@link FacetGame}); each face glints with one of the relic's minor parts, and one may be recut. Gives clarity.
     */
    FACET,
    /**
     * Forging rework step 4: the Wire Bench's drawing ({@link WireGame}). Not a stage any work runs: the bench draws an
     * ingot into wire on its own, and the stage only names its game.
     */
    DRAW;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Stage byId(String id) {
        for (Stage s : values()) if (s.id().equals(id)) return s;
        return null;
    }

    /**
     * The stage after this one for a work with {@code elements} elements under the old order, or null after quenching
     * (cast works run their own order: {@link WorkState#next()}).
     */
    public Stage next(int elements) {
        Stage n = this.ordinal() >= QUENCH.ordinal() ? null : values()[ordinal() + 1];
        if (n == RESONANCE && elements < 2) n = INSCRIBE;
        return n;
    }

    /** Whether the work has to be hot for this stage. */
    public boolean needsHeat() {
        return this == SHAPE || this == QUENCH;
    }

    /**
     * rf750: the order a cast work (rules {@link WorkState#CAST_RULES}) runs: cast, shape, quench, finish (when its kind
     * has a finishing pass), soul, then inscribe.
     */
    public static final java.util.List<Stage> CAST_ORDER = java.util.List.of(CAST, SHAPE, QUENCH, FINISH, SOUL, INSCRIBE);

    /**
     * Relic forging rework: the order a relic cast at the Casting Forge (rules {@link WorkState#RELIC_CAST_RULES}) runs:
     * cast, attune at the altar (two or more elements only), settle in the quench, facet at the Jeweller's Bench (step 2),
     * then inscribe at the Inlay Bench.
     */
    public static final java.util.List<Stage> RELIC_ORDER = java.util.List.of(CAST, RESONANCE, QUENCH, FACET, INSCRIBE);

    /** Relic forging rework (R13 A): what a sundry cast in a sundry matrix runs: the pour, then the settle. */
    public static final java.util.List<Stage> SUNDRY_ORDER = java.util.List.of(CAST, QUENCH);
}
