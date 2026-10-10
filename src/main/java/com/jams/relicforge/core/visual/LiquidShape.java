package com.jams.relicforge.core.visual;

import com.jams.relicforge.core.element.ElementBook;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Liquids (rf77): what water, blood and corrosive relics are made of when they fly and land. A bolt is
 * a sphere that wobbles and stretches into a tail behind it; a landing throws a crown and drops and
 * spreads a puddle that soaks into a lasting stain. Pure maths; the client draws it
 * ({@code client/vfx/Liquids}). Distances in blocks, time in ticks.
 */
public final class LiquidShape {
    private LiquidShape() {}

    /**
     * One liquid's look and feel.
     *
     * @param rgb       body colour
     * @param alpha     how opaque the body is
     * @param stainRgb  colour of the mark it leaves
     * @param stainTicks how long the mark lasts
     * @param thickness 0 runny (water) to 1 thick (blood): fewer, slower, heavier drops, a smaller crown
     * @param bubbles   the puddle fizzes (corrosive)
     */
    public record Liquid(String id, int rgb, float alpha, int stainRgb, float stainAlpha, int stainTicks,
                         float thickness, boolean bubbles) {}

    public static final Liquid WATER = new Liquid("water", 0x3F86E8, 0.62f, 0x1E2A1E, 0.35f, 120, 0f, false);
    public static final Liquid BLOOD = new Liquid("blood", 0x8A1016, 0.9f, 0x4A0608, 0.6f, 400, 1f, false);
    public static final Liquid CORROSIVE = new Liquid("corrosive", 0x86D93A, 0.75f, 0x4E4A12, 0.5f, 240, 0.4f, true);
    /** Lava a fire kinesis mass draws (rf99): glowing, thick, and it leaves a dark crust. */
    public static final Liquid LAVA = new Liquid("lava", 0xF26A1B, 0.95f, 0x2B211C, 0.7f, 300, 0.85f, true);

    /** The relic's liquid, if it has one: the first liquid element wins. */
    public static Liquid of(List<String> elements) {
        for (String e : elements) {
            switch (ElementBook.base(e)) {
                case "water" -> { return WATER; }
                case "blood" -> { return BLOOD; }
                case "corrosive" -> { return CORROSIVE; }
                default -> { }
            }
        }
        return null;
    }

    // --- the body ---------------------------------------------------------------------------

    /**
     * Radius factor of the surface in unit direction {@code (x, y, z)} at {@code time}: two slow waves
     * along the blob's own random axes {@code k1}, {@code k2}. Thick liquids wobble less.
     */
    public static double wobble(double x, double y, double z, double time, double[] k1, double[] k2, float thickness) {
        double amp = 1 - 0.5 * thickness;
        return 1 + amp * (0.07 * Math.sin(4 * (x * k1[0] + y * k1[1] + z * k1[2]) + time * 0.9)
                + 0.05 * Math.sin(5 * (x * k2[0] + y * k2[1] + z * k2[2]) - time * 1.3));
    }

    /** How far a blob moving at {@code speed} blocks a tick is drawn out behind (1 = round). */
    public static double stretch(double speed) {
        return 1 + Math.min(0.9, speed * 0.6);
    }

    /**
     * Stretches surface offset {@code along} (its component along the heading): the back is pulled out
     * into a tail, the front only slightly, so the blob leads with a round nose.
     */
    public static double stretchAlong(double along, double stretch) {
        return along * (along < 0 ? stretch : 1 + (stretch - 1) * 0.35);
    }

    // --- landing ----------------------------------------------------------------------------

    /** Puddle radius {@code age} ticks after a landing: spreads fast, then soaks away over {@code life}. */
    public static double puddleRadius(double age, double max, int life) {
        if (age < 0 || age >= life) return 0;
        double spread = max * (1 - Math.exp(-age / 4));
        double soak = Math.min(1, Math.max(0, (life - age) / (life * 0.6)));
        return spread * soak;
    }

    public static final int CROWN_TICKS = 6;

    /** {inner radius, outer radius, rim height} of the crown thrown up by a landing of {@code size}. */
    public static double[] crown(double age, double size, float thickness) {
        if (age < 0 || age >= CROWN_TICKS) return null;
        double g = age / CROWN_TICKS;
        double scale = size * (1 - 0.45 * thickness);
        return new double[]{scale * (0.45 + g * 0.7), scale * (0.5 + g * 0.95), scale * (0.7 * Math.sin(Math.PI * g) + 0.1)};
    }

    /** How many drops a landing of {@code size} throws. */
    public static int drops(double size, float thickness) {
        return (int) Math.round(size * 22 * (1 - 0.5 * thickness));
    }

    // --- mesh -----------------------------------------------------------------------------------

    /** A geodesic sphere: {vertices (unit), faces (index triples)}, 20 * 4^sub faces. */
    public static Mesh icosphere(int sub) {
        double t = (1 + Math.sqrt(5)) / 2;
        List<double[]> v = new ArrayList<>();
        double[][] base = {{-1, t, 0}, {1, t, 0}, {-1, -t, 0}, {1, -t, 0}, {0, -1, t}, {0, 1, t}, {0, -1, -t}, {0, 1, -t},
                {t, 0, -1}, {t, 0, 1}, {-t, 0, -1}, {-t, 0, 1}};
        for (double[] p : base) v.add(unit(p));
        List<int[]> f = new ArrayList<>(List.of(new int[][]{{0, 11, 5}, {0, 5, 1}, {0, 1, 7}, {0, 7, 10}, {0, 10, 11}, {1, 5, 9},
                {5, 11, 4}, {11, 10, 2}, {10, 7, 6}, {7, 1, 8}, {3, 9, 4}, {3, 4, 2}, {3, 2, 6}, {3, 6, 8}, {3, 8, 9}, {4, 9, 5},
                {2, 4, 11}, {6, 2, 10}, {8, 6, 7}, {9, 8, 1}}));
        for (int s = 0; s < sub; s++) {
            Map<Long, Integer> mids = new HashMap<>();
            List<int[]> next = new ArrayList<>();
            for (int[] tri : f) {
                int ab = mid(v, mids, tri[0], tri[1]), bc = mid(v, mids, tri[1], tri[2]), ca = mid(v, mids, tri[2], tri[0]);
                next.add(new int[]{tri[0], ab, ca});
                next.add(new int[]{tri[1], bc, ab});
                next.add(new int[]{tri[2], ca, bc});
                next.add(new int[]{ab, bc, ca});
            }
            f = next;
        }
        return new Mesh(v.toArray(new double[0][]), f.toArray(new int[0][]));
    }

    public record Mesh(double[][] vertices, int[][] faces) {}

    private static int mid(List<double[]> v, Map<Long, Integer> mids, int a, int b) {
        long key = Math.min(a, b) * 100000L + Math.max(a, b);
        Integer i = mids.get(key);
        if (i != null) return i;
        double[] p = v.get(a), q = v.get(b);
        v.add(unit(new double[]{p[0] + q[0], p[1] + q[1], p[2] + q[2]}));
        mids.put(key, v.size() - 1);
        return v.size() - 1;
    }

    private static double[] unit(double[] p) {
        double l = Math.sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]);
        return new double[]{p[0] / l, p[1] / l, p[2] / l};
    }
}
