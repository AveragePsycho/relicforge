package com.jams.relicforge.core.rune;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/**
 * One carved array's timing (rf92): whether its triggers hold, when it may fire again, which trigger
 * counts toward "every", and the firings a delay or a repeat has queued. The runtime senses the world and
 * carries the firings out; everything about when lives here, so it can be tested without a world.
 */
public final class ArrayClock {
    /** Ticks between the firings of a repeat. */
    public static final int REPEAT_GAP = 4;

    private long restUntil = Long.MIN_VALUE;
    private long lastPulse = Long.MIN_VALUE;
    private int triggers;
    private final List<Long> pending = new ArrayList<>();

    /** Whether {@code p}'s triggers hold, given which hold as sensed ("not" already folded in here). */
    public static boolean holds(Program p, Predicate<Program.Step> sensed) {
        if (p.triggers().isEmpty()) return false;
        boolean any = false, all = true;
        for (Program.Step t : p.triggers()) {
            boolean v = sensed.test(t) != t.negated();
            any |= v;
            all &= v;
        }
        return p.all() ? all : any;
    }

    /** Whether a pulse of {@code periodTicks} is due at {@code now} (and marks it taken). */
    public boolean pulse(long now, int periodTicks) {
        if (lastPulse != Long.MIN_VALUE && now - lastPulse < Math.max(1, periodTicks)) return false;
        lastPulse = now;
        return true;
    }

    /** Resting after its last firing: its triggers aren't even sensed. */
    public boolean resting(long now) {
        return now < restUntil;
    }

    /**
     * The triggers held at {@code now} and {@code charge} is enough: queues its firings (after any delay,
     * {@link #REPEAT_GAP} apart) and rests. False when it rests, can't pay, or "every" skips this one; a
     * skipped trigger still rests the array, so "every 3rd" means every 3rd time it would have fired.
     */
    public boolean trigger(long now, Program p, double charge) {
        if (resting(now) || charge + 1e-9 < p.cost()) return false;
        restUntil = now + p.restTicks();
        triggers++;
        if (triggers % Math.max(1, p.mods().every()) != 0) return false;
        for (int i = 0; i < Math.max(1, p.mods().repeats()); i++) pending.add(now + p.mods().delay() + (long) i * REPEAT_GAP);
        return true;
    }

    /** Firings due at {@code now}, taken off the queue. */
    public int due(long now) {
        int n = 0;
        for (var it = pending.iterator(); it.hasNext(); ) {
            if (it.next() <= now) {
                it.remove();
                n++;
            }
        }
        return n;
    }

    public boolean idle() {
        return pending.isEmpty();
    }

    /** Something an array could pick: how far it is and how much health it has. */
    public record Candidate<T>(T thing, double distance, double health) {}

    /** {@code pick} (nearest, weakest, strongest, all) of {@code from}, at most {@code count}. */
    public static <T> List<T> pick(List<Candidate<T>> from, String pick, int count) {
        Comparator<Candidate<T>> by = switch (pick) {
            case "weakest" -> Comparator.<Candidate<T>>comparingDouble(Candidate::health).thenComparingDouble(Candidate::distance);
            case "strongest" -> Comparator.<Candidate<T>>comparingDouble(c -> -c.health()).thenComparingDouble(Candidate::distance);
            default -> Comparator.comparingDouble(Candidate::distance);
        };
        return from.stream().sorted(by).limit(Math.max(0, count)).map(Candidate::thing).toList();
    }
}
