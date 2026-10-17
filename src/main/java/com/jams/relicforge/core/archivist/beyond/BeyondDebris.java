package com.jams.relicforge.core.archivist.beyond;

import com.jams.relicforge.core.archivist.beyond.BeyondMap.Debris;
import com.jams.relicforge.core.archivist.beyond.BeyondMap.Island;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import com.jams.relicforge.core.backrooms.BackroomsLayout;
import com.jams.relicforge.core.backrooms.BoilerLevel;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.HotelLevel;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.core.backrooms.LibraryLevel;
import com.jams.relicforge.core.backrooms.MallLevel;
import com.jams.relicforge.core.backrooms.ParkadeLevel;
import com.jams.relicforge.core.backrooms.PoolLevel;
import com.jams.relicforge.core.backrooms.SchoolLevel;
import com.jams.relicforge.core.backrooms.Tile;

import java.lang.ref.SoftReference;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The debris out here, each piece a part of the Premises the Archivist tore loose when it broke in (Act 2; Jams,
 * 2026-10-17: "torn from the superstructure"). Every piece is a cut through something you know: a fistful of the
 * grounds ripped out down to the floor plate it stood on (claw marks, cracks, trees torn over, clods flung loose, now and
 * then a cottage's corner), the plate itself with a service duct through it, a curved screen of the sky with its catwalk
 * behind, a stretch of the great wall, a shell of the Annex, and rooms of every Backrooms level cut straight out of that
 * level's own plan (Jams: "more directly from the actual backrooms levels"). Torn edges are ragged and differ floor by floor, slabs run out past the
 * walls they carried, rebar sticks out of every broken slab and cables hang under it; most pieces drift turned and
 * tilted.
 *
 * <p>A piece is drawn in its own frame (x across, z along, y up, y = 0 its walking surface) and set in the world turned
 * a quarter at a time and tilted ({@link Piece}); the world's blocks map back into that frame, so a tilt leaves no
 * holes. Pure and fixed like the rest of {@link BeyondPlan}.
 */
public final class BeyondDebris {
    private BeyondDebris() {}

    /** What a block of debris is. {@link #colour} is roughly how it reads (the offline preview's flat colour). */
    public enum Mat {
        // the grounds
        GRASS(0x5B8C3A), DIRT(0x75533A), PODZOL(0x5E4428), SAND(0xD8CB9A), SANDSTONE(0xD2C493), SNOW_BLOCK(0xF0F4F6),
        SNOW(0xF4F7F8), STONE(0x7D7D7D), ANDESITE(0x888889), ORE(0x8E7D69), DEEPSLATE(0x4D4D52), DEEP_ORE(0x5E5A63),
        BEDROCK(0x3A3A3A), ROOTS(0x8E6A4C), SHORT_GRASS(0x6A9A44), FLOWER(0xC8B23C), FERN(0x557F38), DEAD_BUSH(0x8A6A3A),
        CACTUS(0x557A2E), LOG(0x6B5132), LEAVES(0x3E6E2C), GRAVEL(0x857F7A), COARSE_DIRT(0x6E5038), ROOTED_DIRT(0x8A6A4C),
        PATH(0x947A44), FENCE(0xA0824E), COBBLE(0x7A7A7A), MOSSY_COBBLE(0x6A7A5A), PLANKS(0xA2834F), GLASS_PANE(0xC8DDE6),
        // structure
        CONCRETE(0x6C6F72), CONCRETE_LIGHT(0x8F9091), SMOOTH(0x9E9E9E), REBAR(0x6E5446), CABLE(0x3A3D44), PAINT(0xE0B030),
        BEAM(0x48484E),
        // the service ways under and behind it all
        CAGED(0xE8C878), GRATE(0x5A5C60), PIPE(0x5E9C88),
        // the sky's screens
        SKY(0x6AB0E8), CLOUD(0xF2F4F6), SKY_DEAD(0x141416), SKY_GLASS(0x2A2630), SKY_OTHER(0xE07A30),
        // the great wall's face (variant: the wall's own part, in dome.WallFace.Part's order)
        WALL_FACE(0x636561),
        // the Annex
        LATTICE(0x1A1822), COMB(0x22303A), CONDUIT(0x2E9BFF), CHITIN(0x1E1C22), PLATING(0x2A2830);

        public final int colour;

        Mat(int colour) {
            this.colour = colour;
        }

        /** Whether its facing bit is an axis (0 runs along x, 1 along z), swapped by a quarter turn. */
        boolean axial() {
            return this == REBAR || this == FENCE || this == GLASS_PANE;
        }
    }

    /** The great wall's parts, by their place in {@code dome.WallFace.Part}. */
    public static final int W_CONCRETE = 0, W_BAND = 1, W_PILASTER = 2, W_LOUVRE = 3, W_PIPE = 4, W_STAIN = 5, W_PLINTH = 6,
            W_LAMP = 8, W_LEDGE = 9, W_DAMP = 10, W_RUST = 12, W_SPALL = 13;

    public static int tag(Mat m, int facing, int variant) {
        return m.ordinal() | (facing & 3) << 8 | (variant & 15) << 10;
    }

    public static Mat mat(int tag) {
        return Mat.values()[tag & 255];
    }

    /** Its axis, already turned into the world: 0 x, 1 z (a log's: 0 y, 1 x, 2 z). */
    public static int facing(int tag) {
        return (tag >> 8) & 3;
    }

    public static int variant(int tag) {
        return (tag >> 10) & 15;
    }

    private static final int AIR = -1;

    // ---- a piece and its frame -------------------------------------------------------------------------------------

    /** One island's piece: its size, how it hangs, how it was torn, and its shape's own numbers. */
    public static final class Piece {
        final Island is;
        final Debris kind;
        final long seed;
        /** Half its width (x) and depth (z), and its lowest and highest y, in its own frame. */
        final int hw, hd, lo, hi;
        /** Quarter turns, and the tilt about its x and z axes (radians). */
        final int q;
        final double ca, sa, cb, sb;
        /** How far in a side can be torn, and the corner bitten off (-1: none) and how deep. */
        final int tear, bite;
        final double biteAt;
        /** Floors (office, parkade, hotel), their height, rooms' width; a style; turned over (sky, Annex). */
        final int storeys, pitch, cell, style;
        final boolean flip, stop;
        /** Its world box. */
        final int minX, maxX, minY, maxY, minZ, maxZ;
        /** What stands on it (trees, cacti, flung clods), by local key. */
        final Map<Long, Integer> props = new HashMap<>();
        /** The grounds' marks (claws, cracks, a house), or null. */
        final Ground ground;
        /** A Backrooms piece's rooms, cut when first drawn and let go when memory runs short. */
        private volatile SoftReference<Rooms> rooms;

        Piece(Island is) {
            this.is = is;
            this.kind = is.kind();
            this.seed = is.seed();
            SeededRandom rng = new SeededRandom(Seeds.combine(seed, 0x7EA2L));
            stop = is.stop();
            int r = is.r(), depth = is.depth();
            double aspect = rng.nextDouble(0.6, 1.0);
            boolean wide = rng.chance(0.5);
            int a = r, b = Math.max(3, (int) Math.round(r * aspect));
            int w0 = wide ? a : b, d0 = wide ? b : a;
            int storeys0 = 1, pitch0 = 6, cell0 = 6, style0 = rng.nextInt(0, 3);
            int lo0 = -depth, hi0 = 4;
            boolean flip0 = false;
            double ta = 0, tb = 0;
            int tear0 = Math.max(1, Math.min(4, r / 4 + rng.nextInt(0, 1)));
            int bite0 = rng.chance(0.6) ? rng.nextInt(0, 3) : -1;
            switch (kind) {
                case GROUNDS -> {
                    hi0 = 12;
                    // ripped out askew
                    if (rng.chance(0.65)) {
                        ta = rng.nextDouble(0.08, 0.28) * (rng.chance(0.5) ? 1 : -1);
                        tb = rng.nextDouble(-0.18, 0.18);
                    }
                }
                case UNDERFLOOR -> {
                    lo0 = -Math.min(11, Math.max(9, depth));
                    hi0 = 1;
                }
                case SKY_PANEL -> {
                    w0 = r;
                    d0 = Math.max(5, (int) Math.round(r * rng.nextDouble(0.5, 0.85)));
                    lo0 = -1;
                    hi0 = 4;
                    flip0 = rng.chance(0.4);
                    ta = rng.nextDouble(0.12, 0.6) * (rng.chance(0.5) ? 1 : -1);
                    tb = rng.nextDouble(-0.25, 0.25);
                }
                case WALL -> {
                    w0 = r;
                    d0 = 3;
                    lo0 = -rng.nextInt(6, 10);
                    hi0 = Math.min(rng.nextInt(10, 20), r + 4);
                    // most lie where they fell, face up or down; some still stand
                    if (rng.chance(0.65)) ta = (Math.PI / 2 - rng.nextDouble(0, 0.25)) * (rng.chance(0.5) ? 1 : -1);
                    else ta = rng.nextDouble(-0.2, 0.2);
                    tb = rng.nextDouble(-0.15, 0.15);
                    bite0 = -1;
                }
                default -> {
                    // a storey or two of a level: its floor at 0, rooms up to 16 over it
                    lo0 = -3;
                    hi0 = stop ? 4 : 16;
                    tear0 = Math.max(2, tear0);
                    if (rng.chance(0.5)) {
                        ta = rng.nextDouble(-0.09, 0.09);
                        tb = rng.nextDouble(-0.09, 0.09);
                    }
                }
                case ANNEX -> {
                    lo0 = -Math.max(8, depth);
                    hi0 = 4;
                    flip0 = rng.chance(0.45);
                    ta = rng.nextDouble(-0.3, 0.3);
                    tb = rng.nextDouble(-0.3, 0.3);
                }
            }
            if (stop) {
                ta = 0;
                tb = 0;
            }
            hw = w0;
            hd = d0;
            lo = lo0;
            hi = hi0;
            int q0 = rng.nextInt(0, 3);
            // a level's tiles face the way the level drew them, so its rooms keep their own bearing
            q = kind.rooms() ? 0 : q0;
            ca = Math.cos(ta);
            sa = Math.sin(ta);
            cb = Math.cos(tb);
            sb = Math.sin(tb);
            tear = tear0;
            bite = bite0;
            biteAt = rng.nextDouble(0.75, 1.35);
            storeys = storeys0;
            pitch = pitch0;
            cell = cell0;
            style = style0;
            flip = flip0;
            ground = kind == Debris.GROUNDS ? ground(this, rng) : null;
            if (kind == Debris.GROUNDS) plant(this, rng);
            // the world box: the frame's corners (with room for rebar and cables) turned into the world
            int[] box = {Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE};
            for (int c = 0; c < 8; c++) {
                double x = (c & 1) == 0 ? -hw - 4 : hw + 4, y = (c & 2) == 0 ? lo - 10 : hi + 2, z = (c & 4) == 0 ? -hd - 4 : hd + 4;
                double[] p = toWorld(x, y, z);
                box[0] = Math.min(box[0], (int) Math.floor(p[0]));
                box[1] = Math.max(box[1], (int) Math.ceil(p[0]));
                box[2] = Math.min(box[2], (int) Math.floor(p[1]));
                box[3] = Math.max(box[3], (int) Math.ceil(p[1]));
                box[4] = Math.min(box[4], (int) Math.floor(p[2]));
                box[5] = Math.max(box[5], (int) Math.ceil(p[2]));
            }
            minX = is.x() + box[0];
            maxX = is.x() + box[1];
            minY = is.top() + box[2];
            maxY = is.top() + box[3];
            minZ = is.z() + box[4];
            maxZ = is.z() + box[5];
        }

        /** Its own frame to the world, relative to the island's centre column and top. */
        double[] toWorld(double x, double y, double z) {
            // tilt about z, then about x, then the quarter turns
            double x1 = x * cb - y * sb, y1 = x * sb + y * cb, z1 = z;
            double y2 = y1 * ca - z1 * sa, z2 = y1 * sa + z1 * ca;
            double rx = x1, rz = z2;
            for (int i = 0; i < q; i++) {
                double t = rx;
                rx = -rz;
                rz = t;
            }
            return new double[] {rx, y2, rz};
        }

        /** A world block's place in its own frame: [x, y, z]. */
        int[] toLocal(int wx, int wy, int wz) {
            double rx = wx - is.x(), y = wy - is.top(), rz = wz - is.z();
            for (int i = 0; i < q; i++) {
                double t = rx;
                rx = rz;
                rz = -t;
            }
            double y1 = y * ca + rz * sa, z1 = -y * sa + rz * ca;
            double x0 = rx * cb + y1 * sb, y0 = -rx * sb + y1 * cb;
            return new int[] {(int) Math.floor(x0 + 0.5), (int) Math.floor(y0 + 0.5), (int) Math.floor(z1 + 0.5)};
        }

        /** An axis in its own frame, as the world sees it. */
        int turn(Mat m, int f) {
            if ((q & 1) == 0) return f;
            if (m.axial()) return f ^ 1;
            if (m == Mat.LOG && f != 0) return 3 - f;
            return f;
        }

        Rooms rooms() {
            SoftReference<Rooms> ref = rooms;
            Rooms r = ref == null ? null : ref.get();
            if (r != null) return r;
            synchronized (this) {
                ref = rooms;
                r = ref == null ? null : ref.get();
                if (r == null) {
                    r = Rooms.cut(this);
                    rooms = new SoftReference<>(r);
                }
                return r;
            }
        }

        /** The 2D noise this piece's tears and stains use. */
        double noise(long salt, double t) {
            return vnoise(seed ^ salt, t);
        }

        /** How far in its side {@code side} (0 +x, 1 -x, 2 +z, 3 -z) is torn at {@code t} along it, on floor {@code band}. */
        int inset(int side, int t, int band) {
            long s = side * 0x9E37L + band * 0x51A7L;
            double n = 0.6 * noise(s, t / 3.5) + 0.4 * sq(noise(s ^ 0x77L, t / 1.3));
            return (int) Math.floor(tear * 1.6 * n);
        }

        /** Whether (x, z) of its own frame is still there on floor {@code band}, {@code extra} further in. */
        boolean foot(int x, int z, int band, int extra) {
            if (x > hw - inset(0, z, band) - extra || x < -hw + inset(1, z, band) + extra) return false;
            if (z > hd - inset(2, x, band) - extra || z < -hd + inset(3, x, band) + extra) return false;
            if (bite >= 0) {
                int sx = (bite & 1) == 0 ? 1 : -1, sz = (bite & 2) == 0 ? 1 : -1;
                double v = sx * x / (double) hw + sz * z / (double) hd;
                double jag = 0.3 * (noise(0xB17EL + band, (sx * x - sz * z) / 2.2) - 0.5);
                if (v > biteAt - extra * 0.08 + jag) return false;
            }
            return true;
        }

        /** Rebar out of a broken slab at (x, z) on floor {@code band}: a bar runs on out from the edge, now and then. */
        boolean rebar(int x, int z, int band) {
            if (foot(x, z, band, 0)) return false;
            if (Math.floorMod(x, 3) == 0) {
                int dir = z > 0 ? -1 : 1;
                int len = barLength(x, band, 0);
                for (int k = 1; k <= len; k++) if (foot(x, z + dir * k, band, 0)) return true;
            }
            if (Math.floorMod(z, 3) == 0) {
                int dir = x > 0 ? -1 : 1;
                int len = barLength(z, band, 1);
                for (int k = 1; k <= len; k++) if (foot(x + dir * k, z, band, 0)) return true;
            }
            return false;
        }

        private int barLength(int t, int band, int axis) {
            double h = BeyondPlan.hash(seed ^ 0xBA2L ^ axis, t, band);
            return h < 0.6 ? 0 : 1 + (int) ((h - 0.6) / 0.4 * 2);
        }

        /** Whether a cable hangs under the slab at (x, z) (near the tear, now and then), and how far. */
        int cable(int x, int z, int band) {
            double h = BeyondPlan.hash(seed ^ 0xCAB1EL ^ band, x, z);
            if (h > 0.035 || !foot(x, z, band, 0) || foot(x, z, band, 3)) return 0;
            return 2 + (int) (BeyondPlan.hash(seed ^ 0xCAB2EL, x, z) * 8);
        }
    }

    /** The piece for an island (the same every time). */
    public static Piece piece(Island is) {
        return new Piece(is);
    }

    /** Every block of {@code p} within the columns [x0, x0 + w) by [z0, z0 + d), heights minY to maxY - 1. */
    static void draw(Piece p, int x0, int z0, int w, int d, int minY, int maxY, BeyondPlan.Sink sink) {
        int ax = Math.max(x0, p.minX), bx = Math.min(x0 + w - 1, p.maxX);
        int az = Math.max(z0, p.minZ), bz = Math.min(z0 + d - 1, p.maxZ);
        int ay = Math.max(minY, p.minY), by = Math.min(maxY - 1, p.maxY);
        for (int x = ax; x <= bx; x++) {
            for (int z = az; z <= bz; z++) {
                for (int y = ay; y <= by; y++) {
                    int[] l = p.toLocal(x, y, z);
                    int t = at(p, l[0], l[1], l[2]);
                    if (t == AIR) continue;
                    if ((t & ROOMS) != 0) {
                        sink.put(x, y, z, BeyondPlan.Fill.ROOMS, t & ~ROOMS);
                        continue;
                    }
                    Mat m = mat(t);
                    sink.put(x, y, z, BeyondPlan.Fill.ISLAND, tag(m, p.turn(m, facing(t)), variant(t)));
                }
            }
        }
    }

    /** What block (x, y, z) of a piece's own frame is, as a tag (facing in its own frame), or air. */
    static int at(Piece p, int x, int y, int z) {
        if (y < p.lo - 10 || y > p.hi + 2 || Math.abs(x) > p.hw + 4 || Math.abs(z) > p.hd + 4) return AIR;
        return switch (p.kind) {
            case GROUNDS -> grounds(p, x, y, z);
            case UNDERFLOOR -> underfloor(p, x, y, z);
            case SKY_PANEL -> skyPanel(p, x, y, z);
            case WALL -> wall(p, x, y, z);
            case ANNEX -> annex(p, x, y, z);
            default -> rooms(p, x, y, z);
        };
    }

    private static int t(Mat m) {
        return tag(m, 0, 0);
    }

    /** The slab's own bits at its edge and under it: rebar out of a slab layer, cables hanging below its underside. */
    private static int slabEdge(Piece p, int x, int y, int z, int band, boolean slabLayer, int underside) {
        if (slabLayer && p.rebar(x, z, band)) return tag(Mat.REBAR, Math.floorMod(x, 3) == 0 ? 1 : 0, 0);
        if (y < underside) {
            int len = p.cable(x, z, band);
            if (len > 0 && y >= underside - len) return t(Mat.CABLE);
        }
        return AIR;
    }

    // ---- the grounds: a fistful of the world, ripped out down to the floor plate it stood on -------------------------

    /** 0 meadow, 1 woods, 2 snow, 3 sand. */
    private static int biome(Piece p) {
        return (int) Math.floorMod(Seeds.mix(p.seed ^ 0xB10E), 4L);
    }

    /** What the hand left on a piece of the grounds: its claw marks, the cracks it split, a house it took with it. */
    static final class Ground {
        /** The claws' way across (radians), how many, how far apart, how far along; 0 claws: none. */
        double clawA;
        int claws, clawGap, clawLen;
        double clawOff;
        /** The cracks, each from the rim inward at an angle. */
        double[] cracks = new double[0];
        /** A house's corner: its box (x0, z0, x1, z1) and the floor it stood on; x1 < x0: none. */
        int hx0, hz0, hx1 = -1, hz1, hBase;
        /** A lane across it, along x (0) or z (1), at this offset; -1: none. */
        int lane = -1, laneAt;
    }

    private static Ground ground(Piece p, SeededRandom rng) {
        Ground g = new Ground();
        int bio = biome(p);
        if (!p.stop && rng.chance(0.7)) {
            g.clawA = rng.nextDouble(0, Math.PI);
            g.claws = rng.nextInt(3, 4);
            g.clawGap = rng.nextInt(3, 4);
            g.clawLen = (int) Math.round(Math.max(p.hw, p.hd) * rng.nextDouble(0.7, 1.1));
            g.clawOff = rng.nextDouble(-0.25, 0.25) * Math.min(p.hw, p.hd);
        }
        int n = p.stop ? rng.nextInt(0, 1) : rng.nextInt(1, 3);
        g.cracks = new double[n];
        for (int i = 0; i < n; i++) g.cracks[i] = rng.nextDouble(0, 2 * Math.PI);
        if (!p.stop && bio != 3 && p.hw >= 8 && rng.chance(0.45)) {
            // a cottage's corner, standing at the rim where the land tore through it
            int sx = rng.chance(0.5) ? 1 : -1, sz = rng.chance(0.5) ? 1 : -1;
            int cx = (int) Math.round(sx * p.hw * 0.62), cz = (int) Math.round(sz * p.hd * 0.4);
            g.hx0 = cx - 3;
            g.hx1 = cx + 3;
            g.hz0 = cz - 3;
            g.hz1 = cz + 3;
            g.hBase = surfaceY(p, cx, cz);
        } else if (!p.stop && bio <= 1 && rng.chance(0.5)) {
            g.lane = rng.nextInt(0, 1);
            g.laneAt = rng.nextInt(-p.hd / 3, p.hd / 3);
        }
        return g;
    }

    /** Whether (x, z) is still land, {@code extra} in from its torn rim: dug out roundish, ragged, cut straight where the plate broke. */
    private static boolean groundsFoot(Piece p, int x, int z, int extra) {
        double a = Math.atan2(z, x);
        double rx = x / (double) p.hw, rz = z / (double) p.hd;
        double rho = Math.sqrt(rx * rx + rz * rz);
        double e = 0.84 + 0.26 * BeyondPlan.loop(a, 7, p.seed) + 0.16 * (BeyondPlan.loop(a, 23, p.seed ^ 0x51L) - 0.5) - extra * 0.07;
        if (rho > e) return false;
        return p.foot(x, z, 0, extra);
    }

    /** How far out from the middle (x, z) is, against the rim there: 0 the middle, 1 the rim. */
    private static double groundsU(Piece p, int x, int z) {
        double a = Math.atan2(z, x);
        double rx = x / (double) p.hw, rz = z / (double) p.hd;
        double e = 0.84 + 0.26 * BeyondPlan.loop(a, 7, p.seed) + 0.16 * (BeyondPlan.loop(a, 23, p.seed ^ 0x51L) - 0.5);
        return Math.min(1, Math.sqrt(rx * rx + rz * rz) / e);
    }

    private static int surfaceY(Piece p, int x, int z) {
        double rx = x / (double) p.hw, rz = z / (double) p.hd;
        double u = Math.min(1, Math.sqrt(rx * rx + rz * rz));
        double roll = 1.6 * (vnoise(p.seed ^ 0x5011L, x / 5.0 + z * 0.31) - 0.5) + 1.2 * (vnoise(p.seed ^ 0x5012L, z / 6.0 - x * 0.27) - 0.5);
        return (int) Math.floor(2.4 * (1 - u * u) + roll + 0.6 * BeyondPlan.hash(p.seed ^ 0x5L, x, z));
    }

    /** A claw mark at (x, z): how deep it gouges (> 0), or how high the earth it ploughed up is piled (< 0); 0 none. */
    private static int gouge(Piece p, int x, int z) {
        Ground g = p.ground;
        if (g == null || g.claws == 0) return 0;
        double c = Math.cos(g.clawA), s = Math.sin(g.clawA);
        double along = x * c + z * s, across = -x * s + z * c - g.clawOff;
        double half = (g.claws - 1) * g.clawGap / 2.0;
        for (int i = 0; i < g.claws; i++) {
            double at = -half + i * g.clawGap + 0.8 * (vnoise(p.seed ^ (0xC1A0L + i), along / 4.0) - 0.5);
            double off = Math.abs(across - at);
            // the outer claws are shorter
            double len = g.clawLen * (i == 0 || i == g.claws - 1 ? 0.75 : 1.0);
            double start = -len / 2 + (i % 2) * 1.5;
            double t = (along - start) / len;
            if (off < 0.95 && t >= 0 && t <= 1) return 2 + (int) Math.round(3 * Math.sin(Math.PI * Math.min(1, t * 1.3)));
            // where each claw ran out it shoved the earth up in a heap
            if (off < 1.6 && t > 1 && t < 1 + 2.6 / len) return -(1 + (int) (BeyondPlan.hash(p.seed ^ 0x9E4L, x, z) * 2));
        }
        return 0;
    }

    /** Whether a crack splits the land at (x, z), from its rim in toward the middle. */
    private static boolean crack(Piece p, int x, int z) {
        Ground g = p.ground;
        if (g == null) return false;
        for (int i = 0; i < g.cracks.length; i++) {
            double c = Math.cos(g.cracks[i]), s = Math.sin(g.cracks[i]);
            double r = Math.max(p.hw, p.hd);
            double along = (x * c + z * s) / r, across = -x * s + z * c;
            if (along < 0.15) continue;
            double mid = 2.6 * (vnoise(p.seed ^ (0xC2ACL + i), along * 5) - 0.5);
            double width = 0.35 + 1.1 * Math.min(1, (along - 0.15) / 0.7);
            if (Math.abs(across - mid) < width) return true;
        }
        return false;
    }

    /** The cottage's walls and roof, or air inside it, or null outside it. */
    private static Integer house(Piece p, int x, int y, int z) {
        Ground g = p.ground;
        if (g == null || g.hx1 < g.hx0 || x < g.hx0 || x > g.hx1 || z < g.hz0 || z > g.hz1) return null;
        int b = g.hBase, ly = y - b;
        if (ly < 0 || ly > 5) return null;
        if (!groundsFoot(p, x, z, 0)) return AIR;
        boolean ex = x == g.hx0 || x == g.hx1, ez = z == g.hz0 || z == g.hz1;
        if (ly == 0) return ex || ez ? t(Mat.COBBLE) : t(Mat.PLANKS);
        if (ly == 5) {
            // the roof, mostly gone
            return roofKept(p, x, z) && BeyondPlan.hash(p.seed ^ 0x2F00L, x, z) < 0.7 ? t(Mat.PLANKS) : AIR;
        }
        if (ex && ez) return tag(Mat.LOG, 0, 0);
        if (ly == 4) return ex || ez ? tag(Mat.LOG, ex ? 2 : 1, 0) : AIR;
        if (ex || ez) {
            int mid = ex ? z - (g.hz0 + g.hz1) / 2 : x - (g.hx0 + g.hx1) / 2;
            if (ly == 2 && Math.abs(mid) <= 1) return tag(Mat.GLASS_PANE, ex ? 1 : 0, 0);
            if (ly == 1 && BeyondPlan.hash3(p.seed ^ 0xC0BL, x, y, z) < 0.3) return t(Mat.MOSSY_COBBLE);
            // torn: the walls stand to a broken height where the land tore under them
            if (!groundsFoot(p, x, z, 2) && ly > 1 + (int) (BeyondPlan.hash(p.seed ^ 0x2F01L, x, z) * 3)) return AIR;
            return t(Mat.PLANKS);
        }
        return AIR;
    }

    private static int grounds(Piece p, int x, int y, int z) {
        Integer prop = p.props.get(key(x, y, z));
        if (prop != null) return prop;
        Integer home = house(p, x, y, z);
        if (home != null) return home;
        int bio = biome(p);
        int plate = p.lo + 1;
        boolean foot = groundsFoot(p, x, z, 0);
        double u = groundsU(p, x, z);
        // what's left of the floor plate it stood on: a slab under the middle, broken off with its bars out
        if (y <= plate) {
            if (y < p.lo) return slabEdge(p, x, y, z, 1, false, p.lo);
            boolean kept = foot && u < 0.45 + 0.25 * vnoise(p.seed ^ 0x9A7EL, Math.atan2(z, x) * 3) && p.foot(x, z, 1, 0);
            if (kept) return t(y == p.lo ? Mat.CONCRETE : Mat.CONCRETE_LIGHT);
            return foot && u < 0.8 ? slabEdge(p, x, y, z, 1, true, p.lo) : AIR;
        }
        int g = gouge(p, x, z);
        int top = surfaceY(p, x, z) - Math.max(0, g) + Math.max(0, -g);
        Ground gr = p.ground;
        if (gr != null && gr.hx1 >= gr.hx0 && x >= gr.hx0 && x <= gr.hx1 && z >= gr.hz0 && z <= gr.hz1) top = Math.max(top, gr.hBase - 1);
        // the land thins toward its rim, a ragged cone, stone teeth hanging from its underside
        int span = Math.max(4, surfaceY(p, 0, 0) - plate);
        double spike = BeyondPlan.hash(p.seed ^ 0x7EE7L, x >> 1, z >> 1);
        int under = plate + 1 + (int) (span * Math.pow(u, 1.5) * 0.9) - (spike < 0.35 ? 1 + (int) (spike * 9) : 0);
        if (!foot) return sodFlap(p, x, y, z);
        if (crack(p, x, z) && y > plate + 1 + (int) (u * 3)) {
            // the crack's walls crumble: gravel lodged in it here and there
            return y < top - 2 && BeyondPlan.hash3(p.seed ^ 0x6A7L, x, y, z) < 0.06 ? t(Mat.GRAVEL) : AIR;
        }
        if (y > top) {
            if (y == top + 1 && g == 0 && !torn(p, x, z) && lane(p, x, z) < 0) return cover(p, bio, x, z);
            if (y == top + 1 && lane(p, x, z) == 1 && bio <= 1) return tag(Mat.FENCE, p.ground.lane == 0 ? 0 : 1, 0);
            return AIR;
        }
        if (y < under) {
            if (y >= under - 2 && BeyondPlan.hash3(p.seed ^ 0x2007L, x, y, z) < 0.3) return t(Mat.ROOTS);
            return AIR;
        }
        double h = BeyondPlan.hash3(p.seed ^ 0x0E5L, x, y, z);
        int down = top - y;
        boolean deep = y < plate + Math.max(2, span * 0.35);
        if (y == plate + 1 && u < 0.5) return t(h < 0.7 ? Mat.BEDROCK : Mat.DEEPSLATE);
        if (down == 0) {
            if (g > 0) return t(h < 0.4 ? Mat.COARSE_DIRT : h < 0.6 ? Mat.GRAVEL : Mat.DIRT);
            if (g < 0) return t(h < 0.5 ? Mat.ROOTED_DIRT : Mat.COARSE_DIRT);
            if (lane(p, x, z) == 0) return t(Mat.PATH);
            if (torn(p, x, z)) return t(bio == 3 ? Mat.SAND : h < 0.5 ? Mat.DIRT : Mat.COARSE_DIRT);
            return switch (bio) {
                case 1 -> t(h < 0.3 ? Mat.PODZOL : Mat.GRASS);
                case 2 -> t(Mat.SNOW_BLOCK);
                case 3 -> t(Mat.SAND);
                default -> t(Mat.GRASS);
            };
        }
        if (bio == 3 && down <= 5) return t(down <= 2 ? Mat.SAND : Mat.SANDSTONE);
        if (down <= 3) return t(h < 0.06 ? Mat.GRAVEL : Mat.DIRT);
        if (deep) return h < 0.03 ? tag(Mat.DEEP_ORE, 0, (int) (h * 100)) : t(Mat.DEEPSLATE);
        if (h < 0.035) return tag(Mat.ORE, 0, (int) (h * 100));
        return t(BeyondPlan.hash3(p.seed ^ 0xA2DL, x >> 1, y >> 1, z >> 1) < 0.15 ? Mat.ANDESITE : Mat.STONE);
    }

    /** Turf torn up in strips where the hand dragged: bare earth, nothing growing. */
    private static boolean torn(Piece p, int x, int z) {
        if (p.ground == null || p.ground.claws == 0) return false;
        double c = Math.cos(p.ground.clawA), s = Math.sin(p.ground.clawA);
        double across = -x * s + z * c;
        return vnoise(p.seed ^ 0x7042L, across / 1.7) > 0.78 && BeyondPlan.hash(p.seed ^ 0x7043L, x, z) < 0.8;
    }

    /** A lane across the land: 0 its trodden path, 1 the fence along it; -1 neither. */
    private static int lane(Piece p, int x, int z) {
        if (p.ground == null || p.ground.lane < 0) return -1;
        int across = (p.ground.lane == 0 ? z : x) - p.ground.laneAt;
        if (across == 0 || across == 1) return 0;
        // the fence runs along beside it, snapped here and there
        if (across == 3) return BeyondPlan.hash(p.seed ^ 0xFE4CL, p.ground.lane == 0 ? x >> 2 : z >> 2, 0) < 0.75 ? 1 : -1;
        return -1;
    }

    /** Turf hangs off the torn rim in flaps, earth and roots under it. */
    private static int sodFlap(Piece p, int x, int y, int z) {
        if (!groundsFoot(p, x, z, -1) || BeyondPlan.hash(p.seed ^ 0x50DL, x >> 1, z >> 1) > 0.5) return AIR;
        int top = surfaceY(p, x, z);
        int len = 1 + (int) (BeyondPlan.hash(p.seed ^ 0x50EL, x, z) * 4);
        if (y == top) return t(biome(p) == 3 ? Mat.SAND : Mat.GRASS);
        if (y < top && y >= top - len) return t(Mat.DIRT);
        if (y < top - len && y >= top - len - 2 && BeyondPlan.hash3(p.seed ^ 0x50FL, x, y, z) < 0.6) return t(Mat.ROOTS);
        return AIR;
    }

    private static int cover(Piece p, int bio, int x, int z) {
        double h = BeyondPlan.hash(p.seed ^ 0xC0FL, x, z);
        return switch (bio) {
            case 1 -> h < 0.12 ? t(Mat.FERN) : h < 0.3 ? t(Mat.SHORT_GRASS) : AIR;
            case 2 -> t(Mat.SNOW);
            case 3 -> h < 0.03 ? t(Mat.DEAD_BUSH) : AIR;
            default -> h < 0.06 ? tag(Mat.FLOWER, 0, (int) (h * 200)) : h < 0.35 ? t(Mat.SHORT_GRASS) : AIR;
        };
    }

    /** Trees on the land (or cacti on sand): some still standing, most torn over or snapped; clods of earth flung loose round it. */
    private static void plant(Piece p, SeededRandom rng) {
        int bio = biome(p);
        int count = p.stop ? rng.nextInt(0, 1) : p.hw >= 8 ? rng.nextInt(1, bio == 1 ? 5 : 3) : rng.nextInt(0, 1);
        int species = bio == 2 ? 2 : bio == 1 ? rng.nextInt(0, 2) : 0;
        for (int k = 0; k < count; k++) {
            int x = (int) Math.round(rng.nextDouble(-0.6, 0.6) * p.hw), z = (int) Math.round(rng.nextDouble(-0.6, 0.6) * p.hd);
            if (!groundsFoot(p, x, z, 1) || crack(p, x, z) || house(p, x, surfaceY(p, x, z) + 1, z) != null) continue;
            int base = surfaceY(p, x, z) - Math.max(0, gouge(p, x, z)) + 1;
            if (bio == 3) {
                int h = rng.nextInt(1, 3);
                for (int y = 0; y < h; y++) p.props.put(key(x, base + y, z), t(Mat.CACTUS));
                continue;
            }
            int h = species == 2 ? rng.nextInt(6, 8) : rng.nextInt(4, 6);
            double fate = p.stop ? 0 : rng.nextDouble();
            if (fate < 0.35) {
                // still standing
                for (int y = 0; y < h; y++) p.props.put(key(x, base + y, z), tag(Mat.LOG, 0, species));
                crown(p, x, base + h - 1, z, species, k, 0);
            } else {
                // torn over: the trunk lies along the ground (or out over the rim), its roots up out of the earth
                int dir = rng.nextInt(0, 3), dx = dir == 0 ? 1 : dir == 2 ? -1 : 0, dz = dir == 1 ? 1 : dir == 3 ? -1 : 0;
                int stump = fate < 0.65 ? rng.nextInt(1, 2) : 0;
                for (int y = 0; y < stump; y++) p.props.put(key(x, base + y, z), tag(Mat.LOG, 0, species));
                if (stump == 0) {
                    p.props.put(key(x, base, z), t(Mat.ROOTED_DIRT));
                    p.props.put(key(x - dx, base, z - dz), t(Mat.ROOTED_DIRT));
                    p.props.put(key(x - dx, base + 1, z - dz), t(Mat.ROOTS));
                    p.props.put(key(x, base - 1, z), AIR);
                }
                int y0 = base + stump;
                int len = h - stump;
                for (int i = 1; i <= len; i++) {
                    int lx = x + dx * i, lz = z + dz * i;
                    // a trunk out past the rim sags a little
                    int ly = y0 + (groundsFoot(p, lx, lz, 0) ? 0 : -(i / 4));
                    p.props.put(key(lx, ly, lz), tag(Mat.LOG, dx != 0 ? 1 : 2, species));
                }
                int ex = x + dx * (len + 2), ez = z + dz * (len + 2);
                crown(p, ex, y0 + 1, ez, species, k, 1);
            }
        }
        // clods of earth and stone flung loose as it was ripped up, hanging round it
        int clods = p.stop ? 0 : rng.nextInt(3, 7);
        for (int k = 0; k < clods; k++) {
            double a = rng.nextDouble(0, 2 * Math.PI), out = rng.nextDouble(1.05, 1.3);
            int cx = (int) Math.round(Math.cos(a) * p.hw * out), cz = (int) Math.round(Math.sin(a) * p.hd * out);
            cx = Math.max(-p.hw - 3, Math.min(p.hw + 3, cx));
            cz = Math.max(-p.hd - 3, Math.min(p.hd + 3, cz));
            int cy = rng.nextInt(p.lo / 2, 5);
            int size = rng.nextInt(0, 2);
            boolean turf = rng.chance(0.6);
            for (int lx = -size; lx <= size; lx++)
                for (int ly = -size; ly <= size; ly++)
                    for (int lz = -size; lz <= size; lz++) {
                        if (lx * lx + ly * ly + lz * lz > size * size + 1) continue;
                        if (BeyondPlan.hash3(p.seed ^ (0xC70DL + k), lx, ly, lz) < 0.2 && size > 0) continue;
                        Mat m = ly == size && turf ? (bio == 3 ? Mat.SAND : Mat.GRASS) : ly >= size - 1 && turf ? Mat.DIRT : Mat.STONE;
                        p.props.put(key(cx + lx, cy + ly, cz + lz), t(m));
                    }
            if (size > 0 || turf) p.props.putIfAbsent(key(cx, cy - size - 1, cz), t(Mat.ROOTS));
        }
    }

    private static void crown(Piece p, int x, int cy, int z, int species, int k, int fallen) {
        for (int lx = -2; lx <= 2; lx++)
            for (int ly = -3; ly <= 2; ly++)
                for (int lz = -2; lz <= 2; lz++) {
                    if (lx == 0 && lz == 0 && ly <= 0 && fallen == 0) continue;
                    double q = fallen == 1 ? lx * lx + ly * ly * 2.2 + lz * lz
                            : species == 2 ? (lx * lx + lz * lz) * (1.0 + (ly + 3) * 0.35) + Math.max(0, ly) * 2 : lx * lx + ly * ly * 1.6 + lz * lz;
                    if (species != 2 && ly < -1 && fallen == 0) continue;
                    if (q <= 5.2 && BeyondPlan.hash3(p.seed ^ k, lx, ly, lz) < (fallen == 1 ? 0.75 : 0.9))
                        p.props.putIfAbsent(key(x + lx, cy + ly, z + lz), tag(Mat.LEAVES, 0, species));
                }
    }

    // ---- the floor plate under the world, with a service duct through it ---------------------------------------------

    private static int underfloor(Piece p, int x, int y, int z) {
        if (y > 0) return AIR;
        if (y < p.lo) {
            // broken-off supports hang under it
            if (Math.floorMod(x, 8) == 4 && Math.floorMod(z, 8) == 4 && p.foot(x, z, 0, 2)) {
                int len = 2 + (int) (BeyondPlan.hash(p.seed ^ 0x5C9L, x, z) * 5);
                if (y >= p.lo - len) return t(y == p.lo - len ? Mat.REBAR : Mat.CONCRETE);
            }
            return slabEdge(p, x, y, z, 0, false, p.lo);
        }
        // the world's bottom on top, the floor plate under it; each layer torn a little differently
        int band = y >= -2 ? 0 : 1;
        if (!p.foot(x, z, band, 0)) return y <= -3 && Math.floorMod(y, 3) == 0 ? slabEdge(p, x, y, z, band, true, p.lo) : AIR;
        double h = BeyondPlan.hash3(p.seed ^ 0x0E5L, x, y, z);
        if (y == 0) return t(h < 0.75 ? Mat.BEDROCK : Mat.DEEPSLATE);
        if (y >= -2) return t(h < 0.12 ? Mat.DEEP_ORE : Mat.DEEPSLATE);
        // the duct along x, through the middle of the plate
        int ductTop = -4, ductFloor = -8;
        if (p.lo <= ductFloor - 2 && Math.abs(z) <= 1 && y < ductTop && y > ductFloor) {
            if (y == ductTop - 1 && z == 0 && Math.floorMod(x, 6) == 0) return tag(Mat.CAGED, 0, 0);
            if (y == ductFloor + 1 && z == 1) return t(Mat.PIPE);
            if (y == ductTop - 1 && z == -1) return tag(Mat.REBAR, 0, 0);
            return AIR;
        }
        if (p.lo <= ductFloor - 2 && Math.abs(z) <= 1 && y == ductFloor) return t(Mat.GRATE);
        return t(Math.floorMod(y, 4) == 1 ? Mat.CONCRETE_LIGHT : Mat.CONCRETE);
    }

    // ---- a screen of the sky: the picture on one face, the catwalk behind -------------------------------------------

    private static int skyPanel(Piece p, int x, int y, int z) {
        // its own frame: the face at 0 (looking down into the dish, as it hung), the back at 1, ribs at 2, a catwalk on top
        int ly = p.flip ? 3 - y : y;
        if (ly < 0) {
            int len = p.cable(x, z, 0);
            return len > 0 && ly >= -len ? t(Mat.CABLE) : AIR;
        }
        if (ly > 4) return AIR;
        if (!p.foot(x, z, 0, 0)) return ly == 1 ? slabEdge(p, x, y, z, 0, true, -100) : AIR;
        int tx = Math.floorDiv(x + 100, 5), tz = Math.floorDiv(z + 100, 5);
        boolean seam = Math.floorMod(x, 5) == 0 || Math.floorMod(z, 5) == 0;
        if (ly == 0) {
            if (seam) return t(Mat.SKY_DEAD);
            double h = BeyondPlan.hash(p.seed ^ 0x5C2EL, tx, tz);
            if (h < 0.06) return AIR;
            if (h < 0.2) return t(Mat.SKY_GLASS);
            if (h < 0.3) return tag(Mat.SKY_OTHER, 0, (int) (BeyondPlan.hash(p.seed, tx, tz) * 3));
            // the sky it showed, its clouds
            double c = vnoise(p.seed ^ 0xC10DL, x / 4.5 + z * 0.37) * 0.6 + vnoise(p.seed ^ 0xC10EL, z / 3.5 - x * 0.21) * 0.4;
            return t(c > 0.62 ? Mat.CLOUD : Mat.SKY);
        }
        if (ly == 1) return t(Mat.CONCRETE);
        if (ly == 2) return seam ? t(Mat.CONCRETE_LIGHT) : AIR;
        // the catwalk along the back, with its rail
        if (ly == 3 && Math.abs(z) <= 1 && Math.floorMod(x, 5) != 0) return t(Mat.GRATE);
        if (ly == 3 && Math.abs(z) <= 1) return t(Mat.CONCRETE_LIGHT);
        if (ly == 4 && Math.abs(z) == 1 && p.foot(x, z, 0, 1)) return tag(Mat.REBAR, 0, 0);
        return AIR;
    }

    // ---- a stretch of the great wall --------------------------------------------------------------------------------

    private static int wall(Piece p, int x, int y, int z) {
        // its face at +z (toward the dish's middle: the wall's painted side), the plain back at -z
        if (z < -2 || z > 3) return AIR;
        int topAt = p.hi - (int) Math.floor(p.tear * 2.2 * p.noise(0x70FL, x / 2.5)), botAt = p.lo + (int) Math.floor(p.tear * 1.8 * p.noise(0xB07L, x / 2.0));
        if (y > topAt || y < botAt) return AIR;
        if (x > p.hw - p.inset(0, y, 0) || x < -p.hw + p.inset(1, y, 0)) {
            // the bars that ran through it stick out of the break
            if (z != 0 || Math.floorMod(y, 3) != 0) return AIR;
            int edge = x > 0 ? p.hw - p.inset(0, y, 0) : -p.hw + p.inset(1, y, 0);
            int len = (int) (BeyondPlan.hash(p.seed ^ 0xBA3L, y, x > 0 ? 1 : 0) * 4);
            return Math.abs(x - edge) <= len ? tag(Mat.REBAR, 0, 0) : AIR;
        }
        int u = Math.floorMod(x, 8), row = Math.floorMod(y, 12);
        boolean fin = u < 2;
        if (z == 3) {
            // the fins stand proud of the face, and a ledge runs along under each band
            if (fin) return wallPart(p, x, y, W_PILASTER);
            if (row == 2) return wallPart(p, x, y, W_LEDGE);
            return AIR;
        }
        if (z == 2) {
            if (fin) return wallPart(p, x, y, W_PILASTER);
            if (row <= 1) return wallPart(p, x, y, W_BAND);
            if (u >= 3 && u <= 6 && row >= 5 && row <= 7) return wallPart(p, x, y, W_LOUVRE);
            if (u == 4 && row == 9) return wallPart(p, x, y, W_LAMP);
            if (u == 4 && row == 10) return wallPart(p, x, y, W_PIPE);
            double s = p.noise(0x57A1L + x, y / 3.0);
            if (u == 4 && row < 9 && row > 7 - (int) (s * 6)) return wallPart(p, x, y, W_RUST);
            if (s < 0.18) return wallPart(p, x, y, W_SPALL);
            if (s > 0.85) return wallPart(p, x, y, W_DAMP);
            return wallPart(p, x, y, BeyondPlan.hash(p.seed ^ 0x57AL, x, y) < 0.08 ? W_STAIN : W_CONCRETE);
        }
        if (z == -2) return t(Math.floorMod(x, 6) == 0 ? Mat.CONCRETE_LIGHT : Mat.CONCRETE);
        return t(Mat.CONCRETE);
    }

    private static int wallPart(Piece p, int x, int y, int part) {
        return tag(Mat.WALL_FACE, 0, part);
    }

    // ---- the Backrooms levels: rooms cut straight out of a level's own plan -----------------------------------------

    /** Marks a tag as a level's own tile ({@link BeyondPlan.Fill#ROOMS}) rather than a {@link Mat}. */
    static final int ROOMS = 1 << 30;

    private static final Map<String, LevelPlan> PLANS = new ConcurrentHashMap<>();

    /** The level a piece was torn from, drawn from the dark between's own seed. */
    static LevelPlan plan(Debris kind) {
        return PLANS.computeIfAbsent(kind.level, id -> switch (id) {
            case "parkade" -> new ParkadeLevel(BeyondMap.SEED);
            case "boiler_rooms" -> new BoilerLevel(BeyondMap.SEED);
            case "pool_rooms" -> new PoolLevel(BeyondMap.SEED);
            case "mall" -> new MallLevel(BeyondMap.SEED);
            case "hotel" -> new HotelLevel(BeyondMap.SEED);
            case "school" -> new SchoolLevel(BeyondMap.SEED);
            case "library" -> new LibraryLevel(BeyondMap.SEED);
            default -> new BackroomsLayout(BeyondMap.SEED);
        });
    }

    /**
     * The block of a level a piece was cut from: a storey (or two) of it somewhere far out in the level, its floor at
     * local y 0. {@code ceil1} is the first storey's ceiling, {@code floor2} the second's floor (-1: one storey),
     * {@code top} the highest ceiling.
     */
    static final class Rooms {
        final int floor, ceil1, floor2, top, rx, rz, rows;
        final int[] tiles;

        Rooms(int floor, int ceil1, int floor2, int top, int rx, int rz, int[] tiles) {
            this.floor = floor;
            this.ceil1 = ceil1;
            this.floor2 = floor2;
            this.top = top;
            this.rx = rx;
            this.rz = rz;
            this.rows = top + 4;
            this.tiles = tiles;
        }

        /** The level's tile at (x, y, z) of the piece's own frame. */
        int tile(int x, int y, int z) {
            int ix = x + rx, iz = z + rz, iy = y + 2;
            if (ix < 0 || iz < 0 || ix > 2 * rx || iz > 2 * rz || iy < 0 || iy >= rows) return Tile.AIR;
            return tiles[(ix * (2 * rz + 1) + iz) * rows + iy];
        }

        static Rooms cut(Piece p) {
            LevelPlan plan = plan(p.kind);
            SeededRandom rng = new SeededRandom(Seeds.combine(p.seed, 0x400B5L));
            int ox = rng.nextInt(-200000, 200000), oz = rng.nextInt(-200000, 200000);
            int rx = p.hw + 4, rz = p.hd + 4, w = 2 * rx + 1, d = 2 * rz + 1, h = plan.height();
            int[] all = new int[w * d * h];
            plan.fill(ox - rx, oz - rz, w, d, Epochs.NONE, (x, y, z, tile) -> {
                if (y >= 0 && y < h) all[((x - ox + rx) * d + (z - oz + rz)) * h + y] = tile;
            });
            // every storey of every column: which floors are common enough to cut along
            Map<Integer, Integer> floors = new HashMap<>();
            Map<Long, Integer> ceilings = new HashMap<>();
            int columns = 0;
            for (int i = 0; i < w; i += 2) {
                for (int j = 0; j < d; j += 2) {
                    columns++;
                    int o = (i * d + j) * h;
                    for (int y = 0; y + 1 < h; y++) {
                        if (Tile.kind(all[o + y]) == Tile.AIR || Tile.kind(all[o + y + 1]) != Tile.AIR) continue;
                        int c = y + 2;
                        while (c < h && Tile.kind(all[o + c]) == Tile.AIR) c++;
                        if (c >= h) break;
                        if (c - y >= 3 && c - y <= 16) {
                            floors.merge(y, 1, Integer::sum);
                            ceilings.merge((long) y << 32 | c, 1, Integer::sum);
                        }
                        y = c - 1;
                    }
                }
            }
            java.util.List<Integer> common = new java.util.ArrayList<>();
            for (Map.Entry<Integer, Integer> e : floors.entrySet()) if (e.getValue() * 6 >= columns) common.add(e.getKey());
            java.util.Collections.sort(common);
            int floor = common.isEmpty() ? 0 : common.get(rng.nextInt(common.size()));
            int ceil1 = ceilingOf(ceilings, floor, Math.min(h - 1, floor + 5)) - floor;
            int floor2 = -1, top = Math.min(ceil1, 15);
            if (!p.stop && rng.chance(0.4)) {
                for (int f2 : common) {
                    int up = f2 - floor;
                    if (up < ceil1 || up > ceil1 + 3) continue;
                    int c2 = ceilingOf(ceilings, f2, -1) - floor;
                    if (c2 > up + 2 && c2 <= 15) {
                        floor2 = up;
                        top = c2;
                    }
                    break;
                }
            }
            int rows = top + 4;
            int[] out = new int[w * d * rows];
            for (int i = 0; i < w; i++) {
                for (int j = 0; j < d; j++) {
                    for (int r = 0; r < rows; r++) {
                        int y = floor - 2 + r;
                        int tile = y < 0 ? Tile.FILLER : y >= h ? Tile.AIR : all[(i * d + j) * h + y];
                        out[(i * d + j) * rows + r] = safe(tile);
                    }
                }
            }
            return new Rooms(floor, ceil1, floor2, top, rx, rz, out);
        }

        private static int ceilingOf(Map<Long, Integer> ceilings, int floor, int fallback) {
            int best = fallback, n = 0;
            for (Map.Entry<Long, Integer> e : ceilings.entrySet()) {
                if ((int) (e.getKey() >> 32) == floor && e.getValue() > n) {
                    n = e.getValue();
                    best = (int) (long) e.getKey();
                }
            }
            return best;
        }

        /** Out here no door leads anywhere: a door that was a way out, or on to another level, is only a door. */
        private static int safe(int tile) {
            int k = Tile.kind(tile);
            if (k == Tile.DOOR_LOWER || k == Tile.DOOR_UPPER) return Tile.of(k, Tile.variant(tile) & ~(4 | 64));
            return tile;
        }
    }

    private static int rooms(Piece p, int x, int y, int z) {
        Rooms r = p.rooms();
        // the slab it stood on, broken off with its bars out, cables hanging under it
        if (y < -2) return slabEdge(p, x, y, z, 0, false, -2);
        if (y > r.top + 1) return AIR;
        int tile = r.tile(x, y, z);
        if (y <= 0) {
            if (y == -2) return p.foot(x, z, 0, 1) ? room(tile) : AIR;
            if (p.foot(x, z, 0, 0)) return room(tile);
            return y == -1 ? slabEdge(p, x, y, z, 0, true, -100) : AIR;
        }
        if (y >= r.top) {
            // the roof, ripped off in patches
            if (p.stop || !roofKept(p, x, z)) return AIR;
            return p.foot(x, z, 6, 2 + storeyInset(p, 1)) ? room(tile) : y == r.top ? slabEdge(p, x, y, z, 6, true, -100) : AIR;
        }
        if (r.floor2 >= 0 && y >= r.ceil1 && y <= r.floor2) {
            // the slab between the storeys
            return p.foot(x, z, 2, 1) ? room(tile) : y == r.floor2 ? slabEdge(p, x, y, z, 2, true, -100) : AIR;
        }
        int k = r.floor2 >= 0 && y > r.floor2 ? 1 : 0, base = k == 0 ? 0 : r.floor2, ceil = k == 0 ? r.ceil1 : r.top;
        if (p.stop && y >= 4) return AIR;
        int in = k == 0 ? 0 : 1 + storeyInset(p, 1);
        int band = 1 + k * 4 + (y - base) / 2;
        if (!p.foot(x, z, band, in)) return AIR;
        // near the tear the walls stand to broken heights
        if (!p.foot(x, z, 1 + k * 4, in + 2)) {
            int stub = (int) Math.floor((ceil - base) * 1.2 * vnoise(p.seed ^ (0x5708L + k), (x * 0.7 + z * 0.45) / 2.0));
            if (y - base > stub) return AIR;
        }
        return room(tile);
    }

    private static int room(int tile) {
        return Tile.kind(tile) == Tile.AIR ? AIR : tile | ROOMS;
    }

    /** Each storey up is torn a little further in. */
    private static int storeyInset(Piece p, int k) {
        if (k <= 0) return 0;
        return k + (int) (BeyondPlan.hash(p.seed ^ 0x5707L, k, 0) * 3);
    }

    private static boolean roofKept(Piece p, int x, int z) {
        return vnoise(p.seed ^ 0x2007L, x / 3.0 + z * 0.61) * 0.5 + vnoise(p.seed ^ 0x2008L, z / 3.0 - x * 0.43) * 0.5 > 0.42;
    }

    // ---- a shell of the Annex --------------------------------------------------------------------------------------

    private static int annex(Piece p, int x, int y, int z) {
        double R = Math.max(p.hw, p.hd) * 1.35;
        int ly = p.flip ? -y : y;
        double d = Math.sqrt(x * x + z * z + (ly + R - 3) * (ly + R - 3));
        if (!p.foot(x, z, 0, 0)) return AIR;
        if (d > R - 1.6 && d <= R + 0.6) {
            if (d > R - 0.5) {
                if (BeyondPlan.hash3(p.seed ^ 0x1A7L, x >> 1, ly >> 1, z >> 1) < 0.2) return AIR;
                if (Math.abs(x) <= 0 || Math.abs(z) <= 0 || Math.abs(x - z) <= 0) return tag(Mat.CONDUIT, 0, 1);
                return t(Mat.LATTICE);
            }
            return t(BeyondPlan.hash3(p.seed ^ 0x1A8L, x, ly, z) < 0.15 ? Mat.PLATING : Mat.COMB);
        }
        // chitin clings under the shell and drips from it
        if (d <= R - 1.6 && d > R - 3.2 && BeyondPlan.hash3(p.seed ^ 0xC417L, x >> 1, ly >> 1, z >> 1) < 0.35) return t(Mat.CHITIN);
        if (d > R + 0.6 && Math.floorMod(x, 3) == 0 && Math.floorMod(z, 3) == 0) {
            double len = 1 + BeyondPlan.hash(p.seed ^ 0x7A0L, x, z) * 4;
            if (d <= R + 0.6 + len && BeyondPlan.hash(p.seed ^ 0x7A1L, x, z) < 0.3) return t(Mat.CHITIN);
        }
        return AIR;
    }

    // ---- noise ------------------------------------------------------------------------------------------------------

    /** Smooth value noise along a line, in [0, 1]. */
    static double vnoise(long seed, double t) {
        int i = (int) Math.floor(t);
        double f = t - i, s = f * f * (3 - 2 * f);
        double v0 = BeyondPlan.hash(seed, i, 0), v1 = BeyondPlan.hash(seed, i + 1, 0);
        return v0 + (v1 - v0) * s;
    }

    private static double sq(double v) {
        return v * v;
    }

    static long key(int x, int y, int z) {
        return ((long) (x & 0xFFFF) << 32) | ((long) (y & 0xFFFF) << 16) | (z & 0xFFFF);
    }
}
