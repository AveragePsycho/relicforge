package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.artifact.ArtifactKind;

/**
 * rf750 (forging rework): what a mold asks of the kiln and how its piece lies on the anvil. A mold is one artifact kind
 * (and, pressed from a blueprint, one base of it): it takes {@link #units} of metal, fills along its own channels
 * ({@link #channel}: where the pour has to slow), and its piece has a {@link #profile}, the outline the anvil shapes the
 * cast towards. The profile is a row of {@link #COLUMNS} widths, 0..1, drawn mirrored about a centre line.
 */
public final class Mold {
    private Mold() {}

    public static final int COLUMNS = 24;

    /** Units of metal (ingots, gems, plates) a mold of this kind takes: 3 for a ring or a dagger, up to 8 for a chestpiece. */
    public static int units(ArtifactKind kind) {
        return switch (kind) {
            case RING, AMULET, CHARM, DAGGER, CLAWS, PICKAXE, SHOVEL, HATCHET, HOE, AWL, KEY, LANTERN, COMPASS, REBREATHER -> 3;
            case BLADE, RAPIER, KATANA, BATTLEAXE, HAMMER, MACE, SPEAR, STAFF, BOW -> 4;
            case HELMET, BOOTS, LOCKWORK, BELLOWS -> 5;
            case LEGGINGS, GREATSWORD, SCYTHE, POLEARM -> 6;
            case CHESTPLATE -> 8;
        };
    }

    /** The outline's widths, tip (column 0) to grip or crown, for a kind. Deterministic: the client and server agree. */
    public static double[] profile(ArtifactKind kind) {
        double[] w = new double[COLUMNS];
        for (int i = 0; i < COLUMNS; i++) {
            double t = i / (COLUMNS - 1.0);
            w[i] = switch (kind.category) {
                // A blade: a point that widens to a flat, then a guard step and a narrow tang.
                case WEAPON -> switch (kind) {
                    case HAMMER, MACE -> t < 0.35 ? 0.85 - 0.1 * Math.abs(t - 0.17) : 0.22;
                    case BATTLEAXE, SCYTHE -> t < 0.45 ? 0.35 + 0.55 * Math.sin(Math.PI * t / 0.45) : 0.2;
                    case SPEAR, POLEARM, STAFF -> t < 0.25 ? 0.15 + 2.4 * t : 0.18;
                    case BOW -> 0.2 + 0.25 * Math.sin(Math.PI * t);
                    default -> t < 0.15 ? 0.1 + 3.6 * t : t < 0.8 ? 0.64 - 0.1 * t : 0.25;
                };
                // Armour: a shell that swells in the middle; a helm's crown, a boot's toe.
                case ARMOR -> switch (kind) {
                    case HELMET -> 0.45 + 0.4 * Math.sin(Math.PI * Math.min(1, t * 1.1));
                    case BOOTS -> t < 0.3 ? 0.4 + t : 0.7;
                    case LEGGINGS -> 0.55 + 0.15 * Math.cos(2 * Math.PI * t);
                    default -> 0.6 + 0.3 * Math.sin(Math.PI * t);
                };
                // A tool: a head on a short shank.
                case TOOL -> t < 0.3 ? 0.75 - 0.6 * Math.abs(t - 0.15) : 0.2;
                // A trinket: a small band or disc.
                case TRINKET, UTILITY -> 0.35 + 0.3 * Math.sin(Math.PI * t);
                // Assemblies: a frame, a squared receiver with a grip tang behind it.
                case FRAME -> t < 0.65 ? 0.6 : 0.28;
            };
            w[i] = Math.max(0.08, Math.min(0.95, w[i]));
        }
        return w;
    }

    /**
     * How fast the pour may run where the metal front stands ({@code fill} 0..1): the mold's narrow places want a slow
     * pour. 0..1 of the kiln's full tilt; the pour's best flow at that point.
     */
    public static double channel(ArtifactKind kind, double fill) {
        return channel(profile(kind), fill);
    }

    /** As {@link #channel(ArtifactKind, double)}, for any outline (a relic's matrix: relic forging rework). */
    public static double channel(double[] w, double fill) {
        int i = (int) Math.max(0, Math.min(COLUMNS - 1, Math.floor(fill * COLUMNS)));
        // Wider sections take a faster pour; narrow ones choke.
        return 0.3 + 0.55 * w[i];
    }
}
