package com.jams.relicforge.core.gore;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Wounds cut into a model's cube, a voxel a texture pixel (Jams playtest 2026-12-10: the painted-on marks never looked
 * like the mockups, where chunks are missing and the inside shows). A wound is a few {@link Op}s on the cube's voxel
 * grid: voxels taken away (a groove, a dent, a bite, a hole) or its surface repainted (char, rot, frost). What a hole
 * shows is the inside by role (design "Inner anatomy from role templates"): a limb is flesh round a bone core, a
 * trunk flesh over ribs and a spine with a dark cavity, a head a skull shell round dark; a skeleton is bone through.
 * Bone resists corrosion, so a corroded trunk ends as its ribs. {@link #mesh} turns the carved grid into quads: the
 * cube's own surface (textured with the creature's skin by the renderer) and the walls of the holes (flat colours,
 * darker the deeper they are), merged into as few quads as the shape allows. Pure, so every client carves the same
 * holes from the same seed.
 *
 * Grid and faces are the cube's own (model space: Y down, front -Z): faces 0 -X, 1 +X, 2 -Y, 3 +Y, 4 -Z, 5 +Z.
 */
public final class Carve {
    private Carve() {}

    /** What a cube is, for what its inside is made of. */
    public enum Role { LIMB, TRUNK, HEAD, OTHER }

    /** One change to the grid: voxels {@code min}..{@code max} (exclusive) taken away, or their surface painted {@code mat}. */
    public record Op(int[] min, int[] max, boolean remove, WoundMarks.Mat mat) {}

    /** One quad of the carved cube, in the cube's pixels: {@code mat} null for the skin (textured), else a flat colour shaded by {@code shade}. */
    public record Quad(int face, float[] pos, WoundMarks.Mat mat, float shade) {}

    // --- the wound ---------------------------------------------------------------------------------------------

    /**
     * The ops for a wound at {@code stage} (HURT or BROKEN; Broken keeps what Hurt cut and cuts more) by {@code family},
     * struck on face {@code face} of a cube {@code n} voxels across.
     */
    public static List<Op> wound(int[] n, int face, int stage, WoundFamily family, Role role, long seed) {
        List<Op> out = new ArrayList<>();
        if (family == null || !family.wounds() || stage < LimbState.HURT) return out;
        for (int s = LimbState.HURT; s <= Math.min(stage, LimbState.BROKEN); s++) stageOps(n, face, s, family, role, seed, out);
        return out;
    }

    private static void stageOps(int[] n, int face, int stage, WoundFamily family, Role role, long seed, List<Op> out) {
        Random r = new Random(seed * 0x9E3779B97F4A7C15L + face * 31L + stage * 7919L);
        F f = new F(n, face);
        boolean broken = stage == LimbState.BROKEN;
        int deep = Math.max(1, f.nd / 2);
        switch (family) {
            case CUT -> {
                // A groove across the face, deeper once it's broken.
                int len = Math.max(2, (int) Math.round(f.nu * (0.6 + 0.3 * r.nextDouble())));
                int u = r.nextInt(Math.max(1, f.nu - len + 1)), v = 1 + r.nextInt(Math.max(1, f.nv - 2));
                out.add(f.cut(u, v, len, 1, broken ? deep : 1));
            }
            case CRUSH -> {
                int s = broken ? 3 : 2;
                int u = f.ru(r, s), v = f.rv(r, s);
                out.add(f.paint(u - 1, v - 1, s + 2, s + 2, WoundMarks.Mat.DARK));
                out.add(f.cut(u, v, s, s, 1));
                if (broken) out.add(f.cut(u + 1, v + 1, 1, 1, deep));
            }
            case PIERCE -> {
                int u = f.ru(r, 1), v = f.rv(r, 1);
                out.add(f.paint(u - 1, v - 1, 3, 3, WoundMarks.Mat.DARK));
                out.add(f.cut(u, v, 1, 1, Math.max(1, f.nd - 1)));
            }
            case BURN -> {
                for (int i = 0; i < 2; i++) {
                    int w = 2 + r.nextInt(2), h = 2 + r.nextInt(3);
                    out.add(f.paint(f.ru(r, w), f.rv(r, h), w, h, WoundMarks.Mat.CHAR));
                }
                if (broken) out.add(f.cut(f.ru(r, 2), f.rv(r, 2), 2, 2, 1));
            }
            case BLAST -> {
                // Chunks blown out, at the edges and corners first: the cube loses its outline.
                for (int i = 0; i < 2; i++) {
                    int s = broken ? 3 : 2;
                    int u = r.nextBoolean() ? 0 : Math.max(0, f.nu - s), v = f.rv(r, s);
                    if (r.nextBoolean()) v = r.nextBoolean() ? 0 : Math.max(0, f.nv - s);
                    out.add(f.paint(u - 1, v - 1, s + 2, s + 2, WoundMarks.Mat.CHAR));
                    out.add(f.cut(u, v, s, s, broken ? deep : 1));
                    // ...and round the edge, into the side face.
                    out.add(f.cutEdge(u, v, s, s, broken ? 2 : 1));
                }
            }
            case FREEZE -> {
                for (int i = 0; i < 2; i++) {
                    int w = 2 + r.nextInt(2), h = 2 + r.nextInt(2);
                    out.add(f.paint(f.ru(r, w), f.rv(r, h), w, h, WoundMarks.Mat.ICE));
                }
                if (broken) out.add(f.cut(f.ru(r, 2), f.rv(r, 1), 2, 1, 1));
            }
            case SHOCK -> {
                // A branching scar down the face, burnt in.
                int u = f.ru(r, 1);
                for (int v = 0; v < f.nv; v++) {
                    u = Math.max(0, Math.min(f.nu - 1, u + r.nextInt(3) - 1));
                    out.add(broken && v % 3 == 1 ? f.cut(u, v, 1, 1, 1) : f.paint(u, v, 1, 1, WoundMarks.Mat.CHAR));
                }
            }
            case CORRODE -> {
                if (!broken) {
                    for (int i = 0; i < 3; i++) out.add(f.paint(f.ru(r, 2), f.rv(r, 2), 2, 2, WoundMarks.Mat.ROT));
                    out.add(f.cut(f.ru(r, 1), f.rv(r, 1), 1, 1, 1));
                } else {
                    // Eaten through to the bone (bone resists: what's left standing is ribs, spine or the bone core).
                    int w = Math.max(2, (int) Math.round(f.nu * 0.7)), h = Math.max(2, (int) Math.round(f.nv * 0.6));
                    int u = (f.nu - w) / 2, v = (f.nv - h) / 2;
                    out.add(f.paint(u - 1, v - 1, w + 2, h + 2, WoundMarks.Mat.ROT));
                    out.add(f.cut(u, v, w, h, Math.max(1, f.nd - 1)));
                }
            }
            case VOID -> {
                int w = Math.max(1, f.nu / 2), h = Math.max(1, f.nv / 3);
                out.add(f.cut(f.ru(r, w), f.rv(r, h), w, h, broken ? deep : 1));
            }
            case SPATIAL -> out.add(f.cut(0, f.rv(r, 1), f.nu, 1, broken ? deep : 1));
            case VERDANT -> {
                for (int i = 0; i < (broken ? 5 : 3); i++) out.add(f.paint(f.ru(r, 1), f.rv(r, 1), 1, 1, WoundMarks.Mat.SPROUT));
            }
            case BLEED -> {
                for (int i = 0; i < 2; i++) {
                    int u = f.ru(r, 1), v = f.rv(r, 3);
                    out.add(f.paint(u, v, 1, 3, WoundMarks.Mat.FLESH));
                    if (broken) out.add(f.cut(u, v, 1, 1, 1));
                }
            }
            default -> {
            }
        }
    }

    /** A face of the grid: its u, v and depth axes and sizes. */
    private static final class F {
        final int[] n;
        final int a, u, v, nu, nv, nd;
        final boolean positive;

        F(int[] n, int face) {
            this.n = n;
            a = face / 2;
            positive = (face & 1) == 1;
            u = a == 0 ? 2 : 0;
            v = a == 1 ? 2 : 1;
            nu = n[u];
            nv = n[v];
            nd = n[a];
        }

        int ru(Random r, int w) {
            return r.nextInt(Math.max(1, nu - w + 1));
        }

        int rv(Random r, int h) {
            return r.nextInt(Math.max(1, nv - h + 1));
        }

        /** The box w x h on the face at (pu, pv), {@code depth} voxels in from it, clipped to the grid. */
        int[][] box(int pu, int pv, int w, int h, int depth) {
            int[] lo = new int[3], hi = new int[3];
            lo[u] = Math.max(0, pu);
            hi[u] = Math.min(nu, pu + w);
            lo[v] = Math.max(0, pv);
            hi[v] = Math.min(nv, pv + h);
            int d = Math.max(1, Math.min(nd, depth));
            lo[a] = positive ? nd - d : 0;
            hi[a] = positive ? nd : d;
            return new int[][]{lo, hi};
        }

        Op cut(int pu, int pv, int w, int h, int depth) {
            int[][] b = box(pu, pv, w, h, depth);
            return new Op(b[0], b[1], true, null);
        }

        Op paint(int pu, int pv, int w, int h, WoundMarks.Mat mat) {
            return paint(pu, pv, w, h, mat, 1);
        }

        Op paint(int pu, int pv, int w, int h, WoundMarks.Mat mat, int depth) {
            int[][] b = box(pu, pv, w, h, depth);
            return new Op(b[0], b[1], false, mat);
        }

        /** A bite that runs round the edge: the same box, reaching {@code depth} into the neighbouring face along u. */
        Op cutEdge(int pu, int pv, int w, int h, int depth) {
            int[][] b = box(pu, pv, w, h, depth + 1);
            // Reach past the u edge it sits on (the bite takes the corner).
            if (pu <= 0) b[0][u] = 0;
            if (pu + w >= nu) b[1][u] = nu;
            return new Op(b[0], b[1], true, null);
        }
    }


    // --- one blow (gore impact pass: every blow carves where it landed, shaped by its weapon or delivery) ----------

    /** How big a blow's wound is, from the blow against max health: 0.35 (a punch) to 1.6 (a third of it or more). */
    public static double scale(double blowShare) {
        return Math.max(0.35, Math.min(1.6, Math.sqrt(Math.max(0, blowShare)) * 2.2));
    }

    /**
     * The ops for one blow struck on face {@code face} of a cube {@code n} voxels across, centred at {@code fu}, {@code fv}
     * (0..1 along the face's u and v axes), {@code k} big ({@link #scale}), shaped by {@code style} (or its family's
     * plain wound), {@code angle} 0..255 a half turn (a slash's swing), {@code elem} the element's surface (or null).
     * {@code broken}: the limb was Broken by it or before, so it cuts deeper. {@code fresh}: a beam's walls still glow.
     */
    public static void hit(int[] n, int face, double fu, double fv, double k, WoundStyle style, WoundFamily family, WoundMarks.Mat elem,
                           boolean broken, int angle, boolean fresh, Role role, long seed, List<Op> out) {
        if (family == null || !family.wounds()) return;
        Random r = new Random(seed * 0x9E3779B97F4A7C15L + face * 131L + (long) (fu * 977) * 31 + (long) (fv * 977));
        F f = new F(n, face);
        int cu = clamp((int) Math.floor(fu * f.nu), 0, f.nu - 1), cv = clamp((int) Math.floor(fv * f.nv), 0, f.nv - 1);
        int deep = Math.max(1, f.nd / 2), d1 = broken ? deep : k > 1.1 ? 2 : 1;
        double a = angle / 255.0 * Math.PI;
        int len = Math.max(2, (int) Math.round(Math.max(f.nu, f.nv) * 0.3 * k + 1));
        WoundStyle st = style == null || style == WoundStyle.FAMILY ? byFamily(family) : style;
        int before = out.size();
        switch (st) {
            case SLASH -> line(f, cu, cv, a, len, Math.max(1, d1), true, out);
            case CLEAVE -> {
                int l2 = Math.max(len, (int) Math.round(f.nu * 0.6 * k + 1));
                line(f, cu, cv, a, l2, Math.max(2, d1 + 1), true, out);
                line(f, cu + (Math.abs(Math.sin(a)) > 0.7 ? 1 : 0), cv + (Math.abs(Math.sin(a)) > 0.7 ? 0 : 1), a, l2, Math.max(1, d1), true, out);
            }
            case CHOP -> {
                // A V: the middle row deepest, the rows either side shallow (bone shows at the bottom on its own).
                int w = Math.max(2, (int) Math.round(f.nu * 0.4 * k + 1));
                out.add(f.cut(cu - w / 2, cv, w, 1, Math.max(2, deep + (broken ? 1 : 0))));
                out.add(f.cut(cu - w / 2, cv - 1, w, 1, 1));
                out.add(f.cut(cu - w / 2, cv + 1, w, 1, 1));
            }
            case STAB -> {
                int holes = 1 + (k > 0.8 ? 1 : 0) + r.nextInt(2);
                for (int i = 0; i < holes; i++) {
                    int u = cu + (i == 0 ? 0 : r.nextInt(3) - 1), v = cv + (i == 0 ? 0 : r.nextInt(3) - 1);
                    out.add(f.paint(u, v, 1, 1, WoundMarks.Mat.DARK));
                    out.add(f.cut(u, v, 1, 1, Math.max(2, f.nd - 1)));
                }
            }
            case PUNCTURE -> {
                int s = k > 0.9 ? 2 : 1;
                out.add(f.paint(cu - 1, cv - 1, s + 2, s + 2, WoundMarks.Mat.DARK));
                out.add(f.cut(cu, cv, s, s, k > 1.2 || broken ? f.nd : Math.max(2, deep)));
            }
            case TRIDENT -> {
                for (int i = -1; i <= 1; i++) out.add(f.cut(cu + i * 2, cv, 1, 1, Math.max(2, deep)));
            }
            case CRATER, DENTS -> {
                int s = Math.max(1, (int) Math.round(1.5 * k + (broken ? 1 : 0)));
                out.add(f.paint(cu - 1 - s / 2, cv - 1 - s / 2, s + 2, s + 2, WoundMarks.Mat.DARK));
                out.add(f.cut(cu - s / 2, cv - s / 2, s, s, 1));
                if (s >= 2) out.add(f.cut(cu, cv, 1, 1, broken ? deep : 2));
                if (st == WoundStyle.DENTS && k > 0.6) out.add(f.cut(cu + 2, cv + 1, 1, 1, 1));
            }
            case SPIKE -> {
                out.add(f.paint(cu - 2, cv - 2, 5, 5, WoundMarks.Mat.DARK));
                out.add(f.cut(cu - 1, cv - 1, 3, 3, 1));
                out.add(f.cut(cu, cv, 1, 1, Math.max(3, f.nd - 1)));
            }
            case HOOK -> {
                line(f, cu - len / 2, cv, 0, len, Math.max(1, d1), false, out);
                int end = cu + len / 2;
                out.add(f.cut(end, cv, 1, 3, 1));
                // The flap: raw flesh below the gash.
                out.add(f.paint(cu - len / 2, cv + 1, Math.max(1, len - 1), 1, WoundMarks.Mat.FLESH));
            }
            case RAKE -> {
                for (int i = -1; i <= 1; i++) {
                    double ox = -Math.sin(a) * i * 2, oy = Math.cos(a) * i * 2;
                    line(f, cu + (int) Math.round(ox), cv + (int) Math.round(oy), a, len, 1, false, out);
                }
            }
            case BRUISE -> {
                int s = Math.max(1, (int) Math.round(2 * k));
                out.add(f.paint(cu - s / 2, cv - s / 2, s + 1, s, WoundMarks.Mat.DARK));
                if (k > 0.7 || broken) out.add(f.cut(cu, cv, 1, 1, 1));
                // A split lip: the head's front, low down.
                if (role == Role.HEAD && face == 4 && r.nextInt(3) == 0) out.add(f.cut(f.nu / 2 - 1 + r.nextInt(2), f.nv - 2, 1, 1, 1));
            }
            case ARROW, BOLT, RIVET -> {
                out.add(f.paint(cu - 1, cv - 1, 3, 3, WoundMarks.Mat.DARK));
                out.add(f.cut(cu, cv, 1, 1, st == WoundStyle.BOLT ? Math.max(2, f.nd - 1) : 2));
            }
            case LODGED -> {
                out.add(f.paint(cu - 1, cv - 1, 3, 3, elem != null ? elem : WoundMarks.Mat.DARK));
                out.add(f.cut(cu, cv, 1, 1, Math.max(2, deep)));
            }
            case BORE -> {
                // A tunnel along the line, its walls lit (or the element's surface once they cool).
                int s = k > 1.0 ? 2 : 1;
                WoundMarks.Mat wallM = fresh ? WoundMarks.Mat.GLOW : elem != null ? elem : WoundMarks.Mat.CHAR;
                out.add(f.paint(cu - 1, cv - 1, s + 2, s + 2, wallM, f.nd));
                out.add(f.cut(cu, cv, s, s, broken || k > 0.9 ? f.nd : Math.max(2, deep + 1)));
            }
            case PELLETS -> {
                int m = 2 + r.nextInt(3);
                for (int i = 0; i < m; i++) {
                    int u = cu + r.nextInt(5) - 2, v = cv + r.nextInt(5) - 2;
                    if (elem != null) out.add(f.paint(u - 1, v, 3, 1, elem));
                    out.add(f.cut(u, v, 1, 1, 1));
                }
            }
            case BLOWOUT -> {
                int s = broken ? 3 : k > 0.9 ? 3 : 2;
                WoundMarks.Mat rim = elem != null ? elem : WoundMarks.Mat.CHAR;
                for (int i = 0; i < 2; i++) {
                    int u = i == 0 ? cu - s / 2 : (r.nextBoolean() ? 0 : Math.max(0, f.nu - s)), v = i == 0 ? cv - s / 2 : f.rv(r, s);
                    out.add(f.paint(u - 1, v - 1, s + 2, s + 2, rim));
                    out.add(f.cut(u, v, s, s, broken ? deep : 1));
                    if (i == 1) out.add(f.cutEdge(u, v, s, s, broken ? 2 : 1));
                }
            }
            case NICKS -> {
                for (int i = 0; i < 3; i++) {
                    double aa = a + (r.nextDouble() - 0.5) * 1.6;
                    line(f, cu + r.nextInt(5) - 2, cv + r.nextInt(5) - 2, aa, Math.max(2, len - 1), 1, false, out);
                }
            }
            case THOUSAND_NICKS -> {
                for (int i = 0; i < 6 + (int) (8 * k); i++) out.add(f.cut(r.nextInt(f.nu), r.nextInt(f.nv), 1, 1, 1));
            }
            case SURFACE -> {
                WoundMarks.Mat m = elem != null ? elem : wall(family) != null ? wall(family) : WoundMarks.Mat.DARK;
                int w = Math.max(2, (int) Math.round(f.nu * Math.min(1, 0.5 * k + 0.3))), h = Math.max(2, (int) Math.round(f.nv * Math.min(1, 0.5 * k + 0.3)));
                out.add(f.paint(cu - w / 2, cv - h / 2, w, h, m));
            }
            case BRANCH -> {
                int u = cu;
                int rows = Math.max(3, (int) Math.round(f.nv * 0.6 * k));
                for (int v = cv - rows / 2; v < cv + rows / 2 + 1; v++) {
                    u = clamp(u + r.nextInt(3) - 1, 0, f.nu - 1);
                    out.add(broken && v % 3 == 1 ? f.cut(u, v, 1, 1, 1) : f.paint(u, v, 1, 1, WoundMarks.Mat.CHAR));
                    if (r.nextInt(4) == 0) out.add(f.paint(u + (r.nextBoolean() ? 1 : -1), v, 1, 1, WoundMarks.Mat.CHAR));
                }
            }
            case SLICE -> out.add(f.cut(0, cv, f.nu, 1, broken ? deep : Math.max(1, d1)));
            case SWAP -> {
                int s = Math.max(2, (int) Math.round(2.5 * k));
                out.add(f.paint(cu - s / 2, cv - s / 2, s, s, WoundMarks.Mat.SKIN));
                out.add(f.cut(cu - s / 2, cv - s / 2 - 1, s, 1, 1));
            }
            case ERASE -> {
                for (int i = 0; i < (broken ? 3 : 2); i++) {
                    int s = 1 + r.nextInt(2);
                    int u = cu + r.nextInt(3) - 1 - s / 2, v = cv + r.nextInt(3) - 1 - s / 2;
                    out.add(f.paint(u - 1, v - 1, s + 2, s + 2, WoundMarks.Mat.DARK));
                    out.add(f.cut(u, v, s, s, Math.max(2, deep)));
                }
            }
            case BITE -> {
                for (int i = -2; i <= 2; i += 2) {
                    out.add(f.cut(cu + i, cv - 1, 1, 1, 1));
                    out.add(f.cut(cu + i, cv + 1, 1, 1, 1));
                }
            }
            case BULLET -> {
                out.add(f.paint(cu - 1, cv - 1, 3, 3, WoundMarks.Mat.DARK));
                // A round goes deep; one that passes clean through leaves a tunnel.
                out.add(f.cut(cu, cv, 1, 1, k > 0.9 || broken ? f.nd : Math.max(2, deep + 1)));
            }
            case EXIT -> {
                // Bigger than the way in, ragged, the flesh round it pushed out raw.
                int s = k > 1.0 ? 3 : 2;
                out.add(f.paint(cu - s / 2 - 1, cv - s / 2 - 1, s + 2, s + 2, WoundMarks.Mat.FLESH));
                out.add(f.cut(cu - s / 2, cv - s / 2, s, s, Math.max(2, deep)));
                out.add(f.cut(cu - s / 2 + r.nextInt(s), cv - s / 2 - 1, 1, 1, 1));
                out.add(f.cut(cu - s / 2 - 1, cv - s / 2 + r.nextInt(s), 1, 1, 1));
            }
            default -> familyHit(f, cu, cv, k, family, broken, deep, r, out);
        }
        // The element's surface round whatever was cut (fire chars the rim, ice frosts it), if the style left none.
        if (elem != null && st != WoundStyle.SURFACE && st != WoundStyle.BORE && st != WoundStyle.LODGED && out.size() > before) {
            out.add(before, f.paint(cu - 2, cv - 2, 5, 5, elem));
        }
    }

    /** What a blow with no style of its own looks like: its family's wound, small, at the hit. */
    private static WoundStyle byFamily(WoundFamily f) {
        return switch (f) {
            case CUT -> WoundStyle.SLASH;
            case CRUSH -> WoundStyle.CRATER;
            case PIERCE -> WoundStyle.PUNCTURE;
            case BLAST -> WoundStyle.BLOWOUT;
            case SHOCK -> WoundStyle.BRANCH;
            case VOID -> WoundStyle.ERASE;
            case SPATIAL -> WoundStyle.SLICE;
            default -> WoundStyle.FAMILY;
        };
    }

    private static void familyHit(F f, int cu, int cv, double k, WoundFamily family, boolean broken, int deep, Random r, List<Op> out) {
        int s = Math.max(2, (int) Math.round(2 * k + 0.5));
        switch (family) {
            case BURN -> {
                out.add(f.paint(cu - s / 2, cv - s / 2, s + 1, s, WoundMarks.Mat.CHAR));
                if (broken || k > 1) out.add(f.cut(cu, cv, 1 + (k > 1.2 ? 1 : 0), 1, 1));
            }
            case FREEZE -> {
                out.add(f.paint(cu - s / 2, cv - s / 2, s, s + 1, WoundMarks.Mat.ICE));
                if (broken) out.add(f.cut(cu, cv, 2, 1, 1));
            }
            case CORRODE -> {
                out.add(f.paint(cu - s / 2, cv - s / 2, s + 1, s + 1, WoundMarks.Mat.ROT));
                out.add(f.cut(cu, cv, 1, 1, broken ? deep : 1));
            }
            case VERDANT -> {
                for (int i = 0; i < 2 + (broken ? 2 : 0); i++) out.add(f.paint(cu + r.nextInt(3) - 1, cv + r.nextInt(3) - 1, 1, 1, WoundMarks.Mat.SPROUT));
            }
            case BLEED -> {
                out.add(f.paint(cu, cv, 1, 3, WoundMarks.Mat.FLESH));
                out.add(f.cut(cu, cv, 1, 1, 1));
            }
            default -> out.add(f.cut(cu, cv, 1, 1, 1));
        }
    }

    /** A line of 1x1 cuts from about ({@code cu}, {@code cv}) at angle {@code a}, deepest in the middle if {@code taper}. */
    private static void line(F f, int cu, int cv, double a, int len, int depth, boolean taper, List<Op> out) {
        double du = Math.cos(a), dv = Math.sin(a);
        int lastU = Integer.MIN_VALUE, lastV = Integer.MIN_VALUE;
        for (int i = 0; i < len * 2; i++) {
            double t = (i / 2.0) - (len - 1) / 2.0;
            int u = cu + (int) Math.round(du * t), v = cv + (int) Math.round(dv * t);
            if (u == lastU && v == lastV) continue;
            lastU = u;
            lastV = v;
            double mid = 1 - Math.abs(t) / Math.max(1, len / 2.0);
            int d = taper ? Math.max(1, (int) Math.round(depth * (0.4 + 0.6 * mid))) : depth;
            out.add(f.cut(u, v, 1, 1, d));
        }
    }

    private static int clamp(int x, int lo, int hi) {
        return Math.max(lo, Math.min(hi, x));
    }

    /**
     * What a lodged wound leaves sticking out (in the cube's pixels: two corners), or null: an arrow's shaft, a bolt,
     * a rivet head, a conjured blade. Straight out of the face at the hit.
     */
    public static float[][] lodged(float[] min, float[] max, int[] n, int face, double fu, double fv, WoundStyle style) {
        if (style == null || !style.lodges()) return null;
        F f = new F(n, face);
        int cu = clamp((int) Math.floor(fu * f.nu), 0, f.nu - 1), cv = clamp((int) Math.floor(fv * f.nv), 0, f.nv - 1);
        float su = (max[f.u] - min[f.u]) / f.nu, sv = (max[f.v] - min[f.v]) / f.nv;
        float pu = min[f.u] + (cu + 0.5f) * su, pv = min[f.v] + (cv + 0.5f) * sv;
        float halfU, halfV, out, in;
        switch (style) {
            case RIVET -> { halfU = 1f; halfV = 1f; out = 0.75f; in = 0.25f; }
            case LODGED -> { halfU = 0.5f; halfV = 1f; out = 6f; in = 2f; }
            case BOLT -> { halfU = 0.5f; halfV = 0.5f; out = 3f; in = 2f; }
            default -> { halfU = 0.5f; halfV = 0.5f; out = 5f; in = 1.5f; }
        }
        float surface = f.positive ? max[f.a] : min[f.a];
        float sign = f.positive ? 1 : -1;
        float[] lo = new float[3], hi = new float[3];
        lo[f.u] = pu - halfU;
        hi[f.u] = pu + halfU;
        lo[f.v] = pv - halfV;
        hi[f.v] = pv + halfV;
        float a0 = surface - sign * in, a1 = surface + sign * out;
        lo[f.a] = Math.min(a0, a1);
        hi[f.a] = Math.max(a0, a1);
        return new float[][]{lo, hi};
    }

    // --- the inside -------------------------------------------------------------------------------------------

    /** How far a voxel is in from the cube's outside (0 on the surface). */
    static int depth(int[] n, int x, int y, int z) {
        return Math.min(Math.min(Math.min(x, n[0] - 1 - x), Math.min(y, n[1] - 1 - y)), Math.min(z, n[2] - 1 - z));
    }

    /** What a voxel is made of inside, by the cube's role (and a skeleton is bone through). */
    public static WoundMarks.Mat inside(int[] n, int x, int y, int z, Role role, GoreFluid fluid) {
        int d = depth(n, x, y, z);
        if (fluid == GoreFluid.DUST) return WoundMarks.Mat.BONE;
        switch (role) {
            case LIMB -> {
                // Bone core down the long axis, a quarter of the width (at least a pixel each way).
                int l = n[0] >= n[1] && n[0] >= n[2] ? 0 : n[1] >= n[2] ? 1 : 2;
                int[] p = {x, y, z};
                boolean core = true;
                for (int k = 0; k < 3; k++) {
                    if (k == l) continue;
                    double c = (n[k] - 1) / 2.0, half = Math.max(0.5, n[k] / 8.0);
                    if (Math.abs(p[k] - c) > half) core = false;
                }
                return core && d >= 1 ? WoundMarks.Mat.BONE : WoundMarks.Mat.FLESH;
            }
            case TRUNK -> {
                if (d == 0) return WoundMarks.Mat.FLESH;
                // Spine one in from the back (+Z), down the middle; ribs every second row over the upper two thirds.
                double cx = (n[0] - 1) / 2.0;
                if (z == n[2] - 2 && Math.abs(x - cx) <= Math.max(0.5, n[0] / 8.0)) return WoundMarks.Mat.BONE;
                if (d == 1 && y < n[1] * 2 / 3 && y % 2 == 1) return WoundMarks.Mat.BONE;
                return d >= 2 ? WoundMarks.Mat.DARK : WoundMarks.Mat.FLESH;
            }
            case HEAD -> {
                if (d == 0) return WoundMarks.Mat.FLESH;
                return d == 1 ? WoundMarks.Mat.BONE : WoundMarks.Mat.DARK;
            }
            default -> {
                return WoundMarks.Mat.FLESH;
            }
        }
    }

    /** What the walls of a family's wounds turn to near the surface (burnt, rotted, frozen, blackened), or null. */
    static WoundMarks.Mat wall(WoundFamily f) {
        if (f == null) return null;
        return switch (f) {
            case BURN, BLAST, SHOCK -> WoundMarks.Mat.CHAR;
            case CORRODE -> WoundMarks.Mat.ROT;
            case FREEZE -> WoundMarks.Mat.ICE;
            case VOID -> WoundMarks.Mat.DARK;
            default -> null;
        };
    }

    // --- the mesh ---------------------------------------------------------------------------------------------

    /**
     * The carved cube {@code min}..{@code max} (pixels) on a grid of {@code n} voxels as quads. The cube's own surface
     * where it's left is skin (mat null: the renderer textures it); the walls and floors of what was taken show the
     * inside; painted surface shows its paint.
     */
    public static List<Quad> mesh(float[] min, float[] max, int[] n, List<Op> ops, Role role, WoundFamily family, GoreFluid fluid) {
        return mesh(min, max, n, ops, role, family, fluid, false);
    }

    /** As {@link #mesh}; {@code skinOnly} for an overlay layer (a hat, a jacket): holes in it, but no inside or paint drawn. */
    public static List<Quad> mesh(float[] min, float[] max, int[] n, List<Op> ops, Role role, WoundFamily family, GoreFluid fluid, boolean skinOnly) {
        List<PieceQuad> all = grid(min, max, n, null, null, ops, role, family, fluid, skinOnly);
        List<Quad> out = new ArrayList<>(all.size());
        for (PieceQuad q : all) out.add(q.quad());
        return out;
    }

    /**
     * Grid mesher behind {@link #mesh} and {@link #meshPiece}: {@code shape} (null for all) says which voxels the body
     * has at all, {@code owner} which box each came from (the skin quads carry it, for their texture).
     */
    private static List<PieceQuad> grid(float[] min, float[] max, int[] n, boolean[] shape, int[] owner, List<Op> ops, Role role,
                                        WoundFamily family, GoreFluid fluid, boolean skinOnly) {
        int nx = n[0], ny = n[1], nz = n[2];
        boolean[] solid = new boolean[nx * ny * nz];
        if (shape == null) java.util.Arrays.fill(solid, true);
        else System.arraycopy(shape, 0, solid, 0, solid.length);
        WoundMarks.Mat[] paint = new WoundMarks.Mat[solid.length];
        boolean corrode = family == WoundFamily.CORRODE;
        for (Op op : ops) {
            for (int x = op.min[0]; x < op.max[0]; x++)
                for (int y = op.min[1]; y < op.max[1]; y++)
                    for (int z = op.min[2]; z < op.max[2]; z++) {
                        int i = (x * ny + y) * nz + z;
                        if (shape != null && !shape[i]) continue;
                        if (op.remove) {
                            // Bone stands up to rot.
                            if (corrode && inside(n, x, y, z, role, fluid) == WoundMarks.Mat.BONE) continue;
                            solid[i] = false;
                        } else if (!skinOnly) {
                            // An overlay layer floats a half pixel off the skin: paint on it would hang in the air
                            // as a dark frame (Jams playtest 2026-12-10), so it only takes the holes.
                            paint[i] = op.mat;
                        }
                    }
        }
        WoundMarks.Mat wallMat = wall(family);
        float[] size = {(max[0] - min[0]) / nx, (max[1] - min[1]) / ny, (max[2] - min[2]) / nz};
        List<PieceQuad> out = new ArrayList<>();
        int[] dims = {nx, ny, nz};
        for (int face = 0; face < 6; face++) {
            int a = face / 2;
            boolean positive = (face & 1) == 1;
            int ua = a == 0 ? 2 : 0, va = a == 1 ? 2 : 1;
            int nu = dims[ua], nv = dims[va];
            for (int k = 0; k < dims[a]; k++) {
                // Each cell's look on this slice: 0 none, 1 skin, else 2 + mat * 8 + shade step.
                int[] key = new int[nu * nv];
                for (int iu = 0; iu < nu; iu++) {
                    for (int iv = 0; iv < nv; iv++) {
                        int[] p = new int[3];
                        p[a] = k;
                        p[ua] = iu;
                        p[va] = iv;
                        int idx = (p[0] * ny + p[1]) * nz + p[2];
                        if (!solid[idx]) continue;
                        int nk = positive ? k + 1 : k - 1;
                        boolean outside = nk < 0 || nk >= dims[a];
                        if (!outside) {
                            int[] q = p.clone();
                            q[a] = nk;
                            int qi = (q[0] * ny + q[1]) * nz + q[2];
                            if (solid[qi]) continue;
                            // Next to where the body never was: that's its outside too.
                            if (shape != null && !shape[qi]) outside = true;
                        }
                        if (!outside && skinOnly) continue;
                        int d = depth(n, p[0], p[1], p[2]);
                        WoundMarks.Mat m;
                        int shade;
                        if (outside) {
                            m = paint[idx];
                            shade = 0;
                            if (m == null) {
                                key[iu * nv + iv] = SKIN_KEY + (owner == null ? 0 : owner[idx]);
                                continue;
                            }
                        } else {
                            m = inside(n, p[0], p[1], p[2], role, fluid);
                            if (wallMat != null && d <= 1 && m != WoundMarks.Mat.BONE) m = wallMat;
                            // A painted voxel shows its paint on the walls of a hole too (a bore's glowing walls).
                            if (paint[idx] != null && paint[idx] != WoundMarks.Mat.SKIN) m = paint[idx];
                            shade = Math.min(4, d + 1);
                        }
                        key[iu * nv + iv] = 2 + m.ordinal() * 8 + shade;
                    }
                }
                // Greedy: grow each unclaimed cell into the widest, then tallest, run of its look.
                boolean[] done = new boolean[key.length];
                for (int iu = 0; iu < nu; iu++) {
                    for (int iv = 0; iv < nv; iv++) {
                        int c = key[iu * nv + iv];
                        if (c == 0 || done[iu * nv + iv]) continue;
                        int w = 1;
                        while (iu + w < nu && key[(iu + w) * nv + iv] == c && !done[(iu + w) * nv + iv]) w++;
                        int h = 1;
                        grow:
                        while (iv + h < nv) {
                            for (int t = 0; t < w; t++) if (key[(iu + t) * nv + iv + h] != c || done[(iu + t) * nv + iv + h]) break grow;
                            h++;
                        }
                        for (int t = 0; t < w; t++) for (int s = 0; s < h; s++) done[(iu + t) * nv + iv + s] = true;
                        float plane = min[a] + (positive ? k + 1 : k) * size[a];
                        float u0 = min[ua] + iu * size[ua], u1 = min[ua] + (iu + w) * size[ua];
                        float v0 = min[va] + iv * size[va], v1 = min[va] + (iv + h) * size[va];
                        float[] pos = new float[12];
                        float[][] corners = {{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}};
                        for (int q = 0; q < 4; q++) {
                            pos[q * 3 + a] = plane;
                            pos[q * 3 + ua] = corners[q][0];
                            pos[q * 3 + va] = corners[q][1];
                        }
                        if (c >= SKIN_KEY) {
                            out.add(new PieceQuad(c - SKIN_KEY, new Quad(face, pos, null, 1)));
                        } else {
                            int code = c - 2;
                            WoundMarks.Mat m = WoundMarks.Mat.values()[code / 8];
                            int shade = code % 8;
                            out.add(new PieceQuad(-1, new Quad(face, pos, m, Math.max(0.55f, 1 - 0.12f * shade))));
                        }
                    }
                }
            }
        }
        return out;
    }


    /** Skin cells' looks start here in the mesher (box index added); paint and inside are below it. */
    private static final int SKIN_KEY = 1 << 20;

    /** A quad of a carved piece: {@code box} the box whose skin it is (index into the boxes given), -1 for an inside wall or paint. */
    public record PieceQuad(int box, Quad quad) {}

    /**
     * A piece made of several boxes (a Facsimile's limb: Jams 2026-12-16, its wounds were cut box by box and never
     * read as one chunk out of the body), carved as one: the boxes, all turned the same way and given in one frame
     * (pixels), are laid on one grid a voxel a pixel from {@link #pieceOrigin}; {@code ops} are on that grid
     * ({@link #hitPiece}). Faces where two boxes meet are inside, and show the inside where a wound opens them; the skin
     * quads say which box they belong to, for its texture. Box edges are rounded to whole pixels.
     */
    public static List<PieceQuad> meshPiece(List<float[]> boxes, List<Op> ops, Role role, WoundFamily family, GoreFluid fluid) {
        int[] o = pieceOrigin(boxes), n = pieceSize(boxes);
        boolean[] shape = new boolean[n[0] * n[1] * n[2]];
        int[] owner = new int[shape.length];
        for (int b = boxes.size() - 1; b >= 0; b--) {
            float[] box = boxes.get(b);
            int[] lo = new int[3], hi = new int[3];
            for (int k = 0; k < 3; k++) {
                lo[k] = Math.max(0, Math.round(Math.min(box[k], box[k + 3])) - o[k]);
                hi[k] = Math.min(n[k], Math.round(Math.max(box[k], box[k + 3])) - o[k]);
            }
            for (int x = lo[0]; x < hi[0]; x++)
                for (int y = lo[1]; y < hi[1]; y++)
                    for (int z = lo[2]; z < hi[2]; z++) {
                        int i = (x * n[1] + y) * n[2] + z;
                        shape[i] = true;
                        owner[i] = b;  // (the first box given wins where they overlap)
                    }
        }
        float[] min = {o[0], o[1], o[2]}, max = {o[0] + n[0], o[1] + n[1], o[2] + n[2]};
        return grid(min, max, n, shape, owner, ops, role, family, fluid, false);
    }

    /** Where a piece's grid starts (whole pixels, the boxes' {min x, min y, min z, max x, max y, max z}). */
    public static int[] pieceOrigin(List<float[]> boxes) {
        int[] o = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        for (float[] b : boxes) for (int k = 0; k < 3; k++) o[k] = Math.min(o[k], Math.round(Math.min(b[k], b[k + 3])));
        return o;
    }

    /** A piece's grid size, voxels. */
    public static int[] pieceSize(List<float[]> boxes) {
        int[] o = pieceOrigin(boxes), n = {1, 1, 1};
        for (float[] b : boxes) for (int k = 0; k < 3; k++) n[k] = Math.max(n[k], Math.round(Math.max(b[k], b[k + 3])) - o[k]);
        return n;
    }

    /**
     * One blow on a piece ({@link #hit}'s ops, on the piece's grid): {@code at} the point struck in the boxes' frame
     * (pixels), {@code face} the face of the piece it came in through. The wound starts where the body's surface is
     * under that point, not at the piece's outer bounds, so a blow on a narrower box of it (a forearm beside a broad
     * shoulder) still bites into that box.
     */
    public static void hitPiece(List<float[]> boxes, double[] at, int face, double k, WoundStyle style, WoundFamily family, WoundMarks.Mat elem,
                                boolean broken, int angle, boolean fresh, Role role, long seed, List<Op> out) {
        int[] o = pieceOrigin(boxes), n = pieceSize(boxes);
        int a = face / 2, ua = a == 0 ? 2 : 0, va = a == 1 ? 2 : 1;
        boolean positive = (face & 1) == 1;
        double fu = Math.max(0, Math.min(0.999, (at[ua] - o[ua]) / n[ua])), fv = Math.max(0, Math.min(0.999, (at[va] - o[va]) / n[va]));
        // How far in from the piece's bounds the body starts, along the blow's column.
        int cu = (int) Math.floor(fu * n[ua]), cv = (int) Math.floor(fv * n[va]), in = 0;
        column:
        for (; in < n[a]; in++) {
            double c = positive ? o[a] + n[a] - in - 0.5 : o[a] + in + 0.5;
            for (float[] b : boxes) {
                double[] p = new double[3];
                p[a] = c;
                p[ua] = o[ua] + cu + 0.5;
                p[va] = o[va] + cv + 0.5;
                boolean inside = true;
                for (int q = 0; q < 3 && inside; q++) inside = p[q] >= Math.round(Math.min(b[q], b[q + 3])) && p[q] <= Math.round(Math.max(b[q], b[q + 3]));
                if (inside) break column;
            }
        }
        if (in >= n[a]) in = 0;
        int before = out.size();
        hit(n, face, fu, fv, k, style, family, elem, broken, angle, fresh, role, seed, out);
        if (in == 0) return;
        for (int i = before; i < out.size(); i++) {
            Op op = out.get(i);
            int[] lo = op.min.clone(), hi = op.max.clone();
            int d = positive ? -in : in;
            lo[a] = Math.max(0, Math.min(n[a], lo[a] + d));
            hi[a] = Math.max(0, Math.min(n[a], hi[a] + d));
            out.set(i, new Op(lo, hi, op.remove, op.mat));
        }
    }

    /** Ops made for a grid of {@code from} voxels, laid on a grid of {@code to} (a head's wound on its hat layer). */
    public static List<Op> rescale(List<Op> ops, int[] from, int[] to) {
        List<Op> out = new ArrayList<>(ops.size());
        for (Op op : ops) {
            int[] lo = new int[3], hi = new int[3];
            for (int k = 0; k < 3; k++) {
                lo[k] = (int) Math.floor(op.min[k] * (double) to[k] / from[k]);
                hi[k] = Math.max(lo[k] + 1, (int) Math.ceil(op.max[k] * (double) to[k] / from[k]));
                hi[k] = Math.min(to[k], hi[k]);
            }
            out.add(new Op(lo, hi, op.remove, op.mat));
        }
        return out;
    }

    /** Voxels across a cube of this size: a pixel each, at least one. */
    public static int voxels(double size) {
        return Math.max(1, (int) Math.round(size));
    }
}
