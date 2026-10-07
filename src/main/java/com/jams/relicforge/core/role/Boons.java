package com.jams.relicforge.core.role;

import com.jams.relicforge.core.relic.Rarity;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What each built-in boon does and costs. A passive relic's boon is an axis entry (so it rolls,
 * forges and can be reweighted by datapacks like any other); its behaviour lives here, by id.
 *
 * <p>Usage decides how a boon is paid for:
 * <ul>
 *   <li>{@link Usage#ALWAYS} (night sight, magnetism, thorns...) reserves a share of max Mana (or
 *       Stamina, for physical boons) for as long as it is equipped;</li>
 *   <li>{@link Usage#PER_USE} (double jump, dash) spends Stamina each time;</li>
 *   <li>{@link Usage#SUSTAINED} (glide, wall cling) spends Stamina each second it's in use.</li>
 * </ul>
 * Each boon has one number, its {@code magnitude}, growing with rarity, level and potency; what it
 * means depends on the boon (blocks, a share, a count). {@link #cap} keeps it sane.
 */
public final class Boons {
    private Boons() {}

    public enum Usage { ALWAYS, PER_USE, SUSTAINED }

    /** Which family a boon belongs to (also its tag, so other entries can gate on it). */
    public enum Group { MOVEMENT, SENSES, WORK, STANCE }

    /**
     * @param physical  paid with Stamina rather than Mana
     * @param cost      ALWAYS: share of max reserved; PER_USE: Stamina per use; SUSTAINED: Stamina per second
     * @param base      magnitude at Common, level 1
     * @param perTier   magnitude added per rarity step
     * @param cap       most the magnitude can reach
     * @param unit      how the magnitude reads: "blocks", "share" (shown as a percentage), "count", "level"
     * @param radial    widened and extended range grow its magnitude (it's a distance or a radius)
     */
    public record Spec(String id, Group group, Usage usage, boolean physical, double cost, double base, double perTier,
                       double cap, String unit, boolean radial) {}

    private static final Map<String, Spec> SPECS = new LinkedHashMap<>();

    private static void spec(String id, Group g, Usage u, boolean physical, double cost, double base, double perTier, double cap,
                             String unit, boolean radial) {
        SPECS.put(id, new Spec(id, g, u, physical, cost, base, perTier, cap, unit, radial));
    }

    static {
        // Movement.
        spec("double_jump", Group.MOVEMENT, Usage.PER_USE, true, 8, 1, 0.34, 3, "count", false);   // extra jumps in the air
        spec("glide", Group.MOVEMENT, Usage.SUSTAINED, true, 4, 0.55, 0.1, 1.0, "share", false);      // how much of the fall speed it sheds
        spec("wall_cling", Group.MOVEMENT, Usage.SUSTAINED, true, 3, 3, 1, 8, "blocks", false);       // how far it can run along a wall
        spec("dash", Group.MOVEMENT, Usage.PER_USE, true, 12, 4, 1, 9, "blocks", true);               // dash distance
        spec("slow_fall", Group.MOVEMENT, Usage.ALWAYS, false, 0.08, 0.5, 0.1, 0.9, "share", false);   // fall damage taken off
        spec("stride", Group.MOVEMENT, Usage.ALWAYS, true, 0.06, 0.5, 0.15, 1.25, "blocks", false);    // extra step height
        spec("swiftness", Group.MOVEMENT, Usage.ALWAYS, true, 0.1, 0.1, 0.05, 0.4, "share", false);    // walking speed added
        spec("water_walk", Group.MOVEMENT, Usage.ALWAYS, false, 0.12, 1, 0, 1, "none", false);
        // rf98: True Flight. Double-tap jump to take off; Stamina each second you're up. Top airspeed, blocks a second.
        spec("flight", Group.MOVEMENT, Usage.SUSTAINED, true, 5, 10, 2, 20, "blocks", false);
        // Senses and survival.
        spec("night_sight", Group.SENSES, Usage.ALWAYS, false, 0.08, 1, 0, 1, "none", false);
        spec("gills", Group.SENSES, Usage.ALWAYS, false, 0.1, 1, 0, 1, "none", false);
        spec("fireproof", Group.SENSES, Usage.ALWAYS, false, 0.2, 1, 0, 1, "none", false);
        spec("ore_sense", Group.SENSES, Usage.ALWAYS, false, 0.12, 6, 2.5, 18, "blocks", true);       // sensing radius
        spec("life_sense", Group.SENSES, Usage.ALWAYS, false, 0.1, 12, 5, 36, "blocks", true);
        spec("truesight", Group.SENSES, Usage.ALWAYS, false, 0.12, 12, 4, 32, "blocks", true);      // rf100: how far you see what hides
        spec("lantern", Group.SENSES, Usage.ALWAYS, false, 0.06, 10, 1.25, 15, "level", false);       // light level
        // Work and gathering.
        spec("quarry", Group.WORK, Usage.ALWAYS, true, 0.1, 0.2, 0.1, 0.8, "share", false);           // mining speed added
        spec("magnetism", Group.WORK, Usage.ALWAYS, false, 0.08, 4, 1.5, 12, "blocks", true);         // pull radius
        spec("long_reach", Group.WORK, Usage.ALWAYS, false, 0.1, 1, 0.4, 3, "blocks", true);          // reach added
        spec("smelting_touch", Group.WORK, Usage.ALWAYS, false, 0.15, 1, 0, 1, "none", false);
        // Combat stances.
        spec("thorns", Group.STANCE, Usage.ALWAYS, false, 0.12, 0.1, 0.06, 0.4, "share", false);     // damage turned back
        spec("bloodthirst", Group.STANCE, Usage.ALWAYS, true, 0.12, 0.04, 0.025, 0.15, "share", false); // melee damage healed
        spec("bulwark", Group.STANCE, Usage.ALWAYS, true, 0.12, 0.2, 0.08, 0.6, "share", false);     // knockback resisted (and a little armour)
        spec("evasion", Group.STANCE, Usage.ALWAYS, true, 0.14, 0.06, 0.035, 0.25, "share", false);  // chance to slip a hit while moving
        // rf125: Foresight (Fabled): blows show a beat early; a block or parry this many ticks after raising it is perfect.
        spec("foresight", Group.STANCE, Usage.ALWAYS, true, 0.15, 6, 1, 12, "ticks", false);
    }

    public static Optional<Spec> get(String id) {
        return Optional.ofNullable(SPECS.get(id));
    }

    public static List<String> ids() {
        return List.copyOf(SPECS.keySet());
    }

    /** A boon a pack invented: it reserves a little and does what the pack's runtime says (nothing, built in). */
    public static Spec fallback(String id) {
        return new Spec(id, Group.WORK, Usage.ALWAYS, false, 0.1, 1, 0, 1, "none", false);
    }

    /** Armour a bulwark adds alongside its knockback resistance, per rarity step from 1. */
    public static double bulwarkArmor(Rarity r) {
        return 1 + r.ordinal();
    }
}
