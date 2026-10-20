package com.jams.relicforge.core.archivist.inside;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Ring one's floor veins are clean 4-connected lines, so the tubes join side to side and never only at a corner. */
class VeinGridTest {
    private static boolean v(int r, int z) {
        return RingPlan.vein(r, z);
    }

    @Test
    void everyVeinJoinsANeighbourSideOn() {
        int veins = 0;
        for (int r = 0; r < RingPlan.LEN; r++) {
            for (int z = -RingPlan.HALF; z <= RingPlan.HALF; z++) {
                if (!v(r, z)) continue;
                veins++;
                assertTrue(v(r - 1, z) || v(r + 1, z) || v(r, z - 1) || v(r, z + 1), "vein at " + r + "," + z + " stands alone");
            }
        }
        // about 60 lines round and 6 across, each a block wide or a little more where it steps
        assertTrue(veins > 60 * 193 && veins < 3 * (60 * 193 + 6 * RingPlan.LEN), veins + " vein blocks");
    }

    @Test
    void noVeinsTouchOnlyAtACorner() {
        for (int r = 0; r < RingPlan.LEN; r++) {
            for (int z = -RingPlan.HALF; z <= RingPlan.HALF; z++) {
                if (!v(r, z)) continue;
                for (int dz = -1; dz <= 1; dz += 2) {
                    if (v(r + 1, z + dz)) {
                        assertTrue(v(r + 1, z) || v(r, z + dz), "veins at " + r + "," + z + " and " + (r + 1) + "," + (z + dz) + " meet only at a corner");
                    }
                }
            }
        }
    }

    @Test
    void theSeamIsSeamless() {
        for (int z = -RingPlan.HALF; z <= RingPlan.HALF; z++) {
            for (int r = -3; r <= 3; r++) assertTrue(v(r, z) == v(r + RingPlan.LEN, z), "the grid meets itself at the seam, z " + z);
        }
    }

    @Test
    void wallBandsShowOnlyTheirOpenSidesAndTurnCornersBare() {
        // a mass's stepped edge in district 1, at its band's height: runs, outside corners, inside corners
        int y = RingPlan.FLOOR + FleshPlan.MASS - 3;
        int[] corners = {0}, runs = {0};
        InsidePlan.fill(370, 0, 40, 50, y, y + 1, InsidePlan.FRESH, (x, by, z, f, t) -> {
            if (f != InsidePlan.Fill.VEIN || (t & Looks.VEIN_BAND) == 0) return;
            int[][] d = {{0, -1, Looks.VEIN_N}, {1, 0, Looks.VEIN_E}, {0, 1, Looks.VEIN_S}, {-1, 0, Looks.VEIN_W}};
            for (int[] k : d) {
                InsidePlan.Fill n = InsidePlan.at(x + k[0], by, z + k[1], InsidePlan.FRESH);
                boolean open = n == null || n == InsidePlan.Fill.BARRIER || n == InsidePlan.Fill.VEIN_WALL;
                assertTrue(open == ((t & k[2]) != 0), "band at " + x + "," + z + " knows its side " + k[2]);
            }
            if (Looks.bandCorner(t)) {
                corners[0]++;
                assertTrue(!Looks.bandClamp(t, x, z), "no clamp on the corner at " + x + "," + z);
            } else if ((t & (Looks.VEIN_N | Looks.VEIN_E | Looks.VEIN_S | Looks.VEIN_W)) != 0) {
                runs[0]++;
            }
        });
        assertTrue(corners[0] > 0 && runs[0] > 0, corners[0] + " corners, " + runs[0] + " runs");
    }

    @Test
    void floorVeinsClimbStepsLikeRedstone() {
        // a stretch of district 0 (folds, a scar pit, tissue masses): every floor vein, and every vein up a step's face
        int x0 = 160, w = 260, z0 = -RingPlan.HALF, d = 2 * RingPlan.HALF, y0 = RingPlan.FLOOR, y1 = y0 + FleshPlan.MASS + 1;
        int[][] top = new int[w][d], tag = new int[w][d], wall = new int[w * d][y1 - y0];
        for (int[] row : top) java.util.Arrays.fill(row, Looks.NO_VEIN);
        InsidePlan.fill(x0, z0, w, d, y0, y1, InsidePlan.FRESH, (x, y, z, f, t) -> {
            if (f == InsidePlan.Fill.VEIN && (t & Looks.VEIN_BAND) == 0) {
                top[x - x0][z - z0] = y;
                tag[x - x0][z - z0] = t;
            } else if (f == InsidePlan.Fill.VEIN_WALL) {
                wall[(x - x0) * d + z - z0][y - y0] = t;
            }
        });
        int flat = 0, oneHigh = 0, taller = 0;
        int[] parent = new int[w * d];
        for (int i = 0; i < parent.length; i++) parent[i] = i;
        int veins = 0, joined = 0;
        for (int i = 1; i < w - 1; i++) {
            for (int k = 1; k < d - 1; k++) {
                if (top[i][k] == Looks.NO_VEIN) continue;
                veins++;
                int y = top[i][k], t = tag[i][k];
                assertTrue(top[i][k] == InsidePlan.veinTop(x0 + i, z0 + k, InsidePlan.FRESH), "veinTop agrees with the drawn vein at " + (x0 + i) + "," + (z0 + k));
                boolean any = false;
                for (int s = 0; s < 4; s++) {
                    int ni = i + Looks.SIDE_DX[s], nk = k + Looks.SIDE_DZ[s], ny = top[ni][nk];
                    int link = Looks.veinLink(t, s), back = Looks.veinLink(tag[ni][nk], (s + 2) % 4);
                    String at = "vein at " + (x0 + i) + "," + (z0 + k) + " side " + s;
                    // joined only to a floor vein really beside it, and both ends agree
                    assertTrue((link != 0) == (ny != Looks.NO_VEIN), at + ": joined exactly where a floor vein lies beside it");
                    if (link == 0) continue;
                    any = true;
                    assertTrue(back == new int[] {0, 1, 3, 2}[link], at + ": both ends agree (" + link + "/" + back + ")");
                    if (link == 1 && ny != y) {
                        // a step left flat: something stands over the lower vein in the way of a climb
                        boolean low = ny < y;
                        int lx = x0 + (low ? ni : i), lz = z0 + (low ? nk : k), from = Math.min(y, ny) + 1, to = Math.max(y, ny);
                        boolean blocked = false;
                        for (int yy = from; yy <= to; yy++) {
                            InsidePlan.Fill f = InsidePlan.at(lx, yy, lz, InsidePlan.FRESH);
                            blocked |= f != null && f != InsidePlan.Fill.VEIN_WALL;
                        }
                        assertTrue(blocked, at + ": a step with room to climb climbs");
                    }
                    if (ny == y) {
                        assertTrue(link == 1, at + ": level veins join flat");
                        flat++;
                    }
                    if (link == 2) {
                        assertTrue(ny > y, at + ": climbs only to a higher vein");
                        if (ny == y + 1) oneHigh++;
                        else taller++;
                        // the face of a step two or more high carries the vein all the way up over this one
                        for (int yy = y + 2; yy <= ny; yy++) {
                            assertTrue((wall[i * d + k][yy - y0] & Looks.VEIN_SIDES[s]) != 0, at + ": the vein runs up the face at y " + yy);
                            assertTrue(InsidePlan.at(x0 + i, yy, z0 + k, InsidePlan.FRESH) == InsidePlan.Fill.VEIN_WALL, at + ": at() knows the climb at y " + yy);
                        }
                        union(parent, i * d + k, ni * d + nk);
                    } else if (link == 1) {
                        union(parent, i * d + k, ni * d + nk);
                    }
                }
                if (any) joined++;
            }
        }
        assertTrue(flat > 0 && oneHigh > 0 && taller > 0, flat + " flat links, " + oneHigh + " one high, " + taller + " taller climbs");
        // climbing links join what the steps cut apart: with them, most veins are one network
        int[] size = new int[parent.length];
        int biggest = 0;
        for (int i = 0; i < w; i++) for (int k = 0; k < d; k++) if (top[i][k] != Looks.NO_VEIN) biggest = Math.max(biggest, ++size[find(parent, i * d + k)]);
        assertTrue(joined > veins * 0.97, joined + " of " + veins + " floor veins joined to another");
        assertTrue(biggest > veins / 3, "the largest vein network holds " + biggest + " of " + veins);
    }

    private static int find(int[] p, int i) {
        while (p[i] != i) i = p[i] = p[p[i]];
        return i;
    }

    private static void union(int[] p, int a, int b) {
        p[find(p, a)] = find(p, b);
    }

    @Test
    void theGridKeepsItsSpacing() {
        // about 34 blocks between lines along the ring, as the sky's mesh draws them
        int z = 17, lines = 0;
        for (int r = 0; r < RingPlan.LEN; r++) if (v(r, z) && !v(r - 1, z)) lines++;
        assertTrue(lines >= 55 && lines <= 66, lines + " lines round the ring");
    }
}
