package com.jams.relicforge.client.archivist.inside.cells;

import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.GLOW;
import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.MEMBRANE;
import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.PI;
import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.TAU;
import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.TISSUE;
import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.cos;
import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.sin;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.BLUE;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.BLUE_TIP;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.CHITIN;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.CHITIN_EDGE;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.INK;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.MEMBRANE_RGB;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.NIB_DARK;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.NIB_STEEL;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.NUCLEUS;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.QUILL_SHAFT;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.RED_INK;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.VELLUM;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.VELLUM_SHADE;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.WAX;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.ease;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.hash;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.mix;
import static com.jams.relicforge.client.archivist.inside.cells.HeartModels.BLIGHT_PLATE;
import static com.jams.relicforge.client.archivist.inside.cells.HeartModels.FLESH_DEEP;
import static com.jams.relicforge.client.archivist.inside.cells.HeartModels.PLATE;
import static com.jams.relicforge.client.archivist.inside.cells.HeartModels.PLATE_EDGE;
import static com.jams.relicforge.client.archivist.inside.cells.HeartModels.PLATE_TARNISH;
import static com.jams.relicforge.client.archivist.inside.cells.HeartModels.ROOT;
import static com.jams.relicforge.client.archivist.inside.cells.HeartModels.ROOT_DEEP;

/**
 * The three ring guardians (blight/archivist-inside-design.md G5A/G6A: each wakes on its ring's last battery before the
 * spoke), built into a {@link CellMesh} as {@link HeartModels} builds the Heart: every part a box, the life in how the
 * boxes move (FABRIK chains, two-bone limbs toward poles, ripples that run round rings, sways that lag down chains,
 * hands that stay planted on rungs as the body climbs). Plain Java with no game classes, so the offline sheets
 * (tools/inside_preview/GuardianSheet, {@code guardians.sh}) draw exactly what the game would.
 * <ul>
 *   <li>{@link #phagocyte}: ring one, a ball of plate rings round a see-through engulfer, about 6.8 blocks across. It
 *       rolls to charge, rears and slams, and its iris shield (the front plates of its own rings) slides open after a
 *       slam; four pseudopods of plate grab and drag a player in through the iris to fight its nucleus inside.</li>
 *   <li>{@link #curator}: ring two, a card-catalogue cabinet with six brass arms riding a library rolling ladder
 *       (about 8.6 tall with its ladder). Its lowest arms climb the rungs; the others read, reach, reshelve and throw;
 *       a lamp head looks where it silences pours; its chest drawer is the weak point.</li>
 *   <li>{@link #scrivener}: ring three, a giant vellum hand holding a quill, its sleeve dissolving up into ink. It writes
 *       ink lines on the floor ({@link #inkLine}), dips into its {@link #inkwell}, wipes platforms away with its palm, and
 *       chokes when Font is poured into the well, dropping its quill and slumping palm up (its seal open).</li>
 * </ul>
 * Each builder takes the age in ticks ({@code t}) and a {@code seed}; poses run 0..1. All face +z, feet on y 0.
 */
public final class GuardianModels {
    private GuardianModels() {}

    // ---- shared ------------------------------------------------------------------------------------------------------

    /**
     * A box whose y axis lies along (yx, yy, yz) (its outward face, face 2) and whose z axis lies as near (zx, zy, zz) as
     * it can square to that.
     */
    static void orient(CellMesh m, int layer, float cx, float cy, float cz, float yx, float yy, float yz, float zx, float zy, float zz,
                       float hx, float hy, float hz) {
        float yl = (float) Math.sqrt(yx * yx + yy * yy + yz * yz);
        if (yl < 1e-6f) {
            yx = 0;
            yy = 1;
            yz = 0;
            yl = 1;
        }
        yx /= yl;
        yy /= yl;
        yz /= yl;
        float d = zx * yx + zy * yy + zz * yz;
        zx -= yx * d;
        zy -= yy * d;
        zz -= yz * d;
        float zl = (float) Math.sqrt(zx * zx + zy * zy + zz * zz);
        if (zl < 1e-5f) {
            // any square direction
            zx = -yz;
            zy = 0;
            zz = yx;
            zl = (float) Math.sqrt(zx * zx + zz * zz);
            if (zl < 1e-5f) {
                zx = 0;
                zy = -yz;
                zz = yy;
                zl = (float) Math.sqrt(zy * zy + zz * zz);
            }
        }
        zx /= zl;
        zy /= zl;
        zz /= zl;
        // x = y cross z
        float xx = yy * zz - yz * zy, xy = yz * zx - yx * zz, xz = yx * zy - yy * zx;
        m.box(layer, cx, cy, cz, xx, xy, xz, yx, yy, yz, zx, zy, zz, hx, hy, hz);
    }

    /**
     * Scratch the builders read points into, so a frame allocates nothing (as CellMesh promises): the builders run on
     * one thread (the render thread), as the cells' do.
     */
    private static final float[] SCRATCH = new float[24], SCRATCH2 = new float[24], SCRATCH3 = new float[3], SCRATCH4 = new float[3],
            SCRATCH5 = new float[3];
    private static final int[] MARK = new int[CellMesh.LAYERS];

    static float lerp(float a, float b, float k) {
        return a + (b - a) * k;
    }

    static float clamp01(float v) {
        return v < 0 ? 0 : v > 1 ? 1 : v;
    }

    /** 0 to 1 over [a, b]. */
    static float span(float v, float a, float b) {
        return clamp01((v - a) / (b - a));
    }

    // ---- ring one: the Phagocyte -------------------------------------------------------------------------------------

    /** Its shell's radius: about 6.8 blocks across with its plate on, about three and a half players tall. */
    public static final float PHAGO_R = 3.2f;
    /** Rings of plate, side by side along its roll axis (x), and the gap between them. */
    static final int PHAGO_RINGS = 7;
    static final float RING_GAP = 0.88f;
    /** How far clear of the floor anything lying on it is drawn, so none of its faces shares the floor's plane. */
    public static final float ON_FLOOR = 0.015f;
    /** How far round from its front (+z) its iris shield reaches: the plates within it slide back as it opens. */
    public static final float IRIS_PHI = 0.72f;
    /** Where a swallowed player stands inside it (their feet), at rest: in front of the nucleus, behind the iris. */
    public static final float HELD_X = 0, HELD_Y = 1.55f, HELD_Z = 0.7f;
    /** Pseudopods, and joints in each. */
    static final int PODS = 4, POD_JOINTS = 6;

    /**
     * The Phagocyte. A see-through engulfer (membrane, a box nucleus with lashes, vacuoles) inside seven rings of the
     * Archivist's plate laid round its roll axis like the latitudes of a ball, some gold, some tarnished, some the
     * Blight's with lit seams and shards; a swell runs round each ring like peristalsis. Its front plates are its iris
     * shield (dark petals inside a gold rim): they slide back under the rim as it opens, showing the lit lips of the
     * aperture and the nucleus behind.
     *
     * <p>{@code roll} (radians) turns its rings as it rolls (each ring lagging a little on the one before, more at
     * speed); {@code charge} (0..1) is how fast it's rolling: it leans in, stretches and tucks its pseudopods away.
     * {@code slam} (0..1): it rears up and back (to 0.45), drops (to 0.6) and squashes into the floor (peak 0.68), its
     * lower plates splaying, then recovers. {@code iris} (0..1) opens the shield (after a slam). {@code swallow} (0..1):
     * the front pseudopods reach out to the grab point (to 0.5), then drag whoever they hold in through the opened iris
     * (to {@link #HELD_X}, {@link #HELD_Y}, {@link #HELD_Z}).
     */
    public static void phagocyte(CellMesh m, float t, float roll, float charge, float slam, float iris, float swallow, int seed) {
        float ch = ease(charge), sw = ease(swallow);
        float rise = slam < 0.45f ? ease(slam / 0.45f) : slam < 0.6f ? 1 - ease((slam - 0.45f) / 0.15f) : 0;
        float hit = slam < 0.6f ? 0 : slam < 0.68f ? (slam - 0.6f) / 0.08f : Math.max(0, 1 - (slam - 0.68f) / 0.32f);
        float open = ease(Math.max(iris, Math.min(1, swallow * 1.6f)));
        float breath = 0.025f * sin(t * 0.06f + seed);
        float sy = 1 - 0.2f * hit + breath + 0.04f * sw - 0.04f * ch;
        float sx = 1 + 0.15f * hit - breath * 0.5f + 0.04f * sw;
        float sz = 1 + 0.1f * hit + 0.07f * ch;
        float R = PHAGO_R;
        float cy = R * sy + 0.15f + 1.8f * rise;
        float bz = -0.6f * rise + 0.25f * hit;
        float pitch = -0.4f * rise + 0.1f * hit + 0.1f * ch;
        float yaw = 0.04f * sin(t * 0.013f + seed) * (1 - ch);
        m.frame(0, cy, bz, yaw, pitch, 0);
        int lattice = mix(BLUE, BLUE_TIP, clamp01(0.25f + 0.5f * open + 0.4f * hit));

        // inside: the nucleus with its lashes, vacuoles, and the membrane: three crossed blocks, a rounded blocky shell
        float ir = R - 0.45f;
        nucleus(m, 0, 0.25f, -0.8f, 1, t, Math.max(hit, sw), seed);
        for (int k = 0; k < 5; k++) {
            float a = t * 0.012f + k * TAU / 5 + seed;
            float vr = 0.22f + 0.08f * hash(k, seed);
            m.paint(mix(MEMBRANE_RGB, 0xB8AC98, 0.5f), 0.55f).box(MEMBRANE, cos(a) * 1.75f * sx, 0.9f * sin(a * 1.3f) + 0.2f, -0.4f + sin(a) * 1.1f,
                    vr, vr, vr, a, 0.3f, 0);
        }
        int skin = mix(MEMBRANE_RGB, 0xC98A86, 0.45f);
        m.paint(skin, 0.22f * (1 - 0.65f * open)).box(MEMBRANE, 0, 0, 0, ir * sx, ir * 0.66f * sy, ir * 0.66f * sz);
        m.box(MEMBRANE, 0, 0, 0, ir * 0.66f * sx, ir * sy, ir * 0.66f * sz);
        m.box(MEMBRANE, 0, 0, 0, ir * 0.66f * sx, ir * 0.66f * sy, ir * sz);
        // the hubs on its roll axis, turning with it: two plates crossed at 45 degrees, a boss, the lattice
        for (int s = -1; s <= 1; s += 2) {
            float hx = s * (R - 0.42f) * sx;
            for (int k = 0; k < 2; k++) {
                m.paint(k == 0 ? PLATE : PLATE_TARNISH).box(TISSUE, hx, 0, 0, 0.16f, 1.25f * sy, 1.25f * sz, 0, roll + k * PI / 4, 0);
                m.paint(PLATE_EDGE).face(TISSUE, s > 0 ? 0 : 1, -1, -1, 1, -0.82f, 0.006f);
                m.face(TISSUE, s > 0 ? 0 : 1, -1, 0.82f, 1, 1, 0.006f);
                m.paint(lattice).inlay(s > 0 ? 0 : 1, -0.06f, -0.85f, 0.06f, 0.85f);
            }
            m.paint(CHITIN_EDGE).box(TISSUE, hx + s * 0.18f, 0, 0, 0.14f, 0.55f, 0.55f, 0, roll, 0);
            m.paint(BLUE_TIP).box(GLOW, hx + s * 0.33f, 0, 0, 0.02f, 0.22f, 0.22f, 0, roll, 0);
        }

        // the rings of plate
        for (int i = 0; i < PHAGO_RINGS; i++) {
            float x = (i - (PHAGO_RINGS - 1) / 2f) * RING_GAP;
            float r = (float) Math.sqrt(Math.max(1.6f * 1.6f, R * R - x * x));
            int n = Math.max(7, Math.round(TAU * r / 0.92f));
            float lag = 0.07f * sin(t * 0.05f - i * 0.9f + seed) + 0.25f * ch * sin(i * 1.3f + roll * 0.35f);
            float th0 = roll + lag + (i & 1) * PI / n;
            float half = PI * r / n * 0.84f;
            for (int j = 0; j < n; j++) {
                float th = th0 + j * TAU / n;
                float dy = sin(th), dz = cos(th);
                // the plate's direction from the middle, on the ball
                float ux = x, uy = r * dy, uz = r * dz, ul = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
                ux /= ul;
                uy /= ul;
                uz /= ul;
                float phi = (float) Math.acos(Math.max(-1, Math.min(1, uz)));
                // the swell running round the ring, and the skirt splaying under it as it slams
                float rip = 0.1f * Math.max(0, sin(t * 0.11f - th * 2 + i * 0.7f));
                float splay = uy < -0.3f ? 0.45f * hit * (-uy - 0.3f) : 0;
                float rad = R + rip + splay;
                int kind;
                float hx = 0.37f, hy = 0.15f, hz = half;
                float zx = 0, zy = dz, zz = -dy;
                if (phi < IRIS_PHI) {
                    // the iris shield: dark petals, standing proud shut, slid back under the rim as it opens
                    float ex = ux, ey = uy, el = (float) Math.sqrt(ex * ex + ey * ey);
                    if (el < 1e-3f) {
                        ex = 0;
                        ey = 1;
                    } else {
                        ex /= el;
                        ey /= el;
                    }
                    float to = IRIS_PHI + 0.1f + 0.22f * (phi / IRIS_PHI);
                    float np = phi + open * (to - phi);
                    float s = sin(np);
                    ux = ex * s;
                    uy = ey * s;
                    uz = cos(np);
                    rad = R + 0.13f * (1 - open) - 0.22f * open;
                    zx = -ey;
                    zy = ex;
                    zz = 0;
                    hx = 0.46f;
                    hy = 0.2f;
                    hz = 0.46f;
                    kind = 3;
                } else if (phi < IRIS_PHI + 0.32f) {
                    kind = 4;
                } else {
                    float hsh = hash(i * 41 + j, seed);
                    kind = hsh < 0.28f ? 2 : hsh < 0.52f ? 1 : 0;
                }
                float px = ux * rad * sx, py = uy * rad * sy, pz = uz * rad * sz;
                int col = kind == 0 ? PLATE : kind == 1 ? PLATE_TARNISH : kind == 2 ? BLIGHT_PLATE : kind == 3 ? CHITIN_EDGE : mix(PLATE, 0xFFE2A0, 0.25f);
                m.paint(col);
                orient(m, TISSUE, px, py, pz, ux, uy, uz, zx, zy, zz, hx * sx, hy, hz);
                // a dark rim round its outer face; the Blight's and the shield's with lit seams
                m.paint(kind == 2 || kind == 3 ? CHITIN : PLATE_EDGE);
                m.face(TISSUE, 2, -1, -1, 1, -0.8f, 0.006f);
                m.face(TISSUE, 2, -1, 0.8f, 1, 1, 0.006f);
                if (kind == 2) {
                    m.paint(lattice).inlay(2, -0.9f, -0.1f, 0.9f, 0.1f);
                    // a shard of the Blight out of it, rolling with it, folding flat as it rolls under
                    float fold = clamp01((uy + 0.75f) / 0.6f);
                    if (hash(i * 13 + j, seed + 5) < 0.3f && fold > 0.05f) {
                        float h = (0.35f + 0.3f * hash(j, seed + i)) * fold;
                        m.paint(CHITIN_EDGE);
                        orient(m, TISSUE, px + ux * (0.15f + h), py + uy * (0.15f + h), pz + uz * (0.15f + h), ux + 0.3f * zx, uy + 0.3f * zy, uz + 0.3f * zz,
                                1, 0, 0, 0.09f, h, 0.09f);
                        m.paint(BLUE_TIP).box(GLOW, px + ux * (0.25f + 2 * h), py + uy * (0.25f + 2 * h), pz + uz * (0.25f + 2 * h), 0.05f, 0.05f, 0.05f);
                    }
                } else if (kind == 3) {
                    m.paint(open > 0.05f ? BLUE_TIP : lattice).inlay(2, -0.08f, -0.9f, 0.08f, 0.9f);
                } else if (kind == 4) {
                    m.paint(lattice).inlay(2, -0.9f, -0.06f, 0.9f, 0.06f);
                }
            }
        }
        // the aperture's lit lips, as it opens
        if (open > 0.05f) {
            int lips = 14;
            for (int k = 0; k < lips; k++) {
                float a = k * TAU / lips + 0.2f * sin(t * 0.07f + k);
                float s = sin(IRIS_PHI * 0.95f), c = cos(IRIS_PHI * 0.95f), rr = (R - 0.35f) * (0.6f + 0.4f * open);
                float px = cos(a) * s * rr * sx, py = sin(a) * s * rr * sy, pz = c * (R - 0.25f) * sz;
                m.paint(mix(BLUE, BLUE_TIP, 0.5f + 0.5f * sin(t * 0.2f + k))).box(GLOW, px, py, pz, 0.09f * open, 0.09f * open, 0.06f, a, 0, 0);
            }
        }

        // where its pseudopods leave it, in the world
        float[][] roots = {{-0.4f, -0.7f, 0.6f}, {0.4f, -0.7f, 0.6f}, {-0.85f, -0.5f, 0.15f}, {0.85f, -0.5f, 0.15f}};
        float[] rw = SCRATCH;
        for (int k = 0; k < PODS; k++) {
            float[] d = roots[k];
            float dl = (float) Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
            m.at(d[0] / dl * (R - 0.2f) * sx, d[1] / dl * (R - 0.2f) * sy, d[2] / dl * (R - 0.2f) * sz, rw, k * 3);
        }
        m.identity();
        float hold = sw < 0.5f ? ease(sw * 2) : 1, drag = sw < 0.5f ? 0 : ease((sw - 0.5f) * 2);
        for (int k = 0; k < PODS; k++) {
            float rx = rw[k * 3], ry = rw[k * 3 + 1], rz = rw[k * 3 + 2];
            float side = k % 2 == 0 ? -1 : 1;
            boolean front = k < 2;
            // its rest: planted out on the floor round it, drifting
            float ox = rx - 0, oz = rz - bz, ol = (float) Math.sqrt(ox * ox + oz * oz);
            if (ol < 1e-3f) ol = 1;
            float out = 1.5f + 0.2f * sin(t * 0.03f + k * 1.7f + seed) + 1.0f * hit;
            float tx = rx + ox / ol * out, ty = 0.25f, tz = rz + oz / ol * out + 0.25f * sin(t * 0.04f + k);
            // rearing, lifted off the floor and drawn in
            tx = lerp(tx, rx + side * 0.6f, rise * 0.6f);
            ty = lerp(ty, ry - 0.8f, rise * 0.7f);
            tz = lerp(tz, rz + 0.4f, rise * 0.6f);
            if (front && sw > 0) {
                // reach the grab point, then drag it in through the iris
                float gx = side * 0.45f, gy = 1.1f, gz = R + 2.1f;
                float ax = side * 0.5f, ay = HELD_Y + 0.9f, az = R * 0.9f;
                tx = lerp(lerp(tx, gx, hold), ax, drag);
                ty = lerp(lerp(ty, gy, hold), ay, drag);
                tz = lerp(lerp(tz, gz, hold), az, drag);
            } else if (!front && sw > 0) {
                // the back ones brace wide
                tx += side * 0.8f * hold;
                tz -= 0.5f * hold;
            }
            float tuck = ch;
            float seg = 0.62f * (1 - 0.85f * tuck);
            tx = lerp(tx, rx, tuck);
            ty = lerp(ty, ry, tuck);
            tz = lerp(tz, rz, tuck);
            pod(m, t, k, rx, ry, rz, tx, ty, tz, seg, lattice, front && sw > 0.2f, seed);
        }
    }

    /**
     * Its nucleus, at (x, y, z) in the frame, {@code s} its size: a block of dark nucleus turning slowly, lattice bands
     * lit, a glowing core pulsing, and four lashes of small blocks waving with a wave run out along them. {@code flare}
     * brightens it (hit, or someone inside).
     */
    static void nucleus(CellMesh m, float x, float y, float z, float s, float t, float flare, int seed) {
        float beat = Math.max(0, sin(t * 0.15f + seed));
        float h = (0.95f + 0.08f * beat) * s;
        float spin = t * 0.008f + seed;
        int lit = mix(BLUE, BLUE_TIP, clamp01(0.3f + 0.6f * flare + 0.3f * beat));
        m.paint(NUCLEUS).box(TISSUE, x, y, z, h, h * 0.92f, h, spin, 0.15f, 0.1f);
        m.paint(lit);
        m.bandY(-0.4f, 0.05f);
        m.bandY(0.35f, 0.05f);
        m.inlay(4, -0.1f, -1, 0.1f, 1);
        m.paint(mix(NUCLEUS, CHITIN, 0.5f)).box(TISSUE, x, y + h * 0.95f, z, h * 0.55f, h * 0.2f, h * 0.55f, spin + PI / 4, 0, 0);
        float g = (0.38f + 0.1f * beat + 0.15f * flare) * s;
        m.paint(BLUE_TIP).box(GLOW, x + h * 0.0f, y, z + h + 0.03f, g, g, 0.03f);
        m.paint(0xEAF6FF).box(GLOW, x, y, z + h + 0.06f, g * 0.45f, g * 0.45f, 0.03f);
        float[] p = m.joints;
        for (int k = 0; k < 4; k++) {
            float a = k * TAU / 4 + spin + PI / 4;
            p[0] = x + cos(a) * h * 0.9f;
            p[1] = y - h * 0.3f;
            p[2] = z + sin(a) * h * 0.9f;
            float ang = 0;
            for (int j = 1; j < 5; j++) {
                ang += 0.35f * sin(t * 0.13f - j * 0.9f + k * 1.6f + seed);
                float r = 0.32f * s;
                p[j * 3] = p[j * 3 - 3] + cos(a + ang) * r;
                p[j * 3 + 1] = p[j * 3 - 2] + 0.12f * s * sin(t * 0.1f - j + k);
                p[j * 3 + 2] = p[j * 3 - 1] + sin(a + ang) * r;
            }
            for (int j = 0; j < 4; j++) {
                float w = (0.11f - 0.02f * j) * s;
                m.paint(j % 2 == 0 ? NUCLEUS : CHITIN_EDGE).bone(TISSUE, p[j * 3], p[j * 3 + 1], p[j * 3 + 2], p[j * 3 + 3], p[j * 3 + 4], p[j * 3 + 5], w, w, 0.02f);
            }
            m.paint(lit).box(GLOW, p[12], p[13], p[14], 0.05f * s, 0.05f * s, 0.05f * s);
        }
    }

    /**
     * A pseudopod of plate from (rx, ry, rz) toward (tx, ty, tz): laid out as a slack curl down and out each frame, then
     * FABRIK to the target, so it bows like a limb instead of pulling straight; knuckles of root, plates over them,
     * lattice bands, a three-hooked claw. {@code grip}: the claw closes.
     */
    static void pod(CellMesh m, float t, int k, float rx, float ry, float rz, float tx, float ty, float tz, float seg, int lattice, boolean grip, int seed) {
        int n = POD_JOINTS;
        float[] p = m.joints, len = m.lens;
        float dx = tx - rx, dz = tz - rz;
        for (int j = 0; j < n; j++) {
            float u = j / (float) (n - 1);
            // out and down, sagging, a wave across
            float wave = 0.25f * sin(t * 0.08f - u * 4 + k * 1.3f + seed) * u * (1 - u) * 4;
            p[j * 3] = rx + dx * u + wave * (-dz) * 0.2f;
            p[j * 3 + 1] = ry + (ty - ry) * u * u - 0.4f * u * (1 - u);
            p[j * 3 + 2] = rz + dz * u + wave * dx * 0.2f;
            if (j < n - 1) len[j] = seg;
        }
        CellIK.fabrik(p, n, len, tx, Math.max(0.25f, ty), tz, 10);
        for (int j = 0; j < n; j++) p[j * 3 + 1] = Math.max(p[j * 3 + 1], 0.25f);
        if (seg < 0.05f) return;
        for (int j = 0; j + 1 < n; j++) {
            float w = 0.3f - 0.03f * j;
            float ax = p[j * 3], ay = p[j * 3 + 1], az = p[j * 3 + 2], bx = p[j * 3 + 3], by = p[j * 3 + 4], bz = p[j * 3 + 5];
            m.paint(ROOT_DEEP).box(TISSUE, ax, ay, az, w * 0.82f, w * 0.82f, w * 0.82f, j + k, 0.3f, 0);
            m.paint(j % 2 == 0 ? PLATE_TARNISH : hash(j + k * 7, seed) < 0.5f ? BLIGHT_PLATE : PLATE);
            m.bone(TISSUE, ax, ay, az, bx, by, bz, w, w * 0.75f, -0.04f);
            m.paint(PLATE_EDGE).face(TISSUE, 2, -1, 0.8f, 1, 1, 0.006f);
            if (j % 2 == 1) m.paint(lattice).bandZ(0, 0.1f);
        }
        int e = (n - 1) * 3, d = (n - 2) * 3;
        float ex = p[e] - p[d], ey = p[e + 1] - p[d + 1], ez = p[e + 2] - p[d + 2], el = (float) Math.sqrt(ex * ex + ey * ey + ez * ez);
        if (el < 1e-4f) return;
        ex /= el;
        ey /= el;
        ez /= el;
        float close = grip ? 0.9f : 0.25f + 0.1f * sin(t * 0.1f + k);
        for (int h = 0; h < 3; h++) {
            float a = h * TAU / 3 + k;
            // a direction round the claw, square to it
            float cx = -ez, cz = ex, cl = (float) Math.sqrt(cx * cx + cz * cz);
            if (cl < 1e-3f) {
                cx = 1;
                cz = 0;
                cl = 1;
            }
            cx /= cl;
            cz /= cl;
            float ux = cx * cos(a), uy = sin(a), uz = cz * cos(a);
            float spread = 0.55f * (1 - close);
            float hx = p[e] + (ex + ux * spread) * 0.45f, hy = p[e + 1] + (ey + uy * spread) * 0.45f, hz = p[e + 2] + (ez + uz * spread) * 0.45f;
            m.paint(CHITIN_EDGE).bone(TISSUE, p[e], p[e + 1], p[e + 2], hx, Math.max(0.05f, hy), hz, 0.07f, 0.07f, 0.03f);
            m.paint(CHITIN).bone(TISSUE, hx, Math.max(0.05f, hy), hz, hx + (ex - ux * close) * 0.25f, Math.max(0.04f, hy + (ey - uy * close) * 0.25f),
                    hz + (ez - uz * close) * 0.25f, 0.05f, 0.05f, 0.02f);
        }
        m.paint(BLUE_TIP).box(GLOW, p[e], p[e + 1], p[e + 2], 0.07f, 0.07f, 0.07f);
    }

    // ---- ring two: the Curator ---------------------------------------------------------------------------------------

    /** Its colours: catalogue oak, dark oak, a drawer front, brass, and three book cloths. */
    public static final int OAK = 0x6B4A2E, OAK_DARK = 0x33231A, OAK_FRONT = 0xB48C5C, BRASS = 0xB08D4A, BRASS_DARK = 0x6E5428,
            BOOK_RED = 0x7A2A26, BOOK_BLUE = 0x2C3E66, BOOK_GREEN = 0x2F5A3A;
    /** The rail its ladder hooks over (on the shelves behind it, at -z), and the ladder's foot and half width. */
    public static final float RAIL_Y = 8.0f, RAIL_Z = -1.25f, LADDER_FOOT_Z = 1.1f, LADDER_TOP_Z = -1.0f, LADDER_HALF = 0.95f;
    /** Rungs up the ladder. */
    static final float RUNG = 0.45f;
    /** The cabinet's half sizes. */
    static final float CAB_X = 1.4f, CAB_Y = 1.9f, CAB_Z = 0.85f;
    /** Where its chest drawer (the weak point) sits on the cabinet's front, in the cabinet's frame. */
    public static final float DRAWER_X = 0, DRAWER_Y = 0.73f;

    /**
     * The Curator. A library's rolling ladder hooked over the shelves' rail behind it (+z its foot, -z the shelves), and
     * riding it a card catalogue: an oak cabinet of drawers (brass pulls, vellum labels; the drawers breathe in and out),
     * its chest drawer marked in red ink. A lamp head on a neck looks out; six brass arms of oak and brass end in book
     * tongs. The lowest pair climb: their tongs stay planted on rungs as it rides ({@link CellIK#foot} along the ladder,
     * stepping two rungs at a time). The middle pair hold the rails; the top pair hold a book open to read.
     *
     * <p>{@code rail} (0..1) is where it rides on the ladder (low to high). {@code reach} (0..1): the top arms stretch out
     * into the arena. {@code reshelve} (0..1): the middle arms swing back to the shelf face and shove along it.
     * {@code drawer} (0..1) opens the chest drawer (stunned: the cards inside lit, its arms gone slack, the climbing ones
     * slipping off). {@code toss} (0..1): the right top arm winds a book back overhead (to 0.5), throws it (lets go at
     * 0.62) and follows through. {@code look} (-1..1) turns its lamp head (where it silences pours).
     */
    public static void curator(CellMesh m, float t, float rail, float reach, float reshelve, float drawer, float toss, float look, int seed) {
        float rc = ease(reach), rs = ease(reshelve), dr = ease(drawer), tw = toss;
        float[] q = m.tmp;
        // the ladder
        float bx = 0, by = 0.25f, bzz = LADDER_FOOT_Z, ty = RAIL_Y, tz = LADDER_TOP_Z;
        float lx = 0, ly = ty - by, lz = tz - bzz, L = (float) Math.sqrt(ly * ly + lz * lz);
        float ux = lx / L, uy = ly / L, uz = lz / L;
        // its outward normal, toward the arena
        float nx = 0, ny = -uz, nz = uy;
        m.identity();
        for (int s = -1; s <= 1; s += 2) {
            float x = s * LADDER_HALF;
            m.paint(OAK_DARK).bone(TISSUE, x, 0.12f, bzz, x, ty + 0.15f, tz, 0.09f, 0.13f, 0.05f);
            m.paint(OAK).face(TISSUE, 4, -1, -1, 1, 1, 0.004f);
            // casters at its foot
            m.paint(BRASS_DARK).box(TISSUE, x, 0.12f, bzz + 0.05f, 0.12f, 0.12f, 0.16f);
            m.paint(BRASS).box(TISSUE, x, 0.1f, bzz + 0.05f, 0.14f, 0.07f, 0.07f);
            // hooks over the rail, and their wheels on it
            m.paint(BRASS_DARK).bone(TISSUE, x, ty + 0.1f, tz, x, ty + 0.38f, RAIL_Z, 0.06f, 0.06f, 0.04f);
            m.bone(TISSUE, x, ty + 0.38f, RAIL_Z, x, ty + 0.05f, RAIL_Z - 0.35f, 0.06f, 0.06f, 0.04f);
            m.paint(BRASS).box(TISSUE, x, ty + 0.2f, RAIL_Z, 0.06f, 0.14f, 0.14f, 0, t * 0.0f + rail * 6, 0);
        }
        for (float a = 0.3f; a < L - 0.1f; a += RUNG) {
            float rx = bx, ry = by + uy * a, rz = bzz + uz * a;
            m.paint(OAK).box(TISSUE, rx, ry, rz, LADDER_HALF, 0.05f, 0.06f);
        }

        // the cabinet, riding up the ladder: leaning back with it, swaying
        float ride = L * (0.26f + 0.52f * rail);
        float mx = ux * ride, my = by + uy * ride, mz = bzz + uz * ride;
        float stand = CAB_Z + 0.4f;
        float cxw = mx + nx * stand, cyw = my + ny * stand, czw = mz + nz * stand;
        float lean = -0.16f + 0.22f * rc - 0.18f * dr + 0.06f * rs;
        float tossTwist = tw <= 0 ? 0 : tw < 0.5f ? -0.35f * ease(tw * 2) : -0.35f + 0.6f * ease(span(tw, 0.5f, 0.7f)) - 0.25f * ease(span(tw, 0.75f, 1));
        float yaw = 0.06f * sin(t * 0.02f + seed) + tossTwist + 0.12f * look * (1 - dr);
        float rollb = 0.04f * sin(t * 0.027f + seed) + 0.1f * dr * sin(t * 0.05f);
        m.frame(cxw, cyw, czw, yaw, lean, rollb);
        int lattice = mix(BLUE, BLUE_TIP, clamp01(0.25f + 0.5f * dr + 0.3f * rc));
        m.paint(OAK_DARK).box(TISSUE, 0, 0, 0, CAB_X, CAB_Y, CAB_Z);
        m.paint(OAK).face(TISSUE, 4, -1, -1, 1, 1, 0.002f);
        m.paint(lattice);
        m.inlay(0, -0.9f, -0.05f, 0.9f, 0.05f);
        m.inlay(1, -0.9f, -0.05f, 0.9f, 0.05f);
        m.inlay(0, -0.05f, -0.8f, 0.05f, 0.8f);
        m.inlay(1, -0.05f, -0.8f, 0.05f, 0.8f);
        m.paint(BRASS_DARK).box(TISSUE, 0, CAB_Y + 0.1f, 0, CAB_X + 0.12f, 0.1f, CAB_Z + 0.1f);
        m.paint(BRASS).face(TISSUE, 4, -1, -1, 1, -0.4f, 0.004f);
        m.paint(OAK_DARK).box(TISSUE, 0, -CAB_Y - 0.12f, 0, CAB_X + 0.08f, 0.12f, CAB_Z + 0.06f);
        // its back: a clamp onto the ladder, brass
        m.paint(BRASS_DARK).box(TISSUE, 0, 0.2f, -CAB_Z - 0.18f, 0.8f, 1.2f, 0.18f);
        // the carriage: four brass struts from its back to the ladder's rails, read out to be drawn in the world
        float[] cl = SCRATCH;
        for (int k = 0; k < 4; k++) m.at((k & 1) == 0 ? -0.75f : 0.75f, k < 2 ? 1.0f : -0.6f, -CAB_Z - 0.3f, cl, k * 3);
        // drawers: three across, four down; they breathe in and out in a wave
        for (int r = 0; r < 5; r++) {
            for (int c = 0; c < 3; c++) {
                float dx = (c - 1) * 0.9f, dy = 1.45f - r * 0.72f;
                boolean chest = c == 1 && r == 1;
                float ajar = chest ? 1.05f * dr : 0.06f * Math.max(0, sin(t * 0.06f - r * 0.9f - c * 1.7f + seed)) * (hash(r * 3 + c, seed) < 0.6f ? 1 : 0)
                        + 0.25f * dr * hash(r * 3 + c, seed + 3);
                float depth = chest ? 0.75f : 0.05f;
                float fz = CAB_Z + ajar + 0.03f;
                if (chest && ajar > 0.04f) {
                    // the drawer's box run out of the cabinet, its cards standing in it, lit
                    m.paint(OAK_DARK).box(TISSUE, dx, dy - 0.26f, fz - depth * 0.5f - 0.03f, 0.38f, 0.04f, depth * 0.5f);
                    m.box(TISSUE, dx - 0.37f, dy - 0.05f, fz - depth * 0.5f - 0.03f, 0.02f, 0.22f, depth * 0.5f);
                    m.box(TISSUE, dx + 0.37f, dy - 0.05f, fz - depth * 0.5f - 0.03f, 0.02f, 0.22f, depth * 0.5f);
                    // the cards, standing up out of it and riffling, their index tabs lit
                    for (int k = 0; k < 7; k++) {
                        float cz = fz - 0.08f - k * 0.1f;
                        float up = (0.06f * sin(t * 0.3f + k * 1.3f) + (k == 2 || k == 5 ? 0.2f : 0.08f)) * ajar;
                        float tilt = 0.12f * sin(t * 0.21f + k * 2.1f) * dr;
                        m.paint(VELLUM).box(TISSUE, dx, dy + 0.05f + up, cz, 0.32f, 0.3f, 0.014f, 0, tilt, 0);
                        m.paint(RED_INK).face(TISSUE, 4, -0.85f, 0.55f, 0.85f, 0.62f, 0.003f);
                        m.paint(mix(BLUE, BLUE_TIP, 0.5f + 0.5f * sin(t * 0.25f + k))).box(GLOW, dx + (k % 3 - 1) * 0.18f, dy + 0.39f + up, cz, 0.08f, 0.06f, 0.018f, 0, tilt, 0);
                    }
                    m.paint(lattice).box(GLOW, dx, dy - 0.15f, fz - depth * 0.5f, 0.22f, 0.02f, depth * 0.4f);
                }
                m.paint(OAK_FRONT).box(TISSUE, dx, dy, fz, 0.4f, 0.31f, 0.03f);
                m.paint(OAK_DARK).face(TISSUE, 4, -1, -1, 1, -0.86f, 0.004f);
                m.paint(chest ? RED_INK : VELLUM).box(TISSUE, dx, dy + 0.1f, fz + 0.035f, 0.16f, 0.06f, 0.008f);
                m.paint(INK).face(TISSUE, 4, -0.7f, -0.2f, 0.5f, 0.2f, 0.003f);
                m.paint(BRASS).box(TISSUE, dx, dy - 0.12f, fz + 0.05f, 0.1f, 0.035f, 0.035f);
                if (chest) {
                    m.paint(RED_INK).face(TISSUE, 4, -1, -1, 1, 1, 0.003f);
                    m.paint(BRASS).box(TISSUE, dx, dy, fz + 0.035f, 0.42f, 0.33f, 0.006f);
                    m.paint(OAK_FRONT).box(TISSUE, dx, dy, fz + 0.04f, 0.36f, 0.27f, 0.006f);
                    m.paint(RED_INK).box(TISSUE, dx, dy + 0.1f, fz + 0.05f, 0.14f, 0.06f, 0.006f);
                    m.paint(lattice).box(GLOW, dx, dy - 0.1f, fz + 0.06f, 0.05f, 0.05f, 0.01f);
                }
            }
        }
        // shoulders and neck, read out into the world
        float[] sh = SCRATCH2;
        for (int a = 0; a < 3; a++) {
            float yy = 1.45f - a * 1.0f;
            for (int s = -1; s <= 1; s += 2) {
                m.paint(BRASS_DARK).box(TISSUE, s * (CAB_X + 0.1f), yy, 0, 0.16f, 0.2f, 0.2f);
                m.paint(BRASS).face(TISSUE, s > 0 ? 0 : 1, -0.6f, -0.6f, 0.6f, 0.6f, 0.004f);
                m.at(s * (CAB_X + 0.18f), yy, 0, sh, (a * 2 + (s + 1) / 2) * 3);
            }
        }
        // the neck: two bones of brass bending to where it looks, then its lamp head
        float droop = dr;
        float hyaw = look * 0.9f * (1 - dr) + 0.15f * sin(t * 0.017f + seed), hpitch = 0.25f + 0.5f * droop + 0.15f * rc;
        float n1x = 0, n1y = CAB_Y + 0.2f, n1z = -0.1f;
        float n2x = 0.15f * sin(hyaw), n2y = CAB_Y + 0.75f - 0.2f * droop, n2z = 0.1f;
        float hx = 0.3f * sin(hyaw), hy = CAB_Y + 1.25f - 0.5f * droop, hz = 0.45f + 0.3f * droop;
        m.paint(BRASS_DARK).bone(TISSUE, n1x, n1y, n1z, n2x, n2y, n2z, 0.16f, 0.16f, 0.05f);
        m.paint(BLUE).bandZ(0, 0.15f);
        m.paint(BRASS).box(TISSUE, n2x, n2y, n2z, 0.2f, 0.2f, 0.2f);
        m.paint(BRASS_DARK).bone(TISSUE, n2x, n2y, n2z, hx, hy, hz - 0.2f, 0.14f, 0.14f, 0.05f);
        float[] hw = SCRATCH3;
        m.at(hx, hy, hz, hw, 0);
        // the head in its own frame
        float c0 = cos(yaw), s0 = sin(yaw);
        m.frame(hw[0], hw[1], hw[2], yaw + hyaw, lean + hpitch, rollb);
        m.paint(BRASS).box(TISSUE, 0, 0.12f, 0, 0.78f, 0.26f, 0.66f);
        m.paint(BRASS_DARK).face(TISSUE, 3, -1, -1, 1, 1, 0.004f);
        m.paint(lattice).inlay(4, -0.9f, -0.15f, 0.9f, 0.0f);
        m.paint(BRASS_DARK).box(TISSUE, 0, 0.44f, -0.05f, 0.45f, 0.1f, 0.4f);
        // index tabs on top, like ears, twitching
        for (int s = -1; s <= 1; s += 2) {
            m.paint(VELLUM).box(TISSUE, s * 0.42f, 0.7f, -0.15f, 0.16f, 0.22f, 0.015f, 0, 0, s * (0.25f + 0.12f * sin(t * 0.09f + s)));
            m.paint(s < 0 ? RED_INK : INK).face(TISSUE, 4, -0.7f, 0.2f, 0.7f, 0.5f, 0.004f);
        }
        // the lens under its hood: lit, a brass rim, a pupil drifting
        float glare = clamp01(0.5f + 0.5f * rc + 0.4f * Math.abs(look)) * (1 - 0.7f * dr);
        m.paint(BRASS_DARK).box(TISSUE, 0, -0.06f, 0.38f, 0.46f, 0.12f, 0.26f);
        m.paint(mix(BLUE, BLUE_TIP, glare)).box(GLOW, 0, -0.13f, 0.45f, 0.38f, 0.03f, 0.18f);
        m.paint(0xEAF6FF).box(GLOW, 0.12f * sin(t * 0.03f + seed), -0.17f, 0.5f, 0.1f, 0.02f, 0.08f);
        m.identity();
        // the carriage struts onto the rails, a brass shoe where each grips
        for (int k = 0; k < 4; k++) {
            float along = ride + (k < 2 ? 0.95f : -0.65f);
            float rx = ((k & 1) == 0 ? -1 : 1) * LADDER_HALF, ry = by + uy * along + ny * 0.12f, rz = bzz + uz * along + nz * 0.12f;
            m.paint(BRASS_DARK).bone(TISSUE, cl[k * 3], cl[k * 3 + 1], cl[k * 3 + 2], rx, ry, rz, 0.07f, 0.07f, 0.04f);
            m.paint(BRASS).box(TISSUE, rx, ry, rz, 0.16f, 0.2f, 0.16f);
        }
        // the six arms
        for (int a = 0; a < 3; a++) {
            for (int s = -1; s <= 1; s += 2) {
                int o = (a * 2 + (s + 1) / 2) * 3;
                float sx = sh[o], sy = sh[o + 1], sz = sh[o + 2];
                float ua = a == 0 ? 2.4f : a == 1 ? 2.0f : 1.75f, fa = ua;
                float[] tgt = SCRATCH3;
                int holding = 0;
                float grip = 0.3f;
                if (a == 0) {
                    // the top pair: reading a book held between them, then reaching, throwing, slack
                    m.frame(cxw, cyw, czw, yaw, lean, rollb);
                    float bob = 0.06f * sin(t * 0.05f + seed);
                    float px = s * 0.6f, py = 0.55f + bob, pz = 1.8f;
                    px = lerp(px, s * 2.6f, rc);
                    py = lerp(py, -1.6f + 0.2f * sin(t * 0.07f + s), rc);
                    pz = lerp(pz, 3.4f, rc);
                    if (s > 0 && tw > 0) {
                        float wind = ease(span(tw, 0, 0.5f)), thr = ease(span(tw, 0.5f, 0.72f)), back = ease(span(tw, 0.8f, 1));
                        px = lerp(lerp(lerp(px, 1.4f, wind), 1.0f, thr), px, back);
                        py = lerp(lerp(lerp(py, 2.8f, wind), 0.9f, thr), py, back);
                        pz = lerp(lerp(lerp(pz, -0.9f, wind), 3.6f, thr), pz, back);
                    }
                    px = lerp(px, s * 2.0f, dr);
                    py = lerp(py, -2.1f, dr);
                    pz = lerp(pz, 0.9f, dr);
                    m.at(px, py, pz, tgt, 0);
                    m.identity();
                    holding = s > 0 && tw < 0.62f && dr < 0.5f ? 2 : 0;
                    grip = rc > 0.5f ? 0.15f + 0.6f * Math.max(0, sin(t * 0.12f + s)) : 0.75f;
                } else if (a == 1) {
                    // the middle pair: holding the rails, then shoving the shelves
                    float ride2 = ride + 0.25f;
                    float gx = s * LADDER_HALF, gy = by + uy * ride2 + ny * 0.1f, gz = bzz + uz * ride2 + nz * 0.1f;
                    m.frame(cxw, cyw, czw, yaw, lean, rollb);
                    float[] sv = SCRATCH4;
                    float sweep = sin(t * 0.15f + s * 1.3f);
                    m.at(s * (2.9f + 0.5f * sweep), 0.3f + 0.25f * sweep, -2.05f, sv, 0);
                    float[] sl = SCRATCH5;
                    m.at(s * 1.8f, -2.4f, 0.4f, sl, 0);
                    m.identity();
                    tgt[0] = lerp(lerp(gx, sv[0], rs), sl[0], dr);
                    tgt[1] = lerp(lerp(gy, sv[1], rs), sl[1], dr);
                    tgt[2] = lerp(lerp(gz, sv[2], rs), sl[2], dr);
                    grip = rs > 0.5f ? 0.1f : 0.9f;
                } else {
                    // the lowest pair climb: tongs planted on rungs, stepping as it rides
                    CellIK.foot(q, 0, 0, -2.0f, ride, RUNG * 2, 0.72f, s < 0 ? 0 : 0.5f, 0.35f);
                    float along = ride + q[2], off = q[1];
                    // planted, on a rung exactly
                    if (off < 1e-3f) along = 0.3f + Math.round((along - 0.3f) / RUNG) * RUNG;
                    // never below the ladder's first rung
                    along = Math.max(0.3f + RUNG, along);
                    tgt[0] = s * (LADDER_HALF - 0.1f);
                    tgt[1] = by + uy * along + ny * (0.1f + off);
                    tgt[2] = bzz + uz * along + nz * (0.1f + off);
                    m.frame(cxw, cyw, czw, yaw, lean, rollb);
                    float[] sl = SCRATCH5;
                    m.at(s * 1.2f, -2.4f, 0.8f, sl, 0);
                    m.identity();
                    tgt[0] = lerp(tgt[0], sl[0], dr);
                    tgt[1] = lerp(tgt[1], sl[1], dr);
                    tgt[2] = lerp(tgt[2], sl[2], dr);
                    grip = off < 1e-3f ? 0.95f : 0.2f;
                    grip = lerp(grip, 0.1f, dr);
                }
                // its tongs and what they hold stay above the floor
                tgt[1] = Math.max(tgt[1], 1.25f);
                // the elbow out to the side and back, turned with the body
                float plx = s * c0 - 0.7f * s0, plz = -s * s0 - 0.7f * c0;
                arm(m, sx, sy, sz, tgt[0], tgt[1], tgt[2], ua, fa, plx, a == 2 ? -0.4f : 0.2f, plz, a, grip, holding, t, seed);
            }
        }
        // the open book the top pair reads (between its hands, at rest)
        float readK = (1 - rc) * (tw <= 0 ? 1 : 0) * (1 - dr);
        if (readK > 0.5f) {
            m.frame(cxw, cyw, czw, yaw, lean, rollb);
            float by2 = 0.55f + 0.06f * sin(t * 0.05f + seed);
            for (int s = -1; s <= 1; s += 2) {
                m.paint(BOOK_GREEN).box(TISSUE, s * 0.3f, by2 - 0.05f, 2.0f, 0.3f, 0.025f, 0.4f, 0, -0.5f, s * -0.18f);
                m.paint(VELLUM).box(TISSUE, s * 0.28f, by2 + 0.0f, 2.0f, 0.27f, 0.025f, 0.37f, 0, -0.5f, s * -0.18f);
                m.paint(INK).face(TISSUE, 2, -0.7f, -0.5f, 0.6f, -0.4f, 0.003f);
                m.face(TISSUE, 2, -0.7f, -0.1f, 0.5f, 0.0f, 0.003f);
                m.face(TISSUE, 2, -0.7f, 0.3f, 0.6f, 0.4f, 0.003f);
            }
            m.identity();
        }
    }

    /**
     * One of the Curator's arms from its shoulder to its tongs at (hx, hy, hz): two bones (upper {@code ua}, fore
     * {@code fa}) with the elbow toward the pole; brass rods sleeved in oak, a brass elbow, and book tongs that open and
     * close by {@code grip} (0..1). {@code holding} 2 puts a book in them.
     */
    static void arm(CellMesh m, float sx, float sy, float sz, float hx, float hy, float hz, float ua, float fa, float px, float py, float pz, int a,
                    float grip, int holding, float t, int seed) {
        float[] k = SCRATCH4;
        CellIK.knee(k, 0, sx, sy, sz, hx, hy, hz, ua, fa, px, py, pz);
        // a slack arm's elbow rests on the floor rather than through it
        float ex = k[0], ey = Math.max(k[1], 0.3f), ez = k[2];
        float w = a == 0 ? 0.13f : a == 1 ? 0.12f : 0.1f;
        m.paint(BRASS_DARK).bone(TISSUE, sx, sy, sz, ex, ey, ez, w * 0.6f, w * 0.6f, w * 0.3f);
        // an oak sleeve on the upper bone
        float mx = sx + (ex - sx) * 0.45f, my = sy + (ey - sy) * 0.45f, mz = sz + (ez - sz) * 0.45f;
        m.paint(OAK).bone(TISSUE, sx + (ex - sx) * 0.12f, sy + (ey - sy) * 0.12f, sz + (ez - sz) * 0.12f, mx, my, mz, w * 1.2f, w * 1.2f, 0);
        m.paint(BLUE).bandZ(0.6f, 0.12f);
        m.paint(BRASS).box(TISSUE, ex, ey, ez, w * 1.1f, w * 1.1f, w * 1.1f, a, 0.4f, 0);
        m.paint(OAK_DARK).bone(TISSUE, ex, ey, ez, hx, hy, hz, w * 0.75f, w * 0.75f, w * 0.2f);
        m.paint(BRASS).bandZ(0.7f, 0.1f);
        float dx = hx - ex, dy = hy - ey, dz = hz - ez, dl = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dl < 1e-5f) return;
        dx /= dl;
        dy /= dl;
        dz /= dl;
        // across the tongs (level where it can)
        float cx = dz, cz = -dx, cl = (float) Math.sqrt(cx * cx + cz * cz);
        if (cl < 1e-3f) {
            cx = 1;
            cz = 0;
            cl = 1;
        }
        cx /= cl;
        cz /= cl;
        float pl = 0.22f;
        float px2 = hx + dx * pl, py2 = hy + dy * pl, pz2 = hz + dz * pl;
        m.paint(BRASS).bone(TISSUE, hx, hy, hz, px2, py2, pz2, 0.16f, 0.08f, 0.03f);
        float opn = 0.12f + 0.3f * (1 - grip);
        for (int f = -1; f <= 1; f += 2) {
            float bx = px2 + cx * f * 0.12f, by = py2, bz = pz2 + cz * f * 0.12f;
            float tx = bx + dx * 0.4f + cx * f * opn, ty = by + dy * 0.4f, tz = bz + dz * 0.4f + cz * f * opn;
            float qx = tx + dx * 0.22f - cx * f * opn * 0.7f, qy = ty + dy * 0.22f, qz = tz + dz * 0.22f - cz * f * opn * 0.7f;
            m.paint(BRASS_DARK).bone(TISSUE, bx, by, bz, tx, ty, tz, 0.04f, 0.1f, 0.02f);
            m.paint(OAK_DARK).bone(TISSUE, tx, ty, tz, qx, qy, qz, 0.035f, 0.09f, 0.02f);
        }
        if (holding == 2) {
            // a book held in the tongs, square to them
            float bx = px2 + dx * 0.4f, by = py2 + dy * 0.4f, bz = pz2 + dz * 0.4f;
            m.paint(BOOK_RED);
            orient(m, TISSUE, bx, by, bz, cx, 0, cz, dx, dy, dz, 0.09f, 0.32f, 0.24f);
            m.paint(VELLUM).face(TISSUE, 4, -0.7f, -0.85f, 0.7f, 0.85f, 0.004f);
            m.paint(BRASS).face(TISSUE, 2, -0.6f, -0.2f, 0.6f, 0.2f, 0.004f);
        }
    }

    // ---- ring three: the Scrivener -----------------------------------------------------------------------------------

    /** Where its inkwell stands (its foot; {@link #inkwell} builds it there), the well's mouth, and the line it writes. */
    public static final float INKWELL_X = -5.5f, INKWELL_Z = -0.8f, INKWELL_MOUTH = 2.35f;
    public static final float STROKE_X0 = -4.0f, STROKE_X1 = 4.5f, STROKE_Z = 3.4f;
    /** Where its sleeve hangs from (up in the ink over the arena). */
    public static final float SLEEVE_X = 2.5f, SLEEVE_Y = 13.5f, SLEEVE_Z = -6.5f;
    /** Its colour: the hand is vellum, its creases ruled in ink, its nails inked. */
    public static final int HAND = 0xEFE6D2, HAND_SHADE = 0xD2C6AC, FONT = 0xFFF3D6;

    // the writing grip, in the hand's frame (wrist at the origin, fingers +z, back of the hand +y, thumb -x)
    private static final float PINCH_X = -0.95f, PINCH_Y = -0.85f, PINCH_Z = 2.5f;
    // up out of the web between thumb and index, clear of the palm on the thumb side (as a pen lies)
    private static final float QDX = -0.25f, QDY = 0.55f, QDZ = -0.8f;
    /** How far the nib reaches below the pinch, and the quill's length above it. */
    static final float NIB_BELOW = 1.9f, QUILL_ABOVE = 3.6f;
    /** The hand is built at 1 and grown about its wrist by this: about 7 blocks from cuff to fingertip. */
    public static final float HAND_SCALE = 1.5f;
    /** The fingers: knuckle x, segment lengths. Index, middle, ring, little. */
    private static final float[] KNUCKLE_X = {-0.78f, -0.26f, 0.26f, 0.76f};
    private static final float[][] FINGER = {{0.9f, 0.68f, 0.52f}, {0.98f, 0.74f, 0.55f}, {0.9f, 0.66f, 0.5f}, {0.7f, 0.52f, 0.42f}};

    /**
     * The Scrivener. A giant hand of vellum, its creases ruled in ink, its nails inked, the Blight's lattice in its veins
     * and a wax seal on its palm (the mark that blazes when it chokes), holding a quill as you hold a pen: index and
     * middle solved onto the quill by FABRIK, the thumb a two-bone limb onto it, the ring and little fingers curled. Its
     * wrist runs into a cuff of ink-stained vellum with a ragged edge and drips that swing with lag; the sleeve runs up to
     * {@link #SLEEVE_X}/{@link #SLEEVE_Y}/{@link #SLEEVE_Z}, a two-bone arm, breaking up into blocks of ink as it climbs.
     *
     * <p>The pose is driven by the nib: the hand is placed so its nib is where the move puts it. At rest the nib hovers
     * poised over the page. {@code write} (0..1): it sets down (to 0.12) and writes along the line from
     * {@link #STROKE_X0} to {@link #STROKE_X1} at {@link #STROKE_Z}, looping as it goes. {@code dip} (0..1) takes the nib
     * to the inkwell and down into it (deepest from 0.45 to 0.75) and out again wet. {@code erase} (0..1): it lays its
     * hand flat, the quill tucked up, and wipes its palm across the floor (platforms erased). {@code choke} (0..1): Font
     * in its well: it recoils, drops the quill, and slumps palm up by the well, fingers twitching, its seal open.
     * {@code write}, {@code dip} and {@code erase} run on past 1 to 2 to ease the hand back to its poise after the move
     * (the game's renderer does; at 2 the pose is the rest pose again).
     */
    public static void scrivener(CellMesh m, float t, float write, float dip, float erase, float choke, int seed) {
        float wr = write, dp = dip, er = ease(span(erase, 0, 0.25f)) * (1 - ease(span(erase, 1, 2))), ck = ease(span(choke, 0, 0.5f));
        // ---- the nib's target and the hand's turn, pose by pose
        float drift = 0.12f * sin(t * 0.04f + seed);
        float nx = 0.8f + 0.3f * sin(t * 0.017f + seed), ny = 2.7f + drift, nz = 2.2f;
        // as a hand writes: rolled onto its little finger's side, thumb up, the quill laid back over the web
        float yaw = -0.3f + 0.08f * sin(t * 0.02f + seed), pitch = 0.2f, roll = -0.75f;
        if (wr > 0) {
            float down = ease(span(wr, 0, 0.12f)) * (1 - ease(span(wr, 0.93f, 1)));
            float u = span(wr, 0.1f, 0.95f);
            float wx = lerp(STROKE_X0, STROKE_X1, u) + 0.35f * sin(u * TAU * 5);
            float wz = STROKE_Z + 0.45f * cos(u * TAU * 5) * 0.6f;
            float wy = 0.14f + 0.18f * Math.max(0, sin(u * TAU * 5 + 1));
            float k = ease(span(wr, 0, 0.1f)) * (1 - ease(span(wr, 1, 2)));
            nx = lerp(nx, wx, k);
            nz = lerp(nz, wz, k);
            ny = lerp(ny, wy, down);
            yaw = lerp(yaw, -0.45f + 0.2f * sin(u * TAU * 5), k);
            pitch = lerp(pitch, 0.65f, down);
        }
        if (dp > 0) {
            float go = ease(span(dp, 0, 0.35f)) * (1 - ease(span(dp, 0.9f, 1)) * 0.6f) * (1 - ease(span(dp, 1, 2)));
            float deep = ease(span(dp, 0.3f, 0.45f)) * (1 - ease(span(dp, 0.75f, 0.9f)));
            nx = lerp(nx, INKWELL_X, go);
            nz = lerp(nz, INKWELL_Z, go);
            ny = lerp(ny, lerp(INKWELL_MOUTH + 1.2f, INKWELL_MOUTH - 0.9f, deep), go);
            yaw = lerp(yaw, 0.35f, go);
            pitch = lerp(pitch, 0.85f, go);
        }
        // the hand's frame from the nib: the nib, in the hand's frame
        float ql = (float) Math.sqrt(QDX * QDX + QDY * QDY + QDZ * QDZ);
        float qx = QDX / ql, qy = QDY / ql, qz = QDZ / ql;
        // the tucked grip (wiping, choking): the quill up between thumb and index, nib not far under
        float tpx = -0.95f, tpy = 0.25f, tpz = 1.5f, tqx = -0.15f, tqy = 0.85f, tqz = -0.5f;
        float tql = (float) Math.sqrt(tqx * tqx + tqy * tqy + tqz * tqz);
        tqx /= tql;
        tqy /= tql;
        tqz /= tql;
        float g = er;
        float gpx = lerp(PINCH_X, tpx, g), gpy = lerp(PINCH_Y, tpy, g), gpz = lerp(PINCH_Z, tpz, g);
        float gqx = lerp(qx, tqx, g), gqy = lerp(qy, tqy, g), gqz = lerp(qz, tqz, g), gl = (float) Math.sqrt(gqx * gqx + gqy * gqy + gqz * gqz);
        gqx /= gl;
        gqy /= gl;
        gqz /= gl;
        float below = lerp(NIB_BELOW, 0.8f, g);
        float nlx = gpx - gqx * below, nly = gpy - gqy * below, nlz = gpz - gqz * below;
        float[] o = m.tmp;
        m.frame(0, 0, 0, yaw, pitch, roll);
        m.at(nlx * HAND_SCALE, nly * HAND_SCALE, nlz * HAND_SCALE, o, 0);
        float wx = nx - o[0], wy = ny - o[1], wz = nz - o[2];
        // wiping: the hand flat, sweeping across; choking: slumped palm up by the well
        if (er > 0) {
            float u = span(erase, 0.2f, 1);
            float ex = lerp(3.5f, -3.0f, ease(u)), ez = STROKE_Z - 1.4f + 0.3f * sin(u * TAU * 2);
            wx = lerp(wx, ex, er);
            wy = lerp(wy, 1.0f, er);
            wz = lerp(wz, ez, er);
            yaw = lerp(yaw, -0.2f + 0.25f * sin(u * TAU * 2), er);
            pitch = lerp(pitch, 0.04f, er);
            roll = lerp(roll, 0.08f, er);
        }
        if (ck > 0) {
            float rec = choke < 0.5f ? sin(PI * span(choke, 0, 0.5f)) : 0;
            float cx = INKWELL_X + 3.6f, cz = INKWELL_Z + 2.0f;
            wx = lerp(wx, cx, ck);
            wy = lerp(wy, 1.5f, ck) + 2.5f * rec;
            wz = lerp(wz, cz, ck);
            yaw = lerp(yaw, 0.9f, ck);
            pitch = lerp(pitch, 0.0f, ck);
            roll = lerp(roll, PI * 0.92f, ck);
        }
        m.frame(wx, wy, wz, yaw, pitch, roll);
        int[] mark = MARK;
        for (int l = 0; l < CellMesh.LAYERS; l++) mark[l] = m.vertices(l);
        int lattice = mix(BLUE, BLUE_TIP, clamp01(0.3f + 0.4f * ck + 0.2f * (wr > 0 && wr <= 1 ? 1 : 0)));

        // ---- the palm and back of the hand
        m.paint(HAND).box(TISSUE, 0, 0, 1.05f, 1.12f, 0.42f, 1.05f);
        m.paint(INK);
        m.face(TISSUE, 2, -0.85f, 0.2f, 0.85f, 0.26f, 0.004f);
        m.face(TISSUE, 2, -0.85f, -0.35f, 0.85f, -0.29f, 0.004f);
        m.paint(lattice);
        // veins of the Blight up the back of the hand, toward each knuckle
        for (int f = 0; f < 4; f++) {
            float u = KNUCKLE_X[f] / 1.12f;
            m.inlay(2, u * 0.8f - 0.04f, -0.9f + 0.3f * (f & 1), u * 0.8f + 0.04f, 0.95f);
        }
        m.inlay(2, -0.75f, -0.75f, 0.75f, -0.69f);
        // the palm's seal: wax, its mark lit; it blazes when it chokes
        int seal = mix(lattice, FONT, ck);
        m.paint(WAX).box(TISSUE, 0.05f, -0.45f, 1.1f, 0.42f, 0.04f, 0.42f, PI / 4, 0, 0);
        m.paint(seal).box(GLOW, 0.05f, -0.5f, 1.1f, 0.24f + 0.08f * ck, 0.02f, 0.06f, PI / 4, 0, 0);
        m.box(GLOW, 0.05f, -0.5f, 1.1f, 0.06f, 0.02f, 0.24f + 0.08f * ck, PI / 4, 0, 0);
        // the knuckle ridge and the heel of the hand
        m.paint(HAND_SHADE).box(TISSUE, 0, 0.05f, 2.02f, 1.08f, 0.36f, 0.14f);
        m.paint(HAND_SHADE).box(TISSUE, 0, -0.1f, 0.12f, 1.0f, 0.38f, 0.16f);
        // the thumb's mound
        m.paint(HAND).box(TISSUE, -0.92f, -0.18f, 0.7f, 0.35f, 0.3f, 0.5f, 0.35f, 0, 0.2f);

        // ---- the fingers: index and middle onto the quill, ring and little curled; flat wiping; splayed choking
        float[] p = m.joints, len = m.lens;
        float twitch = ck * 0.25f;
        for (int f = 0; f < 4; f++) {
            float kx = KNUCKLE_X[f], ky = 0.0f, kz = 2.05f;
            float[] seg = FINGER[f];
            float reachL = seg[0] + seg[1] + seg[2];
            // writing targets
            float tx, ty, tz;
            if (f == 0) {
                tx = gpx + 0.05f;
                ty = gpy + 0.38f;
                tz = gpz + 0.05f;
            } else if (f == 1) {
                tx = gpx + 0.42f;
                ty = gpy - 0.12f;
                tz = gpz + 0.1f;
            } else {
                tx = kx * 0.8f;
                ty = -0.85f;
                tz = 1.75f + 0.05f * f;
            }
            // flat, wiping: straight out along the floor
            float fx = kx * 1.1f, fy = -0.18f + 0.04f * sin(t * 0.1f + f), fz = kz + reachL * 0.96f;
            tx = lerp(tx, fx, er);
            ty = lerp(ty, fy, er);
            tz = lerp(tz, fz, er);
            // choking: splayed wide, curling and twitching
            float tw = sin(t * 0.7f + f * 1.9f) * twitch;
            float sx = kx * 2.1f + (f - 1.5f) * 0.3f, sy = 0.35f + 0.5f * tw, sz = kz + reachL * 0.8f;
            tx = lerp(tx, sx, ck);
            ty = lerp(ty, sy, ck);
            tz = lerp(tz, sz, ck);
            // a little life in them always
            ty += 0.04f * sin(t * 0.09f + f * 1.1f + seed);
            // laid out in its rest curl, then solved
            p[0] = kx;
            p[1] = ky;
            p[2] = kz;
            float ang = 0;
            float ax = 0, az = 1;
            for (int j = 1; j < 4; j++) {
                ang += 0.45f;
                p[j * 3] = p[j * 3 - 3] + (tx - kx) * 0.05f;
                p[j * 3 + 1] = p[j * 3 - 2] - sin(ang) * seg[j - 1];
                p[j * 3 + 2] = p[j * 3 - 1] + cos(ang) * seg[j - 1];
                len[j - 1] = seg[j - 1];
            }
            CellIK.fabrik(p, 4, len, tx, ty, tz, 14);
            for (int j = 0; j < 3; j++) {
                float w = (f == 3 ? 0.18f : 0.22f) - 0.02f * j;
                m.paint(j == 0 ? HAND : j == 1 ? HAND : HAND_SHADE).bone(TISSUE, p[j * 3], p[j * 3 + 1], p[j * 3 + 2], p[j * 3 + 3], p[j * 3 + 4], p[j * 3 + 5],
                        w, w * 0.9f, 0.05f);
                if (j == 1) m.paint(INK).bandZ(-0.85f, 0.06f);
                if (j == 2) {
                    // its nail, inked, and the ink stain up its tip
                    m.paint(INK).face(TISSUE, 2, -0.75f, 0.25f, 0.75f, 1, 0.006f);
                    m.paint(mix(INK, HAND_SHADE, 0.35f)).face(TISSUE, 4, -1, -1, 1, 1, 0.004f);
                }
                if (f == 2 && j == 0) {
                    // a signet ring of wax on the ring finger
                    m.paint(WAX).bandZ(0.3f, 0.12f);
                    m.paint(lattice).inlay(2, -0.3f, 0.1f, 0.3f, 0.3f);
                }
            }
            m.paint(HAND_SHADE).box(TISSUE, kx, ky + 0.02f, kz, 0.24f, 0.24f, 0.2f);
        }
        // the thumb: two bones onto the quill, its knuckle out toward -x
        {
            float bx = -1.0f, by = -0.15f, bz = 0.75f;
            float tx = lerp(gpx - 0.2f, tpx - 0.1f, er), ty = lerp(gpy - 0.05f, tpy - 0.25f, er), tz = lerp(gpz - 0.25f, tpz + 0.1f, er);
            float tw = sin(t * 0.6f) * twitch;
            tx = lerp(tx, -2.2f, ck);
            ty = lerp(ty, 0.2f + 0.3f * tw, ck);
            tz = lerp(tz, 1.5f, ck);
            CellIK.knee(o, 0, bx, by, bz, tx, ty, tz, 0.95f, 0.85f, -1, 0.3f, -0.2f);
            m.paint(HAND).bone(TISSUE, bx, by, bz, o[0], o[1], o[2], 0.26f, 0.24f, 0.06f);
            m.paint(INK).bandZ(0.8f, 0.06f);
            m.paint(HAND_SHADE).bone(TISSUE, o[0], o[1], o[2], tx, ty, tz, 0.23f, 0.21f, 0.05f);
            m.paint(INK).face(TISSUE, 2, -0.75f, 0.3f, 0.75f, 1, 0.006f);
        }
        // ---- the cuff: ink-stained vellum round the wrist, a ragged edge, a wax seal on it
        m.paint(VELLUM_SHADE).box(TISSUE, 0, 0.02f, -0.75f, 1.02f, 0.62f, 0.8f);
        m.paint(mix(INK, VELLUM_SHADE, 0.3f));
        m.face(TISSUE, 2, -1, -1, 1, -0.55f, 0.004f);
        m.face(TISSUE, 0, -1, -1, -0.5f, 1, 0.004f);
        m.face(TISSUE, 1, -1, -1, -0.5f, 1, 0.004f);
        for (int k = 0; k < 10; k++) {
            float a = k * TAU / 10;
            float h = 0.12f + 0.16f * hash(k, seed + 9);
            m.paint(k % 3 == 0 ? INK : VELLUM_SHADE).box(TISSUE, cos(a) * 1.0f, sin(a) * 0.62f + 0.02f, 0.05f + h * 0.5f, 0.14f, 0.14f, h * 0.5f, 0, 0, a);
        }
        m.paint(WAX).box(TISSUE, 0.35f, 0.66f, -0.8f, 0.24f, 0.05f, 0.24f);
        m.paint(lattice).inlay(2, -0.5f, -0.1f, 0.5f, 0.1f);
        m.inlay(2, -0.1f, -0.5f, 0.1f, 0.5f);
        // where the sleeve leaves the cuff, and drip points under it, in the world
        float[] wr2 = SCRATCH3, dps = SCRATCH;
        m.at(0, 0.05f, -1.5f, wr2, 0);
        m.at(-0.7f, -0.6f, -1.2f, dps, 0);
        m.at(0.2f, -0.62f, -0.5f, dps, 3);
        m.at(0.8f, -0.58f, -1.3f, dps, 6);
        // the quill's ends, from the grip, in the world (dropped, choking: lying by the hand)
        float[] qn = SCRATCH4, qt = SCRATCH5;
        m.at(nlx, nly, nlz, qn, 0);
        m.at(gpx + gqx * QUILL_ABOVE, gpy + gqy * QUILL_ABOVE, gpz + gqz * QUILL_ABOVE, qt, 0);
        m.identity();
        // the hand built at its own size, grown about its wrist; the points read off it with it
        scaleSince(m, mark, wx, wy, wz, HAND_SCALE);
        for (int i = 0; i < 3; i++) {
            float c = i == 0 ? wx : i == 1 ? wy : wz;
            wr2[i] = c + (wr2[i] - c) * HAND_SCALE;
            qn[i] = c + (qn[i] - c) * HAND_SCALE;
            qt[i] = c + (qt[i] - c) * HAND_SCALE;
            for (int k = 0; k < 3; k++) dps[k * 3 + i] = c + (dps[k * 3 + i] - c) * HAND_SCALE;
        }
        float drop = ease(span(choke, 0.3f, 0.7f));
        if (drop > 0) {
            float lx0 = INKWELL_X + 2.6f, lz0 = INKWELL_Z + 5.4f;
            float lnx = lx0 + 1.6f, lnz = lz0 + 0.6f, ltx = lx0 - 5.6f, ltz = lz0 + 2.0f;
            qn[0] = lerp(qn[0], lnx, drop);
            qn[1] = lerp(qn[1], 0.3f, drop);
            qn[2] = lerp(qn[2], lnz, drop);
            qt[0] = lerp(qt[0], ltx, drop);
            qt[1] = lerp(qt[1], 0.5f, drop);
            qt[2] = lerp(qt[2], ltz, drop);
        }
        // a quill turned over as the hand flips (or let fall) lies on the floor, not through it
        qn[1] = Math.max(qn[1], 0.25f);
        qt[1] = Math.max(qt[1], 0.3f);
        float wet = dp > 0.45f && dp <= 1 ? 1 - span(dp, 0.95f, 1) : wr > 0 && wr <= 1 ? 0.6f : 0.25f;
        quill(m, t, qn[0], qn[1], qn[2], qt[0], qt[1], qt[2], HAND_SCALE, wet, ck, lattice, seed);
        // drips under the cuff, swinging with lag
        for (int k = 0; k < 3; k++) {
            float x = dps[k * 3], y = dps[k * 3 + 1], z = dps[k * 3 + 2];
            float ang = 0;
            for (int j = 0; j < 3; j++) {
                ang += 0.25f * sin(t * 0.09f - j * 0.8f + k * 2.1f + seed);
                float l = (0.22f - 0.04f * j) * HAND_SCALE, dw = (0.07f - 0.015f * j) * HAND_SCALE;
                // a drip that reaches the floor pools there instead of going through it
                float x2 = x + sin(ang) * l, y2 = Math.max(dw + 0.02f, y - cos(ang) * l);
                if (y <= dw + 0.03f) break;
                m.paint(INK).bone(TISSUE, x, y, z, x2, y2, z, dw, dw, 0.02f);
                x = x2;
                y = y2;
            }
        }
        // the sleeve: a two-bone arm up into the ink, breaking into blocks as it climbs
        float ax = SLEEVE_X, ay = SLEEVE_Y, az = SLEEVE_Z;
        float dd = (float) Math.sqrt((ax - wr2[0]) * (ax - wr2[0]) + (ay - wr2[1]) * (ay - wr2[1]) + (az - wr2[2]) * (az - wr2[2]));
        float bone = Math.max(5.2f, dd * 0.56f);
        CellIK.knee(o, 0, wr2[0], wr2[1], wr2[2], ax, ay, az, bone, bone, 1, 0.3f, 0.4f);
        float ex = o[0], ey = o[1], ez = o[2];
        // forearm: inked vellum, solid near the cuff, in segments that sway a little out of line
        int segs = 4;
        for (int j = 0; j < segs; j++) {
            float u0 = j * 0.5f / segs, u1 = (j + 1) * 0.5f / segs;
            float wob = 0.06f * sin(t * 0.05f - j * 0.7f + seed);
            float w = (0.9f - 0.12f * j) * HAND_SCALE * 0.62f;
            m.paint(j % 2 == 0 ? mix(INK, VELLUM_SHADE, 0.25f) : INK).bone(TISSUE, lerp(wr2[0], ex, u0) + wob, lerp(wr2[1], ey, u0), lerp(wr2[2], ez, u0),
                    lerp(wr2[0], ex, u1) + wob, lerp(wr2[1], ey, u1), lerp(wr2[2], ez, u1), w, w * 0.8f, 0.04f);
            if (j == 1) m.paint(lattice).bandZ(0, 0.05f);
        }
        // then blocks of ink pulling apart and fading as they go up, from the forearm's last third to the anchor
        int up = 8;
        for (int j = 0; j < up; j++) {
            float u = (j + 0.5f) / up;
            float gap = 0.5f + 0.5f * u;
            float w = (0.62f - 0.45f * u) * HAND_SCALE * 0.62f * (0.85f + 0.15f * sin(t * 0.08f - j + seed));
            // along the forearm's last third, then the upper arm
            float sx0, sy0, sz0, sx1, sy1, sz1, v;
            if (u < 0.3f) {
                v = 0.5f + u / 0.3f * 0.5f;
                sx0 = wr2[0];
                sy0 = wr2[1];
                sz0 = wr2[2];
                sx1 = ex;
                sy1 = ey;
                sz1 = ez;
            } else {
                v = (u - 0.3f) / 0.7f;
                sx0 = ex;
                sy0 = ey;
                sz0 = ez;
                sx1 = ax;
                sy1 = ay;
                sz1 = az;
            }
            float cx = lerp(sx0, sx1, v) + 0.25f * u * sin(t * 0.04f + j * 1.7f), cy = lerp(sy0, sy1, v), cz = lerp(sz0, sz1, v) + 0.2f * u * cos(t * 0.05f + j);
            float l = bone / up * 0.6f / gap;
            float sl = (float) Math.sqrt((sx1 - sx0) * (sx1 - sx0) + (sy1 - sy0) * (sy1 - sy0) + (sz1 - sz0) * (sz1 - sz0)) + 1e-4f;
            float vx = (sx1 - sx0) / sl, vy = (sy1 - sy0) / sl, vz = (sz1 - sz0) / sl;
            m.paint(INK, 0.95f - 0.75f * u).bone(MEMBRANE, cx - vx * l, cy - vy * l, cz - vz * l, cx + vx * l, cy + vy * l, cz + vz * l, w, w, 0);
            // a fleck or two shed off it
            float fl = 0.12f * (1 - u);
            m.paint(INK, 0.8f - 0.6f * u).box(MEMBRANE, cx + (1.2f + u) * sin(j * 2.4f + t * 0.03f), cy + 0.3f, cz + (1.0f + u) * cos(j * 2.4f), fl + 0.08f, fl + 0.08f,
                    fl + 0.08f, j, 0.5f, 0);
        }
    }

    /** Grows everything built since {@code mark} (vertex counts per layer) about (cx, cy, cz) by {@code k}. */
    static void scaleSince(CellMesh m, int[] mark, float cx, float cy, float cz, float k) {
        for (int l = 0; l < CellMesh.LAYERS; l++) {
            float[] d = m.data(l);
            for (int v = mark[l]; v < m.vertices(l); v++) {
                int o = v * CellMesh.STRIDE;
                d[o] = cx + (d[o] - cx) * k;
                d[o + 1] = cy + (d[o + 1] - cy) * k;
                d[o + 2] = cz + (d[o + 2] - cz) * k;
            }
        }
    }

    /**
     * A quill from its nib (nx, ny, nz) to its top (tx, ty, tz), in the mesh's frame: a steel nib split and lit, a
     * shaft of pale horn, and its vane: rows of barbs both sides of its upper two thirds, raked back, dark tipped, a
     * ripple running up them. {@code wet} hangs a drop of ink at the nib; {@code font} (0..1) lights it with Font
     * instead (it chokes on it).
     */
    public static void quill(CellMesh m, float t, float nx, float ny, float nz, float tx, float ty, float tz, float k, float wet, float font, int lattice, int seed) {
        float dx = tx - nx, dy = ty - ny, dz = tz - nz, l = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (l < 1e-3f) return;
        dx /= l;
        dy /= l;
        dz /= l;
        // across the vane: square to the quill, as level as it can lie
        float cx = dz, cy = 0, cz = -dx, cl = (float) Math.sqrt(cx * cx + cz * cz);
        if (cl < 1e-3f) {
            cx = 1;
            cz = 0;
            cl = 1;
        }
        cx /= cl;
        cz /= cl;
        // its face, square to both
        float fx = dy * cz - dz * cy, fy = dz * cx - dx * cz, fz = dx * cy - dy * cx;
        float nibL = 0.95f * k;
        float bx = nx + dx * nibL, by = ny + dy * nibL, bz = nz + dz * nibL;
        m.paint(NIB_STEEL).bone(TISSUE, bx, by, bz, nx + dx * 0.35f * k, ny + dy * 0.35f * k, nz + dz * 0.35f * k, 0.17f * k, 0.08f * k, 0.02f, fx, fy, fz);
        m.paint(NIB_DARK).inlay(2, -0.06f, -1, 0.06f, 0.8f);
        m.paint(NIB_STEEL).bone(TISSUE, nx + dx * 0.4f * k, ny + dy * 0.4f * k, nz + dz * 0.4f * k, nx, ny, nz, 0.08f * k, 0.05f * k, 0.01f, fx, fy, fz);
        m.paint(mix(lattice, FONT, font)).box(GLOW, nx + dx * 0.6f * k, ny + dy * 0.6f * k, nz + dz * 0.6f * k, 0.06f * k, 0.06f * k, 0.06f * k);
        if (font > 0.05f) {
            float g = (0.12f + 0.1f * font) * k;
            m.paint(FONT).box(GLOW, nx, ny, nz, g, g, g, t * 0.1f, 0.4f, 0.2f);
        } else if (wet > 0.05f) {
            float dr = (0.07f + 0.05f * wet) * k;
            m.paint(INK).box(TISSUE, nx, ny - dr * 0.8f, nz, dr, dr * 1.3f, dr);
        }
        // the shaft
        m.paint(NIB_DARK).bone(TISSUE, bx, by, bz, bx + dx * 0.3f * k, by + dy * 0.3f * k, bz + dz * 0.3f * k, 0.15f * k, 0.15f * k, 0.02f);
        m.paint(QUILL_SHAFT).bone(TISSUE, bx + dx * 0.3f * k, by + dy * 0.3f * k, bz + dz * 0.3f * k, tx, ty, tz, 0.11f * k, 0.11f * k, 0.03f);
        // the vane
        int barbs = 18;
        float from = nibL + 0.22f * (l - nibL), to = l - 0.15f * k;
        for (int b = 0; b < barbs; b++) {
            float u = b / (float) (barbs - 1);
            float a = from + (to - from) * u;
            float px = nx + dx * a, py = ny + dy * a, pz = nz + dz * a;
            float env = sin(PI * (0.15f + 0.85f * u)) * (u < 0.15f ? 0.6f + u * 2.6f : 1);
            for (int s = -1; s <= 1; s += 2) {
                float len = (0.45f + 0.55f * env) * (s < 0 ? 1.0f : 0.75f) * k;
                float rip = 0.12f * sin(t * 0.12f - b * 0.55f + s + seed);
                // out across, raked back toward the top, lifted off its face by the ripple
                float ox = cx * s + dx * 0.55f + fx * rip, oy = cy * s + dy * 0.55f + fy * rip, oz = cz * s + dz * 0.55f + fz * rip;
                float ol = (float) Math.sqrt(ox * ox + oy * oy + oz * oz);
                ox /= ol;
                oy /= ol;
                oz /= ol;
                // a barb that would reach under the floor (the quill dropped) bends along it instead
                float ex = px + ox * len, ey = Math.max(0.12f * k, py + oy * len), ez = pz + oz * len;
                if (ey > py + oy * len) oy = Math.max(oy, 0);
                // broad barbs that overlap into a vane, inked only at the very edge
                float bw = (to - from) / barbs * 0.62f;
                m.paint(b % 2 == 0 ? QUILL_SHAFT : VELLUM).bone(TISSUE, px, py, pz, ex, ey, ez, bw, 0.04f * k, 0.0f, fx, fy, fz);
                m.paint(b % 4 == 0 ? INK : VELLUM_SHADE).bone(TISSUE, ex, ey, ez, ex + ox * 0.14f * k, ey + oy * 0.14f * k, ez + oz * 0.14f * k, bw * 0.8f, 0.035f * k, 0, fx, fy, fz);
            }
        }
    }

    /**
     * The Scrivener's inkwell: a squat pot of dark glass banded in brass, a vellum label, its ink a glossy black with
     * lattice ripples. {@code choke} (0..1): Font poured in: the surface turns white-gold and swells, bubbles rise and
     * burst over the rim, streams run down its sides and its glass cracks lit. Its foot at the origin; the mouth at
     * {@link #INKWELL_MOUTH}.
     */
    public static void inkwell(CellMesh m, float t, float choke, int seed) {
        float ck = ease(choke);
        int glass = 0x23262E, glassEdge = 0x343844;
        m.paint(glass).box(TISSUE, 0, 0.8f, 0, 1.45f, 0.8f, 1.45f);
        m.paint(glassEdge).face(TISSUE, 2, -1, -1, 1, 1, 0.004f);
        m.paint(BRASS).box(TISSUE, 0, 0.12f, 0, 1.5f, 0.12f, 1.5f);
        m.paint(BRASS).box(TISSUE, 0, 1.55f, 0, 1.48f, 0.06f, 1.48f);
        m.paint(glass).box(TISSUE, 0, 1.8f, 0, 1.05f, 0.25f, 1.05f, PI / 4, 0, 0);
        m.paint(glass).box(TISSUE, 0, 2.15f, 0, 0.72f, 0.2f, 0.72f);
        m.paint(BRASS).box(TISSUE, 0, 2.38f, 0, 0.82f, 0.06f, 0.82f);
        // the label
        m.paint(VELLUM).box(TISSUE, 0, 0.85f, 1.46f, 0.8f, 0.45f, 0.01f);
        m.paint(INK).face(TISSUE, 4, -0.8f, 0.3f, 0.8f, 0.4f, 0.003f);
        m.face(TISSUE, 4, -0.8f, -0.1f, 0.5f, 0.0f, 0.003f);
        m.paint(WAX).box(TISSUE, 0.45f, 0.65f, 1.48f, 0.18f, 0.18f, 0.02f);
        // its ink: glossy black, lattice rings rippling out
        int lattice = mix(BLUE, BLUE_TIP, 0.4f);
        float sy = INKWELL_MOUTH - 0.03f + 0.12f * ck;
        m.paint(mix(INK, FONT, ck)).box(ck > 0.3f ? GLOW : TISSUE, 0, sy, 0, 0.66f, 0.03f, 0.66f);
        for (int r = 0; r < 2; r++) {
            float w = (0.2f + 0.4f * ((t * 0.01f + r * 0.5f) % 1));
            m.paint(mix(lattice, FONT, ck)).box(GLOW, 0, sy + 0.035f, 0, w, 0.005f, w);
            m.paint(mix(INK, FONT, ck)).box(ck > 0.3f ? GLOW : TISSUE, 0, sy + 0.04f, 0, w - 0.04f, 0.005f, w - 0.04f);
        }
        if (ck < 0.02f) return;
        // Font: bubbles up over the rim, streams down its sides, its glass cracked and lit
        for (int k = 0; k < 7; k++) {
            float ph = (t * 0.03f + hash(k, seed)) % 1;
            float bsz = (0.08f + 0.12f * hash(k + 7, seed)) * ck * (1 - ph * 0.6f);
            m.paint(FONT).box(GLOW, (hash(k + 3, seed) - 0.5f) * 1.2f, sy + 0.1f + ph * 1.4f * ck, (hash(k + 5, seed) - 0.5f) * 1.2f, bsz, bsz, bsz, k, 0.4f, 0);
        }
        for (int k = 0; k < 4; k++) {
            float a = k * PI / 2 + 0.4f;
            float run = 1.5f * ck;
            m.paint(FONT).box(GLOW, cos(a) * 0.76f, INKWELL_MOUTH - run * 0.5f, sin(a) * 0.76f, 0.07f, run * 0.5f, 0.07f);
        }
        m.paint(mix(FONT, BLUE_TIP, 0.3f));
        m.box(GLOW, 1.46f, 0.9f, 0.2f, 0.01f, 0.5f * ck, 0.04f, 0, 0, 0.5f);
        m.box(GLOW, -0.3f, 1.0f, -1.46f, 0.6f * ck, 0.04f, 0.01f, 0, 0, 0.4f);
    }

    /**
     * A line of ink the Scrivener has written on the floor, from (x0, z0) to (x1, z1), drawn as far as {@code drawn}
     * (0..1): blots of ink on the floor; {@code wall} (0..1) raises it into a wall of ink slabs with a ragged top, a lit
     * burn smouldering along its foot. Everything sits {@link #ON_FLOOR} clear of the floor (the renderer draws both
     * faces, so a bottom face on the floor's own top flickers against it); the blots and slabs overlapping each other
     * are kept out of one plane by {@link CellMesh}'s own steps.
     */
    public static void inkLine(CellMesh m, float t, float x0, float z0, float x1, float z1, float drawn, float wall, int seed) {
        float dx = x1 - x0, dz = z1 - z0, l = (float) Math.sqrt(dx * dx + dz * dz);
        if (l < 1e-3f) return;
        int n = Math.max(1, Math.round(l / 0.5f));
        float yaw = (float) Math.atan2(dx, dz);
        float w = ease(wall);
        for (int i = 0; i < n; i++) {
            float u = (i + 0.5f) / n;
            if (u > drawn) break;
            float x = x0 + dx * u + 0.12f * (hash(i, seed) - 0.5f), z = z0 + dz * u + 0.12f * (hash(i + 50, seed) - 0.5f);
            float r = 0.3f + 0.12f * hash(i + 7, seed);
            m.paint(INK).box(TISSUE, x, ON_FLOOR + 0.02f, z, r, 0.02f, 0.28f, yaw + 0.3f * hash(i + 9, seed), 0, 0);
            if (w > 0.01f) {
                float h = w * (1.8f + 0.7f * hash(i + 13, seed)) + 0.1f * sin(t * 0.08f + i);
                m.paint(i % 2 == 0 ? INK : CHITIN).box(TISSUE, x, ON_FLOOR + h * 0.5f, z, 0.24f, h * 0.5f, 0.28f, yaw, 0, 0.04f * (hash(i + 17, seed) - 0.5f));
                m.paint(mix(BLUE, BLUE_TIP, 0.5f + 0.5f * sin(t * 0.2f + i))).box(GLOW, x, ON_FLOOR + 0.08f, z, 0.27f, 0.06f, 0.31f, yaw, 0, 0);
                if (hash(i + 21, seed) < 0.4f) m.paint(INK).box(TISSUE, x, h + 0.12f, z, 0.08f, 0.12f, 0.08f, i, 0.3f, 0);
            }
        }
    }
}
