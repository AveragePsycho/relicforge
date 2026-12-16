package com.jams.relicforge.core.axis;

import com.jams.relicforge.core.relic.Mutation;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.Set;
import java.util.TreeSet;
import java.util.function.ToIntFunction;

/**
 * Relic provenance (rf279). An entry with an {@link AxisEntry#origin() origin} belongs to one place or boss (the Lobby's
 * five, "relicforge:lobby") and never rolls on an ordinary relic: only when a relic is generated with that origin, or
 * forged from an input that already carries it (Jams, 84C). These are the gates every rolling path shares.
 */
public final class Provenance {
    private Provenance() {}

    /** The Backrooms Lobby (Level 0): the Custodian's own entries. */
    public static final String LOBBY = "relicforge:lobby";
    /** rf282: the Pool Rooms: the Lifeguard's own entries. */
    public static final String POOL_ROOMS = "relicforge:pool_rooms";
    /** rf282: the Parkade (Level 2's car park): the Attendant's own entries. */
    public static final String PARKADE = "relicforge:parkade";
    /** rf282: the Boiler Rooms (Level 2): the Foreman's own entries. */
    public static final String BOILER_ROOMS = "relicforge:boiler_rooms";
    /** rf289: the Hotel: the Night Manager's own entries. */
    public static final String HOTEL = "relicforge:hotel";
    /** rf289: the Mall: the Floorwalker's own entries. */
    public static final String MALL = "relicforge:mall";
    /** rf291: the Library: the Archivist's own entries. */
    public static final String LIBRARY = "relicforge:library";
    /** rf291: the School: the Principal's own entries. */
    public static final String SCHOOL = "relicforge:school";
    /** Plan 3: the Research Floor: the Head of Security's own entries. */
    public static final String RESEARCH_FLOOR = "relicforge:research_floor";
    /** Abyss step 6: the Abyss: the Leviathan's own entries. */
    public static final String ABYSS = "relicforge:abyss";
    /** Nether/End step 8: what the Wither burns into an Ashen relic (core.rank.Evolutions). */
    public static final String ASHEN = "relicforge:ashen";
    /**
     * Strange side step 3 (RM1-RM16): the Off-Plan floors' own odd entries. Ordinary Facsimiles on a Misfiled floor or
     * deeper carry them (core.backrooms.FloorStock#OFF_PLAN), and Acting Heads that deep roll them half the time. Not a
     * Backrooms floor stock: no Lost Property, provisions or memos of its own.
     */
    public static final String OFF_PLAN = "relicforge:off_plan";

    /** The Bloom (zombie outbreak thread E): the shared kit's relic versions, on any Bloomed's drop. */
    public static final String BLOOM = "relicforge:bloom";

    /** The Bloom strain {@code strain}'s own entries ("dweller" to "relicforge:bloom/dweller"). */
    public static String bloomOf(String strain) {
        return BLOOM + "/" + strain;
    }

    /** Whether {@code origin} is the Bloom's (shared or a strain's). */
    public static boolean isBloom(String origin) {
        return origin != null && (origin.equals(BLOOM) || origin.startsWith(BLOOM + "/"));
    }

    /**
     * rf281: the floor stock of a Backrooms level, "relicforge:floor/parkade": the entries the level's ordinary Facsimiles
     * carry (and Lost Property holds), apart from its Department Head's own (which carry the level's plain origin).
     */
    public static final String FLOOR = "floor/";

    /** The floor-stock origin of the level {@code levelOrigin} ("relicforge:parkade" to "relicforge:floor/parkade"). */
    public static String floorOf(String levelOrigin) {
        int c = levelOrigin.indexOf(':');
        if (c < 0 || levelOrigin.startsWith(FLOOR, c + 1)) return levelOrigin;
        return levelOrigin.substring(0, c + 1) + FLOOR + levelOrigin.substring(c + 1);
    }

    /** The level an origin belongs to: "relicforge:floor/parkade" and "relicforge:parkade" both give "relicforge:parkade". */
    public static String levelOf(String origin) {
        int c = origin.indexOf(':');
        return c >= 0 && origin.startsWith(FLOOR, c + 1) ? origin.substring(0, c + 1) + origin.substring(c + 1 + FLOOR.length()) : origin;
    }

    /** Whether {@code origin} is a level's floor stock. */
    public static boolean isFloor(String origin) {
        int c = origin.indexOf(':');
        return c >= 0 && origin.startsWith(FLOOR, c + 1);
    }

    /** Whether {@code e} may be rolled fresh where only {@code allowed} origins are welcome (an ordinary entry always may). */
    public static boolean allowed(AxisEntry e, Set<String> allowed) {
        return !e.hasOrigin() || allowed.contains(e.origin());
    }

    /**
     * {@code weight} with every origin entry outside {@code allowed} at 0. A zero weight drops out of
     * {@code SeededRandom.pickWeighted}'s total, so a roll draws exactly as it would from a pool without those entries.
     */
    public static ToIntFunction<AxisEntry> gate(ToIntFunction<AxisEntry> weight, Set<String> allowed) {
        return e -> allowed(e, allowed) ? weight.applyAsInt(e) : 0;
    }

    /** The origins a relic carries: those of any of its entries (dormant ones too), looked up in {@code pool}. Sorted. */
    public static Set<String> originsOf(RelicGenome g, AxisPool pool) {
        Set<String> out = new TreeSet<>();
        add(out, pool, AxisType.DELIVERY, g.delivery());
        add(out, pool, AxisType.FORM, g.form());
        add(out, pool, AxisType.TRIGGER, g.trigger());
        add(out, pool, AxisType.BOON, g.boon());
        for (String id : g.payloads()) add(out, pool, AxisType.PAYLOAD, id);
        for (String id : g.motifs()) add(out, pool, AxisType.MOTIF, id);
        for (String id : g.modifiers()) add(out, pool, AxisType.MODIFIER, id);
        for (String id : g.elements()) add(out, pool, AxisType.ELEMENT, id);
        for (Mutation m : g.dormant()) {
            if (m.kind() == Mutation.Kind.ADD_ENTRY && m.axis() != null) add(out, pool, m.axis(), m.entryId());
        }
        return out;
    }

    /** Whether a relic carries any origin entry. */
    public static boolean carriesAny(RelicGenome g, AxisPool pool) {
        return !originsOf(g, pool).isEmpty();
    }

    private static void add(Set<String> out, AxisPool pool, AxisType axis, String id) {
        if (id == null || id.isEmpty()) return;
        pool.get(axis, id).filter(AxisEntry::hasOrigin).ifPresent(e -> out.add(e.origin()));
    }
}
