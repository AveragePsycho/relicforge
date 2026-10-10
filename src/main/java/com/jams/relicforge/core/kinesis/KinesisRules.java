package com.jams.relicforge.core.kinesis;

import com.jams.relicforge.core.element.ElementBook;
import java.util.List;

/**
 * Element kinesis (rf99): the {@code kinesis} delivery moves real material instead of conjuring it. Hold
 * the cast and the relic pulls material out of the world round you into a mass that hangs where you
 * look and follows your aim (it batters whatever it touches); let go and the mass is hurled where you
 * look, harder the bigger it grew; let go while sneaking and it is shaped instead (a wall of solid
 * material, a whip of liquid). The relic's lead element decides the material. Blocks are only
 * borrowed: everything taken from the world goes back where it was a while after the mass is spent.
 * Pure numbers; ticks and blocks throughout.
 */
public final class KinesisRules {
    private KinesisRules() {}

    public static final String DELIVERY = "kinesis";

    /**
     * What a mass is made of.
     *
     * @param solid    drawn as tumbling blocks and shaped into a wall (else a liquid: a wobbling body, shaped into a whip)
     * @param perPulse blocks' worth pulled in each pulse when there is material to hand
     */
    public enum Material {
        EARTH(true, 1.0), WATER(false, 2.0), ICE(true, 1.0), BLOOD(false, 0.5), MAGMA(false, 1.0);

        public final boolean solid;
        public final double perPulse;

        Material(boolean solid, double perPulse) {
            this.solid = solid;
            this.perPulse = perPulse;
        }

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public static Material byIndex(int i) {
            Material[] all = values();
            return all[Math.max(0, Math.min(all.length - 1, i))];
        }
    }

    /**
     * The material for a relic's elements: the first element that names one wins. Water and corrosive draw
     * water, ice freezes it, blood and necrotic draw blood, fire draws lava; everything else (earth, force,
     * psychic, verdant and the rest) heaves the ground. Ice also takes snow (layers, blocks, powder). With none of its
     * material within {@link #GATHER_RADIUS} of where the mass would hang, a kinesis relic can't be cast at all.
     */
    public static Material material(List<String> elements) {
        for (String e : elements) {
            switch (ElementBook.base(e)) {
                case "water", "corrosive" -> { return Material.WATER; }
                case "ice" -> { return Material.ICE; }
                case "blood", "necrotic" -> { return Material.BLOOD; }
                case "fire" -> { return Material.MAGMA; }
                case "earth" -> { return Material.EARTH; }
                default -> { }
            }
        }
        return Material.EARTH;
    }

    /** Most a mass can hold, in blocks, by rarity (common to mythic). */
    private static final double[] CAPACITY = {4, 6, 9, 13, 18};

    public static double capacity(int rarity) {
        return CAPACITY[Math.max(0, Math.min(CAPACITY.length - 1, rarity))];
    }

    /** Blocks' worth pulled in per pulse; rare and better relics pull one more. */
    public static double gather(Material m, int rarity) {
        return m.perPulse + (rarity >= 2 ? (m == Material.BLOOD ? 0.25 : 1) : 0);
    }

    /** How far round the mass (and the caster) material is drawn from. */
    public static final double GATHER_RADIUS = 7;
    /** Blood is drawn from at most this many creatures a pulse. */
    public static final int BLOOD_SOURCES = 3;
    /** Each draw of blood hurts its creature by this share of a cast's damage. */
    public static final double BLOOD_DRAW_SHARE = 0.08;

    public static double fill(double volume, int rarity) {
        return Math.max(0, Math.min(1, volume / capacity(rarity)));
    }

    /** Radius of a mass holding {@code volume} blocks' worth. */
    public static double radius(double volume) {
        return 0.25 + 0.5 * Math.cbrt(Math.max(0, volume));
    }

    /** How far in front of the eyes the mass hangs. */
    public static double holdDistance(double radius) {
        return 2.2 + radius;
    }

    // --- while held -------------------------------------------------------------------------------

    /** Something the held mass touches is struck at most this often. */
    public static final int CONTACT_TICKS = 10;
    /** Each touch: this share of a cast, times how full the mass is (at least a third of it). */
    public static final double CONTACT_SHARE = 0.35;

    public static double contactShare(double fill) {
        return CONTACT_SHARE * Math.max(1 / 3.0, fill);
    }

    // --- hurled -----------------------------------------------------------------------------------

    public static final double HURL_RANGE = 28;
    public static final double HURL_SPEED = 1.4;

    /** A hurl lands as this share of a cast: a scrap of material 0.6, a full mass 2. */
    public static double hurlShare(double fill) {
        return 0.6 + 1.4 * Math.max(0, Math.min(1, fill));
    }

    public static int flightTicks(double distance) {
        return (int) Math.max(3, Math.ceil(distance / HURL_SPEED));
    }

    /** What a landing hits round where it comes down. */
    public static double splash(double volume) {
        return 0.9 + 0.9 * radius(volume);
    }

    // --- shaped -----------------------------------------------------------------------------------

    /** The action a sneaking release is bound to ({@code core.cast.CastBindings}). */
    public static final String SHAPE_ACTION = "kinesis_shape";
    public static final int SHAPE_PRIORITY = 2;

    /** A liquid whip's reach and how much of a cast each lash is. */
    public static double whipReach(double fill) {
        return 3 + 4 * Math.max(0, Math.min(1, fill));
    }

    public static double whipShare(double fill) {
        return 0.5 + 0.8 * Math.max(0, Math.min(1, fill));
    }

    public static final int WHIP_TICKS = 8;
    /** Half the angle a lash sweeps across, in front of the caster. */
    public static final double WHIP_HALF_ANGLE = Math.toRadians(70);

    /** A solid wall's half length (blocks either side of its middle). */
    public static int wallHalf(double fill) {
        return 1 + (int) Math.round(2 * Math.max(0, Math.min(1, fill)));
    }

    // --- borrowed ---------------------------------------------------------------------------------

    /** Borrowed blocks go back this long after the mass is spent. */
    public static final int RETURN_TICKS = 100;
    /** While held, borrowed blocks are kept this long past the last pulse (so a crash or lost mass still returns them). */
    public static final int HOLD_GRACE = 40;
    /** Blocks going back are spread out by this many ticks each, so the ground knits back rather than snapping. */
    public static final int RETURN_STAGGER = 2;
}
