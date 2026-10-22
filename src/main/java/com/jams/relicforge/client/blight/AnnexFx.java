package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.client.vfx.WorldFx;
import com.jams.relicforge.core.blight.annex.AnnexPlan;
import com.jams.relicforge.core.blight.annex.AnnexRegions;
import com.jams.relicforge.core.blight.annex.KeyRisk;
import com.jams.relicforge.core.blight.annex.Attention;
import com.jams.relicforge.core.blight.hegemon.HegemonGait;
import com.jams.relicforge.core.blight.hegemon.HegemonGen;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.jams.relicforge.core.blight.hegemon.HegemonPose;
import com.jams.relicforge.core.blight.hegemon.V3;
import com.jams.relicforge.network.AnnexPacket;
import com.jams.relicforge.network.AnnexReachPacket;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import java.util.ArrayList;
import java.util.List;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/**
 * The Annex's Purge and Collapse as the client draws them (rf276; part 5, step 3's stages). The server sends where
 * they are once a second ({@link AnnexPacket}); everything else runs off the game clock here, so it costs the server
 * nothing and moves smoothly.
 * <ul>
 *   <li>The Purge: a wall of the Annex's light from the floor of the world to the sky, crossing the region. A bright
 *   core sheet with blueprint lines climbing it and a comb of hexes flickering on its face, faint sheets marking how
 *   thick it is, a burning strip where it meets the ground, sparks along its foot and a hum as it nears.</li>
 *   <li>The Collapse: a black fog rolling in from the Ward. An opaque wall at its edge (the region past it is gone:
 *   nothing behind it is drawn through it), rolling layers in front of it, smoke at its foot, blue lightning in it, and
 *   the fog closing in on you as it comes near; past it you see nothing at all.</li>
 *   <li>The Cataclysm (Jams chose fog and Hegemon): a Strider Hegemon {@link #SCALE} times the largest, walking round
 *   just inside the fog's back wall toward the party (it shows through the rolling layers), reaching out of the
 *   fog with a jointed limb at whoever is near it ({@link AnnexReachPacket}).</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class AnnexFx {
    private AnnexFx() {}

    private static final ResourceLocation ANNEX = RelicForge.id("annex");
    private static final RandomSource RANDOM = RandomSource.create();
    private static final int R = AnnexRegions.RADIUS;
    private static final float[] BLUE = {0x2E / 255f, 0x9B / 255f, 1f};
    private static final float[] FOG = {0.02f, 0.025f, 0.045f};
    /** How far round the Purge's wall and the Collapse's fog are drawn either side of you (blocks). */
    private static final double SPAN = 170;
    private static final int TOP = 240;
    /** The fog's back wall rises far over the world, so no sky shows over it however you look up at it. */
    private static final int FOG_TOP = 720;

    private static boolean have;
    private static int cx, cz;
    private static float purgeAngle;
    private static long purgeStart = -1, collapseStart = -1;
    /** Where the server says the Cataclysm walks round the edge, and where it's drawn (eased toward it). */
    private static double giantTarget = Double.NaN, giantAngle = Double.NaN;
    /** Lightless (a key risk, step 5): the region is dark past a few blocks; only the Works' seams show near. */
    private static boolean lightless;
    private static final double LIGHTLESS_FAR = 22;
    private static final float[] DARK = {0.004f, 0.006f, 0.012f};

    public static void update(AnnexPacket p) {
        lightless = KeyRisk.has(p.risks(), KeyRisk.LIGHTLESS);
        giantTarget = p.giant();
        have = true;
        cx = p.cx();
        cz = p.cz();
        purgeAngle = p.purgeAngle();
        purgeStart = p.purgeStart();
        collapseStart = p.collapseStart();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            have = false;
            lightless = false;
            giantAngle = Double.NaN;
            feet = null;
            REACHES.clear();
        }
    }

    // --- the Cataclysm (Jams: fog and Hegemon) ----------------------------------------------------------------------

    /** It's drawn this much larger than a Hegemon's largest. */
    private static final double SCALE = 1.8;
    private static HegemonGenome giant;
    private static long giantSeed = Long.MIN_VALUE;
    private static List<HegemonGait.Foot> feet;
    private static V3 body = V3.ZERO;
    private static double yaw;

    private record Reach(Vec3 at, long land, boolean[] hit) {}

    private static final List<Reach> REACHES = new ArrayList<>();

    public static void reach(AnnexReachPacket p) {
        if (REACHES.size() < 16) REACHES.add(new Reach(new Vec3(p.x(), p.y(), p.z()), p.land(), new boolean[1]));
    }

    private static HegemonGenome giant() {
        long seed = (long) cx * 341873128712L + cz * 132897987541L;
        if (giant == null || giantSeed != seed) {
            giant = HegemonGen.generate(seed, 400, com.jams.relicforge.core.blight.Aspect.ANNEX, HegemonGenome.Locomotion.STRIDER);
            giantSeed = seed;
            feet = null;
        }
        return giant;
    }

    /** Where it stands in the world (x, z), and its height over the ground. */
    private static double[] giantAt(double edge) {
        double r = edge + 2;
        return new double[]{cx + Math.cos(giantAngle) * r, cz + Math.sin(giantAngle) * r};
    }

    private static double giantHeight() {
        return HegemonGen.bounds(giant())[4] * SCALE;
    }

    /** It walks: eased round toward where the server says, its feet stepping (in its own scale, on flat ground). */
    private static void walkGiant(long now, double edge) {
        if (Double.isNaN(giantTarget)) {
            giantAngle = Double.NaN;
            return;
        }
        if (Double.isNaN(giantAngle)) giantAngle = giantTarget;
        giantAngle += Math.IEEEremainder(giantTarget - giantAngle, 2 * Math.PI) * 0.05;
        HegemonGenome g = giant();
        double[] at = giantAt(edge);
        V3 o = new V3(at[0] / SCALE, 0, at[1] / SCALE);
        // It faces the middle (where the party is).
        double fx = -Math.cos(giantAngle), fz = -Math.sin(giantAngle);
        yaw = -Math.toDegrees(Math.atan2(fx, fz));
        V3 v = o.sub(body);
        if (feet == null || v.length() > 4) {
            feet = HegemonGait.plant(g, o, yaw, (x, z) -> 0.0);
            v = V3.ZERO;
        }
        feet = HegemonGait.step(g, null, feet, o, yaw, v, now, (x, z) -> 0.0);
        body = o;
    }

    private static void drawGiant(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 cam, double edge, double now) {
        if (Double.isNaN(giantAngle) || feet == null) return;
        double[] at = giantAt(edge);
        if (Math.hypot(at[0] - cam.x, at[1] - cam.z) > 400) return;
        HegemonGenome g = giant();
        HegemonPose.Stance stance = new HegemonPose.Stance(HegemonGait.inBody(feet, body, yaw, now, 1.8), V3.X, 0, Double.NaN, 1);
        List<HegemonPose.Posed> posed = HegemonPose.at(g, HegemonPose.Act.REST, 0, now, stance);
        int c = g.aspect().colour;
        float[] colour = {((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f};
        pose.pushPose();
        pose.translate(at[0] - cam.x, AnnexPlan.GROUND + 1 - cam.y, at[1] - cam.z);
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees((float) -yaw));
        pose.scale((float) SCALE, (float) SCALE, (float) SCALE);
        float time = (float) (now % 72000L);
        HegemonRenderer.Draw chitin = new HegemonRenderer.Draw(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE)),
                HegemonRenderer.MID, 0xF000F0, OverlayTexture.NO_OVERLAY, time, colour);
        chitin.sym = g.symmetry();
        for (HegemonPose.Posed p : posed) if (!chitin.over(p.part())) HegemonRenderer.chitin(chitin, p);
        buffers.endBatch(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        HegemonRenderer.Draw lit = new HegemonRenderer.Draw(pose, buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE)),
                HegemonRenderer.MID, 0xF000F0, OverlayTexture.NO_OVERLAY, time, colour);
        lit.boxes = chitin.boxes;
        lit.sym = g.symmetry();
        for (HegemonPose.Posed p : posed) if (!lit.over(p.part())) HegemonRenderer.lit(lit, p);
        pose.popPose();
        buffers.endBatch(RenderType.eyes(RelicRenderTypes.WHITE));
    }

    /**
     * Its reaches: a jointed chitin limb with a lit seam arcs up out of the fog from its shoulder and comes down on the
     * marked ground (a hex closing on it), then draws back into the fog.
     */
    private static void drawReaches(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 cam, double edge, double now) {
        if (REACHES.isEmpty()) return;
        double[] g = Double.isNaN(giantAngle) ? null : giantAt(edge);
        Vec3 shoulder = g == null ? null : new Vec3(g[0], AnnexPlan.GROUND + 1 + giantHeight() * 0.7, g[1]);
        VertexConsumer dark = buffers.getBuffer(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        List<Runnable> lit = new ArrayList<>();
        java.util.Iterator<Reach> it = REACHES.iterator();
        while (it.hasNext()) {
            Reach r = it.next();
            double f = (now - (r.land() - TELL)) / TELL;
            if (f > 1.6 || f < -0.5) {
                it.remove();
                continue;
            }
            if (f < 0) continue;
            Vec3 tip = r.at().add(0, 0.3, 0);
            // The mark: a hex on the ground closing in.
            if (f < 1) {
                float k = (float) f;
                double hr = 5.5 - 2.5 * k;
                for (int i = 0; i < 6; i++) {
                    double a0 = i * Math.PI / 3 + now * 0.05, a1 = a0 + Math.PI / 3;
                    Vec3 p0 = tip.add(Math.cos(a0) * hr, 0, Math.sin(a0) * hr), p1 = tip.add(Math.cos(a1) * hr, 0, Math.sin(a1) * hr);
                    lit.add(() -> BlightDraw.thread(pose, buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE)), rel(p0, cam), rel(p1, cam),
                            0.12f, BLUE[0] * (0.6f + k), BLUE[1] * (0.6f + k), BLUE[2], 0xF000F0, OverlayTexture.NO_OVERLAY));
                }
            }
            if (f >= 1 && !r.hit()[0]) {
                r.hit()[0] = true;
                WorldFx.shockwave(tip, 7f, 0x2E9BFF, 18);
                WorldFx.flash(tip, 4f, 0xCFE8FF, 10);
            }
            if (shoulder == null) continue;
            // How far out it is: out over the tell, held a moment, then drawn back.
            double out = f < 1 ? smooth(f) : f < 1.15 ? 1 : 1 - smooth((f - 1.15) / 0.45);
            if (out <= 0.01) continue;
            Vec3 ctl = shoulder.lerp(tip, 0.5).add(0, 28, 0);
            int n = 18;
            Vec3 prev = shoulder;
            for (int i = 1; i <= n; i++) {
                double s = out * i / n;
                Vec3 p = bezier(shoulder, ctl, tip, s);
                float w = (float) (2.2 - 1.6 * (i / (double) n));
                Vec3 a = prev;
                BlightDraw.thread(pose, dark, rel(a, cam), rel(p, cam), w, 0.08f, 0.07f, 0.1f, 0xF000F0, OverlayTexture.NO_OVERLAY);
                lit.add(() -> BlightDraw.thread(pose, buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE)), rel(a, cam), rel(p, cam),
                        w * 0.22f, BLUE[0], BLUE[1], BLUE[2], 0xF000F0, OverlayTexture.NO_OVERLAY));
                prev = p;
            }
            // Its claw: three barbs spread at the tip.
            Vec3 end = prev, dir = end.subtract(bezier(shoulder, ctl, tip, Math.max(0, out - 0.05))).normalize();
            for (int k = 0; k < 3; k++) {
                double a = k * 2 * Math.PI / 3 + now * 0.02;
                Vec3 side = new Vec3(Math.cos(a), 0, Math.sin(a)).scale(1.6);
                Vec3 barb = end.add(dir.scale(2.4)).add(side);
                BlightDraw.thread(pose, dark, rel(end, cam), rel(barb, cam), 0.45f, 0.08f, 0.07f, 0.1f, 0xF000F0, OverlayTexture.NO_OVERLAY);
            }
        }
        buffers.endBatch(RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE));
        for (Runnable r : lit) r.run();
        buffers.endBatch(RenderType.eyes(RelicRenderTypes.WHITE));
    }

    private static double smooth(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    private static Vec3 bezier(Vec3 a, Vec3 b, Vec3 c, double t) {
        return a.scale((1 - t) * (1 - t)).add(b.scale(2 * (1 - t) * t)).add(c.scale(t * t));
    }

    private static org.joml.Vector3f rel(Vec3 p, Vec3 cam) {
        return new org.joml.Vector3f((float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z));
    }

    /** The reach's tell (ticks), as the server's. */
    private static final int TELL = 40;

    private static boolean here(ClientLevel level) {
        return have && level != null && level.dimension().location().equals(ANNEX);
    }

    /** Where the Purge's wall stands along its way now (null: none crossing). */
    private static Double purgeAt(double now) {
        if (purgeStart < 0) return null;
        double at = -R - Attention.PURGE_HALF + Attention.PURGE_SPEED * (now - purgeStart) / 20.0;
        return at < -R - 6 || at > R + 6 ? null : at;
    }

    /** The Collapse's edge now (null: none). */
    private static Double edge(double now) {
        if (collapseStart < 0) return null;
        return Math.max(0, R * (1 - (now - collapseStart) / Attention.COLLAPSE_TICKS));
    }

    // --- drawing --------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (!here(mc.level)) return;
        double now = mc.level.getGameTime() + event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        Double at = purgeAt(now), edge = edge(now);
        if (edge != null) {
            // The Cataclysm first, so the fog in front of it shrouds it.
            drawGiant(pose, buffers, cam, edge, now);
            drawReaches(pose, buffers, cam, edge, now);
            fog(pose, buffers, cam, edge, now);
            buffers.endBatch(RelicRenderTypes.FOG_WALL);
        }
        if (at != null) {
            purge(pose, buffers, cam, at, now);
            buffers.endBatch(RelicRenderTypes.additive(RelicRenderTypes.WHITE));
        }
    }

    /** A pen for one frame: quads in camera space. */
    private record Pen(VertexConsumer vc, Matrix4f m, Vec3 cam, boolean lit) {
        void v(double x, double y, double z, float[] c, float a) {
            vc.vertex(m, (float) (x - cam.x), (float) (y - cam.y), (float) (z - cam.z)).color(c[0], c[1], c[2], a);
            if (lit) vc.uv(0.5f, 0.5f).uv2(0xF000F0);
            vc.endVertex();
        }

        /** A quad from (x0, z0) to (x1, z1) along the ground, y0 to y1 up, its alpha at the bottom and the top. */
        void sheet(double x0, double z0, double x1, double z1, double y0, double y1, float[] c, float a0, float a1) {
            v(x0, y0, z0, c, a0);
            v(x1, y0, z1, c, a0);
            v(x1, y1, z1, c, a1);
            v(x0, y1, z0, c, a1);
        }
    }

    /** The Purge's wall at {@code at} along its way. */
    private static void purge(PoseStack pose, MultiBufferSource buffers, Vec3 cam, double at, double now) {
        double ax = Math.cos(purgeAngle), az = Math.sin(purgeAngle);
        double ox = cam.x - cx, oz = cam.z - cz;
        double along = ox * ax + oz * az, side = -ox * az + oz * ax;
        if (Math.abs(along - at) > sight() + 20) return;
        double chord = Math.sqrt(Math.max(0, (double) R * R - at * at));
        double s0 = Math.max(-chord, side - sight()), s1 = Math.min(chord, side + sight());
        if (s0 >= s1) return;
        Pen p = new Pen(buffers.getBuffer(RelicRenderTypes.additive(RelicRenderTypes.WHITE)), pose.last().pose(), cam, true);
        int floor = AnnexPlan.FLOOR, ground = AnnexPlan.GROUND + 1;
        float t = (float) now;
        // The core sheet, in strips so it can flicker along its length, brightest low down.
        float[] white = {Mth.lerp(0.55f, BLUE[0], 1), Mth.lerp(0.55f, BLUE[1], 1), 1};
        for (double s = s0; s < s1; s += 6) {
            double e = Math.min(s1, s + 6);
            float f = 0.75f + 0.25f * Mth.sin(t * 0.21f + (float) s * 0.13f);
            double[] a = w(at, s, ax, az), b = w(at, e, ax, az);
            p.sheet(a[0], a[1], b[0], b[1], floor, ground, BLUE, 0.5f * f, 0.55f * f);
            p.sheet(a[0], a[1], b[0], b[1], ground, ground + 24, BLUE, 0.55f * f, 0.28f * f);
            p.sheet(a[0], a[1], b[0], b[1], ground + 24, ground + 90, BLUE, 0.28f * f, 0.06f * f);
            p.sheet(a[0], a[1], b[0], b[1], ground + 90, TOP, BLUE, 0.06f * f, 0);
            // How thick it is: a faint sheet either side, and the burning strip on the ground between.
            for (double off : new double[]{-Attention.PURGE_HALF, Attention.PURGE_HALF}) {
                double[] c = w(at + off, s, ax, az), d = w(at + off, e, ax, az);
                p.sheet(c[0], c[1], d[0], d[1], floor, ground + 30, BLUE, 0.16f * f, 0);
            }
            double[] c = w(at - Attention.PURGE_HALF, s, ax, az), d = w(at + Attention.PURGE_HALF, s, ax, az);
            double[] c2 = w(at - Attention.PURGE_HALF, e, ax, az), d2 = w(at + Attention.PURGE_HALF, e, ax, az);
            p.v(c[0], ground + 0.05, c[1], BLUE, 0.05f);
            p.v(d[0], ground + 0.05, d[1], BLUE, 0.05f);
            p.v(d2[0], ground + 0.05, d2[1], BLUE, 0.05f);
            p.v(c2[0], ground + 0.05, c2[1], BLUE, 0.05f);
            p.sheet(c[0], c[1], c2[0], c2[1], ground + 0.05, ground + 0.06, white, 0.3f * f, 0.3f * f);
        }
        // Blueprint lines climbing it: bars across, rising and fading.
        for (int k = 0; k < 24; k++) {
            double y = ground - 6 + ((k * 7.3 + t * 0.45) % 168);
            float fade = 1 - (float) ((y - ground + 6) / 168);
            double[] a = w(at, s0, ax, az), b = w(at, s1, ax, az);
            p.sheet(a[0], a[1], b[0], b[1], y, y + 0.14, white, 0.75f * fade, 0.75f * fade);
        }
        // Filaments up it every four blocks, each reaching its own height and breathing.
        for (double s = Math.ceil(s0 / 4) * 4; s < s1; s += 4) {
            float h = 18 + 22 * (0.5f + 0.5f * Mth.sin(t * 0.07f + (float) s * 0.71f));
            double[] a = w(at, s - 0.06, ax, az), b = w(at, s + 0.06, ax, az);
            p.sheet(a[0], a[1], b[0], b[1], floor, ground + h, white, 0.9f, 0);
        }
        // The comb: hexes on its face near you, lighting and going out.
        double sNear = Mth.clamp(side, s0, s1);
        for (int gx = -10; gx <= 10; gx++) {
            for (int gy = 0; gy < 9; gy++) {
                double hs = Math.floor(sNear / 2.6) * 2.6 + gx * 2.6, hy = ground + 1.5 + gy * 2.25 + ((gx & 1) == 0 ? 0 : 1.125);
                if (hs < s0 || hs > s1) continue;
                long seed = (long) Math.floor(hs / 2.6) * 341873128712L + gy * 132897987541L + (long) (t / 6);
                float on = ((seed ^ (seed >>> 17)) & 7) / 7f;
                if (on < 0.55f) continue;
                hex(p, at, hs, hy, 1.25, ax, az, white, (on - 0.4f) * 0.8f);
            }
        }
    }

    /** A hexagon of thin bars on the wall's face, centred {@code side} along it and {@code y} up. */
    private static void hex(Pen p, double at, double side, double y, double r, double ax, double az, float[] c, float a) {
        for (int i = 0; i < 6; i++) {
            double t0 = i * Math.PI / 3 + Math.PI / 6, t1 = t0 + Math.PI / 3;
            double sa = side + Math.cos(t0) * r, ya = y + Math.sin(t0) * r, sb = side + Math.cos(t1) * r, yb = y + Math.sin(t1) * r;
            double dx = sb - sa, dy = yb - ya, len = Math.sqrt(dx * dx + dy * dy);
            double nx = -dy / len * 0.05, ny = dx / len * 0.05;
            double[] q0 = w(at, sa - nx, ax, az), q1 = w(at, sb - nx, ax, az), q2 = w(at, sb + nx, ax, az), q3 = w(at, sa + nx, ax, az);
            p.v(q0[0], ya - ny, q0[1], c, a);
            p.v(q1[0], yb - ny, q1[1], c, a);
            p.v(q2[0], yb + ny, q2[1], c, a);
            p.v(q3[0], ya + ny, q3[1], c, a);
        }
    }

    /** A point {@code along} the Purge's way and {@code side} across it, in the world (x, z). */
    private static double[] w(double along, double side, double ax, double az) {
        return new double[]{cx + ax * along - az * side, cz + az * along + ax * side};
    }

    /** The Collapse's fog wall at {@code edge} from the middle. */
    private static void fog(PoseStack pose, MultiBufferSource buffers, Vec3 cam, double edge, double now) {
        double ox = cam.x - cx, oz = cam.z - cz, dist = Math.sqrt(ox * ox + oz * oz);
        if (Math.abs(dist - edge) > sight() + 40 || edge < 1) return;
        Pen p = new Pen(buffers.getBuffer(RelicRenderTypes.FOG_WALL), pose.last().pose(), cam, false);
        // Round the ring as far as you can see from here, whichever way you look (Jams: it ran out at the sides): every
        // point of it within your view distance, at the furthest layer's radius.
        double a0 = Math.atan2(oz, ox), half = visibleHalf(edge + 6, dist, sight() + 24);
        if (half <= 0) return;
        int n = Mth.clamp((int) Math.ceil(2 * half * (edge + 6) / 5), 24, 480);
        float t = (float) now;
        int floor = AnnexPlan.FLOOR;
        // From the back (opaque: the region past it is gone) to the front (thin, rolling toward you).
        double[][] layers = {{4, 1.0}, {1, 0.7}, {-2.5, 0.45}, {-6, 0.25}, {-11, 0.1}};
        for (double[] layer : layers) {
            for (int i = 0; i < n; i++) {
                double aa = a0 - half + 2 * half * i / n, ab = a0 - half + 2 * half * (i + 1) / n;
                double ra = edge + layer[0] + roll(aa, layer[0], t), rb = edge + layer[0] + roll(ab, layer[0], t);
                double xa = cx + Math.cos(aa) * ra, za = cz + Math.sin(aa) * ra, xb = cx + Math.cos(ab) * rb, zb = cz + Math.sin(ab) * rb;
                float al = (float) layer[1];
                if (al >= 1) {
                    p.sheet(xa, za, xb, zb, floor, FOG_TOP, FOG, 1, 1);
                } else {
                    // It billows: thicker at the foot, a ragged top that heaves.
                    double top = AnnexPlan.GROUND + 30 + 16 * Math.sin(aa * 23 + t * 0.03 + layer[0]);
                    p.sheet(xa, za, xb, zb, floor, AnnexPlan.GROUND + 4, FOG, al, al);
                    p.sheet(xa, za, xb, zb, AnnexPlan.GROUND + 4, top, FOG, al, 0);
                }
            }
        }
    }

    /** How far you can see (blocks): the view distance, never less than the old fixed span. */
    private static double sight() {
        return Math.max(SPAN, Minecraft.getInstance().gameRenderer.getRenderDistance());
    }

    /**
     * Half the angle (radians, about the camera's own heading from the middle) of a ring of radius {@code r} that lies
     * within {@code reach} of a camera {@code dist} from its middle: the whole ring (pi) when it all does, 0 when none.
     */
    static double visibleHalf(double r, double dist, double reach) {
        if (dist < 1e-3) return r <= reach ? Math.PI : 0;
        double c = (r * r + dist * dist - reach * reach) / (2 * r * dist);
        return c <= -1 ? Math.PI : c >= 1 ? 0 : Math.acos(c);
    }

    /** How a fog layer's face heaves in and out round the ring. */
    private static double roll(double angle, double layer, float t) {
        return 1.5 * Math.sin(angle * 31 + t * 0.045 + layer) + 0.8 * Math.sin(angle * 77 - t * 0.07);
    }

    // --- the air ------------------------------------------------------------------------------------------------

    /** How deep in the Collapse's fog you are: 0 well inside the edge, 1 past it. */
    private static float smothered(Vec3 cam, double now) {
        Double edge = edge(now);
        if (edge == null) return 0;
        double d = edge - Math.hypot(cam.x - cx, cam.z - cz);
        return d <= 0 ? 1 : (float) Mth.clamp(1 - d / 56, 0, 1);
    }

    /**
     * Whether the Annex's own fog is drawn in close just now (the Collapse's smother, or the Lightless key risk). Distant
     * Horizons steps aside then, since it would draw its far terrain plainly behind that fog (rf349).
     */
    public static boolean fogClose() {
        Minecraft mc = Minecraft.getInstance();
        if (!here(mc.level)) return false;
        if (lightless) return true;
        return smothered(mc.gameRenderer.getMainCamera().getPosition(), mc.level.getGameTime() + mc.getFrameTime()) > 0;
    }

    @SubscribeEvent
    public static void fogDistance(ViewportEvent.RenderFog event) {
        Minecraft mc = Minecraft.getInstance();
        if (!here(mc.level)) return;
        float k = smothered(event.getCamera().getPosition(), mc.level.getGameTime() + event.getPartialTick());
        if (k <= 0 && !lightless) return;
        float far = k <= 0 ? event.getFarPlaneDistance() : k >= 1 ? 3 : Mth.lerp(k * k, event.getFarPlaneDistance(), 12);
        if (lightless) far = Math.min(far, (float) LIGHTLESS_FAR);
        event.setFarPlaneDistance(far);
        event.setNearPlaneDistance(Math.min(event.getNearPlaneDistance(), far * 0.1f));
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void fogColour(ViewportEvent.ComputeFogColor event) {
        Minecraft mc = Minecraft.getInstance();
        if (!here(mc.level)) return;
        float k = smothered(event.getCamera().getPosition(), mc.level.getGameTime() + (float) event.getPartialTick());
        if (lightless) {
            event.setRed(DARK[0]);
            event.setGreen(DARK[1]);
            event.setBlue(DARK[2]);
        }
        if (k <= 0) return;
        event.setRed(Mth.lerp(k, event.getRed(), FOG[0]));
        event.setGreen(Mth.lerp(k, event.getGreen(), FOG[1]));
        event.setBlue(Mth.lerp(k, event.getBlue(), FOG[2]));
    }

    // --- sparks, smoke, lightning and sound -------------------------------------------------------------------

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (!here(level) || mc.player == null || mc.isPaused()) return;
        long now = level.getGameTime();
        Vec3 me = mc.player.position();
        Double at = purgeAt(now);
        if (at != null) {
            double ax = Math.cos(purgeAngle), az = Math.sin(purgeAngle);
            double ox = me.x - cx, oz = me.z - cz, along = ox * ax + oz * az, side = -ox * az + oz * ax;
            double away = Math.abs(along - at);
            if (away < 90) {
                int sparks = com.jams.relicforge.client.ClientConfig.particles(6, RANDOM);
                for (int i = 0; i < sparks; i++) {
                    double s = side + (RANDOM.nextDouble() - 0.5) * 60;
                    double[] q = w(at + (RANDOM.nextDouble() - 0.5) * 2 * Attention.PURGE_HALF, s, ax, az);
                    int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(q[0]), (int) Math.floor(q[1]));
                    level.addParticle(i % 2 == 0 ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.END_ROD, q[0], y + 0.1, q[1],
                            0, 0.08 + RANDOM.nextDouble() * 0.2, 0);
                }
                if (now % 30 == 0) {
                    double[] q = w(at, side, ax, az);
                    float vol = (float) Math.max(0.2, 1.6 * (1 - away / 90));
                    level.playLocalSound(q[0], me.y + 2, q[1], SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, vol, 0.5f, false);
                }
            }
        }
        Double edge = edge(now);
        if (edge != null) walkGiant(now, edge);
        if (edge != null && edge > 1) {
            double ox = me.x - cx, oz = me.z - cz, dist = Math.hypot(ox, oz), away = Math.abs(dist - edge);
            if (away < 80) {
                double a0 = Math.atan2(oz, ox);
                int smoke = com.jams.relicforge.client.ClientConfig.particles(8, RANDOM);
                for (int i = 0; i < smoke; i++) {
                    double a = a0 + (RANDOM.nextDouble() - 0.5) * 70 / Math.max(edge, 8), r = edge - RANDOM.nextDouble() * 5;
                    double x = cx + Math.cos(a) * r, z = cz + Math.sin(a) * r;
                    int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z));
                    level.addParticle(i % 3 == 0 ? ParticleTypes.SQUID_INK : ParticleTypes.LARGE_SMOKE, x, y + RANDOM.nextDouble() * 3, z,
                            -Math.cos(a) * 0.12, 0.02, -Math.sin(a) * 0.12);
                }
                if (RANDOM.nextInt(18) == 0) {
                    // Lightning in the fog.
                    double a = a0 + (RANDOM.nextDouble() - 0.5) * 120 / Math.max(edge, 8), r = edge + 1;
                    Vec3 top = new Vec3(cx + Math.cos(a) * r, AnnexPlan.GROUND + 25 + RANDOM.nextInt(20), cz + Math.sin(a) * r);
                    Vec3 bottom = new Vec3(top.x + RANDOM.nextGaussian() * 2, AnnexPlan.GROUND, top.z + RANDOM.nextGaussian() * 2);
                    WorldFx.beam(top, bottom, 0.35f, 0xCFE8FF, 0x2E9BFF, 8, true);
                    WorldFx.flash(bottom, 3f, 0x2E9BFF, 8);
                }
                if (now % 40 == 0) {
                    float vol = (float) Math.max(0.3, 2 * (1 - away / 80));
                    level.playLocalSound(cx + Math.cos(a0) * edge, me.y, cz + Math.sin(a0) * edge, SoundEvents.ELDER_GUARDIAN_AMBIENT,
                            SoundSource.HOSTILE, vol, 0.4f, false);
                }
            }
        }
    }
}
