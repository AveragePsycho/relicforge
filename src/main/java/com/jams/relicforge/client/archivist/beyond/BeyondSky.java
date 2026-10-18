package com.jams.relicforge.client.archivist.beyond;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.archivist.ArchivistSky;
import com.jams.relicforge.client.archivist.DomeTear;
import com.jams.relicforge.client.archivist.SkyQuads;
import com.jams.relicforge.client.blight.BlightClock;
import com.jams.relicforge.client.sky.SkyShaders;
import com.jams.relicforge.core.archivist.ArchivistClient;
import com.jams.relicforge.dome.Dome;
import com.jams.relicforge.core.archivist.beyond.BeyondClient;
import com.jams.relicforge.core.archivist.beyond.BeyondMap;
import com.jams.relicforge.core.archivist.beyond.Reach;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.random.Seeds;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/**
 * The dark between's sky (Act 2; blight/archivist-finale-design.md section 4, "the scale shot of the whole mod"): no sky
 * at all, only the dark, a scatter of cold stars and, far off, other dishes; one of them wrapped in lattice and lit
 * blue, the Annex. In the middle hangs the Premises, seen from outside for the first time: a closed dome of concrete
 * on a bowl, its roof torn open at the top where the Archivist has broken in, the screens' light pouring up out of the
 * wound. Over it the Archivist hangs, its hands on the flaps it peeled back ({@link ArchivistFigure}, the overworld sky's
 * own tear and body, {@link BeyondView}), and the Blight's threads
 * run from its blighted limbs down over the rim to the anchors, and on across the dark to the Annex. Cut threads hang
 * slack.
 *
 * <p>Drawn at true size in blocks, round the camera, with a far plane out past the farthest dish. The dome and the body
 * are drawn with their own depth (cleared again afterwards, so the world drawn next isn't touched by it); the real wall,
 * gallery and threads near you are blocks, drawn over it.
 */
public final class BeyondSky {
    private BeyondSky() {}

    /** How deep the bowl under the dish hangs. */
    static final float BOWL = 640;
    /** The other dishes are this far off; the Annex is this far off, this way (radians from +x). */
    static final float DISHES = 90_000, ANNEX = 26_000;
    static final double ANNEX_AT = Math.PI * 1.08;
    /** The sky's far plane. */
    static final float FAR = 400_000;

    /** The roof's height over the point (x, z). */
    static float roofAt(double x, double z) {
        return roofY((float) Math.min(BeyondMap.DOME, Math.hypot(x, z)));
    }

    /** The roof's height {@code r} out from the dish's middle: the screens' own vault ({@link DomeTear}), shrunk as the dish is. */
    static float roofY(float r) {
        return DomeTear.vaultY(r / BeyondView.K) * BeyondView.K + BeyondView.YOFF;
    }

    /**
     * What the finale has done to the sky this frame: the overworld sky's own frame, or, with the fight on but no blow
     * seen yet (a stage set by command), the dome as it is once opened, struck over the tear's centre.
     */
    static BeyondView view(ClientLevel level, float partial) {
        ArchivistSky.Frame f = ArchivistSky.frame(level, partial);
        if (f != null && (f.tear != null && !f.tear.knock || f.look != null && f.core != null && ArchivistClient.stage().skyOpen()))
            // the arms and hands are placed from the tick's core (f.built), so the body goes there with them
            return new BeyondView(f.tear != null && !f.tear.knock ? f.tear : null, f.core != null ? f.look : null, f.built != null ? f.built : f.core);
        if (!ArchivistClient.stage().fighting()) return BeyondView.NONE;
        float sp = Math.max(1, Dome.clientRadius()) / DomeTear.WALL;
        return BeyondView.opened(ArchivistClient.tearX() / sp, ArchivistClient.tearZ() / sp, 2000, 0.15f,
                Math.max(0, ArchivistClient.armsBlighted() - ArchivistClient.armsFreed()), level.getGameTime() + partial);
    }

    /** Where the Annex hangs: [x, y, z]. */
    static float[] annex() {
        return new float[] {(float) (Math.cos(ANNEX_AT) * ANNEX), -2_400, (float) (Math.sin(ANNEX_AT) * ANNEX)};
    }

    static final class Effects extends DimensionSpecialEffects {
        Effects() {
            super(Float.NaN, false, SkyType.NONE, false, false);
        }

        @Override
        public Vec3 getBrightnessDependentFogColor(Vec3 color, float brightness) {
            return new Vec3(0.012, 0.012, 0.02);
        }

        @Override
        public boolean isFoggyAt(int x, int y) {
            return false;
        }

        @Override
        public boolean renderSky(ClientLevel level, int ticks, float partialTick, PoseStack poseStack, Camera camera,
                                 Matrix4f projectionMatrix, boolean isFoggy, Runnable setupFog) {
            if (!SkyShaders.afterPack()) safeDraw(level, partialTick, poseStack, camera, true);
            return true;
        }

        @Override
        public boolean renderClouds(ClientLevel level, int ticks, float partialTick, PoseStack poseStack, double camX, double camY,
                                    double camZ, Matrix4f projectionMatrix) {
            return true;
        }
    }

    // ---- drawing --------------------------------------------------------------------------------------------------

    /** Set when drawing failed once: the sky is left dark rather than taking the game down with it. */
    private static boolean failed;

    /** {@link #draw}, but a failure is logged once and the sky goes dark instead of crashing the game. */
    static void safeDraw(ClientLevel level, float partial, PoseStack stack, Camera camera, boolean ownDepth) {
        if (failed) return;
        try {
            draw(level, partial, stack, camera, ownDepth);
        } catch (RuntimeException | LinkageError e) {
            failed = true;
            RelicForge.LOGGER.error("Relicforge: the dark between's sky failed to draw; leaving it dark", e);
            BufferBuilder b = Tesselator.getInstance().getBuilder();
            if (b.building()) b.end().release();
            VertexBuffer.unbind();
        }
    }

    private static VertexBuffer still;
    private static long stillKey = Long.MIN_VALUE;
    private static double[] stillAt = new double[3];

    /**
     * Draws the whole sky. {@code ownDepth}: in the sky pass (no shader pack) the dome and body sort themselves with
     * a depth test of their own, then the depth is cleared; drawn over a pack's picture they go in painter's order.
     */
    static void draw(ClientLevel level, float partial, PoseStack stack, Camera camera, boolean ownDepth) {
        Vec3 cam = camera.getPosition();
        BeyondView v = view(level, partial);
        v.eye(cam.x, cam.y, cam.z);
        // the still parts (stars, dishes, the dome) baked round a point near the camera, rebuilt every 256 blocks
        double ax = Math.floor(cam.x / 256) * 256, ay = Math.floor(cam.y / 256) * 256, az = Math.floor(cam.z / 256) * 256;
        long key = Seeds.combine(Seeds.combine(Seeds.combine((long) ax, (long) az), Seeds.combine((long) ay, v.roofKey())), cracksKey());
        if (still == null || key != stillKey) {
            BufferBuilder b = Tesselator.getInstance().getBuilder();
            b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            Mesh m = new Mesh(b, new Matrix4f(), ax, ay, az);
            stars(m);
            dishes(m);
            dome(m, v);
            cracks(m, ax, az, false, 0);
            if (still == null) still = new VertexBuffer(VertexBuffer.Usage.STATIC);
            still.bind();
            still.upload(b.end());
            VertexBuffer.unbind();
            stillKey = key;
            stillAt = new double[] {ax, ay, az};
        }
        // the body and the torn pieces: built once a tick, sorted from where the camera was, kept on the GPU
        long tick = level.getGameTime();
        long bodyKey = Seeds.combine(Seeds.combine(tick, (long) Math.floor(cam.x / 8)), Seeds.combine((long) Math.floor(cam.y / 8), (long) Math.floor(cam.z / 8)));
        if (body == null || bodyKey != BODY_KEY[0] || v.look == null && v.tear == null) {
            BUILT.clear();
            ArchivistFigure.build(v, tick, BUILT);
            BufferBuilder b = Tesselator.getInstance().getBuilder();
            b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            ArchivistFigure.draw(BUILT, cam.x, cam.y, cam.z, new Mesh(b, new Matrix4f(), cam.x, cam.y, cam.z));
            BufferBuilder.RenderedBuffer done = b.end();
            bodyEmpty = done.isEmpty();
            if (bodyEmpty) done.release();
            else {
                if (body == null) body = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
                body.bind();
                body.upload(done);
                VertexBuffer.unbind();
            }
            BODY_KEY[0] = bodyKey;
            bodyAt = new double[] {cam.x, cam.y, cam.z};
        }
        pushProjection();
        try {
            Matrix4f view = new Matrix4f(stack.last().pose());
            Matrix4f stillPose = new Matrix4f(view).translate((float) (stillAt[0] - cam.x), (float) (stillAt[1] - cam.y), (float) (stillAt[2] - cam.z));
            RenderSystem.disableBlend();
            if (ownDepth) {
                RenderSystem.enableDepthTest();
                RenderSystem.depthFunc(515);
                RenderSystem.depthMask(true);
            } else {
                SkyShaders.depthOff();
                RenderSystem.depthMask(false);
            }
            RenderSystem.disableCull();
            still.bind();
            still.drawWithShader(stillPose, RenderSystem.getProjectionMatrix(), SkyShaders.color());
            VertexBuffer.unbind();

            RenderSystem.setShader(SkyShaders::color);
            float time = (float) (BlightClock.ticks() + partial);
            double beat = BlightClock.beat(partial);
            // the body over the dish and the torn screens: farthest first, its see-through parts blended over
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            if (!bodyEmpty && body != null) {
                Matrix4f bodyPose = new Matrix4f(view).translate((float) (bodyAt[0] - cam.x), (float) (bodyAt[1] - cam.y), (float) (bodyAt[2] - cam.z));
                body.bind();
                body.drawWithShader(bodyPose, RenderSystem.getProjectionMatrix(), SkyShaders.color());
                VertexBuffer.unbind();
            }
            // then everything that glows, added on top, writing no depth
            RenderSystem.depthMask(false);
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            BufferBuilder b = Tesselator.getInstance().getBuilder();
            b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            Mesh m = new Mesh(b, view, cam.x, cam.y, cam.z);
            woundLight(m, v, time);
            cracks(m, stillAt[0], stillAt[2], true, time);
            threads(m, v, beat, cam, Math.max(64, Minecraft.getInstance().options.getEffectiveRenderDistance() * 16 * 0.85));
            for (net.minecraft.world.entity.Entity e : level.entitiesForRendering())
                if (e instanceof com.jams.relicforge.archivist.beyond.BlightSpike s && s.inSky())
                    spike(m, s.from(), s.pull(), s.to(), s.along(partial), cam);
            BufferUploader.drawWithShader(b.end());
        } finally {
            popProjection();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(515);
            // the sky's own depth is in another projection's terms: clear it before the world is drawn
            if (ownDepth) RenderSystem.clear(256, Minecraft.ON_OSX);
        }
    }

    private static VertexBuffer body;
    private static boolean bodyEmpty = true;
    private static final long[] BODY_KEY = {Long.MIN_VALUE};
    private static double[] bodyAt = new double[3];
    private static final SkyQuads BUILT = new SkyQuads();

    /** Swaps the frame's projection for the same one with a far plane past the farthest dish. */
    static void pushProjection() {
        RenderSystem.backupProjectionMatrix();
        float far = Minecraft.getInstance().gameRenderer.getDepthFar();
        Matrix4f swap = new Matrix4f().perspective(1, 1, 1f, FAR).mul(new Matrix4f().perspective(1, 1, 0.05f, far).invert());
        RenderSystem.setProjectionMatrix(swap.mul(RenderSystem.getProjectionMatrix()), RenderSystem.getVertexSorting());
    }

    static void popProjection() {
        RenderSystem.restoreProjectionMatrix();
    }

    // ---- the still parts -------------------------------------------------------------------------------------------

    static void stars(Mesh m) {
        long seed = Seeds.ofString("relicforge:dark_between/stars");
        double far = FAR * 0.8;
        for (int i = 0; i < 900; i++) {
            long h = Seeds.mix(seed + i);
            double u = (h >>> 11) * 0x1.0p-53, v = (Seeds.mix(h) >>> 11) * 0x1.0p-53;
            double yaw = u * 2 * Math.PI, pitch = Math.asin(v * 2 - 1);
            double x = Math.cos(pitch) * Math.cos(yaw), y = Math.sin(pitch), z = Math.cos(pitch) * Math.sin(yaw);
            float k = 0.25f + 0.55f * (float) ((Seeds.mix(h ^ 0xABCL) >>> 11) * 0x1.0p-53);
            float size = (float) (far * (0.0006 + 0.0012 * k));
            m.billboard(new double[] {m.ox + x * far, m.oy + y * far, m.oz + z * far}, size, k * 0.85f, k * 0.9f, k, 1, true);
        }
    }

    /** Other dishes, far off in the dark: closed domes, faintly lit. One is the Annex, latticed and blue. */
    static void dishes(Mesh m) {
        long seed = Seeds.ofString("relicforge:dark_between/dishes");
        for (int i = 0; i < 7; i++) {
            long h = Seeds.mix(seed + i);
            double a = (h >>> 11) * 0x1.0p-53 * 2 * Math.PI;
            if (Math.abs(Math.IEEEremainder(a - ANNEX_AT, 2 * Math.PI)) < 0.5) a += 1.0;
            double up = ((Seeds.mix(h) >>> 11) * 0x1.0p-53 - 0.5) * 0.6;
            double d = DISHES * (0.7 + 0.6 * ((Seeds.mix(h ^ 7) >>> 11) * 0x1.0p-53));
            float r = (float) (d * 0.012);
            dish(m, Math.cos(a) * d, Math.sin(up) * d, Math.sin(a) * d, r, new float[] {0.09f, 0.085f, 0.08f}, new float[] {0.35f, 0.3f, 0.22f});
        }
        float[] an = annex();
        int c = Aspect.ANNEX.colour;
        dish(m, an[0], an[1], an[2], 1500, new float[] {0.03f, 0.035f, 0.05f},
                new float[] {((c >> 16) & 255) / 255f * 0.8f, ((c >> 8) & 255) / 255f * 0.8f, (c & 255) / 255f * 0.8f});
    }

    /** A dish: a bowl under a dome, {@code r} across, with a band of light round its rim. */
    static void dish(Mesh m, double x, double y, double z, float r, float[] body, float[] rim) {
        int around = 32, rings = 8;
        for (int j = 0; j < around; j++) {
            double a0 = j * 2 * Math.PI / around, a1 = (j + 1) * 2 * Math.PI / around;
            for (int i = 0; i < rings; i++) {
                double p0 = Math.PI / 2 * i / rings, p1 = Math.PI / 2 * (i + 1) / rings;
                // the roof (up) and the bowl (down, shallower)
                for (int side = -1; side <= 1; side += 2) {
                    double h = side > 0 ? 0.55 : 0.4;
                    float shade = side > 0 ? 1f : 0.6f;
                    double[] q00 = sph(x, y, z, r, a0, p0, side * h), q01 = sph(x, y, z, r, a0, p1, side * h);
                    double[] q11 = sph(x, y, z, r, a1, p1, side * h), q10 = sph(x, y, z, r, a1, p0, side * h);
                    if (side > 0) m.quad(q00, q10, q11, q01, body[0] * shade, body[1] * shade, body[2] * shade, 1);
                    else m.quad(q00, q01, q11, q10, body[0] * shade, body[1] * shade, body[2] * shade, 1);
                }
            }
            double[] b0 = sph(x, y, z, r * 1.01, a0, 0, 1), b1 = sph(x, y, z, r * 1.01, a1, 0, 1);
            m.quad(b0, b1, new double[] {b1[0], b1[1] + r * 0.03, b1[2]}, new double[] {b0[0], b0[1] + r * 0.03, b0[2]}, rim[0], rim[1], rim[2], 1);
            m.quad(b1, b0, new double[] {b0[0], b0[1] + r * 0.03, b0[2]}, new double[] {b1[0], b1[1] + r * 0.03, b1[2]}, rim[0], rim[1], rim[2], 1);
        }
    }

    /** A point on a squashed sphere: angle {@code a} round, {@code p} up from the equator, heights times {@code h}. */
    static double[] sph(double x, double y, double z, double r, double a, double p, double h) {
        return new double[] {x + Math.cos(a) * Math.cos(p) * r, y + Math.sin(p) * r * h, z + Math.sin(a) * Math.cos(p) * r};
    }

    /**
     * The Premises from outside: the bowl underneath, the wall (whose near stretch is real blocks), and the screens'
     * vault for a roof, in to the tear's ragged edge (the same rips as from inside; the torn strips themselves are the
     * sky's own pieces, drawn with the body).
     */
    static void dome(Mesh m, BeyondView v) {
        double[] t = v.centre();
        int around = 192;
        float R = BeyondMap.DOME + BeyondMap.WALL - 1;
        float top = BeyondMap.WALL_TOP + 1;
        for (int j = 0; j < around; j++) {
            double a0 = j * 2 * Math.PI / around, a1 = (j + 1) * 2 * Math.PI / around;
            double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
            boolean rib = j % 6 == 0;
            float w = rib ? 0.2f : 0.15f;
            // the wall
            m.quad(new double[] {c0 * R, 0, s0 * R}, new double[] {c1 * R, 0, s1 * R}, new double[] {c1 * R, top, s1 * R}, new double[] {c0 * R, top, s0 * R},
                    w, w, w * 1.05f, 1);
            // the bowl: from the wall's foot round to its lowest point
            int rings = 14;
            for (int i = 0; i < rings; i++) {
                double p0 = Math.PI / 2 * i / rings, p1 = Math.PI / 2 * (i + 1) / rings;
                double r0 = R * Math.cos(p0), r1 = R * Math.cos(p1), y0 = -BOWL * Math.sin(p0), y1 = -BOWL * Math.sin(p1);
                float k = 0.11f - 0.06f * (float) (i / (double) rings);
                m.quad(new double[] {c0 * r1, y1, s0 * r1}, new double[] {c1 * r1, y1, s1 * r1}, new double[] {c1 * r0, y0, s1 * r0}, new double[] {c0 * r0, y0, s0 * r0},
                        k, k, k * 1.1f, 1);
            }
            // the roof, from the wall's top in to the tear's edge (round the tear's middle, which needn't be the dish's)
            double e0 = v.edge(a0), e1 = v.edge(a1);
            int roof = 24;
            for (int i = 0; i < roof; i++) {
                double f0 = i / (double) roof, f1 = (i + 1) / (double) roof;
                double[] q00 = roofPoint(c0, s0, R, e0, t, f0), q10 = roofPoint(c1, s1, R, e1, t, f0);
                double[] q01 = roofPoint(c0, s0, R, e0, t, f1), q11 = roofPoint(c1, s1, R, e1, t, f1);
                boolean seam = i % 4 == 0 || rib;
                float k = seam ? 0.2f : 0.15f + 0.02f * (float) Math.sin(j * 1.7 + i * 2.3);
                m.quad(q00, q10, q11, q01, k, k * 0.98f, k * 0.95f, 1);
            }
        }
    }

    // ---- rf439: Act 1's cracks, from outside -------------------------------------------------------------------------

    /** What the split cracks are, for the still mesh's key. */
    static long cracksKey() {
        long k = 0;
        for (var c : com.jams.relicforge.client.archivist.fight.FightClient.cracks()) if (c.split()) k = Seeds.combine(k, c.id() * 31L + c.shape().u());
        return k;
    }

    /**
     * Every split crack on the wall's outside, where you come out of it onto the gallery: the black split (its near
     * stretch is cut in the real wall too, this shows it the rest of the way round, grown up to four times far off)
     * or, with {@code glow}, its blue rim and a streak of it up the wall to the roof.
     */
    static void cracks(Mesh m, double ax, double az, boolean glow, float time) {
        int radius = Math.max(1, com.jams.relicforge.dome.Dome.clientRadius());
        double R = BeyondMap.DOME + BeyondMap.WALL - 0.4;
        double base = BeyondMap.GALLERY_Y + 1, room = BeyondMap.WALL_TOP - base;
        float pulse = 0.8f + 0.2f * (float) Math.sin(time * 0.08);
        for (var c : com.jams.relicforge.client.archivist.fight.FightClient.cracks()) {
            if (!c.split()) continue;
            com.jams.relicforge.core.archivist.fight.CrackShape s = c.shape();
            double th = (s.u() + 0.5) / radius;
            double dist = Math.hypot(Math.cos(th) * R - ax, Math.sin(th) * R - az);
            double g = Math.max(1, Math.min(4, dist / 600));
            double H = Math.min(s.height() * g, room);
            int steps = Math.max(8, Math.min(60, s.height() / 3));
            for (int i = 0; i < steps; i++) {
                double va = H * i / steps, vb = H * (i + 1) / steps;
                double[] lo = across(s, va, g), hi = across(s, vb, g);
                if (!glow) {
                    m.quad(wallAt(R, th, lo[0] - lo[1], base + va), wallAt(R, th, lo[0] + lo[1], base + va),
                            wallAt(R, th, hi[0] + hi[1], base + vb), wallAt(R, th, hi[0] - hi[1], base + vb), 0.02f, 0.016f, 0.04f, 1);
                } else {
                    float a = 0.6f * pulse;
                    for (int side = -1; side <= 1; side += 2) {
                        m.quad(wallAt(R + 0.1, th, lo[0] + side * lo[1], base + va), wallAt(R + 0.1, th, lo[0] + side * lo[1] * 3.5, base + va),
                                wallAt(R + 0.1, th, hi[0] + side * hi[1] * 3.5, base + vb), wallAt(R + 0.1, th, hi[0] + side * hi[1], base + vb),
                                0.18f, 0.61f, 1f, a, 0.18f, 0.61f, 1f, 0);
                    }
                }
            }
            if (glow) {
                // up the wall to the roof, fading as it climbs
                double w = Math.max(1, dist * 0.002);
                double y0 = base + H, y1 = BeyondMap.WALL_TOP + 1;
                m.quad(wallAt(R + 0.1, th, -w, y0), wallAt(R + 0.1, th, w, y0), wallAt(R + 0.1, th, w, y1), wallAt(R + 0.1, th, -w, y1),
                        0.18f, 0.61f, 1f, 0.45f * pulse, 0.18f, 0.61f, 1f, 0);
            }
        }
    }

    /** {middle offset, half-width} along the wall in blocks, {@code v} up a crack drawn {@code g} times its size. */
    static double[] across(com.jams.relicforge.core.archivist.fight.CrackShape s, double v, double g) {
        int sv = (int) Math.floor(v / g);
        return new double[] {(s.middle(sv) - s.u() - 0.5) * g, Math.max(0.5, s.half(Math.min(sv, s.height() - 1))) * g};
    }

    /** A point on the wall's outside at angle {@code th}, {@code along} blocks round from it, {@code y} up. */
    static double[] wallAt(double R, double th, double along, double y) {
        double a = th + along / R;
        return new double[] {Math.cos(a) * R, y, Math.sin(a) * R};
    }

    /** A point on the roof {@code f} of the way from the wall's top (0) in to the tear's edge (1), along direction (c, s). */
    static double[] roofPoint(double c, double s, double R, double edge, double[] t, double f) {
        double x = c * R + (t[0] + c * edge - c * R) * f, z = s * R + (t[1] + s * edge - s * R) * f;
        return new double[] {x, roofAt(x, z), z};
    }

    // ---- what glows -------------------------------------------------------------------------------------------------

    /** The screens' light pouring up out of the tear, and its burning edge. */
    static void woundLight(Mesh m, BeyondView v, float time) {
        if (!v.open()) return;
        double[] t = v.centre();
        double tx = t[0], tz = t[1];
        // the roof slopes under an off-centre tear, so its edge rises and falls round the circle
        float mid = roofAt(tx, tz);
        int around = 128;
        for (int j = 0; j < around; j++) {
            double a0 = j * 2 * Math.PI / around, a1 = (j + 1) * 2 * Math.PI / around;
            double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
            double e0 = v.edge(a0), e1 = v.edge(a1);
            double x0 = tx + c0 * e0, z0 = tz + s0 * e0, x1 = tx + c1 * e1, z1 = tz + s1 * e1;
            float y0 = roofAt(x0, z0), y1 = roofAt(x1, z1);
            // a pool of the screens' light below the rim
            m.quad(new double[] {tx, mid - 120, tz}, new double[] {tx, mid - 120, tz}, new double[] {x1, y1 - 20, z1}, new double[] {x0, y0 - 20, z0},
                    0.75f, 0.62f, 0.45f, 0.8f, 0.75f, 0.62f, 0.45f, 0.35f);
            // light rising out of it, fading
            float flick = 0.6f + 0.4f * (float) Math.sin(time * 0.05 + j * 2.1);
            m.quad(new double[] {tx + c0 * e0 * 0.95, y0 - 15, tz + s0 * e0 * 0.95}, new double[] {tx + c1 * e1 * 0.95, y1 - 15, tz + s1 * e1 * 0.95},
                    new double[] {tx + c1 * e1 * 0.8, mid + 700, tz + s1 * e1 * 0.8}, new double[] {tx + c0 * e0 * 0.8, mid + 700, tz + s0 * e0 * 0.8},
                    0.5f, 0.4f, 0.28f, 0.22f * flick, 0.5f, 0.4f, 0.28f, 0);
            // the torn edge, burning and sparking
            float burn = 0.5f + 0.5f * (float) Math.max(0, Math.sin(time * 0.31 + j * 5.7));
            m.quad(new double[] {x0, y0 - 4, z0}, new double[] {x1, y1 - 4, z1}, new double[] {x1, y1 + 8, z1}, new double[] {x0, y0 + 8, z0},
                    1f, 0.5f, 0.18f, 0.6f * burn, 1f, 0.5f, 0.18f, 0.6f * burn);
        }
    }

    /**
     * The Blight's threads where the world's blocks don't reach: from each blighted limb down over the roof to the rim
     * and down the wall, the mooring and web out to the anchors, and from each anchor on to the Annex. Near the camera
     * the real thread blocks stand in, so the lines fade out there. A cut anchor's threads hang slack, dark.
     */
    static void threads(Mesh m, BeyondView v, double beat, Vec3 cam, double near) {
        int c = Aspect.ANNEX.colour;
        float lr = ((c >> 16) & 255) / 255f, lg = ((c >> 8) & 255) / 255f, lb = (c & 255) / 255f;
        float pulse = 0.65f + 0.35f * (float) beat;
        float[] an = annex();
        for (BeyondMap.Thread t : BeyondMap.threads()) {
            boolean own = t.kind() == BeyondMap.Kind.FONT;
            boolean cut = !own && BeyondClient.cut(t.anchor());
            if (t.kind() == BeyondMap.Kind.RISE) {
                // up the wall's face, and on over the roof to the limb
                if (cut) continue;
                double[] p = v.reach(t.anchor());
                double[] top = t.b();
                m.line(t.a(), top, 1.6, lr, lg, lb, 0.8f * pulse, cam, near);
                double[] over = {top[0] * 0.9, roofY((float) (BeyondMap.DOME * 0.9)) + 20, top[2] * 0.9};
                m.line(top, over, 2.0, lr, lg, lb, 0.8f * pulse, cam, near);
                // and up to the arm it steers; with no body in sight it ends on the roof, pulled taut at nothing
                if (p != null) m.line(over, p, 2.4, lr, lg, lb, 0.85f * pulse, cam, 0);
                continue;
            }
            float r = own ? 1f : cut ? 0.12f : lr, g = own ? 0.95f : cut ? 0.12f : lg, b = own ? 0.82f : cut ? 0.14f : lb;
            float a = own ? 0.9f : cut ? 0.5f : 0.85f * pulse;
            int n = Math.max(2, (int) (t.length() / 24));
            double[] prev = t.at(0);
            for (int s = 1; s <= n; s++) {
                double[] p = t.at(s / (double) n);
                if (cut) p[1] -= 40 * Math.sin(Math.PI * s / n) + 0.0;
                m.line(prev, p, 1.4, r, g, b, a, cam, near);
                prev = p;
            }
        }
        // from every anchor on across the dark to the Annex; a cut one's hangs down into nothing
        for (int i = 0; i < BeyondMap.ANCHORS; i++) {
            int[] ac = BeyondMap.anchor(i);
            double[] from = {ac[0] + 0.5, ac[1] + 0.5, ac[2] + 0.5};
            if (BeyondClient.cut(i)) {
                m.line(from, new double[] {from[0] + 6, from[1] - 260, from[2] + 4}, 0.8, 0.12f, 0.12f, 0.14f, 0.5f, cam, 40);
                continue;
            }
            m.line(from, new double[] {an[0], an[1] + 900, an[2]}, 0.8, lr, lg, lb, 0.7f * pulse, cam, 40);
            // and the heart-glow on the anchor itself, so it can be found from across the dark
            m.billboard(from, 14, lr, lg, lb, 0.5f * pulse, false);
        }
        // the Archivist's own pale thread from the Font up to its core
        int[] f = BeyondMap.font();
        double[] core = v.core();
        if (core != null) m.line(new double[] {f[0] + 0.5, f[1] + 2, f[2] + 0.5}, core, 3.0, 1f, 0.95f, 0.8f, 0.55f, cam, 0);
        m.billboard(new double[] {f[0] + 0.5, f[1] + 6, f[2] + 0.5}, 30, 1f, 0.97f, 0.88f, 0.6f, false);
    }

    /**
     * A Blight spike up in the sky, {@code t} along its arc from its arm ({@code from}, pulled by {@code pull}) to its mark:
     * a streak of the Blight's light with a bright head, and a flare off the arm as it is thrown.
     */
    public static void spike(Mesh m, double[] from, double[] pull, double[] to, double t, Vec3 cam) {
        int c = Aspect.ANNEX.colour;
        float lr = ((c >> 16) & 255) / 255f, lg = ((c >> 8) & 255) / 255f, lb = (c & 255) / 255f;
        double[] h = Reach.heading(from, pull, to, t);
        double speed = Math.sqrt(h[0] * h[0] + h[1] * h[1] + h[2] * h[2]);
        double[] head = Reach.arc(from, pull, to, t), prev = head;
        // wide enough to pick out from across the dark
        double far = Math.sqrt(Math.pow(head[0] - cam.x, 2) + Math.pow(head[1] - cam.y, 2) + Math.pow(head[2] - cam.z, 2));
        double w = Math.max(3.5, far * 0.006);
        // the trail, some 160 blocks back along the arc, fading
        int n = 6;
        for (int i = 1; i <= n; i++) {
            double[] p = Reach.arc(from, pull, to, Math.max(0, t - Math.max(160, far * 0.08) / Math.max(1e-6, speed) * i / n));
            float f = 1 - (i - 1) / (float) n;
            m.line(p, prev, w * (0.3 + 0.7 * f), lr, lg, lb, 0.85f * f, cam, 0);
            prev = p;
        }
        m.billboard(head, Math.max(7, w * 1.6), 0.75f, 0.9f, 1f, 0.9f, false);
        if (t < 0.06) m.billboard(from, 60 * (1 - t / 0.06) + 10, lr, lg, lb, 0.8f * (float) (1 - t / 0.06), false);
    }

    // ---- a mesh in blocks round a point ------------------------------------------------------------------------------

    /** Where a mesh's vertices go: a {@link BufferBuilder} in the game, a software rasteriser in the offline preview. */
    @FunctionalInterface
    public interface Sink {
        void vertex(float x, float y, float z, float r, float g, float b, float a);
    }

    /** Writes quads at true size, relative to {@code (ox, oy, oz)} (the camera, or the baked mesh's point). */
    public static final class Mesh {
        final Sink sink;
        final double ox, oy, oz;

        Mesh(BufferBuilder b, Matrix4f pose, double ox, double oy, double oz) {
            this((x, y, z, r, g, bl, a) -> b.vertex(pose, x, y, z).color(r, g, bl, a).endVertex(), ox, oy, oz);
        }

        public Mesh(Sink sink, double ox, double oy, double oz) {
            this.sink = sink;
            this.ox = ox;
            this.oy = oy;
            this.oz = oz;
        }

        void v(double[] p, float r, float g, float bl, float a) {
            sink.vertex((float) (p[0] - ox), (float) (p[1] - oy), (float) (p[2] - oz), clamp(r), clamp(g), clamp(bl), clamp(a));
        }

        void quad(double[] p0, double[] p1, double[] p2, double[] p3, float r, float g, float bl, float a) {
            v(p0, r, g, bl, a);
            v(p1, r, g, bl, a);
            v(p2, r, g, bl, a);
            v(p3, r, g, bl, a);
        }

        /** A quad whose first two corners are one colour and last two another. */
        void quad(double[] p0, double[] p1, double[] p2, double[] p3, float r0, float g0, float b0, float a0, float r1, float g1, float b1, float a1) {
            v(p0, r0, g0, b0, a0);
            v(p1, r0, g0, b0, a0);
            v(p2, r1, g1, b1, a1);
            v(p3, r1, g1, b1, a1);
        }

        /**
         * A glowing line from {@code p} to {@code q} (world blocks), turned to face the camera, at least {@code width}
         * blocks wide and wider far off so it never thins to nothing; faded out within {@code near} of the camera.
         */
        void line(double[] p, double[] q, double width, float r, float g, float bl, float a, Vec3 cam, double near) {
            double mx = (p[0] + q[0]) / 2 - cam.x, my = (p[1] + q[1]) / 2 - cam.y, mz = (p[2] + q[2]) / 2 - cam.z;
            double dist = Math.sqrt(mx * mx + my * my + mz * mz);
            double dx = q[0] - p[0], dy = q[1] - p[1], dz = q[2] - p[2];
            // a long line is cut so its width and fade follow the distance along it, not just at its middle (a thread
            // from an anchor beside you up to an arm would otherwise be a wedge as wide at your end as at the arm's)
            double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (len > Math.max(24, dist * 0.4)) {
                double[] mid = {(p[0] + q[0]) / 2, (p[1] + q[1]) / 2, (p[2] + q[2]) / 2};
                line(p, mid, width, r, g, bl, a, cam, near);
                line(mid, q, width, r, g, bl, a, cam, near);
                return;
            }
            float fade = near <= 0 ? 1 : (float) Math.max(0, Math.min(1, (dist - near) / (near * 0.3)));
            if (fade <= 0) return;
            // across: perpendicular to the line and to the way to the camera
            double sx = dy * mz - dz * my, sy = dz * mx - dx * mz, sz = dx * my - dy * mx;
            double sl = Math.sqrt(sx * sx + sy * sy + sz * sz);
            if (sl < 1e-9) return;
            double w = Math.max(width, dist * 0.0018) / 2 / sl;
            sx *= w;
            sy *= w;
            sz *= w;
            float al = a * fade;
            double[] p0 = {p[0] - sx, p[1] - sy, p[2] - sz}, p1 = {p[0] + sx, p[1] + sy, p[2] + sz};
            double[] q1 = {q[0] + sx, q[1] + sy, q[2] + sz}, q0 = {q[0] - sx, q[1] - sy, q[2] - sz};
            quad(p0, p1, q1, q0, r, g, bl, al);
        }

        /** A disc at {@code p} (world blocks) turned to face this mesh's point; soft-edged unless {@code hard}. */
        void billboard(double[] p, double size, float r, float g, float bl, float a, boolean hard) {
            double fx = p[0] - ox, fy = p[1] - oy, fz = p[2] - oz;
            double l = Math.sqrt(fx * fx + fy * fy + fz * fz);
            if (l < 1e-6) return;
            fx /= l;
            fy /= l;
            fz /= l;
            double ux = 0, uy = 1, uz = 0;
            if (Math.abs(fy) > 0.95) {
                ux = 1;
                uy = 0;
            }
            double sx = fy * uz - fz * uy, sy = fz * ux - fx * uz, sz = fx * uy - fy * ux;
            double s = Math.sqrt(sx * sx + sy * sy + sz * sz);
            sx /= s;
            sy /= s;
            sz /= s;
            double tx = sy * fz - sz * fy, ty = sz * fx - sx * fz, tz = sx * fy - sy * fx;
            int n = 10;
            for (int i = 0; i < n; i++) {
                double a0 = i * 2 * Math.PI / n, a1 = (i + 1) * 2 * Math.PI / n;
                double[] e0 = {p[0] + (sx * Math.cos(a0) + tx * Math.sin(a0)) * size, p[1] + (sy * Math.cos(a0) + ty * Math.sin(a0)) * size, p[2] + (sz * Math.cos(a0) + tz * Math.sin(a0)) * size};
                double[] e1 = {p[0] + (sx * Math.cos(a1) + tx * Math.sin(a1)) * size, p[1] + (sy * Math.cos(a1) + ty * Math.sin(a1)) * size, p[2] + (sz * Math.cos(a1) + tz * Math.sin(a1)) * size};
                quad(p, p, e1, e0, r, g, bl, a, r, g, bl, hard ? a : 0);
            }
        }

        static float clamp(float v) {
            return Math.max(0, Math.min(1, v));
        }
    }

    // ---- hooks ------------------------------------------------------------------------------------------------------

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
    public static final class ForgeEvents {
        private ForgeEvents() {}

        /** Under a shader pack it is drawn over the finished picture instead (as every Relicforge sky is, rf338). */
        @SubscribeEvent
        public static void afterPack(RenderLevelStageEvent event) {
            if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
            ClientLevel level = Minecraft.getInstance().level;
            if (level == null || !(level.effects() instanceof Effects) || !SkyShaders.afterPack()) return;
            SkyShaders.overlay(event, (stack, camera, partial) -> safeDraw(level, partial, stack, camera, false));
        }

        /**
         * The sky draws the dish and the far islands' threads past the render distance in the same places the blocks
         * stand, so the blocks barely fog: a long fade into the dark would leave a black band between them and the
         * sky's lit wall.
         */
        @SubscribeEvent
        public static void fog(ViewportEvent.RenderFog event) {
            ClientLevel level = Minecraft.getInstance().level;
            if (level == null || !(level.effects() instanceof Effects) || event.getMode() != net.minecraft.client.renderer.FogRenderer.FogMode.FOG_TERRAIN) return;
            float far = event.getFarPlaneDistance();
            event.setNearPlaneDistance(far * 0.92f);
            event.setFarPlaneDistance(far * 1.15f);
            event.setCanceled(true);
        }
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void effects(RegisterDimensionSpecialEffectsEvent event) {
            event.register(RelicForge.id("dark_between"), new Effects());
        }
    }
}
