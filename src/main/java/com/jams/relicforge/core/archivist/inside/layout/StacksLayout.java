package com.jams.relicforge.core.archivist.inside.layout;

import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.StacksPlan;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Lane;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Link;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Obstacle;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Segment;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Spot;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Thing;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Way;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Ring two's districts from the world's seed (blight/archivist-inside-design.md G4A): a vertical library, 252 long and
 * 88 across as {@link StacksPlan} has it, on four floors: the nave (with the shelf maze in its wings either side), the
 * first gallery (13 up), the second gallery (27 up) and the upper stacks (40 up). Every floor's wings are a seeded shelf
 * maze on a grid of 4-block cells ({@link Maze}: a recursive backtracker, then loops), the galleries stepping back
 * toward the walls as they rise; the upper stacks are bridged across the nave by pulled-out shelves.
 *
 * <p>The nave is a chain of 3 to 5 halls (the segments), parted by shelf screens: the way on from hall to hall is
 * through the maze or over the galleries. One screen has a gap in it (the fork): the short way through the gap is
 * guarded (a catalogue lock or falling stacks), the long way goes round through the maze. Each hall's type puts its
 * obstacle in its stretch: a reading room on the second gallery, falling stacks along the nave, a maze section that
 * reshelves, a collapsed gallery, catalogue locks in the maze, a gap in the upper stacks bridged by a pulled shelf.
 *
 * <p>Stairs (nave to first gallery), rolling ladders (gallery to gallery) and a book lift (nave to the upper stacks)
 * are placed by the roll; where a collapse cuts a gallery off, a ladder is added so every floor can be walked to.
 * Organs stand in rooms opened in the maze: the three batteries on three different floors, desks and wells on rolled
 * floors, the index stone in the nave maze's deepest dead end, the pad by the door, the eye closing off the last hall.
 */
public final class StacksLayout {
    private StacksLayout() {}

    public static final int LEN = StacksPlan.DLEN, HALF = Bands.TWO_HALF, FLOORS = 4;
    /** The nave's half width; the maze's cell size; where the maze begins along; how many cells along. */
    public static final int NAVE = 12, CELL = 4, LB = 4, NI = (LEN - LB - 4) / CELL;
    /** Each floor's height over the nave, and where its maze begins across (u, out from the middle). */
    public static final int[] HEIGHT = {0, 13, 27, 40};
    public static final int[] BASE = {12, 16, 28, 28};
    /** Cells across a wing (0 at the nave's edge), and the first cell column each floor has. */
    public static final int NJ = (HALF - BASE[0]) / CELL;
    static final int[] OFF = {0, 1, 4, 4};
    public static final int EYE_AT = LEN - 26, SOCKET_R = StacksPlan.SOCKET_R;
    public static final String[] FLOOR_NAMES = {"the nave", "the first gallery", "the second gallery", "the upper stacks"};
    /** The pool of halls. */
    public static final String[] POOL = {"reading room", "falling stacks", "reshelving", "collapsed gallery", "catalogue lock", "shelf gap"};
    /** How loopy each floor's maze is (the share of leftover walls opened). */
    static final double[] LOOPS = {0.10, 0.16, 0.24, 0.08};

    /** A cell's middle block along, and across (u) for absolute column J. */
    public static int cellL(int i) {
        return LB + CELL * i + 2;
    }

    public static int cellU(int J) {
        return BASE[0] + CELL * J + 2;
    }

    /** z across from u on a side (0 the low side, 1 the high side). */
    public static int zOf(int side, int u) {
        return side == 1 ? u : -u - 1;
    }

    /** The build's working state. */
    private static final class B {
        final DistrictLayout L;
        final Random rnd;
        /** Each floor and side's maze (columns from OFF[f]). */
        final Maze[][] maze = new Maze[FLOORS][2];
        /** Cells taken by a room, a link or a lift. */
        final boolean[][][] taken = new boolean[FLOORS][2][NI * NJ];
        final boolean[][][] reshelf = new boolean[FLOORS][2][NI * NJ];
        final boolean[][][] reading = new boolean[FLOORS][2][NI * NJ];
        final List<int[]> openings = new ArrayList<>(), locks = new ArrayList<>(), bridges = new ArrayList<>();
        int[] screens;
        int forkScreen;
        boolean forkLock;
        int[] lift;

        B(DistrictLayout L, Random rnd) {
            this.L = L;
            this.rnd = rnd;
        }

        boolean on(int f, int s, int i, int J) {
            return J >= OFF[f] && J < NJ && i >= 0 && i < NI && maze[f][s].on(i, J - OFF[f]);
        }

        boolean free(int f, int s, int i, int J) {
            return on(f, s, i, J) && !taken[f][s][i * NJ + J] && maze[f][s].free(i, J - OFF[f]);
        }

        void take(int f, int s, int i, int J) {
            taken[f][s][i * NJ + J] = true;
        }
    }

    public static DistrictLayout build(long worldSeed, int d) {
        Random rnd = DistrictLayout.roll(worldSeed, 2, d);
        DistrictLayout L = new DistrictLayout(2, d, LEN, HALF, FLOORS, Ground.VOID);
        B b = new B(L, rnd);
        for (int f = 0; f < FLOORS; f++) for (int s = 0; s < 2; s++) b.maze[f][s] = new Maze(NI, NJ - OFF[f]);

        // the halls and the screens between them, one with the fork's gap
        int n = 3 + rnd.nextInt(3);
        b.screens = new int[n - 1];
        int lo = 8, hi = (EYE_AT - SOCKET_R - 6 - LB) / CELL;
        for (int k = 0; k < n - 1; k++) {
            double at = lo + (hi - lo) * (k + 0.5) / (n - 1);
            b.screens[k] = (int) Math.round(at) + rnd.nextInt(5) - 2;
        }
        b.forkScreen = rnd.nextInt(n - 1);
        b.forkLock = rnd.nextBoolean();
        List<String> pool = new ArrayList<>(Arrays.asList(POOL));
        Collections.shuffle(pool, rnd);
        int[] hallLo = new int[n], hallHi = new int[n];
        for (int k = 0; k < n; k++) {
            hallLo[k] = k == 0 ? 3 : LB + CELL * b.screens[k - 1] + 1;
            hallHi[k] = k == n - 1 ? LEN : LB + CELL * b.screens[k];
            L.segments.add(new Segment(pool.get(k), hallLo[k], hallHi[k], Lane.MAIN, -HALF, HALF));
        }

        // the book lift's shaft through the galleries
        int ls = rnd.nextInt(2), li = 6 + rnd.nextInt(NI - 12), lJ = 4 + rnd.nextInt(NJ - 4);
        b.lift = new int[] {ls, li, lJ};
        b.maze[1][ls].on[b.maze[1][ls].at(li, lJ - OFF[1])] = false;
        b.maze[2][ls].on[b.maze[2][ls].at(li, lJ - OFF[2])] = false;
        b.take(0, ls, li, lJ);
        b.take(3, ls, li, lJ);

        // each hall's obstacle (the ones that shape the maze before it is carved)
        for (int k = 0; k < n; k++) {
            int ia = Math.max(1, (hallLo[k] - LB + CELL - 1) / CELL), ib = Math.min(NI - 2, (hallHi[k] - LB) / CELL - 1);
            if (ib - ia < 2) continue;
            String type = pool.get(k);
            int s = rnd.nextInt(2);
            switch (type) {
                case "reading room" -> {
                    for (int t = 0; t < 20; t++) {
                        int i = ia + rnd.nextInt(Math.max(1, ib - ia - 1));
                        if (b.maze[2][s].room(i, 0, Math.min(3, ib - i + 1), NJ - OFF[2])) {
                            int w = Math.min(3, ib - i + 1);
                            for (int a = i; a < i + w; a++) for (int J = OFF[2]; J < NJ; J++) { b.reading[2][s][a * NJ + J] = true; b.take(2, s, a, J); }
                            int u0 = BASE[2] + 1, u1 = HALF;
                            box(L, "reading room (Censors)", 2, LB + CELL * i + 1, LB + CELL * (i + w), s, u0, u1, false);
                            break;
                        }
                    }
                }
                case "reshelving" -> {
                    int i = ia + rnd.nextInt(Math.max(1, ib - ia - 3)), w = Math.min(6, ib - i + 1);
                    for (int a = i; a < i + w; a++) for (int J = 0; J < NJ; J++) b.reshelf[0][s][a * NJ + J] = true;
                    box(L, "reshelves on the Page-turn", 0, LB + CELL * i, LB + CELL * (i + w) + 1, s, BASE[0], HALF, false);
                }
                case "collapsed gallery" -> {
                    int i = ia + rnd.nextInt(Math.max(1, ib - ia - 1)), w = Math.min(2 + rnd.nextInt(2), ib - i + 1);
                    for (int a = i; a < i + w; a++) {
                        for (int J = OFF[1]; J < NJ; J++) {
                            if (b.taken[1][s][a * NJ + J]) continue;
                            b.maze[1][s].on[b.maze[1][s].at(a, J - OFF[1])] = false;
                        }
                    }
                    box(L, "collapsed gallery", 1, LB + CELL * i, LB + CELL * (i + w) + 1, s, BASE[1], HALF, false);
                }
                case "shelf gap" -> {
                    int i = ia + rnd.nextInt(ib - ia + 1);
                    if (b.free(3, 0, i, OFF[3]) && b.free(3, 1, i, OFF[3])) {
                        b.take(3, 0, i, OFF[3]);
                        b.take(3, 1, i, OFF[3]);
                        b.bridges.add(new int[] {i});
                    }
                }
                default -> { }
            }
        }

        // rooms for the organs: batteries on three different floors, desks and wells on rolled ones
        List<Integer> fl = new ArrayList<>(List.of(0, 1, 2, 3));
        Collections.shuffle(fl, rnd);
        int third = NI / 3;
        List<int[]> rooms = new ArrayList<>();
        for (int i = 0; i < 3; i++) rooms.add(room(b, Thing.BATTERY, i, fl.get(i), 1 + i * third, (i + 1) * third, StacksPlan.BATTERY_R));
        for (int i = 0; i < 2; i++) rooms.add(room(b, Thing.SPAWNER, i, rnd.nextInt(3), 2 + i * NI / 2, (i + 1) * NI / 2 - 2, StacksPlan.DESK_R));
        for (int i = 0; i < 2; i++) rooms.add(room(b, Thing.WELL, i, rnd.nextInt(4), 2 + i * NI / 2, (i + 1) * NI / 2 - 2, StacksPlan.WELL_R));

        // the mazes
        for (int f = 0; f < FLOORS; f++) for (int s = 0; s < 2; s++) b.maze[f][s].carve(rnd, LOOPS[f]);

        // into the maze from each hall, both sides
        for (int k = 0; k < n; k++) {
            int ia = (hallLo[k] - LB + CELL - 1) / CELL, ib = Math.min(NI - 1, (hallHi[k] - LB) / CELL - 1);
            if (k == n - 1) ib = Math.min(ib, (EYE_AT - SOCKET_R - LB) / CELL - 1);
            for (int s = 0; s < 2; s++) {
                int m = 1 + rnd.nextInt(2);
                for (int t = 0; t < m; t++) b.openings.add(new int[] {s, ia + rnd.nextInt(Math.max(1, ib - ia + 1))});
            }
        }
        // catalogue locks: two passages in the hall's stretch of the nave maze
        for (int k = 0; k < n; k++) {
            if (!pool.get(k).equals("catalogue lock")) continue;
            int ia = (hallLo[k] - LB + CELL - 1) / CELL, ib = Math.min(NI - 2, (hallHi[k] - LB) / CELL - 1);
            int placed = 0;
            for (int t = 0; t < 200 && placed < 2; t++) {
                int s = rnd.nextInt(2), i = ia + rnd.nextInt(Math.max(1, ib - ia + 1)), J = rnd.nextInt(NJ - 1);
                Maze m = b.maze[0][s];
                if (m.roomOf(i, J) != null) continue;
                boolean east = rnd.nextBoolean();
                int ni = east ? i + 1 : i, nj = east ? J : J + 1;
                if (!m.on(ni, nj) || m.roomOf(ni, nj) != null || !m.open(i, J, ni, nj)) continue;
                b.locks.add(new int[] {s, i, J, east ? 1 : 0});
                placed++;
            }
        }

        // ways between floors
        links(b, Way.STAIRS, 0, 1, 1 + rnd.nextInt(2));
        links(b, Way.LADDER, 1, 2, 1 + rnd.nextInt(2));
        links(b, Way.LADDER, 2, 3, 1 + rnd.nextInt(2));
        L.links.add(new Link(Way.LIFT, 0, cellL(li), zOf(ls, cellU(lJ)), 3, cellL(li), zOf(ls, cellU(lJ))));

        draw(b, hallLo, hallHi, n);

        // anything cut off (a collapse) gets a ladder to a floor that is reached
        for (int t = 0; t < 60; t++) {
            int[] reach = L.fromDoor(true);
            List<int[]> fix = new ArrayList<>();
            boolean cut = false;
            for (int f = 1; f < FLOORS; f++) {
                for (int s = 0; s < 2; s++) {
                    for (int i = 0; i < NI; i++) {
                        for (int J = OFF[f]; J < NJ; J++) {
                            if (!b.on(f, s, i, J)) continue;
                            int l = cellL(i), z = zOf(s, cellU(J));
                            if (L.dist(reach, f, l, z) >= 0) continue;
                            cut = true;
                            if (b.taken[f][s][i * NJ + J] || b.maze[f][s].roomOf(i, J - OFF[f]) != null) continue;
                            for (int g : new int[] {f - 1, f + 1}) {
                                if (g < 0 || g >= FLOORS || !b.free(g, s, i, J) || L.dist(reach, g, l, z) < 0) continue;
                                fix.add(new int[] {f, g, s, i, J});
                            }
                        }
                    }
                }
            }
            if (!cut) break;
            if (fix.isEmpty()) throw new IllegalStateException("ring two district " + d + " has a floor nothing reaches");
            int[] x = fix.get(rnd.nextInt(fix.size()));
            b.take(x[0], x[2], x[3], x[4]);
            b.take(x[1], x[2], x[3], x[4]);
            int l = cellL(x[3]), z = zOf(x[2], cellU(x[4]));
            L.links.add(new Link(Math.min(x[0], x[1]) == 0 ? Way.STAIRS : Way.LADDER, x[1], l, z, x[0], l, z));
        }

        // the organs into their rooms; the pad by the door, the eye at the end, the index stone deepest in the maze
        L.spots.add(new Spot(Thing.DOOR, 0, 0, 1, 0, RingPlan.DOOR_R));
        L.spots.add(new Spot(Thing.EYE, 0, 0, EYE_AT, 0, SOCKET_R));
        for (int[] r : rooms) L.spots.add(new Spot(Thing.values()[r[0]], r[1], r[2], r[3], r[4], r[5]));
        int[] reach = L.fromDoor(true);
        L.place(Thing.PAD, 0, 0, 12, 22, -5, 5, StacksPlan.PAD_R, rnd, reach);
        int best = -1, bi = 0, bs = 0, bJ = 0;
        for (int s = 0; s < 2; s++) {
            for (int i = 0; i < NI; i++) {
                for (int J = 0; J < NJ; J++) {
                    if (!b.free(0, s, i, J) || b.reshelf[0][s][i * NJ + J]) continue;
                    int dd = L.dist(reach, 0, cellL(i), zOf(s, cellU(J)));
                    if (dd > best || (dd == best && rnd.nextBoolean())) { best = dd; bi = i; bs = s; bJ = J; }
                }
            }
        }
        b.take(0, bs, bi, bJ);
        L.spots.add(new Spot(Thing.INDEX, 0, 0, cellL(bi), zOf(bs, cellU(bJ)), 1));
        return L;
    }

    /** Opens a 2 by 2 room for an organ on floor f, side rolled, cells i lo..hi; returns {thing, index, floor, l, z, r}. */
    static int[] room(B b, Thing t, int index, int f, int lo, int hi, int r) {
        for (int pass = 0; pass < 3; pass++) {
            int a = pass == 0 ? lo : 1, z = pass == 0 ? hi : NI - 2;
            int ff = pass < 2 ? f : b.rnd.nextInt(FLOORS);
            for (int tries = 0; tries < 400; tries++) {
                int s = b.rnd.nextInt(2), i = a + b.rnd.nextInt(Math.max(1, z - a)), J = OFF[ff] + b.rnd.nextInt(NJ - OFF[ff] - 1);
                if (i + 1 >= NI) continue;
                boolean ok = true;
                // the room and a ring of cells round it free
                for (int x = i - 1; x <= i + 2 && ok; x++) {
                    for (int y = J - 1; y <= J + 2 && ok; y++) {
                        boolean inner = x >= i && x <= i + 1 && y >= J && y <= J + 1;
                        if (inner && (!b.free(ff, s, x, y) || b.reshelf[ff][s][x * NJ + y])) ok = false;
                        if (!inner && x >= 0 && x < NI && y >= OFF[ff] && y < NJ && b.taken[ff][s][x * NJ + y]) ok = false;
                    }
                }
                if (!ok || !b.maze[ff][s].room(i, J - OFF[ff], 2, 2)) continue;
                for (int x = i; x <= i + 1; x++) for (int y = J; y <= J + 1; y++) b.take(ff, s, x, y);
                int l = LB + CELL * i + 4, u = BASE[0] + CELL * J + 4;
                return new int[] {t.ordinal(), index, ff, l, zOf(s, u), r};
            }
        }
        throw new IllegalStateException("no room for " + t + " " + index);
    }

    /** {@code count} ways per side between floors a and b (b = a + 1), at cells both floors have free. */
    static void links(B b, Way way, int fa, int fb, int count) {
        for (int s = 0; s < 2; s++) {
            int placed = 0;
            for (int t = 0; t < 400 && placed < count; t++) {
                int i = 1 + b.rnd.nextInt(NI - 2), J = OFF[fb] + b.rnd.nextInt(NJ - OFF[fb]);
                if (!b.free(fa, s, i, J) || !b.free(fb, s, i, J)) continue;
                b.take(fa, s, i, J);
                b.take(fb, s, i, J);
                int l = cellL(i), z = zOf(s, cellU(J));
                b.L.links.add(new Link(way, fa, l, z, fb, l, z));
                placed++;
            }
        }
    }

    static void box(DistrictLayout L, String type, int f, int l0, int l1, int side, int u0, int u1, boolean guard) {
        int za = zOf(side, u0), zb = zOf(side, u1 - 1);
        L.obstacles.add(new Obstacle(type, f, l0, Math.min(za, zb), l1, Math.max(za, zb) + 1, guard));
    }

    /** Lays the blocks: nave, screens, mazes, galleries, bridges, holes and the obstacles' ground. */
    static void draw(B b, int[] hallLo, int[] hallHi, int n) {
        DistrictLayout L = b.L;
        int end = LB + CELL * NI;
        // the nave and the bulkhead
        L.rect(0, 0, -HALF, LEN, HALF, Ground.WALL);
        L.rect(0, 3, -NAVE, LEN, NAVE, Ground.FLOOR);
        for (int z = -HALF; z < HALF; z++) if (Math.abs(z + 0.5) < RingPlan.DOOR_R) L.rect(0, 0, z, 3, z + 1, Ground.DOOR);
        for (int f = 0; f < FLOORS; f++) {
            for (int s = 0; s < 2; s++) {
                int u0 = BASE[f];
                // the wing: shelving through, its inner edge a rail on the galleries
                for (int u = u0; u < HALF; u++) {
                    Ground g = f > 0 && u == u0 ? Ground.RAIL : Ground.SHELF;
                    L.rect(f, LB, zOf(s, u), end + 1, zOf(s, u) + 1, g);
                }
                if (f > 0) {
                    for (int u = u0; u < HALF; u++) {
                        L.rect(f, 0, zOf(s, u), LB, zOf(s, u) + 1, Ground.WALL);
                        L.rect(f, end + 1, zOf(s, u), LEN, zOf(s, u) + 1, Ground.WALL);
                    }
                }
                Maze m = b.maze[f][s];
                for (int i = 0; i < NI; i++) {
                    for (int j = 0; j < m.h; j++) {
                        int J = j + OFF[f], l0 = LB + CELL * i, ua = BASE[0] + CELL * J;
                        if (!m.on(i, j)) {
                            boolean shaft = b.lift[0] == s && b.lift[1] == i && b.lift[2] == J;
                            if (f > 0) cellBox(L, f, s, l0, ua, shaft ? 1 : 0, Ground.HOLE);
                            continue;
                        }
                        Ground g = b.reshelf[f][s][i * NJ + J] ? Ground.RESHELF : b.reading[f][s][i * NJ + J] ? Ground.READING : Ground.FLOOR;
                        cellBox(L, f, s, l0, ua, 1, g);
                        if (i + 1 < NI && m.on(i + 1, j) && m.east[m.at(i, j)]) {
                            Ground e = g == Ground.FLOOR && !b.reshelf[f][s][(i + 1) * NJ + J] && !b.reading[f][s][(i + 1) * NJ + J] ? Ground.FLOOR : g;
                            if (g == Ground.FLOOR && b.reshelf[f][s][(i + 1) * NJ + J]) e = Ground.RESHELF;
                            for (int u = ua + 1; u < ua + CELL; u++) L.set(f, l0 + CELL, zOf(s, u), e);
                        }
                        if (j + 1 < m.h && m.on(i, j + 1) && m.south[m.at(i, j)]) {
                            for (int l = l0 + 1; l < l0 + CELL; l++) L.set(f, l, zOf(s, ua + CELL), g);
                        }
                        // a room's posts go too
                        int[] r = m.roomOf(i, j);
                        if (r != null && i + 1 < r[0] + r[2] && j + 1 < r[1] + r[3]) L.set(f, l0 + CELL, zOf(s, ua + CELL), g);
                    }
                }
            }
        }
        // into the maze from the halls
        for (int[] o : b.openings) {
            int s = o[0], l0 = LB + CELL * o[1];
            for (int l = l0 + 1; l < l0 + CELL; l++) L.set(0, l, zOf(s, BASE[0]), Ground.FLOOR);
        }
        // the screens across the nave; the fork's gap
        for (int k = 0; k < b.screens.length; k++) {
            int l = LB + CELL * b.screens[k];
            L.rect(0, l, -NAVE, l + 1, NAVE, Ground.SHELF);
            if (k == b.forkScreen) {
                Ground g = b.forkLock ? Ground.LOCK : Ground.STACKFALL;
                L.rect(0, l - 1, -2, l + 2, 2, g);
                L.guardRect(0, l - 1, -2, l + 2, 2);
                L.obstacles.add(new Obstacle(b.forkLock ? "short way: catalogue lock" : "short way: falling stacks", 0, l - 1, -2, l + 2, 2, true));
                L.segments.add(new Segment("short way", l - 1, l + 2, Lane.SHORT, -2, 2));
                L.segments.add(new Segment("long way", l - 1, l + 2, Lane.LONG, -HALF, HALF));
            }
        }
        // falling stacks along the nave in their hall
        for (int k = 0; k < n; k++) {
            if (!L.segments.get(k).type().equals("falling stacks")) continue;
            int a = hallLo[k] + 4, z = Math.min(hallHi[k] - 3, k == n - 1 ? EYE_AT - SOCKET_R - 2 : LEN);
            for (int l = a; l < z; l += 8) {
                int s = (l / 8) % 2;
                L.rect(0, l, s == 0 ? -NAVE : NAVE - 3, Math.min(z, l + 5), s == 0 ? -NAVE + 3 : NAVE, Ground.STACKFALL);
            }
            L.obstacles.add(new Obstacle("falling stacks", 0, a, -NAVE, z, NAVE, false));
        }
        // catalogue locks
        for (int[] k : b.locks) {
            int s = k[0], l0 = LB + CELL * k[1], ua = BASE[0] + CELL * k[2];
            if (k[3] == 1) for (int u = ua + 1; u < ua + CELL; u++) L.set(0, l0 + CELL, zOf(s, u), Ground.LOCK);
            else for (int l = l0 + 1; l < l0 + CELL; l++) L.set(0, l, zOf(s, ua + CELL), Ground.LOCK);
            int lz = k[3] == 1 ? l0 + CELL : l0 + 2, uz = k[3] == 1 ? ua + 2 : ua + CELL;
            L.obstacles.add(new Obstacle("catalogue lock", 0, lz, zOf(s, uz), lz + 1, zOf(s, uz) + 1, false));
        }
        // the upper stacks' bridges over the nave, a pulled shelf in the middle
        for (int[] br : b.bridges) {
            int l0 = LB + CELL * br[0];
            L.rect(3, l0 + 1, -BASE[3] - 1, l0 + CELL, BASE[3] + 1, Ground.FLOOR);
            L.rect(3, l0 + 1, -6, l0 + CELL, 6, Ground.PULL);
            L.obstacles.add(new Obstacle("shelf gap (pull a shelf)", 3, l0 + 1, -6, l0 + CELL, 6, false));
        }
    }

    /**
     * Arrangement {@code k} of a reshelving section (the nave maze's cells i0 .. i0 + w - 1 right across one wing): the
     * same cells re-carved from the world's seed (a spanning tree plus the nave maze's loops), so every cell of it is still
     * reached and its ways out stay where they were. Returns {east, south}: open walls from cell (i - i0, J) to
     * (i - i0 + 1, J) and to (i - i0, J + 1), indexed (i - i0) * NJ + J. Arrangement 0 is the layout's own.
     */
    public static boolean[][] reshelve(long worldSeed, int d, int i0, int w, int k) {
        Random rnd = new Random(DistrictLayout.mix(worldSeed ^ DistrictLayout.mix(0x5E5E1FL + d * 0x9E3779B97F4A7C15L + k * 0xC2B2AE3D27D4EB4FL + i0)));
        Maze m = new Maze(w, NJ);
        m.carve(rnd, LOOPS[0]);
        boolean[] east = new boolean[w * NJ], south = new boolean[w * NJ];
        for (int i = 0; i < w; i++) {
            for (int j = 0; j < NJ; j++) {
                east[i * NJ + j] = i + 1 < w && m.east[m.at(i, j)];
                south[i * NJ + j] = j + 1 < NJ && m.south[m.at(i, j)];
            }
        }
        return new boolean[][] {east, south};
    }

    /** A cell's interior (and with {@code walls} 0, its walls too) set to g. */
    static void cellBox(DistrictLayout L, int f, int s, int l0, int ua, int inner, Ground g) {
        int a = inner == 1 ? 1 : 0, z = inner == 1 ? CELL : CELL + 1;
        for (int l = l0 + a; l < l0 + z; l++) for (int u = ua + a; u < ua + z; u++) if (u < HALF) L.set(f, l, zOf(s, u), g);
    }
}
