package com.jams.relicforge.dome;

/**
 * The dome wall's stair pillars (rf334): now and then, a few kilometres apart, the wall is broken by a square tower
 * standing half out of it onto the apron. A doorway at its foot opens onto a square stairwell that winds up round an
 * open well to just under the build limit, a flight of fourteen steps to a side and a lit landing at every corner.
 * On the landings at the back, the ones inside the wall, doorways open onto nothing: step through and you are in the
 * Backrooms.
 *
 * <p>rf335: the stair goes down as well, {@link #DEPTH} flights under the apron, and at the bottom of about one pillar
 * in three a doorway opens onto the Boiler Rooms; the rest end at a sealed vent.
 *
 * <p>Laid out in the wall's own coordinates: {@code a} along the wall from the pillar's start (0..{@link #WIDE}-1), and
 * {@code b} from its front face on the apron (0) back into the wall ({@link #WIDE}-1). Pure, so the worldgen builds it
 * and the sky paints it from the same numbers.
 */
public final class Pillar {
    private Pillar() {}

    /** Footprint (square), how far it stands out of the wall, shell thickness, and the flight length. */
    public static final int WIDE = 24, OUT = 12, SHELL = 2, FLIGHT = 14;
    /** One chance of a pillar per this many blocks along the wall. */
    public static final int EVERY = 2048;
    public static final float CHANCE = 0.35f;
    /** Landings under the apron, and the share of pillars with the Boiler Rooms at the bottom. */
    public static final int DEPTH = 6;
    public static final float BOILER = 0.35f;
    /** Rows between landings; landing {@code n} has its floor block at row {@code -1 + n * FLIGHT}. */
    static final int RING = 3, INNER = WIDE - 2 * SHELL;

    public enum Kind { NONE, SHELL, LAMP, WINDOW, DOOR_GAP, PASSAGE, BOILER_DOOR, SEALED, ROOF, FLOOR, LANDING, STEP, RAIL, AIR }

    /** What is at one block of a pillar; {@code dir} is the way a step climbs: 0 +a, 1 +b, 2 -a, 3 -b. */
    public record Piece(Kind kind, int dir) {
        static final Piece NONE = new Piece(Kind.NONE, 0), AIR = new Piece(Kind.AIR, 0), SHELL_P = new Piece(Kind.SHELL, 0);
    }

    /** The start (in {@code u}) of the pillar in this slot of the wall, or {@link Integer#MIN_VALUE} if it has none. */
    public static int start(int slot) {
        if (hash(slot, 0) >= CHANCE) return Integer.MIN_VALUE;
        // somewhere in the slot's middle, on the pilaster rhythm
        return slot * EVERY + 256 + 32 * (int) (hash(slot, 1) * ((EVERY - 512) / 32));
    }

    /** The start of the pillar covering {@code u} along a wall of this radius, or {@link Integer#MIN_VALUE}. */
    public static int covering(int u, int radius) {
        int slot = Math.floorDiv(u, EVERY);
        int s = start(slot, radius);
        return s != Integer.MIN_VALUE && u >= s && u < s + WIDE ? s : Integer.MIN_VALUE;
    }

    /** {@link #start(int)}, but none across the seam where {@code u} wraps round the circle. */
    public static int start(int slot, int radius) {
        int s = start(slot);
        long half = (long) Math.floor(Math.PI * radius);
        return s == Integer.MIN_VALUE || s < -half + 2 || s + WIDE > half - 2 ? Integer.MIN_VALUE : s;
    }

    /** Whether the pillar starting at {@code start} has the Boiler Rooms at the bottom of its stair. */
    public static boolean boiler(int start) {
        return hash(start, 2) < BOILER;
    }

    /** Landings under the apron that fit above the world's floor ({@code below}: rows from the apron down to it). */
    public static int depth(int below) {
        return Math.max(0, Math.min(DEPTH, (below - 4) / FLIGHT));
    }

    /** Landings up to (not touching) the roof, on a wall {@code top} rows tall. */
    static int landings(int top) {
        return (top - 6) / FLIGHT;
    }

    /** The piece at {@code a}, {@code b} and row {@code v} of a pillar with no stair down. */
    public static Piece at(int a, int b, int v, int top) {
        return at(a, b, v, top, 0, false);
    }

    /**
     * The piece at {@code a}, {@code b} and row {@code v} (0 = where you stand on the apron) of a pillar {@code top} rows
     * tall whose stair goes {@code depth} landings down, with the Boiler Rooms at the bottom when {@code boiler}.
     */
    public static Piece at(int a, int b, int v, int top, int depth, boolean boiler) {
        if (a < 0 || b < 0 || a >= WIDE || b >= WIDE) return Piece.NONE;
        if (v >= top - 1) return new Piece(Kind.ROOF, 0);
        boolean shell = a < SHELL || a >= WIDE - SHELL || b < SHELL || b >= WIDE - SHELL;
        int n = landings(top), bottom = -1 - depth * FLIGHT;
        if (shell) return shellAt(a, b, v, n, depth, boiler);
        if (v < bottom) return Piece.SHELL_P;          // foundations
        if (v == bottom) return new Piece(Kind.FLOOR, 0); // the well's floor
        int i = a - SHELL, j = b - SHELL, far = INNER - 1;
        boolean ring = i < RING || j < RING || i > far - RING || j > far - RING;
        if (!ring) return Piece.AIR;
        int corner = corner(i, j);
        boolean inner = i == RING - 1 || j == RING - 1 || i == far - RING + 1 || j == far - RING + 1;
        if (corner >= 0) {
            for (int l = -depth; l <= n; l++) {
                if (Math.floorMod(l, 4) == corner && v == -1 + l * FLIGHT) return new Piece(Kind.LANDING, 0);
            }
            return Piece.AIR;
        }
        // a flight: which side, how far along it, which way it climbs
        int side, t;
        if (j < RING) { side = 0; t = i - RING; }
        else if (i > far - RING) { side = 1; t = j - RING; }
        else if (j > far - RING) { side = 2; t = far - RING - i; }
        else { side = 3; t = far - RING - j; }
        for (int l = -depth; l < n; l++) {
            if (Math.floorMod(l, 4) != side) continue;
            int step = -1 + l * FLIGHT + t + 1;
            if (v == step) return new Piece(Kind.STEP, side);
            if (inner && v == step + 1) return new Piece(Kind.RAIL, 0);
        }
        return Piece.AIR;
    }

    /** 0..3 for the corner squares of the ring (front-left, front-right, back-right, back-left), else -1. */
    static int corner(int i, int j) {
        int far = INNER - 1;
        boolean lo = i < RING, hi = i > far - RING, front = j < RING, back = j > far - RING;
        if (lo && front) return 0;
        if (hi && front) return 1;
        if (hi && back) return 2;
        if (lo && back) return 3;
        return -1;
    }

    private static Piece shellAt(int a, int b, int v, int n, int depth, boolean boiler) {
        // the way in, from the apron onto the ground landing
        if (b < SHELL && a >= SHELL && a < SHELL + RING && v >= 0 && v < 3) return new Piece(Kind.DOOR_GAP, 0);
        boolean innerLayer = a == SHELL - 1 || a == WIDE - SHELL || b == SHELL - 1 || b == WIDE - SHELL;
        for (int l = -depth; l <= n; l++) {
            int c = Math.floorMod(l, 4), floor = -1 + l * FLIGHT;
            // the doorways at the back landings, into the wall and out of the world
            if ((c == 2 || c == 3) && l >= 2 && b >= WIDE - SHELL && v > floor && v <= floor + 3) {
                int lo = c == 2 ? WIDE - SHELL - RING : SHELL, hi = lo + RING - 1;
                if (a >= lo && a < hi) return new Piece(Kind.PASSAGE, 0);
            }
            // at the very bottom, through the side wall beside the last landing: the Boiler Rooms, or a sealed vent
            if (l == -depth && depth > 0 && v > floor && v <= floor + 3) {
                boolean left = c == 0 || c == 3;
                boolean side = left ? a < SHELL : a >= WIDE - SHELL;
                int lo = c == 0 || c == 1 ? SHELL : WIDE - SHELL - RING;
                if (side && b >= lo && b < lo + RING - 1) return new Piece(boiler ? Kind.BOILER_DOOR : Kind.SEALED, 0);
            }
            // a lamp over every landing, on the shell beside it
            if (innerLayer && v == floor + 4 && lampBeside(a, b, c)) return new Piece(Kind.LAMP, 0);
            // slit windows onto the apron at the front landings
            if (b == 0 && (c == 0 || c == 1) && v > floor + 1 && v <= floor + 3) {
                int mid = c == 0 ? SHELL + 1 : WIDE - SHELL - 2;
                if (a == mid && l > 0) return new Piece(Kind.WINDOW, 0);
            }
        }
        return Piece.SHELL_P;
    }

    private static boolean lampBeside(int a, int b, int c) {
        int ca = c == 0 || c == 3 ? SHELL + 1 : WIDE - SHELL - 2, cb = c == 0 || c == 1 ? SHELL + 1 : WIDE - SHELL - 2;
        boolean nearA = c == 0 || c == 3 ? a == SHELL - 1 : a == WIDE - SHELL;
        boolean nearB = c == 0 || c == 1 ? b == SHELL - 1 : b == WIDE - SHELL;
        return (nearA && b == cb) || (nearB && a == ca);
    }

    static float hash(int x, int seed) {
        long h = (x * 374761393L + seed * 668265263L + 41 * 2147483647L) & 0xFFFFFFFFL;
        h = ((h ^ (h >> 13)) * 1274126177L) & 0xFFFFFFFFL;
        return ((h ^ (h >> 16)) & 0xFFFF) / 65535f;
    }
}
