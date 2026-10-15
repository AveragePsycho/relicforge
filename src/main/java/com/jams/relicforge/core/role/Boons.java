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
        // rf386: the minimap (core.nav.MapMotif, client.nav.ClientMinimap): the radius of land it shows.
        spec("minimap", Group.SENSES, Usage.ALWAYS, false, 0.06, 32, 12, 80, "blocks", true);
    }

    public static Optional<Spec> get(String id) {
        Spec built = SPECS.get(id);
        return built != null ? Optional.of(built) : Optional.ofNullable(data().get(id));
    }

    // --- boons written as data (rf213) ---------------------------------------------------------

    /** Data boons by id; null until first asked, then the mod's own pool's (as RelicContent starts). */
    private static volatile Map<String, Spec> data;

    /** Takes the data boons (boon entries with effects or rules) from {@code pool}. */
    public static void install(com.jams.relicforge.core.axis.AxisPool pool) {
        Map<String, Spec> out = new LinkedHashMap<>();
        for (com.jams.relicforge.core.axis.AxisEntry e : pool.entries(com.jams.relicforge.core.axis.AxisType.BOON)) {
            if (SPECS.containsKey(e.id()) || !e.composed()) continue;
            out.put(e.id(), e.boon() != null ? withId(e.boon(), e.id()) : dataSpec(e.id(), e.provides()));
        }
        data = out;
    }

    /** Back to the mod's own data boons (tests). */
    public static void reset() {
        data = null;
    }

    private static Map<String, Spec> data() {
        Map<String, Spec> d = data;
        if (d == null) {
            synchronized (Boons.class) {
                if (data == null) install(com.jams.relicforge.core.axis.DefaultAxisPool.create());
                d = data;
            }
        }
        return d;
    }

    /** Whether {@code id} is a boon written as data (its effects and rules are what it does). */
    public static boolean isData(String id) {
        return !SPECS.containsKey(id) && data().containsKey(id);
    }

    /**
     * A data boon that leaves its numbers out: always on, reserving a tenth of Mana (Stamina if it provides
     * "physical_boon"), magnitude 1 at Common growing a quarter per rank to 2 at Mythic.
     */
    public static Spec dataSpec(String id, java.util.Set<String> provides) {
        Group g = Group.STANCE;
        for (Group each : Group.values()) if (provides.contains("boon:" + each.name().toLowerCase(java.util.Locale.ROOT))) g = each;
        return new Spec(id, g, Usage.ALWAYS, provides.contains("physical_boon"), DATA_COST, 1, 0.25, 2, "magnitude", false);
    }

    /** What a data boon reserves when it doesn't say. */
    public static final double DATA_COST = 0.1;
    /** The most a data boon may reserve. */
    public static final double DATA_MAX_COST = 0.4;

    private static Spec withId(Spec s, String id) {
        return new Spec(id, s.group(), s.usage(), s.physical(), s.cost(), s.base(), s.perTier(), s.cap(), s.unit(), s.radial());
    }

    /** A data boon's {@code "boon"} block: {"group", "physical", "cost", "base", "per_tier", "cap"} (always on). */
    public static Spec readData(Object v) {
        if (!(v instanceof Map<?, ?> m)) return null;
        Group g = Group.STANCE;
        Object group = m.get("group");
        if (group != null) {
            try {
                g = Group.valueOf(String.valueOf(group).toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                g = null; // reported by dataProblem
            }
        }
        return new Spec("", g, Usage.ALWAYS, Boolean.TRUE.equals(m.get("physical")), number(m.get("cost"), DATA_COST),
                number(m.get("base"), 1), number(m.get("per_tier"), 0.25), number(m.get("cap"), 2), "magnitude", false);
    }

    public static Map<String, Object> writeData(Spec s) {
        Map<String, Object> j = new LinkedHashMap<>();
        j.put("group", s.group().name().toLowerCase(java.util.Locale.ROOT));
        if (s.physical()) j.put("physical", true);
        j.put("cost", s.cost());
        j.put("base", s.base());
        j.put("per_tier", s.perTier());
        j.put("cap", s.cap());
        return j;
    }

    /** Why a data boon's block can't be used, or null. */
    public static String dataProblem(Spec s) {
        if (s == null) return null;
        if (s.group() == null) return "a boon's \"group\" is movement, senses, work or stance";
        if (s.cost() < 0 || s.cost() > DATA_MAX_COST) return "a data boon reserves between 0 and " + DATA_MAX_COST + " of its pool";
        if (s.base() < 0 || s.perTier() < 0 || s.cap() < s.base()) return "a boon's base and per_tier are 0 or more, and its cap at least its base";
        return null;
    }

    private static double number(Object v, double fallback) {
        return v instanceof Number n ? n.doubleValue() : fallback;
    }

    /** The built-in boons (each with its own runtime). */
    public static List<String> ids() {
        return List.copyOf(SPECS.keySet());
    }

    /** The boons written as data. */
    public static List<String> dataIds() {
        return List.copyOf(data().keySet());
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
