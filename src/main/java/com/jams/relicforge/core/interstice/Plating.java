package com.jams.relicforge.core.interstice;

import com.jams.relicforge.core.random.Seeds;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Blight's road (Nether/End expansion 4.5, step 6): plating on the Strands. The Annex's own Strands are plated end to
 * end. From them it creeps along the web, one Strand-length of "front" at a time: a Strand {@code hop} Strands out from
 * the Annex's road is plated from its nearer end over {@code front - (hop - 1)} of its length. The front follows the
 * overworld's Blight strain (a day or so behind, never jumping), so the web is a readout of the world's strain.
 *
 * <p>Plating lies in {@link #SEG}-block segments, each with {@link #KNOTS} lit knots on its top; break a segment's knots
 * and it falls away clean, and stays clean for {@link #GRACE} before the front may take it again. Rev 3: it never does
 * anything to the rooms; it's a place to go. Pure.
 */
public final class Plating {
    private Plating() {}

    /** A segment's length along its Strand, its knots, and the knots' places in it. */
    public static final int SEG = 48, KNOTS = 2, KNOT_AT = 12, KNOT_GAP = 24;
    /** Furthest it ever creeps from the Annex's road (Strands), and strain per Strand of front. */
    public static final int MAX_HOPS = 3;
    public static final double PER_STRAIN = 1 / 40.0;
    /** How fast the front follows its target, per day, out and back. */
    public static final double GROW_PER_DAY = 0.5, SHRINK_PER_DAY = 0.25;
    public static final long DAY = 24000;
    /** A segment cut clean stays clean this long. */
    public static final long GRACE = 2 * DAY;

    /** Where the front wants to be at {@code strain} (the strongest overworld Hive's). */
    public static double target(int strain) {
        return Math.max(0, Math.min(MAX_HOPS, strain * PER_STRAIN));
    }

    /** The front after {@code ticks} chasing {@code target}. */
    public static double step(double front, double target, long ticks) {
        double days = ticks / (double) DAY;
        if (front < target) return Math.min(target, front + GROW_PER_DAY * days);
        return Math.max(target, front - SHRINK_PER_DAY * days);
    }

    /** How much of a Strand {@code hop} out is plated at {@code front} (0 to 1). The Annex's own (hop 0) always all. */
    public static double fraction(int hop, double front) {
        if (hop == 0) return 1;
        return Math.max(0, Math.min(1, front - (hop - 1)));
    }

    /** How far out a Strand is from the Annex's road, and whether its nearer end is its low-u knot. */
    public record Reach(int hop, boolean fromLow) {}

    private static final Map<Long, Map<Long, Reach>> CACHE = new HashMap<>();

    /** Every Strand within {@link #MAX_HOPS} of the Annex's road, by id (cached per web). */
    public static Map<Long, Reach> reaches(StrandWeb web) {
        synchronized (CACHE) {
            Map<Long, Reach> hit = CACHE.get(web.webSeed());
            if (hit != null) return hit;
        }
        Map<Long, Reach> out = new HashMap<>();
        Map<Long, Integer> nodeHop = new HashMap<>();
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        // The road: from the Knot along Annex Strands only.
        ArrayDeque<int[]> road = new ArrayDeque<>();
        road.add(new int[] {0, 0});
        nodeHop.put(node(0, 0), 0);
        while (!road.isEmpty()) {
            int[] n = road.poll();
            queue.add(n);
            for (StrandWeb.Strand s : web.at(n[0], n[1])) {
                if (s.room != Room.ANNEX) continue;
                out.put(s.id, new Reach(0, true));
                StrandWeb.Node o = other(s, n[0], n[1]);
                if (nodeHop.putIfAbsent(node(o.i(), o.j()), 0) == null) road.add(new int[] {o.i(), o.j()});
            }
        }
        // Out from it, a Strand at a time.
        while (!queue.isEmpty()) {
            int[] n = queue.poll();
            int h = nodeHop.get(node(n[0], n[1]));
            if (h >= MAX_HOPS) continue;
            for (StrandWeb.Strand s : web.at(n[0], n[1])) {
                if (out.containsKey(s.id)) continue;
                boolean fromA = s.a.i() == n[0] && s.a.j() == n[1];
                StrandWeb.Node near = fromA ? s.a : s.b, o = fromA ? s.b : s.a;
                out.put(s.id, new Reach(h + 1, lowU(s, near)));
                if (nodeHop.putIfAbsent(node(o.i(), o.j()), h + 1) == null) queue.add(new int[] {o.i(), o.j()});
            }
        }
        synchronized (CACHE) {
            if (CACHE.size() > 4) CACHE.clear();
            CACHE.put(web.webSeed(), out);
        }
        return out;
    }

    private static long node(int i, int j) {
        return (long) i << 32 | (j & 0xFFFFFFFFL);
    }

    private static StrandWeb.Node other(StrandWeb.Strand s, int i, int j) {
        return s.a.i() == i && s.a.j() == j ? s.b : s.a;
    }

    /** Whether node {@code n} is {@code s}'s low-u end. */
    static boolean lowU(StrandWeb.Strand s, StrandWeb.Node n) {
        int nu = s.alongZ ? n.z() : n.x(), ou = s.alongZ ? (n == s.a ? s.b.z() : s.a.z()) : (n == s.a ? s.b.x() : s.a.x());
        return nu <= ou;
    }

    // ---- segments ---------------------------------------------------------------------------------------------------

    public static int segments(StrandWeb.Strand s) {
        return Math.max(0, (s.uTo() - s.uFrom()) / SEG + 1);
    }

    public static int segFrom(StrandWeb.Strand s, int k) {
        return s.uFrom() + k * SEG;
    }

    public static int segTo(StrandWeb.Strand s, int k) {
        return Math.min(s.uTo(), segFrom(s, k) + SEG - 1);
    }

    /** The segment holding long-axis block {@code u}, or -1. */
    public static int segAt(StrandWeb.Strand s, int u) {
        if (u < s.uFrom() || u > s.uTo()) return -1;
        return (u - s.uFrom()) / SEG;
    }

    /** A segment's key (for what's built and what's cut clean). */
    public static long key(StrandWeb.Strand s, int k) {
        return Seeds.combine(s.id, k + 0x51A7);
    }

    /** Whether segment {@code k} of {@code s} lies under the front (before any cutting). */
    public static boolean plated(StrandWeb.Strand s, Reach r, int k, double front) {
        if (r == null) return false;
        double f = fraction(r.hop(), front);
        if (f <= 0) return false;
        if (f >= 1) return true;
        double span = Math.max(1, s.uTo() - s.uFrom() + 1);
        int lo = segFrom(s, k) - s.uFrom(), hi = segTo(s, k) - s.uFrom() + 1;
        // How far its leading edge is from the nearer end, as a share of the Strand.
        double from = r.fromLow() ? lo / span : (span - hi) / span;
        return from < f;
    }

    /** Whether a segment is plated now: under the front, and not cut clean within {@link #GRACE}. */
    public static boolean standing(boolean underFront, long cutAt, long now) {
        return underFront && (cutAt < 0 || now - cutAt >= GRACE);
    }

    /** The long-axis blocks of a segment's knots. */
    public static List<Integer> knots(StrandWeb.Strand s, int k) {
        List<Integer> out = new ArrayList<>();
        for (int n = 0; n < KNOTS; n++) {
            int u = segFrom(s, k) + KNOT_AT + n * KNOT_GAP;
            if (u <= segTo(s, k) - 2) out.add(u);
        }
        return out;
    }
}
