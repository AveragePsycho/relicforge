package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.visual.ColorMath;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Solid VFX: glowing textured geometry drawn in the world, alongside the particles. Beams are
 * ribbons with a scrolling core, shockwaves are expanding rings on the ground, auras and domains
 * are noise-textured domes, slashes are crescents that sweep open, eruptions are pillars. Each
 * shape lives a few ticks and animates itself from its age. Client only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class WorldFx {
    private WorldFx() {}

    private static final int MAX_SHAPES = 600;
    private static final List<Shape> ACTIVE = new ArrayList<>();

    // --- public API ---------------------------------------------------------------------------

    /** A ribbon from {@code a} to {@code b}. Jagged beams re-roll their kinks every two ticks, like lightning. */
    public static void beam(Vec3 a, Vec3 b, float width, int core, int outer, int life, boolean jagged) {
        add(new Beam(a, b, width, core, outer, life, jagged));
    }

    /** A flat ring on the ground expanding from nothing to {@code radius}. */
    public static void shockwave(Vec3 center, float radius, int color, int life) {
        add(new Ring(center, radius, color, life, true));
    }

    /** A flat ring held at {@code radius}, fading in and out: the steady edge of an area. */
    public static void edge(Vec3 center, float radius, int color, int life) {
        add(new Ring(center, radius, color, life, false));
    }

    /** A camera-facing burst of light. */
    public static void flash(Vec3 center, float size, int color, int life) {
        add(new Flash(center, size, color, life));
    }

    /** A soft glow lying on the ground. */
    public static void groundGlow(Vec3 center, float radius, int color, int life) {
        add(new GroundGlow(center, radius, color, life));
    }

    /** A translucent noise-textured dome (or full sphere) of {@code radius}. */
    public static void dome(Vec3 center, float radius, int color, int life, float alpha, boolean sphere) {
        add(new Dome(center, radius, color, life, alpha, sphere));
    }

    /** A horizontal crescent slash sweeping open across {@code arc} radians around {@code dir}. */
    public static void crescent(Vec3 center, Vec3 dir, float radius, float arc, float width, int color, int life) {
        add(new Crescent(center, dir, radius, arc, width, color, life));
    }

    /** A vertical column of light rising from {@code base}. */
    public static void pillar(Vec3 base, float height, float width, int color, int life) {
        add(new Beam(base, base.add(0, height, 0), width, ColorMath.mix(color, 0xFFFFFF, 0.6f), color, life, false));
    }

    /** A flat fan of light spreading from {@code origin} along {@code dir}, out to {@code range}. */
    public static void fan(Vec3 origin, Vec3 dir, float range, float halfAngle, int color, int life) {
        add(new Fan(origin, dir, range, halfAngle, color, life));
    }

    /**
     * A standing portal (rf67): a vertical oval facing along {@code normal}, a swirling well of the
     * element inside a bright rim, centred on {@code center}. Sending it again for the same spot keeps
     * that portal open (and eases it to the new size) instead of opening a second one, so a server can
     * hold one open by repeating it; left alone it closes when {@code life} runs out.
     */
    public static void portal(Vec3 center, Vec3 normal, float halfWidth, float halfHeight, int deep, int rim, int core, int life) {
        portal(center, normal, halfWidth, halfHeight, deep, rim, core, life, false);
    }

    /** As above; {@code square} fills a rectangle (a Gatehouse's frame, rf401) instead of an oval. */
    public static void portal(Vec3 center, Vec3 normal, float halfWidth, float halfHeight, int deep, int rim, int core, int life, boolean square) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        long now = level.getGameTime();
        for (Shape s : ACTIVE) {
            if (s instanceof Portal p && p.c.distanceToSqr(center) < 0.01 && !p.closing()) {
                p.renew(now, halfWidth, halfHeight, life);
                return;
            }
        }
        Portal p = new Portal(center, normal, halfWidth, halfHeight, deep, rim, core, life);
        p.square = square;
        add(p);
    }

    /** Closes the portal at {@code center}, if one is open there: it pinches shut over a few ticks. */
    public static void closePortal(Vec3 center) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        for (Shape s : ACTIVE) {
            if (s instanceof Portal p && p.c.distanceToSqr(center) < 0.01) p.close(level.getGameTime());
        }
    }

    /** For shapes made elsewhere in this package (MartialFx's flying slashes and seams). */
    static void addShape(Shape s) {
        add(s);
    }

    private static void add(Shape s) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        s.born = level.getGameTime();
        if (ACTIVE.size() >= MAX_SHAPES) {
            // Drop the oldest passing effect; a held-open portal evicted here would only reopen with a flare.
            for (int i = 0; i < ACTIVE.size(); i++) {
                if (!(ACTIVE.get(i) instanceof Portal)) {
                    ACTIVE.remove(i);
                    break;
                }
            }
        }
        ACTIVE.add(s);
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) ACTIVE.clear();
    }

    // --- rendering ----------------------------------------------------------------------------

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ACTIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float now = mc.level.getGameTime() + event.getPartialTick();
        Draw d = new Draw(event.getPoseStack(), com.jams.relicforge.client.ShaderPacks.levelBuffers(), event.getCamera(), now);
        Iterator<Shape> it = ACTIVE.iterator();
        while (it.hasNext()) {
            Shape s = it.next();
            float age = now - s.born;
            if (age >= s.life || age < -2) {
                it.remove();
                continue;
            }
            s.render(d, Math.max(0, age), Mth.clamp(age / s.life, 0, 1));
        }
        d.finish();
    }

    /**
     * Vertex plumbing shared by every shape and by the projectile renderer: positions are given in
     * world space and written relative to {@code origin} (the camera, or an entity being rendered).
     */
    public static final class Draw {
        final Matrix4f pose;
        final MultiBufferSource buffers;
        final Vec3 origin, eye;
        final Vector3f left, up;
        final float time;
        private final Set<RenderType> used = new HashSet<>();

        Draw(PoseStack stack, MultiBufferSource.BufferSource buffers, Camera camera, float time) {
            this(stack.last().pose(), buffers, camera.getPosition(), camera, time);
        }

        public Draw(Matrix4f pose, MultiBufferSource buffers, Vec3 origin, Camera camera, float time) {
            this.pose = pose;
            this.buffers = buffers;
            this.origin = origin;
            this.eye = camera.getPosition();
            this.left = camera.getLeftVector();
            this.up = camera.getUpVector();
            this.time = time;
        }

        public VertexConsumer buffer(ResourceLocation texture) {
            RenderType type = RelicRenderTypes.additive(texture);
            used.add(type);
            return buffers.getBuffer(type);
        }

        void vertex(VertexConsumer vc, double x, double y, double z, int rgb, float alpha, float u, float v) {
            int a = Mth.clamp((int) (alpha * 255), 0, 255);
            vc.vertex(pose, (float) (x - origin.x), (float) (y - origin.y), (float) (z - origin.z))
                    .color((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, a)
                    .uv(u, v).uv2(LightTexture.FULL_BRIGHT).endVertex();
        }

        /** A camera-facing square of half-size {@code r} centred on {@code c}. */
        public void billboard(VertexConsumer vc, Vec3 c, float r, int rgb, float alpha) {
            float lx = left.x() * r, ly = left.y() * r, lz = left.z() * r;
            float ux = up.x() * r, uy = up.y() * r, uz = up.z() * r;
            vertex(vc, c.x + lx - ux, c.y + ly - uy, c.z + lz - uz, rgb, alpha, 0, 1);
            vertex(vc, c.x - lx - ux, c.y - ly - uy, c.z - lz - uz, rgb, alpha, 1, 1);
            vertex(vc, c.x - lx + ux, c.y - ly + uy, c.z - lz + uz, rgb, alpha, 1, 0);
            vertex(vc, c.x + lx + ux, c.y + ly + uy, c.z + lz + uz, rgb, alpha, 0, 0);
        }

        /** A flat horizontal square of half-size {@code r}. */
        void flat(VertexConsumer vc, Vec3 c, float r, int rgb, float alpha) {
            vertex(vc, c.x - r, c.y, c.z - r, rgb, alpha, 0, 0);
            vertex(vc, c.x - r, c.y, c.z + r, rgb, alpha, 0, 1);
            vertex(vc, c.x + r, c.y, c.z + r, rgb, alpha, 1, 1);
            vertex(vc, c.x + r, c.y, c.z - r, rgb, alpha, 1, 0);
        }

        /** A camera-facing ribbon through {@code pts}, textured along its length from {@code u0}. */
        void ribbon(VertexConsumer vc, List<Vec3> pts, float width, int rgb, float alpha, float u0, float uPerBlock) {
            ribbon(vc, pts, width, width, rgb, alpha, alpha, u0, uPerBlock);
        }

        /** As above, with width and alpha running from the first point's values to the last's. */
        public void ribbon(VertexConsumer vc, List<Vec3> pts, float w0, float w1, int rgb, float a0, float a1, float u0, float uPerBlock) {
            float u = u0;
            int segs = pts.size() - 1;
            for (int i = 0; i < segs; i++) {
                float k0 = i / (float) segs, k1 = (i + 1) / (float) segs;
                float wa = Mth.lerp(k0, w0, w1) / 2, wb = Mth.lerp(k1, w0, w1) / 2;
                float aa = Mth.lerp(k0, a0, a1), ab = Mth.lerp(k1, a0, a1);
                Vec3 a = pts.get(i), b = pts.get(i + 1);
                Vec3 dir = b.subtract(a);
                double len = dir.length();
                if (len < 1e-4) continue;
                Vec3 mid = a.add(b).scale(0.5);
                Vec3 side = mid.subtract(eye).cross(dir);
                if (side.lengthSqr() < 1e-8) side = new Vec3(0, 1, 0).cross(dir);
                side = side.normalize();
                float u1 = u + (float) len * uPerBlock;
                vertex(vc, a.x - side.x * wa, a.y - side.y * wa, a.z - side.z * wa, rgb, aa, u, 1);
                vertex(vc, a.x + side.x * wa, a.y + side.y * wa, a.z + side.z * wa, rgb, aa, u, 0);
                vertex(vc, b.x + side.x * wb, b.y + side.y * wb, b.z + side.z * wb, rgb, ab, u1, 0);
                vertex(vc, b.x - side.x * wb, b.y - side.y * wb, b.z - side.z * wb, rgb, ab, u1, 1);
                u = u1;
            }
        }

        void finish() {
            if (buffers instanceof MultiBufferSource.BufferSource source) {
                for (RenderType t : used) source.endBatch(t);
            }
        }
    }

    // --- shapes -------------------------------------------------------------------------------

    abstract static class Shape {
        long born;
        int life;

        Shape(int life) {
            this.life = Math.max(1, life);
        }

        /** @param age ticks since spawn; @param t age as 0..1 of life */
        abstract void render(Draw d, float age, float t);
    }

    static float easeOut(float t) {
        float k = 1 - t;
        return 1 - k * k * k;
    }

    /** Quick fade in over the first {@code in} of life, ease out over the rest. */
    static float envelope(float t, float in) {
        if (t < in) return t / in;
        float k = (t - in) / (1 - in);
        return 1 - k * k;
    }

    static final class Beam extends Shape {
        final Vec3 a, b;
        final float width;
        final int core, outer;
        final boolean jagged;

        Beam(Vec3 a, Vec3 b, float width, int core, int outer, int life, boolean jagged) {
            super(life);
            this.a = a; this.b = b; this.width = width; this.core = core; this.outer = outer; this.jagged = jagged;
        }

        @Override
        void render(Draw d, float age, float t) {
            List<Vec3> pts = jagged ? kinks((long) (born * 31 + (int) (age / 2))) : List.of(a, b);
            float w = width * (0.6f + 0.4f * envelope(t, 0.15f));
            float alpha = envelope(t, 0.1f);
            float scroll = -d.time * 0.12f;
            VertexConsumer beam = d.buffer(RelicRenderTypes.BEAM);
            d.ribbon(beam, pts, w * 1.9f, outer, alpha * 0.55f, scroll, 0.25f / Math.max(0.1f, width));
            d.ribbon(beam, pts, w * 0.75f, core, alpha, scroll * 1.7f, 0.35f / Math.max(0.1f, width));
            VertexConsumer glow = d.buffer(RelicRenderTypes.GLOW);
            d.billboard(glow, a, w * 1.6f, outer, alpha * 0.7f);
            d.billboard(glow, b, w * 2.2f, core, alpha * 0.8f);
        }

        private List<Vec3> kinks(long seed) {
            Random r = new Random(seed);
            Vec3 delta = b.subtract(a);
            double len = delta.length();
            int n = Math.max(2, (int) (len * 1.8));
            Vec3 dir = delta.scale(1 / Math.max(1e-4, len));
            Vec3 up = Math.abs(dir.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
            Vec3 u = dir.cross(up).normalize(), v = dir.cross(u).normalize();
            List<Vec3> pts = new ArrayList<>(n + 1);
            for (int i = 0; i <= n; i++) {
                double k = i / (double) n;
                double amp = (i == 0 || i == n) ? 0 : 0.35 * Math.sin(Math.PI * k) + 0.1;
                pts.add(a.add(delta.scale(k)).add(u.scale((r.nextDouble() * 2 - 1) * amp)).add(v.scale((r.nextDouble() * 2 - 1) * amp)));
            }
            return pts;
        }
    }

    static final class Ring extends Shape {
        final Vec3 c;
        final float radius;
        final int color;
        final boolean expand;

        Ring(Vec3 c, float radius, int color, int life, boolean expand) {
            super(life);
            this.c = c.add(0, 0.08, 0); this.radius = radius; this.color = color; this.expand = expand;
        }

        @Override
        void render(Draw d, float age, float t) {
            float r = expand ? radius * easeOut(t) : radius;
            float alpha = expand ? (1 - t) * (1 - t) * 1.2f : envelope(t, 0.2f) * 0.9f;
            // The ring texture peaks at 86% of its half-size.
            d.flat(d.buffer(RelicRenderTypes.RING), c, Math.max(0.05f, r / 0.86f), color, alpha);
            if (expand) d.flat(d.buffer(RelicRenderTypes.GLOW), c, Math.max(0.05f, r * 0.9f), color, alpha * 0.35f);
        }
    }

    static final class Flash extends Shape {
        final Vec3 c;
        final float size;
        final int color;

        Flash(Vec3 c, float size, int color, int life) {
            super(life);
            this.c = c; this.size = size; this.color = color;
        }

        @Override
        void render(Draw d, float age, float t) {
            float s = size * (0.55f + 0.45f * easeOut(Math.min(1, t * 3)));
            float alpha = (1 - t) * (1 - t);
            VertexConsumer glow = d.buffer(RelicRenderTypes.GLOW);
            d.billboard(glow, c, s, color, alpha);
            d.billboard(glow, c, s * 0.45f, 0xFFFFFF, alpha);
        }
    }

    static final class GroundGlow extends Shape {
        final Vec3 c;
        final float radius;
        final int color;

        GroundGlow(Vec3 c, float radius, int color, int life) {
            super(life);
            this.c = c.add(0, 0.06, 0); this.radius = radius; this.color = color;
        }

        @Override
        void render(Draw d, float age, float t) {
            d.flat(d.buffer(RelicRenderTypes.GLOW), c, radius, color, envelope(t, 0.15f) * 0.6f);
        }
    }

    static final class Dome extends Shape {
        final Vec3 c;
        final float radius, alpha;
        final int color;
        final boolean sphere;

        Dome(Vec3 c, float radius, int color, int life, float alpha, boolean sphere) {
            super(life);
            this.c = c; this.radius = radius; this.color = color; this.alpha = alpha; this.sphere = sphere;
        }

        @Override
        void render(Draw d, float age, float t) {
            float a = alpha * envelope(t, 0.25f);
            float r = radius * (0.92f + 0.08f * easeOut(Math.min(1, t * 4)));
            int longs = 24, lats = sphere ? 12 : 7;
            double latEnd = sphere ? Math.PI : Math.PI / 2;
            VertexConsumer vc = d.buffer(RelicRenderTypes.NOISE);
            float scroll = d.time * 0.01f;
            for (int i = 0; i < longs; i++) {
                double p0 = i * Math.PI * 2 / longs, p1 = (i + 1) * Math.PI * 2 / longs;
                for (int j = 0; j < lats; j++) {
                    double q0 = j * latEnd / lats, q1 = (j + 1) * latEnd / lats;
                    // Brighter towards the rim (low latitude), like light grazing a bubble.
                    float rim0 = 0.35f + 0.65f * (float) Math.pow(Math.sin(q0 + 0.0001), 3);
                    float rim1 = 0.35f + 0.65f * (float) Math.pow(Math.sin(q1 + 0.0001), 3);
                    float u0 = i / (float) longs * 3, u1 = (i + 1) / (float) longs * 3;
                    float v0 = j / (float) lats * 1.5f + scroll, v1 = (j + 1) / (float) lats * 1.5f + scroll;
                    dome(d, vc, p0, q0, r, a * rim0, u0, v0);
                    dome(d, vc, p0, q1, r, a * rim1, u0, v1);
                    dome(d, vc, p1, q1, r, a * rim1, u1, v1);
                    dome(d, vc, p1, q0, r, a * rim0, u1, v0);
                }
            }
        }

        /** Polar angle q measured from the equator up (dome) or from the top down (sphere). */
        private void dome(Draw d, VertexConsumer vc, double p, double q, float r, float a, float u, float v) {
            double y, ring;
            if (sphere) {
                y = Math.cos(q) * r;
                ring = Math.sin(q) * r;
            } else {
                y = Math.sin(q) * r;
                ring = Math.cos(q) * r;
            }
            d.vertex(vc, c.x + Math.cos(p) * ring, c.y + y, c.z + Math.sin(p) * ring, color, a, u, v);
        }
    }

    static final class Crescent extends Shape {
        final Vec3 c, dir;
        final float radius, arc, width;
        final int color;

        Crescent(Vec3 c, Vec3 dir, float radius, float arc, float width, int color, int life) {
            super(life);
            Vec3 flat = new Vec3(dir.x, 0, dir.z);
            this.c = c; this.dir = flat.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : flat.normalize();
            this.radius = radius; this.arc = arc; this.width = width; this.color = color;
        }

        @Override
        void render(Draw d, float age, float t) {
            double yaw = Math.atan2(dir.z, dir.x);
            float reveal = easeOut(Math.min(1, t / 0.35f));
            float alpha = t < 0.35f ? 1 : 1 - (t - 0.35f) / 0.65f;
            int segs = 24;
            double start = yaw - arc / 2;
            VertexConsumer vc = d.buffer(RelicRenderTypes.BEAM);
            int core = ColorMath.mix(color, 0xFFFFFF, 0.55f);
            for (int pass = 0; pass < 2; pass++) {
                float w = pass == 0 ? width : width * 0.4f;
                int rgb = pass == 0 ? color : core;
                for (int i = 0; i < segs; i++) {
                    float k0 = i / (float) segs, k1 = (i + 1) / (float) segs;
                    if (k0 > reveal) break;
                    k1 = Math.min(k1, reveal);
                    // Thickest in the middle, tapering to points at both ends; the leading edge is brightest.
                    float t0 = (float) Math.sin(Math.PI * k0) * w, t1 = (float) Math.sin(Math.PI * k1) * w;
                    float lead0 = 0.5f + 0.5f * (1 - Math.min(1, (reveal - k0) * 3)), lead1 = 0.5f + 0.5f * (1 - Math.min(1, (reveal - k1) * 3));
                    double a0 = start + arc * k0, a1 = start + arc * k1;
                    d.vertex(vc, c.x + Math.cos(a0) * (radius - t0), c.y, c.z + Math.sin(a0) * (radius - t0), rgb, alpha * (pass == 0 ? 0.7f : lead0), k0, 1);
                    d.vertex(vc, c.x + Math.cos(a0) * (radius + t0 * 0.3f), c.y, c.z + Math.sin(a0) * (radius + t0 * 0.3f), rgb, alpha * (pass == 0 ? 0.7f : lead0), k0, 0);
                    d.vertex(vc, c.x + Math.cos(a1) * (radius + t1 * 0.3f), c.y, c.z + Math.sin(a1) * (radius + t1 * 0.3f), rgb, alpha * (pass == 0 ? 0.7f : lead1), k1, 0);
                    d.vertex(vc, c.x + Math.cos(a1) * (radius - t1), c.y, c.z + Math.sin(a1) * (radius - t1), rgb, alpha * (pass == 0 ? 0.7f : lead1), k1, 1);
                }
            }
        }
    }

    static final class Fan extends Shape {
        final Vec3 origin, dir;
        final float range, halfAngle;
        final int color;

        Fan(Vec3 origin, Vec3 dir, float range, float halfAngle, int color, int life) {
            super(life);
            this.origin = origin; this.dir = dir.normalize(); this.range = range; this.halfAngle = halfAngle; this.color = color;
        }

        @Override
        void render(Draw d, float age, float t) {
            Vec3 up = Math.abs(dir.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
            Vec3 side = dir.cross(up).normalize();
            float reach = range * easeOut(Math.min(1, t * 2.2f));
            float alpha = (1 - t) * 0.75f;
            int segs = 16;
            VertexConsumer vc = d.buffer(RelicRenderTypes.NOISE);
            float scroll = d.time * 0.05f;
            for (int i = 0; i < segs; i++) {
                double a0 = -halfAngle + 2 * halfAngle * i / segs, a1 = -halfAngle + 2 * halfAngle * (i + 1) / segs;
                Vec3 r0 = dir.scale(Math.cos(a0)).add(side.scale(Math.sin(a0)));
                Vec3 r1 = dir.scale(Math.cos(a1)).add(side.scale(Math.sin(a1)));
                Vec3 n0 = origin.add(r0.scale(reach * 0.15)), n1 = origin.add(r1.scale(reach * 0.15));
                Vec3 f0 = origin.add(r0.scale(reach)), f1 = origin.add(r1.scale(reach));
                float u0 = i / (float) segs, u1 = (i + 1) / (float) segs;
                d.vertex(vc, n0.x, n0.y, n0.z, color, alpha * 0.2f, u0, scroll);
                d.vertex(vc, f0.x, f0.y, f0.z, color, alpha, u0, scroll + 1);
                d.vertex(vc, f1.x, f1.y, f1.z, color, alpha, u1, scroll + 1);
                d.vertex(vc, n1.x, n1.y, n1.z, color, alpha * 0.2f, u1, scroll);
            }
        }
    }

    static final class Portal extends Shape {
        static final int OPEN_TICKS = 8, CLOSE_TICKS = 7;
        final Vec3 c, side, up = new Vec3(0, 1, 0);
        final int deep, rim, core;
        float hw, hh, targetW, targetH;
        /**
         * Age it's held open until (each repeat pushes it on), and the age it was told to shut, if it was.
         * Only past one of these does it pinch shut: while held it stays fully open, never re-opening.
         */
        float heldUntil, closeStart = -1;
        /** Squared off to fill a frame (rf401): its rings run round a rounded rectangle, not an oval. */
        boolean square;

        Portal(Vec3 c, Vec3 normal, float hw, float hh, int deep, int rim, int core, int life) {
            super(life + CLOSE_TICKS);
            this.heldUntil = life;
            Vec3 flat = new Vec3(normal.x, 0, normal.z);
            Vec3 n = flat.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : flat.normalize();
            this.c = c;
            this.side = up.cross(n).normalize();
            this.hw = this.targetW = hw;
            this.hh = this.targetH = hh;
            this.deep = deep;
            this.rim = rim;
            this.core = core;
        }

        boolean closing() {
            return closeStart >= 0;
        }

        void renew(long now, float w, float h, int more) {
            targetW = w;
            targetH = h;
            heldUntil = Math.max(heldUntil, now - born + more);
            life = (int) Math.ceil(heldUntil) + CLOSE_TICKS;
        }

        void close(long now) {
            if (closing()) return;
            closeStart = Math.min(heldUntil, now - born);
            life = (int) Math.ceil(closeStart) + CLOSE_TICKS;
        }

        /** A point on the oval: {@code rho} 0 at the centre to 1 on the rim, {@code theta} round it. */
        private Vec3 at(double rho, double theta, float open, double wobble) {
            double r = rho * (1 + wobble);
            double cs = Math.cos(theta), sn = Math.sin(theta);
            if (square) {
                // A superellipse: almost a rectangle, its corners just rounded.
                cs = Math.signum(cs) * Math.pow(Math.abs(cs), 0.25);
                sn = Math.signum(sn) * Math.pow(Math.abs(sn), 0.25);
            }
            return c.add(side.scale(cs * hw * r * open)).add(up.scale(sn * hh * r * open));
        }

        @Override
        void render(Draw d, float age, float t) {
            // Ease toward the size last asked for (a waiting gate is a slit; a linked one opens wide).
            hw += (targetW - hw) * 0.08f;
            hh += (targetH - hh) * 0.08f;
            float open = easeOut(Math.min(1, age / OPEN_TICKS));
            float shutAt = closing() ? closeStart : heldUntil;
            boolean shutting = age > shutAt;
            float left = shutAt + CLOSE_TICKS - age;
            if (shutting) open *= Math.max(0, left / CLOSE_TICKS) * (0.6f + 0.4f * (left / CLOSE_TICKS));
            if (open <= 0.01f) return;
            float time = d.time;
            int segs = 40, rings = 7;

            // The well: rings of the oval, a noise texture wound into a spiral that turns slowly, the
            // element's deep colour at the heart brightening toward the rim. Two layers turn against
            // each other, so it reads as depth rather than a flat sticker.
            for (int layer = 0; layer < 2; layer++) {
                VertexConsumer vc = d.buffer(RelicRenderTypes.NOISE);
                float spin = layer == 0 ? -0.05f : 0.035f, twist = layer == 0 ? 2.2f : -1.4f;
                int inner = layer == 0 ? deep : ColorMath.mix(deep, rim, 0.35f);
                int outer = layer == 0 ? rim : core;
                float strength = layer == 0 ? 1.15f : 0.6f;
                for (int j = 0; j < rings; j++) {
                    double r0 = j / (double) rings, r1 = (j + 1) / (double) rings;
                    float a0 = strength * (0.25f + 0.75f * (float) (r0 * r0)), a1 = strength * (0.25f + 0.75f * (float) (r1 * r1));
                    int c0 = ColorMath.mix(inner, outer, (float) r0), c1 = ColorMath.mix(inner, outer, (float) r1);
                    for (int i = 0; i < segs; i++) {
                        double q0 = i * Math.PI * 2 / segs, q1 = (i + 1) * Math.PI * 2 / segs;
                        float u0 = (float) (i / (double) segs * 2 + r0 * twist + time * spin), u1 = (float) ((i + 1) / (double) segs * 2 + r0 * twist + time * spin);
                        float u0b = (float) (i / (double) segs * 2 + r1 * twist + time * spin), u1b = (float) ((i + 1) / (double) segs * 2 + r1 * twist + time * spin);
                        float v0 = (float) (r0 * 1.4 - time * 0.02), v1 = (float) (r1 * 1.4 - time * 0.02);
                        Vec3 p00 = at(r0, q0, open, 0), p01 = at(r0, q1, open, 0), p11 = at(r1, q1, open, 0), p10 = at(r1, q0, open, 0);
                        d.vertex(vc, p00.x, p00.y, p00.z, c0, a0 * open, u0, v0);
                        d.vertex(vc, p10.x, p10.y, p10.z, c1, a1 * open, u0b, v1);
                        d.vertex(vc, p11.x, p11.y, p11.z, c1, a1 * open, u1b, v1);
                        d.vertex(vc, p01.x, p01.y, p01.z, c0, a0 * open, u1, v0);
                    }
                }
            }

            // The rim: a bright band that ripples a little, its glow scrolling round.
            List<Vec3> loop = new ArrayList<>(segs + 1);
            for (int i = 0; i <= segs; i++) {
                double q = i * Math.PI * 2 / segs;
                double wobble = 0.025 * Math.sin(q * 5 + time * 0.25) + 0.015 * Math.sin(q * 9 - time * 0.4);
                loop.add(at(1, q, open, wobble));
            }
            VertexConsumer beam = d.buffer(RelicRenderTypes.BEAM);
            float scroll = -time * 0.08f;
            // A slit (a gate waiting for its twin) gets a thinner rim, or the band would swallow it.
            float band = Math.max(0.35f, Math.min(1, hw / 0.5f)) * open;
            d.ribbon(beam, loop, 0.32f * band, 0.32f * band, rim, 0.55f * open, 0.55f * open, scroll, 0.6f);
            d.ribbon(beam, loop, 0.11f * band, 0.11f * band, core, 0.95f * open, 0.95f * open, scroll * 1.6f, 0.9f);

            // A soft glow behind it all, and a brighter flare as it opens or snaps shut.
            VertexConsumer glow = d.buffer(RelicRenderTypes.GLOW);
            d.billboard(glow, c, Math.max(hw, hh) * 1.5f * open, rim, 0.22f * open);
            float flare = age < OPEN_TICKS ? 1 - age / OPEN_TICKS : shutting ? 1 - left / CLOSE_TICKS : 0;
            if (flare > 0) d.billboard(glow, c, Math.max(hw, hh) * (1.2f + flare), core, 0.6f * flare);
        }
    }
}

