package com.jams.relicforge.core.archivist.inside.layout;

import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Lane;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Obstacle;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Segment;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Spot;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Thing;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Ring one's districts from the world's seed (blight/archivist-inside-design.md G1A-G3A): the flesh ring, 192 across,
 * each district as long as {@link RingPlan} makes it. A district is its bulkhead and entry (door, put-back pad), then a
 * chain of 3 to 5 segments rolled from the pool, then the eye's chamber that closes it off. Each pool segment carries
 * its obstacle right across the band; one of them forks: a spine of tissue splits it into a short way that holds the
 * obstacle and one of the spawners (guarded), and a long way baffled into switchbacks with nothing in it (safe).
 *
 * <p>Organs go into sockets, clear discs of plain floor inside the segments: a battery in each third of the chain, a
 * spawner on the short way and one in the second half, a well in each half, a graft slot in each quarter. Counts are
 * {@link RingPlan}'s, so {@code RingProgress} reads the same.
 */
public final class RingOneLayout {
    private RingOneLayout() {}

    /** The pool: sphincter gates, crust walls, vein canals, cyst fields, scar pits, a rift. */
    public static final String[] POOL = {"sphincter", "crust", "canal", "cyst", "scar", "rift"};
    public static final int HALF = RingPlan.HALF;
    /** The entry after the bulkhead, the eye's chamber at the end (the eye this far back from the next bulkhead). */
    public static final int ENTRY = 30, CHAMBER = 60, EYE_BACK = 32;

    /** District d's length, as {@link RingPlan} lays the districts round the ring. */
    public static int len(int d) {
        return Math.floorMod(RingPlan.start((d + 1) % RingPlan.DISTRICTS) - RingPlan.start(d), RingPlan.LEN);
    }

    public static DistrictLayout build(long worldSeed, int d) {
        Random rnd = DistrictLayout.roll(worldSeed, 1, d);
        int len = len(d);
        DistrictLayout L = new DistrictLayout(1, d, len, HALF, 1, Ground.FLOOR);
        bulkhead(L);
        L.segments.add(new Segment("entry", 3, ENTRY, Lane.MAIN, -HALF, HALF));
        int n = 3 + rnd.nextInt(3);
        List<String> pool = new ArrayList<>(Arrays.asList(POOL));
        Collections.shuffle(pool, rnd);
        int fork = rnd.nextInt(n);
        int[] lens = DistrictLayout.split(len - CHAMBER - ENTRY, n, 44, fork, 1.6, rnd);
        int l = ENTRY;
        int[] shortBox = null;
        for (int i = 0; i < n; i++) {
            int l1 = l + lens[i];
            String type = pool.get(i);
            L.segments.add(new Segment(type, l, l1, Lane.MAIN, -HALF, HALF));
            if (i == fork) shortBox = fork(L, type, l, l1, rnd);
            else carve(L, type, l, l1, -HALF, HALF, false, rnd);
            l = l1;
        }
        chamber(L, len - CHAMBER);
        // the organs
        L.spots.add(new Spot(Thing.DOOR, 0, 0, 1, 0, RingPlan.DOOR_R));
        L.spots.add(new Spot(Thing.EYE, 0, 0, len - EYE_BACK, 0, RingPlan.SOCKET_R));
        int[] reach = L.fromDoor(true);
        int c0 = ENTRY, c1 = len - CHAMBER, third = (c1 - c0) / 3, mid = (c0 + c1) / 2;
        L.place(Thing.PAD, 0, 0, 10, ENTRY - 4, -80, 80, RingPlan.PAD_R, rnd, reach);
        // the short way's spawner first, in a socket opened among its obstacle
        int[] pocket = shortBox == null ? null : L.pocket(0, shortBox[0], shortBox[1], shortBox[2], shortBox[3], RingPlan.SPAWNER_R, rnd);
        if (pocket != null) reach = L.fromDoor(true);
        if (pocket != null) L.place(Thing.SPAWNER, 0, 0, pocket[0], pocket[0] + 1, pocket[1], pocket[1] + 1, RingPlan.SPAWNER_R, rnd, reach);
        else if (shortBox != null) L.place(Thing.SPAWNER, 0, 0, shortBox[0], shortBox[1], shortBox[2], shortBox[3], RingPlan.SPAWNER_R, rnd, reach);
        else L.place(Thing.SPAWNER, 0, 0, c0, c1, -90, 90, RingPlan.SPAWNER_R, rnd, reach);
        for (int i = 0; i < 3; i++) L.place(Thing.BATTERY, i, 0, c0 + i * third, c0 + (i + 1) * third, -90, 90, RingPlan.BATTERY_R, rnd, reach);
        L.place(Thing.SPAWNER, 1, 0, mid, c1, -90, 90, RingPlan.SPAWNER_R, rnd, reach);
        L.place(Thing.WELL, 0, 0, c0, mid, -88, 88, RingPlan.WELL_R, rnd, reach);
        L.place(Thing.WELL, 1, 0, mid, c1, -88, 88, RingPlan.WELL_R, rnd, reach);
        int q = (len - 3) / 4;
        for (int i = 0; i < 4; i++) L.place(Thing.GRAFT, i, 0, 3 + i * q, 3 + (i + 1) * q, -88, 88, 4, rnd, reach);
        return L;
    }

    /** One segment of the pool on its own, for the pool sheet: plain ({@code fork} false) or as the forked one. */
    public static DistrictLayout segment(String type, long seed, int length, boolean fork) {
        Random rnd = new Random(seed * 31 + type.hashCode());
        DistrictLayout L = new DistrictLayout(1, 0, length, HALF, 1, Ground.FLOOR);
        L.segments.add(new Segment(type, 0, length, Lane.MAIN, -HALF, HALF));
        if (fork) fork(L, type, 0, length, rnd);
        else carve(L, type, 0, length, -HALF, HALF, false, rnd);
        return L;
    }

    static void bulkhead(DistrictLayout L) {
        L.rect(0, 0, -HALF, 3, HALF, Ground.WALL);
        for (int z = -HALF; z < HALF; z++) if (Math.abs(z + 0.5) < RingPlan.DOOR_R) L.rect(0, 0, z, 3, z + 1, Ground.DOOR);
    }

    /** The eye's chamber: a throat through a wall of tissue, then a round-shouldered hall with the eye in it. */
    static void chamber(DistrictLayout L, int c0) {
        int len = L.len;
        L.rect(0, c0, -HALF, len, HALF, Ground.WALL);
        L.rect(0, c0, -18, c0 + 6, 18, Ground.FLOOR);
        for (int l = c0 + 6; l < len; l++) {
            // blocky shoulders: the hall widens in steps, then holds
            int w = Math.min(46, 22 + ((l - c0 - 6) / 4) * 6);
            L.rect(0, l, -w, l + 1, w, Ground.FLOOR);
        }
        L.segments.add(new Segment("eye chamber", c0, len, Lane.MAIN, -46, 46));
    }

    /**
     * The forked segment: a spine of tissue along it; the short way carries the segment's obstacle (and is the guarded
     * way), the long way is switchbacks between baffles. Returns the short way's box {l0, l1, z0, z1} for its spawner.
     */
    static int[] fork(DistrictLayout L, String type, int l0, int l1, Random rnd) {
        int split = -24 + rnd.nextInt(49);
        int a0 = l0 + 8, a1 = l1 - 8;
        L.rect(0, a0, split - 3, a1, split + 3, Ground.WALL);
        boolean shortLow = rnd.nextBoolean();
        int s0 = shortLow ? -HALF : split + 3, s1 = shortLow ? split - 3 : HALF;
        int g0 = shortLow ? split + 3 : -HALF, g1 = shortLow ? HALF : split - 3;
        carve(L, type, a0, a1, s0, s1, true, rnd);
        L.guardRect(0, a0, s0, a1, s1);
        L.segments.add(new Segment("short way", a0, a1, Lane.SHORT, s0, s1));
        L.segments.add(new Segment("long way", a0, a1, Lane.LONG, g0, g1));
        // the long way's baffles, from the spine and from the wall in turn, a 12 wide way left round each
        int k = Math.max(3, (a1 - a0) / 14);
        for (int i = 0; i < k; i++) {
            int at = a0 + (int) ((i + 0.5) * (a1 - a0) / k) - 2;
            boolean fromSpine = (i % 2 == 0) == shortLow;
            // shortLow: the long way is above the spine; "from the spine" means starting at g0
            int b0 = fromSpine ? g0 : g0 + 12, b1 = fromSpine ? g1 - 12 : g1;
            L.rect(0, at, b0, at + 4, b1, Ground.WALL);
        }
        return new int[] {a0 + 4, a1 - 4, s0 + 4, s1 - 4};
    }

    /** One segment's obstacle across z0..z1, inside l0..l1. */
    static void carve(DistrictLayout L, String type, int l0, int l1, int z0, int z1, boolean guard, Random rnd) {
        int span = l1 - l0, wide = z1 - z0;
        int lc = l0 + span / 2 + (span > 30 ? rnd.nextInt(Math.max(1, span / 5)) - span / 10 : 0);
        switch (type) {
            case "sphincter" -> {
                // a wall of tissue across, its gates opening and shutting on the beat
                L.rect(0, lc - 3, z0, lc + 3, z1, Ground.WALL);
                int gates = wide > 100 ? 2 + rnd.nextInt(2) : 1;
                for (int g = 0; g < gates; g++) {
                    int bin = wide / gates, gz = z0 + g * bin + 4 + rnd.nextInt(Math.max(1, bin - 18));
                    L.rect(0, lc - 3, gz, lc + 3, gz + 10, Ground.GATE);
                    L.obstacles.add(new Obstacle("sphincter gate", 0, lc - 3, gz, lc + 3, gz + 10, guard));
                }
            }
            case "crust" -> {
                // crust walls right across, ragged in steps; poured Font burns a way through
                int walls = wide > 100 && span > 50 ? 2 : 1;
                for (int w = 0; w < walls; w++) {
                    int at = l0 + (w + 1) * span / (walls + 1) - 2;
                    for (int z = z0; z < z1; z += 4) {
                        int t = 3 + rnd.nextInt(4);
                        L.rect(0, at, z, at + t, Math.min(z1, z + 4), Ground.CRUST);
                    }
                    L.obstacles.add(new Obstacle("crust wall", 0, at, z0, at + 6, z1, guard));
                }
            }
            case "canal" -> {
                // a bank of tissue, veins running through it: some carry you on, some hold you back
                int b0 = l0 + 6, b1 = l1 - 6;
                L.rect(0, b0, z0, b1, z1, Ground.WALL);
                int canals = wide > 100 ? 3 : 2, w = 8;
                boolean on = rnd.nextBoolean();
                for (int c = 0; c < canals; c++) {
                    int bin = wide / canals, cz = z0 + c * bin + 3 + rnd.nextInt(Math.max(1, bin - w - 6));
                    Ground g = (c % 2 == 0) == on ? Ground.CANAL : Ground.CANAL_BACK;
                    // canals wander a little across, in blocky steps
                    int off = 0;
                    for (int l = b0; l < b1; l += 6) {
                        if (rnd.nextInt(3) == 0) off = Math.max(-3, Math.min(3, off + rnd.nextInt(3) - 1));
                        int zz = Math.max(z0 + 1, Math.min(z1 - w - 1, cz + off));
                        L.rect(0, l, zz, Math.min(b1, l + 6), zz + w, g);
                    }
                    L.obstacles.add(new Obstacle(g == Ground.CANAL ? "canal (carries you)" : "canal (holds you back)", 0, b0, cz, b1, cz + w, guard));
                }
            }
            case "cyst" -> {
                // cysts that burst into cells as you pass; blocky, in steps of two
                int count = Math.max(4, span * wide / 420);
                for (int c = 0; c < count; c++) {
                    int r = 2 + rnd.nextInt(3);
                    int cl = l0 + 6 + r + rnd.nextInt(Math.max(1, span - 12 - 2 * r)), cz = z0 + 4 + r + rnd.nextInt(Math.max(1, wide - 8 - 2 * r));
                    L.disc(0, cl, cz, r + 0.5, Ground.CYST);
                }
                L.obstacles.add(new Obstacle("cyst field", 0, l0 + 6, z0 + 4, l1 - 6, z1 - 4, guard));
            }
            case "scar" -> {
                // sunken scars: drop in, climb out the far side
                int pits = wide > 100 ? 2 + rnd.nextInt(3) : 1 + rnd.nextInt(2);
                for (int p = 0; p < pits; p++) {
                    int pl = 12 + rnd.nextInt(Math.max(1, Math.min(18, span - 24))), pw = 12 + rnd.nextInt(Math.max(1, Math.min(22, wide - 20)));
                    int al = l0 + 6 + rnd.nextInt(Math.max(1, span - 12 - pl)), az = z0 + 4 + rnd.nextInt(Math.max(1, wide - 8 - pw));
                    L.rect(0, al, az, al + pl, az + pw, Ground.PIT);
                    L.obstacles.add(new Obstacle("scar pit", 0, al, az, al + pl, az + pw, guard));
                }
            }
            case "rift" -> {
                // a gash right across, open to the dark, and its light bridge
                L.rect(0, lc - 6, z0, lc + 6, z1, Ground.RIFT);
                int bz = Math.max(z0 + 2, Math.min(z1 - 8, (z0 + z1) / 2 - 3 + rnd.nextInt(Math.max(1, wide / 2)) - wide / 4));
                L.rect(0, lc - 6, bz, lc + 6, bz + 6, Ground.BRIDGE);
                L.obstacles.add(new Obstacle("rift", 0, lc - 6, z0, lc + 6, z1, guard));
                L.obstacles.add(new Obstacle("light bridge", 0, lc - 6, bz, lc + 6, bz + 6, guard));
            }
            default -> throw new IllegalArgumentException(type);
        }
    }
}
