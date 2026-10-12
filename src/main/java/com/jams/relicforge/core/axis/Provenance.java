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
