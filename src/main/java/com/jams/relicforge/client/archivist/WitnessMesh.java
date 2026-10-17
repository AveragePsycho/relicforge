package com.jams.relicforge.client.archivist;

import static com.jams.relicforge.client.archivist.V.*;

/**
 * The Archivist's far body, the Witness (finale design B1, Jams's F13 A): wheel within wheel of pale gold and stone,
 * turning on different axes round a burning core that was the sun, every ring lined with eyes that open one at a time
 * to look at you, and long many-jointed arms unfolding from between the rings. The Blight takes it piece by piece:
 * arcs of ring re-printed as black comb on a lit seam of the Annex's blue, eyes sealed over with chitin plates, crowns
 * of spines, arms gone to chitin that hang apart on filaments. Its own parts turn slowly and out of time; the Blight's
 * move on the beat, so the two read apart from the ground.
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
    /** As many arms as the finale's state counts ({@code ArchivistState.ARMS}). */
    public static final int ARMS = 6;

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
        /** How hard each hand grips (0 open, 1 a fist of claws). */
        public float grip = 0.35f;
        /** The light coming up from the dish below (the screens' brightness), 0..1. */
        public float dish = 0.5f;
        /** How many arms the Blight holds ({@code ArchivistClient.armsBlighted()}), or -1 to follow {@link #blight}. */
        public int armsTaken = -1;
        /** Draw the core and rings (callers that sort arms apart build twice: body, then arms). */
        public boolean body = true;
        /** Draw the arms at all (the dark beyond the wall may draw its own). */
        public boolean arms = true;
        /** The Annex blue by default; any RGB. */
        public int hive = HIVE;
    }

    /** The body for {@code look}, into {@code out}, in body units. */
    public static void build(Look look, SkySink out) {
        Ctx c = new Ctx(look, out);
        if (look.body) {
            core(c);
            corona(c);
            for (int i = 0; i < RING_R.length; i++) ring(c, i);
        }
        if (look.arms) for (int j = 0; j < ARMS; j++) arm(c, j);
    }

    // ---- shared ---------------------------------------------------------------------------------------------------

    static final class Ctx {
        final Look look;
        final SkySink out;
        final float[] hive, eye;
        final float beat, pulse;
        final float a;

        Ctx(Look look, SkySink out) {
            this.look = look;
            this.out = out;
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
        float t = (float) c.look.time;
        // the axis wanders slowly round the vertical
        float wander = t * 0.00025f * (i % 2 == 0 ? 1 : -1) + i * 1.3f;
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

    /** How far ring {@code i} has turned: smoothly while it is its own, in steps on the beat once mostly the Blight's. */
    static float spin(Ctx c, int i) {
        float t = (float) c.look.time;
        float own = RING_SPIN[i] * t;
        if (taken(c, i) < 0.5f) return own;
        // the Blight drags it round a notch each beat
        float notch = (float) (Math.PI * 2 / RING_EYES[i]) * 0.25f;
        return RING_SPIN[i] * BEAT * c.beat * 0.6f + notch * (c.beat % 4) + i;
    }

    /** The share of ring {@code i} the Blight has taken: inner rings go first. */
    static float taken(Ctx c, int i) {
        float b = clamp(c.look.blight);
        return b <= 0 ? 0 : clamp(b * 1.35f - 0.05f * i);
    }

    /** Whether the part of ring {@code i} at {@code f} (0..1 round it) is the Blight's: it takes arcs, not specks. */
    static boolean blighted(Ctx c, int i, float f) {
        float share = taken(c, i);
        if (share <= 0) return false;
        float n = 0.65f * loop(f, 7 + i, 30 + i) + 0.35f * loop(f, 19 + i, 40 + i);
        return n < share * 0.95f + (share >= 1 ? 1 : 0);
    }

    static void ring(Ctx c, int i) {
        float[][] fr = frame(c, i);
        float[] axis = fr[0], uu = fr[1], vv = fr[2];
        float R = RING_R[i], W = RING_W[i], T = W * RING_T;
        float ro = R + T / 2, ri = R - T / 2;
        int segs = 64 + 12 * i;
        int eyes = RING_EYES[i];
        float[] gold = rgb(GOLD), deep = rgb(GOLD_DEEP), stone = rgb(STONE), stoneDeep = rgb(STONE_DEEP);
        for (int k = 0; k < segs; k++) {
            float f0 = (float) k / segs, f1 = (float) (k + 1) / segs;
            float t0 = (float) (Math.PI * 2 * f0), t1 = (float) (Math.PI * 2 * f1);
            float[] e0 = add(mul(uu, (float) Math.cos(t0)), mul(vv, (float) Math.sin(t0)));
            float[] e1 = add(mul(uu, (float) Math.cos(t1)), mul(vv, (float) Math.sin(t1)));
            boolean b = blighted(c, i, (f0 + f1) / 2);
            float[] lo = mul(axis, -W / 2), hi = mul(axis, W / 2);
            float[] o00 = add(mul(e0, ro), lo), o01 = add(mul(e0, ro), hi), o11 = add(mul(e1, ro), hi), o10 = add(mul(e1, ro), lo);
            float[] i00 = add(mul(e0, ri), lo), i01 = add(mul(e0, ri), hi), i11 = add(mul(e1, ri), hi), i10 = add(mul(e1, ri), lo);
            if (!b) {
                // the outer face: a pale band between darker rims, with an engraved line that glows a little
                float[] m0 = add(mul(e0, ro), mul(axis, -W * 0.3f)), m1 = add(mul(e0, ro), mul(axis, W * 0.3f));
                float[] n0 = add(mul(e1, ro), mul(axis, -W * 0.3f)), n1 = add(mul(e1, ro), mul(axis, W * 0.3f));
                c.lit(o00, m0, n0, o10, deep, 0.08f);
                c.lit(m0, m1, n1, n0, gold, 0.18f);
                c.lit(m1, o01, o11, n1, deep, 0.08f);
                // the inner face, lit by the core, and the sides
                c.lit(i00, i10, i11, i01, stone, 0.05f);
                c.lit(o00, o10, i10, i00, stoneDeep, 0.04f);
                c.lit(o01, i01, i11, o11, stoneDeep, 0.04f);
                if (k % 2 == 0) engraving(c, e0, e1, axis, ro, W, i, k);
            } else {
                comb(c, e0, e1, axis, ro, ri, W, i, k, segs);
            }
        }
        for (int e = 0; e < eyes; e++) {
            float f = (e + 0.5f) / eyes;
            float th = (float) (Math.PI * 2 * f);
            float[] er = add(mul(uu, (float) Math.cos(th)), mul(vv, (float) Math.sin(th)));
            float[] et = add(mul(uu, (float) -Math.sin(th)), mul(vv, (float) Math.cos(th)));
            float[] at = mul(er, ro + 6);
            if (blighted(c, i, f)) sealed(c, at, er, et, axis, W, i, e);
            else eye(c, at, er, et, axis, W, i, e);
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
     * seams between them glow, a few cells full of light, and a crown of spines that flexes on the beat.
     */
    static void comb(Ctx c, float[] e0, float[] e1, float[] axis, float ro, float ri, float W, int ring, int k, int segs) {
        float[] chitin = rgb(CHITIN), edge = rgb(CHITIN_EDGE);
        float[] lo = mul(axis, -W / 2), hi = mul(axis, W / 2);
        float[] o00 = add(mul(e0, ro), lo), o01 = add(mul(e0, ro), hi), o11 = add(mul(e1, ro), hi), o10 = add(mul(e1, ro), lo);
        float[] i00 = add(mul(e0, ri), lo), i01 = add(mul(e0, ri), hi), i11 = add(mul(e1, ri), hi), i10 = add(mul(e1, ri), lo);
        // the lit backing, then plates over it
        c.quad(o00, o01, o11, o10, c.seam(0.8f), 1);
        c.lit(i00, i10, i11, i01, chitin, 0);
        c.lit(o00, o10, i10, i00, edge, 0);
        c.lit(o01, i01, i11, o11, edge, 0);
        // a pointy hex comb laid round the whole ring, so the cells run on across segments
        float rad = W / 4.5f, dx = (float) Math.sqrt(3) * rad;
        float s0 = (float) (Math.PI * 2 * k / segs) * ro, s1 = (float) (Math.PI * 2 * (k + 1) / segs) * ro;
        float[] along = norm(sub(e1, e0));
        for (int row = 0; row < 3; row++) {
            float off = (row % 2) * dx / 2;
            float y = (row - 1) * 1.5f * rad;
            for (int col = (int) Math.ceil((s0 - off) / dx); col * dx + off < s1; col++) {
                float cs = col * dx + off;
                float fs = (cs - s0) / Math.max(1, s1 - s0);
                float[] e = norm(lerp(e0, e1, fs));
                float[] centre = add(mul(e, ro + 8), mul(axis, y));
                boolean resin = hash(ring * 7 + row, col, 13) < 0.14f;
                hexagon(c, centre, along, axis, rad * 0.9f, resin ? c.seam(1.3f) : chitin, resin ? 0 : 0.02f);
            }
        }
        // spines, flexing on the beat
        if (k % 3 == 0) {
            float flex = 0.25f * c.pulse;
            float len = W * (1.4f + 1.6f * hash(ring, k, 14));
            float[] e = norm(lerp(e0, e1, 0.5f));
            float[] base = mul(e, ro);
            float[] tip = add(base, add(mul(e, len), mul(axis, len * (flex + 0.3f * (hash(ring, k, 15) - 0.5f)))));
            float w = W * 0.12f;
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
                c.quad(pts[k0], pts[k1], pts[k1 + 1], pts[k0 + 1], lid ? c.shade(rgb, mid, n, 0.45f) : rgb, 1);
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

    /** Which arms the Blight takes first: an order of its own, not round the body. */
    static final int[] TAKE_ORDER = {3, 0, 4, 1, 5, 2};

    static boolean armTaken(Ctx c, int j) {
        int rank = 0;
        for (int k = 0; k < ARMS; k++) if (TAKE_ORDER[k] == j) rank = k;
        int taken = c.look.armsTaken >= 0 ? c.look.armsTaken : Math.round(clamp(c.look.blight) * ARMS);
        return rank < taken;
    }

    /** Where arm {@code j} comes out from between the rings, and which way. */
    static float[] armDir(int j) {
        float az = (float) (Math.PI * 2 * j / ARMS + 0.3f * (hash(j, 0, 50) - 0.5f));
        float el = (float) Math.toRadians(-15 + 45 * hash(j, 0, 51));
        return new float[] {(float) (Math.cos(el) * Math.cos(az)), (float) Math.sin(el), (float) (Math.cos(el) * Math.sin(az))};
    }

    static final int ARM_SEGS = 12;

    static void arm(Ctx c, int j) {
        Look l = c.look;
        boolean taken = armTaken(c, j);
        float[] dir = armDir(j);
        float[] root = mul(dir, 5800);
        // the sway: slow and its own, or snapped to the beat
        float t = taken ? c.beat * BEAT : (float) l.time;
        float sway = (float) Math.sin(t * 0.004f + j * 1.7f) * 0.35f;
        float[] side = square(dir);
        float[] folded = add(root, add(mul(V.rot(dir, side, sway), 5200), mul(new float[] {0, -1, 0}, 1200)));
        float[] target = folded;
        float reach = clamp(l.reach * 1.3f - 0.3f * hash(j, 1, 52));
        if (l.reachTo != null && j < l.reachTo.length && l.reachTo[j] != null) target = lerp(folded, l.reachTo[j], reach);
        if (taken && reach > 0) {
            // the Blight's arms tug at what they hold on the beat
            target = add(target, mul(new float[] {0, 1, 0}, 220 * c.pulse));
        }
        // a curve out of the body, round and down onto the target
        float span = len(sub(target, root));
        // out sideways first, so arms that reach into the dish come over the rim of the hole, not down its middle
        float[] flat = norm(new float[] {dir[0], dir[1] * (1 - reach) + 0.15f * reach, dir[2]});
        float[] c1 = add(root, mul(flat, span * 0.45f));
        float[] c2 = add(target, new float[] {0, span * 0.35f, 0});
        float[][] joints = new float[ARM_SEGS + 1][];
        for (int k = 0; k <= ARM_SEGS; k++) {
            float s = (float) k / ARM_SEGS;
            float[] p = bezier(root, c1, c2, target, s);
            // many-jointed: each joint kinks a little off the curve
            float kink = (k == 0 || k == ARM_SEGS) ? 0 : (hash(j, k, 53) - 0.5f) * span * 0.035f;
            joints[k] = add(p, mul(side, kink));
        }
        float[] gold = rgb(GOLD), deep = rgb(GOLD_DEEP), chitin = rgb(CHITIN), edge = rgb(CHITIN_EDGE);
        for (int k = 0; k < ARM_SEGS; k++) {
            float w0 = 300 - 170 * (float) k / ARM_SEGS, w1 = 300 - 170 * (float) (k + 1) / ARM_SEGS;
            float[] a = joints[k], b = joints[k + 1];
            if (taken) {
                // parts that hover apart, held by threads of light
                float[] d = sub(b, a);
                float[] a2 = mad(a, d, 0.09f), b2 = mad(a, d, 0.91f);
                prism(c, a2, b2, w0 * 0.9f, w1 * 0.9f, 6, k % 2 == 0 ? chitin : edge, chitin, 0.02f, k);
                seamLine(c, a2, b2, w0, w1, k);
                filament(c, b2, mad(a, d, 1.09f), w1 * 0.08f);
            } else {
                prism(c, a, b, w0, w1, 6, gold, deep, 0.1f, k);
                // a knuckle at each joint
                float[] d = norm(sub(b, a));
                prism(c, mad(b, d, -w1 * 0.25f), mad(b, d, w1 * 0.25f), w1 * 1.25f, w1 * 1.25f, 8, rgb(STONE), rgb(STONE_DEEP), 0.06f, k + 50);
            }
        }
        float[] tipDir = norm(sub(joints[ARM_SEGS], joints[ARM_SEGS - 1]));
        hand(c, joints[ARM_SEGS], tipDir, side, taken, j);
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

    /** A thread of hive light across a gap. */
    static void filament(Ctx c, float[] a, float[] b, float w) {
        float[] d = norm(sub(b, a));
        float[] x = square(d), y = cross(d, x);
        c.quad(mad(a, x, -w), mad(b, x, -w), mad(b, x, w), mad(a, x, w), c.seam(1.6f), 0.9f);
        c.quad(mad(a, y, -w), mad(b, y, -w), mad(b, y, w), mad(a, y, w), c.seam(1.6f), 0.9f);
    }

    /** A hand of long fingers ending in claws; {@link Look#grip} curls them. */
    static void hand(Ctx c, float[] at, float[] fwd, float[] side, boolean taken, int j) {
        float[] up = norm(cross(side, fwd));
        side = norm(cross(fwd, up));
        float[] gold = rgb(GOLD), deep = rgb(GOLD_DEEP), chitin = rgb(CHITIN), edge = rgb(CHITIN_EDGE);
        float[] c0 = taken ? chitin : gold, c1 = taken ? edge : deep;
        // the palm
        prism(c, at, mad(at, fwd, 420), 300, 360, 6, c0, c1, 0.06f, j);
        float[] palmEnd = mad(at, fwd, 420);
        float grip = clamp(c.look.grip + (taken ? 0.25f * c.pulse : 0.1f * (float) Math.sin(c.look.time * 0.01 + j)));
        for (int f = 0; f < 5; f++) {
            boolean thumb = f == 4;
            float across = thumb ? -1.4f : -0.75f + 0.5f * f;
            float[] p = thumb ? mad(mad(at, fwd, 150), side, -200) : mad(palmEnd, side, across * 150);
            float[] d = norm(add(fwd, mul(side, across * (thumb ? 0.9f : 0.18f))));
            float[] bend = norm(cross(d, up));
            float[] lens = thumb ? new float[] {380, 300, 260} : new float[] {560, 460, 380};
            float w = thumb ? 120 : 105;
            for (int k = 0; k < 3; k++) {
                d = norm(V.rot(d, bend, grip * 0.62f));
                float[] q = mad(p, d, lens[k]);
                boolean claw = k == 2;
                prism(c, p, q, w, claw ? 4 : w * 0.85f, 5, claw ? chitin : c0, claw ? edge : c1, claw ? 0 : 0.06f, j * 10 + f * 3 + k);
                if (taken && claw) seamLine(c, p, q, w, 4, k);
                p = q;
                w *= 0.85f;
            }
        }
    }
}
