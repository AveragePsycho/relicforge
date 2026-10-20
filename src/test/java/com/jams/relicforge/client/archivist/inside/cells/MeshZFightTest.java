package com.jams.relicforge.client.archivist.inside.cells;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * No two quads of a cell's, guardian's or the Heart's mesh lie in one plane and overlap (tools/zfight.py does this for
 * the block models; these meshes are built in Java). The renderers draw both faces of every quad, so a shared plane
 * flickers whichever way the two quads face. Each mesh is built at a spread of times and poses.
 */
class MeshZFightTest {
    interface Build {
        void build(CellMesh m, float t, float p);
    }

    /** Planes nearer than this are one plane; overlaps smaller than this (in square blocks) are slivers at a shared edge. */
    static final float PLANE = 0.0002f, AREA = 2e-4f;

    @Test
    void cells() {
        for (boolean g : new boolean[] {false, true}) {
            check("engulfer", (m, t, p) -> CellModels.engulfer(m, g, t, p, 7));
            check("swarmer", (m, t, p) -> CellModels.swarmer(m, g, t, t * 0.07f, 7));
            check("marker", (m, t, p) -> CellModels.marker(m, g, t, 7));
            check("lancer", (m, t, p) -> CellModels.lancer(m, g, t, t * 0.15f, p, p, 7));
            check("mender", (m, t, p) -> CellModels.mender(m, g, t, p, 7));
            check("scribe", (m, t, p) -> CellModels.scribe(m, g, t, p, 7));
            check("censor", (m, t, p) -> CellModels.censor(m, g, t, 6 * p, 7));
            check("redactor", (m, t, p) -> CellModels.redactor(m, g, t, 1, p, 7));
            check("quill", (m, t, p) -> CellModels.quill(m, g, t, p, 7));
        }
        check("echo", (m, t, p) -> CellModels.echo(m, t, t * 0.1f, 1, p, 0xB06BFF, 1, 7));
        check("inkPool", (m, t, p) -> CellModels.inkPool(m, t, 0.2f + 0.8f * p, 7));
    }

    @Test
    void guardians() {
        check("phagocyte", (m, t, p) -> GuardianModels.phagocyte(m, t, p * 7, p, p * 0.7f, p, 1 - p, 7));
        check("curator", (m, t, p) -> GuardianModels.curator(m, t, p, p, p, p, p * 0.5f, p * 2 - 1, 7));
        check("scrivener", (m, t, p) -> GuardianModels.scrivener(m, t, p, p * 0.6f, 1 - p, p * 0.5f, 7));
        check("inkwell", (m, t, p) -> GuardianModels.inkwell(m, t, p, 7));
        check("inkLine", (m, t, p) -> GuardianModels.inkLine(m, t, -4, 3, 4, 3, 0.1f + 0.9f * p, p, 7));
    }

    @Test
    void heart() {
        float[] base = {0, 0, 0}, tip = {3, 6, 2};
        check("heart", (m, t, p) -> HeartModels.heart(m, t, p, 7));
        check("tendril", (m, t, p) -> HeartModels.tendril(m, t, base, tip, p, p, 7));
        check("fallen", (m, t, p) -> HeartModels.fallen(m, t, t * 0.1f, p, 0, p, p, 7));
        check("fallen grab", (m, t, p) -> HeartModels.fallen(m, t, 0, 0, p, 1, p, 7));
        check("lastStand", (m, t, p) -> HeartModels.lastStand(m, t, p, 7));
    }

    /**
     * Fights allowed a mesh over all its sampled frames: limbs swinging past each other can meet in one plane for an
     * instant (a frame's flicker no one sees); anything held pose after pose is a real fight.
     */
    static final int TRANSIENT = 4;

    /** Set by {@link #main}: print every mesh's fights instead of failing. */
    static boolean report;

    static void check(String name, Build b) {
        List<String> bad = fights(name, b);
        if (report) {
            System.out.println(name + ": " + bad.size());
            for (String s : bad) System.out.println("  " + s);
            return;
        }
        assertTrue(bad.size() <= TRANSIENT, name + ": " + bad.size() + " coplanar overlaps, e.g.\n  " + String.join("\n  ", bad.subList(0, Math.min(8, bad.size()))));
    }

    /** Every frame's overlapping coplanar quad pairs, described. */
    static List<String> fights(String name, Build b) {
        List<String> out = new ArrayList<>();
        CellMesh m = new CellMesh();
        for (float t = 0; t < 400; t += 53.3f) {
            for (float p = 0; p <= 1; p += 0.25f) {
                m.clear();
                b.build(m, t, p);
                frame(m, String.format("t %.1f p %.2f", t, p), out);
            }
        }
        return out;
    }

    /** A quad: its 4 corners, unit normal (canonical sign), plane offset, layer and colour. */
    record Quad(float[] p, float nx, float ny, float nz, float d, int layer, int index, float r, float g, float b, float ox, float oy, float oz) {}

    static void frame(CellMesh m, String when, List<String> out) {
        List<Quad> qs = new ArrayList<>();
        for (int layer = 0; layer < CellMesh.LAYERS; layer++) {
            float[] d = m.data(layer);
            int n = m.vertices(layer) / 4;
            for (int q = 0; q < n; q++) {
                int o = q * 4 * CellMesh.STRIDE;
                float[] p = new float[12];
                for (int v = 0; v < 4; v++) {
                    System.arraycopy(d, o + v * CellMesh.STRIDE, p, v * 3, 3);
                }
                // the normal from the corners (a degenerate quad has none and can't fight)
                float ax = p[3] - p[0], ay = p[4] - p[1], az = p[5] - p[2], bx = p[9] - p[0], by = p[10] - p[1], bz = p[11] - p[2];
                float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx, l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (l < 1e-7f) continue;
                nx /= l;
                ny /= l;
                nz /= l;
                // drawn both faces: a plane and its flip are one
                float big = Math.abs(nx) >= Math.abs(ny) && Math.abs(nx) >= Math.abs(nz) ? nx : Math.abs(ny) >= Math.abs(nz) ? ny : nz;
                if (big < 0) {
                    nx = -nx;
                    ny = -ny;
                    nz = -nz;
                }
                float dd = nx * p[0] + ny * p[1] + nz * p[2];
                qs.add(new Quad(p, nx, ny, nz, dd, layer, q, d[o + 6], d[o + 7], d[o + 8], d[o + 3], d[o + 4], d[o + 5]));
            }
        }
        qs.sort((a, c) -> Float.compare(a.d, c.d));
        for (int i = 0; i < qs.size(); i++) {
            Quad a = qs.get(i);
            for (int j = i + 1; j < qs.size() && qs.get(j).d - a.d < PLANE; j++) {
                Quad c = qs.get(j);
                if (a.nx * c.nx + a.ny * c.ny + a.nz * c.nz < 0.99999f) continue;
                // two solid boxes touching face to face (outward normals opposite): the shared patch is shut in between
                // them, never seen
                boolean solid = a.layer != CellMesh.MEMBRANE && c.layer != CellMesh.MEMBRANE;
                if (solid && a.ox * c.ox + a.oy * c.oy + a.oz * c.oz < 0) continue;
                // the same plane all over (not just at one corner): every corner of c on a's plane
                boolean on = true;
                for (int v = 0; v < 4 && on; v++) {
                    on = Math.abs(a.nx * c.p[v * 3] + a.ny * c.p[v * 3 + 1] + a.nz * c.p[v * 3 + 2] - a.d) < PLANE;
                }
                if (!on) continue;
                // two solid faces of one colour in one plane draw the same pixels whichever wins: no flicker shows
                if (a.layer == c.layer && a.layer != CellMesh.MEMBRANE && sameColour(a, c)) continue;
                float area = overlap(a, c);
                if (area > AREA) {
                    out.add(String.format("%s: layers %d#%d and %d#%d, normal (%.2f %.2f %.2f) at %.3f, %.4f sq overlap, colours %s / %s",
                            when, a.layer, a.index, c.layer, c.index, a.nx, a.ny, a.nz, a.d, area, rgb(a), rgb(c)));
                }
            }
        }
    }

    static boolean sameColour(Quad a, Quad c) {
        return Math.abs(a.r - c.r) + Math.abs(a.g - c.g) + Math.abs(a.b - c.b) < 0.03f;
    }

    static String rgb(Quad q) {
        return String.format("%02X%02X%02X", Math.round(q.r * 255), Math.round(q.g * 255), Math.round(q.b * 255));
    }

    /** The area two coplanar convex quads share: both projected onto their plane, one clipped by the other. */
    static float overlap(Quad a, Quad c) {
        // a basis in the plane
        float ux, uy, uz;
        if (Math.abs(a.nx) < 0.9f) {
            ux = 0;
            uy = a.nz;
            uz = -a.ny;
        } else {
            ux = -a.nz;
            uy = 0;
            uz = a.nx;
        }
        float ul = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
        ux /= ul;
        uy /= ul;
        uz /= ul;
        float vx = a.ny * uz - a.nz * uy, vy = a.nz * ux - a.nx * uz, vz = a.nx * uy - a.ny * ux;
        double[] pa = project(a.p, ux, uy, uz, vx, vy, vz), pc = project(c.p, ux, uy, uz, vx, vy, vz);
        double[] clip = clip(pa, pc);
        return (float) Math.abs(area(clip));
    }

    static double[] project(float[] p, float ux, float uy, float uz, float vx, float vy, float vz) {
        double[] out = new double[8];
        for (int v = 0; v < 4; v++) {
            out[v * 2] = p[v * 3] * ux + p[v * 3 + 1] * uy + p[v * 3 + 2] * uz;
            out[v * 2 + 1] = p[v * 3] * vx + p[v * 3 + 1] * vy + p[v * 3 + 2] * vz;
        }
        return out;
    }

    static double area(double[] poly) {
        double s = 0;
        int n = poly.length / 2;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            s += poly[i * 2] * poly[j * 2 + 1] - poly[j * 2] * poly[i * 2 + 1];
        }
        return s / 2;
    }

    /** Sutherland-Hodgman: subject clipped by convex clip polygon (either winding). */
    static double[] clip(double[] subject, double[] clipper) {
        double sign = Math.signum(area(clipper));
        if (sign == 0) return new double[0];
        double[] poly = subject;
        int n = clipper.length / 2;
        for (int e = 0; e < n && poly.length > 0; e++) {
            double ax = clipper[e * 2], ay = clipper[e * 2 + 1], bx = clipper[(e + 1) % n * 2], by = clipper[(e + 1) % n * 2 + 1];
            List<double[]> next = new ArrayList<>();
            int k = poly.length / 2;
            for (int i = 0; i < k; i++) {
                double px = poly[i * 2], py = poly[i * 2 + 1], qx = poly[(i + 1) % k * 2], qy = poly[(i + 1) % k * 2 + 1];
                double sp = sign * ((bx - ax) * (py - ay) - (by - ay) * (px - ax)), sq = sign * ((bx - ax) * (qy - ay) - (by - ay) * (qx - ax));
                if (sp >= 0) next.add(new double[] {px, py});
                if ((sp >= 0) != (sq >= 0)) {
                    double f = sp / (sp - sq);
                    next.add(new double[] {px + (qx - px) * f, py + (qy - py) * f});
                }
            }
            poly = new double[next.size() * 2];
            for (int i = 0; i < next.size(); i++) {
                poly[i * 2] = next.get(i)[0];
                poly[i * 2 + 1] = next.get(i)[1];
            }
        }
        return poly.length >= 6 ? poly : new double[0];
    }

    /** For a look at every mesh's fights at once (run by hand). */
    public static void main(String[] args) {
        report = true;
        MeshZFightTest t = new MeshZFightTest();
        t.cells();
        t.guardians();
        t.heart();
    }
}
