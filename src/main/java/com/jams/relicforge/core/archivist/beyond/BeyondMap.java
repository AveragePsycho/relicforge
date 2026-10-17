package com.jams.relicforge.core.archivist.beyond;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Where everything is in the dark between (the Archivist finale's Act 2, blight/archivist-finale-design.md section 4,
 * Jams F7A): the outside of the dish. Pure and fixed (no world seed), so the server's generator and every client's sky
 * agree without being told.
 *
 * <p>The Premises hangs in the dark as a closed dome centred on 0,0. Its wall's outer face stands {@link #DOME} blocks
 * out, from the bottom of the world to the top ({@link #WALL_TOP}); above that the roof is drawn in the sky. A
 * service <b>gallery</b> runs round the outside of the wall at {@link #GALLERY_Y}: you come out onto it through a
 * crack, at the same place round the circle as the crack you went into ({@link #fromWall}).
 *
 * <p>Out in the dark float the Blight's {@link #ANCHORS} <b>anchors</b>: knots of lattice the threads that steer the
 * Archivist are tied to. Each anchor is moored to the gallery by its thread (walkable), the thread climbs the wall
 * face and over the roof to a blighted limb (drawn in the sky), and the anchors are strung to each other by the
 * <b>web</b> (walkable too). The <b>Font</b>, a well of white light, hangs out past the gallery on a pale thread of the
 * Archivist's own. <b>Debris</b> islands drift everywhere in the band round the dome, some strung on the threads.
 */
public final class BeyondMap {
    private BeyondMap() {}

    /** The dome's outer face, in blocks from 0,0; its wall is this thick; the gallery outside it this wide. */
    public static final int DOME = 1500, WALL = 4, GALLERY_WIDE = 4;
    /** The gallery's floor (you stand at {@code GALLERY_Y + 1}) and the top of the real wall (the roof is sky above). */
    public static final int GALLERY_Y = 96, WALL_TOP = 319;
    /** The band where debris drifts, in blocks from 0,0. */
    public static final int BAND_IN = DOME + 30, BAND_OUT = DOME + 1000;
    /** Below this a falling player is in the dark for good, and goes back to the wall. */
    public static final int FALL_Y = 8;

    /** The Blight's anchors. Two to each of the four arms it takes (design 6.1), and one for the Heart. */
    public static final int ANCHORS = 9, HEART_ANCHOR = 8;
    /** An anchor's radius, and its knots: break them all and it's cut. */
    public static final int ANCHOR_R = 8, KNOTS = 5;
    /** Where the Font is: out from the dome on the +x axis, this far past the wall, this high. */
    public static final int FONT_OUT = 420, FONT_Y = 120, FONT_R = 14, FONT_WELL = 4;

    /** The gallery's outer edge, where threads leave it. */
    public static final int GALLERY_OUT = DOME + WALL + GALLERY_WIDE;

    /** The arm (0 to 3) an anchor's thread steers, or -1 for the Heart's. */
    public static int arm(int anchor) {
        return anchor == HEART_ANCHOR ? -1 : anchor / 2;
    }

    /** The anchors whose threads steer {@code arm}. */
    public static int[] anchorsOf(int arm) {
        return arm < 0 || arm > 3 ? new int[0] : new int[] {arm * 2, arm * 2 + 1};
    }

    /** An anchor's angle round the dome (radians from +x toward +z). */
    public static double angle(int anchor) {
        return 2 * Math.PI * (anchor + 0.5) / ANCHORS;
    }

    /** An anchor's centre: [x, y, z]. */
    public static int[] anchor(int i) {
        double a = angle(i);
        int r = DOME + 240 + 60 * (i % 3);
        int y = 124 + 18 * ((i * 7) % 3);
        return new int[] {(int) Math.round(Math.cos(a) * r), y, (int) Math.round(Math.sin(a) * r)};
    }

    /** The Font's well, its middle at the top of the water line: [x, y, z]. */
    public static int[] font() {
        return new int[] {DOME + FONT_OUT, FONT_Y, 0};
    }

    // ---- the wall and the overworld ------------------------------------------------------------------------------

    /**
     * Where a crack at overworld column ({@code x}, {@code z}) leads: the gallery at the same place round the circle,
     * a block out from the wall. Returns [x, y, z] of the feet.
     */
    public static double[] fromWall(double x, double z) {
        double a = Math.atan2(z, x);
        double r = DOME + WALL + 1.5;
        return new double[] {Math.cos(a) * r, GALLERY_Y + 1, Math.sin(a) * r};
    }

    /**
     * Back through the wall: the overworld point {@code inside} blocks in front of a wall of {@code wallRadius}, at
     * the same place round the circle as ({@code x}, {@code z}) out here. Returns [x, z].
     */
    public static double[] toWall(double x, double z, int wallRadius, int inside) {
        double a = (x == 0 && z == 0) ? 0 : Math.atan2(z, x);
        double r = wallRadius - inside;
        return new double[] {Math.cos(a) * r, Math.sin(a) * r};
    }

    // ---- threads --------------------------------------------------------------------------------------------------

    /** What a thread is. */
    public enum Kind {
        /** From the gallery out to an anchor. */
        MOOR,
        /** From an anchor to the next one round. */
        WEB,
        /** Up the wall's face from the gallery to the roof, where the sky carries it on. */
        RISE,
        /** The Archivist's own: from the gallery to the Font, pale. */
        FONT
    }

    /**
     * A thread, as a sagging line from {@code a} to {@code b} ([x, y, z] each, block centres), {@code sag} blocks
     * down at its middle. {@code anchor} is the anchor whose cutting kills it (-1: none).
     */
    public record Thread(Kind kind, int anchor, double[] a, double[] b, double sag) {
        public double length() {
            double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }

        /** The point {@code t} (0 to 1) along it. */
        public double[] at(double t) {
            double s = 4 * t * (1 - t) * sag;
            return new double[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t - s, a[2] + (b[2] - a[2]) * t};
        }

        /** Its horizontal sideways unit vector (the second strand of a walkable thread lies this way). */
        public double[] side() {
            double dx = b[0] - a[0], dz = b[2] - a[2], l = Math.sqrt(dx * dx + dz * dz);
            if (l < 1e-6) {
                // straight up: across the wall's face
                double ang = Math.atan2(a[2], a[0]);
                return new double[] {-Math.sin(ang), 0, Math.cos(ang)};
            }
            return new double[] {-dz / l, 0, dx / l};
        }
    }

    private static final class Threads {
        static final List<Thread> ALL = build();

        static List<Thread> build() {
            List<Thread> out = new ArrayList<>();
            for (int i = 0; i < ANCHORS; i++) {
                double a = angle(i);
                int[] c = anchor(i);
                double[] start = {Math.cos(a) * (GALLERY_OUT - 0.5), GALLERY_Y, Math.sin(a) * (GALLERY_OUT - 0.5)};
                double[] end = toward(c, start, ANCHOR_R - 1);
                out.add(new Thread(Kind.MOOR, i, start, end, 0.08 * dist(start, end)));
                double[] foot = {Math.cos(a) * (DOME + WALL + 0.5), GALLERY_Y + 1, Math.sin(a) * (DOME + WALL + 0.5)};
                double[] top = {foot[0], WALL_TOP, foot[2]};
                out.add(new Thread(Kind.RISE, i, foot, top, 0));
            }
            for (int i = 0; i < ANCHORS; i++) {
                int j = (i + 1) % ANCHORS;
                int[] ci = anchor(i), cj = anchor(j);
                double[] a = toward(ci, d(cj), ANCHOR_R - 1), b = toward(cj, d(ci), ANCHOR_R - 1);
                out.add(new Thread(Kind.WEB, i, a, b, 0.05 * dist(a, b)));
            }
            int[] f = font();
            double[] start = {GALLERY_OUT - 0.5, GALLERY_Y, 0};
            double[] end = {f[0] - FONT_R + 1, FONT_Y, 0};
            out.add(new Thread(Kind.FONT, -1, start, end, 0.06 * dist(start, end)));
            return Collections.unmodifiableList(out);
        }
    }

    /** Every thread out here. */
    public static List<Thread> threads() {
        return Threads.ALL;
    }

    static double[] d(int[] p) {
        return new double[] {p[0], p[1], p[2]};
    }

    static double dist(double[] a, double[] b) {
        double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** The point {@code r} out from {@code centre} toward {@code to}. */
    static double[] toward(int[] centre, double[] to, double r) {
        double dx = to[0] - centre[0], dy = to[1] - centre[1], dz = to[2] - centre[2];
        double l = Math.max(1e-6, Math.sqrt(dx * dx + dy * dy + dz * dz));
        return new double[] {centre[0] + dx / l * r, centre[1] + dy / l * r, centre[2] + dz / l * r};
    }

    // ---- debris ---------------------------------------------------------------------------------------------------

    /** What a piece of debris was, before it was taken: which part of the Premises it was torn from ({@link BeyondDebris}). */
    public enum Debris {
        /** A core of the grounds, ripped out of the world: turf, earth and stone, torn away from the floor plate it stood on. */
        GROUNDS(null),
        /** The floor plate under the world: bedrock on concrete, a service duct through it. */
        UNDERFLOOR(null),
        /** A screen of the sky: the picture on its face, ribs and a catwalk behind. */
        SKY_PANEL(null),
        /** A stretch of the great wall, its painted face and fins. */
        WALL(null),
        /** Pieces of the Backrooms levels themselves, cut out of each level's own plan: the Lobby's halls, a Parkade deck... */
        LOBBY("lobby"), PARKADE("parkade"), BOILER_ROOMS("boiler_rooms"), POOL_ROOMS("pool_rooms"), MALL("mall"),
        HOTEL("hotel"), SCHOOL("school"), LIBRARY("library"),
        /** A shell of the finished dish: the Annex's lattice. */
        ANNEX(null);

        /** The Backrooms level a piece was cut from (its plan's id), or null. */
        public final String level;

        Debris(String level) {
            this.level = level;
        }

        public boolean rooms() {
            return level != null;
        }
    }

    /**
     * A floating island: its centre column and top (its walking surface), its size and depth, what it was, its own seed,
     * and whether it is a stop on a thread (level, low, nothing over it to catch the thread).
     */
    public record Island(int x, int top, int z, int r, int depth, Debris kind, long seed, boolean stop) {}

    /** The debris grid: one island at most per cell this wide. */
    static final int CELL = 72;
    /** The fixed seed everything out here is drawn from. */
    static final long SEED = Seeds.ofString("relicforge:dark_between");

    private static final class Islands {
        static final List<Island> ALL = build();

        static List<Island> build() {
            List<Island> out = new ArrayList<>();
            // strung on the threads: rest stops you walk across
            int k = 0;
            for (Thread t : Threads.ALL) {
                double[] stops = switch (t.kind()) {
                    case WEB -> new double[] {0.22, 0.5, 0.78};
                    case MOOR, FONT -> new double[] {0.55};
                    case RISE -> new double[0];
                };
                for (double s : stops) {
                    double[] p = t.at(s);
                    SeededRandom rng = new SeededRandom(Seeds.combine(SEED, 1000 + k++));
                    int r = rng.nextInt(7, 12);
                    Debris kind = t.kind() == Kind.FONT ? Debris.GROUNDS : pickStop(rng);
                    // its top a few blocks under the thread, so the thread runs clear over its crown
                    out.add(new Island((int) Math.floor(p[0]), (int) Math.floor(p[1]) - 4, (int) Math.floor(p[2]), r,
                            r + rng.nextInt(2, 8), kind, rng.nextLong(), true));
                }
            }
            // and loose, everywhere in the band
            int n = BAND_OUT / CELL + 1;
            for (int cx = -n; cx <= n; cx++) {
                for (int cz = -n; cz <= n; cz++) {
                    SeededRandom rng = new SeededRandom(Seeds.combine(SEED, Seeds.combine(cx, cz)));
                    if (!rng.chance(0.5)) continue;
                    int x = cx * CELL + rng.nextInt(8, CELL - 8), z = cz * CELL + rng.nextInt(8, CELL - 8);
                    double rr = Math.sqrt((double) x * x + (double) z * z);
                    if (rr < BAND_IN + 20 || rr > BAND_OUT) continue;
                    Debris kind = pick(rng);
                    int r = switch (kind) {
                        case GROUNDS -> rng.nextInt(6, 16);
                        case UNDERFLOOR -> rng.nextInt(9, 16);
                        case SKY_PANEL -> rng.nextInt(9, 16);
                        case WALL -> rng.nextInt(7, 13);
                        case ANNEX -> rng.nextInt(6, 11);
                        default -> rng.nextInt(8, 14);
                    };
                    int top = rng.nextInt(60, 190);
                    if (clashes(x, top, z, r, out)) continue;
                    out.add(new Island(x, top, z, r, r + rng.nextInt(3, 10), kind, rng.nextLong(), false));
                }
            }
            return Collections.unmodifiableList(out);
        }

        /** Loose debris: as much of the building as of its grounds, every Backrooms level among it. */
        static Debris pick(SeededRandom rng) {
            int w = rng.nextInt(99);
            if (w < 26) return Debris.GROUNDS;
            if (w < 34) return Debris.UNDERFLOOR;
            if (w < 45) return Debris.SKY_PANEL;
            if (w < 53) return Debris.WALL;
            if (w < 92) {
                Debris[] rooms = {Debris.LOBBY, Debris.LOBBY, Debris.PARKADE, Debris.BOILER_ROOMS, Debris.POOL_ROOMS, Debris.MALL,
                        Debris.HOTEL, Debris.SCHOOL, Debris.LIBRARY};
                return rooms[rng.nextInt(rooms.length)];
            }
            return Debris.ANNEX;
        }

        /** A stop on a thread: something level to stand on. */
        static Debris pickStop(SeededRandom rng) {
            int w = rng.nextInt(99);
            return w < 40 ? Debris.GROUNDS : w < 60 ? Debris.UNDERFLOOR : w < 72 ? Debris.LOBBY : w < 84 ? Debris.PARKADE : Debris.POOL_ROOMS;
        }

        /** Loose islands keep clear of anchors, the Font and each other. */
        static boolean clashes(int x, int top, int z, int r, List<Island> placed) {
            for (int i = 0; i < ANCHORS; i++) {
                int[] c = anchor(i);
                if (near(x, top, z, c, r + ANCHOR_R + 24)) return true;
            }
            if (near(x, top, z, font(), r + FONT_R + 24)) return true;
            for (Island o : placed) {
                double dx = o.x() - x, dz = o.z() - z;
                if (dx * dx + dz * dz < (double) (o.r() + r + 10) * (o.r() + r + 10) && Math.abs(o.top() - top) < o.depth() + 30) return true;
            }
            return false;
        }

        static boolean near(int x, int y, int z, int[] c, double d) {
            double dx = c[0] - x, dy = c[1] - y, dz = c[2] - z;
            return dx * dx + dy * dy + dz * dz < d * d;
        }
    }

    /** Every island out here. */
    public static List<Island> islands() {
        return Islands.ALL;
    }

    // ---- drift slots ------------------------------------------------------------------------------------------------

    /**
     * Where the n-th piece of ground the Archivist takes in the overworld (Act 1) comes to rest out here: a slot in the
     * band, round from the Font, clear of the anchors. Returns [x, y, z] of the piece's middle at its old surface.
     */
    public static int[] driftSlot(int n) {
        SeededRandom rng = new SeededRandom(Seeds.combine(SEED, 0xD81F7L + n));
        for (int tries = 0; tries < 64; tries++) {
            double a = rng.nextDouble(0, 2 * Math.PI);
            int r = DOME + rng.nextInt(120, 900);
            int y = rng.nextInt(110, 220);
            int x = (int) Math.round(Math.cos(a) * r), z = (int) Math.round(Math.sin(a) * r);
            if (!Islands.clashes(x, y, z, 40, List.of())) return new int[] {x, y, z};
        }
        return new int[] {DOME + 700, 200, 0};
    }
}
