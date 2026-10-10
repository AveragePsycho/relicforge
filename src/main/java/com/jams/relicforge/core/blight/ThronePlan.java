package com.jams.relicforge.core.blight;

import java.util.ArrayList;
import java.util.List;

/**
 * A Hold's Throne (part 2, step 2): the Sovereign's arena, the floor below the last Knot, grown in the pocket. A
 * Hollow Throne is a hexagonal hall: a floor inlaid with nested hex rings of comb, a ceiling stepped up in hex
 * terraces toward the middle, six hex pillars to fight from, and slots in the walls where heart nodes grow. You come
 * in at its edge (the floor's origin); the Sovereign stands in the middle. Pure: positions are blocks from the origin.
 */
public final class ThronePlan {
    private ThronePlan() {}

    /** What a block of the hall is: nothing (outside it), chitin, lit comb, or open air. */
    public enum Block { NONE, SHELL, COMB, AIR }

    /** Wall and ceiling thickness. */
    public static final int WALL = 2;

    public record Plan(int radius, int height, int cx, int cz, List<int[]> pillars, int pillarRadius, List<int[]> nodes) {
        /** Hex distance of (x, z) from the middle (its circumradius at that point): a flat-sided hexagon's. */
        public double hexDistance(int x, int z) {
            return hex(x - cx, z - cz);
        }

        /** The ceiling's height over (x, z): highest in the middle third, stepping down twice toward the walls. */
        public int ceiling(int x, int z) {
            double d = hexDistance(x, z) / radius;
            return d < 1 / 3.0 ? height : d < 2 / 3.0 ? height - height / 6 : height - height / 3;
        }

        /** Whether (x, z) is the hall's floor (inside the walls, clear of the pillars). */
        public boolean open(int x, int z) {
            if (hexDistance(x, z) > radius) return false;
            for (int[] p : pillars) if (hex(x - p[0], z - p[1]) <= pillarRadius) return false;
            return true;
        }

        /** Ribs round the wall: a multiple of six, about every 4 blocks. */
        public int ribs() {
            return Math.max(12, radius * 6 / 4 / 6 * 6);
        }

        /**
         * The hall's block at (x, y, z): built, not grown (the protomolecule's ribbed lattices and spirals, not caves).
         * A hexagonal floor inlaid with nested hex rings of lit comb; walls ribbed inside, lit at intervals; a ceiling
         * stepped up in hex terraces toward the middle, six ribbed arms spiralling in across it to the centre; six hex
         * pillars wound with lit comb.
         */
        public Block block(int x, int y, int z) {
            double d = hexDistance(x, z);
            if (d > radius + WALL) return Block.NONE;
            int c = ceiling(x, z);
            if (y < -WALL || y >= height + WALL) return Block.NONE; // solid over the lower terraces, so no step opens onto the void
            if (d > radius) return Block.SHELL; // the wall (the heart nodes grow in it)
            double theta = Math.atan2(z - cz, x - cx);
            if (y < 0) return y == -1 && ring(x, z) ? Block.COMB : Block.SHELL;
            double arm = Math.abs(frac((theta - d / radius * Math.PI) / (Math.PI * 2) * 6) - 0.5);
            if (y >= c) return Block.SHELL;
            for (int[] p : pillars) {
                double pd = hex(x - p[0], z - p[1]);
                if (pd > pillarRadius) continue;
                boolean skin = pd > pillarRadius - 1;
                double pa = Math.atan2(z - p[1], x - p[0]);
                return skin && Math.floorMod(y + (int) Math.round(pa * 3 / Math.PI) * 2, 6) == 0 ? Block.COMB : Block.SHELL;
            }
            double rib = Math.abs(frac(theta / (Math.PI * 2) * ribs()) - 0.5);
            if (d > radius - 1 && rib > 0.38) return y % 4 == 1 && rib > 0.45 ? Block.COMB : Block.SHELL;
            // An arm's rib hanging under the ceiling, two deep, lit down its middle.
            if (y == c - 1 && arm > 0.38) return Block.SHELL;
            if (y == c - 2 && arm > 0.42) return arm > 0.465 ? Block.COMB : Block.SHELL;
            return Block.AIR;
        }

        /**
         * What a solid block of the hall ({@link Block#SHELL}) is made of (rf205): its floor plated; the faces of its
         * walls plated with a band of glyphs at head height; its ribs ribbed pillars; its pillars' skins plated; the
         * ceiling's hanging arms plating over open truss; chitin wherever nothing shows, and the ceiling (calm over
         * the busy hall).
         */
        public Finish finish(int x, int y, int z) {
            double d = hexDistance(x, z);
            int c = ceiling(x, z);
            if (d > radius) return d <= radius + 1 && y >= 0 && y < c ? (y == 2 ? Finish.GLYPH : Finish.PLATE) : Finish.CHITIN;
            if (y < 0) return y == -1 ? Finish.PLATE : Finish.CHITIN;
            if (y >= c) return Finish.CHITIN;
            for (int[] p : pillars) {
                double pd = hex(x - p[0], z - p[1]);
                if (pd <= pillarRadius) return pd > pillarRadius - 1 ? Finish.PLATE : Finish.CHITIN;
            }
            double theta = Math.atan2(z - cz, x - cx);
            double rib = Math.abs(frac(theta / (Math.PI * 2) * ribs()) - 0.5);
            if (d > radius - 1 && rib > 0.38) return Finish.PILLAR;
            if (y == c - 1) return Finish.PLATE;
            if (y == c - 2) return Finish.TRUSS;
            return Finish.CHITIN;
        }

        /** Whether the floor block under (x, z) is comb: the nested hex rings, every 6 out. */
        public boolean ring(int x, int z) {
            double d = hexDistance(x, z);
            return Math.floorMod((int) Math.round(d), 6) == 0;
        }
    }

    private static double frac(double v) {
        return v - Math.floor(v);
    }

    /** The "radius" of (x, z) about the origin in a hexagon with corners on the x axis: 1 at its edge times that radius. */
    public static double hex(double x, double z) {
        double ax = Math.abs(x), az = Math.abs(z);
        return Math.max(az * 2 / Math.sqrt(3), ax + az / Math.sqrt(3));
    }

    /** Its size by strain: radius 40, one more every 4 strain, up to 64 (room for a 20-block Sovereign to walk). */
    public static int radius(int strain) {
        return Math.min(64, 40 + Math.max(0, strain) / 4);
    }

    /** Its height in the middle: nearly twice its Sovereign's, and more. */
    public static int height(int strain) {
        return Math.max(28, (int) Math.round(Sovereign.height(strain) * 1.8 + 10));
    }

    public static Plan plan(int strain) {
        int r = radius(strain);
        int h = height(strain);
        int cx = r - 3, cz = 0; // the origin (where you come in) is just inside the west wall
        List<int[]> pillars = new ArrayList<>();
        int pr = r >= 52 ? 4 : 3;
        for (int i = 0; i < 6; i++) {
            double a = Math.PI / 6 + i * Math.PI / 3;
            pillars.add(new int[]{cx + (int) Math.round(Math.cos(a) * r * 0.6), cz + (int) Math.round(Math.sin(a) * r * 0.6)});
        }
        // Node slots: in the walls, at the six corners and six sides, at head height and above.
        List<int[]> nodes = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6;
            // A corner is r out; a side's middle r * cos 30.
            double out = (i % 2 == 0 ? r : r * Math.sqrt(3) / 2) + 1;
            int y = 3 + (i % 3) * 4;
            nodes.add(new int[]{cx + (int) Math.round(Math.cos(a) * out), y, cz + (int) Math.round(Math.sin(a) * out)});
        }
        return new Plan(r, h, cx, cz, List.copyOf(pillars), pr, List.copyOf(nodes));
    }
}
