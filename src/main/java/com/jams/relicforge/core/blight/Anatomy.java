package com.jams.relicforge.core.blight;

import com.jams.relicforge.core.facsimile.Mat4;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Which part of an unknown creature's model is its head, its body and its limbs, so the Blight can mangle any model
 * (vanilla or another mod's) without knowing it. Parts come from the model's part tree in model pixels (Y down, the
 * front facing -Z, rotations Z then Y then X as a model part does). Names are used when the model has them ("head",
 * "left_leg"); otherwise the shape decides: the body is the bulk the other parts join onto, the head the compact one up front, limbs
 * the long ones that aren't part of the head.
 */
public final class Anatomy {

    public enum Role { HEAD, BODY, LIMB, OTHER }

    /**
     * One part. {@code parent} is an earlier index or -1. {@code boxes} are its cubes, each
     * {minX, minY, minZ, maxX, maxY, maxZ} in its own frame. {@code name} may be null.
     */
    public record Part(int parent, String name, double x, double y, double z,
                       double xRotDeg, double yRotDeg, double zRotDeg, List<double[]> boxes) {}

    public final List<Part> parts;
    /** Each part's frame in model space, at rest. */
    public final Mat4[] frames;
    /** Each part's own cubes' bounds in model space {minX..maxZ}, or null if it has none. */
    public final double[][] bounds;
    public final Role[] roles;
    public final int head, body;
    public final int[] limbs;
    /** The lowest point of the whole model (its feet), in model Y. */
    public final double ground;
    /**
     * Parts that are a layer over another (a humanoid's hat over its head, a player's sleeve over its arm): same place,
     * same size, not its child. They move with the part they cover. {@code twins[i]} lists the layers over part i.
     */
    public final int[][] twins;

    private Anatomy(List<Part> parts) {
        this.parts = List.copyOf(parts);
        int n = parts.size();
        frames = new Mat4[n];
        bounds = new double[n][];
        roles = new Role[n];
        double low = -Double.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            Part p = parts.get(i);
            Mat4 parentFrame = p.parent() >= 0 && p.parent() < i ? frames[p.parent()] : Mat4.identity();
            frames[i] = parentFrame.translate(p.x(), p.y(), p.z()).rotate(p.xRotDeg(), p.yRotDeg(), p.zRotDeg());
            bounds[i] = worldBounds(frames[i], p.boxes());
            if (bounds[i] != null) low = Math.max(low, bounds[i][4]);
        }
        ground = low == -Double.MAX_VALUE ? 24 : low;

        int b = named(n, "body", "torso", "chest", "trunk");
        if (b < 0) b = bodyByShape(n);
        body = b;
        int h = named(n, "head");
        if (h < 0) h = headByShape(n);
        head = h;
        List<Integer> l = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (i == head || i == body || bounds[i] == null || under(i, head)) continue;
            String nm = name(i);
            boolean isLimb;
            if (nm != null && (nm.contains("leg") || nm.contains("arm"))) isLimb = true;
            else if (nm != null && excluded(nm)) isLimb = false;
            else isLimb = longish(i);
            if (isLimb && !hasLimbAncestor(i, l)) l.add(i);
        }
        limbs = l.stream().mapToInt(Integer::intValue).toArray();
        twins = new int[n][];
        for (int i = 0; i < n; i++) {
            List<Integer> t = new ArrayList<>();
            if (bounds[i] != null) {
                for (int j = 0; j < n; j++) {
                    if (j == i || bounds[j] == null || under(j, i) || under(i, j)) continue;
                    if (covers(bounds[j], bounds[i])) t.add(j);
                }
            }
            twins[i] = t.stream().mapToInt(Integer::intValue).toArray();
        }
        for (int i = 0; i < n; i++) roles[i] = Role.OTHER;
        for (int i : limbs) roles[i] = Role.LIMB;
        if (body >= 0) roles[body] = Role.BODY;
        if (head >= 0) roles[head] = Role.HEAD;
    }

    public static Anatomy of(List<Part> parts) {
        return new Anatomy(parts);
    }

    public double[] centre(int i) {
        double[] b = bounds[i];
        return new double[]{(b[0] + b[3]) / 2, (b[1] + b[4]) / 2, (b[2] + b[5]) / 2};
    }

    public double volume(int i) {
        double v = 0;
        for (double[] c : parts.get(i).boxes()) v += Math.abs((c[3] - c[0]) * (c[4] - c[1]) * (c[5] - c[2]));
        return v;
    }

    /** The part's biggest cube, in its own frame. */
    public double[] mainBox(int i) {
        double[] best = null;
        double bv = -1;
        for (double[] c : parts.get(i).boxes()) {
            double v = Math.abs((c[3] - c[0]) * (c[4] - c[1]) * (c[5] - c[2]));
            if (v > bv) { bv = v; best = c; }
        }
        return best;
    }

    /** Whether {@code i} is {@code ancestor} or hangs under it. */
    public boolean under(int i, int ancestor) {
        if (ancestor < 0) return false;
        for (int p = i; p >= 0; p = parts.get(p).parent()) if (p == ancestor) return true;
        return false;
    }

    private boolean hasLimbAncestor(int i, List<Integer> limbs) {
        for (int p = parts.get(i).parent(); p >= 0; p = parts.get(p).parent()) if (limbs.contains(p)) return true;
        return false;
    }

    private String name(int i) {
        String n = parts.get(i).name();
        return n == null ? null : n.toLowerCase(Locale.ROOT);
    }

    private static boolean excluded(String n) {
        for (String w : new String[]{"tail", "wing", "ear", "horn", "jaw", "hat", "hair", "fin", "nose", "mane", "beak", "tooth", "eye"}) {
            if (n.contains(w)) return true;
        }
        return false;
    }

    /** The first part with cubes whose name is one of {@code words} or ends with one of them ("upper_body"). */
    private int named(int n, String... words) {
        int best = -1;
        for (int i = 0; i < n; i++) {
            String nm = name(i);
            if (nm == null || bounds[i] == null) continue;
            for (String w : words) {
                if (nm.equals(w) || nm.endsWith("_" + w)) {
                    if (best < 0 || volume(i) > volume(best)) best = i;
                }
            }
        }
        return best;
    }

    /**
     * The bulk the rest hangs off: volume times one plus how many other parts are jointed at its surface (a humanoid's
     * head is as big as its body, but only the body has arms, legs and a head joined to it).
     */
    private int bodyByShape(int n) {
        int best = -1;
        double bestScore = -1;
        for (int i = 0; i < n; i++) {
            if (bounds[i] == null) continue;
            double[] b = bounds[i];
            int joined = 0;
            for (int j = 0; j < n; j++) {
                if (j == i || under(j, i) || under(i, j) || bounds[j] == null) continue;
                double[] o = frames[j].origin();
                if (o[0] >= b[0] - 2 && o[0] <= b[3] + 2 && o[1] >= b[1] - 2 && o[1] <= b[4] + 2 && o[2] >= b[2] - 2 && o[2] <= b[5] + 2) joined++;
            }
            double score = volume(i) * (1 + joined);
            if (score > bestScore) { bestScore = score; best = i; }
        }
        return best;
    }

    private double[] extents(int i) {
        double[] b = mainBox(i);
        double[] e = {Math.abs(b[3] - b[0]), Math.abs(b[4] - b[1]), Math.abs(b[5] - b[2])};
        java.util.Arrays.sort(e);
        return e; // small, middle, long
    }

    private boolean longish(int i) {
        double[] e = extents(i);
        return e[2] >= 4 && e[2] >= 1.8 * Math.max(0.5, e[1]);
    }

    /** Compact, a fair size against the body, and above or ahead of the body's centre. */
    private int headByShape(int n) {
        if (body < 0) return -1;
        double[] bc = centre(body);
        double bodyVol = volume(body);
        int best = -1;
        double bestScore = 0;
        for (int i = 0; i < n; i++) {
            if (i == body || bounds[i] == null) continue;
            if (volume(i) < 0.04 * bodyVol || longish(i)) continue;
            double[] c = centre(i);
            double score = (bc[1] - c[1]) + 0.8 * (bc[2] - c[2]);
            if (score > bestScore) { bestScore = score; best = i; }
        }
        return best;
    }

    /** {@code layer} sits over {@code part}: centres within a pixel, sizes within two. */
    private static boolean covers(double[] layer, double[] part) {
        for (int a = 0; a < 3; a++) {
            double cl = (layer[a] + layer[a + 3]) / 2, cp = (part[a] + part[a + 3]) / 2;
            double sl = layer[a + 3] - layer[a], sp = part[a + 3] - part[a];
            if (Math.abs(cl - cp) > 1.0 || Math.abs(sl - sp) > 2.0) return false;
        }
        return true;
    }

    private static double[] worldBounds(Mat4 m, List<double[]> boxes) {
        if (boxes == null || boxes.isEmpty()) return null;
        double[] r = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (double[] c : boxes) {
            for (int k = 0; k < 8; k++) {
                double[] p = m.apply((k & 1) == 0 ? c[0] : c[3], (k & 2) == 0 ? c[1] : c[4], (k & 4) == 0 ? c[2] : c[5]);
                for (int a = 0; a < 3; a++) {
                    r[a] = Math.min(r[a], p[a]);
                    r[a + 3] = Math.max(r[a + 3], p[a]);
                }
            }
        }
        return r;
    }
}
