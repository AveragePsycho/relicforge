package com.jams.relicforge.core.nav;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * The walking route a survey's thread lays toward a waymark (rf101). A* over standable blocks (solid under
 * the feet, two clear above), stepping up one block or dropping up to three, within {@link #REACH} blocks
 * of the start. A waymark further away (or walled off) gets the route to the reached spot closest to it,
 * so the thread always leads the right way round and a fresh cast further on picks it up again.
 */
public final class Trail {
    private Trail() {}

    /** Whether the block at x, y, z has collision. */
    public interface Ground {
        boolean solid(int x, int y, int z);
    }

    public static final int REACH = 64;
    static final int MAX_NODES = 12000;
    static final int STEP_UP = 1, DROP = 3;

    /** What came back: the blocks to stand on, start first, and whether it gets all the way there. */
    public record Route(List<int[]> points, boolean arrives) {
        public static final Route NONE = new Route(List.of(), false);
    }

    public static boolean standable(Ground g, int x, int y, int z) {
        return g.solid(x, y - 1, z) && !g.solid(x, y, z) && !g.solid(x, y + 1, z);
    }

    /** The standable spot at or a little under {@code y} in this column (a flyer's start), or null. */
    static int[] settle(Ground g, int x, int y, int z) {
        for (int dy = 0; dy >= -8; dy--) if (standable(g, x, y + dy, z)) return new int[]{x, y + dy, z};
        if (standable(g, x, y + 1, z)) return new int[]{x, y + 1, z};
        return null;
    }

    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    private record Node(int x, int y, int z, double g, double f, Node parent) {}

    public static Route find(Ground ground, int[] from, int[] to) {
        return find(ground, from, to, REACH);
    }

    /** As {@link #find(Ground, int[], int[])}, searching {@code reach} blocks out (a far-sight waymark searches further). */
    public static Route find(Ground ground, int[] from, int[] to, int reach) {
        int maxNodes = (int) (MAX_NODES * Math.max(1, (reach / (double) REACH) * (reach / (double) REACH)));
        int[] start = settle(ground, from[0], from[1], from[2]);
        if (start == null) return Route.NONE;
        Map<Long, Double> best = new HashMap<>();
        PriorityQueue<Node> open = new PriorityQueue<>((a, b) -> Double.compare(a.f, b.f));
        Node first = new Node(start[0], start[1], start[2], 0, h(start[0], start[1], start[2], to), null);
        open.add(first);
        best.put(key(start[0], start[1], start[2]), 0.0);
        Node closest = first;
        double closestH = first.f;
        int expanded = 0;
        while (!open.isEmpty() && expanded < maxNodes) {
            Node n = open.poll();
            if (n.g > best.getOrDefault(key(n.x, n.y, n.z), Double.MAX_VALUE)) continue;
            expanded++;
            double hn = h(n.x, n.y, n.z, to);
            if (hn < closestH) {
                closest = n;
                closestH = hn;
            }
            if (Math.abs(n.x - to[0]) <= 1 && Math.abs(n.z - to[2]) <= 1 && Math.abs(n.y - to[1]) <= 2) {
                return new Route(walk(n), true);
            }
            for (int[] d : DIRS) {
                int nx = n.x + d[0], nz = n.z + d[1];
                if (Math.abs(nx - start[0]) > reach || Math.abs(nz - start[2]) > reach) continue;
                int ny = step(ground, nx, n.y, nz);
                if (ny == Integer.MIN_VALUE) continue;
                boolean diagonal = d[0] != 0 && d[1] != 0;
                if (diagonal) {
                    // No cutting corners: both sides must be open at the higher of the two heights.
                    int top = Math.max(n.y, ny);
                    if (ground.solid(n.x + d[0], top, n.z) || ground.solid(n.x + d[0], top + 1, n.z)
                            || ground.solid(n.x, top, n.z + d[1]) || ground.solid(n.x, top + 1, n.z + d[1])) continue;
                }
                double g = n.g + (diagonal ? 1.414 : 1.0) + 0.5 * Math.abs(ny - n.y);
                long k = key(nx, ny, nz);
                if (g >= best.getOrDefault(k, Double.MAX_VALUE)) continue;
                best.put(k, g);
                open.add(new Node(nx, ny, nz, g, g + h(nx, ny, nz, to), n));
            }
        }
        return new Route(walk(closest), false);
    }

    /** Where you'd stand stepping into column x, z from height y: up one, level, or down to three. */
    static int step(Ground g, int x, int y, int z) {
        for (int dy = STEP_UP; dy >= -DROP; dy--) {
            int ny = y + dy;
            if (dy > 0 && g.solid(x, y + 2, z)) continue; // no headroom to climb
            if (standable(g, x, ny, z)) return ny;
            if (dy <= 0 && g.solid(x, ny, z)) break;   // a wall at this level: no dropping through it
        }
        return Integer.MIN_VALUE;
    }

    private static double h(int x, int y, int z, int[] to) {
        double dx = x - to[0], dy = (y - to[1]) * 0.5, dz = z - to[2];
        return Math.sqrt(dx * dx + dy * dy + dz * dz) * 1.05;
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    private static List<int[]> walk(Node end) {
        List<int[]> out = new ArrayList<>();
        for (Node n = end; n != null; n = n.parent) out.add(new int[]{n.x, n.y, n.z});
        Collections.reverse(out);
        return out;
    }
}
