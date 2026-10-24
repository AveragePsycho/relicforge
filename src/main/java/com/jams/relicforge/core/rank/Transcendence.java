package com.jams.relicforge.core.rank;

import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Coherence;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Transcendent, the rank above Mythic (2026-10-24, Jams answered 1A to 13A). A relic is raised to it only by the
 * Transcendence rite at an Apotheosis Engine wired into an Empyrean Array (a Ladder up to the lid, four Witness Spires).
 * <p>
 * It is stored as a mark on a Mythic relic ({@link RankTraits#transcendent()}), not as a sixth {@link Rarity}: that enum
 * is shared by relics, artifacts, brews, sigils and Exo modules, and many tables are sized to its five ranks. Players see
 * it as its own rank; code that asks "is this the top rank" with {@code rarity() == MYTHIC} still holds.
 * <ul>
 *   <li>It keeps everything it had and gains {@link #EXTRA_PAYLOADS} payload, {@link #EXTRA_MOTIFS} motif and
 *       {@link #EXTRA_ELEMENTS} element, rolled fresh and steered by what was fed to the rite ({@link #ascend}).</li>
 *   <li>Its numbers scale one tier past Mythic ({@link #TIER}).</li>
 *   <li>It is never forged, fed, etched, burnt or written ({@link Use}).</li>
 * </ul>
 */
public final class Transcendence {
    private Transcendence() {}

    /** The scaling tier a Transcendent relic reads at: one past Mythic's 4. */
    public static final int TIER = 5;
    public static final int EXTRA_PAYLOADS = 1, EXTRA_MOTIFS = 1, EXTRA_ELEMENTS = 1;
    /** How much likelier a fresh pick is for each fed relic that carried it (the Engine's steering). */
    public static final int LEAN_WEIGHT = 3;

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

    /** What the rite made: the relic, and the entries it gained. */
    public record Ascent(RelicGenome relic, List<String> gained) {}

    /**
     * Raises a Mythic to Transcendent: the mark, and one fresh payload, motif and element where they still fit everything
     * it is. {@code lean} counts how many fed relics carried each entry id (any axis); those are likelier, never certain.
     * A pure passive has no payloads or motifs, so it gains only the element. Empty when {@code g} isn't a plain Mythic.
     */
    public static java.util.Optional<Ascent> ascend(RelicGenome g, AxisPool pool, Map<String, Integer> lean, long seed) {
        if (g.rarity() != Rarity.MYTHIC || is(g)) return java.util.Optional.empty();
        SeededRandom rng = new SeededRandom(seed).fork("transcend");
        List<String> gained = new ArrayList<>();
        RelicGenome out = g;
        if (g.hasDelivery()) {
            for (int i = 0; i < EXTRA_PAYLOADS; i++) out = grow(out, AxisType.PAYLOAD, pool, lean, rng.fork("payload" + i), gained);
            for (int i = 0; i < EXTRA_MOTIFS; i++) out = grow(out, AxisType.MOTIF, pool, lean, rng.fork("motif" + i), gained);
        }
        for (int i = 0; i < EXTRA_ELEMENTS; i++) out = grow(out, AxisType.ELEMENT, pool, lean, rng.fork("element" + i), gained);
        return java.util.Optional.of(new Ascent(out.withRank(out.rank().transcended()), List.copyOf(gained)));
    }

    /** {@code g} with one more entry on {@code axis}, picked by weight among those that keep it coherent; {@code g} if none does. */
    private static RelicGenome grow(RelicGenome g, AxisType axis, AxisPool pool, Map<String, Integer> lean, SeededRandom rng, List<String> gained) {
        List<String> have = on(g, axis);
        List<AxisEntry> open = new ArrayList<>();
        for (AxisEntry e : pool.entries(axis)) {
            if (have.contains(e.id()) || e.id().equals(ForgeHeart.ID)) continue;
            if (!Rarity.MYTHIC.atLeast(e.minRarity())) continue;
            if (!com.jams.relicforge.core.axis.Provenance.allowed(e, Set.of())) continue;
            open.add(e);
        }
        // Weighted draws without replacement until one fits: likelier entries are tried first, more often.
        while (!open.isEmpty()) {
            AxisEntry pick = rng.pickWeighted(open, e -> 1 + LEAN_WEIGHT * lean.getOrDefault(e.id(), 0));
            if (pick == null) break;
            open.remove(pick);
            List<String> next = new ArrayList<>(have);
            next.add(pick.id());
            RelicGenome after = with(g, axis, List.copyOf(next));
            try {
                if (Coherence.firstIncoherence(pool, after) == null) {
                    gained.add(pick.id());
                    return after;
                }
            } catch (RuntimeException unknownEntry) {
                // an old relic carrying an entry this pool doesn't know: keep looking
            }
        }
        return g;
    }

    private static List<String> on(RelicGenome g, AxisType axis) {
        return switch (axis) {
            case PAYLOAD -> g.payloads();
            case MOTIF -> g.motifs();
            case ELEMENT -> g.elements();
            default -> g.modifiers();
        };
    }

    private static RelicGenome with(RelicGenome g, AxisType axis, List<String> ids) {
        return new RelicGenome(g.seed(), g.rarity(), g.level(), g.potency(), g.delivery(), g.form(),
                axis == AxisType.PAYLOAD ? ids : g.payloads(), axis == AxisType.MOTIF ? ids : g.motifs(),
                axis == AxisType.MODIFIER ? ids : g.modifiers(), axis == AxisType.ELEMENT ? ids : g.elements(),
                g.dormant(), g.lineage(), g.name(), g.roles(), g.trigger(), g.boon(), g.signature(), g.rank());
    }
}
