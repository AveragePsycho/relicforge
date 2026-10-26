package com.jams.relicforge.core;

import com.jams.relicforge.core.LevelWalk.World;
import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.BackroomsLayout.Mood;
import com.jams.relicforge.core.backrooms.BackroomsLayout.Placed;
import com.jams.relicforge.core.backrooms.Piece;
import com.jams.relicforge.core.backrooms.Pieces;
import com.jams.relicforge.core.backrooms.Tile;
import org.junit.jupiter.api.Test;

import java.util.BitSet;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Level 0: folds you can't see happen, every mood and piece turning up, water that stays put. Its connectivity,
 * shuffles, seams and arrival are checked with the other levels' in {@link BackroomsLevelsTest}.
 */
class BackroomsTest {
    static final int H = BackroomsLayout.HEIGHT;

    static World world(long seed) {
        return LevelWalk.plain3(new BackroomsLayout(seed), seed);
    }

    /** A fold never drops you inside another fold's trigger, so one step is one jump, never a chain. */
    @Test
    void foldsLandOutsideFolds() {
        int checked = 0;
        for (long seed = 1; seed <= 12; seed++) {
            BackroomsLayout layout = new BackroomsLayout(seed);
            Map<Placed, Boolean> done = new IdentityHashMap<>();
            for (int rz = -1; rz < 2; rz++) for (int rx = -1; rx < 2; rx++) for (Placed p : layout.placements(rx, rz, Epochs.MODERN)) {
                if (p == null || done.put(p, true) != null) continue;
                for (Piece.Fold f : p.folds()) {
                    for (double y = f.y0(); y < f.y1(); y += 0.5) {
                        for (double z = f.z0() + 0.01; z < f.z1(); z += 0.245) {
                            for (double x = f.x0() + 0.01; x < f.x1(); x += 0.245) {
                                Piece.Fold g = layout.foldAt(x + f.dx(), y + f.dy(), z + f.dz(), Epochs.FRESH);
                                assertTrue(g == null, "seed " + seed + " " + p.piece().id() + ": a fold at " + x + "," + y + "," + z
                                        + " lands in another fold");
                                checked++;
                            }
                        }
                    }
                }
            }
        }
        System.out.println("  fold landing points checked: " + checked);
    }

    /** Nothing in view changes when a fold moves you: every block you can see matches its twin. */
    @Test
    void foldsAreSeamless() {
        Map<String, Integer> checked = new TreeMap<>();
        for (long seed = 1; seed <= 12; seed++) {
            BackroomsLayout layout = new BackroomsLayout(seed);
            World w = null;
            BitSet reachable = null;
            Map<Placed, Boolean> done = new IdentityHashMap<>();
            for (int rz = -1; rz < 2; rz++) for (int rx = -1; rx < 2; rx++) for (Placed p : layout.placements(rx, rz, Epochs.MODERN)) {
                if (p == null || done.put(p, true) != null || p.folds().isEmpty()) continue;
                if (w == null) {
                    w = world(seed);
                    reachable = LevelWalk.reach(w.walk(), w.walk().plain());
                }
                for (Piece.Fold f : p.folds()) {
                    int y = (int) Math.floor(f.y0());
                    for (int z = (int) Math.floor(f.z0()); z < f.z1(); z++) {
                        for (int x = (int) Math.floor(f.x0()); x < f.x1(); x++) {
                            if (!((LevelWalk.Lobby) w.walk()).stand(x, y, z)) continue;
                            // Only where you step in from outside the trigger.
                            boolean entry = false;
                            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                                for (int dy = -1; dy <= 1; dy++) {
                                    int ex = x + d[0], ey = y + dy, ez = z + d[1];
                                    if (layout.foldAt(ex + 0.5, ey, ez + 0.5, Epochs.FRESH) == null && w.inside(ex, ey, ez) && reachable.get(w.idx(ex, ey, ez))) entry = true;
                                }
                            }
                            if (!entry) continue;
                            String bad = compareView(w, x + 0.513, y + 1.62, z + 0.507, f); // off-centre a hair: no ray through an exact corner
                            assertTrue(bad == null, "seed " + seed + " " + p.piece().id() + " fold at " + x + "," + y + "," + z + ": " + bad);
                            checked.merge(p.piece().id(), 1, Integer::sum);
                        }
                    }
                }
            }
        }
        System.out.println("  fold entry spots checked: " + checked);
        assertTrue(checked.size() >= 3, "too few folds placed: " + checked);
    }

    static String compareView(World w, double ex, double ey, double ez, Piece.Fold f) {
        int r = 12;
        for (int y = (int) ey - r; y <= ey + r; y++) {
            for (int z = (int) ez - r; z <= ez + r; z++) {
                for (int x = (int) ex - r; x <= ex + r; x++) {
                    if (!w.inside(x, y, z)) continue;
                    int a = w.at(x, y, z), b = w.at(x + f.dx(), y + f.dy(), z + f.dz());
                    if (a == b || Tile.open(a) && Tile.open(b) || !visible(w, ex, ey, ez, x, y, z)) continue;
                    return "block " + x + "," + y + "," + z + " is " + a + " but its twin is " + b;
                }
            }
        }
        return null;
    }

    /** Whether the block's centre can be seen from the eye: nothing solid on the way (voxel traversal). */
    static boolean visible(World w, double ex, double ey, double ez, int tx, int ty, int tz) {
        double dx = tx + 0.5 - ex, dy = ty + 0.5 - ey, dz = tz + 0.5 - ez;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len > 12) return false;
        int x = (int) Math.floor(ex), y = (int) Math.floor(ey), z = (int) Math.floor(ez);
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        double ix = dx == 0 ? Double.MAX_VALUE : Math.abs(1 / dx), iy = dy == 0 ? Double.MAX_VALUE : Math.abs(1 / dy),
                iz = dz == 0 ? Double.MAX_VALUE : Math.abs(1 / dz);
        double mx = dx == 0 ? Double.MAX_VALUE : (sx > 0 ? x + 1 - ex : ex - x) * ix;
        double my = dy == 0 ? Double.MAX_VALUE : (sy > 0 ? y + 1 - ey : ey - y) * iy;
        double mz = dz == 0 ? Double.MAX_VALUE : (sz > 0 ? z + 1 - ez : ez - z) * iz;
        for (int i = 0; i < 100; i++) {
            if (x == tx && y == ty && z == tz) return true;
            if (i > 0 && !w.open(x, y, z)) return false;
            if (mx < my && mx < mz) { x += sx; mx += ix; }
            else if (my < mz) { y += sy; my += iy; }
            else { z += sz; mz += iz; }
        }
        return false;
    }

    @Test
    void everyMoodAndPieceShowsUp() {
        BackroomsLayout layout = new BackroomsLayout(7);
        Set<Mood> moods = EnumSet.noneOf(Mood.class);
        Map<String, Integer> pieces = new TreeMap<>();
        for (int rz = -8; rz < 8; rz++) {
            for (int rx = -8; rx < 8; rx++) {
                for (int f = 0; f < BackroomsLayout.FLOORS; f++) moods.add(layout.mood(rx, rz, f));
                Placed last = null;
                for (Placed p : layout.placements(rx, rz, Epochs.MODERN)) {
                    if (p != null && p != last) pieces.merge(p.piece().id(), 1, Integer::sum);
                    last = p;
                }
            }
        }
        System.out.println("  pieces in 256 regions: " + pieces);
        assertEquals(EnumSet.allOf(Mood.class), moods);
        for (Piece p : Pieces.ALL) assertTrue(pieces.getOrDefault(p.id(), 0) > 0, p.id() + " never placed");
    }

    @Test
    void showcaseSpotsAreStandable() {
        BackroomsLayout layout = new BackroomsLayout(11);
        Set<String> seen = new java.util.TreeSet<>();
        for (int rz = -6; rz < 6; rz++) for (int rx = -6; rx < 6; rx++) for (Placed p : layout.placements(rx, rz, Epochs.MODERN)) {
            if (p == null) continue;
            int[] a = p.piece().showcase(p.ctx());
            assertTrue(Tile.open(layout.tile(a[0], a[1], a[2], Epochs.FRESH)) && Tile.open(layout.tile(a[0], a[1] + 1, a[2], Epochs.FRESH))
                    && !Tile.open(layout.tile(a[0], a[1] - 1, a[2], Epochs.FRESH)), p.piece().id() + " showcase " + java.util.Arrays.toString(a));
            seen.add(p.piece().id());
        }
        assertEquals(Pieces.ALL.size(), seen.size());
    }

    /**
     * The flooded room's water stays put (nothing it could pour into beside or under it), partitions join
     * exactly the partitions beside them, and the halls' wear never lands in a piece or on a door.
     */
    @Test
    void waterHoldsAndPartitionsJoin() {
        int water = 0, partitions = 0, worn = 0, furniture = 0;
        for (long seed = 1; seed <= 6; seed++) {
            World w = world(seed);
            for (int y = 1; y < H - 1; y++) for (int z = w.z0 + 1; z < w.z0 + w.n - 1; z++) for (int x = w.x0 + 1; x < w.x0 + w.n - 1; x++) {
                int t = w.at(x, y, z), k = Tile.kind(t);
                if (k == Tile.WATER) {
                    water++;
                    assertTrue(!w.open(x, y - 1, z), "water over nothing at " + x + "," + y + "," + z);
                    for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        int n = w.at(x + d[0], y, z + d[1]);
                        assertTrue(Tile.kind(n) == Tile.WATER || !Tile.open(n), "water runs out at " + x + "," + y + "," + z);
                    }
                } else if (k == Tile.PARTITION) {
                    partitions++;
                    int[][] d = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
                    for (int i = 0; i < 4; i++) {
                        boolean joined = (Tile.variant(t) & (1 << i)) != 0;
                        assertEquals(Tile.kind(w.at(x + d[i][0], y, z + d[i][1])) == Tile.PARTITION, joined, "partition join at " + x + "," + y + "," + z);
                    }
                } else if (k == Tile.DESK || k == Tile.CHAIR) {
                    furniture++;
                    boolean inWater = false;
                    for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) inWater |= Tile.kind(w.at(x + d[0], y, z + d[1])) == Tile.WATER;
                    if (inWater) assertTrue((Tile.variant(t) & Tile.WET) != 0, "dry furniture in water at " + x + "," + y + "," + z);
                    int sec = k == Tile.DESK ? Tile.deskSection(Tile.variant(t)) : Tile.DESK_SINGLE;
                    if (sec == Tile.DESK_LEG || sec == Tile.DESK_MIDDLE) {
                        // A long desk runs on from its leg end to its pedestal end (east of the leg, facing north).
                        int[][] step = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
                        int[] s = step[Tile.variant(t) & 3];
                        int next = w.at(x + s[0], y, z + s[1]);
                        assertTrue(Tile.kind(next) == Tile.DESK && (Tile.variant(next) & 3) == (Tile.variant(t) & 3)
                                && (Tile.deskSection(Tile.variant(next)) == Tile.DESK_MIDDLE || Tile.deskSection(Tile.variant(next)) == Tile.DESK_PEDESTAL),
                                "long desk breaks off at " + x + "," + y + "," + z);
                    }
                } else if ((k == Tile.WALL || k == Tile.BASEBOARD) && Tile.decor(t) != Tile.PLAIN) {
                    worn++;
                    assertTrue(((LevelWalk.Lobby) w.walk()).sampler(BackroomsLayout.floorOf(y)).pieceAt(x, z) == null, "wear inside a piece at " + x + "," + y + "," + z);
                }
            }
        }
        System.out.println("  water " + water + ", partitions " + partitions + ", furniture " + furniture + ", worn wall blocks " + worn);
        assertTrue(water > 0 && partitions > 0 && furniture > 0 && worn > 0);
    }
}
