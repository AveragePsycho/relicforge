package com.jams.relicforge.core.rune.works;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * How carved grooves join (Runeworks). A groove runs along the faces it's carved on: across each of a face's four
 * edges it meets at most one other carved face, looked for in this order:
 * <ol>
 *   <li>an inside corner: the block in front and across, carved on the side facing back (a floor meeting a wall);</li>
 *   <li>flat: the next block along, carved on the same side;</li>
 *   <li>an outside corner: the same block's face round the edge, when nothing covers it (over a ledge).</li>
 * </ol>
 * So a groove turns corners and climbs walls along the faces it's carved on, and can't jump across air.
 */
public final class Grooves {
    private Grooves() {}

    /** The face across {@code edge} of {@code f} that a groove would run on to, if carved, in the order above. */
    public static List<Cell.Face> across(Cell.Face f, Side edge) {
        Cell c = f.cell();
        return List.of(
                new Cell.Face(c.step(f.side()).step(edge), edge.opposite()),
                new Cell.Face(c.step(edge), f.side()),
                new Cell.Face(c, edge));
    }

    /**
     * The carved faces {@code f} joins: across each edge, the first of {@link #across} that {@code carved} holds
     * (an inside corner only where its block is solid, an outside corner only where nothing covers it).
     */
    public static List<Cell.Face> links(Cell.Face f, Predicate<Cell.Face> carved, Terrain t) {
        List<Cell.Face> out = new ArrayList<>(4);
        for (Side edge : f.side().across()) {
            Cell.Face hit = link(f, edge, carved, t);
            if (hit != null) out.add(hit);
        }
        return out;
    }

    /** The carved face {@code f} joins across {@code edge}, or null. */
    public static Cell.Face link(Cell.Face f, Side edge, Predicate<Cell.Face> carved, Terrain t) {
        List<Cell.Face> a = across(f, edge);
        Cell.Face inner = a.get(0), flat = a.get(1), outer = a.get(2);
        if (t.solid(inner.cell()) && carved.test(inner)) return inner;
        if (t.solid(flat.cell()) && !t.solid(flat.front()) && carved.test(flat)) return flat;
        if (!t.solid(outer.front()) && carved.test(outer)) return outer;
        return null;
    }

    /** The edge of {@code f} that {@code to} lies across, or null when they don't meet. */
    public static Side edgeTo(Cell.Face f, Cell.Face to) {
        for (Side edge : f.side().across()) if (across(f, edge).contains(to)) return edge;
        return null;
    }

    /**
     * The groups of faces joined to each other (a conduit network, say): each face's group, as an index into the
     * returned list.
     */
    public static List<Set<Cell.Face>> networks(Set<Cell.Face> faces, Terrain t) {
        List<Set<Cell.Face>> out = new ArrayList<>();
        Set<Cell.Face> seen = new LinkedHashSet<>();
        for (Cell.Face start : faces) {
            if (!seen.add(start)) continue;
            Set<Cell.Face> net = new LinkedHashSet<>();
            Deque<Cell.Face> todo = new ArrayDeque<>();
            net.add(start);
            todo.add(start);
            while (!todo.isEmpty()) {
                for (Cell.Face n : links(todo.poll(), faces::contains, t)) {
                    if (seen.add(n)) {
                        net.add(n);
                        todo.add(n);
                    }
                }
            }
            out.add(net);
        }
        return out;
    }

    /**
     * The shortest groove path from {@code from} to each face {@code end} accepts, through faces {@code pass} lets
     * through (channels). Ends aren't passed through. Paths include both ends, nearest end first; at most
     * {@code limit} faces are searched.
     */
    public static List<List<Cell.Face>> routes(Cell.Face from, Predicate<Cell.Face> pass, Predicate<Cell.Face> end, Terrain t, int limit) {
        Map<Cell.Face, Cell.Face> came = new HashMap<>();
        Map<Cell.Face, Integer> ends = new LinkedHashMap<>();
        Deque<Cell.Face> todo = new ArrayDeque<>();
        came.put(from, from);
        todo.add(from);
        Predicate<Cell.Face> any = f -> pass.test(f) || end.test(f);
        while (!todo.isEmpty() && came.size() < limit) {
            Cell.Face c = todo.poll();
            for (Cell.Face n : links(c, any, t)) {
                if (came.containsKey(n)) continue;
                came.put(n, c);
                if (end.test(n)) ends.put(n, 0);
                else if (pass.test(n)) todo.add(n);
            }
        }
        List<List<Cell.Face>> out = new ArrayList<>();
        for (Cell.Face e : ends.keySet()) {
            List<Cell.Face> path = new ArrayList<>();
            for (Cell.Face c = e; ; c = came.get(c)) {
                path.add(0, c);
                if (c.equals(from)) break;
            }
            out.add(path);
        }
        return out;
    }

    /**
     * Points an item slides through along {@code path}: each face's centre, and between two faces the middle of
     * the edge they share, all lifted a little off their faces so the item rides in the groove.
     */
    public static List<double[]> waypoints(List<Cell.Face> path) {
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < path.size(); i++) {
            Cell.Face f = path.get(i);
            out.add(centre(f, LIFT));
            if (i + 1 >= path.size()) break;
            Cell.Face n = path.get(i + 1);
            Side edge = edgeTo(f, n);
            if (edge == null) continue;
            double[] c = centre(f, 0);
            double[] p = {c[0] + edge.dx * 0.5, c[1] + edge.dy * 0.5, c[2] + edge.dz * 0.5};
            // Lift off both faces: flat, just off the face; an inside corner sits in the angle, an outside one over the ridge.
            Side other = n.side() == f.side() ? null : n.side();
            p[0] += LIFT * (f.side().dx + (other == null ? 0 : other.dx));
            p[1] += LIFT * (f.side().dy + (other == null ? 0 : other.dy));
            p[2] += LIFT * (f.side().dz + (other == null ? 0 : other.dz));
            out.add(p);
        }
        return out;
    }

    /** How far off a face an item in a groove rides. */
    public static final double LIFT = 0.06;

    /** The middle of a face, {@code lift} proud of it. */
    public static double[] centre(Cell.Face f, double lift) {
        double k = 0.5 + lift;
        return new double[] {f.cell().x() + 0.5 + f.side().dx * k, f.cell().y() + 0.5 + f.side().dy * k, f.cell().z() + 0.5 + f.side().dz * k};
    }
}
