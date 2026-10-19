package com.jams.relicforge.client.archivist.inside.cells;

import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.GLOW;
import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.MEMBRANE;
import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.PI;
import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.TAU;
import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.TISSUE;
import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.cos;
import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.sin;

/**
 * The cells' bodies (blight/archivist-inside-design.md I4A), built into a {@link CellMesh} in the cell's own frame: feet
 * at y 0, facing +z, inside their hitboxes as they stand. Blocky like the rest of the mod's mobs (Jams, after the
 * organic v2: "blocky shapes with IK giving organic movements"): every part is a box, and what moves organically is how
 * the boxes move: legs plant their feet and step (two-bone IK to feet phased by the distance walked, {@link CellIK}),
 * pseudopods and quill arms are chains of boxes that reach for targets (FABRIK), fins and threads are chains that sway
 * with lag down their length. Plain Java with no game classes, so the offline roster (tools/inside_preview/CellSheet,
 * {@code render.sh cells2}) draws exactly what the game draws.
 *
 * <p>Blighted, a cell is pale tissue with the Blight's Annex-blue lattice inlaid in its faces (lit strips and pixels) and
 * dark Blight shards grown out of it as blocks; gold (its spawner cleansed), its tissue warms, the shards are gone and
 * the inlay is gold light.
 *
 * <p>Every builder takes the cell's age in ticks ({@code t}) and a {@code seed} (its entity id) so no two move in step;
 * walkers take how far they've walked ({@code strode}, {@code Cell#strode}); the pose arguments ({@code gulp},
 * {@code lunge}, {@code sit}, {@code write}) run 0..1, eased by the cell ({@code Cell#pose}).
 */
public final class CellModels {
    private CellModels() {}

    public static final int BLUE = 0x2E9BFF, BLUE_TIP = 0x8FD0FF, GOLD_LIGHT = 0xFFD98A, GOLD_TIP = 0xFFF0C4, GOLD_SKIN = 0xE6CF96,
            GOLD_PLATE = 0xA6864C, MEMBRANE_RGB = 0xE9E4DA, CHITIN = 0x1A1C23, CHITIN_EDGE = 0x2A2D38, NUCLEUS = 0x6E4A7A;

    /** The strides of the walkers: whole fractions of {@code Cell.STRIDE_WRAP}, so wrapping the walked distance never jumps a foot. */
    public static final float SWARMER_STRIDE = 0.6f, LANCER_STRIDE = 1.5f, ECHO_STRIDE = 1.6f;

    /** Everything a cell is painted with, blighted or gold. */
    static final class Look {
        final boolean gold;
        final int trim, tip, shell, pod, podDeep, nucleus, vacuole, swarmer, swarmerLeg, marker, lancer, leg, plate, mender, scribeFoot, fin;
        final float shellA, shellThinA;

        Look(boolean gold) {
            this.gold = gold;
            trim = gold ? GOLD_LIGHT : BLUE;
            tip = gold ? GOLD_TIP : BLUE_TIP;
            shell = skin(gold, MEMBRANE_RGB);
            shellA = 0.55f;
            shellThinA = 0.4f;
            pod = skin(gold, 0xDDD5C6);
            podDeep = skin(gold, 0xB9AE9B);
            nucleus = gold ? 0x8A6A6E : NUCLEUS;
            vacuole = skin(gold, 0xB8AC98);
            swarmer = skin(gold, 0xEDE6D8);
            swarmerLeg = skin(gold, 0xC9BFAD);
            marker = skin(gold, 0xE6DCCB);
            lancer = skin(gold, 0xDCD3C3);
            leg = gold ? GOLD_PLATE : CHITIN_EDGE;
            plate = gold ? GOLD_PLATE : 0x3C4252;
            mender = skin(gold, 0xD9B8A0);
            scribeFoot = skin(gold, 0xD6CAB6);
            fin = skin(gold, 0xEFE8DC);
        }
    }

    private static final Look BLIGHTED = new Look(false), GOLD = new Look(true);

    static Look look(boolean gold) {
        return gold ? GOLD : BLIGHTED;
    }

    /** Its tissue, warmed toward gold once cleansed. */
    static int skin(boolean gold, int own) {
        return gold ? mix(own, GOLD_SKIN, 0.45f) : own;
    }

    static int mix(int a, int b, float t) {
        int r = Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
        int g = Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
        int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return r << 16 | g << 8 | bl;
    }

    static float ease(float s) {
        s = s < 0 ? 0 : s > 1 ? 1 : s;
        return s * s * (3 - 2 * s);
    }

    static float frac(float x) {
        return x - (float) Math.floor(x);
    }

    /**
     * A two-bone leg from hip to foot (bones {@code a}, {@code b}), its knee toward the pole, {@code w} half thick, with
     * a small foot block where it stands.
     */
    static void leg(CellMesh m, float hx, float hy, float hz, float fx, float fy, float fz, float a, float b, float px, float py, float pz,
                    float w) {
        float[] k = m.tmp;
        CellIK.knee(k, 0, hx, hy, hz, fx, fy, fz, a, b, px, py, pz);
        m.bone(TISSUE, hx, hy, hz, k[0], k[1], k[2], w, w, w * 0.6f);
        m.bone(TISSUE, k[0], k[1], k[2], fx, fy + w * 0.5f, fz, w * 0.75f, w * 0.75f, w * 0.4f);
    }

    // ---- Engulfer -------------------------------------------------------------------------------------------------

    /**
     * An Engulfer (a macrophage): a great see-through block shell, breathing, its box nucleus and vacuoles turning
     * inside, the lattice inlaid in a grid over it, four pseudopods of box segments that reach out over the ground,
     * grab, and drag back (FABRIK to a target that runs that cycle). Holding someone ({@code gulp}), it swells and thins
     * (the one inside shows through) and its pseudopods climb its sides to clutch it shut.
     */
    public static void engulfer(CellMesh m, boolean gold, float t, float gulp, int seed) {
        Look l = look(gold);
        float heave = sin(t * (0.07f + 0.15f * gulp) + seed) * (0.025f + 0.04f * gulp);
        float sw = 1 + heave + 0.05f * gulp, sh = 1 - heave * 0.7f;
        float hy = 1.7f * sh, cy = 0.12f + hy, top = cy + hy;
        // inside: the nucleus (kept to the back, so whoever it holds shows in front), and its vacuoles
        m.paint(l.nucleus).box(TISSUE, -0.55f, 2.85f + 0.1f * sin(t * 0.05f + seed), -0.8f, 0.7f, 0.55f, 0.6f, t * 0.01f + seed, 0.15f, 0.1f);
        m.paint(l.tip);
        m.inlay(4, -0.35f, -0.2f, 0.1f, 0.25f);
        m.inlay(0, 0.2f, -0.5f, 0.55f, -0.15f);
        m.inlay(2, -0.5f, 0.1f, -0.1f, 0.5f);
        m.paint(l.vacuole);
        for (int i = 0; i < 5; i++) {
            float a = i * 2.39f + seed + t * 0.004f, r = 1.25f + 0.25f * sin(i * 1.7f);
            float y = 1.0f + (i % 3) * 0.85f + 0.12f * sin(t * 0.03f + i), s = 0.17f + 0.04f * (i % 2);
            m.box(TISSUE, sin(a) * r, y, cos(a) * r, s, s, s, a + t * 0.01f, 0.3f * i, 0.2f);
        }
        // the shell and its crown, see-through, the lattice in a grid over them
        m.paint(l.shell, gulp > 0.5f ? l.shellThinA : l.shellA).box(MEMBRANE, 0, cy, 0, 1.95f * sw, hy, 1.95f * sw);
        m.paint(l.trim);
        for (int f : SIDES) {
            m.inlay(f, -0.52f, -1, -0.45f, 1);
            m.inlay(f, 0.45f, -1, 0.52f, 1);
            m.inlay(f, -1, -0.42f, 1, -0.36f);
            m.inlay(f, -1, 0.34f, 1, 0.4f);
            if (!gold) {
                m.paint(l.tip);
                m.inlay(f, -0.56f, -0.45f, -0.41f, -0.33f);
                m.inlay(f, 0.41f, 0.31f, 0.56f, 0.43f);
                m.paint(l.trim);
            }
        }
        m.inlay(2, -0.52f, -1, -0.45f, 1);
        m.inlay(2, 0.45f, -1, 0.52f, 1);
        m.inlay(2, -1, -0.52f, 1, -0.45f);
        m.inlay(2, -1, 0.45f, 1, 0.52f);
        m.paint(l.shell, gulp > 0.5f ? l.shellThinA : l.shellA).box(MEMBRANE, 0, top + 0.35f, 0, 1.3f * sw, 0.35f, 1.3f * sw, PI / 4, 0, 0);
        m.paint(l.trim).bandY(0, 0.12f);
        // a cluster of Blight shards grown out of one corner of its crown
        if (!gold) {
            for (int i = 0; i < 3; i++) {
                float x = 1.0f + 0.32f * i, z = 0.85f - 0.35f * (i & 1), h = 0.4f + 0.12f * i;
                m.paint(CHITIN_EDGE).box(TISSUE, x, top + h * 0.7f, z, 0.15f, h, 0.15f, 0.6f * i, -0.25f, -0.35f - 0.1f * i);
                m.paint(CHITIN).inlay(2, -1, -1, 1, 1);
                m.paint(l.tip).box(GLOW, x + 0.05f + 0.06f * i, top + h * 1.55f, z + 0.12f, 0.06f, 0.06f, 0.06f);
            }
        }
        // pseudopods: chains of box segments reaching for targets that run out over the ground, grab, and drag back
        float[] p = m.joints, len = m.lens;
        for (int i = 0; i < 4; i++) {
            float a = i * TAU / 4 + 0.3f * (seed & 3);
            float sa = sin(a), ca = cos(a);
            int n = 6;
            for (int k = 0; k < n; k++) {
                p[k * 3] = sa * (2.0f + 0.55f * k);
                p[k * 3 + 1] = 0.6f - 0.06f * k;
                p[k * 3 + 2] = ca * (2.0f + 0.55f * k);
                if (k < n - 1) len[k] = 0.55f;
            }
            float c = frac(t / 150 + i * 0.31f + seed * 0.13f), r, y;
            if (c < 0.4f) {
                float s = c / 0.4f;
                r = 2.4f + 1.5f * ease(s);
                y = 0.15f + 0.9f * sin(PI * s);
            } else if (c < 0.55f) {
                r = 3.9f;
                y = 0.15f;
            } else {
                r = 3.9f - 1.5f * ease((c - 0.55f) / 0.45f);
                y = 0.15f;
            }
            float ta = a + 0.25f * sin(c * TAU + i);
            float tx = sin(ta) * r, tz = cos(ta) * r;
            // holding someone, they climb its sides to clutch it shut
            float hug = 2.15f * sw;
            tx += (sa * hug + ca * 0.4f * sin(t * 0.1f + i) - tx) * gulp;
            tz += (ca * hug - sa * 0.4f * sin(t * 0.1f + i) - tz) * gulp;
            y += (top - 0.5f - y) * gulp;
            CellIK.fabrik(p, n, len, tx, y, tz, 10);
            for (int k = 0; k + 1 < n; k++) {
                float w = 0.3f - 0.03f * k;
                m.paint(k % 2 == 0 ? l.pod : l.podDeep).bone(TISSUE, p[k * 3], p[k * 3 + 1], p[k * 3 + 2], p[k * 3 + 3], p[k * 3 + 4], p[k * 3 + 5],
                        w, w * 0.85f, 0.05f);
                if (k % 2 == 1) m.paint(l.trim).bandZ(0, 0.14f);
            }
            // its grasp: a block and two claws reaching on along the last segment
            int e = (n - 1) * 3, d = (n - 2) * 3;
            float dx = p[e] - p[d], dy = p[e + 1] - p[d + 1], dz = p[e + 2] - p[d + 2], dl = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            dx /= dl;
            dy /= dl;
            dz /= dl;
            float grip = c > 0.38f && c < 0.6f ? 1 : 0.4f;
            m.paint(l.podDeep);
            for (int s = -1; s <= 1; s += 2) {
                float cx = p[e] + dx * 0.3f + dz * s * 0.16f * (1 + grip * 0.3f), cz = p[e + 2] + dz * 0.3f - dx * s * 0.16f * (1 + grip * 0.3f);
                m.bone(TISSUE, p[e], p[e + 1], p[e + 2], cx, Math.max(0.05f, p[e + 1] + dy * 0.3f - 0.12f * grip), cz, 0.07f, 0.07f, 0.03f);
            }
        }
    }

    private static final int[] SIDES = {0, 1, 4, 5};

    // ---- Swarmer --------------------------------------------------------------------------------------------------

    /**
     * A Swarmer (a neutrophil): a small block bug on six legs that step on planted feet in two tripods, feelers swaying
     * ahead, two sticky threads of lit segments trailing behind (the net it bursts into).
     */
    public static void swarmer(CellMesh m, boolean gold, float t, float strode, int seed) {
        Look l = look(gold);
        float cyc = strode / SWARMER_STRIDE;
        float by = 0.42f + 0.025f * Math.abs(sin(cyc * TAU)) + 0.012f * sin(t * 0.3f + seed);
        float roll = 0.05f * sin(cyc * TAU);
        m.frame(0, by, 0, 0, 0, roll);
        m.paint(l.swarmer).box(TISSUE, 0, 0, 0, 0.32f, 0.19f, 0.38f);
        m.paint(l.trim);
        m.bandY(0.25f, 0.13f);
        m.inlay(2, -0.7f, -0.6f, -0.3f, -0.2f);
        m.inlay(2, 0.25f, 0.05f, 0.65f, 0.45f);
        m.inlay(2, -0.2f, 0.55f, 0.1f, 0.85f);
        m.paint(l.swarmer).box(TISSUE, 0, -0.03f, 0.47f, 0.22f, 0.14f, 0.12f);
        m.paint(l.tip);
        m.inlay(4, -0.8f, 0, -0.3f, 0.55f);
        m.inlay(4, 0.3f, 0, 0.8f, 0.55f);
        if (gold) m.paint(l.tip).box(GLOW, 0, 0.27f, -0.05f, 0.06f, 0.06f, 0.06f);
        else {
            m.paint(CHITIN_EDGE).box(TISSUE, 0.02f, 0.3f, -0.08f, 0.07f, 0.16f, 0.07f, 0.4f, 0.4f, 0.25f);
            m.paint(l.tip).box(GLOW, 0.05f, 0.46f, -0.16f, 0.035f, 0.035f, 0.035f);
        }
        m.identity();
        // legs: planted, stepping in two tripods
        float[] f = m.tmp;
        m.paint(l.swarmerLeg);
        for (int i = 0; i < 6; i++) {
            float side = i < 3 ? -1 : 1;
            int idx = i % 3;
            float phase = ((idx + (side > 0 ? 1 : 0)) % 2) * 0.5f + 0.03f * idx;
            CellIK.foot(f, 3, side * 0.62f, (idx - 1) * 0.32f, strode, SWARMER_STRIDE, 0.55f, phase, 0.13f);
            leg(m, side * 0.3f, by - 0.05f, (idx - 1) * 0.24f, f[3], f[4], f[5], 0.3f, 0.4f, side, 1, 0, 0.045f);
        }
        // feelers: chains swaying with lag down their length
        float[] p = m.joints;
        for (int s = -1; s <= 1; s += 2) {
            float yaw = s * 0.3f, pitch = 0.35f;
            p[0] = s * 0.1f;
            p[1] = by + 0.05f;
            p[2] = 0.56f;
            for (int k = 1; k < 4; k++) {
                yaw += 0.18f * sin(t * 0.5f - k * 0.8f + s + seed);
                pitch -= 0.25f + 0.1f * sin(t * 0.4f - k * 0.7f + s);
                p[k * 3] = p[k * 3 - 3] + sin(yaw) * cos(pitch) * 0.15f;
                p[k * 3 + 1] = p[k * 3 - 2] + sin(pitch) * 0.15f;
                p[k * 3 + 2] = p[k * 3 - 1] + cos(yaw) * cos(pitch) * 0.15f;
            }
            m.chain(TISSUE, 0, 3, 0.03f, 0.02f, 0.01f);
        }
        // sticky threads: lit segments trailing, the sway running back along them
        m.paint(l.trim);
        for (int s = -1; s <= 1; s += 2) {
            float yaw = PI + s * 0.15f;
            p[0] = s * 0.12f;
            p[1] = by - 0.08f;
            p[2] = -0.36f;
            for (int k = 1; k < 6; k++) {
                yaw += 0.3f * sin(t * 0.25f - k * 0.9f + s + seed);
                p[k * 3] = p[k * 3 - 3] + sin(yaw) * 0.13f;
                p[k * 3 + 1] = Math.max(0.03f, p[k * 3 - 2] - 0.06f);
                p[k * 3 + 2] = p[k * 3 - 1] + cos(yaw) * 0.13f;
            }
            m.chain(GLOW, 0, 5, 0.025f, 0.018f, 0.01f);
        }
    }

    // ---- Marker ---------------------------------------------------------------------------------------------------

    /**
     * A Marker (an antibody): a living Y of box segments adrift, turning slowly; its stem and arms sway as chains with lag
     * down them, two lit binding blocks on its arms (what tags you), flat see-through fin plates rippling on its stem.
     */
    public static void marker(CellMesh m, boolean gold, float t, int seed) {
        Look l = look(gold);
        float y0 = 1.3f + sin(t * 0.08f + seed) * 0.08f;
        m.frame(0, y0, 0, t * 0.03f + seed, 0.1f * sin(t * 0.05f + seed), 0.08f * sin(t * 0.037f + seed));
        float[] p = m.joints;
        // the stem, down from the hinge
        float ang = 0;
        p[0] = 0;
        p[1] = 0;
        p[2] = 0;
        for (int k = 1; k < 5; k++) {
            ang += 0.1f * sin(t * 0.1f - k * 0.7f + seed);
            p[k * 3] = p[k * 3 - 3] + sin(ang) * 0.24f;
            p[k * 3 + 1] = p[k * 3 - 2] - cos(ang) * 0.24f;
            p[k * 3 + 2] = 0;
        }
        for (int k = 0; k < 4; k++) {
            m.paint(l.marker).bone(TISSUE, p[k * 3], p[k * 3 + 1], p[k * 3 + 2], p[k * 3 + 3], p[k * 3 + 4], p[k * 3 + 5], 0.12f - 0.01f * k,
                    0.12f - 0.01f * k, 0.03f, 0, 0, 1);
            m.paint(l.trim).inlay(4, -0.3f, -1, 0.3f, 1);
            m.inlay(5, -0.3f, -1, 0.3f, 1);
        }
        float bx = p[12], byy = p[13];
        m.paint(l.marker).box(TISSUE, bx, byy - 0.06f, 0, 0.13f, 0.1f, 0.13f);
        // fins: thin see-through plates in chains front and back, the ripple running down them
        for (int fz = -1; fz <= 1; fz += 2) {
            for (int k = 0; k < 4; k++) {
                float w = 0.08f + 0.06f * k;
                int j = k * 3;
                float wave0 = 0.1f * sin(t * 0.25f - k * 1.1f + fz), wave1 = 0.1f * sin(t * 0.25f - (k + 1) * 1.1f + fz);
                m.paint(l.fin, 0.7f).bone(MEMBRANE, p[j] + wave0, p[j + 1], fz * (0.14f + w), p[j + 3] + wave1, p[j + 4], fz * (0.2f + w), 0.015f,
                        w, 0, 0, 0, 1);
            }
        }
        m.paint(l.marker).box(TISSUE, 0, 0.06f, 0, 0.2f, 0.16f, 0.18f);
        // the arms (heavy chains) with their light chains alongside, lit binding blocks at the ends
        float open = 0.68f + 0.1f * sin(t * 0.06f + seed);
        float pulse = 1 + 0.15f * sin(t * 0.3f + seed);
        for (int side = -1; side <= 1; side += 2) {
            float a = open;
            p[0] = side * 0.12f;
            p[1] = 0.12f;
            p[2] = 0;
            for (int k = 1; k < 4; k++) {
                a += 0.08f + 0.08f * sin(t * 0.08f - k * 0.8f + side + seed);
                p[k * 3] = p[k * 3 - 3] + side * sin(a) * 0.34f;
                p[k * 3 + 1] = p[k * 3 - 2] + cos(a) * 0.34f;
                p[k * 3 + 2] = 0;
            }
            m.paint(l.marker);
            for (int k = 0; k < 3; k++) {
                m.bone(TISSUE, p[k * 3], p[k * 3 + 1], p[k * 3 + 2], p[k * 3 + 3], p[k * 3 + 4], p[k * 3 + 5], 0.13f - 0.01f * k, 0.13f - 0.01f * k,
                        0.03f, 0, 0, 1);
                if (k == 1) {
                    m.paint(l.trim).bandZ(0, 0.15f);
                    m.paint(l.marker);
                }
            }
            float ex = p[9], ey = p[10];
            m.paint(l.tip).box(GLOW, ex + side * sin(a) * 0.12f, ey + cos(a) * 0.12f, 0, 0.14f * pulse, 0.14f * pulse, 0.14f * pulse, 0, 0, -side * a);
            // the light chain, outside the arm's last two segments
            float ox = side * cos(a) * 0.19f, oy = -sin(a) * 0.19f;
            m.paint(l.marker).bone(TISSUE, p[3] + ox, p[4] + oy, 0, p[9] + ox, p[10] + oy, 0, 0.075f, 0.075f, 0.02f, 0, 0, 1);
            m.paint(l.tip).box(GLOW, p[9] + ox + side * sin(a) * 0.1f, p[10] + oy + cos(a) * 0.1f, 0, 0.07f, 0.07f, 0.07f);
        }
        m.identity();
    }

    // ---- Lancer ---------------------------------------------------------------------------------------------------

    /**
     * A Lancer (a killer T cell): a tall lean hunter of blocks on four chitin legs that plant their feet and step in
     * diagonal pairs, a plated head with a lit eye-slit, IK arms with hooks, and a long segmented chitin lance. Lunging
     * ({@code lunge}), it pitches forward, the lance levelled and thrust long, arms swept back and legs braced wide;
     * {@code attack} is its stab's swing.
     */
    public static void lancer(CellMesh m, boolean gold, float t, float strode, float lunge, float attack, int seed) {
        Look l = look(gold);
        float cyc = strode / LANCER_STRIDE;
        float hipY = 1.55f + 0.05f * cos(cyc * TAU * 2) - 0.25f * lunge;
        float[] f = m.tmp;
        m.paint(l.leg);
        for (int i = 0; i < 4; i++) {
            float a = LEG_A[i], sa = sin(a), ca = cos(a);
            float back = i >= 2 ? -1 : 1;
            float phase = i == 0 || i == 3 ? 0 : 0.5f;
            CellIK.foot(f, 3, sa * 0.95f, ca * 0.95f, strode, LANCER_STRIDE, 0.6f, phase, 0.3f);
            float fx = f[3] * (1 + 0.25f * lunge), fz = f[5] + back * 0.45f * lunge;
            leg(m, sa * 0.28f, hipY, ca * 0.28f, fx, f[4], fz, 0.95f, 1.45f, sa, 1.2f, ca, 0.09f);
            m.paint(l.leg).box(TISSUE, fx, 0.05f, fz, 0.1f, 0.05f, 0.14f, a, 0, 0);
        }
        m.frame(0, hipY, 0, 0, 0.08f + 0.55f * lunge, 0.04f * sin(cyc * TAU));
        m.paint(l.plate).box(TISSUE, 0, 0.1f, -0.03f, 0.36f, 0.24f, 0.34f);
        // torso, the lattice inlaid in it
        m.paint(l.lancer).box(TISSUE, 0, 0.95f, 0, 0.42f, 0.62f, 0.32f);
        m.paint(l.trim);
        m.bandY(-0.45f, 0.06f);
        m.bandY(0.4f, 0.06f);
        m.inlay(4, -0.08f, -1, 0.08f, 1);
        m.inlay(5, -0.08f, -1, 0.08f, 1);
        m.inlay(0, -0.06f, -1, 0.06f, 1);
        m.inlay(1, -0.06f, -1, 0.06f, 1);
        if (!gold) {
            m.paint(l.tip);
            m.inlay(4, -0.18f, -0.55f, 0.18f, -0.35f);
            m.inlay(4, -0.18f, 0.3f, 0.18f, 0.5f);
        }
        m.paint(l.plate).box(TISSUE, 0, 1.22f, 0.33f, 0.36f, 0.3f, 0.05f);
        // head: a plated block, its eye-slit lit, a crest of blades behind
        m.paint(l.plate).box(TISSUE, 0, 1.87f, 0.12f, 0.33f, 0.26f, 0.42f);
        m.paint(l.tip).inlay(4, -0.8f, -0.05f, 0.8f, 0.3f);
        m.inlay(0, 0.55f, -0.05f, 0.95f, 0.3f);
        m.inlay(1, 0.55f, -0.05f, 0.95f, 0.3f);
        m.paint(l.plate).box(TISSUE, 0, 1.66f, 0.42f, 0.22f, 0.08f, 0.16f);
        m.paint(gold ? GOLD_PLATE : CHITIN);
        for (int i = 0; i < 3; i++) m.box(TISSUE, (i - 1) * 0.16f, 2.2f - Math.abs(i - 1) * 0.06f, -0.2f, 0.045f, 0.045f, 0.3f, (i - 1) * 0.3f, -0.55f, 0);
        // the lance: segments from its chest, lowered at rest, levelled and thrust long in the lunge
        float dy = -0.42f + 0.97f * lunge, dz = 0.9f, dl = (float) Math.sqrt(dy * dy + dz * dz);
        dy /= dl;
        dz /= dl;
        float len = 1.5f + 1.0f * lunge + 0.3f * attack;
        float[] p = m.joints;
        for (int k = 0; k < 5; k++) {
            float s = k / 4f;
            p[k * 3] = 0;
            p[k * 3 + 1] = 1.15f + dy * len * s + 0.06f * sin(s * PI);
            p[k * 3 + 2] = 0.38f + dz * len * s;
        }
        for (int k = 0; k < 4; k++) {
            float w = 0.13f - 0.025f * k;
            m.paint(gold ? GOLD_PLATE : CHITIN_EDGE).bone(TISSUE, p[k * 3], p[k * 3 + 1], p[k * 3 + 2], p[k * 3 + 3], p[k * 3 + 4], p[k * 3 + 5], w, w, 0.02f);
            m.paint(l.trim).inlay(2, -0.3f, -0.9f, 0.3f, 0.9f);
        }
        m.paint(l.tip).box(GLOW, p[12], p[13], p[14] + 0.1f, 0.05f, 0.05f, 0.12f, 0, -dy, 0);
        // arms: two bones each, reaching to where the hook hangs (swept back in the lunge)
        for (int s = -1; s <= 1; s += 2) {
            float hx = s * (0.55f + 0.05f * lunge), hyy = 0.62f + 0.3f * lunge + 0.04f * sin(t * 0.1f + s), hz = 0.55f - 1.05f * lunge;
            m.paint(l.lancer);
            leg(m, s * 0.45f, 1.3f, 0.1f, hx, hyy, hz, 0.5f, 0.55f, s, -0.3f, -1, 0.07f);
            m.paint(l.leg).bone(TISSUE, hx, hyy, hz, hx - s * 0.05f, hyy - 0.2f, hz + 0.18f, 0.045f, 0.045f, 0.02f);
        }
        m.identity();
    }

    private static final float[] LEG_A = {0.6f, -0.6f, 2.5f, -2.5f};

    // ---- Mender ---------------------------------------------------------------------------------------------------

    /**
     * Menders (platelets): three flat blocks strung together by lit threads of box segments, rippling through the air,
     * each with a lit square of granules set in its top and spines along its rim. Latched on ({@code sit}: sealing a
     * door, draining a battery), they bunch up and flatten and their spines reach out long.
     */
    public static void mender(CellMesh m, boolean gold, float t, float sit, int seed) {
        Look l = look(gold);
        float speed = 0.1f + 0.15f * sit;
        float[] c = m.tmp, p = m.joints;
        for (int i = 0; i < 3; i++) {
            float along = (i - 1) * 0.95f * (1 - 0.3f * sit);
            float ph = i * 1.3f + t * speed + seed;
            float y = 0.42f + 0.16f * sin(ph) * (1 - 0.6f * sit);
            m.frame(0, y, along, PI / 4 + i * 0.4f + t * 0.01f, 0.25f * cos(ph) * (1 - sit), 0.15f * sin(t * 0.07f + i));
            m.paint(l.mender).box(TISSUE, 0, 0, 0, 0.42f, 0.11f, 0.42f);
            m.paint(l.trim);
            m.inlay(2, -0.6f, -0.6f, 0.6f, -0.45f);
            m.inlay(2, -0.6f, 0.45f, 0.6f, 0.6f);
            m.inlay(2, -0.6f, -0.45f, -0.45f, 0.45f);
            m.inlay(2, 0.45f, -0.45f, 0.6f, 0.45f);
            m.bandY(0, 0.18f);
            m.paint(l.tip).inlay(2, -0.15f, -0.15f, 0.15f, 0.15f);
            // spines along its rim
            m.paint(l.mender);
            for (int j = 0; j < 8; j++) {
                float a = j * TAU / 8, len = 0.14f + 0.3f * sit + 0.04f * sin(t * 0.2f + j + i);
                float r0 = (j % 2 == 0 ? 0.42f : 0.58f), ca = cos(a), sa = sin(a);
                float wig = 0.04f * sin(t * 0.15f + j * 2);
                m.bone(TISSUE, ca * r0 * 0.9f, 0, sa * r0 * 0.9f, ca * (r0 + len) - sa * wig, -0.04f - 0.08f * sit, sa * (r0 + len) + ca * wig, 0.035f,
                        0.035f, 0.01f);
            }
            m.at(0, 0, 0, c, i * 3);
        }
        m.identity();
        // threads between them: chains of lit segments, sagging, a ripple running along
        m.paint(l.trim);
        for (int i = 1; i < 3; i++) {
            float ax = c[i * 3 - 3], ay = c[i * 3 - 2], az = c[i * 3 - 1], bx = c[i * 3], by = c[i * 3 + 1], bz = c[i * 3 + 2];
            for (int s = -1; s <= 1; s += 2) {
                for (int k = 0; k < 5; k++) {
                    float u = k / 4f;
                    p[k * 3] = s * 0.12f + ax + (bx - ax) * u + 0.03f * sin(t * 0.2f - k * 0.9f + s);
                    p[k * 3 + 1] = ay + (by - ay) * u - 0.1f * sin(u * PI) + 0.03f * sin(t * 0.17f - k * 0.9f + s);
                    p[k * 3 + 2] = az + (bz - az) * u;
                }
                m.chain(GLOW, 0, 4, 0.025f, 0.025f, 0.01f);
            }
        }
    }

    // ---- Scribe ---------------------------------------------------------------------------------------------------

    /**
     * A Scribe (a B cell): a see-through block cell on a stepped foot, slabbed in plates, its box nucleus and the lit
     * antibodies it is making seen inside. Its writing arm is a chain of segments whose quill tip follows the stroke it
     * is drawing (FABRIK to the stroke's end): lit glyphs, little Ys, the antibodies it writes against what has hurt the
     * cells; its other arm steadies the glyph before. Not writing, its arms fold in.
     */
    public static void scribe(CellMesh m, boolean gold, float t, float write, int seed) {
        Look l = look(gold);
        m.paint(l.scribeFoot).box(TISSUE, 0, 0.18f, 0, 0.75f, 0.18f, 0.75f, PI / 4, 0, 0);
        m.box(TISSUE, 0, 0.42f, 0, 0.62f, 0.08f, 0.62f);
        m.paint(l.nucleus).box(TISSUE, 0, 1.3f, -0.1f, 0.42f, 0.4f, 0.4f, t * 0.01f + seed, 0.2f, 0.1f);
        m.paint(l.tip);
        m.inlay(4, -0.4f, -0.1f, 0.0f, 0.3f);
        m.inlay(2, 0.1f, -0.5f, 0.5f, -0.1f);
        for (int j = 0; j < 4; j++) {
            float a = j * TAU / 4 + t * 0.02f, y = 1.3f + 0.35f * sin(j * 2 + t * 0.03f);
            m.box(GLOW, sin(a) * 0.62f, y, cos(a) * 0.62f - 0.05f, 0.05f, 0.05f, 0.05f, a, 0.5f, 0);
        }
        m.paint(l.shell, 0.5f).box(MEMBRANE, 0, 1.3f, 0, 0.82f, 0.8f, 0.82f);
        m.paint(l.trim);
        for (int f : SIDES) {
            m.inlay(f, -1, -0.32f, 1, -0.25f);
            m.inlay(f, -1, 0.38f, 1, 0.45f);
            if (f != 4) {
                m.inlay(f, -0.5f, -1, -0.43f, 1);
                m.inlay(f, 0.43f, -1, 0.5f, 1);
            }
        }
        // plates: slabs at its sides and back, a crown on top
        m.paint(l.plate);
        m.box(TISSUE, 0.9f, 1.05f, -0.25f, 0.07f, 0.28f, 0.42f);
        m.box(TISSUE, -0.9f, 1.05f, -0.25f, 0.07f, 0.28f, 0.42f);
        m.box(TISSUE, 0, 1.05f, -0.9f, 0.5f, 0.28f, 0.07f);
        m.box(TISSUE, 0, 2.18f, 0, 0.55f, 0.08f, 0.55f, PI / 4, 0, 0);
        m.paint(l.tip).inlay(2, -0.2f, -0.2f, 0.2f, 0.2f);
        if (!gold) {
            m.paint(CHITIN_EDGE).box(TISSUE, -0.35f, 2.42f, -0.3f, 0.07f, 0.2f, 0.07f, 0.4f, 0.3f, 0.35f);
            m.paint(l.tip).box(GLOW, -0.42f, 2.62f, -0.37f, 0.04f, 0.04f, 0.04f);
        }
        // the glyphs, and where the quill is in the one being written
        int cur = Math.floorMod((int) (t / 30), 3);
        float frac = (t / 30) - (float) Math.floor(t / 30);
        float[] nib = m.tmp;
        nib[0] = 0.3f;
        nib[1] = 2.0f;
        nib[2] = 1.3f;
        if (write > 0.05f) {
            m.paint(l.trim);
            for (int g = 0; g < 3; g++) {
                float gx = (g - 1) * 0.42f, gy = 2.25f + 0.04f * sin(g * 2.1f + t * 0.04f), gz = 1.55f;
                float done = g == cur ? frac : 1;
                if (g == cur) m.paint(l.tip);
                else m.paint(l.trim);
                glyph(m, gx, gy, gz, done, nib, g == cur);
            }
        }
        // its arms: chains of segments; the writing arm's quill follows the stroke, the other steadies the glyph
        float[] p = m.joints, len = m.lens;
        for (int s = -1; s <= 1; s += 2) {
            float ax = s * 0.55f, ay = 1.85f, az = 0.62f;
            for (int k = 0; k < 4; k++) {
                p[k * 3] = ax + s * 0.12f * k;
                p[k * 3 + 1] = ay + 0.3f * k;
                p[k * 3 + 2] = az + 0.15f * k;
            }
            len[0] = 0.45f;
            len[1] = 0.42f;
            len[2] = 0.36f;
            float tx, ty, tz;
            if (s == 1) {
                tx = nib[0];
                ty = nib[1];
                tz = nib[2] - 0.06f;
            } else {
                tx = -0.42f + 0.05f * sin(t * 0.07f);
                ty = 2.05f;
                tz = 1.45f;
            }
            // folded in when not writing
            tx += (s * 0.75f - tx) * (1 - write);
            ty += (2.25f - ty) * (1 - write);
            tz += (1.0f - tz) * (1 - write);
            CellIK.fabrik(p, 4, len, tx, ty, tz, 10);
            m.paint(l.scribeFoot);
            for (int k = 0; k < 3; k++) {
                float w = 0.07f - 0.015f * k;
                m.bone(TISSUE, p[k * 3], p[k * 3 + 1], p[k * 3 + 2], p[k * 3 + 3], p[k * 3 + 4], p[k * 3 + 5], w, w, 0.02f);
            }
            m.paint(l.tip).box(GLOW, p[9], p[10], p[11], 0.045f, 0.045f, 0.045f);
        }
    }

    /** A glyph (a little Y), drawn {@code done} of the way; if it's the one being written, its pen point goes into {@code nib}. */
    private static void glyph(CellMesh m, float gx, float gy, float gz, float done, float[] nib, boolean writing) {
        float sc = 1;
        // stem up, then the left arm, then the right
        float[][] strokes = STROKES;
        for (int k = 0; k < 3; k++) {
            float part = Math.max(0, Math.min(1, done * 3 - k));
            if (part <= 0) break;
            float x0 = gx + strokes[k][0] * sc, y0 = gy + strokes[k][1] * sc, x1 = gx + strokes[k][2] * sc, y1 = gy + strokes[k][3] * sc;
            float xe = x0 + (x1 - x0) * part, ye = y0 + (y1 - y0) * part;
            m.bone(GLOW, x0, y0, gz, xe, ye, gz, 0.035f, 0.035f, 0.02f, 0, 0, 1);
            if (writing) {
                nib[0] = xe;
                nib[1] = ye;
                nib[2] = gz;
            }
        }
    }

    private static final float[][] STROKES = {{0, -0.2f, 0, 0}, {0, 0, -0.13f, 0.15f}, {0, 0, 0.13f, 0.15f}};

    // ---- ring two: the Stacks (archivist-inside-design.md R3A) ------------------------------------------------------

    public static final int VELLUM = 0xF1EBDD, VELLUM_SHADE = 0xD9D0BC, INK = 0x15161C, GHOST = 0x5C6F9A, CENSOR_BLACK = 0x0E0F12,
            CENSOR_EDGE = 0x2A2D38, RED_INK = 0xD8402E;

    private static final int[] FRONT_BACK = {4, 5};

    /** A player's model is 32 of these pixels tall, drawn at the game's 15/16. */
    private static final float PX = 0.9375f / 16;

    /**
     * An Echo: the Archivist's memory of someone who fought it in ring one, the size and build of a player, made of
     * vellum and ink: flat paper-white blocks ruled with ink lines, a blank page of a face with two ink dots for eyes, and
     * a faint ghost double of it drawn a few pixels off, like a second try at the same drawing. It carries a block copy of
     * a sword whose blade is tinted {@code blade} (the damage type the server used most against it) and lit along its
     * edge. {@code walk} (0..1) is how much it's walking, {@code strode} how far it has walked (its legs and arms swing
     * by it), {@code swing} its strike (0..1: wind up overhead, slash down across, recover). {@code fade} runs from 1
     * (whole) to 0 (gone) as it's struck down: everything turns see-through.
     */
    public static void echo(CellMesh m, float t, float strode, float walk, float swing, int blade, float fade, int seed) {
        if (fade <= 0.01f) return;
        boolean whole = fade >= 0.999f;
        int body = whole ? TISSUE : MEMBRANE;
        // the strike: wind up overhead, slash down across, recover
        float up, across;
        if (swing <= 0) {
            up = 0;
            across = 0;
        } else if (swing < 0.35f) {
            float s = ease(swing / 0.35f);
            up = s;
            across = -0.3f * s;
        } else if (swing < 0.6f) {
            float s = ease((swing - 0.35f) / 0.25f);
            up = 1 - 1.35f * s;
            across = -0.3f + 0.9f * s;
        } else {
            float s = ease((swing - 0.6f) / 0.4f);
            up = -0.35f * (1 - s);
            across = 0.6f * (1 - s);
        }
        float twist = across * 0.6f;
        // the ghost first (faint, see-through, a few pixels off), then the drawing itself
        echoFigure(m, MEMBRANE, GHOST, 0.38f * fade, 0.08f, 0.05f, -0.06f, t, strode, walk, up, across, twist, blade, false, seed);
        echoFigure(m, body, VELLUM, fade, 0, 0, 0, t, strode, walk, up, across, twist, blade, true, seed);
        m.identity();
    }

    private static void echoFigure(CellMesh m, int layer, int paper, float alpha, float ox, float oy, float oz, float t, float strode, float walk,
                                   float up, float across, float twist, int blade, boolean inked, int seed) {
        float cyc = strode / ECHO_STRIDE * TAU;
        float legSwing = 0.75f * sin(cyc) * walk;
        float armSwing = 0.55f * sin(cyc) * walk;
        float idle = 0.04f * sin(t * 0.067f + seed);
        float bob = Math.abs(sin(cyc)) * 0.03f * walk;
        int ink = layer == TISSUE ? TISSUE : layer;
        // legs, from the hips
        for (int s = -1; s <= 1; s += 2) {
            m.frame(ox + s * 2 * PX, oy + 12 * PX + bob, oz, 0, s * legSwing, 0);
            m.paint(paper, alpha).box(layer, 0, -6 * PX, 0, 2 * PX, 6 * PX, 2 * PX);
            if (inked) {
                m.paint(INK, alpha);
                m.face(ink, 4, -1, -0.85f, 1, -0.7f, 0.006f);
                m.face(ink, 0, -0.12f, -1, 0.12f, 1, 0.006f);
                m.face(ink, 1, -0.12f, -1, 0.12f, 1, 0.006f);
            }
        }
        // body, turned with the strike
        m.frame(ox, oy + bob, oz, twist, 0.05f * up, 0);
        m.paint(paper, alpha).box(layer, 0, 18 * PX, 0, 4 * PX, 6 * PX, 2 * PX);
        if (inked) {
            m.paint(INK, alpha);
            m.face(ink, 4, -0.08f, -1, 0.08f, 1, 0.006f);
            m.face(ink, 4, -1, -0.9f, 1, -0.78f, 0.006f);
            m.face(ink, 4, -1, 0.42f, 1, 0.52f, 0.006f);
            m.face(ink, 5, -0.08f, -1, 0.08f, 1, 0.006f);
            m.face(ink, 5, -1, 0.42f, 1, 0.52f, 0.006f);
            m.face(ink, 0, -1, 0.42f, 1, 0.52f, 0.006f);
            m.face(ink, 1, -1, 0.42f, 1, 0.52f, 0.006f);
        }
        // head: a blank page, two ink dots
        m.frame(ox, oy + bob + 24 * PX, oz, twist * 0.5f + 0.1f * sin(t * 0.03f + seed), -0.1f * up + idle, 0);
        m.paint(paper, alpha).box(layer, 0, 4 * PX, 0, 4 * PX, 4 * PX, 4 * PX);
        if (inked) {
            m.paint(INK, alpha);
            m.face(ink, 4, -0.62f, -0.05f, -0.3f, 0.25f, 0.006f);
            m.face(ink, 4, 0.3f, -0.05f, 0.62f, 0.25f, 0.006f);
            m.face(ink, 2, -1, -1, 1, -0.8f, 0.006f);
            m.face(ink, 0, -1, 0.75f, 1, 0.9f, 0.006f);
            m.face(ink, 1, -1, 0.75f, 1, 0.9f, 0.006f);
            m.face(ink, 5, -1, 0.75f, 1, 0.9f, 0.006f);
        }
        // arms from the shoulders: the left swings, the right holds the sword and strikes
        float c = cos(twist), sn = sin(twist);
        for (int s = -1; s <= 1; s += 2) {
            float pitch, roll, yaw = 0;
            if (s < 0) {
                pitch = -armSwing + 0.15f * up;
                roll = -0.06f;
            } else {
                // held forward at rest; raised overhead winding up; slashed down and across
                pitch = -0.45f + armSwing * (1 - Math.min(1, Math.abs(up) + Math.abs(across))) - 2.3f * Math.max(0, up) + 0.5f * Math.max(0, -up);
                roll = 0.06f + 0.25f * across;
                yaw = -0.5f * across;
            }
            float sx = s * 6 * PX, sy = 22 * PX;
            m.frame(ox + c * sx, oy + bob + sy, oz - sn * sx, twist + yaw, pitch, roll);
            m.paint(paper, alpha).box(layer, 0, -4 * PX, 0, 2 * PX, 6 * PX, 2 * PX);
            if (inked) {
                m.paint(INK, alpha);
                m.face(ink, 4, -1, -0.82f, 1, -0.68f, 0.006f);
                m.face(ink, 5, -1, -0.82f, 1, -0.68f, 0.006f);
            }
            if (s > 0) {
                // the sword, in the hand, pointing on from it
                float hy = -9 * PX;
                m.paint(paper == VELLUM ? 0x6B5A44 : paper, alpha).box(layer, 0, hy, 0, 0.7f * PX, 0.7f * PX, 2.2f * PX);
                m.paint(paper == VELLUM ? INK : paper, alpha).box(layer, 0, hy, 2.4f * PX, 3.2f * PX, 0.9f * PX, 0.7f * PX);
                m.paint(paper == VELLUM ? blade : paper, alpha).box(layer, 0, hy, 10 * PX, 0.5f * PX, 1.6f * PX, 7 * PX);
                if (inked) {
                    m.paint(mix(blade, 0xFFFFFF, 0.45f), alpha);
                    m.face(layer == TISSUE ? GLOW : layer, 2, -1, -1, 1, 0.95f, 0.01f);
                    m.face(layer == TISSUE ? GLOW : layer, 0, -0.9f, 0.55f, 1, 1, 0.01f);
                    m.face(layer == TISSUE ? GLOW : layer, 1, -0.9f, 0.55f, 1, 1, 0.01f);
                }
                m.paint(paper == VELLUM ? blade : paper, alpha).box(layer, 0, hy, 17.6f * PX, 0.4f * PX, 1.0f * PX, 0.8f * PX);
            }
        }
    }

    /**
     * A Censor: hangs in the Stacks' halls and blanks a sphere round it where relic powers don't fire. A heavy black
     * slab (a redaction bar) with a stamped seal lit in each face (Annex blue when blighted, gold once cleansed), a ring
     * of small black bars orbiting it, tassels of small blocks hanging under it that sway with lag down their length, and
     * the blank's edge drawn faint round it as a cage of thin see-through bars {@code radius} out (none at 0), pulsing.
     * Its slab hangs at y 1.6 in its own frame.
     */
    public static void censor(CellMesh m, boolean gold, float t, float radius, int seed) {
        Look l = look(gold);
        float cy = 1.6f + 0.08f * sin(t * 0.06f + seed);
        m.frame(0, cy, 0, 0.15f * sin(t * 0.013f + seed), 0.05f * sin(t * 0.05f + seed), 0.04f * sin(t * 0.041f + seed));
        // the slab, edged, the seal stamped front and back
        m.paint(CENSOR_BLACK).box(TISSUE, 0, 0, 0, 0.95f, 0.36f, 0.2f);
        m.paint(CENSOR_EDGE);
        for (int f : FRONT_BACK) {
            m.face(TISSUE, f, -1, 0.86f, 1, 1, 0.006f);
            m.face(TISSUE, f, -1, -1, 1, -0.86f, 0.006f);
        }
        float glow = 0.85f + 0.15f * sin(t * 0.2f + seed);
        int seal = mix(CENSOR_BLACK, l.trim, glow), sealTip = mix(CENSOR_BLACK, l.tip, glow);
        for (int f : FRONT_BACK) {
            m.paint(seal);
            m.face(GLOW, f, -0.42f, -0.78f, 0.42f, -0.62f, 0.012f);
            m.face(GLOW, f, -0.42f, 0.62f, 0.42f, 0.78f, 0.012f);
            m.face(GLOW, f, -0.42f, -0.62f, -0.34f, 0.62f, 0.012f);
            m.face(GLOW, f, 0.34f, -0.62f, 0.42f, 0.62f, 0.012f);
            m.paint(sealTip);
            m.face(GLOW, f, -0.12f, -0.32f, 0.12f, 0.32f, 0.012f);
            m.face(GLOW, f, -0.24f, -0.06f, 0.24f, 0.06f, 0.012f);
            // the struck-out lines either side of its seal
            m.paint(CENSOR_EDGE);
            m.face(TISSUE, f, -0.9f, -0.15f, -0.55f, 0.15f, 0.006f);
            m.face(TISSUE, f, 0.55f, -0.15f, 0.9f, 0.15f, 0.006f);
        }
        if (!gold) {
            m.paint(CHITIN_EDGE).box(TISSUE, 0.7f, 0.45f, 0.05f, 0.07f, 0.18f, 0.07f, 0.3f, 0.2f, -0.4f);
            m.paint(l.tip).box(GLOW, 0.78f, 0.62f, 0.07f, 0.035f, 0.035f, 0.035f);
        }
        m.identity();
        // the orbiting bars, on a tilted ring
        m.paint(CENSOR_BLACK);
        float tilt = 0.12f, spin = t * 0.025f + seed;
        for (int i = 0; i < 8; i++) {
            float a = spin + i * TAU / 8;
            float x = sin(a) * 1.3f, z0 = cos(a) * 1.3f;
            float y = cy + z0 * sin(tilt), z = z0 * cos(tilt);
            m.box(TISSUE, x, y, z, 0.05f, 0.11f, 0.05f, a, 0, 0);
        }
        // tassels: short chains of small blocks under its middle, swaying, the sway running down them, a seal tag on each
        float[] p = m.joints;
        for (int k = 0; k < 5; k++) {
            float ax = -0.36f + k * 0.18f, ang = 0, angZ = 0;
            p[0] = ax;
            p[1] = cy - 0.36f;
            p[2] = (k & 1) * 0.08f - 0.04f;
            int n = 4 + (k == 2 ? 2 : k % 2);
            for (int j = 1; j < n; j++) {
                ang += 0.12f * sin(t * 0.09f - j * 0.7f + k * 1.3f + seed);
                angZ += 0.1f * sin(t * 0.07f - j * 0.6f + k * 0.9f);
                p[j * 3] = p[j * 3 - 3] + sin(ang) * 0.15f;
                p[j * 3 + 1] = p[j * 3 - 2] - cos(ang) * cos(angZ) * 0.15f;
                p[j * 3 + 2] = p[j * 3 - 1] + sin(angZ) * 0.15f;
            }
            m.paint(CENSOR_EDGE);
            for (int j = 0; j + 1 < n; j++)
                m.bone(TISSUE, p[j * 3], p[j * 3 + 1], p[j * 3 + 2], p[j * 3 + 3], p[j * 3 + 4], p[j * 3 + 5], 0.025f, 0.025f, 0);
            int e = (n - 1) * 3;
            m.paint(CENSOR_BLACK).box(TISSUE, p[e], p[e + 1] - 0.08f, p[e + 2], 0.08f, 0.08f, 0.02f, angZ, 0, ang);
            m.paint(seal).face(GLOW, 4, -0.5f, -0.5f, 0.5f, 0.5f, 0.012f);
            m.face(GLOW, 5, -0.5f, -0.5f, 0.5f, 0.5f, 0.012f);
        }
        // the blank's edge: a faint cage of thin bars, breathing
        if (radius > 0) {
            float r = radius * (1 + 0.015f * sin(t * 0.08f + seed));
            float a = 0.22f + 0.1f * sin(t * 0.08f + seed);
            m.paint(gold ? 0xFFE9B8 : 0xC4E2FF, a);
            int segs = 20;
            for (int ring = -1; ring <= 1; ring++) {
                float lat = ring * 0.62f, rr = r * cos(lat), y = cy + r * sin(lat);
                for (int i = 0; i < segs; i++) {
                    float a0 = TAU * i / segs, a1 = TAU * (i + 1) / segs;
                    m.bone(MEMBRANE, sin(a0) * rr, y, cos(a0) * rr, sin(a1) * rr, y, cos(a1) * rr, 0.04f, 0.04f, 0.01f);
                }
            }
            for (int mer = 0; mer < 4; mer++) {
                float lon = mer * PI / 4 + t * 0.002f;
                for (int i = 0; i < segs; i++) {
                    float v0 = TAU * i / segs, v1 = TAU * (i + 1) / segs;
                    m.bone(MEMBRANE, sin(lon) * sin(v0) * r, cy + cos(v0) * r, cos(lon) * sin(v0) * r, sin(lon) * sin(v1) * r, cy + cos(v1) * r,
                            cos(lon) * sin(v1) * r, 0.04f, 0.04f, 0.01f);
                }
            }
        }
    }
}
