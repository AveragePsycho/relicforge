package com.jams.relicforge.client.archivist.inside.cells;

import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.GLOW;
import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.PI;
import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.TAU;
import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.TISSUE;
import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.cos;
import static com.jams.relicforge.client.archivist.inside.cells.CellMesh.sin;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.BLUE;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.BLUE_TIP;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.CHITIN;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.CHITIN_EDGE;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.GOLD_PLATE;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.ease;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.hash;
import static com.jams.relicforge.client.archivist.inside.cells.CellModels.mix;

/**
 * The Heart, the last fight inside the Archivist (blight/archivist-inside-design.md H4 again, the Resident Evil style
 * Heart fought at the players' own size), built into a {@link CellMesh} as {@link CellModels} builds the cells: every
 * part a box, the life in how the boxes move (chains of plate solved with FABRIK, sways that lag down a chain, travelling
 * waves, two-bone limbs on planted feet). Plain Java with no game classes, so the offline previews
 * (tools/inside_preview/HeartView, {@code map.sh heart|fallen}) draw exactly what the game would.
 *
 * <p>The Heart is the sun-eye's heart: a blocky heart of flesh armoured in the Archivist's gold plate, some of it gone
 * over to the Blight's dark plate, the Blight's blue lattice lit in its seams, and on its front an eye: a gold iris round
 * a lens pupil lit blue-white, the eye the chamber's floor is the back of. Its forms:
 * <ul>
 *   <li>{@link #heart}: Form 1, caged in the vault, beating, its vessels up into the root;</li>
 *   <li>{@link #tendril}: one of the six chains of plate it slams and sweeps the floor with, its Blight bloom (the weak
 *       point) opening after a slam;</li>
 *   <li>{@link #fallen}: Form 2, dropped onto the iris and stood up on its root as a hulk some 5.5 blocks tall, one huge
 *       grabbing hand, its eye opening when it's stunned, shedding plate as it's hurt;</li>
 *   <li>{@link #lastStand}: Form 3, the root burst out of its back for the six lances to fire into.</li>
 * </ul>
 * Every builder takes the age in ticks ({@code t}) and a {@code seed}; poses run 0..1.
 */
public final class HeartModels {
    private HeartModels() {}

    /** The Heart's flesh (between its plates, and where they've been shed), its gold plate, tarnished and Blight-taken plate. */
    public static final int FLESH = 0xA84A4C, FLESH_DEEP = 0x6E2E38, PLATE = GOLD_PLATE, PLATE_TARNISH = 0x7A6438, PLATE_EDGE = 0x4B3E27,
            BLIGHT_PLATE = 0x3C4252, IRIS = 0xC99A4A, IRIS_DEEP = 0x7E5A26, LENS = 0xEAF6FF, ROOT = 0x5E4642, ROOT_DEEP = 0x3A2C2C;

    /** Where the hanging Heart's middle is in its own frame (it hangs from its vessels, over y 0). */
    public static final float HEART_MID = 3.4f;
    /** The Fallen's walk: a whole fraction of {@code Cell.STRIDE_WRAP} (120), as the cells' strides are. */
    public static final float FALLEN_STRIDE = 2.0f;
    /** Where the Fallen holds whoever it grabs (their middle), in its own frame at full grab. */
    public static final float GRIP_X = 1.7f, GRIP_Y = 3.4f, GRIP_Z = 2.6f;

    // ---- the Heart's body, shared by every form ---------------------------------------------------------------

    /** The plates on its body: centre xyz, half sizes xyz, how they lift on a beat (xyz), and their kind (0 gold, 1 tarnished, 2 Blight). */
    private static final float[][] PLATES = {
            {0, 1.17f, 1.18f, 1.2f, 0.3f, 0.1f, 0, 0.4f, 1, 0},       // over the eye
            {0, -1.17f, 1.18f, 1.1f, 0.3f, 0.1f, 0, -0.4f, 1, 1},     // under it
            {1.06f, 0, 1.15f, 0.22f, 0.86f, 0.12f, 1, 0, 1, 0},       // its cheeks
            {-1.06f, 0, 1.15f, 0.22f, 0.86f, 0.12f, -1, 0, 1, 2},
            {1.33f, 0.55f, 0.15f, 0.1f, 0.6f, 0.7f, 1, 0.2f, 0, 1},       // its sides
            {-1.33f, 0.45f, -0.2f, 0.1f, 0.6f, 0.7f, -1, 0.2f, 0, 0},
            {1.3f, -0.8f, 0.05f, 0.1f, 0.5f, 0.85f, 1, -0.3f, 0, 2},
            {-1.3f, -0.8f, 0.05f, 0.1f, 0.5f, 0.85f, -1, -0.3f, 0, 1},
            {0.25f, 0.5f, -1.18f, 0.75f, 0.55f, 0.1f, 0, 0.2f, -1, 0},      // its back
            {-0.3f, -0.75f, -1.15f, 0.65f, 0.42f, 0.1f, 0, -0.2f, -1, 2},
            {0, 1.52f, 0.35f, 0.95f, 0.1f, 0.6f, 0, 1, 0, 1},             // its top
            {0.55f, -1.62f, 0.2f, 0.55f, 0.1f, 0.6f, 0.3f, -1, 0.2f, 0}, // under it, by the apex
    };
    /** Which plates go first as it's hurt: plate i is gone once shed passes SHED[i]. */
    private static final float[] SHED = {0.55f, 0.3f, 0.7f, 0.2f, 0.45f, 0.62f, 0.12f, 0.38f, 0.5f, 0.25f, 0.8f, 0.08f};

    /**
     * The Heart's body in the mesh's current frame, its middle at the frame's origin, eye forward (+z), {@code s} times
     * its full size (2.5 wide, about 4.5 tall from apex to vessels). {@code beat} (0..1) squeezes its flesh, lifts its plates
     * and brightens its lattice; {@code eye} (0..1) opens its lids; {@code shed} (0..1) takes its plates off one by one.
     */
    static void body(CellMesh m, float s, float t, float beat, float eye, float shed, int seed) {
        float k = 1 - 0.07f * beat, lift = 0.09f * beat * s;
        float hx = 1.25f * s * k, hy = 1.45f * s * k, hz = 1.1f * s * k;
        int lattice = mix(BLUE, BLUE_TIP, 0.25f + 0.75f * beat);
        // the flesh: a block of it, the two upper chambers, the apex turned 45 degrees under it
        m.paint(FLESH).box(TISSUE, 0, 0, 0, hx, hy, hz);
        m.paint(lattice);
        m.bandY(-0.45f, 0.035f);
        m.bandY(0.3f, 0.035f);
        m.inlay(0, -0.1f, -1, 0.1f, 1);
        m.inlay(1, -0.1f, -1, 0.1f, 1);
        m.inlay(5, -0.08f, -1, 0.08f, 1);
        m.paint(FLESH_DEEP).box(TISSUE, 0, -1.6f * s * k, -0.05f * s, 1.0f * s * k, 0.62f * s * k, 1.0f * s * k, PI / 4, 0, 0.12f);
        m.paint(lattice).bandY(0, 0.06f);
        m.paint(FLESH_DEEP).box(TISSUE, 0.08f * s, -2.25f * s * k, 0, 0.5f * s, 0.32f * s, 0.5f * s, PI / 4, 0, 0.12f);
        m.paint(FLESH).box(TISSUE, 0.12f * s, -2.62f * s * k, 0, 0.22f * s, 0.18f * s, 0.22f * s, PI / 4, 0, 0.12f);
        for (int side = -1; side <= 1; side += 2) {
            m.paint(FLESH).box(TISSUE, side * 0.78f * s, 1.62f * s * k, -0.2f * s, 0.72f * s, 0.55f * s, 0.75f * s, side * 0.15f, 0, side * -0.18f);
            m.paint(lattice).inlay(2, -0.08f, -1, 0.08f, 1);
        }
        // its vessels, up out of its top (into the root, hanging; a crown of stubs, standing)
        m.paint(FLESH_DEEP);
        m.bone(TISSUE, 0.35f * s, 1.7f * s, -0.1f * s, 0.5f * s, 2.55f * s, -0.45f * s, 0.32f * s, 0.32f * s, 0.05f * s);
        m.bone(TISSUE, -0.45f * s, 1.7f * s, -0.4f * s, -0.6f * s, 2.45f * s, -0.7f * s, 0.26f * s, 0.26f * s, 0.05f * s);
        m.bone(TISSUE, 0.0f, 1.7f * s, 0.35f * s, -0.1f * s, 2.3f * s, 0.55f * s, 0.2f * s, 0.2f * s, 0.05f * s);
        m.paint(lattice).bandZ(0.6f, 0.08f);
        // the plates, lifted a little off it on the beat, gone one by one as it sheds
        for (int i = 0; i < PLATES.length; i++) {
            if (shed > SHED[i]) continue;
            float[] p = PLATES[i];
            float px = p[0] * s + p[6] * lift, py = p[1] * s + p[7] * lift, pz = p[2] * s + p[8] * lift;
            int kind = (int) p[9];
            m.paint(kind == 0 ? PLATE : kind == 1 ? PLATE_TARNISH : BLIGHT_PLATE).box(TISSUE, px, py, pz, p[3] * s, p[4] * s, p[5] * s);
            // a dark rim round its outer face, and on the Blight's plates a lit seam across it
            int f = outward(p);
            m.paint(kind == 2 ? CHITIN : PLATE_EDGE);
            m.face(TISSUE, f, -1, -1, 1, -0.82f, 0.006f);
            m.face(TISSUE, f, -1, 0.82f, 1, 1, 0.006f);
            if (kind == 2) {
                m.paint(lattice);
                m.inlay(f, -0.9f, -0.08f, 0.9f, 0.08f);
                m.inlay(f, -0.06f, -0.75f, 0.06f, 0.75f);
            } else {
                m.paint(PLATE_EDGE);
                m.face(TISSUE, f, -0.72f, 0.45f, -0.55f, 0.62f, 0.008f);
                m.face(TISSUE, f, 0.55f, 0.45f, 0.72f, 0.62f, 0.008f);
            }
        }
        // the eye: a dark socket, a gold iris with lit seams, the lens pupil lit blue-white and drifting; lids over it
        float ez = hz + 0.06f * s;
        m.paint(CHITIN).box(TISSUE, 0, 0, ez, 0.86f * s, 0.86f * s, 0.06f * s);
        m.paint(IRIS).box(TISSUE, 0, 0, ez + 0.07f * s, 0.7f * s, 0.7f * s, 0.04f * s);
        m.paint(IRIS_DEEP);
        m.face(TISSUE, 4, -1, -1, 1, -0.86f, 0.006f);
        m.face(TISSUE, 4, -1, 0.86f, 1, 1, 0.006f);
        m.face(TISSUE, 4, -1, -1, -0.86f, 1, 0.006f);
        m.face(TISSUE, 4, 0.86f, -1, 1, 1, 0.006f);
        m.paint(mix(IRIS, 0xFFE9B0, 0.5f + 0.5f * beat));
        for (int r = 0; r < 4; r++) {
            float a = 0.62f - r * 0.07f;
            m.inlay(4, -a, a - 0.04f, a, a);
            m.inlay(4, -a, -a, a, -a + 0.04f);
        }
        float dx = 0.12f * s * sin(t * 0.021f + seed), dy = 0.08f * s * sin(t * 0.017f + seed * 1.3f);
        float pr = (0.28f + 0.08f * eye + 0.04f * beat) * s;
        m.paint(BLUE_TIP).box(GLOW, dx, dy, ez + 0.12f * s, pr + 0.07f * s, pr + 0.07f * s, 0.02f * s);
        m.paint(LENS).box(GLOW, dx, dy, ez + 0.14f * s, pr, pr, 0.02f * s);
        m.paint(CHITIN).box(TISSUE, dx, dy, ez + 0.17f * s, pr * 0.32f, pr * 0.32f, 0.01f * s);
        float shut = 1 - ease(eye), lh = 0.46f * s;
        for (int side = -1; side <= 1; side += 2) {
            // closed, each lid covers its half of the eye; open, it's drawn back over the plates above and below it
            float cy = shut * side * lh + (1 - shut) * side * (lh + 0.82f * s);
            m.paint(side > 0 ? PLATE : PLATE_TARNISH).box(TISSUE, 0, cy, ez + 0.22f * s, 0.84f * s, lh, 0.06f * s);
            m.paint(PLATE_EDGE).face(TISSUE, 4, -1, side > 0 ? -1 : 0.8f, 1, side > 0 ? -0.8f : 1, 0.006f);
        }
        // the Blight grown through its shoulder: dark shards, lit tips
        for (int i = 0; i < 4; i++) {
            float x = (0.55f + 0.22f * i) * s, z = (-0.3f + 0.3f * (i & 1)) * s, h = (0.35f + 0.12f * i) * s;
            m.paint(CHITIN_EDGE).box(TISSUE, x, hy + h * 0.6f, z, 0.11f * s, h, 0.11f * s, 0.5f * i + seed, -0.2f, -0.45f - 0.12f * i);
            m.paint(CHITIN).inlay(2, -1, -1, 1, 1);
            m.paint(BLUE_TIP).box(GLOW, x + (0.12f + 0.1f * i) * s, hy + h * 1.45f, z, 0.05f * s, 0.05f * s, 0.05f * s);
        }
    }

    /** The face of a plate that looks outward, from the way it lifts. */
    private static int outward(float[] p) {
        float ax = Math.abs(p[6]), ay = Math.abs(p[7]), az = Math.abs(p[8]);
        if (ax >= ay && ax >= az) return p[6] > 0 ? 0 : 1;
        if (ay >= az) return p[7] > 0 ? 2 : 3;
        return p[8] > 0 ? 4 : 5;
    }

    // ---- Form 1: the Heart, caged --------------------------------------------------------------------------------

    /**
     * The Heart hanging in its cage (Form 1): its body ({@link #body}) at {@link #HEART_MID}, swaying a little on its
     * vessels, which run up into the root over it; the Blight's lattice lit, its lens pupil lit blue-white; under its apex
     * threads of root hanging in chains of small plate that sway with the sway lagging down them. {@code beat} (0..1) is
     * where it is in its beat (1 squeezed: plates lifted, lattice blazing).
     */
    public static void heart(CellMesh m, float t, float beat, int seed) {
        float b = ease(beat);
        float cy = HEART_MID + 0.05f * sin(t * 0.04f + seed) - 0.06f * b;
        float yaw = 0.12f * sin(t * 0.011f + seed), roll = 0.05f * sin(t * 0.023f + seed);
        m.frame(0, cy, 0, yaw, 0.06f * sin(t * 0.017f + seed), roll);
        body(m, 1, t, b, 1, 0, seed);
        m.identity();
        // its vessels on up into the root
        m.paint(ROOT);
        m.bone(TISSUE, 0.45f, cy + 2.45f, -0.4f, 0.3f, cy + 3.2f, -0.2f, 0.36f, 0.36f, 0.05f);
        m.bone(TISSUE, -0.55f, cy + 2.35f, -0.65f, -0.3f, cy + 3.2f, -0.35f, 0.3f, 0.3f, 0.05f);
        m.paint(CHITIN_EDGE).box(TISSUE, 0, cy + 3.3f, -0.3f, 0.9f, 0.18f, 0.7f);
        m.paint(BLUE).bandY(0, 0.25f);
        // threads of root hanging under its apex, swaying with lag down their length
        float[] p = m.joints;
        for (int k = 0; k < 4; k++) {
            float ax = (k - 1.5f) * 0.32f, az = (k & 1) * 0.3f - 0.15f;
            p[0] = ax;
            p[1] = cy - 1.95f;
            p[2] = az;
            int n = 4 + (k & 1);
            float ang = 0, angZ = 0;
            for (int j = 1; j < n; j++) {
                ang += 0.16f * sin(t * 0.07f - j * 0.7f + k * 1.4f + seed);
                angZ += 0.12f * sin(t * 0.05f - j * 0.6f + k * 0.8f + seed);
                p[j * 3] = p[j * 3 - 3] + sin(ang) * 0.3f;
                p[j * 3 + 1] = p[j * 3 - 2] - cos(ang) * cos(angZ) * 0.3f;
                p[j * 3 + 2] = p[j * 3 - 1] + sin(angZ) * 0.3f;
            }
            for (int j = 0; j + 1 < n; j++) {
                float w = 0.08f - 0.012f * j;
                m.paint(j % 2 == 0 ? ROOT : ROOT_DEEP).bone(TISSUE, p[j * 3], p[j * 3 + 1], p[j * 3 + 2], p[j * 3 + 3], p[j * 3 + 4], p[j * 3 + 5], w, w, 0.02f);
            }
            int e = (n - 1) * 3;
            m.paint(BLUE_TIP).box(GLOW, p[e], p[e + 1] - 0.05f, p[e + 2], 0.05f, 0.05f, 0.05f);
        }
    }

    // ---- Form 1: a tendril ---------------------------------------------------------------------------------------

    /** Joints in a tendril. */
    static final int TENDRIL_JOINTS = 22;
    /** How far down a tendril its bloom sits (0 root, 1 tip): on the stretch that lies on the floor after a slam. */
    public static final float BLOOM_AT = 0.84f;

    /**
     * One of the Heart's six tendrils: a jointed chain of plate from {@code base} (where it leaves the root, xyz in the
     * mesh's frame) to {@code tip} (where its blade is), solved with FABRIK from a slack rest curve each frame (so it
     * hangs and bows, never pulls straight), a travelling wave running down it so it writhes, lagging out to its tip. Each
     * segment a block of plate (gold gone dark, or the Blight's) on a knuckle of root, a fin of plate along its back, the
     * Blight's lattice in bands. {@code slam} (0..1): it's hit the floor: its last third lies flat along the ground and its
     * fins splay. {@code bloom} (0..1) opens its weak point, low down the chain where it lies after a slam: a collar of
     * plate petals opening round a glowing core of the Blight. Its girth follows its length (so a chain from the vault to
     * the floor is thick as a door, a short one a post).
     */
    public static void tendril(CellMesh m, float t, float[] base, float[] tip, float slam, float bloom, int seed) {
        int n = TENDRIL_JOINTS;
        float[] p = m.joints, len = m.lens;
        float bx = base[0], by = base[1], bz = base[2], tx = tip[0], tz = tip[2];
        float sx = tx - bx, sy = tip[1] - by, sz = tz - bz, span = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (span < 1e-3f) {
            span = 1e-3f;
            sy = -1e-3f;
        }
        float sl = ease(slam);
        // its girth follows its length; the tip given is the ground under its blade, so it lies on it, not in it
        float w0 = Math.max(0.45f, Math.min(1.7f, span * 0.016f)), w1 = w0 * 0.38f;
        float ty = tip[1] + w1;
        float total = span * (1.16f - 0.08f * sl);
        float seg = total / (n - 1);
        // across it, level: the way the wave throws it
        float qx = -sz, qz = sx, ql = (float) Math.sqrt(qx * qx + qz * qz);
        if (ql < 1e-4f) {
            qx = 1;
            qz = 0;
        } else {
            qx /= ql;
            qz /= ql;
        }
        // the rest curve: down from the base first (it hangs), then out to the tip, the wave across it
        float amp = span * 0.08f * (1 - 0.6f * sl);
        float sagY = Math.min(by, ty) - span * 0.05f;
        for (int i = 0; i < n; i++) {
            float u = i / (float) (n - 1), a = (1 - u) * (1 - u), b = 2 * u * (1 - u), c = u * u;
            float cx = bx + (tx - bx) * 0.15f, cz = bz + (tz - bz) * 0.15f;
            float wave = amp * sin(t * 0.07f - u * 5.5f + seed) * 4 * u * (1 - u);
            float rise = span * 0.05f * sin(t * 0.05f - u * 4.0f + seed * 0.7f) * 4 * u * (1 - u) * (1 - sl);
            // held up, it hooks: its last stretch climbs over the tip and strikes down onto it, like a rearing snake
            float hook = u > 0.68f ? sin(PI * Math.min(1, (u - 0.68f) / 0.3f)) : 0;
            rise += span * 0.09f * hook * (1 - sl);
            p[i * 3] = a * bx + b * cx + c * tx + qx * wave;
            p[i * 3 + 1] = a * by + b * sagY + c * ty + rise;
            p[i * 3 + 2] = a * bz + b * cz + c * tz + qz * wave;
            if (i < n - 1) len[i] = seg;
        }
        CellIK.fabrik(p, n, len, tx, ty, tz, 12);
        // slammed: its last third laid along the floor (the ground under the tip), as it struck; its tip stretch never
        // through that ground, slammed or sweeping
        for (int i = 0; i < n; i++) {
            float u = i / (float) (n - 1);
            if (u < 0.62f) continue;
            float girth = w0 + (w1 - w0) * u, lay = ease((u - 0.62f) / 0.3f) * sl;
            if (lay > 0) p[i * 3 + 1] += (tip[1] + girth * 0.95f - p[i * 3 + 1]) * lay;
            p[i * 3 + 1] = Math.max(p[i * 3 + 1], tip[1] + girth * 0.95f);
        }
        int lattice = mix(BLUE, BLUE_TIP, 0.3f + 0.5f * sl);
        int at = Math.round((n - 1) * BLOOM_AT);
        for (int i = 0; i + 1 < n; i++) {
            float u = i / (float) (n - 2);
            float w = w0 + (w1 - w0) * u;
            int o = i * 3;
            float ax = p[o], ay = p[o + 1], az = p[o + 2], ex = p[o + 3], ey = p[o + 4], ez = p[o + 5];
            float dx = ex - ax, dy = ey - ay, dz = ez - az, dl = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dl < 1e-5f) continue;
            dx /= dl;
            dy /= dl;
            dz /= dl;
            // across (level where it can) and its back (up off it)
            float cx = dz, cz = -dx, cl = (float) Math.sqrt(cx * cx + cz * cz), cy = 0;
            if (cl < 1e-3f) {
                cx = 1;
                cz = 0;
                cl = 1;
            }
            cx /= cl;
            cz /= cl;
            float ux = cy * dz - cz * dy, uy = cz * dx - cx * dz, uz = cx * dy - cy * dx;
            if (uy < 0) {
                ux = -ux;
                uy = -uy;
                uz = -uz;
                cx = -cx;
                cz = -cz;
            }
            float mx = (ax + ex) / 2, my = (ay + ey) / 2, mz = (az + ez) / 2;
            // the root's sinew, joint to joint and on past each so the chain never parts where it bends; its knuckle at
            // the joint, square to the segment; then its plate, overlapping the next one's like scales
            m.paint(ROOT_DEEP).box(TISSUE, mx, my, mz, cx, cy, cz, ux, uy, uz, dx, dy, dz, w * (i % 2 == 0 ? 0.62f : 0.58f), w * (i % 2 == 0 ? 0.55f : 0.51f), dl * 0.5f + w * 0.7f);
            m.box(TISSUE, ax, ay, az, cx, cy, cz, ux, uy, uz, dx, dy, dz, w * 0.86f, w * 0.72f, w * 0.86f);
            boolean blight = hash(i, seed) < 0.4f;
            m.paint(blight ? BLIGHT_PLATE : i % 2 == 0 ? PLATE_TARNISH : PLATE);
            // neighbours a shade apart in girth, so where they overlap in a straight run no two faces share a plane
            float pw = i % 2 == 0 ? w : w * 0.95f;
            m.box(TISSUE, mx, my, mz, cx, cy, cz, ux, uy, uz, dx, dy, dz, pw, pw * 0.78f, dl * 0.5f + w * 0.12f);
            m.paint(blight ? CHITIN : PLATE_EDGE);
            m.face(TISSUE, 2, -1, 0.82f, 1, 1, 0.006f);
            if (blight || i % 3 == 0) {
                m.paint(lattice);
                m.bandZ(-0.55f, 0.07f);
                if (blight) m.inlay(2, -0.12f, -0.9f, 0.12f, 0.9f);
            }
            // a fin of plate along its back, raked toward the tip; slammed, they splay out sideways too
            float fin = w * (0.7f + 0.35f * hash(i + 31, seed)) * (1 + 0.5f * sl);
            float fy = w * 0.78f + fin * 0.5f;
            m.paint(i % 2 == 0 ? PLATE_EDGE : CHITIN_EDGE).box(TISSUE, mx + ux * fy, my + uy * fy, mz + uz * fy, cx, cy, cz, ux, uy, uz, dx, dy, dz,
                    w * 0.16f, fin * 0.5f, dl * 0.3f);
            if (sl > 0.05f && i > n / 2) {
                for (int side = -1; side <= 1; side += 2) {
                    float spl = side * (w + fin * 0.4f * sl);
                    m.paint(CHITIN_EDGE).box(TISSUE, mx + cx * spl + ux * w * 0.3f, my + cy * spl + uy * w * 0.3f, mz + cz * spl + uz * w * 0.3f,
                            ux, uy, uz, cx, cy, cz, dx, dy, dz, w * 0.12f, fin * 0.4f * sl, dl * 0.25f);
                }
            }
            if (i == at) bloom(m, mx, my, mz, cx, cy, cz, ux, uy, uz, dx, dy, dz, w, dl, t, bloom, seed);
        }
        // its blade: a wedge of plate, three spikes on it
        int e = (n - 1) * 3, d = (n - 2) * 3;
        float dx = p[e] - p[d], dy = p[e + 1] - p[d + 1], dz = p[e + 2] - p[d + 2], dl = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dl > 1e-5f) {
            float k = w1 * 2.6f;
            // pointing down at the ground, it lies along it instead of through it
            float low = tip[1] + w1 * 0.7f;
            if (p[e + 1] + dy / dl * k < low) {
                dy = (low - p[e + 1]) / k * dl;
                dl = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (dl < 1e-5f) {
                    dx = 1;
                    dl = 1;
                }
            }
            m.paint(BLIGHT_PLATE).bone(TISSUE, p[e], p[e + 1], p[e + 2], p[e] + dx / dl * k, p[e + 1] + dy / dl * k, p[e + 2] + dz / dl * k,
                    w1 * 1.4f, w1 * 0.5f, w1 * 0.2f);
            m.paint(lattice).bandZ(0.2f, 0.1f);
            for (int s = 0; s < 3; s++) {
                float a = s * TAU / 3 + seed, r = w1 * 0.9f, kk = k * (0.55f + 0.2f * s);
                float ox = p[e] + dx / dl * kk + cos(a) * r * 0.5f, oy = p[e + 1] + dy / dl * kk + sin(a) * r * 0.5f;
                m.paint(CHITIN_EDGE).box(TISSUE, ox, oy, p[e + 2] + dz / dl * kk, w1 * 0.22f, w1 * 0.9f, w1 * 0.22f, a, 0.4f, 0.6f * s);
            }
            m.paint(BLUE_TIP).box(GLOW, p[e] + dx / dl * k * 1.05f, p[e + 1] + dy / dl * k * 1.05f, p[e + 2] + dz / dl * k * 1.05f,
                    w1 * 0.25f, w1 * 0.25f, w1 * 0.25f);
        }
    }

    /**
     * A tendril's weak point on the segment at (mx, my, mz) (axes c across, u up, d along; w its half girth, dl its
     * length): six plate petals hinged round it, flush as a collar shut, opened back by {@code bloom} round a glowing
     * core of the Blight that swells and pulses.
     */
    private static void bloom(CellMesh m, float mx, float my, float mz, float cx, float cy, float cz, float ux, float uy, float uz, float dx, float dy,
                              float dz, float w, float dl, float t, float bloom, int seed) {
        float b = ease(bloom);
        float pulse = 0.85f + 0.15f * sin(t * 0.3f + seed);
        if (b > 0.02f) {
            float r = w * (0.9f + 0.6f * b) * pulse;
            m.paint(BLUE).box(GLOW, mx + ux * w * 0.4f, my + uy * w * 0.4f, mz + uz * w * 0.4f, cx, cy, cz, ux, uy, uz, dx, dy, dz, r, r, r * 0.9f);
            m.paint(0xDDF1FF).box(GLOW, mx + ux * (w * 0.4f + r * 0.6f), my + uy * (w * 0.4f + r * 0.6f), mz + uz * (w * 0.4f + r * 0.6f),
                    cx, cy, cz, ux, uy, uz, dx, dy, dz, r * 0.55f, r * 0.55f, r * 0.55f);
        }
        for (int k = 0; k < 6; k++) {
            // round its upper half (its underside lies on the floor once it's slammed)
            float a = 0.12f + k * (PI - 0.24f) / 5;
            float ca = cos(a), sa = sin(a);
            // the petal's outward direction round the segment, and how far it's opened back off it
            float ox = cx * ca + ux * sa, oy = cy * ca + uy * sa, oz = cz * ca + uz * sa;
            float open = b * 1.15f;
            float co = cos(open), so = sin(open);
            // hinged at the segment's front ring: rotated from lying along d to standing out along o
            float lx = dx * co + ox * so, ly = dy * co + oy * so, lz = dz * co + oz * so;
            float hl = w * 1.1f;
            float hx = mx + ox * w * 1.05f + dx * dl * 0.15f, hy = my + oy * w * 1.05f + dy * dl * 0.15f, hz = mz + oz * w * 1.05f + dz * dl * 0.15f;
            float qx = hx + lx * hl, qy = hy + ly * hl, qz = hz + lz * hl;
            m.paint(k % 2 == 0 ? CHITIN_EDGE : BLIGHT_PLATE).bone(TISSUE, hx, hy, hz, qx, qy, qz, w * 0.42f, w * 0.1f, 0.02f, ox, oy, oz);
            if (b > 0.02f) m.paint(BLUE_TIP).inlay(k % 2 == 0 ? 2 : 3, -0.2f, 0.2f, 0.2f, 0.95f);
        }
    }

    // ---- Form 2: the Fallen --------------------------------------------------------------------------------------

    /**
     * The Fallen (Form 2): the Heart dropped onto the iris and stood up on its root, a hulk about 5.5 blocks tall. Its body
     * is the Heart's ({@link #body}), hunched forward as a chest, its eye there; great pauldrons of plate; two legs of root,
     * thick and digitigrade, on planted feet ({@link CellIK#foot}, phased by {@code walk}, the distance walked); arms of
     * plate on root, the left a fist it knuckles along on, the right a huge hand. {@code charge} (0..1) lowers it, leans it
     * and throws its arms back; {@code grab} (0..1) raises the huge hand and closes it round whoever it catches (held at
     * {@link #GRIP_X}, {@link #GRIP_Y}, {@link #GRIP_Z}); {@code eyeOpen} (0..1, stunned) draws its lids back off the eye;
     * {@code shed} (0..1) takes its plate off (body, pauldrons, greaves) as it's hurt.
     */
    public static void fallen(CellMesh m, float t, float walk, float charge, float grab, float eyeOpen, float shed, int seed) {
        hulk(m, t, walk, charge, grab, eyeOpen, shed, 0, seed);
    }

    /**
     * Its last stand (Form 3): the Fallen braced wide, arms flung out, most of its plate gone and its eye wide, and the root
     * burst out of its back: six thick chains of root climbing up and back from a split in it that blazes with the Blight,
     * each writhing with a wave run up it and lagging to its end, where a bloom of the Blight burns (the six lances' marks).
     * {@code burst} (0..1) is how far they've torn out (at 0, the split only glows).
     */
    public static void lastStand(CellMesh m, float t, float burst, int seed) {
        float b = ease(burst);
        hulk(m, t, 0, 0.15f, 0, 1, 0.55f + 0.4f * b, 1, seed);
        float[] q = m.tmp;
        float rx = q[18], ry = q[19], rz = q[20];
        // the split it tore out of: the Blight blazing in it, a ring of broken plate round it
        m.paint(mix(BLUE, 0xDDF1FF, 0.3f + 0.4f * b)).box(GLOW, rx, ry, rz - 0.05f, 0.5f + 0.25f * b, 0.75f + 0.3f * b, 0.12f);
        for (int k = 0; k < 6; k++) {
            float a = k * TAU / 6 + 0.4f;
            m.paint(k % 2 == 0 ? PLATE_TARNISH : BLIGHT_PLATE).box(TISSUE, rx + cos(a) * 0.85f, ry + sin(a) * 1.0f, rz - 0.15f - 0.2f * b, 0.22f, 0.12f, 0.1f,
                    0, -0.6f * b, a);
        }
        if (b < 0.02f) return;
        float[] p = m.joints;
        for (int r = 0; r < 6; r++) {
            int n = 9;
            float spread = (r - 2.5f) / 2.5f;
            float yaw = PI + spread * 0.9f, pitch = 0.75f + 0.35f * (1 - Math.abs(spread)) + 0.12f * hash(r, seed);
            float seg = (0.75f + 0.25f * hash(r + 9, seed)) * b * 1.15f;
            p[0] = rx + spread * 0.35f;
            p[1] = ry + 0.1f * (r & 1);
            p[2] = rz - 0.1f;
            float ya = yaw, pa = pitch;
            for (int j = 1; j < n; j++) {
                // the wave runs up the root, lagging to its end; it curls over as it climbs
                ya += 0.12f * sin(t * 0.09f - j * 0.8f + r * 1.7f + seed) * b;
                pa += -0.11f + 0.08f * sin(t * 0.07f - j * 0.7f + r * 1.1f);
                float cp = cos(pa);
                p[j * 3] = p[j * 3 - 3] + sin(ya) * cp * seg;
                p[j * 3 + 1] = p[j * 3 - 2] + sin(pa) * seg;
                p[j * 3 + 2] = p[j * 3 - 1] + cos(ya) * cp * seg;
            }
            for (int j = 0; j + 1 < n; j++) {
                float w = (0.42f - 0.035f * j) * (0.6f + 0.4f * b);
                m.paint(j % 2 == 0 ? ROOT : ROOT_DEEP).bone(TISSUE, p[j * 3], p[j * 3 + 1], p[j * 3 + 2], p[j * 3 + 3], p[j * 3 + 4], p[j * 3 + 5], w, w, 0.06f);
                m.paint(CHITIN_EDGE).face(TISSUE, 2, -1, 0.75f, 1, 1, 0.006f);
                if (j % 2 == 1) m.paint(BLUE).bandZ(0, 0.12f);
                if (j % 3 == 1) {
                    // a shard of the Blight out of it
                    float h = 0.3f + 0.1f * hash(j + r * 7, seed);
                    m.paint(CHITIN_EDGE).box(TISSUE, p[j * 3 + 3], p[j * 3 + 4] + w + h * 0.4f, p[j * 3 + 5], 0.08f, h, 0.08f, j + r, 0.3f, -0.4f);
                }
            }
            int e = (n - 1) * 3;
            float g = (0.3f + 0.12f * sin(t * 0.25f + r)) * b;
            m.paint(BLUE).box(GLOW, p[e], p[e + 1], p[e + 2], g, g, g, r, 0.4f, 0.3f);
            m.paint(0xDDF1FF).box(GLOW, p[e], p[e + 1], p[e + 2], g * 0.55f, g * 0.55f, g * 0.55f, r + 0.7f, 0.2f, 0.1f);
        }
    }

    /** Pauldrons and greaves: which go as it sheds (after the body's own plates have started to). */
    private static final float SHED_LEFT = 0.35f, SHED_RIGHT = 0.6f, SHED_GREAVES = 0.75f;

    /**
     * The Fallen's whole body; {@code spread} (0..1) braces it wide with its arms flung out (its last stand). Leaves where
     * the root bursts from its back (xyz) in {@code m.tmp[18..20]}.
     */
    private static void hulk(CellMesh m, float t, float walk, float charge, float grab, float eyeOpen, float shed, float spread, int seed) {
        float c = ease(charge), g = ease(grab), sp = ease(spread);
        float cyc = walk / FALLEN_STRIDE * TAU;
        float bob = Math.abs(sin(cyc)) * 0.08f - 0.25f * c - 0.1f * sp;
        float breath = 0.04f * sin(t * 0.05f + seed);
        float beat = Math.max(0, sin(t * 0.18f + seed));
        beat = beat * beat * beat;
        float lean = 0.3f + 0.4f * c - 0.15f * g - 0.25f * sp, sway = 0.08f * sin(cyc) * (1 - c) + 0.1f * g;
        float chestY = 3.55f + bob + breath, chestZ = 0.15f + 0.35f * c;
        float s = 0.78f;
        float[] q = m.tmp;
        // the chest: the Heart's own body, hunched forward, its eye there; pauldrons on it
        m.frame(0, chestY, chestZ, sway, lean, 0.04f * sin(cyc));
        body(m, s, t, beat, eyeOpen, shed, seed);
        for (int side = -1; side <= 1; side += 2) {
            if (shed > (side < 0 ? SHED_LEFT : SHED_RIGHT)) continue;
            float big = side > 0 ? 1.15f : 1;
            m.paint(side > 0 ? PLATE : PLATE_TARNISH).box(TISSUE, side * 1.3f, 0.95f, 0, 0.62f * big, 0.2f, 0.7f * big, 0, 0, side * -0.35f);
            m.paint(PLATE_EDGE).face(TISSUE, 2, -1, -1, 1, -0.8f, 0.006f);
            m.paint(side > 0 ? BLIGHT_PLATE : PLATE).box(TISSUE, side * 1.55f, 0.62f, 0.05f, 0.42f * big, 0.16f, 0.55f * big, 0, 0, side * -0.75f);
            m.paint(BLUE).inlay(2, -0.85f, -0.1f, 0.85f, 0.1f);
        }
        // a hump of the Blight on its back, shards out of it
        m.paint(CHITIN_EDGE).box(TISSUE, 0, 0.75f, -1.0f, 0.75f, 0.6f, 0.35f, 0, -0.3f, 0);
        m.paint(BLUE).inlay(5, -0.7f, -0.08f, 0.7f, 0.08f);
        for (int i = 0; i < 5; i++) {
            float x = -0.6f + 0.3f * i, h = 0.35f + 0.18f * hash(i, seed);
            m.paint(CHITIN).box(TISSUE, x, 1.2f + h * 0.4f, -1.15f, 0.09f, h, 0.09f, 0, -0.7f, (i - 2) * 0.25f);
            m.paint(BLUE_TIP).box(GLOW, x + (i - 2) * 0.1f, 1.25f + h * 1.2f, -1.55f, 0.045f, 0.045f, 0.045f);
        }
        // where its limbs and its root hang from, in the world
        m.at(-1.45f, 0.55f, 0.05f, q, 9);
        m.at(1.55f, 0.55f, 0.05f, q, 12);
        m.at(0, 0.3f, -0.95f, q, 18);
        float hip = 2.25f + bob;
        m.identity();
        // the hips: a girdle of root under the chest
        m.paint(ROOT_DEEP).box(TISSUE, 0, hip + 0.1f, 0.1f, 0.85f, 0.32f, 0.55f, 0, 0.1f, 0);
        m.paint(BLUE).bandY(0, 0.1f);
        // legs of root, digitigrade: thigh, shin, a hock down to a splayed foot of root toes
        for (int side = -1; side <= 1; side += 2) {
            float[] f = q;
            float stance = 0.95f + 0.45f * sp;
            CellIK.foot(f, 3, side * stance, 0.1f, walk, FALLEN_STRIDE, 0.6f, side < 0 ? 0 : 0.5f, 0.55f);
            float fx = f[3], fy = f[4], fz = f[5] - 0.25f * c;
            float hx = side * 0.6f, hy = hip, hz = 0.1f;
            // the hock: the foot's heel, raised behind it
            float kx = fx, ky = fy + 0.85f, kz = fz - 0.35f;
            CellIK.knee(f, 0, hx, hy, hz, kx, ky, kz, 1.05f, 0.95f, side * 0.2f, 0, 1);
            m.paint(ROOT).bone(TISSUE, hx, hy, hz, f[0], f[1], f[2], 0.44f, 0.48f, 0.12f);
            m.paint(CHITIN_EDGE).face(TISSUE, 4, -1, -0.15f, 1, 0.15f, 0.006f);
            m.paint(ROOT_DEEP).bone(TISSUE, f[0], f[1], f[2], kx, ky, kz, 0.33f, 0.36f, 0.1f);
            m.paint(BLUE).bandZ(0.1f, 0.1f);
            m.paint(ROOT).bone(TISSUE, kx, ky, kz, fx, fy + 0.15f, fz + 0.15f, 0.22f, 0.22f, 0.08f);
            if (shed <= SHED_GREAVES) {
                // a greave of plate on its shin
                float gx = (f[0] + kx) / 2, gy = (f[1] + ky) / 2, gz = (f[2] + kz) / 2 + 0.25f;
                m.paint(side > 0 ? PLATE_TARNISH : BLIGHT_PLATE).box(TISSUE, gx, gy, gz, 0.3f, 0.45f, 0.08f, 0, -0.3f, 0);
                m.paint(PLATE_EDGE).face(TISSUE, 4, -1, 0.75f, 1, 1, 0.006f);
            }
            // toes of root, splayed and gripping
            for (int k = -1; k <= 1; k++) {
                float a = k * 0.55f + side * 0.1f;
                float tx = fx + sin(a) * 0.6f, tz = fz + 0.15f + cos(a) * 0.6f;
                m.paint(ROOT_DEEP).bone(TISSUE, fx, fy + 0.15f, fz + 0.15f, tx, fy + 0.08f, tz, 0.11f, 0.08f, 0.05f);
                m.paint(CHITIN_EDGE).box(TISSUE, tx + sin(a) * 0.1f, fy + 0.06f, tz + cos(a) * 0.1f, 0.07f, 0.06f, 0.1f, a, 0.3f, 0);
            }
            m.paint(ROOT_DEEP).bone(TISSUE, fx, fy + 0.15f, fz + 0.15f, fx, fy + 0.08f, fz - 0.45f, 0.1f, 0.08f, 0.04f);
        }
        // the left arm: plate on root down to a fist it knuckles along on
        {
            float sx = q[9], sy = q[10], sz = q[11];
            float swing = 0.45f * sin(cyc) * (1 - c);
            float hx = sx - 0.45f - 1.6f * sp, hy = 0.85f + 0.3f * Math.abs(sin(cyc)) + 2.6f * sp, hz = sz + 0.8f + swing - 1.3f * c;
            arm(m, sx, sy, sz, hx, hy, hz, -1, 1.55f, 1.55f, 0.3f, shed > SHED_LEFT, t, 0, seed);
        }
        // the right arm, the huge hand: knuckling along, flung back charging, raised and closed round whoever it grabs
        {
            float sx = q[12], sy = q[13], sz = q[14];
            float swing = -0.45f * sin(cyc) * (1 - c);
            float hx = sx + 0.5f, hy = 1.05f + 0.3f * Math.abs(sin(cyc)), hz = sz + 0.9f + swing - 1.4f * c;
            hx += (GRIP_X + 0.55f - hx) * g + 1.7f * sp;
            hy += (GRIP_Y - 0.15f - hy) * g + 2.8f * sp;
            hz += (GRIP_Z - 0.3f - hz) * g - 0.4f * sp;
            arm(m, sx, sy, sz, hx, hy, hz, 1, 1.7f, 1.75f, 0.4f, shed > SHED_RIGHT, t, Math.max(g, 0.25f * (1 - c) * (1 - sp)), seed);
        }
        // threads of root trailing from its hips, swaying with lag as it moves
        float[] p = m.joints;
        for (int k = 0; k < 3; k++) {
            p[0] = (k - 1) * 0.5f;
            p[1] = hip - 0.15f;
            p[2] = -0.35f;
            float ang = 0, angX = 0;
            int n = 5;
            for (int j = 1; j < n; j++) {
                ang += 0.14f * sin(t * 0.08f - j * 0.8f + k * 1.9f + seed);
                angX += -0.18f * c - 0.08f * Math.abs(sin(cyc)) + 0.1f * sin(t * 0.06f - j * 0.7f + k);
                p[j * 3] = p[j * 3 - 3] + sin(ang) * 0.38f;
                p[j * 3 + 1] = Math.max(0.1f, p[j * 3 - 2] - cos(ang) * cos(angX) * 0.38f);
                p[j * 3 + 2] = p[j * 3 - 1] + sin(angX) * 0.38f;
            }
            for (int j = 0; j + 1 < n; j++) {
                float w = 0.11f - 0.018f * j;
                m.paint(j % 2 == 0 ? ROOT : ROOT_DEEP).bone(TISSUE, p[j * 3], p[j * 3 + 1], p[j * 3 + 2], p[j * 3 + 3], p[j * 3 + 4], p[j * 3 + 5], w, w, 0.02f);
            }
        }
    }

    /**
     * An arm from shoulder to hand (two-bone, its elbow out and back): plate over root, a vambrace unless shed. The left
     * (side -1) ends in a blocky fist; the right (side 1) in a huge hand, four fingers of three blocks and a thumb, closed
     * by {@code close} (0..1) round the point in front of the palm.
     */
    private static void arm(CellMesh m, float sx, float sy, float sz, float hx, float hy, float hz, int side, float a, float b, float w, boolean bare, float t,
                            float close, int seed) {
        float[] k = m.tmp;
        CellIK.knee(k, 0, sx, sy, sz, hx, hy, hz, a, b, side * 0.8f, -0.1f, -0.6f);
        float ex = k[0], ey = k[1], ez = k[2];
        m.paint(ROOT).bone(TISSUE, sx, sy, sz, ex, ey, ez, w, w, w * 0.5f);
        m.paint(BLUE).bandZ(0.2f, 0.08f);
        if (!bare) {
            m.paint(side > 0 ? PLATE : PLATE_TARNISH).bone(TISSUE, sx, sy + 0.05f, sz, ex, ey + 0.05f, ez, w * 1.12f, w * 0.8f, -w * 0.4f);
            m.paint(PLATE_EDGE).face(TISSUE, 2, -1, -1, 1, -0.75f, 0.008f);
        }
        m.paint(ROOT_DEEP).box(TISSUE, ex, ey, ez, w * 1.05f, w * 1.05f, w * 1.05f, 0.4f, 0.3f, 0);
        m.paint(ROOT).bone(TISSUE, ex, ey, ez, hx, hy, hz, w * 0.9f, w * 0.9f, w * 0.3f);
        if (!bare) {
            m.paint(side > 0 ? BLIGHT_PLATE : PLATE).bone(TISSUE, ex, ey, ez, hx, hy, hz, w * 1.05f, w * 1.05f, -w * 0.6f);
            m.paint(BLUE).bandZ(0, 0.08f);
        }
        float dx = hx - ex, dy = hy - ey, dz = hz - ez, dl = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dl < 1e-5f) return;
        dx /= dl;
        dy /= dl;
        dz /= dl;
        if (side < 0) {
            // a fist: a block of root, knuckles of plate
            float fx = hx + dx * 0.32f, fy = hy + dy * 0.32f, fz = hz + dz * 0.32f;
            m.paint(ROOT_DEEP).bone(TISSUE, hx, hy, hz, fx, fy, fz, 0.36f, 0.32f, 0.12f);
            m.paint(CHITIN_EDGE).bone(TISSUE, fx, fy, fz, fx + dx * 0.12f, fy + dy * 0.12f, fz + dz * 0.12f, 0.38f, 0.2f, 0.04f);
            return;
        }
        // the huge hand: a palm, then fingers that curl toward close
        float pl = 0.75f;
        float px = hx + dx * pl, py = hy + dy * pl, pz = hz + dz * pl;
        // across the palm (level where it can), and the way the fingers curl (its inside)
        float cx = dz, cz = -dx, cl = (float) Math.sqrt(cx * cx + cz * cz);
        if (cl < 1e-3f) {
            cx = 1;
            cz = 0;
            cl = 1;
        }
        cx /= cl;
        cz /= cl;
        // its inside, the way the fingers curl: square to the forearm, down while it's open or knuckling, turned up to cup
        // whoever it closes on
        float ix = -dx * dy, iy = 1 - dy * dy, iz = -dz * dy, il = (float) Math.sqrt(ix * ix + iy * iy + iz * iz);
        if (il < 1e-3f) {
            ix = cx;
            iy = 0;
            iz = cz;
            il = 1;
        }
        float up = close < 0.5f ? -1 : 1;
        ix *= up / il;
        iy *= up / il;
        iz *= up / il;
        m.paint(ROOT).bone(TISSUE, hx, hy, hz, px, py, pz, 0.62f, 0.26f, 0.1f, -ix, -iy, -iz);
        m.paint(PLATE).bone(TISSUE, hx - ix * 0.2f, hy - iy * 0.2f, hz - iz * 0.2f, px - ix * 0.2f, py - iy * 0.2f, pz - iz * 0.2f, 0.66f, 0.1f, 0.05f, -ix, -iy, -iz);
        m.paint(BLUE).inlay(2, -0.7f, -0.1f, 0.7f, 0.1f);
        float cl2 = ease(close);
        float wig = 0.08f * sin(t * 0.1f + seed);
        for (int f = 0; f < 5; f++) {
            boolean thumb = f == 4;
            float across = thumb ? -0.75f : -0.48f + f * 0.32f;
            float ox = px + cx * across * (thumb ? 0.9f : 1), oy = py, oz = pz + cz * across * (thumb ? 0.9f : 1);
            if (thumb) {
                ox -= dx * 0.45f;
                oy -= dy * 0.45f;
                oz -= dz * 0.45f;
            }
            float jx = ox, jy = oy, jz = oz;
            float ang = (thumb ? 0.5f : 0.15f) + wig * (f - 1.5f) * 0.5f;
            float segL = thumb ? 0.36f : 0.4f;
            for (int j = 0; j < 3; j++) {
                ang += (0.15f + 0.55f * cl2) * (thumb ? 1.1f : 1);
                // bend from along the arm toward its inside
                float ca = cos(ang), sa = sin(ang);
                float vx = dx * ca + ix * sa, vy = dy * ca + iy * sa, vz = dz * ca + iz * sa;
                if (thumb) {
                    vx = vx * 0.7f - cx * 0.5f;
                    vy *= 0.7f;
                    vz = vz * 0.7f - cz * 0.5f;
                }
                float nx = jx + vx * segL, ny = Math.max(0.14f, jy + vy * segL), nz = jz + vz * segL;
                float fw = 0.13f - 0.02f * j;
                m.paint(j == 0 ? ROOT : j == 1 ? ROOT_DEEP : CHITIN_EDGE).bone(TISSUE, jx, jy, jz, nx, ny, nz, fw, fw, 0.04f);
                if (j == 1) m.paint(BLUE).bandZ(0, 0.12f);
                jx = nx;
                jy = ny;
                jz = nz;
            }
            m.paint(BLUE_TIP).box(GLOW, jx, jy, jz, 0.05f, 0.05f, 0.05f);
        }
    }
}
