package com.jams.relicforge.core.interstice;

import com.jams.relicforge.core.random.Seeds;

/**
 * The Strand that goes up (Nether/End design 4.8, step 7): one per world, from a knot next to the Knot, thin (2x2), old,
 * unbound and grey, climbing out of the web into the sky over the void. It ends in a frayed stump, and past the stump
 * three frame rings like the Fallen Ladder ruins (rf523), the first with four empty sockets the shape of a Witness
 * Spire's core. Lore only: nothing to use, nothing to take. Its blocks are plain ones, not Strand blocks, so it never
 * regrows and is never plated.
 */
public final class UpStrand {
    private UpStrand() {}

    /** How far it runs out along its way, the height its tip reaches, and how far the fraying goes back from it. */
    public static final int RUN = 200, TOP = 228, FRAY = 14;
    /** How far from its knot's middle it leaves the knot. */
    static final int FROM_KNOT = 14;
    /** The rings past its tip: how many, their spacing, and their half size. */
    static final int RINGS = 3, RING_GAP = 4, RING_HALF = 3;

    static final String FIBRE = "minecraft:dead_tube_coral_block", FIBRE_OLD = "minecraft:dead_horn_coral_block",
            FRAYED = "minecraft:cobweb", RING = "minecraft:polished_blackstone_bricks",
            RING_CRACKED = "minecraft:cracked_polished_blackstone_bricks", SOCKET = "minecraft:chiseled_polished_blackstone";

    /** Where it is in one world: its start (x, y, z), its way (dx, dz: one is 0, the other 1 or -1). */
    public record Plan(int x, int y, int z, int dx, int dz) {
        /** The tip of the fibre, where the stump ends. */
        public int[] tip() {
            return new int[] {x + dx * RUN, TOP, z + dz * RUN};
        }

        /** The rise at step {@code t} along (0 to RUN): slow off the knot, steep at the end. */
        int y(int t) {
            double s = t / (double) RUN;
            return y + (int) Math.round((TOP - y) * Math.pow(s, 1.5));
        }

        /** The columns it can touch (x0, z0, x1, z1). */
        int[] box() {
            int[] tip = tip();
            int ex = tip[0] + dx * (RINGS * RING_GAP + 2), ez = tip[2] + dz * (RINGS * RING_GAP + 2);
            return new int[] {Math.min(x, ex) - RING_HALF - 1, Math.min(z, ez) - RING_HALF - 1, Math.max(x, ex) + RING_HALF + 1,
                    Math.max(z, ez) + RING_HALF + 1};
        }
    }

    private static final long SALT = Seeds.ofString("relicforge:up_strand");

    private static volatile long keptSeed;
    private static volatile Plan kept;

    /** The world's one: off a knot one cell out from the Knot that has Strands, heading away from the Knot. */
    public static Plan of(StrandWeb web) {
        Plan k = kept;
        if (k != null && keptSeed == web.webSeed()) return k;
        k = find(web);
        keptSeed = web.webSeed();
        kept = k;
        return k;
    }

    private static Plan find(StrandWeb web) {
        int[][] around = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
        int k0 = (int) Math.floorMod(Seeds.combine(web.webSeed(), SALT), 4L);
        for (int n = 0; n < 4; n++) {
            int[] c = around[(k0 + n) % 4];
            if (web.at(c[0], c[1]).isEmpty() && n < 3) continue;
            StrandWeb.Node node = web.node(c[0], c[1]);
            return new Plan(node.x() + c[0] * FROM_KNOT, node.y(), node.z() + c[1] * FROM_KNOT, c[0], c[1]);
        }
        throw new IllegalStateException();
    }

    /** Whether it reaches the columns x0..x1, z0..z1. */
    public static boolean touches(Plan p, int x0, int z0, int x1, int z1) {
        int[] b = p.box();
        return b[2] >= x0 && b[0] <= x1 && b[3] >= z0 && b[1] <= z1;
    }

    /** Draws its blocks in columns x0..x1, z0..z1. */
    public static void draw(Plan p, long seed, int x0, int z0, int x1, int z1, SeamPlan.BlockSink sink) {
        if (!touches(p, x0, z0, x1, z1)) return;
        int prev = p.y;
        for (int t = 0; t <= RUN; t++) {
            int y = p.y(t), lo = Math.min(prev, y);
            prev = y;
            int ux = p.x + p.dx * t, uz = p.z + p.dz * t;
            // Frayed towards the tip: more of it gone the nearer the end.
            double gone = t > RUN - FRAY ? (t - (RUN - FRAY)) / (double) FRAY * 0.7 : 0;
            for (int v = 0; v < 2; v++) {
                int bx = ux + (p.dz != 0 ? v : 0), bz = uz + (p.dx != 0 ? v : 0);
                if (bx < x0 || bx > x1 || bz < z0 || bz > z1) continue;
                for (int by = lo; by <= y + 1; by++) {
                    long h = Seeds.combine(seed, Seeds.combine(bx * 31L + by, bz));
                    double r = (h >>> 11) / (double) (1L << 53);
                    if (r < gone) {
                        if (r < gone * 0.25) sink.block(bx, by, bz, FRAYED, true);
                        continue;
                    }
                    sink.block(bx, by, bz, (h & 7) == 0 ? FIBRE_OLD : FIBRE, true);
                }
            }
        }
        // The rings past its tip, standing across its way; the first holds the sockets.
        int[] tip = p.tip();
        for (int n = 0; n < RINGS; n++) {
            int cx = tip[0] + p.dx * (RING_GAP * (n + 1)), cz = tip[2] + p.dz * (RING_GAP * (n + 1)), cy = TOP + 1 + n;
            for (int a = -RING_HALF; a <= RING_HALF; a++) {
                for (int b = -RING_HALF; b <= RING_HALF; b++) {
                    if (Math.max(Math.abs(a), Math.abs(b)) != RING_HALF) continue;
                    int bx = cx + (p.dz != 0 ? a : 0), bz = cz + (p.dx != 0 ? a : 0), by = cy + b;
                    if (bx < x0 || bx > x1 || bz < z0 || bz > z1) continue;
                    long h = Seeds.combine(seed ^ SALT, Seeds.combine(bx * 31L + by, bz));
                    boolean socket = n == 0 && (a == 0 || b == 0);
                    if (!socket && (h & 7) < n + 1) continue; // gapped, more so further out
                    sink.block(bx, by, bz, socket ? SOCKET : (h & 16) == 0 ? RING_CRACKED : RING, true);
                }
            }
        }
    }
}
