package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.artifact.ArtifactCategory;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.relic.Rarity;

/**
 * rf750 (forging rework): how the Soul Font decides a cast piece's rarity (Jams's answers 8A, 9A, 11A, 13A, 14A).
 *
 * <ul>
 *   <li>A sacrifice is similar when it's of the same slot family: any weapon for a weapon, the same armour slot for
 *       armour, any tool for a tool, any trinket for a trinket. The same kind keeps its whole ceiling; another kind in
 *       the family is one rank lower. Anything else isn't a sacrifice at all.</li>
 *   <li>The craft's quality so far then steps the ceiling: Perfect and Masterwork keep it, Fine keeps it up to Rare and
 *       loses one at Fabled and Mythic, Plain loses one, Flawed two.</li>
 *   <li>The font's level caps what's left. No sacrifice is Common.</li>
 * </ul>
 *
 * A sacrifice never raises rarity, so a Fabled piece still needs a Fabled item (or a Lattice Ingot, a Fabled soul of
 * any family) to exist first: rf325 holds.
 */
public final class SoulRules {
    private SoulRules() {}

    /** The share of its rolls the sacrifice's echo keeps. */
    public static final double ECHO = 0.6;

    /** A slot family: weapons, tools and trinkets each one; armour one per slot. */
    public static String family(ArtifactKind kind) {
        if (kind == null) return "";
        return switch (kind.category) {
            case ARMOR -> "armor:" + kind.slot;
            case WEAPON -> "weapon";
            case TOOL -> "tool";
            case TRINKET -> "trinket";
            case UTILITY -> "utility";
        };
    }

    /** Whether {@code sacrifice} (an artifact kind, or a vanilla item read as one) is similar to {@code piece}. */
    public static boolean similar(ArtifactKind piece, ArtifactKind sacrifice) {
        return piece != null && sacrifice != null && family(piece).equals(family(sacrifice));
    }

    /**
     * The ceiling a sacrifice of {@code rank} and {@code kind} sets for a piece of {@code piece}: its rank for the same
     * kind (or for a "wild" soul, a Lattice Ingot, that fits any), one lower for another kind of the family, and null when
     * it isn't similar (no ceiling: the font won't take it).
     */
    public static Rarity ceiling(ArtifactKind piece, ArtifactKind kind, Rarity rank, boolean wild) {
        if (rank == null || piece == null) return null;
        if (wild) return rank;
        if (!similar(piece, kind)) return null;
        return kind == piece ? rank : down(rank, 1);
    }

    /** How many ranks the craft's quality costs a ceiling of {@code ceiling}. */
    public static int steps(Quality quality, Rarity ceiling) {
        if (quality == null) return 2;
        return switch (quality) {
            case PERFECT, MASTERWORK -> 0;
            case FINE -> ceiling.atLeast(Rarity.FABLED) ? 1 : 0;
            case PLAIN -> 1;
            case FLAWED -> 2;
        };
    }

    /**
     * The rarity the piece binds at: the ceiling stepped down by the quality, capped by the font's level; Common with no
     * ceiling (no sacrifice, or the binding collapsed).
     */
    public static Rarity rarity(Rarity ceiling, Quality quality, int fontLevel) {
        if (ceiling == null) return Rarity.COMMON;
        Rarity r = down(ceiling, steps(quality, ceiling));
        Rarity cap = StationLevel.fontCap(fontLevel);
        return r.atLeast(cap) ? cap : r;
    }

    /** The rank a vanilla (or other mod's) piece of gear counts as: Common, or Uncommon when it's enchanted. */
    public static Rarity outsideRank(boolean enchanted) {
        return enchanted ? Rarity.UNCOMMON : Rarity.COMMON;
    }

    /** The window the binding plays at: the font's, but a Fabled soul plays at level 1's and a Mythic one narrower (rf516). */
    public static double window(int fontLevel, Rarity ceiling) {
        if (ceiling == Rarity.MYTHIC) return WorkshopTier.MYTHIC_WINDOW;
        if (ceiling == Rarity.FABLED) return StationLevel.window(1);
        return StationLevel.window(fontLevel);
    }

    static Rarity down(Rarity r, int steps) {
        return Rarity.values()[Math.max(0, r.ordinal() - Math.max(0, steps))];
    }

    /** The category a family string names (for tooltips and the guide), or null. */
    public static ArtifactCategory category(String family) {
        if (family.startsWith("armor")) return ArtifactCategory.ARMOR;
        return switch (family) {
            case "weapon" -> ArtifactCategory.WEAPON;
            case "tool" -> ArtifactCategory.TOOL;
            case "trinket" -> ArtifactCategory.TRINKET;
            case "utility" -> ArtifactCategory.UTILITY;
            default -> null;
        };
    }
}
