package com.jams.relicforge.core.random;

import java.util.List;
import java.util.function.ToIntFunction;

/**
 * Small deterministic PRNG (SplitMix64). Pass instances explicitly; never share one across
 * unrelated decisions, use {@link #fork(String)} so adding a new decision later does not
 * shift every roll that comes after it.
 */
public final class SeededRandom {
    private long state;

    public SeededRandom(long seed) {
        this.state = seed;
    }

    public long nextLong() {
        state += 0x9E3779B97F4A7C15L;
        return Seeds.mix(state);
    }

    /** Uniform in [0, bound). */
    public int nextInt(int bound) {
        if (bound <= 0) throw new IllegalArgumentException("bound must be positive: " + bound);
        return (int) Math.floorMod(nextLong(), (long) bound);
    }

    /** Uniform in [min, max] inclusive. */
    public int nextInt(int min, int max) {
        return min + nextInt(max - min + 1);
    }

    /** Uniform in [0, 1). */
    public double nextDouble() {
        return (nextLong() >>> 11) * 0x1.0p-53;
    }

    public double nextDouble(double min, double max) {
        return min + nextDouble() * (max - min);
    }

    public boolean chance(double p) {
        return nextDouble() < p;
    }

    public <T> T pick(List<T> items) {
        if (items.isEmpty()) throw new IllegalArgumentException("cannot pick from an empty list");
        return items.get(nextInt(items.size()));
    }

    /** Weighted pick; entries with weight <= 0 are never chosen. Returns null if nothing is pickable. */
    public <T> T pickWeighted(List<T> items, ToIntFunction<T> weight) {
        long total = 0;
        for (T t : items) total += Math.max(0, weight.applyAsInt(t));
        if (total <= 0) return null;
        long roll = Math.floorMod(nextLong(), total);
        for (T t : items) {
            int w = Math.max(0, weight.applyAsInt(t));
            if (roll < w) return t;
            roll -= w;
        }
        throw new IllegalStateException("unreachable");
    }

    /** An independent stream derived from this one's current state and a label. Does not advance this stream. */
    public SeededRandom fork(String label) {
        return new SeededRandom(Seeds.combine(state, Seeds.ofString(label)));
    }
}
