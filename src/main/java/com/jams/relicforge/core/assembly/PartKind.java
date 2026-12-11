package com.jams.relicforge.core.assembly;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Assemblies: the kinds of component, where each is made, how it's seated, which runes mean something on it, and its
 * variants. A variant is the shape a station gives the part (a long barrel, a drum feed, a jet nozzle); its numbers
 * are multipliers or additions the {@link AssemblyCompiler} reads by name. Every number here is a first pass for
 * playtesting, not a promise.
 */
public enum PartKind {
    CHAMBER("casting_forge", Gesture.PIN, Role.SOURCE),
    BARREL("casting_forge", Gesture.THREAD, Role.CHANNEL),
    LOCK("casting_forge", Gesture.PIN, null),
    FEED("lathe", Gesture.PRESS, null),
    MUZZLE("casting_forge", Gesture.THREAD, Role.EXIT),
    UNDER("lathe", Gesture.PIN, null),
    STOCK("lathe", Gesture.PRESS, null),
    GRIP("lathe", Gesture.PRESS, null),
    SIGHT("jewellers_bench", Gesture.PRESS, Role.EXIT),
    TANK("casting_forge", Gesture.PRESS, Role.SOURCE),
    PUMP("wire_bench", Gesture.PIN, null),
    HOSE("stitching_frame", Gesture.THREAD, null),
    NOZZLE("lathe", Gesture.THREAD, Role.EXIT),
    DRIVE("wire_bench", Gesture.PIN, Role.SOURCE),
    RESERVOIR("casting_forge", Gesture.PRESS, Role.SOURCE),
    SEAT("inlay_bench", Gesture.PIN, Role.SEAT),
    /** A forged weapon or tool laid on a Drive or Tool frame whole (Q3 A); never a made component. */
    HEAD("", Gesture.PIN, Role.EXIT);

    /** The station that makes it. */
    public final String station;
    public final Gesture gesture;
    /** Where runes on it act, or null if it takes no runes (no grooves). */
    public final Role role;

    PartKind(String station, Gesture gesture, Role role) {
        this.station = station;
        this.gesture = gesture;
        this.role = role;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static PartKind byId(String id) {
        for (PartKind k : values()) if (k.id().equals(id)) return k;
        return null;
    }

    /** Whether runes can be cut into it. */
    public boolean grooved() {
        return role != null && this != HEAD;
    }

    /** A variant: its id, the mounts it can be made in (empty = any), the families it fits, and its numbers. */
    public record Variant(String id, Set<Mount> mounts, Set<Family> families, Map<String, Double> num) {
        public double get(String key, double fallback) {
            Double v = num.get(key);
            return v == null ? fallback : v;
        }

        public boolean in(Mount m) {
            return mounts.isEmpty() || mounts.contains(m);
        }
    }

    /** This kind's variants, the default first. */
    public List<Variant> variants() {
        return VARIANTS.getOrDefault(this, List.of());
    }

    public Variant variant(String id) {
        for (Variant v : variants()) if (v.id().equals(id)) return v;
        return null;
    }

    private static final Set<Mount> ANY = EnumSet.noneOf(Mount.class);
    private static final Set<Mount> LIGHT = EnumSet.of(Mount.LIGHT);
    private static final Set<Mount> NOT_HEAVY = EnumSet.of(Mount.LIGHT, Mount.STANDARD);
    private static final Set<Mount> NOT_LIGHT = EnumSet.of(Mount.STANDARD, Mount.HEAVY);
    private static final Set<Mount> HEAVY_ONLY = EnumSet.of(Mount.HEAVY);
    private static final Set<Family> GUN = EnumSet.of(Family.LOCKWORK);
    private static final Set<Family> SPRAY = EnumSet.of(Family.BELLOWS);
    private static final Set<Family> GUN_SPRAY = EnumSet.of(Family.LOCKWORK, Family.BELLOWS);
    private static final Set<Family> ALL = EnumSet.allOf(Family.class);
    private static final Set<Family> MELEE_TOOL = EnumSet.of(Family.DRIVE, Family.TOOL);

    private static Variant v(String id, Set<Mount> mounts, Set<Family> fams, Object... kv) {
        Map<String, Double> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], ((Number) kv[i + 1]).doubleValue());
        return new Variant(id, mounts, fams, m);
    }

    private static final Map<PartKind, List<Variant>> VARIANTS = new LinkedHashMap<>();

    static {
        VARIANTS.put(CHAMBER, List.of(v("plain", ANY, GUN)));
        // Locks: mode is a FireMode ordinal; rate is shots a second; dmg multiplies each shot; rack is ticks to work it.
        VARIANTS.put(LOCK, List.of(
                v("semi", ANY, GUN, "mode", FireMode.SEMI.ordinal(), "rate", 4, "dmg", 1.0, "heat", 0.05),
                v("bolt", NOT_HEAVY, GUN, "mode", FireMode.BOLT.ordinal(), "rate", 0.8, "dmg", 1.6, "rack", 14, "heat", 0.08),
                v("pump", NOT_HEAVY, GUN, "mode", FireMode.PUMP.ordinal(), "rate", 1.0, "dmg", 1.0, "rack", 12, "heat", 0.06),
                v("burst", ANY, GUN, "mode", FireMode.BURST.ordinal(), "rate", 2, "dmg", 0.75, "burst", 3, "heat", 0.035),
                v("auto", ANY, GUN, "mode", FireMode.AUTO.ordinal(), "rate", 8, "dmg", 0.55, "heat", 0.03),
                v("rotary", HEAVY_ONLY, GUN, "mode", FireMode.ROTARY.ordinal(), "rate", 20, "dmg", 0.35, "spin", 20, "heat", 0.015),
                v("valve", ANY, SPRAY, "mode", FireMode.HELD.ordinal(), "rate", 20, "dmg", 0.2, "heat", 0.01)));
        // Barrels: range in blocks, spread in degrees, speed in blocks a tick, handling added to ready speed.
        VARIANTS.put(BARREL, List.of(
                v("standard", ANY, GUN, "range", 40, "spread", 1.5, "speed", 3.2, "handling", 0, "dmg", 1.0),
                v("snub", NOT_HEAVY, GUN, "range", 16, "spread", 4, "speed", 2.0, "handling", 0.2, "dmg", 0.85),
                v("short", NOT_HEAVY, GUN, "range", 24, "spread", 3, "speed", 2.5, "handling", 0.1, "dmg", 0.95),
                v("long", NOT_LIGHT, GUN, "range", 64, "spread", 0.6, "speed", 4.0, "handling", -0.15, "dmg", 1.1),
                v("bull", NOT_LIGHT, GUN, "range", 64, "spread", 0.3, "speed", 4.0, "handling", -0.25, "dmg", 1.15, "cool", 0.5),
                v("wide", NOT_LIGHT, GUN, "range", 14, "spread", 8, "speed", 2.0, "handling", -0.05, "dmg", 0.45, "pellets", 6),
                v("cluster", HEAVY_ONLY, GUN, "range", 48, "spread", 2.5, "speed", 3.5, "handling", -0.3, "dmg", 1.0, "cool", 0.8)));
        // Feeds: capacity in shots, reload in ticks; coil feeds fire Mana shots (rune only, no cast shot).
        VARIANTS.put(FEED, List.of(
                v("box", ANY, GUN, "capacity", 20, "reload", 40),
                v("grip", LIGHT, GUN, "capacity", 8, "reload", 30),
                v("clip", NOT_HEAVY, GUN, "capacity", 5, "reload", 40),
                v("stick", NOT_HEAVY, GUN, "capacity", 30, "reload", 45),
                v("drum", ANY, GUN, "capacity", 60, "reload", 70),
                v("tube", NOT_HEAVY, GUN, "capacity", 6, "reload", 60, "singles", 1),
                v("belt", HEAVY_ONLY, GUN, "capacity", 100, "reload", 100),
                v("coil", ANY, GUN, "capacity", 40, "reload", 30, "coil", 1)));
        VARIANTS.put(MUZZLE, List.of(
                v("brake", ANY, GUN, "recoil", 0.75),
                v("hush", ANY, GUN, "range", 0.9, "muffle", 1),
                v("choke", ANY, GUN, "spread", 0.6),
                v("hider", ANY, GUN, "recoil", 0.92, "hider", 1)));
        VARIANTS.put(UNDER, List.of(
                v("foregrip", ANY, GUN, "recoil", 0.85, "sway", 0.85, "hold", 1),
                v("handguard", ANY, GUN, "sway", 0.9, "cool", 0.2, "hold", 1),
                v("bipod", NOT_LIGHT, GUN, "braced", 1),
                v("bayonet", ANY, GUN, "stab", 4)));
        VARIANTS.put(STOCK, List.of(
                v("full", NOT_HEAVY, GUN, "recoil", 0.4, "sway", 0.5, "handling", -0.1),
                v("brace", ANY, GUN, "recoil", 0.7, "sway", 0.8),
                v("folding", NOT_HEAVY, GUN, "recoil", 0.6, "sway", 0.7, "handling", 0.05),
                v("spade", HEAVY_ONLY, GUN, "recoil", 0.5, "sway", 0.6)));
        VARIANTS.put(GRIP, List.of(
                v("plain", ANY, ALL, "handling", 0.05),
                v("wrapped", ANY, ALL, "handling", 0.05, "sway", 0.9)));
        VARIANTS.put(SIGHT, List.of(
                v("irons", ANY, GUN_SPRAY, "zoom", 1.1),
                v("bead", ANY, GUN_SPRAY, "zoom", 1.05),
                v("reflex", ANY, GUN_SPRAY, "zoom", 1.25, "sway", 0.9),
                v("scope2", ANY, GUN, "zoom", 2, "sway", 0.95),
                v("scope4", ANY, GUN, "zoom", 4),
                v("scope8", ANY, GUN, "zoom", 8)));
        // Bellows: tank capacity in millibuckets, pump pressure (reach), hose length (reach), nozzle cone and range.
        VARIANTS.put(TANK, List.of(
                v("standard", ANY, SPRAY, "capacity", 2000),
                v("small", ANY, SPRAY, "capacity", 1000, "handling", 0.1),
                v("large", NOT_LIGHT, SPRAY, "capacity", 4000, "handling", -0.15)));
        VARIANTS.put(PUMP, List.of(
                v("hand", ANY, SPRAY, "pressure", 1.0, "flow", 50),
                v("bellows", ANY, SPRAY, "pressure", 1.4, "flow", 70)));
        VARIANTS.put(HOSE, List.of(
                v("short", ANY, SPRAY, "reach", 0),
                v("long", ANY, SPRAY, "reach", 2, "handling", -0.05)));
        VARIANTS.put(NOZZLE, List.of(
                v("cone", ANY, SPRAY, "cone", 30, "range", 6),
                v("jet", ANY, SPRAY, "cone", 6, "range", 10),
                v("mist", ANY, SPRAY, "cone", 50, "range", 4, "potency", 1.25),
                v("glob", ANY, SPRAY, "cone", 10, "range", 12, "lob", 1)));
        VARIANTS.put(DRIVE, List.of(
                v("chain", ANY, MELEE_TOOL, "grind", 1),
                v("piston", ANY, MELEE_TOOL, "charge", 30, "blow", 2.0),
                v("flywheel", ANY, MELEE_TOOL, "combo", 4, "blow", 2.0),
                v("arc_coil", ANY, MELEE_TOOL, "arc", 1)));
        VARIANTS.put(RESERVOIR, List.of(
                v("vial", ANY, MELEE_TOOL, "charge", 20),
                v("coil", ANY, MELEE_TOOL, "charge", 60, "mana", 1)));
        VARIANTS.put(SEAT, List.of(v("enchant", ANY, EnumSet.of(Family.TOOL))));
        VARIANTS.put(HEAD, List.of(v("forged", ANY, MELEE_TOOL)));
    }
}
