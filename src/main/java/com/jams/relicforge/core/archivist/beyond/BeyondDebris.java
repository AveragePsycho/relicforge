package com.jams.relicforge.core.archivist.beyond;

import com.jams.relicforge.core.archivist.beyond.BeyondMap.Debris;
import com.jams.relicforge.core.archivist.beyond.BeyondMap.Island;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.HashMap;
import java.util.Map;

/**
 * The debris out here, each piece a part of the Premises the Archivist tore loose when it broke in (Act 2; Jams,
 * 2026-10-17: "torn from the superstructure"). Every piece is a cut through something you know: a core of the grounds
 * down to the floor plate it stood on, the plate itself with a service duct through it, a curved screen of the sky with
 * its catwalk behind, a stretch of the great wall, office floors, a parkade deck, a pool hall, a hotel corridor, a
 * boiler room's pipes, a shell of the Annex. Torn edges are ragged and differ floor by floor, slabs run out past the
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
        CACTUS(0x557A2E), LOG(0x6B5132), LEAVES(0x3E6E2C),
        // structure
        CONCRETE(0x6C6F72), CONCRETE_LIGHT(0x8F9091), SMOOTH(0x9E9E9E), REBAR(0x6E5446), CABLE(0x3A3D44), PAINT(0xE0B030),
        BEAM(0x48484E),
        // the Backrooms floors
        CARPET(0x9A8A52), WALLPAPER(0xC8B870), CEILING(0xD8D2B8), PANEL(0xF2F4F0), SODIUM(0xF0A040), CAGED(0xE8C878),
        SCONCE(0xF0C070), PARTITION(0x9A9DA2), DESK(0x8A6A48), CHAIR(0x3A3C40), MONITOR(0x2A2C30), PARKADE(0xA09A90),
        WET_TILE(0xE6EEF0), POOL_LIGHT(0xD8F4FF), WATER(0x3A6AD0), GLASS(0xC8DDE6), QUARTZ(0xECE6DE), PLANKS(0x4A3220),
        RUNNER(0x8E2A2A), DOOR(0x5A3E26), BED(0xC84040), GRATE(0x5A5C60), PIPE(0x5E9C88),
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

        /** Whether its facing bits are a way it looks (0 south, 1 west, 2 north, 3 east), turned with the piece. */
        boolean facing() {
            return switch (this) {
                case DESK, CHAIR, MONITOR, PARKADE, POOL_LIGHT, SCONCE, DOOR, BED -> true;
                default -> false;
            };
        }

        /** Whether its facing bit is an axis (0 runs along x, 1 along z), swapped by a quarter turn. */
        boolean axial() {
            return this == WALLPAPER || this == PARTITION || this == REBAR;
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

    /** Which way it looks (0 south, 1 west, 2 north, 3 east), or its axis (0 x, 1 z), already turned into the world. */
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
        /** What stands on it (trees, cacti), by local key. */
        final Map<Long, Integer> props = new HashMap<>();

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
                    tear0 = Math.max(1, tear0 - 1);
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
                case OFFICE, HOTEL -> {
                    storeys0 = rng.chance(0.35) ? 1 : rng.chance(0.75) ? 2 : 3;
                    cell0 = kind == Debris.HOTEL ? 5 : rng.nextInt(6, 8);
                    lo0 = -2;
                    hi0 = storeys0 * pitch0;
                    ta = rng.nextDouble(-0.12, 0.12);
                    tb = rng.nextDouble(-0.12, 0.12);
                    if (kind == Debris.HOTEL) {
                        // a corridor runs along x: long and narrow
                        w0 = r;
                        d0 = 8;
                    }
                }
                case PARKADE -> {
                    pitch0 = 5;
                    storeys0 = stop ? 1 : rng.chance(0.5) ? 1 : 2;
                    lo0 = -2;
                    hi0 = storeys0 * pitch0;
                    if (!stop) {
                        ta = rng.nextDouble(-0.1, 0.1);
                        tb = rng.nextDouble(-0.1, 0.1);
                    }
                }
                case POOL -> {
                    lo0 = -6;
                    hi0 = stop ? 1 : 6;
                    bite0 = -1;
                }
                case BOILER -> {
                    lo0 = -7;
                    hi0 = 9;
                    ta = rng.nextDouble(-0.2, 0.2);
                    tb = rng.nextDouble(-0.2, 0.2);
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
            q = rng.nextInt(0, 3);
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

        /** A facing or axis in its own frame, as the world sees it. */
        int turn(Mat m, int f) {
            if (m.facing()) return (f + q) & 3;
            if (m.axial()) return (q & 1) == 0 ? f : f ^ 1;
            return f;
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
            case OFFICE -> office(p, x, y, z);
            case PARKADE -> parkade(p, x, y, z);
            case POOL -> pool(p, x, y, z);
            case HOTEL -> hotel(p, x, y, z);
            case BOILER -> boiler(p, x, y, z);
            case ANNEX -> annex(p, x, y, z);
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

    // ---- the grounds: a core of the land, down to the floor plate it stood on ----------------------------------------

    /** 0 meadow, 1 woods, 2 snow, 3 sand. */
    private static int biome(Piece p) {
        return (int) Math.floorMod(Seeds.mix(p.seed ^ 0xB10E), 4L);
    }

    private static boolean groundsFoot(Piece p, int x, int z, int extra) {
        // round-ish, as the land was dug, but cut straight where the plate under it broke
        double a = Math.atan2(z, x);
        double rx = x / (double) p.hw, rz = z / (double) p.hd;
        double rho = Math.sqrt(rx * rx + rz * rz);
        double e = 0.86 + 0.28 * BeyondPlan.loop(a, 7, p.seed) - extra * 0.07;
        if (rho > e) return false;
        return p.foot(x, z, 0, extra);
    }

    private static int surfaceY(Piece p, int x, int z) {
        double rx = x / (double) p.hw, rz = z / (double) p.hd;
        double u = Math.min(1, Math.sqrt(rx * rx + rz * rz));
        return (int) Math.floor(2.4 * (1 - u * u) + 0.9 * BeyondPlan.hash(p.seed ^ 0x5L, x, z));
    }

    private static int grounds(Piece p, int x, int y, int z) {
        Integer prop = p.props.get(key(x, y, z));
        if (prop != null) return prop;
        int bio = biome(p);
        int plate = p.lo + 1;
        if (y <= plate) {
            if (y < p.lo) return slabEdge(p, x, y, z, 0, false, p.lo);
            if (groundsFoot(p, x, z, 0)) return t(y == p.lo ? Mat.CONCRETE : Mat.CONCRETE_LIGHT);
            return slabEdge(p, x, y, z, 0, true, p.lo);
        }
        int top = surfaceY(p, x, z);
        if (y > top) return y == top + 1 && groundsFoot(p, x, z, 0) ? cover(p, bio, x, z) : AIR;
        int down = top - y;
        if (!groundsFoot(p, x, z, taper(down))) {
            // the earth overhangs the stone under it: roots hang out of its underside
            if (down >= 4 && down <= 5 && groundsFoot(p, x, z, taper(down - 1)) && BeyondPlan.hash3(p.seed ^ 0x2007L, x, y, z) < 0.5)
                return t(Mat.ROOTS);
            return AIR;
        }
        double h = BeyondPlan.hash3(p.seed ^ 0x0E5L, x, y, z);
        int span = top - plate;
        boolean deep = y < plate + Math.max(2, span * 0.35);
        if (y == plate + 1) return t(h < 0.7 ? Mat.BEDROCK : Mat.DEEPSLATE);
        if (down == 0) {
            return switch (bio) {
                case 1 -> t(h < 0.3 ? Mat.PODZOL : Mat.GRASS);
                case 2 -> t(Mat.SNOW_BLOCK);
                case 3 -> t(Mat.SAND);
                default -> t(Mat.GRASS);
            };
        }
        if (bio == 3 && down <= 5) return t(down <= 2 ? Mat.SAND : Mat.SANDSTONE);
        if (down <= 3) return t(Mat.DIRT);
        if (deep) return h < 0.03 ? tag(Mat.DEEP_ORE, 0, (int) (h * 100)) : t(Mat.DEEPSLATE);
        if (h < 0.035) return tag(Mat.ORE, 0, (int) (h * 100));
        return t(BeyondPlan.hash3(p.seed ^ 0xA2DL, x >> 1, y >> 1, z >> 1) < 0.15 ? Mat.ANDESITE : Mat.STONE);
    }

    /** The land narrows toward the plate below its earth, so the earth overhangs. */
    private static int taper(int down) {
        return down <= 3 ? 0 : 1 + (int) ((down - 4) * 0.2);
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

    /** Trees on the land (or cacti on sand). */
    private static void plant(Piece p, SeededRandom rng) {
        int bio = biome(p);
        int count = p.stop ? rng.nextInt(0, 1) : p.hw >= 8 ? rng.nextInt(1, bio == 1 ? 5 : 3) : rng.nextInt(0, 1);
        int species = bio == 2 ? 2 : bio == 1 ? rng.nextInt(0, 2) : 0;
        for (int k = 0; k < count; k++) {
            int x = (int) Math.round(rng.nextDouble(-0.5, 0.5) * p.hw), z = (int) Math.round(rng.nextDouble(-0.5, 0.5) * p.hd);
            if (!groundsFoot(p, x, z, 2)) continue;
            int base = surfaceY(p, x, z) + 1;
            if (bio == 3) {
                int h = rng.nextInt(1, 3);
                for (int y = 0; y < h; y++) p.props.put(key(x, base + y, z), t(Mat.CACTUS));
                continue;
            }
            int h = species == 2 ? rng.nextInt(6, 8) : rng.nextInt(4, 6);
            for (int y = 0; y < h; y++) p.props.put(key(x, base + y, z), tag(Mat.LOG, 0, species));
            int cy = base + h - 1;
            for (int lx = -2; lx <= 2; lx++)
                for (int ly = -3; ly <= 2; ly++)
                    for (int lz = -2; lz <= 2; lz++) {
                        if (lx == 0 && lz == 0 && ly <= 0) continue;
                        double q = species == 2 ? (lx * lx + lz * lz) * (1.0 + (ly + 3) * 0.35) + Math.max(0, ly) * 2 : lx * lx + ly * ly * 1.6 + lz * lz;
                        if (species != 2 && ly < -1) continue;
                        if (q <= 5.2 && BeyondPlan.hash3(p.seed ^ k, lx, ly, lz) < 0.9)
                            p.props.putIfAbsent(key(x + lx, cy + ly, z + lz), tag(Mat.LEAVES, 0, species));
                    }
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

    // ---- Backrooms floors: office, parkade, hotel ------------------------------------------------------------------

    /** Which storey a y is on (its floor at storey * pitch), or -1 for the slab under the lowest. */
    private static int storeyOf(Piece p, int y) {
        return Math.floorDiv(y, p.pitch);
    }

    /** Each storey up is torn a little further in. */
    private static int storeyInset(Piece p, int k) {
        if (k <= 0) return 0;
        return k + (int) (BeyondPlan.hash(p.seed ^ 0x5707L, k, 0) * 3);
    }

    private static int office(Piece p, int x, int y, int z) {
        int k = storeyOf(p, y), rel = y - k * p.pitch;
        if (k < 0) {
            // under the lowest floor: its slab, and the ceiling of the floor that was below it
            if (y == -1) return p.foot(x, z, 0, 0) ? t(Mat.CONCRETE) : slabEdge(p, x, y, z, 0, true, -2);
            if (y == -2 && p.foot(x, z, 0, 1)) return ceiling(p, x, z);
            return y < -2 ? slabEdge(p, x, y, z, 0, false, -2) : AIR;
        }
        if (k >= p.storeys) return AIR;
        int in = storeyInset(p, k);
        boolean top = k == p.storeys - 1;
        if (rel == p.pitch - 1) {
            // the slab over this storey (the next one's floor)
            if (top && !roofKept(p, x, z)) return AIR;
            return p.foot(x, z, k, in) ? t(Mat.CONCRETE) : top ? AIR : slabEdge(p, x, y, z, k, true, -100);
        }
        if (!p.foot(x, z, k, in)) return rel == 0 ? slabEdge(p, x, y, z, k, true, -100) : AIR;
        if (rel == 0) return tag(Mat.CARPET, 0, carpetDamp(p, x, z));
        if (rel == p.pitch - 2) {
            if (top && !roofKept(p, x, z)) return AIR;
            return p.foot(x, z, k, in + 1) ? ceiling(p, x, z) : AIR;
        }
        // the rooms: walls on a grid, doorways in them, some still furnished; walls stop short of the tear
        if (!p.foot(x, z, k, in + 1)) return AIR;
        int c = p.cell, ox = (int) (p.seed & 7), oz = (int) ((p.seed >> 3) & 7);
        int gx = Math.floorMod(x + ox, c), gz = Math.floorMod(z + oz, c);
        if (gx == 0 || gz == 0) {
            boolean alongX = gz == 0 && gx != 0;
            int along = alongX ? gx : gz;
            if (along == c / 2 && rel <= 2) return AIR;
            if (gx == 0 && gz == 0 || BeyondPlan.hash(p.seed ^ 0xD00L ^ k, Math.floorDiv(x + ox, c), Math.floorDiv(z + oz, c)) > 0.12)
                return tag(Mat.WALLPAPER, alongX ? 0 : 1, p.style);
            return AIR;
        }
        if (rel == 1 || rel == 2) {
            int room = (int) (BeyondPlan.hash(p.seed ^ 0xF0AL ^ k, Math.floorDiv(x + ox, c), Math.floorDiv(z + oz, c)) * 100);
            if (room < 45) {
                // a desk and its chair, a partition behind
                if (gx == 2 && gz == 2) return rel == 1 ? tag(Mat.DESK, 0, 0) : tag(Mat.MONITOR, 0, room % 3 == 0 ? 1 : 0);
                if (gx == 2 && gz == 3 && rel == 1) return tag(Mat.CHAIR, 2, 0);
                if (gz == 1 && gx >= 1 && gx <= 3 && rel == 1) return tag(Mat.PARTITION, 0, 0);
            }
        }
        return AIR;
    }

    private static boolean roofKept(Piece p, int x, int z) {
        return vnoise(p.seed ^ 0x2007L, x / 3.0 + z * 0.61) * 0.5 + vnoise(p.seed ^ 0x2008L, z / 3.0 - x * 0.43) * 0.5 > 0.42;
    }

    private static int carpetDamp(Piece p, int x, int z) {
        double h = vnoise(p.seed ^ 0xDA3FL, x / 3.0 + z * 0.7);
        return h > 0.8 ? 2 : h > 0.62 ? 1 : 0;
    }

    private static int ceiling(Piece p, int x, int z) {
        if (Math.floorMod(x, 3) == 1 && Math.floorMod(z, 4) == 2) {
            double h = BeyondPlan.hash(p.seed ^ 0x9A4EL, x, z);
            if (h < 0.15) return AIR;
            return tag(Mat.PANEL, 0, h < 0.4 ? 1 : 0);
        }
        double h = BeyondPlan.hash(p.seed ^ 0xCE11L, x, z);
        // 0 plain, 1 stained, 2 missing, 3 vent
        return h < 0.1 ? AIR : tag(Mat.CEILING, 0, h < 0.25 ? 1 : h < 0.28 ? 3 : 0);
    }

    private static int parkade(Piece p, int x, int y, int z) {
        int k = storeyOf(p, y), rel = y - k * p.pitch;
        if (k < 0) {
            if (y == -1) return p.foot(x, z, 0, 0) ? t(Mat.CONCRETE) : slabEdge(p, x, y, z, 0, true, -1);
            // the deck below's lamps hang under the slab
            if (y == -2 && Math.floorMod(x, 6) == 3 && Math.floorMod(z, 6) == 3 && p.foot(x, z, 0, 1)) return tag(Mat.SODIUM, 0, 0);
            return y < -1 ? slabEdge(p, x, y, z, 0, false, -1) : AIR;
        }
        if (k >= p.storeys) return AIR;
        int in = storeyInset(p, k);
        boolean top = k == p.storeys - 1;
        boolean roof = top && (p.stop || p.storeys == 1 || BeyondPlan.hash(p.seed, 0x7, 0) < 0.5);
        if (rel == p.pitch - 1) {
            if (roof) return AIR;
            return p.foot(x, z, k, in + 1) ? t(Mat.CONCRETE) : top ? AIR : slabEdge(p, x, y, z, k, true, -100);
        }
        if (!p.foot(x, z, k, in)) return rel == 0 ? slabEdge(p, x, y, z, k, true, -100) : AIR;
        int az = Math.abs(z);
        boolean column = Math.floorMod(x, 9) == 0 && (az == 8 || az == 3) && !roof;
        if (rel == 0) {
            // an aisle down the middle with its dashed line, bays either side
            if (az == 0 && Math.floorMod(x, 4) < 2) return tag(Mat.PAINT, 0, 0);
            if (az >= 3 && az <= 7 && Math.floorMod(x, 3) == 0) return tag(Mat.PAINT, 0, 1);
            return t(Mat.SMOOTH);
        }
        if (column && rel < p.pitch - 1) return t(Mat.CONCRETE_LIGHT);
        if (!p.foot(x, z, k, in + 1)) return AIR;
        if (rel == 1) {
            if (az == 7 && Math.floorMod(x, 3) == 1) return tag(Mat.PARKADE, z > 0 ? 2 : 0, 0);
            double h = BeyondPlan.hash(p.seed ^ 0xC0E1L ^ k, x, z);
            if (az <= 2 && h < 0.02) return tag(Mat.PARKADE, 0, 1);
            if (az == 2 && Math.floorMod(x, 9) == 1 && h < 0.4) return tag(Mat.PARKADE, z > 0 ? 2 : 0, 2);
            if (roof && az == 8 && Math.floorMod(x, 9) == 4) return tag(Mat.REBAR, 0, 1);
        }
        if (rel == 2 && roof && az == 8 && Math.floorMod(x, 9) == 4) return tag(Mat.REBAR, 0, 1);
        if (rel == 3) {
            if (roof && az == 8 && Math.floorMod(x, 9) == 4) return tag(Mat.SODIUM, 0, 0);
            if (!roof && Math.floorMod(x, 6) == 3 && (az == 0 || az == 5)) return tag(Mat.SODIUM, 0, 0);
            if (!roof && az == 0 && Math.floorMod(x, 18) == 9) return tag(Mat.PARKADE, 1, 9);
        }
        return AIR;
    }

    private static int hotel(Piece p, int x, int y, int z) {
        int k = storeyOf(p, y), rel = y - k * p.pitch;
        if (k < 0) {
            if (y == -1) return p.foot(x, z, 0, 0) ? t(Mat.CONCRETE) : slabEdge(p, x, y, z, 0, true, -2);
            if (y == -2 && p.foot(x, z, 0, 1)) return tag(Mat.PAINT, 0, 1);
            return y < -2 ? slabEdge(p, x, y, z, 0, false, -2) : AIR;
        }
        if (k >= p.storeys) return AIR;
        int in = storeyInset(p, k);
        boolean top = k == p.storeys - 1;
        if (rel == p.pitch - 1) {
            if (top && !roofKept(p, x, z)) return AIR;
            return p.foot(x, z, k, in + 1) ? t(Mat.CONCRETE) : top ? AIR : slabEdge(p, x, y, z, k, true, -100);
        }
        if (!p.foot(x, z, k, in)) return rel == 0 ? slabEdge(p, x, y, z, k, true, -100) : AIR;
        int az = Math.abs(z), side = z > 0 ? 0 : 2; // the way a thing on this side faces, back toward the corridor
        int u = Math.floorMod(x, p.cell);
        if (rel == 0) return t(Mat.PLANKS);
        if (rel == p.pitch - 2) {
            if (top && !roofKept(p, x, z)) return AIR;
            return p.foot(x, z, k, in + 1) ? tag(Mat.PAINT, 0, 1) : AIR;
        }
        if (!p.foot(x, z, k, in + 1)) return AIR;
        // the corridor: a runner down it, sconces on its walls; rooms off it either side, a bed in each
        if (az <= 1) {
            if (rel == 1) return t(Mat.RUNNER);
            if (rel == 3 && az == 0 && u == 0) return tag(Mat.CAGED, 0, 0);
            return AIR;
        }
        if (az == 2) {
            if (u == 0 && (rel == 1 || rel == 2)) return tag(Mat.DOOR, side, rel - 1);
            if (u == 2 && rel == 2) return tag(Mat.SCONCE, (side + 2) & 3, 0);
            return tag(Mat.WALLPAPER, 0, p.style);
        }
        if (az >= 8) return az == 8 ? tag(Mat.WALLPAPER, 0, p.style) : AIR;
        if (u == 3) return tag(Mat.WALLPAPER, 1, p.style);
        if (rel == 1 && u == 0 && (az == 6 || az == 7)) return tag(Mat.BED, side, az == 7 ? 1 : 0);
        if (rel == 1 && u == 1 && az == 7) return tag(Mat.DESK, side, 0);
        return AIR;
    }

    // ---- the pool hall ---------------------------------------------------------------------------------------------

    private static int pool(Piece p, int x, int y, int z) {
        int a = Math.max(2, p.hw - p.tear * 2 - 3), c = Math.max(2, p.hd - p.tear * 2 - 3);
        int ax = Math.abs(x), az = Math.abs(z);
        if (y < p.lo) return slabEdge(p, x, y, z, 0, false, p.lo);
        if (!p.foot(x, z, 0, 0)) return y == p.lo || y == 0 ? slabEdge(p, x, y, z, 0, true, -100) : AIR;
        boolean inTub = ax <= a && az <= c, rim = ax <= a + 1 && az <= c + 1 && !inTub;
        if (y <= 0) {
            if (inTub) {
                if (y == -4) return t(Mat.WET_TILE);
                if (y >= -3) return t(Mat.WATER);
                return t(Mat.CONCRETE);
            }
            if (rim && y >= -4) {
                if (y == -2 && (ax == a + 1 ? Math.floorMod(z, 3) == 0 : Math.floorMod(x, 3) == 0))
                    return tag(Mat.POOL_LIGHT, ax == a + 1 ? (x > 0 ? 1 : 3) : (z > 0 ? 2 : 0), 0);
                return t(Mat.WET_TILE);
            }
            if (y == 0) return t(Mat.WET_TILE);
            return t(Mat.CONCRETE);
        }
        if (p.stop) return AIR;
        // columns round the hall, a glazed roof between beams, kept in patches
        boolean column = Math.floorMod(x, 6) == 0 && Math.floorMod(z, 6) == 0 && !inTub && !rim;
        if (y < 5) return column && p.foot(x, z, 0, 1) ? t(Mat.QUARTZ) : AIR;
        if (y == 5 && p.foot(x, z, 0, 1) && roofKept(p, x, z))
            return Math.floorMod(x, 6) == 0 || Math.floorMod(z, 6) == 0 ? tag(Mat.PAINT, 0, 1) : t(Mat.GLASS);
        return AIR;
    }

    // ---- a boiler room's pipes and frame ---------------------------------------------------------------------------

    private static int boiler(Piece p, int x, int y, int z) {
        boolean foot = p.foot(x, z, 0, 0);
        // two great pipes along it, flanged; one going up through the deck
        for (int i = 0; i < 2; i++) {
            double pz = i == 0 ? -3 : 3, py = i == 0 ? 3 : 2, r = i == 0 ? 1.6 : 1.2;
            double d = Math.hypot(z - pz, y - py);
            if (Math.abs(x) <= p.hw - p.inset(i, (int) pz, 0) && d <= r + (Math.floorMod(x, 6) == 0 ? 0.6 : 0))
                return Math.floorMod(x, 6) == 0 ? t(Mat.BEAM) : tag(Mat.PIPE, 0, i);
        }
        if (Math.hypot(x - 2, z) <= 1.1 && y >= p.lo + 1 && y <= p.hi - 1 && foot) return tag(Mat.PIPE, 0, 2);
        if (!foot) return y == 0 || y == -2 ? slabEdge(p, x, y, z, 0, y == -2, -100) : AIR;
        if (y == 0) return t(Mat.GRATE);
        if (y == -2) return t(Math.floorMod(x, 4) == 0 || Math.floorMod(z, 4) == 0 ? Mat.BEAM : Mat.CONCRETE);
        boolean post = Math.floorMod(x, 8) == 0 && Math.floorMod(z, 8) == 4;
        if (post && y >= p.lo + 2 && y <= 7) return t(Mat.BEAM);
        if (y == 7 && Math.floorMod(z, 8) == 4 && p.foot(x, z, 0, 1)) return t(Mat.BEAM);
        if (y == 6 && Math.floorMod(z, 8) == 4 && Math.floorMod(x, 8) == 4) return tag(Mat.CAGED, 0, 0);
        if (y == 1 && Math.abs(z) == p.hd - 1 && p.foot(x, z, 0, 0) && !p.foot(x, z, 0, -1)) return tag(Mat.REBAR, 0, 0);
        if (y < -2 && y >= -2 - p.cable(x, z, 0)) return t(Mat.CABLE);
        return AIR;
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
