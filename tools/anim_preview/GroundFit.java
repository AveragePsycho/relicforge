package com.jams.relicforge.core.bake;

import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.facsimile.*;
import com.jams.relicforge.core.infected.*;
import java.nio.file.*; import java.util.*; import java.util.stream.*;

/** Animation thread A2: fits the ground clips (CLAMBER, CLAW_CRAWL) so planted hands stay on the floor and sweep back steadily, over several bodies. Random search over HuntClips constants; prints the best. java ... com.jams.relicforge.core.bake.GroundFit clamber|crawl iterations */
public class GroundFit {
    static BodyPool pool;
    /** How high a clamberer's knees stay off the floor (pixels). */
    static final double KNEE = 4;
    static double[] lowest(BakedBody b, float[] w, byte role) {
        double ly = 1e9, lz = 0;
        for (int p = 0; p < b.parts; p++) {
            if (role >= 0 && b.role[p] != role) continue;
            BakedMesh m = b.full[p]; int o = p * 12;
            for (int q = 0; q < m.quads; q++) for (int c4 = 0; c4 < 4; c4++) {
                int c = q * BakedMesh.STRIDE + 3 + c4 * 5;
                double y = w[o + 4] * m.q[c] + w[o + 5] * m.q[c + 1] + w[o + 6] * m.q[c + 2] + w[o + 7];
                double z = w[o + 8] * m.q[c] + w[o + 9] * m.q[c + 1] + w[o + 10] * m.q[c + 2] + w[o + 11];
                if (y < ly - 0.05) { ly = y; lz = z; }
            }
        }
        return new double[]{ly, lz};
    }
    static void clear() throws Exception {
        for (String f : new String[]{"RIGS", "SWUNG"}) {
            var fl = ClipLibrary.class.getDeclaredField(f); fl.setAccessible(true); ((Map<?, ?>) fl.get(null)).clear();
        }
    }
    static BakedBody bake(String spec) {
        String[] sp = spec.split(":");
        long seed = new BloomKind(BloomStrain.valueOf(sp[0].toUpperCase()), Integer.parseInt(sp[1]), Integer.parseInt(sp[2])).stamp(7);
        BodyGenome g = BloomBodies.genome(seed);
        BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
        return BodyBaker.bake(body, g, "skin_waxy", true);
    }
    /** Returns score and prints detail. clip, legless. */
    static double eval(int clip, boolean legless, String[] bodies, boolean print) throws Exception {
        clear();
        double total = 0;
        int N = 32;
        for (String spec : bodies) {
            BakedBody b = bake(spec);
            float[] w = new float[b.parts * 12];
            double[] y = new double[N], z = new double[N], ry = new double[N];
            double head = 1e9, legs = 1e9, trunk = 1e9, knee = 1e9, footE = 0; int footN = 0;
            for (int f = 0; f < N; f++) {
                Pose.compute(b, b.clips, clip, f / (float) N, w);
                double[] l = lowest(b, w, BakedBody.ARM_LOWER_L); y[f] = l[0]; z[f] = l[1];
                ry[f] = lowest(b, w, BakedBody.ARM_LOWER_R)[0];
                head = Math.min(head, lowest(b, w, BakedBody.HEAD)[0]);
                if (!legless) legs = Math.min(legs, Math.min(lowest(b, w, BakedBody.LEG_LOWER_L)[0], lowest(b, w, BakedBody.LEG_LOWER_R)[0]));
                trunk = Math.min(trunk, Math.min(lowest(b, w, BakedBody.TORSO)[0], lowest(b, w, BakedBody.CHEST)[0]));
                if (!legless && clip == ClipSet.CLAMBER) {
                    knee = Math.min(knee, Math.min(lowest(b, w, BakedBody.LEG_UPPER_L)[0], lowest(b, w, BakedBody.LEG_UPPER_R)[0]));
                    // Left leg planted while tl = t < STANCE: its foot on the floor.
                    double tl = f / (double) N;
                    if (tl < HuntClips.STANCE_ * 0.9) { footE += Math.abs(lowest(b, w, BakedBody.LEG_LOWER_L)[0]); footN++; }
                }
            }
            double off = clip == ClipSet.CLAMBER ? 0.5 : 0;   // L hand's cycle offset (ta = t + off)
            List<Integer> st = new ArrayList<>(), sw = new ArrayList<>();
            for (int f = 0; f < N; f++) { double ta = f / (double) N + off; ta -= Math.floor(ta); (ta < HuntClips.STANCE_ ? st : sw).add(f); }
            // stance in order of ta
            st.sort(Comparator.comparingDouble(f -> { double ta = f / (double) N + off; return ta - Math.floor(ta); }));
            double ey = 0, ymax = -1e9;
            for (int f : st) { ey += Math.abs(y[f]); ymax = Math.max(ymax, y[f]); }
            ey /= st.size();
            double z0 = z[st.get(0)], z1 = z[st.get(st.size() - 1)], travel = z1 - z0;
            double res = 0;
            for (int i = 0; i < st.size(); i++) { double lin = z0 + travel * i / (st.size() - 1); res = Math.max(res, Math.abs(z[st.get(i)] - lin)); }
            double swingMax = -1e9; for (int f : sw) swingMax = Math.max(swingMax, y[f]);
            double s = ey * 2 + Math.max(0, ymax - 1) * 2 + Math.max(0, 10 - travel) * 0.8 + res * 0.8 + Math.max(0, 3 - swingMax)
                    + Math.max(0, 2.5 - head) * 2 + (legless ? Math.max(0, -0.5 - trunk) * 2 + Math.max(0, trunk - 1.5) * 1.5 : Math.max(0, -0.5 - legs) * 2 + Math.max(0, legs - 2));
            if (clip == ClipSet.CLAMBER && !legless) s += Math.max(0, KNEE - knee) * 1.5 + footE / Math.max(1, footN) * 1.5;
            total += s;
            if (print) System.out.printf("  %s score %.2f handY %.1f..%.1f (mean|y| %.2f) travel %.1f res %.1f swingLift %.1f head %.1f legs %.1f trunk %.1f knee %.1f foot %.2f%n",
                    spec, s, st.stream().mapToDouble(f -> y[f]).min().getAsDouble(), ymax, ey, travel, res, swingMax, head, legs, trunk, knee, footE / Math.max(1, footN));
        }
        return total;
    }
    public static void main(String[] a) throws Exception {
        Path data = Paths.get("src/main/resources/data/relicforge/relicforge");
        List<PoolLoader.RawFile> files = new ArrayList<>();
        try (Stream<Path> s = Files.walk(data.resolve("facsimile"))) { for (Path p : s.filter(f -> f.toString().endsWith(".json")).sorted().toList()) files.add(new PoolLoader.RawFile("relicforge", data.relativize(p).toString().replace('\\', '/'), Files.readString(p))); }
        pool = BodyPool.load(files).pool();
        String[] bodies = {"dweller:1:0", "dweller:2:0", "dweller:3:0", "blind:3:1", "ward:1:0"};
        boolean crawl = a[0].equals("crawl");
        int clip = crawl ? ClipSet.CLAW_CRAWL : ClipSet.CLAMBER;
        String[] names = crawl ? new String[]{"WF", "WB", "WU", "WP", "WY", "CRAWL_LEAN"} : new String[]{"CLAMBER_FRONT", "CLAMBER_BACK", "CU", "CLAMBER_PITCH", "CLAMBER_RISE", "CLAMBER_LEAN", "LT", "LS", "LK", "LKV", "LF"};
        double[][] range = crawl ? new double[][]{{40, 150}, {-40, 90}, {0, 130}, {45, 90}, {-6, 8}, {0.3, 1}} : new double[][]{{40, 120}, {-60, 30}, {0, 110}, {40, 85}, {-2, 12}, {0.1, 0.9}, {-40, 150}, {0, 45}, {20, 140}, {-50, 50}, {10, 60}};
        java.lang.reflect.Field[] fs = new java.lang.reflect.Field[names.length];
        for (int i = 0; i < names.length; i++) { fs[i] = HuntClips.class.getDeclaredField(names[i]); fs[i].setAccessible(true); }
        double[] best = new double[names.length];
        for (int i = 0; i < names.length; i++) best[i] = fs[i].getDouble(null);
        double bestS = eval(clip, crawl, bodies, true);
        System.out.println("start " + bestS + " " + Arrays.toString(best));
        Random r = new Random(1);
        int iters = Integer.parseInt(a[1]);
        for (int it = 0; it < iters; it++) {
            double[] c = best.clone();
            double scale = it < iters / 3 ? 1 : it < 2 * iters / 3 ? 0.4 : 0.15;
            for (int i = 0; i < c.length; i++) {
                if (r.nextDouble() < 0.5) c[i] += r.nextGaussian() * (range[i][1] - range[i][0]) * 0.25 * scale;
                c[i] = Math.max(range[i][0], Math.min(range[i][1], c[i]));
            }
            for (int i = 0; i < c.length; i++) fs[i].setDouble(null, c[i]);
            double s = eval(clip, crawl, bodies, false);
            if (s < bestS) { bestS = s; best = c; System.out.printf("it %d score %.2f %s%n", it, s, Arrays.toString(Arrays.stream(c).map(x -> Math.round(x * 10) / 10.0).toArray())); }
        }
        for (int i = 0; i < best.length; i++) fs[i].setDouble(null, best[i]);
        eval(clip, crawl, bodies, true);
    }
}
