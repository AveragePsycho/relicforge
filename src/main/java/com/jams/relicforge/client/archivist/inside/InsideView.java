package com.jams.relicforge.client.archivist.inside;

import com.jams.relicforge.client.archivist.SkyQuads;
import com.jams.relicforge.client.archivist.SkySink;
import com.jams.relicforge.client.archivist.WitnessMesh;

/**
 * What the sky inside the Archivist paints (blight/archivist-inside-design.md I2A, the approved previews in
 * blight/archivist-inside/): the body seen from where you stand on ring one, its ring worlds round you and the sun-eye
 * overhead, from the game's own {@link WitnessMesh} with {@code worlds = 1}, scaled to blocks by
 * {@link WitnessMesh#INSIDE}.
 *
 * <p>The game's ground is flat (the band loops in x; it can't curve), so the painted arch would start in the air where
 * the blocks stop. As in tools/inside_preview, ring one's painted floor is bent down to meet the fog line ({@link #bend}),
 * the painted ground under the blocks is cut out, and a haze lies low over the horizon where the blocks' fog meets the
 * paint. Plain Java, so the offline preview draws exactly what the game draws ({@code InsideSky} is the game side).
 *
 * <p>Out here a mesh is in blocks round a point on ring one's floor: x along the ring (as the world's x), y up from the
 * floor's surface, z across (as the world's z).
 */
public final class InsideView {
    private InsideView() {}

    /** Ring one is the mesh's ring 2 (the outermost ring world). */
    public static final int RING = 2;
    public static final float K = WitnessMesh.INSIDE;
    /** The mist the body's light makes low over the floor, and the fog's colour, so the two meet. */
    public static final float[] HAZE = {0.93f, 0.85f, 0.7f};
    /** Full haze under {@code HAZE_EL - 4} degrees of elevation, none over {@code HAZE_EL}. */
    public static final float HAZE_EL = 7;
    /** The blocks' fog, as in the previews: blocks start to fade here and are gone here. */
    public static final float FOG0 = 80, FOG1 = 200;
    /** The dark round the body, and the core's warm light on it. */
    static final float[] DARK = {0.07f, 0.05f, 0.05f}, GLOW = {0.25f, 0.16f, 0.06f};

    /** The look for the inside: ring worlds shown, ring one's districts and great eyes as the fight has them. */
    public static WitnessMesh.Look look(double time, int clean, int eyes) {
        WitnessMesh.Look l = new WitnessMesh.Look();
        l.time = time;
        l.worlds = 1;
        l.blight = 0.7f;
        l.open = 1;
        l.eyes = 0.5f;
        l.glare = true;
        l.arms = true;
        l.dish = 0;
        l.detail = 4;
        // rings two and three (mesh 1 and 0) stay the Blight's, sealed, until they are fought
        l.cleansed = new int[] {0, 0, clean & 63};
        l.eyesOpen = new int[] {0, 0, eyes & 63};
        l.grafts = com.jams.relicforge.core.archivist.inside.InsideClient.grafts();
        return l;
    }

    /** A ring world's floor under {@code f} (0..1 round it, {@code RingPlan.meshF}): x along it, y up toward the core, z across. */
    public static final class Frame {
        final float[] ex, et, ez;
        final float fr;

        public Frame(WitnessMesh.Look l, float f) {
            this(l, f, RING);
        }

        /** On mesh ring {@code ring} (2 ring one, 1 ring two, 0 ring three). */
        public Frame(WitnessMesh.Look l, float f, int ring) {
            fr = WitnessMesh.floorR(ring);
            float[] p0 = WitnessMesh.ringPoint(l, ring, f), p1 = WitnessMesh.ringPoint(l, ring, f + 0.25f);
            ex = norm(p0);
            // square to ex, so the frame stays true whatever the ring's shape does
            float[] t = norm(p1);
            float d = dot(t, ex);
            et = norm(new float[] {t[0] - ex[0] * d, t[1] - ex[1] * d, t[2] - ex[2] * d});
            ez = cross(ex, et);
        }

        /** Body units (round the core) to blocks round the floor point. */
        public float[] toLocal(float x, float y, float z) {
            return toLocal(x, y, z, new float[3]);
        }

        /** As {@link #toLocal(float, float, float)}, into {@code out}. */
        public float[] toLocal(float x, float y, float z, float[] out) {
            float rx = x - ex[0] * fr, ry = y - ex[1] * fr, rz = z - ex[2] * fr;
            out[0] = K * (rx * et[0] + ry * et[1] + rz * et[2]);
            out[1] = -K * (rx * ex[0] + ry * ex[1] + rz * ex[2]);
            out[2] = K * (rx * ez[0] + ry * ez[1] + rz * ez[2]);
            return out;
        }

        /** Where someone {@code h} blocks over the floor point is, in body units (for the eyes to look at). */
        public float[] eye(float h) {
            float r = fr - h / K;
            return new float[] {ex[0] * r, ex[1] * r, ex[2] * r};
        }
    }

    /**
     * The game's ground is flat as far as it draws, so the sky bends ring one's floor down to meet the fog instead: near
     * the cut it sits on the horizon, and it rises into its true arch over the next few hundred blocks. Only what lies
     * near ring one's floor bends; the rings inside and the core stay where they are.
     */
    public static float[] bend(float[] p, float cut) {
        float d = drop(p, cut);
        return d == 0 ? p : new float[] {p[0], p[1] - d, p[2]};
    }

    /** How far {@link #bend} lowers {@code p}, blocks. */
    static float drop(float[] p, float cut) {
        return drop(p, cut, RING);
    }

    /** As {@link #drop(float[], float)}, standing on mesh ring {@code ring}. */
    static float drop(float[] p, float cut, int ring) {
        float R = WitnessMesh.floorR(ring) * K;
        float dy = R - p[1];
        float fromCentre = (float) Math.sqrt(p[0] * p[0] + dy * dy);
        // the ring's own (its floor, walls and bulkheads, its band down to its outer face): the next ring in, some 62
        // blocks over ring one at the nearest, and the next ring out, under ring two's floor, stay true
        float w = smooth((fromCentre - (R - OWN - 4)) / 8) * (1 - smooth((fromCentre - R - outside(ring)) / 8))
                * (1 - smooth((Math.abs(p[2]) - across(ring)) / 8));
        if (w <= 0) return 0;
        float s = R * (float) Math.abs(Math.atan2(p[0], dy));
        float yCut = R * (1 - (float) Math.cos(cut / R));
        return yCut * (1 - smooth((s - cut) / 520)) * w;
    }

    /** How far in from ring one's floor its own parts reach (walls 48 blocks high), blocks; ring two's band starts 62 in. */
    static final float OWN = 54;

    /** Whether a point (blocks round the floor point) is ring one's own: only those are cut where the blocks stand. */
    public static boolean own(float x, float y, float z) {
        return own(x, y, z, RING);
    }

    /** As {@link #own(float, float, float)}, standing on mesh ring {@code ring}. */
    public static boolean own(float x, float y, float z, int ring) {
        float R = WitnessMesh.floorR(ring) * K, dy = R - y, d2 = x * x + dy * dy, out = R + outside(ring);
        return d2 >= (R - OWN) * (R - OWN) && d2 <= out * out && Math.abs(z) <= across(ring);
    }

    /**
     * How far across from its middle a ring's own band reaches, blocks. Another ring world, tilted, can pass through
     * the shell round this ring's axis well off to the side: without this it was bent and cut as if it were the floor
     * (the broken panels of ring one seen from ring two, Jams 2026-10-19).
     */
    static float across(int ring) {
        return WitnessMesh.WORLD_WIDTH[ring] / 2 + 12;
    }

    /** How far past a ring's floor its own band reaches (to its outer face and a little), blocks. */
    static float outside(int ring) {
        return WitnessMesh.bandT(ring) * K + 4;
    }

    /**
     * The body as the sky paints it from ring one at {@code f}, with the eye {@code eyeH} blocks over the floor and
     * {@code camZ} across: bent, cut where the blocks stand (within {@code cut} blocks, under the bulkheads' height),
     * and farthest first, into {@code out} in blocks round the floor point. {@code scratch} is reused.
     */
    public static void paint(WitnessMesh.Look l, float f, float eyeH, float camZ, float cut, SkyQuads scratch, SkySink out) {
        paint(l, RING, f, eyeH, camZ, cut, scratch, out);
    }

    /** As {@link #paint(WitnessMesh.Look, float, float, float, float, SkyQuads, SkySink)}, standing on mesh ring {@code ring}. */
    public static void paint(WitnessMesh.Look l, int ring, float f, float eyeH, float camZ, float cut, SkyQuads scratch, SkySink out) {
        Frame fr = new Frame(l, f, ring);
        float[] me = fr.eye(eyeH);
        l.ex = me[0];
        l.ey = me[1];
        l.ez = me[2];
        scratch.clear();
        float[] p = new float[3];
        WitnessMesh.build(l, (x, y, z, r, g, b, a) -> {
            fr.toLocal(x, y, z, p);
            p[1] -= drop(p, cut, ring);
            scratch.v(p[0], p[1], p[2], r, g, b, a);
        });
        float top = WitnessMesh.BULKHEAD + 4;
        scratch.drawSorted(0, eyeH, camZ, (q, i) -> !(Math.hypot(q.cx(i), q.cz(i) - camZ) < cut && q.cy(i) < top && own(q.cx(i), q.cy(i), q.cz(i), ring)), out);
    }

    /** The dark's colour looking along unit {@code d}: lit warm toward the core, straight overhead. */
    public static float[] background(float dx, float dy, float dz) {
        float glow = (float) Math.pow(Math.max(0, dy), 6);
        return new float[] {DARK[0] + GLOW[0] * glow, DARK[1] + GLOW[1] * glow, DARK[2] + GLOW[2] * glow};
    }

    /** How thick the haze is at {@code el} degrees of elevation. */
    public static float haze(float el) {
        return 1 - smooth((el - HAZE_EL + 4) / 4);
    }

    // ---- bits -----------------------------------------------------------------------------------------------------

    static float smooth(float x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    static float dot(float[] a, float[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    static float[] norm(float[] a) {
        float l = (float) Math.sqrt(dot(a, a));
        return new float[] {a[0] / l, a[1] / l, a[2] / l};
    }

    static float[] cross(float[] a, float[] b) {
        return new float[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }
}
