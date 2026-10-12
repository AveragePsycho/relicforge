package com.jams.relicforge.core.blight;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;

/**
 * A Hegemon's hall, the Crucible (part 3, section 7): built like the Throne ({@link ThronePlan}: a hexagonal hall,
 * nested hex rings in its floor, ribbed walls, a terraced ceiling with spiral arms) but larger, darker and
 * <b>unfinished</b>. Its floor rings are lit only in broken stretches, its wall ribs stop at different heights, its
 * ceiling arms reach only part of the way in, and half-built lattice scaffolds stand round its edge. There are no
 * pillars: the Hegemon builds what stands on the floor. Lit conduits run across the floor from sockets in the wall
 * toward the middle. You come in at its west edge (the origin, an entry kept clear); the Hegemon stands in the middle.
 * Pure: positions are blocks from the origin.
 */
public final class CruciblePlan {
    private CruciblePlan() {}

    /**
     * What a block of the hall is: nothing, chitin, lit comb, open air, a scaffold's lattice, a half-block of lattice
     * (the undercroft's ramps), a lens in the wall (rf263, fired with Kernel shards), or membrane (the gallery's window).
     */
    public enum Block { NONE, SHELL, COMB, AIR, LATTICE, HALF, LENS, MEMBRANE }

    public static final int WALL = 2;
    /** Blocks round the entry nothing is ever built in (its seal stays clear). */
    public static final int ENTRY_CLEAR = 8;
    /** The floor's hex grid: columns rise from cells this far apart. */
    public static final int GRID = 8;
    /**
     * The undercroft under its floor (rf263, Jams's answer 67A): Tessellate's cells drop into it. Its floor is the
     * block at -9 (you stand at -8), its shell goes down to {@code -UNDER}; ramps climb back up to the hall.
     */
    public static final int UNDER = 10, UNDER_FLOOR = -8;
    /** The rooms west of the entry (rf263, 69A): an antechamber and, over it, a gallery looking in through membrane. */
    public static final int ROOM_X0 = -17, ROOM_X1 = -7, ROOM_Z = 6, ANTE_TOP = 6, GALLERY_Y = 8, GALLERY_TOP = 11;
    /** The stair from the antechamber up to the gallery: a shaft round a lit pillar (as a Hold's, HoldStair). */
    public static final int STAIR_X = -14, STAIR_Z = 3;
    /** Where the fallen come back (the antechamber's floor) and the hall's lenses' height. */
    public static final int[] RESPAWN = {-10, 0, -3};
    public static final int LENS_Y = 3;

    /** A half-built scaffold against the wall: a hex frame of lattice at (x, z), {@code r} across, up to {@code top}. */
    public record Scaffold(int x, int z, int r, int top, long seed) {}

    /** A conduit: its floor cells (x, z) from the wall socket in to its inner end, at {@code angle} round the middle. */
    public record Conduit(double angle, List<int[]> cells) {
        public int[] socket() {
            return cells.get(0);
        }

        public int[] inner() {
            return cells.get(cells.size() - 1);
        }

        /** Its valve (rf263): a Knot two fifths of the way in from the wall, the one place it can be cut. */
        public int[] valve() {
            return cells.get(cells.size() * 2 / 5);
        }
    }

    /**
     * @param lenses the hall's lenses (x, y, z), set in the inner face of its wall between the conduits
     * @param ramps  the angles round the middle of the ramps up out of the undercroft
     */
    public record Plan(int radius, int height, int cx, int cz, long seed, List<Scaffold> scaffolds, List<Conduit> conduits,
                       List<int[]> lenses, List<Double> ramps) {
        public double hexDistance(double x, double z) {
            return ThronePlan.hex(x - cx, z - cz);
        }

        /** The ceiling's height over (x, z): highest in the middle third, stepping down twice toward the walls. */
        public int ceiling(int x, int z) {
            double d = hexDistance(x, z) / radius;
            return d < 1 / 3.0 ? height : d < 2 / 3.0 ? height - height / 6 : height - height / 3;
        }

        /** Whether (x, z) is the hall's floor (inside its walls). */
        public boolean inside(double x, double z) {
            return hexDistance(x, z) <= radius - 0.5;
        }

        /** Whether (x, z) is by the entry, where nothing is built. */
        public boolean entry(double x, double z) {
            return Math.hypot(x, z) < ENTRY_CLEAR;
        }

        /** Whether (x, z) carries a conduit, or is beside one (within {@code margin}). */
        public boolean conduit(int x, int z, int margin) {
            for (Conduit c : conduits) {
                for (int[] p : c.cells()) if (Math.abs(p[0] - x) <= margin && Math.abs(p[1] - z) <= margin) return true;
            }
            return false;
        }

        /** Ribs round the wall: a multiple of six, about every 5 blocks. */
        public int ribs() {
            return Math.max(12, radius * 6 / 5 / 6 * 6);
        }

        /** How high wall rib {@code i} has been built (some to the ceiling, most short of it). */
        public int ribTop(int i) {
            double f = unit(seed, 0x51B0L + i);
            return (int) Math.round(height * (f < 0.3 ? 1 : 0.35 + 0.5 * f));
        }

        /** How far in ceiling arm {@code i} (of six) reaches, as a share of the radius from the wall (1: all the way). */
        public double armReach(int i) {
            return i % 3 == 0 ? 1 : 0.35 + 0.4 * unit(seed, 0xA4A5L + i);
        }

        /** Whether the floor ring through (x, z) is lit there: every 12 out, in broken stretches. */
        public boolean ring(int x, int z) {
            double d = hexDistance(x, z);
            if (Math.floorMod((int) Math.round(d), 12) != 0 || d < 6) return false;
            double theta = Math.atan2(z - cz, x - cx);
            int stretch = (int) Math.floor((theta + Math.PI) / (Math.PI * 2) * 36);
            return unit(seed, 0x7171L + stretch * 31L + Math.round(d)) < 0.45;
        }

        /** Whether (x, y, z) is open air in the antechamber. */
        public boolean antechamber(double x, double y, double z) {
            return x >= ROOM_X0 && x < ROOM_X1 + 1 && Math.abs(z) < ROOM_Z + 0.5 && y >= 0 && y < ANTE_TOP + 1;
        }

        /** Whether (x, y, z) is open air in the gallery (where a Witness watches it build unseen). */
        public boolean gallery(double x, double y, double z) {
            return x >= ROOM_X0 && x < ROOM_X1 + 1 && Math.abs(z) < ROOM_Z + 0.5 && y >= GALLERY_Y && y < GALLERY_TOP + 1;
        }

        /**
         * The rooms' block at (x, y, z), or null where the hall decides: their shell, inside, the door through the
         * wall at the entry's corner, the gallery's window above it and the stair's shaft.
         */
        Block room(int x, int y, int z, double d) {
            boolean hall = d <= radius;
            if (x < ROOM_X0 - 2 || x > -2 || Math.abs(z) > ROOM_Z + 2 || y < -WALL || y > GALLERY_TOP + 2) return null;
            if (x >= ROOM_X1 + 1 && Math.abs(z) <= 1 && y >= 0 && y <= 2) return Block.AIR; // the door (and no rib across it)
            if (Math.abs(z) <= 3 && y >= GALLERY_Y && y <= GALLERY_Y + 2 && x >= ROOM_X1 + 1) {
                if (!hall) return Block.MEMBRANE;
                return d > radius - 1 ? Block.AIR : null; // no rib in front of the glass
            }
            if (hall) return null;
            if (antechamber(x, y, z) || gallery(x, y, z)) return Block.AIR;
            // The gallery's floor is open over the stair's shaft.
            if (y == ANTE_TOP + 1 && Math.hypot(x - STAIR_X, z - STAIR_Z) <= 2.5) return Block.AIR;
            if (y == -1 && Math.abs(x - (ROOM_X0 + ROOM_X1) / 2) <= 1 && Math.abs(z) <= 1) return Block.COMB;
            return Block.SHELL;
        }

        /**
         * Where on a ramp out of the undercroft (x, z) is: the height of its walking surface there (from the
         * undercroft's floor up to the hall's, half a block a step), or NaN off every ramp.
         */
        public double rampSurface(double x, double z) {
            for (double a : ramps) {
                double ux = Math.cos(a), uz = Math.sin(a);
                double px = x - cx, pz = z - cz;
                double along = px * ux + pz * uz, side = -px * uz + pz * ux;
                if (Math.abs(side) > 1.5) continue;
                double top = (radius - 4) / ThronePlan.hex(ux, uz), bottom = top - 2 * (-UNDER_FLOOR);
                if (along < bottom - 0.5 || along > top + 0.5) continue;
                return Math.min(0, UNDER_FLOOR + Math.max(0, along - bottom) * 0.5);
            }
            return Double.NaN;
        }

        /** The undercroft's block at (x, y, z), {@code y} below the hall's floor (-3 down to -UNDER). */
        Block under(int x, int y, int z, double d) {
            if (d > radius - 1) return Block.SHELL;
            double s = rampSurface(x + 0.5, z + 0.5);
            if (!Double.isNaN(s)) {
                int k = (int) Math.floor(s + 1e-6);
                if (y < k) return Block.SHELL;
                if (y == k && s - k > 0.25) return Block.HALF;
                return Block.AIR;
            }
            if (y <= UNDER_FLOOR - 1) {
                return y == UNDER_FLOOR - 1 && Math.floorMod((int) Math.round(d), 12) == 6 && unit(seed, 0x0DE7L + Math.round(d) * 7 + (x + z) / 9) < 0.5
                        ? Block.COMB : Block.SHELL;
            }
            // Posts, three across, hold the hall's floor up every 12 blocks.
            return Math.floorMod(x - cx + 1, 12) <= 2 && Math.floorMod(z - cz + 1, 12) <= 2 ? Block.SHELL : Block.AIR;
        }

        /** The hall's block at (x, y, z). */
        public Block block(int x, int y, int z) {
            double d = hexDistance(x, z);
            Block rm = room(x, y, z, d);
            if (rm != null) return rm;
            if (d > radius + WALL) return Block.NONE;
            if (y < -UNDER || y >= height + WALL) return Block.NONE;
            if (y < -WALL) return under(x, y, z, d);
            if (y < 0 && d <= radius - 1) {
                // A ramp up out of the undercroft opens the floor where it comes up through it.
                double s = rampSurface(x + 0.5, z + 0.5);
                if (!Double.isNaN(s)) {
                    int k = (int) Math.floor(s + 1e-6);
                    if (y < k) return Block.SHELL;
                    if (y == k && s - k > 0.25) return Block.HALF;
                    if (s > -4.5) return Block.AIR;
                }
            }
            double theta = Math.atan2(z - cz, x - cx);
            for (int[] l : lenses) if (l[0] == x && l[1] == y && l[2] == z) return Block.LENS;
            if (d > radius) {
                // A conduit's socket glows in the wall where it starts.
                if (y >= 0 && y <= 2 && d <= radius + 1) {
                    for (Conduit c : conduits) {
                        int[] s = c.socket();
                        if (Math.abs(s[0] - x) <= 2 && Math.abs(s[1] - z) <= 2) return Block.COMB;
                    }
                }
                return Block.SHELL;
            }
            if (y < 0) return y == -1 && ring(x, z) ? Block.COMB : Block.SHELL;
            int c = ceiling(x, z);
            if (y >= c) return Block.SHELL;
            for (Scaffold s : scaffolds) {
                Block b = scaffold(s, x, y, z);
                if (b != Block.NONE) return b;
            }
            int ribs = ribs();
            double around = (theta + Math.PI) / (Math.PI * 2) * ribs;
            int ri = Math.floorMod((int) Math.floor(around), ribs);
            double rib = Math.abs(frac(around) - 0.5);
            if (d > radius - 1 && rib > 0.38 && y < ribTop(ri) && !(y <= 2 && conduit(x, z, 0)))  return y % 8 == 1 && rib > 0.45 ? Block.COMB : Block.SHELL;
            // The ceiling's arms: ribs hanging under it, spiralling in, each only part built.
            double turn = (theta - d / radius * Math.PI) / (Math.PI * 2) * 6;
            int ai = Math.floorMod((int) Math.floor(turn + 0.5), 6);
            double arm = Math.abs(frac(turn) - 0.5);
            boolean reached = 1 - d / radius <= armReach(ai);
            if (reached && y == c - 1 && arm > 0.4) return Block.SHELL;
            if (reached && y == c - 2 && arm > 0.44) return arm > 0.475 && Math.floorMod(x + z, 3) == 0 ? Block.COMB : Block.SHELL;
            return Block.AIR;
        }

        /**
         * What a solid block of the hall ({@link Block#SHELL}) is made of (rf205), as a Throne's
         * ({@link ThronePlan.Plan#finish}): plated floor, plated walls with a glyph band, ribbed-pillar ribs, the
         * arms plating over truss, chitin elsewhere.
         */
        public Finish finish(int x, int y, int z) {
            double d = hexDistance(x, z);
            if (d > radius && x <= -2 && x >= ROOM_X0 - 2 && Math.abs(z) <= ROOM_Z + 2 && y >= -WALL) {
                // The rooms: plated, a glyph band round each at head height, plated floors.
                if (y == 2 || y == GALLERY_Y + 2) return Finish.GLYPH;
                return Finish.PLATE;
            }
            if (y < -WALL) return y == UNDER_FLOOR - 1 ? Finish.PLATE : y > UNDER_FLOOR - 1 ? Finish.PILLAR : Finish.CHITIN;
            int c = ceiling(x, z);
            if (d > radius) return d <= radius + 1 && y >= 0 && y < c ? (y == 2 ? Finish.GLYPH : Finish.PLATE) : Finish.CHITIN;
            if (y < 0) return y == -1 ? Finish.PLATE : Finish.CHITIN;
            if (y >= c) return Finish.CHITIN;
            double theta = Math.atan2(z - cz, x - cx);
            double rib = Math.abs(frac((theta + Math.PI) / (Math.PI * 2) * ribs()) - 0.5);
            if (d > radius - 1 && rib > 0.38) return Finish.PILLAR;
            if (y == c - 1) return Finish.PLATE;
            if (y == c - 2) return Finish.TRUSS;
            return Finish.CHITIN;
        }

        /** A scaffold's block: the six posts of a hex frame and rings round it every 4, ragged at the top. */
        private Block scaffold(Scaffold s, int x, int y, int z) {
            double dx = x - s.x(), dz = z - s.z();
            if (Math.abs(dx) > s.r() + 1 || Math.abs(dz) > s.r() + 1 || y > s.top()) return Block.NONE;
            double h = ThronePlan.hex(dx, dz);
            if (h > s.r() + 0.5 || h < s.r() - 0.5) return Block.NONE;
            double a = Math.atan2(dz, dx);
            int corner = Math.floorMod((int) Math.round(a / (Math.PI / 3)), 6);
            boolean post = Math.abs(a - Math.round(a / (Math.PI / 3)) * Math.PI / 3) * s.r() < 0.5;
            // Posts stop at their own heights (it was never finished); rings run round every 4 up to the lowest post.
            int postTop = s.top() - (int) Math.round(unit(s.seed(), corner) * s.top() * 0.5);
            if (post) return y <= postTop ? Block.LATTICE : Block.NONE;
            int low = s.top() / 2;
            return y % 4 == 3 && y <= low ? Block.LATTICE : Block.NONE;
        }

        /** The floor's hex grid: cell centres {@link #GRID} apart, inside the hall clear of its edge, the entry and the conduits. */
        public List<int[]> grid() {
            List<int[]> out = new ArrayList<>();
            int n = radius / GRID + 1;
            for (int q = -n; q <= n; q++) {
                for (int s = -n; s <= n; s++) {
                    int x = cx + (int) Math.round(GRID * (q + s * 0.5)), z = cz + (int) Math.round(GRID * s * Math.sqrt(3) / 2);
                    if (hexDistance(x, z) > radius - 5 || entry(x, z) || conduit(x, z, 2)) continue;
                    out.add(new int[]{x, z});
                }
            }
            return out;
        }
    }

    private static double frac(double v) {
        return v - Math.floor(v);
    }

    /** A fixed number in [0, 1) for {@code seed} and {@code salt}. */
    static double unit(long seed, long salt) {
        long z = seed + salt * 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z ^= z >>> 31;
        return (z >>> 11) * 0x1.0p-53;
    }

    /** Its radius by strain: 40, one more every 10 strain, up to 64. */
    public static int radius(int strain) {
        return Math.min(64, 40 + Math.max(0, strain) / 10);
    }

    /** Its height in the middle: 32 at strain 100, one more every 20, up to 48. */
    public static int height(int strain) {
        return Math.max(32, Math.min(48, 32 + (strain - 100) / 20));
    }

    /** How many conduits feed it: 3, one more every 100 strain past 100, up to 6. */
    public static int conduits(int strain) {
        return Math.max(3, Math.min(6, 3 + (strain - 100) / 100));
    }

    public static Plan plan(int strain, long seed) {
        int r = radius(strain), h = height(strain);
        int cx = r - 3, cz = 0;
        SeededRandom rng = new SeededRandom(seed);
        // Conduits: evenly round, turned at random, none from the entry's side (west, angle pi).
        int n = conduits(strain);
        double turn = rng.nextDouble() * Math.PI * 2 / n;
        List<Conduit> conduits = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = turn + i * Math.PI * 2 / n;
            double west = Math.abs(Math.atan2(Math.sin(a - Math.PI), Math.cos(a - Math.PI)));
            if (west < Math.PI / 7) a += (Math.PI / 7 - west + 0.05) * (Math.sin(a - Math.PI) >= 0 ? 1 : -1);
            conduits.add(new Conduit(a, line(cx, cz, a, r, r * 0.28)));
        }
        // Scaffolds: 8 to 12 round the edge, clear of the entry and the conduits.
        List<Scaffold> scaffolds = new ArrayList<>();
        int want = 8 + rng.nextInt(5);
        for (int i = 0; i < want * 3 && scaffolds.size() < want; i++) {
            double a = rng.nextDouble() * Math.PI * 2;
            int sr = 3 + rng.nextInt(2);
            // As far out as it fits inside the wall (a hex's flat sides are nearer than its corners).
            double out = r * 0.87 - sr - 2;
            int x = cx + (int) Math.round(Math.cos(a) * out), z = cz + (int) Math.round(Math.sin(a) * out);
            if (Math.hypot(x, z) < ENTRY_CLEAR + sr + 2) continue;
            boolean clear = true;
            for (Conduit c : conduits) for (int[] p : c.cells()) clear &= Math.abs(p[0] - x) > sr + 2 || Math.abs(p[1] - z) > sr + 2;
            for (Scaffold s : scaffolds) clear &= Math.hypot(s.x() - x, s.z() - z) > s.r() + sr + 6;
            if (!clear) continue;
            int top = (int) Math.round(h * (0.3 + rng.nextDouble() * 0.35));
            scaffolds.add(new Scaffold(x, z, sr, top, rng.nextLong()));
        }
        // Lenses (rf263): in the wall between the conduits, never on the entry's side, three at most, evenly picked.
        List<Double> between = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a = conduits.get(i).angle(), b = conduits.get((i + 1) % n).angle();
            double mid = a + Math.atan2(Math.sin(b - a), Math.cos(b - a)) / 2;
            if (Math.abs(Math.atan2(Math.sin(mid - Math.PI), Math.cos(mid - Math.PI))) < Math.PI / 4) continue;
            between.add(mid);
        }
        List<int[]> lenses = new ArrayList<>();
        int take = Math.min(3, between.size());
        Plan bare = new Plan(r, h, cx, cz, seed, List.copyOf(scaffolds), List.copyOf(conduits), List.of(), List.of());
        for (int i = 0; i < take; i++) {
            double a0 = between.get(i * between.size() / take);
            // In the wall's inner face, beside open air (between two ribs): nudged round until it is.
            for (int k = 0; k < 40; k++) {
                double a = a0 + (k % 2 == 0 ? 1 : -1) * (k / 2) * 0.01;
                double ux = Math.cos(a), uz = Math.sin(a), t = (r + 0.6) / ThronePlan.hex(ux, uz);
                int x = cx + (int) Math.round(ux * t), z = cz + (int) Math.round(uz * t);
                if (bare.hexDistance(x, z) <= r || bare.hexDistance(x, z) > r + 1.5) continue;
                int ix = cx + (int) Math.round(ux * (t - 1)), iz = cz + (int) Math.round(uz * (t - 1));
                boolean open = false;
                for (int[] d : new int[][]{{ix - x, iz - z}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    if (Math.abs(d[0]) + Math.abs(d[1]) != 1) continue;
                    open |= bare.block(x + d[0], LENS_Y, z + d[1]) == Block.AIR;
                }
                if (!open) continue;
                lenses.add(new int[]{x, LENS_Y, z});
                break;
            }
        }
        // Ramps out of the undercroft: three, clear of the conduits, the lenses and the entry's side.
        List<Double> ramps = new ArrayList<>();
        double rampTurn = rng.nextDouble() * Math.PI * 2;
        for (int i = 0; i < 24 && ramps.size() < 3; i++) {
            double a = rampTurn + i * Math.PI * 2 / 24 * 7; // stepping round, well spread
            boolean clear = Math.abs(Math.atan2(Math.sin(a - Math.PI), Math.cos(a - Math.PI))) > Math.PI / 4;
            for (Conduit c : conduits) clear &= Math.abs(Math.atan2(Math.sin(a - c.angle()), Math.cos(a - c.angle()))) > 0.3;
            for (double b : between) clear &= Math.abs(Math.atan2(Math.sin(a - b), Math.cos(a - b))) > 0.15;
            for (double b : ramps) clear &= Math.abs(Math.atan2(Math.sin(a - b), Math.cos(a - b))) > 1.2;
            if (clear) ramps.add(a);
        }
        // Scaffolds standing where a ramp comes up go.
        List<Scaffold> kept = new ArrayList<>();
        for (Scaffold sc : scaffolds) {
            boolean clear = true;
            for (double a : ramps) {
                double ux = Math.cos(a), uz = Math.sin(a), px = sc.x() - cx, pz = sc.z() - cz;
                double along = px * ux + pz * uz, side = -px * uz + pz * ux;
                clear &= !(Math.abs(side) < sc.r() + 3 && along > r * 0.5);
            }
            if (clear) kept.add(sc);
        }
        return new Plan(r, h, cx, cz, seed, List.copyOf(kept), List.copyOf(conduits), List.copyOf(lenses), List.copyOf(ramps));
    }

    /** Floor cells along a line out from the middle at {@code angle}, from just inside the wall to {@code inner} out, edge to edge. */
    static List<int[]> line(int cx, int cz, double angle, int radius, double inner) {
        double ux = Math.cos(angle), uz = Math.sin(angle);
        // Where it meets the wall: step out until the hex distance reaches the inside of the wall.
        double out = inner;
        while (ThronePlan.hex(ux * (out + 0.5), uz * (out + 0.5)) < radius - 0.5) out += 0.5;
        List<int[]> cells = new ArrayList<>();
        int px = Integer.MIN_VALUE, pz = 0;
        for (double t = out; t >= inner; t -= 0.25) {
            int x = cx + (int) Math.round(ux * t), z = cz + (int) Math.round(uz * t);
            if (x == px && z == pz) continue;
            if (px != Integer.MIN_VALUE && x != px && z != pz) cells.add(new int[]{x, pz}); // keep it joined edge to edge
            cells.add(new int[]{x, z});
            px = x;
            pz = z;
        }
        return List.copyOf(cells);
    }
}
