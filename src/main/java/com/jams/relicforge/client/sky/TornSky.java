package com.jams.relicforge.client.sky;

import com.jams.relicforge.client.archivist.ArchivistSky;
import com.jams.relicforge.client.archivist.DomeTear;
import com.jams.relicforge.client.archivist.SkyQuads;
import com.jams.relicforge.client.archivist.SkySink;
import com.jams.relicforge.client.archivist.WitnessMesh;
import com.jams.relicforge.dome.Dome;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.joml.Matrix4f;

import static com.jams.relicforge.client.sky.IndoorSky.*;

/**
 * The Archivist's finale in the screens (finale step 2): what {@link ArchivistSky} says is happening, drawn into
 * {@link SkyScreens}' pass in painter's order. Behind the screens: the dark outside, the far body and any flap peeled
 * back over the outside. The screens themselves are cut where the hole is and sag where the web bows
 * ({@link SkyScreens#cut}). In front: the cracks, dead screens, strips, falling glass and debris, whatever of the body
 * has come down through the hole, the arms in the dish, and the prelude's tells (the sun's lid, the blue un-repair).
 *
 * <p>The body and the torn pieces are built and sorted once a tick and kept on the GPU ({@link CachedMesh}); at some
 * forty thousand quads they are too many to build every frame.
 */
public final class TornSky {
    private TornSky() {}

    private static final CachedMesh BEHIND = new CachedMesh(), FRONT = new CachedMesh();
    private static ArchivistSky.Frame frame;

    /** A world position in the dome's units: unstretched, from the dome's floor, round 0,0 or the camera. */
    public static float[] toDome(double x, double y, double z) {
        float floor = (float) (y - FLOOR_Y);
        if (anchored()) {
            float sp = spread();
            return new float[] {(float) (x / sp), floor, (float) (z / sp)};
        }
        net.minecraft.world.phys.Vec3 c = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        return new float[] {(float) (x - c.x), floor, (float) (z - c.z)};
    }

    /** Kills a screen in front of you to repair (the prelude's blue un-repair follows on the same screen). */
    public static void repair(double now) {
        SkyScreens.Events.repair(now, Minecraft.getInstance().gameRenderer.getMainCamera());
    }

    /** Whether the finale has the sky this frame (the screens' own big glitch holds off). */
    static boolean busy() {
        return frame != null;
    }

    /** The frame's state, worked out once at the top of the screens' pass; sets the screens' cut. */
    static ArchivistSky.Frame begin(ClientLevel level, float partial) {
        frame = ArchivistSky.frame(level, partial);
        SkyScreens.cut = frame != null ? frame.tear : null;
        return frame;
    }

    static void end() {
        SkyScreens.cut = null;
    }

    /** How opaque the screens are this frame (a glimpse thins them). */
    static float screens() {
        return frame == null ? 1 : 1 - frame.glimpse;
    }

    // ---- behind the screens ---------------------------------------------------------------------------------------

    static void behind(Matrix4f pose, Camera camera, ClientLevel level) {
        ArchivistSky.Frame f = frame;
        if (f == null) return;
        boolean open = f.tear != null && f.tear.burst();
        if (!open && f.look == null) return;
        float[] eye = toDome(camera.getPosition().x, camera.getPosition().y, camera.getPosition().z);
        // the dark outside, all round: only the hole (or the thinned screens) shows it
        RenderSystem.setShader(SkyShaders::color);
        BufferBuilder b = SkyScreens.begin(DefaultVertexFormat.POSITION_COLOR);
        outside(b, pose, eye);
        BufferUploader.drawWithShader(b.end());
        long tick = (long) Math.floor(f.now);
        int[] key = key(f, eye, tick, 0);
        BEHIND.draw(key, DefaultVertexFormat.POSITION_COLOR, bb -> {
            SkyQuads[] q3 = built(f, eye, tick);
            SkyQuads all = q3[0], arms = q3[1], torn = q3[2];
            SkySink out = sink(bb);
            // the far body and everything over the outside, sorted together
            SkyQuads behind = new SkyQuads();
            torn.drawSorted(0, 0, 0, (q, i) -> !inside(f.tear, q.cx(i), q.cy(i), q.cz(i)), behind);
            all.drawSorted(0, 0, 0, (q, i) -> !through(f.tear, q.cx(i), q.cy(i), q.cz(i)), behind);
            arms.drawSorted(0, 0, 0, (q, i) -> !inside(f.tear, q.cx(i), q.cy(i), q.cz(i)), behind);
            behind.drawSorted(eye[0], eye[1], eye[2], out);
        }, pose, SkyShaders::color);
    }

    /** The dark between: near black, cold haze, a few hard stars; a sphere round the eye, past everything. */
    private static void outside(BufferBuilder b, Matrix4f pose, float[] eye) {
        float R = 60000;
        int rows = 12, cols = 24;
        for (int i = 0; i < rows; i++) {
            for (int j = 0; j < cols; j++) {
                float[][] q = new float[4][];
                for (int v = 0; v < 4; v++) {
                    int ii = i + (v == 1 || v == 2 ? 1 : 0), jj = j + (v >= 2 ? 1 : 0);
                    double phi = Math.PI * ii / rows, psi = Math.PI * 2 * jj / cols;
                    q[v] = new float[] {eye[0] + R * (float) (Math.sin(phi) * Math.cos(psi)), eye[1] + R * (float) Math.cos(phi), eye[2] + R * (float) (Math.sin(phi) * Math.sin(psi))};
                }
                float n = hash(i, j, 90);
                float[] c = {0.012f + 0.02f * n, 0.012f + 0.016f * n, 0.03f + 0.04f * n};
                for (float[] p : q) SkyScreens.put(b, pose, p, c, 1);
            }
        }
        float[] star = {0.9f, 0.88f, 1};
        for (int s = 0; s < 400; s++) {
            double phi = Math.acos(1 - 1.6 * hash(s, 1, 91)), psi = Math.PI * 2 * hash(s, 2, 91);
            float[] d = {(float) (Math.sin(phi) * Math.cos(psi)), (float) Math.cos(phi), (float) (Math.sin(phi) * Math.sin(psi))};
            float[] u = d[1] > 0.9f ? new float[] {1, 0, 0} : norm(cross(d, new float[] {0, 1, 0}));
            float[] w = cross(d, u);
            float sz = R * (0.0012f + 0.0018f * hash(s, 3, 91));
            float[] p = {eye[0] + d[0] * R * 0.98f, eye[1] + d[1] * R * 0.98f, eye[2] + d[2] * R * 0.98f};
            float a = 0.4f + 0.6f * hash(s, 4, 91);
            SkyScreens.put(b, pose, add(p, u, -sz, w, -sz), star, a);
            SkyScreens.put(b, pose, add(p, u, sz, w, -sz), star, a);
            SkyScreens.put(b, pose, add(p, u, sz, w, sz), star, a);
            SkyScreens.put(b, pose, add(p, u, -sz, w, sz), star, a);
        }
    }

    // ---- in front of them -----------------------------------------------------------------------------------------

    static void front(Matrix4f pose, Camera camera, ClientLevel level, IndoorSky.Light light) {
        ArchivistSky.Frame f = frame;
        if (f == null) return;
        float[] eye = toDome(camera.getPosition().x, camera.getPosition().y, camera.getPosition().z);
        if (f.tear != null) {
            long tick = (long) Math.floor(f.now);
            FRONT.draw(key(f, eye, tick, 1), DefaultVertexFormat.POSITION_COLOR, bb -> {
                SkyQuads[] q3 = built(f, eye, tick);
                SkyQuads all = q3[0], arms = q3[1], torn = q3[2];
                SkyQuads near = new SkyQuads();
                torn.drawSorted(0, 0, 0, (q, i) -> inside(f.tear, q.cx(i), q.cy(i), q.cz(i)), near);
                all.drawSorted(0, 0, 0, (q, i) -> through(f.tear, q.cx(i), q.cy(i), q.cz(i)), near);
                arms.drawSorted(0, 0, 0, (q, i) -> inside(f.tear, q.cx(i), q.cy(i), q.cz(i)), near);
                near.drawSorted(eye[0], eye[1], eye[2], sink(bb));
            }, pose, SkyShaders::color);
        }
        if (f.blink > 0 || f.blue >= 0) {
            RenderSystem.setShader(SkyShaders::color);
            BufferBuilder b = SkyScreens.begin(DefaultVertexFormat.POSITION_COLOR);
            if (f.blink > 0) lid(b, pose, eye, level, f.blink, light);
            if (f.blue >= 0) blue(b, pose, f.blue);
            BufferUploader.drawWithShader(b.end());
        }
    }

    /** What was last built, and for which tick and view: the behind and front passes share one build. */
    private static int[] builtKey;
    private static final SkyQuads BODY = new SkyQuads(), ARMS = new SkyQuads(), TORN = new SkyQuads();

    private static SkyQuads[] built(ArchivistSky.Frame f, float[] eye, long tick) {
        int[] k = key(f, eye, tick, 0);
        if (!java.util.Arrays.equals(k, builtKey)) {
            BODY.clear();
            ARMS.clear();
            TORN.clear();
            build(f, tick, BODY, ARMS, TORN);
            builtKey = k;
        }
        return new SkyQuads[] {BODY, ARMS, TORN};
    }

    /** The body (the core and rings, then the arms, apart so they can be told inside from out) and the torn pieces. */
    private static void build(ArchivistSky.Frame f, long tick, SkyQuads body, SkyQuads arms, SkyQuads torn) {
        if (f.tear != null) {
            double t = f.tear.t;
            // the pieces move on the tick, as the mesh is kept
            f.tear.t = Math.floor(t);
            DomeTear.build(f.tear, torn);
            f.tear.t = t;
        }
        if (f.look == null) return;
        WitnessMesh.Look l = f.look;
        double time = l.time;
        l.time = tick;
        float sp = spread();
        SkySink b = unstretch(body.at(f.core[0], f.core[1], f.core[2]), sp);
        l.body = true;
        l.arms = false;
        WitnessMesh.build(l, b);
        l.body = false;
        l.arms = true;
        WitnessMesh.build(l, unstretch(arms.at(f.core[0], f.core[1], f.core[2]), sp));
        l.body = true;
        l.time = time;
    }

    /** The body keeps its shape on a dome stretched to the real wall: undo the stretch round its centre. */
    private static SkySink unstretch(SkySink to, float sp) {
        if (Math.abs(sp - 1) < 1e-4f) return to;
        return (x, y, z, r, g, b, a) -> to.v(x / sp, y, z / sp, r, g, b, a);
    }

    private static int[] key(ArchivistSky.Frame f, float[] eye, long tick, int part) {
        return new int[] {part, (int) tick, (int) (tick >> 31), CachedMesh.q(eye[0], 96), CachedMesh.q(eye[1], 96), CachedMesh.q(eye[2], 96),
                f.look == null ? 0 : 1, f.tear == null ? 0 : (int) f.tear.cx, f.tear == null ? 0 : (int) f.tear.cz,
                CachedMesh.q(spread(), 1 / 4096.0)};
    }

    /** Under the screens (inside the dish). */
    static boolean inside(DomeTear.State s, float x, float y, float z) {
        float r = (float) Math.hypot(x, z);
        return r < WALL && y < vaultY(r) - (s == null ? 0 : DomeTear.bow(s, x, z));
    }

    /** Come in through the hole: under the screens, beneath the hole. */
    static boolean through(DomeTear.State s, float x, float y, float z) {
        return s != null && inside(s, x, y, z) && DomeTear.hole(s, x, z) > 0;
    }

    /** Dome units into the vertex buffer (scaled to the sky's units; the pose places them). */
    private static SkySink sink(BufferBuilder b) {
        return (x, y, z, r, g, bl, a) -> b.vertex(x * K, y * K, z * K).color(clamp(r), clamp(g), clamp(bl), clamp(a)).endVertex();
    }

    // ---- the prelude's tells --------------------------------------------------------------------------------------

    /**
     * The stepped sun's lid: drawn over the sun where the screens show it from here, in the screens' own coarse
     * steps, coming down from the top.
     */
    private static void lid(BufferBuilder b, Matrix4f pose, float[] eye, ClientLevel level, float blink, IndoorSky.Light light) {
        double sa = Math.PI * 2 * level.getTimeOfDay(0);
        float[] d = norm(new float[] {(float) -Math.sin(sa), (float) Math.cos(sa), 0.12f});
        if (d[1] < 0.05f) return;
        float sp = spread();
        // the sun as painted from here: along d from the eye (dome units are the world's squeezed by the stretch)
        float[] dd = norm(new float[] {d[0] / sp, d[1], d[2] / sp});
        float t = hitVault(eye, dd);
        if (t <= 0) return;
        float[] p = {eye[0] + dd[0] * t, eye[1] + dd[1] * t, eye[2] + dd[2] * t};
        float dusk = 4 * light.day * (1 - light.day);
        float rad = t * (float) Math.tan(Math.toRadians(2.6f + 1.4f * dusk)) * 1.08f;
        float[] east = norm(cross(new float[] {0, 1, 0}, dd));
        if (Math.abs(dd[1]) > 0.99f) east = new float[] {1, 0, 0};
        float[] up = cross(dd, east);
        float[] lid = rgb(0xC08A50), dark = rgb(0x8A5A2C), lash = rgb(0x3A1C08);
        int n = 12;
        float line = 1 - 2 * blink;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                float u0 = -1 + 2f * i / n, u1 = -1 + 2f * (i + 1) / n, v0 = -1 + 2f * j / n, v1 = -1 + 2f * (j + 1) / n;
                float um = (u0 + u1) / 2, vm = (v0 + v1) / 2;
                if (um * um + vm * vm > 1) continue;
                if (vm < line - 0.08f) continue;
                float[] c = Math.abs(vm - line) < 0.12f ? lash : mix(lid, dark, clamp((vm - line) * 2));
                float[] q = add(p, dd, -rad * 0.05f);
                SkyScreens.put(b, pose, add(q, east, u0 * rad, up, v0 * rad), c, 1);
                SkyScreens.put(b, pose, add(q, east, u1 * rad, up, v0 * rad), c, 1);
                SkyScreens.put(b, pose, add(q, east, u1 * rad, up, v1 * rad), c, 1);
                SkyScreens.put(b, pose, add(q, east, u0 * rad, up, v1 * rad), c, 1);
            }
        }
    }

    /** Where a ray from {@code o} along {@code d} meets the vault (dome units), or -1. */
    static float hitVault(float[] o, float[] d) {
        float a = (d[0] * d[0] + d[2] * d[2]) / (2 * CURVE);
        float bq = d[1] + (o[0] * d[0] + o[2] * d[2]) / CURVE;
        float c = o[1] - CROWN + (o[0] * o[0] + o[2] * o[2]) / (2 * CURVE);
        if (a < 1e-9f) return Math.abs(bq) < 1e-9f ? -1 : -c / bq;
        float disc = bq * bq - 4 * a * c;
        if (disc < 0) return -1;
        return (-bq + (float) Math.sqrt(disc)) / (2 * a);
    }

    /**
     * The repaired screen goes wrong: a hex lattice in the Annex's blue spreads across it, the sky in its cells dimming
     * to a dark blue, holds, and then the screen repairs itself properly and it is gone.
     */
    private static void blue(BufferBuilder b, Matrix4f pose, float t) {
        int ring = SkyScreens.Events.repairRing, seg = SkyScreens.Events.repairSeg;
        float spread = clamp(t / 50), fade = t > 140 ? 1 - clamp((t - 140) / 20) : 1;
        if (fade <= 0) return;
        float[] hive = rgb(WitnessMesh.HIVE), cell = rgb(0x0B1A2E);
        int n = 16;
        float rA = ring * SkyScreens.PANEL_STEP, rB = Math.min(WALL, rA + SkyScreens.PANEL_STEP);
        for (int i = 0; i < n; i++) {
            float f0 = (float) i / n, f1 = (float) (i + 1) / n;
            if ((f0 + f1) / 2 > spread) continue;
            for (int j = 0; j < n; j++) {
                float g0 = (float) j / n, g1 = (float) (j + 1) / n;
                float r = rA + (rB - rA) * (g0 + g1) / 2, th = SkyScreens.th(seg, (f0 + f1) / 2);
                float hx = r * (float) Math.cos(th) / (30 * S), hz = r * (float) Math.sin(th) / (30 * S);
                boolean edge = hexEdge(hx, hz) < 0.2f;
                // a flicker as it goes
                if (t > 140 && hash(i, j + (int) t, 92) > fade) continue;
                SkyScreens.flat(b, pose, 0, ring, seg, f0, f1, g0, g1, edge ? hive : cell, edge ? 0.95f : 0.8f);
            }
        }
    }

    /** How near a point is to an edge of a unit hex lattice: 0 on an edge. */
    static float hexEdge(float x, float y) {
        float qy = y * 1.1547f, rx = x - 0.5f * qy;
        int ax = (int) Math.floor(rx), ay = (int) Math.floor(qy);
        float best = 1e9f, second = 1e9f;
        for (int i = -1; i <= 2; i++) {
            for (int j = -1; j <= 2; j++) {
                float cx = (ax + i) + 0.5f * (ay + j), cy = (ay + j) / 1.1547f;
                float d = (float) Math.hypot(x - cx, y - cy);
                if (d < best) {
                    second = best;
                    best = d;
                } else if (d < second) second = d;
            }
        }
        return second - best;
    }

    // ---- small maths ----------------------------------------------------------------------------------------------

    static float[] add(float[] p, float[] a, float ka, float[] b, float kb) {
        return new float[] {p[0] + a[0] * ka + b[0] * kb, p[1] + a[1] * ka + b[1] * kb, p[2] + a[2] * ka + b[2] * kb};
    }

    static float[] add(float[] p, float[] a, float ka) {
        return new float[] {p[0] + a[0] * ka, p[1] + a[1] * ka, p[2] + a[2] * ka};
    }

    static float[] cross(float[] a, float[] b) {
        return new float[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    static float[] norm(float[] a) {
        float l = (float) Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        return l < 1e-9f ? a : new float[] {a[0] / l, a[1] / l, a[2] / l};
    }

    static float[] mix(float[] a, float[] b, float t) {
        return SkyScreens.mix(a, b, t);
    }
}
