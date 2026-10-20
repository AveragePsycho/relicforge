package com.jams.relicforge.core.archivist.inside;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jams.relicforge.core.archivist.inside.InsidePlan.Fill;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Link;
import com.jams.relicforge.core.archivist.inside.layout.DistrictLayout.Way;
import com.jams.relicforge.core.archivist.inside.layout.RingLayouts;
import com.jams.relicforge.core.archivist.inside.layout.StacksLayout;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/**
 * Ring two's spiral stairs and rolling ladders as the generator draws them (blight/archivist-inside-design.md B5, and
 * Jams's correction to the blocks v2 previews): every step faces the way you climb (vanilla stair FACING, the tall half
 * toward the next step up), and nothing solid, the gallery rail least of all, stands on the upper deck where a spiral's
 * top step or a ladder lets you off.
 */
class StacksWaysUpTest {
    static final long[] SEEDS = {20261020L, 8675309L, 1L, 42L};
    static final int LO = RingPlan.FLOOR - 1, HI = RingPlan.FLOOR + RingPlan.WALL;

    @AfterAll
    static void back() {
        RingLayouts.seed(0);
    }

    /** A column's fills and tags from LO to HI. */
    static Object[] column(int d, int l, int zl) {
        Fill[] f = new Fill[HI - LO + 1];
        int[] t = new int[f.length];
        StacksPlan.column(StacksPlan.start(d) + l, Bands.TWO_Z + zl, LO, HI + 1, StacksPlan.FRESH, (bx, by, bz, ff, tt) -> {
            f[by - LO] = ff;
            t[by - LO] = tt;
        });
        return new Object[] {f, t};
    }

    static Fill fill(Object[] c, int y) {
        return ((Fill[]) c[0])[y - LO];
    }

    static int tag(Object[] c, int y) {
        return ((int[]) c[1])[y - LO];
    }

    /** {l, zl} of place (dl, du) in a link's 3 by 3 cell. */
    static int[] at(Link k, int dl, int du) {
        int side = k.za() >= 0 ? 1 : 0, uc = InsidePlan.across(k.za());
        return new int[] {k.la() - 1 + dl, StacksLayout.zOf(side, uc - 1 + du)};
    }

    /** The way (0 north, 1 east, 2 south, 3 west) from one block to the next beside it. */
    static int way(int[] a, int[] b) {
        int dx = b[0] - a[0], dz = b[1] - a[1];
        assertEquals(1, Math.abs(dx) + Math.abs(dz), "neighbours");
        return dx > 0 ? 1 : dx < 0 ? 3 : dz > 0 ? 2 : 0;
    }

    /** Somewhere to step off: a deck under foot, nothing in the way at the feet or the head. */
    static void clearLanding(Object[] c, int deckY, String at) {
        Fill deck = fill(c, deckY);
        assertNotNull(deck, at + ": a deck to step onto");
        assertNotEquals(Fill.RAIL, deck, at);
        assertNull(fill(c, deckY + 1), at + ": nothing at the feet, not " + fill(c, deckY + 1));
        assertNull(fill(c, deckY + 2), at + ": nothing at the head, not " + fill(c, deckY + 2));
    }

    @Test
    void stepsFaceTheClimbAndTheirHeadsAreClear() {
        int stairs = 0, ladders = 0;
        for (long seed : SEEDS) {
            RingLayouts.seed(seed);
            for (int d = 0; d < StacksPlan.DISTRICTS; d++) {
                for (Link k : StacksPlan.parts(d).links) {
                    if (k.way() == Way.LIFT) continue;
                    int fa = Math.min(k.floorA(), k.floorB()), fb = Math.max(k.floorA(), k.floorB());
                    int ya = StacksPlan.levelY(fa), yb = StacksPlan.levelY(fb), H = yb - ya;
                    String where = "seed " + seed + " district " + d + " " + k;
                    // nothing of the gallery rail anywhere in the link's cell on its upper floor
                    for (int dl = 0; dl < 3; dl++) for (int du = 0; du < 3; du++) {
                        int[] p = at(k, dl, du);
                        Object[] c = column(d, p[0], p[1]);
                        for (int y = yb; y <= yb + 2; y++) assertNotEquals(Fill.RAIL, fill(c, y), where + " (" + dl + ", " + du + ") at " + y + ": a rail in the way up");
                    }
                    if (k.way() == Way.STAIRS) {
                        stairs++;
                        // every step faces the next place round, the one a block higher
                        for (int st = 0; st < H; st++) {
                            int[] here = StacksPlan.SPIRAL[st % 8], next = StacksPlan.SPIRAL[(st + 1) % 8];
                            int[] p = at(k, here[0], here[1]), q = at(k, next[0], next[1]);
                            Object[] c = column(d, p[0], p[1]);
                            int y = ya + 1 + st;
                            assertEquals(Fill.STAIR, fill(c, y), where + " step " + st);
                            assertEquals(way(p, q), Math.floorMod(tag(c, y), 4), where + " step " + st + " faces the next step up");
                        }
                        // the top step stands in the upper deck; it has headroom, and the place after it is open deck
                        int[] top = StacksPlan.SPIRAL[(H - 1) % 8], off = StacksPlan.SPIRAL[H % 8];
                        int[] p = at(k, top[0], top[1]);
                        Object[] c = column(d, p[0], p[1]);
                        assertEquals(Fill.STAIR, fill(c, yb), where + ": the top step at the upper deck");
                        assertNull(fill(c, yb + 1), where + ": over the top step");
                        assertNull(fill(c, yb + 2), where + ": over the top step");
                        int[] o = at(k, off[0], off[1]);
                        clearLanding(column(d, o[0], o[1]), yb, where + " stepping off the top");
                    } else {
                        ladders++;
                        int[] p = at(k, 1, 0);
                        Object[] c = column(d, p[0], p[1]);
                        for (int y = ya + 1; y <= yb; y++) assertEquals(Fill.LADDER, fill(c, y), where + " ladder at " + y);
                        assertNull(fill(c, yb + 1), where + ": over the ladder's top");
                        assertNull(fill(c, yb + 2), where + ": over the ladder's top");
                        // off the top: back into the cell, or to either side along the shelf
                        for (int[] o : new int[][] {at(k, 1, 1), at(k, 0, 0), at(k, 2, 0)}) {
                            clearLanding(column(d, o[0], o[1]), yb, where + " off the ladder at (" + o[0] + ", " + o[1] + ")");
                        }
                    }
                }
            }
        }
        assertTrue(stairs > 10 && ladders > 20, stairs + " stairs, " + ladders + " ladders");
    }
}
