package com.jams.relicforge.core.blight;

import com.jams.relicforge.core.blight.hegemon.Hegemon;
import com.jams.relicforge.core.random.SeededRandom;

import java.util.ArrayList;
import java.util.List;

/**
 * A Convergence's Spire (part 3, section 9): a lattice tower 40 to 80 tall that breaks the surface where its Hives'
 * threads meet, over the Crucible in the pocket. A hexagonal plinth of chitin sunk into the ground, a closed base hall
 * (an arch on its east side, the seal down in the middle of its floor), then an open lattice that tapers and twists
 * as it climbs: six ribs up its corners, the panels between them a diagonal open weave, two lit conduits spiralling up
 * its faces, a chitin core inside, and a crown of three spikes. From its foot 3 to 5 lit veins run out over the ground
 * (what a Sever quest cuts). Pure: positions are blocks from its foot's middle, y 0 the ground.
 */
public final class SpirePlan {
    private SpirePlan() {}

    public enum Block { NONE, SHELL, COMB, AIR, LATTICE, CONDUIT }

    /** How deep its plinth goes into the ground, and how tall its closed base hall is. */
    public static final int PLINTH = 6, BASE = 6;

    /** A vein: its ground cells (x, z) from the plinth's edge outward. */
    public record Vein(double angle, List<int[]> cells) {}

    public record Plan(int height, int radius, double twist, long seed, List<Vein> veins) {
        /** The tower's radius (across its flats) at height {@code y}: tapering to a quarter at the top. */
        public double radiusAt(double y) {
            if (y < BASE) return radius;
            double f = Math.min(1, (y - BASE) / (double) (height - BASE));
            return Math.max(1.5, radius * (1 - 0.75 * f));
        }

        /** How far round its faces have turned at height {@code y} (radians). */
        public double turn(double y) {
            return Math.max(0, y - BASE) * twist;
        }

        public Block block(int x, int y, int z) {
            double px = x + 0.5, pz = z + 0.5;
            if (y < -PLINTH || y > height + 8) return Block.NONE;
            double flat = ThronePlan.hex(px, pz);
            if (y < 0) {
                // The plinth, a little wider than the tower.
                if (flat > radius + 2.5) return Block.NONE;
                if (y == -1 && x == 0 && z == 0) return Block.AIR; // the seal's place
                return ((x * 7 + z * 13 + y * 3) & 15) == 0 ? Block.COMB : Block.SHELL;
            }
            if (y < BASE) {
                // The closed base hall: a ring of chitin with an arch east, comb seams at its corners.
                if (flat > radius + 0.5) return Block.NONE;
                boolean wall = flat > radius - 1.5;
                if (!wall) return y == BASE - 1 ? Block.SHELL : Block.AIR; // its ceiling, the tower's floor
                if (px > 0 && Math.abs(pz) < 2 && y < 4) return Block.AIR; // the arch
                return corner(px, pz, 0) && y % 2 == 0 ? Block.COMB : Block.SHELL;
            }
            double r = radiusAt(y);
            double a = turn(y), ca = Math.cos(-a), sa = Math.sin(-a);
            double tx = px * ca - pz * sa, tz = px * sa + pz * ca;
            double d = ThronePlan.hex(tx, tz);
            int top = height;
            // The crown: three spikes off the top, turning on.
            if (y > top) {
                for (int k = 0; k < 3; k++) {
                    double ang = a + k * Math.PI * 2 / 3;
                    double rr = r * (1 - (y - top) / 9.0);
                    if (Math.hypot(px - Math.cos(ang) * rr, pz - Math.sin(ang) * rr) < 0.9) return Block.LATTICE;
                }
                return Block.NONE;
            }
            // Its core, a chitin column up most of its height.
            if (y < top * 0.85 && Math.hypot(px, pz) < 1.6) return Block.SHELL;
            if (d > r + 0.5 || d <= r - 0.7) return Block.NONE;
            // Its faces: ribs on the corners, two lit conduits spiralling up, an open diagonal weave between.
            if (corner(tx, tz, 0.16)) return Block.LATTICE;
            double ang = Math.atan2(tz, tx);
            double u = (ang + Math.PI) / (2 * Math.PI) * 6 * r; // round its faces, in about blocks
            for (int k = 0; k < 2; k++) {
                double band = ang - y * 0.18 - k * Math.PI;
                if (Math.abs(Math.IEEEremainder(band, Math.PI * 2)) < 0.9 / r) return Block.CONDUIT;
            }
            if (y % 8 == 0) return Block.LATTICE; // a ring every 8
            int w = (int) Math.floor(u);
            if (Math.floorMod(w + y, 6) == 0 || Math.floorMod(w - y, 6) == 0) return Block.LATTICE;
            return Block.NONE;
        }

        /**
         * What a solid block of the Spire ({@link Block#SHELL}) is made of (rf205): the plinth's top (the ground ring
         * round the tower) plated; the base hall's walls plated, a band of glyphs at head height and ribbed pillars on
         * its corners, its ceiling plated; the core a ribbed pillar; chitin elsewhere.
         */
        public Finish finish(int x, int y, int z) {
            double px = x + 0.5, pz = z + 0.5;
            if (y < 0) return y == -1 ? Finish.PLATE : Finish.CHITIN;
            double flat = ThronePlan.hex(px, pz);
            if (y < BASE) {
                if (flat <= radius - 1.5) return y == BASE - 1 ? Finish.PLATE : Finish.CHITIN;
                if (corner(px, pz, 0)) return Finish.PILLAR;
                return y == 2 ? Finish.GLYPH : Finish.PLATE;
            }
            if (Math.hypot(px, pz) < 1.6) return Finish.PILLAR;
            return Finish.CHITIN;
        }

        /** Whether (x, z) (in the tower's own turn) lies on one of its six corners, within {@code slack} radians. */
        private static boolean corner(double x, double z, double slack) {
            double ang = Math.atan2(z, x);
            double off = Math.IEEEremainder(ang, Math.PI / 3);
            return Math.abs(off) < Math.max(0.12, slack);
        }

        /** Where its seal down is (its base hall's middle, in the floor). */
        public int[] seal() {
            return new int[]{0, -1, 0};
        }

        /** Where you stand coming back up out of its Crucible: in its base hall, by the seal. */
        public int[] landing() {
            return new int[]{2, 0, 0};
        }
    }

    /** A Spire for a Convergence at {@code strain} (its Hegemon's), the same for the same seed. */
    public static Plan plan(long seed, int strain) {
        SeededRandom rng = new SeededRandom(seed ^ 0x5B12EL);
        int s = Math.max(Hegemon.MIN_STRAIN, strain);
        int height = Math.min(80, Math.max(40, 40 + (s - Hegemon.MIN_STRAIN) / 5 + rng.nextInt(0, 12)));
        int radius = 6 + rng.nextInt(0, 2);
        double twist = (rng.chance(0.5) ? 1 : -1) * rng.nextDouble(0.012, 0.03);
        int n = rng.nextInt(3, 5);
        List<Vein> veins = new ArrayList<>();
        double a0 = rng.nextDouble() * Math.PI * 2;
        for (int i = 0; i < n; i++) {
            double a = a0 + i * Math.PI * 2 / n + rng.nextDouble(-0.25, 0.25);
            int len = rng.nextInt(16, 28);
            double wobble = rng.nextDouble(-1, 1) * 0.05;
            List<int[]> cells = new ArrayList<>();
            double x = Math.cos(a) * (radius + 3), z = Math.sin(a) * (radius + 3), dir = a;
            int[] last = null;
            for (int k = 0; k < len * 2; k++) {
                // Half-block steps, so it runs on unbroken (each cell touches the last on a side).
                dir += wobble;
                x += Math.cos(dir) * 0.5;
                z += Math.sin(dir) * 0.5;
                int[] c = {(int) Math.floor(x), (int) Math.floor(z)};
                if (last != null && c[0] == last[0] && c[1] == last[1]) continue;
                if (last != null && c[0] != last[0] && c[1] != last[1]) cells.add(new int[]{c[0], last[1]});
                cells.add(c);
                last = c;
            }
            veins.add(new Vein(a, cells));
        }
        return new Plan(height, radius, twist, seed, veins);
    }
}
