package com.jams.relicforge.core.fate;

import com.jams.relicforge.core.data.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a Fateweaver relic carries (core.rite.FateweaverRite), kept on its stack: the knots its loom has learned, how
 * far along the chain is (blows shared across threads), and which knot a cast lays. The threads themselves live in
 * the world for a few seconds and are kept in memory (fate.FateService). Pure and immutable.
 */
public record Loom(Set<String> learned, int blows, String readied) {

    public static final Loom EMPTY = new Loom(Set.of(), 0, Knot.SINGLE.id());

    public Loom {
        Set<String> l = new LinkedHashSet<>();
        if (learned != null) for (String k : learned) if (Knot.byId(k).pattern() && Knot.byId(k).id().equals(k)) l.add(k);
        learned = Set.copyOf(l);
        blows = Math.max(0, blows);
        readied = Knot.byId(readied).id();
    }

    public boolean knows(Knot k) {
        return k == Knot.SINGLE || learned.contains(k.id());
    }

    /** The knot a cast lays on a relic of {@code spec}: the readied pattern if it may lay one, else a single tie. */
    public Knot laid(FateSpec spec) {
        Knot k = Knot.byId(readied);
        return k.pattern() && (!spec.fabled() || !knows(k)) ? Knot.SINGLE : k;
    }

    /** What the loom offers to ready on a relic of {@code spec}: a single tie, and every pattern learned (Fabled). */
    public List<Knot> offered(FateSpec spec) {
        List<Knot> out = new ArrayList<>(List.of(Knot.SINGLE));
        if (spec.fabled()) for (Knot k : Knot.values()) if (k.pattern() && knows(k)) out.add(k);
        return out;
    }

    public Loom withReadied(Knot k) {
        return new Loom(learned, blows, k.id());
    }

    public Loom learn(Knot k) {
        if (!k.pattern() || knows(k)) return this;
        Set<String> l = new LinkedHashSet<>(learned);
        l.add(k.id());
        return new Loom(l, blows, readied);
    }

    /** {@code n} more blows shared across threads: the chain is learned at {@link Knot#CHAIN_BLOWS}. */
    public Loom shared(int n) {
        Loom after = new Loom(learned, blows + Math.max(0, n), readied);
        return after.blows >= Knot.CHAIN_BLOWS ? after.learn(Knot.CHAIN) : after;
    }

    // --- patterns (pure geometry, for the runtime and the tests) -------------------------------------------------

    /**
     * A chain through {@code points} from the first: each next link is the nearest point not yet chained, at most
     * {@code max} points in all. Returns the indices in chain order.
     */
    public static List<Integer> chain(List<double[]> points, int max) {
        List<Integer> order = new ArrayList<>();
        if (points.isEmpty()) return order;
        boolean[] used = new boolean[points.size()];
        int at = 0;
        used[0] = true;
        order.add(0);
        while (order.size() < max) {
            int best = -1;
            double bestD = Double.MAX_VALUE;
            for (int i = 0; i < points.size(); i++) {
                if (used[i]) continue;
                double d = dist2(points.get(at), points.get(i));
                if (d < bestD) {
                    bestD = d;
                    best = i;
                }
            }
            if (best < 0) break;
            used[best] = true;
            order.add(best);
            at = best;
        }
        return order;
    }

    /** A web round {@code points[0]}: the {@code max - 1} nearest others, nearest first (indices). */
    public static List<Integer> web(List<double[]> points, int max) {
        List<Integer> others = new ArrayList<>();
        for (int i = 1; i < points.size(); i++) others.add(i);
        others.sort((a, b) -> Double.compare(dist2(points.get(0), points.get(a)), dist2(points.get(0), points.get(b))));
        return others.subList(0, Math.min(others.size(), Math.max(0, max - 1)));
    }

    private static double dist2(double[] a, double[] b) {
        double dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
        return dx * dx + dy * dy + dz * dz;
    }

    // --- saving ----------------------------------------------------------------------------------------------

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("learned", new ArrayList<Object>(learned));
        m.put("blows", (double) blows);
        m.put("readied", readied);
        return Json.write(m);
    }

    public static Loom fromJson(String text) {
        if (text == null || text.isBlank()) return EMPTY;
        try {
            Map<String, Object> m = Json.parseObject(text);
            Set<String> l = new LinkedHashSet<>();
            if (m.get("learned") instanceof List<?> list) for (Object o : list) l.add(String.valueOf(o));
            return new Loom(l, m.get("blows") instanceof Number n ? n.intValue() : 0, m.get("readied") instanceof String s ? s : Knot.SINGLE.id());
        } catch (RuntimeException e) {
            return EMPTY;
        }
    }
}
