package com.jams.relicforge.core.covenant;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * What a covenant spirit is good at (rf446), read off the creature it was when it was tamed. A spirit carries up to
 * two from its trial; fusing can carry more ({@link CovenantSpec#maxTraits()}). Each trait does something while the
 * spirit is out, and, at Mythic, something for you while you wear it as a mantle ({@link #MANTLE}).
 */
public final class SpiritTraits {
    private SpiritTraits() {}

    /** Tough: half again its health. */
    public static final String STURDY = "sturdy";
    /** Hits hard: a quarter more attack. */
    public static final String FIERCE = "fierce";
    /** Quick on its feet: a fifth faster. */
    public static final String SWIFT = "swift";
    /** Flew in life: it comes back winged. */
    public static final String WINGED = "winged";
    /** Swam in life: it comes back finned. */
    public static final String TIDAL = "tidal";
    /** Fire never hurt it: its blows set things alight. */
    public static final String BURNING = "burning";
    /** Its bite poisons. */
    public static final String VENOMOUS = "venomous";
    /** Gentle in life: it mends you while it stays near. */
    public static final String WARDING = "warding";

    /** Every trait, in the order a creature is read for them (the first two that fit are kept). */
    public static final List<String> ALL = List.of(WINGED, TIDAL, BURNING, VENOMOUS, FIERCE, STURDY, SWIFT, WARDING);
    /** What a trial takes from the creature at most. */
    public static final int FROM_TRIAL = 2;

    /**
     * The vanilla effect each trait lends the bearer of a Mythic mantle (rf446), by registry id. Venomous has none: worn,
     * it makes your own blows poison instead.
     */
    public static final Map<String, String> MANTLE = Map.of(
            STURDY, "minecraft:resistance",
            FIERCE, "minecraft:strength",
            SWIFT, "minecraft:speed",
            WINGED, "minecraft:slow_falling",
            TIDAL, "minecraft:dolphins_grace",
            BURNING, "minecraft:fire_resistance",
            WARDING, "minecraft:regeneration");

    /**
     * The creature as a trial sees it.
     *
     * @param health     max health
     * @param attack     attack damage (0 for one that doesn't fight)
     * @param speed      movement speed attribute (0.25 a zombie's, 0.3 a spider's)
     * @param habitat    {@code core.summon.Remains} habitat: land, air or sea
     * @param hostile    a monster
     * @param fireImmune fire never hurts it
     * @param venomous   its bite poisons (spiders, bees, witches...)
     */
    public record Creature(double health, double attack, double speed, String habitat, boolean hostile, boolean fireImmune,
                           boolean venomous) {}

    /** The traits a creature brings into a covenant, at most {@link #FROM_TRIAL}, in {@link #ALL}'s order. */
    public static List<String> of(Creature c) {
        List<String> out = new ArrayList<>();
        for (String t : ALL) {
            if (out.size() >= FROM_TRIAL) break;
            boolean fits = switch (t) {
                case WINGED -> "air".equals(c.habitat());
                case TIDAL -> "sea".equals(c.habitat());
                case BURNING -> c.fireImmune();
                case VENOMOUS -> c.venomous();
                case FIERCE -> c.attack() >= 6;
                case STURDY -> c.health() >= 30;
                case SWIFT -> c.speed() >= 0.3;
                case WARDING -> !c.hostile() && c.attack() < 3;
                default -> false;
            };
            if (fits) out.add(t);
        }
        // Everything brings something: a plain monster is fierce, a plain beast is warding.
        if (out.isEmpty()) out.add(c.hostile() ? FIERCE : WARDING);
        return List.copyOf(out);
    }

    public static double healthMultiplier(List<String> traits) {
        return traits.contains(STURDY) ? 1.5 : 1.0;
    }

    public static double attackMultiplier(List<String> traits) {
        return traits.contains(FIERCE) ? 1.25 : 1.0;
    }

    public static double speedMultiplier(List<String> traits) {
        return traits.contains(SWIFT) ? 1.2 : 1.0;
    }

    /**
     * Two trait lists joined for a fused spirit: the first's, then the second's it lacks, up to {@code max}.
     */
    public static List<String> union(List<String> a, List<String> b, int max) {
        List<String> out = new ArrayList<>();
        for (String t : a) if (!out.contains(t) && out.size() < max) out.add(t);
        for (String t : b) if (!out.contains(t) && out.size() < max) out.add(t);
        return List.copyOf(out);
    }
}
