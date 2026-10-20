package com.jams.relicforge.client.archivist;

import static com.jams.relicforge.client.archivist.V.*;

import com.jams.relicforge.core.archivist.inside.FleshPlan;
import com.jams.relicforge.core.archivist.inside.RingPlan;

/**
 * The Archivist's far body, the Witness (finale design B1, Jams's F13 A): wheel within wheel of pale gold and stone,
 * turning on different axes round a burning core that was the sun, every ring lined with eyes that open one at a time
 * to look at you; and outside them all a last, wider ring of floating hubs, gold orbs in gimbals strung on a thin
 * hoop, each holding a long many-jointed arm. The Blight takes it piece by piece:
 * arcs of ring re-printed as black comb on a lit seam of the Annex's blue, eyes sealed over with chitin plates, crowns
 * of spines, arms gone to chitin with lit seams. Its own parts turn slowly; the Blight's turn slower still or seize,
 * and its beat shows only as a pulse of light through its seams.
 *
 * <p>Built in body units (blocks), centred on the core, +y up. Plain Java: the game's sky ({@code ArchivistSky}), the
 * dark beyond the wall and tools/archivist_preview all draw from this one mesh. Callers sort what they get
 * ({@link SkyQuads#drawSorted}).
 */
public final class WitnessMesh {
    private WitnessMesh() {}

    /** The Annex's hive colour ({@code Aspect.ANNEX}): the Blight in the Archivist came up from there in a Kernel. */
    public static final int HIVE = 0x2E9BFF;
    /** The Blight's beat in ticks ({@code Rot.BEAT}). */
    public static final int BEAT = 40;

    /** The core's radius, and the rings': radius, band width along the axis, thickness. */
    public static final float CORE = 1250;
    static final float[] RING_R = {1500, 2250, 3100, 4050, 5150, 6400};
    static final float[] RING_W = {480, 580, 680, 780, 880, 980};
    static final float RING_T = 0.42f;
    /** Each ring's tilt (radians about x, then z) and how fast it turns (radians a tick). */
    static final float[][] RING_TILT = {{0.3f, 0.15f}, {0.95f, -0.3f}, {0.15f, 0.25f}, {0.7f, 0.4f}, {1.3f, -0.5f}, {0.4f, -0.2f}};
    static final float[] RING_SPIN = {0.0021f, -0.0016f, 0.0012f, -0.0010f, 0.0008f, -0.0006f};
    /** How many eyes line each ring. */
    static final int[] RING_EYES = {10, 13, 16, 19, 22, 26};
    /** As many arms as the finale's state counts ({@code ArchivistState.ARMS}), one on each hub. */
    public static final int ARMS = 6;
    /** The ring of hubs: its radius, a hub's radius, the hoop's band, its tilt (about x, then z) and turn a tick. */
    public static final float HUB_R = 8200, HUB = 560;
    static final float HOOP_W = 150;
    static final float[] HUB_TILT = {0.2f, -0.12f};
    static final float HUB_SPIN = 0.0003f;

    /**
     * The Return fought inside it (Jams 2026-10-19, I2A/I3A): the three inner rings, which the Blight takes first, are
     * the ring worlds players ride into. Ring one is mesh ring 2, two is 1, three is 0. Each is wider than a plain
     * ring so its inner face is a band of land, walled at both edges, in six districts round six great eyes.
     */
    public static final int WORLDS = 3, DISTRICTS = 6;
    /** Each ring world's width in blocks inside (index = mesh ring), and its walls' height. */
    public static final float[] WORLD_WIDTH = {64, 88, 192};
    public static final float WALL = 48;
    /** The back of a great eye in a district's floor (blocks across, on ring one) and the bulkheads between districts. */
    public static final float SOCKET = 24, BULKHEAD = 40;
    /** Blocks inside per body unit: ring one's inner face is 2,048 blocks round (I3A). */
    /**
     * Where the ring worlds sit once they show (Jams: spread out, so ring two no longer hangs a stone's throw over ring
     * one). Jams 2026-10-19: the ring next to the sun-eye a quarter larger and farther off it, the others pushed out to
     * match, and the body grown round them: rings four to six and the hubs move out too. No band reaches the next ring
     * or the core (RingWorldsTest checks).
     */
    static final float[] WORLD_R = {2125, 3250, 4375, 5050, 6150, 7350};
    static final float WORLD_HUB_R = 8900;
    public static final float INSIDE = 2048f / (float) (Math.PI * 2 * (4375 - 680 * 0.42f / 2));

    /** Ring {@code i}'s middle radius, body units, as far as the ring worlds show. */
    static float ringR(Look l, int i) {
        if (l.worlds <= 0) return RING_R[i];
        return RING_R[i] + (WORLD_R[i] - RING_R[i]) * clamp(l.worlds);
    }

    /** The hub ring's radius, body units, grown with the ring worlds. */
    static float hubR(Look l) {
        return l.worlds <= 0 ? HUB_R : HUB_R + (WORLD_HUB_R - HUB_R) * clamp(l.worlds);
    }

    /** Ring world {@code i}'s floor (its inner face) radius, body units, as it is inside. */
    public static float floorR(int i) {
        return WORLD_R[i] - RING_W[i] * RING_T / 2;
    }

    /** Ring {@code i}'s band's thickness, floor to outer face, body units. */
    public static float bandT(int i) {
        return RING_W[i] * RING_T;
    }

    static final int GOLD = 0xE6CF96, GOLD_DEEP = 0xA6864C, STONE = 0x948D7E, STONE_DEEP = 0x5A554C, LID = 0xD9BD8C,
            SCLERA = 0xFFF2D6, IRIS_IN = 0xFFE58A, IRIS_OUT = 0xE07A1C, LIMBUS = 0x5A2A08, PUPIL = 0x0C0705,
            CHITIN = 0x0D0E12, CHITIN_EDGE = 0x22252E, SUN = 0xFFF5D8, SUN_EDGE = 0xFFC060, SUN_IRIS = 0xE8561A, SUN_PUPIL = 0x0A0610;

    /** What the body is doing this frame. */
    public static final class Look {
        /** Ticks, for everything that moves. */
        public double time;
        /** How much of it the Blight has taken: 0 its own, 1 wholly the Blight's. */
        public float blight = 0.5f;
        /** How far the core (the sun) has opened: 0 a sun, 1 an eye. */
        public float open = 1;
        /** The share of its own eyes open just now. */
        public float eyes = 0.35f;
        /** What the eyes look at, in body units (the camera). */
        public float ex, ey = -10000, ez;
        /** Alpha over everything (a glimpse behind the screens is faint). */
        public float fade = 1;
        /** How far the arms have come out of their fold toward {@link #reachTo}, 0..1. */
        public float reach;
        /** Where each arm reaches, body units, or null for folded arms. */
        public float[][] reachTo;
        /**
         * A flap each hand holds, or null: {@link DomeTear#grip}'s edge, run and face, body units (relative to the
         * core, as {@link #reachTo}). The hand closes over the edge instead of curling in the air.
         */
        public float[][] hold;
        /**
         * rf438: points each arm runs through on its way to {@link #reachTo} (body units, shoulder first), or null: in
         * over the hole and down through it, so an arm reaching into the dish never cuts through the screens.
         */
        public float[][][] via;
        /**
         * rf438: each hand pointing straight down, one finger out (negative: not), and how far that finger is flicked
         * in a tap, 0..1. {@link #reachTo} is then the wrist, {@link #POINT_LEN} over the fingertip.
         */
        public float[] point;
        /**
         * Act 3's Fingers: which way each pointing hand's forefinger points (unit, body units), or null for straight
         * down; the hand's scale ({@code 0}: {@link #POINT_SC}); and the height (body units) under which a pointing
         * forefinger isn't drawn at all, because the world's own blocks carry it on from there (NaN: drawn whole).
         */
        public float[][] aim;
        public float[] handSc;
        public float worldTop = Float.NaN;
        /** How much of each pointing forefinger is left from its base knuckle, body units (severed past it), or null. */
        public float[] severAt;
        /** How hard each hand grips (0 open, 1 a fist of claws). */
        public float grip = 0.35f;
        /** The light coming up from the dish below (the screens' brightness), 0..1. */
        public float dish = 0.5f;
        /** How many arms the Blight holds ({@code ArchivistClient.armsBlighted()}), or -1 to follow {@link #blight}. */
        public int armsTaken = -1;
        /** Arms freed whatever the take order says, by bit (Act 3 frees them in the order they're fought). */
        public int freedMask;
        /** Draw the core and rings (callers that sort arms apart build twice: body, then arms). */
        public boolean body = true;
        /** Draw the glare round the core. */
        public boolean glare = true;
        /** Draw the arms at all (the dark beyond the wall may draw its own). */
        public boolean arms = true;
        /** The Annex blue by default; any RGB. */
        public int hive = HIVE;
        /**
         * How much of it is lost in the dark, 0..1: at 1 only its open eyes and the Blight's seams show (a glimpse
         * behind the screens should give away no more than that).
         */
        public float dim;
        /** How far the inner rings show as the ring worlds they are inside (I2A), 0 plain rings .. 1. */
        public float worlds;
        /** Per ring world (index = mesh ring 0..2), by district bit: spawners cleansed (gold again), great eye opened. */
        public int[] cleansed = new int[WORLDS], eyesOpen = new int[WORLDS];
        /**
         * Taken ground grafted onto the ring worlds' floors: {ring, f round it 0..1, across -1..1, radius in blocks}.
         * Act 1's cores, and the ones people board on.
         */
        public float[][] grafts;
        /** More segments round the rings and across their floors (seen from inside, close to). */
        public int detail = 1;
    }

    /** The body for {@code look}, into {@code out}, in body units. */
    public static void build(Look look, SkySink out) {
        Ctx c = new Ctx(look, out);
        if (look.body) {
            core(c);
            if (look.glare) corona(c);
            for (int i = 0; i < RING_R.length; i++) ring(c, i);
        }
        if (look.body) hubs(c);
        if (look.arms) for (int j = 0; j < ARMS; j++) arm(c, j);
    }

    /** A point on ring {@code i}'s outer face this frame, {@code f} (0..1) round it, body units. */
    public static float[] ringPoint(Look look, int i, float f) {
        float[][] fr = frame(new Ctx(look, (x, y, z, r, g, b, al) -> {}), i);
        float th = (float) (Math.PI * 2 * f), ro = ringR(look, i) + RING_W[i] * RING_T / 2;
        return add(mul(fr[1], ro * (float) Math.cos(th)), mul(fr[2], ro * (float) Math.sin(th)));
    }

    /** Arm {@code j}'s elbow this frame (its middle joint), body units: where the anchors beyond the wall tie on. */
    public static float[] elbowPoint(Look look, int j) {
        return armJoints(new Ctx(look, (x, y, z, r, g, b, al) -> {}), j)[ARM_SEGS / 2];
    }

    /** Where hub {@code j} is this frame, body units. */
    public static float[] hubPoint(Look look, int j) {
        return hubAt(new Ctx(look, (x, y, z, r, g, b, al) -> {}), j);
    }

    /**
     * Where arm {@code j}'s hand is this frame, body units: for the dark beyond the wall to tie anchors to, or for
     * effects at the grip.
     */
    public static float[] reachPoint(Look look, int j) {
        float[][] joints = armJoints(new Ctx(look, (x, y, z, r, g, b, a) -> {}), j);
        return joints[ARM_SEGS];
    }

    // ---- shared ---------------------------------------------------------------------------------------------------

    static final class Ctx {
        final Look look;
        final SkySink out;
        final float[] hive, eye;
        final float beat, pulse;
        final float a;

        /** Set while drawing what glows of itself (an open eye), so the dark doesn't swallow it. */
        boolean glowing;

        Ctx(Look look, SkySink out) {
            this.look = look;
            float dim = clamp(look.dim);
            this.out = dim <= 0 ? out : (x, y, z, r, g, b, al) -> {
                // the Blight's seams glow through the dark at half strength; open eyes in full
                boolean seam = b > 0.45f && b > r * 1.8f;
                float k = glowing ? 1 : seam ? 1 - dim * 0.5f : 1 - dim;
                out.v(x, y, z, r * k, g * k, b * k, al);
            };
            hive = rgb(look.hive);
            eye = new float[] {look.ex, look.ey, look.ez};
            float t = (float) (look.time / BEAT);
            beat = (float) Math.floor(t);
            // the seams flare on the beat and ebb before the next
            float f = t - beat;
            pulse = (float) Math.exp(-f * 4);
            a = look.fade;
        }

        /** Lit colour: the core lights what faces it, the dish lights undersides, gold glows a little of itself. */
        float[] shade(float[] base, float[] p, float[] n, float glow) {
            float[] toCore = norm(mul(p, -1));
            float core = Math.max(0, dot(n, toCore));
            float under = Math.max(0, -n[1]) * 0.45f * look.dish;
            float k = 0.22f + 0.75f * core + under + glow;
            return new float[] {base[0] * k + 0.05f * core, base[1] * k + 0.03f * core, base[2] * k};
        }

        /** One corner of a quad with its own colour (four in a row make the quad). */
        void vert(float[] p, float[] col) {
            out.v(p[0], p[1], p[2], col[0], col[1], col[2], a);
        }

        void quad(float[] p0, float[] p1, float[] p2, float[] p3, float[] c, float alpha) {
            out.quad(p0, p1, p2, p3, c, alpha * a);
        }

        /** A quad shaded by its own facing. */
        void lit(float[] p0, float[] p1, float[] p2, float[] p3, float[] base, float glow) {
            float[] n = norm(cross(sub(p1, p0), sub(p3, p0)));
            float[] mid = mul(add(add(p0, p1), add(p2, p3)), 0.25f);
            // double-sided: face whichever way is toward the core's light
            if (dot(n, mid) > 0) n = mul(n, -1);
            out.quad(p0, p1, p2, p3, shade(base, mid, n, glow), a);
        }

        float[] seam(float k) {
            float g = k * (0.55f + 0.45f * pulse);
            return new float[] {hive[0] * g, hive[1] * g, hive[2] * g};
        }
    }

    // ---- the core -------------------------------------------------------------------------------------------------

    /**
     * The sun that was: a burning ball whose surface splits across into lids and opens on an iris of darker fire round
     * a pupil of the dark outside. The Blight crusts patches of it in lit-edged chitin.
     */
    static void core(Ctx c) {
        Look l = c.look;
        float[] g = norm(c.eye);
        float[] h = square(g);
        float[] u = cross(h, g);
        int rows = 36, cols = 48;
        float t = (float) l.time;
        float open = clamp(l.open);
        float crust = clamp(l.blight) * 0.5f;
        float[][] pts = new float[(rows + 1) * (cols + 1)][];
        float[][] col = new float[pts.length][];
        for (int i = 0; i <= rows; i++) {
            float phi = (float) (Math.PI * i / rows);
            float sp = (float) Math.sin(phi), cp = (float) Math.cos(phi);
            for (int j = 0; j <= cols; j++) {
                float psi = (float) (Math.PI * 2 * j / cols);
                float x = sp * (float) Math.cos(psi), y = sp * (float) Math.sin(psi);
                float[] n = add(add(mul(g, cp), mul(h, x)), mul(u, y));
                pts[i * (cols + 1) + j] = mul(n, CORE);
                col[i * (cols + 1) + j] = coreColour(c, n, cp, x, y, psi, open, crust, t);
            }
        }
        for (int i = 0; i < rows; i++) {
            for (int j = 0; j < cols; j++) {
                int k0 = i * (cols + 1) + j, k1 = k0 + cols + 1;
                c.vert(pts[k0], col[k0]);
                c.vert(pts[k1], col[k1]);
                c.vert(pts[k1 + 1], col[k1 + 1]);
                c.vert(pts[k0 + 1], col[k0 + 1]);
            }
        }
    }

    static float[] coreColour(Ctx c, float[] n, float cp, float x, float y, float psi, float open, float crust, float t) {
        // the surface boils slowly
        float boil = 0.5f * hash((int) Math.floor((n[0] + 2) * 9 + t * 0.01f), (int) Math.floor((n[1] + 2) * 9 + (n[2] + 2) * 31), 5)
                + 0.5f * hash((int) Math.floor((n[0] + 2) * 23), (int) Math.floor((n[1] + 2) * 23 + (n[2] + 2) * 71 + t * 0.02f), 6);
        float limb = 1 - cp * cp;
        float[] sun = mix(rgb(SUN), rgb(SUN_EDGE), clamp(limb * 0.6f + boil * 0.25f));
        float[] colour = sun;
        // the opening: a slit across the front that widens into an eye
        if (cp > 0 && open > 0.01f) {
            float half = open * 0.62f * (float) Math.pow(Math.max(0, 1 - x * x / 0.81f), 0.7);
            if (Math.abs(y) < half) {
                float r = (float) Math.sqrt(x * x + y * y);
                float rings = 0.5f + 0.5f * (float) Math.sin(psi * 23 + boil * 3);
                if (r < 0.15f + 0.03f * (1 - open)) colour = rgb(SUN_PUPIL);
                else if (r < 0.48f) colour = mix(mix(rgb(SUN_IRIS), rgb(0xFF8A2A), (r - 0.15f) / 0.33f * 0.6f), rgb(0x6A1404), rings * 0.35f);
                else colour = mix(rgb(0x7A2208), rgb(0xD0581A), boil * 0.6f);
                // the lids' edges burn brightest
                float edge = half - Math.abs(y);
                if (edge < 0.035f) colour = mix(colour, rgb(0xFFFFFF), 0.7f);
            }
        }
        if (crust > 0) {
            float k = 0.5f * hash((int) Math.floor((n[0] + 2) * 5), (int) Math.floor((n[1] + 2) * 5 + (n[2] + 2) * 17), 8)
                    + 0.5f * hash((int) Math.floor((n[0] + 2) * 11), (int) Math.floor((n[1] + 2) * 11 + (n[2] + 2) * 37), 9);
            if (k < crust) colour = k > crust - 0.06f ? c.seam(1.1f) : rgb(CHITIN);
        }
        return colour;
    }

    /** A glare round the core, square to the eye, and a faint light on the dark round the whole body. */
    static void corona(Ctx c) {
        float[] g = norm(c.eye);
        float[] h = square(g), u = cross(h, g);
        float[] warm = rgb(0xFFD27A), far = rgb(0xFF9A4A);
        int around = 48;
        float[] radii = {CORE * 0.98f, CORE * 1.35f, CORE * 2.1f, CORE * 3.6f, CORE * 7f, CORE * 13f};
        float[] alpha = {0.9f, 0.55f, 0.28f, 0.13f, 0.05f, 0};
        float open = clamp(c.look.open);
        for (int k = 0; k < radii.length - 1; k++) {
            float[] c0 = mix(warm, far, k / 5f), c1 = mix(warm, far, (k + 1) / 5f);
            // an open eye throws less glare than a sun
            float a0 = alpha[k] * (1 - 0.3f * open), a1 = alpha[k + 1] * (1 - 0.3f * open);
            for (int j = 0; j < around; j++) {
                float t0 = (float) (Math.PI * 2 * j / around), t1 = (float) (Math.PI * 2 * (j + 1) / around);
                float[] d0 = add(mul(h, (float) Math.cos(t0)), mul(u, (float) Math.sin(t0)));
                float[] d1 = add(mul(h, (float) Math.cos(t1)), mul(u, (float) Math.sin(t1)));
                // pushed back behind the core so it sorts behind it
                float[] back = mul(g, -CORE * 1.05f);
                float[] p0 = add(back, mul(d0, radii[k])), p1 = add(back, mul(d0, radii[k + 1]));
                float[] p2 = add(back, mul(d1, radii[k + 1])), p3 = add(back, mul(d1, radii[k]));
                c.out.v(p0[0], p0[1], p0[2], c0[0], c0[1], c0[2], a0 * c.a);
                c.out.v(p1[0], p1[1], p1[2], c1[0], c1[1], c1[2], a1 * c.a);
                c.out.v(p2[0], p2[1], p2[2], c1[0], c1[1], c1[2], a1 * c.a);
                c.out.v(p3[0], p3[1], p3[2], c0[0], c0[1], c0[2], a0 * c.a);
            }
        }
    }

    // ---- the rings ------------------------------------------------------------------------------------------------

    /** Ring {@code i}'s frame this tick: its axis, and two directions round it. */
    static float[][] frame(Ctx c, int i) {
        float[] tilt = RING_TILT[i];
        // the axis wanders slowly round the vertical
        float wander = (float) (c.look.time * 0.00025 % (Math.PI * 2)) * (i % 2 == 0 ? 1 : -1) + i * 1.3f;
        float[] axis = {0, 1, 0};
        axis = rot(axis, new float[] {1, 0, 0}, tilt[0]);
        axis = rot(axis, new float[] {0, 0, 1}, tilt[1]);
        axis = rot(axis, new float[] {0, 1, 0}, wander);
        float[] uu = square(axis), vv = cross(axis, uu);
        float spin = spin(c, i);
        float cs = (float) Math.cos(spin), sn = (float) Math.sin(spin);
        float[] u2 = add(mul(uu, cs), mul(vv, sn)), v2 = add(mul(vv, cs), mul(uu, -sn));
        return new float[][] {axis, u2, v2};
    }

    /**
     * How far ring {@code i} has turned: smoothly while it is its own, and smoothly but slower and out of step once
     * mostly the Blight's (Jams 2026-10-19: the Blight's beat shows in its light, not in parts jerking about).
     */
    static float spin(Ctx c, int i) {
        double t = c.look.time;
        if (taken(c, i) < 0.5f) return (float) (RING_SPIN[i] * t % (Math.PI * 2));
        return (float) (RING_SPIN[i] * t * 0.6 % (Math.PI * 2)) + i;
    }

    /** The share of ring {@code i} the Blight has taken: inner rings go first. */
    static float taken(Ctx c, int i) {
        float b = clamp(c.look.blight);
        return b <= 0 ? 0 : clamp(b * 1.35f - 0.05f * i);
    }

    /** Whether the part of ring {@code i} at {@code f} (0..1 round it) is the Blight's: it takes arcs, not specks. */
    static boolean blighted(Ctx c, int i, float f) {
        // a ring world is the Blight's district by district, until that district's spawners are cleansed
        if (world(c, i)) return (c.look.cleansed[i] >> district(f) & 1) == 0;
        float share = taken(c, i);
        if (share <= 0) return false;
        float n = 0.65f * loop(f, 7 + i, 30 + i) + 0.35f * loop(f, 19 + i, 40 + i);
        return n < share * 0.95f + (share >= 1 ? 1 : 0);
    }

    /** Where the eye looking at the body is, body units. */
    static float[] eyeAt(Ctx c) {
        return new float[] {c.look.ex, c.look.ey, c.look.ez};
    }

    static boolean world(Ctx c, int i) {
        return i < WORLDS && c.look.worlds > 0;
    }

    /** How far a ring world's spines may stand off its outer face before they'd reach the next ring out. */
    static float spineRoom(Ctx c, int i, float ro) {
        // the next ring out's nearest reach (its floor, or a ring world's), or the hubs past ring six
        float next = i + 1 < RING_R.length ? ringR(c.look, i + 1) - RING_W[i + 1] * RING_T / 2 : hubR(c.look) - HUB;
        return Math.max(0, (next - ro) * 0.45f);
    }

    /** The farthest any part of ring {@code i}'s band reaches from the core, and the nearest its floor comes. */
    public static float reachOut(int i) {
        float ro = WORLD_R[i] + RING_W[i] * RING_T / 2, half = (i < WORLDS ? WORLD_WIDTH[i] / INSIDE : RING_W[i]) / 2;
        return (float) Math.sqrt(ro * ro + half * half);
    }

    static int district(float f) {
        return Math.floorMod((int) Math.floor(f * DISTRICTS), DISTRICTS);
    }

    /** Ring {@code i}'s width along its axis: a ring world's floor, widened as it shows. */
    static float ringW(Ctx c, int i) {
        if (!world(c, i)) return RING_W[i];
        return RING_W[i] + (WORLD_WIDTH[i] / INSIDE - RING_W[i]) * clamp(c.look.worlds);
    }

    static void ring(Ctx c, int i) {
        float[][] fr = frame(c, i);
        float[] axis = fr[0], uu = fr[1], vv = fr[2];
        float R = ringR(c.look, i), W = ringW(c, i), T = RING_W[i] * RING_T;
        float ro = R + T / 2, ri = R - T / 2;
        boolean world = world(c, i);
        int segs = (64 + 12 * i) * Math.max(1, c.look.detail);
        int eyes = RING_EYES[i];
        float[] gold = rgb(GOLD), deep = rgb(GOLD_DEEP), stone = rgb(STONE), stoneDeep = rgb(STONE_DEEP);
        for (int k = 0; k < segs; k++) {
            float f0 = (float) k / segs, f1 = (float) (k + 1) / segs;
            float t0 = (float) (Math.PI * 2 * f0), t1 = (float) (Math.PI * 2 * f1);
            float[] e0 = add(mul(uu, (float) Math.cos(t0)), mul(vv, (float) Math.sin(t0)));
            float[] e1 = add(mul(uu, (float) Math.cos(t1)), mul(vv, (float) Math.sin(t1)));
            boolean b = blighted(c, i, (f0 + f1) / 2);
            // inside, the sky has no depth test, so a face turned away from the eye would paint over the one in front:
            // a ring world's floor only shows from the core's side of it, its outer face only from beyond it
            float seen = world ? dot(eyeAt(c), norm(add(e0, e1))) : 0;
            boolean outer = !world || seen > ro, under = world && seen < ri;
            float[] lo = mul(axis, -W / 2), hi = mul(axis, W / 2);
            float[] o00 = add(mul(e0, ro), lo), o01 = add(mul(e0, ro), hi), o11 = add(mul(e1, ro), hi), o10 = add(mul(e1, ro), lo);
            float[] i00 = add(mul(e0, ri), lo), i01 = add(mul(e0, ri), hi), i11 = add(mul(e1, ri), hi), i10 = add(mul(e1, ri), lo);
            if (!outer) {
                // only its edges and spines show from the floor's side
                c.lit(o00, o10, i10, i00, b ? rgb(CHITIN_EDGE) : stoneDeep, b ? 0 : 0.04f);
                c.lit(o01, i01, i11, o11, b ? rgb(CHITIN_EDGE) : stoneDeep, b ? 0 : 0.04f);
            } else if (!b) {
                // the outer face: a pale band between darker rims, with an engraved line that glows a little
                float[] m0 = add(mul(e0, ro), mul(axis, -W * 0.3f)), m1 = add(mul(e0, ro), mul(axis, W * 0.3f));
                float[] n0 = add(mul(e1, ro), mul(axis, -W * 0.3f)), n1 = add(mul(e1, ro), mul(axis, W * 0.3f));
                c.lit(o00, m0, n0, o10, deep, 0.08f);
                if (world) {
                    // a wide band in strips across, so the sky's painter's sort can't lift one long quad over its neighbours
                    int n = Math.max(1, Math.round(W * 0.6f / RING_W[i]) * 2);
                    for (int a = 0; a < n; a++) {
                        float s0 = -0.3f + 0.6f * a / n, s1 = -0.3f + 0.6f * (a + 1) / n;
                        c.lit(add(mul(e0, ro), mul(axis, W * s0)), add(mul(e0, ro), mul(axis, W * s1)), add(mul(e1, ro), mul(axis, W * s1)), add(mul(e1, ro), mul(axis, W * s0)), gold, 0.18f);
                    }
                } else {
                    c.lit(m0, m1, n1, n0, gold, 0.18f);
                }
                c.lit(m1, o01, o11, n1, deep, 0.08f);
                // the inner face, lit by the core, and the sides
                if (!world) c.lit(i00, i10, i11, i01, stone, 0.05f);
                c.lit(o00, o10, i10, i00, stoneDeep, 0.04f);
                c.lit(o01, i01, i11, o11, stoneDeep, 0.04f);
                if (k % 2 == 0) engraving(c, e0, e1, axis, ro, W, i, k);
            } else {
                comb(c, e0, e1, axis, ro, ri, W, RING_W[i], i, k, segs, !world, c.look.worlds > 0 ? spineRoom(c, i, ro) : Float.MAX_VALUE);
            }
            if (world) {
                if (under) floor(c, e0, e1, axis, ri, W, i, f0, f1);
                walls(c, e0, e1, axis, ri, W, b, i);
            }
        }
        if (world) {
            // six great eyes, one at the heart of each district, and the ring's own small eyes between them
            for (int d = 0; d < DISTRICTS; d++) {
                // ring one's eyes stand where its layout closes each district off; the others' at their districts' middles
                float f = i == WORLDS - 1 ? RingPlan.meshF(RingPlan.heart(d)) : (d + 0.5f) / DISTRICTS;
                float th = (float) (Math.PI * 2 * f);
                float[] er = add(mul(uu, (float) Math.cos(th)), mul(vv, (float) Math.sin(th)));
                float[] et = add(mul(uu, (float) -Math.sin(th)), mul(vv, (float) Math.cos(th)));
                float gw = lerp1(RING_W[i], W * 0.6f, clamp(c.look.worlds));
                // a bulkhead across the floor where the district before gives on to this one, its iris door lit
                float fb = (float) d / DISTRICTS, tb = (float) (Math.PI * 2 * fb);
                float[] eb = add(mul(uu, (float) Math.cos(tb)), mul(vv, (float) Math.sin(tb)));
                if (dot(eyeAt(c), eb) < ri) bulkhead(c, eb, axis, ri, W, blighted(c, i, fb + 1e-3f));
                if ((c.look.eyesOpen[i] >> d & 1) != 0) eye(c, mul(er, ro + 6), er, et, axis, gw, i, 100 + d);
                else sealed(c, mul(er, ro + 6), er, et, axis, gw, i, 100 + d);
            }
        }
        for (int e = 0; e < eyes; e++) {
            float f = (e + 0.5f) / eyes;
            if (world) {
                float gap = Math.abs(f * DISTRICTS - district(f) - 0.5f);
                if (gap < 0.3f) continue;
            }
            float th = (float) (Math.PI * 2 * f);
            float[] er = add(mul(uu, (float) Math.cos(th)), mul(vv, (float) Math.sin(th)));
            float[] et = add(mul(uu, (float) -Math.sin(th)), mul(vv, (float) Math.cos(th)));
            float[] at = mul(er, ro + 6);
            if (blighted(c, i, f)) sealed(c, at, er, et, axis, W, i, e);
            else eye(c, at, er, et, axis, W, i, e);
        }
    }

    static float lerp1(float a, float b, float t) {
        return a + (b - a) * t;
    }

    static final int TISSUE = 0xD8C3A2, TISSUE_DEEP = 0xA88B6A, GRASS = 0x4E7A2E, SOIL = 0x6B4A2E, PLATE = 0xC9AE74;
    /** Ring two, the Stacks (core.archivist.inside.StacksPlan): its ruled vellum nave, the gallery decks over the shelf
     *  rows, the shelving walls and their caps, as the blocks have them, so its arch overhead matches the floor. */
    static final int STACKS = WORLDS - 2, VELLUM = 0xE2D3AE, DECK = 0xB0915C, SHELF_TOP = 0x5A3A22, BOOKS = 0x6A3A2C, CAP = 0x3A3A44;

    /**
     * A ring world's floor, its inner face: pale tissue in six districts, each round the back of its great eye (a
     * sealed socket, or open on the dark outside); the Blight's lattice veins through districts it holds and gold ones
     * through cleansed districts; and the ground it took from the world, grafted in.
     */
    static void floor(Ctx c, float[] e0, float[] e1, float[] axis, float ri, float W, int i, float f0, float f1) {
        int across = 8 * Math.max(1, c.look.detail);
        float circ = (float) (Math.PI * 2 * ri);
        for (int a = 0; a < across; a++) {
            float a0 = -1 + 2f * a / across, a1 = -1 + 2f * (a + 1) / across;
            float[] p0 = add(mul(e0, ri), mul(axis, a0 * W / 2)), p1 = add(mul(e1, ri), mul(axis, a0 * W / 2));
            float[] p2 = add(mul(e1, ri), mul(axis, a1 * W / 2)), p3 = add(mul(e0, ri), mul(axis, a1 * W / 2));
            float[] col = floorColour(c, i, (f0 + f1) / 2, (a0 + a1) / 2, circ, W);
            if (col.length > 3) c.quad(p0, p1, p2, p3, col, 1);
            else c.lit(p0, p1, p2, p3, col, 0.12f);
        }
    }

    /** The floor's colour at {@code f} round, {@code a} across; a fourth value means it glows of itself. */
    static float[] floorColour(Ctx c, int i, float f, float a, float circ, float W) {
        int d = district(f);
        boolean clean = (c.look.cleansed[i] >> d & 1) != 0;
        // body units from the district's heart, along and across
        float ds = (f - (d + 0.5f) / DISTRICTS) * circ, da = a * W / 2;
        boolean riftHere = false;
        if (i == WORLDS - 1) {
            // ring one: its great eye and its rift where this world's seeded layout put them (RingPlan, FleshPlan)
            double r = RingPlan.OFFSET + (double) f * RingPlan.LEN;
            int rb = (int) Math.floor(r), rd = RingPlan.district(rb);
            ds = (float) ((RingPlan.toward(RingPlan.heart(rd), RingPlan.wrap(rb)) + (r - rb)) * circ / RingPlan.LEN);
            FleshPlan.District m = FleshPlan.of(rd);
            int l = RingPlan.local(RingPlan.wrap(rb)), z = (int) Math.floor(a * RingPlan.HALF);
            riftHere = m.rift != null && m.rift.has(l, z);
        }
        float socket = SOCKET / INSIDE * W / (WORLD_WIDTH[2] / INSIDE);
        float r = (float) Math.hypot(ds, da);
        if (r < socket) {
            if ((c.look.eyesOpen[i] >> d & 1) != 0) {
                // open: the iris's back is a window on the dark below
                return r > socket * 0.86f ? new float[] {1f, 0.86f, 0.5f, 1} : new float[] {0.05f, 0.04f, 0.06f, 1};
            }
            if (r > socket * 0.9f) return rgb(PLATE);
            if (r > socket * 0.84f) { float[] s = c.seam(1.2f); return new float[] {s[0], s[1], s[2], 1}; }
            if (Math.abs(da) < W * 0.012f) { float[] s = c.seam(1.5f); return new float[] {s[0], s[1], s[2], 1}; }
            return rgb(CHITIN);
        }
        if (i == STACKS) return stacksColour(ds * INSIDE, da * INSIDE);
        // ring one's rift, where its district rolled one: the dark below
        if (riftHere) return new float[] {0.03f, 0.02f, 0.03f, 1};
        if (c.look.grafts != null) {
            for (float[] g : c.look.grafts) {
                if ((int) g[0] != i) continue;
                float gs = g[1] - f;
                gs -= Math.round(gs);
                float gr = g[3] / INSIDE;
                float dx = gs * circ, dz = g[2] * W / 2 - da;
                float q = (float) Math.hypot(dx, dz);
                if (q < gr) return q > gr * 0.85f ? rgb(SOIL) : mix(rgb(GRASS), rgb(0x2E5A22), hash((int) (dx / 40), (int) (dz / 40), 31));
            }
        }
        // veins: thin lines along a warped grid
        float u = ds / (W * 0.18f) + 0.6f * loop(f, 24 + i, 50) * 3, v = da / (W * 0.18f) + 0.6f * loop(f, 31, 51 + i) * 3;
        float line = Math.min(Math.abs(u - Math.round(u)), Math.abs(v - Math.round(v)));
        if (line < 0.035f) {
            if (clean) return new float[] {1f, 0.85f, 0.45f, 1};
            float[] s = c.seam(1.1f);
            return new float[] {s[0], s[1], s[2], 1};
        }
        float sw = (float) (Math.sin(ds / (W * 0.11f) + 1.7f * Math.sin(da / (W * 0.13f))) * Math.sin(da / (W * 0.09f) + 1.3f * Math.sin(ds / (W * 0.17f))));
        float[] t = mix(rgb(TISSUE), rgb(TISSUE_DEEP), 0.3f + 0.3f * sw);
        // the Blight crusts what it holds
        if (!clean && sw > 0.55f) t = mix(rgb(CHITIN_EDGE), rgb(CHITIN), (sw - 0.55f) * 2);
        return t;
    }

    /** Ring two's floor seen from over it, {@code along} and {@code across} in blocks from a district's heart. */
    static float[] stacksColour(float along, float across) {
        float u = Math.abs(across);
        // the nave: vellum, faintly lined with its writing, the ink rules at its edge
        if (u < 12) return mix(rgb(VELLUM), rgb(0x2A2420), 0.1f);
        if (u < 15) return mix(rgb(VELLUM), rgb(0x2A2420), 0.45f);
        // the galleries' decks, the upper shelf rows' tops showing through the first (2 of every 12 along)
        float rows = u >= 30 && u < 40 ? 2 / 12f : 0;
        float[] deck = mix(rgb(DECK), rgb(SHELF_TOP), rows);
        return u >= 29 ? mix(deck, rgb(0x000000), 0.08f) : deck;
    }

    /** The wall across a ring world between two districts, with the iris door through its middle. */
    static void bulkhead(Ctx c, float[] e, float[] axis, float ri, float W, boolean blighted) {
        float h = BULKHEAD / INSIDE * clamp(c.look.worlds), door = 6 / INSIDE;
        float[] col = blighted ? rgb(CHITIN_EDGE) : rgb(PLATE);
        float[] t = norm(cross(axis, e));
        float thick = 4 / INSIDE;
        for (int side = -1; side <= 1; side += 2) {
            float[] a = add(mul(e, ri), mul(axis, side * door)), b = add(mul(e, ri), mul(axis, side * W / 2));
            float[] a1 = add(a, mul(e, -h)), b1 = add(b, mul(e, -h));
            c.lit(add(a, mul(t, -thick)), add(b, mul(t, -thick)), add(b1, mul(t, -thick)), add(a1, mul(t, -thick)), col, 0.35f);
            c.lit(add(a, mul(t, thick)), add(a1, mul(t, thick)), add(b1, mul(t, thick)), add(b, mul(t, thick)), col, 0.35f);
        }
        // over the door, and the door's lit rim
        float[] l0 = add(mul(e, ri - door * 2), mul(axis, -door)), l1 = add(mul(e, ri - door * 2), mul(axis, door));
        float[] h0 = add(mul(e, ri - h), mul(axis, -door)), h1 = add(mul(e, ri - h), mul(axis, door));
        c.lit(l0, l1, h1, h0, col, 0.35f);
        float[] d0 = add(mul(e, ri), mul(axis, -door)), d1 = add(mul(e, ri), mul(axis, door));
        c.quad(add(d0, mul(t, -thick * 1.2f)), add(d1, mul(t, -thick * 1.2f)), add(l1, mul(t, -thick * 1.2f)), add(l0, mul(t, -thick * 1.2f)),
                blighted ? c.seam(1.2f) : new float[] {1f, 0.92f, 0.65f}, 1);
    }

    /** A ring world's walls: gold plate standing in from both edges of its floor, crusted where the Blight holds. */
    static void walls(Ctx c, float[] e0, float[] e1, float[] axis, float ri, float W, boolean blighted, int i) {
        float h = WALL / INSIDE * clamp(c.look.worlds);
        boolean stacks = i == STACKS;
        // ring two's walls are shelving: books under a dark cap (StacksPlan.wall)
        float[] col = stacks ? rgb(BOOKS) : blighted ? rgb(CHITIN_EDGE) : rgb(PLATE);
        for (int side = -1; side <= 1; side += 2) {
            float[] off = mul(axis, side * W / 2), in = mul(axis, -side * W * 0.03f);
            float[] b0 = add(mul(e0, ri), off), b1 = add(mul(e1, ri), off);
            float[] t0 = add(add(mul(e0, ri - h), off), in), t1 = add(add(mul(e1, ri - h), off), in);
            c.lit(b0, b1, t1, t0, col, 0.35f);
            // a lit band along the top
            float[] u0 = add(mul(e0, ri - h * 0.92f), add(off, mul(in, 0.92f))), u1 = add(mul(e1, ri - h * 0.92f), add(off, mul(in, 0.92f)));
            if (stacks) c.lit(u0, u1, t1, t0, rgb(CAP), 0.1f);
            else c.quad(u0, u1, t1, t0, blighted ? c.seam(1.0f) : new float[] {1f, 0.9f, 0.6f}, 1);
        }
    }

    /** Glyph marks between the eyes, cut in the band and faintly lit. */
    static void engraving(Ctx c, float[] e0, float[] e1, float[] axis, float ro, float W, int ring, int k) {
        if (hash(ring, k, 11) > 0.5f) return;
        float[] warm = rgb(0xFFE8B0);
        float w = W * 0.06f;
        float off = (hash(ring, k, 12) - 0.5f) * W * 0.25f;
        float[] p0 = add(mul(e0, ro + 3), mul(axis, off - w)), p1 = add(mul(e0, ro + 3), mul(axis, off + w));
        float[] p2 = add(mul(e1, ro + 3), mul(axis, off + w)), p3 = add(mul(e1, ro + 3), mul(axis, off - w));
        c.quad(p0, p1, p2, p3, mul(warm, 0.8f), 0.35f);
    }

    /**
     * An arc the Blight has re-printed: the ring's shape kept in black comb, plates on a backing of lit resin so the
     * seams between them glow, a few cells full of light, and a crown of spines held still (their tips pulse).
     */
    static void comb(Ctx c, float[] e0, float[] e1, float[] axis, float ro, float ri, float W, float size, int ring, int k, int segs, boolean inner, float room) {
        float[] chitin = rgb(CHITIN), edge = rgb(CHITIN_EDGE);
        float[] lo = mul(axis, -W / 2), hi = mul(axis, W / 2);
        float[] o00 = add(mul(e0, ro), lo), o01 = add(mul(e0, ro), hi), o11 = add(mul(e1, ro), hi), o10 = add(mul(e1, ro), lo);
        float[] i00 = add(mul(e0, ri), lo), i01 = add(mul(e0, ri), hi), i11 = add(mul(e1, ri), hi), i10 = add(mul(e1, ri), lo);
        // the lit backing, then plates over it
        int strips = Math.max(1, Math.round(W / size));
        for (int a = 0; a < strips; a++) {
            float s0 = -0.5f + (float) a / strips, s1 = -0.5f + (float) (a + 1) / strips;
            c.quad(add(mul(e0, ro), mul(axis, W * s0)), add(mul(e0, ro), mul(axis, W * s1)), add(mul(e1, ro), mul(axis, W * s1)), add(mul(e1, ro), mul(axis, W * s0)), c.seam(0.8f), 1);
        }
        if (inner) c.lit(i00, i10, i11, i01, chitin, 0);
        c.lit(o00, o10, i10, i00, edge, 0);
        c.lit(o01, i01, i11, o11, edge, 0);
        // a pointy hex comb laid round the whole ring, so the cells run on across segments
        // cells and spines keep a plain ring's size; a wider ring world's band just has more rows of them
        float rad = size / 4.5f, dx = (float) Math.sqrt(3) * rad;
        int rows = Math.max(3, Math.round(W / (1.5f * rad)));
        float s0 = (float) (Math.PI * 2 * k / segs) * ro, s1 = (float) (Math.PI * 2 * (k + 1) / segs) * ro;
        float[] along = norm(sub(e1, e0));
        for (int row = 0; row < rows; row++) {
            float off = (row % 2) * dx / 2;
            float y = (row - (rows - 1) / 2f) * 1.5f * rad;
            for (int col = (int) Math.ceil((s0 - off) / dx); col * dx + off < s1; col++) {
                float cs = col * dx + off;
                float fs = (cs - s0) / Math.max(1, s1 - s0);
                float[] e = norm(lerp(e0, e1, fs));
                float[] centre = add(mul(e, ro + 3), mul(axis, y));
                boolean resin = hash(ring * 7 + row, col, 13) < 0.14f;
                hexagon(c, centre, along, axis, rad * 0.9f, resin ? c.seam(1.3f) : chitin, resin ? 0 : 0.02f);
            }
        }
        // spines, standing still; only their lit tips pulse on the beat
        if (k % (3 * Math.max(1, c.look.detail)) == 0) {
            float flex = 0;
            float len = Math.min(size * (1.4f + 1.6f * hash(ring, k, 14)), room * (0.6f + 0.4f * hash(ring, k, 14)));
            float[] e = norm(lerp(e0, e1, 0.5f));
            float across = W > size * 1.5f ? (hash(ring, k, 16) - 0.5f) * (W - size) : 0;
            float[] base = add(mul(e, ro), mul(axis, across));
            float[] tip = add(base, add(mul(e, len), mul(axis, len * (flex + 0.3f * (hash(ring, k, 15) - 0.5f)))));
            float w = size * 0.12f;
            float[] side = norm(sub(e1, e0));
            float[] b0 = add(base, mul(side, -w)), b1 = add(base, mul(side, w));
            float[] b2 = add(base, mul(axis, w)), b3 = add(base, mul(axis, -w));
            c.lit(b0, b2, tip, tip, chitin, 0);
            c.lit(b2, b1, tip, tip, edge, 0);
            c.lit(b1, b3, tip, tip, chitin, 0);
            c.lit(b3, b0, tip, tip, edge, 0);
            // a lit tip
            float[] t0 = lerp(base, tip, 0.86f);
            c.quad(add(t0, mul(side, -w * 0.2f)), add(t0, mul(side, w * 0.2f)), tip, tip, c.seam(1.4f), 1);
        }
    }

    static void hexagon(Ctx c, float[] centre, float[] x, float[] y, float r, float[] colour, float glow) {
        float[][] p = new float[6][];
        for (int j = 0; j < 6; j++) {
            float a = (float) (Math.PI / 3 * j + Math.PI / 6);
            p[j] = add(centre, add(mul(x, r * (float) Math.cos(a)), mul(y, r * (float) Math.sin(a))));
        }
        if (glow > 0) {
            c.lit(p[0], p[1], p[2], p[3], colour, glow);
            c.lit(p[3], p[4], p[5], p[0], colour, glow);
        } else {
            c.quad(p[0], p[1], p[2], p[3], colour, 1);
            c.quad(p[3], p[4], p[5], p[0], colour, 1);
        }
    }

    // ---- eyes -----------------------------------------------------------------------------------------------------

    /**
     * How open eye {@code e} of ring {@code ring} is: each of its own eyes wakes on a slow cycle of its own, opening
     * over a few seconds, looking for a while and closing again; {@link Look#eyes} is the share awake.
     */
    static float openness(Ctx c, int ring, int e) {
        float period = 900 + 900 * hash(ring, e, 20);
        float t = (float) (c.look.time + hash(ring, e, 21) * period);
        long cycle = (long) Math.floor(t / period);
        float f = (t - cycle * period) / period;
        if (hash(ring * 31 + (int) cycle, e, 22) >= c.look.eyes) return 0;
        // open, hold, close; and a blink now and then
        float o = smooth(f / 0.12f) * (1 - smooth((f - 0.85f) / 0.12f));
        float blink = (f * 13) % 1;
        if (blink > 0.93f) o *= Math.abs(blink - 0.965f) / 0.035f;
        return o;
    }

    static final int EYE_U = 14, EYE_V = 8;

    /**
     * An eye on a ring's outer face: an almond of lid that parts on a pale eye, its iris turned to look at you.
     * {@code r} points out of the ring, {@code t} along it, {@code a} across it.
     */
    static void eye(Ctx c, float[] at, float[] r, float[] t, float[] a, float W, int ring, int e) {
        float ew = W * 0.62f, eh = W * 0.3f;
        float o = openness(c, ring, e);
        // where the iris sits: toward the eye's target, as far as the socket lets it
        float[] look = norm(sub(c.eye, at));
        float iu = clamp(dot(look, t) * 0.9f + 0.5f) * 2 - 1, iv = clamp(dot(look, a) * 0.9f + 0.5f) * 2 - 1;
        float ix = iu * ew * 0.35f, iy = iv * eh * 0.3f;
        float[][] pts = new float[(EYE_U + 1) * (EYE_V + 1)][];
        float[][] col = new float[pts.length][];
        for (int i = 0; i <= EYE_U; i++) {
            float u = -1 + 2f * i / EYE_U;
            float hh = (float) Math.pow(Math.max(0, 1 - u * u), 0.85);
            for (int j = 0; j <= EYE_V; j++) {
                float vp = -1 + 2f * j / EYE_V;
                float X = u * ew, Y = vp * hh * eh;
                // the eye bulges a little out of the band
                float bulge = (1 - u * u) * (1 - vp * vp) * W * 0.12f;
                pts[i * (EYE_V + 1) + j] = add(add(at, mul(r, bulge)), add(mul(t, X), mul(a, Y)));
                col[i * (EYE_V + 1) + j] = eyeColour(vp, X, Y, ix, iy, eh, o);
            }
        }
        for (int i = 0; i < EYE_U; i++) {
            for (int j = 0; j < EYE_V; j++) {
                int k0 = i * (EYE_V + 1) + j, k1 = k0 + EYE_V + 1;
                float[] cc = mix(mix(col[k0], col[k0 + 1], 0.5f), mix(col[k1], col[k1 + 1], 0.5f), 0.5f);
                float[] n = r;
                float[] mid = mul(add(add(pts[k0], pts[k1]), add(pts[k1 + 1], pts[k0 + 1])), 0.25f);
                // the open eye is lit from within: shade only the lids
                boolean lid = col[k0][3] + col[k1][3] + col[k0 + 1][3] + col[k1 + 1][3] > 2;
                float[] rgb = {cc[0], cc[1], cc[2]};
                c.glowing = !lid;
                c.quad(pts[k0], pts[k1], pts[k1 + 1], pts[k0 + 1], lid ? c.shade(rgb, mid, n, 0.45f) : rgb, 1);
                c.glowing = false;
            }
        }
    }

    /** RGB and, fourth, 1 where it is lid. */
    static float[] eyeColour(float vp, float X, float Y, float ix, float iy, float eh, float o) {
        float lidEdge = Math.abs(vp) - o;
        if (lidEdge > 0.06f) {
            float[] lid = mix(rgb(LID), rgb(GOLD_DEEP), clamp(Math.abs(vp) * 0.7f - 0.1f));
            return new float[] {lid[0], lid[1], lid[2], 1};
        }
        if (lidEdge > -0.04f) return new float[] {0.16f, 0.1f, 0.05f, 0};
        float d = (float) Math.hypot(X - ix, Y - iy) / eh;
        float[] c;
        if (Math.abs(X - ix) < eh * 0.11f && Math.abs(Y - iy) < eh * 0.62f) c = rgb(PUPIL);
        else if (d < 0.7f) c = mix(rgb(IRIS_IN), rgb(IRIS_OUT), d / 0.7f);
        else if (d < 0.82f) c = rgb(LIMBUS);
        else c = mix(rgb(SCLERA), rgb(0xD8B890), clamp(Math.abs(vp) * 0.8f));
        return new float[] {c[0] * 1.05f, c[1] * 1.05f, c[2] * 1.05f, 0};
    }

    /** An eye the Blight has sealed: a chitin plate over it, its edge and the line of the slit lit in the hive colour. */
    static void sealed(Ctx c, float[] at, float[] r, float[] t, float[] a, float W, int ring, int e) {
        float ew = W * 0.66f;
        float[] chitin = rgb(CHITIN);
        float[] lift = add(at, mul(r, W * 0.1f));
        // the lit rim, then the plate over it
        hexagon(c, add(at, mul(r, W * 0.06f)), t, a, ew * 0.78f, c.seam(1.1f), 0);
        hexagon(c, lift, t, a, ew * 0.68f, chitin, 0.03f);
        // the slit, where the eye still is
        float w = W * 0.022f;
        float[] up = add(lift, mul(r, 4));
        float jag = (hash(ring, e, 25) - 0.5f) * W * 0.06f;
        float[] p0 = add(up, add(mul(t, -ew * 0.5f), mul(a, -w))), p1 = add(up, add(mul(t, -ew * 0.5f), mul(a, w)));
        float[] p2 = add(up, add(mul(t, 0), mul(a, w + jag))), p3 = add(up, add(mul(t, 0), mul(a, -w + jag)));
        float[] p4 = add(up, add(mul(t, ew * 0.5f), mul(a, w))), p5 = add(up, add(mul(t, ew * 0.5f), mul(a, -w)));
        c.quad(p0, p1, p2, p3, c.seam(1.5f), 1);
        c.quad(p3, p2, p4, p5, c.seam(1.5f), 1);
    }

    // ---- the arms -------------------------------------------------------------------------------------------------

    /** Which arms the Blight takes first: 0 and 1 at the opening, 2 and 3 by the return (the anchors beyond the wall tie to these). */
    static final int[] TAKE_ORDER = {0, 1, 2, 3, 4, 5};

    static boolean armTaken(Ctx c, int j) {
        if ((c.look.freedMask >> j & 1) != 0) return false;
        int rank = 0;
        for (int k = 0; k < ARMS; k++) if (TAKE_ORDER[k] == j) rank = k;
        int taken = c.look.armsTaken >= 0 ? c.look.armsTaken : Math.round(clamp(c.look.blight) * ARMS);
        return rank < taken;
    }

    // ---- the hubs -------------------------------------------------------------------------------------------------

    /** The hub ring's frame this tick: its axis, and two directions round it. */
    static float[][] hubFrame(Ctx c) {
        float[] axis = rot(rot(new float[] {0, 1, 0}, new float[] {1, 0, 0}, HUB_TILT[0]), new float[] {0, 0, 1}, HUB_TILT[1]);
        float[] uu = square(axis), vv = cross(axis, uu);
        float spin = (float) (c.look.time * HUB_SPIN);
        float cs = (float) Math.cos(spin), sn = (float) Math.sin(spin);
        return new float[][] {axis, add(mul(uu, cs), mul(vv, sn)), add(mul(vv, cs), mul(uu, -sn))};
    }

    /** Hub {@code j}'s centre; it bobs a little off the hoop, slowly (less once taken). */
    static float[] hubAt(Ctx c, int j) {
        float[][] fr = hubFrame(c);
        float th = (float) (Math.PI * 2 * j / ARMS);
        float[] out = add(mul(fr[1], (float) Math.cos(th)), mul(fr[2], (float) Math.sin(th)));
        // rf436: a hub whose hand holds a flap keeps still on the beat, so the arm doesn't jolt the flap about
        boolean holds = holding(c, j) != null;
        float t = (float) c.look.time;
        float bob = (float) Math.sin(t * 0.006f + j * 2.1f) * (holds ? 40 : armTaken(c, j) ? 90 : 160);
        return add(mul(out, hubR(c.look)), mul(fr[0], bob));
    }

    /**
     * The outer ring: a thin hoop of gold and stone and, strung on it, a hub for each arm: a gold orb with one great
     * eye, held in two gimbals that turn about it. A hub the Blight has is a chitin orb on a lit seam, its gimbals
     * gone to comb and its eye sealed, with a crown of spines; the hoop beside it is comb too.
     */
    static void hubs(Ctx c) {
        float[][] fr = hubFrame(c);
        float[] axis = fr[0];
        int segs = 144;
        float[] gold = rgb(GOLD), deep = rgb(GOLD_DEEP), stone = rgb(STONE_DEEP);
        float T = HOOP_W * 0.5f;
        for (int k = 0; k < segs; k++) {
            float f0 = (float) k / segs, f1 = (float) (k + 1) / segs;
            float t0 = (float) (Math.PI * 2 * f0), t1 = (float) (Math.PI * 2 * f1);
            float[] e0 = add(mul(fr[1], (float) Math.cos(t0)), mul(fr[2], (float) Math.sin(t0)));
            float[] e1 = add(mul(fr[1], (float) Math.cos(t1)), mul(fr[2], (float) Math.sin(t1)));
            // the hub nearest this arc decides whose it is
            int near = Math.round((f0 + f1) / 2 * ARMS) % ARMS;
            float off = Math.abs(((f0 + f1) / 2 * ARMS) - Math.round((f0 + f1) / 2 * ARMS));
            boolean b = armTaken(c, near) && off < 0.32f + 0.1f * hash(near, k, 60);
            float ro = hubR(c.look) + T / 2, ri = hubR(c.look) - T / 2;
            if (b) {
                comb(c, e0, e1, axis, ro, ri, HOOP_W, HOOP_W, 6 + near, k, segs, true, Float.MAX_VALUE);
                continue;
            }
            float[] lo = mul(axis, -HOOP_W / 2), hi = mul(axis, HOOP_W / 2);
            float[] o00 = add(mul(e0, ro), lo), o01 = add(mul(e0, ro), hi), o11 = add(mul(e1, ro), hi), o10 = add(mul(e1, ro), lo);
            float[] i00 = add(mul(e0, ri), lo), i01 = add(mul(e0, ri), hi), i11 = add(mul(e1, ri), hi), i10 = add(mul(e1, ri), lo);
            c.lit(o00, o01, o11, o10, k % 6 == 0 ? deep : gold, 0.12f);
            c.lit(i00, i10, i11, i01, stone, 0.04f);
            c.lit(o00, o10, i10, i00, deep, 0.05f);
            c.lit(o01, i01, i11, o11, deep, 0.05f);
        }
        for (int j = 0; j < ARMS; j++) hub(c, j, fr);
    }

    static void hub(Ctx c, int j, float[][] fr) {
        boolean taken = armTaken(c, j);
        float[] at = hubAt(c, j);
        float[] outward = norm(at);
        float t = (float) c.look.time;
        // the orb
        float[] gold = rgb(GOLD), deep = rgb(GOLD_DEEP), chitin = rgb(CHITIN), edge = rgb(CHITIN_EDGE);
        int rows = 10, cols = 16;
        for (int i = 0; i < rows; i++) {
            for (int k = 0; k < cols; k++) {
                float[][] q = new float[4][];
                for (int v = 0; v < 4; v++) {
                    int ii = i + (v == 1 || v == 2 ? 1 : 0), kk = k + (v >= 2 ? 1 : 0);
                    float phi = (float) (Math.PI * ii / rows), psi = (float) (Math.PI * 2 * kk / cols);
                    q[v] = add(at, mul(new float[] {(float) (Math.sin(phi) * Math.cos(psi)), (float) Math.cos(phi), (float) (Math.sin(phi) * Math.sin(psi))}, HUB));
                }
                float[] col;
                if (taken) col = hash(j * 31 + i, k, 61) < 0.18f ? c.seam(1.2f) : (i + k) % 2 == 0 ? chitin : edge;
                else col = (i + k) % 2 == 0 ? gold : deep;
                if (taken && hash(j * 31 + i, k, 61) < 0.18f) c.quad(q[0], q[1], q[2], q[3], col, 1);
                else c.lit(q[0], q[1], q[2], q[3], col, taken ? 0.01f : 0.12f);
            }
        }
        // its eye, looking out and down at the world
        float[] look = norm(add(outward, new float[] {0, -1.2f, 0}));
        float[] et = norm(cross(look, new float[] {0, 1, 0}));
        float[] ea = cross(et, look);
        float[] eyeAt = add(at, mul(look, HUB * 0.98f));
        if (taken) sealed(c, eyeAt, look, et, ea, HUB * 1.05f, 9, j);
        else eye(c, eyeAt, look, et, ea, HUB * 1.05f, 9, j);
        // two gimbals turning about it on their own axes
        for (int g = 0; g < 2; g++) {
            // the Blight's gimbals have seized where they stood
            float spin = taken ? g * 0.9f + j : t * (0.004f + 0.002f * g) * (j % 2 == 0 ? 1 : -1) + j;
            float[] ax = rot(g == 0 ? fr[0] : outward, g == 0 ? outward : fr[0], spin);
            float[] u = square(ax), v = cross(ax, u);
            float R = HUB * (1.45f + 0.3f * g), Wg = HUB * 0.22f, Tg = HUB * 0.12f;
            int segs = 32;
            for (int k = 0; k < segs; k++) {
                float a0 = (float) (Math.PI * 2 * k / segs), a1 = (float) (Math.PI * 2 * (k + 1) / segs);
                float[] e0 = add(mul(u, (float) Math.cos(a0)), mul(v, (float) Math.sin(a0)));
                float[] e1 = add(mul(u, (float) Math.cos(a1)), mul(v, (float) Math.sin(a1)));
                float[] lo = mul(ax, -Wg / 2), hi = mul(ax, Wg / 2);
                float[] o00 = add(at, add(mul(e0, R), lo)), o01 = add(at, add(mul(e0, R), hi)), o11 = add(at, add(mul(e1, R), hi)), o10 = add(at, add(mul(e1, R), lo));
                float[] i00 = add(at, add(mul(e0, R - Tg), lo)), i01 = add(at, add(mul(e0, R - Tg), hi)), i11 = add(at, add(mul(e1, R - Tg), hi)), i10 = add(at, add(mul(e1, R - Tg), lo));
                if (taken) {
                    c.quad(o00, o01, o11, o10, k % 3 == 0 ? c.seam(1f) : chitin, 1);
                } else {
                    c.lit(o00, o01, o11, o10, gold, 0.15f);
                    c.lit(i00, i10, i11, i01, deep, 0.05f);
                }
                c.lit(o00, o10, i10, i00, taken ? edge : deep, 0.04f);
                c.lit(o01, i01, i11, o11, taken ? edge : deep, 0.04f);
            }
        }
        if (taken) {
            // a crown of spines, held still (their tips pulse)
            for (int k = 0; k < 7; k++) {
                float a = (float) (Math.PI * 2 * k / 7 + j);
                float[] d = norm(add(mul(fr[0], 0.6f + 0.5f * (float) Math.cos(a)), mul(norm(cross(fr[0], outward)), (float) Math.sin(a))));
                float len = HUB * (1.8f + 1.2f * hash(j, k, 62));
                float[] base = add(at, mul(d, HUB * 0.9f));
                float[] tip = add(base, mul(d, len));
                float[] x = square(d), y = cross(d, x);
                float w = HUB * 0.14f;
                c.lit(add(base, mul(x, -w)), add(base, mul(y, w)), tip, tip, chitin, 0);
                c.lit(add(base, mul(y, w)), add(base, mul(x, w)), tip, tip, edge, 0);
                c.lit(add(base, mul(x, w)), add(base, mul(y, -w)), tip, tip, chitin, 0);
                c.lit(add(base, mul(y, -w)), add(base, mul(x, -w)), tip, tip, edge, 0);
                c.quad(lerp(base, tip, 0.85f), add(lerp(base, tip, 0.85f), mul(x, w * 0.3f)), tip, tip, c.seam(1.4f), 1);
            }
        }
    }

    // ---- the arms -------------------------------------------------------------------------------------------------

    static final int ARM_SEGS = 12;

    /** The arm's joints, shoulder (under its hub) to wrist, this frame. */
    static float[][] armJoints(Ctx c, int j) {
        Look l = c.look;
        boolean taken = armTaken(c, j);
        float[] hub = hubAt(c, j);
        float[] outward = norm(new float[] {hub[0], 0, hub[2]});
        float[] root = add(hub, new float[] {0, -HUB * 0.9f, 0});
        // the sway: slow, the Blight's arms slower still
        float t = (float) l.time * (taken ? 0.6f : 1);
        float sway = (float) Math.sin(t * 0.004f + j * 1.7f) * 0.3f;
        float[] side = norm(cross(outward, new float[] {0, 1, 0}));
        // folded, it bends out from its hub at the elbow and tucks its hand back in under the body
        float[] folded = add(mul(V.rot(new float[] {hub[0], 0, hub[2]}, new float[] {0, 1, 0}, sway * 0.3f), 0.42f), new float[] {0, -6400, 0});
        float[] target = folded;
        float reach = clamp(l.reach * 1.3f - 0.3f * hash(j, 1, 52));
        if (l.reachTo != null && j < l.reachTo.length && l.reachTo[j] != null) target = lerp(folded, l.reachTo[j], reach);
        float span = len(sub(target, root));
        // out from its hub and over first, so arms that reach into the dish come over the rim of the hole
        float[] c1 = add(root, add(mul(outward, span * (0.62f - 0.44f * reach)), new float[] {0, -span * (0.05f + 0.07f * reach), 0}));
        float[] c2 = add(target, new float[] {0, span * 0.35f, 0});
        float[][] joints = new float[ARM_SEGS + 1][];
        float[][] via = l.via != null && j < l.via.length && reach >= 0.999f ? l.via[j] : null;
        float[][] through = null;
        if (via != null && via.length > 0) {
            // in over the hole and down through it: out from the hub, through each point, to the hand
            through = new float[via.length + 3][];
            through[0] = root;
            through[1] = add(root, add(mul(outward, span * 0.15f), new float[] {0, -span * 0.04f, 0}));
            System.arraycopy(via, 0, through, 2, via.length);
            through[via.length + 2] = target;
        }
        for (int k = 0; k <= ARM_SEGS; k++) {
            float s = (float) k / ARM_SEGS;
            float[] p = through != null ? spline(through, s, null) : bezier(root, c1, c2, target, s);
            // many-jointed: each joint kinks a little off the curve
            float kink = (k == 0 || k == ARM_SEGS) ? 0 : (hash(j, k, 53) - 0.5f) * span * 0.03f;
            joints[k] = add(p, mul(side, kink));
        }
        return joints;
    }

    static void arm(Ctx c, int j) {
        boolean taken = armTaken(c, j);
        float[][] joints = armJoints(c, j);
        float span = len(sub(joints[ARM_SEGS], joints[0]));
        // long reaches are thicker, so an arm let down from far off still reads as a limb
        float sc = Math.max(1, Math.min(1.6f, span / 12000));
        float[] side = norm(cross(norm(sub(joints[ARM_SEGS], joints[0])), new float[] {0, 1, 0}));
        if (len(side) < 0.5f) side = new float[] {1, 0, 0};
        float[] gold = rgb(GOLD), deep = rgb(GOLD_DEEP), chitin = rgb(CHITIN), edge = rgb(CHITIN_EDGE);
        // the shoulder: a socket on the hub's underside
        prism(c, add(joints[0], new float[] {0, HUB * 0.5f, 0}), joints[0], HUB * 0.8f, 330 * sc, 8, taken ? chitin : rgb(STONE), taken ? edge : rgb(STONE_DEEP), 0.06f, j + 90);
        // a small hand (Act 3's Fingers) gets a wrist to match: the last joints taper down to it
        float hs = handSc(c.look, j);
        float wrist = hs < POINT_SC ? 420 * hs : Float.MAX_VALUE;
        for (int k = 0; k < ARM_SEGS; k++) {
            float w0 = (300 - 170 * (float) k / ARM_SEGS) * sc, w1 = (300 - 170 * (float) (k + 1) / ARM_SEGS) * sc;
            if (wrist < w1) {
                int from = ARM_SEGS - 4;
                w0 = k < from ? w0 : w0 + (wrist - w0) * (float) (k - from) / 4;
                w1 = k + 1 < from ? w1 : w1 + (wrist - w1) * (float) (k + 1 - from) / 4;
            }
            float[] a = joints[k], b = joints[k + 1];
            if (taken) {
                // chitin segments, joined at knuckles like its own arm's, a lit seam along each
                prism(c, a, b, w0 * 0.9f, w1 * 0.9f, 6, k % 2 == 0 ? chitin : edge, chitin, 0.02f, k);
                seamLine(c, a, b, w0, w1, k);
                float[] d = norm(sub(b, a));
                prism(c, mad(b, d, -w1 * 0.25f), mad(b, d, w1 * 0.25f), w1 * 1.15f, w1 * 1.15f, 8, edge, chitin, 0.02f, k + 50);
            } else {
                prism(c, a, b, w0, w1, 6, gold, deep, 0.1f, k);
                // a knuckle at each joint
                float[] d = norm(sub(b, a));
                prism(c, mad(b, d, -w1 * 0.25f), mad(b, d, w1 * 0.25f), w1 * 1.25f, w1 * 1.25f, 8, rgb(STONE), rgb(STONE_DEEP), 0.06f, k + 50);
            }
        }
        float[] tipDir = norm(sub(joints[ARM_SEGS], joints[ARM_SEGS - 1]));
        float[] hold = holding(c, j);
        if (hold != null) holdHand(c, hold, taken, j);
        else if (c.look.point != null && j < c.look.point.length && c.look.point[j] >= 0) pointHand(c, joints[ARM_SEGS], side, taken, j, c.look.point[j]);
        else hand(c, joints[ARM_SEGS], tipDir, side, taken, j, Math.min(sc, 1.2f));
    }

    /** Arm {@code j}'s hand scale this frame. */
    static float handSc(Look l, int j) {
        return l.handSc != null && j < l.handSc.length && l.handSc[j] > 0 ? l.handSc[j] : POINT_SC;
    }

    /** How big a pointing hand is, and how far its fingertip is under the wrist. */
    public static final float POINT_SC = 1.2f, POINT_LEN = (420 + 560 + 460 + 380) * POINT_SC;

    /** How big a hand that holds a flap is. */
    static final float HOLD_SC = 1.2f;

    /** The flap arm {@code j}'s hand has hold of, once the arm has come all the way to it; else null. */
    static float[] holding(Ctx c, int j) {
        Look l = c.look;
        if (l.hold == null || j >= l.hold.length || l.hold[j] == null) return null;
        return clamp(l.reach * 1.3f - 0.3f * hash(j, 1, 52)) >= 0.999f ? l.hold[j] : null;
    }

    /** Where the wrist goes for a hand holding {@code hold} (same units as it). */
    public static float[] holdWrist(float[] hold) {
        float sc = HOLD_SC;
        float[] e = {hold[0], hold[1], hold[2]}, a = {hold[3], hold[4], hold[5]}, n = {hold[6], hold[7], hold[8]};
        return add(mad(e, a, 230 * sc), mul(n, -0.75f * 420 * sc));
    }

    /**
     * A hand closed over a flap's top edge: the palm just over the edge from behind, the fingers over it and down
     * the face toward the hole, clear of the sheet all the way so they never cut through it; the thumb down the back.
     */
    static void holdHand(Ctx c, float[] hold, boolean taken, int j) {
        float sc = HOLD_SC;
        float[] e = {hold[0], hold[1], hold[2]}, a = {hold[3], hold[4], hold[5]}, n = {hold[6], hold[7], hold[8]};
        float[] side = norm(cross(a, n));
        float[] gold = rgb(GOLD), deep = rgb(GOLD_DEEP), chitin = rgb(CHITIN), edge = rgb(CHITIN_EDGE);
        float[] c0 = taken ? chitin : gold, c1 = taken ? edge : deep;
        // rf436: held fast, no tugging, so the hand stays put on the flap
        float tug = 0.7f;
        float hp = 230 * sc, g = (110 + 20 * (1 - tug)) * sc;
        float[] wrist = holdWrist(hold);
        float[] palmEnd = add(mad(e, a, hp), mul(n, 0.15f * 420 * sc));
        prism(c, wrist, palmEnd, 300 * sc, 360 * sc, 6, c0, c1, 0.06f, j);
        for (int f = 0; f < 4; f++) {
            float[] off = mul(side, (-0.75f + 0.5f * f) * 150 * sc);
            float[] base = add(palmEnd, off);
            float[] k1 = add(add(mad(e, a, 120 * sc), mul(n, g + 60 * sc)), off);
            float[] k2 = add(add(mad(e, a, -260 * sc), mul(n, g)), off);
            float[] tip = add(add(mad(e, a, -560 * sc), mul(n, g * 0.6f)), off);
            float[][] pts = {base, k1, k2, tip};
            float w = 105 * sc;
            for (int k = 0; k < 3; k++) {
                boolean claw = k == 2;
                prism(c, pts[k], pts[k + 1], w, claw ? 4 : w * 0.85f, 5, claw ? chitin : c0, claw ? edge : c1, claw ? 0 : 0.06f, j * 10 + f * 3 + k);
                if (taken && claw) seamLine(c, pts[k], pts[k + 1], w, 4, k);
                w *= 0.85f;
            }
        }
        // the thumb, down the back of the flap
        float[] toff = mul(side, -260 * sc);
        float[] t0 = add(mad(wrist, a, -40 * sc), toff), t1 = add(add(mad(e, a, -220 * sc), mul(n, -g)), toff), t2 = add(add(mad(e, a, -480 * sc), mul(n, -g * 0.6f)), toff);
        prism(c, t0, t1, 120 * sc, 100 * sc, 5, c0, c1, 0.06f, j * 10 + 7);
        prism(c, t1, t2, 100 * sc, 4, 5, chitin, edge, 0, j * 10 + 8);
    }

    /**
     * The hands for a tear: each holds the flap its rip tore once there is one, and until then hangs over the place
     * its rip will tear. Fills {@code l.reachTo}, {@code l.hold} and {@code l.grip}, relative to {@code core}.
     */
    public static void placeHands(DomeTear.State s, Look l, float[] core) {
        l.reachTo = new float[ARMS][];
        l.hold = new float[ARMS][];
        boolean holding = false;
        for (int j = 0; j < ARMS; j++) {
            float[] g = DomeTear.grip(s, j);
            float[] p;
            if (g != null && j < DomeTear.RIPS && s.t < DomeTear.ripTime(j) + GRAB) g = null; // still coming from the blow
            if (g != null) {
                float[] h = g.clone();
                h[0] -= core[0];
                h[1] -= core[1];
                h[2] -= core[2];
                l.hold[j] = h;
                p = add(holdWrist(h), core);
                holding = true;
            } else if (j < DomeTear.RIPS) {
                p = strike(s, j);
            } else {
                float a = DomeTear.ripAngle(s, j % DomeTear.RIPS);
                float e = Math.max(DomeTear.edge(s, a), DomeTear.HOLE * 0.4f) + 500;
                float x = s.cx + e * (float) Math.cos(a), z = s.cz + e * (float) Math.sin(a);
                p = new float[] {x, DomeTear.vaultY((float) Math.hypot(x, z)) + 700, z};
            }
            l.reachTo[j] = sub(p, core);
        }
        l.grip = holding ? 0.85f : 0.45f;
    }

    /** Ticks after its rip that a hand takes to go from the blow to the top of the flap it tore. */
    static final float GRAB = 8;

    /**
     * Where hand {@code j}'s wrist is around its rip, dome units: hanging over the place it will strike, drawing up as
     * the moment comes, then slamming down so its claws hit the screens on the very tick its rip lands, so the tear
     * comes from the blow; then up after the flap it tore as the flap lifts, until it has hold of its top.
     */
    static float[] strike(DomeTear.State s, int j) {
        float[] hinge = DomeTear.landing(s, j);
        if (hinge == null) return new float[] {s.cx, DomeTear.vaultY((float) Math.hypot(s.cx, s.cz)) + 900, s.cz};
        // the claws reach about this far below the wrist: they meet the screens, they don't go through
        float[] hit = add(hinge, new float[] {0, 1000, 0});
        float[] over = add(hit, new float[] {0, 900, 0}), drawn = add(hit, new float[] {0, 1500, 0});
        double dt = DomeTear.ripTime(j) - s.t;
        if (dt > 14) return over;
        if (dt > 4) return lerp(over, drawn, smooth((float) (14 - dt) / 10));
        if (dt > 0) {
            // down hard: gathering speed all the way
            float k = (float) (4 - dt) / 4;
            return lerp(drawn, hit, k * k);
        }
        float[] g = DomeTear.grip(s, j);
        if (g == null) return hit;
        return lerp(hit, holdWrist(g), smooth((float) (-dt / GRAB)));
    }

    static float[] bezier(float[] p0, float[] p1, float[] p2, float[] p3, float s) {
        float u = 1 - s;
        return add(add(mul(p0, u * u * u), mul(p1, 3 * u * u * s)), add(mul(p2, 3 * u * s * s), mul(p3, s * s * s)));
    }

    /** A tapered prism from a to b, faces alternating two colours. */
    static void prism(Ctx c, float[] a, float[] b, float wa, float wb, int sides, float[] c0, float[] c1, float glow, int seed) {
        float[] d = norm(sub(b, a));
        float[] x = square(d), y = cross(d, x);
        for (int s = 0; s < sides; s++) {
            float t0 = (float) (Math.PI * 2 * s / sides), t1 = (float) (Math.PI * 2 * (s + 1) / sides);
            float[] r0 = add(mul(x, (float) Math.cos(t0)), mul(y, (float) Math.sin(t0)));
            float[] r1 = add(mul(x, (float) Math.cos(t1)), mul(y, (float) Math.sin(t1)));
            float[] p0 = mad(a, r0, wa / 2), p1 = mad(b, r0, wb / 2), p2 = mad(b, r1, wb / 2), p3 = mad(a, r1, wa / 2);
            float[] n = norm(add(r0, r1));
            float[] mid = mul(add(add(p0, p1), add(p2, p3)), 0.25f);
            c.quad(p0, p1, p2, p3, c.shade(s % 2 == 0 ? c0 : c1, mid, n, glow), 1);
        }
    }

    /** A lit seam along a chitin segment. */
    static void seamLine(Ctx c, float[] a, float[] b, float wa, float wb, int k) {
        float[] d = norm(sub(b, a));
        float[] x = square(d), y = cross(d, x);
        float[] n = (k % 2 == 0) ? x : y;
        float[] s = (k % 2 == 0) ? y : x;
        float[] p0 = add(mad(a, n, wa * 0.47f), mul(s, -wa * 0.04f)), p1 = add(mad(b, n, wb * 0.47f), mul(s, -wb * 0.04f));
        float[] p2 = add(mad(b, n, wb * 0.47f), mul(s, wb * 0.04f)), p3 = add(mad(a, n, wa * 0.47f), mul(s, wa * 0.04f));
        c.quad(p0, p1, p2, p3, c.seam(1.3f), 1);
    }

    /** A hand of long fingers ending in claws; {@link Look#grip} curls them. */
    static void hand(Ctx c, float[] at, float[] fwd, float[] side, boolean taken, int j, float sc) {
        float[] up = norm(cross(side, fwd));
        side = norm(cross(fwd, up));
        float[] gold = rgb(GOLD), deep = rgb(GOLD_DEEP), chitin = rgb(CHITIN), edge = rgb(CHITIN_EDGE);
        float[] c0 = taken ? chitin : gold, c1 = taken ? edge : deep;
        // the palm
        prism(c, at, mad(at, fwd, 420 * sc), 300 * sc, 360 * sc, 6, c0, c1, 0.06f, j);
        float[] palmEnd = mad(at, fwd, 420 * sc);
        float grip = clamp(c.look.grip + (taken ? 0.25f : 0) + 0.1f * (float) Math.sin(c.look.time * 0.01 + j));
        for (int f = 0; f < 5; f++) {
            boolean thumb = f == 4;
            // rf438: the fingers aren't still: a slow ripple runs across them, each a beat behind the last
            float fg = clamp(grip + 0.14f * (float) Math.sin(c.look.time * 0.11 - f * 0.9 + j * 1.3));
            float across = thumb ? -1.4f : -0.75f + 0.5f * f;
            float[] p = thumb ? mad(mad(at, fwd, 150 * sc), side, -200 * sc) : mad(palmEnd, side, across * 150 * sc);
            float[] d = norm(add(fwd, mul(side, across * (thumb ? 0.9f : 0.18f))));
            float[] bend = norm(cross(d, up));
            float[] lens = thumb ? new float[] {380, 300, 260} : new float[] {560, 460, 380};
            float w = (thumb ? 120 : 105) * sc;
            for (int k = 0; k < 3; k++) {
                d = norm(V.rot(d, bend, fg * 0.62f));
                float[] q = mad(p, d, lens[k] * sc);
                boolean claw = k == 2;
                prism(c, p, q, w, claw ? 4 : w * 0.85f, 5, claw ? chitin : c0, claw ? edge : c1, claw ? 0 : 0.06f, j * 10 + f * 3 + k);
                if (taken && claw) seamLine(c, p, q, w, 4, k);
                p = q;
                w *= 0.85f;
            }
        }
    }

    /**
     * rf438: a hand pointing straight down at what it's after, the forefinger out, the others curled under and
     * flexing, the thumb tucked; its fingertip exactly {@link #POINT_LEN} under the wrist. {@code flick}: the
     * forefinger bent back for the tap.
     */
    static void pointHand(Ctx c, float[] at, float[] side0, boolean taken, int j, float flick) {
        float sc = handSc(c.look, j);
        float[] aim = c.look.aim != null && j < c.look.aim.length ? c.look.aim[j] : null;
        float[] fwd = aim != null ? norm(aim) : new float[] {0, -1, 0};
        float[] side = aim != null ? norm(cross(fwd, new float[] {0, 1, 0})) : norm(new float[] {side0[0], 0, side0[2]});
        if (len(side) < 0.5f) side = new float[] {1, 0, 0};
        // curling toward the palm's own side
        float[] up = norm(cross(side, fwd));
        float[] gold = rgb(GOLD), deep = rgb(GOLD_DEEP), chitin = rgb(CHITIN), edge = rgb(CHITIN_EDGE);
        float[] c0 = taken ? chitin : gold, c1 = taken ? edge : deep;
        prism(c, at, mad(at, fwd, 420 * sc), 300 * sc, 360 * sc, 6, c0, c1, 0.06f, j);
        float[] palmEnd = mad(at, fwd, 420 * sc);
        for (int f = 0; f < 5; f++) {
            boolean thumb = f == 4, fore = f == 1;
            float across = thumb ? -1.4f : fore ? 0 : f == 0 ? -0.6f : f == 2 ? 0.5f : 0.95f;
            float[] p = thumb ? mad(mad(at, fwd, 150 * sc), side, -200 * sc) : mad(palmEnd, side, across * 150 * sc);
            float[] d = fore ? fwd.clone() : norm(add(fwd, mul(side, across * (thumb ? 0.9f : 0.18f))));
            float[] bend = norm(cross(d, up));
            float[] lens = thumb ? new float[] {380, 300, 260} : new float[] {560, 460, 380};
            // the forefinger straight but for the tap; the rest curled, flexing one after another
            float g = fore ? -0.12f * flick : thumb ? 0.75f : clamp(0.82f + 0.12f * (float) Math.sin(c.look.time * 0.14 - f * 1.1 + j));
            float w = (thumb ? 120 : 105) * sc;
            float left = fore && c.look.severAt != null && j < c.look.severAt.length ? c.look.severAt[j] : Float.MAX_VALUE;
            for (int k = 0; k < 3; k++) {
                if (!fore || k > 0) d = norm(V.rot(d, bend, g * 0.62f));
                float[] q = mad(p, d, lens[k] * sc);
                boolean claw = k == 2;
                if (left < lens[k] * sc) {
                    // severed: a stump, its end raw and lit where the threads tore out
                    float[] e = mad(p, d, Math.max(0, left));
                    float we = w + (w * 0.85f - w) * Math.max(0, left) / (lens[k] * sc);
                    if (left > 0) prism(c, p, e, w, we, 5, c0, c1, 0.06f, j * 10 + f * 3 + k);
                    prism(c, mad(e, d, -1.5f), e, we * 0.8f, we * 0.55f, 5, c.seam(1.8f), c.seam(1.4f), 1, j * 10 + f * 3 + k + 7);
                    break;
                }
                left -= lens[k] * sc;
                if (fore && !Float.isNaN(c.look.worldTop) && q[1] < c.look.worldTop) {
                    // the world's blocks carry it on from here: stop exactly at the build limit, at the width there
                    if (p[1] <= c.look.worldTop) break;
                    float cut = (p[1] - c.look.worldTop) / (p[1] - q[1]);
                    q = lerp(p, q, cut);
                    prism(c, p, q, w, w + (w * 0.85f - w) * cut, 5, c0, c1, 0.06f, j * 10 + f * 3 + k);
                    break;
                }
                prism(c, p, q, w, claw ? 4 : w * 0.85f, 5, claw ? chitin : c0, claw ? edge : c1, claw ? 0 : 0.06f, j * 10 + f * 3 + k);
                if (taken && claw) seamLine(c, p, q, w, 4, k);
                p = q;
                w *= 0.85f;
            }
        }
    }

}
