package com.jams.relicforge.core.relic;

import com.jams.relicforge.core.axis.AxisType;

import java.util.Locale;

/**
 * A qualitative shift fixed at creation time and revealed when the relic reaches
 * {@link #unlockLevel()} (5 or 10). Because it comes from the relic's seed, it can't be rerolled.
 *
 * @param unlockLevel level at which the mutation activates
 * @param kind        what sort of shift it is
 * @param axis        for {@link Kind#ADD_ENTRY}, the axis of the new entry; otherwise null
 * @param entryId     for {@link Kind#ADD_ENTRY}, the new entry id; otherwise null
 */
public record Mutation(int unlockLevel, Kind kind, AxisType axis, String entryId) {

    public enum Kind {
        /** Gains a new motif or modifier. */
        ADD_ENTRY,
        /** Effect magnitude increases. */
        POTENCY,
        /** Cost drops. */
        EFFICIENCY,
        /** Affects one more target. */
        EXTRA_TARGET;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static Mutation addEntry(int level, AxisType axis, String id) {
        return new Mutation(level, Kind.ADD_ENTRY, axis, id);
    }

    public static Mutation simple(int level, Kind kind) {
        if (kind == Kind.ADD_ENTRY) throw new IllegalArgumentException("use addEntry");
        return new Mutation(level, kind, null, null);
    }

    public boolean isActiveAt(int level) {
        return level >= unlockLevel;
    }
}
