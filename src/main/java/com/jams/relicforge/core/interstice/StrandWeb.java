package com.jams.relicforge.core.interstice;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The Interstice's web of Strands (Nether/End expansion 4.1), laid out from the world seed alone so every chunk draws
 * only its own slice of it and the client can draw the far web without asking the server for anything but the seed.
 *
 * <p>The End is cut into {@link #CELL}-block cells, each with one node (an anchor knot) jittered inside it. Neighbouring
 * nodes are joined east and south, and now and then across a cell's diagonal (one diagonal per square, so no two cross):
 * each join is one Strand, about a cell long, with one Seam along it ({@link SeamPlan}). The middle node is the Knot,
 * the main island (YUNG's Better End Island and the Dragon's), and every one of its eight Strands is there, so the web
 * rises from its edge. Nothing is drawn within {@link #CLEAR} blocks of 0, 0.
 *
 * <p>Rooms run in lanes: a Strand going on straight through a knot keeps the room of the one before it (nearer the
 * Knot) more often than not, so you can follow one room's Strand a long way. The Annex's runs from the Knot for
 * {@link #ANNEX_RUN} Strands and nowhere else: the Blight has one road (4.5, plated in step 6).
 *
 * <p>A Strand is a square bundle {@code width} across (3 to 5), stepped along its long horizontal axis: at each block
 * along it the bundle's middle is where the straight line between its knots puts it, sagging a little in the middle.
 * Every few blocks a binding wraps it, one block proud all round. Its fibre's twist steps every {@link #TWIST_STEP}
 * blocks (the {@code twist} blockstate, 0 to 3), the way its lay turns.
 */
public final class StrandWeb {
    public static final int CELL = 1536;
    /** Nothing within this many blocks of 0, 0: the main island and its gateways belong to YUNG's and the Dragon. */
    public static final int CLEAR = 250;
    /** Knots float this high (the End's islands are mostly 50 to 80, Nullscape's taller). */
    public static final int MIN_Y = 64, MAX_Y = 144, KNOT_Y = 72;
    /** How far a node moves off its cell's corner, as a share of a cell. */
    static final double JITTER = 0.3;
    static final double JOIN = 0.78, DIAGONAL = 0.4, KEEP_ROOM = 0.7;
    /** The Annex's road: this many Strands straight out from the Knot. */
    public static final int ANNEX_RUN = 6;
    public static final int TWIST_STEP = 2;
    private static final long SALT = Seeds.ofString("relicforge:interstice");

    /** Cell codes ({@link CellSink}): bits 0 kind, 1-4 room, 5-6 twist, 7 axis (1: runs along z). */
    public static final int FIBRE = 0, BINDING = 1;

    private final long seed;

    private StrandWeb(long seed) {
        this.seed = seed;
    }

    /** The web of a world. */
    public static StrandWeb of(long worldSeed) {
        return new StrandWeb(Seeds.combine(worldSeed, SALT));
    }

    /** The web from {@link #webSeed()} (what the client is sent: not the world seed itself). */
    public static StrandWeb ofWebSeed(long webSeed) {
        return new StrandWeb(webSeed);
    }

    public long webSeed() {
        return seed;
    }

    public static int code(int kind, Room room, int twist, boolean alongZ) {
        return kind | room.ordinal() << 1 | (twist & 3) << 5 | (alongZ ? 1 << 7 : 0);
    }

    public static int kind(int code) {
        return code & 1;
    }

    public static Room room(int code) {
        return Room.values()[(code >> 1) & 15];
    }

    public static int twist(int code) {
        return (code >> 5) & 3;
    }

    public static boolean alongZ(int code) {
        return (code & 1 << 7) != 0;
    }

    /** Where a Strand's blocks go: one call per block. */
    public interface CellSink {
        void cell(int x, int y, int z, int code);
    }

    // ---- nodes -------------------------------------------------------------------------------------------------------

    public record Node(int i, int j, int x, int y, int z) {
        public boolean knot() {
            return i == 0 && j == 0;
        }
    }

    public Node node(int i, int j) {
        if (i == 0 && j == 0) return new Node(0, 0, 0, KNOT_Y, 0);
        SeededRandom r = new SeededRandom(Seeds.combine(Seeds.combine(seed, 0x4E4F4445L), Seeds.combine(i, j)));
        int x = (int) Math.round((i + r.nextDouble(-JITTER, JITTER)) * CELL);
        int z = (int) Math.round((j + r.nextDouble(-JITTER, JITTER)) * CELL);
        return new Node(i, j, x, r.nextInt(MIN_Y, MAX_Y + 1), z);
    }

    // ---- strands -----------------------------------------------------------------------------------------------------

    /** Which way a Strand runs from its owning cell (i, j): east, south, down the square's \ diagonal, or its / one. */
    public enum Way { EAST, SOUTH, BACK, FORE }

    /**
     * One Strand, from knot {@code a} to knot {@code b}. Owned by cell (i, j): EAST joins (i, j) to (i+1, j), SOUTH (i, j)
     * to (i, j+1), BACK (i, j) to (i+1, j+1), FORE (i+1, j) to (i, j+1).
     */
    public final class Strand {
        public final int i, j;
        public final Way way;
        public final long id;
        public final Node a, b;
        public final Room room;
        /** Across the bundle (3 to 5), its sag at the middle, blocks between bindings. */
        public final int width, sag, bindEvery;
        /** The lay: which way the twist turns. */
        public final boolean leftLay;
        /** Where its Seam sits (0 to 1 from the low-u knot, as {@link #point}), and on which side of it (+1 or -1). */
        public final double seamAt;
        public final int seamSide;
        public final boolean alongZ;
        final double u0, u1, v0, v1, y0, y1;

        Strand(int i, int j, Way way, Node a, Node b, Room room) {
            this.i = i;
            this.j = j;
            this.way = way;
            this.a = a;
            this.b = b;
            this.room = room;
            this.id = strandId(i, j, way);
            SeededRandom r = new SeededRandom(Seeds.combine(seed, id));
            width = 3 + r.nextInt(3);
            sag = r.nextInt(4, 19);
            bindEvery = r.nextInt(6, 10);
            leftLay = r.chance(0.5);
            seamAt = r.nextDouble(0.38, 0.62);
            seamSide = r.chance(0.5) ? 1 : -1;
            alongZ = Math.abs(b.z - a.z) > Math.abs(b.x - a.x);
            // Always walk the long axis upwards.
            boolean flip = alongZ ? b.z < a.z : b.x < a.x;
            Node p = flip ? b : a, q = flip ? a : b;
            u0 = alongZ ? p.z : p.x;
            u1 = alongZ ? q.z : q.x;
            v0 = alongZ ? p.x : p.z;
            v1 = alongZ ? q.x : q.z;
            y0 = p.y;
            y1 = q.y;
        }

        /** Below the middle's lowest block: half the bundle, rounded down; the rest is above. */
        public int lo() {
            return (width - 1) / 2;
        }

        public int hi() {
            return width - 1 - lo();
        }

        public double length() {
            return Math.sqrt(sq(b.x - a.x) + sq(b.y - a.y) + sq(b.z - a.z));
        }

        /** From 0 at the low-u knot to 1 at the other, at long-axis coordinate {@code u}. */
        public double along(double u) {
            return (u - u0) / (u1 - u0);
        }

        /** The long-axis coordinate at {@code s} (0 to 1, from the low-u knot): {@link #along}'s inverse. */
        public double u(double s) {
            return u0 + (u1 - u0) * s;
        }

        /** The bundle's middle at {@code s} (0 to 1, from the low-u knot), as {x, y, z}. */
        public double[] point(double s) {
            double u = u0 + (u1 - u0) * s, v = v0 + (v1 - v0) * s;
            double y = y0 + (y1 - y0) * s - sag * 4 * s * (1 - s);
            return alongZ ? new double[] {v, y, u} : new double[] {u, y, v};
        }

        /** The bundle's lowest corner block (minor axis, y) at whole long-axis block {@code u}: {v, y}. */
        public int[] corner(int u) {
            double s = along(u);
            double v = v0 + (v1 - v0) * s;
            double y = y0 + (y1 - y0) * s - sag * 4 * s * (1 - s);
            return new int[] {(int) Math.floor(v + 0.5) - lo(), (int) Math.floor(y + 0.5) - lo()};
        }

        public boolean binding(int u) {
            int k = Math.floorMod(u, bindEvery);
            return k == 0 || width == 5 && k == 1;
        }

        public int twist(int u) {
            int t = Math.floorDiv(u, TWIST_STEP);
            return Math.floorMod(leftLay ? -t : t, 4);
        }

        /** World x of the low-u end, the high-u end (inclusive): the blocks of this Strand's long axis. */
        public int uFrom() {
            return (int) Math.ceil(u0);
        }

        public int uTo() {
            return (int) Math.floor(u1);
        }

        /** Its bounds, {x0, y0, z0, x1, y1, z1}, inflated by {@code by}. */
        public int[] box(int by) {
            int r = width + 2 + by;
            return new int[] {Math.min(a.x, b.x) - r, Math.min(a.y, b.y) - sag - r, Math.min(a.z, b.z) - r,
                    Math.max(a.x, b.x) + r, Math.max(a.y, b.y) + r, Math.max(a.z, b.z) + r};
        }

        /**
         * Every block of this Strand inside the columns x0..x1, z0..z1 (inclusive), bindings included. Blocks within
         * {@link #CLEAR} of 0, 0 and inside its knots' balls are left out (the knot draws itself).
         */
        public void draw(int x0, int z0, int x1, int z1, CellSink sink) {
            int ua = Math.max(uFrom(), alongZ ? z0 : x0), ub = Math.min(uTo(), alongZ ? z1 : x1);
            int va = alongZ ? x0 : z0, vb = alongZ ? x1 : z1;
            for (int u = ua; u <= ub; u++) {
                int[] c = corner(u);
                boolean bind = binding(u);
                int grow = bind ? 1 : 0;
                int kind = bind ? BINDING : FIBRE;
                int code = code(kind, room, twist(u), alongZ);
                for (int v = Math.max(va, c[0] - grow); v <= Math.min(vb, c[0] + width - 1 + grow); v++) {
                    for (int y = c[1] - grow; y <= c[1] + width - 1 + grow; y++) {
                        int x = alongZ ? v : u, z = alongZ ? u : v;
                        if (cleared(x, z) || inKnot(a, x, y, z) || inKnot(b, x, y, z)) continue;
                        sink.cell(x, y, z, code);
                    }
                }
            }
        }

        /** Whether block (x, y, z) is part of this Strand's bundle (not its bindings' rims). */
        public boolean holds(int x, int y, int z) {
            int u = alongZ ? z : x, v = alongZ ? x : z;
            if (u < uFrom() || u > uTo()) return false;
            int[] c = corner(u);
            int g = binding(u) ? 1 : 0;
            return v >= c[0] - g && v <= c[0] + width - 1 + g && y >= c[1] - g && y <= c[1] + width - 1 + g;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Strand s && s.id == id;
        }

        @Override
        public int hashCode() {
            return Long.hashCode(id);
        }
    }

    static long strandId(int i, int j, Way way) {
        return Seeds.combine(Seeds.combine(i, j), way.ordinal() + 1);
    }

    private static double sq(double d) {
        return d * d;
    }

    public static boolean cleared(int x, int z) {
        return (long) x * x + (long) z * z < (long) CLEAR * CLEAR;
    }

    /** The Strand of cell (i, j) running {@code way}, or null where there's none. */
    public Strand strand(int i, int j, Way way) {
        long id = strandId(i, j, way);
        Object hit = cache.get(id);
        if (hit != null) return hit == NONE ? null : (Strand) hit;
        Strand s = build(i, j, way);
        if (cache.size() > 8192) cache.clear();
        cache.put(id, s == null ? NONE : s);
        return s;
    }

    private static final Object NONE = new Object();
    private final java.util.concurrent.ConcurrentHashMap<Long, Object> cache = new java.util.concurrent.ConcurrentHashMap<>();

    private Strand build(int i, int j, Way way) {
        if (!present(i, j, way)) return null;
        Node a, b;
        switch (way) {
            case EAST -> { a = node(i, j); b = node(i + 1, j); }
            case SOUTH -> { a = node(i, j); b = node(i, j + 1); }
            case BACK -> { a = node(i, j); b = node(i + 1, j + 1); }
            default -> { a = node(i + 1, j); b = node(i, j + 1); }
        }
        return new Strand(i, j, way, a, b, roomOf(i, j, way));
    }

    /** Whether the Strand is there. Every one of the Knot's eight is. */
    boolean present(int i, int j, Way way) {
        if (atKnot(i, j, way)) return true;
        SeededRandom r = new SeededRandom(Seeds.combine(Seeds.combine(seed, 0x4A4F494EL), Seeds.combine(i, j)));
        double east = r.nextDouble(), south = r.nextDouble(), diag = r.nextDouble();
        boolean back = r.chance(0.5);
        return switch (way) {
            case EAST -> east < JOIN;
            case SOUTH -> south < JOIN;
            case BACK -> diag < DIAGONAL && back;
            case FORE -> diag < DIAGONAL && !back;
        };
    }

    /** One of the eight that start at the Knot. */
    static boolean atKnot(int i, int j, Way way) {
        return switch (way) {
            case EAST -> j == 0 && (i == 0 || i == -1);
            case SOUTH -> i == 0 && (j == 0 || j == -1);
            case BACK -> i == j && (i == 0 || i == -1);
            case FORE -> i == -1 && j == 0 || i == 0 && j == -1;
        };
    }

    /** The eight Knot Strands' rooms: the Annex and the overworld always among them, then six more, all shuffled. */
    private volatile Room[] knotRooms;

    private Room[] knotRooms() {
        Room[] k = knotRooms;
        if (k == null) knotRooms = k = dealKnotRooms();
        return k;
    }

    private Room[] dealKnotRooms() {
        SeededRandom r = new SeededRandom(Seeds.combine(seed, 0x4B4E4F54L));
        List<Room> rest = new ArrayList<>(List.of(Room.values()));
        rest.remove(Room.ANNEX);
        rest.remove(Room.OVERWORLD);
        shuffle(rest, r);
        List<Room> eight = new ArrayList<>(List.of(Room.ANNEX, Room.OVERWORLD));
        eight.addAll(rest.subList(0, 6));
        shuffle(eight, r);
        return eight.toArray(new Room[0]);
    }

    private static <T> void shuffle(List<T> list, SeededRandom r) {
        for (int k = list.size() - 1; k > 0; k--) Collections.swap(list, k, r.nextInt(k + 1));
    }

    private static int knotIndex(int i, int j, Way way) {
        return switch (way) {
            case EAST -> i == 0 ? 0 : 1;
            case SOUTH -> j == 0 ? 2 : 3;
            case BACK -> i == 0 ? 4 : 5;
            case FORE -> i == -1 ? 6 : 7;
        };
    }

    /**
     * The room of a Strand: the Knot's are dealt out; others keep the room of the Strand before them in their lane
     * (one nearer the Knot, running the same way) {@link #KEEP_ROOM} of the time, else take their own. The Annex's lane
     * never breaks for its first {@link #ANNEX_RUN} and ends there; no other Strand is the Annex's.
     */
    Room roomOf(int i, int j, Way way) {
        // The Annex's road first: unbroken (as far as its Strands are there) for its first ANNEX_RUN.
        int ci = i, cj = j;
        for (int steps = 0; steps < ANNEX_RUN; steps++) {
            if (atKnot(ci, cj, way)) {
                if (knotRooms()[knotIndex(ci, cj, way)] == Room.ANNEX) return Room.ANNEX;
                break;
            }
            int[] inner = inner(ci, cj, way);
            if (inner == null || !present(inner[0], inner[1], way)) break;
            ci = inner[0];
            cj = inner[1];
        }
        ci = i;
        cj = j;
        for (int steps = 0; steps < 24; steps++) {
            if (atKnot(ci, cj, way)) {
                Room knot = knotRooms()[knotIndex(ci, cj, way)];
                return knot == Room.ANNEX ? own(i, j, way) : knot;
            }
            int[] inner = inner(ci, cj, way);
            SeededRandom r = new SeededRandom(Seeds.combine(Seeds.combine(seed, 0x524F4F4DL), strandId(ci, cj, way)));
            if (inner == null || !present(inner[0], inner[1], way) || !r.chance(KEEP_ROOM)) return own(ci, cj, way);
            ci = inner[0];
            cj = inner[1];
        }
        return own(ci, cj, way);
    }

    /** A Strand's own room, anything but the Annex. */
    private Room own(int i, int j, Way way) {
        SeededRandom r = new SeededRandom(Seeds.combine(Seeds.combine(seed, 0x4F574EL), strandId(i, j, way)));
        Room[] all = Room.values();
        return all[r.nextInt(all.length - 1)]; // ANNEX is last
    }

    /** The cell owning the Strand one nearer the Knot in the same lane, or null where the lane starts. */
    static int[] inner(int i, int j, Way way) {
        return switch (way) {
            case EAST -> i >= 1 ? new int[] {i - 1, j} : i <= -2 ? new int[] {i + 1, j} : null;
            case SOUTH -> j >= 1 ? new int[] {i, j - 1} : j <= -2 ? new int[] {i, j + 1} : null;
            case BACK -> i >= 1 && j >= 1 ? new int[] {i - 1, j - 1} : i <= -2 && j <= -2 ? new int[] {i + 1, j + 1} : null;
            case FORE -> j >= 1 && i <= -2 ? new int[] {i + 1, j - 1} : j <= -2 && i >= 1 ? new int[] {i - 1, j + 1} : null;
        };
    }

    /** Every Strand that starts or ends at cells within {@code reach} cells of (ci, cj). */
    public List<Strand> strandsAround(int ci, int cj, int reach) {
        List<Strand> out = new ArrayList<>();
        for (int i = ci - reach - 1; i <= ci + reach; i++) {
            for (int j = cj - reach - 1; j <= cj + reach; j++) {
                for (Way w : Way.values()) {
                    Strand s = strand(i, j, w);
                    if (s != null) out.add(s);
                }
            }
        }
        return out;
    }

    public static int cellOf(int block) {
        return Math.floorDiv(block + CELL / 2, CELL);
    }

    /** The Strands whose bounds (inflated by {@code by}) reach the columns x0..x1, z0..z1. */
    public List<Strand> strandsIn(int x0, int z0, int x1, int z1, int by) {
        List<Strand> out = new ArrayList<>();
        int ci0 = cellOf(x0) - 1, ci1 = cellOf(x1) + 1, cj0 = cellOf(z0) - 1, cj1 = cellOf(z1) + 1;
        for (int i = ci0 - 1; i <= ci1; i++) {
            for (int j = cj0 - 1; j <= cj1; j++) {
                for (Way w : Way.values()) {
                    Strand s = strand(i, j, w);
                    if (s == null) continue;
                    int[] b = s.box(by);
                    if (b[3] < x0 || b[0] > x1 || b[5] < z0 || b[2] > z1) continue;
                    out.add(s);
                }
            }
        }
        return out;
    }

    // ---- knots -------------------------------------------------------------------------------------------------------

    /** The Strands tied at node (i, j). */
    public List<Strand> at(int i, int j) {
        List<Strand> out = new ArrayList<>();
        for (Strand s : strandsAround(i, j, 0)) {
            if (s.a.i() == i && s.a.j() == j || s.b.i() == i && s.b.j() == j) out.add(s);
        }
        return out;
    }

    /** How far out a knot's ball reaches from its node: room for its widest Strand and a wrap round it. */
    public static int knotRadius(int widest) {
        return widest / 2 + 3;
    }

    private static boolean inKnot(Node n, int x, int y, int z) {
        if (n.knot()) return false;
        int r = knotRadius(5);
        return Math.abs(x - n.x()) <= r && Math.abs(y - n.y()) <= r && Math.abs(z - n.z()) <= r;
    }

    /**
     * The knot at node (i, j), within the columns x0..x1, z0..z1: a chamfered cube of bindings, each block taking the
     * room of the Strand it faces most, so a knot reads as the place several rooms' Strands are tied together. None at
     * the Knot itself (the main island), nor where no Strand is tied.
     */
    public void drawKnot(int i, int j, int x0, int z0, int x1, int z1, CellSink sink) {
        Node n = node(i, j);
        if (n.knot()) return;
        List<Strand> tied = at(i, j);
        if (tied.isEmpty()) return;
        int r = knotRadius(5);
        if (n.x() + r < x0 || n.x() - r > x1 || n.z() + r < z0 || n.z() - r > z1) return;
        double[][] dirs = new double[tied.size()][];
        for (int k = 0; k < tied.size(); k++) {
            Strand s = tied.get(k);
            Node other = s.a.equals(n) ? s.b : s.a;
            double dx = other.x() - n.x(), dy = other.y() - n.y(), dz = other.z() - n.z(), len = Math.sqrt(dx * dx + dy * dy + dz * dz);
            dirs[k] = new double[] {dx / len, dy / len, dz / len};
        }
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                int x = n.x() + dx, z = n.z() + dz;
                if (x < x0 || x > x1 || z < z0 || z > z1) continue;
                for (int dy = -r; dy <= r; dy++) {
                    int edges = (Math.abs(dx) == r ? 1 : 0) + (Math.abs(dy) == r ? 1 : 0) + (Math.abs(dz) == r ? 1 : 0);
                    if (edges >= 2) continue; // chamfered
                    double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    int best = 0;
                    double bestDot = -2;
                    for (int k = 0; k < dirs.length; k++) {
                        double d = len == 0 ? 0 : (dx * dirs[k][0] + dy * dirs[k][1] + dz * dirs[k][2]) / len;
                        if (d > bestDot) {
                            bestDot = d;
                            best = k;
                        }
                    }
                    boolean z1axis = Math.abs(dirs[best][2]) > Math.abs(dirs[best][0]);
                    // Bands round the knot: every other layer a binding, between them the tied fibre.
                    int kind = Math.floorMod(dy, 2) == 0 || edges == 1 ? BINDING : FIBRE;
                    sink.cell(x, n.y() + dy, z, code(kind, tied.get(best).room, Math.floorMod(dy, 4), z1axis));
                }
            }
        }
    }

    /** Every knot whose ball reaches the columns x0..x1, z0..z1. */
    public void drawKnots(int x0, int z0, int x1, int z1, CellSink sink) {
        int ci0 = cellOf(x0) - 1, ci1 = cellOf(x1) + 1, cj0 = cellOf(z0) - 1, cj1 = cellOf(z1) + 1;
        for (int i = ci0; i <= ci1; i++) for (int j = cj0; j <= cj1; j++) drawKnot(i, j, x0, z0, x1, z1, sink);
    }

    // ---- what's near -------------------------------------------------------------------------------------------------

    /** The Strand whose bundle holds block (x, y, z) or the block under it, or null (for "am I standing on one"). */
    public Strand under(int x, int y, int z) {
        for (Strand s : strandsIn(x, z, x, z, 0)) {
            if (s.holds(x, y, z) || s.holds(x, y - 1, z)) return s;
        }
        return null;
    }

    /** How far from {@code s}'s nearer anchor (a knot or its Seam) block (x, z) is, along it. */
    public static double fromAnchor(Strand s, int x, int z) {
        double sAt = Math.max(0, Math.min(1, s.along(s.alongZ ? z : x)));
        double d = Math.min(Math.min(sAt, 1 - sAt), Math.abs(sAt - s.seamAt));
        return d * s.length();
    }
}
