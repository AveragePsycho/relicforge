package com.jams.relicforge.core.archivist.inside.layout;

import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Lane;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Obstacle;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Segment;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Spot;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Thing;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Ring three's districts from the world's seed (blight/archivist-inside-design.md G1A-G3A): the Scriptorium, 163 long
 * and 64 across as {@link ScriptoriumPlan} has it, its floor great pages hung over the drop to ring two. A district is
 * its bulkhead and landing (door, pad), a chain of 3 to 5 pages rolled from the pool, and the eye's page that closes it
 * off, with quill shafts across each gap. Each page carries its obstacle: ink flooding the gutters, blotted (erased)
 * words, a quill thicket, a wax wall with seal gates, or a page that folds up on a timer. One page forks: a gap splits
 * it along, the short side holding the obstacle and a quill rack (guarded), the long side cut into switchbacks by
 * crosswise gaps (safe).
 *
 * <p>Organs go into sockets, clear discs of page inside the segments: an inkwell in each third of the chain, a rack on
 * the short way and one in the second half, a well in each half, the seal in the chain. Counts are
 * {@link ScriptoriumPlan}'s.
 */
public final class ScriptoriumLayout {
    private ScriptoriumLayout() {}

    public static final String[] POOL = {"ink flood", "blotted", "quill thicket", "seal gate", "folding"};
    public static final int LEN = ScriptoriumPlan.DLEN, HALF = Bands.THREE_HALF, PAGE_HALF = ScriptoriumPlan.PAGE_HALF;
    /** The landing past the bulkhead, the gap between pages, the eye's page. */
    public static final int LANDING = 12, GAP = 6, EYE_PAGE = 26;

    public static DistrictLayout build(long worldSeed, int d) {
        Random rnd = DistrictLayout.roll(worldSeed, 3, d);
        DistrictLayout L = new DistrictLayout(3, d, LEN, HALF, 1, Ground.GAP);
        L.rect(0, 0, -HALF, 3, HALF, Ground.WALL);
        for (int z = -HALF; z < HALF; z++) if (Math.abs(z + 0.5) < RingPlan.DOOR_R) L.rect(0, 0, z, 3, z + 1, Ground.DOOR);
        L.rect(0, 3, -PAGE_HALF, LANDING, PAGE_HALF, Ground.FLOOR);
        L.segments.add(new Segment("landing", 3, LANDING, Lane.MAIN, -PAGE_HALF, PAGE_HALF));
        int n = 3 + rnd.nextInt(3);
        List<String> pool = new ArrayList<>(Arrays.asList(POOL));
        Collections.shuffle(pool, rnd);
        int fork = rnd.nextInt(n);
        int r0 = LANDING + GAP, e0 = LEN - GAP - EYE_PAGE, r1 = e0 - GAP;
        int[] lens = DistrictLayout.split(r1 - r0 - GAP * (n - 1), n, 14, fork, 1.7, rnd);
        shafts(L, LANDING, r0, rnd);
        int l = r0;
        int[] shortBox = null;
        for (int i = 0; i < n; i++) {
            int l1 = l + lens[i];
            String type = pool.get(i);
            L.rect(0, l, -PAGE_HALF, l1, PAGE_HALF, Ground.FLOOR);
            L.segments.add(new Segment(type, l, l1, Lane.MAIN, -PAGE_HALF, PAGE_HALF));
            if (i == fork) shortBox = fork(L, type, l, l1, rnd);
            else carve(L, type, l + 3, l1 - 3, -PAGE_HALF, PAGE_HALF, false, rnd);
            shafts(L, l1, l1 + GAP, rnd);
            l = l1 + GAP;
        }
        L.rect(0, e0, -PAGE_HALF, e0 + EYE_PAGE, PAGE_HALF, Ground.FLOOR);
        L.segments.add(new Segment("eye page", e0, e0 + EYE_PAGE, Lane.MAIN, -PAGE_HALF, PAGE_HALF));
        shafts(L, e0 + EYE_PAGE, LEN, rnd);

        L.spots.add(new Spot(Thing.DOOR, 0, 0, 1, 0, RingPlan.DOOR_R));
        L.spots.add(new Spot(Thing.EYE, 0, 0, e0 + EYE_PAGE / 2, 0, ScriptoriumPlan.SOCKET_R));
        int[] reach = L.fromDoor(true);
        int third = (r1 - r0) / 3, mid = (r0 + r1) / 2;
        L.place(Thing.PAD, 0, 0, 7, 9, -10, 10, ScriptoriumPlan.PAD_R, rnd, reach);
        // the short way's rack first, in a socket opened among its obstacle
        int[] pocket = shortBox == null ? null : L.pocket(0, shortBox[0], shortBox[1], shortBox[2], shortBox[3], ScriptoriumPlan.RACK_R, rnd);
        if (pocket != null) reach = L.fromDoor(true);
        if (pocket != null) L.place(Thing.SPAWNER, 0, 0, pocket[0], pocket[0] + 1, pocket[1], pocket[1] + 1, ScriptoriumPlan.RACK_R, rnd, reach);
        else if (shortBox != null) L.place(Thing.SPAWNER, 0, 0, shortBox[0], shortBox[1], shortBox[2], shortBox[3], ScriptoriumPlan.RACK_R, rnd, reach);
        else L.place(Thing.SPAWNER, 0, 0, r0, r1, -22, 22, ScriptoriumPlan.RACK_R, rnd, reach);
        for (int i = 0; i < 3; i++) L.place(Thing.BATTERY, i, 0, r0 + i * third, r0 + (i + 1) * third, -23, 23, ScriptoriumPlan.INKWELL_R, rnd, reach);
        L.place(Thing.SPAWNER, 1, 0, mid, e0 + EYE_PAGE, -22, 22, ScriptoriumPlan.RACK_R, rnd, reach);
        L.place(Thing.WELL, 0, 0, r0, mid, -22, 22, ScriptoriumPlan.WELL_R, rnd, reach);
        L.place(Thing.WELL, 1, 0, mid, e0 + EYE_PAGE, -22, 22, ScriptoriumPlan.WELL_R, rnd, reach);
        L.place(Thing.INDEX, 0, 0, r0, r1, -22, 22, 2, rnd, reach);
        return L;
    }

    /** One page of the pool on its own, for the pool sheet: plain or as the forked one. */
    public static DistrictLayout segment(String type, long seed, int length, boolean fork) {
        Random rnd = new Random(seed * 31 + type.hashCode());
        DistrictLayout L = new DistrictLayout(3, 0, length + 2 * GAP, HALF, 1, Ground.GAP);
        L.rect(0, GAP, -PAGE_HALF, GAP + length, PAGE_HALF, Ground.FLOOR);
        L.segments.add(new Segment(type, GAP, GAP + length, Lane.MAIN, -PAGE_HALF, PAGE_HALF));
        if (fork) fork(L, type, GAP, GAP + length, rnd);
        else carve(L, type, GAP + 3, GAP + length - 3, -PAGE_HALF, PAGE_HALF, false, rnd);
        shafts(L, 0, GAP, rnd);
        shafts(L, GAP + length, length + 2 * GAP, rnd);
        return L;
    }

    /** Two quill shafts across the gap l0..l1, one either side of the middle. */
    static void shafts(DistrictLayout L, int l0, int l1, Random rnd) {
        int a = -22 + rnd.nextInt(17), b = 3 + rnd.nextInt(17);
        L.rect(0, l0, a, l1, a + ScriptoriumPlan.SHAFT, Ground.SHAFT);
        L.rect(0, l0, b, l1, b + ScriptoriumPlan.SHAFT, Ground.SHAFT);
    }

    /** The forked page: a gap along it; the short side holds the obstacle (guarded), the long side switchbacks. */
    static int[] fork(DistrictLayout L, String type, int l0, int l1, Random rnd) {
        int split = -8 + rnd.nextInt(17), a0 = l0 + 4, a1 = l1 - 4;
        L.rect(0, a0, split - 2, a1, split + 2, Ground.GAP);
        boolean shortLow = rnd.nextBoolean();
        int s0 = shortLow ? -PAGE_HALF : split + 2, s1 = shortLow ? split - 2 : PAGE_HALF;
        int g0 = shortLow ? split + 2 : -PAGE_HALF, g1 = shortLow ? PAGE_HALF : split - 2;
        carve(L, type, a0, a1, s0, s1, true, rnd);
        L.guardRect(0, a0, s0, a1, s1);
        L.segments.add(new Segment("short way", a0, a1, Lane.SHORT, s0, s1));
        L.segments.add(new Segment("long way", a0, a1, Lane.LONG, g0, g1));
        int k = Math.max(1, (a1 - a0 - 2) / 6);
        for (int i = 0; i < k; i++) {
            int at = a0 + (int) ((i + 0.5) * (a1 - a0) / k) - 1;
            boolean low = i % 2 == 0;
            L.rect(0, at, low ? g0 : g0 + 5, at + 2, low ? g1 - 5 : g1, Ground.GAP);
        }
        return new int[] {a0, a1, s0, s1};
    }

    /** One page's obstacle across z0..z1, inside l0..l1. */
    static void carve(DistrictLayout L, String type, int l0, int l1, int z0, int z1, boolean guard, Random rnd) {
        int span = l1 - l0, wide = z1 - z0, lc = l0 + span / 2;
        switch (type) {
            case "ink flood" -> {
                // gutters along the page, and the fold's gutter across it, where the ink rises
                int g = wide > 30 ? 2 : 1;
                for (int i = 0; i < g; i++) {
                    int bin = wide / g, gz = z0 + i * bin + 2 + rnd.nextInt(Math.max(1, bin - 7));
                    L.rect(0, l0, gz, l1, gz + 3, Ground.INK);
                    L.obstacles.add(new Obstacle("ink gutter", 0, l0, gz, l1, gz + 3, guard));
                }
                L.rect(0, lc - 1, z0, lc + 2, z1, Ground.INK);
                L.obstacles.add(new Obstacle("ink gutter", 0, lc - 1, z0, lc + 2, z1, guard));
            }
            case "blotted" -> {
                // erased words: holes in the page in blocky blots, a way left through
                for (double cover = 0.34; ; cover -= 0.04) {
                    L.rect(0, l0, z0, l1, z1, Ground.FLOOR);
                    int target = (int) (span * wide * cover), done = 0;
                    for (int t = 0; t < 400 && done < target; t++) {
                        int bl = 2 + rnd.nextInt(5), bw = 3 + rnd.nextInt(7);
                        int al = l0 + rnd.nextInt(Math.max(1, span - bl)), az = z0 + 1 + rnd.nextInt(Math.max(1, wide - bw - 2));
                        L.rect(0, al, az, al + bl, az + bw, Ground.BLOT);
                        done += bl * bw;
                    }
                    if (cover < 0.05 || crosses(L, l0, l1, z0, z1)) break;
                }
                L.obstacles.add(new Obstacle("blotted words", 0, l0, z0, l1, z1, guard));
            }
            case "quill thicket" -> {
                // fallen quills underfoot, stems standing thick; cut a way through
                for (double dense = 0.42; ; dense -= 0.05) {
                    L.rect(0, l0, z0, l1, z1, Ground.THICKET);
                    for (int l = l0; l < l1; l += 3) {
                        for (int z = z0 + 1; z < z1 - 1; z += 3) {
                            if (rnd.nextDouble() > dense) continue;
                            int s = rnd.nextInt(3) == 0 ? 2 : 1, ol = rnd.nextInt(2), oz = rnd.nextInt(2);
                            L.rect(0, l + ol, z + oz, Math.min(l1, l + ol + s), Math.min(z1 - 1, z + oz + s), Ground.STEM);
                        }
                    }
                    if (dense < 0.05 || crosses(L, l0, l1, z0, z1)) break;
                }
                L.obstacles.add(new Obstacle("quill thicket", 0, l0, z0, l1, z1, guard));
            }
            case "seal gate" -> {
                // a wall of wax across, seals set in it as gates
                L.rect(0, lc - 1, z0, lc + 1, z1, Ground.WAX);
                int gates = wide > 30 ? 2 : 1;
                for (int i = 0; i < gates; i++) {
                    int bin = wide / gates, gz = z0 + i * bin + 2 + rnd.nextInt(Math.max(1, bin - 9));
                    L.rect(0, lc - 1, gz, lc + 1, gz + 5, Ground.SEAL_GATE);
                    L.obstacles.add(new Obstacle("seal gate", 0, lc - 1, gz, lc + 1, gz + 5, guard));
                }
            }
            case "folding" -> {
                // the crease, and the leaf past it that folds up into a wall, then lies down as a ramp
                boolean far = rnd.nextBoolean();
                int c = lc + rnd.nextInt(Math.max(1, span / 4)) - span / 8;
                if (far) L.rect(0, c, z0, l1, z1, Ground.FOLD);
                else L.rect(0, l0, z0, c + 2, z1, Ground.FOLD);
                L.rect(0, far ? c : c + 1, z0, far ? c + 1 : c + 2, z1, Ground.CREASE);
                L.obstacles.add(new Obstacle("folding leaf", 0, far ? c : l0, z0, far ? l1 : c + 2, z1, guard));
            }
            default -> throw new IllegalArgumentException(type);
        }
    }

    /** Whether the box l0..l1, z0..z1 can be walked across from its first row to its last, staying inside it. */
    static boolean crosses(DistrictLayout L, int l0, int l1, int z0, int z1) {
        boolean[] seen = new boolean[(l1 - l0) * (z1 - z0)];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        for (int z = z0; z < z1; z++) if (L.walk(0, l0, z, true)) { seen[z - z0] = true; q.add(new int[] {l0, z}); }
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!q.isEmpty()) {
            int[] c = q.poll();
            if (c[0] == l1 - 1) return true;
            for (int[] d : dirs) {
                int nl = c[0] + d[0], nz = c[1] + d[1];
                if (nl < l0 || nl >= l1 || nz < z0 || nz >= z1) continue;
                int i = (nl - l0) * (z1 - z0) + nz - z0;
                if (seen[i] || !L.walk(0, nl, nz, true)) continue;
                seen[i] = true;
                q.add(new int[] {nl, nz});
            }
        }
        return false;
    }
}
