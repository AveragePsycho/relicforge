package com.jams.relicforge.core.plenum;

/**
 * The Plenum's Mains (Nether/End expansion step 1, design nether-end/nether-end-expansion-design.md 3.1): the plant's
 * trunk lines, colossal square pipes with chamfered corners laid across the Nether on a jittered grid. Every grid row
 * (a line along x) and column (a line along z) has its own height and width; a stretch of line between two grid
 * points is an {@link Edge}, there or not by the seed; where edges meet is a Junction, a squat hollow block. Pure
 * numbers from the world's seed, so any chunk can draw its own slice ({@link #slice}) with nothing shared between
 * chunks.
 */
public final class Mains {
    private Mains() {}

    /** Grid spacing (blocks) and how far a line strays from its grid mark. */
    public static final int CELL = 320, JITTER = 96;
    /** The lowest and highest a line's middle runs (the lava sea is at 31, the roof at 123). */
    public static final int LOW = 44, HIGH = 64;
    /** Share of grid stretches that have a Main. */
    public static final double PRESENT = 0.62;
    /** Along a Main: a band every 8, a gauge every 24 (at 12), a hatch every 32 (at 20), a flange and pylon every 48 (at 24). */
    public static final int BAND = 8, GAUGE = 24, GAUGE_AT = 12, HATCH = 32, HATCH_AT = 20, FLANGE = 48, FLANGE_AT = 24;
    /** A junction's walls stand this far past the wider Main's side; its floor and roof this far past the Mains'. */
    public static final int JUNCTION_PAD = 3, JUNCTION_HEADROOM = 2;
    /** Railed stretches of a Main's roof: 64 long, about half of them. */
    public static final int RAIL_RUN = 64;
    public static final double RAILED = 0.55;

    /** What a block of a Main is. */
    public enum Part {
        /** The hollow inside (and openings), cleared to air. */
        AIR,
        /** Mainsteel plate, the shell. */
        PLATE,
        /** A brass band round the shell. */
        BAND,
        /** The lit heat seam: the middle of the shell's floor, glowing above and below; a junction's floor cross. */
        SEAM,
        /** A hatch in the roof, into the inside. */
        HATCH,
        /** A gauge set in the shell's side, facing out. */
        GAUGE,
        /** A flange ring of blackstone round a joint. */
        FLANGE,
        /** The top of a pylon: the feature carries it down to the ground or the lava sea's bed. */
        PYLON,
        /** A handrail on the roof's edge; its facing is the way the Main runs (EAST for a row, SOUTH for a column). */
        RAIL,
        /** A ladder up a junction's inside wall to a Main's mouth, facing into the junction. */
        LADDER
    }

    /** Facings for parts that have one (GAUGE, LADDER): the way the part looks out. */
    public enum Facing { NORTH, SOUTH, WEST, EAST, UP }

    /** Where blocks go. */
    public interface Sink {
        void put(int x, int y, int z, Part part, Facing facing);
    }

    /**
     * A grid line: a row runs along x at a fixed z ({@code axis} 0), a column along z at a fixed x ({@code axis} 1).
     *
     * @param at      the fixed coordinate (z for a row, x for a column)
     * @param y       the height of its middle
     * @param half    half its width (it's {@code 2 * half + 1} across)
     * @param chamfer how many blocks its corners are cut
     */
    public record Line(int axis, int index, int at, int y, int half, int chamfer) {}

    /** A stretch of line between grid points (i, j) and the next one along its axis. */
    public record Edge(int axis, int i, int j) {
        /** A number that names it, for saved pressure. */
        public long id() {
            return ((long) axis << 62) ^ ((long) (i & 0x7FFFFFFF) << 31) ^ (j & 0x7FFFFFFFL);
        }

        public static Edge of(long id) {
            int axis = (int) (id >>> 62);
            int i = (int) ((id >>> 31) & 0x7FFFFFFFL), j = (int) (id & 0x7FFFFFFFL);
            // Sign-extend the 31-bit grid indices back.
            return new Edge(axis, (i << 1) >> 1, (j << 1) >> 1);
        }
    }

    // --- the grid ---------------------------------------------------------------------------------------

    /** Row {@code j}: the line along x near z = j * CELL. */
    public static Line row(long seed, int j) {
        return line(seed, 0, j);
    }

    /** Column {@code i}: the line along z near x = i * CELL. */
    public static Line column(long seed, int i) {
        return line(seed, 1, i);
    }

    private static Line line(long seed, int axis, int index) {
        long h = mix(seed ^ 0x4D41494EL, axis * 7919L + 1, index);
        int at = index * CELL + (int) Math.floorMod(h, (long) (2 * JITTER + 1)) - JITTER;
        int y = LOW + (int) Math.floorMod(h >>> 17, (long) (HIGH - LOW + 1));
        int half = 4 + (int) Math.floorMod(h >>> 29, 4L);
        return new Line(axis, index, at, y, half, half >= 5 ? 2 : 1);
    }

    /** Grid point (i, j): where column i crosses row j. */
    public static int pointX(long seed, int i) {
        return column(seed, i).at();
    }

    public static int pointZ(long seed, int j) {
        return row(seed, j).at();
    }

    /** Whether the stretch has a Main. */
    public static boolean present(long seed, Edge e) {
        long h = mix(seed ^ 0x45444745L, e.axis() * 31L + e.i(), e.j());
        return ((h >>> 11) * 0x1.0p-53) < PRESENT;
    }

    /** The line an edge runs on. */
    public static Line lineOf(long seed, Edge e) {
        return e.axis() == 0 ? row(seed, e.j()) : column(seed, e.i());
    }

    /** Whether grid point (i, j) has a junction: any Main reaches it. */
    public static boolean junction(long seed, int i, int j) {
        return present(seed, new Edge(0, i, j)) || present(seed, new Edge(0, i - 1, j))
                || present(seed, new Edge(1, i, j)) || present(seed, new Edge(1, i, j - 1));
    }

    /** A junction's half width (walls at centre ± this). */
    public static int junctionHalf(long seed, int i, int j) {
        return Math.max(row(seed, j).half(), column(seed, i).half()) + JUNCTION_PAD;
    }

    /** A junction's floor and roof heights. */
    public static int[] junctionSpan(long seed, int i, int j) {
        Line r = row(seed, j), c = column(seed, i);
        int lo = Math.min(r.y() - r.half(), c.y() - c.half()) - JUNCTION_HEADROOM;
        int hi = Math.max(r.y() + r.half(), c.y() + c.half()) + JUNCTION_HEADROOM;
        return new int[] {lo, hi};
    }

    // --- the cross-section ------------------------------------------------------------------------------

    /** Whether (u across, v up) from a line's middle is inside its octagon. */
    public static boolean inside(Line l, int u, int v) {
        int h = l.half();
        return Math.abs(u) <= h && Math.abs(v) <= h && Math.abs(u) + Math.abs(v) <= 2 * h - l.chamfer();
    }

    /** Whether (u, v) is the shell: inside, with a side open to the outside. */
    public static boolean shell(Line l, int u, int v) {
        return inside(l, u, v) && (!inside(l, u + 1, v) || !inside(l, u - 1, v) || !inside(l, u, v + 1) || !inside(l, u, v - 1));
    }

    /** Whether (u, v) is the hollow inside. */
    public static boolean bore(Line l, int u, int v) {
        return inside(l, u, v) && !shell(l, u, v);
    }

    /** The part of an edge's stretch at {@code s} along it (blocks from the grid line's start) and (u, v), or null. */
    public static Part part(long seed, Line l, int s, int u, int v) {
        int h = l.half();
        if (bore(l, u, v)) return Part.AIR;
        if (shell(l, u, v)) {
            if (Math.floorMod(s, BAND) == 0) return Part.BAND;
            if (Math.floorMod(s, HATCH) == HATCH_AT && v == h && u == 0) return Part.HATCH;
            if (Math.floorMod(s, GAUGE) == GAUGE_AT && u == h && v == h - l.chamfer()) return Part.GAUGE;
            if (v == -h && Math.abs(u) <= 1) return Part.SEAM;
            return Part.PLATE;
        }
        if (Math.floorMod(s, FLANGE) == FLANGE_AT) {
            // A ring one block proud of the shell, and the pylon's top under it.
            if (expanded(l, u, v)) return Part.FLANGE;
            if (v == -h - 2 && Math.abs(u) <= 1) return Part.PYLON;
        }
        if (v == h + 1 && Math.abs(u) == h - l.chamfer() && railed(seed, l, s)) return Part.RAIL;
        return null;
    }

    private static boolean expanded(Line l, int u, int v) {
        int h = l.half() + 1;
        return Math.abs(u) <= h && Math.abs(v) <= h && Math.abs(u) + Math.abs(v) <= 2 * h - l.chamfer();
    }

    private static boolean railed(long seed, Line l, int s) {
        long h = mix(seed ^ 0x5241494CL, l.axis() * 131L + l.index(), Math.floorDiv(s, RAIL_RUN));
        return ((h >>> 11) * 0x1.0p-53) < RAILED;
    }

    // --- drawing a chunk's slice ------------------------------------------------------------------------

    /**
     * Every block of Main and junction in the 16 by 16 columns of chunk (cx, cz), into {@code sink}. Mains first, then
     * junctions over them, so a junction's walls and openings win.
     */
    public static void slice(long seed, int cx, int cz, Sink sink) {
        int x0 = cx << 4, z0 = cz << 4, x1 = x0 + 15, z1 = z0 + 15;
        // Rows whose Mains could reach these columns: a line strays at most JITTER and is at most 15 wide.
        int reach = JITTER + 16;
        for (int j = Math.floorDiv(z0 - reach, CELL); j <= Math.floorDiv(z1 + reach, CELL) + 1; j++) {
            Line r = row(seed, j);
            if (r.at() + r.half() + 1 < z0 || r.at() - r.half() - 1 > z1) continue;
            for (int i = Math.floorDiv(x0 - reach, CELL) - 1; i <= Math.floorDiv(x1 + reach, CELL) + 1; i++) {
                Edge e = new Edge(0, i, j);
                if (!present(seed, e)) continue;
                int from = pointX(seed, i) + junctionHalf(seed, i, j) + 1, to = pointX(seed, i + 1) - junctionHalf(seed, i + 1, j) - 1;
                for (int x = Math.max(from, x0); x <= Math.min(to, x1); x++) {
                    for (int z = Math.max(z0, r.at() - r.half() - 1); z <= Math.min(z1, r.at() + r.half() + 1); z++) {
                        cross(seed, r, x, x, z, z - r.at(), sink, Facing.SOUTH, Facing.EAST);
                    }
                }
            }
        }
        for (int i = Math.floorDiv(x0 - reach, CELL); i <= Math.floorDiv(x1 + reach, CELL) + 1; i++) {
            Line c = column(seed, i);
            if (c.at() + c.half() + 1 < x0 || c.at() - c.half() - 1 > x1) continue;
            for (int j = Math.floorDiv(z0 - reach, CELL) - 1; j <= Math.floorDiv(z1 + reach, CELL) + 1; j++) {
                Edge e = new Edge(1, i, j);
                if (!present(seed, e)) continue;
                int from = pointZ(seed, j) + junctionHalf(seed, i, j) + 1, to = pointZ(seed, j + 1) - junctionHalf(seed, i, j + 1) - 1;
                for (int z = Math.max(from, z0); z <= Math.min(to, z1); z++) {
                    for (int x = Math.max(x0, c.at() - c.half() - 1); x <= Math.min(x1, c.at() + c.half() + 1); x++) {
                        cross(seed, c, z, x, z, x - c.at(), sink, Facing.EAST, Facing.SOUTH);
                    }
                }
            }
        }
        for (int i = Math.floorDiv(x0 - reach, CELL) - 1; i <= Math.floorDiv(x1 + reach, CELL) + 1; i++) {
            for (int j = Math.floorDiv(z0 - reach, CELL) - 1; j <= Math.floorDiv(z1 + reach, CELL) + 1; j++) {
                if (!junction(seed, i, j)) continue;
                int px = pointX(seed, i), pz = pointZ(seed, j), jh = junctionHalf(seed, i, j);
                if (px + jh < x0 || px - jh > x1 || pz + jh < z0 || pz - jh > z1) continue;
                junctionSlice(seed, i, j, Math.max(x0, px - jh), Math.min(x1, px + jh), Math.max(z0, pz - jh), Math.min(z1, pz + jh), sink);
            }
        }
    }

    /** One column (x, z) across a Main: {@code s} along it, {@code u} across it; the gauge faces the +u side. */
    private static void cross(long seed, Line l, int s, int x, int z, int u, Sink sink, Facing out, Facing along) {
        for (int v = -l.half() - 2; v <= l.half() + 1; v++) {
            Part p = part(seed, l, s, u, v);
            if (p != null) sink.put(x, l.y() + v, z, p, p == Part.GAUGE ? out : p == Part.RAIL ? along : null);
        }
    }

    private static void junctionSlice(long seed, int i, int j, int xa, int xb, int za, int zb, Sink sink) {
        int px = pointX(seed, i), pz = pointZ(seed, j), jh = junctionHalf(seed, i, j);
        int[] span = junctionSpan(seed, i, j);
        int lo = span[0], hi = span[1], mid = (lo + hi) / 2;
        Line r = row(seed, j), c = column(seed, i);
        boolean east = present(seed, new Edge(0, i, j)), west = present(seed, new Edge(0, i - 1, j));
        boolean south = present(seed, new Edge(1, i, j)), north = present(seed, new Edge(1, i, j - 1));
        for (int x = xa; x <= xb; x++) {
            for (int z = za; z <= zb; z++) {
                int dx = x - px, dz = z - pz;
                boolean wallX = Math.abs(dx) == jh, wallZ = Math.abs(dz) == jh;
                for (int y = lo; y <= hi; y++) {
                    boolean floor = y == lo, roof = y == hi;
                    boolean wall = wallX || wallZ || floor || roof;
                    if (!wall) {
                        sink.put(x, y, z, Part.AIR, null);
                        continue;
                    }
                    // A Main's mouth: its hollow carried through the wall it meets.
                    if (wallX && !wallZ && (dx > 0 ? east : west) && bore(r, dz, y - r.y())) {
                        sink.put(x, y, z, Part.AIR, null);
                        continue;
                    }
                    if (wallZ && !wallX && (dz > 0 ? south : north) && bore(c, dx, y - c.y())) {
                        sink.put(x, y, z, Part.AIR, null);
                        continue;
                    }
                    int edges = (wallX ? 1 : 0) + (wallZ ? 1 : 0) + (floor || roof ? 1 : 0);
                    Part p = edges >= 2 ? Part.BAND : Part.PLATE;
                    Facing f = null;
                    if (roof && dx == 0 && dz == 0) p = Part.HATCH;
                    else if (floor && !wallX && !wallZ && (Math.abs(dx) <= 1 || Math.abs(dz) <= 1)) p = Part.SEAM;
                    else if (y == mid && !floor && !roof && edges == 1) {
                        if (wallX && dz == 0 && !(dx > 0 ? east : west)) { p = Part.GAUGE; f = dx > 0 ? Facing.EAST : Facing.WEST; }
                        if (wallZ && dx == 0 && !(dz > 0 ? south : north)) { p = Part.GAUGE; f = dz > 0 ? Facing.SOUTH : Facing.NORTH; }
                    }
                    sink.put(x, y, z, p, f);
                }
                // Ladders up the inside wall, under each mouth, from the floor to its hollow's floor.
                ladder(sink, x, z, lo, dx, dz, jh, east, west, south, north, r, c);
            }
        }
    }

    private static void ladder(Sink sink, int x, int z, int lo, int dx, int dz, int jh, boolean east, boolean west,
                               boolean south, boolean north, Line r, Line c) {
        // The cell just inside the wall, beside the mouth's middle (one over, so it doesn't block the way in).
        if (Math.abs(dx) == jh - 1 && dz == 2 && (dx > 0 ? east : west)) climb(sink, x, z, lo, r.y() - r.half(), dx > 0 ? Facing.WEST : Facing.EAST);
        if (Math.abs(dz) == jh - 1 && dx == 2 && (dz > 0 ? south : north)) climb(sink, x, z, lo, c.y() - c.half(), dz > 0 ? Facing.NORTH : Facing.SOUTH);
    }

    private static void climb(Sink sink, int x, int z, int lo, int top, Facing f) {
        for (int y = lo + 1; y <= top; y++) sink.put(x, y, z, Part.LADDER, f);
    }

    // --- finding a Main -----------------------------------------------------------------------------------

    /**
     * The edge whose Main has (x, y, z) in its shell or hollow (not a junction), or null: what a Plenum Tap's hatch is
     * set in.
     */
    public static Edge edgeAt(long seed, int x, int y, int z) {
        int jr = Math.round(z / (float) CELL);
        for (int j = jr - 1; j <= jr + 1; j++) {
            Line r = row(seed, j);
            if (!inside(r, z - r.at(), y - r.y())) continue;
            int i = Math.floorDiv(x, CELL);
            for (int k = i - 1; k <= i + 1; k++) {
                Edge e = new Edge(0, k, j);
                if (!present(seed, e)) continue;
                if (x > pointX(seed, k) + junctionHalf(seed, k, j) && x < pointX(seed, k + 1) - junctionHalf(seed, k + 1, j)) return e;
            }
        }
        int ic = Math.round(x / (float) CELL);
        for (int i = ic - 1; i <= ic + 1; i++) {
            Line c = column(seed, i);
            if (!inside(c, x - c.at(), y - c.y())) continue;
            int j0 = Math.floorDiv(z, CELL);
            for (int k = j0 - 2; k <= j0 + 1; k++) {
                Edge e = new Edge(1, i, k);
                if (!present(seed, e)) continue;
                if (z > pointZ(seed, k) + junctionHalf(seed, i, k) && z < pointZ(seed, k + 1) - junctionHalf(seed, i, k + 1)) return e;
            }
        }
        return null;
    }

    /** The middle of the nearest Main's roof within {@code radius} of (x, z), as {x, y, z} (y the first air above), or null. */
    public static int[] nearestRoof(long seed, int x, int z, int radius) {
        int[] best = null;
        long bestD = Long.MAX_VALUE;
        for (int j = Math.floorDiv(z - radius - JITTER, CELL); j <= Math.floorDiv(z + radius + JITTER, CELL) + 1; j++) {
            Line r = row(seed, j);
            if (Math.abs(r.at() - z) > radius) continue;
            for (int i = Math.floorDiv(x - radius - JITTER, CELL) - 1; i <= Math.floorDiv(x + radius + JITTER, CELL) + 1; i++) {
                if (!present(seed, new Edge(0, i, j))) continue;
                int from = pointX(seed, i) + junctionHalf(seed, i, j) + 1, to = pointX(seed, i + 1) - junctionHalf(seed, i + 1, j) - 1;
                int px = Math.max(from, Math.min(to, x));
                long d = (long) (px - x) * (px - x) + (long) (r.at() - z) * (r.at() - z);
                if (d < bestD && d <= (long) radius * radius) { bestD = d; best = new int[] {px, r.y() + r.half() + 1, r.at()}; }
            }
        }
        for (int i = Math.floorDiv(x - radius - JITTER, CELL); i <= Math.floorDiv(x + radius + JITTER, CELL) + 1; i++) {
            Line c = column(seed, i);
            if (Math.abs(c.at() - x) > radius) continue;
            for (int j = Math.floorDiv(z - radius - JITTER, CELL) - 1; j <= Math.floorDiv(z + radius + JITTER, CELL) + 1; j++) {
                if (!present(seed, new Edge(1, i, j))) continue;
                int from = pointZ(seed, j) + junctionHalf(seed, i, j) + 1, to = pointZ(seed, j + 1) - junctionHalf(seed, i, j + 1) - 1;
                int pz = Math.max(from, Math.min(to, z));
                long d = (long) (c.at() - x) * (c.at() - x) + (long) (pz - z) * (pz - z);
                if (d < bestD && d <= (long) radius * radius) { bestD = d; best = new int[] {c.at(), c.y() + c.half() + 1, pz}; }
            }
        }
        return best;
    }

    /** Every edge whose Main passes within {@code radius} of (x, z), level ground distance: the Mains near a player. */
    public static java.util.List<Edge> edgesNear(long seed, int x, int z, int radius) {
        java.util.List<Edge> out = new java.util.ArrayList<>();
        for (int j = Math.floorDiv(z - radius - JITTER, CELL); j <= Math.floorDiv(z + radius + JITTER, CELL) + 1; j++) {
            Line r = row(seed, j);
            if (Math.abs(r.at() - z) > radius) continue;
            for (int i = Math.floorDiv(x - radius - JITTER, CELL) - 1; i <= Math.floorDiv(x + radius + JITTER, CELL) + 1; i++) {
                Edge e = new Edge(0, i, j);
                if (!present(seed, e)) continue;
                if (pointX(seed, i) - radius <= x && x <= pointX(seed, i + 1) + radius) out.add(e);
            }
        }
        for (int i = Math.floorDiv(x - radius - JITTER, CELL); i <= Math.floorDiv(x + radius + JITTER, CELL) + 1; i++) {
            Line c = column(seed, i);
            if (Math.abs(c.at() - x) > radius) continue;
            for (int j = Math.floorDiv(z - radius - JITTER, CELL) - 1; j <= Math.floorDiv(z + radius + JITTER, CELL) + 1; j++) {
                Edge e = new Edge(1, i, j);
                if (!present(seed, e)) continue;
                if (pointZ(seed, j) - radius <= z && z <= pointZ(seed, j + 1) + radius) out.add(e);
            }
        }
        return out;
    }

    /** Each gauge on an edge's Main, as {x, y, z} triples: the blocks the pressure readout turns. */
    public static java.util.List<int[]> gauges(long seed, Edge e) {
        java.util.List<int[]> out = new java.util.ArrayList<>();
        Line l = lineOf(seed, e);
        boolean row = e.axis() == 0;
        int from = row ? pointX(seed, e.i()) + junctionHalf(seed, e.i(), e.j()) + 1 : pointZ(seed, e.j()) + junctionHalf(seed, e.i(), e.j()) + 1;
        int to = row ? pointX(seed, e.i() + 1) - junctionHalf(seed, e.i() + 1, e.j()) - 1 : pointZ(seed, e.j() + 1) - junctionHalf(seed, e.i(), e.j() + 1) - 1;
        int first = from + Math.floorMod(GAUGE_AT - from, GAUGE);
        for (int s = first; s <= to; s += GAUGE) {
            if (Math.floorMod(s, BAND) == 0) continue;
            int y = l.y() + l.half() - l.chamfer();
            out.add(row ? new int[] {s, y, l.at() + l.half()} : new int[] {l.at() + l.half(), y, s});
        }
        return out;
    }

    public static long mix(long seed, long a, long b) {
        long h = seed ^ (a * 0x9E3779B97F4A7C15L) ^ (b * 0xC2B2AE3D27D4EB4FL);
        h = (h ^ (h >>> 33)) * 0xFF51AFD7ED558CCDL;
        h = (h ^ (h >>> 33)) * 0xC4CEB9FE1A85EC53L;
        return h ^ (h >>> 33);
    }
}
