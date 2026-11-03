package com.jams.relicforge.core;

import com.jams.relicforge.core.secret.FloorPlan;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.secret.Tuning;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The Floor Plan (Jams 2026-11-03): rooms of varied outlines on floors by layer, corridors from what sits behind what. */
class FloorPlanTest {
    @Test
    void roomsAreJoinedShapesAndMostlyNotBoxes() {
        int boxes = 0, all = 0;
        for (long seed = 1; seed <= 40; seed++) {
            SecretWeb w = SecretWeb.roll(seed, Tuning.STANDARD);
            for (FloorPlan.Room r : FloorPlan.rooms(w, new int[w.seals.size()])) {
                all++;
                if (r.cut() == 0) boxes++;
                assertTrue(r.w() >= 3 && r.w() <= 5 && r.h() >= 2 && r.h() <= 3);
                int cells = 0;
                for (int y = 0; y < r.h(); y++) for (int x = 0; x < r.w(); x++) if (r.has(x, y)) cells++;
                assertTrue(cells >= r.facts(), "a cell for every lamp");
                // every floor cell reaches every other
                int seen = flood(r);
                assertEquals(cells, seen, "one room, not two");
            }
            for (int[] l : FloorPlan.links(w)) assertTrue(l[0] < l[1] && l[1] < w.seals.size());
        }
        assertTrue(boxes * 3 < all, "mostly not boxes: " + boxes + "/" + all);
    }

    @Test
    void linksFollowWhatSitsBehindWhat() {
        SecretWeb w = SecretWeb.roll(7, Tuning.STANDARD);
        int behind = 0;
        for (SecretWeb.Clue c : w.clues) if (c.behind() >= 0 && w.facts.get(c.fact()).seal() != c.behind()) behind++;
        assertEquals(behind > 0, !FloorPlan.links(w).isEmpty());
        assertEquals(FloorPlan.shape(7, 2), FloorPlan.shape(7, 2), "rolled, not random");
    }

    private static int flood(FloorPlan.Room r) {
        boolean[][] v = new boolean[r.h()][r.w()];
        java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
        for (int y = 0; y < r.h() && q.isEmpty(); y++) for (int x = 0; x < r.w() && q.isEmpty(); x++) if (r.has(x, y)) { q.add(new int[] {x, y}); v[y][x] = true; }
        int n = 0;
        while (!q.isEmpty()) {
            int[] c = q.poll();
            n++;
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int x = c[0] + d[0], y = c[1] + d[1];
                if (r.has(x, y) && !v[y][x]) { v[y][x] = true; q.add(new int[] {x, y}); }
            }
        }
        return n;
    }

    /** Not a test of anything: a plan for the offline preview (FLOORPLAN_DUMP=path). */
    @Test
    void dump() throws Exception {
        String out = System.getenv("FLOORPLAN_DUMP");
        if (out == null) return;
        StringBuilder b = new StringBuilder();
        for (long seed : new long[] {3, 11}) {
            SecretWeb w = SecretWeb.roll(seed, Tuning.STANDARD);
            int[] lit = new int[w.seals.size()];
            for (int i = 0; i < lit.length; i++) lit[i] = i % 3;
            b.append("plan ").append(seed).append('\n');
            for (FloorPlan.Room r : FloorPlan.rooms(w, lit)) b.append("room ").append(r.stamp()).append(' ').append(r.layer()).append(' ').append(r.shape()).append(' ').append(r.facts()).append(' ').append(r.lit()).append('\n');
            for (int[] l : FloorPlan.links(w)) b.append("link ").append(l[0]).append(' ').append(l[1]).append('\n');
        }
        java.nio.file.Files.writeString(java.nio.file.Path.of(out), b);
    }
}
