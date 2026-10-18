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

    private static final CachedMesh ARMS_FAR = new CachedMesh(), BODY_BEHIND = new CachedMesh(), BEHIND = new CachedMesh(), BODY_FRONT = new CachedMesh(), FRONT = new CachedMesh();
    private static ArchivistSky.Frame frame;
    /** The pieces drawn this frame (the newest finished build). */
    private static Parts parts;

    /** A world position in the dome's units: unstretched, from the dome's floor, round 0,0 or the camera. */
    /** How much the dome is stretched to the real wall (world blocks per dome unit across). */
    public static float stretch() {
        return anchored() ? spread() : 1;
    }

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
        SkyScreens.cutAt = Double.NaN;
        parts = null;
        if (frame != null && (frame.tear != null || frame.look != null)) {
            Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
            float[] eye = toDome(camera.getPosition().x, camera.getPosition().y, camera.getPosition().z);
            parts = parts(frame, eye, (long) Math.floor(frame.now));
            // the screens are cut on the tick the torn pieces were built for, so the hole's edge and the strips
            // hinged on it never disagree
            if (parts.key != null && parts.tear && frame.tear != null && parts.cx == frame.tear.cx && parts.cz == frame.tear.cz) SkyScreens.cutAt = parts.tearT;
        }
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
        Parts p = parts;
        if (p == null || p.key == null) return;
        // arms on the far side of the body, the body (gliding between ticks), then the near arms and every torn
        // piece out over the outside, sorted together so the hands and the flaps they hold come out right
        ARMS_FAR.draw(key(p, 0), DefaultVertexFormat.POSITION_COLOR, bb -> p.armsFarS.draw(sink(bb)), pose, SkyShaders::color);
        BODY_BEHIND.draw(key(p, 1), DefaultVertexFormat.POSITION_COLOR,
                bb -> p.bodyBehindS.draw(sink(bb)), glide(pose, f, p), SkyShaders::color);
        BEHIND.draw(key(p, 2), DefaultVertexFormat.POSITION_COLOR, bb -> p.behindS.draw(sink(bb)), pose, SkyShaders::color);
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
        Parts p = parts;
        if (f.tear != null && p != null && p.key != null) {
            BODY_FRONT.draw(key(p, 3), DefaultVertexFormat.POSITION_COLOR,
                    bb -> p.bodyThroughS.draw(sink(bb)), glide(pose, f, p), SkyShaders::color);
            FRONT.draw(key(p, 4), DefaultVertexFormat.POSITION_COLOR, bb -> p.insideS.draw(sink(bb)), pose, SkyShaders::color);
        }
        if (f.blink >= 0 || f.blue >= 0) {
            RenderSystem.setShader(SkyShaders::color);
            BufferBuilder b = SkyScreens.begin(DefaultVertexFormat.POSITION_COLOR);
            if (f.blink >= 0) sunOut(b, pose, f.blink, light);
            if (f.blue >= 0) blue(b, pose, f.blue);
            BufferUploader.drawWithShader(b.end());
        }
    }

    /**
     * A tick's pieces, split once for both passes: the body round its own centre (it is drawn where the core is this
     * frame, so it glides between ticks), the arms and torn pieces where they are.
     */
    private static final class Parts {
        int[] key;
        long tick;
        /** The tear's own clock this build was made at (not the game's): the screens are cut on it. */
        double tearT;
        boolean tear;
        float cx, cz, sp = 1;
        float[] core = new float[3], eye = new float[3];
        final SkyQuads bodyBehind = new SkyQuads(), bodyThrough = new SkyQuads(), armsFar = new SkyQuads(), behind = new SkyQuads(), inside = new SkyQuads();
        final SkyQuads body = new SkyQuads(), arms = new SkyQuads(), torn = new SkyQuads(), near = new SkyQuads();
        /** Each part sorted for drawing, farthest first. */
        final SkyQuads armsFarS = new SkyQuads(), bodyBehindS = new SkyQuads(), behindS = new SkyQuads(), bodyThroughS = new SkyQuads(), insideS = new SkyQuads();
    }

    /**
     * The pieces are built and sorted on a thread of their own (some forty thousand quads: too many to build on the
     * render thread every tick without a hitch), into one buffer while the other is drawn. A frame draws the newest
     * finished build, a tick behind at most; only the very first waits for its build.
     */
    private static final java.util.concurrent.ExecutorService BUILDER = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Relicforge torn sky");
        t.setDaemon(true);
        return t;
    });
    private static final Parts[] BUFFERS = {new Parts(), new Parts()};
    private static volatile Parts ready;
    private static java.util.concurrent.Future<?> job;
    private static int[] jobKey;

    private static Parts parts(ArchivistSky.Frame f, float[] eye, long tick) {
        int[] want = key(f, eye, tick);
        Parts r = ready;
        if (r != null && java.util.Arrays.equals(r.key, want)) return r;
        boolean running = job != null && !job.isDone();
        if (!running && !java.util.Arrays.equals(want, jobKey)) {
            Parts target = BUFFERS[0] == r ? BUFFERS[1] : BUFFERS[0];
            // the builder gets its own copies: the screens ask the frame's tear about its hole meanwhile
            DomeTear.State s = f.tear != null ? f.tear.copy() : null;
            WitnessMesh.Look l = f.look;
            float[] c = f.built != null ? f.built : f.core;
            float[] e = eye.clone();
            float sp = spread();
            jobKey = want;
            job = BUILDER.submit(() -> {
                try {
                    fill(target, want, s, l, c, e, tick, sp);
                    ready = target;
                } catch (RuntimeException ex) {
                    jobKey = null;
                    throw ex;
                }
            });
        }
        // nothing recent to show (the first frame, or a new look started): wait for this tick's build rather than
        // show pieces from another moment
        if (r != null && Math.abs(r.tick - tick) > 2) r = null;
        if (r == null && job != null) {
            try {
                job.get();
            } catch (Exception ex) {
                return BUFFERS[0];
            }
            r = ready;
        }
        return r != null ? r : BUFFERS[0];
    }

    private static void fill(Parts p, int[] key, DomeTear.State s, WitnessMesh.Look l, float[] c, float[] eye, long tick, float sp) {
        for (SkyQuads q : new SkyQuads[] {p.body, p.arms, p.torn, p.bodyBehind, p.bodyThrough, p.armsFar, p.behind, p.inside, p.near}) q.clear();
        p.tick = tick;
        p.tearT = s != null ? s.t : Double.NaN;
        p.tear = s != null;
        p.cx = s != null ? s.cx : 0;
        p.cz = s != null ? s.cz : 0;
        p.sp = sp;
        p.eye = eye;
        if (s != null) DomeTear.build(s, p.torn);
        if (l != null && c != null) {
            p.core = c.clone();
            double time = l.time;
            l.time = tick;
            l.body = true;
            l.arms = false;
            // round its own centre, in its own shape: the glide's pose puts it where it is and undoes the stretch
            WitnessMesh.build(l, p.body);
            l.body = false;
            l.arms = true;
            WitnessMesh.build(l, unstretch(p.arms.at(c[0], c[1], c[2]), sp));
            l.body = true;
            l.time = time;
        }
        float[] cc = p.core;
        p.body.split((q, i) -> !through(s, q.cx(i) / sp + cc[0], q.cy(i) + cc[1], q.cz(i) / sp + cc[2]), p.bodyBehind, p.bodyThrough);
        float coreFar = (float) Math.sqrt(sq(cc[0] - eye[0]) + sq(cc[1] - eye[1]) + sq(cc[2] - eye[2]));
        p.arms.split((q, i) -> !inside(s, q.cx(i), q.cy(i), q.cz(i)), p.near, p.inside);
        // of the arms out over the outside, those beyond the body go before it
        p.near.split((q, i) -> Math.sqrt(sq(q.cx(i) - eye[0]) + sq(q.cy(i) - eye[1]) + sq(q.cz(i) - eye[2])) > coreFar, p.armsFar, p.behind);
        p.torn.split((q, i) -> !inside(s, q.cx(i), q.cy(i), q.cz(i)), p.behind, p.inside);
        // sorted here too, off the render thread: drawing them is then only a copy into the buffer
        for (SkyQuads q : new SkyQuads[] {p.armsFarS, p.bodyBehindS, p.behindS, p.bodyThroughS, p.insideS}) q.clear();
        float lx = (eye[0] - cc[0]) * sp, ly = eye[1] - cc[1], lz = (eye[2] - cc[2]) * sp;
        p.armsFar.drawSorted(eye[0], eye[1], eye[2], p.armsFarS);
        p.bodyBehind.drawSorted(lx, ly, lz, p.bodyBehindS);
        p.behind.drawSorted(eye[0], eye[1], eye[2], p.behindS);
        p.bodyThrough.drawSorted(lx, ly, lz, p.bodyThroughS);
        p.inside.drawSorted(eye[0], eye[1], eye[2], p.insideS);
        p.key = key;
    }

    /** The frame's pose with the body moved from where its tick's mesh was built to where it is now. */
    private static Matrix4f glide(Matrix4f pose, ArchivistSky.Frame f, Parts p) {
        float[] c = f.core != null ? f.core : p.core;
        // round its own centre, unstretched: the dome's stretch applies to where it is, not its shape
        return new Matrix4f(pose).translate(c[0] * K, c[1] * K, c[2] * K).scale(1 / p.sp, 1, 1 / p.sp);
    }

    /** The body keeps its shape on a dome stretched to the real wall: undo the stretch round its centre. */
    private static SkySink unstretch(SkySink to, float sp) {
        if (Math.abs(sp - 1) < 1e-4f) return to;
        return (x, y, z, r, g, b, a) -> to.v(x / sp, y, z / sp, r, g, b, a);
    }

    private static int[] key(ArchivistSky.Frame f, float[] eye, long tick) {
        return new int[] {(int) tick, (int) (tick >> 31), CachedMesh.q(eye[0], 96), CachedMesh.q(eye[1], 96), CachedMesh.q(eye[2], 96),
                f.look == null ? 0 : 1, f.tear == null ? 0 : (int) f.tear.cx, f.tear == null ? 0 : (int) f.tear.cz,
                CachedMesh.q(spread(), 1 / 4096.0)};
    }

    /** A drawn part's key: its build's, and which part. */
    private static int[] key(Parts p, int part) {
        int[] k = java.util.Arrays.copyOf(p.key, p.key.length + 1);
        k[p.key.length] = part;
        return k;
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

    /** When the sun is out, through the flicker: off on these ticks of the first 8, on for the rest. */
    private static final boolean[] FLICKER_OUT = {false, true, true, false, true, false, true, true};
    /** And going back: on on these ticks of the last 10. */
    private static final boolean[] FLICKER_BACK = {false, false, true, false, false, true, false, true, true, false};
    static final float SUN_OUT = 8, SUN_BACK = 36, SUN_GONE = 46;

    /**
     * rf435: the sun goes out. The painted sun is a hole in the screens and the light behind it fails: it flickers off,
     * stays off, and where it was there is the Archivist's eye, looking in through the sun's hole, until the light
     * flickers back over it. Laid exactly where the paint on the screens has the sun (the last finished repaint, from
     * where it was painted, not where the hour has got to since), flush on the screens, in the screens' steps.
     */
    private static void sunOut(BufferBuilder b, Matrix4f pose, float t, IndoorSky.Light light) {
        int tick = (int) t;
        boolean out = t < SUN_OUT ? FLICKER_OUT[Math.min(tick, FLICKER_OUT.length - 1)]
                : t < SUN_BACK || !FLICKER_BACK[Math.min(tick - (int) SUN_BACK, FLICKER_BACK.length - 1)];
        if (!out || t >= SUN_GONE) return;
        SkyScreens.PaintJob paint = SkyScreens.onScreens;
        if (paint == null || paint.sunUp <= 0) return;
        float sp = paint.sp;
        float[] d = {paint.sx, paint.sy, paint.sz};
        // the ray the sun was painted along, from where it was painted, in the dome's units
        float[] o = {paint.vx / sp, paint.vy, paint.vz / sp};
        float[] dd = norm(new float[] {d[0] / sp, d[1], d[2] / sp});
        float hit = hitVault(o, dd);
        if (hit <= 0) return;
        float[] p = {o[0] + dd[0] * hit, o[1] + dd[1] * hit, o[2] + dd[2] * hit};
        // sized and shaped in the world, as the paint is, then back into the dome's units
        float dist = (float) Math.sqrt(sq(p[0] * sp - paint.vx) + sq(p[1] - paint.vy) + sq(p[2] * sp - paint.vz));
        float rad = dist * (float) Math.tan(paint.sunR) * 1.35f;
        float[] east = norm(cross(new float[] {0, 1, 0}, d));
        if (Math.abs(d[1]) > 0.99f) east = new float[] {1, 0, 0};
        float[] up = cross(d, east);
        // a hair off the screens toward where it was painted from
        float[] centre = {p[0] * sp - d[0] * dist * 0.002f, p[1] - d[1] * dist * 0.002f, p[2] * sp - d[2] * dist * 0.002f};

        // how much of the eye is there: a glimpse in the flicker, then it comes up out of the dark and stays
        float seen = t < SUN_OUT ? 0.25f : clamp((t - SUN_OUT) / 8);
        // it looks round, then down at the world, the pupil widening as it finds it
        float look = clamp((t - SUN_OUT - 10) / 6);
        float px = 0.12f * (float) Math.sin(t * 0.35f) * (1 - look), py = -0.18f * look;
        float pupil = 0.2f + 0.08f * look;
        float[] voidC = rgb(0x07060A), hot = rgb(0xFF8A30), deep = rgb(0x9A2A10), hive = rgb(WitnessMesh.HIVE);
        float lit = 0.75f + 0.25f * light.day;
        int n = 22;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                float u0 = -1 + 2f * i / n, u1 = -1 + 2f * (i + 1) / n, v0 = -1 + 2f * j / n, v1 = -1 + 2f * (j + 1) / n;
                float um = (u0 + u1) / 2, vm = (v0 + v1) / 2;
                float rr = (float) Math.sqrt(um * um + vm * vm);
                if (rr > 1) continue;
                float[] c = voidC;
                // the iris fills the sun's hole: a blue rim, then orange streaks round a black pupil
                float er = 0.86f;
                if (rr < er) {
                    float dx = um - px, dy = vm - py, pr = (float) Math.sqrt(dx * dx + dy * dy);
                    float[] iris;
                    if (pr < pupil) iris = pr < pupil * 0.35f && dx < 0 && dy > 0 ? rgb(0x6A5A50) : rgb(0x020203);
                    else if (rr > er - 0.08f) iris = hive;
                    else {
                        float ang = (float) Math.atan2(dy, dx);
                        int spoke = (int) Math.floor((ang + Math.PI) / (Math.PI * 2) * 28);
                        float streak = hash(spoke, 0, 435);
                        float k = clamp((pr - pupil) / (er - 0.08f - pupil));
                        iris = mix(hot, deep, clamp(k * 0.8f + streak * 0.5f - 0.15f));
                    }
                    c = mix(voidC, iris, seen);
                }
                c = new float[] {c[0] * lit, c[1] * lit, c[2] * lit};
                SkyScreens.put(b, pose, dome(centre, east, u0 * rad, up, v0 * rad, sp), c, 1);
                SkyScreens.put(b, pose, dome(centre, east, u1 * rad, up, v0 * rad, sp), c, 1);
                SkyScreens.put(b, pose, dome(centre, east, u1 * rad, up, v1 * rad, sp), c, 1);
                SkyScreens.put(b, pose, dome(centre, east, u0 * rad, up, v1 * rad, sp), c, 1);
            }
        }
    }

    /** A world-unit point off {@code c}, in the dome's units. */
    private static float[] dome(float[] c, float[] a, float ka, float[] b, float kb, float sp) {
        float[] w = add(c, a, ka, b, kb);
        return new float[] {w[0] / sp, w[1], w[2] / sp};
    }

    private static float sq(float v) {
        return v * v;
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
        float fade = t > 140 ? 1 - clamp((t - 140) / 20) : 1;
        if (fade <= 0) return;
        float[] hive = rgb(WitnessMesh.HIVE), cell = rgb(0x0B1A2E);
        float rA = ring * SkyScreens.PANEL_STEP, rB = Math.min(WALL, rA + SkyScreens.PANEL_STEP);
        // square cells, however narrow the screen is round its ring, so the lattice isn't stretched along the radius
        float cellSize = 5 * S;
        float arc = (rA + rB) / 2 * (float) (Math.PI * 2 / SkyScreens.SEGS);
        int na = Math.max(3, Math.round(arc / cellSize)), nr = Math.max(3, Math.round((rB - rA) / cellSize));
        // the lattice spreads out from the screen's middle
        float reach = clamp(t / 50) * 1.45f;
        for (int i = 0; i < na; i++) {
            float f0 = (float) i / na, f1 = (float) (i + 1) / na;
            for (int j = 0; j < nr; j++) {
                float g0 = (float) j / nr, g1 = (float) (j + 1) / nr;
                float r = rA + (rB - rA) * (g0 + g1) / 2, th = SkyScreens.th(seg, (f0 + f1) / 2);
                // across the screen and down it in the same units, so the cells come out hexagons
                float across = ((f0 + f1) / 2 - 0.5f) * arc, down = r - (rA + rB) / 2;
                if (Math.hypot(across / Math.max(arc, 1) * 2, down / (rB - rA) * 2) > reach) continue;
                float hx = across / (30 * S), hz = down / (30 * S);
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
