package com.jams.relicforge.core.leaf.margin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Margin's shape (New Leaf depth pass, Jams all A): about 530 places drawn round the Gutter. Six sectors, one per
 * attribute, clockwise from the top. In each: a spine from the hub ring out to the sector's Incipit, two Seal roads off
 * either side of the spine, four clusters of four Glosses past the Incipit (a Hand between each pair), a Rubric at the
 * end of each cluster's road, a road out along the axis through the sector's Well to its Binding, and a link to the
 * next sector's first cluster. The hub ring round the Gutter joins the sectors and holds four more Wells. Past each
 * Binding lie the twelve places a Quire stitched there can graft on (keys "q.might.0", "q.might.n1", "w.q.might").
 *
 * <p>Pure and deterministic: the same web every time, so plans saved by key stay valid. Keys are positional
 * ("s.might.c2.e" is the entry Stroke of Might's third cluster) so a change elsewhere doesn't move them.
 */
public final class MarginWeb {
    private final List<MarginNode> nodes;
    private final int[][] adjacent;
    private final Map<String, Integer> byKey;

    private MarginWeb(List<MarginNode> nodes, List<List<Integer>> adj) {
        this.nodes = Collections.unmodifiableList(nodes);
        this.adjacent = new int[nodes.size()][];
        for (int i = 0; i < nodes.size(); i++) adjacent[i] = adj.get(i).stream().mapToInt(Integer::intValue).toArray();
        Map<String, Integer> k = new HashMap<>();
        for (MarginNode n : nodes) k.put(n.key(), n.index());
        this.byKey = Collections.unmodifiableMap(k);
    }

    public List<MarginNode> nodes() {
        return nodes;
    }

    public MarginNode node(int index) {
        return nodes.get(index);
    }

    /** The place with this key, or null. */
    public MarginNode node(String key) {
        Integer i = key == null ? null : byKey.get(key);
        return i == null ? null : nodes.get(i);
    }

    /** The places joined to {@code index}. */
    public int[] adjacent(int index) {
        return adjacent[index];
    }

    public boolean joined(int a, int b) {
        for (int n : adjacent[a]) if (n == b) return true;
        return false;
    }

    /** The Incipit key of sector {@code s} (6: the Gutter). */
    public static String incipit(int s) {
        return "incipit." + (s >= 0 && s < 6 ? MarginContent.SECTORS[s] : "gutter");
    }

    /**
     * How big a Quire place {@code key} needs in its Binding (1 Small, 2 Medium, 3 Large), or 0 when it isn't a Quire's
     * place at all.
     */
    public static int graftNeed(String key) {
        if (key == null) return 0;
        if (key.startsWith("w.q.")) return Quire.LARGE;
        if (!key.startsWith("q.")) return 0;
        return switch (key.substring(key.lastIndexOf('.') + 1)) {
            case "0", "1", "2", "n0" -> Quire.SMALL;
            case "3", "4", "5", "n1" -> Quire.MEDIUM;
            default -> Quire.LARGE;
        };
    }

    /** The notable a Quire place holds (0-2), or -1. */
    public static int graftNotable(String key) {
        int dot = key.lastIndexOf('.');
        return key.startsWith("q.") && key.startsWith("n", dot + 1) ? key.charAt(dot + 2) - '0' : -1;
    }

    private static MarginWeb standard;

    /** The one Margin every player writes in. */
    public static synchronized MarginWeb standard() {
        if (standard == null) standard = build();
        return standard;
    }

    // ---- the drawing ----------------------------------------------------------------------------------------------------

    private static final class Builder {
        final List<MarginNode> nodes = new ArrayList<>();
        final List<List<Integer>> adj = new ArrayList<>();
        final int[] strokes = new int[7];

        int add(String key, MarginNode.Kind kind, int sector, double r, double axisDeg, double offDeg) {
            double a = Math.toRadians(axisDeg + offDeg);
            Map<String, Double> stats = Map.of();
            if (kind == MarginNode.Kind.STROKE) stats = MarginContent.stroke(sector, strokes[sector + 1]++);
            nodes.add(new MarginNode(nodes.size(), key, kind, sector, Math.round(r * Math.cos(a) * 10) / 10.0,
                    Math.round(r * Math.sin(a) * 10) / 10.0, stats));
            adj.add(new ArrayList<>());
            return nodes.size() - 1;
        }

        int stroke(String key, int sector, double r, double axis, double off) {
            return add(key, MarginNode.Kind.STROKE, sector, r, axis, off);
        }

        void link(int a, int b) {
            if (a == b || adj.get(a).contains(b)) return;
            adj.get(a).add(b);
            adj.get(b).add(a);
        }

        /** A road of Strokes from {@code from}, one per (r, off) pair; returns the last. */
        int road(int from, String key, int sector, double axis, double... rOff) {
            int prev = from;
            for (int i = 0; i + 1 < rOff.length; i += 2) {
                int n = stroke(key + "." + (i / 2), sector, rOff[i], axis, rOff[i + 1]);
                link(prev, n);
                prev = n;
            }
            return prev;
        }
    }

    /** Sector {@code s}'s axis on the page (degrees, y down, the top is -90). */
    public static double axis(int s) {
        return -90 + 60 * s;
    }

    private static MarginWeb build() {
        Builder b = new Builder();
        int gutter = b.add(incipit(6), MarginNode.Kind.INCIPIT, -1, 0, 0, 0);
        int[] junction = new int[6];
        int[] firstCluster = new int[6];
        int[] lastCluster = new int[6];
        // The hub: a road from the Gutter to each sector's junction, then the ring between junctions.
        for (int s = 0; s < 6; s++) {
            double ax = axis(s);
            int g = b.road(gutter, "s.hub.g" + s, -1, ax, 55, 0, 110, 0);
            junction[s] = b.stroke("s.hub.j" + s, -1, 160, ax, 0);
            b.link(g, junction[s]);
        }
        for (int s = 0; s < 6; s++) {
            double ax = axis(s);
            boolean well = s == 0 || s == 1 || s == 3 || s == 4;
            int r0 = b.stroke("s.hub.r" + s + ".0", -1, 160, ax, 15);
            int r1 = well ? b.add("w.hub" + s, MarginNode.Kind.WELL, -1, 160, ax, 30) : b.stroke("s.hub.r" + s + ".1", -1, 160, ax, 30);
            int r2 = b.stroke("s.hub.r" + s + ".2", -1, 160, ax, 45);
            b.link(junction[s], r0);
            b.link(r0, r1);
            b.link(r1, r2);
            b.link(r2, junction[(s + 1) % 6]);
        }
        for (int s = 0; s < 6; s++) {
            String sec = MarginContent.SECTORS[s];
            double ax = axis(s);
            String k = "s." + sec;
            // The spine out to the Incipit.
            int sp0 = b.stroke(k + ".spine.0", s, 230, ax, 0);
            int sp1 = b.stroke(k + ".spine.1", s, 300, ax, 0);
            int sp2 = b.stroke(k + ".spine.2", s, 370, ax, 0);
            int inc = b.add(incipit(s), MarginNode.Kind.INCIPIT, s, 440, ax, 0);
            b.link(junction[s], sp0);
            b.link(sp0, sp1);
            b.link(sp1, sp2);
            b.link(sp2, inc);
            // Four Seal roads, two off each side of the spine, long and lonely.
            String[] seals = MarginContent.SEALS[s];
            int[][] sealFrom = {{sp0, -1}, {sp0, 1}, {sp2, -1}, {sp2, 1}};
            for (int i = 0; i < 4; i++) {
                int side = sealFrom[i][1];
                double r = i < 2 ? 230 : 370;
                int end = b.road(sealFrom[i][0], k + ".seal" + i, s, ax, r + 5, 6 * side, r + 10, 11 * side, r + 15, 16 * side);
                int seal = b.add("x." + seals[i], MarginNode.Kind.SEAL, s, r + 22, ax, 22 * side);
                b.link(end, seal);
            }
            // Four clusters past the Incipit.
            double[] off = {-22, -8, 8, 22};
            int[][] glossAt = new int[4][4];
            for (int c = 0; c < 4; c++) {
                double d = off[c];
                String ck = k + ".c" + c;
                int road = b.road(inc, ck + ".road", s, ax, 480, d * 0.6, 520, d);
                int e = b.stroke(ck + ".e", s, 560, ax, d);
                b.link(road, e);
                MarginContent.Gloss[] gl = new MarginContent.Gloss[4];
                for (int i = 0; i < 4; i++) gl[i] = MarginContent.gloss(s, c, i);
                int g1 = b.add("g." + gl[0].id(), MarginNode.Kind.GLOSS, s, 600, ax, d - 3);
                int g2 = b.add("g." + gl[1].id(), MarginNode.Kind.GLOSS, s, 600, ax, d + 3);
                int s1 = b.stroke(ck + ".s1", s, 640, ax, d - 3);
                int s2 = b.stroke(ck + ".s2", s, 640, ax, d + 3);
                int g3 = b.add("g." + gl[2].id(), MarginNode.Kind.GLOSS, s, 680, ax, d - 3);
                int g4 = b.add("g." + gl[3].id(), MarginNode.Kind.GLOSS, s, 680, ax, d + 3);
                int f = b.stroke(ck + ".f", s, 720, ax, d);
                b.link(e, g1);
                b.link(e, g2);
                b.link(g1, s1);
                b.link(g2, s2);
                b.link(s1, g3);
                b.link(s2, g4);
                b.link(g3, f);
                b.link(g4, f);
                glossAt[c] = new int[] {g1, g2, g3, g4};
                // The Rubric at the end of the cluster's road.
                int rr = b.road(f, ck + ".rubric", s, ax, 760, d, 800, d);
                int rub = b.add("r." + MarginContent.RUBRICS[s][c], MarginNode.Kind.RUBRIC, s, 850, ax, d);
                b.link(rr, rub);
                if (c == 0) firstCluster[s] = f;
                if (c == 3) lastCluster[s] = f;
            }
            // A Hand between each pair of clusters, joined to a Gloss of each.
            int h0 = b.add("h." + sec + ".0", MarginNode.Kind.HAND, s, 650, ax, -15);
            b.link(h0, glossAt[0][3]);
            b.link(h0, glossAt[1][2]);
            int h1 = b.add("h." + sec + ".1", MarginNode.Kind.HAND, s, 650, ax, 15);
            b.link(h1, glossAt[2][3]);
            b.link(h1, glossAt[3][2]);
            // Out along the axis: the sector's Well, then its Binding at the rim.
            int bw = b.road(inc, k + ".bind", s, ax, 510, 0, 580, 0);
            int well = b.add("w." + sec, MarginNode.Kind.WELL, s, 650, ax, 0);
            b.link(bw, well);
            int bw2 = b.road(well, k + ".bind2", s, ax, 720, 0, 780, 0);
            int binding = b.add("b." + sec, MarginNode.Kind.BINDING, s, 840, ax, 0);
            b.link(bw2, binding);
            // Beyond the Binding, the places a Quire grafts on: a spoke out (Small), a branch either side of it (Medium
            // the left, Large the right too) and a Well where the branches meet (Large).
            String q = "q." + sec + ".";
            int q0 = b.add(q + "0", MarginNode.Kind.GRAFT, s, 890, ax, 0);
            int q1 = b.add(q + "1", MarginNode.Kind.GRAFT, s, 935, ax, 0);
            int q2 = b.add(q + "2", MarginNode.Kind.GRAFT, s, 980, ax, 0);
            int n0 = b.add(q + "n0", MarginNode.Kind.GRAFT_GLOSS, s, 1025, ax, 0);
            b.link(binding, q0);
            b.link(q0, q1);
            b.link(q1, q2);
            b.link(q2, n0);
            int q3 = b.add(q + "3", MarginNode.Kind.GRAFT, s, 960, ax, -4);
            int q4 = b.add(q + "4", MarginNode.Kind.GRAFT, s, 1000, ax, -5);
            int q5 = b.add(q + "5", MarginNode.Kind.GRAFT, s, 1040, ax, -5.5);
            int n1 = b.add(q + "n1", MarginNode.Kind.GRAFT_GLOSS, s, 1080, ax, -5);
            b.link(q1, q3);
            b.link(q3, q4);
            b.link(q4, q5);
            b.link(q5, n1);
            int q6 = b.add(q + "6", MarginNode.Kind.GRAFT, s, 960, ax, 4);
            int q7 = b.add(q + "7", MarginNode.Kind.GRAFT, s, 1010, ax, 5);
            int n2 = b.add(q + "n2", MarginNode.Kind.GRAFT_GLOSS, s, 1060, ax, 5.5);
            int qw = b.add("w.q." + sec, MarginNode.Kind.WELL, s, 1090, ax, 0);
            b.link(q1, q6);
            b.link(q6, q7);
            b.link(q7, n2);
            b.link(n0, qw);
            b.link(n2, qw);
        }
        // Each sector's last cluster joins the next sector's first along the rim.
        for (int s = 0; s < 6; s++) {
            double ax = axis(s);
            int l = b.road(lastCluster[s], "s." + MarginContent.SECTORS[s] + ".link", s, ax, 730, 27, 730, 33);
            b.link(l, firstCluster[(s + 1) % 6]);
        }
        return new MarginWeb(b.nodes, b.adj);
    }
}
