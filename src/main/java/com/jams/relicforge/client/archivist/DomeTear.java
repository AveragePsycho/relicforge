package com.jams.relicforge.client.archivist;

import static com.jams.relicforge.client.archivist.V.*;

/**
 * The dome smashed open (finale Act 1, Jams: "smashed and peeled open with violent force", no clean lid). Something
 * hits the sky from outside three times. The first blow cracks every screen over a few kilometres into a spiderweb of
 * dead pixels; the second bows the web inward; the third bursts it: the screens inside shatter and fall as burning
 * glass, and claws force the hole open, ripping the sky back in jagged strips that curl, hang, spark and twitch as the
 * screens keep trying to repair themselves. Debris rains for minutes. Later blows widen the wound ({@link State#wound}).
 *
 * <p>Works in the dome's own units (the frame {@code IndoorSky} builds the screens in: centred on the dome, floor at
 * y 0, crown at {@code CROWN}), so it lays straight onto the screens. Plain Java, shared with tools/archivist_preview:
 * the game asks it where the hole is ({@link #hole}), how far the web bows ({@link #bow}), and for the quads of
 * everything torn ({@link #build}).
 */
public final class DomeTear {
    private DomeTear() {}

    /** The dome's shape ({@code IndoorSky}): crown height, wall radius, and the paraboloid between. */
    public static final float CROWN = 5200, WALL = 15000, RIM = 2400;
    /** The screens' grid ({@code SkyScreens}): a ring every PANEL out from the crown, SEGS round. */
    public static final float PANEL = 250 * WALL / 3600;
    public static final int SEGS = 96;
    static final float CURVE = WALL * WALL / (2 * (CROWN - RIM));

    /** The blows, in ticks from the first: crack, bow, burst; then the claws force it open. */
    public static final float KNOCK_2 = 120, BURST = 240, OPENED = 640;
    /** The hole when first forced open, and how far the web of cracks runs past it. */
    public static final float HOLE = 3600, WEB = 2.0f;
    /** The screens' colour bars ({@code SkyScreens.BARS}), for screens trying to come back. */
    static final int[] BARS = {0xC0C0C0, 0xC0C000, 0x00C0C0, 0x00C000, 0xC000C0, 0xC00000, 0x0000C0};

    public static float vaultY(float r) {
        return CROWN - r * r / (2 * CURVE);
    }

    /** The screens' picture at a point of the dome (dome x, z), so torn pieces keep showing what they showed. */
    public interface Picture {
        float[] at(float x, float z);
    }

    /** The tear this frame. */
    public static final class State {
        /** Where it was struck, dome units. */
        public float cx, cz;
        /** Ticks since the first blow (negative: not struck yet). */
        public double t = -1;
        /** How far later blows have widened it: 0 as first burst, 1 at its widest. */
        public float wound;
        /** Where the eye is, dome units (sparks face it). */
        public float ex, ey = 70, ez;
        /** The screens' picture, for torn pieces; null paints them a flat sky blue. */
        public Picture picture;
        /** Seed for the shape of this tear (rips, strips). */
        public int seed = 1;

        public boolean struck() {
            return t >= 0;
        }

        public boolean burst() {
            return t >= BURST;
        }

        /** The hole's radius before rips and jags. */
        public float radius() {
            if (!burst()) return 0;
            float open = (float) Math.min(1, (t - BURST) / (OPENED - BURST));
            // the first burst is half the hole; the claws drag it the rest of the way
            float o = 0.45f + 0.55f * smooth(open);
            return HOLE * o * (1 + 2.1f * clamp(wound));
        }

        /** How far the web of cracks has spread: the first blow and second each drive it further. */
        public float web() {
            if (t < 0) return 0;
            float k1 = smooth((float) (t / 12)) * 0.55f;
            float k2 = t < KNOCK_2 ? 0 : smooth((float) ((t - KNOCK_2) / 12)) * 0.3f;
            float k3 = t < BURST ? 0 : 0.15f;
            return HOLE * WEB * (k1 + k2 + k3) * (1 + 1.6f * clamp(wound));
        }
    }

    // ---- the hole -------------------------------------------------------------------------------------------------

    /** The big rips the claws make: angle, width (radians), how far they run past the hole. */
    private static float[][] ripsMade;
    private static int ripsSeed;

    static float[][] rips(State s) {
        float[][] made = ripsMade;
        if (made != null && ripsSeed == s.seed) return made;
        made = makeRips(s);
        ripsMade = made;
        ripsSeed = s.seed;
        return made;
    }

    private static float[][] makeRips(State s) {
        int n = 7;
        float[][] out = new float[n][];
        for (int i = 0; i < n; i++) {
            float a = (float) (Math.PI * 2 * (i + 0.6f * hash(i, s.seed, 101)) / n);
            out[i] = new float[] {a, 0.12f + 0.16f * hash(i, s.seed, 102), 0.25f + 0.65f * hash(i, s.seed, 103)};
        }
        return out;
    }

    /** The hole's edge at angle {@code th} about the centre. */
    public static float edge(State s, float th) {
        float R = s.radius();
        if (R <= 0) return 0;
        float f = (float) ((th / (Math.PI * 2)) % 1 + 1) % 1;
        float jag = 0.6f * loop(f, 23, 110 + s.seed) + 0.4f * loop(f, 97, 111 + s.seed);
        // sawtooth jags: the screens tear along their own pixel rows
        float saw = ((f * 151) % 1) * 0.08f;
        float rip = 0;
        for (float[] r : rips(s)) {
            float d = Math.abs(angleDiff(th, r[0]));
            if (d < r[1]) rip = Math.max(rip, (float) Math.pow(1 - d / r[1], 1.6) * r[2]);
        }
        return R * (0.72f + 0.3f * jag + saw + rip);
    }

    static float angleDiff(float a, float b) {
        float d = (float) ((a - b) % (Math.PI * 2));
        if (d > Math.PI) d -= Math.PI * 2;
        if (d < -Math.PI) d += Math.PI * 2;
        return d;
    }

    /** Positive inside the hole (by how many blocks), negative on what's left of the screens. */
    public static float hole(State s, float x, float z) {
        if (!s.burst()) return -1;
        float dx = x - s.cx, dz = z - s.cz;
        float d = (float) Math.sqrt(dx * dx + dz * dz);
        return edge(s, (float) Math.atan2(dz, dx)) - d;
    }

    /** How far the screens sag inward here (blocks down): the web bows on the second blow, and recoils at the third. */
    public static float bow(State s, float x, float z) {
        if (s.t < KNOCK_2) return 0;
        float dx = x - s.cx, dz = z - s.cz;
        float d2 = dx * dx + dz * dz;
        float rb = HOLE * 1.6f;
        float shape = (float) Math.exp(-d2 / (rb * rb));
        float tt = (float) (s.t - KNOCK_2);
        // driven in, shuddering; deeper as the burst nears; after it, the torn rim stays sagged
        float depth = 380 * smooth(tt / 10) * (1 + 0.15f * (float) Math.sin(tt * 0.9f) * (float) Math.exp(-tt / 30));
        if (s.t > BURST - 30 && s.t < BURST) depth += 320 * smooth((float) (s.t - BURST + 30) / 30);
        if (s.burst()) depth = 260 + 60 * (float) Math.exp(-(s.t - BURST) / 20);
        return depth * shape;
    }

    // ---- the quads ------------------------------------------------------------------------------------------------

    /** Everything torn, for this frame, into {@code out} (dome units). */
    public static void build(State s, SkySink out) {
        if (!s.struck()) return;
        dead(s, out);
        cracks(s, out);
        flash(s, out);
        if (!s.burst()) return;
        rim(s, out);
        strips(s, out);
        shards(s, out);
        debris(s, out);
        sparks(s, out);
    }

    /** A point on the screens (bowed) at dome x, z, lifted {@code in} blocks inward. */
    static float[] onDome(State s, float x, float z, float in) {
        float r = (float) Math.sqrt(x * x + z * z);
        return new float[] {x, vaultY(r) - bow(s, x, z) - in, z};
    }

    static float[] picture(State s, float x, float z) {
        return s.picture != null ? s.picture.at(x, z) : rgb(0x5E8FD8);
    }

    // ---- cracks ---------------------------------------------------------------------------------------------------

    static final int RADIALS = 17, WEB_RINGS = 7, CRACK_STEPS = 14;

    /** The spiderweb: radial cracks out from the blow, rings of cracks between them, dead pixels glinting along both. */
    static void cracks(State s, SkySink out) {
        float web = s.web();
        if (web <= 0) return;
        float[][] radial = new float[RADIALS][];
        for (int i = 0; i < RADIALS; i++) radial[i] = new float[] {(float) (Math.PI * 2 * (i + 0.7f * hash(i, s.seed, 120)) / RADIALS), 0.55f + 0.45f * hash(i, s.seed, 121)};
        float[] black = rgb(0x050507);
        int frame = (int) Math.floor(s.t / 2);
        for (int i = 0; i < RADIALS; i++) {
            float len = web * radial[i][1];
            float th = radial[i][0];
            float[] prev = null;
            for (int k = 0; k <= CRACK_STEPS; k++) {
                float d = len * k / CRACK_STEPS;
                // zigzag: each step kinks off the line, and the kinks grow sharper further out
                float wob = (hash(i, k, 122 + s.seed) - 0.5f) * (0.05f + 0.1f * k / CRACK_STEPS);
                float a = th + wob;
                float[] p = {s.cx + d * (float) Math.cos(a), s.cz + d * (float) Math.sin(a)};
                if (prev != null) {
                    float w = 34 * (1 - 0.7f * k / CRACK_STEPS) + 10;
                    crackLine(s, out, prev, p, w, black, i * 31 + k, frame);
                    // a branch off now and then
                    if (k > 2 && hash(i, k, 126 + s.seed) < 0.3f) {
                        float ba = a + (hash(i, k, 127) < 0.5f ? -1 : 1) * (0.35f + 0.4f * hash(i, k, 128));
                        float bl = len * (0.08f + 0.12f * hash(i, k, 129));
                        float[] q = {p[0] + bl * (float) Math.cos(ba), p[1] + bl * (float) Math.sin(ba)};
                        crackLine(s, out, p, q, w * 0.6f, black, 5000 + i * 31 + k, frame);
                    }
                }
                prev = p;
            }
        }
        // the rings, sagging between the radials like a web
        for (int ring = 1; ring <= WEB_RINGS; ring++) {
            float rr = web * ring / (WEB_RINGS + 0.5f);
            for (int i = 0; i < RADIALS; i++) {
                int j = (i + 1) % RADIALS;
                if (rr > web * Math.min(radial[i][1], radial[j][1])) continue;
                if (hash(ring, i, 125 + s.seed) < 0.18f) continue;
                float a0 = radial[i][0], a1 = radial[j][0] + (j == 0 ? (float) Math.PI * 2 : 0);
                float[] prev = null;
                for (int k = 0; k <= 4; k++) {
                    float a = a0 + (a1 - a0) * k / 4;
                    float sag = 1 - 0.1f * (float) Math.sin(Math.PI * k / 4);
                    float[] p = {s.cx + rr * sag * (float) Math.cos(a), s.cz + rr * sag * (float) Math.sin(a)};
                    if (prev != null) crackLine(s, out, prev, p, 18, black, 1000 + ring * 97 + i * 7 + k, frame);
                    prev = p;
                }
            }
        }
    }

    /** Screens in the web gone dead: black, or snowing static, a few flickering back for a frame. */
    static void dead(State s, SkySink out) {
        float web = s.web();
        if (web <= 0) return;
        int frame = (int) Math.floor(s.t / 2);
        // a third of a screen at a time, on the screens' own grid (rings of PANEL, SEGS round)
        float step = PANEL / 2;
        int around = SEGS;
        float rc = (float) Math.hypot(s.cx, s.cz);
        int r0 = Math.max(0, (int) ((rc - web) / step)), r1 = (int) ((rc + web) / step);
        for (int ring = r0; ring <= r1; ring++) {
            float ra = ring * step, rb = ra + step, rm = ra + step / 2;
            for (int k = 0; k < around; k++) {
                double t0 = Math.PI * 2 * k / around, t1 = Math.PI * 2 * (k + 1) / around, tm = (t0 + t1) / 2;
                float x = rm * (float) Math.cos(tm), z = rm * (float) Math.sin(tm);
                float d = (float) Math.hypot(x - s.cx, z - s.cz);
                float chance = 0.16f * (1 - d / web);
                if (chance <= 0 || hash(ring, k, 135 + s.seed) > chance) continue;
                if (s.burst() && hole(s, x, z) > -step) continue;
                if (hash(ring * 3 + frame, k, 136) < 0.12f) continue;
                float[] c;
                if (hash(ring, k, 137) < 0.6f) c = rgb(0x07080A);
                else {
                    float v = 0.2f + 0.5f * hash(ring + frame * 7, k, 138);
                    c = new float[] {v, v, v};
                }
                float c0 = (float) Math.cos(t0), s0 = (float) Math.sin(t0), c1 = (float) Math.cos(t1), s1 = (float) Math.sin(t1);
                out.quad(onDome(s, ra * c0, ra * s0, 4), onDome(s, rb * c0, rb * s0, 4), onDome(s, rb * c1, rb * s1, 4), onDome(s, ra * c1, ra * s1, 4), c, 0.93f);
            }
        }
    }

    /** Each blow lands as a white flash over the web, gone in a few ticks. */
    static void flash(State s, SkySink out) {
        float a = 0;
        for (double at : new double[] {0, KNOCK_2, BURST}) {
            double since = s.t - at;
            if (since >= 0 && since < 10) a = Math.max(a, (float) (1 - since / 10) * 0.85f);
        }
        if (a <= 0) return;
        float R = Math.max(s.web(), HOLE) * 1.1f;
        float[] white = rgb(0xFFF8EC);
        int around = 48, rings = 6;
        for (int r = 0; r < rings; r++) {
            float r0 = R * r / rings, r1 = R * (r + 1) / rings;
            float a0 = a * (1 - (float) r / rings), a1 = a * (1 - (float) (r + 1) / rings);
            for (int k = 0; k < around; k++) {
                double t0 = Math.PI * 2 * k / around, t1 = Math.PI * 2 * (k + 1) / around;
                float[] p00 = onDome(s, s.cx + r0 * (float) Math.cos(t0), s.cz + r0 * (float) Math.sin(t0), 8);
                float[] p10 = onDome(s, s.cx + r1 * (float) Math.cos(t0), s.cz + r1 * (float) Math.sin(t0), 8);
                float[] p11 = onDome(s, s.cx + r1 * (float) Math.cos(t1), s.cz + r1 * (float) Math.sin(t1), 8);
                float[] p01 = onDome(s, s.cx + r0 * (float) Math.cos(t1), s.cz + r0 * (float) Math.sin(t1), 8);
                out.v(p00[0], p00[1], p00[2], white[0], white[1], white[2], a0);
                out.v(p10[0], p10[1], p10[2], white[0], white[1], white[2], a1);
                out.v(p11[0], p11[1], p11[2], white[0], white[1], white[2], a1);
                out.v(p01[0], p01[1], p01[2], white[0], white[1], white[2], a0);
            }
        }
    }

    /** One crack: a dark line, a row of dead pixels beside it in hot colours, flickering. */
    static void crackLine(State s, SkySink out, float[] a, float[] b, float w, float[] c, int id, int frame) {
        if (s.burst() && hole(s, (a[0] + b[0]) / 2, (a[1] + b[1]) / 2) > -40) return;
        float dx = b[0] - a[0], dz = b[1] - a[1];
        float l = (float) Math.sqrt(dx * dx + dz * dz);
        if (l < 1) return;
        float nx = -dz / l * w / 2, nz = dx / l * w / 2;
        out.quad(onDome(s, a[0] - nx, a[1] - nz, 6), onDome(s, b[0] - nx, b[1] - nz, 6), onDome(s, b[0] + nx, b[1] + nz, 6), onDome(s, a[0] + nx, a[1] + nz, 6), c, 0.95f);
        // dead pixels: blocks of stuck colour along the crack
        float[][] stuck = {rgb(0xFF2AD4), rgb(0x2AFFF0), rgb(0xFFFFFF), rgb(0x30FF40)};
        int n = Math.max(1, (int) (l / 160));
        for (int k = 0; k < n; k++) {
            float h = hash(id, k, 130);
            if (h > 0.55f) continue;
            // some flicker frame to frame
            if (hash(id * 7 + k, frame, 131) < 0.25f) continue;
            float f = (k + 0.5f) / n;
            float side = hash(id, k, 132) < 0.5f ? -1 : 1;
            float px = a[0] + dx * f + nx * side * 2.2f, pz = a[1] + dz * f + nz * side * 2.2f;
            float q = w * (0.5f + 0.9f * hash(id, k, 133));
            float[] col = stuck[(int) (hash(id, k, 134) * stuck.length) % stuck.length];
            out.quad(onDome(s, px - q, pz - q, 7), onDome(s, px + q, pz - q, 7), onDome(s, px + q, pz + q, 7), onDome(s, px - q, pz + q, 7), col, 0.85f);
        }
    }

    // ---- the rim --------------------------------------------------------------------------------------------------

    static final int RIM_STEPS = 220;

    /**
     * The hole's edge: the screens round it dead or fighting to come back (static, colour bars), the torn edge glowing
     * hot. Laid over the screens just outside the hole.
     */
    static void rim(State s, SkySink out) {
        float[] hot = rgb(0xFFB040), white = rgb(0xFFF0C0), dead = rgb(0x0A0A0D);
        int frame = (int) Math.floor(s.t / 3);
        for (int k = 0; k < RIM_STEPS; k++) {
            float t0 = (float) (Math.PI * 2 * k / RIM_STEPS), t1 = (float) (Math.PI * 2 * (k + 1) / RIM_STEPS);
            float e0 = edge(s, t0), e1 = edge(s, t1);
            float c0 = (float) Math.cos(t0), s0 = (float) Math.sin(t0), c1 = (float) Math.cos(t1), s1 = (float) Math.sin(t1);
            // a band of dead and repairing screen
            float band = 260 + 200 * hash(k / 6, 0, 140 + s.seed);
            float[] col;
            float h = hash(k / 4, frame / 4, 141);
            if (h < 0.5f) col = dead;
            else if (h < 0.75f) {
                float v = 0.2f + 0.6f * hash(k, frame, 142);
                col = new float[] {v, v, v};
            } else col = rgb(BARS[(k / 2 + frame) % BARS.length]);
            float[] a = onDome(s, s.cx + e0 * c0, s.cz + e0 * s0, 4), b = onDome(s, s.cx + e1 * c1, s.cz + e1 * s1, 4);
            float[] a2 = onDome(s, s.cx + (e0 + band) * c0, s.cz + (e0 + band) * s0, 4), b2 = onDome(s, s.cx + (e1 + band) * c1, s.cz + (e1 + band) * s1, 4);
            out.quad(a, a2, b2, b, col, 0.92f);
            // the torn edge, glowing
            float flick = 0.7f + 0.3f * hash(k, frame, 143);
            float[] a3 = onDome(s, s.cx + (e0 + 45) * c0, s.cz + (e0 + 45) * s0, 5), b3 = onDome(s, s.cx + (e1 + 45) * c1, s.cz + (e1 + 45) * s1, 5);
            out.quad(onDome(s, s.cx + e0 * c0, s.cz + e0 * s0, 5), a3, b3, onDome(s, s.cx + e1 * c1, s.cz + e1 * s1, 5), mix(hot, white, 0.3f * flick), flick);
        }
    }

    // ---- strips ---------------------------------------------------------------------------------------------------

    static final int STRIPS = 13, STRIP_ALONG = 10, STRIP_ACROSS = 4;

    /**
     * The screens torn back from the hole: long ragged strips hinged at its edge. Most hang down into the dish,
     * curling; the rest are peeled back over the outside where the claws threw them. Each twitches, and now and then
     * tries to lift itself back into place, flickers through colour bars, and falls again.
     */
    static void strips(State s, SkySink out) {
        for (int i = 0; i < STRIPS; i++) strip(s, out, i);
    }

    static void strip(State s, SkySink out, int i) {
        float th = (float) (Math.PI * 2 * (i + 0.5f * hash(i, s.seed, 150)) / STRIPS);
        float halfW = (float) (Math.PI / STRIPS) * (0.45f + 0.35f * hash(i, s.seed, 151));
        boolean back = hash(i, s.seed, 152) < 0.35f;
        float R = s.radius();
        float L = Math.min(R * (0.35f + 0.45f * hash(i, s.seed, 153)), 1400 + 1800 * hash(i, s.seed, 153));
        double since = s.t - BURST;
        // torn down by the burst, then dragged further as the claws open the hole
        float tear = smooth((float) (since / 40)) * 0.6f + smooth((float) ((since - 40) / (OPENED - BURST))) * 0.4f;
        // the repair: every so often it heaves back up, flickering, and falls
        float period = 500 + 300 * hash(i, s.seed, 154);
        double ph = (since + hash(i, s.seed, 155) * period) % period;
        float lift = ph < 60 ? smooth((float) ph / 40) * (1 - smooth((float) (ph - 40) / 20)) * 0.6f : 0;
        boolean trying = ph < 60;
        // twitching
        float tw = 0.04f * (float) Math.sin(s.t * 0.7f + i * 3) + (hash(i, (int) (s.t / 7), 156) < 0.08f ? 0.08f : 0);
        float bend = (back ? 0.9f : 1.9f) * tear * (1 - lift) + tw;
        float curl = (back ? 0.9f : 0.9f + 0.8f * hash(i, s.seed, 157)) * tear;
        float[][][] grid = new float[STRIP_ALONG + 1][STRIP_ACROSS + 1][];
        float[][] across = new float[STRIP_ACROSS + 1][];
        for (int j = 0; j <= STRIP_ACROSS; j++) {
            float f = -1 + 2f * j / STRIP_ACROSS;
            float a = th + f * halfW;
            float e = edge(s, a);
            float[] hinge = onDome(s, s.cx + e * (float) Math.cos(a), s.cz + e * (float) Math.sin(a), 0);
            // inward along the screens (toward the centre), and down
            float[] in = norm(new float[] {s.cx - hinge[0], 0, s.cz - hinge[2]});
            across[j] = new float[] {hinge[0], hinge[1], hinge[2], in[0], in[2], a};
        }
        for (int j = 0; j <= STRIP_ACROSS; j++) {
            float[] h = across[j];
            float[] in = {h[3], 0, h[4]};
            float f = -1 + 2f * j / STRIP_ACROSS;
            float[] p = {h[0], h[1], h[2]};
            // the strip's own direction starts flat along where it was, and bends: down for one that hangs, up and
            // outward for one peeled back
            float pitch = 0;
            float step = L / STRIP_ALONG;
            for (int k = 0; k <= STRIP_ALONG; k++) {
                // ragged sides and a torn tip: the strip narrows, and its corners are bitten away
                float sAlong = (float) k / STRIP_ALONG;
                float narrow = 1 - 0.55f * sAlong - 0.25f * hash(i * 13 + k, j, 158) * sAlong;
                float sideways = f * narrow * 0.05f;
                grid[k][j] = new float[] {p[0], p[1], p[2], narrow};
                float k2 = sAlong;
                pitch = bend * (0.35f + 0.65f * k2) + curl * k2 * k2;
                float dirY = back ? (float) Math.sin(pitch) : -(float) Math.sin(pitch);
                float dirH = (float) Math.cos(pitch) * (back ? -1 : 1);
                p = new float[] {p[0] + (in[0] * dirH) * step, p[1] + dirY * step, p[2] + (in[2] * dirH) * step};
                p[0] += -in[2] * sideways * step;
                p[2] += in[0] * sideways * step;
            }
        }
        float[] hot = rgb(0xFFA030), white = rgb(0xFFF4D0);
        int frame = (int) Math.floor(s.t / 3);
        float faceSign = 1;
        for (int k = 0; k < STRIP_ALONG; k++) {
            for (int j = 0; j < STRIP_ACROSS; j++) {
                float[] p00 = grid[k][j], p01 = grid[k][j + 1], p10 = grid[k + 1][j], p11 = grid[k + 1][j + 1];
                // ragged: drop cells off the narrowing sides
                float fj = Math.abs(-1 + 2f * (j + 0.5f) / STRIP_ACROSS);
                if (fj > Math.min(p10[3], p11[3]) + 0.2f) continue;
                if (k == STRIP_ALONG - 1 && hash(i, j, 159) < 0.5f) continue;
                float[] q00 = xyz(p00), q01 = xyz(p01), q10 = xyz(p10), q11 = xyz(p11);
                // one sheet: the screen's face where it was facing into the dish, the backing behind; whichever side
                // is toward the eye shows (the strip's first row lay face down, and the sheet bends on from there)
                float[] n = V.cross(V.sub(q10, q00), V.sub(q01, q00));
                if (k == 0 && j == 0) faceSign = n[1] < 0 ? 1 : -1;
                float[] mid = V.mul(V.add(V.add(q00, q01), V.add(q10, q11)), 0.25f);
                boolean faceOn = faceSign * V.dot(n, new float[] {s.ex - mid[0], s.ey - mid[1], s.ez - mid[2]}) > 0;
                float[] face = trying && hash(k, j + frame, 160) < 0.6f ? rgb(BARS[(j + k + frame) % BARS.length]) : stripFace(s, i, k, j, frame);
                out.quad(q00, q10, q11, q01, faceOn ? face : backing(i, k, j), 1);
                // hot torn edges down both sides and across the tip
                boolean sideEdge = j == 0 || j == STRIP_ACROSS - 1 || fj > Math.min(p10[3], p11[3]) - 0.3f;
                if (sideEdge || k == STRIP_ALONG - 1) {
                    float glow = 0.6f + 0.4f * hash(i * 17 + k, j + frame, 161);
                    float[] e0 = j == 0 ? q00 : q01, e1 = j == 0 ? q10 : q11;
                    float[] down = {0, -22, 0};
                    out.quad(e0, e1, V.add(e1, down), V.add(e0, down), mix(hot, white, 0.35f * glow), glow);
                }
            }
        }
    }

    /** The back of a screen: dark panel, ribbed with its frame. */
    static float[] backing(int i, int k, int j) {
        float v = 0.13f + 0.05f * hash(i * 11 + k, j, 165) + ((k + j) % 3 == 0 ? 0.06f : 0);
        return new float[] {v, v * 1.02f, v * 1.08f};
    }

    static float[] xyz(float[] p) {
        return new float[] {p[0], p[1], p[2]};
    }

    /** A strip's face: the sky it showed, mostly; patches of it dead or snowing static. */
    static float[] stripFace(State s, int i, int k, int j, int frame) {
        float h = hash(i * 31 + k, j, 162);
        if (h < 0.18f) return rgb(0x07080A);
        if (h < 0.3f) {
            float v = 0.25f + 0.55f * hash(i * 7 + k * 3 + frame, j, 163);
            return new float[] {v, v, v};
        }
        float[] base = picture(s, s.cx, s.cz);
        float k2 = 0.85f + 0.2f * hash(i, k * 5 + j, 164);
        return new float[] {base[0] * k2, base[1] * k2, base[2] * k2};
    }

    // ---- falling glass and debris ---------------------------------------------------------------------------------

    /** Gravity for what falls, blocks a tick squared: it takes a fall from the crown about twenty seconds. */
    static final float FALL = 0.06f;

    /** The screens inside the first hole, shattered into burning triangles at the burst, falling into the dish. */
    static void shards(State s, SkySink out) {
        double since = s.t - BURST;
        if (since > 600) return;
        int n = 140;
        float R = HOLE * 0.5f;
        for (int i = 0; i < n; i++) {
            float a = (float) (Math.PI * 2 * hash(i, s.seed, 170)), d = R * (float) Math.sqrt(hash(i, s.seed, 171));
            float x = s.cx + d * (float) Math.cos(a), z = s.cz + d * (float) Math.sin(a);
            float delay = 6 * hash(i, s.seed, 172);
            float tt = (float) Math.max(0, since - delay);
            float[] start = onDome(s, x, z, 0);
            // blown in and outward from the blow, then falling
            float vy = -6 - 10 * hash(i, s.seed, 173), vh = 3 + 6 * hash(i, s.seed, 174);
            float[] p = {start[0] + (float) Math.cos(a) * vh * tt, start[1] + vy * tt - 0.5f * FALL * 3 * tt * tt, start[2] + (float) Math.sin(a) * vh * tt};
            if (p[1] < 0) continue;
            float size = 70 + 130 * hash(i, s.seed, 175);
            float spin = tt * (0.05f + 0.1f * hash(i, s.seed, 176));
            float[] ax = norm(new float[] {hash(i, 1, 177) - 0.5f, hash(i, 2, 177) - 0.5f, hash(i, 3, 177) - 0.5f});
            float[] u = rot(square(ax), ax, spin), w = cross(ax, u);
            float[] p0 = mad(p, u, size), p1 = mad(p, rot(u, ax, 2.1f), size * 0.8f), p2 = mad(p, rot(u, ax, 4.1f), size * 0.9f);
            float[] face = dot(w, new float[] {0, -1, 0}) > 0 ? picture(s, x, z) : rgb(0x2A2C31);
            out.tri(p0, p1, p2, face, 1);
            flame(s, out, p, size * 0.5f, tt, i);
        }
    }

    /**
     * Burning wreckage falling out of the wound for minutes after: chunks of screen and band concrete, each in flame
     * with a smoke trail, set loose from the rim at a rate that dies away.
     */
    static void debris(State s, SkySink out) {
        double since = s.t - BURST;
        float life = 330;
        // one chunk every few ticks at first, then one every second or so
        int windowStart = (int) Math.floor((since - life) / 5), windowEnd = (int) Math.floor(since / 5);
        for (int n = Math.max(0, windowStart); n <= windowEnd; n++) {
            float rate = (float) Math.exp(-n * 5 / 900.0) * 0.8f + 0.12f;
            if (hash(n, s.seed, 180) > rate) continue;
            float born = n * 5 + 5 * hash(n, s.seed, 181);
            float tt = (float) (since - born);
            if (tt < 0 || tt > life) continue;
            float a = (float) (Math.PI * 2 * hash(n, s.seed, 182));
            // loosed from somewhere on the rim (the radius as it was then is near enough)
            float e = edge(s, a) * (0.95f + 0.2f * hash(n, s.seed, 183));
            float[] start = onDome(s, s.cx + e * (float) Math.cos(a), s.cz + e * (float) Math.sin(a), 0);
            float drift = 2 + 3 * hash(n, s.seed, 184);
            float[] p = {start[0] + (float) Math.cos(a) * drift * tt, start[1] - 0.5f * FALL * tt * tt, start[2] + (float) Math.sin(a) * drift * tt};
            if (p[1] < 0) continue;
            float size = 50 + 110 * hash(n, s.seed, 185);
            boolean concrete = hash(n, s.seed, 186) < 0.3f;
            float spin = tt * 0.06f;
            float[] ax = norm(new float[] {hash(n, 4, 187) - 0.5f, hash(n, 5, 187) - 0.5f, hash(n, 6, 187) - 0.5f});
            float[] u = rot(square(ax), ax, spin), w = cross(ax, u);
            float[] col = concrete ? rgb(0x6A6660) : rgb(0x24262B);
            out.quad(mad(mad(p, u, -size), w, -size * 0.6f), mad(mad(p, u, size), w, -size * 0.6f), mad(mad(p, u, size * 0.7f), w, size * 0.6f), mad(mad(p, u, -size * 0.8f), w, size * 0.5f), col, 1);
            flame(s, out, p, size * 0.8f, tt, n + 7000);
            smoke(s, out, p, size, tt, n, a, drift);
        }
    }

    /** Fire on something falling: soft blobs, white at the heart, trailing up and back against the fall. */
    static void flame(State s, SkySink out, float[] p, float size, float tt, int id) {
        float[][] bb = billboard(s, p);
        float flick = 0.8f + 0.4f * hash(id, (int) (s.t / 2), 190);
        float[] outer = rgb(0xFF5A10), inner = rgb(0xFFC050), core = rgb(0xFFF6D0);
        for (int k = 3; k >= 0; k--) {
            float[] q = V.add(p, new float[] {0, size * 0.55f * k * flick, 0});
            float r = size * (1 - 0.18f * k) * flick;
            blob(out, q, bb, r, k == 0 ? inner : outer, 0.75f - 0.15f * k);
        }
        blob(out, p, bb, size * 0.45f, core, 0.95f);
    }

    /** A trail of smoke behind a falling chunk: puffs where it was, greying and spreading. */
    static void smoke(State s, SkySink out, float[] p, float size, float tt, int id, float a, float drift) {
        float[] grey = rgb(0x3C3836);
        for (int k = 1; k <= 7; k++) {
            float back = k * 8;
            if (back > tt) break;
            float t0 = tt - back;
            float[] q = {p[0] - (float) Math.cos(a) * drift * back, p[1] + 0.5f * FALL * (tt * tt - t0 * t0), p[2] - (float) Math.sin(a) * drift * back};
            blob(out, q, billboard(s, q), size * (1.1f + 0.4f * k), grey, 0.45f * (1 - k / 8f));
        }
    }

    /** A soft round puff facing the eye: opaque at the centre, fading to nothing at its edge. */
    static void blob(SkySink out, float[] p, float[][] bb, float r, float[] c, float a) {
        int n = 8;
        for (int i = 0; i < n; i++) {
            double t0 = Math.PI * 2 * i / n, t1 = Math.PI * 2 * (i + 1) / n;
            float[] e0 = V.add(V.mul(bb[0], r * (float) Math.cos(t0)), V.mul(bb[1], r * (float) Math.sin(t0)));
            float[] e1 = V.add(V.mul(bb[0], r * (float) Math.cos(t1)), V.mul(bb[1], r * (float) Math.sin(t1)));
            out.v(p[0], p[1], p[2], c[0], c[1], c[2], a);
            out.v(p[0] + e0[0], p[1] + e0[1], p[2] + e0[2], c[0], c[1], c[2], 0);
            out.v(p[0] + e1[0], p[1] + e1[1], p[2] + e1[2], c[0], c[1], c[2], 0);
            out.v(p[0], p[1], p[2], c[0], c[1], c[2], a);
        }
    }

    /** Hot sparks thrown off the torn edges, arcing down. */
    static void sparks(State s, SkySink out) {
        double since = s.t - BURST;
        float life = 45;
        float[] hot = rgb(0xFFE080), white = rgb(0xFFFFFF);
        int per = 6;
        int from = (int) Math.floor((since - life) / 2), to = (int) Math.floor(since / 2);
        for (int n = Math.max(0, from); n <= to; n++) {
            float burstK = n * 2 < 120 ? 3 : 1;
            for (int m = 0; m < per * burstK; m++) {
                int id = n * 61 + m;
                float tt = (float) (since - n * 2 - 2 * hash(id, s.seed, 200));
                if (tt < 0 || tt > life) continue;
                float a = (float) (Math.PI * 2 * hash(id, s.seed, 201));
                float e = edge(s, a);
                float[] start = onDome(s, s.cx + e * (float) Math.cos(a), s.cz + e * (float) Math.sin(a), 0);
                float sp = 10 + 22 * hash(id, s.seed, 202);
                float va = (float) (Math.PI * 2 * hash(id, s.seed, 203));
                float[] v = {sp * (float) Math.cos(va), -4 + 10 * hash(id, s.seed, 204), sp * (float) Math.sin(va)};
                float g = 1.4f;
                float[] p = {start[0] + v[0] * tt, start[1] + v[1] * tt - 0.5f * g * tt * tt, start[2] + v[2] * tt};
                float[] vel = {v[0], v[1] - g * tt, v[2]};
                float fade = 1 - tt / life;
                streak(s, out, p, vel, 26, mix(hot, white, fade * 0.5f), fade);
            }
        }
    }

    /** A spark drawn as a short streak along its velocity, facing the eye. */
    static void streak(State s, SkySink out, float[] p, float[] vel, float w, float[] c, float a) {
        float[] d = V.mul(vel, 1.2f);
        float[] q = V.sub(p, d);
        float[] toEye = norm(new float[] {s.ex - p[0], s.ey - p[1], s.ez - p[2]});
        float[] side = V.mul(norm(cross(d, toEye)), w / 2);
        out.quad(V.add(q, side), V.add(p, side), V.sub(p, side), V.sub(q, side), c, a);
    }

    /** Right and up, square to the eye, at p. */
    static float[][] billboard(State s, float[] p) {
        float[] toEye = norm(new float[] {s.ex - p[0], s.ey - p[1], s.ez - p[2]});
        float[] right = norm(cross(toEye, new float[] {0, 1, 0}));
        float[] up = cross(right, toEye);
        return new float[][] {right, up};
    }

}
