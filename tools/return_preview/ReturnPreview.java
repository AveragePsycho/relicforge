import com.jams.relicforge.client.archivist.DomeTear;
import com.jams.relicforge.client.archivist.WitnessMesh;
import com.jams.relicforge.core.archivist.setpieces.FingerShape;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Offline previews of the reworked Return (Jams R1-R10 all A, 2026-10-18): the sky drawn by the sky preview
 * ({@link ArchivistPreview}, the game's own WitnessMesh and DomeTear), then the world over it with a depth buffer,
 * as the game draws world after sky: the finger's real blocks from the game's own {@link FingerShape}, the ground and
 * its trench, people, the Ascended figures of light, the stare. Units are blocks, y from the dome's floor (y 63), the
 * tear over 0,0. Run through render.sh.
 *
 *   fingers <dir>   a finger drags, bucks; a giant wrestles its claw, people climb; the seams cut, it falls, the arm yanks
 *   stare <dir>     the stare sweeps the ground, a giant's shadow shields people; a swat, the parry, the stagger
 *   lean <dir>      it leans in to the hole; a column carries a giant (people on its shoulders) up to its face
 */
public class ReturnPreview {
    /** The build limit, from the floor: above it the sky draws, under it the world. */
    static final int TOP = 320 - 63;

    // ---- the world pass: a depth buffer over the sky's frame ------------------------------------------------------

    static float[] zb;

    static void worldBegin() {
        int n = ArchivistPreview.w * ArchivistPreview.h;
        zb = new float[n];
        java.util.Arrays.fill(zb, Float.MAX_VALUE);
    }

    /** Camera space {right, up, forward}. */
    static float[] cs(float[] v) {
        float[] c = ArchivistPreview.cam, r = ArchivistPreview.right, u = ArchivistPreview.up, f = ArchivistPreview.fwd;
        float dx = v[0] - c[0], dy = v[1] - c[1], dz = v[2] - c[2];
        return new float[] {dx * r[0] + dy * r[1] + dz * r[2], dx * u[0] + dy * u[1] + dz * u[2], dx * f[0] + dy * f[1] + dz * f[2]};
    }

    static final int OPAQUE = 0, ADD = 1, BLEND = 2;

    /** A flat polygon (world points), one colour: opaque with depth, or added/blended light tested but not written. */
    static void poly(float[][] vs, float[] col, float alpha, int mode) {
        List<float[]> in = new ArrayList<>();
        for (float[] v : vs) in.add(cs(v));
        List<float[]> out = new ArrayList<>();
        float near = 0.3f;
        for (int i = 0; i < in.size(); i++) {
            float[] p = in.get(i), q = in.get((i + 1) % in.size());
            boolean pi = p[2] > near, qi = q[2] > near;
            if (pi) out.add(p);
            if (pi != qi) {
                float t = (near - p[2]) / (q[2] - p[2]);
                out.add(new float[] {p[0] + (q[0] - p[0]) * t, p[1] + (q[1] - p[1]) * t, near});
            }
        }
        if (out.size() < 3) return;
        int w = ArchivistPreview.w, h = ArchivistPreview.h;
        float focal = ArchivistPreview.focal;
        float[][] sp = new float[out.size()][];
        for (int i = 0; i < out.size(); i++) {
            float[] p = out.get(i);
            sp[i] = new float[] {w / 2f + focal * p[0] / p[2], h / 2f - focal * p[1] / p[2], 1 / p[2]};
        }
        for (int i = 1; i + 1 < sp.length; i++) tri(sp[0], sp[i], sp[i + 1], col, alpha, mode);
    }

    static void tri(float[] a, float[] b, float[] c, float[] col, float alpha, int mode) {
        int w = ArchivistPreview.w, h = ArchivistPreview.h;
        float area = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
        if (Math.abs(area) < 1e-7f) return;
        int x0 = Math.max(0, (int) Math.floor(Math.min(a[0], Math.min(b[0], c[0])))), x1 = Math.min(w - 1, (int) Math.ceil(Math.max(a[0], Math.max(b[0], c[0]))));
        int y0 = Math.max(0, (int) Math.floor(Math.min(a[1], Math.min(b[1], c[1])))), y1 = Math.min(h - 1, (int) Math.ceil(Math.max(a[1], Math.max(b[1], c[1]))));
        if (x0 > x1 || y0 > y1) return;
        float[] buf = ArchivistPreview.buf;
        for (int py = y0; py <= y1; py++) {
            float y = py + 0.5f;
            for (int px = x0; px <= x1; px++) {
                float x = px + 0.5f;
                float wa = ((b[0] - x) * (c[1] - y) - (b[1] - y) * (c[0] - x)) / area;
                float wb = ((c[0] - x) * (a[1] - y) - (c[1] - y) * (a[0] - x)) / area;
                float wc = 1 - wa - wb;
                if (wa < -1e-4f || wb < -1e-4f || wc < -1e-4f) continue;
                float iz = wa * a[2] + wb * b[2] + wc * c[2];
                float z = 1 / iz;
                int k = py * w + px;
                if (z >= zb[k]) continue;
                int i = k * 3;
                if (mode == OPAQUE) {
                    zb[k] = z;
                    buf[i] = col[0];
                    buf[i + 1] = col[1];
                    buf[i + 2] = col[2];
                } else if (mode == ADD) {
                    buf[i] += col[0] * alpha;
                    buf[i + 1] += col[1] * alpha;
                    buf[i + 2] += col[2] * alpha;
                } else {
                    buf[i] = buf[i] * (1 - alpha) + col[0] * alpha;
                    buf[i + 1] = buf[i + 1] * (1 - alpha) + col[1] * alpha;
                    buf[i + 2] = buf[i + 2] * (1 - alpha) + col[2] * alpha;
                }
            }
        }
    }

    // ---- light ----------------------------------------------------------------------------------------------------

    static final float[] SUN = norm(0.45f, 0.8f, 0.3f);

    static float[] lit(float[] base, float[] n) {
        float d = Math.max(0, n[0] * SUN[0] + n[1] * SUN[1] + n[2] * SUN[2]);
        float k = (0.42f + 0.58f * d) * (0.35f + 0.65f * ArchivistPreview.day);
        return new float[] {base[0] * k, base[1] * k, base[2] * k};
    }

    // ---- blocks ---------------------------------------------------------------------------------------------------

    /** A set of unit blocks keyed by position, each with its colour (and whether it glows of itself). */
    static final class Blocks {
        final Map<Long, float[]> at = new HashMap<>();

        static long key(int x, int y, int z) {
            return ((long) (x + 4_000_000) << 38) | ((long) (z + 4_000_000) << 12) | ((y + 1024) & 0xFFF);
        }

        void put(int x, int y, int z, float[] col) {
            at.put(key(x, y, z), col);
        }

        boolean has(int x, int y, int z) {
            return at.containsKey(key(x, y, z));
        }

        void remove(int x, int y, int z) {
            at.remove(key(x, y, z));
        }

        /** Every face with nothing next to it. Colours with a 4th value glow (not shaded). */
        void draw(java.util.function.IntPredicate skipSide) {
            int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
            for (Map.Entry<Long, float[]> e : at.entrySet()) {
                long k = e.getKey();
                int x = (int) (k >>> 38) - 4_000_000, z = (int) ((k >>> 12) & 0x3FFFFFF) - 4_000_000, y = (int) (k & 0xFFF) - 1024;
                if (((k >>> 12) & 0x3FFFFFF) > 0x3FFFFFF) continue;
                for (int d = 0; d < 6; d++) {
                    int[] o = dirs[d];
                    if (has(x + o[0], y + o[1], z + o[2])) continue;
                    if (skipSide != null && skipSide.test(d)) continue;
                    face(x, y, z, d, e.getValue());
                }
            }
        }
    }

    static void face(float x, float y, float z, int d, float[] col) {
        float[][] q = faceQuad(x, y, z, d, 1);
        float[] n = {0, 0, 0};
        n[d / 2] = d % 2 == 0 ? 1 : -1;
        float[] c = col.length > 3 ? col : lit(col, n);
        poly(q, c, 1, OPAQUE);
    }

    static float[][] faceQuad(float x, float y, float z, int d, float s) {
        float x1 = x + s, y1 = y + s, z1 = z + s;
        return switch (d) {
            case 0 -> new float[][] {{x1, y, z}, {x1, y1, z}, {x1, y1, z1}, {x1, y, z1}};
            case 1 -> new float[][] {{x, y, z}, {x, y, z1}, {x, y1, z1}, {x, y1, z}};
            case 2 -> new float[][] {{x, y1, z}, {x, y1, z1}, {x1, y1, z1}, {x1, y1, z}};
            case 3 -> new float[][] {{x, y, z}, {x1, y, z}, {x1, y, z1}, {x, y, z1}};
            case 4 -> new float[][] {{x, y, z1}, {x1, y, z1}, {x1, y1, z1}, {x, y1, z1}};
            default -> new float[][] {{x, y, z}, {x, y1, z}, {x1, y1, z}, {x1, y, z}};
        };
    }

    /** A box (world corners), all six faces, shaded or glowing. */
    static void box(float[] lo, float[] hi, float[] col, boolean glow) {
        float x = lo[0], y = lo[1], z = lo[2], X = hi[0], Y = hi[1], Z = hi[2];
        float[][][] f = {
                {{X, y, z}, {X, Y, z}, {X, Y, Z}, {X, y, Z}}, {{x, y, z}, {x, y, Z}, {x, Y, Z}, {x, Y, z}},
                {{x, Y, z}, {x, Y, Z}, {X, Y, Z}, {X, Y, z}}, {{x, y, z}, {X, y, z}, {X, y, Z}, {x, y, Z}},
                {{x, y, Z}, {X, y, Z}, {X, Y, Z}, {x, Y, Z}}, {{x, y, z}, {x, Y, z}, {X, Y, z}, {X, y, z}}};
        float[][] ns = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int i = 0; i < 6; i++) poly(f[i], glow ? col : lit(col, ns[i]), 1, OPAQUE);
    }

    // ---- palette --------------------------------------------------------------------------------------------------

    static final float[] CHITIN = rgb(0x1A1C23), BAND = rgb(0x2A2D38), CLAW = rgb(0x0E0F13), KNUCKLE = rgb(0x343844),
            LATTICE = glow(0x2E7FD8, 0.85f), SEAM = glow(0x9FDcFF, 1.25f), DIRT = rgb(0x6B4A2E), DIRT_DEEP = rgb(0x4A321E),
            STONE = rgb(0x7A7770), SCORCH = rgb(0x2A2622);

    static float[] fingerColour(int kind) {
        return switch (kind) {
            case FingerShape.BAND -> BAND;
            case FingerShape.CLAW_K -> CLAW;
            case FingerShape.KNUCKLE -> KNUCKLE;
            case FingerShape.LATTICE -> LATTICE;
            case FingerShape.SEAM -> SEAM;
            default -> CHITIN;
        };
    }

    static float[] glow(int c, float k) {
        float[] f = rgb(c);
        return new float[] {f[0] * k, f[1] * k, f[2] * k, 1};
    }

    static float[] grass(float x, float z) {
        float n = ArchivistPreview.tileNoise(x / 40, z / 40, 8, 5) * 0.6f + ArchivistPreview.tileNoise(x / 9, z / 9, 8, 6) * 0.4f;
        float[] g = mix(rgb(0x4E7A2E), rgb(0x2E5A22), n);
        if (ArchivistPreview.tileNoise(x / 25, z / 25, 8, 7) > 0.62f) g = rgb(0x24461C);
        return g;
    }

    // ---- the ground and its trench --------------------------------------------------------------------------------

    /** Ground blocks in a patch round the trench: a grass top at y -1 (its face at 0), cut where the claw has been. */
    static final class Ground {
        int x0, z0, x1, z1;
        /** Depth cut at each column (0 none), and burnt columns (the stare). */
        int[] cut;
        float[] burnt;

        Ground(int x0, int z0, int x1, int z1) {
            this.x0 = x0;
            this.z0 = z0;
            this.x1 = x1;
            this.z1 = z1;
            cut = new int[(x1 - x0 + 1) * (z1 - z0 + 1)];
            burnt = new float[cut.length];
        }

        int idx(int x, int z) {
            if (x < x0 || x > x1 || z < z0 || z > z1) return -1;
            return (x - x0) * (z1 - z0 + 1) + (z - z0);
        }

        /** The claw dragged from (ax, az) to (bx, bz): a trench {@code w} wide, deepest in the middle, spoil at its lips. */
        void trench(double ax, double az, double bx, double bz, double w, int deep) {
            double dx = bx - ax, dz = bz - az, len = Math.max(1e-6, Math.hypot(dx, dz));
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    double t = ((x + 0.5 - ax) * dx + (z + 0.5 - az) * dz) / (len * len);
                    if (t < -0.02 || t > 1.0) continue;
                    double px = ax + dx * t, pz = az + dz * t;
                    double off = Math.hypot(x + 0.5 - px, z + 0.5 - pz);
                    int i = idx(x, z);
                    if (off < w / 2) cut[i] = Math.max(cut[i], (int) Math.round(deep * (1 - Math.pow(off / (w / 2), 2) * 0.6)));
                    else if (off < w / 2 + 2.5 && cut[i] == 0) cut[i] = -1 - (int) (ArchivistPreview.hash(x, z, 3) * 1.8f);
                }
            }
        }

        void draw() {
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    int c = cut[idx(x, z)];
                    int top = -c; // spoil rises, the cut sinks
                    float[] g = grass(x, z);
                    float b = burnt[idx(x, z)];
                    float[] topC = c > 0 ? mix(DIRT, DIRT_DEEP, 0.4f) : c < 0 ? mix(DIRT, g, 0.35f) : g;
                    if (b > 0) topC = b > 1.5f ? LATTICE : mix(topC, SCORCH, Math.min(1, b));
                    face(x, top - 1, z, 2, topC);
                    // walls down into a cut, or up the side of spoil, where a neighbour is lower
                    int[][] n = {{1, 0, 0}, {-1, 0, 1}, {0, 1, 4}, {0, -1, 5}};
                    for (int[] o : n) {
                        int j = idx(x + o[0], z + o[1]);
                        if (j < 0) continue;
                        int ntop = -cut[j];
                        for (int y = ntop; y < top; y++) face(x, y, z, o[2], y == top - 1 && c < 0 ? mix(DIRT, g, 0.5f) : y < -2 ? DIRT_DEEP : DIRT);
                    }
                }
            }
        }
    }

    // ---- people ---------------------------------------------------------------------------------------------------

    /** A person at their own size: feet at (x, y, z), facing yaw (radians). */
    static void person(float x, float y, float z, float yaw, int shirt) {
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        // turned boxes are drawn axis-aligned: at a person's size that doesn't show
        box(new float[] {x - 0.3f, y, z - 0.3f}, new float[] {x + 0.3f, y + 0.75f, z + 0.3f}, rgb(0x3A3F8F), false);
        box(new float[] {x - 0.3f, y + 0.75f, z - 0.3f}, new float[] {x + 0.3f, y + 1.45f, z + 0.3f}, rgb(shirt), false);
        box(new float[] {x - 0.25f, y + 1.45f, z - 0.25f}, new float[] {x + 0.25f, y + 1.95f, z + 0.25f}, rgb(0xC69C7A), false);
        if (c + s > 99) System.out.print("");
    }

    /**
     * An Ascended player as {@code GiantFigure} draws them: a person's proportions, a block to a model pixel, a bright
     * core in a fainter shell, added as light. Pose: arm angles (radians forward, + up), legs.
     */
    static void giant(float x, float y, float z, float yaw, float armL, float armR, float spreadL, float spreadR, float legs, float bright) {
        List<float[][]> boxes = new ArrayList<>();
        // legs, torso, head, arms in model pixels round the feet, before turning
        boxes.add(limb(-2, 12, 0, legs, -2, -12, -2, 2, 0, 2, 0));
        boxes.add(limb(2, 12, 0, -legs, -2, -12, -2, 2, 0, 2, 0));
        boxes.add(new float[][] {{-4, 12, -2}, {4, 24, 2}});
        boxes.add(new float[][] {{-4, 24, -4}, {4, 32, 4}});
        boxes.add(limb(-6, 22, 0, armL, -2, -10, -2, 2, 2, 2, spreadL));
        boxes.add(limb(6, 22, 0, armR, -2, -10, -2, 2, 2, 2, -spreadR));
        for (float[][] b : boxes) {
            if (b.length == 2) {
                lightBox(b[0], b[1], x, y, z, yaw, bright);
            } else {
                lightPrism(b, x, y, z, yaw, bright);
            }
        }
    }

    /** A limb as its 8 corners, swung about its pivot: forward by {@code a} (about x) and out by {@code out} (about z). */
    static float[][] limb(float px, float py, float pz, float a, float x0, float y0, float z0, float x1, float y1, float z1, float out) {
        float[][] cs = new float[8][];
        int n = 0;
        for (float xx : new float[] {x0, x1}) for (float yy : new float[] {y0, y1}) for (float zz : new float[] {z0, z1}) {
            // forward swing: y down the limb turns toward +z (the figure faces +z before turning)
            float cy = (float) Math.cos(a), sy = (float) Math.sin(a);
            float ry = yy * cy - zz * sy, rz = yy * sy + zz * cy;
            float co = (float) Math.cos(out), so = (float) Math.sin(out);
            float rx = xx * co - ry * so, ry2 = xx * so + ry * co;
            cs[n++] = new float[] {px + rx, py + ry2, pz + rz};
        }
        return cs;
    }

    static final float[] CORE_LIGHT = {1f, 0.98f, 0.92f}, SHELL_LIGHT = {0.75f, 0.85f, 1f};

    static float[] turn(float[] p, float x, float y, float z, float yaw) {
        // model +z is the figure's front; yaw turns it to face (cos yaw, sin yaw)
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        float fx = p[2], sx = -p[0];
        return new float[] {x + fx * c - sx * s, y + p[1], z + fx * s + sx * c};
    }

    static void lightBox(float[] lo, float[] hi, float x, float y, float z, float yaw, float bright) {
        float[][] cs = new float[8][];
        int n = 0;
        for (float xx : new float[] {lo[0], hi[0]}) for (float yy : new float[] {lo[1], hi[1]}) for (float zz : new float[] {lo[2], hi[2]}) cs[n++] = new float[] {xx, yy, zz};
        lightPrism(cs, x, y, z, yaw, bright);
    }

    /** Eight corners (x0/x1 outer, y, z inner order) of a box, drawn as two layers of added light. */
    static void lightPrism(float[][] c, float x, float y, float z, float yaw, float bright) {
        int[][] faces = {{0, 1, 3, 2}, {4, 6, 7, 5}, {0, 4, 5, 1}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 5, 7, 3}};
        float[] mid = new float[3];
        for (float[] p : c) for (int i = 0; i < 3; i++) mid[i] += p[i] / 8;
        for (int layer = 0; layer < 2; layer++) {
            float g = layer == 0 ? 0 : 0.6f;
            float[] col = layer == 0 ? CORE_LIGHT : SHELL_LIGHT;
            float a = (layer == 0 ? 0.3f : 0.12f) * bright;
            for (int[] f : faces) {
                float[][] q = new float[4][];
                for (int i = 0; i < 4; i++) {
                    float[] p = c[f[i]].clone();
                    for (int k = 0; k < 3; k++) {
                        float d = p[k] - mid[k];
                        p[k] += Math.signum(d) * g;
                    }
                    q[i] = turn(p, x, y, z, yaw);
                }
                poly(q, col, a, ADD);
            }
        }
    }

    // ---- the sky's side of it -------------------------------------------------------------------------------------

    /** The arm a finger is on (one of the Blight's), and the second arm (the swat). */
    static final int ARM = 1, SWAT_ARM = 2;

    /** Sets the sky's look: the body as in the Return, hands on the flaps but for the arms reaching in. */
    static void sky(double tick, float coreY) {
        ArchivistPreview.tear.wound = 1;
        ArchivistPreview.act1(tick);
        ArchivistPreview.core = new float[] {0, coreY, 0};
        WitnessMesh.placeHands(ArchivistPreview.tear, ArchivistPreview.look, ArchivistPreview.core);
        WitnessMesh.Look l = ArchivistPreview.look;
        l.armsTaken = 4;
        l.point = new float[WitnessMesh.ARMS];
        java.util.Arrays.fill(l.point, -1);
        l.via = new float[WitnessMesh.ARMS][][];
        l.aim = new float[WitnessMesh.ARMS][];
        l.handSc = new float[WitnessMesh.ARMS];
        l.severAt = null;
        l.worldTop = TOP - coreY;
        l.reach = 1;
    }

    /** Arm {@code j}'s hand pointing its forefinger down {@code f}'s length to the finger's blocks (world units). */
    static void finger(int j, FingerShape.Pose p, float sever) {
        WitnessMesh.Look l = ArchivistPreview.look;
        float[] core = ArchivistPreview.core;
        double[] d = FingerShape.down(p);
        float sc = (float) FingerShape.SC;
        // the forefinger leaves the palm 420 x scale under the wrist, so the wrist is that far back up from the knuckle
        float[] wrist = {(float) (p.kx() - d[0] * 420 * sc), (float) (p.ky() - d[1] * 420 * sc), (float) (p.kz() - d[2] * 420 * sc)};
        hand(j, wrist, new float[] {(float) d[0], (float) d[1], (float) d[2]});
        if (!Float.isNaN(sever)) {
            if (l.severAt == null) l.severAt = new float[WitnessMesh.ARMS];
            java.util.Arrays.fill(l.severAt, Float.MAX_VALUE);
            l.severAt[j] = sever;
        }
        if (core.length < 0) System.out.print("");
    }

    /** Arm {@code j}'s pointing hand at {@code wrist} (world units), in over the hole. */
    static void hand(int j, float[] wrist, float[] aim) {
        WitnessMesh.Look l = ArchivistPreview.look;
        float[] core = ArchivistPreview.core;
        l.point[j] = 0;
        l.aim[j] = aim;
        l.handSc[j] = (float) FingerShape.SC;
        l.reachTo[j] = new float[] {wrist[0] - core[0], wrist[1] - core[1], wrist[2] - core[2]};
        l.hold[j] = null;
        // in over the hole and down through it (as ReachPath.hole)
        float d = (float) Math.hypot(wrist[0], wrist[2]);
        float off = Math.min(DomeTear.HOLE * 0.3f, d * 0.5f);
        float x = d > 1 ? wrist[0] / d * off : 0, z = d > 1 ? wrist[2] / d * off : 0;
        float vault = DomeTear.vaultY((float) Math.hypot(x, z));
        float under = Math.max(wrist[1] + 600, vault - 1800);
        l.via[j] = new float[][] {{x - core[0], vault + 1800 - core[1], z - core[2]}, {x - core[0], under - core[1], z - core[2]}};
    }

    /** The eye looks at {@code at} (world units). */
    static void stareAt(float[] at) {
        WitnessMesh.Look l = ArchivistPreview.look;
        float[] core = ArchivistPreview.core;
        l.ex = at[0] - core[0];
        l.ey = at[1] - core[1];
        l.ez = at[2] - core[2];
        l.eyes = 0.8f;
    }

    // ---- the finger's blocks --------------------------------------------------------------------------------------

    static void fingerBlocks(FingerShape.Pose p, double from, double to, Blocks into) {
        for (FingerShape.Voxel v : FingerShape.blocks(p, from, to, TOP)) into.put(v.x(), v.y(), v.z(), fingerColour(v.kind()));
    }

    /** The severed part as loose blocks turned about {@code pivot} by {@code fall} (radians, about the side axis), dropped {@code drop}, and crumbling. */
    static void fallingPart(List<FingerShape.Voxel> part, FingerShape.Pose p, double[] pivot, double fall, double drop, double crumble) {
        double[] s = FingerShape.side(p);
        double c = Math.cos(fall), sn = Math.sin(fall);
        int n = 0;
        for (FingerShape.Voxel v : part) {
            n++;
            if (ArchivistPreview.hash(v.x() * 3 + v.z(), v.y(), 77) < crumble) continue;
            double[] o = {v.x() + 0.5 - pivot[0], v.y() + 0.5 - pivot[1], v.z() + 0.5 - pivot[2]};
            // Rodrigues about the side axis
            double dot = o[0] * s[0] + o[1] * s[1] + o[2] * s[2];
            double[] cr = {s[1] * o[2] - s[2] * o[1], s[2] * o[0] - s[0] * o[2], s[0] * o[1] - s[1] * o[0]};
            double[] r = new double[3];
            for (int k = 0; k < 3; k++) r[k] = o[k] * c + cr[k] * sn + s[k] * dot * (1 - c);
            float x = (float) (pivot[0] + r[0]), y = (float) (pivot[1] + r[1] - drop), z = (float) (pivot[2] + r[2]);
            if (y < -1) y = -1 + (float) ArchivistPreview.hash(n, 1, 5) * 0.8f;
            float h = 0.5f * (float) (1 - crumble * 0.5);
            box(new float[] {x - h, y - h, z - h}, new float[] {x + h, y + h, z + h}, fingerColour(v.kind()), v.kind() == FingerShape.SEAM || v.kind() == FingerShape.LATTICE);
        }
    }

    // ---- light effects --------------------------------------------------------------------------------------------

    /** A column of light from {@code a} to {@code b}, {@code r} across, added. */
    static void beam(float[] a, float[] b, float r, float[] col, float alpha) {
        float[] d = norm(b[0] - a[0], b[1] - a[1], b[2] - a[2]);
        float[] x = norm(-d[2], 0, d[0]);
        if (Math.abs(d[1]) > 0.99f) x = new float[] {1, 0, 0};
        float[] y = cross(d, x);
        int sides = 10;
        for (int layer = 0; layer < 3; layer++) {
            float rr = r * (0.35f + 0.45f * layer);
            float al = alpha * (layer == 0 ? 0.7f : layer == 1 ? 0.3f : 0.12f);
            for (int i = 0; i < sides; i++) {
                double t0 = Math.PI * 2 * i / sides, t1 = Math.PI * 2 * (i + 1) / sides;
                float[] o0 = add(mul(x, (float) Math.cos(t0) * rr), mul(y, (float) Math.sin(t0) * rr));
                float[] o1 = add(mul(x, (float) Math.cos(t1) * rr), mul(y, (float) Math.sin(t1) * rr));
                poly(new float[][] {add(a, o0), add(b, o0), add(b, o1), add(a, o1)}, col, al, ADD);
            }
        }
    }

    /** A flat ring of light on the ground (or anywhere level) at y, added. */
    static void ring(float cx, float y, float cz, float r0, float r1, float[] col, float alpha) {
        int seg = 40;
        for (int i = 0; i < seg; i++) {
            double t0 = Math.PI * 2 * i / seg, t1 = Math.PI * 2 * (i + 1) / seg;
            float c0 = (float) Math.cos(t0), s0 = (float) Math.sin(t0), c1 = (float) Math.cos(t1), s1 = (float) Math.sin(t1);
            poly(new float[][] {{cx + c0 * r0, y, cz + s0 * r0}, {cx + c0 * r1, y, cz + s0 * r1}, {cx + c1 * r1, y, cz + s1 * r1}, {cx + c1 * r0, y, cz + s1 * r0}}, col, alpha, ADD);
        }
    }

    /** A star of light: spokes out from {@code c} every way, {@code r} long. */
    static void burst(float[] c, float r, float[] col, float alpha, double seed) {
        for (int i = 0; i < 14; i++) {
            float th = (float) (ArchivistPreview.hash(i, (int) seed, 21) * Math.PI * 2), ph = (float) ((ArchivistPreview.hash(i, (int) seed, 22) - 0.5) * Math.PI);
            float[] d = {(float) (Math.cos(th) * Math.cos(ph)), (float) Math.sin(ph), (float) (Math.sin(th) * Math.cos(ph))};
            float len = r * (0.5f + 0.5f * (float) ArchivistPreview.hash(i, (int) seed, 23));
            beam(c, add(c, mul(d, len)), 0.6f, col, alpha);
        }
    }

    /** A strip of light on the ground from a to b, w across. */
    static void strip(float[] a, float[] b, float w, float[] col, float alpha) {
        float dx = b[0] - a[0], dz = b[2] - a[2], len = (float) Math.max(1e-4, Math.hypot(dx, dz));
        float nx = -dz / len * w / 2, nz = dx / len * w / 2;
        poly(new float[][] {{a[0] + nx, a[1], a[2] + nz}, {b[0] + nx, b[1], b[2] + nz}, {b[0] - nx, b[1], b[2] - nz}, {a[0] - nx, a[1], a[2] - nz}}, col, alpha, ADD);
    }

    // ---- frames ---------------------------------------------------------------------------------------------------

    static void caption(BufferedImage img, String s) {
        if (s == null) return;
        int W = ArchivistPreview.W, H = ArchivistPreview.H;
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font("SansSerif", Font.BOLD, 15));
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRect(0, H - 30, W, 30);
        g.setColor(Color.WHITE);
        g.drawString(s, 12, H - 10);
        g.dispose();
    }

    static int frameNo;
    static StringBuilder durations;

    static void save(String dir, String caption, int ms) throws Exception {
        BufferedImage img = ArchivistPreview.image();
        caption(img, caption);
        ImageIO.write(img, "png", new File(dir, String.format("f%03d.png", frameNo++)));
        durations.append(ms).append('\n');
        System.out.println("frame " + frameNo + ": " + caption);
    }

    static void begin(String dir) {
        new File(dir).mkdirs();
        frameNo = 0;
        durations = new StringBuilder();
    }

    static void end(String dir) throws Exception {
        java.nio.file.Files.writeString(new File(dir, "durations.txt").toPath(), durations);
    }

    // ---- scene: the Fingers ---------------------------------------------------------------------------------------

    /** Where the finger's claw starts and which way it drags (toward someone's home, off to +x). */
    static final double TIP_X = f("TIPX", 7000), TIP_Z = f("TIPZ", 2500), YAW = Math.toRadians(f("YAW", 19.6f));
    /** The camera and what it looks at, relative to where the claw starts (x, z). */
    static float CX = f("CX", -120), CY = f("CY", 40), CZ = f("CZ", -330), TX = f("TX", -120), TY = f("TY", 150), TZ = f("TZ", 0), FOV = f("FOV", 80);

    static float f(String k, float d) {
        String v = System.getenv(k);
        return v == null ? d : Float.parseFloat(v);
    }

    static void fingers(String dir) throws Exception {
        begin(dir);
        double base = DomeTear.OPENED + 2000;
        // the timeline (ticks): it comes down and drags, bucking; a giant takes hold of it and pins it on the beat;
        // people climb its back to the seams and cut them; the lower finger falls and the arm yanks the stump back up
        final double GRAB = 120, CLIMB = 200, SEVER = 290;
        double[] ticks = range(0, 440, 8);
        for (double t : ticks) {
            double drag = Math.min(t, GRAB) / 6.0; // a block every 6 ticks here (sped up from the game's slow drag)
            boolean pinned = t >= GRAB;
            long beat = (long) Math.floor((base + t) / 40);
            double sinceBeat = (base + t) / 40 - beat;
            double buck = pinned ? 0 : FingerShape.buck(beat, 3) * Math.min(1, sinceBeat * 6);
            double tipX = TIP_X + drag * Math.cos(YAW), tipZ = TIP_Z + drag * Math.sin(YAW);
            FingerShape.Pose p = FingerShape.Pose.resting(tipX, 0, tipZ, YAW, 3).with(buck, 0);
            double since = t - SEVER;
            sky(base + t, 9500);
            // where the giant holds it: low on the claw's phalanx, standing to its side and hugging it
            double holdAt = FingerShape.LENGTH - 34;
            double[] hold = FingerShape.spine(p, holdAt), side = FingerShape.side(p);
            double[] cutAt = FingerShape.spine(p, FingerShape.PROX);
            if (since < 0) finger(ARM, p, Float.NaN);
            else {
                // what's left goes back up the way it came, the eye on whoever cut it
                finger(ARM, upPose(p, since), (float) FingerShape.PROX);
                ArchivistPreview.look.worldTop = Float.NaN; // what's left is all the sky's now, going up
                stareAt(toF(cutAt));
            }
            if (System.getenv("CX") != null) ArchivistPreview.lookToward((float) TIP_X + CX, CY, (float) TIP_Z + CZ, (float) TIP_X + TX, TY, (float) TIP_Z + TZ, FOV);
            else if (t < GRAB) ArchivistPreview.lookToward((float) TIP_X - 150, 30, (float) TIP_Z - 420, (float) TIP_X - 150, 170, (float) TIP_Z, 75);
            else if (t < CLIMB) {
                ArchivistPreview.lookToward((float) (hold[0] - side[0] * 70 + 30), 30, (float) (hold[2] - side[2] * 70 + 10), (float) hold[0], (float) hold[1] + 4, (float) hold[2], 70);
            } else if (t < SEVER) {
                ArchivistPreview.lookToward((float) (cutAt[0] - side[0] * 22 + 18), (float) cutAt[1] + 8, (float) (cutAt[2] - side[2] * 22 + 6), (float) cutAt[0] + 6, (float) cutAt[1] - 2, (float) cutAt[2] + 2, 70);
            } else if (since < 30) {
                ArchivistPreview.lookToward((float) TIP_X - 150, 60, (float) TIP_Z - 460, (float) TIP_X - 160, 110, (float) TIP_Z, 82);
            } else if (since >= 75) {
                ArchivistPreview.lookToward((float) TIP_X - 150, 60, (float) TIP_Z - 460, (float) TIP_X - 160, 110, (float) TIP_Z, 82);
            } else {
                // from beside the fallen finger, up after the hand as it goes back up to the hole
                FingerShape.Pose up = upPose(p, since);
                ArchivistPreview.lookToward((float) TIP_X - 60, 8, (float) TIP_Z - 140, (float) up.kx(), (float) up.ky() + 60, (float) up.kz(), f("UPFOV", 30));
            }
            ArchivistPreview.frame(base + t);
            worldBegin();
            Ground g = new Ground((int) TIP_X - 260, (int) TIP_Z - 90, (int) TIP_X + 60, (int) TIP_Z + 90);
            g.trench(TIP_X - 40 * Math.cos(YAW), TIP_Z - 40 * Math.sin(YAW), tipX, tipZ, 7, 4);
            g.draw();
            Blocks b = new Blocks();
            if (since < 0) fingerBlocks(p, 0, FingerShape.LENGTH, b);
            b.draw(null);
            if (since >= 0) {
                // the lower finger tips over on its claw and comes down flat, then crumbles away
                List<FingerShape.Voxel> part = FingerShape.blocks(p, FingerShape.PROX + 0.5, FingerShape.LENGTH, TOP);
                double k = Math.min(1, since / 34.0);
                double fall = fallSign(p) * k * k * FingerShape.PITCH * 0.97;
                fallingPart(part, p, FingerShape.tip(p), fall, 0, Math.max(0, (since - 50) / 70.0));
            }
            // people climbing its back, toward the seams
            if (since < 0) {
                for (int i = 0; i < 3; i++) {
                    double along = t < CLIMB ? FingerShape.LENGTH - 20 - t * 0.5 - i * 8 : FingerShape.PROX + 2 + i * 3 + Math.max(0, SEVER - 40 - t) * 0.6;
                    double[] at = onBack(p, along, (i - 1) * 0.35);
                    person((float) at[0], (float) at[1], (float) at[2], (float) YAW + (float) Math.PI, i == 0 ? 0x2E8B8B : i == 1 ? 0xB04A4A : 0xC9A23A);
                }
            }
            // the giant: comes in from the side, takes hold, holds it on the beat (a ring of light each held beat)
            float face = (float) Math.atan2(-side[2], -side[0]);
            double inK = Math.min(1, t / GRAB);
            float gx = (float) (hold[0] + side[0] * (9 + 60 * (1 - inK))), gz = (float) (hold[2] + side[2] * (9 + 60 * (1 - inK)));
            if (since < 0) {
                float arms = pinned ? -1.25f : -0.4f - 0.6f * (float) inK;
                giant(gx, 0, gz, face, arms, arms, -0.25f, -0.25f, pinned ? 0.15f : (float) Math.sin(t * 0.3) * 0.4f, 1);
                if (pinned && sinceBeat < 0.35) ring((float) hold[0], (float) hold[1], (float) hold[2], 6, 10 + (float) sinceBeat * 40, rgb(0xFFE9B0), 0.6f * (float) (1 - sinceBeat / 0.35));
            } else {
                giant(gx, 0, gz, face, -0.5f, -0.3f, 0.3f, 0.2f, 0.1f, 1);
            }
            if (since >= -8 && since < 10) ring((float) cutAt[0], (float) cutAt[1], (float) cutAt[2], 2, 6 + (float) (since + 8) * 1.2f, rgb(0x9FDCFF), 0.5f);
            String cap = t < GRAB ? "a finger comes down through the hole and drags its claw toward a home, bucking on the beat"
                    : t < CLIMB ? "a giant takes hold of it and pins it on the beat: no bucking, no flicking"
                    : since < 0 ? "people climb its back to the seams across the middle joint and cut them"
                    : since < 30 ? "cut: the finger falls, and the hand yanks the stump back up" : since < 75 ? "the stump goes back up the way it came, toward the hole"
                    : "what fell crumbles away; its eye turns to whoever cut it, and the next finger comes down elsewhere";
            save(dir, cap, 110);
        }
        end(dir);
    }

    /** The stump's hand {@code since} ticks after the cut: yanked back up toward the hole. */
    static FingerShape.Pose upPose(FingerShape.Pose p, double since) {
        double k = Math.min(1, since / 70.0);
        double e = 1 - Math.pow(1 - k, 3);
        FingerShape.Pose up = p.movedBy(-e * 1400 * Math.cos(YAW), -e * 1400 * Math.sin(YAW));
        return new FingerShape.Pose(up.kx(), up.ky() + e * 2400, up.kz(), up.yaw(), 0, -e * 0.6);
    }

    /** Which way about the side axis tips the finger down flat (its cut end coming down). */
    static double fallSign(FingerShape.Pose p) {
        double[] s = FingerShape.side(p), tip = FingerShape.tip(p), top = FingerShape.spine(p, FingerShape.PROX);
        double[] o = {top[0] - tip[0], top[1] - tip[1], top[2] - tip[2]};
        double[] cr = {s[1] * o[2] - s[2] * o[1], s[2] * o[0] - s[0] * o[2], s[0] * o[1] - s[1] * o[0]};
        return cr[1] < 0 ? 1 : -1;
    }

    /** A point on the finger's back {@code along} from its base, {@code across} (-1..1 of its half-width) off the spine. */
    static double[] onBack(FingerShape.Pose p, double along, double across) {
        double[] c = FingerShape.spine(p, along), b = FingerShape.back(p), s = FingerShape.side(p);
        double r = FingerShape.width(along) / 2;
        double up = Math.sqrt(Math.max(0, 1 - across * across)) * r * FingerShape.FLAT + 0.5;
        return new double[] {c[0] + s[0] * across * r + b[0] * up, c[1] + b[1] * up, c[2] + s[2] * across * r + b[2] * up};
    }

    // ---- scene: the stare, the swat and the parry -----------------------------------------------------------------

    static void stare(String dir) throws Exception {
        begin(dir);
        double base = DomeTear.OPENED + 3000;
        float[] giantAt = {40, 0, 60};
        float[][] people = {{18, 0, 62}, {14, 0, 55}, {12, 0, 68}};
        double[] ticks = range(0, 320, 8);
        Ground g = new Ground(-80, -40, 160, 160);
        float[] last = null;
        for (double t : ticks) {
            sky(base + t, 9500);
            // the stare: telegraphed by a lit line for two beats, then a column sweeping in toward the people
            float sweep = (float) Math.max(0, (t - 80) / 80.0);
            float[] hit = {Math.max(giantAt[0] + 3, 130 - 120 * Math.min(1, sweep)), 0, 60};
            boolean blocked = hit[0] <= giantAt[0] + 3;
            boolean staring = t >= 80 && t < 170;
            double swatT = t - 190;
            if (staring) stareAt(hit);
            // the swat: the second arm's finger swings in at the giant
            FingerShape.Pose swat = null;
            if (swatT > -30) {
                // pivoting about its base knuckle, high on the far side; the claw sweeps in low across the ground
                double k = Math.max(0, Math.min(1, (swatT + 30) / 30.0));
                double yaw = Math.toRadians(-140 + 45 * k * k);
                if (swatT >= 0) yaw = Math.toRadians(-97) + 0.03 * Math.sin(swatT * 1.3) * Math.exp(-swatT / 30);
                double flick = Math.asin((250 - 22) / FingerShape.LENGTH) - FingerShape.PITCH;
                double reach = FingerShape.LENGTH * Math.cos(FingerShape.PITCH + flick);
                swat = new FingerShape.Pose(giantAt[0], 250, giantAt[2] + reach, yaw, 0, flick);
                finger(SWAT_ARM, swat, Float.NaN);
            }
            ArchivistPreview.lookToward(-90, 24, -40, 40, 60, 90, 80);
            ArchivistPreview.frame(base + t);
            worldBegin();
            // burnt ground where the column has been, but not in the giant's shadow (latticed once it has cooled)
            if (t >= 80) {
                for (int x = (int) hit[0] - 3; x <= 133; x++) for (int z = 55; z <= 65; z++) {
                    int i = g.idx(x, z);
                    if (i < 0) continue;
                    boolean shadow = x < giantAt[0] - 3 && Math.abs(z - giantAt[2]) < 6;
                    float ago = (x - hit[0]) / 120f * 80;
                    g.burnt[i] = shadow ? 0 : ago > 14 && ArchivistPreview.hash(x, z, 4) < 0.45f ? 2 : 1;
                }
            }
            g.draw();
            Blocks b = new Blocks();
            if (swat != null) fingerBlocks(swat, 0, FingerShape.LENGTH, b);
            b.draw(null);
            for (int i = 0; i < people.length; i++) person(people[i][0], 0, people[i][2], 0, i == 0 ? 0x2E8B8B : i == 1 ? 0xB04A4A : 0xC9A23A);
            // the giant: steps into the stare, then crosses its arms for the parry
            float gx = giantAt[0], gz = giantAt[2];
            if (swatT >= -8 && swatT < 30) giant(gx, 0, gz, 0, -1.6f, -1.6f, -0.6f, -0.6f, 0.1f, swatT >= 0 && swatT < 6 ? 1.8f : 1);
            else giant(gx, 0, gz, 0, -0.3f, -0.3f, 0.1f, 0.1f, 0, 1);
            if (t >= 30 && t < 80) strip(new float[] {150, 0.15f, 60}, new float[] {10, 0.15f, 60}, 3, rgb(0xFFD27A), 0.25f + 0.25f * (float) Math.sin(t * 0.5));
            if (staring) {
                float[] from = {hit[0] * 0.2f, 5000, hit[2] * 0.2f};
                float[] end = blocked ? new float[] {giantAt[0] + 2, 22, giantAt[2]} : hit;
                beam(from, end, 6, rgb(0xFFE7A8), 0.9f);
                if (blocked) burst(end, 10, rgb(0xFFD890), 0.5f, t);
                else ring(hit[0], 0.2f, hit[2], 0, 8, rgb(0xFFC060), 0.6f);
            }
            if (swatT >= 0 && swatT < 10) burst(new float[] {gx, 24, gz - 6}, 6 + (float) swatT * 2.5f, rgb(0xFFF2C8), 0.8f * (1 - (float) swatT / 10), t);
            if (swatT >= 10 && swat != null) {
                // staggered: the seams light; "climb and cut for double"
                for (int i = 0; i < FingerShape.SEAMS; i++) {
                    double[] s = FingerShape.seam(swat, i);
                    ring((float) s[0], (float) s[1] + 0.3f, (float) s[2], 0.5f, 3 + (float) Math.sin(t * 0.4) * 0.8f, rgb(0x9FDCFF), 0.7f);
                }
            }
            String cap = t < 80 ? "the stare: a lit line runs ahead of it for two beats" : t < 170 ? "it burns and lattices what it crosses; a giant steps into it, and its shadow shields the people behind"
                    : swatT < 0 ? "it swats at the giant with another finger" : swatT < 10 ? "parried on the beat" : "staggered: its seams hang open, cut them for double";
            save(dir, cap, 110);
            last = hit;
        }
        if (last == null) System.out.print("");
        end(dir);
    }

    // ---- scene: the lean-in ---------------------------------------------------------------------------------------

    static void lean(String dir) throws Exception {
        begin(dir);
        double base = DomeTear.OPENED + 4000;
        double[] ticks = range(0, 360, 8);
        for (double t : ticks) {
            // it comes down to the hole to look; a column under the hole carries a giant up to its face
            double k = Math.min(1, t / 120.0);
            float coreY = (float) (9500 - (9500 - 6300) * k * k * (3 - 2 * k));
            sky(base + t, coreY);
            double ride = Math.max(0, Math.min(1, (t - 100) / 140.0));
            float gy = (float) (ride * ride * (3 - 2 * ride) * (coreY - WitnessMesh.CORE - 70));
            float[] g = {60, gy, 40};
            stareAt(new float[] {g[0], g[1] + 20, g[2]});
            ArchivistPreview.look.eyes = 0.9f;
            // camera rides with it, a little below and off to the side, looking up at the face
            float camY = Math.max(12, gy - 20);
            float lookUp = (float) Math.min(1, t / 90.0);
            ArchivistPreview.lookToward(-30, camY, -50, 60, camY + 30 + lookUp * 80, 40, 92);
            ArchivistPreview.frame(base + t);
            worldBegin();
            if (gy < 200) {
                Ground gr = new Ground(-40, -40, 120, 120);
                gr.draw();
            }
            beam(new float[] {60, -2, 40}, new float[] {60, 5200, 40}, 14, rgb(0xFFF0C8), 0.35f);
            float strike = (float) Math.max(0, t - 300);
            float armR = strike > 0 ? -2.6f + Math.min(1, strike / 8) * 2.2f : -2.4f;
            giant(g[0], g[1], g[2], (float) Math.toRadians(90), -0.4f, armR, 0.2f, 0.1f, -0.3f, 1);
            // two people riding its shoulders
            person(g[0] - 5, g[1] + 24, g[2] - 1, 0, 0x2E8B8B);
            person(g[0] + 5, g[1] + 24, g[2] - 1, 0, 0xB04A4A);
            if (strike > 0 && strike < 16) burst(new float[] {g[0] - 4, g[1] + 62, g[2]}, 14 + strike * 3, rgb(0xFFF2C8), 0.9f * (1 - strike / 16), t);
            String cap = t < 100 ? "it loses a finger and leans in to the hole to see what hurt it"
                    : t < 300 ? "a column of light under the hole carries the giant, and whoever rides its shoulders, up to its face"
                    : "at its face: strike its eye (and the sealed eyes round it) before it pulls back";
            save(dir, cap, 110);
        }
        end(dir);
    }

    // ---- small helpers --------------------------------------------------------------------------------------------

    static double[] range(double a, double b, double step) {
        // ONLY=t1,t2 renders just those ticks (for looking at one frame while tuning)
        String only = System.getenv("ONLY");
        if (only != null) return java.util.Arrays.stream(only.split(",")).mapToDouble(Double::parseDouble).toArray();
        int n = (int) Math.ceil((b - a) / step);
        double[] out = new double[n];
        for (int i = 0; i < n; i++) out[i] = a + i * step;
        return out;
    }

    static float[] toF(double[] d) {
        return new float[] {(float) d[0], (float) d[1], (float) d[2]};
    }

    static float[] rgb(int c) {
        return new float[] {((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f};
    }

    static float[] mix(float[] a, float[] b, float t) {
        return new float[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
    }

    static float[] norm(float x, float y, float z) {
        float n = (float) Math.sqrt(x * x + y * y + z * z);
        return new float[] {x / n, y / n, z / n};
    }

    static float[] cross(float[] a, float[] b) {
        return new float[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    static float[] add(float[] a, float[] b) {
        return new float[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    static float[] mul(float[] a, float k) {
        return new float[] {a[0] * k, a[1] * k, a[2] * k};
    }

    public static void main(String[] args) throws Exception {
        if (System.getenv("PW") != null) {
            ArchivistPreview.W = Integer.parseInt(System.getenv("PW"));
            ArchivistPreview.H = ArchivistPreview.W * 9 / 16;
        }
        ArchivistPreview.setHour(0.08f);
        ArchivistPreview.tear.cx = 0;
        ArchivistPreview.tear.cz = 0;
        switch (args[0]) {
            case "fingers" -> fingers(args[1]);
            case "stare" -> stare(args[1]);
            case "lean" -> lean(args[1]);
            default -> throw new IllegalArgumentException(args[0]);
        }
    }
}
