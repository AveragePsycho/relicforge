package com.jams.relicforge.core.ui;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * One row of the stack display (rf71): something stacking on a creature, as the client draws it over
 * its head or in the player's HUD. Pure data, so ordering and change detection can be tested.
 *
 * @param kind      what it is (decides the frame colour and the order)
 * @param key       stable identity on that creature (the relic's seed, or 0 for a state)
 * @param icon      glyph id in {@link StackGlyphs} (a facet, a payoff, or a state)
 * @param name      display name ("Creeping Frost", "Water Cascade")
 * @param colour    RGB of the element it comes from
 * @param stacks    stacks held (0 for states without stacks)
 * @param max       most it can hold (0 for states without stacks)
 * @param threshold stacks at which something happens (a payoff), or 0 for none
 * @param ticksLeft ticks until it starts to fade (or ends, for states)
 * @param ready     full, with a consume rule waiting to go off
 */
public record StackEntry(Kind kind, long key, String icon, String name, int colour, int stacks, int max, int threshold,
                         int ticksLeft, boolean ready) {

    public enum Kind {
        /** A signature affliction laid on it. */
        MARK(true),
        /** A signature blessing it bears. */
        BLESSING(false),
        /** A relic's payoff stacks (Cascade, Prison, Rupture, Sunder...). */
        RELIC(true),
        /** Damage over time from a relic. */
        DOT(true),
        /** Frozen in a Cryo-Prison. */
        PRISON(true),
        /** Sundered: takes more damage from everything. */
        SUNDER(true),
        /** Behind a barrier shell (support powers): stacks are tenths of its strength left. */
        BARRIER(false),
        /** A signature brand on it (rf119): one mark, no count. */
        BRAND(true),
        /** A signature vow it keeps, while it holds (rf119). */
        VOW(false),
        /** A power's lasting status it bears for a while (rf258, {@link LastingStatus}): a resist, a guard, a mend... */
        STATUS(false),
        /** A power's lasting status that works against it (rf258): taunted, a weakness, linked... */
        HEX(true);

        private final boolean harmful;

        Kind(boolean harmful) {
            this.harmful = harmful;
        }

        public boolean harmful() {
            return harmful;
        }
    }

    /** At most this many rows are sent for one creature. */
    public static final int MAX_ROWS = 12;

    public StackEntry {
        Objects.requireNonNull(kind);
        icon = Objects.requireNonNullElse(icon, "");
        name = Objects.requireNonNullElse(name, "");
        stacks = Math.max(0, stacks);
        max = Math.max(0, max);
        threshold = Math.max(0, threshold);
        ticksLeft = Math.max(0, ticksLeft);
    }

    /** Has a count worth showing. */
    public boolean stacked() {
        return max > 0;
    }

    /** Share of full stacks held, 0 to 1. */
    public double fill() {
        return max <= 0 ? 0 : Math.min(1.0, (double) stacks / max);
    }

    /**
     * A barrier, then blessings, vows and lasting boons, then afflictions and brands, payoff stacks, damage over
     * time, states and hexes; fullest first within a kind.
     */
    public static final Comparator<StackEntry> ORDER = Comparator.<StackEntry>comparingInt(e -> switch (e.kind()) {
                case BARRIER -> -2;
                case BLESSING, VOW, STATUS -> -1;
                case BRAND -> 0;
                default -> e.kind().ordinal();
            })
            .thenComparing(Comparator.comparingDouble(StackEntry::fill).reversed())
            .thenComparingLong(StackEntry::key);

    /**
     * What a change in the display depends on: everything except the timer, which the client counts down
     * by itself. The server resends when this changes, and now and then to correct the timers.
     */
    public static int changeKey(List<StackEntry> entries) {
        int h = entries.size();
        for (StackEntry e : entries) {
            h = 31 * h + Objects.hash(e.kind, e.key, e.icon, e.name, e.colour, e.stacks, e.max, e.threshold, e.ready);
        }
        return h;
    }

    /**
     * Share of the timer left, given the most ticks seen since it was last refreshed: 1 just refreshed,
     * 0 about to fade.
     */
    public static double timeLeft(double ticksLeft, double ticksAtRefresh) {
        if (ticksAtRefresh <= 0) return 0;
        return Math.max(0, Math.min(1, ticksLeft / ticksAtRefresh));
    }
}
