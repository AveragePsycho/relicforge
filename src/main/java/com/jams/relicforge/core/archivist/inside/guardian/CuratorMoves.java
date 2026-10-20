package com.jams.relicforge.core.archivist.inside.guardian;

import java.util.ArrayList;
import java.util.List;

/**
 * Ring two's guardian, the Curator (blight/archivist-inside-design.md G6A), as pure rules: its moves and their timing,
 * the poses its model is driven by, what a hit on it does, where its weak point (the card drawer in its chest) and its
 * lamp head sit as it rides its ladder, its gaze cone, and which of the shelf maze's walls it can shove when it
 * reshelves the arena. The server's archivist.inside.guardian.Curator plays these; its renderer poses from them.
 *
 * <p>The fight: it glides along a rail at its arena's shelf face (and rides up or down a floor after whoever it hunts),
 * its lamp's gaze silencing any pour it falls on. Between glides it throws a volley of books ({@link #TOSS}) or reshelves
 * the arena ({@link #RESHELVE}: maze doorways near its quarry shelve shut and walls slide open, at most every
 * {@link #RESHELVE_EVERY} ticks); after either it pulls its card drawer open ({@link #DRAWER}), when every hit lands in
 * full. Shut, only a hit on the drawer itself does; anything else is mostly refused.
 */
public final class CuratorMoves {
    private CuratorMoves() {}

    /** Its moves: asleep on its rail, gliding (looking, reaching), a volley of books, reshelving, drawer open, riding a floor. */
    public static final int IDLE = 0, GLIDE = 1, TOSS = 2, RESHELVE = 3, DRAWER = 4, RIDE = 5;

    /** Health for one player, and how much more each other player on ring two adds. */
    public static final double BASE_HEALTH = 1000, PER_PLAYER = 0.5;
    /** Below this share of its health it hurries: shorter glides, a book more a volley. */
    public static final double ENRAGE = 0.5;

    /** A throw: its cycle, the wind-up (the arm drawn back, pose 0 to 0.5), the tick it lets go (pose 0.62). */
    public static final int TOSS_CYCLE = 30, TOSS_WIND = 15, TOSS_RELEASE = 19, TOSS_REST = 10;
    /** Books a volley (one more once it hurries). */
    public static final int TOSS_THROWS = 3;
    /** Reshelving: its length, the tick the shelves move, the shortest time between two. */
    public static final int RESHELVE_T = 50, RESHELVE_ACT = 30, RESHELVE_EVERY = 400;
    /** The drawer: how long it stays open, how fast it springs out, how long it takes to shut. */
    public static final int DRAWER_T = 70, DRAWER_SNAP = 6, DRAWER_SHUT = 10;
    /** Riding its ladder up or down a floor. */
    public static final int RIDE_T = 40;
    /** Gliding between attacks (shorter once it hurries). */
    public static final int GAP = 40, GAP_HURRIED = 24;
    /** Ticks with nobody in its arena before it gives up, heals and goes back to reading. */
    public static final int RESET_AFTER = 600;

    /** A book's hit; its speed; the shove of a shelf sliding shut on someone. */
    public static final float BOOK_HIT = 5, SHOVE_HIT = 6;
    public static final double BOOK_SPEED = 1.15;
    /** Its gaze: the cone's half angle (radians) and reach, how fast it turns (radians a tick), how far its head turns. */
    public static final double CONE_HALF = 0.36, CONE_RANGE = 20, LOOK_RATE = 0.035, LOOK_MAX = 1.02;
    /** A hit off the drawer while it's shut does this share; one on the open drawer this many times. */
    public static final double REFUSED = 0.15, OPEN_DRAWER = 1.5;
    /** How near the drawer (blocks) a hit must land to count as on it. */
    public static final double NEAR_DRAWER = 1.1;
    /** Rail speeds: gliding, gliding while throwing (blocks a tick); its ride up or down its ladder (rail a tick). */
    public static final double GLIDE_SPEED = 0.14, TOSS_GLIDE = 0.04, LADDER_SPEED = 0.035;

    /** Its health with {@code players} on ring two. */
    public static double health(int players) {
        return BASE_HEALTH * (1 + PER_PLAYER * (Math.max(1, players) - 1));
    }

    public static boolean hurried(double healthShare) {
        return healthShare < ENRAGE;
    }

    public static int throwsFor(boolean hurried) {
        return TOSS_THROWS + (hurried ? 1 : 0);
    }

    /** How long move {@code m} lasts. */
    public static int len(int m, boolean hurried) {
        return switch (m) {
            case TOSS -> throwsFor(hurried) * TOSS_CYCLE + TOSS_REST;
            case RESHELVE -> RESHELVE_T;
            case DRAWER -> DRAWER_T;
            case RIDE -> RIDE_T;
            case GLIDE -> hurried ? GAP_HURRIED : GAP;
            default -> 20;
        };
    }

    /** What follows move {@code done}: an attack after a glide (reshelving when it's due and the roll says so), the drawer after an attack. */
    public static int next(int done, int sinceReshelve, double roll) {
        return switch (done) {
            case TOSS, RESHELVE -> DRAWER;
            case GLIDE -> sinceReshelve >= RESHELVE_EVERY && roll < 0.55 ? RESHELVE : TOSS;
            default -> GLIDE;
        };
    }

    /** Whether a book leaves its hand at tick {@code age} of a volley of {@code throwsN}. */
    public static boolean releases(int age, int throwsN) {
        return age >= 0 && age < throwsN * TOSS_CYCLE && age % TOSS_CYCLE == TOSS_RELEASE;
    }

    /** Which throw of its volley {@code age} is in. */
    public static int throwOf(int age) {
        return Math.max(0, age) / TOSS_CYCLE;
    }

    /** The model's toss input (0..1) at {@code age} of a volley: wound back to 0.5 by {@link #TOSS_WIND}, let go at 0.62. */
    public static float tossPose(float age, int throwsN) {
        if (age < 0 || age >= throwsN * TOSS_CYCLE) return 0;
        float c = age % TOSS_CYCLE;
        if (c < TOSS_WIND) return 0.5f * c / TOSS_WIND;
        // from the top of the wind-up to the end of the cycle: 0.5 .. 1, letting go at 0.62 (tick TOSS_RELEASE)
        float k = (c - TOSS_WIND) / (TOSS_CYCLE - TOSS_WIND);
        return 0.5f + 0.5f * k;
    }

    /** The model's reshelve input: the middle arms swing back over its first 20 ticks, shove at the act, and come back. */
    public static float reshelvePose(float age) {
        if (age <= 0 || age >= RESHELVE_T) return 0;
        if (age < 20) return age / 20f;
        if (age < RESHELVE_ACT + 10) return 1;
        return 1 - (age - RESHELVE_ACT - 10) / (RESHELVE_T - RESHELVE_ACT - 10f);
    }

    /** The model's drawer input: springs out, stays, shuts at the end. */
    public static float drawerPose(float age) {
        if (age <= 0 || age >= DRAWER_T) return 0;
        if (age < DRAWER_SNAP) return age / DRAWER_SNAP;
        if (age > DRAWER_T - DRAWER_SHUT) return (DRAWER_T - age) / DRAWER_SHUT;
        return 1;
    }

    /** What a hit of {@code amount} does: the drawer open takes all of it (half again on the drawer), shut only on the drawer. */
    public static double taken(double amount, boolean open, boolean onDrawer) {
        if (open) return amount * (onDrawer ? OPEN_DRAWER : 1);
        return onDrawer ? amount : amount * REFUSED;
    }

    /** The rail target it rides to on its ladder in move {@code m}: high to throw down, low when the drawer opens. */
    public static double railFor(int m) {
        return switch (m) {
            case TOSS -> 0.75;
            case GLIDE, RIDE -> 0.55;
            case RESHELVE -> 0.3;
            default -> 0;
        };
    }

    // ---- where its parts are --------------------------------------------------------------------------------------------

    /**
     * Its model's ladder (client GuardianModels.curator: the foot at z {@link #FOOT_Z}, the top hooked at y {@link #RAIL_Y}
     * z {@link #TOP_Z}), how far its cabinet stands off the ladder and its half depth, and how far its renderer shifts the
     * model back so the cabinet sits over its feet ({@link #MODEL_Z}).
     */
    public static final double RAIL_Y = 8.0, FOOT_Y = 0.25, FOOT_Z = 1.1, TOP_Z = -1.0, STAND = 1.25, CAB_Z = 0.85, CAB_Y = 1.9,
            DRAWER_Y = 0.73, MODEL_Z = -1.5, HOOK_Z = -1.25;

    /** The cabinet's middle, {y, z}, in its own frame (z toward its arena) at {@code rail} up its ladder. */
    public static double[] cabinet(double rail) {
        double ly = RAIL_Y - FOOT_Y, lz = TOP_Z - FOOT_Z, L = Math.sqrt(ly * ly + lz * lz);
        double uy = ly / L, uz = lz / L, ny = -uz, nz = uy;
        double ride = L * (0.26 + 0.52 * clamp01(rail));
        return new double[] {FOOT_Y + uy * ride + ny * STAND, FOOT_Z + uz * ride + nz * STAND + MODEL_Z};
    }

    /** Its card drawer's front, {y, z}, in its own frame. */
    public static double[] drawer(double rail) {
        double[] c = cabinet(rail);
        return new double[] {c[0] + DRAWER_Y, c[1] + CAB_Z + 0.05};
    }

    /** Its lamp head, {y, z}, in its own frame (where its gaze starts). */
    public static double[] lamp(double rail) {
        double[] c = cabinet(rail);
        return new double[] {c[0] + CAB_Y + 1.05, c[1] + 0.5};
    }

    /** How far behind its feet the ladder hooks over the shelves' rail (the shelf face it rides along). */
    public static double hookBack() {
        return -(HOOK_Z + MODEL_Z);
    }

    // ---- geometry ---------------------------------------------------------------------------------------------------

    /** Whether point p lies in the cone from apex a along unit direction d, {@code half} radians wide and {@code range} long. */
    public static boolean inCone(double ax, double ay, double az, double dx, double dy, double dz, double px, double py, double pz, double half, double range) {
        double vx = px - ax, vy = py - ay, vz = pz - az, len = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (len > range) return false;
        if (len < 1e-6) return true;
        double cos = (vx * dx + vy * dy + vz * dz) / len;
        return cos >= Math.cos(half);
    }

    /** The distance from point p to the ray from o along unit direction d (forward only). */
    public static double rayGap(double ox, double oy, double oz, double dx, double dy, double dz, double px, double py, double pz) {
        double vx = px - ox, vy = py - oy, vz = pz - oz, t = Math.max(0, vx * dx + vy * dy + vz * dz);
        double cx = ox + dx * t - px, cy = oy + dy * t - py, cz = oz + dz * t - pz;
        return Math.sqrt(cx * cx + cy * cy + cz * cz);
    }

    /** Turns angle {@code from} toward {@code to} by at most {@code rate} (radians, the short way round). */
    public static double turn(double from, double to, double rate) {
        double d = wrapAngle(to - from);
        return from + Math.max(-rate, Math.min(rate, d));
    }

    public static double wrapAngle(double a) {
        a %= Math.PI * 2;
        if (a > Math.PI) a -= Math.PI * 2;
        if (a < -Math.PI) a += Math.PI * 2;
        return a;
    }

    static double clamp01(double v) {
        return v < 0 ? 0 : v > 1 ? 1 : v;
    }

    // ---- reshelving the maze ----------------------------------------------------------------------------------------

    /** The maze as the reshelving reads it: what a block of one floor is, and where its grid's lines run. */
    public interface Maze {
        int OPEN = 0, SHELF = 1, OTHER = 2;

        /** What block (x, z) of the floor is: open floor, a shelf, or anything else. */
        int at(int x, int z);

        /** Whether a wall line of the maze's grid runs along x = {@code x} (across the band). */
        boolean lineX(int x);

        /** Whether a wall line runs along z = {@code z} (along the band). */
        boolean lineZ(int z);
    }

    /**
     * A wall of the maze between two cells, three blocks from (x0, z0) to (x1, z1) inclusive, standing between two
     * posts: {@code shut} if it would shelve an open doorway shut, else it slides an existing wall open.
     */
    public record Edge(int x0, int z0, int x1, int z1, boolean shut) {
        public double midX() { return (x0 + x1) * 0.5 + 0.5; }
        public double midZ() { return (z0 + z1) * 0.5 + 0.5; }
        /** Whether it runs along z (a wall on an x line). */
        public boolean alongZ() { return x0 == x1; }
    }

    /**
     * The walls within {@code r} of (cx, cz) the reshelving can move: open doorways between two shelf posts whose cells
     * either side are open floor and keep another way out (so shutting it never seals a dead end), and solid walls of
     * three shelves between open cells.
     */
    public static List<Edge> edges(Maze m, int cx, int cz, int r) {
        List<Edge> out = new ArrayList<>();
        for (int x = cx - r; x <= cx + r; x++) {
            for (int z = cz - r; z <= cz + r; z++) {
                // a wall on an x line: from post (x, z) to post (x, z + 4)
                if (m.lineX(x) && m.lineZ(z) && m.lineZ(z + 4) && !m.lineZ(z + 1)) {
                    Edge e = edge(m, x, z + 1, x, z + 3, x - 2, z + 2, x + 2, z + 2, x, z, x, z + 4);
                    if (e != null && near(e, cx, cz, r)) out.add(e);
                }
                // a wall on a z line: from post (x, z) to post (x + 4, z)
                if (m.lineZ(z) && m.lineX(x) && m.lineX(x + 4) && !m.lineX(x + 1)) {
                    Edge e = edge(m, x + 1, z, x + 3, z, x + 2, z - 2, x + 2, z + 2, x, z, x + 4, z);
                    if (e != null && near(e, cx, cz, r)) out.add(e);
                }
            }
        }
        return out;
    }

    private static boolean near(Edge e, int cx, int cz, int r) {
        double dx = e.midX() - (cx + 0.5), dz = e.midZ() - (cz + 0.5);
        return dx * dx + dz * dz <= (double) r * r;
    }

    private static Edge edge(Maze m, int x0, int z0, int x1, int z1, int ax, int az, int bx, int bz, int p0x, int p0z, int p1x, int p1z) {
        if (m.at(p0x, p0z) != Maze.SHELF || m.at(p1x, p1z) != Maze.SHELF) return null;
        if (m.at(ax, az) != Maze.OPEN || m.at(bx, bz) != Maze.OPEN) return null;
        int open = 0, shelf = 0;
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                int g = m.at(x, z);
                if (g == Maze.OPEN) open++;
                else if (g == Maze.SHELF) shelf++;
            }
        }
        if (open == 3) {
            // shutting it must leave both cells another way out
            if (exits(m, ax, az) < 2 || exits(m, bx, bz) < 2) return null;
            return new Edge(x0, z0, x1, z1, true);
        }
        return shelf == 3 ? new Edge(x0, z0, x1, z1, false) : null;
    }

    /** Ways out of the cell whose middle is (x, z): its four walls' middles that are open floor. */
    static int exits(Maze m, int x, int z) {
        int n = 0;
        if (m.at(x - 2, z) == Maze.OPEN) n++;
        if (m.at(x + 2, z) == Maze.OPEN) n++;
        if (m.at(x, z - 2) == Maze.OPEN) n++;
        if (m.at(x, z + 2) == Maze.OPEN) n++;
        return n;
    }
}
