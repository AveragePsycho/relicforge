package com.jams.relicforge.core.rune;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/**
 * Keeps arrays from starving a server (rf84). Each tick a level runs at most {@link #BUDGET} arrays
 * that want to; the rest wait, and the next tick starts after the last one served, so every waiting
 * array is reached within a few ticks however many there are. Signals hop one array per tick (a
 * signal sent this tick is heard next tick), so a loop of linked arrays can't run away within a tick.
 */
public final class Scheduler {
    /** Array runs per tick per level. */
    public static final int BUDGET = 64;

    private long cursor = Long.MIN_VALUE;

    /** Which of {@code wanting} (array ids) run this tick, at most {@code budget}, round robin. */
    public List<Long> pick(Collection<Long> wanting, int budget) {
        List<Long> sorted = new ArrayList<>(wanting);
        sorted.sort(Comparator.naturalOrder());
        List<Long> out = new ArrayList<>();
        if (sorted.isEmpty() || budget <= 0) return out;
        int start = 0;
        while (start < sorted.size() && sorted.get(start) <= cursor) start++;
        for (int i = 0; i < sorted.size() && out.size() < budget; i++) out.add(sorted.get((start + i) % sorted.size()));
        cursor = out.get(out.size() - 1);
        return out;
    }

    public List<Long> pick(Collection<Long> wanting) {
        return pick(wanting, BUDGET);
    }

    /** An array somewhere, for signal links. */
    public record Node(long id, double x, double y, double z) {
        double dist2(Node o) {
            double dx = x - o.x, dy = y - o.y, dz = z - o.z;
            return dx * dx + dy * dy + dz * dz;
        }
    }

    /**
     * Who hears a signal from {@code from}: the {@link Awl#LINKS} nearest of {@code listening} within
     * {@link Awl#SIGNAL_RANGE}, never itself (nearest first; ties by id).
     */
    public static List<Long> links(Node from, Collection<Node> listening) {
        double r2 = Awl.SIGNAL_RANGE * Awl.SIGNAL_RANGE;
        return listening.stream().filter(n -> n.id() != from.id() && n.dist2(from) <= r2)
                .sorted(Comparator.<Node>comparingDouble(n -> n.dist2(from)).thenComparingLong(Node::id))
                .limit(Awl.LINKS).map(Node::id).toList();
    }
}
