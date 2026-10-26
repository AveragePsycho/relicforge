package com.jams.relicforge.core.interstice;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Seams (Nether/End expansion 4.2): one along every Strand, where it meets its room. An island of end stone hung off
 * the Strand's side, its top flush with the Strand's so you walk straight off the bundle onto it, and on it a patch of
 * the room bleeding into the stone ({@link SeamLooks}) round the Stitch, the tear you unpick to cross. The Annex's has a
 * Breach Gate caged in lattice instead (only a Breach Key opens it).
 *
 * <p>Pure layout: every block is a function of the seed, so each chunk draws only its own share. Block states are
 * strings ({@code relicforge:backrooms_carpet[damp=1]}) the Minecraft side parses once; the previews read the same
 * strings.
 */
public final class SeamPlan {
    private SeamPlan() {}

    /** How far from the Strand's middle the island's middle sits, past half the bundle. */
    public static final int OFFSET = 8;
    /** The island's radius (before its ragged edge), and how deep its belly hangs at most. */
    public static final int RADIUS = 11, DEPTH = 12;
    /** The most a Seam reaches from its island's middle, sideways, below its top and above it. */
    public static final int REACH = 16, BELOW = 30, ABOVE = 12;
    public static final String END_STONE = "minecraft:end_stone";

    /** Directions as the blockstates name them, clockwise from north. */
    public static final String[] FACINGS = {"north", "east", "south", "west"};
    private static final int[][] STEP = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

    /**
     * A Seam: on {@code strand} at {@code (sx, sy, sz)} (the bundle's top middle block), its island's middle at
     * {@code (ix, top, iz)} ({@code top} the island's top block, level with the Strand's top), {@code facing} the way from
     * the island to the Strand (0 north .. 3 east), and the Stitch's lower block.
     */
    public record Seam(long id, StrandWeb.Strand strand, Room room, int sx, int sy, int sz, int ix, int top, int iz, int facing,
                       int stitchX, int stitchY, int stitchZ) {
        public String facingName() {
            return FACINGS[facing];
        }

        /** Whether the Seam is wholly clear of the main island's ring. */
        public boolean placeable() {
            double d = Math.sqrt((double) ix * ix + (double) iz * iz);
            return d > StrandWeb.CLEAR + REACH + 8;
        }
    }

    /** The Seam on {@code s}. */
    public static Seam of(StrandWeb.Strand s) {
        double[] p = s.point(s.seamAt);
        int sx = (int) Math.floor(p[0] + 0.5), sz = (int) Math.floor(p[2] + 0.5);
        int top = (int) Math.floor(p[1] + 0.5) - s.lo() + s.width - 1;
        // Square off to the bundle's side: perpendicular to its long axis, on its seam side.
        int facing; // from the island toward the Strand
        int ix = sx, iz = sz;
        int off = s.width / 2 + OFFSET;
        if (s.alongZ) {
            ix += s.seamSide * off;
            facing = s.seamSide > 0 ? 3 : 1;
        } else {
            iz += s.seamSide * off;
            facing = s.seamSide > 0 ? 0 : 2;
        }
        // The Stitch: two blocks in from the patch's front, facing the Strand.
        int[] st = SeamLooks.toWorld(facing, 0, -2);
        return new Seam(s.id, s, s.room, sx, top, sz, ix, top, iz, facing, ix + st[0], top + 1, iz + st[1]);
    }

    /** Where a Seam's blocks go. */
    public interface BlockSink {
        /** {@code soft}: only where nothing solid is (air, end stone, the End's plants); otherwise over whatever is there. */
        void block(int x, int y, int z, String state, boolean soft);
    }

    private static final ConcurrentHashMap<Long, Built> BUILT = new ConcurrentHashMap<>();

    /** A Seam's blocks: its island (drawn soft, under everything) and its look (drawn over the Strand). */
    record Built(Map<Long, String> island, Map<Long, String> look) {}

    static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    static int kx(long k) {
        return (int) (k >> 38) << 6 >> 6;
    }

    static int kz(long k) {
        return (int) ((k >> 12) & 0x3FFFFFF) << 6 >> 6;
    }

    static int ky(long k) {
        return (int) (k & 0xFFF);
    }

    static Built built(Seam seam, long seed) {
        Built b = BUILT.get(seam.id());
        if (b != null) return b;
        b = build(seam, seed);
        if (BUILT.size() > 512) BUILT.clear();
        BUILT.put(seam.id(), b);
        return b;
    }

    private static Built build(Seam seam, long seed) {
        SeededRandom r = new SeededRandom(Seeds.combine(Seeds.combine(seed, 0x5345414DL), seam.id()));
        Map<Long, String> island = new HashMap<>();
        double p1 = r.nextDouble() * 6.283, p2 = r.nextDouble() * 6.283, p3 = r.nextDouble() * 6.283;
        int depth = r.nextInt(DEPTH - 3, DEPTH + 1);
        for (int dx = -REACH; dx <= REACH; dx++) {
            for (int dz = -REACH; dz <= REACH; dz++) {
                double rr = Math.sqrt(dx * dx + dz * dz), th = Math.atan2(dz, dx);
                double edge = RADIUS * (1 + 0.13 * Math.sin(3 * th + p1) + 0.08 * Math.sin(5 * th + p2) + 0.05 * Math.sin(7 * th + p3));
                if (rr > edge) continue;
                double f = 1 - (rr / edge) * (rr / edge);
                long h = Seeds.combine(seam.id(), Seeds.combine(dx, dz));
                int belly = 1 + (int) Math.round(Math.pow(f, 0.8) * depth) + (int) Math.floorMod(h, 3L);
                for (int dy = 0; dy < belly; dy++) island.put(key(seam.ix() + dx, seam.top() - dy, seam.iz() + dz), END_STONE);
            }
        }
        Map<Long, String> look = new HashMap<>();
        SeamLooks.draw(seam, r.fork("look"), depth, (x, y, z, state) -> {
            if (state == null) look.remove(key(x, y, z));
            else look.put(key(x, y, z), state);
        });
        return new Built(island, look);
    }

    /** The Seam's island, the part in columns x0..x1, z0..z1. */
    public static void drawIsland(Seam seam, long seed, int x0, int z0, int x1, int z1, BlockSink sink) {
        if (!touches(seam, x0, z0, x1, z1)) return;
        for (Map.Entry<Long, String> e : built(seam, seed).island().entrySet()) {
            long k = e.getKey();
            int x = kx(k), z = kz(k);
            if (x >= x0 && x <= x1 && z >= z0 && z <= z1) sink.block(x, ky(k), z, e.getValue(), true);
        }
    }

    /** The Seam's look (the room's patch, the Stitch), the part in columns x0..x1, z0..z1. */
    public static void drawLook(Seam seam, long seed, int x0, int z0, int x1, int z1, BlockSink sink) {
        if (!touches(seam, x0, z0, x1, z1)) return;
        for (Map.Entry<Long, String> e : built(seam, seed).look().entrySet()) {
            long k = e.getKey();
            int x = kx(k), z = kz(k);
            if (x >= x0 && x <= x1 && z >= z0 && z <= z1) sink.block(x, ky(k), z, e.getValue(), false);
        }
    }

    public static boolean touches(Seam seam, int x0, int z0, int x1, int z1) {
        return seam.ix() + REACH >= x0 && seam.ix() - REACH <= x1 && seam.iz() + REACH >= z0 && seam.iz() - REACH <= z1;
    }

    /** Every block a Seam puts down, island and look, in no order (the previews and the tests). */
    public static Map<Long, String> all(Seam seam, long seed) {
        Built b = built(seam, seed);
        Map<Long, String> out = new HashMap<>(b.island());
        out.putAll(b.look());
        return out;
    }

    public static int[] unpack(long k) {
        return new int[] {kx(k), ky(k), kz(k)};
    }

    static int[] step(int facing) {
        return STEP[facing];
    }
}
