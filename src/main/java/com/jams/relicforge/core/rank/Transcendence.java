package com.jams.relicforge.core.rank;

import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.Map;

/**
 * Transcendent, the rank above Mythic (2026-10-24, Jams answered 1A to 13A). A relic is raised to it only by the
 * Transcendence rite at an Apotheosis Engine wired into an Empyrean Array (a Ladder up to the lid, four Witness Spires).
 * <p>
 * It is stored as a mark on a Mythic relic ({@link RankTraits#transcendent()}), not as a sixth {@link Rarity}: that enum
 * is shared by relics, artifacts, brews, sigils and Exo modules, and many tables are sized to its five ranks. Players see
 * it as its own rank; code that asks "is this the top rank" with {@code rarity() == MYTHIC} still holds.
 * <ul>
 *   <li>It keeps everything it had and gains {@link #EXTRA_PAYLOADS} payload, {@link #EXTRA_MOTIFS} motif and
 *       {@link #EXTRA_ELEMENTS} element slot, rolled fresh and steered by what was fed to the rite ({@link #ascend}); as at
 *       the Engine, a new element slot only takes an element the fed relics brought.</li>
 *   <li>Its base damage and cost read one tier past Mythic ({@link #TIER}); its data numbers read at Mythic.</li>
 *   <li>It is never forged, fed, etched, burnt or written ({@link Use}).</li>
 * </ul>
 */
public final class Transcendence {
    private Transcendence() {}

    /** The tier a Transcendent relic reads its base damage and cost at, one past Mythic's 4 (data numbers stop at 4: Scaling). */
    public static final int TIER = 5;
    public static final int EXTRA_PAYLOADS = 1, EXTRA_MOTIFS = 1, EXTRA_ELEMENTS = 1;

    // --- the price of one rite (design 5A) ---------------------------------------------------------------------------
    /** Essence poured into the Engine, at its usual weights (a Mythic counts 81). */
    public static final int ESSENCE = 3600;
    /** Mana each Witness Spire must bank before the rite can start. */
    public static final long SPIRE_MANA = 1_500_000L;
    /** Mana the Engine draws from its own net during the Climb. */
    public static final long RITE_MANA = 2_000_000L;
    public static final int SPIRES = 4;
    /** Least distance (blocks, flat) from the Engine's keystone to a Witness Spire. */
    public static final int SPIRE_DISTANCE = 768;
    /** Least width of the Ladder's shaft. */
    public static final int LADDER_WIDTH = 5;
    /** How long the Climb takes with nothing dark (seconds). */
    public static final int CLIMB_SECONDS = 40 * 60;
    /** Share of each Spire's banked Mana lost when the Trial is lost (7A). */
    public static final double LOSS_SHARE = 0.25;
    /** Item tag naming the player a Transcendent relic is bound to (10A): only they may cast it. */
    public static final String BOUND_TAG = "RelicforgeBoundTo";

    /** The things a Transcendent relic never goes into. */
    public enum Use {
        /** a Hearth fusion's input */
        FORGE,
        /** fodder at the Spatial Core altar or a Reliquary */
        FEED,
        /** an Engine's Essence */
        ESSENCE,
        /** an Etcher's temper, recast or scour */
        ETCH,
        /** a Kiln's fuel, or any module's work */
        WORK
    }

    public static boolean is(RelicGenome g) {
        return g.rarity() == Rarity.MYTHIC && g.rank().transcendent();
    }

    /** Whether {@code g} may go into {@code use}: a Transcendent relic never may. */
    public static boolean allows(RelicGenome g, Use use) {
        return !is(g);
    }

    /** The tier its growing numbers read at: its rarity's, one more for Transcendent. */
    public static int tier(RelicGenome g) {
        return is(g) ? TIER : g.rarity().ordinal();
    }

    /** Slots a Transcendent relic has on an axis (a Mythic's plus the extras). */
    public static int slots(AxisType axis) {
        Rarity m = Rarity.MYTHIC;
        return switch (axis) {
            case PAYLOAD -> m.payloadSlots + EXTRA_PAYLOADS;
            case MOTIF -> m.motifSlots + EXTRA_MOTIFS;
            case MODIFIER -> m.modifierSlots;
            case ELEMENT -> m.elementSlots + EXTRA_ELEMENTS;
            default -> 1;
        };
    }

    /**
     * A Mythic raised to Transcendent: everything kept, the extra slots rolled fresh and leaned by what was fed (the Engine's
     * own rising, {@link com.jams.relicforge.core.fusion.Ascension#transcend}). Null unless {@code g} is a plain Mythic.
     *
     * @param lean what the fed relics carried ("axis:id" to how many carried it, as the Engine counts it)
     */
    public static RelicGenome ascend(RelicGenome g, Map<String, Integer> lean, long salt, AxisPool pool) {
        return com.jams.relicforge.core.fusion.Ascension.transcend(g, lean, salt, pool);
    }
}
